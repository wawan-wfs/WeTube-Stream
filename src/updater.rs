//! In-app updates from the project's GitHub releases (pre-releases included).
use crate::api::http;
use crate::store;
use crate::ui::{blocking, toast};
use anyhow::{Context as _, Result, anyhow};
use gpui_kit::*;
use serde_json::Value;
use std::sync::atomic::{AtomicBool, Ordering};

pub const REPO: &str = "wawan-wfs/WeTube-Stream";
pub const REPO_URL: &str = "https://github.com/wawan-wfs/WeTube-Stream";

#[derive(Clone, Debug)]
pub struct Release {
    pub tag: String,
    pub name: String,
    pub notes: String,
    pub page: String,
    pub prerelease: bool,
    /// Installer, package, or portable archive matched for this platform/architecture.
    pub asset: Option<Asset>,
}

#[derive(Clone, Debug)]
pub struct Asset {
    pub name: String,
    pub url: String,
    pub size: u64,
    /// SHA-256 that GitHub reports for the file (lowercase hex).
    pub sha256: Option<String>,
}

#[derive(Clone, Debug, Default)]
pub enum Status {
    #[default]
    Idle,
    Checking,
    UpToDate(Option<String>),
    Available(Release),
    Downloading(Release, f32),
    Error(String),
}

#[derive(Default)]
pub struct Updates {
    pub status: Status,
}
impl Global for Updates {}

pub enum CheckOutcome {
    UpToDate(Option<String>),
    Available(Release),
}

static BUSY: AtomicBool = AtomicBool::new(false);

pub fn current_version() -> &'static str {
    env!("CARGO_PKG_VERSION")
}

/// (major, minor, patch, stage, stage number). A plain release ranks above any
/// alpha / beta / rc of the same number.
fn strip_release_prefix(v: &str) -> &str {
    let s = v.trim();
    for prefix in ["desktop-v", "mobile-v", "android-v"] {
        if let Some(rest) = s.get(prefix.len()..)
            && s[..prefix.len()].eq_ignore_ascii_case(prefix)
        {
            return rest.trim_start_matches(['v', 'V']);
        }
    }
    s.trim_start_matches(['v', 'V'])
}

/// Returns whether a GitHub release tag targets the desktop app (`desktop-v*` or legacy `v<digit>*`).
pub fn is_desktop_tag(tag: &str) -> bool {
    let lower = tag.trim().to_ascii_lowercase();
    if lower.starts_with("mobile-v") || lower.starts_with("android-v") {
        return false;
    }
    if let Some(rest) = lower.strip_prefix("desktop-v") {
        return rest.chars().next().is_some_and(|c| c.is_ascii_digit());
    }
    lower
        .strip_prefix('v')
        .and_then(|rest| rest.chars().next())
        .is_some_and(|c| c.is_ascii_digit())
}

fn has_desktop_files(files: &[String]) -> bool {
    files
        .iter()
        .any(|name| !name.ends_with(".apk") && name != "SHA256SUMS.txt")
}

fn has_desktop_assets_json(release: &Value) -> bool {
    let Some(assets) = release.get("assets").and_then(Value::as_array) else {
        return true;
    };
    if assets.is_empty() {
        return true;
    }
    assets
        .iter()
        .filter_map(|a| a.get("name").and_then(Value::as_str))
        .any(|name| !name.ends_with(".apk") && name != "SHA256SUMS.txt")
}

fn parse_version(v: &str) -> (u64, u64, u64, u32, u64) {
    let v = strip_release_prefix(v);
    let (core, pre) = v.split_once('-').unwrap_or((v, ""));
    let mut n = core.split('.').map(|p| p.parse::<u64>().unwrap_or(0));
    let (a, b, c) = (
        n.next().unwrap_or(0),
        n.next().unwrap_or(0),
        n.next().unwrap_or(0),
    );
    let pre = pre.to_ascii_lowercase();
    let stage = if pre.is_empty() {
        9
    } else if pre.starts_with("rc") {
        3
    } else if pre.starts_with("beta") {
        2
    } else if pre.starts_with("alpha") {
        1
    } else {
        0
    };
    let num = pre
        .chars()
        .filter(|c| c.is_ascii_digit())
        .collect::<String>()
        .parse()
        .unwrap_or(0);
    (a, b, c, stage, num)
}

pub fn is_newer(tag: &str, current: &str) -> bool {
    parse_version(tag) > parse_version(current)
}

pub fn is_windows_portable() -> bool {
    cfg!(windows)
        && std::env::current_exe()
            .ok()
            .and_then(|p| p.parent().map(|d| !d.join("unins000.exe").exists()))
            .unwrap_or(false)
}

fn asset_from_value(a: &Value) -> Option<Asset> {
    let name = a.get("name")?.as_str()?;
    let url = a.get("browser_download_url")?.as_str()?;
    // Only files of this project's releases, saved under a plain file name.
    let plain = !name.is_empty() && !name.contains(['/', '\\', ':']) && !name.starts_with('.');
    if !plain || !url.starts_with(&format!("https://github.com/{REPO}/releases/download/")) {
        return None;
    }
    let sha256 = a
        .get("digest")
        .and_then(Value::as_str)
        .and_then(|d| d.strip_prefix("sha256:"))
        .filter(|h| h.len() == 64 && h.bytes().all(|b| b.is_ascii_hexdigit()))
        .map(str::to_ascii_lowercase);
    Some(Asset {
        name: name.to_string(),
        url: url.to_string(),
        size: a.get("size").and_then(Value::as_u64).unwrap_or(0),
        sha256,
    })
}

fn pick_asset_for(assets: &[Value], os: &str, arch: &str, portable: bool) -> Option<Asset> {
    let candidates: Vec<Asset> = assets.iter().filter_map(asset_from_value).collect();
    let find = |pred: &dyn Fn(&str) -> bool| {
        candidates
            .iter()
            .find(|a| pred(&a.name.to_ascii_lowercase()))
            .cloned()
    };
    match os {
        "windows" => {
            let arch_tok = if arch == "aarch64" { "arm64" } else { "x64" };
            let is_win_portable_arch = |n: &str| {
                n.contains("windows")
                    && n.contains(arch_tok)
                    && n.ends_with(".zip")
                    && n.contains("portable")
            };
            let is_win_setup_arch =
                |n: &str| n.contains(arch_tok) && n.ends_with(".exe") && n.contains("setup");
            let is_win_portable =
                |n: &str| n.contains("windows") && n.ends_with(".zip") && n.contains("portable");
            let is_win_zip = |n: &str| n.contains("windows") && n.ends_with(".zip");
            let is_win_setup = |n: &str| n.ends_with(".exe") && n.contains("setup");
            if portable {
                find(&is_win_portable_arch)
                    .or_else(|| find(&is_win_setup_arch))
                    .or_else(|| find(&is_win_portable))
                    .or_else(|| find(&is_win_zip))
                    .or_else(|| find(&is_win_setup))
            } else {
                find(&is_win_setup_arch)
                    .or_else(|| find(&is_win_portable_arch))
                    .or_else(|| find(&is_win_setup))
                    .or_else(|| find(&is_win_portable))
                    .or_else(|| find(&is_win_zip))
            }
        }
        "macos" => {
            let arch_tok = if arch == "aarch64" { "arm64" } else { "x86_64" };
            let is_dmg =
                |n: &str| n.contains("macos") && n.contains(arch_tok) && n.ends_with(".dmg");
            let is_zip =
                |n: &str| n.contains("macos") && n.contains(arch_tok) && n.ends_with(".zip");
            if portable {
                find(&is_zip).or_else(|| find(&is_dmg))
            } else {
                find(&is_dmg).or_else(|| find(&is_zip))
            }
        }
        _ => {
            let is_appimage = |n: &str| n.contains("linux") && n.ends_with(".appimage");
            let is_tar = |n: &str| n.contains("linux") && n.ends_with(".tar.gz");
            if portable {
                find(&is_tar).or_else(|| find(&is_appimage))
            } else {
                find(&is_appimage).or_else(|| find(&is_tar))
            }
        }
    }
}

fn pick_asset(assets: &[Value]) -> Option<Asset> {
    let os = std::env::consts::OS;
    let arch = std::env::consts::ARCH;
    let portable = match os {
        "windows" => is_windows_portable(),
        "linux" => std::env::var_os("APPIMAGE").is_none(),
        _ => false,
    };
    pick_asset_for(assets, os, arch, portable)
}

pub fn supports_in_app_update(asset: &Asset) -> bool {
    let n = asset.name.to_ascii_lowercase();
    if cfg!(windows) {
        n.ends_with(".exe") || n.ends_with(".zip")
    } else if cfg!(target_os = "linux") {
        n.ends_with(".appimage") || n.ends_with(".tar.gz")
    } else if cfg!(target_os = "macos") {
        n.ends_with(".dmg") || n.ends_with(".zip")
    } else {
        false
    }
}

/// SHA-256 of a file, as lowercase hex.
pub(crate) fn file_sha256(path: &std::path::Path) -> Result<String> {
    use sha2::{Digest, Sha256};
    use std::io::Read;
    let mut f = std::fs::File::open(path)?;
    let mut h = Sha256::new();
    let mut buf = vec![0u8; 256 * 1024];
    loop {
        let n = f.read(&mut buf)?;
        if n == 0 {
            break;
        }
        h.update(&buf[..n]);
    }
    Ok(h.finalize().iter().map(|b| format!("{b:02x}")).collect())
}

#[derive(Clone, Debug, PartialEq, Eq)]
struct AtomEntry {
    tag: String,
    title: String,
    notes: String,
}

fn unescape_html_basic(s: &str) -> String {
    s.replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&#x27;", "'")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
}

fn strip_html_tags(s: &str) -> String {
    let with_breaks = s
        .replace("<br>", "\n")
        .replace("<br/>", "\n")
        .replace("<br />", "\n")
        .replace("</p>", "\n")
        .replace("</li>", "\n")
        .replace("</h2>", "\n")
        .replace("</h3>", "\n")
        .replace("</tr>", "\n");
    let mut out = String::with_capacity(with_breaks.len());
    let mut in_tag = false;
    for ch in with_breaks.chars() {
        match ch {
            '<' => in_tag = true,
            '>' => in_tag = false,
            _ if !in_tag => out.push(ch),
            _ => {}
        }
    }
    let mut normalized = String::with_capacity(out.len());
    let mut blank_run = 0usize;
    for line in out.lines() {
        let trimmed = line.trim_end();
        if trimmed.is_empty() {
            blank_run += 1;
            if blank_run <= 1 && !normalized.is_empty() {
                normalized.push('\n');
            }
        } else {
            blank_run = 0;
            if !normalized.is_empty() {
                normalized.push('\n');
            }
            normalized.push_str(trimmed);
        }
    }
    normalized.trim().to_string()
}

fn tag_slice<'a>(block: &'a str, open_prefix: &str, close_tag: &str) -> Option<&'a str> {
    let start = block.find(open_prefix)?;
    let gt = block[start..].find('>')? + start + 1;
    let end = block[gt..].find(close_tag)? + gt;
    Some(&block[gt..end])
}

fn parse_releases_atom(xml: &str) -> Vec<AtomEntry> {
    let mut entries = Vec::new();
    let mut rest = xml;
    let tag_prefix = format!("{REPO_URL}/releases/tag/");
    while let Some(start) = rest.find("<entry>") {
        let after_start = &rest[start + "<entry>".len()..];
        let Some(end) = after_start.find("</entry>") else {
            break;
        };
        let block = &after_start[..end];
        rest = &after_start[end + "</entry>".len()..];

        let tag_from_id = tag_slice(block, "<id", "</id>").and_then(|id| {
            let trimmed = id.trim();
            if trimmed.starts_with("tag:github.com,2008:Repository/") {
                trimmed.rsplit('/').next().map(|s| s.trim().to_string())
            } else {
                None
            }
        });
        let tag_from_link = block.find(&tag_prefix).and_then(|idx| {
            let sub = &block[idx + tag_prefix.len()..];
            let end_q = sub.find('"')?;
            Some(sub[..end_q].trim().to_string())
        });
        let Some(tag) = tag_from_id.or(tag_from_link).filter(|t| !t.is_empty()) else {
            continue;
        };
        if entries.iter().any(|e: &AtomEntry| e.tag == tag) {
            continue;
        }
        let title = tag_slice(block, "<title", "</title>")
            .map(|t| unescape_html_basic(t.trim()))
            .unwrap_or_default();
        let notes = tag_slice(block, "<content", "</content>")
            .map(|c| unescape_html_basic(&strip_html_tags(&unescape_html_basic(c))))
            .unwrap_or_default();
        entries.push(AtomEntry { tag, title, notes });
    }
    entries
}

fn parse_expanded_assets(html: &str, tag: &str) -> Vec<String> {
    let prefix = format!("href=\"/{REPO}/releases/download/{tag}/");
    let mut files = Vec::new();
    let mut rest = html;
    while let Some(idx) = rest.find(&prefix) {
        let after = &rest[idx + prefix.len()..];
        let Some(end_q) = after.find('"') else {
            break;
        };
        let candidate = &after[..end_q];
        let name = candidate.split(['?', '#']).next().unwrap_or("");
        if !name.is_empty() && !files.iter().any(|f| f == name) {
            files.push(name.to_string());
        }
        rest = &after[end_q..];
    }
    files
}

fn parse_sha256sums(text: &str) -> std::collections::HashMap<String, String> {
    let mut map = std::collections::HashMap::new();
    for line in text.lines() {
        let trimmed = line.trim();
        if trimmed.len() < 66 {
            continue;
        }
        let Some((hex, rest)) = trimmed.split_at_checked(64) else {
            continue;
        };
        if !hex.bytes().all(|b| b.is_ascii_hexdigit()) || !rest.starts_with(char::is_whitespace) {
            continue;
        }
        let fname = rest.trim_start().trim_start_matches('*').trim();
        if !fname.is_empty() {
            map.insert(fname.to_string(), hex.to_ascii_lowercase());
        }
    }
    map
}

fn check_via_web_feed() -> Result<CheckOutcome> {
    let atom = http::get_text(&format!("{REPO_URL}/releases.atom"))?;
    let mut entries = parse_releases_atom(&atom);
    entries.retain(|entry| is_desktop_tag(&entry.tag));
    entries.sort_by_key(|a| std::cmp::Reverse(parse_version(&a.tag)));
    for entry in entries.into_iter().take(10) {
        let Ok(html) = http::get_text(&format!(
            "{REPO_URL}/releases/expanded_assets/{}",
            entry.tag
        )) else {
            continue;
        };
        let files = parse_expanded_assets(&html, &entry.tag);
        if files.is_empty()
            || (!entry.tag.to_ascii_lowercase().starts_with("desktop-v")
                && !has_desktop_files(&files))
        {
            continue;
        }
        if !is_newer(&entry.tag, current_version()) {
            return Ok(CheckOutcome::UpToDate(Some(entry.tag)));
        }
        let sha_map = if files.iter().any(|f| f == "SHA256SUMS.txt") {
            http::get_text(&format!(
                "{REPO_URL}/releases/download/{}/SHA256SUMS.txt",
                entry.tag
            ))
            .map(|t| parse_sha256sums(&t))
            .unwrap_or_default()
        } else {
            Default::default()
        };
        let assets: Vec<Value> = files
            .iter()
            .map(|name| {
                let mut obj = serde_json::json!({
                    "name": name,
                    "browser_download_url": format!("{REPO_URL}/releases/download/{}/{name}", entry.tag),
                    "size": 0,
                });
                if let Some(hex) = sha_map.get(name) {
                    obj["digest"] = Value::String(format!("sha256:{hex}"));
                }
                obj
            })
            .collect();
        return Ok(CheckOutcome::Available(Release {
            name: if entry.title.is_empty() {
                entry.tag.clone()
            } else {
                entry.title
            },
            page: format!("{REPO_URL}/releases/tag/{}", entry.tag),
            prerelease: strip_release_prefix(&entry.tag).contains('-'),
            tag: entry.tag,
            notes: entry.notes,
            asset: pick_asset(&assets),
        }));
    }
    Ok(CheckOutcome::UpToDate(None))
}

pub fn check_with_latest() -> Result<CheckOutcome> {
    anyhow::ensure!(
        !REPO.is_empty(),
        "Updates are disabled until the official WeTube Stream repository is configured"
    );
    let v = match http::get_json(&format!(
        "https://api.github.com/repos/{REPO}/releases?per_page=20"
    )) {
        Ok(v) => v,
        Err(e) => {
            let msg = e.to_string();
            if msg.contains("HTTP 403") || msg.contains("HTTP 429") {
                return check_via_web_feed().map_err(|_| {
                    anyhow!("GitHub API rate limit exceeded; open Releases to check manually ({e})")
                });
            }
            return Err(e);
        }
    };
    let list = v
        .as_array()
        .ok_or_else(|| anyhow!("unexpected reply from GitHub"))?;
    let newest = list
        .iter()
        .filter(|r| !r.get("draft").and_then(Value::as_bool).unwrap_or(false))
        .filter_map(|r| {
            let tag = r.get("tag_name")?.as_str()?;
            if !is_desktop_tag(tag) {
                return None;
            }
            if !tag.to_ascii_lowercase().starts_with("desktop-v") && !has_desktop_assets_json(r) {
                return None;
            }
            Some((tag.to_string(), r))
        })
        .max_by(|a, b| parse_version(&a.0).cmp(&parse_version(&b.0)));
    let Some((tag, r)) = newest else {
        return Ok(CheckOutcome::UpToDate(None));
    };
    if !is_newer(&tag, current_version()) {
        return Ok(CheckOutcome::UpToDate(Some(tag)));
    }
    let s = |k: &str| {
        r.get(k)
            .and_then(Value::as_str)
            .unwrap_or_default()
            .to_string()
    };
    let assets = r.get("assets").and_then(Value::as_array);
    let mut picked = assets.and_then(|a| pick_asset(a));
    if let Some(asset) = picked.as_mut()
        && asset.sha256.is_none()
        && let Some(sums_url) = assets.and_then(|a| {
            a.iter()
                .find(|x| x.get("name").and_then(Value::as_str) == Some("SHA256SUMS.txt"))
                .and_then(|x| x.get("browser_download_url").and_then(Value::as_str))
        })
        && let Ok(sums_txt) = http::get_text(sums_url)
    {
        let map = parse_sha256sums(&sums_txt);
        if let Some(hex) = map.get(&asset.name) {
            asset.sha256 = Some(hex.clone());
        }
    }
    Ok(CheckOutcome::Available(Release {
        name: Some(s("name"))
            .filter(|n| !n.is_empty())
            .unwrap_or_else(|| tag.clone()),
        tag,
        notes: s("body"),
        page: s("html_url"),
        prerelease: r
            .get("prerelease")
            .and_then(Value::as_bool)
            .unwrap_or(false),
        asset: picked,
    }))
}

/// The newest published release, if it is newer than this build.
#[allow(dead_code)]
pub fn check() -> Result<Option<Release>> {
    match check_with_latest()? {
        CheckOutcome::Available(r) => Ok(Some(r)),
        CheckOutcome::UpToDate(_) => Ok(None),
    }
}

fn set_status(st: Status, cx: &mut App) {
    cx.default_global::<Updates>().status = st;
    cx.refresh_windows();
}

/// Checks GitHub. `manual` reports "up to date" and errors; the startup check stays
/// quiet unless there is something new (and not skipped).
pub fn check_now(manual: bool, cx: &mut App) {
    if BUSY.swap(true, Ordering::SeqCst) {
        return;
    }
    set_status(Status::Checking, cx);
    cx.spawn(async move |cx| {
        let res = blocking(check_with_latest).await;
        BUSY.store(false, Ordering::SeqCst);
        cx.update(|cx| match res {
            Ok(CheckOutcome::Available(rel)) => {
                let skipped = store::kv_get("update_skip").as_deref() == Some(rel.tag.as_str());
                set_status(Status::Available(rel.clone()), cx);
                if manual || !skipped {
                    show_dialog(cx);
                }
            }
            Ok(CheckOutcome::UpToDate(latest)) => {
                set_status(Status::UpToDate(latest.clone()), cx);
                if manual {
                    toast(
                        cx,
                        format!("WeTube Stream {} is up to date", current_version()),
                    );
                }
            }
            Err(e) => {
                set_status(
                    if manual {
                        Status::Error(e.to_string())
                    } else {
                        Status::Idle
                    },
                    cx,
                );
                if manual {
                    toast(cx, format!("Could not check for updates: {e}"));
                }
            }
        });
    })
    .detach();
}

/// Startup check, a few seconds after launch.
pub fn check_on_startup(cx: &mut App) {
    if REPO.is_empty() || !store::settings_snapshot().check_updates {
        return;
    }
    cx.spawn(async move |cx| {
        cx.background_executor()
            .timer(std::time::Duration::from_secs(6))
            .await;
        cx.update(|cx| check_now(false, cx));
    })
    .detach();
}

fn show_dialog(cx: &mut App) {
    if let Some(w) = crate::ui::app::main_window(cx).or_else(|| cx.active_window()) {
        let _ = w.update(cx, |_, window, cx| {
            crate::ui::app::open_dialog(crate::ui::app::Dialog::Update, window, cx)
        });
    }
}

pub fn skip(cx: &mut App) {
    if let Status::Available(r) = &cx.default_global::<Updates>().status {
        store::kv_set("update_skip", &r.tag);
    }
}

/// Downloads the new version, verifies its SHA-256 checksum, and starts installing it.
/// - Windows Setup `.exe`: runs silent Inno Setup installer and relaunches.
/// - Windows Portable `.zip`: extracts and atomically swaps binaries via helper script, then relaunches.
/// - Linux AppImage / macOS `.dmg` / `.zip` / `.tar.gz`: updates AppImage in place when running from `$APPIMAGE`, otherwise opens the verified download.
pub fn install(cx: &mut App) {
    if BUSY.swap(true, Ordering::SeqCst) {
        return;
    }
    let rel = match &cx.default_global::<Updates>().status {
        Status::Available(r) => r.clone(),
        _ => {
            BUSY.store(false, Ordering::SeqCst);
            return;
        }
    };
    let Some(Asset {
        name,
        url,
        size,
        sha256,
    }) = rel.asset.clone().filter(supports_in_app_update)
    else {
        BUSY.store(false, Ordering::SeqCst);
        let _ = open::that(&rel.page);
        return;
    };
    set_status(Status::Downloading(rel.clone(), 0.0), cx);
    type StageOutcome = Result<(std::path::PathBuf, Option<std::path::PathBuf>)>;
    let progress = std::sync::Arc::new(parking_lot::Mutex::new(0.0f32));
    let p2 = progress.clone();
    let result: std::sync::Arc<parking_lot::Mutex<Option<StageOutcome>>> = Default::default();
    let r2 = result.clone();
    std::thread::spawn(move || {
        let res = (|| -> StageOutcome {
            let dir = store::data_dir().join("updates");
            let _ = std::fs::remove_dir_all(&dir);
            std::fs::create_dir_all(&dir)?;
            let path = dir.join(&name);
            let mut f = std::fs::File::create(&path)?;
            http::download_to(&url, &mut f, |done, total| {
                let total = total.unwrap_or(size).max(1);
                *p2.lock() = (done as f32 / total as f32).min(1.0);
                true
            })
            .context("download failed")?;
            drop(f);
            if size > 0 && std::fs::metadata(&path)?.len() != size {
                anyhow::bail!("the download is incomplete");
            }
            let Some(want) = sha256 else {
                let _ = std::fs::remove_file(&path);
                anyhow::bail!(
                    "GitHub gave no checksum for this package. Download it from the Releases page"
                );
            };
            if file_sha256(&path)? != want {
                let _ = std::fs::remove_file(&path);
                anyhow::bail!("the download doesn't match the release checksum");
            }
            let extracted_root = if cfg!(windows) && name.to_ascii_lowercase().ends_with(".zip") {
                Some(unpack_windows_portable_zip(&path)?)
            } else {
                None
            };
            Ok((path, extracted_root))
        })();
        *r2.lock() = Some(res);
    });
    cx.spawn(async move |cx| {
        let res = loop {
            cx.background_executor()
                .timer(std::time::Duration::from_millis(250))
                .await;
            if let Some(r) = result.lock().take() {
                break r;
            }
            let p = *progress.lock();
            let rel2 = rel.clone();
            cx.update(|cx| set_status(Status::Downloading(rel2, p), cx));
        };
        BUSY.store(false, Ordering::SeqCst);
        cx.update(|cx| match res {
            Ok((path, extracted_root)) => {
                apply_downloaded_update(&path, extracted_root.as_deref(), &rel, cx)
            }
            Err(e) => {
                set_status(Status::Available(rel), cx);
                toast(cx, format!("Update failed: {e}"));
            }
        });
    })
    .detach();
}

fn apply_downloaded_update(
    path: &std::path::Path,
    extracted_root: Option<&std::path::Path>,
    rel: &Release,
    cx: &mut App,
) {
    let lower = path
        .file_name()
        .and_then(|s| s.to_str())
        .unwrap_or("")
        .to_ascii_lowercase();
    if cfg!(windows) {
        if lower.ends_with(".exe") {
            run_windows_installer(path, rel, cx);
            return;
        }
        if lower.ends_with(".zip") {
            match run_windows_portable_update(path, extracted_root) {
                Ok(()) => {
                    store::kv_set("update_skip", "");
                    crate::os_desktop::mark_quitting();
                    crate::os_desktop::shutdown();
                    cx.quit();
                }
                Err(e) => {
                    set_status(Status::Available(rel.clone()), cx);
                    toast(cx, format!("Portable update failed: {e}"));
                }
            }
            return;
        }
    }
    #[cfg(target_os = "linux")]
    if lower.ends_with(".appimage")
        && let Some(cur_appimage) = std::env::var_os("APPIMAGE").filter(|s| !s.is_empty())
    {
        match apply_linux_appimage(path, std::path::Path::new(&cur_appimage)) {
            Ok(()) => {
                store::kv_set("update_skip", "");
                crate::os_desktop::mark_quitting();
                crate::os_desktop::shutdown();
                cx.quit();
                return;
            }
            Err(e) => {
                toast(
                    cx,
                    format!("AppImage auto-replace failed ({e}); opening download instead"),
                );
            }
        }
    }
    set_status(Status::Available(rel.clone()), cx);
    let _ = open::that(path);
    toast(
        cx,
        format!("Downloaded verified update to {}", path.display()),
    );
}

#[cfg(target_os = "linux")]
fn apply_linux_appimage(downloaded: &std::path::Path, target: &std::path::Path) -> Result<()> {
    use std::os::unix::fs::PermissionsExt;
    let staged = target.with_extension("AppImage.new");
    std::fs::copy(downloaded, &staged)?;
    std::fs::set_permissions(&staged, std::fs::Permissions::from_mode(0o755))?;
    std::fs::rename(&staged, target)?;
    std::process::Command::new(target).spawn()?;
    Ok(())
}

fn run_windows_installer(path: &std::path::Path, rel: &Release, cx: &mut App) {
    let mut c = std::process::Command::new(path);
    c.args([
        "/SILENT",
        "/SUPPRESSMSGBOXES",
        "/NORESTART",
        "/CLOSEAPPLICATIONS",
        "/RESTARTAPPLICATIONS",
    ]);
    match c.spawn() {
        Ok(_) => {
            store::kv_set("update_skip", "");
            crate::os_desktop::mark_quitting();
            crate::os_desktop::shutdown();
            cx.quit();
        }
        Err(e) => {
            set_status(Status::Available(rel.clone()), cx);
            toast(cx, format!("Could not start the installer: {e}"));
        }
    }
}

fn unpack_windows_portable_zip(zip_path: &std::path::Path) -> Result<std::path::PathBuf> {
    let work_dir = zip_path
        .parent()
        .ok_or_else(|| anyhow!("missing temp update directory"))?;
    let extract_dir = work_dir.join("extracted");
    let _ = std::fs::remove_dir_all(&extract_dir);
    std::fs::create_dir_all(&extract_dir)?;

    let mut expand = std::process::Command::new("powershell.exe");
    expand
        .args([
            "-NoProfile",
            "-NonInteractive",
            "-Command",
            "Expand-Archive -LiteralPath $env:WT_ZIP -DestinationPath $env:WT_OUT -Force",
        ])
        .env("WT_ZIP", zip_path)
        .env("WT_OUT", &extract_dir);
    crate::api::streams::hide_window(&mut expand);
    let status = expand
        .status()
        .context("failed to unpack portable archive")?;
    anyhow::ensure!(status.success(), "Expand-Archive exited with {status}");

    // Locate extracted root (either direct files or a single subfolder).
    if extract_dir.join("wetube-stream.exe").is_file() {
        Ok(extract_dir)
    } else {
        std::fs::read_dir(&extract_dir)?
            .flatten()
            .map(|e| e.path())
            .find(|p| p.is_dir() && p.join("wetube-stream.exe").is_file())
            .ok_or_else(|| anyhow!("wetube-stream.exe missing from portable archive"))
    }
}

fn run_windows_portable_update(
    zip_path: &std::path::Path,
    extracted_root: Option<&std::path::Path>,
) -> Result<()> {
    let exe = std::env::current_exe().context("cannot determine current executable path")?;
    let target_dir = exe
        .parent()
        .ok_or_else(|| anyhow!("missing executable directory"))?;
    let work_dir = zip_path
        .parent()
        .ok_or_else(|| anyhow!("missing temp update directory"))?;
    let src_root = match extracted_root {
        Some(p) => p.to_path_buf(),
        None => unpack_windows_portable_zip(zip_path)?,
    };

    let ps1 = work_dir.join("apply-portable.ps1");
    let script = r#"
param([int]$OldPid, [string]$SrcDir, [string]$DstDir, [string]$ExeName)
for ($i = 0; $i -lt 60; $i++) {
  if (-not (Get-Process -Id $OldPid -ErrorAction SilentlyContinue)) { break }
  Start-Sleep -Milliseconds 250
}
if (Get-Process -Id $OldPid -ErrorAction SilentlyContinue) { exit 1 }
Get-ChildItem -LiteralPath $SrcDir -Force | Copy-Item -Destination $DstDir -Recurse -Force
Start-Process -FilePath (Join-Path $DstDir $ExeName)
"#;
    std::fs::write(&ps1, script)?;

    let pid = std::process::id().to_string();
    let exe_name = exe
        .file_name()
        .and_then(|s| s.to_str())
        .unwrap_or("wetube-stream.exe");
    let mut cmd = std::process::Command::new("powershell.exe");
    cmd.args([
        "-NoProfile",
        "-ExecutionPolicy",
        "Bypass",
        "-File",
        &ps1.to_string_lossy(),
        "-OldPid",
        &pid,
        "-SrcDir",
        &src_root.to_string_lossy(),
        "-DstDir",
        &target_dir.to_string_lossy(),
        "-ExeName",
        exe_name,
    ]);
    crate::api::streams::hide_window(&mut cmd);
    cmd.spawn()
        .context("failed to launch portable updater helper")?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::{REPO, is_newer, pick_asset_for};

    #[test]
    fn official_repository_is_configured() {
        assert_eq!(REPO, "wawan-wfs/WeTube-Stream");
    }

    #[test]
    fn versions() {
        assert!(is_newer("v0.1.0", "0.1.0-alpha"));
        assert!(is_newer("v0.1.0-beta", "0.1.0-alpha"));
        assert!(is_newer("v0.1.0-alpha.2", "0.1.0-alpha"));
        assert!(is_newer("v0.2.0-alpha", "0.1.0"));
        assert!(!is_newer("v0.1.0-alpha", "0.1.0-alpha"));
        assert!(!is_newer("v0.1.0-alpha", "0.1.0"));
    }

    #[test]
    fn assets_come_from_this_repo_with_a_checksum() {
        let asset = |name: &str, url: &str| {
            serde_json::json!({
                "name": name,
                "browser_download_url": url,
                "size": 5,
                "digest": format!("sha256:{}", "AB".repeat(32))
            })
        };
        let setup = "WeTubeStream-1.0.0-windows-x64-setup.exe";
        let portable = "WeTubeStream-1.0.0-windows-x64-portable.zip";
        let mac_dmg = "WeTubeStream-1.0.0-macos-arm64.dmg";
        let linux_app = "WeTubeStream-1.0.0-linux-x86_64.AppImage";
        let assets = vec![
            asset(
                setup,
                &format!("https://github.com/{REPO}/releases/download/v1.0.0/{setup}"),
            ),
            asset(
                portable,
                &format!("https://github.com/{REPO}/releases/download/v1.0.0/{portable}"),
            ),
            asset(
                mac_dmg,
                &format!("https://github.com/{REPO}/releases/download/v1.0.0/{mac_dmg}"),
            ),
            asset(
                linux_app,
                &format!("https://github.com/{REPO}/releases/download/v1.0.0/{linux_app}"),
            ),
        ];

        assert_eq!(
            pick_asset_for(&assets, "windows", "x86_64", false)
                .unwrap()
                .name,
            setup
        );
        assert_eq!(
            pick_asset_for(&assets, "windows", "x86_64", true)
                .unwrap()
                .name,
            portable
        );
        assert_eq!(
            pick_asset_for(&assets, "macos", "aarch64", false)
                .unwrap()
                .name,
            mac_dmg
        );
        assert_eq!(
            pick_asset_for(&assets, "linux", "x86_64", false)
                .unwrap()
                .name,
            linux_app
        );
        assert_eq!(
            pick_asset_for(&assets, "windows", "x86_64", false)
                .unwrap()
                .sha256
                .as_deref(),
            Some("ab".repeat(32).as_str())
        );

        // Reject other repositories and path traversal filenames.
        assert!(
            pick_asset_for(
                &[asset(
                    setup,
                    &format!("https://github.com/someone/else/releases/download/v1.0.0/{setup}")
                )],
                "windows",
                "x86_64",
                false
            )
            .is_none()
        );
        assert!(
            pick_asset_for(
                &[asset(
                    &format!("..\\{setup}"),
                    &format!("https://github.com/{REPO}/releases/download/v1.0.0/x")
                )],
                "windows",
                "x86_64",
                false
            )
            .is_none()
        );
    }

    #[test]
    fn web_fallback_parses_atom_assets_and_sha256sums() {
        let atom = r#"<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <entry>
    <id>tag:github.com,2008:Repository/1480787845/v0.9.0-alpha</id>
    <title>WeTube Stream 0.9.0-alpha</title>
    <content type="html">&lt;p&gt;Fix &amp;amp; polish&lt;/p&gt;</content>
  </entry>
  <entry>
    <id>tag:github.com,2008:Repository/1480787845/v0.7.3-alpha</id>
    <title>WeTube Stream 0.7.3-alpha</title>
    <content type="html">&lt;ul&gt;&lt;li&gt;Hotfix&lt;/li&gt;&lt;/ul&gt;</content>
  </entry>
</feed>"#
            .to_string();
        let entries = super::parse_releases_atom(&atom);
        assert_eq!(entries.len(), 2);
        assert_eq!(entries[0].tag, "v0.9.0-alpha");
        assert_eq!(entries[0].title, "WeTube Stream 0.9.0-alpha");
        assert_eq!(entries[0].notes, "Fix & polish");

        let html = format!(
            r#"<a href="/{REPO}/releases/download/v0.9.0-alpha/SHA256SUMS.txt">SHA256SUMS.txt</a>
<a href="/{REPO}/releases/download/v0.9.0-alpha/WeTubeStream-0.9.0-alpha-windows-x64-setup.exe">Setup</a>
<a href="/{REPO}/releases/download/v0.9.0-alpha/WeTubeStream-0.9.0-alpha-windows-x64-portable.zip">Zip</a>"#
        );
        let files = super::parse_expanded_assets(&html, "v0.9.0-alpha");
        assert_eq!(
            files,
            vec![
                "SHA256SUMS.txt",
                "WeTubeStream-0.9.0-alpha-windows-x64-setup.exe",
                "WeTubeStream-0.9.0-alpha-windows-x64-portable.zip"
            ]
        );

        let digest_hex = "a1".repeat(32);
        let sums = format!("{digest_hex}  WeTubeStream-0.9.0-alpha-windows-x64-setup.exe\n");
        let sha_map = super::parse_sha256sums(&sums);
        assert_eq!(
            sha_map
                .get("WeTubeStream-0.9.0-alpha-windows-x64-setup.exe")
                .map(String::as_str),
            Some(digest_hex.as_str())
        );

        let assets: Vec<serde_json::Value> = files
            .iter()
            .map(|name| {
                let mut obj = serde_json::json!({
                    "name": name,
                    "browser_download_url": format!("{}/releases/download/v0.9.0-alpha/{name}", super::REPO_URL),
                    "size": 0
                });
                if let Some(hex) = sha_map.get(name) {
                    obj["digest"] = serde_json::Value::String(format!("sha256:{hex}"));
                }
                obj
            })
            .collect();
        let picked = pick_asset_for(&assets, "windows", "x86_64", false).unwrap();
        assert_eq!(
            picked.name,
            "WeTubeStream-0.9.0-alpha-windows-x64-setup.exe"
        );
        assert_eq!(picked.sha256.as_deref(), Some(digest_hex.as_str()));
    }

    #[test]
    fn parse_sha256sums_normalizes_hex_and_handles_binary_prefix() {
        let hex_a = "AA".repeat(32);
        let hex_b = "11".repeat(32);
        let txt = format!(
            "{hex_a}  wetube-stream-setup.exe\n{hex_b} *wetube-stream-portable.zip\n1234  bad.exe\n"
        );
        let map = super::parse_sha256sums(&txt);
        assert_eq!(
            map.get("wetube-stream-setup.exe").map(String::as_str),
            Some(hex_a.to_ascii_lowercase().as_str())
        );
        assert_eq!(
            map.get("wetube-stream-portable.zip").map(String::as_str),
            Some(hex_b.to_ascii_lowercase().as_str())
        );
        assert!(!map.contains_key("bad.exe"));
    }

    #[test]
    fn desktop_tag_filter_and_version_parse_ignore_mobile_releases() {
        assert!(super::is_desktop_tag("desktop-v1.1.0"));
        assert!(super::is_desktop_tag("desktop-v1.1.0-rc1"));
        assert!(super::is_desktop_tag("v1.0.0"));
        assert!(!super::is_desktop_tag("mobile-v2.0.0"));
        assert!(!super::is_desktop_tag("android-v2.0.0"));
        assert!(super::is_newer("desktop-v1.1.0", "1.0.0"));
        assert!(!super::is_newer("desktop-v1.0.0", "1.0.0"));
        assert!(!super::strip_release_prefix("desktop-v1.0.0").contains('-'));
        assert!(super::strip_release_prefix("desktop-v1.1.0-beta1").contains('-'));
    }
}
