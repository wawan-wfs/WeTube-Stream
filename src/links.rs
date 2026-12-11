//! A single running instance: a second launch (e.g. with a YouTube link on the
//! command line) hands its argument to the first and exits.
use std::io::{BufRead, BufReader, Write};
use std::net::{SocketAddr, TcpListener, TcpStream};
use std::time::Duration;

#[derive(Clone, Debug, PartialEq)]
pub enum DeepLinkAction {
    Open(String),
    Queue(String),
    Pip(String),
    Audio(String),
    Search(String),
    Clip { id: String, a: f64, b: f64 },
}

fn query_param(q: &str, key: &str) -> Option<String> {
    let prefix = format!("{key}=");
    q.split('&')
        .find_map(|kv| kv.strip_prefix(&prefix))
        .map(crate::api::http::urldecode)
}

pub fn parse_action(arg: &str) -> DeepLinkAction {
    let a = arg.trim().trim_matches('"');
    let rest = a
        .strip_prefix("wetube-stream:")
        .or_else(|| a.strip_prefix("WETUBE-STREAM:"))
        .or_else(|| a.strip_prefix("streamtube:"))
        .or_else(|| a.strip_prefix("STREAMTUBE:"))
        .map(|r| r.trim_start_matches('/'));
    if let Some(rest) = rest {
        if let Some(q) = rest
            .strip_prefix("queue?")
            .or_else(|| rest.strip_prefix("queue/?"))
            && let Some(id) = query_param(q, "id")
                .or_else(|| query_param(q, "v"))
                .filter(|s| crate::store::is_valid_video_id(s))
        {
            return DeepLinkAction::Queue(id);
        }
        if let Some(q) = rest
            .strip_prefix("pip?")
            .or_else(|| rest.strip_prefix("pip/?"))
            && let Some(id) = query_param(q, "id")
                .or_else(|| query_param(q, "v"))
                .filter(|s| crate::store::is_valid_video_id(s))
        {
            return DeepLinkAction::Pip(id);
        }
        if let Some(q) = rest
            .strip_prefix("audio?")
            .or_else(|| rest.strip_prefix("audio/?"))
            && let Some(id) = query_param(q, "id")
                .or_else(|| query_param(q, "v"))
                .filter(|s| crate::store::is_valid_video_id(s))
        {
            return DeepLinkAction::Audio(id);
        }
        if let Some(q) = rest
            .strip_prefix("search?")
            .or_else(|| rest.strip_prefix("search/?"))
            && let Some(query) = query_param(q, "q").filter(|s| !s.is_empty())
        {
            return DeepLinkAction::Search(query);
        }
        if let Some(q) = rest
            .strip_prefix("clip?")
            .or_else(|| rest.strip_prefix("clip/?"))
        {
            let id = query_param(q, "id")
                .or_else(|| query_param(q, "v"))
                .unwrap_or_default();
            let start = query_param(q, "a")
                .and_then(|v| v.parse::<f64>().ok())
                .filter(|v| v.is_finite())
                .unwrap_or(0.0);
            let end = query_param(q, "b")
                .and_then(|v| v.parse::<f64>().ok())
                .filter(|v| v.is_finite())
                .unwrap_or(0.0);
            if crate::store::is_valid_video_id(&id) && end > start && start >= 0.0 {
                return DeepLinkAction::Clip {
                    id,
                    a: start,
                    b: end,
                };
            }
        }
    }
    DeepLinkAction::Open(normalize(arg))
}

/// Turns a `wetube-stream:` link (or legacy `streamtube:` link) back into the YouTube URL it wraps.
/// Accepts `wetube-stream://open?url=<encoded>`, `wetube-stream:https://…` and
/// `wetube-stream://www.youtube.com/watch?v=…`; anything else is returned unchanged.
pub fn normalize(arg: &str) -> String {
    let a = arg.trim().trim_matches('"');
    let Some(rest) = a
        .strip_prefix("wetube-stream:")
        .or_else(|| a.strip_prefix("WETUBE-STREAM:"))
        .or_else(|| a.strip_prefix("streamtube:"))
        .or_else(|| a.strip_prefix("STREAMTUBE:"))
    else {
        return a.to_string();
    };
    let rest = rest.trim_start_matches('/');
    if let Some(q) = rest
        .strip_prefix("open?")
        .or_else(|| rest.strip_prefix("open/?"))
    {
        if let Some(u) = q.split('&').find_map(|kv| kv.strip_prefix("url=")) {
            return crate::api::http::urldecode(u);
        }
        if let Some(v) = q.split('&').find_map(|kv| kv.strip_prefix("v=")) {
            return format!("https://www.youtube.com/watch?v={v}");
        }
    }
    if rest.starts_with("http:") || rest.starts_with("https:") {
        // "https:/www…" when a browser collapsed the slashes
        let (scheme, tail) = rest.split_once(':').unwrap_or(("https", ""));
        return format!("{scheme}://{}", tail.trim_start_matches('/'));
    }
    format!("https://{rest}")
}

fn port_file() -> std::path::PathBuf {
    crate::store::data_dir().join("instance")
}

/// Hands `arg` to an already running instance. True when one took it (this process should exit).
pub fn forward_to_running(arg: &str) -> bool {
    let Ok(s) = std::fs::read_to_string(port_file()) else {
        return false;
    };
    let mut parts = s.split_whitespace();
    let (Some(port), pid) = (
        parts.next().and_then(|p| p.parse::<u16>().ok()),
        parts.next().and_then(|p| p.parse::<u32>().ok()),
    ) else {
        return false;
    };
    // Left over from an instance that has exited: connecting to its closed port
    // only fails after the timeout on Windows, which delayed every launch.
    if pid.is_some_and(|p| !process_alive(p)) {
        return false;
    }
    let addr = SocketAddr::from(([127, 0, 0, 1], port));
    let Ok(mut stream) = TcpStream::connect_timeout(&addr, Duration::from_millis(400)) else {
        return false;
    };
    let _ = stream.set_read_timeout(Some(Duration::from_millis(1500)));
    #[cfg(windows)]
    if let Some(pid) = pid {
        // let the running instance bring its window to the front
        #[link(name = "user32")]
        unsafe extern "system" {
            fn AllowSetForegroundWindow(pid: u32) -> i32;
        }
        unsafe { AllowSetForegroundWindow(pid) };
    }
    #[cfg(not(windows))]
    let _ = pid;
    if stream
        .write_all(format!("STREAMTUBE {}\n", arg.replace('\n', " ")).as_bytes())
        .is_err()
    {
        return false;
    }
    let mut reply = String::new();
    BufReader::new(stream).read_line(&mut reply).is_ok() && reply.trim() == "ok"
}

/// Makes `wetube-stream://` links open this app when nothing handles them yet (the
/// portable zip; the installer registers them itself). Runs in the background.
pub fn register_scheme() {
    #[cfg(windows)]
    std::thread::spawn(|| {
        use std::process::Command;
        let Ok(exe) = std::env::current_exe() else {
            return;
        };
        let key = r"HKCU\Software\Classes\wetube-stream";
        let reg = |args: &[&str]| {
            let mut c = Command::new("reg");
            c.args(args);
            crate::api::streams::hide_window(&mut c);
            c.output().map(|o| o.status.success()).unwrap_or(false)
        };
        let exe = exe.to_string_lossy();
        let cmd = format!("\"{exe}\" \"%1\"");
        let existing_cmd = {
            let mut c = Command::new("reg");
            c.args(["query", &format!(r"{key}\shell\open\command"), "/ve"]);
            crate::api::streams::hide_window(&mut c);
            c.output()
                .ok()
                .filter(|o| o.status.success())
                .map(|o| String::from_utf8_lossy(&o.stdout).into_owned())
                .unwrap_or_default()
        };
        if existing_cmd.contains(cmd.as_str()) {
            return;
        }
        let _ = reg(&["add", key, "/ve", "/d", "URL:WeTube Stream", "/f"])
            && reg(&["add", key, "/v", "URL Protocol", "/d", "", "/f"])
            && reg(&[
                "add",
                &format!(r"{key}\DefaultIcon"),
                "/ve",
                "/d",
                &format!("{exe},0"),
                "/f",
            ])
            && reg(&[
                "add",
                &format!(r"{key}\shell\open\command"),
                "/ve",
                "/d",
                &cmd,
                "/f",
            ]);
    });
}

/// Whether a process with this id is running.
fn process_alive(pid: u32) -> bool {
    // PID zero is not an individual process on Unix (it denotes a process group).
    if pid == 0 {
        return false;
    }
    #[cfg(windows)]
    {
        const PROCESS_QUERY_LIMITED_INFORMATION: u32 = 0x1000;
        const STILL_ACTIVE: u32 = 259;
        #[link(name = "kernel32")]
        unsafe extern "system" {
            fn OpenProcess(access: u32, inherit: i32, pid: u32) -> isize;
            fn GetExitCodeProcess(process: isize, code: *mut u32) -> i32;
            fn CloseHandle(handle: isize) -> i32;
        }
        // SAFETY: plain Win32 calls on a handle we open and close here
        unsafe {
            let h = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
            if h == 0 {
                return false;
            }
            let mut code = 0u32;
            let ok = GetExitCodeProcess(h, &mut code) != 0;
            CloseHandle(h);
            !ok || code == STILL_ACTIVE
        }
    }
    #[cfg(unix)]
    {
        use std::ffi::c_int;
        // POSIX kill accepts a signed pid_t. Reject out-of-range IDs rather than
        // wrapping into negative process-group selectors.
        let Ok(pid) = c_int::try_from(pid) else {
            return false;
        };
        unsafe extern "C" {
            fn kill(pid: c_int, sig: c_int) -> c_int;
        }
        // SAFETY: a positive PID and signal zero perform an existence/permission
        // check without delivering a signal. EPERM also means the process exists.
        if unsafe { kill(pid, 0) } == 0 {
            return true;
        }
        std::io::Error::last_os_error().kind() == std::io::ErrorKind::PermissionDenied
    }
    #[cfg(not(any(windows, unix)))]
    {
        // No supported process API: let the connection attempt determine liveness.
        true
    }
}

/// Listens for links from later launches; each arrives on the returned channel.
pub fn listen() -> Option<futures::channel::mpsc::UnboundedReceiver<String>> {
    let listener = TcpListener::bind(("127.0.0.1", 0)).ok()?;
    let port = listener.local_addr().ok()?.port();
    std::fs::write(port_file(), format!("{port} {}", std::process::id())).ok()?;
    let (tx, rx) = futures::channel::mpsc::unbounded();
    std::thread::spawn(move || {
        for stream in listener.incoming().flatten() {
            let _ = stream.set_read_timeout(Some(Duration::from_secs(2)));
            let mut line = String::new();
            let mut reader = BufReader::new(&stream);
            if reader.read_line(&mut line).is_err() {
                continue;
            }
            // only our own launches speak this
            let Some(arg) = line.trim_end().strip_prefix("STREAMTUBE ") else {
                continue;
            };
            let _ = (&stream).write_all(b"ok\n");
            if tx.unbounded_send(arg.to_string()).is_err() {
                break;
            }
        }
    });
    Some(rx)
}

#[cfg(test)]
mod tests {
    use super::normalize;

    #[test]
    fn alive() {
        assert!(super::process_alive(std::process::id()));
        assert!(!super::process_alive(0));
        assert!(!super::process_alive(u32::MAX - 1));
        assert!(!super::process_alive(u32::MAX));
    }

    #[cfg(unix)]
    #[test]
    fn reaped_process_is_not_alive() {
        let mut child = std::process::Command::new("sh")
            .args(["-c", "exit 0"])
            .spawn()
            .expect("spawn test child");
        let pid = child.id();
        assert!(child.wait().expect("reap test child").success());
        assert!(!super::process_alive(pid));
    }

    #[test]
    fn scheme_links() {
        assert_eq!(
            normalize("wetube-stream://open?url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3Dabc"),
            "https://www.youtube.com/watch?v=abc"
        );
        assert_eq!(
            normalize("WETUBE-STREAM:https://youtu.be/abc"),
            "https://youtu.be/abc"
        );
        assert_eq!(
            normalize("streamtube://open?url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3Dabc"),
            "https://www.youtube.com/watch?v=abc"
        );
        assert_eq!(
            normalize("streamtube:https://youtu.be/abc"),
            "https://youtu.be/abc"
        );
        assert_eq!(
            normalize("streamtube://https:/youtu.be/abc"),
            "https://youtu.be/abc"
        );
        assert_eq!(
            normalize("streamtube://www.youtube.com/watch?v=abc"),
            "https://www.youtube.com/watch?v=abc"
        );
        assert_eq!(normalize("https://youtu.be/abc"), "https://youtu.be/abc");
    }

    #[test]
    fn deep_link_v2_parses_actions() {
        use super::{DeepLinkAction, parse_action};
        assert_eq!(
            parse_action("wetube-stream://queue?id=dQw4w9WgXcQ"),
            DeepLinkAction::Queue("dQw4w9WgXcQ".into())
        );
        assert_eq!(
            parse_action("wetube-stream://pip?v=dQw4w9WgXcQ"),
            DeepLinkAction::Pip("dQw4w9WgXcQ".into())
        );
        assert_eq!(
            parse_action("wetube-stream://audio?id=dQw4w9WgXcQ"),
            DeepLinkAction::Audio("dQw4w9WgXcQ".into())
        );
        assert_eq!(
            parse_action("wetube-stream://search?q=rust%20gpui"),
            DeepLinkAction::Search("rust gpui".into())
        );
        assert_eq!(
            parse_action("wetube-stream://clip?id=dQw4w9WgXcQ&a=10&b=25.5"),
            DeepLinkAction::Clip {
                id: "dQw4w9WgXcQ".into(),
                a: 10.0,
                b: 25.5
            }
        );
    }
}
