//! Third-party services: SponsorBlock, DeArrow, Return YouTube Dislike, and RSS feeds.
use super::http;
use super::json::*;
use super::types::*;
use anyhow::Result;
use parking_lot::Mutex;
use serde_json::Value;
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::sync::OnceLock;

fn sha_prefix(id: &str) -> String {
    let h = Sha256::digest(id.as_bytes());
    h.iter().take(2).map(|b| format!("{b:02x}")).collect()
}

// ───────────────────────── SponsorBlock ─────────────────────────

pub const SB_CATEGORIES: &[(&str, &str, u32)] = &[
    ("sponsor", "Sponsor", 0x00d400),
    ("selfpromo", "Unpaid/Self Promotion", 0xffff00),
    ("interaction", "Interaction Reminder", 0xcc00ff),
    ("intro", "Intermission/Intro", 0x00ffff),
    ("outro", "Endcards/Credits", 0x0202ed),
    ("preview", "Preview/Recap", 0x008fd6),
    ("hook", "Hook/Greetings", 0x395699),
    ("music_offtopic", "Music: Non-Music", 0xff9900),
    ("filler", "Filler Tangent", 0x7300ff),
    ("poi_highlight", "Highlight", 0xff1684),
    ("exclusive_access", "Exclusive Access", 0x008a5c),
];

#[derive(Clone, Debug)]
pub struct Segment {
    pub category: String,
    pub action: String,
    pub start: f64,
    pub end: f64,
    pub uuid: String,
}

fn split_host_port(auth: &str) -> Option<(&str, Option<u16>)> {
    if auth.is_empty() || auth.contains('@') || auth.starts_with('[') {
        return None;
    }
    let (host, port) = match auth.split_once(':') {
        Some((h, p)) => {
            if h.is_empty() || p.is_empty() || !p.bytes().all(|b| b.is_ascii_digit()) {
                return None;
            }
            let parsed: u16 = p.parse().ok()?;
            if parsed == 0 {
                return None;
            }
            (h, Some(parsed))
        }
        None => (auth, None),
    };
    if host.is_empty() || host.contains(':') {
        return None;
    }
    Some((host, port))
}

fn is_disallowed_remote_ip(host: &str) -> bool {
    if let Ok(ip) = host.parse::<std::net::IpAddr>() {
        return match ip {
            std::net::IpAddr::V4(v4) => {
                v4.is_private()
                    || v4.is_loopback()
                    || v4.is_link_local()
                    || v4.is_unspecified()
                    || v4.is_broadcast()
                    || v4.is_multicast()
            }
            std::net::IpAddr::V6(v6) => {
                v6.is_loopback()
                    || v6.is_unspecified()
                    || v6.is_multicast()
                    || ((v6.segments()[0] & 0xfe00) == 0xfc00)
                    || ((v6.segments()[0] & 0xffc0) == 0xfe80)
            }
        };
    }
    false
}

fn is_safe_sb_server(server: &str) -> bool {
    let u = server.trim();
    if u.is_empty() || !u.bytes().all(|b| b.is_ascii_graphic() && b != b'\\') {
        return false;
    }
    if let Some(rest) = u.strip_prefix("https://") {
        let auth = rest.split(['/', '?', '#']).next().unwrap_or("");
        let Some((host, _port)) = split_host_port(auth) else {
            return false;
        };
        if host.eq_ignore_ascii_case("localhost") || is_disallowed_remote_ip(host) {
            return false;
        }
        return !host.starts_with('.') && !host.ends_with('.') && !host.contains("..");
    }
    if let Some(rest) = u.strip_prefix("http://") {
        let auth = rest.split(['/', '?', '#']).next().unwrap_or("");
        let Some((host, _port)) = split_host_port(auth) else {
            return false;
        };
        return host == "127.0.0.1" || host.eq_ignore_ascii_case("localhost");
    }
    false
}

pub fn sponsor_segments(
    video_id: &str,
    server: &str,
    categories: &[String],
) -> Result<Vec<Segment>> {
    if categories.is_empty() || !is_safe_sb_server(server) {
        return Ok(Vec::new());
    }
    let cats = serde_json::to_string(categories)?;
    let url = format!(
        "{}/api/skipSegments/{}?categories={}&actionTypes=%5B%22skip%22,%22mute%22,%22poi%22,%22full%22%5D",
        server.trim().trim_end_matches('/'),
        sha_prefix(video_id),
        http::urlencode(&cats)
    );
    let (status, v) = http::get_json_status_fast_no_redirect(&url)?;
    if status == 404 {
        return Ok(Vec::new());
    }
    if status >= 400 {
        anyhow::bail!("SponsorBlock HTTP {status}");
    }
    let mut out = Vec::new();
    for entry in v.as_array().into_iter().flatten() {
        if entry.get("videoID").and_then(Value::as_str) != Some(video_id) {
            continue;
        }
        for seg in entry
            .get("segments")
            .and_then(Value::as_array)
            .into_iter()
            .flatten()
        {
            let arr = seg.get("segment").and_then(Value::as_array);
            let (Some(a), Some(b)) = (
                arr.and_then(|a| a.first()).and_then(Value::as_f64),
                arr.and_then(|a| a.get(1)).and_then(Value::as_f64),
            ) else {
                continue;
            };
            if !a.is_finite() || !b.is_finite() || a < 0.0 || b < a {
                continue;
            }
            out.push(Segment {
                category: s(seg, "/category").unwrap_or_default(),
                action: s(seg, "/actionType").unwrap_or_else(|| "skip".into()),
                start: a,
                end: b,
                uuid: s(seg, "/UUID").unwrap_or_default(),
            });
        }
    }
    out.sort_by(|a, b| a.start.total_cmp(&b.start));
    Ok(out)
}

pub fn sponsor_category_color(cat: &str) -> u32 {
    SB_CATEGORIES
        .iter()
        .find(|c| c.0 == cat)
        .map(|c| c.2)
        .unwrap_or(0xaaaaaa)
}

pub fn sponsor_category_name(cat: &str) -> &'static str {
    SB_CATEGORIES
        .iter()
        .find(|c| c.0 == cat)
        .map(|c| c.1)
        .unwrap_or("Segment")
}

/// Report that a segment was skipped (helps SponsorBlock stats, like SmartTube does).
pub fn sponsor_viewed(server: &str, uuid: &str) {
    if !is_safe_sb_server(server) {
        return;
    }
    let url = format!(
        "{}/api/viewedVideoSponsorTime?UUID={}",
        server.trim().trim_end_matches('/'),
        http::urlencode(uuid)
    );
    let _ = http::post_json_fast_no_redirect(&url, &Value::Null, &[]);
}

// ───────────────────────── DeArrow ─────────────────────────

#[derive(Clone, Debug, Default)]
pub struct Branding {
    pub title: Option<String>,
    pub thumbnail_time: Option<f64>,
}

fn branding_cache() -> &'static Mutex<HashMap<String, Option<Branding>>> {
    static C: OnceLock<Mutex<HashMap<String, Option<Branding>>>> = OnceLock::new();
    C.get_or_init(Default::default)
}

pub fn branding_cached(video_id: &str) -> Option<Option<Branding>> {
    branding_cache().lock().get(video_id).cloned()
}

pub fn dearrow_branding(video_id: &str) -> Option<Branding> {
    if let Some(b) = branding_cached(video_id) {
        return b;
    }
    let url = format!(
        "https://sponsor.ajay.app/api/branding/{}",
        sha_prefix(video_id)
    );
    let (status, v) = match http::get_json_status_fast(&url) {
        Ok(pair) => pair,
        Err(_) => return None,
    };
    let (should_cache, res) = if status == 404 {
        (true, None)
    } else if (200..300).contains(&status) {
        let parsed = v.get(video_id).map(|e| {
            let title = e
                .get("titles")
                .and_then(Value::as_array)
                .and_then(|t| {
                    t.iter().find(|x| {
                        !x.get("original").and_then(Value::as_bool).unwrap_or(false)
                            && (x.get("locked").and_then(Value::as_bool).unwrap_or(false)
                                || x.get("votes").and_then(Value::as_i64).unwrap_or(0) >= 0)
                    })
                })
                .and_then(|x| x.get("title").and_then(Value::as_str))
                .map(|t| t.replace('>', "").trim().to_string());
            let thumbnail_time = e
                .get("thumbnails")
                .and_then(Value::as_array)
                .and_then(|t| {
                    t.iter()
                        .find(|x| !x.get("original").and_then(Value::as_bool).unwrap_or(false))
                })
                .and_then(|x| x.get("timestamp").and_then(Value::as_f64));
            Branding {
                title,
                thumbnail_time,
            }
        });
        (true, parsed)
    } else {
        (false, None)
    };
    if should_cache {
        let mut c = branding_cache().lock();
        // one entry per video ever shown; start over now and then so a long
        // session doesn't keep growing
        if c.len() > 4000 {
            c.clear();
        }
        c.insert(video_id.to_string(), res.clone());
    }
    res
}

pub fn dearrow_thumbnail_url(video_id: &str, time: f64) -> String {
    let safe_t = if time.is_finite() && time >= 0.0 {
        time
    } else {
        0.0
    };
    format!(
        "https://dearrow-thumb.ajay.app/api/v1/getThumbnail?videoID={}&time={safe_t}",
        http::urlencode(video_id)
    )
}

// ───────────────────────── Return YouTube Dislike ─────────────────────────

#[derive(Clone, Debug, Default)]
#[allow(dead_code)]
pub struct Votes {
    pub likes: u64,
    pub dislikes: u64,
    pub views: u64,
    pub rating: f64,
}

pub fn ryd_votes(video_id: &str) -> Result<Votes> {
    let url = format!(
        "https://returnyoutubedislikeapi.com/votes?videoId={}",
        http::urlencode(video_id)
    );
    let (status, v) = http::get_json_status_fast(&url)?;
    if status >= 400 {
        anyhow::bail!("RYD HTTP {status}");
    }
    Ok(Votes {
        likes: v.get("likes").and_then(Value::as_u64).unwrap_or(0),
        dislikes: v.get("dislikes").and_then(Value::as_u64).unwrap_or(0),
        views: v.get("viewCount").and_then(Value::as_u64).unwrap_or(0),
        rating: v.get("rating").and_then(Value::as_f64).unwrap_or(0.0),
    })
}

// ───────────────────────── RSS ─────────────────────────

/// Parses a channel Atom/RSS XML payload into `(channel_name, videos)`.
pub fn parse_channel_rss_xml(channel_id: &str, xml: &str) -> (String, Vec<VideoItem>) {
    let tag = |s: &str, t: &str| -> Option<String> {
        let open_needle = format!("<{t}");
        let close_needle = format!("</{t}>");
        let mut search_from = 0usize;
        while let Some(rel) = s[search_from..].find(&open_needle) {
            let start = search_from + rel;
            let after_name = &s[start + open_needle.len()..];
            let next_ch = after_name.chars().next();
            if matches!(
                next_ch,
                Some('>') | Some(' ') | Some('\t') | Some('\n') | Some('\r') | Some('/')
            ) {
                let after = &s[start..];
                let mut quote: Option<u8> = None;
                let mut open_end = None;
                for (i, b) in after.bytes().enumerate() {
                    match quote {
                        Some(q) if b == q => quote = None,
                        None if b == b'"' || b == b'\'' => quote = Some(b),
                        None if b == b'>' => {
                            open_end = Some(i + 1);
                            break;
                        }
                        _ => {}
                    }
                }
                let open_end = open_end?;
                if after[..open_end - 1].ends_with('/') {
                    return None;
                }
                let body = &after[open_end..];
                let close = body.find(&close_needle)?;
                return Some(unescape(&body[..close]));
            }
            search_from = start + open_needle.len();
        }
        None
    };
    let attr = |s: &str, t: &str, a: &str| -> Option<String> {
        let start = s.find(&format!("<{t} "))?;
        let after = &s[start..];
        let end = after.find('>')?;
        let el = &after[..end];
        let p = el.find(&format!("{a}=\""))? + a.len() + 2;
        let q = el[p..].find('"')?;
        Some(unescape(&el[p..p + q]))
    };
    let channel_name = xml
        .split("<entry>")
        .next()
        .and_then(|h| tag(h, "title"))
        .unwrap_or_default();
    let mut out = Vec::new();
    for entry in xml.split("<entry>").skip(1) {
        let Some(id) = tag(entry, "yt:videoId") else {
            continue;
        };
        let published = tag(entry, "published").and_then(|p| parse_iso8601(&p));
        let views = attr(entry, "media:statistics", "views").and_then(|v| v.parse::<u64>().ok());
        let link = attr(entry, "link", "href").unwrap_or_default();
        out.push(VideoItem {
            title: tag(entry, "title").unwrap_or_default(),
            channel_name: channel_name.clone(),
            channel_id: Some(channel_id.to_string()),
            thumbnail: format!("https://i.ytimg.com/vi/{id}/mqdefault.jpg"),
            views_text: views.map(|v| format!("{} views", compact_number(v))),
            published_text: published.map(relative_from_ts),
            published_ts: published,
            is_short: link.contains("/shorts/"),
            id,
            ..Default::default()
        });
    }
    (channel_name, out)
}

/// Fetches a channel's latest uploads via RSS (fast, light, 15 items).
pub fn channel_rss(channel_id: &str) -> Result<(String, Vec<VideoItem>)> {
    let url = format!(
        "https://www.youtube.com/feeds/videos.xml?channel_id={}",
        http::urlencode(channel_id)
    );
    let xml = http::get_text(&url)?;
    Ok(parse_channel_rss_xml(channel_id, &xml))
}

fn unescape(s: &str) -> String {
    s.replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
}

/// "2024-01-02T03:04:05+00:00" -> unix ts
pub fn parse_iso8601(s: &str) -> Option<i64> {
    chrono::DateTime::parse_from_rfc3339(s)
        .ok()
        .map(|d| d.timestamp())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parse_channel_rss_xml_handles_closing_tag_in_attr_and_prefix_collision() {
        let xml = r#"<feed><titleExtra>Ignore</titleExtra><title>Chan &amp; Co</title>
        <entry>
          <yt:videoId>dQw4w9WgXcQ</yt:videoId>
          <title data-hint="</title>">My &lt;Video&gt;</title>
          <published>2025-01-01T00:00:00+00:00</published>
          <link rel="alternate" href="https://www.youtube.com/shorts/dQw4w9WgXcQ"/>
          <media:statistics views="1234"/>
        </entry></feed>"#;
        let (chan, items) = parse_channel_rss_xml("UC123", xml);
        assert_eq!(chan, "Chan & Co");
        assert_eq!(items.len(), 1);
        assert_eq!(items[0].title, "My <Video>");
        assert!(items[0].is_short);
    }

    #[test]
    #[ignore]
    fn live_services() {
        let segs = sponsor_segments(
            "dQw4w9WgXcQ",
            "https://sponsor.ajay.app",
            &[
                "sponsor".into(),
                "intro".into(),
                "outro".into(),
                "music_offtopic".into(),
            ],
        )
        .unwrap();
        println!("segments {segs:?}");
        println!("branding {:?}", dearrow_branding("dQw4w9WgXcQ"));
        println!("votes {:?}", ryd_votes("dQw4w9WgXcQ").unwrap());
        let (name, vids) = channel_rss("UCsBjURrPoezykLs9EqgamOA").unwrap();
        println!("{name} {} {:?}", vids.len(), vids.first());
        assert!(!vids.is_empty());
    }
}

/// Votes on a SponsorBlock segment (1 = upvote, 0 = downvote) with the user's private ID.
pub fn sponsor_vote(server: &str, uuid: &str, user_id: &str, up: bool) -> Result<()> {
    anyhow::ensure!(is_safe_sb_server(server), "disallowed SponsorBlock server");
    let url = format!(
        "{}/api/voteOnSponsorTime?UUID={}&userID={}&type={}",
        server.trim().trim_end_matches('/'),
        super::http::urlencode(uuid),
        super::http::urlencode(user_id),
        if up { 1 } else { 0 }
    );
    let (status, _) = super::http::post_json_status_no_redirect(&url, &serde_json::json!({}), &[])?;
    if status >= 400 {
        anyhow::bail!("server answered {status}");
    }
    Ok(())
}

/// A new random SponsorBlock private user ID (36 alphanumerics, like the browser extension).
pub fn new_sb_user_id() -> String {
    use rand::Rng;
    const CHARS: &[u8] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    let mut rng = rand::rng();
    let mut out = String::with_capacity(36);
    for _ in 0..36 {
        out.push(CHARS[rng.random_range(0..CHARS.len())] as char);
    }
    out
}

/// A SponsorBlock contributor's public stats (`/api/userInfo`).
#[derive(Clone, Debug, Default)]
pub struct SbUserInfo {
    pub user_name: String,
    pub segments: u64,
    pub views: u64,
    pub minutes_saved: f64,
    pub reputation: f64,
    pub warnings: u64,
    pub vip: bool,
}

pub fn sponsor_user_info(server: &str, private_id: &str) -> Result<SbUserInfo> {
    anyhow::ensure!(is_safe_sb_server(server), "disallowed SponsorBlock server");
    let url = format!(
        "{}/api/userInfo?userID={}",
        server.trim().trim_end_matches('/'),
        http::urlencode(private_id)
    );
    let (status, v) = http::get_json_status_fast_no_redirect(&url)?;
    if status == 404 {
        // a fresh ID that never submitted anything
        return Ok(SbUserInfo::default());
    }
    if status >= 400 {
        anyhow::bail!("server answered {status}");
    }
    let num = |k: &str| v.get(k).and_then(|x| x.as_f64()).unwrap_or(0.0);
    let name = v
        .get("userName")
        .and_then(|x| x.as_str())
        .unwrap_or("")
        .to_string();
    let public = v.get("userID").and_then(|x| x.as_str()).unwrap_or("");
    Ok(SbUserInfo {
        // without a username set, the server echoes the public ID
        user_name: if name == public { String::new() } else { name },
        segments: num("segmentCount") as u64,
        views: num("viewCount") as u64,
        minutes_saved: num("minutesSaved"),
        reputation: num("reputation"),
        warnings: num("warnings") as u64,
        vip: v.get("vip").and_then(|x| x.as_bool()).unwrap_or(false),
    })
}

/// "3 days 4 hours", "5 hours 12 minutes", "42 minutes"
pub fn format_saved_minutes(m: f64) -> String {
    let total = m.max(0.0).round() as u64;
    let (d, h, min) = (total / 1440, (total % 1440) / 60, total % 60);
    let plural = |n: u64, w: &str| format!("{n} {w}{}", if n == 1 { "" } else { "s" });
    if d > 0 {
        format!("{} {}", plural(d, "day"), plural(h, "hour"))
    } else if h > 0 {
        format!("{} {}", plural(h, "hour"), plural(min, "minute"))
    } else {
        plural(min, "minute")
    }
}

/// 1234 -> "1.2K"
pub fn compact_count(n: u64) -> String {
    match n {
        0..=999 => n.to_string(),
        1_000..=999_999 => format!("{:.1}K", n as f64 / 1e3).replace(".0K", "K"),
        _ => format!("{:.1}M", n as f64 / 1e6).replace(".0M", "M"),
    }
}

#[cfg(test)]
mod security_tests {
    use super::*;

    #[test]
    fn safe_sb_server_blocks_userinfo_and_private_targets() {
        assert!(is_safe_sb_server("https://sponsor.ajay.app"));
        assert!(is_safe_sb_server("https://sponsor.ajay.app:443/"));
        assert!(is_safe_sb_server("http://localhost:8080"));
        assert!(is_safe_sb_server("http://127.0.0.1:9999"));
        assert!(!is_safe_sb_server("http://localhost:80@attacker.example"));
        assert!(!is_safe_sb_server("https://user@sponsor.ajay.app"));
        assert!(!is_safe_sb_server("http://sponsor.ajay.app"));
        assert!(!is_safe_sb_server("https://127.0.0.1/sb"));
        assert!(!is_safe_sb_server("https://192.168.1.10/sb"));
        assert!(!is_safe_sb_server("https://169.254.169.254/latest"));
        assert!(!is_safe_sb_server("https://sponsor.ajay.app:notaport"));
    }

    #[test]
    fn formatting_helpers_handle_boundaries() {
        assert_eq!(format_saved_minutes(-5.0), "0 minutes");
        assert_eq!(format_saved_minutes(61.0), "1 hour 1 minute");
        assert_eq!(format_saved_minutes(1500.0), "1 day 1 hour");
        assert_eq!(compact_count(999), "999");
        assert_eq!(compact_count(1000), "1K");
        assert_eq!(compact_count(1500), "1.5K");
        assert_eq!(compact_count(2_000_000), "2M");
    }
}
