//! Browser sign-in: the YouTube website's own session cookies.
//!
//! The TV sign-in can read the account (feeds, history, likes), but YouTube no
//! longer lets it play videos, so nothing watched through it reaches the account.
//! With the website's cookies the app reports playback the way youtube.com does:
//! the video lands in the account's watch history and the position you stopped at
//! is what other devices resume from.
//!
//! Signing in happens in a real browser (Edge, Chrome, Brave or Chromium) started
//! with its own empty profile. The app reads that profile's youtube.com cookies over
//! the browser's local debugging port once sign-in is done, then closes the browser
//! and deletes the profile. Nothing else from the user's browsers is read.
use super::http;
use anyhow::{Context, Result, anyhow};
use parking_lot::Mutex;
use serde_json::{Value, json};
use std::collections::BTreeMap;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, OnceLock, mpsc};
use std::time::{Duration, Instant};

const WEB_VERSION: &str = "2.20251120.01.00";
const ORIGIN: &str = "https://www.youtube.com";
const SIGN_IN_URL: &str = "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Ddesktop%26next%3Dhttps%253A%252F%252Fwww.youtube.com%252F";

#[derive(Default, Clone, serde::Serialize, serde::Deserialize)]
struct Session {
    cookies: BTreeMap<String, String>,
    account: Option<String>,
}

static SESSION_EXPIRED: AtomicBool = AtomicBool::new(false);

fn session() -> &'static Mutex<Option<Session>> {
    static S: OnceLock<Mutex<Option<Session>>> = OnceLock::new();
    S.get_or_init(|| {
        let s: Option<Session> =
            crate::store::kv_get("web_session").and_then(|s| serde_json::from_str(&s).ok());
        Mutex::new(s.filter(|s| has_login(&s.cookies)))
    })
}

fn save(s: &Option<Session>) {
    crate::store::kv_set(
        "web_session",
        &s.as_ref()
            .map(|s| serde_json::to_string(s).unwrap_or_default())
            .unwrap_or_default(),
    );
}

fn has_login(c: &BTreeMap<String, String>) -> bool {
    let has_papisid = c.contains_key("SAPISID")
        || c.contains_key("__Secure-3PAPISID")
        || c.contains_key("__Secure-1PAPISID");
    let has_sid = c.contains_key("SID")
        || c.contains_key("__Secure-3PSID")
        || c.contains_key("__Secure-1PSID");
    has_papisid && has_sid
}

/// Whether the browser sign-in is connected.
pub fn connected() -> bool {
    session().lock().is_some()
}

/// Whether the active browser session recently received an HTTP 401/403 from YouTube.
pub fn session_expired() -> bool {
    connected() && SESSION_EXPIRED.load(Ordering::Relaxed)
}

/// The account name the browser session belongs to.
pub fn account_name() -> Option<String> {
    session().lock().as_ref().and_then(|s| s.account.clone())
}

pub fn disconnect() {
    {
        let mut s = session().lock();
        *s = None;
        save(&s);
    }
    SESSION_EXPIRED.store(false, Ordering::Relaxed);
    crate::api::innertube::clear_cached_home_chips();
    let _ = reporter().lock().send(Event::Reset);
}

/// Stores a set of youtube.com cookies and checks they belong to a signed-in account
/// without overwriting any currently valid session until verification succeeds.
fn connect(cookies: BTreeMap<String, String>) -> Result<String> {
    if !has_login(&cookies) {
        return Err(anyhow!(
            "These cookies aren't from a signed-in YouTube session."
        ));
    }
    let name = fetch_account_name_with(&cookies)
        .map_err(|e| e.context("YouTube didn't accept the session"))?;
    let mut s = session().lock();
    *s = Some(Session {
        cookies,
        account: Some(name.clone()),
    });
    save(&s);
    SESSION_EXPIRED.store(false, Ordering::Relaxed);
    crate::api::innertube::clear_cached_home_chips();
    Ok(name)
}

fn format_cookie_header(c: &BTreeMap<String, String>) -> String {
    c.iter()
        .map(|(k, v)| format!("{k}={v}"))
        .collect::<Vec<_>>()
        .join("; ")
}

fn cookie_header() -> Option<String> {
    let s = session().lock();
    let s = s.as_ref()?;
    Some(format_cookie_header(&s.cookies))
}

fn sha1_hex(s: &str) -> String {
    use sha1::{Digest, Sha1};
    Sha1::digest(s.as_bytes())
        .iter()
        .map(|b| format!("{b:02x}"))
        .collect()
}

fn sapisid_auth_at(c: &BTreeMap<String, String>, ts: i64) -> Option<String> {
    let parts: Vec<String> = [
        ("SAPISIDHASH", "SAPISID"),
        ("SAPISID1PHASH", "__Secure-1PAPISID"),
        ("SAPISID3PHASH", "__Secure-3PAPISID"),
    ]
    .iter()
    .filter_map(|(scheme, name)| {
        let v = c.get(*name).or_else(|| {
            if *name == "SAPISID" {
                c.get("__Secure-3PAPISID")
                    .or_else(|| c.get("__Secure-1PAPISID"))
            } else {
                None
            }
        })?;
        Some(format!(
            "{scheme} {ts}_{}",
            sha1_hex(&format!("{ts} {v} {ORIGIN}"))
        ))
    })
    .collect();
    (!parts.is_empty()).then(|| parts.join(" "))
}

/// Generates `Authorization` headers for youtube.com API calls.
fn web_call_with(
    cookies: &BTreeMap<String, String>,
    endpoint: &str,
    mut body: Value,
) -> Result<(u16, Value)> {
    let cookie = format_cookie_header(cookies);
    let auth = sapisid_auth_at(cookies, chrono::Utc::now().timestamp())
        .ok_or_else(|| anyhow!("browser sign-in not connected"))?;
    let st = crate::store::settings_snapshot();
    body["context"] = json!({ "client": { "clientName": "WEB", "clientVersion": WEB_VERSION, "hl": st.language, "gl": st.region } });
    http::post_json_status_no_redirect(
        &format!("https://www.youtube.com/youtubei/v1/{endpoint}?prettyPrint=false"),
        &body,
        &[
            ("Cookie", &cookie),
            ("Authorization", &auth),
            ("Origin", ORIGIN),
            ("X-Origin", ORIGIN),
            ("Referer", "https://www.youtube.com/"),
            ("X-Goog-AuthUser", "0"),
            ("X-Youtube-Bootstrap-Logged-In", "true"),
            ("X-Youtube-Client-Name", "1"),
            ("X-Youtube-Client-Version", WEB_VERSION),
        ],
    )
}

/// A call to the YouTube website's API as the signed-in user.
pub fn web_call(endpoint: &str, body: Value) -> Result<Value> {
    let cookies = session()
        .lock()
        .as_ref()
        .map(|s| s.cookies.clone())
        .ok_or_else(|| anyhow!("browser sign-in not connected"))?;
    let (status, v) = web_call_with(&cookies, endpoint, body)?;
    if status == 401 || status == 403 {
        SESSION_EXPIRED.store(true, Ordering::Relaxed);
        return Err(anyhow!(
            "YouTube refused the browser session (HTTP {status}). Connect it again."
        ));
    }
    if status >= 400 {
        return Err(anyhow!("HTTP {status}"));
    }
    SESSION_EXPIRED.store(false, Ordering::Relaxed);
    Ok(v)
}

fn parse_account_name_from_menu(r: &Value) -> Result<String> {
    let header = crate::api::json::find(r, "activeAccountHeaderRenderer")
        .ok_or_else(|| anyhow!("not signed in"))?;
    let name = header
        .get("accountName")
        .map(crate::api::json::text)
        .filter(|s| !s.is_empty());
    let handle = header
        .get("channelHandle")
        .map(crate::api::json::text)
        .filter(|s| !s.is_empty());
    name.or(handle).ok_or_else(|| anyhow!("not signed in"))
}

fn fetch_account_name_with(cookies: &BTreeMap<String, String>) -> Result<String> {
    let (status, r) = web_call_with(cookies, "account/account_menu", json!({}))?;
    if status >= 400 {
        return Err(anyhow!("HTTP {status}"));
    }
    parse_account_name_from_menu(&r)
}

/// Regular videos of a page, without the Shorts shelf (its items carry no channel or length).
fn long_videos(p: crate::api::types::Page) -> crate::api::types::Page {
    use crate::api::types::Item;
    let mut seen = std::collections::HashSet::new();
    let cont = p.continuation;
    let raw_items = p.items;
    let mut filtered: Vec<Item> = raw_items
        .iter()
        .filter(|i| matches!(i, Item::Video(v) if !v.is_short && !v.channel_name.is_empty() && seen.insert(v.id.clone())))
        .cloned()
        .collect();
    if filtered.is_empty() {
        seen.clear();
        filtered = raw_items
            .into_iter()
            .filter(|i| matches!(i, Item::Video(v) if !v.is_short && seen.insert(v.id.clone())))
            .collect();
    }
    crate::api::types::Page {
        items: filtered,
        continuation: cont,
    }
}

/// The account's own home feed, the same one youtube.com shows, plus its personalized topic chips.
pub fn home_with_chips() -> Result<crate::api::types::HomeFeedPage> {
    let r = web_call("browse", json!({ "browseId": "FEwhat_to_watch" }))?;
    let chips = crate::api::innertube::extract_home_chips(&r);
    if !chips.is_empty() {
        crate::api::innertube::set_cached_home_chips("web", chips.clone());
    }
    let page = long_videos(crate::api::innertube::collect_items(&r));
    Ok(crate::api::types::HomeFeedPage { page, chips })
}

/// The account's own home feed, the same one youtube.com shows.
pub fn home() -> Result<crate::api::types::Page> {
    Ok(home_with_chips()?.page)
}

/// Authenticated browse for personalized Explore / Music / Hype / Gaming feeds.
pub fn browse(browse_id: &str, params: Option<&str>) -> Result<crate::api::types::Page> {
    let mut body = json!({ "browseId": browse_id });
    if let Some(p) = params {
        body["params"] = json!(p);
    }
    let r = web_call("browse", body)?;
    Ok(crate::api::innertube::collect_items(&r))
}

/// Loads one of the account's Home filter chips (e.g. Music, Hype, Gaming, Mixes) via cookies.
pub fn browse_chip(chip: &crate::api::types::HomeChip) -> Result<crate::api::types::Page> {
    if let Some(tok) = chip.continuation.as_deref() {
        return browse_continue(tok);
    }
    if let Some(bid) = chip.browse_id.as_deref() {
        return browse(bid, chip.params.as_deref());
    }
    Err(anyhow!("Missing chip browse target"))
}

/// Next page of a feed loaded with the browser session.
pub fn browse_continue(token: &str) -> Result<crate::api::types::Page> {
    let r = web_call("browse", json!({ "continuation": token }))?;
    Ok(long_videos(crate::api::innertube::collect_items(&r)))
}

// ───────────── sign-in through a browser ─────────────

/// Chromium-based browsers the sign-in can use, most likely first.
fn find_browser() -> Option<(String, PathBuf)> {
    #[cfg(windows)]
    {
        let pf = std::env::var("ProgramFiles").unwrap_or_else(|_| r"C:\Program Files".into());
        let pf86 =
            std::env::var("ProgramFiles(x86)").unwrap_or_else(|_| r"C:\Program Files (x86)".into());
        let local = std::env::var("LOCALAPPDATA").unwrap_or_default();
        let candidates = [
            (
                "Google Chrome",
                format!(r"{pf}\Google\Chrome\Application\chrome.exe"),
            ),
            (
                "Google Chrome",
                format!(r"{pf86}\Google\Chrome\Application\chrome.exe"),
            ),
            (
                "Google Chrome",
                format!(r"{local}\Google\Chrome\Application\chrome.exe"),
            ),
            (
                "Microsoft Edge",
                format!(r"{pf86}\Microsoft\Edge\Application\msedge.exe"),
            ),
            (
                "Microsoft Edge",
                format!(r"{pf}\Microsoft\Edge\Application\msedge.exe"),
            ),
            (
                "Brave",
                format!(r"{pf}\BraveSoftware\Brave-Browser\Application\brave.exe"),
            ),
            (
                "Brave",
                format!(r"{local}\BraveSoftware\Brave-Browser\Application\brave.exe"),
            ),
            (
                "Chromium",
                format!(r"{local}\Chromium\Application\chrome.exe"),
            ),
        ];
        candidates
            .into_iter()
            .map(|(n, p)| (n.to_string(), PathBuf::from(p)))
            .find(|(_, p)| p.is_file())
    }
    #[cfg(target_os = "macos")]
    {
        let home = std::env::var("HOME").unwrap_or_default();
        let mac_apps = [
            (
                "Google Chrome",
                "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
            ),
            (
                "Microsoft Edge",
                "/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge",
            ),
            (
                "Brave",
                "/Applications/Brave Browser.app/Contents/MacOS/Brave Browser",
            ),
            (
                "Chromium",
                "/Applications/Chromium.app/Contents/MacOS/Chromium",
            ),
            (
                "Vivaldi",
                "/Applications/Vivaldi.app/Contents/MacOS/Vivaldi",
            ),
        ];
        for (name, abs) in mac_apps {
            let p = PathBuf::from(abs);
            if p.is_file() {
                return Some((name.to_string(), p));
            }
            if !home.is_empty() {
                let user_p = PathBuf::from(format!("{home}{abs}"));
                if user_p.is_file() {
                    return Some((name.to_string(), user_p));
                }
            }
        }
    }
    #[cfg(not(windows))]
    {
        let names = [
            ("Google Chrome", "google-chrome"),
            ("Google Chrome", "google-chrome-stable"),
            ("Chromium", "chromium"),
            ("Chromium", "chromium-browser"),
            ("Brave", "brave-browser"),
            ("Brave", "brave"),
            ("Microsoft Edge", "microsoft-edge"),
            ("Microsoft Edge", "microsoft-edge-stable"),
            ("Vivaldi", "vivaldi"),
        ];
        let path = std::env::var_os("PATH")?;
        for (n, bin) in names {
            for dir in std::env::split_paths(&path) {
                let p = dir.join(bin);
                if p.is_file() {
                    return Some((n.to_string(), p));
                }
            }
        }
        None
    }
}

/// Name of the browser the sign-in will open, if there is one.
pub fn browser_name() -> Option<String> {
    find_browser().map(|(n, _)| n)
}

fn local_agent() -> ureq::Agent {
    ureq::Agent::config_builder()
        .timeout_global(Some(Duration::from_secs(5)))
        .http_status_as_error(false)
        .proxy(None)
        .build()
        .into()
}

/// Asks the browser for its cookies over the DevTools protocol.
fn cdp_cookies(port: u16) -> Result<Vec<Value>> {
    let mut resp = local_agent()
        .get(&format!("http://127.0.0.1:{port}/json/version"))
        .call()?;
    let v: Value = serde_json::from_str(&resp.body_mut().read_to_string()?)?;
    let ws = v
        .get("webSocketDebuggerUrl")
        .and_then(Value::as_str)
        .ok_or_else(|| anyhow!("no debugger url"))?
        .to_string();
    let stream = std::net::TcpStream::connect(("127.0.0.1", port))?;
    stream.set_read_timeout(Some(Duration::from_secs(5)))?;
    let (mut sock, _) =
        tungstenite::client(ws.as_str(), stream).map_err(|e| anyhow!("devtools: {e}"))?;
    sock.send(tungstenite::Message::text(
        json!({ "id": 1, "method": "Storage.getCookies" }).to_string(),
    ))?;
    loop {
        let msg = sock.read()?;
        if let tungstenite::Message::Text(t) = msg {
            let v: Value = serde_json::from_str(t.as_str())?;
            if v.get("id").and_then(Value::as_i64) == Some(1) {
                let _ = sock.close(None);
                return Ok(v
                    .pointer("/result/cookies")
                    .and_then(Value::as_array)
                    .cloned()
                    .unwrap_or_default());
            }
        }
    }
}

fn cdp_close(port: u16) {
    let Ok(mut resp) = local_agent()
        .get(&format!("http://127.0.0.1:{port}/json/version"))
        .call()
    else {
        return;
    };
    let Ok(v) =
        serde_json::from_str::<Value>(&resp.body_mut().read_to_string().unwrap_or_default())
    else {
        return;
    };
    let Some(ws) = v.get("webSocketDebuggerUrl").and_then(Value::as_str) else {
        return;
    };
    let Ok(stream) = std::net::TcpStream::connect(("127.0.0.1", port)) else {
        return;
    };
    if let Ok((mut sock, _)) = tungstenite::client(ws, stream) {
        let _ = sock.send(tungstenite::Message::text(
            json!({ "id": 2, "method": "Browser.close" }).to_string(),
        ));
        let _ = sock.flush();
    }
}

fn youtube_cookies(list: &[Value]) -> BTreeMap<String, String> {
    let mut out = BTreeMap::new();
    for c in list {
        let domain = c.get("domain").and_then(Value::as_str).unwrap_or("");
        if !(domain == "youtube.com" || domain.ends_with(".youtube.com")) {
            continue;
        }
        if let (Some(n), Some(v)) = (
            c.get("name").and_then(Value::as_str),
            c.get("value").and_then(Value::as_str),
        ) {
            out.insert(n.to_string(), v.to_string());
        }
    }
    out
}

/// Opens a browser window for the user to sign in to YouTube and waits until they
/// have. Returns the account name. `cancel` stops waiting and closes the browser.
pub fn browser_sign_in(cancel: Arc<AtomicBool>) -> Result<String> {
    let (_, exe) = find_browser().ok_or_else(|| {
        anyhow!("No supported browser found. Install Google Chrome, Microsoft Edge, Brave or Chromium, or import a cookies.txt file instead.")
    })?;
    let profile = crate::store::data_dir().join("signin-browser");
    let _ = std::fs::remove_dir_all(&profile);
    std::fs::create_dir_all(&profile)?;
    let port = std::net::TcpListener::bind(("127.0.0.1", 0))?
        .local_addr()?
        .port();
    let mut cmd = std::process::Command::new(&exe);
    cmd.arg(format!("--user-data-dir={}", profile.display()))
        .arg(format!("--remote-debugging-port={port}"))
        .arg("--remote-allow-origins=http://127.0.0.1")
        .args([
            "--no-first-run",
            "--no-default-browser-check",
            "--disable-sync",
            "--new-window",
        ])
        .arg(SIGN_IN_URL);
    if let Some(p) = crate::store::proxy_setting() {
        cmd.arg(format!("--proxy-server={p}"));
    }
    let mut child = cmd.spawn().context("couldn't start the browser")?;
    let started = Instant::now();
    let result = loop {
        std::thread::sleep(Duration::from_millis(1500));
        if cancel.load(Ordering::Relaxed) {
            break Err(anyhow!("cancelled"));
        }
        if let Ok(Some(_)) = child.try_wait() {
            // the user closed the window; the browser may have handed off to an
            // already running copy, but with our own profile that doesn't happen
            break Err(anyhow!("The browser was closed before sign-in finished."));
        }
        if started.elapsed() > Duration::from_secs(20 * 60) {
            break Err(anyhow!("Sign-in timed out."));
        }
        let Ok(list) = cdp_cookies(port) else {
            continue;
        };
        let cookies = youtube_cookies(&list);
        if has_login(&cookies) && cookies.contains_key("LOGIN_INFO") {
            break Ok(cookies);
        }
    };
    cdp_close(port);
    for _ in 0..20 {
        if let Ok(Some(_)) = child.try_wait() {
            break;
        }
        std::thread::sleep(Duration::from_millis(250));
    }
    let _ = child.kill();
    let _ = child.wait();
    for _ in 0..8 {
        if std::fs::remove_dir_all(&profile).is_ok() || !profile.exists() {
            break;
        }
        std::thread::sleep(Duration::from_millis(500));
    }
    connect(result?)
}

/// Reads a Netscape-format cookies.txt (as saved by "Get cookies.txt" style
/// browser extensions) and connects with its youtube.com cookies.
pub fn import_cookies_txt(path: &std::path::Path) -> Result<String> {
    let text = std::fs::read_to_string(path)?;
    import_cookies_text(&text)
}

fn is_valid_cookie_token(s: &str, is_name: bool) -> bool {
    !s.is_empty()
        && s.bytes()
            .all(|b| b > 0x20 && b != 0x7f && b != b';' && (!is_name || b != b'='))
}

fn is_valid_cookie_value(s: &str) -> bool {
    !s.is_empty() && s.bytes().all(|b| b >= 0x20 && b != 0x7f && b != b';')
}

/// Parses Netscape cookies.txt text directly and connects with youtube.com cookies.
pub fn import_cookies_text(text: &str) -> Result<String> {
    let cookies = parse_netscape_cookies(text, crate::api::json::now().max(0) as u64);
    if cookies.is_empty() {
        return Err(anyhow!("No youtube.com cookies in that file."));
    }
    connect(cookies)
}

fn parse_netscape_cookies(text: &str, now_secs: u64) -> BTreeMap<String, String> {
    let mut root_cookies = BTreeMap::new();
    let mut sub_cookies = BTreeMap::new();
    for line in text.lines() {
        let line = line.strip_prefix("#HttpOnly_").unwrap_or(line);
        if line.starts_with('#') || line.trim().is_empty() {
            continue;
        }
        let f: Vec<&str> = line.split('\t').collect();
        if f.len() < 7 {
            continue;
        }
        let domain = f[0].trim().trim_start_matches('.').to_ascii_lowercase();
        if domain != "youtube.com" && !domain.ends_with(".youtube.com") {
            continue;
        }
        if let Ok(exp) = f[4].trim().parse::<u64>()
            && exp > 0
            && exp < now_secs
        {
            continue;
        }
        let name = f[5].trim();
        let val = f[6].trim_end_matches('\r').trim();
        if !is_valid_cookie_token(name, true) || !is_valid_cookie_value(val) {
            continue;
        }
        if f[2].trim() == "/" {
            root_cookies.insert(name.to_string(), val.to_string());
        } else {
            sub_cookies.insert(name.to_string(), val.to_string());
        }
    }
    sub_cookies.extend(root_cookies);
    sub_cookies
}

/// Connects using a raw `Cookie` header string (e.g. from Android WebView CookieManager).
pub fn connect_cookie_header(cookie_header: &str) -> Result<String> {
    let cookies = parse_cookie_header(cookie_header);
    if cookies.is_empty() {
        return Err(anyhow!("No cookies found."));
    }
    connect(cookies)
}

fn parse_cookie_header(header: &str) -> BTreeMap<String, String> {
    let mut cookies = BTreeMap::new();
    if header.bytes().any(|b| b == b'\r' || b == b'\n') {
        return cookies;
    }
    for pair in header.split(';') {
        let Some((k, v)) = pair.trim().split_once('=') else {
            continue;
        };
        let key = k.trim();
        let val = v.trim();
        if is_valid_cookie_token(key, true) && is_valid_cookie_value(val) {
            cookies.insert(key.to_string(), val.to_string());
        }
    }
    cookies
}

// ───────────── reporting what is watched ─────────────

fn sts() -> Option<u64> {
    static STS: Mutex<Option<(u64, Instant)>> = Mutex::new(None);
    if let Some((v, at)) = *STS.lock()
        && at.elapsed() < Duration::from_secs(6 * 3600)
    {
        return Some(v);
    }
    let api =
        String::from_utf8(http::get_bytes("https://www.youtube.com/iframe_api", &[]).ok()?).ok()?;
    let id: String = api
        .split("/s/player/")
        .nth(1)
        .or_else(|| api.split(r"player\/").nth(1))?
        .chars()
        .take_while(|c| c.is_ascii_hexdigit())
        .collect();
    let js = String::from_utf8(
        http::get_bytes(
            &format!("https://www.youtube.com/s/player/{id}/player_ias.vflset/en_US/base.js"),
            &[],
        )
        .ok()?,
    )
    .ok()?;
    let v: u64 = ["signatureTimestamp:", "sts:"].iter().find_map(|k| {
        js.split(k).nth(1).and_then(|t| {
            t.chars()
                .take_while(|c| c.is_ascii_digit())
                .collect::<String>()
                .parse()
                .ok()
        })
    })?;
    *STS.lock() = Some((v, Instant::now()));
    Some(v)
}

struct Watch {
    id: String,
    playback: String,
    watchtime: String,
    cpn: String,
    len: f64,
    started: Instant,
    last_ping: Instant,
    last_cmt: f64,
    pings: u32,
    playing: bool,
}

impl Watch {
    fn begin(id: &str, len: f64, initial_pos: f64) -> Result<Self> {
        let safe_len = if len.is_finite() && len > 0.0 {
            len
        } else {
            0.0
        };
        let safe_init = if initial_pos.is_finite() && initial_pos > 0.0 {
            initial_pos
        } else {
            0.0
        };
        let mut body = json!({ "videoId": id, "racyCheckOk": true, "contentCheckOk": true });
        if let Some(sts) = sts() {
            body["playbackContext"] = json!({ "contentPlaybackContext": { "signatureTimestamp": sts, "html5Preference": "HTML5_PREF_WANTS" } });
        }
        let r = web_call("player", body)?;
        let url = |k: &str| {
            r.pointer(&format!("/playbackTracking/{k}/baseUrl"))
                .and_then(Value::as_str)
                .map(str::to_string)
        };
        let playback =
            url("videostatsPlaybackUrl").ok_or_else(|| anyhow!("no playback tracking"))?;
        let watchtime =
            url("videostatsWatchtimeUrl").ok_or_else(|| anyhow!("no watchtime tracking"))?;
        let len = r
            .pointer("/videoDetails/lengthSeconds")
            .and_then(Value::as_str)
            .and_then(|s| s.parse().ok())
            .filter(|l: &f64| l.is_finite() && *l > 0.0)
            .unwrap_or(safe_len);
        let cpn: String = {
            use rand::Rng;
            const A: &[u8] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
            let mut rng = rand::rng();
            (0..16)
                .map(|_| A[rng.random_range(0..A.len())] as char)
                .collect()
        };
        let w = Watch {
            id: id.to_string(),
            playback,
            watchtime,
            cpn,
            len,
            started: Instant::now(),
            last_ping: Instant::now(),
            last_cmt: safe_init,
            pings: 0,
            playing: true,
        };
        w.get(
            &w.playback,
            &[
                ("cmt", format!("{safe_init:.3}")),
                ("rtn", "0".into()),
                ("state", "playing".into()),
            ],
        )?;
        Ok(w)
    }

    /// Sends a stats ping: the base URL from the player response with the fields
    /// youtube.com's own player adds. Fields already in the base URL are replaced,
    /// never repeated.
    fn get(&self, base: &str, fields: &[(&str, String)]) -> Result<()> {
        // the ping carries the sign-in cookies: only ever to YouTube itself
        if !is_youtube_https(base) {
            return Err(anyhow!("unexpected stats host"));
        }
        let rt = self.started.elapsed().as_secs_f64();
        let mut add: Vec<(&str, String)> = vec![
            ("ver", "2".into()),
            ("cpn", self.cpn.clone()),
            ("c", "WEB".into()),
            ("cver", WEB_VERSION.into()),
            ("cplayer", "UNIPLAYER".into()),
            ("cbr", "Chrome".into()),
            ("cbrver", "140.0.0.0".into()),
            ("cos", "Windows".into()),
            ("cosver", "10.0".into()),
            ("cplatform", "DESKTOP".into()),
            ("fs", "0".into()),
            ("volume", "100".into()),
            ("muted", "0".into()),
            ("lact", "1200".into()),
            ("len", format!("{:.3}", self.len)),
            ("rt", format!("{rt:.3}")),
        ];
        add.extend(fields.iter().cloned());
        let (path, query) = base.split_once('?').unwrap_or((base, ""));
        let mut pairs: Vec<(String, String)> = query
            .split('&')
            .filter(|kv| !kv.is_empty())
            .map(|kv| {
                let (k, v) = kv.split_once('=').unwrap_or((kv, ""));
                (k.to_string(), v.to_string())
            })
            .collect();
        for (k, v) in add {
            match pairs.iter_mut().find(|(pk, _)| pk == k) {
                Some(p) => p.1 = v,
                None => pairs.push((k.to_string(), v)),
            }
        }
        let url = format!(
            "{path}?{}",
            pairs
                .iter()
                .map(|(k, v)| format!("{k}={v}"))
                .collect::<Vec<_>>()
                .join("&")
        );
        let cookie = cookie_header().ok_or_else(|| anyhow!("browser sign-in not connected"))?;
        let referer = format!("https://www.youtube.com/watch?v={}", self.id);
        http::get_bytes_no_redirect(
            &url,
            &[
                ("Cookie", &cookie),
                ("Referer", &referer),
                ("Origin", ORIGIN),
            ],
        )?;
        Ok(())
    }

    /// Reports the stretch watched since the last report, ending at `cmt`.
    fn report(&mut self, cmt: f64, playing: bool, last: bool) {
        let st = if cmt >= self.last_cmt && cmt - self.last_cmt < 120.0 {
            self.last_cmt
        } else {
            cmt
        };
        let rtn = self.started.elapsed().as_secs_f64();
        let mut fields = vec![
            ("cmt", format!("{cmt:.3}")),
            ("st", format!("{st:.3}")),
            ("et", format!("{cmt:.3}")),
            (
                "state",
                if playing { "playing" } else { "paused" }.to_string(),
            ),
            ("rtn", format!("{:.0}", rtn.max(1.0))),
            ("rti", format!("{:.0}", rtn.max(1.0))),
            ("idpj", "-1".into()),
            ("ldpj", "-1".into()),
        ];
        if last {
            fields.push(("final", "1".into()));
        }
        if let Err(e) = self.get(&self.watchtime, &fields) {
            let msg = e.to_string();
            if msg.contains("HTTP 401") || msg.contains("HTTP 403") {
                SESSION_EXPIRED.store(true, Ordering::Relaxed);
            }
            if cfg!(test) {
                eprintln!("watchtime ping failed: {e}");
            }
        }
        self.last_cmt = cmt;
        self.last_ping = Instant::now();
        self.pings += 1;
        self.playing = playing;
    }

    /// youtube.com reports at 10, 20 and 30 seconds, then every 40 seconds.
    fn due(&self) -> bool {
        let every = if self.pings < 3 { 10 } else { 40 };
        self.last_ping.elapsed() >= Duration::from_secs(every)
    }
}

enum Event {
    Start {
        id: String,
        len: f64,
        initial_pos: f64,
    },
    Progress {
        id: String,
        t: f64,
        playing: bool,
    },
    Stop {
        id: String,
        t: f64,
    },
    FlushStop {
        id: String,
        t: f64,
        ack: mpsc::Sender<()>,
    },
    Reset,
}

fn reporter() -> &'static Mutex<mpsc::Sender<Event>> {
    static TX: OnceLock<Mutex<mpsc::Sender<Event>>> = OnceLock::new();
    TX.get_or_init(|| {
        let (tx, rx) = mpsc::channel::<Event>();
        std::thread::Builder::new()
            .name("watch-report".into())
            .spawn(move || {
                let mut cur: Option<Watch> = None;
                while let Ok(ev) = rx.recv() {
                    match ev {
                        Event::Start {
                            id,
                            len,
                            initial_pos,
                        } => {
                            if let Some(mut w) = cur.take() {
                                let t = w.last_cmt;
                                w.report(t, false, true);
                            }
                            cur = Watch::begin(&id, len, initial_pos).ok();
                        }
                        Event::Progress { id, t, playing } => {
                            let safe_t = if t.is_finite() { t.max(0.0) } else { 0.0 };
                            if let Some(w) = cur.as_mut().filter(|w| w.id == id)
                                && (w.due() || playing != w.playing)
                            {
                                w.report(safe_t, playing, false);
                            }
                        }
                        Event::Stop { id, t } => {
                            let safe_t = if t.is_finite() { t.max(0.0) } else { 0.0 };
                            if let Some(mut w) = cur.take() {
                                if w.id == id {
                                    w.report(safe_t, false, true);
                                } else {
                                    cur = Some(w);
                                }
                            }
                        }
                        Event::FlushStop { id, t, ack } => {
                            let safe_t = if t.is_finite() { t.max(0.0) } else { 0.0 };
                            if let Some(mut w) = cur.take() {
                                if id.is_empty() || w.id == id {
                                    w.report(safe_t, false, true);
                                } else {
                                    cur = Some(w);
                                }
                            }
                            let _ = ack.send(());
                        }
                        Event::Reset => {
                            cur = None;
                        }
                    }
                }
            })
            .ok();
        Mutex::new(tx)
    })
}

/// A video started playing (from `0.0`).
pub fn report_start(id: &str, len: f64) {
    report_start_at(id, len, 0.0);
}

/// A video started playing at `initial_pos` seconds.
pub fn report_start_at(id: &str, len: f64, initial_pos: f64) {
    if connected()
        && !crate::store::incognito()
        && crate::store::settings_snapshot().history_enabled
    {
        let _ = reporter().lock().send(Event::Start {
            id: id.to_string(),
            len: if len.is_finite() { len.max(0.0) } else { 0.0 },
            initial_pos: if initial_pos.is_finite() {
                initial_pos.max(0.0)
            } else {
                0.0
            },
        });
    }
}

/// Playback position update; cheap to call often.
pub fn report_progress(id: &str, t: f64, playing: bool) {
    if connected()
        && !crate::store::incognito()
        && crate::store::settings_snapshot().history_enabled
    {
        let _ = reporter().lock().send(Event::Progress {
            id: id.to_string(),
            t: if t.is_finite() { t.max(0.0) } else { 0.0 },
            playing,
        });
    }
}

/// The video was closed or replaced at position `t`.
pub fn report_stop(id: &str, t: f64) {
    if connected()
        && !crate::store::incognito()
        && crate::store::settings_snapshot().history_enabled
    {
        let _ = reporter().lock().send(Event::Stop {
            id: id.to_string(),
            t: if t.is_finite() { t.max(0.0) } else { 0.0 },
        });
    }
}

/// Synchronously flushes a final stop report during shutdown (best effort, bounded timeout).
pub fn flush_stop(id: &str, t: f64) {
    if connected()
        && !crate::store::incognito()
        && crate::store::settings_snapshot().history_enabled
    {
        let (ack_tx, ack_rx) = mpsc::channel();
        if reporter()
            .lock()
            .send(Event::FlushStop {
                id: id.to_string(),
                t: if t.is_finite() { t.max(0.0) } else { 0.0 },
                ack: ack_tx,
            })
            .is_ok()
        {
            let _ = ack_rx.recv_timeout(Duration::from_millis(800));
        }
    }
}

/// Clears any pending active watch-report tracking state (e.g. when incognito turns on).
pub fn reset_reporter() {
    let _ = reporter().lock().send(Event::Reset);
}

/// `https://youtube.com/...` or `https://<subdomain>.youtube.com/...`, strictly validated.
fn is_youtube_https(url: &str) -> bool {
    let trimmed = url.trim();
    if trimmed != url
        || trimmed
            .bytes()
            .any(|b| b.is_ascii_control() || b == b'\\' || b == b' ')
    {
        return false;
    }
    let Some(rest) = trimmed.strip_prefix("https://") else {
        return false;
    };
    let host = rest.split(['/', '?', '#']).next().unwrap_or("");
    if host.is_empty()
        || host.contains(['@', ':', '\\'])
        || host.starts_with('.')
        || host.ends_with('.')
        || host.contains("..")
        || !host
            .bytes()
            .all(|b| matches!(b, b'a'..=b'z' | b'0'..=b'9' | b'.' | b'-'))
    {
        return false;
    }
    host == "youtube.com" || host.ends_with(".youtube.com")
}

#[cfg(test)]
mod host_tests {
    use super::is_youtube_https;
    use std::collections::BTreeMap;

    #[::core::prelude::v1::test]
    fn only_youtube() {
        assert!(is_youtube_https(
            "https://s.youtube.com/api/stats/playback?x=1"
        ));
        assert!(is_youtube_https(
            "https://www.youtube.com/api/stats/watchtime"
        ));
        assert!(is_youtube_https("https://youtube.com/api/stats/playback"));
        assert!(!is_youtube_https("http://s.youtube.com/api"));
        assert!(!is_youtube_https("https://youtube.com.evil.example/api"));
        assert!(!is_youtube_https(
            "https://www.youtube.com@evil.example/api"
        ));
        assert!(!is_youtube_https("https://evil.com\\.youtube.com/api"));
        assert!(!is_youtube_https("https://.youtube.com/api"));
        assert!(!is_youtube_https("https://a..youtube.com/api"));
        assert!(!is_youtube_https("https://s.youtube.com:8443/api"));
        assert!(!is_youtube_https("https://evilyoutube.com/api"));
    }

    #[test]
    fn cookie_parsers_validate_header_and_netscape_inputs() {
        let parsed = super::parse_cookie_header("SAPISID=abc=123; SID=xyz; empty=; invalid");
        assert_eq!(parsed.get("SAPISID").map(String::as_str), Some("abc=123"));
        assert_eq!(parsed.get("SID").map(String::as_str), Some("xyz"));
        assert!(!parsed.contains_key("empty"));

        // Rejects CRLF injection and control characters
        assert!(super::parse_cookie_header("SAPISID=abc\r\nEvil: 1; SID=xyz").is_empty());

        // Accepts 1P cookies as well as 3P cookies
        let mut p1 = BTreeMap::new();
        p1.insert("__Secure-1PAPISID".into(), "a1".into());
        p1.insert("__Secure-1PSID".into(), "s1".into());
        assert!(super::has_login(&p1));
        let auth = super::sapisid_auth_at(&p1, 1_700_000_000).expect("1P auth header");
        assert!(auth.contains("SAPISIDHASH 1700000000_"));
        assert!(auth.contains("SAPISID1PHASH 1700000000_"));

        // Netscape parser: case-insensitive host, expiry filtering, root path priority
        let netscape = "\
#HttpOnly_.YouTube.COM\tTRUE\t/\tTRUE\t0\t__Secure-1PSID\troot_sid\n\
.youtube.com\tTRUE\t/watch\tTRUE\t0\tSAPISID\tsubpath_sapi\n\
.youtube.com\tTRUE\t/\tTRUE\t0\tSAPISID\troot_sapi\n\
.youtube.com\tTRUE\t/\tTRUE\t1000\tEXPIRED\tdead\n\
.evilyoutube.com\tTRUE\t/\tTRUE\t0\tEVIL\tbad\n";
        let ns_map = super::parse_netscape_cookies(netscape, 2_000);
        assert_eq!(
            ns_map.get("__Secure-1PSID").map(String::as_str),
            Some("root_sid")
        );
        assert_eq!(ns_map.get("SAPISID").map(String::as_str), Some("root_sapi"));
        assert!(!ns_map.contains_key("EXPIRED"));
        assert!(!ns_map.contains_key("EVIL"));

        let err_hdr = super::connect_cookie_header("PREF=tz=UTC; VISITOR_INFO1_LIVE=foo")
            .unwrap_err()
            .to_string();
        assert!(err_hdr.contains("signed-in YouTube session"));

        let err_txt = super::import_cookies_text(".youtube.com\tTRUE\t/\tTRUE\t0\tPREF\ttz=UTC\n")
            .unwrap_err()
            .to_string();
        assert!(err_txt.contains("signed-in YouTube session"));
    }

    #[test]
    fn failed_connect_does_not_overwrite_existing_session() {
        let mut s = super::session().lock();
        let prev = s.clone();
        let mut cookies = BTreeMap::new();
        cookies.insert("SAPISID".into(), "good_sapi".into());
        cookies.insert("SID".into(), "good_sid".into());
        *s = Some(super::Session {
            cookies,
            account: Some("Existing Account".into()),
        });
        drop(s);

        let err = super::connect_cookie_header("PREF=tz=UTC").unwrap_err();
        assert!(err.to_string().contains("signed-in YouTube session"));
        assert!(super::connected());
        assert_eq!(super::account_name().as_deref(), Some("Existing Account"));

        *super::session().lock() = prev;
    }
}
