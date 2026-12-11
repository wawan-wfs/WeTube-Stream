use anyhow::{Context, Result, anyhow};
use parking_lot::Mutex;
use serde_json::Value;
use std::io::Read;
use std::time::Duration;

pub const BROWSER_UA: &str = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36";

fn build_agent_with_redirects(
    global_timeout: Option<Duration>,
    recv_response_timeout: Option<Duration>,
    recv_body_timeout: Option<Duration>,
    per_read_timeout: Option<Duration>,
    ipv4_only: bool,
    proxy: &str,
    max_redirects: u32,
) -> ureq::Agent {
    let ip_family = if ipv4_only {
        ureq::config::IpFamily::Ipv4Only
    } else {
        ureq::config::IpFamily::Any
    };
    let mut b = ureq::Agent::config_builder()
        .timeout_global(global_timeout)
        .timeout_connect(Some(Duration::from_secs(15)))
        .timeout_recv_response(recv_response_timeout)
        .timeout_recv_body(recv_body_timeout)
        .timeout_per_read(per_read_timeout)
        .max_redirects(max_redirects)
        .http_status_as_error(false)
        .ip_family(ip_family)
        .user_agent(BROWSER_UA);
    if !proxy.is_empty()
        && let Ok(parsed) = ureq::Proxy::new(proxy)
    {
        b = b.proxy(Some(parsed));
    }
    b.build().into()
}

/// Validates that any non-empty configured proxy parses cleanly, failing closed rather than leaking direct IP.
pub fn ensure_valid_proxy(proxy: &str) -> Result<()> {
    let trimmed = proxy.trim();
    if !trimmed.is_empty() {
        ureq::Proxy::new(trimmed).context("invalid proxy setting")?;
    }
    Ok(())
}

fn build_agent_with(
    global_timeout: Option<Duration>,
    recv_body_timeout: Option<Duration>,
    ipv4_only: bool,
    proxy: &str,
) -> ureq::Agent {
    build_agent_with_redirects(
        global_timeout,
        None,
        recv_body_timeout,
        None,
        ipv4_only,
        proxy,
        10,
    )
}

fn build_agent_for(ipv4_only: bool, proxy: &str) -> ureq::Agent {
    build_agent_with(
        Some(Duration::from_secs(30)),
        Some(Duration::from_secs(60)),
        ipv4_only,
        proxy,
    )
}

fn build_agent() -> ureq::Agent {
    let ipv4 = crate::store::settings_snapshot().ipv4_only;
    let proxy = crate::store::proxy_setting().unwrap_or_default();
    build_agent_for(ipv4, &proxy)
}

fn agent() -> ureq::Agent {
    static AGENT: std::sync::OnceLock<Mutex<Option<(bool, String, ureq::Agent)>>> =
        std::sync::OnceLock::new();
    let ipv4 = crate::store::settings_snapshot().ipv4_only;
    let proxy = crate::store::proxy_setting().unwrap_or_default();
    let mut guard = AGENT.get_or_init(|| Mutex::new(None)).lock();
    if let Some((cached_ipv4, cached_proxy, cached_agent)) = guard.as_ref()
        && *cached_ipv4 == ipv4
        && *cached_proxy == proxy
    {
        return cached_agent.clone();
    }
    let fresh = build_agent_for(ipv4, &proxy);
    *guard = Some((ipv4, proxy, fresh.clone()));
    fresh
}

fn no_redirect_agent() -> ureq::Agent {
    static AGENT: std::sync::OnceLock<Mutex<Option<(bool, String, ureq::Agent)>>> =
        std::sync::OnceLock::new();
    let ipv4 = crate::store::settings_snapshot().ipv4_only;
    let proxy = crate::store::proxy_setting().unwrap_or_default();
    let mut guard = AGENT.get_or_init(|| Mutex::new(None)).lock();
    if let Some((cached_ipv4, cached_proxy, cached_agent)) = guard.as_ref()
        && *cached_ipv4 == ipv4
        && *cached_proxy == proxy
    {
        return cached_agent.clone();
    }
    let fresh = build_agent_with_redirects(
        Some(Duration::from_secs(30)),
        None,
        Some(Duration::from_secs(60)),
        None,
        ipv4,
        &proxy,
        0,
    );
    *guard = Some((ipv4, proxy, fresh.clone()));
    fresh
}

fn fast_agent() -> ureq::Agent {
    static AGENT: std::sync::OnceLock<Mutex<Option<(bool, String, ureq::Agent)>>> =
        std::sync::OnceLock::new();
    let ipv4 = crate::store::settings_snapshot().ipv4_only;
    let proxy = crate::store::proxy_setting().unwrap_or_default();
    let mut guard = AGENT.get_or_init(|| Mutex::new(None)).lock();
    if let Some((cached_ipv4, cached_proxy, cached_agent)) = guard.as_ref()
        && *cached_ipv4 == ipv4
        && *cached_proxy == proxy
    {
        return cached_agent.clone();
    }
    let fresh = build_agent_with_redirects(
        Some(Duration::from_millis(3500)),
        Some(Duration::from_millis(2500)),
        Some(Duration::from_millis(3500)),
        Some(Duration::from_millis(2500)),
        ipv4,
        &proxy,
        10,
    );
    *guard = Some((ipv4, proxy, fresh.clone()));
    fresh
}

fn fast_no_redirect_agent() -> ureq::Agent {
    static AGENT: std::sync::OnceLock<Mutex<Option<(bool, String, ureq::Agent)>>> =
        std::sync::OnceLock::new();
    let ipv4 = crate::store::settings_snapshot().ipv4_only;
    let proxy = crate::store::proxy_setting().unwrap_or_default();
    let mut guard = AGENT.get_or_init(|| Mutex::new(None)).lock();
    if let Some((cached_ipv4, cached_proxy, cached_agent)) = guard.as_ref()
        && *cached_ipv4 == ipv4
        && *cached_proxy == proxy
    {
        return cached_agent.clone();
    }
    let fresh = build_agent_with_redirects(
        Some(Duration::from_millis(3500)),
        Some(Duration::from_millis(2500)),
        Some(Duration::from_millis(3500)),
        Some(Duration::from_millis(2500)),
        ipv4,
        &proxy,
        0,
    );
    *guard = Some((ipv4, proxy, fresh.clone()));
    fresh
}

fn is_transient_transport_err(err: &ureq::Error) -> bool {
    matches!(
        err,
        ureq::Error::Io(_)
            | ureq::Error::Timeout(_)
            | ureq::Error::HostNotFound
            | ureq::Error::ConnectionFailed
    )
}

pub fn get_bytes(url: &str, headers: &[(&str, &str)]) -> Result<Vec<u8>> {
    get_bytes_inner(url, headers, true)
}

/// Performs an HTTP GET without following redirects (safe for credentialed pings).
pub fn get_bytes_no_redirect(url: &str, headers: &[(&str, &str)]) -> Result<Vec<u8>> {
    get_bytes_inner(url, headers, false)
}

fn get_bytes_inner(url: &str, headers: &[(&str, &str)], follow_redirects: bool) -> Result<Vec<u8>> {
    ensure_valid_proxy(&crate::store::proxy_setting().unwrap_or_default())?;
    let mut last_err = None;
    for attempt in 0..3 {
        let client = if !follow_redirects {
            if attempt > 0 {
                std::thread::sleep(Duration::from_millis(400 * attempt));
            }
            Some(no_redirect_agent())
        } else if attempt == 0 {
            None
        } else {
            std::thread::sleep(Duration::from_millis(400 * attempt));
            Some(build_agent())
        };
        let active_agent = client.unwrap_or_else(agent);
        let mut req = active_agent.get(url);
        for (k, v) in headers {
            req = req.header(*k, *v);
        }
        match req.call() {
            Ok(mut resp) => {
                let status = resp.status().as_u16();
                if status >= 400 {
                    return Err(anyhow!("HTTP {status} for {url}"));
                }
                let mut buf = Vec::new();
                resp.body_mut()
                    .with_config()
                    .limit(64 * 1024 * 1024)
                    .reader()
                    .read_to_end(&mut buf)?;
                return Ok(buf);
            }
            Err(e) if is_transient_transport_err(&e) && attempt < 2 => {
                last_err = Some(e);
            }
            Err(e) => return Err(anyhow::Error::new(e).context(format!("GET {url}"))),
        }
    }
    Err(anyhow!(
        "GET {url}: {}",
        last_err
            .map(|e| e.to_string())
            .unwrap_or_else(|| "network error".into())
    ))
}

pub fn get_text(url: &str) -> Result<String> {
    Ok(String::from_utf8_lossy(&get_bytes(url, &[])?).into_owned())
}

pub fn get_json(url: &str) -> Result<Value> {
    let b = get_bytes(url, &[("Accept", "application/json")])?;
    serde_json::from_slice(&b).context("invalid json")
}

/// Fast non-retried JSON GET (3.5s budget) for optional third-party enrichments.
pub fn get_json_status_fast(url: &str) -> Result<(u16, Value)> {
    ensure_valid_proxy(&crate::store::proxy_setting().unwrap_or_default())?;
    let mut resp = fast_agent()
        .get(url)
        .header("Accept", "application/json")
        .call()?;
    let status = resp.status().as_u16();
    let text = resp
        .body_mut()
        .with_config()
        .limit(4 * 1024 * 1024)
        .read_to_string()?;
    Ok((status, serde_json::from_str(&text).unwrap_or(Value::Null)))
}

/// Fast non-retried JSON GET without redirects (safe for SponsorBlock queries carrying PII/user hashes).
pub fn get_json_status_fast_no_redirect(url: &str) -> Result<(u16, Value)> {
    ensure_valid_proxy(&crate::store::proxy_setting().unwrap_or_default())?;
    let mut resp = fast_no_redirect_agent()
        .get(url)
        .header("Accept", "application/json")
        .call()?;
    let status = resp.status().as_u16();
    let text = resp
        .body_mut()
        .with_config()
        .limit(4 * 1024 * 1024)
        .read_to_string()?;
    Ok((status, serde_json::from_str(&text).unwrap_or(Value::Null)))
}

pub fn post_json(url: &str, body: &Value, headers: &[(&str, &str)]) -> Result<Value> {
    ensure_valid_proxy(&crate::store::proxy_setting().unwrap_or_default())?;
    let payload = serde_json::to_vec(body)?;
    let mut last_err = None;
    for attempt in 0..3 {
        let client = if attempt == 0 {
            None
        } else {
            std::thread::sleep(Duration::from_millis(400 * attempt));
            Some(build_agent())
        };
        let active_agent = client.unwrap_or_else(agent);
        let mut req = active_agent
            .post(url)
            .header("Content-Type", "application/json");
        for (k, v) in headers {
            req = req.header(*k, *v);
        }
        match req.send(&payload) {
            Ok(mut resp) => {
                let status = resp.status().as_u16();
                let text = resp
                    .body_mut()
                    .with_config()
                    .limit(64 * 1024 * 1024)
                    .read_to_string()?;
                if status >= 400 {
                    return Err(anyhow!(
                        "HTTP {status}: {}",
                        text.chars().take(300).collect::<String>()
                    ));
                }
                return serde_json::from_str(&text).context("invalid json");
            }
            Err(e) if is_transient_transport_err(&e) && attempt < 2 => {
                last_err = Some(e);
            }
            Err(e) => return Err(anyhow::Error::new(e).context(format!("POST {url}"))),
        }
    }
    Err(anyhow!(
        "POST {url}: {}",
        last_err
            .map(|e| e.to_string())
            .unwrap_or_else(|| "network error".into())
    ))
}

/// Fast single-attempt JSON POST without redirects (used for optional third-party analytics).
pub fn post_json_fast_no_redirect(
    url: &str,
    body: &Value,
    headers: &[(&str, &str)],
) -> Result<(u16, Value)> {
    ensure_valid_proxy(&crate::store::proxy_setting().unwrap_or_default())?;
    let payload = serde_json::to_vec(body)?;
    let mut req = fast_no_redirect_agent()
        .post(url)
        .header("Content-Type", "application/json");
    for (k, v) in headers {
        req = req.header(*k, *v);
    }
    let mut resp = req.send(&payload)?;
    let status = resp.status().as_u16();
    let text = resp
        .body_mut()
        .with_config()
        .limit(4 * 1024 * 1024)
        .read_to_string()?;
    Ok((status, serde_json::from_str(&text).unwrap_or(Value::Null)))
}

/// POST returning the status code and JSON body even for error statuses.
pub fn post_json_status(url: &str, body: &Value, headers: &[(&str, &str)]) -> Result<(u16, Value)> {
    post_json_status_inner(url, body, headers, true)
}

/// Credential-safe POST returning status and JSON without following HTTP redirects.
pub fn post_json_status_no_redirect(
    url: &str,
    body: &Value,
    headers: &[(&str, &str)],
) -> Result<(u16, Value)> {
    post_json_status_inner(url, body, headers, false)
}

fn post_json_status_inner(
    url: &str,
    body: &Value,
    headers: &[(&str, &str)],
    follow_redirects: bool,
) -> Result<(u16, Value)> {
    ensure_valid_proxy(&crate::store::proxy_setting().unwrap_or_default())?;
    let payload = serde_json::to_vec(body)?;
    let mut last_err = None;
    for attempt in 0..3 {
        let client = if !follow_redirects {
            if attempt > 0 {
                std::thread::sleep(Duration::from_millis(400 * attempt));
            }
            Some(no_redirect_agent())
        } else if attempt == 0 {
            None
        } else {
            std::thread::sleep(Duration::from_millis(400 * attempt));
            Some(build_agent())
        };
        let active_agent = client.unwrap_or_else(agent);
        let mut req = active_agent
            .post(url)
            .header("Content-Type", "application/json");
        for (k, v) in headers {
            req = req.header(*k, *v);
        }
        match req.send(&payload) {
            Ok(mut resp) => {
                let status = resp.status().as_u16();
                let text = resp
                    .body_mut()
                    .with_config()
                    .limit(64 * 1024 * 1024)
                    .read_to_string()?;
                return Ok((status, serde_json::from_str(&text).unwrap_or(Value::Null)));
            }
            Err(e) if is_transient_transport_err(&e) && attempt < 2 => {
                last_err = Some(e);
            }
            Err(e) => return Err(anyhow::Error::new(e).context(format!("POST {url}"))),
        }
    }
    Err(anyhow!(
        "POST {url}: {}",
        last_err
            .map(|e| e.to_string())
            .unwrap_or_else(|| "network error".into())
    ))
}

/// Streaming download to a writer with progress callback (downloaded, total).
pub fn download_to(
    url: &str,
    out: &mut dyn std::io::Write,
    mut progress: impl FnMut(u64, Option<u64>) -> bool,
) -> Result<()> {
    let ipv4 = crate::store::settings_snapshot().ipv4_only;
    let proxy = crate::store::proxy_setting().unwrap_or_default();
    ensure_valid_proxy(&proxy)?;
    let dl_agent = build_agent_with_redirects(
        None,
        Some(Duration::from_secs(30)),
        None,
        Some(Duration::from_secs(30)),
        ipv4,
        &proxy,
        10,
    );
    let mut resp = dl_agent.get(url).call()?;
    if resp.status().as_u16() >= 400 {
        return Err(anyhow!("HTTP {}", resp.status()));
    }
    let total = resp
        .headers()
        .get("content-length")
        .and_then(|v| v.to_str().ok())
        .and_then(|v| v.parse().ok());
    let mut reader = resp.body_mut().with_config().limit(u64::MAX).reader();
    let mut buf = vec![0u8; 256 * 1024];
    let mut done = 0u64;
    loop {
        let n = reader.read(&mut buf)?;
        if n == 0 {
            break;
        }
        out.write_all(&buf[..n])?;
        done += n as u64;
        if !progress(done, total) {
            return Err(anyhow!("cancelled"));
        }
    }
    Ok(())
}

pub fn urlencode(s: &str) -> String {
    let mut o = String::with_capacity(s.len() * 3);
    for b in s.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                o.push(b as char)
            }
            _ => o.push_str(&format!("%{b:02X}")),
        }
    }
    o
}

/// Decodes %XX escapes and '+' (query strings).
pub fn urldecode(s: &str) -> String {
    let b = s.as_bytes();
    let mut out = Vec::with_capacity(b.len());
    let mut i = 0;
    while i < b.len() {
        match b[i] {
            b'%' if i + 2 < b.len() => {
                match u8::from_str_radix(std::str::from_utf8(&b[i + 1..i + 3]).unwrap_or("zz"), 16)
                {
                    Ok(v) => {
                        out.push(v);
                        i += 3;
                        continue;
                    }
                    Err(_) => out.push(b'%'),
                }
            }
            b'+' => out.push(b' '),
            c => out.push(c),
        }
        i += 1;
    }
    String::from_utf8_lossy(&out).into_owned()
}
