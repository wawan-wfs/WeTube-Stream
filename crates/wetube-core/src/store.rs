//! Persistent storage: settings (JSON) + SQLite for subscriptions, history, playlists, caches.
use crate::api::types::VideoItem;
use anyhow::Result;
use parking_lot::{Mutex, RwLock};
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, OnceLock};

static INCOGNITO: AtomicBool = AtomicBool::new(false);

pub fn incognito() -> bool {
    INCOGNITO.load(Ordering::Relaxed)
}

pub fn set_incognito(on: bool) {
    INCOGNITO.store(on, Ordering::Relaxed);
    if on {
        crate::api::web::reset_reporter();
    }
}

pub fn toggle_incognito() -> bool {
    let next = !incognito();
    set_incognito(next);
    next
}

pub const EQ_BAND_COUNT: usize = 10;
pub const EQ_BAND_FREQS: [u32; EQ_BAND_COUNT] =
    [31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000];
pub const EQ_BAND_LABELS: [&str; EQ_BAND_COUNT] = [
    "31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k",
];
pub const EQ_REVERB_MODES: &[&str] = &["none", "studio", "room", "hall", "stadium"];
pub const KARAOKE_MODES: &[&str] = &["off", "soft", "remove", "classic", "vocals"];
pub const EQ_CURVE_PRESETS: &[(&str, [f32; EQ_BAND_COUNT])] = &[
    ("flat", [0.0; EQ_BAND_COUNT]),
    ("pop", [-1.5, 1.5, 4.0, 4.5, 2.5, 0.0, -1.5, -1.5, 1.0, 2.5]),
    ("rock", [4.5, 3.5, 2.0, 0.5, -1.5, -1.0, 1.5, 3.5, 4.5, 4.0]),
    ("jazz", [3.0, 2.0, 1.0, 2.0, -1.5, -1.5, 0.0, 1.5, 3.0, 3.5]),
    ("edm", [6.0, 5.0, 3.0, 0.5, -1.5, 0.5, 2.5, 3.5, 4.5, 5.0]),
    (
        "acoustic",
        [3.0, 2.5, 1.5, 0.5, 2.0, 2.0, 3.0, 3.5, 3.0, 2.0],
    ),
    (
        "vocal",
        [-2.5, -1.5, 0.5, 2.5, 4.5, 4.5, 3.0, 1.5, 0.5, -1.0],
    ),
    (
        "deep_bass",
        [7.5, 6.0, 4.0, 1.5, 0.0, -0.5, 0.0, 1.0, 1.5, 1.5],
    ),
    (
        "bright",
        [-1.0, -0.5, 0.0, 0.5, 1.0, 2.0, 3.5, 5.0, 6.0, 6.5],
    ),
];

pub fn sanitize_eq_db(v: f32) -> f32 {
    if v.is_finite() {
        v.clamp(-12.0, 12.0)
    } else {
        0.0
    }
}

pub fn sanitize_eq_bands(bands: &mut Vec<f32>) {
    for v in bands.iter_mut() {
        *v = sanitize_eq_db(*v);
    }
    bands.truncate(EQ_BAND_COUNT);
    if bands.len() < EQ_BAND_COUNT {
        bands.resize(EQ_BAND_COUNT, 0.0);
    }
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct Settings {
    // Appearance
    pub theme: String,
    pub accent: u32,
    pub ui_language: String,
    pub start_page: String,
    pub grid_columns: u32,
    // Region
    pub region: String,
    pub language: String,
    // Backend
    pub stream_backend: String,
    /// Linux: "auto", "x11" or "wayland" (see display.rs)
    pub display_server: String,
    pub ytdlp_path: String,
    pub proxy: String,
    // Player
    pub default_quality: u32,
    pub codec_pref: String,
    pub default_speed: f64,
    pub remember_speed_per_channel: bool,
    pub autoplay_next: bool,
    pub resume_playback: bool,
    pub volume: f64,
    pub hwdec: bool,
    pub audio_only: bool,
    pub captions_enabled: bool,
    pub captions_lang: String,
    pub loop_video: bool,
    pub seek_step: f64,
    // SponsorBlock / DeArrow / RYD
    pub sponsorblock: bool,
    pub sponsorblock_server: String,
    /// category -> "skip" | "ask" | "show" | "off"
    pub sb_actions: HashMap<String, String>,
    pub sb_min_duration: f64,
    pub sb_notify: bool,
    pub dearrow_titles: bool,
    pub dearrow_thumbnails: bool,
    pub ryd: bool,
    // Distraction-free / content filtering
    pub hide_shorts: bool,
    pub hide_live: bool,
    pub hide_upcoming: bool,
    pub hide_comments: bool,
    pub hide_related: bool,
    pub hide_watched_in_feed: bool,
    pub hide_view_counts: bool,
    pub hide_description: bool,
    pub hide_channel_avatars: bool,
    pub hide_chapters: bool,
    pub hide_explore: bool,
    pub blocked_keywords: Vec<String>,
    /// (channel_id, name)
    pub blocked_channels: Vec<(String, String)>,
    // Privacy
    pub history_enabled: bool,
    pub search_history_enabled: bool,
    /// look for a new version on GitHub at startup
    pub check_updates: bool,
    // Subscriptions
    pub feed_source: String,
    pub feed_include_shorts: bool,
    pub feed_include_live: bool,
    // Downloads / external
    pub download_dir: String,
    /// The user picked (or accepted) the download folder; until then the first download asks.
    pub download_dir_chosen: bool,
    pub download_format: String,
    pub external_player: String,
    // appearance / player customization
    pub ui_scale: f32,
    pub density: String,
    pub thumb_radius: f32,
    pub caption_size: u32,
    pub caption_background: bool,
    /// "sans", "serif", "mono" or "casual"
    pub caption_font: String,
    /// 0xRRGGBB
    pub caption_color: u32,
    /// percent
    pub caption_opacity: u32,
    pub caption_bg_color: u32,
    pub caption_bg_opacity: u32,
    /// edge around the text when there's no background:
    /// "outline-shadow", "outline", "shadow" or "none"
    pub caption_edge: String,
    pub controls_hide_ms: u64,
    pub show_storyboard: bool,
    // SponsorBlock account (private ID, used for voting)
    pub sb_user_id: String,
    // Premium-style features
    pub show_heatmap: bool,
    pub jump_ahead: bool,
    pub enhanced_bitrate: bool,
    /// Connect to YouTube over IPv4 only. Many ISPs' IPv6 ranges get the
    /// "confirm you're not a bot" wall while IPv4 from the same line doesn't.
    pub ipv4_only: bool,
    pub background_play: bool,
    // Tweaks (from YouTube patch sets like Morphe/ReVanced)
    pub ambient_mode: bool,
    pub shorts_in_player: bool,
    pub shorts_autoadvance: bool,
    pub remember_quality: bool,
    pub exit_fullscreen_at_end: bool,
    /// "light" | "default" | "strong": gradient behind the player controls
    pub controls_shade: String,
    pub double_click_fullscreen: bool,
    pub original_audio: bool,
    /// play a muted preview when the pointer rests on a thumbnail
    pub hover_preview: bool,
    /// show archived annotations (notes and links YouTube removed in 2019)
    pub annotations: bool,
    /// keep page scrollbars on screen instead of showing them on hover
    pub always_scrollbars: bool,
    // Studio audio & cinema viewing
    pub stable_volume: bool,
    pub audio_preset: String,
    pub audio_boost_mb: i32,
    pub eq_custom_bands: Vec<f32>,
    pub eq_preamp_db: f32,
    pub eq_bass_db: f32,
    pub eq_treble_db: f32,
    pub eq_pitch_semitones: f32,
    pub eq_surround: i32,
    pub eq_reverb: String,
    pub karaoke_mode: String,
    pub pitch_correction: bool,
    pub video_aspect: String,
    pub video_deband: bool,
    pub show_continue_watching: bool,
    pub restore_tabs: bool,
    // Wave 4 Pro & Hardening
    pub oled_black: bool,
    pub high_contrast: bool,
    pub reduced_motion: bool,
    pub audio_mono: bool,
    pub audio_balance: f32,
    pub download_embed_meta: bool,
    pub download_sb_remove: bool,
    pub download_rate_limit: String,
    pub obs_now_playing: bool,
    // Wave 5 Audio, Wellbeing & Diagnostics
    pub audio_compressor: bool,
    pub audio_silence_skip: bool,
    pub break_reminder_mins: u32,
    pub auto_backup_days: u32,
    // Wave 6 Windows OS Integration & Pro Video Engine
    pub minimize_to_tray: bool,
    pub global_media_keys: bool,
    pub video_sharpen: String,
    pub hdr_tone_mapping: String,
    // Serverless WeTube Cast / Mobile Remote Control
    pub remote_enabled: bool,
    pub remote_port: u16,
    pub remote_require_pin: bool,
    pub remote_device_name: String,
}

impl Default for Settings {
    fn default() -> Self {
        let mut sb = HashMap::new();
        for (c, _, _) in crate::api::services::SB_CATEGORIES {
            let a = match *c {
                "sponsor" | "selfpromo" | "interaction" => "skip",
                "poi_highlight" | "intro" | "outro" | "preview" | "filler" | "music_offtopic"
                | "hook" => "show",
                _ => "off",
            };
            sb.insert(c.to_string(), a.to_string());
        }
        Self {
            theme: "dark".into(),
            accent: 0xff0033,
            ui_language: "en".into(),
            start_page: "home".into(),
            grid_columns: 0,
            region: "US".into(),
            language: "en".into(),
            stream_backend: "auto".into(),
            display_server: "auto".into(),
            ytdlp_path: String::new(),
            proxy: String::new(),
            default_quality: 0,
            codec_pref: "vp9".into(),
            default_speed: 1.0,
            remember_speed_per_channel: true,
            autoplay_next: true,
            resume_playback: false,
            volume: 80.0,
            hwdec: true,
            audio_only: false,
            captions_enabled: false,
            captions_lang: "en".into(),
            loop_video: false,
            seek_step: 5.0,
            sponsorblock: true,
            sponsorblock_server: "https://sponsor.ajay.app".into(),
            sb_actions: sb,
            sb_min_duration: 0.0,
            sb_notify: true,
            annotations: true,
            always_scrollbars: false,
            dearrow_titles: false,
            dearrow_thumbnails: false,
            ryd: true,
            hide_shorts: false,
            hide_live: false,
            hide_upcoming: false,
            hide_comments: false,
            hide_related: false,
            hide_watched_in_feed: false,
            hide_view_counts: false,
            hide_description: false,
            hide_channel_avatars: false,
            hide_chapters: false,
            hide_explore: false,
            blocked_keywords: Vec::new(),
            blocked_channels: Vec::new(),
            history_enabled: true,
            search_history_enabled: true,
            check_updates: true,
            feed_source: "full".into(),
            feed_include_shorts: false,
            feed_include_live: true,
            // Linux without XDG user dirs has no "Downloads" entry; use ~/Downloads
            download_dir: dirs::download_dir()
                .or_else(|| dirs::home_dir().map(|h| h.join("Downloads")))
                .map(|d| d.join("WeTube Stream").to_string_lossy().into_owned())
                .unwrap_or_default(),
            download_dir_chosen: false,
            download_format: "1080".into(),
            external_player: String::new(),
            ui_scale: 1.0,
            density: "default".into(),
            thumb_radius: 12.0,
            caption_size: 40,
            caption_background: true,
            caption_font: "sans".into(),
            caption_color: 0xFFFFFF,
            caption_opacity: 100,
            caption_bg_color: 0x000000,
            caption_bg_opacity: 75,
            caption_edge: "outline-shadow".into(),
            controls_hide_ms: 2500,
            show_storyboard: true,
            sb_user_id: String::new(),
            show_heatmap: true,
            jump_ahead: true,
            enhanced_bitrate: false,
            ipv4_only: true,
            background_play: true,
            ambient_mode: true,
            shorts_in_player: false,
            shorts_autoadvance: false,
            remember_quality: false,
            exit_fullscreen_at_end: true,
            controls_shade: "default".into(),
            double_click_fullscreen: true,
            original_audio: true,
            hover_preview: true,
            stable_volume: false,
            audio_preset: "flat".into(),
            audio_boost_mb: 0,
            eq_custom_bands: vec![0.0; EQ_BAND_COUNT],
            eq_preamp_db: 0.0,
            eq_bass_db: 0.0,
            eq_treble_db: 0.0,
            eq_pitch_semitones: 0.0,
            eq_surround: 0,
            eq_reverb: "none".into(),
            karaoke_mode: "off".into(),
            pitch_correction: true,
            video_aspect: "fit".into(),
            video_deband: false,
            show_continue_watching: true,
            restore_tabs: false,
            oled_black: false,
            high_contrast: false,
            reduced_motion: false,
            audio_mono: false,
            audio_balance: 0.0,
            download_embed_meta: true,
            download_sb_remove: false,
            download_rate_limit: String::new(),
            obs_now_playing: false,
            audio_compressor: false,
            audio_silence_skip: false,
            break_reminder_mins: 0,
            auto_backup_days: 0,
            minimize_to_tray: false,
            global_media_keys: false,
            video_sharpen: "off".into(),
            hdr_tone_mapping: "auto".into(),
            remote_enabled: true,
            remote_port: 38422,
            remote_require_pin: true,
            remote_device_name: String::new(),
        }
    }
}

fn settings_lock() -> &'static RwLock<Arc<Settings>> {
    static S: OnceLock<RwLock<Arc<Settings>>> = OnceLock::new();
    S.get_or_init(|| {
        let mut s = load_settings();
        normalize_settings(&mut s);
        RwLock::new(Arc::new(s))
    })
}

fn settings_file() -> PathBuf {
    data_dir().join("settings.json")
}

/// Settings live in settings.json (written atomically) and are mirrored into the
/// database. The file is read first, so a damaged or replaced database never
/// takes the settings with it, and a field that no longer parses (a type changed
/// between versions) only resets that one field instead of all of them.
fn load_settings() -> Settings {
    let from_file = std::fs::read_to_string(settings_file())
        .ok()
        .and_then(|t| serde_json::from_str::<serde_json::Value>(&t).ok())
        .filter(|v| v.is_object());
    let raw = from_file.or_else(|| {
        load_setting_json::<serde_json::Value>("settings").map(|v| match v {
            serde_json::Value::String(t) => {
                serde_json::from_str(&t).unwrap_or(serde_json::Value::Null)
            }
            v => v,
        })
    });
    let Some(raw) = raw else {
        let mut s = Settings::default();
        let (ui_lang, reg, content_lang) = crate::locale::detect_device_locale_defaults();
        s.ui_language = ui_lang;
        s.region = reg;
        s.language = content_lang.clone();
        s.captions_lang = content_lang;
        return s;
    };
    let s = settings_from_value(raw);
    // the file is the copy that survives; write it the first time
    if !settings_file().exists() {
        let _ = write_settings_file(&s);
    }
    s
}

/// Builds settings from stored JSON, keeping every field that parses.
pub(crate) fn settings_from_value(raw: serde_json::Value) -> Settings {
    if let Ok(s) = serde_json::from_value::<Settings>(raw.clone()) {
        return s;
    }
    let serde_json::Value::Object(stored) = raw else {
        return Settings::default();
    };
    let Ok(serde_json::Value::Object(mut merged)) = serde_json::to_value(Settings::default())
    else {
        return Settings::default();
    };
    for (k, v) in stored {
        if !merged.contains_key(&k) {
            continue;
        }
        let prev = merged.insert(k.clone(), v);
        if serde_json::from_value::<Settings>(serde_json::Value::Object(merged.clone())).is_err() {
            // this field doesn't fit the current type: keep the default
            if let Some(p) = prev {
                merged.insert(k, p);
            }
        }
    }
    serde_json::from_value(serde_json::Value::Object(merged)).unwrap_or_default()
}

/// Merges partial backup JSON keys onto existing settings so omitted fields keep their values.
pub(crate) fn merge_settings_value(cur: &Settings, raw: serde_json::Value) -> Settings {
    let serde_json::Value::Object(stored) = raw else {
        return cur.clone();
    };
    let Ok(serde_json::Value::Object(mut merged)) = serde_json::to_value(cur) else {
        return cur.clone();
    };
    for (k, v) in stored {
        if !merged.contains_key(&k) {
            continue;
        }
        let prev = merged.insert(k.clone(), v);
        if serde_json::from_value::<Settings>(serde_json::Value::Object(merged.clone())).is_err()
            && let Some(p) = prev
        {
            merged.insert(k, p);
        }
    }
    serde_json::from_value(serde_json::Value::Object(merged)).unwrap_or_else(|_| cur.clone())
}

fn write_settings_file(s: &Settings) -> Result<()> {
    let path = settings_file();
    let tmp = path.with_extension("json.tmp");
    let bytes = serde_json::to_vec_pretty(s)?;
    let mut f = std::fs::File::create(&tmp)?;
    std::io::Write::write_all(&mut f, &bytes)?;
    let _ = f.sync_all();
    drop(f);
    std::fs::rename(&tmp, &path)?;
    Ok(())
}

fn normalize_settings(s: &mut Settings) {
    const LADDER: [u32; 7] = [144, 240, 360, 480, 720, 1080, 1440];
    if s.default_quality != 0
        && s.default_quality != 2160
        && s.default_quality != 4320
        && !LADDER.contains(&s.default_quality)
    {
        s.default_quality = LADDER
            .iter()
            .copied()
            .filter(|l| *l <= s.default_quality.max(144))
            .max()
            .unwrap_or(1080);
        if s.default_quality < 720 {
            s.default_quality = 1080;
        }
    }
    if !s.ui_scale.is_finite() || s.ui_scale <= 0.0 {
        s.ui_scale = 1.0;
    } else {
        s.ui_scale = s.ui_scale.clamp(0.75, 1.5);
    }
    if !s.default_speed.is_finite() {
        s.default_speed = 1.0;
    } else {
        s.default_speed = s.default_speed.clamp(0.25, 4.0);
    }
    if !s.seek_step.is_finite() {
        s.seek_step = 5.0;
    } else {
        s.seek_step = s.seek_step.clamp(1.0, 60.0);
    }
    s.caption_size = s.caption_size.clamp(20, 120);
    s.caption_opacity = s.caption_opacity.min(100);
    s.caption_bg_opacity = s.caption_bg_opacity.min(100);
    if !matches!(
        s.audio_preset.as_str(),
        "flat" | "cinema" | "voice" | "bass" | "night" | "custom"
    ) {
        s.audio_preset = "flat".into();
    }
    s.audio_boost_mb = s.audio_boost_mb.clamp(0, 1000);
    sanitize_eq_bands(&mut s.eq_custom_bands);
    s.eq_preamp_db = sanitize_eq_db(s.eq_preamp_db);
    s.eq_bass_db = sanitize_eq_db(s.eq_bass_db);
    s.eq_treble_db = sanitize_eq_db(s.eq_treble_db);
    s.eq_pitch_semitones = sanitize_eq_db(s.eq_pitch_semitones);
    s.eq_surround = s.eq_surround.clamp(0, 100);
    if !EQ_REVERB_MODES.contains(&s.eq_reverb.as_str()) {
        s.eq_reverb = "none".into();
    }
    if !KARAOKE_MODES.contains(&s.karaoke_mode.as_str()) {
        s.karaoke_mode = "off".into();
    }
    if !matches!(s.video_aspect.as_str(), "fit" | "fill" | "16:9" | "4:3") {
        s.video_aspect = "fit".into();
    }
    if !matches!(s.video_sharpen.as_str(), "off" | "subtle" | "crisp") {
        s.video_sharpen = "off".into();
    }
    if !matches!(
        s.hdr_tone_mapping.as_str(),
        "auto" | "bt.2390" | "reinhard" | "hable" | "clip"
    ) {
        s.hdr_tone_mapping = "auto".into();
    }
    if !crate::i18n::is_supported(&s.ui_language) {
        s.ui_language = "en".into();
    }
    if !s.audio_balance.is_finite() {
        s.audio_balance = 0.0;
    } else {
        s.audio_balance = s.audio_balance.clamp(-1.0, 1.0);
    }
    if s.remote_port == 0 {
        s.remote_port = 38422;
    }
    if !s.sb_min_duration.is_finite() {
        s.sb_min_duration = 0.0;
    } else {
        s.sb_min_duration = s.sb_min_duration.clamp(0.0, 60.0);
    }
    if !s.volume.is_finite() {
        s.volume = 100.0;
    } else {
        s.volume = s.volume.clamp(0.0, 200.0);
    }
    if !s.thumb_radius.is_finite() {
        s.thumb_radius = 0.0;
    } else {
        s.thumb_radius = s.thumb_radius.clamp(0.0, 24.0);
    }
    if !s.proxy.trim().is_empty() && crate::api::http::ensure_valid_proxy(&s.proxy).is_err() {
        s.proxy.clear();
    }
}

pub fn normalize_settings_in_place(s: &mut Settings) {
    normalize_settings(s);
}

pub fn settings_snapshot() -> Arc<Settings> {
    settings_lock().read().clone()
}

pub fn update_settings(f: impl FnOnce(&mut Settings)) {
    // one writer at a time, so two quick changes from different threads
    // can't both start from the same old copy and drop one of them
    static WRITE: Mutex<()> = Mutex::new(());
    let _w = WRITE.lock();
    let (prev_proxy, prev_ipv4, prev_backend) = {
        let cur = settings_snapshot();
        (cur.proxy.clone(), cur.ipv4_only, cur.stream_backend.clone())
    };
    let mut s = (*settings_snapshot()).clone();
    f(&mut s);
    normalize_settings(&mut s);
    let network_changed =
        s.proxy != prev_proxy || s.ipv4_only != prev_ipv4 || s.stream_backend != prev_backend;
    let _ = write_settings_file(&s);
    let _ = save_setting_json("settings", &s);
    *settings_lock().write() = Arc::new(s);
    if network_changed {
        crate::api::streams::clear_cache();
    }
}

pub fn ip_family() -> ureq::config::IpFamily {
    if settings_snapshot().ipv4_only {
        ureq::config::IpFamily::Ipv4Only
    } else {
        ureq::config::IpFamily::Any
    }
}

/// Whether mpv can use this proxy itself (it only speaks HTTP proxies).
pub fn mpv_http_proxy(p: &str) -> bool {
    let p = p.trim().to_ascii_lowercase();
    p.starts_with("http://") || p.starts_with("https://")
}

pub fn proxy_setting() -> Option<String> {
    let p = settings_snapshot().proxy.clone();
    (!p.trim().is_empty()).then_some(p)
}

static DATA_DIR_OVERRIDE: OnceLock<PathBuf> = OnceLock::new();

/// Overrides the storage directory (used by mobile hosts such as Android `filesDir`).
pub fn set_data_dir(dir: PathBuf) {
    let _ = std::fs::create_dir_all(&dir);
    let _ = DATA_DIR_OVERRIDE.set(dir);
}

pub fn is_data_dir_override_set() -> bool {
    DATA_DIR_OVERRIDE.get().is_some()
}

pub fn data_dir() -> PathBuf {
    static DIR: OnceLock<PathBuf> = OnceLock::new();
    if let Some(d) = DATA_DIR_OVERRIDE.get() {
        return d.clone();
    }
    DIR.get_or_init(|| {
        // a separate profile (portable use, clean test runs)
        if let Some(d) = std::env::var_os("WETUBE_STREAM_DATA_DIR")
            .or_else(|| std::env::var_os("STREAMTUBE_DATA_DIR"))
            .filter(|d| !d.is_empty())
        {
            let d = PathBuf::from(d);
            let _ = std::fs::create_dir_all(&d);
            return d;
        }
        // tests never touch the real profile
        #[cfg(test)]
        {
            let d = std::env::temp_dir().join(format!("streamtube-test-{}", std::process::id()));
            let _ = std::fs::create_dir_all(&d);
            d
        }
        #[cfg(not(test))]
        {
            let base = dirs::data_dir().unwrap_or_else(|| PathBuf::from("."));
            // Keep existing profiles in place; new installs use the new brand.
            let d = if base.join("StreamTube").exists() {
                base.join("StreamTube")
            } else {
                base.join("WeTubeStream")
            };
            // carry over data from the app's previous name
            let old = base.join("Ferrotube");
            if !d.exists() && old.exists() {
                let _ = std::fs::rename(&old, &d);
            }
            let _ = std::fs::create_dir_all(&d);
            // A -wal/-shm left without its database belongs to some other copy of it;
            // SQLite would replay it onto whatever database is put there next and
            // damage it, so drop it before anything opens the database.
            if !d.join("streamtube.db").exists() {
                let _ = std::fs::remove_file(d.join("streamtube.db-wal"));
                let _ = std::fs::remove_file(d.join("streamtube.db-shm"));
            }
            if !d.join("streamtube.db").exists() && d.join("ferrotube.db").exists() {
                for ext in ["", "-wal", "-shm"] {
                    let _ = std::fs::rename(
                        d.join(format!("ferrotube.db{ext}")),
                        d.join(format!("streamtube.db{ext}")),
                    );
                }
            }
            d
        }
    })
    .clone()
}

const TABLES: &str = "CREATE TABLE IF NOT EXISTS kv (key TEXT PRIMARY KEY, value TEXT NOT NULL);
     CREATE TABLE IF NOT EXISTS subscriptions (channel_id TEXT PRIMARY KEY, name TEXT NOT NULL, avatar TEXT, added_at INTEGER NOT NULL);
     CREATE TABLE IF NOT EXISTS profiles (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, color INTEGER NOT NULL);
     CREATE TABLE IF NOT EXISTS profile_channels (profile_id INTEGER NOT NULL, channel_id TEXT NOT NULL, PRIMARY KEY(profile_id, channel_id));
     CREATE TABLE IF NOT EXISTS history (video_id TEXT PRIMARY KEY, json TEXT NOT NULL, watched_at INTEGER NOT NULL, progress REAL NOT NULL DEFAULT 0, duration REAL NOT NULL DEFAULT 0);
     CREATE TABLE IF NOT EXISTS playlists (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, created_at INTEGER NOT NULL, protected INTEGER NOT NULL DEFAULT 0, yt_id TEXT);
     CREATE TABLE IF NOT EXISTS playlist_items (playlist_id INTEGER NOT NULL, video_id TEXT NOT NULL, json TEXT NOT NULL, added_at INTEGER NOT NULL, position INTEGER NOT NULL, PRIMARY KEY(playlist_id, video_id));
     CREATE TABLE IF NOT EXISTS search_history (query TEXT PRIMARY KEY, at INTEGER NOT NULL);
     CREATE TABLE IF NOT EXISTS feed_cache (channel_id TEXT PRIMARY KEY, json TEXT NOT NULL, fetched_at INTEGER NOT NULL);
     CREATE TABLE IF NOT EXISTS channel_speed (channel_id TEXT PRIMARY KEY, speed REAL NOT NULL);
     CREATE TABLE IF NOT EXISTS saved_playlists (playlist_id TEXT PRIMARY KEY, json TEXT NOT NULL, added_at INTEGER NOT NULL);
     CREATE TABLE IF NOT EXISTS video_notes (id INTEGER PRIMARY KEY AUTOINCREMENT, video_id TEXT NOT NULL, video_title TEXT NOT NULL, channel_name TEXT NOT NULL, thumbnail TEXT NOT NULL, timestamp_secs REAL NOT NULL, note TEXT NOT NULL, created_at INTEGER NOT NULL);
     CREATE INDEX IF NOT EXISTS idx_history_watched_at ON history(watched_at DESC);
     CREATE INDEX IF NOT EXISTS idx_video_notes_video_id ON video_notes(video_id);
     CREATE INDEX IF NOT EXISTS idx_playlist_items_pos ON playlist_items(playlist_id, position);";

fn open_or_memory(path: &std::path::Path) -> Connection {
    match Connection::open(path) {
        Ok(c) => c,
        Err(e) => {
            eprintln!(
                "wetube-stream: unable to open {}: {e}, using in-memory db",
                path.display()
            );
            Connection::open_in_memory().expect("open in-memory sqlite")
        }
    }
}

/// Opens the database and checks it. A damaged one (its pages no longer agree
/// each other, so lookups can return another row's data) is rebuilt from
/// every row that can still be read, and the damaged file is kept beside it.
fn open_checked(path: &std::path::Path) -> Connection {
    let conn = open_or_memory(path);
    let _ = conn.execute_batch("PRAGMA busy_timeout = 5000;");
    let ok = conn
        .query_row("PRAGMA quick_check(1)", [], |r| r.get::<_, String>(0))
        .map(|r| r == "ok")
        .unwrap_or(false);
    if ok {
        return conn;
    }
    eprintln!("wetube-stream: the database failed its check, rebuilding it");
    let fresh = path.with_extension("db.rebuild");
    let _ = std::fs::remove_file(&fresh);
    if rebuild_into(&conn, &fresh).is_err() {
        let _ = std::fs::remove_file(&fresh);
        return conn;
    }
    drop(conn);
    let stamp = chrono::Local::now().format("%Y%m%d-%H%M%S");
    let damaged = path.with_extension(format!("db.damaged-{stamp}"));
    if std::fs::rename(path, &damaged).is_err() {
        let _ = std::fs::remove_file(&fresh);
        return open_or_memory(path);
    }
    for ext in ["-wal", "-shm"] {
        let from = PathBuf::from(format!("{}{ext}", path.display()));
        let _ = std::fs::rename(&from, PathBuf::from(format!("{}{ext}", damaged.display())));
    }
    if std::fs::rename(&fresh, path).is_err() {
        let _ = std::fs::rename(&damaged, path);
        let _ = std::fs::remove_file(&fresh);
        return open_or_memory(path);
    }
    open_or_memory(path)
}

fn rebuild_into(old: &Connection, fresh: &std::path::Path) -> Result<()> {
    let new = Connection::open(fresh)?;
    new.execute_batch(TABLES)?;
    let tables: Vec<String> = {
        let mut st = new.prepare(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'",
        )?;
        st.query_map([], |r| r.get(0))?
            .filter_map(Result::ok)
            .collect()
    };
    new.execute_batch("BEGIN")?;
    for t in tables {
        let new_col_names: std::collections::HashSet<String> = {
            let Ok(mut info_st) = new.prepare(&format!("PRAGMA table_info(\"{t}\")")) else {
                continue;
            };
            info_st
                .query_map([], |r| r.get::<_, String>(1))
                .ok()
                .into_iter()
                .flatten()
                .filter_map(Result::ok)
                .collect()
        };
        let Ok(st) = old.prepare(&format!("SELECT * FROM \"{t}\" LIMIT 0")) else {
            continue;
        };
        let shared_cols: Vec<String> = st
            .column_names()
            .filter(|c| new_col_names.contains(*c))
            .map(|c| format!("\"{c}\""))
            .collect();
        drop(st);
        if shared_cols.is_empty() {
            continue;
        }
        let n = shared_cols.len();
        let col_list = shared_cols.join(",");
        let marks = vec!["?"; n].join(",");
        let insert = format!("INSERT OR IGNORE INTO \"{t}\"({col_list}) VALUES ({marks})");
        // Walk the table itself in rowid order (not an index: a damaged index points
        // keys at the wrong rows). When a page can't be read, start again a little
        // past the last good row, so one bad page doesn't lose everything after it.
        let select = format!(
            "SELECT rowid, {col_list} FROM \"{t}\" NOT INDEXED WHERE rowid > ?1 ORDER BY rowid"
        );
        let mut after = i64::MIN;
        let mut skip = 1i64;
        let mut tries = 0;
        while tries < 64 {
            let Ok(mut st) = old.prepare(&select) else {
                break;
            };
            let Ok(mut rows) = st.query([after]) else {
                break;
            };
            let mut progressed = false;
            let finished = loop {
                match rows.next() {
                    Ok(Some(r)) => {
                        let Ok(id) = r.get::<_, i64>(0) else { continue };
                        after = id;
                        progressed = true;
                        let vals: Vec<rusqlite::types::Value> = (1..=n)
                            .map(|i| r.get(i).unwrap_or(rusqlite::types::Value::Null))
                            .collect();
                        let _ = new.execute(&insert, rusqlite::params_from_iter(vals));
                    }
                    Ok(None) => break true,
                    Err(_) => break false,
                }
            };
            if finished {
                break;
            }
            if !progressed && after < 0 {
                after = 0;
                skip = 1;
            } else {
                // jump over the unreadable part, further each time it fails again
                skip = if progressed {
                    1
                } else {
                    skip.saturating_mul(4)
                };
                after = after.saturating_add(skip);
            }
            tries += 1;
        }
    }
    new.execute_batch("COMMIT")?;
    Ok(())
}

fn db() -> &'static Mutex<Connection> {
    static DB: OnceLock<Mutex<Connection>> = OnceLock::new();
    DB.get_or_init(|| {
        let mut conn = open_checked(&data_dir().join("streamtube.db"));
        if let Err(e) = conn.execute_batch(&format!("PRAGMA journal_mode=WAL; {TABLES}")) {
            eprintln!(
                "wetube-stream: failed initializing database: {e}, falling back to in-memory"
            );
            conn = Connection::open_in_memory().expect("open in-memory sqlite");
            let _ = conn.execute_batch(TABLES);
        }
        // built-in playlists
        let n: i64 = conn
            .query_row(
                "SELECT COUNT(*) FROM playlists WHERE protected=1",
                [],
                |r| r.get(0),
            )
            .unwrap_or(0);
        if n == 0 {
            let now = crate::api::json::now();
            let _ = conn.execute(
                "INSERT INTO playlists(name, created_at, protected) VALUES ('Watch later', ?1, 1)",
                [now],
            );
            let _ = conn.execute(
                "INSERT INTO playlists(name, created_at, protected) VALUES ('Favorites', ?1, 1)",
                [now + 1],
            );
        }
        Mutex::new(conn)
    })
}

pub fn init() {
    let _ = db();
    let _ = settings_snapshot();
}

fn load_setting_json<T: for<'de> Deserialize<'de>>(key: &str) -> Option<T> {
    let conn = db().lock();
    let v: Option<String> = conn
        .query_row("SELECT value FROM kv WHERE key=?1", [key], |r| r.get(0))
        .optional()
        .ok()
        .flatten();
    v.and_then(|s| serde_json::from_str(&s).ok())
}

fn save_setting_json<T: Serialize>(key: &str, v: &T) -> Result<()> {
    db().lock().execute(
        "INSERT INTO kv(key, value) VALUES (?1, ?2) ON CONFLICT(key) DO UPDATE SET value=excluded.value",
        params![key, serde_json::to_string(v)?],
    )?;
    Ok(())
}

pub fn kv_get(key: &str) -> Option<String> {
    load_setting_json(key)
}

pub fn kv_set(key: &str, v: &str) {
    let _ = save_setting_json(key, &v);
}

fn generate_pin_6() -> String {
    use rand::Rng;
    let n: u32 = rand::rng().random_range(100_000..=999_999);
    format!("{n:06}")
}

pub fn remote_pin() -> String {
    if let Some(p) = kv_get("remote_pin")
        && p.len() == 6
        && p.bytes().all(|b| b.is_ascii_digit())
    {
        return p;
    }
    regenerate_remote_pin()
}

pub fn regenerate_remote_pin() -> String {
    let pin = generate_pin_6();
    kv_set("remote_pin", &pin);
    pin
}

// ───────────────────────── subscriptions & profiles ─────────────────────────

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct Subscription {
    pub channel_id: String,
    pub name: String,
    pub avatar: Option<String>,
}

pub fn is_valid_video_id(id: &str) -> bool {
    let s = id.trim();
    s.len() == 11
        && s.bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_')
}

pub fn subscriptions() -> Vec<Subscription> {
    let conn = db().lock();
    let Ok(mut st) = conn
        .prepare("SELECT channel_id, name, avatar FROM subscriptions ORDER BY name COLLATE NOCASE")
    else {
        return Vec::new();
    };
    let Ok(rows) = st.query_map([], |r| {
        Ok(Subscription {
            channel_id: r.get(0)?,
            name: r.get(1)?,
            avatar: r.get(2)?,
        })
    }) else {
        return Vec::new();
    };
    rows.filter_map(Result::ok).collect()
}

pub fn is_subscribed(channel_id: &str) -> bool {
    db().lock()
        .query_row(
            "SELECT 1 FROM subscriptions WHERE channel_id=?1",
            [channel_id],
            |_| Ok(()),
        )
        .optional()
        .ok()
        .flatten()
        .is_some()
}

pub fn subscribe(channel_id: &str, name: &str, avatar: Option<&str>) {
    let _ = db().lock().execute(
        "INSERT INTO subscriptions(channel_id, name, avatar, added_at) VALUES (?1, ?2, ?3, ?4)
         ON CONFLICT(channel_id) DO UPDATE SET name=excluded.name, avatar=COALESCE(excluded.avatar, avatar)",
        params![channel_id, name, avatar, crate::api::json::now()],
    );
}

pub fn unsubscribe(channel_id: &str) {
    let conn = db().lock();
    let _ = conn.execute(
        "DELETE FROM subscriptions WHERE channel_id=?1",
        [channel_id],
    );
    let _ = conn.execute(
        "DELETE FROM profile_channels WHERE channel_id=?1",
        [channel_id],
    );
    let _ = conn.execute("DELETE FROM feed_cache WHERE channel_id=?1", [channel_id]);
}

#[derive(Clone, Debug, PartialEq)]
pub struct Profile {
    pub id: i64,
    pub name: String,
    pub color: u32,
    pub channels: Vec<String>,
}

pub fn profiles() -> Vec<Profile> {
    let conn = db().lock();
    let Ok(mut st) = conn.prepare("SELECT id, name, color FROM profiles ORDER BY id") else {
        return Vec::new();
    };
    let Ok(rows) = st.query_map([], |r| {
        Ok(Profile {
            id: r.get(0)?,
            name: r.get(1)?,
            color: r.get::<_, i64>(2)? as u32,
            channels: vec![],
        })
    }) else {
        return Vec::new();
    };
    let mut ps: Vec<Profile> = rows.filter_map(Result::ok).collect();
    for p in ps.iter_mut() {
        if let Ok(mut st) =
            conn.prepare("SELECT channel_id FROM profile_channels WHERE profile_id=?1")
            && let Ok(crows) = st.query_map([p.id], |r| r.get(0))
        {
            p.channels = crows.filter_map(Result::ok).collect();
        }
    }
    ps
}

pub fn create_profile(name: &str, color: u32) -> i64 {
    let conn = db().lock();
    if conn
        .execute(
            "INSERT INTO profiles(name, color) VALUES (?1, ?2)",
            params![name, color as i64],
        )
        .is_err()
    {
        return 0;
    }
    conn.last_insert_rowid()
}

pub fn delete_profile(id: i64) {
    let conn = db().lock();
    let _ = conn.execute("DELETE FROM profiles WHERE id=?1", [id]);
    let _ = conn.execute("DELETE FROM profile_channels WHERE profile_id=?1", [id]);
}

pub fn rename_profile(id: i64, name: &str) {
    let clean = name.trim();
    if clean.is_empty() {
        return;
    }
    let _ = db().lock().execute(
        "UPDATE profiles SET name=?1 WHERE id=?2",
        params![clean, id],
    );
}

pub fn set_profile_channel(profile_id: i64, channel_id: &str, member: bool) {
    let conn = db().lock();
    let _ = if member {
        conn.execute(
            "INSERT OR IGNORE INTO profile_channels VALUES (?1, ?2)",
            params![profile_id, channel_id],
        )
    } else {
        conn.execute(
            "DELETE FROM profile_channels WHERE profile_id=?1 AND channel_id=?2",
            params![profile_id, channel_id],
        )
    };
}

// ───────────────────────── feed cache ─────────────────────────

pub fn feed_cache_get(channel_id: &str) -> Option<(Vec<VideoItem>, i64)> {
    let conn = db().lock();
    conn.query_row(
        "SELECT json, fetched_at FROM feed_cache WHERE channel_id=?1",
        [channel_id],
        |r| Ok((r.get::<_, String>(0)?, r.get::<_, i64>(1)?)),
    )
    .optional()
    .ok()
    .flatten()
    .and_then(|(j, t)| serde_json::from_str(&j).ok().map(|v| (v, t)))
}

pub fn feed_cache_put(channel_id: &str, videos: &[VideoItem]) {
    if let Ok(j) = serde_json::to_string(videos) {
        let _ = db().lock().execute(
            "INSERT INTO feed_cache VALUES (?1, ?2, ?3) ON CONFLICT(channel_id) DO UPDATE SET json=excluded.json, fetched_at=excluded.fetched_at",
            params![channel_id, j, crate::api::json::now()],
        );
    }
}

// ───────────────────────── history ─────────────────────────

#[derive(Clone, Debug)]
pub struct HistoryEntry {
    pub video: VideoItem,
    pub watched_at: i64,
    pub progress: f64,
    pub duration: f64,
}

pub fn history_add(v: &VideoItem) {
    if incognito() || !settings_snapshot().history_enabled {
        return;
    }
    if let Ok(j) = serde_json::to_string(v) {
        let _ = db().lock().execute(
            "INSERT INTO history(video_id, json, watched_at) VALUES (?1, ?2, ?3)
             ON CONFLICT(video_id) DO UPDATE SET json=excluded.json, watched_at=excluded.watched_at",
            params![v.id, j, crate::api::json::now()],
        );
        continue_watching_undismiss(&v.id);
    }
}

pub fn history_progress(video_id: &str, progress: f64, duration: f64) {
    if incognito() || !settings_snapshot().history_enabled {
        return;
    }
    let clean_progress = if progress.is_finite() {
        progress.max(0.0)
    } else {
        0.0
    };
    let clean_duration = if duration.is_finite() {
        duration.max(0.0)
    } else {
        0.0
    };
    let _ = db().lock().execute(
        "UPDATE history SET progress=?2, duration=?3 WHERE video_id=?1",
        params![video_id, clean_progress, clean_duration],
    );
}

/// Inserts or updates a history entry during backup restore, preserving `watched_at`
/// even when incognito or watch history recording is currently paused.
pub fn history_restore(v: &VideoItem, watched_at: i64, progress: f64, duration: f64) {
    if let Ok(j) = serde_json::to_string(v) {
        let _ = db().lock().execute(
            "INSERT INTO history(video_id, json, watched_at, progress, duration) VALUES (?1, ?2, ?3, ?4, ?5)
             ON CONFLICT(video_id) DO UPDATE SET
               json=excluded.json,
               watched_at=MAX(history.watched_at, excluded.watched_at),
               progress=CASE WHEN excluded.progress > 0 THEN excluded.progress ELSE history.progress END,
               duration=CASE WHEN excluded.duration > 0 THEN excluded.duration ELSE history.duration END",
            params![v.id, j, watched_at, progress, duration],
        );
    }
}

pub fn history_list(query: &str, limit: usize) -> Vec<HistoryEntry> {
    let conn = db().lock();
    let q = query.to_lowercase();
    if q.is_empty() && limit < usize::MAX {
        let sql_limit = i64::try_from(limit).unwrap_or(i64::MAX);
        let Ok(mut st) = conn.prepare("SELECT json, watched_at, progress, duration FROM history ORDER BY watched_at DESC LIMIT ?1") else {
            return Vec::new();
        };
        let Ok(rows) = st.query_map([sql_limit], |r| {
            Ok((
                r.get::<_, String>(0)?,
                r.get::<_, i64>(1)?,
                r.get::<_, f64>(2)?,
                r.get::<_, f64>(3)?,
            ))
        }) else {
            return Vec::new();
        };
        return rows
            .filter_map(Result::ok)
            .filter_map(|(j, t, p, d)| {
                let v: VideoItem = serde_json::from_str(&j).ok()?;
                Some(HistoryEntry {
                    video: v,
                    watched_at: t,
                    progress: p,
                    duration: d,
                })
            })
            .collect();
    }
    let Ok(mut st) = conn.prepare(
        "SELECT json, watched_at, progress, duration FROM history ORDER BY watched_at DESC",
    ) else {
        return Vec::new();
    };
    let Ok(rows) = st.query_map([], |r| {
        Ok((
            r.get::<_, String>(0)?,
            r.get::<_, i64>(1)?,
            r.get::<_, f64>(2)?,
            r.get::<_, f64>(3)?,
        ))
    }) else {
        return Vec::new();
    };
    rows.filter_map(Result::ok)
        .filter_map(|(j, t, p, d)| {
            let v: VideoItem = serde_json::from_str(&j).ok()?;
            Some(HistoryEntry {
                video: v,
                watched_at: t,
                progress: p,
                duration: d,
            })
        })
        .filter(|h| {
            q.is_empty()
                || h.video.title.to_lowercase().contains(&q)
                || h.video.channel_name.to_lowercase().contains(&q)
        })
        .take(limit)
        .collect()
}

pub fn progress_for(video_id: &str) -> Option<(f64, f64)> {
    db().lock()
        .query_row(
            "SELECT progress, duration FROM history WHERE video_id=?1",
            [video_id],
            |r| Ok((r.get::<_, f64>(0)?, r.get::<_, f64>(1)?)),
        )
        .optional()
        .ok()
        .flatten()
}

/// video_id -> (progress, duration)
pub fn progress_map() -> HashMap<String, (f64, f64)> {
    let conn = db().lock();
    let Ok(mut st) = conn.prepare("SELECT video_id, progress, duration FROM history") else {
        return HashMap::new();
    };
    let Ok(rows) = st.query_map([], |r| {
        Ok((
            r.get::<_, String>(0)?,
            (r.get::<_, f64>(1)?, r.get::<_, f64>(2)?),
        ))
    }) else {
        return HashMap::new();
    };
    rows.filter_map(Result::ok).collect()
}

/// Merges an entry from the account's YouTube history: adds it when missing and keeps
/// the furthest resume position. Local entries keep their own date and order.
/// Returns true when the entry was new.
pub fn history_merge_remote(v: &VideoItem, progress: f64, duration: f64, watched_at: i64) -> bool {
    if !settings_snapshot().history_enabled {
        return false;
    }
    let Ok(j) = serde_json::to_string(v) else {
        return false;
    };
    let conn = db().lock();
    let existed = conn
        .query_row("SELECT 1 FROM history WHERE video_id=?1", [&v.id], |_| {
            Ok(())
        })
        .optional()
        .ok()
        .flatten()
        .is_some();
    let _ = conn.execute(
        "INSERT INTO history(video_id, json, watched_at, progress, duration) VALUES (?1, ?2, ?3, ?4, ?5)
         ON CONFLICT(video_id) DO UPDATE SET
           progress = CASE WHEN excluded.progress > history.progress THEN excluded.progress ELSE history.progress END,
           duration = CASE WHEN history.duration > 0 THEN history.duration ELSE excluded.duration END",
        params![v.id, j, watched_at, progress, duration],
    );
    !existed
}

pub fn history_remove(video_id: &str) {
    let _ = db()
        .lock()
        .execute("DELETE FROM history WHERE video_id=?1", [video_id]);
}

pub fn history_clear() {
    let _ = db().lock().execute("DELETE FROM history", []);
}

pub fn history_clear_older_than(days: i64) -> usize {
    let cutoff = crate::api::json::now().saturating_sub(days.max(0).saturating_mul(86_400));
    db().lock()
        .execute("DELETE FROM history WHERE watched_at < ?1", [cutoff])
        .unwrap_or(0)
}

pub fn history_clear_progress(video_id: &str) {
    let _ = db().lock().execute(
        "UPDATE history SET progress=0 WHERE video_id=?1",
        [video_id],
    );
}

// ───────────────────────── search history ─────────────────────────

pub fn search_history_add(q: &str) {
    if incognito() || !settings_snapshot().search_history_enabled || q.trim().is_empty() {
        return;
    }
    let _ = db().lock().execute(
        "INSERT INTO search_history VALUES (?1, ?2) ON CONFLICT(query) DO UPDATE SET at=excluded.at",
        params![q.trim(), crate::api::json::now()],
    );
}

pub fn search_history(prefix: &str, limit: usize) -> Vec<String> {
    let conn = db().lock();
    let Ok(mut st) = conn.prepare("SELECT query FROM search_history WHERE query LIKE ?1 ESCAPE '\\' ORDER BY at DESC LIMIT ?2") else {
        return Vec::new();
    };
    let escaped = prefix
        .replace('\\', "\\\\")
        .replace('%', "\\%")
        .replace('_', "\\_");
    let Ok(rows) = st.query_map(params![format!("{escaped}%"), limit as i64], |r| r.get(0)) else {
        return Vec::new();
    };
    rows.filter_map(Result::ok).collect()
}

/// Adds searches made on other devices without moving existing entries;
/// `at` is when they should sort (older than anything searched here).
pub fn search_history_merge_remote(q: &str, at: i64) -> bool {
    if !settings_snapshot().search_history_enabled || q.trim().is_empty() {
        return false;
    }
    db().lock()
        .execute(
            "INSERT OR IGNORE INTO search_history VALUES (?1, ?2)",
            params![q.trim(), at],
        )
        .map(|n| n > 0)
        .unwrap_or(false)
}

/// Restores a search query from a backup file regardless of current tracking toggle.
pub fn search_history_restore(q: &str, at: i64) -> bool {
    let trimmed = q.trim();
    if trimmed.is_empty() {
        return false;
    }
    db().lock()
        .execute(
            "INSERT OR IGNORE INTO search_history VALUES (?1, ?2)",
            params![trimmed, at],
        )
        .map(|n| n > 0)
        .unwrap_or(false)
}

pub fn search_history_remove(q: &str) {
    let _ = db()
        .lock()
        .execute("DELETE FROM search_history WHERE query=?1", [q]);
}

pub fn search_history_clear() {
    let _ = db().lock().execute("DELETE FROM search_history", []);
}

// ───────────────────────── local playlists ─────────────────────────

#[derive(Clone, Debug, PartialEq)]
pub struct LocalPlaylist {
    pub id: i64,
    pub name: String,
    pub protected: bool,
    pub count: usize,
    pub thumbnail: Option<String>,
}

pub fn playlists() -> Vec<LocalPlaylist> {
    let conn = db().lock();
    let Ok(mut st) = conn.prepare(
        "SELECT p.id, p.name, p.protected, (SELECT COUNT(*) FROM playlist_items i WHERE i.playlist_id=p.id),
                (SELECT json FROM playlist_items i WHERE i.playlist_id=p.id ORDER BY position LIMIT 1)
         FROM playlists p ORDER BY p.protected DESC, p.created_at",
    ) else {
        return Vec::new();
    };
    let Ok(rows) = st.query_map([], |r| {
        let j: Option<String> = r.get(4)?;
        Ok(LocalPlaylist {
            id: r.get(0)?,
            name: r.get(1)?,
            protected: r.get::<_, i64>(2)? != 0,
            count: r.get::<_, i64>(3)? as usize,
            thumbnail: j
                .and_then(|j| serde_json::from_str::<VideoItem>(&j).ok())
                .map(|v| v.thumbnail),
        })
    }) else {
        return Vec::new();
    };
    rows.filter_map(Result::ok).collect()
}

pub fn playlist_create(name: &str) -> i64 {
    let conn = db().lock();
    if conn
        .execute(
            "INSERT INTO playlists(name, created_at) VALUES (?1, ?2)",
            params![name, crate::api::json::now()],
        )
        .is_err()
    {
        return 0;
    }
    conn.last_insert_rowid()
}

pub fn playlist_rename(id: i64, name: &str) {
    let _ = db().lock().execute(
        "UPDATE playlists SET name=?2 WHERE id=?1 AND protected=0",
        params![id, name],
    );
}

pub fn playlist_delete(id: i64) {
    let conn = db().lock();
    let deleted = conn
        .execute("DELETE FROM playlists WHERE id=?1 AND protected=0", [id])
        .unwrap_or(0);
    if deleted > 0 {
        let _ = conn.execute("DELETE FROM playlist_items WHERE playlist_id=?1", [id]);
    }
}

pub fn playlist_items(id: i64) -> Vec<VideoItem> {
    let conn = db().lock();
    let Ok(mut st) =
        conn.prepare("SELECT json FROM playlist_items WHERE playlist_id=?1 ORDER BY position")
    else {
        return Vec::new();
    };
    let Ok(rows) = st.query_map([id], |r| r.get::<_, String>(0)) else {
        return Vec::new();
    };
    rows.filter_map(Result::ok)
        .filter_map(|j| serde_json::from_str(&j).ok())
        .collect()
}

pub fn playlist_add(id: i64, v: &VideoItem) {
    let conn = db().lock();
    let pos: i64 = conn
        .query_row(
            "SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_items WHERE playlist_id=?1",
            [id],
            |r| r.get(0),
        )
        .unwrap_or(0);
    if let Ok(j) = serde_json::to_string(v) {
        let _ = conn.execute(
            "INSERT OR IGNORE INTO playlist_items VALUES (?1, ?2, ?3, ?4, ?5)",
            params![id, v.id, j, crate::api::json::now(), pos],
        );
    }
}

pub fn playlist_remove(id: i64, video_id: &str) {
    let _ = db().lock().execute(
        "DELETE FROM playlist_items WHERE playlist_id=?1 AND video_id=?2",
        params![id, video_id],
    );
}

pub fn playlist_contains(id: i64, video_id: &str) -> bool {
    db().lock()
        .query_row(
            "SELECT 1 FROM playlist_items WHERE playlist_id=?1 AND video_id=?2",
            params![id, video_id],
            |_| Ok(()),
        )
        .optional()
        .ok()
        .flatten()
        .is_some()
}

/// Moves an item up (-1) or down (+1).
pub fn playlist_move(id: i64, video_id: &str, delta: i64) {
    let conn = db().lock();
    let mut ids: Vec<String> = {
        let Ok(mut st) = conn.prepare(
            "SELECT video_id FROM playlist_items WHERE playlist_id=?1 ORDER BY position ASC",
        ) else {
            return;
        };
        let Ok(rows) = st.query_map([id], |r| r.get::<_, String>(0)) else {
            return;
        };
        rows.filter_map(Result::ok).collect()
    };
    let Some(idx) = ids.iter().position(|v| v == video_id) else {
        return;
    };
    let Some(target) = (idx as i64).checked_add(delta) else {
        return;
    };
    if target < 0 || target >= ids.len() as i64 {
        return;
    }
    ids.swap(idx, target as usize);
    if conn.execute_batch("BEGIN").is_err() {
        return;
    }
    for (i, vid) in ids.iter().enumerate() {
        if conn
            .execute(
                "UPDATE playlist_items SET position=?3 WHERE playlist_id=?1 AND video_id=?2",
                params![id, vid, i as i64],
            )
            .is_err()
        {
            let _ = conn.execute_batch("ROLLBACK");
            return;
        }
    }
    let _ = conn.execute_batch("COMMIT");
}

pub fn saved_playlists() -> Vec<crate::api::types::PlaylistItem> {
    let conn = db().lock();
    let Ok(mut st) = conn.prepare("SELECT json FROM saved_playlists ORDER BY added_at DESC") else {
        return Vec::new();
    };
    let Ok(rows) = st.query_map([], |r| r.get::<_, String>(0)) else {
        return Vec::new();
    };
    rows.filter_map(Result::ok)
        .filter_map(|j| serde_json::from_str(&j).ok())
        .collect()
}

pub fn save_playlist(p: &crate::api::types::PlaylistItem, save: bool) {
    let conn = db().lock();
    let _ = if save {
        conn.execute(
            "INSERT OR REPLACE INTO saved_playlists VALUES (?1, ?2, ?3)",
            params![
                p.id,
                serde_json::to_string(p).unwrap_or_default(),
                crate::api::json::now()
            ],
        )
    } else {
        conn.execute("DELETE FROM saved_playlists WHERE playlist_id=?1", [&p.id])
    };
}

pub fn is_playlist_saved(id: &str) -> bool {
    db().lock()
        .query_row(
            "SELECT 1 FROM saved_playlists WHERE playlist_id=?1",
            [id],
            |_| Ok(()),
        )
        .optional()
        .ok()
        .flatten()
        .is_some()
}

// ───────────────────────── per-channel speed ─────────────────────────

pub fn channel_speed(channel_id: &str) -> Option<f64> {
    db().lock()
        .query_row(
            "SELECT speed FROM channel_speed WHERE channel_id=?1",
            [channel_id],
            |r| r.get(0),
        )
        .optional()
        .ok()
        .flatten()
}

pub fn set_channel_speed(channel_id: &str, speed: f64) {
    let _ = db().lock().execute(
        "INSERT INTO channel_speed VALUES (?1, ?2) ON CONFLICT(channel_id) DO UPDATE SET speed=excluded.speed",
        params![channel_id, speed],
    );
}

pub fn speed_reset_available(channel_id: &str) -> bool {
    channel_speed(channel_id).is_some()
}

pub fn clear_channel_speed(channel_id: &str) {
    let _ = db().lock().execute(
        "DELETE FROM channel_speed WHERE channel_id=?1",
        [channel_id],
    );
}

pub fn all_channel_speeds() -> Vec<(String, f64)> {
    let conn = db().lock();
    let Ok(mut st) = conn.prepare("SELECT channel_id, speed FROM channel_speed") else {
        return Vec::new();
    };
    let Ok(rows) = st.query_map([], |r| Ok((r.get::<_, String>(0)?, r.get::<_, f64>(1)?))) else {
        return Vec::new();
    };
    rows.filter_map(Result::ok).collect()
}

// ───────────────────────── content filter ─────────────────────────

/// Returns true if the video should be hidden according to filtering settings.
pub fn is_filtered(v: &VideoItem, s: &Settings) -> bool {
    if s.hide_shorts && v.is_short {
        return true;
    }
    if s.hide_live && v.is_live {
        return true;
    }
    if s.hide_upcoming && v.is_upcoming {
        return true;
    }
    if let Some(cid) = &v.channel_id
        && s.blocked_channels.iter().any(|(id, _)| id == cid)
    {
        return true;
    }
    if !s.blocked_keywords.is_empty() {
        let t = v.title.to_lowercase();
        if s.blocked_keywords
            .iter()
            .any(|k| !k.trim().is_empty() && t.contains(&k.trim().to_lowercase()))
        {
            return true;
        }
    }
    false
}

/// Local like state of a video: 1 liked, -1 disliked, 0 none.
pub fn rating(video_id: &str) -> i8 {
    kv_get(&format!("rating:{video_id}"))
        .and_then(|s| s.parse().ok())
        .unwrap_or(0)
}

pub fn set_rating(video_id: &str, r: i8) {
    kv_set(&format!("rating:{video_id}"), &r.to_string());
}

pub fn all_ratings() -> Vec<(String, i8)> {
    let conn = db().lock();
    let Ok(mut st) = conn.prepare("SELECT key, value FROM kv WHERE key LIKE 'rating:%'") else {
        return Vec::new();
    };
    let Ok(rows) = st.query_map([], |r| Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?)))
    else {
        return Vec::new();
    };
    rows.filter_map(Result::ok)
        .filter_map(|(k, v)| {
            let vid = k.strip_prefix("rating:")?.to_string();
            let val = serde_json::from_str::<String>(&v)
                .ok()
                .and_then(|s| s.parse::<i8>().ok())
                .or_else(|| v.parse::<i8>().ok())?;
            Some((vid, val))
        })
        .collect()
}

// ───────────────────────── video notes & bookmarks ─────────────────────────

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct VideoNote {
    pub id: i64,
    pub video_id: String,
    pub video_title: String,
    pub channel_name: String,
    pub thumbnail: String,
    pub timestamp_secs: f64,
    pub note: String,
    pub created_at: i64,
}

pub fn video_notes_for(video_id: &str) -> Vec<VideoNote> {
    let conn = db().lock();
    let Ok(mut st) = conn.prepare("SELECT id, video_id, video_title, channel_name, thumbnail, timestamp_secs, note, created_at FROM video_notes WHERE video_id=?1 ORDER BY timestamp_secs ASC, id ASC") else {
        return Vec::new();
    };
    let Ok(rows) = st.query_map([video_id], |r| {
        Ok(VideoNote {
            id: r.get(0)?,
            video_id: r.get(1)?,
            video_title: r.get(2)?,
            channel_name: r.get(3)?,
            thumbnail: r.get(4)?,
            timestamp_secs: r.get(5)?,
            note: r.get(6)?,
            created_at: r.get(7)?,
        })
    }) else {
        return Vec::new();
    };
    rows.filter_map(Result::ok).collect()
}

pub fn video_notes_all(query: &str, limit: usize) -> Vec<VideoNote> {
    let conn = db().lock();
    let Ok(mut st) = conn.prepare("SELECT id, video_id, video_title, channel_name, thumbnail, timestamp_secs, note, created_at FROM video_notes ORDER BY created_at DESC, id DESC") else {
        return Vec::new();
    };
    let q = query.trim().to_lowercase();
    let Ok(rows) = st.query_map([], |r| {
        Ok(VideoNote {
            id: r.get(0)?,
            video_id: r.get(1)?,
            video_title: r.get(2)?,
            channel_name: r.get(3)?,
            thumbnail: r.get(4)?,
            timestamp_secs: r.get(5)?,
            note: r.get(6)?,
            created_at: r.get(7)?,
        })
    }) else {
        return Vec::new();
    };
    rows.filter_map(Result::ok)
        .filter(|n| {
            q.is_empty()
                || n.note.to_lowercase().contains(&q)
                || n.video_title.to_lowercase().contains(&q)
                || n.channel_name.to_lowercase().contains(&q)
        })
        .take(limit)
        .collect()
}

pub fn video_note_add(v: &VideoItem, timestamp_secs: f64, note: &str) -> i64 {
    let conn = db().lock();
    let ts = if timestamp_secs.is_finite() {
        timestamp_secs.max(0.0)
    } else {
        0.0
    };
    let clean = note.trim();
    let body = if clean.is_empty() {
        format!(
            "Bookmark at {}",
            crate::api::json::format_duration(ts as u64)
        )
    } else {
        clean.to_string()
    };
    let thumb = if v.thumbnail.is_empty() {
        crate::api::innertube::default_thumb(&v.id)
    } else {
        v.thumbnail.clone()
    };
    if conn
        .execute(
            "INSERT INTO video_notes(video_id, video_title, channel_name, thumbnail, timestamp_secs, note, created_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)",
            params![v.id, v.title, v.channel_name, thumb, ts, body, crate::api::json::now()],
        )
        .is_err()
    {
        return 0;
    }
    conn.last_insert_rowid()
}

pub fn video_note_delete(id: i64) {
    let _ = db()
        .lock()
        .execute("DELETE FROM video_notes WHERE id=?1", [id]);
}

// ───────────────────────── watch insights & continue watching ─────────────────────────

#[derive(Clone, Debug, PartialEq)]
pub struct ChannelStat {
    pub channel_name: String,
    pub channel_id: Option<String>,
    pub videos: usize,
    pub watched_secs: f64,
}

#[derive(Clone, Debug, Default, PartialEq)]
pub struct WatchInsights {
    pub total_videos: usize,
    pub total_watched_secs: f64,
    pub completed_videos: usize,
    pub streak_days: usize,
    pub top_channels: Vec<ChannelStat>,
    /// Last 84 UTC days `(day_index, count)` ending on `today`.
    pub daily_activity: Vec<(i64, usize)>,
}

pub fn compute_watch_insights(entries: &[HistoryEntry], now_ts: i64) -> WatchInsights {
    let mut total_watched_secs = 0.0;
    let mut completed_videos = 0;
    let mut days = std::collections::BTreeSet::<i64>::new();
    let mut day_counts: HashMap<i64, usize> = HashMap::new();
    let mut by_chan: HashMap<String, ChannelStat> = HashMap::new();

    for e in entries {
        let watched = e.progress.max(0.0);
        total_watched_secs += watched;
        if e.duration > 0.0 && watched / e.duration >= 0.85 {
            completed_videos += 1;
        }
        if e.watched_at > 0 {
            let d = e.watched_at.div_euclid(86_400);
            days.insert(d);
            *day_counts.entry(d).or_insert(0) += 1;
        }
        let cname = if e.video.channel_name.trim().is_empty() {
            "Unknown channel".to_string()
        } else {
            e.video.channel_name.clone()
        };
        let key = e
            .video
            .channel_id
            .clone()
            .unwrap_or_else(|| cname.to_lowercase());
        let st = by_chan.entry(key).or_insert_with(|| ChannelStat {
            channel_name: cname,
            channel_id: e.video.channel_id.clone(),
            videos: 0,
            watched_secs: 0.0,
        });
        st.videos += 1;
        st.watched_secs += watched;
    }

    let today = now_ts.div_euclid(86_400);
    let mut cursor = if days.contains(&today) {
        Some(today)
    } else if days.contains(&(today - 1)) {
        Some(today - 1)
    } else {
        None
    };
    let mut streak_days = 0;
    while let Some(d) = cursor {
        if days.contains(&d) {
            streak_days += 1;
            cursor = Some(d - 1);
        } else {
            break;
        }
    }

    let mut top_channels: Vec<ChannelStat> = by_chan.into_values().collect();
    top_channels.sort_by(|a, b| {
        b.watched_secs
            .partial_cmp(&a.watched_secs)
            .unwrap_or(std::cmp::Ordering::Equal)
            .then_with(|| b.videos.cmp(&a.videos))
            .then_with(|| a.channel_name.cmp(&b.channel_name))
    });
    top_channels.truncate(5);

    let daily_activity = ((today - 83)..=today)
        .map(|d| (d, day_counts.get(&d).copied().unwrap_or(0)))
        .collect();

    WatchInsights {
        total_videos: entries.len(),
        total_watched_secs,
        completed_videos,
        streak_days,
        top_channels,
        daily_activity,
    }
}

pub fn watch_insights() -> WatchInsights {
    compute_watch_insights(&history_list("", 5000), crate::api::json::now())
}

fn read_cw_dismissed_locked(conn: &Connection) -> HashMap<String, i64> {
    conn.query_row("SELECT value FROM kv WHERE key='cw_dismissed'", [], |r| {
        r.get::<_, String>(0)
    })
    .optional()
    .ok()
    .flatten()
    .and_then(|raw| serde_json::from_str::<HashMap<String, i64>>(&raw).ok())
    .unwrap_or_default()
}

fn cw_dismissed_map() -> HashMap<String, i64> {
    let conn = db().lock();
    read_cw_dismissed_locked(&conn)
}

fn cw_dismissed_modify(f: impl FnOnce(&mut HashMap<String, i64>) -> bool) {
    let conn = db().lock();
    let mut map = read_cw_dismissed_locked(&conn);
    if !f(&mut map) {
        return;
    }
    if map.len() > 250 {
        let mut entries: Vec<(String, i64)> = map.into_iter().collect();
        entries.sort_by_key(|(_, ts)| std::cmp::Reverse(*ts));
        entries.truncate(200);
        map = entries.into_iter().collect();
    }
    if let Ok(json) = serde_json::to_string(&map) {
        let _ = conn.execute(
            "INSERT INTO kv(key, value) VALUES('cw_dismissed', ?1) ON CONFLICT(key) DO UPDATE SET value=excluded.value",
            [json],
        );
    }
}

pub fn continue_watching_dismiss(video_id: &str) {
    if video_id.trim().is_empty() {
        return;
    }
    let vid = video_id.to_string();
    let now = crate::api::json::now();
    cw_dismissed_modify(|map| {
        map.insert(vid, now);
        true
    });
}

pub fn continue_watching_undismiss(video_id: &str) {
    cw_dismissed_modify(|map| map.remove(video_id).is_some());
}

pub fn continue_watching_candidates_with_dismissed(
    entries: &[HistoryEntry],
    dismissed: &HashMap<String, i64>,
    limit: usize,
) -> Vec<VideoItem> {
    entries
        .iter()
        .filter(|e| {
            !dismissed.contains_key(&e.video.id)
                && e.progress >= 30.0
                && e.duration > 60.0
                && (e.progress / e.duration) < 0.90
        })
        .map(|e| e.video.clone())
        .take(limit)
        .collect()
}

pub fn continue_watching_candidates(entries: &[HistoryEntry], limit: usize) -> Vec<VideoItem> {
    let dismissed = cw_dismissed_map();
    continue_watching_candidates_with_dismissed(entries, &dismissed, limit)
}

pub fn db_size_bytes() -> u64 {
    std::fs::metadata(data_dir().join("streamtube.db"))
        .map(|m| m.len())
        .unwrap_or(0)
}

pub fn feed_cache_clear() -> usize {
    db().lock()
        .execute("DELETE FROM feed_cache", [])
        .unwrap_or(0)
}

pub fn optimize_db() -> Result<String, String> {
    let conn = db().lock();
    conn.execute_batch("PRAGMA wal_checkpoint(TRUNCATE); VACUUM;")
        .map_err(|e| e.to_string())?;
    conn.query_row("PRAGMA integrity_check", [], |r| r.get::<_, String>(0))
        .map_err(|e| e.to_string())
}

pub fn playlist_recompact_or_dedup(id: i64) -> usize {
    let conn = db().lock();
    if conn.execute_batch("BEGIN IMMEDIATE").is_err() {
        return 0;
    }
    let mut rows: Vec<(i64, String)> = Vec::new();
    if let Ok(mut stmt) = conn.prepare(
        "SELECT rowid, video_id FROM playlist_items WHERE playlist_id=?1 ORDER BY position ASC, added_at ASC, rowid ASC",
    ) && let Ok(iter) = stmt.query_map([id], |r| Ok((r.get::<_, i64>(0)?, r.get::<_, String>(1)?)))
    {
        rows = iter.flatten().collect();
    }
    if rows.is_empty() {
        let _ = conn.execute_batch("ROLLBACK");
        return 0;
    }
    let mut seen = std::collections::HashSet::with_capacity(rows.len());
    let mut keep_rowids = Vec::with_capacity(rows.len());
    let mut removed = 0usize;
    for (rowid, vid) in rows {
        if seen.insert(vid) {
            keep_rowids.push(rowid);
        } else if conn
            .execute("DELETE FROM playlist_items WHERE rowid=?1", [rowid])
            .is_ok()
        {
            removed += 1;
        }
    }
    for (idx, rowid) in keep_rowids.iter().enumerate() {
        if conn
            .execute(
                "UPDATE playlist_items SET position=?2 WHERE rowid=?1",
                params![rowid, idx as i64],
            )
            .is_err()
        {
            let _ = conn.execute_batch("ROLLBACK");
            return 0;
        }
    }
    if conn.execute_batch("COMMIT").is_err() {
        let _ = conn.execute_batch("ROLLBACK");
        return 0;
    }
    removed
}

pub(crate) fn format_obs_now_playing_json(
    video: Option<&VideoItem>,
    playing: bool,
    time: f64,
    duration: f64,
    updated_at: i64,
) -> String {
    let payload = match video {
        Some(v) => serde_json::json!({
            "id": v.id,
            "title": v.title,
            "channel": v.channel_name,
            "url": format!("https://www.youtube.com/watch?v={}", v.id),
            "thumbnail": v.thumbnail,
            "playing": playing,
            "position_secs": time.max(0.0),
            "duration_secs": duration.max(0.0),
            "updated_at": updated_at,
        }),
        None => serde_json::json!({
            "id": serde_json::Value::Null,
            "title": "",
            "channel": "",
            "url": "",
            "thumbnail": "",
            "playing": false,
            "position_secs": 0.0,
            "duration_secs": 0.0,
            "updated_at": updated_at,
        }),
    };
    serde_json::to_string_pretty(&payload).unwrap_or_else(|_| "{}".into())
}

pub fn write_obs_now_playing(video: Option<&VideoItem>, playing: bool, time: f64, duration: f64) {
    if !settings_snapshot().obs_now_playing {
        return;
    }
    let path = data_dir().join("now_playing.json");
    let json = format_obs_now_playing_json(video, playing, time, duration, crate::api::json::now());
    let _ = std::fs::write(path, json);
}

pub(crate) fn prune_old_backups_in_dir(dir: &std::path::Path, keep: usize) {
    let Ok(rd) = std::fs::read_dir(dir) else {
        return;
    };
    let mut files: Vec<(String, PathBuf)> = rd
        .filter_map(Result::ok)
        .filter_map(|e| {
            let name = e.file_name().to_string_lossy().into_owned();
            (name.starts_with("backup-") && name.ends_with(".json")).then_some((name, e.path()))
        })
        .collect();
    files.sort_by(|a, b| b.0.cmp(&a.0));
    for (_, path) in files.into_iter().skip(keep.max(1)) {
        let _ = std::fs::remove_file(path);
    }
}

pub fn run_backup_snapshot(keep: usize) -> anyhow::Result<PathBuf> {
    let dir = data_dir().join("backups");
    std::fs::create_dir_all(&dir)?;
    let name = format!(
        "backup-{}.json",
        chrono::Local::now().format("%Y%m%d-%H%M%S")
    );
    let path = dir.join(name);
    crate::import::export_backup(&path)?;
    prune_old_backups_in_dir(&dir, keep);
    kv_set("last_auto_backup", &crate::api::json::now().to_string());
    Ok(path)
}

pub fn maybe_run_auto_backup() {
    let days = settings_snapshot().auto_backup_days;
    if days == 0 {
        return;
    }
    let now = crate::api::json::now();
    let last: i64 = kv_get("last_auto_backup")
        .and_then(|s| s.parse().ok())
        .unwrap_or(0);
    if now - last >= (days as i64) * 86_400 {
        let _ = run_backup_snapshot(5);
    }
}

fn redact_diagnostic_line(line: &str) -> String {
    let mut s = line.to_string();
    for dd in [dirs::data_dir(), dirs::home_dir()].into_iter().flatten() {
        let p = dd.to_string_lossy();
        if !p.is_empty() {
            s = s.replace(p.as_ref(), "<USER_DIR>");
        }
    }
    // Redact embedded URL credentials case-insensitively (scheme://user:pass@host -> scheme://<redacted>@host)
    for scheme in [
        "http://",
        "https://",
        "socks4://",
        "socks4a://",
        "socks5://",
        "socks5h://",
    ] {
        let mut cursor = 0usize;
        while cursor < s.len() {
            let lower = s.to_ascii_lowercase();
            let Some(rel) = lower[cursor..].find(scheme) else {
                break;
            };
            let pos = cursor + rel;
            let after_scheme = pos + scheme.len();
            let rest = &s[after_scheme..];
            let host_end = rest
                .find(['/', '?', '#', ' ', '\t', '"', '\''])
                .unwrap_or(rest.len());
            if let Some(at) = rest[..host_end].rfind('@') {
                if &rest[..at] == "<redacted>" {
                    cursor = after_scheme + at + 1;
                } else {
                    let mut next = String::with_capacity(s.len());
                    next.push_str(&s[..after_scheme]);
                    next.push_str("<redacted>@");
                    next.push_str(&rest[at + 1..]);
                    s = next;
                    cursor = after_scheme + "<redacted>@".len();
                }
            } else {
                cursor = after_scheme;
            }
        }
    }
    s
}

pub fn build_diagnostic_report(ytdlp: Option<&str>, ffmpeg: bool, mpv: bool) -> String {
    let s = settings_snapshot();
    let db_sz = format_bytes(db_size_bytes());
    let n_subs = subscriptions().len();
    let n_hist = progress_map().len();
    let n_pl = playlists().len();
    let n_notes = video_notes_all("", 10_000).len();
    let mut out = String::new();
    out.push_str(&format!(
        "WeTube Stream Diagnostics ({})\n",
        chrono::Local::now().format("%Y-%m-%d %H:%M:%S")
    ));
    out.push_str(&format!("Version: {}\n", env!("CARGO_PKG_VERSION")));
    out.push_str(&format!(
        "OS / Arch: {} / {}\n",
        std::env::consts::OS,
        std::env::consts::ARCH
    ));
    out.push_str(&format!(
        "Theme: {} | UI Language: {} | Scale: {:.2}\n",
        s.theme, s.ui_language, s.ui_scale
    ));
    out.push_str(&format!(
        "OLED Black: {} | High Contrast: {} | Reduced Motion: {}\n",
        s.oled_black, s.high_contrast, s.reduced_motion
    ));
    out.push_str(&format!(
        "Backend: {} | Proxy configured: {}\n",
        s.stream_backend,
        !s.proxy.trim().is_empty()
    ));
    out.push_str(&format!(
        "Engines: libmpv={} | yt-dlp={} | ffmpeg={}\n",
        mpv,
        ytdlp.unwrap_or("not installed"),
        ffmpeg
    ));
    out.push_str(&format!(
        "Database: {db_sz} ({n_subs} subs, {n_hist} history, {n_pl} playlists, {n_notes} notes)\n"
    ));
    let crash_path = data_dir().join("crash.log");
    if let Ok(raw) = std::fs::read_to_string(&crash_path) {
        let tail: Vec<&str> = raw.lines().rev().take(20).collect();
        if !tail.is_empty() {
            out.push_str("\n--- Recent crash.log entries (latest first, redacted) ---\n");
            for l in tail {
                out.push_str(&redact_diagnostic_line(l));
                out.push('\n');
            }
        }
    }
    out
}

pub fn export_diagnostic_report(
    ytdlp: Option<&str>,
    ffmpeg: bool,
    mpv: bool,
) -> anyhow::Result<PathBuf> {
    let path = data_dir().join("wetube-diagnostics.txt");
    let text = build_diagnostic_report(ytdlp, ffmpeg, mpv);
    std::fs::write(&path, text)?;
    Ok(path)
}

pub fn format_bytes(b: u64) -> String {
    const KB: u64 = 1024;
    const MB: u64 = 1024 * KB;
    const GB: u64 = 1024 * MB;
    if b >= GB {
        format!("{:.2} GB", b as f64 / GB as f64)
    } else if b >= MB {
        format!("{:.1} MB", b as f64 / MB as f64)
    } else if b >= KB {
        format!("{:.0} KB", b as f64 / KB as f64)
    } else {
        format!("{b} B")
    }
}

#[cfg(test)]
pub(crate) static STORE_TEST_LOCK: std::sync::Mutex<()> = std::sync::Mutex::new(());

#[cfg(test)]
mod settings_tests {
    use super::*;

    #[test]
    fn a_bad_field_keeps_the_others() {
        let raw = serde_json::json!({
            "hide_shorts": true,
            "blocked_keywords": ["spoiler"],
            "sb_actions": { "sponsor": "ask" },
            // wrong type, e.g. from another version
            "default_quality": "high",
            "not_a_setting": 1
        });
        let s = settings_from_value(raw);
        assert!(s.hide_shorts);
        assert_eq!(s.blocked_keywords, vec!["spoiler".to_string()]);
        assert_eq!(s.sb_actions.get("sponsor").map(String::as_str), Some("ask"));
        assert_eq!(s.default_quality, Settings::default().default_quality);
    }

    #[test]
    fn damaged_database_is_rebuilt() {
        let dir = std::env::temp_dir().join(format!("st-rebuild-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        let path = dir.join("streamtube.db");
        {
            let c = Connection::open(&path).unwrap();
            c.execute_batch(TABLES).unwrap();
            for i in 0..300 {
                c.execute(
                    "INSERT INTO kv VALUES (?1, ?2)",
                    params![format!("k{i}"), "x".repeat(200)],
                )
                .unwrap();
            }
            c.execute(
                "INSERT INTO subscriptions VALUES ('UC1', 'One', NULL, 1)",
                [],
            )
            .unwrap();
        }
        // scribble over a page in the middle of the file, as a damaged write would
        {
            use std::io::{Seek, SeekFrom, Write};
            let mut f = std::fs::OpenOptions::new().write(true).open(&path).unwrap();
            // the header of a page in the middle of the kv table
            f.seek(SeekFrom::Start(4096 * 6)).unwrap();
            f.write_all(&[0xAB; 64]).unwrap();
        }
        let c = open_checked(&path);
        let ok: String = c
            .query_row("PRAGMA integrity_check", [], |r| r.get(0))
            .unwrap();
        assert_eq!(ok, "ok");
        let n: i64 = c
            .query_row("SELECT COUNT(*) FROM kv", [], |r| r.get(0))
            .unwrap();
        assert!(n > 100, "kept {n} rows");
        let damaged = std::fs::read_dir(&dir)
            .unwrap()
            .filter_map(Result::ok)
            .any(|e| e.file_name().to_string_lossy().contains("damaged"));
        assert!(damaged, "the damaged file is kept");
        drop(c);
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn watch_insights_computes_totals_streak_and_top_channels() {
        let now = 100 * 86_400;
        let mk = |id: &str, ch: &str, day_off: i64, prog: f64, dur: f64| HistoryEntry {
            video: VideoItem {
                id: id.into(),
                title: id.into(),
                channel_name: ch.into(),
                channel_id: Some(ch.into()),
                ..Default::default()
            },
            watched_at: now - day_off * 86_400,
            progress: prog,
            duration: dur,
        };
        let entries = vec![
            mk("v1", "ChanA", 0, 540.0, 600.0),
            mk("v2", "ChanA", 1, 120.0, 400.0),
            mk("v3", "ChanB", 2, 100.0, 100.0),
            mk("v4", "ChanC", 5, 50.0, 200.0),
        ];
        let ins = compute_watch_insights(&entries, now);
        assert_eq!(ins.total_videos, 4);
        assert!((ins.total_watched_secs - 810.0).abs() < 0.01);
        assert_eq!(ins.completed_videos, 2);
        assert_eq!(ins.streak_days, 3);
        assert_eq!(ins.top_channels[0].channel_name, "ChanA");
        assert_eq!(ins.top_channels[0].videos, 2);
        assert_eq!(ins.daily_activity.len(), 84);
        assert_eq!(ins.daily_activity.last().copied(), Some((100, 1)));
        assert_eq!(ins.daily_activity[ins.daily_activity.len() - 2], (99, 1));
    }

    #[test]
    fn diagnostic_report_redacts_secrets_and_includes_version() {
        let rep = build_diagnostic_report(Some("2026.01.01"), true, true);
        assert!(rep.contains(env!("CARGO_PKG_VERSION")));
        assert!(rep.contains("Proxy configured:"));
        assert!(!rep.contains("SAPISID"));
    }

    #[test]
    fn backup_pruning_keeps_newest_n_files() {
        let dir = std::env::temp_dir().join(format!("wt-bk-prune-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        for name in [
            "backup-20260101-000001.json",
            "backup-20260102-000001.json",
            "backup-20260103-000001.json",
            "other.txt",
        ] {
            std::fs::write(dir.join(name), "{}").unwrap();
        }
        prune_old_backups_in_dir(&dir, 2);
        assert!(!dir.join("backup-20260101-000001.json").exists());
        assert!(dir.join("backup-20260102-000001.json").exists());
        assert!(dir.join("backup-20260103-000001.json").exists());
        assert!(dir.join("other.txt").exists());
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn continue_watching_filters_unfinished_mid_video_entries() {
        let mk = |id: &str, prog: f64, dur: f64| HistoryEntry {
            video: VideoItem {
                id: id.into(),
                ..Default::default()
            },
            watched_at: 1000,
            progress: prog,
            duration: dur,
        };
        let entries = vec![
            mk("too_early", 10.0, 500.0),
            mk("short_clip", 30.0, 45.0),
            mk("finished", 550.0, 600.0),
            mk("keep_1", 120.0, 600.0),
            mk("keep_2", 45.0, 300.0),
        ];
        let cw = continue_watching_candidates(&entries, 8);
        let ids: Vec<_> = cw.into_iter().map(|v| v.id).collect();
        assert_eq!(ids, vec!["keep_1", "keep_2"]);
    }

    #[test]
    fn format_bytes_formats_human_units() {
        assert_eq!(format_bytes(512), "512 B");
        assert_eq!(format_bytes(2048), "2 KB");
        assert_eq!(format_bytes(5 * 1024 * 1024), "5.0 MB");
    }

    #[test]
    fn incognito_suppresses_history_and_search() {
        let _guard = STORE_TEST_LOCK.lock().unwrap_or_else(|e| e.into_inner());
        let prev = incognito();
        let vid = VideoItem {
            id: "incog_test_vid".into(),
            title: "Test".into(),
            ..Default::default()
        };
        history_remove(&vid.id);
        search_history_remove("incog_query_test");
        set_incognito(true);
        history_add(&vid);
        history_progress(&vid.id, 12.0, 100.0);
        search_history_add("incog_query_test");
        assert!(
            !history_list("incog_test_vid", 10)
                .iter()
                .any(|h| h.video.id == "incog_test_vid")
        );
        assert!(
            !search_history("incog_query_test", 10)
                .iter()
                .any(|q| q == "incog_query_test")
        );
        set_incognito(prev);
    }

    #[test]
    fn optimize_db_runs_integrity_check() {
        assert_eq!(optimize_db().as_deref(), Ok("ok"));
    }

    #[test]
    fn format_obs_now_playing_json_includes_expected_fields() {
        let v = VideoItem {
            id: "dQw4w9WgXcQ".into(),
            title: "Sample".into(),
            channel_name: "Channel".into(),
            thumbnail: "https://example.com/t.jpg".into(),
            ..Default::default()
        };
        let s = format_obs_now_playing_json(Some(&v), true, 42.5, 180.0, 123456);
        assert!(s.contains("\"title\": \"Sample\""));
        assert!(s.contains("\"playing\": true"));
        assert!(s.contains("https://www.youtube.com/watch?v=dQw4w9WgXcQ"));
        let empty = format_obs_now_playing_json(None, false, 0.0, 0.0, 123456);
        assert!(empty.contains("\"playing\": false"));
    }

    #[test]
    fn normalize_settings_preserves_auto_quality_zero() {
        let mut s = settings_from_value(serde_json::json!({ "default_quality": 0 }));
        normalize_settings(&mut s);
        assert_eq!(s.default_quality, 0);
        let mut invalid = settings_from_value(serde_json::json!({ "default_quality": 9999 }));
        normalize_settings(&mut invalid);
        assert_eq!(invalid.default_quality, 1440);
    }

    #[test]
    fn is_valid_video_id_rejects_traversal_and_accepts_youtube_ids() {
        assert!(is_valid_video_id("dQw4w9WgXcQ"));
        assert!(is_valid_video_id("a_B-1234567"));
        assert!(!is_valid_video_id("../evil/id"));
        assert!(!is_valid_video_id("too_short"));
        assert!(!is_valid_video_id("dQw4w9WgXcQ&list=PL1"));
    }

    #[test]
    fn redact_diagnostic_line_handles_multiple_credential_urls_without_looping() {
        let line = "proxy https://ok.example/path?email=a@b.com and http://alice:s3@r3t@proxy.local:8080/foo socks5://bob:pw@127.0.0.1:1080";
        let redacted = super::redact_diagnostic_line(line);
        assert!(!redacted.contains("alice"));
        assert!(!redacted.contains("s3@r3t"));
        assert!(!redacted.contains("bob:pw"));
        assert!(redacted.contains("https://ok.example/path?email=a@b.com"));
        assert!(redacted.contains("http://<redacted>@proxy.local:8080/foo"));
        assert!(redacted.contains("socks5://<redacted>@127.0.0.1:1080"));
    }

    #[test]
    fn all_ratings_unwraps_json_encoded_values() {
        let _guard = super::STORE_TEST_LOCK
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        super::set_rating("ratTestVid01", 1);
        assert_eq!(super::rating("ratTestVid01"), 1);
        let all = super::all_ratings();
        assert!(all.iter().any(|(v, r)| v == "ratTestVid01" && *r == 1));
    }

    #[test]
    fn playlist_delete_preserves_protected_playlist_items() {
        let pls = playlists();
        let watch_later = pls
            .iter()
            .find(|p| p.protected)
            .expect("protected playlist");
        let vid = VideoItem {
            id: "dQw4w9WgXcQ".into(),
            title: "Keep me".into(),
            ..Default::default()
        };
        playlist_add(watch_later.id, &vid);
        playlist_delete(watch_later.id);
        let items = playlist_items(watch_later.id);
        assert!(items.iter().any(|v| v.id == "dQw4w9WgXcQ"));
        playlist_remove(watch_later.id, "dQw4w9WgXcQ");
    }

    #[test]
    fn playlist_move_atomic_and_history_clear_overflow_safe() {
        let _guard = super::STORE_TEST_LOCK
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        let pid = playlist_create("Wave11MoveTest");
        let v1 = VideoItem {
            id: "mvTestVid01".into(),
            title: "First".into(),
            ..Default::default()
        };
        let v2 = VideoItem {
            id: "mvTestVid02".into(),
            title: "Second".into(),
            ..Default::default()
        };
        playlist_add(pid, &v1);
        playlist_add(pid, &v2);
        playlist_move(pid, "mvTestVid02", -1);
        let ids: Vec<String> = playlist_items(pid).into_iter().map(|v| v.id).collect();
        assert_eq!(ids, vec!["mvTestVid02", "mvTestVid01"]);
        playlist_delete(pid);
        let _ = history_clear_older_than(i64::MAX);
    }

    #[test]
    fn continue_watching_dismiss_preserves_insights_and_survives_remote_merge() {
        let _guard = super::STORE_TEST_LOCK
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        let v = VideoItem {
            id: "cwDismiss01".into(),
            title: "Continue Test".into(),
            channel_name: "Channel".into(),
            ..Default::default()
        };
        let prev_hist_enabled = super::settings_snapshot().history_enabled;
        super::update_settings(|st| st.history_enabled = true);
        let prev_incog = super::incognito();
        super::set_incognito(false);

        super::history_restore(&v, 1_700_000_000, 120.0, 600.0);
        let before = super::continue_watching_candidates(&super::history_list("", 50), 20);
        assert!(before.iter().any(|x| x.id == "cwDismiss01"));

        super::continue_watching_dismiss("cwDismiss01");
        let after = super::continue_watching_candidates(&super::history_list("", 50), 20);
        assert!(!after.iter().any(|x| x.id == "cwDismiss01"));

        // Local progress remains intact for watch insights & resume.
        assert_eq!(super::progress_for("cwDismiss01"), Some((120.0, 600.0)));
        // Remote sync must not resurrect a dismissed item.
        super::history_merge_remote(&v, 180.0, 600.0, 1_700_000_050);
        let after_sync = super::continue_watching_candidates(&super::history_list("", 50), 20);
        assert!(!after_sync.iter().any(|x| x.id == "cwDismiss01"));

        // Cleanup
        super::continue_watching_undismiss("cwDismiss01");
        super::history_remove("cwDismiss01");
        super::update_settings(|st| st.history_enabled = prev_hist_enabled);
        super::set_incognito(prev_incog);
    }

    #[test]
    fn playlist_recompact_or_dedup_closes_position_gaps_atomically() {
        let _guard = super::STORE_TEST_LOCK
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        let pid = playlist_create("Recompact Test");
        let v1 = VideoItem {
            id: "rcTest01".into(),
            title: "One".into(),
            ..Default::default()
        };
        let v2 = VideoItem {
            id: "rcTest02".into(),
            title: "Two".into(),
            ..Default::default()
        };
        playlist_add(pid, &v1);
        playlist_add(pid, &v2);
        {
            let conn = db().lock();
            conn.execute(
                "UPDATE playlist_items SET position=99 WHERE playlist_id=?1 AND video_id='rcTest02'",
                [pid],
            )
            .unwrap();
        }
        let removed = playlist_recompact_or_dedup(pid);
        assert_eq!(removed, 0);
        {
            let conn = db().lock();
            let pos: i64 = conn
                .query_row(
                    "SELECT position FROM playlist_items WHERE playlist_id=?1 AND video_id='rcTest02'",
                    [pid],
                    |r| r.get(0),
                )
                .unwrap();
            assert_eq!(pos, 1);
        }
        playlist_delete(pid);
    }
}
