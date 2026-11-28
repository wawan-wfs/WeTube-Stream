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
fn parse_version(v: &str) -> (u64, u64, u64, u32, u64) {
    let v = v.trim().trim_start_matches(['v', 'V']);
    let (core, pre) = v.split_once('-').unwrap_or((v, ""));
    let mut n = core.split('.').map(|p| p.parse::<u64>().unwrap_or(0));
    let (a, b, c) = (n.next().unwrap_or(0), n.next().unwrap_or(0), n.next().unwrap_or(0));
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
    let num = pre.chars().filter(|c| c.is_ascii_digit()).collect::<String>().parse().unwrap_or(0);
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
    let find = |pred: &dyn Fn(&str) -> bool| candidates.iter().find(|a| pred(&a.name.to_ascii_lowercase())).cloned();
    match os {
        "windows" => {
            let is_win_portable = |n: &str| n.contains("windows") && n.ends_with(".zip") && n.contains("portable");
            let is_win_zip = |n: &str| n.contains("windows") && n.ends_with(".zip");
            let is_win_setup = |n: &str| n.ends_with(".exe") && n.contains("setup");
            if portable {
                find(&is_win_portable).or_else(|| find(&is_win_zip)).or_else(|| find(&is_win_setup))
            } else {
                find(&is_win_setup).or_else(|| find(&is_win_portable)).or_else(|| find(&is_win_zip))
            }
        }
        "macos" => {
            let arch_tok = if arch == "aarch64" { "arm64" } else { "x86_64" };
            let is_dmg = |n: &str| n.contains("macos") && n.contains(arch_tok) && n.ends_with(".dmg");
            let is_zip = |n: &str| n.contains("macos") && n.contains(arch_tok) && n.ends_with(".zip");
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

pub fn check_with_latest() -> Result<CheckOutcome> {
    anyhow::ensure!(!REPO.is_empty(), "Updates are disabled until the official WeTube Stream repository is configured");
    let v = http::get_json(&format!("https://api.github.com/repos/{REPO}/releases?per_page=15"))?;
    let list = v.as_array().ok_or_else(|| anyhow!("unexpected reply from GitHub"))?;
    let newest = list
        .iter()
        .filter(|r| !r.get("draft").and_then(Value::as_bool).unwrap_or(false))
        .filter_map(|r| Some((r.get("tag_name")?.as_str()?.to_string(), r)))
        .max_by(|a, b| parse_version(&a.0).cmp(&parse_version(&b.0)));
    let Some((tag, r)) = newest else {
        return Ok(CheckOutcome::UpToDate(None));
    };
    if !is_newer(&tag, current_version()) {
        return Ok(CheckOutcome::UpToDate(Some(tag)));
    }
    let s = |k: &str| r.get(k).and_then(Value::as_str).unwrap_or_default().to_string();
    Ok(CheckOutcome::Available(Release {
        name: Some(s("name")).filter(|n| !n.is_empty()).unwrap_or_else(|| tag.clone()),
        tag,
        notes: s("body"),
        page: s("html_url"),
        prerelease: r.get("prerelease").and_then(Value::as_bool).unwrap_or(false),
        asset: r.get("assets").and_then(Value::as_array).and_then(|a| pick_asset(a)),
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
        let _ = cx.update(|cx| match res {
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
                    toast(cx, format!("WeTube Stream {} is up to date", current_version()));
                }
            }
            Err(e) => {
                set_status(if manual { Status::Error(e.to_string()) } else { Status::Idle }, cx);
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
        cx.background_executor().timer(std::time::Duration::from_secs(6)).await;
        let _ = cx.update(|cx| check_now(false, cx));
    })
    .detach();
}

fn show_dialog(cx: &mut App) {
    if let Some(w) = crate::ui::app::main_window(cx).or_else(|| cx.active_window()) {
        let _ = w.update(cx, |_, window, cx| crate::ui::app::open_dialog(crate::ui::app::Dialog::Update, window, cx));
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
    let rel = match &cx.default_global::<Updates>().status {
        Status::Available(r) => r.clone(),
        _ => return,
    };
    let Some(Asset { name, url, size, sha256 }) = rel.asset.clone().filter(supports_in_app_update) else {
        let _ = open::that(&rel.page);
        return;
    };
    set_status(Status::Downloading(rel.clone(), 0.0), cx);
    let progress = std::sync::Arc::new(parking_lot::Mutex::new(0.0f32));
    let p2 = progress.clone();
    let result: std::sync::Arc<parking_lot::Mutex<Option<Result<std::path::PathBuf>>>> = Default::default();
    let r2 = result.clone();
    std::thread::spawn(move || {
        let res = (|| -> Result<std::path::PathBuf> {
            let dir = std::env::temp_dir().join("wetube-stream-update");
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
                anyhow::bail!("GitHub gave no checksum for this package. Download it from the Releases page");
            };
            if file_sha256(&path)? != want {
                let _ = std::fs::remove_file(&path);
                anyhow::bail!("the download doesn't match the release checksum");
            }
            Ok(path)
        })();
        *r2.lock() = Some(res);
    });
    cx.spawn(async move |cx| {
        let res = loop {
            cx.background_executor().timer(std::time::Duration::from_millis(250)).await;
            if let Some(r) = result.lock().take() {
                break r;
            }
            let p = *progress.lock();
            let rel2 = rel.clone();
            cx.update(|cx| set_status(Status::Downloading(rel2, p), cx));
        };
        cx.update(|cx| match res {
            Ok(path) => apply_downloaded_update(&path, &rel, cx),
            Err(e) => {
                set_status(Status::Available(rel), cx);
                toast(cx, format!("Update failed: {e}"));
            }
        });
    })
    .detach();
}

fn apply_downloaded_update(path: &std::path::Path, rel: &Release, cx: &mut App) {
    let lower = path.file_name().and_then(|s| s.to_str()).unwrap_or("").to_ascii_lowercase();
    if cfg!(windows) {
        if lower.ends_with(".exe") {
            run_windows_installer(path, cx);
            return;
        }
        if lower.ends_with(".zip") {
            match run_windows_portable_update(path) {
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
                cx.quit();
                return;
            }
            Err(e) => {
                toast(cx, format!("AppImage auto-replace failed ({e}); opening download instead"));
            }
        }
    }
    set_status(Status::Available(rel.clone()), cx);
    let _ = open::that(path);
    toast(cx, format!("Downloaded verified update to {}", path.display()));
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

fn run_windows_installer(path: &std::path::Path, cx: &mut App) {
    let mut c = std::process::Command::new(path);
    c.args(["/SILENT", "/SUPPRESSMSGBOXES", "/NORESTART", "/CLOSEAPPLICATIONS", "/RESTARTAPPLICATIONS"]);
    match c.spawn() {
        Ok(_) => {
            store::kv_set("update_skip", "");
            crate::os_desktop::mark_quitting();
            crate::os_desktop::shutdown();
            cx.quit();
        }
        Err(e) => toast(cx, format!("Could not start the installer: {e}")),
    }
}

fn run_windows_portable_update(zip_path: &std::path::Path) -> Result<()> {
    let exe = std::env::current_exe().context("cannot determine current executable path")?;
    let target_dir = exe.parent().ok_or_else(|| anyhow!("missing executable directory"))?;
    let work_dir = zip_path.parent().ok_or_else(|| anyhow!("missing temp update directory"))?;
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
    let status = expand.status().context("failed to unpack portable archive")?;
    anyhow::ensure!(status.success(), "Expand-Archive exited with {status}");

    // Locate extracted root (either direct files or a single subfolder).
    let src_root = if extract_dir.join("wetube-stream.exe").is_file() {
        extract_dir.clone()
    } else {
        std::fs::read_dir(&extract_dir)?
            .flatten()
            .map(|e| e.path())
            .find(|p| p.is_dir() && p.join("wetube-stream.exe").is_file())
            .ok_or_else(|| anyhow!("wetube-stream.exe missing from portable archive"))?
    };

    let ps1 = work_dir.join("apply-portable.ps1");
    let script = r#"
param([int]$OldPid, [string]$SrcDir, [string]$DstDir, [string]$ExeName)
for ($i = 0; $i -lt 60; $i++) {
  if (-not (Get-Process -Id $OldPid -ErrorAction SilentlyContinue)) { break }
  Start-Sleep -Milliseconds 250
}
Copy-Item -Path (Join-Path $SrcDir '*') -Destination $DstDir -Recurse -Force
Start-Process -FilePath (Join-Path $DstDir $ExeName)
"#;
    std::fs::write(&ps1, script)?;

    let pid = std::process::id().to_string();
    let exe_name = exe.file_name().and_then(|s| s.to_str()).unwrap_or("wetube-stream.exe");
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
    cmd.spawn().context("failed to launch portable updater helper")?;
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
            asset(setup, &format!("https://github.com/{REPO}/releases/download/v1.0.0/{setup}")),
            asset(portable, &format!("https://github.com/{REPO}/releases/download/v1.0.0/{portable}")),
            asset(mac_dmg, &format!("https://github.com/{REPO}/releases/download/v1.0.0/{mac_dmg}")),
            asset(linux_app, &format!("https://github.com/{REPO}/releases/download/v1.0.0/{linux_app}")),
        ];

        assert_eq!(pick_asset_for(&assets, "windows", "x86_64", false).unwrap().name, setup);
        assert_eq!(pick_asset_for(&assets, "windows", "x86_64", true).unwrap().name, portable);
        assert_eq!(pick_asset_for(&assets, "macos", "aarch64", false).unwrap().name, mac_dmg);
        assert_eq!(pick_asset_for(&assets, "linux", "x86_64", false).unwrap().name, linux_app);
        assert_eq!(
            pick_asset_for(&assets, "windows", "x86_64", false).unwrap().sha256.as_deref(),
            Some("ab".repeat(32).as_str())
        );

        // Reject other repositories and path traversal filenames.
        assert!(pick_asset_for(&[asset(setup, &format!("https://github.com/someone/else/releases/download/v1.0.0/{setup}"))], "windows", "x86_64", false).is_none());
        assert!(pick_asset_for(&[asset(&format!("..\\{setup}"), &format!("https://github.com/{REPO}/releases/download/v1.0.0/x"))], "windows", "x86_64", false).is_none());
    }
}
