//! Serverless LAN remote control & discovery ("WeTube Cast": Mobile -> Desktop).
//! Runs purely peer-to-peer on the local network:
//! - UDP discovery responder on port 38421 (`WETUBE_DISCOVER_V1`)
//! - Lightweight HTTP/1.1 JSON control & state server on TCP port 38422 (with 6-digit PIN pairing)
use crate::api::types::VideoItem;
use crate::store;
use futures::channel::mpsc::{UnboundedReceiver, UnboundedSender, unbounded};
use parking_lot::{Mutex, RwLock};
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use std::collections::{HashMap, VecDeque};
use std::io::{BufRead, BufReader, Read, Write};
use std::net::{IpAddr, Ipv4Addr, SocketAddr, TcpListener, TcpStream, UdpSocket};
use std::sync::atomic::{AtomicBool, AtomicU16, AtomicU64, AtomicUsize, Ordering};
use std::sync::{Arc, OnceLock};
use std::time::{Duration, Instant};

pub const DISCOVERY_PORT: u16 = 38421;
pub const DEFAULT_HTTP_PORT: u16 = 38422;
pub const DISCOVERY_MAGIC: &str = "WETUBE_DISCOVER_V1";
const MAX_BODY_BYTES: usize = 64 * 1024;
const MAX_HEADER_LINE_BYTES: usize = 4096;
const MAX_HEADER_COUNT: usize = 64;
const MAX_ACTIVE_CONNS: usize = 16;
const MAX_PAIRED_TOKENS: usize = 32;

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
pub struct RemoteQueueItem {
    pub id: String,
    pub title: String,
    pub channel_name: String,
    pub thumbnail: String,
    pub duration_text: Option<String>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
pub struct RemotePlayerState {
    pub device_name: String,
    pub video_id: Option<String>,
    pub title: String,
    pub channel_name: String,
    pub thumbnail: String,
    pub is_playing: bool,
    pub paused: bool,
    pub loading: bool,
    pub time_secs: f64,
    pub duration_secs: f64,
    pub volume: f64,
    pub muted: bool,
    pub speed: f64,
    pub quality: u32,
    pub active_height: u32,
    pub loop_video: bool,
    pub audio_only: bool,
    pub queue_pos: Option<usize>,
    pub queue: Vec<RemoteQueueItem>,
}

#[derive(Clone, Debug, PartialEq)]
pub enum RemoteCommand {
    PlayVideo {
        video: VideoItem,
        start_secs: Option<f64>,
    },
    QueueNext(VideoItem),
    QueueAdd(VideoItem),
    QueuePlayIndex(usize),
    QueueRemove(usize),
    QueueClear,
    TogglePause,
    Play,
    Pause,
    Stop,
    SeekTo(f64),
    SeekBy(f64),
    Next,
    Prev,
    SetVolume(f64),
    ToggleMute,
    SetSpeed(f64),
    ToggleLoop,
    ToggleAudioOnly,
    ToggleFullscreen,
    Search(String),
}

static STATE: OnceLock<Arc<RwLock<RemotePlayerState>>> = OnceLock::new();
static TOKENS: OnceLock<Mutex<VecDeque<String>>> = OnceLock::new();
static PIN_FAILURES: OnceLock<Mutex<HashMap<IpAddr, (u32, Instant)>>> = OnceLock::new();
type LanIpCacheEntry = (Instant, Vec<String>);
static LAN_IP_CACHE: OnceLock<Mutex<Option<LanIpCacheEntry>>> = OnceLock::new();
static DEVICE_ID: OnceLock<String> = OnceLock::new();
static RUNNING: AtomicBool = AtomicBool::new(false);
static BOUND_PORT: AtomicU16 = AtomicU16::new(DEFAULT_HTTP_PORT);
static ACTIVE_CONNS: AtomicUsize = AtomicUsize::new(0);
static SERVER_GEN: AtomicU64 = AtomicU64::new(0);
static UDP_STARTED: AtomicBool = AtomicBool::new(false);
static CMD_TX: OnceLock<Mutex<Option<UnboundedSender<RemoteCommand>>>> = OnceLock::new();
static HTTP_THREAD: OnceLock<Mutex<Option<std::thread::JoinHandle<()>>>> = OnceLock::new();

fn cmd_sender() -> &'static Mutex<Option<UnboundedSender<RemoteCommand>>> {
    CMD_TX.get_or_init(|| Mutex::new(None))
}

fn http_thread_slot() -> &'static Mutex<Option<std::thread::JoinHandle<()>>> {
    HTTP_THREAD.get_or_init(|| Mutex::new(None))
}

fn shared_state() -> &'static Arc<RwLock<RemotePlayerState>> {
    STATE.get_or_init(|| Arc::new(RwLock::new(RemotePlayerState::default())))
}

fn paired_tokens() -> &'static Mutex<VecDeque<String>> {
    TOKENS.get_or_init(|| Mutex::new(VecDeque::new()))
}

fn pin_failures() -> &'static Mutex<HashMap<IpAddr, (u32, Instant)>> {
    PIN_FAILURES.get_or_init(|| Mutex::new(HashMap::new()))
}

fn device_id() -> &'static str {
    DEVICE_ID.get_or_init(|| {
        if let Some(id) = store::kv_get("remote_device_id").filter(|s| !s.is_empty()) {
            return id;
        }
        let id = format!("wt-{:08x}", rand::random::<u32>());
        store::kv_set("remote_device_id", &id);
        id
    })
}

pub fn device_display_name() -> String {
    let custom = store::settings_snapshot()
        .remote_device_name
        .trim()
        .to_string();
    if !custom.is_empty() {
        return custom;
    }
    std::env::var("COMPUTERNAME")
        .or_else(|_| std::env::var("HOSTNAME"))
        .ok()
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .map(|h| format!("WeTube Desktop ({h})"))
        .unwrap_or_else(|| "WeTube Desktop".into())
}

pub fn local_lan_ips() -> Vec<String> {
    let cache = LAN_IP_CACHE.get_or_init(|| Mutex::new(None));
    if let Some((at, ips)) = cache.lock().as_ref()
        && at.elapsed() < Duration::from_secs(15)
    {
        return ips.clone();
    }
    let mut ips = Vec::new();
    for probe in ["192.168.1.1:80", "10.0.0.1:80", "8.8.8.8:80"] {
        if let Ok(sock) = UdpSocket::bind("0.0.0.0:0")
            && sock.connect(probe).is_ok()
            && let Ok(SocketAddr::V4(addr)) = sock.local_addr()
        {
            let ip = addr.ip().to_string();
            if !addr.ip().is_loopback() && !ips.contains(&ip) {
                ips.push(ip);
            }
        }
    }
    *cache.lock() = Some((Instant::now(), ips.clone()));
    ips
}

pub fn status_summary() -> (bool, u16, Vec<String>, String) {
    (
        RUNNING.load(Ordering::Relaxed),
        BOUND_PORT.load(Ordering::Relaxed),
        local_lan_ips(),
        store::remote_pin(),
    )
}

pub fn update_state(state: RemotePlayerState) {
    *shared_state().write() = state;
}

pub fn clear_paired_tokens() {
    paired_tokens().lock().clear();
}

fn build_pairing_uri(host: &str, port: u16, pin: Option<&str>) -> String {
    let mut uri = format!("wetube://pair?host={host}&port={port}");
    if let Some(p) = pin.filter(|s| !s.trim().is_empty()) {
        uri.push_str("&pin=");
        for b in p.trim().bytes() {
            if b.is_ascii_alphanumeric() {
                uri.push(b as char);
            }
        }
    }
    uri
}

pub fn pairing_uri() -> String {
    let s = store::settings_snapshot();
    let ips = local_lan_ips();
    let host = ips.first().map(String::as_str).unwrap_or("127.0.0.1");
    let port = BOUND_PORT.load(Ordering::Relaxed);
    let pin = store::remote_pin();
    let pin_opt = if s.remote_require_pin {
        Some(pin.as_str())
    } else {
        None
    };
    build_pairing_uri(host, port, pin_opt)
}

fn bind_http_listener(requested_port: u16) -> Option<TcpListener> {
    let base = if requested_port == 0 {
        DEFAULT_HTTP_PORT
    } else {
        requested_port
    };
    for offset in 0..=10u16 {
        let port = base.saturating_add(offset);
        if let Ok(listener) = TcpListener::bind((Ipv4Addr::UNSPECIFIED, port)) {
            let _ = listener.set_nonblocking(true);
            BOUND_PORT.store(port, Ordering::Relaxed);
            return Some(listener);
        }
    }
    None
}

pub fn start() -> Option<UnboundedReceiver<RemoteCommand>> {
    let _ = shared_state();
    let _ = device_id();
    let _ = store::remote_pin();

    let s = store::settings_snapshot();
    let (tx, rx) = unbounded();
    *cmd_sender().lock() = Some(tx.clone());

    if !UDP_STARTED.swap(true, Ordering::SeqCst) {
        std::thread::Builder::new()
            .name("wetube-remote-udp".into())
            .spawn(run_udp_discovery)
            .ok();
    }

    if s.remote_enabled
        && let Some(listener) = bind_http_listener(s.remote_port)
    {
        let epoch = SERVER_GEN.fetch_add(1, Ordering::SeqCst).wrapping_add(1);
        RUNNING.store(true, Ordering::Relaxed);
        if let Ok(h) = std::thread::Builder::new()
            .name("wetube-remote-http".into())
            .spawn(move || run_http_server(listener, tx, epoch))
        {
            *http_thread_slot().lock() = Some(h);
        }
    } else {
        RUNNING.store(false, Ordering::Relaxed);
    }

    Some(rx)
}

pub fn stop() {
    SERVER_GEN.fetch_add(1, Ordering::SeqCst);
    RUNNING.store(false, Ordering::Relaxed);
    if let Some(h) = http_thread_slot().lock().take() {
        let _ = h.join();
    }
}

pub fn reload() -> bool {
    let s = store::settings_snapshot();
    let requested_port = if s.remote_port == 0 {
        DEFAULT_HTTP_PORT
    } else {
        s.remote_port
    };
    if s.remote_enabled
        && RUNNING.load(Ordering::Relaxed)
        && BOUND_PORT.load(Ordering::Relaxed) == requested_port
    {
        return true;
    }
    let epoch = SERVER_GEN.fetch_add(1, Ordering::SeqCst).wrapping_add(1);
    if let Some(prev) = http_thread_slot().lock().take() {
        let _ = prev.join();
    }
    if !s.remote_enabled {
        RUNNING.store(false, Ordering::Relaxed);
        return false;
    }
    let Some(tx) = cmd_sender().lock().clone() else {
        RUNNING.store(false, Ordering::Relaxed);
        return false;
    };
    let Some(listener) = bind_http_listener(requested_port) else {
        RUNNING.store(false, Ordering::Relaxed);
        return false;
    };
    RUNNING.store(true, Ordering::Relaxed);
    if let Ok(h) = std::thread::Builder::new()
        .name("wetube-remote-http".into())
        .spawn(move || run_http_server(listener, tx, epoch))
    {
        *http_thread_slot().lock() = Some(h);
    }
    true
}

fn info_json() -> Value {
    let s = store::settings_snapshot();
    json!({
        "proto": "wetube-cast-v1",
        "id": device_id(),
        "name": device_display_name(),
        "port": BOUND_PORT.load(Ordering::Relaxed),
        "version": env!("CARGO_PKG_VERSION"),
        "pin_required": s.remote_require_pin,
        "local_ips": local_lan_ips(),
    })
}

fn is_lan_or_local_ip(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => v4.is_private() || v4.is_loopback() || v4.is_link_local(),
        IpAddr::V6(v6) => v6.is_loopback() || v6.is_unique_local() || v6.is_unicast_link_local(),
    }
}

fn run_udp_discovery() {
    let Ok(sock) = UdpSocket::bind((Ipv4Addr::UNSPECIFIED, DISCOVERY_PORT)) else {
        return;
    };
    let _ = sock.set_broadcast(true);
    let mut buf = [0u8; 512];
    let mut last_reply = HashMap::<IpAddr, Instant>::new();
    loop {
        let Ok((n, src)) = sock.recv_from(&mut buf) else {
            std::thread::sleep(Duration::from_millis(50));
            continue;
        };
        if !store::settings_snapshot().remote_enabled || !is_lan_or_local_ip(src.ip()) {
            continue;
        }
        let now = Instant::now();
        if let Some(prev) = last_reply.get(&src.ip())
            && now.duration_since(*prev) < Duration::from_millis(300)
        {
            continue;
        }
        if last_reply.len() > 128 {
            last_reply.retain(|_, t| now.duration_since(*t) < Duration::from_secs(10));
        }
        let msg = std::str::from_utf8(&buf[..n]).unwrap_or("");
        if msg.contains(DISCOVERY_MAGIC) {
            last_reply.insert(src.ip(), now);
            let reply = info_json().to_string();
            let _ = sock.send_to(reply.as_bytes(), src);
        }
    }
}

struct ConnGuard;
impl Drop for ConnGuard {
    fn drop(&mut self) {
        ACTIVE_CONNS.fetch_sub(1, Ordering::Relaxed);
    }
}

fn run_http_server(listener: TcpListener, tx: UnboundedSender<RemoteCommand>, epoch: u64) {
    loop {
        if SERVER_GEN.load(Ordering::Relaxed) != epoch {
            break;
        }
        match listener.accept() {
            Ok((mut stream, _)) => {
                let _ = stream.set_nonblocking(false);
                if ACTIVE_CONNS.load(Ordering::Relaxed) >= MAX_ACTIVE_CONNS {
                    let _ = write_json_response(
                        &mut stream,
                        "503 Service Unavailable",
                        r#"{"ok":false,"error":"Too many active connections"}"#,
                    );
                    continue;
                }
                ACTIVE_CONNS.fetch_add(1, Ordering::Relaxed);
                let tx = tx.clone();
                std::thread::spawn(move || {
                    let _guard = ConnGuard;
                    let _ = handle_connection(stream, &tx);
                });
            }
            Err(err) if err.kind() == std::io::ErrorKind::WouldBlock => {
                std::thread::sleep(Duration::from_millis(80));
            }
            Err(_) => {
                std::thread::sleep(Duration::from_millis(80));
            }
        }
    }
    if SERVER_GEN.load(Ordering::Relaxed) == epoch {
        RUNNING.store(false, Ordering::Relaxed);
    }
}

#[derive(Debug, PartialEq)]
struct HttpRequest {
    method: String,
    path: String,
    headers: HashMap<String, String>,
    body: String,
}

fn read_bounded_line<R: Read>(
    br: &mut BufReader<R>,
    max_bytes: usize,
) -> std::io::Result<Option<String>> {
    let mut line = String::new();
    let n = br
        .by_ref()
        .take((max_bytes + 1) as u64)
        .read_line(&mut line)?;
    if n == 0 {
        return Ok(None);
    }
    if line.len() > max_bytes {
        return Err(std::io::Error::new(
            std::io::ErrorKind::InvalidInput,
            "header line too long",
        ));
    }
    Ok(Some(line))
}

fn parse_http_request<R: Read>(reader: R) -> std::io::Result<HttpRequest> {
    let mut br = BufReader::new(reader);
    let Some(req_line) = read_bounded_line(&mut br, MAX_HEADER_LINE_BYTES)? else {
        return Err(std::io::Error::new(
            std::io::ErrorKind::UnexpectedEof,
            "empty request",
        ));
    };
    let mut parts = req_line.trim_end_matches(['\r', '\n']).split_whitespace();
    let method = parts.next().unwrap_or("GET").to_ascii_uppercase();
    let raw_target = parts.next().unwrap_or("/");
    let path = raw_target.split('?').next().unwrap_or("/").to_string();

    let mut headers = HashMap::new();
    let mut header_count = 0usize;
    while let Some(line) = read_bounded_line(&mut br, MAX_HEADER_LINE_BYTES)? {
        let trimmed = line.trim_end_matches(['\r', '\n']);
        if trimmed.is_empty() {
            break;
        }
        header_count += 1;
        if header_count > MAX_HEADER_COUNT {
            return Err(std::io::Error::new(
                std::io::ErrorKind::InvalidInput,
                "headers too large",
            ));
        }
        if let Some((k, v)) = trimmed.split_once(':') {
            headers.insert(k.trim().to_ascii_lowercase(), v.trim().to_string());
        }
    }

    let raw_len = headers
        .get("content-length")
        .and_then(|v| v.parse::<usize>().ok())
        .unwrap_or(0);
    if raw_len > MAX_BODY_BYTES {
        return Err(std::io::Error::new(
            std::io::ErrorKind::FileTooLarge,
            "payload too large",
        ));
    }
    let mut body = String::new();
    if raw_len > 0 {
        let mut buf = vec![0u8; raw_len];
        br.read_exact(&mut buf)?;
        body = String::from_utf8_lossy(&buf).into_owned();
    }

    Ok(HttpRequest {
        method,
        path,
        headers,
        body,
    })
}

fn constant_time_eq(a: &str, b: &str) -> bool {
    let ab = a.as_bytes();
    let bb = b.as_bytes();
    if ab.len() != bb.len() {
        return false;
    }
    let mut diff = 0u8;
    for (&x, &y) in ab.iter().zip(bb.iter()) {
        diff |= x ^ y;
    }
    diff == 0
}

#[cfg(test)]
fn clear_pin_failures(ip: IpAddr) {
    pin_failures().lock().remove(&ip);
}

fn verify_and_record_pin(ip: IpAddr, candidate: &str, active_pin: &str) -> AuthResult {
    let mut map = pin_failures().lock();
    let now = Instant::now();
    map.retain(|_, (_, ts)| now.duration_since(*ts) < Duration::from_secs(60));
    if matches!(map.get(&ip), Some((count, _)) if *count >= 5) {
        return AuthResult::RateLimited;
    }
    if constant_time_eq(candidate, active_pin) {
        map.remove(&ip);
        return AuthResult::Allowed;
    }
    let entry = map.entry(ip).or_insert((0, now));
    entry.0 = entry.0.saturating_add(1);
    entry.1 = now;
    AuthResult::Unauthorized
}

fn is_valid_host_header(host: &str) -> bool {
    let h = host.trim();
    if h.is_empty() {
        return false;
    }
    if let Some(rest) = h.strip_prefix('[') {
        let Some((ip_part, tail)) = rest.split_once(']') else {
            return false;
        };
        if !tail.is_empty()
            && !tail
                .strip_prefix(':')
                .is_some_and(|p| p.parse::<u16>().is_ok())
        {
            return false;
        }
        let ip_clean = ip_part.split('%').next().unwrap_or(ip_part);
        return ip_clean.parse::<std::net::Ipv6Addr>().is_ok();
    }
    let hostname = match h.rsplit_once(':') {
        Some((name, port)) if !name.contains(':') && port.parse::<u16>().is_ok() => name,
        _ => h,
    };
    hostname.eq_ignore_ascii_case("localhost") || hostname.parse::<std::net::Ipv4Addr>().is_ok()
}

#[derive(Debug, PartialEq, Eq)]
enum AuthResult {
    Allowed,
    Unauthorized,
    RateLimited,
}

fn authorize_request(
    headers: &HashMap<String, String>,
    require_pin: bool,
    active_pin: &str,
    tokens: &[String],
    peer_ip: IpAddr,
) -> AuthResult {
    if !require_pin {
        return AuthResult::Allowed;
    }
    if let Some(tok) = headers.get("x-wetube-token") {
        let trimmed = tok.trim();
        if tokens.iter().any(|t| constant_time_eq(trimmed, t)) {
            return AuthResult::Allowed;
        }
    }
    if let Some(pin) = headers.get("x-wetube-pin") {
        return verify_and_record_pin(peer_ip, pin.trim(), active_pin);
    }
    AuthResult::Unauthorized
}

fn check_auth(headers: &HashMap<String, String>, peer_ip: IpAddr) -> AuthResult {
    let s = store::settings_snapshot();
    let active_pin = store::remote_pin();
    let tokens: Vec<String> = paired_tokens().lock().iter().cloned().collect();
    authorize_request(headers, s.remote_require_pin, &active_pin, &tokens, peer_ip)
}

fn write_json_response(stream: &mut TcpStream, status: &str, body: &str) -> std::io::Result<()> {
    let header = format!(
        "HTTP/1.1 {status}\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
        body.len()
    );
    stream.write_all(header.as_bytes())?;
    stream.write_all(body.as_bytes())?;
    stream.flush()
}

fn handle_connection(
    mut stream: TcpStream,
    tx: &UnboundedSender<RemoteCommand>,
) -> std::io::Result<()> {
    let _ = stream.set_read_timeout(Some(Duration::from_secs(3)));
    let _ = stream.set_write_timeout(Some(Duration::from_secs(3)));
    let Ok(peer_addr) = stream.peer_addr() else {
        return write_json_response(
            &mut stream,
            "403 Forbidden",
            r#"{"ok":false,"error":"Peer address unavailable"}"#,
        );
    };
    let peer_ip = peer_addr.ip();
    if !is_lan_or_local_ip(peer_ip) {
        return write_json_response(
            &mut stream,
            "403 Forbidden",
            r#"{"ok":false,"error":"Non-LAN remote access denied"}"#,
        );
    }

    let req = match parse_http_request(stream.try_clone()?) {
        Ok(r) => r,
        Err(e) if e.kind() == std::io::ErrorKind::FileTooLarge => {
            return write_json_response(
                &mut stream,
                "413 Payload Too Large",
                r#"{"ok":false,"error":"Payload too large"}"#,
            );
        }
        Err(e) if e.kind() == std::io::ErrorKind::InvalidInput => {
            return write_json_response(
                &mut stream,
                "400 Bad Request",
                r#"{"ok":false,"error":"Malformed HTTP headers"}"#,
            );
        }
        Err(e) => return Err(e),
    };
    if req.headers.contains_key("origin")
        || req
            .headers
            .get("host")
            .is_some_and(|h| !is_valid_host_header(h))
    {
        return write_json_response(
            &mut stream,
            "403 Forbidden",
            r#"{"ok":false,"error":"Browser Origin or Host not permitted"}"#,
        );
    }
    if !store::settings_snapshot().remote_enabled {
        return write_json_response(
            &mut stream,
            "403 Forbidden",
            r#"{"ok":false,"error":"Remote control disabled on desktop"}"#,
        );
    }

    match (req.method.as_str(), req.path.as_str()) {
        ("GET", "/api/info") => {
            let payload = info_json().to_string();
            write_json_response(&mut stream, "200 OK", &payload)
        }
        ("POST", "/api/pair") => {
            let s = store::settings_snapshot();
            let parsed: Value = serde_json::from_str(&req.body).unwrap_or(Value::Null);
            let provided_pin = parsed
                .get("pin")
                .and_then(Value::as_str)
                .unwrap_or("")
                .trim();
            if s.remote_require_pin {
                match verify_and_record_pin(peer_ip, provided_pin, &store::remote_pin()) {
                    AuthResult::Allowed => {}
                    AuthResult::RateLimited => {
                        return write_json_response(
                            &mut stream,
                            "429 Too Many Requests",
                            r#"{"ok":false,"error":"Too many invalid PIN attempts. Wait 60s."}"#,
                        );
                    }
                    AuthResult::Unauthorized => {
                        return write_json_response(
                            &mut stream,
                            "401 Unauthorized",
                            r#"{"ok":false,"error":"Invalid pairing PIN"}"#,
                        );
                    }
                }
            }
            let tok = format!(
                "tok-{:016x}{:016x}",
                rand::random::<u64>(),
                rand::random::<u64>()
            );
            {
                let mut guard = paired_tokens().lock();
                if guard.len() >= MAX_PAIRED_TOKENS {
                    guard.pop_front();
                }
                guard.push_back(tok.clone());
            }
            let resp = json!({
                "ok": true,
                "token": tok,
                "name": device_display_name(),
                "id": device_id(),
            })
            .to_string();
            write_json_response(&mut stream, "200 OK", &resp)
        }
        ("GET", "/api/state") => {
            match check_auth(&req.headers, peer_ip) {
                AuthResult::Allowed => {}
                AuthResult::RateLimited => {
                    return write_json_response(
                        &mut stream,
                        "429 Too Many Requests",
                        r#"{"ok":false,"error":"Too many invalid PIN attempts. Wait 60s."}"#,
                    );
                }
                AuthResult::Unauthorized => {
                    return write_json_response(
                        &mut stream,
                        "401 Unauthorized",
                        r#"{"ok":false,"error":"Pairing required"}"#,
                    );
                }
            }
            let st = shared_state().read().clone();
            let payload = serde_json::to_string(&st).unwrap_or_else(|_| "{}".into());
            write_json_response(&mut stream, "200 OK", &payload)
        }
        ("POST", "/api/command") => {
            match check_auth(&req.headers, peer_ip) {
                AuthResult::Allowed => {}
                AuthResult::RateLimited => {
                    return write_json_response(
                        &mut stream,
                        "429 Too Many Requests",
                        r#"{"ok":false,"error":"Too many invalid PIN attempts. Wait 60s."}"#,
                    );
                }
                AuthResult::Unauthorized => {
                    return write_json_response(
                        &mut stream,
                        "401 Unauthorized",
                        r#"{"ok":false,"error":"Pairing required"}"#,
                    );
                }
            }
            let Ok(v) = serde_json::from_str::<Value>(&req.body) else {
                return write_json_response(
                    &mut stream,
                    "400 Bad Request",
                    r#"{"ok":false,"error":"Invalid JSON"}"#,
                );
            };
            let Some(cmd) = parse_remote_command(&v) else {
                return write_json_response(
                    &mut stream,
                    "400 Bad Request",
                    r#"{"ok":false,"error":"Unknown command"}"#,
                );
            };
            let _ = tx.unbounded_send(cmd);
            write_json_response(&mut stream, "200 OK", r#"{"ok":true}"#)
        }
        _ => write_json_response(
            &mut stream,
            "404 Not Found",
            r#"{"ok":false,"error":"Not found"}"#,
        ),
    }
}

fn is_safe_thumb_url(url: &str) -> bool {
    let u = url.trim();
    (u.starts_with("https://i.ytimg.com/")
        || u.starts_with("https://i9.ytimg.com/")
        || u.starts_with("https://yt3.ggpht.com/")
        || u.starts_with("https://yt3.googleusercontent.com/"))
        && !u.bytes().any(|b| b.is_ascii_control() || b == b' ')
}

fn parse_video_from_payload(v: &Value) -> Option<VideoItem> {
    if let Some(vid_obj) = v.get("video")
        && let Ok(mut item) = serde_json::from_value::<VideoItem>(vid_obj.clone())
        && store::is_valid_video_id(&item.id)
    {
        item.id = item.id.trim().to_string();
        item.title = item.title.chars().take(256).collect();
        item.channel_name = item.channel_name.chars().take(256).collect();
        if !is_safe_thumb_url(&item.thumbnail) {
            item.thumbnail = crate::api::innertube::default_thumb(&item.id);
        }
        if item
            .channel_avatar
            .as_deref()
            .is_some_and(|u| !is_safe_thumb_url(u))
        {
            item.channel_avatar = None;
        }
        return Some(item);
    }
    let id = v
        .get("video_id")
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| store::is_valid_video_id(s))?;
    let title: String = v
        .get("title")
        .and_then(Value::as_str)
        .unwrap_or(id)
        .chars()
        .take(256)
        .collect();
    let channel_name: String = v
        .get("channel_name")
        .and_then(Value::as_str)
        .unwrap_or("")
        .chars()
        .take(256)
        .collect();
    let thumbnail = v
        .get("thumbnail")
        .and_then(Value::as_str)
        .filter(|s| is_safe_thumb_url(s))
        .map(str::to_string)
        .unwrap_or_else(|| crate::api::innertube::default_thumb(id));
    Some(VideoItem {
        id: id.to_string(),
        title,
        channel_name,
        thumbnail,
        ..Default::default()
    })
}

pub fn parse_remote_command(v: &Value) -> Option<RemoteCommand> {
    let cmd = v.get("cmd").and_then(Value::as_str)?.trim();
    match cmd {
        "play_video" => {
            let video = parse_video_from_payload(v)?;
            let start_secs = v
                .get("start_secs")
                .and_then(Value::as_f64)
                .filter(|t| t.is_finite() && *t > 0.0);
            Some(RemoteCommand::PlayVideo { video, start_secs })
        }
        "queue_next" => Some(RemoteCommand::QueueNext(parse_video_from_payload(v)?)),
        "queue_add" => Some(RemoteCommand::QueueAdd(parse_video_from_payload(v)?)),
        "queue_play_index" => {
            let idx = v.get("index").and_then(Value::as_u64)? as usize;
            Some(RemoteCommand::QueuePlayIndex(idx))
        }
        "queue_remove" => {
            let idx = v.get("index").and_then(Value::as_u64)? as usize;
            Some(RemoteCommand::QueueRemove(idx))
        }
        "queue_clear" => Some(RemoteCommand::QueueClear),
        "toggle_pause" => Some(RemoteCommand::TogglePause),
        "play" => Some(RemoteCommand::Play),
        "pause" => Some(RemoteCommand::Pause),
        "stop" => Some(RemoteCommand::Stop),
        "seek_to" => {
            let secs = v
                .get("secs")
                .and_then(Value::as_f64)
                .filter(|x| x.is_finite() && *x >= 0.0)?;
            Some(RemoteCommand::SeekTo(secs))
        }
        "seek_by" => {
            let delta = v
                .get("delta")
                .and_then(Value::as_f64)
                .filter(|x| x.is_finite())?;
            Some(RemoteCommand::SeekBy(delta.clamp(-86_400.0, 86_400.0)))
        }
        "next" => Some(RemoteCommand::Next),
        "prev" => Some(RemoteCommand::Prev),
        "set_volume" => {
            let vol = v
                .get("volume")
                .and_then(Value::as_f64)
                .filter(|x| x.is_finite())?;
            Some(RemoteCommand::SetVolume(vol.clamp(0.0, 150.0)))
        }
        "toggle_mute" => Some(RemoteCommand::ToggleMute),
        "set_speed" => {
            let speed = v
                .get("speed")
                .and_then(Value::as_f64)
                .filter(|x| x.is_finite())?;
            Some(RemoteCommand::SetSpeed(speed.clamp(0.25, 4.0)))
        }
        "toggle_loop" => Some(RemoteCommand::ToggleLoop),
        "toggle_audio_only" => Some(RemoteCommand::ToggleAudioOnly),
        "toggle_fullscreen" => Some(RemoteCommand::ToggleFullscreen),
        "search" => {
            let q: String = v
                .get("query")
                .and_then(Value::as_str)?
                .trim()
                .chars()
                .take(512)
                .collect();
            (!q.is_empty()).then_some(RemoteCommand::Search(q))
        }
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parse_http_request_extracts_method_path_headers_and_body() {
        let body = "{\"cmd\":\"toggle_pause\"}";
        let raw = format!(
            "POST /api/command?x=1 HTTP/1.1\r\nHost: 192.168.1.10:38422\r\nX-WeTube-Token: tok-abc\r\nContent-Length: {}\r\n\r\n{body}",
            body.len()
        );
        let req = parse_http_request(raw.as_bytes()).expect("valid HTTP request");
        assert_eq!(req.method, "POST");
        assert_eq!(req.path, "/api/command");
        assert_eq!(
            req.headers.get("x-wetube-token").map(String::as_str),
            Some("tok-abc")
        );
        assert_eq!(req.body, "{\"cmd\":\"toggle_pause\"}");
    }

    #[test]
    fn parse_remote_command_handles_transport_and_queue_variants() {
        assert_eq!(
            parse_remote_command(&json!({ "cmd": "toggle_pause" })),
            Some(RemoteCommand::TogglePause)
        );
        assert_eq!(
            parse_remote_command(&json!({ "cmd": "seek_to", "secs": 42.5 })),
            Some(RemoteCommand::SeekTo(42.5))
        );
        assert_eq!(
            parse_remote_command(&json!({ "cmd": "set_volume", "volume": 85.0 })),
            Some(RemoteCommand::SetVolume(85.0))
        );
        assert_eq!(
            parse_remote_command(&json!({ "cmd": "queue_play_index", "index": 2 })),
            Some(RemoteCommand::QueuePlayIndex(2))
        );
        let pv = parse_remote_command(&json!({
            "cmd": "play_video",
            "video_id": "dQw4w9WgXcQ",
            "title": "Test Video",
            "start_secs": 15.0
        }));
        match pv {
            Some(RemoteCommand::PlayVideo { video, start_secs }) => {
                assert_eq!(video.id, "dQw4w9WgXcQ");
                assert_eq!(video.title, "Test Video");
                assert_eq!(start_secs, Some(15.0));
            }
            other => panic!("unexpected parsed command: {other:?}"),
        }
        assert_eq!(parse_remote_command(&json!({ "cmd": "unknown_op" })), None);
    }

    #[test]
    fn verify_pin_and_token_authorization_logic() {
        let tokens = vec!["tok-secret".to_string()];
        let test_ip: IpAddr = "192.0.2.99".parse().unwrap();
        clear_pin_failures(test_ip);
        let empty_headers = HashMap::new();
        assert_eq!(
            authorize_request(&empty_headers, false, "123456", &tokens, test_ip),
            AuthResult::Allowed
        );
        assert_eq!(
            authorize_request(&empty_headers, true, "123456", &tokens, test_ip),
            AuthResult::Unauthorized
        );

        let mut pin_hdr = HashMap::new();
        pin_hdr.insert("x-wetube-pin".to_string(), "123456".to_string());
        assert_eq!(
            authorize_request(&pin_hdr, true, "123456", &tokens, test_ip),
            AuthResult::Allowed
        );

        let mut bad_pin_hdr = HashMap::new();
        bad_pin_hdr.insert("x-wetube-pin".to_string(), "000000".to_string());
        for _ in 0..5 {
            assert_eq!(
                authorize_request(&bad_pin_hdr, true, "123456", &tokens, test_ip),
                AuthResult::Unauthorized
            );
        }
        assert_eq!(
            authorize_request(&pin_hdr, true, "123456", &tokens, test_ip),
            AuthResult::RateLimited
        );
        clear_pin_failures(test_ip);

        let mut tok_hdr = HashMap::new();
        tok_hdr.insert("x-wetube-token".to_string(), "tok-secret".to_string());
        assert_eq!(
            authorize_request(&tok_hdr, true, "654321", &tokens, test_ip),
            AuthResult::Allowed
        );
    }

    #[test]
    fn lan_guard_allows_local_and_rejects_public_ips() {
        assert!(is_lan_or_local_ip("127.0.0.1".parse().unwrap()));
        assert!(is_lan_or_local_ip("192.168.1.50".parse().unwrap()));
        assert!(is_lan_or_local_ip("10.0.2.2".parse().unwrap()));
        assert!(!is_lan_or_local_ip("8.8.8.8".parse().unwrap()));
        assert!(!is_lan_or_local_ip("1.1.1.1".parse().unwrap()));
    }

    #[test]
    fn hardening_rejects_oversized_body_ssrf_thumbs_and_non_finite_floats() {
        let oversized = "POST /api/command HTTP/1.1\r\nContent-Length: 999999\r\n\r\n";
        let err = parse_http_request(oversized.as_bytes()).unwrap_err();
        assert_eq!(err.kind(), std::io::ErrorKind::FileTooLarge);

        assert_eq!(
            parse_remote_command(&json!({ "cmd": "set_volume", "volume": f64::NAN })),
            None
        );
        assert_eq!(
            parse_remote_command(&json!({ "cmd": "seek_to", "secs": -5.0 })),
            None
        );
        assert_eq!(
            parse_remote_command(&json!({ "cmd": "play_video", "video_id": "../../etc/passwd" })),
            None
        );

        let pv = parse_remote_command(&json!({
            "cmd": "play_video",
            "video_id": "dQw4w9WgXcQ",
            "thumbnail": "http://127.0.0.1:9999/secret"
        }));
        match pv {
            Some(RemoteCommand::PlayVideo { video, .. }) => {
                assert!(video.thumbnail.starts_with("https://i.ytimg.com/"));
            }
            other => panic!("unexpected: {other:?}"),
        }

        let test_ip: IpAddr = "192.0.2.55".parse().unwrap();
        clear_pin_failures(test_ip);
        assert_eq!(
            verify_and_record_pin(test_ip, "000000", "123456"),
            AuthResult::Unauthorized
        );
        for _ in 0..4 {
            assert_eq!(
                verify_and_record_pin(test_ip, "000000", "123456"),
                AuthResult::Unauthorized
            );
        }
        assert_eq!(
            verify_and_record_pin(test_ip, "123456", "123456"),
            AuthResult::RateLimited
        );
        clear_pin_failures(test_ip);
        assert_eq!(
            verify_and_record_pin(test_ip, "123456", "123456"),
            AuthResult::Allowed
        );
        clear_pin_failures(test_ip);
    }

    #[test]
    fn pairing_uri_formats_compact_payload() {
        let with_pin = build_pairing_uri("192.168.1.44", 38422, Some("123456"));
        assert_eq!(
            with_pin,
            "wetube://pair?host=192.168.1.44&port=38422&pin=123456"
        );
        let no_pin = build_pairing_uri("127.0.0.1", 39000, None);
        assert_eq!(no_pin, "wetube://pair?host=127.0.0.1&port=39000");
    }

    #[test]
    fn host_header_and_bounded_line_prevent_rebinding_and_oom() {
        assert!(is_valid_host_header("192.168.1.10:38422"));
        assert!(is_valid_host_header("localhost:38422"));
        assert!(is_valid_host_header("[::1]:38422"));
        assert!(!is_valid_host_header("attacker.evil:38422"));
        assert!(!is_valid_host_header("localhost.evil.com"));

        let no_newline = vec![b'X'; MAX_HEADER_LINE_BYTES + 256];
        let err = parse_http_request(no_newline.as_slice()).unwrap_err();
        assert_eq!(err.kind(), std::io::ErrorKind::InvalidInput);
    }
}
