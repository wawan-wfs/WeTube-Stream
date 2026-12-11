//! Local streaming proxy for googlevideo URLs.
//!
//! YouTube refuses open-ended range requests on stream URLs (HTTP 403) and
//! throttles large single requests. mpv asks for whole files, so it talks to
//! this proxy instead, which serves mpv's (possibly open-ended) ranges by
//! fetching bounded chunks from YouTube, like yt-dlp's chunked downloader.
use parking_lot::Mutex;
use std::collections::HashMap;
use std::io::{BufRead, BufReader, Read, Write};
use std::net::{TcpListener, TcpStream};
use std::sync::OnceLock;
use std::sync::atomic::{AtomicUsize, Ordering};

const FIRST_CHUNK: u64 = 1 << 20; // small first chunk: fast start and seeks
const CHUNK: u64 = 8 << 20;
const MAX_ACTIVE_CONNS: usize = 64;

static ACTIVE_CONNS: AtomicUsize = AtomicUsize::new(0);

struct ConnGuard<'a>(&'a AtomicUsize);

impl Drop for ConnGuard<'_> {
    fn drop(&mut self) {
        self.0.fetch_sub(1, Ordering::AcqRel);
    }
}

fn try_acquire_conn_slot(counter: &AtomicUsize, cap: usize) -> Option<ConnGuard<'_>> {
    counter
        .try_update(Ordering::AcqRel, Ordering::Acquire, |cur| {
            (cur < cap).then_some(cur + 1)
        })
        .ok()
        .map(|_| ConnGuard(counter))
}

struct Entry {
    url: String,
    len: Option<u64>,
    mime: String,
    last_used: u64,
}

struct ProxyState {
    streams: HashMap<u64, Entry>,
    key_to_id: HashMap<(String, String), u64>,
    next: u64,
    tick: u64,
}

impl ProxyState {
    fn new() -> Self {
        Self {
            streams: HashMap::new(),
            key_to_id: HashMap::new(),
            next: 0,
            tick: 0,
        }
    }
}

struct Proxy {
    port: u16,
    state: Mutex<ProxyState>,
}

fn proxy() -> Option<&'static Proxy> {
    static P: OnceLock<Option<Proxy>> = OnceLock::new();
    P.get_or_init(|| {
        let listener = TcpListener::bind("127.0.0.1:0").ok()?;
        let port = listener.local_addr().ok()?.port();
        std::thread::Builder::new()
            .name("stream-proxy".into())
            .spawn(move || {
                for mut conn in listener.incoming().flatten() {
                    let Some(guard) = try_acquire_conn_slot(&ACTIVE_CONNS, MAX_ACTIVE_CONNS)
                    else {
                        let _ = conn.set_write_timeout(Some(std::time::Duration::from_secs(1)));
                        let _ = conn.write_all(
                            b"HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
                        );
                        continue;
                    };
                    if std::thread::Builder::new()
                        .name("proxy-conn".into())
                        .spawn(move || {
                            let _guard = guard;
                            let _ = serve(conn);
                        })
                        .is_err()
                    {
                        continue;
                    }
                }
            })
            .ok()?;
        Some(Proxy {
            port,
            state: Mutex::new(ProxyState::new()),
        })
    })
    .as_ref()
}

/// Marks entries served as HLS playlists / plain pass-through instead of ranged media.
const HLS: &str = "#hls";
const PASS: &str = "#pass";

fn register(p: &Proxy, url: &str, len: Option<u64>, mime: &str) -> u64 {
    let mut st = p.state.lock();
    st.tick += 1;
    let now_tick = st.tick;
    let key = (url.to_string(), mime.to_string());
    if let Some(&existing_id) = st.key_to_id.get(&key)
        && let Some(entry) = st.streams.get_mut(&existing_id)
    {
        entry.last_used = now_tick;
        if entry.len.is_none() && len.is_some() {
            entry.len = len;
        }
        return existing_id;
    }
    st.next += 1;
    let id = st.next;
    // Keep the table bounded with LRU eviction, sacrificing transient `/p/` segments first
    // so actively polled `/h/` master/variant playlists and `/s/` streams remain valid.
    if st.streams.len() > 20_000 {
        let mut candidates: Vec<(u8, u64, u64)> = st
            .streams
            .iter()
            .map(|(&eid, e)| {
                let tier = if e.mime == PASS { 0 } else { 1 };
                (tier, e.last_used, eid)
            })
            .collect();
        candidates.sort_unstable();
        let drop_count = st.streams.len().saturating_sub(15_000);
        for (_, _, eid) in candidates.into_iter().take(drop_count) {
            if let Some(removed) = st.streams.remove(&eid) {
                st.key_to_id.remove(&(removed.url, removed.mime));
            }
        }
    }
    st.streams.insert(
        id,
        Entry {
            url: key.0.clone(),
            len,
            mime: key.1.clone(),
            last_used: now_tick,
        },
    );
    st.key_to_id.insert(key, id);
    id
}

/// Validates an HTTPS URL strictly against an exact-or-subdomain allowlist on default HTTPS port.
pub(crate) fn is_allowed_https_domain(url: &str, allowed_domains: &[&str]) -> bool {
    let u = url.trim();
    if u.is_empty() || !u.bytes().all(|b| b.is_ascii_graphic() && b != b'\\') {
        return false;
    }
    let Some(rest) = u.strip_prefix("https://") else {
        return false;
    };
    let authority = rest.split(['/', '?', '#']).next().unwrap_or("");
    if authority.is_empty() || authority.contains('@') || authority.starts_with('[') {
        return false;
    }
    let raw_host = match authority.split_once(':') {
        Some((h, port)) => {
            if port != "443" {
                return false;
            }
            h
        }
        None => authority,
    };
    if raw_host.starts_with('.') || raw_host.contains("..") {
        return false;
    }
    let h = raw_host.trim_end_matches('.').to_ascii_lowercase();
    if h.is_empty()
        || h == "localhost"
        || !h
            .bytes()
            .all(|b| matches!(b, b'a'..=b'z' | b'0'..=b'9' | b'.' | b'-'))
        || h.parse::<std::net::IpAddr>().is_ok()
    {
        return false;
    }
    allowed_domains
        .iter()
        .any(|d| matches_allowed_suffix(&h, d))
}

/// Strictly allows HTTPS media/playlist URLs on trusted YouTube CDNs/domains.
pub fn is_allowed_media_url(url: &str) -> bool {
    is_allowed_https_domain(url, &["googlevideo.com", "youtube.com", "ytimg.com"])
}

fn matches_allowed_suffix(host: &str, domain: &str) -> bool {
    host == domain
        || (host.len() > domain.len()
            && host.ends_with(domain)
            && host.as_bytes()[host.len() - domain.len() - 1] == b'.')
}

fn sanitize_header_val(v: &str) -> String {
    v.chars()
        .filter(|&c| c != '\r' && c != '\n' && !c.is_control())
        .collect()
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum ByteRange {
    FromTo(u64, Option<u64>),
    Suffix(u64),
}

fn parse_range_header(val: &str) -> Option<ByteRange> {
    let spec = val.trim().strip_prefix("bytes=")?.trim();
    if spec.is_empty() || spec.contains(',') {
        return None;
    }
    if let Some(suffix) = spec.strip_prefix('-') {
        let n = suffix.trim().parse::<u64>().ok()?;
        return (n > 0).then_some(ByteRange::Suffix(n));
    }
    let (a_str, b_str) = spec.split_once('-')?;
    let a = a_str.trim().parse::<u64>().ok()?;
    let b_trimmed = b_str.trim();
    if b_trimmed.is_empty() {
        Some(ByteRange::FromTo(a, None))
    } else {
        let b = b_trimmed.parse::<u64>().ok()?;
        Some(ByteRange::FromTo(a, Some(b)))
    }
}

fn compute_byte_range(total: u64, range: Option<ByteRange>) -> Option<(u64, u64)> {
    if total == 0 {
        return None;
    }
    let last = total - 1;
    let (start, end) = match range {
        Some(ByteRange::FromTo(a, b)) => (a, b.unwrap_or(last).min(last)),
        Some(ByteRange::Suffix(n)) => (total.saturating_sub(n), last),
        None => (0, last),
    };
    if start > end || start >= total {
        return None;
    }
    Some((start, end))
}

/// Returns a local URL that serves `url` to mpv, or `None` if disallowed.
pub fn local_url(url: &str, len: Option<u64>, mime: &str) -> Option<String> {
    let trimmed = url.trim();
    if !is_allowed_media_url(trimmed) {
        return None;
    }
    let u = trimmed.to_ascii_lowercase();
    let authority = u
        .strip_prefix("https://")
        .and_then(|r| r.split(['/', '?', '#']).next())
        .unwrap_or("");
    let host = authority
        .split(':')
        .next()
        .unwrap_or("")
        .trim_end_matches('.');
    if !matches_allowed_suffix(host, "googlevideo.com") {
        return Some(trimmed.to_string());
    }
    let p = proxy()?;
    let id = register(p, trimmed, len, mime);
    Some(format!("http://127.0.0.1:{}/s/{id}", p.port))
}

/// Serves an HLS master playlist to mpv through the proxy, or `None` if disallowed.
pub fn local_hls(
    url: &str,
    max_height: u32,
    audio: Option<&str>,
    audio_only: bool,
) -> Option<String> {
    let trimmed = url.trim();
    if !is_allowed_media_url(trimmed) {
        return None;
    }
    let p = proxy()?;
    let id = register(p, trimmed, None, HLS);
    let ao = if audio_only { "&audio_only=1" } else { "" };
    match audio {
        Some(a) => Some(format!(
            "http://127.0.0.1:{}/h/{id}.m3u8?max={max_height}&audio={}{ao}",
            p.port,
            crate::api::http::urlencode(a)
        )),
        None => Some(format!(
            "http://127.0.0.1:{}/h/{id}.m3u8?max={max_height}{ao}",
            p.port
        )),
    }
}

pub(crate) fn hls_attr_span(line: &str, key: &str) -> Option<(usize, usize)> {
    // match KEY= at an attribute boundary (so AUDIO= doesn't hit "VIDEO-RANGE=..."-like names)
    let needle = format!("{key}=");
    let mut offset = 0usize;
    loop {
        let rel = line[offset..].find(&needle)?;
        let idx = offset + rel;
        let before = line[..idx].chars().last();
        let rest_start = idx + needle.len();
        if matches!(before, Some(':') | Some(',') | Some(' ')) {
            let rest = &line[rest_start..];
            if let Some(q) = rest.strip_prefix('"') {
                let end_rel = q.find('"')?;
                let val_start = rest_start + 1;
                return Some((val_start, val_start + end_rel));
            }
            let end_rel = rest.find(',').unwrap_or(rest.len());
            return Some((rest_start, rest_start + end_rel));
        }
        offset = rest_start;
    }
}

pub(crate) fn hls_attr(line: &str, key: &str) -> Option<String> {
    let (s, e) = hls_attr_span(line, key)?;
    Some(line[s..e].to_string())
}

fn resolve_hls_url(base_url: &str, ref_url: &str) -> String {
    let r = ref_url.trim();
    if r.starts_with("https://") || r.starts_with("http://") {
        return r.to_string();
    }
    if r.starts_with("//") {
        return format!("https:{r}");
    }
    let Some(rest) = base_url.strip_prefix("https://") else {
        return r.to_string();
    };
    let (auth, path_and_q) = match rest.find(['/', '?', '#']) {
        Some(idx) => (&rest[..idx], &rest[idx..]),
        None => (rest, "/"),
    };
    if r.starts_with('/') {
        return format!("https://{auth}{r}");
    }
    let path_only = path_and_q.split(['?', '#']).next().unwrap_or("/");
    let dir = match path_only.rfind('/') {
        Some(idx) => &path_only[..=idx],
        None => "/",
    };
    format!("https://{auth}{dir}{r}")
}

fn set_hls_attr(line: &str, key: &str, value: &str) -> String {
    if let Some((s, e)) = hls_attr_span(line, key) {
        format!("{}{}{}", &line[..s], value, &line[e..])
    } else {
        format!("{line},{key}={value}")
    }
}

fn ensure_hls_media_default(line: &str) -> String {
    let s = set_hls_attr(line, "DEFAULT", "YES");
    set_hls_attr(&s, "AUTOSELECT", "YES")
}

/// Reduces a master playlist to the one variant mpv should play (best fit for
/// `max_height` and the codec preference) plus its default audio rendition.
/// ffmpeg opens every playlist a master lists before starting, so serving the
/// full master (often 30+ playlists) delays the start by many seconds.
fn rewrite_master(
    p: &Proxy,
    text: &str,
    max_height: u32,
    audio_name: Option<&str>,
    base_url: &str,
    audio_only: bool,
) -> String {
    let lines: Vec<&str> = text
        .lines()
        .map(str::trim)
        .filter(|l| !l.is_empty())
        .collect();
    let mut header = Vec::new();
    let mut medias = Vec::new();
    let mut variants: Vec<(&str, &str)> = Vec::new();
    let mut i = 0;
    while i < lines.len() {
        let l = lines[i];
        if l.starts_with("#EXT-X-STREAM-INF") {
            if let Some(u) = lines.get(i + 1).filter(|u| !u.starts_with('#')) {
                variants.push((l, u));
                i += 2;
                continue;
            }
        } else if l.starts_with("#EXT-X-MEDIA") {
            medias.push(l);
        } else if l.starts_with("#EXT-X-I-FRAME-STREAM-INF") || !l.starts_with('#') {
            // i-frame playlists aren't needed for playback
        } else {
            header.push(l);
        }
        i += 1;
    }
    let class = |l: &str| -> u32 {
        hls_attr(l, "RESOLUTION")
            .and_then(|r| {
                r.split_once('x').and_then(|(w, h)| {
                    Some(crate::api::streams::quality_class(
                        w.parse().ok()?,
                        h.parse().ok()?,
                    ))
                })
            })
            .unwrap_or(0)
    };
    let pref = if cfg!(target_os = "android") {
        "h264".to_string()
    } else {
        crate::store::settings_snapshot().codec_pref.clone()
    };
    let codec_rank = |l: &str| -> u32 {
        let c = hls_attr(l, "CODECS").unwrap_or_default().to_lowercase();
        let kind = if c.contains("av01") {
            "av1"
        } else if c.contains("vp09") || c.contains("vp9") {
            "vp9"
        } else {
            "h264"
        };
        if kind == pref {
            3
        } else if kind == "h264" {
            2
        } else {
            1
        }
    };
    let bw = |l: &str| {
        hls_attr(l, "BANDWIDTH")
            .and_then(|b| b.parse::<u64>().ok())
            .unwrap_or(0)
    };
    let local_pl = |u: &str| {
        if !is_allowed_media_url(u) {
            return String::new();
        }
        format!(
            "http://127.0.0.1:{}/h/{}.m3u8?max=0",
            p.port,
            register(p, u, None, HLS)
        )
    };
    let mut out = String::new();
    for h in &header {
        out.push_str(h);
        out.push('\n');
    }

    let name_of = |m: &str| crate::api::streams::hls_media_name(m).unwrap_or_default();
    if audio_only {
        let audio_medias: Vec<&&str> = medias
            .iter()
            .filter(|m| {
                hls_attr(m, "TYPE").as_deref() == Some("AUDIO") && hls_attr_span(m, "URI").is_some()
            })
            .collect();
        let chosen_audio = audio_name
            .and_then(|want| audio_medias.iter().find(|m| name_of(m) == want))
            .or_else(|| {
                audio_medias
                    .iter()
                    .find(|m| name_of(m).to_lowercase().contains("original"))
            })
            .or_else(|| {
                audio_medias
                    .iter()
                    .find(|m| hls_attr(m, "DEFAULT").as_deref() == Some("YES"))
            })
            .or_else(|| audio_medias.first())
            .copied();
        if let Some(m) = chosen_audio
            && let Some((val_start, val_end)) = hls_attr_span(m, "URI")
        {
            let resolved = resolve_hls_url(base_url, &m[val_start..val_end]);
            let mapped = local_pl(&resolved);
            if !mapped.is_empty() {
                out.push_str("#EXT-X-STREAM-INF:BANDWIDTH=128000\n");
                out.push_str(&mapped);
                out.push('\n');
                return out;
            }
        }
        if let Some((inf, uri)) = variants.iter().min_by_key(|(l, _)| bw(l)) {
            let resolved = resolve_hls_url(base_url, uri);
            let mapped = local_pl(&resolved);
            if !mapped.is_empty() {
                out.push_str(inf);
                out.push('\n');
                out.push_str(&mapped);
                out.push('\n');
                return out;
            }
        }
    }

    let kept: Vec<(&str, &str)> = if max_height == 0 {
        let mut by_class: std::collections::BTreeMap<u32, (&str, &str)> =
            std::collections::BTreeMap::new();
        for &(inf, uri) in &variants {
            let c = class(inf);
            let score = (
                !crate::api::streams::is_hdr_codecs(&hls_attr(inf, "CODECS").unwrap_or_default()),
                codec_rank(inf),
                bw(inf),
            );
            let replace = match by_class.get(&c) {
                Some(&(cur_inf, _)) => {
                    let cur_score = (
                        !crate::api::streams::is_hdr_codecs(
                            &hls_attr(cur_inf, "CODECS").unwrap_or_default(),
                        ),
                        codec_rank(cur_inf),
                        bw(cur_inf),
                    );
                    score > cur_score
                }
                None => true,
            };
            if replace {
                by_class.insert(c, (inf, uri));
            }
        }
        let mut list: Vec<(&str, &str)> = by_class.into_values().collect();
        list.sort_by_key(|(inf, _)| (class(inf), bw(inf)));
        list
    } else {
        let fits: Vec<&(&str, &str)> = variants
            .iter()
            .filter(|(l, _)| class(l) <= max_height)
            .collect();
        let chosen = if fits.is_empty() {
            variants.iter().min_by_key(|(l, _)| (class(l), bw(l)))
        } else {
            fits.into_iter().max_by_key(|(l, _)| {
                (
                    class(l),
                    !crate::api::streams::is_hdr_codecs(&hls_attr(l, "CODECS").unwrap_or_default()),
                    codec_rank(l),
                    bw(l),
                )
            })
        };
        match chosen {
            Some(&pair) => vec![pair],
            None => return rewrite_playlist(p, text, max_height, base_url),
        }
    };
    if kept.is_empty() {
        return rewrite_playlist(p, text, max_height, base_url);
    }

    let mut seen_groups: Vec<String> = Vec::new();
    for (inf, _) in &kept {
        if let Some(group) = hls_attr(inf, "AUDIO")
            && !seen_groups.contains(&group)
        {
            seen_groups.push(group);
        }
    }
    for group in &seen_groups {
        let in_group: Vec<&&str> = medias
            .iter()
            .filter(|m| {
                hls_attr(m, "TYPE").as_deref() == Some("AUDIO")
                    && hls_attr(m, "GROUP-ID").as_deref() == Some(group.as_str())
            })
            .collect();
        // the requested track, else the original, else the default, else the first
        let audio = audio_name
            .and_then(|want| in_group.iter().find(|m| name_of(m) == want))
            .or_else(|| {
                in_group
                    .iter()
                    .find(|m| name_of(m).to_lowercase().contains("original"))
            })
            .or_else(|| {
                in_group
                    .iter()
                    .find(|m| hls_attr(m, "DEFAULT").as_deref() == Some("YES"))
            })
            .or_else(|| in_group.first())
            .copied();
        if let Some(m) = audio {
            if let Some((val_start, val_end)) = hls_attr_span(m, "URI") {
                let resolved = resolve_hls_url(base_url, &m[val_start..val_end]);
                let mapped = local_pl(&resolved);
                if !mapped.is_empty() {
                    let rewritten = format!("{}{}{}", &m[..val_start], mapped, &m[val_end..]);
                    out.push_str(&ensure_hls_media_default(&rewritten));
                    out.push('\n');
                }
            } else {
                out.push_str(&ensure_hls_media_default(m));
                out.push('\n');
            }
        }
    }
    for (inf, uri) in kept {
        let resolved = resolve_hls_url(base_url, uri);
        let mapped = local_pl(&resolved);
        if mapped.is_empty() {
            continue;
        }
        out.push_str(inf);
        out.push('\n');
        out.push_str(&mapped);
        out.push('\n');
    }
    out
}

/// Rewrites one playlist so all its URLs point back at the proxy. Whether a
/// URI is another playlist or media is decided by the tag it belongs to.
fn rewrite_playlist(p: &Proxy, text: &str, max_height: u32, base_url: &str) -> String {
    let local = |u: &str, playlist: bool| -> String {
        let resolved = resolve_hls_url(base_url, u);
        if !is_allowed_media_url(&resolved) {
            return String::new();
        }
        if playlist {
            format!(
                "http://127.0.0.1:{}/h/{}.m3u8?max=0",
                p.port,
                register(p, &resolved, None, HLS)
            )
        } else {
            format!(
                "http://127.0.0.1:{}/p/{}",
                p.port,
                register(p, &resolved, None, PASS)
            )
        }
    };
    let lines: Vec<&str> = text.lines().collect();
    // which variants fit the quality limit (if none do, keep them all)
    let height_of = |l: &str| -> Option<u32> {
        let r = hls_attr(l, "RESOLUTION")?;
        let (w, h) = r.split_once('x')?;
        Some(crate::api::streams::quality_class(
            w.parse().ok()?,
            h.parse().ok()?,
        ))
    };
    let any_fits = max_height == 0
        || lines.iter().any(|l| {
            l.starts_with("#EXT-X-STREAM-INF")
                && height_of(l).map(|h| h <= max_height).unwrap_or(true)
        });
    let mut out = String::with_capacity(text.len());
    let mut skip_next_uri = false;
    let mut next_is_playlist = false;
    let mut pending_tag: Option<&str> = None;
    for line in lines {
        let t = line.trim();
        if t.is_empty() {
            continue;
        }
        if t.starts_with("#EXT-X-STREAM-INF") {
            pending_tag = None;
            if any_fits && max_height > 0 && height_of(t).map(|h| h > max_height).unwrap_or(false) {
                skip_next_uri = true;
                continue;
            }
            next_is_playlist = true;
            pending_tag = Some(t);
            continue;
        }
        if t.starts_with("#EXTINF") {
            pending_tag = Some(t);
            continue;
        }
        if !t.starts_with('#') {
            if skip_next_uri {
                skip_next_uri = false;
                pending_tag = None;
                continue;
            }
            let mapped = local(t, next_is_playlist);
            next_is_playlist = false;
            if !mapped.is_empty() {
                if let Some(tag) = pending_tag.take() {
                    out.push_str(tag);
                    out.push('\n');
                }
                out.push_str(&mapped);
                out.push('\n');
            } else {
                pending_tag = None;
            }
            continue;
        }
        if let Some(tag) = pending_tag.take() {
            out.push_str(tag);
            out.push('\n');
        }
        // tags carrying URIs: renditions / i-frame lists are playlists, EXT-X-MAP and keys are media
        if let Some((val_start, val_end)) = hls_attr_span(t, "URI") {
            let u = &t[val_start..val_end];
            let playlist =
                t.starts_with("#EXT-X-MEDIA") || t.starts_with("#EXT-X-I-FRAME-STREAM-INF");
            let mapped = local(u, playlist);
            if !mapped.is_empty() {
                out.push_str(&t[..val_start]);
                out.push_str(&mapped);
                out.push_str(&t[val_end..]);
                out.push('\n');
            }
            continue;
        }
        out.push_str(t);
        out.push('\n');
    }
    out
}

pub(crate) fn get_following_allowed_redirects(
    start_url: &str,
    headers: &[(&str, &str)],
) -> Result<ureq::http::Response<ureq::Body>, ()> {
    let mut cur = start_url.trim().to_string();
    if !is_allowed_media_url(&cur) {
        return Err(());
    }
    for hop in 0..=5 {
        let mut req = agent()
            .get(&cur)
            .header("User-Agent", crate::api::http::BROWSER_UA)
            .header("Accept-Encoding", "identity");
        for &(k, v) in headers {
            req = req.header(k, v);
        }
        let resp = req.call().map_err(|_| ())?;
        let st = resp.status().as_u16();
        if matches!(st, 301 | 302 | 303 | 307 | 308) {
            if hop == 5 {
                return Err(());
            }
            let loc = resp
                .headers()
                .get("location")
                .and_then(|v| v.to_str().ok())
                .ok_or(())?;
            let next = resolve_hls_url(&cur, loc);
            if !is_allowed_media_url(&next) {
                return Err(());
            }
            cur = next;
            continue;
        }
        return Ok(resp);
    }
    Err(())
}

fn serve_playlist(
    conn: &mut TcpStream,
    p: &Proxy,
    url: &str,
    max_height: u32,
    audio: Option<&str>,
    audio_only: bool,
    head_only: bool,
) -> std::io::Result<()> {
    let mut text = None;
    for attempt in 0..3u64 {
        if let Ok(mut r) = get_following_allowed_redirects(url, &[]) {
            let status = r.status().as_u16();
            if status < 400 {
                text = r
                    .body_mut()
                    .with_config()
                    .limit(16 << 20)
                    .read_to_string()
                    .ok();
                break;
            }
            if (400..500).contains(&status) && status != 429 {
                break;
            }
        }
        if attempt < 2 {
            std::thread::sleep(std::time::Duration::from_millis(300 * (attempt + 1)));
        }
    }
    let Some(text) = text else {
        conn.write_all(
            b"HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
        )?;
        return Ok(());
    };
    let body = if text.contains("#EXT-X-STREAM-INF") {
        rewrite_master(p, &text, max_height, audio, url, audio_only)
    } else {
        rewrite_playlist(p, &text, max_height, url)
    };
    let head = format!(
        "HTTP/1.1 200 OK\r\nContent-Type: application/vnd.apple.mpegurl\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
        body.len()
    );
    conn.write_all(head.as_bytes())?;
    if !head_only {
        conn.write_all(body.as_bytes())?;
    }
    conn.flush()
}

/// Plain pass-through (HLS segments): forwards the request and streams the reply.
fn serve_pass(
    conn: &mut TcpStream,
    url: &str,
    range: Option<ByteRange>,
    head_only: bool,
) -> std::io::Result<()> {
    let mut resp = None;
    let rg = match range {
        Some(ByteRange::FromTo(a, Some(b))) => Some(format!("bytes={a}-{b}")),
        Some(ByteRange::FromTo(a, None)) => Some(format!("bytes={a}-")),
        Some(ByteRange::Suffix(n)) => Some(format!("bytes=-{n}")),
        None => None,
    };
    let hdrs: Vec<(&str, &str)> = match rg.as_deref() {
        Some(v) => vec![("Range", v)],
        None => Vec::new(),
    };
    for attempt in 0..3u64 {
        match get_following_allowed_redirects(url, &hdrs) {
            Ok(r) if r.status().as_u16() < 400 => {
                resp = Some(r);
                break;
            }
            Ok(r) if (400..500).contains(&r.status().as_u16()) && r.status().as_u16() != 429 => {
                break;
            }
            _ if attempt < 2 => {
                std::thread::sleep(std::time::Duration::from_millis(300 * (attempt + 1)));
            }
            _ => {}
        }
    }
    let Some(r) = resp else {
        conn.write_all(
            b"HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
        )?;
        return Ok(());
    };
    let status = r.status().as_u16();
    let hdr = |k: &str| {
        r.headers()
            .get(k)
            .and_then(|v| v.to_str().ok())
            .map(sanitize_header_val)
            .filter(|s| !s.is_empty())
    };
    let mut head = format!(
        "HTTP/1.1 {status} {}\r\nContent-Type: {}\r\nConnection: close\r\n",
        if status == 206 {
            "Partial Content"
        } else {
            "OK"
        },
        hdr("content-type").unwrap_or_else(|| "application/octet-stream".into())
    );
    if hdr("content-encoding").is_none()
        && let Some(l) = hdr("content-length")
    {
        head.push_str(&format!("Content-Length: {l}\r\n"));
    }
    if let Some(ar) = hdr("accept-ranges") {
        head.push_str(&format!("Accept-Ranges: {ar}\r\n"));
    }
    if let Some(cr) = hdr("content-range") {
        head.push_str(&format!("Content-Range: {cr}\r\n"));
    }
    head.push_str("\r\n");
    conn.write_all(head.as_bytes())?;
    if head_only {
        return Ok(());
    }
    let mut body = r.into_body().into_reader();
    std::io::copy(&mut body, conn)?;
    conn.flush()
}

fn agent() -> ureq::Agent {
    static A: OnceLock<Mutex<Option<(bool, String, ureq::Agent)>>> = OnceLock::new();
    let ipv4 = crate::store::settings_snapshot().ipv4_only;
    let proxy = crate::store::proxy_setting().unwrap_or_default();
    let mut guard = A.get_or_init(|| Mutex::new(None)).lock();
    if let Some((cached_ipv4, cached_proxy, cached_agent)) = guard.as_ref()
        && *cached_ipv4 == ipv4
        && *cached_proxy == proxy
    {
        return cached_agent.clone();
    }
    let ip_family = if ipv4 {
        ureq::config::IpFamily::Ipv4Only
    } else {
        ureq::config::IpFamily::Any
    };
    let mut b = ureq::Agent::config_builder()
        .http_status_as_error(false)
        .https_only(true)
        .max_redirects(0)
        .ip_family(ip_family)
        .timeout_connect(Some(std::time::Duration::from_secs(10)))
        .timeout_recv_response(Some(std::time::Duration::from_secs(20)))
        .timeout_per_read(Some(std::time::Duration::from_secs(25)));
    // video data goes through the user's proxy too (HTTP or SOCKS)
    if !proxy.is_empty()
        && let Ok(parsed) = ureq::Proxy::new(&proxy)
    {
        b = b.proxy(Some(parsed));
    }
    let fresh = b.build().new_agent();
    *guard = Some((ipv4, proxy, fresh.clone()));
    fresh
}

/// Learns the total size with a 1-byte request when the API didn't provide it.
fn probe_len(url: &str) -> Option<u64> {
    let r = get_following_allowed_redirects(url, &[("Range", "bytes=0-0")]).ok()?;
    let st = r.status().as_u16();
    if st == 206 {
        let cr = r.headers().get("content-range")?.to_str().ok()?;
        let len: u64 = cr.rsplit('/').next()?.trim().parse().ok()?;
        return (len > 0).then_some(len);
    }
    if st == 200 {
        let cl = r.headers().get("content-length")?.to_str().ok()?;
        let len: u64 = cl.trim().parse().ok()?;
        return (len > 0).then_some(len);
    }
    None
}

fn read_line_limited<R: BufRead>(
    reader: &mut R,
    max_bytes: usize,
) -> std::io::Result<Option<String>> {
    let mut line = String::new();
    let n = reader
        .by_ref()
        .take((max_bytes + 1) as u64)
        .read_line(&mut line)?;
    if n == 0 {
        return Ok(None);
    }
    if line.len() > max_bytes {
        return Err(std::io::Error::new(
            std::io::ErrorKind::InvalidInput,
            "line exceeds maximum length",
        ));
    }
    Ok(Some(line))
}

fn serve(mut conn: TcpStream) -> std::io::Result<()> {
    conn.set_nodelay(true).ok();
    let _ = conn.set_read_timeout(Some(std::time::Duration::from_secs(10)));
    let _ = conn.set_write_timeout(Some(std::time::Duration::from_secs(30)));
    let mut reader = BufReader::new(conn.try_clone()?);
    let request_line = match read_line_limited(&mut reader, 8192) {
        Ok(Some(l)) => l,
        Ok(None) => return Ok(()),
        Err(e) if e.kind() == std::io::ErrorKind::InvalidInput => {
            conn.write_all(
                b"HTTP/1.1 414 URI Too Long\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
            )?;
            return Ok(());
        }
        Err(e) => return Err(e),
    };
    let mut range: Option<ByteRange> = None;
    let mut header_count = 0usize;
    loop {
        let line = match read_line_limited(&mut reader, 8192) {
            Ok(Some(l)) => l,
            Ok(None) => break,
            Err(e) if e.kind() == std::io::ErrorKind::InvalidInput => {
                conn.write_all(b"HTTP/1.1 431 Request Header Fields Too Large\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")?;
                return Ok(());
            }
            Err(e) => return Err(e),
        };
        if line == "\r\n" || line == "\n" {
            break;
        }
        header_count += 1;
        if header_count > 64 {
            conn.write_all(b"HTTP/1.1 431 Request Header Fields Too Large\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")?;
            return Ok(());
        }
        let lower = line.to_ascii_lowercase();
        if let Some(v) = lower.strip_prefix("range:") {
            range = parse_range_header(v);
        }
    }
    let mut parts = request_line.split_whitespace();
    let method = parts.next().unwrap_or("");
    let path = parts.next().unwrap_or("");
    if method != "GET" && method != "HEAD" {
        conn.write_all(
            b"HTTP/1.1 405 Method Not Allowed\r\nAllow: GET, HEAD\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
        )?;
        return Ok(());
    }
    let Some(p) = proxy() else { return Ok(()) };
    if crate::perf::on() {
        eprintln!("[proxy] {method} {path} range={range:?}");
    }
    let parse_id = |rest: &str| -> Option<u64> {
        rest.split('?')
            .next()?
            .trim_end_matches(".m3u8")
            .parse()
            .ok()
    };
    let lookup_typed = |rest: &str, expected_kind: &str| -> Option<String> {
        let id = parse_id(rest)?;
        let mut st = p.state.lock();
        st.tick += 1;
        let now_tick = st.tick;
        let entry = st.streams.get_mut(&id)?;
        if entry.mime != expected_kind {
            return None;
        }
        entry.last_used = now_tick;
        Some(entry.url.clone())
    };
    if let Some(rest) = path.strip_prefix("/h/") {
        let query = rest.split_once('?').map(|q| q.1).unwrap_or("");
        let param = |k: &str| {
            query
                .split('&')
                .find_map(|kv| kv.strip_prefix(k).and_then(|v| v.strip_prefix('=')))
        };
        let max = param("max").and_then(|m| m.parse().ok()).unwrap_or(0);
        let audio = param("audio").map(crate::api::http::urldecode);
        let audio_only = param("audio_only") == Some("1");
        return match lookup_typed(rest, HLS) {
            Some(url) => serve_playlist(
                &mut conn,
                p,
                &url,
                max,
                audio.as_deref(),
                audio_only,
                method == "HEAD",
            ),
            None => conn.write_all(
                b"HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
            ),
        };
    }
    if let Some(rest) = path.strip_prefix("/p/") {
        return match lookup_typed(rest, PASS) {
            Some(url) => serve_pass(&mut conn, &url, range, method == "HEAD"),
            None => conn.write_all(
                b"HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
            ),
        };
    }
    let id: Option<u64> = path.strip_prefix("/s/").and_then(|s| s.parse().ok());
    let entry = id.and_then(|id| {
        let mut st = p.state.lock();
        st.tick += 1;
        let now_tick = st.tick;
        let e = st.streams.get_mut(&id)?;
        if e.mime == HLS || e.mime == PASS {
            return None;
        }
        e.last_used = now_tick;
        Some((e.url.clone(), e.len, e.mime.clone()))
    });
    let Some((url, mut len, mime)) = entry else {
        conn.write_all(
            b"HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
        )?;
        return Ok(());
    };
    if len.is_none() {
        len = probe_len(&url);
        if let (Some(id), Some(l)) = (id, len) {
            let mut st = p.state.lock();
            if let Some(e) = st.streams.get_mut(&id) {
                e.len = Some(l);
            }
        }
    }
    let Some(total) = len else {
        conn.write_all(
            b"HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
        )?;
        return Ok(());
    };
    let Some((start, end)) = compute_byte_range(total, range) else {
        let h = format!(
            "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */{total}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        );
        conn.write_all(h.as_bytes())?;
        return Ok(());
    };
    let safe_mime = sanitize_header_val(&mime);
    let mime = if safe_mime.is_empty() {
        "application/octet-stream".to_string()
    } else {
        safe_mime
    };
    let body_len = end - start + 1;
    let head = if range.is_some() {
        format!(
            "HTTP/1.1 206 Partial Content\r\nContent-Type: {mime}\r\nAccept-Ranges: bytes\r\nContent-Range: bytes {start}-{end}/{total}\r\nContent-Length: {body_len}\r\nConnection: close\r\n\r\n"
        )
    } else {
        format!(
            "HTTP/1.1 200 OK\r\nContent-Type: {mime}\r\nAccept-Ranges: bytes\r\nContent-Length: {body_len}\r\nConnection: close\r\n\r\n"
        )
    };
    if method == "HEAD" {
        conn.write_all(head.as_bytes())?;
        return Ok(());
    }
    let mut head_sent = false;
    let mut pos = start;
    let mut first = true;
    let mut stalls = 0;
    let mut buf = vec![0u8; 64 * 1024];
    while pos <= end {
        let size = if first { FIRST_CHUNK } else { CHUNK };
        first = false;
        let chunk_end = pos.saturating_add(size - 1).min(end);
        let before = pos;
        let mut attempt = 0;
        let mut client_fail: Option<u16> = None;
        loop {
            let rg_header = format!("bytes={pos}-{chunk_end}");
            let resp = get_following_allowed_redirects(&url, &[("Range", rg_header.as_str())]);
            if crate::perf::on() {
                match &resp {
                    Ok(r) => eprintln!("[proxy] {pos}-{chunk_end} -> {}", r.status()),
                    Err(()) => eprintln!("[proxy] {pos}-{chunk_end} -> error"),
                }
            }
            match resp {
                Ok(r) if r.status().as_u16() == 206 || (pos == 0 && r.status().as_u16() == 200) => {
                    if !head_sent {
                        conn.write_all(head.as_bytes())?;
                        head_sent = true;
                    }
                    let mut body = r.into_body().into_reader();
                    while pos <= end {
                        let remain = (end - pos + 1).min(buf.len() as u64) as usize;
                        let n = match body.read(&mut buf[..remain]) {
                            Ok(n) => n,
                            Err(e) => {
                                if crate::perf::on() {
                                    eprintln!("[proxy] upstream read error at {pos}: {e}");
                                }
                                break;
                            }
                        };
                        if n == 0 {
                            break;
                        }
                        // a write error means mpv closed the connection (e.g. it seeked)
                        if let Err(e) = conn.write_all(&buf[..n]) {
                            if crate::perf::on() {
                                eprintln!("[proxy] client closed at {pos}: {e}");
                            }
                            return Err(e);
                        }
                        pos += n as u64;
                    }
                    break;
                }
                Ok(r)
                    if (400..500).contains(&r.status().as_u16()) && r.status().as_u16() != 429 =>
                {
                    if !head_sent {
                        client_fail = Some(r.status().as_u16());
                        break;
                    }
                    return Ok(());
                }
                _ if attempt < 3 => {
                    attempt += 1;
                    std::thread::sleep(std::time::Duration::from_millis(300 * attempt));
                }
                _ => {
                    if !head_sent {
                        conn.write_all(
                            b"HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
                        )?;
                    }
                    return Ok(());
                }
            }
        }
        if let Some(code) = client_fail {
            let h = format!(
                "HTTP/1.1 {code} Upstream Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
            );
            conn.write_all(h.as_bytes())?;
            return Ok(());
        }
        if pos > before {
            stalls = 0;
        } else if pos <= chunk_end {
            // upstream produced zero progress; retry a few times without spinning forever
            stalls += 1;
            if stalls > 5 {
                if !head_sent {
                    conn.write_all(
                        b"HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
                    )?;
                }
                return Ok(());
            }
        }
    }
    conn.flush()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn parse_hls_id(rest: &str) -> Option<u64> {
        rest.split('?')
            .next()?
            .trim_end_matches(".m3u8")
            .parse()
            .ok()
    }

    #[test]
    fn local_hls_appends_m3u8_and_parses_with_or_without_extension() {
        let u = local_hls(
            "https://manifest.googlevideo.com/api/manifest/hls_variant/example",
            1080,
            None,
            false,
        )
        .expect("allowed url");
        assert!(u.contains(".m3u8?max=1080"), "expected .m3u8 URL, got: {u}");
        let rest = u.split("/h/").nth(1).unwrap();
        let parsed = parse_hls_id(rest);
        assert!(parsed.is_some());
        assert_eq!(parse_hls_id("42?max=0"), Some(42));
        assert_eq!(parse_hls_id("42.m3u8?max=720&audio=en"), Some(42));
        assert!(local_hls("http://127.0.0.1:8080/evil.m3u8", 720, None, false).is_none());
        assert!(local_url("https://127.0.0.1/videoplayback", None, "video/mp4").is_none());
    }

    #[test]
    fn rewrite_master_auto_keeps_abr_ladder_and_fixed_pins_single_variant() {
        let p = Proxy {
            port: 45123,
            state: Mutex::new(ProxyState::new()),
        };
        let sample = "\
#EXTM3U
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a0\",NAME=\"English\",DEFAULT=YES,URI=\"https://manifest.googlevideo.com/a.m3u8\"
#EXT-X-STREAM-INF:BANDWIDTH=400000,RESOLUTION=640x360,CODECS=\"avc1.4d401e\",AUDIO=\"a0\"
https://manifest.googlevideo.com/360_avc.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=500000,RESOLUTION=640x360,CODECS=\"vp09.00.21.08\",AUDIO=\"a0\"
https://manifest.googlevideo.com/360_vp9.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=1500000,RESOLUTION=1280x720,CODECS=\"avc1.4d401f\",AUDIO=\"a0\"
https://manifest.googlevideo.com/720.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=3500000,RESOLUTION=1920x1080,CODECS=\"avc1.640028\",AUDIO=\"a0\"
https://manifest.googlevideo.com/1080.m3u8
";
        let base = "https://manifest.googlevideo.com/api/manifest/hls_variant/master.m3u8";
        let auto_out = rewrite_master(&p, sample, 0, None, base, false);
        assert_eq!(auto_out.matches("#EXT-X-STREAM-INF:").count(), 3);
        assert!(auto_out.contains("RESOLUTION=640x360"));
        assert!(auto_out.contains("RESOLUTION=1280x720"));
        assert!(auto_out.contains("RESOLUTION=1920x1080"));
        assert_eq!(auto_out.matches("http://127.0.0.1:45123/h/").count(), 4);

        let fixed_out = rewrite_master(&p, sample, 720, None, base, false);
        assert_eq!(fixed_out.matches("#EXT-X-STREAM-INF:").count(), 1);
        assert!(fixed_out.contains("RESOLUTION=1280x720"));
        assert!(!fixed_out.contains("RESOLUTION=1920x1080"));

        let audio_out = rewrite_master(&p, sample, 0, Some("English"), base, true);
        assert_eq!(audio_out.matches("#EXT-X-STREAM-INF:").count(), 1);
        assert!(!audio_out.contains("RESOLUTION=1920x1080"));
    }

    #[test]
    fn allowed_media_url_and_range_bounds_reject_ssrf_and_underflow() {
        assert!(is_allowed_media_url(
            "https://rr1---sn-a5mekn7k.googlevideo.com/videoplayback"
        ));
        assert!(is_allowed_media_url(
            "https://rr1---sn-a5mekn7k.googlevideo.com:443/videoplayback"
        ));
        assert!(!is_allowed_media_url(
            "https://rr1---sn-a5mekn7k.googlevideo.com:8080/videoplayback"
        ));
        assert!(!is_allowed_media_url(
            "https://.googlevideo.com/videoplayback"
        ));
        assert!(!is_allowed_media_url(
            "https://a..googlevideo.com/videoplayback"
        ));
        assert!(!is_allowed_media_url(
            "https://foo%20bar.googlevideo.com/videoplayback"
        ));
        assert!(!is_allowed_media_url(
            "http://127.0.0.1:8080/googlevideo.com"
        ));
        assert!(!is_allowed_media_url(
            "https://evil.example/?googlevideo.com"
        ));
        assert!(!is_allowed_media_url(
            "https://user@manifest.googlevideo.com/test"
        ));
        assert_eq!(
            sanitize_header_val("video/mp4\r\nX-Injected: 1"),
            "video/mp4X-Injected: 1"
        );
        assert_eq!(
            compute_byte_range(0, Some(ByteRange::FromTo(0, Some(10)))),
            None
        );
        assert_eq!(
            compute_byte_range(100, Some(ByteRange::FromTo(80, Some(20)))),
            None
        );
        assert_eq!(
            compute_byte_range(100, Some(ByteRange::FromTo(0, None))),
            Some((0, 99))
        );
        assert_eq!(
            compute_byte_range(100, Some(ByteRange::Suffix(25))),
            Some((75, 99))
        );
        assert_eq!(
            parse_range_header("bytes=-500"),
            Some(ByteRange::Suffix(500))
        );
        assert_eq!(parse_range_header("bytes=0-10, 20-30"), None);
        assert_eq!(parse_range_header("bytes=0-abc"), None);
    }

    #[test]
    fn rewrite_master_handles_x_uri_and_utf8_names_without_panic() {
        let p = Proxy {
            port: 45123,
            state: Mutex::new(ProxyState::new()),
        };
        let sample = "\
#EXTM3U
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a0\",X-URI=\"a\",NAME=\"日本語\",DEFAULT=YES,URI=\"https://manifest.googlevideo.com/audio.m3u8\"
#EXT-X-STREAM-INF:BANDWIDTH=1500000,RESOLUTION=1280x720,CODECS=\"avc1.4d401f\",AUDIO=\"a0\"
https://manifest.googlevideo.com/720.m3u8
";
        let out = rewrite_master(
            &p,
            sample,
            720,
            None,
            "https://manifest.googlevideo.com/master.m3u8",
            false,
        );
        assert!(
            out.contains("X-URI=\"a\",NAME=\"日本語\",DEFAULT=YES,URI=\"http://127.0.0.1:45123/h/")
        );
    }

    #[test]
    fn rewrite_playlist_resolves_protocol_relative_and_x_uri_safely() {
        let p = Proxy {
            port: 45123,
            state: Mutex::new(ProxyState::new()),
        };
        assert_eq!(
            resolve_hls_url(
                "https://manifest.googlevideo.com/api/manifest.m3u8",
                "//rr1.googlevideo.com/seg1.ts"
            ),
            "https://rr1.googlevideo.com/seg1.ts"
        );
        let pl = "#EXTM3U\n#EXT-X-MAP:X-URI=\"ignore\",URI=\"https://manifest.googlevideo.com/init.mp4\"\n#EXTINF:5.0,\nhttps://manifest.googlevideo.com/seg1.m4s\n";
        let out = rewrite_playlist(&p, pl, 0, "https://manifest.googlevideo.com/var.m3u8");
        assert!(out.contains("X-URI=\"ignore\",URI=\"http://127.0.0.1:45123/p/"));
        assert!(out.contains("http://127.0.0.1:45123/p/"));
    }

    #[test]
    fn register_deduplicates_and_evicts_pass_segments_before_playlists() {
        let p = Proxy {
            port: 45123,
            state: Mutex::new(ProxyState::new()),
        };
        let master_id = register(
            &p,
            "https://manifest.googlevideo.com/master.m3u8",
            None,
            HLS,
        );
        let master_id_again = register(
            &p,
            "https://manifest.googlevideo.com/master.m3u8",
            None,
            HLS,
        );
        assert_eq!(master_id, master_id_again);
        for i in 0..20_001 {
            register(
                &p,
                &format!("https://rr1.googlevideo.com/seg_{i}.ts"),
                None,
                PASS,
            );
        }
        let st = p.state.lock();
        assert!(st.streams.contains_key(&master_id));
        assert_eq!(st.streams.len(), 15_001);
    }

    #[test]
    fn read_line_limited_rejects_oversized_line_without_newline() {
        let raw = vec![b'A'; 128];
        let mut cursor = BufReader::new(std::io::Cursor::new(raw));
        let err = read_line_limited(&mut cursor, 64).unwrap_err();
        assert_eq!(err.kind(), std::io::ErrorKind::InvalidInput);
    }

    #[test]
    fn connection_slot_enforces_cap_and_releases_on_drop() {
        let count = AtomicUsize::new(0);
        let g1 = try_acquire_conn_slot(&count, 2).expect("slot 1");
        let g2 = try_acquire_conn_slot(&count, 2).expect("slot 2");
        assert!(try_acquire_conn_slot(&count, 2).is_none());
        assert_eq!(count.load(Ordering::Acquire), 2);
        drop(g1);
        let g3 = try_acquire_conn_slot(&count, 2).expect("slot freed after drop");
        assert!(try_acquire_conn_slot(&count, 2).is_none());
        drop((g2, g3));
        assert_eq!(count.load(Ordering::Acquire), 0);
    }
}
