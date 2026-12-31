//! Player controller: owns the mpv instance, stream selection, SponsorBlock, queue and progress.
use super::mpv::{Mpv, MpvEvent, PropValue};
use crate::api::services::{self, Segment};
use crate::api::streams;
use crate::api::types::*;
use crate::store;
use crate::ui::{blocking, toast};
use gpui_kit::*;
use std::collections::HashSet;
use std::sync::Arc;

pub const AUDIO_PRESETS: &[(&str, &str)] = &[
    ("flat", "Flat"),
    ("cinema", "Cinema"),
    ("voice", "Voice / Podcast"),
    ("bass", "Bass boost"),
    ("night", "Late night"),
    ("custom", "Custom Mixer"),
];

pub fn audio_preset_label(key: &str) -> &'static str {
    match key {
        "flat" => crate::i18n::t("mobile.eq_flat"),
        "bass" => crate::i18n::t("mobile.eq_bass"),
        "voice" => crate::i18n::t("mobile.eq_voice"),
        "cinema" => crate::i18n::t("mobile.eq_cinema"),
        "night" => crate::i18n::t("mobile.eq_night"),
        "custom" => crate::i18n::t("mobile.eq_custom"),
        _ => crate::i18n::t("mobile.eq_flat"),
    }
}

pub fn karaoke_mode_label(key: &str) -> gpui::SharedString {
    match key {
        "soft" => crate::i18n::t("mobile.karaoke_soft").into(),
        "remove" => crate::i18n::t("mobile.karaoke_remove").into(),
        "classic" => crate::i18n::t("mobile.karaoke_classic").into(),
        "vocals" => crate::i18n::t("mobile.karaoke_vocals").into(),
        _ => crate::i18n::t("mobile.karaoke_off").into(),
    }
}

pub fn custom_eq_has_effect(s: &store::Settings) -> bool {
    if s.audio_preset != "custom" {
        return false;
    }
    s.eq_custom_bands
        .iter()
        .any(|g| g.is_finite() && g.abs() >= 0.05)
        || (s.eq_preamp_db.is_finite() && s.eq_preamp_db.abs() >= 0.05)
        || (s.eq_bass_db.is_finite() && s.eq_bass_db.abs() >= 0.05)
        || (s.eq_treble_db.is_finite() && s.eq_treble_db.abs() >= 0.05)
        || (s.eq_pitch_semitones.is_finite() && s.eq_pitch_semitones.abs() >= 0.05)
        || s.eq_surround > 0
        || s.eq_reverb != "none"
}

#[derive(Clone, Copy, Debug)]
pub struct CustomEqConfig<'a> {
    pub bands: &'a [f32],
    pub preamp_db: f32,
    pub bass_db: f32,
    pub treble_db: f32,
    pub pitch_semitones: f32,
    pub surround: i32,
    pub reverb: &'a str,
}

pub const ASPECT_MODES: &[(&str, &str)] = &[
    ("fit", "Fit (default)"),
    ("fill", "Fill (21:9 crop)"),
    ("16:9", "16:9"),
    ("4:3", "4:3"),
];

pub const SHARPEN_MODES: &[(&str, &str)] =
    &[("off", "Off"), ("subtle", "Subtle"), ("crisp", "Crisp")];

pub const HDR_TONE_MAPPINGS: &[(&str, &str)] = &[
    ("auto", "Auto"),
    ("bt.2390", "BT.2390"),
    ("reinhard", "Reinhard"),
    ("hable", "Hable"),
    ("clip", "Clip"),
];

pub fn build_video_filter(mirror: bool, sharpen: &str) -> String {
    let mut parts: Vec<&'static str> = Vec::new();
    if mirror {
        parts.push("hflip");
    }
    match sharpen {
        "subtle" => parts.push("lavfi=[unsharp=5:5:0.5:5:5:0.0]"),
        "crisp" => parts.push("lavfi=[unsharp=5:5:0.9:5:5:0.0]"),
        _ => {}
    }
    parts.join(",")
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct AbLoop {
    pub a: f64,
    pub b: Option<f64>,
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum SleepTimer {
    Until(std::time::Instant),
    EndOfVideo,
}

#[derive(Clone)]
pub struct OsdNotice {
    pub icon: &'static str,
    pub text: String,
    pub until: std::time::Instant,
}

// Spectral centre-gating karaoke (mpv `afftfilt`). Mid/side are split in the time domain into three
// channels: ch0 = M (the only one that is gained), ch1 = S, ch2 = a copy of M. Per FFT bin, the mid is
// attenuated only where it clearly dominates the side energy, i.e. phi = (|M|^2-|S|^2)/(|M|^2+|S|^2)
// is close to 1 (a centre-panned source), inside the vocal band (200 Hz - 4.8 kHz). Bass, drums and
// panned instruments therefore stay untouched. Notes:
// - The graph MUST run single-threaded (`o=[threads=1]`): the channel jobs then run in order 0,1,2
//   and each job's spectrum is destroyed by its own inverse FFT, so ch0 may only read ch1/ch2.
// - A mono-ish source (S ~ 0 in the probed bins) would be wiped entirely, so the depth is capped at
//   -12 dB there (`kk`), blended back to the full depth when side energy is found.
// - Latency: 768 samples (16 ms at 48 kHz).
const KARAOKE_WIN: usize = 1024;
const KARAOKE_LO_HZ: u32 = 200;
const KARAOKE_HI_HZ: u32 = 4800;

fn kar_m(j: &str) -> String {
    format!("(pow(real({j},2),2)+pow(imag({j},2),2))")
}

fn kar_s(j: &str) -> String {
    format!("(pow(real({j},1),2)+pow(imag({j},1),2))")
}

fn karaoke_spectral(mode: &str, k: f32) -> String {
    let f = format!("(b*sr/{KARAOKE_WIN})");
    let cnt = [-20, -10, 0, 10, 20]
        .iter()
        .map(|d| {
            let j = format!("clip(b+({d}),0,nb-1)");
            format!("gt({},0.01*{}+0.000001)", kar_s(&j), kar_m(&j))
        })
        .collect::<Vec<_>>()
        .join("+");
    let kk = format!("min({k},0.75+0.25*clip(({cnt})/2,0,1))");
    let (m, s) = (kar_m("b"), kar_s("b"));
    let gate = format!("clip((({m}-{s})/({m}+{s}+0.000000001)-0.8)/(0.95-0.8),0,1)");
    let w = format!("clip(({f}-{KARAOKE_LO_HZ})/60,0,1)*clip(({KARAOKE_HI_HZ}-{f})/600,0,1)");
    let in_band = format!("between({f},{KARAOKE_LO_HZ},{KARAOKE_HI_HZ})");
    let expr = |x: &str| -> String {
        if mode == "vocals" {
            // Isolate: out = M * gate (in band) and the side channel dropped.
            format!(
                "if(eq(ch,0),if({in_band},(st(9,{w}*{gate});{x}*((1-{k})+{k}*ld(9))),{x}*(1-{k})),\
                 if(eq(ch,1),{x}*(1-{k}),{x}))"
            )
        } else {
            format!(
                "if(eq(ch,0)*{in_band},(st(9,{w}*{gate});if(gt(ld(9),0.0001),{x}*(1-{kk}*ld(9)),{x})),{x})"
            )
        }
    };
    format!(
        "aformat=channel_layouts=stereo,\
         pan=3.0|c0=0.5*c0+0.5*c1|c1=0.5*c0-0.5*c1|c2=0.5*c0+0.5*c1,\
         afftfilt=real='{}':imag='{}':win_size={KARAOKE_WIN}:overlap=0.75,\
         pan=stereo|c0=c0+c1|c1=c0-c1",
        expr("re"),
        expr("im")
    )
}

/// mpv `af` entry for a karaoke mode (`None` for "off"/unknown). Uses mpv's `%len%` quoting so the
/// graph can contain labels, `;` and `,`.
pub fn karaoke_filter(mode: &str) -> Option<String> {
    let (graph, opts) = match mode {
        "soft" => (karaoke_spectral("soft", 0.65), ":o=[threads=1]"),
        "remove" => (karaoke_spectral("remove", 1.0), ":o=[threads=1]"),
        "vocals" => (karaoke_spectral("vocals", 1.0), ":o=[threads=1]"),
        // Phase cancel (L-R) removes the centre completely; restore the mono bass under 140 Hz.
        "classic" => (
            "aformat=channel_layouts=stereo,asplit=2[o][b];\
             [o]pan=stereo|c0=0.7*c0-0.7*c1|c1=0.7*c0-0.7*c1[s];\
             [b]pan=stereo|c0=0.5*c0+0.5*c1|c1=0.5*c0+0.5*c1,lowpass=f=140,lowpass=f=140[bb];\
             [s][bb]amix=inputs=2:normalize=0"
                .to_string(),
            "",
        ),
        _ => return None,
    };
    Some(format!("lavfi=graph=%{}%{}{}", graph.len(), graph, opts))
}

#[allow(clippy::too_many_arguments)]
pub fn build_audio_filter(
    stable_volume: bool,
    preset: &str,
    boost_mb: i32,
    mono: bool,
    balance: f32,
    compressor: bool,
    silence_skip: bool,
    karaoke_mode: &str,
    custom: Option<&CustomEqConfig<'_>>,
) -> String {
    let mut parts: Vec<String> = Vec::new();
    if stable_volume || preset == "night" {
        parts.push("lavfi=[dynaudnorm=f=200:g=15:p=0.92:m=6]".into());
    }
    if compressor {
        parts.push("lavfi=[acompressor=threshold=-20dB:ratio=4:attack=5:release=100]".into());
    }
    if silence_skip {
        parts.push(
            "lavfi=[silenceremove=stop_periods=-1:stop_duration=0.6:stop_threshold=-38dB]".into(),
        );
    }
    match preset {
        "cinema" => parts.push("lavfi=[equalizer=f=60:t=q:w=1.0:g=3,equalizer=f=1000:t=q:w=1.2:g=1,equalizer=f=8000:t=q:w=1.0:g=2.5]".into()),
        "voice" => parts.push("lavfi=[highpass=f=85,equalizer=f=250:t=q:w=1.2:g=-2,equalizer=f=3000:t=q:w=1.4:g=4.5,lowpass=f=11000]".into()),
        "bass" => parts.push("lavfi=[equalizer=f=65:t=q:w=1.0:g=5.5,equalizer=f=140:t=q:w=1.0:g=3]".into()),
        "night" => parts.push("lavfi=[equalizer=f=70:t=q:w=1.0:g=-3.5,equalizer=f=3200:t=q:w=1.4:g=2.5]".into()),
        "custom" => {
            if let Some(cfg) = custom {
                let mut eq_parts: Vec<String> = Vec::new();
                for (freq, &raw_gain) in
                    wetube_core::store::EQ_BAND_FREQS.iter().zip(cfg.bands.iter())
                {
                    if raw_gain.is_finite() && raw_gain.abs() >= 0.05 {
                        let g = raw_gain.clamp(-12.0, 12.0);
                        eq_parts.push(format!("equalizer=f={freq}:t=q:w=1.41:g={g:.1}"));
                    }
                }
                if cfg.bass_db.is_finite() && cfg.bass_db.abs() >= 0.05 {
                    let g = cfg.bass_db.clamp(-12.0, 12.0);
                    eq_parts.push(format!("bass=g={g:.1}:f=100:w=0.6"));
                }
                if cfg.treble_db.is_finite() && cfg.treble_db.abs() >= 0.05 {
                    let g = cfg.treble_db.clamp(-12.0, 12.0);
                    eq_parts.push(format!("treble=g={g:.1}:f=6000:w=0.6"));
                }
                if !eq_parts.is_empty() {
                    parts.push(format!("lavfi=[aresample=48000,{}]", eq_parts.join(",")));
                }
                if cfg.preamp_db.is_finite() && cfg.preamp_db.abs() >= 0.05 {
                    let pre = cfg.preamp_db.clamp(-12.0, 12.0);
                    parts.push(format!("lavfi=[volume={pre:.1}dB]"));
                }
                if cfg.pitch_semitones.is_finite() && cfg.pitch_semitones.abs() >= 0.05 {
                    let semi = cfg.pitch_semitones.clamp(-12.0, 12.0) as f64;
                    let ratio = 2.0_f64.powf(semi / 12.0);
                    let rate = (48000.0 * ratio).round() as u32;
                    let inv = (48000.0 / rate as f64).clamp(0.5, 2.0);
                    parts.push(format!(
                        "lavfi=[aresample=48000,asetrate={rate},aresample=48000,atempo={inv:.5}]"
                    ));
                }
                if !mono && cfg.surround > 0 {
                    let m = 1.0 + (cfg.surround.clamp(0, 100) as f64 / 100.0) * 1.5;
                    parts.push(format!(
                        "lavfi=[aformat=channel_layouts=stereo,extrastereo=m={m:.2}]"
                    ));
                }
                match cfg.reverb {
                    "studio" => parts.push("lavfi=[aecho=0.85:0.9:22:0.2]".into()),
                    "room" => parts.push("lavfi=[aecho=0.8:0.88:35:0.25]".into()),
                    "hall" => parts.push("lavfi=[aecho=0.8:0.88:60|95:0.35|0.25]".into()),
                    "stadium" => parts.push("lavfi=[aecho=0.75:0.85:90|160:0.45|0.3]".into()),
                    _ => {}
                }
            }
        }
        _ => {}
    }
    if !mono && let Some(f) = karaoke_filter(karaoke_mode) {
        parts.push(f);
    }
    let clamped_boost = boost_mb.clamp(0, 1000);
    if clamped_boost > 0 {
        let db = clamped_boost as f64 / 100.0;
        parts.push(format!("lavfi=[volume={db:.1}dB]"));
    }
    if mono {
        parts.push("lavfi=[pan=mono|c0=0.5*c0+0.5*c1]".into());
    } else if balance.is_finite() && balance.abs() >= 0.01 {
        let bal = balance.clamp(-1.0, 1.0);
        parts.push(format!("lavfi=[stereotools=balance_out={bal:.2}]"));
    }
    parts.join(",")
}

pub fn parse_audio_device_list(raw: &str) -> Vec<(String, String)> {
    let Ok(vals) = serde_json::from_str::<Vec<serde_json::Value>>(raw) else {
        return Vec::new();
    };
    vals.into_iter()
        .filter_map(|v| {
            let name = v.get("name").and_then(|x| x.as_str())?.to_string();
            let desc = v
                .get("description")
                .and_then(|x| x.as_str())
                .filter(|s| !s.is_empty())
                .unwrap_or(&name)
                .to_string();
            Some((name, desc))
        })
        .collect()
}

pub fn ab_loop_next(cur: Option<AbLoop>, now: f64, duration: f64) -> Option<AbLoop> {
    let t = if duration > 0.0 {
        now.clamp(0.0, duration)
    } else {
        now.max(0.0)
    };
    match cur {
        None => Some(AbLoop { a: t, b: None }),
        Some(AbLoop { a, b: None }) => {
            if (t - a).abs() < 0.25 {
                None
            } else if t > a {
                Some(AbLoop { a, b: Some(t) })
            } else {
                Some(AbLoop { a: t, b: Some(a) })
            }
        }
        Some(AbLoop { b: Some(_), .. }) => None,
    }
}

pub fn ab_loop_wrap_target(ab: Option<AbLoop>, now: f64) -> Option<f64> {
    match ab {
        Some(AbLoop { a, b: Some(b) }) if now >= b => Some(a),
        _ => None,
    }
}

pub fn format_sleep_remaining(secs: u64) -> String {
    if secs >= 3600 {
        format!("{}h {:02}m", secs / 3600, (secs % 3600) / 60)
    } else {
        format!("{}:{:02}", secs / 60, secs % 60)
    }
}

pub fn next_rotation(deg: i32) -> i32 {
    (deg + 90).rem_euclid(360)
}

pub fn clamp_zoom(z: f64) -> f64 {
    ((z * 100.0).round() / 100.0).clamp(-0.5, 1.5)
}

pub fn clamp_pan(p: f64) -> f64 {
    ((p * 100.0).round() / 100.0).clamp(-0.5, 0.5)
}

pub fn clamp_audio_delay(s: f64) -> f64 {
    ((s * 1000.0).round() / 1000.0).clamp(-2.0, 2.0)
}

pub fn clamp_sub_delay(s: f64) -> f64 {
    ((s * 100.0).round() / 100.0).clamp(-10.0, 10.0)
}

fn queue_insert_next<T>(queue: &mut Vec<T>, pos: &mut Option<usize>, item: T) {
    if let Some(i) = *pos {
        queue.insert((i + 1).min(queue.len()), item);
    } else {
        queue.push(item);
    }
}

fn queue_remove<T>(queue: &mut Vec<T>, pos: &mut Option<usize>, idx: usize) -> bool {
    if idx >= queue.len() {
        return false;
    }
    queue.remove(idx);
    if queue.is_empty() {
        *pos = None;
    } else if let Some(p) = *pos {
        if idx < p {
            *pos = Some(p - 1);
        } else if idx == p && p >= queue.len() {
            *pos = Some(queue.len() - 1);
        }
    }
    true
}

fn queue_move<T>(queue: &mut [T], pos: &mut Option<usize>, idx: usize, delta: isize) -> bool {
    let to = idx as isize + delta;
    if idx >= queue.len() || to < 0 || (to as usize) >= queue.len() || to as usize == idx {
        return false;
    }
    let to = to as usize;
    queue.swap(idx, to);
    if let Some(p) = *pos {
        if p == idx {
            *pos = Some(to);
        } else if p == to {
            *pos = Some(idx);
        }
    }
    true
}

fn queue_reverse_vec<T>(queue: &mut [T], pos: &mut Option<usize>) -> bool {
    if queue.len() < 2 {
        return false;
    }
    queue.reverse();
    if let Some(p) = *pos {
        *pos = Some(queue.len() - 1 - p);
    }
    true
}

fn queue_dedup_vec(queue: &mut Vec<VideoItem>, pos: &mut Option<usize>) -> usize {
    if queue.len() < 2 {
        return 0;
    }
    let active_id = pos.and_then(|i| queue.get(i)).map(|v| v.id.clone());
    let mut seen = std::collections::HashSet::with_capacity(queue.len());
    let before = queue.len();
    queue.retain(|v| seen.insert(v.id.clone()));
    if let Some(id) = active_id {
        *pos = queue.iter().position(|v| v.id == id);
    }
    before - queue.len()
}

pub enum PlayerEvent {
    Ended,
    Loaded,
    /// average colour of the picture changed (ambient mode)
    Ambient,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default)]
pub enum RepeatMode {
    #[default]
    Off,
    All,
    One,
}

impl RepeatMode {
    pub fn label(self) -> &'static str {
        match self {
            Self::Off => "Off",
            Self::All => "All",
            Self::One => "One",
        }
    }

    pub fn next(self) -> Self {
        match self {
            Self::Off => Self::All,
            Self::All => Self::One,
            Self::One => Self::Off,
        }
    }
}

pub struct Player {
    /// speed to go back to while a press-and-hold plays at 2x
    pub boost: Option<f64>,
    mpv: Option<Arc<Mpv>>,
    pub init_error: Option<String>,
    pub video: Option<VideoItem>,
    pub streams: Option<Arc<StreamInfo>>,
    pub loading: bool,
    pub error: Option<String>,
    pub quality: u32,
    pub audio_only: bool,
    pub time: f64,
    pub duration: f64,
    pub paused: bool,
    pub buffering: bool,
    pub seeking: bool,
    pub cache_time: f64,
    pub volume: f64,
    pub muted: bool,
    pub speed: f64,
    pub eof: bool,
    pub frame: Option<Arc<RenderImage>>,
    old_frames: Vec<Arc<RenderImage>>,
    pub video_size: (f64, f64),
    pub segments: Vec<Segment>,
    skipped: HashSet<String>,
    pub sb_prompt: Option<Segment>,
    muted_by_sb: bool,
    pub caption: Option<usize>,
    pub queue: Vec<VideoItem>,
    pub queue_pos: Option<usize>,
    pub last_cleared_queue: Option<(Vec<VideoItem>, Option<usize>)>,
    pub chapters: Vec<Chapter>,
    pub heatmap: Vec<(f64, f64, f32)>,
    /// archived annotations of the current video
    pub annotations: Arc<Vec<crate::api::annotations::Annotation>>,
    /// average colour of recent frames, for the ambient glow
    pub ambient: Option<Rgba>,
    ambient_tick: u32,
    pub loop_video: bool,
    pub repeat_mode: RepeatMode,
    pub note_markers: Vec<f64>,
    load_serial: u64,
    last_progress_save: f64,
    pub storyboard: Option<Storyboard>,
    last_prop_notify: std::time::Instant,
    fallback_tried: bool,
    pub channel_id: Option<String>,
    #[allow(dead_code)]
    pub last_activity: std::time::Instant,
    pub audio_track: Option<String>,
    /// "Stats for nerds" overlay
    pub show_stats: bool,
    pub brightness: f64,
    pub contrast: f64,
    pub saturation: f64,
    pub gamma: f64,
    pub video_rotate: i32,
    pub video_zoom: f64,
    pub video_pan_x: f64,
    pub video_pan_y: f64,
    pub video_mirror: bool,
    prefetched_next_id: Option<String>,
    pub audio_delay: f64,
    pub sub_delay: f64,
    pub secondary_caption: Option<usize>,
    pub ab_loop: Option<AbLoop>,
    pub sleep_timer: Option<SleepTimer>,
    sleep_task: Option<Task<()>>,
    sleep_restore_vol: Option<f64>,
    pub osd: Option<OsdNotice>,
    osd_task: Option<Task<()>>,
    auto_cap: u32,
    stall_since: Option<std::time::Instant>,
    stall_task: Option<Task<()>>,
    pub local_file: Option<String>,
    pub local_lyrics: Vec<(f64, String)>,
    pub controls_locked: bool,
    pub resumed_from_secs: Option<f64>,
    session_watch_secs: f64,
    last_break_tick: Option<std::time::Instant>,
    break_reminded_count: u32,
}

impl EventEmitter<PlayerEvent> for Player {}

pub struct PlayerHandle(pub Entity<Player>);
impl Global for PlayerHandle {}

pub fn player(cx: &App) -> Entity<Player> {
    cx.global::<PlayerHandle>().0.clone()
}

pub fn init(cx: &mut App) {
    let p = cx.new(Player::new);
    cx.set_global(PlayerHandle(p));
}

pub fn enqueue(v: VideoItem, cx: &mut App) {
    player(cx).update(cx, |p, cx| {
        if p.video.is_none() {
            p.queue.push(v.clone());
            p.queue_pos = Some(p.queue.len() - 1);
            p.play(v, None, cx);
        } else {
            if p.queue.is_empty()
                && let Some(cur) = p.video.clone()
            {
                p.queue.push(cur);
                p.queue_pos = Some(0);
            }
            p.queue.push(v);
        }
        cx.notify();
    });
}

pub fn enqueue_next(v: VideoItem, cx: &mut App) {
    player(cx).update(cx, |p, cx| {
        if p.video.is_none() {
            p.queue.push(v.clone());
            p.queue_pos = Some(p.queue.len() - 1);
            p.play(v, None, cx);
        } else {
            if p.queue.is_empty()
                && let Some(cur) = p.video.clone()
            {
                p.queue.push(cur);
                p.queue_pos = Some(0);
            }
            queue_insert_next(&mut p.queue, &mut p.queue_pos, v);
        }
        cx.notify();
    });
}

impl Player {
    fn new(cx: &mut Context<Self>) -> Self {
        let s = store::settings_snapshot();
        Self {
            mpv: None,
            init_error: None,
            video: None,
            streams: None,
            loading: false,
            error: None,
            quality: s.default_quality,
            audio_only: s.audio_only,
            time: 0.0,
            duration: 0.0,
            paused: true,
            buffering: false,
            seeking: false,
            cache_time: 0.0,
            volume: s.volume,
            muted: false,
            speed: s.default_speed,
            boost: None,
            eof: false,
            frame: None,
            old_frames: Vec::new(),
            video_size: (16.0, 9.0),
            segments: Vec::new(),
            skipped: HashSet::new(),
            sb_prompt: None,
            muted_by_sb: false,
            caption: None,
            queue: Vec::new(),
            queue_pos: None,
            chapters: Vec::new(),
            heatmap: Vec::new(),
            annotations: Arc::new(Vec::new()),
            ambient: None,
            ambient_tick: 0,
            loop_video: s.loop_video,
            repeat_mode: if s.loop_video {
                RepeatMode::One
            } else {
                RepeatMode::Off
            },
            note_markers: Vec::new(),
            load_serial: 0,
            last_progress_save: 0.0,
            storyboard: None,
            last_prop_notify: std::time::Instant::now(),
            fallback_tried: false,
            channel_id: None,
            last_activity: std::time::Instant::now(),
            last_cleared_queue: None,
            audio_track: None,
            show_stats: false,
            brightness: 0.0,
            contrast: 0.0,
            saturation: 0.0,
            gamma: 0.0,
            video_rotate: 0,
            video_zoom: 0.0,
            video_pan_x: 0.0,
            video_pan_y: 0.0,
            video_mirror: false,
            prefetched_next_id: None,
            audio_delay: 0.0,
            sub_delay: 0.0,
            secondary_caption: None,
            ab_loop: None,
            sleep_timer: None,
            sleep_task: None,
            sleep_restore_vol: None,
            osd: None,
            osd_task: None,
            auto_cap: 0,
            stall_since: None,
            stall_task: None,
            local_file: None,
            local_lyrics: Vec::new(),
            controls_locked: false,
            resumed_from_secs: None,
            session_watch_secs: 0.0,
            last_break_tick: None,
            break_reminded_count: 0,
        }
        .with_cx(cx)
    }

    fn with_cx(self, _cx: &mut Context<Self>) -> Self {
        self
    }

    fn ensure_mpv(&mut self, cx: &mut Context<Self>) -> Option<Arc<Mpv>> {
        if let Some(m) = &self.mpv {
            return Some(m.clone());
        }
        let s = store::settings_snapshot();
        let (tx, rx) = futures::channel::mpsc::unbounded::<MpvEvent>();
        let vol = format!("{}", s.volume.round());
        let ua = crate::api::http::BROWSER_UA;
        let hw = if s.hwdec { "auto-copy" } else { "no" };
        let opts: Vec<(&str, &str)> = vec![
            ("vo", "libmpv"),
            ("hwdec", hw),
            ("keep-open", "yes"),
            ("idle", "yes"),
            ("ytdl", "no"),
            ("terminal", "no"),
            ("input-default-bindings", "no"),
            ("input-vo-keyboard", "no"),
            ("osc", "no"),
            ("cache", "yes"),
            ("demuxer-max-bytes", "96MiB"),
            ("demuxer-max-back-bytes", "24MiB"),
            ("demuxer-readahead-secs", "40"),
            ("network-timeout", "20"),
            ("user-agent", ua),
            ("volume", &vol),
            ("volume-max", "150"),
            ("hr-seek", "yes"),
            ("force-seekable", "yes"),
            ("audio-client-name", "WeTube Stream"),
            ("sub-font-size", "42"),
            ("sub-border-size", "2.5"),
            ("sub-auto", "no"),
            ("osd-level", "0"),
            // software render path: convert colors only, never scale on the CPU
            ("zimg-fast", "yes"),
            ("zimg-scaler", "bilinear"),
            ("zimg-dither", "no"),
            ("zimg-threads", "auto"),
            ("sws-scaler", "fast-bilinear"),
            ("video-sync", "audio"),
            ("framedrop", "vo"),
        ];
        let opts: Vec<(&str, &str)> = opts.into_iter().collect();
        let proxy = s.proxy.clone();
        let mut opts_owned: Vec<(String, String)> = opts
            .iter()
            .map(|(a, b)| (a.to_string(), b.to_string()))
            .collect();
        // normal videos reach mpv through the app's local stream proxy, which already
        // uses the user's proxy; mpv itself only fetches live streams directly, and can
        // only use HTTP proxies (127.0.0.1 is excluded through no_proxy, see main)
        if crate::store::mpv_http_proxy(&proxy) {
            opts_owned.push(("http-proxy".into(), proxy));
        }
        if let Ok(f) = std::env::var("STREAMTUBE_MPV_LOG") {
            opts_owned.push(("log-file".into(), f));
        }
        let refs: Vec<(&str, &str)> = opts_owned
            .iter()
            .map(|(a, b)| (a.as_str(), b.as_str()))
            .collect();
        match Mpv::new(&refs, move |ev| {
            let _ = tx.unbounded_send(ev);
        }) {
            Ok(m) => {
                self.mpv = Some(m.clone());
                self.apply_audio_filters();
                self.clear_sb_mute();
                self.apply_video_tuning();
                cx.spawn(async move |this, cx| {
                    use futures::StreamExt;
                    let mut rx = rx;
                    while let Some(ev) = rx.next().await {
                        // coalesce queued events
                        let mut batch = vec![ev];
                        while let Ok(e) = rx.try_recv() {
                            batch.push(e);
                        }
                        let ok = this
                            .update(cx, |p, cx| {
                                for e in batch {
                                    p.handle_event(e, cx);
                                }
                            })
                            .is_ok();
                        if !ok {
                            break;
                        }
                    }
                })
                .detach();
                Some(m)
            }
            Err(e) => {
                self.init_error = Some(format!("Could not start the video engine (libmpv): {e}"));
                None
            }
        }
    }

    pub fn mpv(&self) -> Option<Arc<Mpv>> {
        self.mpv.clone()
    }

    fn handle_event(&mut self, ev: MpvEvent, cx: &mut Context<Self>) {
        match ev {
            MpvEvent::Frame => {
                let t0 = std::time::Instant::now();
                crate::perf::add(&crate::perf::UI_FRAMES, 1);
                let _g = scopeguard(move || {
                    crate::perf::add(&crate::perf::UI_HANDLE_US, t0.elapsed().as_micros() as u64)
                });
                if let Some(m) = &self.mpv
                    && let Some(f) = m.take_frame()
                {
                    self.ambient_tick += 1;
                    if self.ambient_tick % 12 == 1 {
                        let st = store::settings_snapshot();
                        if st.ambient_mode && !st.reduced_motion {
                            if let Some(c) = average_color(&f.data, f.width, f.height) {
                                let changed = self
                                    .ambient
                                    .map(|o| {
                                        (o.r - c.r).abs() + (o.g - c.g).abs() + (o.b - c.b).abs()
                                            > 0.04
                                    })
                                    .unwrap_or(true);
                                if changed {
                                    self.ambient = Some(c);
                                    cx.emit(PlayerEvent::Ambient);
                                }
                            }
                        } else if self.ambient.take().is_some() {
                            cx.emit(PlayerEvent::Ambient);
                        }
                    }
                    if let Some(buf) = image::RgbaImage::from_raw(f.width, f.height, f.data) {
                        let img =
                            Arc::new(RenderImage::new(smallvec::smallvec![image::Frame::new(
                                buf
                            )]));
                        if let Some(old) = self.frame.replace(img) {
                            self.old_frames.push(old);
                        }
                        // drop textures of frames that are no longer displayed
                        while self.old_frames.len() > 1 {
                            let o = self.old_frames.remove(0);
                            cx.drop_image(o, None);
                        }
                        cx.notify();
                    }
                }
            }
            MpvEvent::FileLoaded => {
                self.loading = false;
                self.eof = false;
                self.apply_caption();
                cx.emit(PlayerEvent::Loaded);
                cx.notify();
            }
            MpvEvent::PlaybackRestart => {
                self.seeking = false;
                cx.notify();
            }
            MpvEvent::EndFile { eof, error } => {
                if let Some(e) = error
                    && self.video.is_some()
                {
                    if self.loading && !self.fallback_tried {
                        self.fallback_to_ytdlp(cx);
                    } else {
                        self.loading = false;
                        self.error = Some(format!("Playback error: {e}"));
                    }
                }
                if eof && !self.eof {
                    self.eof = true;
                    self.on_ended(cx);
                }
                cx.notify();
            }
            MpvEvent::Prop(name, val) => {
                // While frames are flowing, the frame event already redraws the player;
                // only redraw for clock/cache updates when no video frames arrive.
                let quiet = matches!(name, "time-pos" | "demuxer-cache-time")
                    && !self.paused
                    && !self.audio_only
                    && self.frame.is_some()
                    && self.last_prop_notify.elapsed() < std::time::Duration::from_millis(500);
                match (name, val) {
                    ("time-pos", PropValue::Double(t)) => {
                        self.time = t;
                        self.on_time(cx);
                    }
                    ("duration", PropValue::Double(d)) => self.duration = d,
                    ("pause", PropValue::Flag(b)) => {
                        self.paused = b;
                        if let Some(v) = &self.video {
                            let state = if b { "Paused" } else { "Playing" };
                            crate::os_desktop::set_tray_tooltip(&format!(
                                "{} — WeTube Stream ({state})",
                                v.title
                            ));
                        }
                    }
                    ("eof-reached", PropValue::Flag(b)) => {
                        if b && !self.eof {
                            self.eof = true;
                            self.on_ended(cx);
                        }
                        self.eof = b;
                    }
                    ("paused-for-cache", PropValue::Flag(b)) => {
                        self.buffering = b;
                        if b && self.quality == 0
                            && !self.audio_only
                            && !self.loading
                            && !self.seeking
                            && self.local_file.is_none()
                        {
                            if self.stall_since.is_none() {
                                let started = std::time::Instant::now();
                                self.stall_since = Some(started);
                                self.stall_task = Some(cx.spawn(async move |this, cx| {
                                    cx.background_executor()
                                        .timer(std::time::Duration::from_millis(4500))
                                        .await;
                                    let _ = this.update(cx, |p, cx| {
                                        if p.buffering
                                            && p.quality == 0
                                            && !p.audio_only
                                            && !p.loading
                                            && !p.seeking
                                            && p.local_file.is_none()
                                            && p.stall_since == Some(started)
                                        {
                                            let mut quals = p.available_qualities();
                                            if quals.is_empty() {
                                                quals = vec![1080, 720, 480, 360];
                                            }
                                            let cur = if p.auto_cap > 0 {
                                                p.auto_cap
                                            } else {
                                                let h = p.current_height();
                                                if h > 0 {
                                                    h
                                                } else {
                                                    quals.iter().copied().max().unwrap_or(1080)
                                                }
                                            };
                                            let lower = quals
                                                .into_iter()
                                                .filter(|&q| q < cur && q >= 360)
                                                .max();
                                            if let Some(lower) = lower {
                                                p.auto_cap = lower;
                                                p.stall_since = None;
                                                p.stall_task = None;
                                                p.show_osd(
                                                    "sliders-horizontal",
                                                    format!(
                                                        "{} ({}p)",
                                                        crate::i18n::t("player.quality_auto"),
                                                        lower
                                                    ),
                                                    cx,
                                                );
                                                p.load_current(Some(p.time), true, cx);
                                            }
                                        }
                                    });
                                }));
                            }
                        } else {
                            self.stall_since = None;
                            self.stall_task = None;
                        }
                    }
                    ("seeking", PropValue::Flag(b)) => self.seeking = b,
                    ("demuxer-cache-time", PropValue::Double(c)) => self.cache_time = c,
                    ("speed", PropValue::Double(s)) => {
                        if self.boost.is_none() {
                            self.speed = s;
                        }
                    }
                    ("volume", PropValue::Double(v)) => self.volume = v,
                    ("mute", PropValue::Flag(m)) => self.muted = m,
                    ("dwidth", PropValue::Double(w)) => self.video_size.0 = w,
                    ("dheight", PropValue::Double(h)) => self.video_size.1 = h,
                    _ => {}
                }
                if !quiet {
                    self.last_prop_notify = std::time::Instant::now();
                    cx.notify();
                }
            }
            MpvEvent::Shutdown => {}
        }
    }

    fn on_ended(&mut self, cx: &mut Context<Self>) {
        self.save_progress(true);
        if matches!(self.sleep_timer, Some(SleepTimer::EndOfVideo)) {
            self.sleep_timer = None;
            self.set_paused(true);
            toast(cx, "Sleep timer paused at end of video");
            cx.notify();
            return;
        }
        if self.loop_video || self.repeat_mode == RepeatMode::One {
            self.seek_to(0.0);
            self.set_paused(false);
            return;
        }
        if let Some(pos) = self.queue_pos
            && pos + 1 < self.queue.len()
        {
            self.play_queue_index(pos + 1, cx);
            return;
        }
        if self.repeat_mode == RepeatMode::All {
            if !self.queue.is_empty() {
                self.play_queue_index(0, cx);
                return;
            }
            self.seek_to(0.0);
            self.set_paused(false);
            return;
        }
        // Exhausted queue transitions cleanly into recommended autoplay.
        self.queue.clear();
        self.queue_pos = None;
        cx.emit(PlayerEvent::Ended);
    }

    pub fn play_queue_index(&mut self, idx: usize, cx: &mut Context<Self>) {
        if let Some(v) = self.queue.get(idx).cloned() {
            self.queue_pos = Some(idx);
            let id = v.id.clone();
            if let Some(path) = id.strip_prefix("local:") {
                self.play_local_file(v, path.to_string(), cx);
            } else {
                self.play(v, None, cx);
            }
            crate::ui::app::sync_watch_route(id, cx);
        }
    }

    pub fn play_local_queue(
        &mut self,
        items: Vec<VideoItem>,
        start: usize,
        cx: &mut Context<Self>,
    ) {
        if items.is_empty() {
            return;
        }
        let idx = start.min(items.len() - 1);
        self.queue = items;
        self.queue_pos = None;
        self.play_queue_index(idx, cx);
    }

    pub fn play_prev(&mut self, cx: &mut Context<Self>) {
        if let Some(pos) = self.queue_pos
            && pos > 0
            && self.time < 5.0
        {
            self.play_queue_index(pos - 1, cx);
            return;
        }
        self.seek_to(0.0);
        self.show_osd("skip-back", "Restarted", cx);
    }

    fn on_time(&mut self, cx: &mut Context<Self>) {
        let t = self.time;
        if let Some(a) = ab_loop_wrap_target(self.ab_loop, t) {
            self.seek_to(a);
            return;
        }
        // Pre-buffer next queue item when approaching the end of the current video.
        if self.duration > 30.0
            && (self.duration - t) <= 20.0
            && (self.duration - t) > 0.5
            && let Some(next_id) = self
                .queue_pos
                .and_then(|i| self.queue.get(i + 1))
                .map(|v| v.id.clone())
                .filter(|id| !id.starts_with("local:"))
            && self.prefetched_next_id.as_deref() != Some(next_id.as_str())
        {
            self.prefetched_next_id = Some(next_id.clone());
            crate::api::streams::prefetch(&next_id);
        }
        // Auto-hide resume banner once playback moves well past the resumed timestamp
        if let Some(r) = self.resumed_from_secs
            && !self.paused
            && (t - r).abs() >= 12.0
        {
            self.resumed_from_secs = None;
            cx.notify();
        }
        // progress save
        if (t - self.last_progress_save).abs() >= 5.0 {
            self.save_progress(false);
            let id = self.video.as_ref().map(|v| v.id.clone());
            if let Some(id) = id {
                cx.default_global::<crate::ui::cards::Watched>()
                    .0
                    .insert(id, (t, self.duration));
            }
        }
        // Break reminder timer (accumulated only during active non-paused playback)
        let s = store::settings_snapshot();
        if !self.paused {
            let now_inst = std::time::Instant::now();
            if let Some(prev) = self.last_break_tick {
                let dt = now_inst.saturating_duration_since(prev).as_secs_f64();
                if dt > 0.0 && dt < 5.0 {
                    self.session_watch_secs += dt;
                }
            }
            self.last_break_tick = Some(now_inst);
            if s.break_reminder_mins > 0 {
                let threshold = (s.break_reminder_mins as f64)
                    * 60.0
                    * ((self.break_reminded_count + 1) as f64);
                if self.session_watch_secs >= threshold {
                    self.break_reminded_count += 1;
                    let weak = cx.entity().downgrade();
                    crate::ui::toast_with_action(
                        cx,
                        format!(
                            "{} min watched — take a short break?",
                            s.break_reminder_mins
                        ),
                        Some((
                            "Pause".into(),
                            Arc::new(move |_, cx: &mut App| {
                                if let Some(p) = weak.upgrade() {
                                    p.update(cx, |p, _| p.set_paused(true));
                                }
                            }),
                        )),
                    );
                }
            }
        } else {
            self.last_break_tick = None;
        }
        // SponsorBlock
        if !s.sponsorblock || self.segments.is_empty() {
            return;
        }
        let mut prompt = None;
        let mut in_mute = false;
        for seg in self.segments.clone() {
            let action = s
                .sb_actions
                .get(&seg.category)
                .map(String::as_str)
                .unwrap_or("off");
            if action == "off" || seg.action == "poi" || seg.action == "full" {
                continue;
            }
            let inside = t >= seg.start && t < seg.end - 0.3;
            if !inside {
                continue;
            }
            if seg.action == "mute" {
                in_mute = true;
                continue;
            }
            if seg.end - seg.start < s.sb_min_duration {
                continue;
            }
            match action {
                "skip" if !self.skipped.contains(&seg.uuid) => {
                    self.skipped.insert(seg.uuid.clone());
                    let back_to = seg.start;
                    self.seek_to(seg.end);
                    let server = s.sponsorblock_server.clone();
                    let uuid = seg.uuid.clone();
                    std::thread::spawn(move || services::sponsor_viewed(&server, &uuid));
                    if s.sb_notify {
                        let weak = cx.entity().downgrade();
                        let mut actions: crate::ui::ToastActions = vec![(
                            "Unskip".into(),
                            Arc::new(move |_, cx: &mut App| {
                                if let Some(p) = weak.upgrade() {
                                    p.update(cx, |p, _| p.seek_to(back_to));
                                }
                            }),
                        )];
                        if !s.sb_user_id.is_empty() {
                            for (label, up) in [("Upvote", true), ("Downvote", false)] {
                                let (server, uuid, user) = (
                                    s.sponsorblock_server.clone(),
                                    seg.uuid.clone(),
                                    s.sb_user_id.clone(),
                                );
                                actions.push((
                                    label.into(),
                                    Arc::new(move |_, cx: &mut App| {
                                        let (server, uuid, user) =
                                            (server.clone(), uuid.clone(), user.clone());
                                        cx.spawn(async move |cx| {
                                            let res = crate::ui::blocking(move || {
                                                services::sponsor_vote(&server, &uuid, &user, up)
                                            })
                                            .await;
                                            cx.update(|cx| match res {
                                                Ok(()) => toast(cx, "Thanks for voting"),
                                                Err(e) => toast(cx, format!("Vote failed: {e}")),
                                            });
                                        })
                                        .detach();
                                    }),
                                ));
                            }
                        }
                        crate::ui::toast_with_actions(
                            cx,
                            format!("Skipped {}", services::sponsor_category_name(&seg.category)),
                            actions,
                        );
                    }
                }
                "ask" => prompt = Some(seg.clone()),
                _ => {}
            }
        }
        if in_mute != self.muted_by_sb {
            self.muted_by_sb = in_mute;
            if let Some(m) = &self.mpv {
                m.set_flag("mute", in_mute || self.muted);
            }
        }
        self.sb_prompt = prompt;
    }

    pub fn save_progress(&mut self, force: bool) {
        if let Some(v) = &self.video {
            if v.id.starts_with("local:") {
                return;
            }
            if force || self.time > 0.0 {
                store::history_progress(&v.id, self.time, self.duration);
                self.last_progress_save = self.time;
                crate::api::web::report_progress(&v.id, self.time, !self.paused);
            }
        }
    }

    /// Starts playing a video. Fetches streams, SponsorBlock segments and resumes progress.
    pub fn play(&mut self, video: VideoItem, start: Option<f64>, cx: &mut Context<Self>) {
        self.save_progress(true);
        if let Some(prev) = &self.video
            && !prev.id.starts_with("local:")
        {
            crate::api::web::report_stop(&prev.id, self.time);
        }
        let Some(mpv) = self.ensure_mpv(cx) else {
            self.video = Some(video);
            cx.notify();
            return;
        };
        self.load_serial += 1;
        self.local_file = None;
        self.local_lyrics.clear();
        self.fallback_tried = false;
        self.auto_cap = 0;
        self.stall_since = None;
        self.stall_task = None;
        self.end_boost();
        let serial = self.load_serial;
        self.video = Some(video.clone());
        self.loading = true;
        self.error = None;
        self.ab_loop = None;
        self.video_rotate = 0;
        self.video_zoom = 0.0;
        self.video_pan_x = 0.0;
        self.video_pan_y = 0.0;
        self.video_mirror = false;
        self.prefetched_next_id = None;
        self.audio_delay = 0.0;
        self.sub_delay = 0.0;
        self.secondary_caption = None;
        self.note_markers.clear();
        self.clear_sb_mute();
        self.apply_video_tuning();
        self.apply_sync();
        self.time = 0.0;
        self.duration = video.duration_secs.unwrap_or(0) as f64;
        self.eof = false;
        self.segments.clear();
        self.skipped.clear();
        self.sb_prompt = None;
        self.streams = None;
        self.storyboard = None;
        self.chapters.clear();
        self.heatmap.clear();
        self.annotations = Arc::new(Vec::new());
        self.ambient = None;
        self.channel_id = video.channel_id.clone();
        self.audio_track = None;
        self.refresh_note_markers();
        if let Some(old) = self.frame.take() {
            cx.drop_image(old, None);
        }
        self.controls_locked = false;
        self.resumed_from_secs = None;
        let _ = mpv.command(&["stop"]);
        store::history_add(&video);
        store::write_obs_now_playing(Some(&video), true, 0.0, self.duration);
        crate::os_desktop::set_tray_tooltip(&format!("{} — WeTube Stream", video.title));
        let s = store::settings_snapshot();
        let id = video.id.clone();
        let resume = if start.is_some() {
            start
        } else if s.resume_playback {
            store::progress_map()
                .get(&id)
                .and_then(|(p, d)| (*p > 10.0 && (*d <= 0.0 || *p < d - 15.0)).then_some(*p))
        } else {
            None
        };
        if start.is_none()
            && let Some(pos) = resume
            && pos >= 10.0
        {
            self.resumed_from_secs = Some(pos);
        }
        // with the browser sign-in, the video goes into the account's YouTube history
        // and the position reported as it plays is where other devices resume
        crate::api::web::report_start_at(&video.id, self.duration, resume.unwrap_or(0.0));
        cx.notify();
        if s.annotations {
            self.load_annotations(cx);
        }
        cx.spawn(async move |this, cx| {
            let sb = s.clone();
            let id_sb = id.clone();
            if sb.sponsorblock {
                let this_sb = this.clone();
                cx.spawn(async move |cx| {
                    let segs = blocking(move || {
                        let cats: Vec<String> = sb
                            .sb_actions
                            .iter()
                            .filter(|(_, a)| a.as_str() != "off")
                            .map(|(c, _)| c.clone())
                            .collect();
                        services::sponsor_segments(&id_sb, &sb.sponsorblock_server, &cats)
                            .unwrap_or_default()
                    })
                    .await;
                    let _ = this_sb.update(cx, |p, cx| {
                        if p.load_serial == serial {
                            p.segments = segs;
                            cx.notify();
                        }
                    });
                })
                .detach();
            }
            let id2 = id.clone();
            let res = blocking(move || streams::get_streams(&id2)).await;
            let _ = this.update(cx, |p, cx| {
                if p.load_serial != serial {
                    return;
                }
                match res {
                    Ok(info) => {
                        let info = Arc::new(info);
                        if p.duration <= 0.0 {
                            p.duration = info.length_secs as f64;
                        }
                        if let Some(v) = p.video.as_mut() {
                            if v.channel_id.is_none() && !info.channel_id.is_empty() {
                                v.channel_id = Some(info.channel_id.clone());
                            }
                            if v.title.is_empty() {
                                v.title = info.title.clone();
                            }
                            if v.channel_name.is_empty() {
                                v.channel_name = info.author.clone();
                            }
                        }
                        if p.channel_id.is_none() && !info.channel_id.is_empty() {
                            p.channel_id = Some(info.channel_id.clone());
                        }
                        p.storyboard = info.storyboard.clone();
                        p.streams = Some(info);
                        // default caption
                        let s = store::settings_snapshot();
                        p.caption = if s.captions_enabled {
                            p.streams.as_ref().and_then(|i| {
                                i.captions
                                    .iter()
                                    .position(|c| c.lang.starts_with(&s.captions_lang) && !c.auto)
                                    .or_else(|| {
                                        i.captions
                                            .iter()
                                            .position(|c| c.lang.starts_with(&s.captions_lang))
                                    })
                            })
                        } else {
                            None
                        };
                        // speed per channel
                        let speed = p
                            .channel_id
                            .as_deref()
                            .filter(|_| s.remember_speed_per_channel)
                            .and_then(store::channel_speed)
                            .unwrap_or(s.default_speed);
                        p.speed = speed;
                        p.load_current(resume, false, cx);
                    }
                    Err(e) => {
                        p.loading = false;
                        p.error = Some(e.to_string());
                    }
                }
                cx.notify();
            });
        })
        .detach();
    }

    /// Fetches the current video's archived annotations (most videos have none).
    pub fn load_annotations(&mut self, cx: &mut Context<Self>) {
        let Some(id) = self.video.as_ref().map(|v| v.id.clone()) else {
            return;
        };
        let serial = self.load_serial;
        cx.spawn(async move |this, cx| {
            let list =
                blocking(move || crate::api::annotations::fetch(&id).unwrap_or_default()).await;
            let _ = this.update(cx, |p, cx| {
                if p.load_serial == serial && !list.is_empty() {
                    p.annotations = Arc::new(list);
                    cx.notify();
                }
            });
        })
        .detach();
    }

    /// The built-in streams failed to open: fetch them again through yt-dlp.
    fn fallback_to_ytdlp(&mut self, cx: &mut Context<Self>) {
        self.fallback_tried = true;
        let Some(id) = self.video.as_ref().map(|v| v.id.clone()) else {
            return;
        };
        streams::invalidate(&id);
        let serial = self.load_serial;
        let resume = (self.time > 1.0).then_some(self.time);
        cx.spawn(async move |this, cx| {
            let res = blocking(move || streams::ytdlp_streams(&id)).await;
            let _ = this.update(cx, |p, cx| {
                if p.load_serial != serial {
                    return;
                }
                match res {
                    Ok(info) => {
                        if p.storyboard.is_none() {
                            p.storyboard = info.storyboard.clone();
                        }
                        p.streams = Some(Arc::new(info));
                        p.load_current(resume, false, cx);
                    }
                    Err(e) => {
                        p.loading = false;
                        p.error = Some(format!("Could not play this video: {e}"));
                    }
                }
                cx.notify();
            });
        })
        .detach();
    }

    /// (Re)loads current streams into mpv with current quality/audio settings.
    fn load_current(&mut self, start: Option<f64>, keep_pause: bool, cx: &mut Context<Self>) {
        let (Some(mpv), Some(info)) = (self.mpv.clone(), self.streams.clone()) else {
            return;
        };
        let s = store::settings_snapshot();
        let hls_max = if self.quality == 0 {
            self.auto_cap
        } else {
            self.quality
        };
        let src = if info.hls_only
            || info.is_live
            || (info.video.is_empty() && info.muxed.is_empty())
        {
            let audio = streams::hls_audio_choice(&info, self.audio_track.as_deref());
            let max_h = if info.hls_only || info.is_live {
                hls_max
            } else {
                0
            };
            info.hls_url.as_deref().and_then(|u| {
                crate::player::proxy::local_hls(u, max_h, audio.as_deref(), self.audio_only)
            })
        } else {
            let dash_q = if self.quality == 0 {
                if self.auto_cap > 0 {
                    self.auto_cap
                } else {
                    1080
                }
            } else {
                self.quality
            };
            let (v, a) =
                streams::pick_formats(&info, dash_q, &s.codec_pref, self.audio_track.as_deref());
            let v = if self.audio_only { None } else { v };
            if v.is_none() && a.is_none() {
                info.muxed.last().and_then(|m| {
                    crate::player::proxy::local_url(&m.url, m.content_length, &m.mime)
                })
            } else {
                streams::mpv_source(v, a, info.length_secs)
            }
        };
        let Some(src) = src else {
            self.error = Some("No playable stream found".into());
            self.loading = false;
            return;
        };
        let was_paused = self.paused;
        let mut opts = vec![format!("speed={}", self.speed)];
        if let Some(t) = start.filter(|t| *t > 0.0) {
            opts.push(format!("start={t}"));
        }
        if keep_pause && was_paused {
            opts.push("pause=yes".into());
        } else {
            opts.push("pause=no".into());
        }
        if let Some(v) = &self.video {
            opts.push(mpv_media_title_option(&v.title));
        }
        mpv.set("vid", if self.audio_only { "no" } else { "auto" });
        self.loading = true;
        let joined = opts.join(",");
        let res = mpv.loadfile(&src, "replace", Some(&joined));
        if let Err(e) = res {
            self.error = Some(e.to_string());
        }
        cx.notify();
    }

    /// Applies caption styling settings to mpv (see [`caption_font`] and [`mpv_color`]).
    fn apply_caption_style(&self) {
        let Some(mpv) = &self.mpv else { return };
        let s = store::settings_snapshot();
        mpv.set("sub-font-size", &s.caption_size.to_string());
        mpv.set("sub-font", caption_font(&s.caption_font));
        mpv.set("sub-bold", "no");
        mpv.set("sub-margin-y", "40");
        mpv.set("sub-color", &mpv_color(s.caption_color, s.caption_opacity));
        if s.caption_background {
            mpv.set("sub-border-style", "background-box");
            mpv.set(
                "sub-back-color",
                &mpv_color(s.caption_bg_color, s.caption_bg_opacity),
            );
            mpv.set("sub-border-size", "2");
            mpv.set("sub-shadow-offset", "0");
        } else {
            mpv.set("sub-border-style", "outline-and-shadow");
            mpv.set("sub-border-color", "#FF000000");
            mpv.set("sub-shadow-color", "#80000000");
            let (border, shadow) = match s.caption_edge.as_str() {
                "outline" => ("2.5", "0"),
                "shadow" => ("0", "2"),
                "none" => ("0", "0"),
                _ => ("2.5", "1"),
            };
            mpv.set("sub-border-size", border);
            mpv.set("sub-shadow-offset", shadow);
        }
    }

    pub fn apply_audio_filters(&self) {
        let s = store::settings_snapshot();
        self.apply_audio_filters_with(&s);
    }

    pub fn apply_audio_filters_with(&self, s: &store::Settings) {
        let Some(m) = &self.mpv else { return };
        let custom = CustomEqConfig {
            bands: &s.eq_custom_bands,
            preamp_db: s.eq_preamp_db,
            bass_db: s.eq_bass_db,
            treble_db: s.eq_treble_db,
            pitch_semitones: s.eq_pitch_semitones,
            surround: s.eq_surround,
            reverb: &s.eq_reverb,
        };
        m.set(
            "af",
            &build_audio_filter(
                s.stable_volume,
                &s.audio_preset,
                s.audio_boost_mb,
                s.audio_mono,
                s.audio_balance,
                s.audio_compressor,
                s.audio_silence_skip,
                &s.karaoke_mode,
                Some(&custom),
            ),
        );
        m.set_flag("audio-pitch-correction", s.pitch_correction);
    }

    pub fn audio_devices(&self) -> Vec<(String, String)> {
        let Some(m) = &self.mpv else {
            return Vec::new();
        };
        m.get_string("audio-device-list")
            .map(|raw| parse_audio_device_list(&raw))
            .unwrap_or_default()
    }

    pub fn current_audio_device(&self) -> String {
        self.mpv
            .as_ref()
            .and_then(|m| m.get_string("audio-device"))
            .unwrap_or_else(|| "auto".into())
    }

    pub fn set_audio_device(&mut self, name: &str, desc: &str, cx: &mut Context<Self>) {
        if let Some(m) = &self.mpv {
            m.set("audio-device", name);
            self.show_osd("volume-2", format!("Audio: {desc}"), cx);
            cx.notify();
        }
    }

    pub fn load_local_subtitle(&mut self, path: &std::path::Path, cx: &mut Context<Self>) {
        let Some(m) = &self.mpv else { return };
        let path_str = path.to_string_lossy().into_owned();
        if m.command(&["sub-add", &path_str, "select"]).is_ok() {
            let fname = path
                .file_name()
                .and_then(|n| n.to_str())
                .unwrap_or("Subtitle");
            self.show_osd("captions", fname.to_string(), cx);
            cx.notify();
        }
    }

    pub fn jump_to_live(&mut self, cx: &mut Context<Self>) {
        if let Some(m) = &self.mpv {
            let _ = m.command(&["seek", "100", "absolute-percent"]);
        }
        self.set_paused(false);
        self.show_osd("radio", "Live", cx);
        cx.notify();
    }

    pub fn clear_resumed_hint(&mut self, cx: &mut Context<Self>) {
        if self.resumed_from_secs.take().is_some() {
            cx.notify();
        }
    }

    pub fn restart_from_beginning(&mut self, cx: &mut Context<Self>) {
        self.resumed_from_secs = None;
        self.seek_to(0.0);
        if let Some(v) = &self.video
            && !v.id.starts_with("local:")
        {
            store::history_progress(&v.id, 0.0, self.duration);
            crate::api::web::report_progress(&v.id, 0.0, !self.paused);
        }
        cx.notify();
    }

    pub fn play_local_file(&mut self, video: VideoItem, path: String, cx: &mut Context<Self>) {
        self.save_progress(true);
        if let Some(prev) = &self.video
            && !prev.id.starts_with("local:")
        {
            crate::api::web::report_stop(&prev.id, self.time);
        }
        let Some(mpv) = self.ensure_mpv(cx) else {
            self.video = Some(video);
            self.error = Some("libmpv is required to play local files inside WeTube Stream".into());
            cx.notify();
            return;
        };
        self.load_serial += 1;
        self.auto_cap = 0;
        self.stall_since = None;
        self.stall_task = None;
        self.end_boost();
        self.controls_locked = false;
        self.resumed_from_secs = None;
        self.ab_loop = None;
        if let Some(old) = self.frame.take() {
            cx.drop_image(old, None);
        }
        self.eof = false;
        self.video_rotate = 0;
        self.video_zoom = 0.0;
        self.video_mirror = false;
        self.audio_delay = 0.0;
        self.sub_delay = 0.0;
        self.video_pan_x = 0.0;
        self.video_pan_y = 0.0;
        self.prefetched_next_id = None;
        self.local_file = Some(path.clone());
        let lrc_path = std::path::Path::new(&path).with_extension("lrc");
        let vtt_path = std::path::Path::new(&path).with_extension("vtt");
        self.local_lyrics = std::fs::read_to_string(&lrc_path)
            .ok()
            .map(|raw| parse_lrc(&raw))
            .filter(|v| !v.is_empty())
            .or_else(|| {
                std::fs::read_to_string(&vtt_path)
                    .ok()
                    .map(|raw| parse_vtt_lyrics(&raw))
            })
            .unwrap_or_default();
        self.video = Some(video.clone());
        self.streams = None;
        self.chapters.clear();
        self.segments.clear();
        self.heatmap.clear();
        self.storyboard = None;
        self.annotations = Arc::new(Vec::new());
        self.refresh_note_markers();
        self.loading = false;
        self.error = None;
        self.time = 0.0;
        self.duration = video.duration_secs.unwrap_or(0) as f64;
        self.paused = false;
        self.muted_by_sb = false;
        mpv.set_flag("mute", self.muted);
        mpv.set("vid", "auto");
        mpv.set("video-rotate", "0");
        mpv.set_f64("video-zoom", 0.0);
        mpv.set("vf", "");
        self.apply_audio_filters();
        self.apply_video_tuning();
        self.apply_sync();
        let _ = mpv.command(&["loadfile", &path, "replace"]);
        mpv.set_flag("pause", false);
        store::write_obs_now_playing(Some(&video), true, 0.0, self.duration);
        crate::os_desktop::set_tray_tooltip(&format!("{} — WeTube Stream", video.title));
        self.show_osd("hard-drive", "Playing offline file", cx);
        cx.notify();
    }

    pub fn apply_video_tuning(&self) {
        let Some(m) = &self.mpv else { return };
        let s = store::settings_snapshot();
        let (panscan, aspect) = match s.video_aspect.as_str() {
            "fill" => (1.0, "-1"),
            "16:9" => (0.0, "16:9"),
            "4:3" => (0.0, "4:3"),
            _ => (0.0, "-1"),
        };
        m.set_f64("panscan", panscan);
        m.set("video-aspect-override", aspect);
        m.set_flag("deband", s.video_deband);
        m.set_f64("brightness", self.brightness);
        m.set_f64("contrast", self.contrast);
        m.set_f64("saturation", self.saturation);
        m.set_f64("gamma", self.gamma);
        m.set("video-rotate", &self.video_rotate.to_string());
        m.set_f64("video-zoom", self.video_zoom);
        m.set_f64("video-pan-x", self.video_pan_x);
        m.set_f64("video-pan-y", self.video_pan_y);
        let tone = match s.hdr_tone_mapping.as_str() {
            "bt.2390" | "reinhard" | "hable" | "clip" => s.hdr_tone_mapping.as_str(),
            _ => "auto",
        };
        m.set("tone-mapping", tone);
        m.set(
            "vf",
            &build_video_filter(self.video_mirror, &s.video_sharpen),
        );
    }

    pub fn apply_sync(&self) {
        let Some(m) = &self.mpv else { return };
        m.set_f64("audio-delay", self.audio_delay);
        m.set_f64("sub-delay", self.sub_delay);
    }

    fn clear_sb_mute(&mut self) {
        self.muted_by_sb = false;
        if let Some(m) = &self.mpv {
            m.set_flag("mute", self.muted);
        }
    }

    pub fn set_picture(&mut self, brightness: f64, contrast: f64, saturation: f64, gamma: f64) {
        self.brightness = brightness.clamp(-50.0, 50.0);
        self.contrast = contrast.clamp(-50.0, 50.0);
        self.saturation = saturation.clamp(-50.0, 50.0);
        self.gamma = gamma.clamp(-50.0, 50.0);
        self.apply_video_tuning();
    }

    pub fn reset_picture(&mut self) {
        self.video_rotate = 0;
        self.video_zoom = 0.0;
        self.video_pan_x = 0.0;
        self.video_pan_y = 0.0;
        self.video_mirror = false;
        self.set_picture(0.0, 0.0, 0.0, 0.0);
    }

    pub fn picture_modified(&self) -> bool {
        self.brightness.abs() > 0.01
            || self.contrast.abs() > 0.01
            || self.saturation.abs() > 0.01
            || self.gamma.abs() > 0.01
            || self.video_rotate != 0
            || self.video_zoom.abs() > 0.01
            || self.video_pan_x.abs() > 0.01
            || self.video_pan_y.abs() > 0.01
            || self.video_mirror
    }

    pub fn rotate_video_cw(&mut self, cx: &mut Context<Self>) {
        self.video_rotate = next_rotation(self.video_rotate);
        self.apply_video_tuning();
        self.show_osd("rotate-cw", format!("Rotate {}°", self.video_rotate), cx);
    }

    pub fn toggle_mirror(&mut self, cx: &mut Context<Self>) {
        self.video_mirror = !self.video_mirror;
        self.apply_video_tuning();
        self.show_osd(
            "flip-horizontal-2",
            if self.video_mirror {
                "Mirror on"
            } else {
                "Mirror off"
            },
            cx,
        );
    }

    pub fn adjust_zoom(&mut self, delta: f64, cx: &mut Context<Self>) {
        self.video_zoom = clamp_zoom(self.video_zoom + delta);
        if self.video_zoom <= 0.01 {
            self.video_pan_x = 0.0;
            self.video_pan_y = 0.0;
        }
        self.apply_video_tuning();
        let ic = if delta >= 0.0 { "zoom-in" } else { "zoom-out" };
        self.show_osd(ic, format!("Zoom {:+.0}%", self.video_zoom * 100.0), cx);
    }

    pub fn adjust_pan(&mut self, dx: f64, dy: f64, cx: &mut Context<Self>) {
        self.video_pan_x = clamp_pan(self.video_pan_x + dx);
        self.video_pan_y = clamp_pan(self.video_pan_y + dy);
        self.apply_video_tuning();
        self.show_osd(
            "zoom-in",
            format!(
                "Pan {:.0}%, {:.0}%",
                self.video_pan_x * 100.0,
                self.video_pan_y * 100.0
            ),
            cx,
        );
    }

    pub fn reset_pan(&mut self, cx: &mut Context<Self>) {
        self.video_pan_x = 0.0;
        self.video_pan_y = 0.0;
        self.apply_video_tuning();
        self.show_osd("rotate-ccw", "Pan centered", cx);
    }

    pub fn adjust_audio_delay(&mut self, delta: f64, cx: &mut Context<Self>) {
        self.audio_delay = clamp_audio_delay(self.audio_delay + delta);
        self.apply_sync();
        self.show_osd(
            "audio-waveform",
            format!("Audio sync {:+.0} ms", self.audio_delay * 1000.0),
            cx,
        );
    }

    pub fn reset_audio_delay(&mut self, cx: &mut Context<Self>) {
        self.audio_delay = 0.0;
        self.apply_sync();
        self.show_osd("audio-waveform", "Audio sync 0 ms", cx);
    }

    pub fn adjust_sub_delay(&mut self, delta: f64, cx: &mut Context<Self>) {
        self.sub_delay = clamp_sub_delay(self.sub_delay + delta);
        self.apply_sync();
        self.show_osd(
            "captions",
            format!("Subtitle sync {:+.2}s", self.sub_delay),
            cx,
        );
    }

    pub fn reset_sub_delay(&mut self, cx: &mut Context<Self>) {
        self.sub_delay = 0.0;
        self.apply_sync();
        self.show_osd("captions", "Subtitle sync 0.00s", cx);
    }

    pub fn show_osd(
        &mut self,
        icon: &'static str,
        text: impl Into<String>,
        cx: &mut Context<Self>,
    ) {
        let until = std::time::Instant::now() + std::time::Duration::from_millis(1200);
        self.osd = Some(OsdNotice {
            icon,
            text: text.into(),
            until,
        });
        self.osd_task = Some(cx.spawn(async move |this, cx| {
            cx.background_executor()
                .timer(std::time::Duration::from_millis(1250))
                .await;
            let _ = this.update(cx, |p, cx| {
                if p.osd.as_ref().is_some_and(|o| o.until == until) {
                    p.osd = None;
                    p.osd_task = None;
                    cx.notify();
                }
            });
        }));
        cx.notify();
    }

    pub fn cycle_ab_loop(&mut self, cx: &mut Context<Self>) {
        self.ab_loop = ab_loop_next(self.ab_loop, self.time, self.duration);
        match self.ab_loop {
            Some(AbLoop { a, b: None }) => {
                self.show_osd(
                    "repeat-1",
                    format!("Loop A: {}", crate::api::json::format_duration(a as u64)),
                    cx,
                );
            }
            Some(AbLoop { a, b: Some(b) }) => {
                self.show_osd(
                    "repeat-1",
                    format!(
                        "A–B Loop: {} → {}",
                        crate::api::json::format_duration(a as u64),
                        crate::api::json::format_duration(b as u64)
                    ),
                    cx,
                );
            }
            None => self.show_osd("repeat-1", "A–B Loop off", cx),
        }
    }

    pub fn clear_ab_loop(&mut self, cx: &mut Context<Self>) {
        if self.ab_loop.take().is_some() {
            self.show_osd("repeat-1", "A–B Loop off", cx);
        }
    }

    pub fn set_ab_loop_range(&mut self, a: f64, b: f64, label: &str, cx: &mut Context<Self>) {
        let (a, b) = if a <= b {
            (a.max(0.0), b.max(0.0))
        } else {
            (b.max(0.0), a.max(0.0))
        };
        if (b - a) < 0.25 {
            return;
        }
        self.ab_loop = Some(AbLoop { a, b: Some(b) });
        self.seek_to(a);
        self.show_osd("repeat-1", format!("Loop: {label}"), cx);
    }

    pub fn set_sleep_minutes(&mut self, minutes: u64, cx: &mut Context<Self>) {
        if let Some(vol) = self.sleep_restore_vol.take() {
            self.set_volume(vol);
        }
        let target = std::time::Instant::now() + std::time::Duration::from_secs(minutes * 60);
        self.sleep_timer = Some(SleepTimer::Until(target));
        self.show_osd("timer", format!("Sleep timer: {minutes} min"), cx);
        self.sleep_task = Some(cx.spawn(async move |this, cx| {
            loop {
                cx.background_executor()
                    .timer(std::time::Duration::from_secs(1))
                    .await;
                let keep = this
                    .update(cx, |p, cx| {
                        let Some(SleepTimer::Until(deadline)) = p.sleep_timer else {
                            return false;
                        };
                        let now = std::time::Instant::now();
                        if now >= deadline {
                            p.sleep_timer = None;
                            p.sleep_task = None;
                            let restore = p.sleep_restore_vol.take();
                            p.set_paused(true);
                            if let Some(v) = restore {
                                p.volume = v;
                                if let Some(m) = &p.mpv {
                                    m.set_f64("volume", v);
                                }
                            }
                            p.show_osd("timer", "Sleep timer paused playback", cx);
                            toast(cx, "Sleep timer paused playback");
                            return false;
                        }
                        let rem = deadline.duration_since(now).as_secs_f64();
                        if rem <= 5.0 {
                            let base = *p.sleep_restore_vol.get_or_insert(p.volume);
                            let faded = (base * (rem / 5.0).clamp(0.0, 1.0)).max(0.0);
                            p.volume = faded;
                            if let Some(m) = &p.mpv {
                                m.set_f64("volume", faded);
                            }
                        }
                        cx.notify();
                        true
                    })
                    .unwrap_or(false);
                if !keep {
                    break;
                }
            }
        }));
    }

    pub fn set_sleep_end_of_video(&mut self, cx: &mut Context<Self>) {
        self.sleep_task = None;
        if let Some(vol) = self.sleep_restore_vol.take() {
            self.set_volume(vol);
        }
        self.sleep_timer = Some(SleepTimer::EndOfVideo);
        self.show_osd("timer", "Sleep: End of video", cx);
    }

    pub fn cancel_sleep_timer(&mut self, cx: &mut Context<Self>) {
        self.sleep_task = None;
        self.sleep_timer = None;
        if let Some(vol) = self.sleep_restore_vol.take() {
            self.set_volume(vol);
        }
        self.show_osd("timer", "Sleep timer off", cx);
    }

    pub fn sleep_remaining_label(&self) -> Option<String> {
        match self.sleep_timer {
            Some(SleepTimer::EndOfVideo) => Some("End of video".into()),
            Some(SleepTimer::Until(deadline)) => {
                let rem = deadline
                    .saturating_duration_since(std::time::Instant::now())
                    .as_secs();
                Some(format_sleep_remaining(rem))
            }
            None => None,
        }
    }

    pub fn queue_remove_at(&mut self, idx: usize, cx: &mut Context<Self>) {
        if queue_remove(&mut self.queue, &mut self.queue_pos, idx) {
            cx.notify();
        }
    }

    pub fn queue_move_item(&mut self, idx: usize, delta: isize, cx: &mut Context<Self>) {
        if queue_move(&mut self.queue, &mut self.queue_pos, idx, delta) {
            cx.notify();
        }
    }

    pub fn queue_reverse(&mut self, cx: &mut Context<Self>) {
        if queue_reverse_vec(&mut self.queue, &mut self.queue_pos) {
            self.show_osd("arrow-up-down", crate::i18n::t("watch.q_reversed"), cx);
            cx.notify();
        }
    }

    pub fn queue_dedup(&mut self, cx: &mut Context<Self>) {
        let removed = queue_dedup_vec(&mut self.queue, &mut self.queue_pos);
        if removed > 0 {
            self.show_osd(
                "list-x",
                format!("{} (-{removed})", crate::i18n::t("watch.q_deduped")),
                cx,
            );
            cx.notify();
        }
    }

    pub fn clear_queue_with_undo(&mut self, cx: &mut Context<Self>) -> bool {
        if self.queue.is_empty() {
            return false;
        }
        let prev_q = std::mem::take(&mut self.queue);
        let prev_pos = self.queue_pos.take();
        self.last_cleared_queue = Some((prev_q, prev_pos));
        cx.notify();
        true
    }

    pub fn undo_clear_queue(&mut self, cx: &mut Context<Self>) -> bool {
        let Some((q, pos)) = self.last_cleared_queue.take() else {
            return false;
        };
        self.queue = q;
        self.queue_pos = pos;
        self.show_osd("undo-2", crate::i18n::t("watch.q_restored"), cx);
        cx.notify();
        true
    }

    /// Re-applies settings that affect the current playback.
    pub fn apply_settings(&mut self, cx: &mut Context<Self>) {
        let s = store::settings_snapshot();
        if s.loop_video != self.loop_video {
            self.set_loop(s.loop_video);
        }
        if let Some(m) = &self.mpv {
            m.set("hwdec", if s.hwdec { "auto-copy" } else { "no" });
        }
        self.apply_audio_filters();
        self.clear_sb_mute();
        self.apply_video_tuning();
        self.apply_sync();
        self.apply_caption_style();
        if self.video.is_some() {
            if s.audio_only != self.audio_only {
                self.set_audio_only(s.audio_only, cx);
            }
            let want_caps = s.captions_enabled;
            if want_caps && self.caption.is_none() {
                if let Some(i) = self.streams.as_ref().and_then(|i| {
                    i.captions
                        .iter()
                        .position(|c| c.lang.starts_with(&s.captions_lang) && !c.auto)
                        .or_else(|| {
                            i.captions
                                .iter()
                                .position(|c| c.lang.starts_with(&s.captions_lang))
                        })
                }) {
                    self.caption = Some(i);
                    self.apply_caption();
                }
            } else if !want_caps && self.caption.is_some() {
                self.caption = None;
                self.apply_caption();
            }
        }
        cx.notify();
    }

    fn apply_caption(&mut self) {
        self.apply_caption_style();
        let (Some(mpv), Some(info)) = (&self.mpv, &self.streams) else {
            return;
        };
        mpv.set("secondary-sid", "no");
        mpv.set("sid", "no");
        if let Some(raw) = mpv.get_string("track-list")
            && let Ok(tracks) = serde_json::from_str::<Vec<serde_json::Value>>(&raw)
        {
            for tr in tracks.iter().rev() {
                if tr.get("type").and_then(|v| v.as_str()) == Some("sub")
                    && let Some(id) = tr.get("id").and_then(|v| v.as_u64())
                {
                    let id_s = id.to_string();
                    let _ = mpv.command(&["sub-remove", &id_s]);
                }
            }
        }
        let _ = mpv.command(&["sub-remove"]);
        if let Some(primary) = self.caption {
            if let Some(c) = info.captions.get(primary) {
                let _ = mpv.command(&["sub-add", &c.url, "select", &c.name, &c.lang]);
                if let Some(sec) = self.secondary_caption.filter(|&j| j != primary)
                    && let Some(c2) = info.captions.get(sec)
                {
                    let _ = mpv.command(&["sub-add", &c2.url, "auto", &c2.name, &c2.lang]);
                    mpv.set("secondary-sid", "auto");
                }
            }
        } else {
            self.secondary_caption = None;
        }
    }

    pub fn set_caption(&mut self, idx: Option<usize>, cx: &mut Context<Self>) {
        self.caption = idx;
        if idx.is_none() || self.secondary_caption == idx {
            self.secondary_caption = None;
        }
        self.apply_caption();
        if let Some(i) = idx {
            if let Some(c) = self.streams.as_ref().and_then(|s| s.captions.get(i)) {
                let lang = c.lang.split('-').next().unwrap_or("en").to_string();
                store::update_settings(|s| {
                    s.captions_enabled = true;
                    s.captions_lang = lang;
                });
            }
        } else {
            store::update_settings(|s| s.captions_enabled = false);
        }
        cx.notify();
    }

    pub fn set_secondary_caption(&mut self, idx: Option<usize>, cx: &mut Context<Self>) {
        if self.caption.is_none() && idx.is_some() {
            toast(cx, "Enable primary captions first");
            return;
        }
        self.secondary_caption = idx.filter(|&j| Some(j) != self.caption);
        self.apply_caption();
        cx.notify();
    }

    /// Where "Jump ahead" goes: the next part of the video most viewers skip to.
    pub fn jump_ahead_target(&self) -> Option<f64> {
        let from = self.time + 5.0;
        let later: Vec<&(f64, f64, f32)> = self.heatmap.iter().filter(|m| m.0 > from).collect();
        let max = later.iter().map(|m| m.2).fold(0.0f32, f32::max);
        if max <= 0.0 {
            return None;
        }
        // first local peak that is close to the strongest one ahead
        for (i, m) in later.iter().enumerate() {
            let next = later.get(i + 1).map(|n| n.2).unwrap_or(0.0);
            if m.2 >= max * 0.8 && m.2 >= next {
                return Some(m.0);
            }
        }
        None
    }

    pub fn set_quality(&mut self, q: u32, cx: &mut Context<Self>) {
        if store::settings_snapshot().remember_quality {
            store::update_settings(|s| s.default_quality = q);
        }
        self.quality = q;
        self.auto_cap = 0;
        self.stall_since = None;
        self.stall_task = None;
        let t = self.time;
        self.load_current(Some(t), true, cx);
    }

    pub fn set_audio_track(&mut self, lang: Option<String>, cx: &mut Context<Self>) {
        self.audio_track = lang;
        let t = self.time;
        self.load_current(Some(t), true, cx);
    }

    pub fn set_audio_only(&mut self, on: bool, cx: &mut Context<Self>) {
        self.audio_only = on;
        store::update_settings(|s| s.audio_only = on);
        if let Some(old) = self.frame.take() {
            cx.drop_image(old, None);
        }
        if self.local_file.is_some() {
            if let Some(m) = &self.mpv {
                m.set("vid", if on { "no" } else { "auto" });
            }
            cx.notify();
            return;
        }
        let t = self.time;
        self.load_current(Some(t), true, cx);
    }

    pub fn available_qualities(&self) -> Vec<u32> {
        let mut q: Vec<u32> = self
            .streams
            .as_ref()
            .map(|s| {
                s.video
                    .iter()
                    .filter(|f| f.height > 0)
                    .map(streams::fmt_class)
                    .collect()
            })
            .unwrap_or_default();
        if q.is_empty() {
            q = self
                .streams
                .as_ref()
                .map(|s| {
                    s.muxed
                        .iter()
                        .filter(|f| f.height > 0)
                        .map(streams::fmt_class)
                        .collect()
                })
                .unwrap_or_default();
        }
        q.sort_unstable_by(|a, b| b.cmp(a));
        q.dedup();
        if q.is_empty() && self.streams.as_ref().is_some_and(|s| s.hls_url.is_some()) {
            q = vec![1080, 720, 480, 360];
        }
        q
    }

    pub fn audio_tracks(&self) -> Vec<String> {
        let mut t: Vec<String> = self
            .streams
            .as_ref()
            .map(|s| {
                s.audio
                    .iter()
                    .filter_map(|a| a.audio_language.clone())
                    .collect()
            })
            .unwrap_or_default();
        t.sort();
        t.dedup();
        t
    }

    pub fn current_height(&self) -> u32 {
        if self.video_size.1 <= 0.0 {
            return 0;
        }
        streams::quality_class(self.video_size.0 as u32, self.video_size.1 as u32)
    }

    /// Playback details for the "Stats for nerds" overlay, read from mpv.
    pub fn stats(&self) -> Vec<(&'static str, String)> {
        let Some(m) = &self.mpv else {
            return Vec::new();
        };
        let f = |k: &str| m.get_f64(k);
        let st = |k: &str| m.get_string(k).filter(|s| !s.is_empty());
        let mut out: Vec<(&'static str, String)> = Vec::new();
        if let Some(v) = &self.video {
            let source = self.streams.as_ref().map(|s| s.source).unwrap_or("");
            out.push((
                "Video ID",
                if source.is_empty() {
                    v.id.clone()
                } else {
                    format!("{}  ·  via {source}", v.id)
                },
            ));
        }
        if !self.audio_only {
            let (w, h) = (
                f("video-params/w").unwrap_or(0.0),
                f("video-params/h").unwrap_or(0.0),
            );
            let fps = f("container-fps")
                .or_else(|| f("estimated-vf-fps"))
                .unwrap_or(0.0);
            if w > 0.0 {
                out.push(("Resolution", format!("{w:.0}x{h:.0}@{fps:.0}")));
            }
            let dropped =
                f("frame-drop-count").unwrap_or(0.0) + f("decoder-frame-drop-count").unwrap_or(0.0);
            let shown = f("estimated-frame-number").unwrap_or(0.0);
            out.push(("Frames", format!("{dropped:.0} dropped of {shown:.0}")));
            if let Some(c) = st("video-codec") {
                let pf = st("video-params/hw-pixelformat")
                    .or_else(|| st("video-params/pixelformat"))
                    .unwrap_or_default();
                out.push((
                    "Video codec",
                    if pf.is_empty() {
                        c
                    } else {
                        format!("{c}  ·  {pf}")
                    },
                ));
            }
            let hw = st("hwdec-current")
                .filter(|s| s != "no")
                .unwrap_or_else(|| "off (software)".into());
            out.push(("Hardware decoding", hw));
            let color = [
                st("video-params/colormatrix"),
                st("video-params/primaries"),
                st("video-params/gamma"),
            ]
            .into_iter()
            .flatten()
            .collect::<Vec<_>>();
            if !color.is_empty() {
                out.push(("Color", color.join(" / ")));
            }
        }
        if let Some(c) = st("audio-codec-name").or_else(|| st("audio-codec")) {
            let rate = f("audio-params/samplerate")
                .map(|r| format!("  ·  {:.1} kHz", r / 1000.0))
                .unwrap_or_default();
            let ch = f("audio-params/channel-count")
                .map(|c| format!("  ·  {c:.0} ch"))
                .unwrap_or_default();
            out.push(("Audio codec", format!("{c}{rate}{ch}")));
        }
        let kbps = |k: &str| {
            f(k).filter(|b| *b > 0.0)
                .map(|b| format!("{:.0} kbps", b / 1000.0))
        };
        let rates = [
            kbps("video-bitrate").map(|v| format!("video {v}")),
            kbps("audio-bitrate").map(|a| format!("audio {a}")),
        ]
        .into_iter()
        .flatten()
        .collect::<Vec<_>>();
        if !rates.is_empty() {
            out.push(("Bitrate", rates.join("  ·  ")));
        }
        if let Some(b) = f("demuxer-cache-duration") {
            out.push(("Buffer health", format!("{b:.2} s")));
        }
        if let Some(sp) = f("cache-speed") {
            out.push(("Connection speed", format!("{:.0} Kbps", sp * 8.0 / 1000.0)));
        }
        if let Some(mb) = m.get_f64("demuxer-cache-state/fw-bytes") {
            out.push(("Buffered data", format!("{:.1} MB", mb / 1048576.0)));
        }
        out.push((
            "Volume",
            format!(
                "{:.0}%{}",
                self.volume,
                if self.muted { " (muted)" } else { "" }
            ),
        ));
        out.push(("Speed", format!("{:.2}x", self.speed)));
        if let Some(a) = f("avsync") {
            out.push(("A/V sync", format!("{:+.1} ms", a * 1000.0)));
        }
        out.push((
            "Position",
            format!("{:.1} / {:.1} s", self.time, self.duration),
        ));
        out
    }

    // ───── transport controls ─────

    pub fn toggle_pause(&mut self) {
        if self.eof {
            self.seek_to(0.0);
            self.set_paused(false);
            return;
        }
        let p = !self.paused;
        self.set_paused(p);
    }

    pub fn set_paused(&mut self, p: bool) {
        if p {
            self.end_boost();
        }
        self.paused = p;
        if let Some(m) = &self.mpv {
            m.set_flag("pause", p);
        }
        if p {
            self.save_progress(true);
        }
        store::write_obs_now_playing(self.video.as_ref(), !p, self.time, self.duration);
        if let Some(v) = &self.video {
            let state = if p { "Paused" } else { "Playing" };
            crate::os_desktop::set_tray_tooltip(&format!("{} — WeTube Stream ({state})", v.title));
        }
    }

    pub fn seek_to(&mut self, t: f64) {
        let t = if self.duration > 0.0 {
            t.clamp(0.0, (self.duration - 0.1).max(0.0))
        } else {
            t.max(0.0)
        };
        self.time = t;
        if let Some(m) = &self.mpv {
            let _ = m.command(&["seek", &format!("{t}"), "absolute+exact"]);
        }
    }

    pub fn seek_by(&mut self, d: f64) {
        let t = self.time + d;
        self.seek_to(t);
    }

    pub fn set_volume(&mut self, v: f64) {
        let v = v.clamp(0.0, 150.0);
        self.volume = v;
        if let Some(m) = &self.mpv {
            m.set_f64("volume", v);
            if self.muted && v > 0.0 {
                m.set_flag("mute", false);
                self.muted = false;
            }
        }
        store::update_settings(|s| s.volume = v.min(100.0));
    }

    pub fn toggle_mute(&mut self) {
        self.muted = !self.muted;
        if let Some(m) = &self.mpv {
            m.set_flag("mute", self.muted);
        }
    }

    /// Press-and-hold: plays at 2x until `end_boost`, without touching the saved speed.
    pub fn start_boost(&mut self) {
        if self.boost.is_some() || self.video.is_none() {
            return;
        }
        self.boost = Some(self.speed);
        if self.paused {
            self.set_paused(false);
        }
        if let Some(m) = &self.mpv {
            m.set_f64("speed", (self.speed * 2.0).clamp(2.0, 4.0));
        }
    }

    pub fn end_boost(&mut self) {
        if let Some(prev) = self.boost.take() {
            self.speed = prev;
            if let Some(m) = &self.mpv {
                m.set_f64("speed", prev);
            }
        }
    }

    pub fn set_speed(&mut self, s: f64) {
        self.boost = None;
        let s = (s * 100.0).round() / 100.0;
        let s = s.clamp(0.1, 5.0);
        self.speed = s;
        if let Some(m) = &self.mpv {
            m.set_f64("speed", s);
        }
        if store::settings_snapshot().remember_speed_per_channel
            && let Some(c) = &self.channel_id
        {
            store::set_channel_speed(c, s);
        }
    }

    pub fn refresh_note_markers(&mut self) {
        self.note_markers = self
            .video
            .as_ref()
            .map(|v| {
                store::video_notes_for(&v.id)
                    .into_iter()
                    .map(|n| n.timestamp_secs)
                    .collect()
            })
            .unwrap_or_default();
    }

    pub fn set_loop(&mut self, l: bool) {
        self.loop_video = l;
        self.repeat_mode = if l { RepeatMode::One } else { RepeatMode::Off };
    }

    pub fn cycle_repeat_mode(&mut self, cx: &mut Context<Self>) {
        let next = self.repeat_mode.next();
        self.repeat_mode = next;
        self.loop_video = next == RepeatMode::One;
        let icon_name = if next == RepeatMode::One {
            "repeat-1"
        } else {
            "repeat"
        };
        self.show_osd(icon_name, format!("Repeat: {}", next.label()), cx);
        cx.notify();
    }

    pub fn frame_step(&mut self, forward: bool) {
        if let Some(m) = &self.mpv {
            let _ = m.command(&[if forward {
                "frame-step"
            } else {
                "frame-back-step"
            }]);
        }
    }

    pub fn frame_step_osd(&mut self, forward: bool, cx: &mut Context<Self>) {
        if !self.paused {
            self.set_paused(true);
        }
        self.frame_step(forward);
        self.show_osd(
            if forward { "step-forward" } else { "step-back" },
            if forward { "+1 frame" } else { "-1 frame" },
            cx,
        );
    }

    pub fn screenshot(&mut self, cx: &mut Context<Self>) {
        if self.audio_only {
            toast(cx, "Screenshots are disabled in Audio Only mode");
            return;
        }
        if let Some(m) = &self.mpv {
            let dir = dirs::picture_dir()
                .unwrap_or_else(std::env::temp_dir)
                .join("WeTube Stream");
            let _ = std::fs::create_dir_all(&dir);
            let raw_id = self
                .video
                .as_ref()
                .map(|v| v.id.as_str())
                .unwrap_or("frame");
            let safe_id: String = raw_id
                .chars()
                .map(|c| {
                    if c.is_ascii_alphanumeric() || c == '-' || c == '_' {
                        c
                    } else {
                        '_'
                    }
                })
                .collect();
            let millis = std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_millis())
                .unwrap_or(0);
            let name = format!(
                "{}-{}-{millis}.png",
                if safe_id.is_empty() {
                    "frame"
                } else {
                    &safe_id
                },
                self.time as u64
            );
            let path = dir.join(name);
            match m.command(&["screenshot-to-file", &path.to_string_lossy(), "video"]) {
                Ok(_) => toast(cx, format!("Screenshot saved to {}", path.display())),
                Err(e) => toast(cx, format!("Screenshot failed: {e}")),
            }
        }
    }

    pub fn stop(&mut self, cx: &mut Context<Self>) {
        self.save_progress(true);
        if let Some(v) = &self.video
            && !v.id.starts_with("local:")
        {
            crate::api::web::report_stop(&v.id, self.time);
        }
        self.load_serial += 1;
        self.muted_by_sb = false;
        if let Some(m) = &self.mpv {
            m.set_flag("mute", self.muted);
        }
        self.auto_cap = 0;
        self.stall_since = None;
        self.stall_task = None;
        self.end_boost();
        self.controls_locked = false;
        self.resumed_from_secs = None;
        self.ab_loop = None;
        self.video_rotate = 0;
        self.video_zoom = 0.0;
        self.video_pan_x = 0.0;
        self.video_pan_y = 0.0;
        self.video_mirror = false;
        self.prefetched_next_id = None;
        self.audio_delay = 0.0;
        self.sub_delay = 0.0;
        self.secondary_caption = None;
        self.note_markers.clear();
        self.clear_sb_mute();
        self.apply_video_tuning();
        self.apply_sync();
        self.sleep_task = None;
        self.sleep_timer = None;
        if let Some(vol) = self.sleep_restore_vol.take() {
            self.set_volume(vol);
        }
        if let Some(m) = &self.mpv {
            let _ = m.command(&["stop"]);
        }
        self.video = None;
        self.local_file = None;
        self.local_lyrics.clear();
        self.streams = None;
        self.loading = false;
        self.auto_cap = 0;
        self.stall_since = None;
        self.stall_task = None;
        self.queue.clear();
        self.queue_pos = None;
        store::write_obs_now_playing(None, false, 0.0, 0.0);
        crate::os_desktop::set_tray_tooltip("WeTube Stream");
        if let Some(old) = self.frame.take() {
            cx.drop_image(old, None);
        }
        cx.notify();
    }

    /// Jumps to the start of the next (`dir` > 0) or previous chapter, as Ctrl+Right
    /// and Ctrl+Left do on YouTube. False when there is no chapter that way.
    pub fn seek_chapter(&mut self, dir: i32) -> bool {
        let starts: Vec<f64> = self.chapters.iter().map(|c| c.start).collect();
        match chapter_target(&starts, self.time, dir) {
            Some(t) => {
                self.seek_to(t);
                true
            }
            None => false,
        }
    }

    pub fn current_chapter(&self) -> Option<&Chapter> {
        self.chapters
            .iter()
            .rev()
            .find(|c| c.start <= self.time + 0.01)
    }

    pub fn highlight(&self) -> Option<&Segment> {
        self.segments
            .iter()
            .find(|s| s.action == "poi" || s.category == "poi_highlight")
    }
}

fn parse_lrc_tag_secs(tag: &str) -> Option<f64> {
    let (m_str, s_str) = tag.split_once(':')?;
    let mins: f64 = m_str.trim().parse().ok()?;
    let secs: f64 = s_str.trim().replace(':', ".").parse().ok()?;
    if mins.is_finite() && secs.is_finite() && mins >= 0.0 && (0.0..60.0).contains(&secs) {
        Some(mins * 60.0 + secs)
    } else {
        None
    }
}

/// Parses `.lrc` synced lyric timestamps into ascending `(seconds, line)` pairs.
pub fn parse_lrc(text: &str) -> Vec<(f64, String)> {
    let mut out = Vec::new();
    for raw in text.lines() {
        let mut rest = raw.trim();
        let mut stamps = Vec::new();
        while let Some(after_open) = rest.strip_prefix('[') {
            let Some(close_idx) = after_open.find(']') else {
                break;
            };
            let inner = &after_open[..close_idx];
            if let Some(ts) = parse_lrc_tag_secs(inner) {
                stamps.push(ts);
                rest = after_open[close_idx + 1..].trim_start();
            } else {
                rest = "";
                break;
            }
        }
        let lyric = rest.trim();
        if !stamps.is_empty() && !lyric.is_empty() {
            for ts in stamps {
                out.push((ts, lyric.to_string()));
            }
        }
    }
    out.sort_by(|a, b| a.0.total_cmp(&b.0));
    out
}

/// Parses `.vtt` cue timestamps + text into ascending `(seconds, line)` pairs for offline lyrics fallback.
pub fn parse_vtt_lyrics(text: &str) -> Vec<(f64, String)> {
    let mut out = Vec::new();
    let mut cur_start: Option<f64> = None;
    let mut cur_lines: Vec<String> = Vec::new();
    let flush = |start: &mut Option<f64>, buf: &mut Vec<String>, dst: &mut Vec<(f64, String)>| {
        if let Some(t) = start.take() {
            let joined = buf.join(" ").trim().to_string();
            if !joined.is_empty() {
                dst.push((t, joined));
            }
        }
        buf.clear();
    };
    for raw in text.lines() {
        let line = raw.trim().trim_start_matches('\u{feff}');
        if line.is_empty() {
            flush(&mut cur_start, &mut cur_lines, &mut out);
            continue;
        }
        if line.eq_ignore_ascii_case("WEBVTT") || line.starts_with("NOTE") {
            continue;
        }
        if let Some((lhs, _)) = line.split_once("-->") {
            flush(&mut cur_start, &mut cur_lines, &mut out);
            let ts_str = lhs.trim().replace(',', ".");
            cur_start = parse_lrc_tag_secs(&ts_str).or_else(|| {
                let mut parts = ts_str.split(':');
                let (Some(h), Some(m), Some(s)) = (parts.next(), parts.next(), parts.next()) else {
                    return None;
                };
                let (Ok(hh), Ok(mm), Ok(ss)) =
                    (h.parse::<f64>(), m.parse::<f64>(), s.parse::<f64>())
                else {
                    return None;
                };
                Some(hh * 3600.0 + mm * 60.0 + ss)
            });
            continue;
        }
        if cur_start.is_some() {
            cur_lines.push(line.to_string());
        }
    }
    flush(&mut cur_start, &mut cur_lines, &mut out);
    out.sort_by(|a, b| a.0.total_cmp(&b.0));
    out
}

/// Returns the active lyric index for `time_secs`, or `None` before the first cue.
pub fn active_lrc_index(lines: &[(f64, String)], time_secs: f64) -> Option<usize> {
    if lines.is_empty() || !time_secs.is_finite() {
        return None;
    }
    let idx = lines.partition_point(|(t, _)| *t <= time_secs + 0.05);
    idx.checked_sub(1)
}

/// Applies changed settings to the running player.
pub fn apply_settings(cx: &mut App) {
    player(cx).update(cx, |p, cx| p.apply_settings(cx));
}

struct Guard<F: FnMut()>(F);
impl<F: FnMut()> Drop for Guard<F> {
    fn drop(&mut self) {
        (self.0)()
    }
}
fn scopeguard<F: FnMut()>(f: F) -> Guard<F> {
    Guard(f)
}

/// Average colour of a BGRA frame from a sparse sample grid, slightly brightened
/// so dark scenes still give a visible glow.
fn average_color(data: &[u8], w: u32, h: u32) -> Option<Rgba> {
    if w < 4 || h < 4 || data.len() < (w * h * 4) as usize {
        return None;
    }
    let (mut r, mut g, mut b, mut n) = (0u64, 0u64, 0u64, 0u64);
    for gy in 0..12 {
        for gx in 0..16 {
            let x = (w - 1) * gx / 15;
            let y = (h - 1) * gy / 11;
            let i = ((y * w + x) * 4) as usize;
            b += data[i] as u64;
            g += data[i + 1] as u64;
            r += data[i + 2] as u64;
            n += 1;
        }
    }
    let f = |v: u64| ((v as f32 / n as f32) / 255.0 * 1.25).min(1.0);
    Some(Rgba {
        r: f(r),
        g: f(g),
        b: f(b),
        a: 1.0,
    })
}

/// The font for a caption font choice. libass looks fonts up by name, and finds
/// the nearest match when one isn't installed.
pub fn caption_font(key: &str) -> &'static str {
    if cfg!(windows) {
        match key {
            "serif" => "Georgia",
            "mono" => "Consolas",
            "casual" => "Comic Sans MS",
            _ => "Segoe UI",
        }
    } else {
        match key {
            "serif" => "DejaVu Serif",
            "mono" => "DejaVu Sans Mono",
            "casual" => "Comic Neue",
            _ => "DejaVu Sans",
        }
    }
}

/// 0xRRGGBB plus an opacity in percent, as mpv's "#AARRGGBB".
pub fn mpv_color(rgb: u32, opacity: u32) -> String {
    let a = (opacity.min(100) * 255 + 50) / 100;
    format!("#{a:02X}{:06X}", rgb & 0xFFFFFF)
}

fn mpv_media_title_option(title: &str) -> String {
    // mpv's %length% quoting takes a byte count and keeps punctuation literal.
    format!("force-media-title=%{}%{title}", title.len())
}

#[cfg(test)]
mod media_title_tests {
    #[::core::prelude::v1::test]
    fn quotes_title_using_utf8_byte_length() {
        assert_eq!(
            super::mpv_media_title_option("[É], 日本語"),
            "force-media-title=%15%[É], 日本語"
        );
    }
}

#[cfg(test)]
mod caption_tests {
    #[::core::prelude::v1::test]
    fn colors() {
        assert_eq!(super::mpv_color(0xFFFF00, 100), "#FFFFFF00");
        assert_eq!(super::mpv_color(0x000000, 75), "#BF000000");
        assert_eq!(super::mpv_color(0x123456, 0), "#00123456");
    }
}

/// Where a chapter jump from `now` lands: the next chapter's start (`dir` > 0), or
/// the previous chapter's start (in the first chapter, its own start).
fn chapter_target(starts: &[f64], now: f64, dir: i32) -> Option<f64> {
    let now = now + 0.01;
    if dir > 0 {
        return starts.iter().copied().find(|&s| s > now);
    }
    let cur = starts.iter().rposition(|&s| s <= now)?;
    Some(starts[cur.saturating_sub(1)])
}

#[cfg(test)]
mod chapter_tests {
    use super::chapter_target;

    #[::core::prelude::v1::test]
    fn jumps() {
        let c = [0.0, 60.0, 120.0];
        assert_eq!(chapter_target(&c, 30.0, 1), Some(60.0));
        assert_eq!(chapter_target(&c, 60.0, 1), Some(120.0));
        assert_eq!(chapter_target(&c, 130.0, 1), None);
        assert_eq!(chapter_target(&c, 90.0, -1), Some(0.0));
        assert_eq!(chapter_target(&c, 60.0, -1), Some(0.0));
        assert_eq!(chapter_target(&c, 10.0, -1), Some(0.0));
        assert_eq!(chapter_target(&[], 10.0, 1), None);
    }
}

#[cfg(test)]
mod studio_tests {
    use super::{
        AbLoop, CustomEqConfig, VideoItem, ab_loop_next, ab_loop_wrap_target, build_audio_filter,
        format_sleep_remaining, karaoke_filter, queue_dedup_vec, queue_insert_next, queue_move,
        queue_remove, queue_reverse_vec,
    };

    #[test]
    fn karaoke_filters_use_length_quoting_and_skip_off() {
        assert!(karaoke_filter("off").is_none());
        assert!(karaoke_filter("bogus").is_none());
        for mode in wetube_core::store::KARAOKE_MODES
            .iter()
            .filter(|m| **m != "off")
        {
            let f = karaoke_filter(mode).expect(mode);
            let rest = f.strip_prefix("lavfi=graph=%").expect("prefix");
            let (len, rest) = rest.split_once('%').expect("len");
            let n = len.parse::<usize>().unwrap();
            let (graph, opts) = rest.split_at(n);
            if *mode == "classic" {
                assert_eq!(opts, "", "{mode}");
                assert!(graph.contains("amix"), "{mode}");
            } else {
                // Spectral modes read neighbouring channels' bins: they need the single-threaded graph.
                assert_eq!(opts, ":o=[threads=1]", "{mode}");
                assert!(
                    graph.contains("afftfilt") && graph.contains("pan=3.0"),
                    "{mode}"
                );
                assert!(
                    !graph.contains("stereotools") && !graph.contains("amix"),
                    "{mode}"
                );
            }
        }
        // Soft/remove only gain the mid channel (ch0) and cap the depth for mono-ish sources.
        let soft = karaoke_filter("soft").unwrap();
        assert!(soft.contains("min(0.65,0.75+0.25*") && soft.contains("eq(ch,0)"));
        assert!(
            karaoke_filter("remove")
                .unwrap()
                .contains("min(1,0.75+0.25*")
        );
        // Vocals isolates: the side channel is dropped as well.
        assert!(karaoke_filter("vocals").unwrap().contains("eq(ch,1),"));
        // Karaoke is skipped for mono output.
        let mono =
            super::build_audio_filter(false, "flat", 0, true, 0.0, false, false, "remove", None);
        assert!(!mono.contains("afftfilt"));
    }

    #[test]
    fn audio_filter_builds_expected_lavfi_chains() {
        assert_eq!(
            build_audio_filter(false, "flat", 0, false, 0.0, false, false, "off", None),
            ""
        );
        assert_eq!(
            build_audio_filter(true, "flat", 0, false, 0.0, false, false, "off", None),
            "lavfi=[dynaudnorm=f=200:g=15:p=0.92:m=6]"
        );
        let cinema = build_audio_filter(true, "cinema", 0, false, 0.0, false, false, "off", None);
        assert!(cinema.contains("dynaudnorm="));
        assert!(cinema.contains("equalizer=f=60"));
        let night = build_audio_filter(false, "night", 0, false, 0.0, false, false, "off", None);
        assert!(night.contains("dynaudnorm="));
        assert!(night.contains("equalizer=f=3200"));
        let boosted = build_audio_filter(false, "flat", 600, false, 0.0, false, false, "off", None);
        assert!(boosted.contains("volume=6.0dB"));
        assert!(
            build_audio_filter(false, "flat", 0, true, 0.5, false, false, "off", None)
                .contains("pan=mono")
        );
        assert!(
            build_audio_filter(false, "flat", 0, false, -0.5, false, false, "off", None)
                .contains("stereotools=balance_out=-0.50")
        );
        let pod = build_audio_filter(false, "flat", 0, false, 0.0, true, true, "off", None);
        assert!(pod.contains("acompressor="));
        assert!(pod.contains("silenceremove="));
        let k_soft = build_audio_filter(false, "flat", 0, false, 0.0, false, false, "soft", None);
        assert!(k_soft.contains("afftfilt") && k_soft.contains("min(0.65,"));
        let k_rem = build_audio_filter(false, "flat", 0, false, 0.0, false, false, "remove", None);
        assert!(k_rem.contains("afftfilt") && !k_rem.contains("stereotools"));
        let k_mono = build_audio_filter(false, "flat", 0, true, 0.0, false, false, "remove", None);
        assert!(!k_mono.contains("afftfilt"));
    }

    #[test]
    fn custom_mixer_builds_full_lavfi_chain() {
        let bands = [6.0, 0.0, -3.5, 0.0, 2.0, 0.0, 0.0, 4.5, 0.0, -2.0];
        let cfg = CustomEqConfig {
            bands: &bands,
            preamp_db: 3.5,
            bass_db: 5.0,
            treble_db: 4.0,
            pitch_semitones: 4.0,
            surround: 80,
            reverb: "hall",
        };
        let chain = build_audio_filter(
            false,
            "custom",
            0,
            false,
            0.0,
            false,
            false,
            "off",
            Some(&cfg),
        );
        assert!(chain.contains("aresample=48000,equalizer=f=31:t=q:w=1.41:g=6.0"));
        assert!(chain.contains("equalizer=f=125:t=q:w=1.41:g=-3.5"));
        assert!(chain.contains("equalizer=f=16000:t=q:w=1.41:g=-2.0"));
        assert!(!chain.contains("equalizer=f=62:"));
        assert!(chain.contains("bass=g=5.0:f=100:w=0.6"));
        assert!(chain.contains("treble=g=4.0:f=6000:w=0.6"));
        assert!(chain.contains("volume=3.5dB"));
        assert!(chain.contains("asetrate=60476,aresample=48000,atempo=0.79370"));
        assert!(chain.contains("aformat=channel_layouts=stereo,extrastereo=m=2.20"));
        assert!(chain.contains("aecho=0.8:0.88:60|95:0.35|0.25"));

        let up_octave = CustomEqConfig {
            bands: &[0.0; 10],
            preamp_db: 0.0,
            bass_db: 0.0,
            treble_db: 0.0,
            pitch_semitones: 12.0,
            surround: 50,
            reverb: "none",
        };
        let up = build_audio_filter(
            false,
            "custom",
            0,
            true,
            0.0,
            false,
            false,
            "off",
            Some(&up_octave),
        );
        assert!(up.contains("asetrate=96000,aresample=48000,atempo=0.50000"));
        assert!(!up.contains("extrastereo"));
        assert!(up.contains("pan=mono"));

        let down_octave = CustomEqConfig {
            bands: &[0.0; 10],
            preamp_db: 0.0,
            bass_db: 0.0,
            treble_db: 0.0,
            pitch_semitones: -12.0,
            surround: 0,
            reverb: "none",
        };
        let down = build_audio_filter(
            false,
            "custom",
            0,
            false,
            0.0,
            false,
            false,
            "off",
            Some(&down_octave),
        );
        assert!(down.contains("asetrate=24000,aresample=48000,atempo=2.00000"));
    }

    #[test]
    fn parse_audio_device_list_extracts_entries() {
        let sample = r#"[{"name":"auto","description":"Autoselect device"},{"name":"wasapi/spk","description":"Speakers"}]"#;
        let devs = super::parse_audio_device_list(sample);
        assert_eq!(devs.len(), 2);
        assert_eq!(devs[1], ("wasapi/spk".into(), "Speakers".into()));
        assert!(super::parse_audio_device_list("not json").is_empty());
    }

    #[test]
    fn ab_loop_cycles_orders_and_wraps() {
        let a = ab_loop_next(None, 12.0, 120.0);
        assert_eq!(a, Some(AbLoop { a: 12.0, b: None }));
        let ab = ab_loop_next(a, 30.0, 120.0);
        assert_eq!(
            ab,
            Some(AbLoop {
                a: 12.0,
                b: Some(30.0)
            })
        );
        assert_eq!(ab_loop_wrap_target(ab, 29.5), None);
        assert_eq!(ab_loop_wrap_target(ab, 30.0), Some(12.0));
        // If B is marked before A, endpoints swap cleanly.
        let swapped = ab_loop_next(Some(AbLoop { a: 40.0, b: None }), 15.0, 120.0);
        assert_eq!(
            swapped,
            Some(AbLoop {
                a: 15.0,
                b: Some(40.0)
            })
        );
        assert_eq!(ab_loop_next(swapped, 20.0, 120.0), None);
        // Very short range cancels instead of creating a degenerate loop.
        assert_eq!(
            ab_loop_next(Some(AbLoop { a: 10.0, b: None }), 10.1, 120.0),
            None
        );
    }

    #[test]
    fn sleep_timer_formats_minutes_and_hours() {
        assert_eq!(format_sleep_remaining(65), "1:05");
        assert_eq!(format_sleep_remaining(3665), "1h 01m");
    }

    #[test]
    fn queue_helpers_keep_active_index_consistent() {
        let mut q = vec!["a", "b", "c"];
        let mut pos = Some(1);
        queue_insert_next(&mut q, &mut pos, "x");
        assert_eq!(q, vec!["a", "b", "x", "c"]);
        assert_eq!(pos, Some(1));

        assert!(queue_move(&mut q, &mut pos, 1, 1));
        assert_eq!(q, vec!["a", "x", "b", "c"]);
        assert_eq!(pos, Some(2));

        assert!(queue_remove(&mut q, &mut pos, 0));
        assert_eq!(q, vec!["x", "b", "c"]);
        assert_eq!(pos, Some(1));
    }

    #[test]
    fn queue_reverse_and_dedup_keep_active_index() {
        let make = |id: &str| VideoItem {
            id: id.into(),
            title: id.into(),
            ..Default::default()
        };
        let mut q = vec![make("a"), make("b"), make("a"), make("c"), make("b")];
        let mut pos = Some(3);
        let removed = queue_dedup_vec(&mut q, &mut pos);
        assert_eq!(removed, 2);
        let ids: Vec<&str> = q.iter().map(|v| v.id.as_str()).collect();
        assert_eq!(ids, vec!["a", "b", "c"]);
        assert_eq!(pos, Some(2));
        assert!(queue_reverse_vec(&mut q, &mut pos));
        let ids_rev: Vec<&str> = q.iter().map(|v| v.id.as_str()).collect();
        assert_eq!(ids_rev, vec!["c", "b", "a"]);
        assert_eq!(pos, Some(0));
    }

    #[test]
    fn studio_geometry_and_sync_helpers_wrap_and_clamp() {
        assert_eq!(super::next_rotation(0), 90);
        assert_eq!(super::next_rotation(270), 0);
        assert_eq!(super::clamp_zoom(0.254), 0.25);
        assert_eq!(super::clamp_zoom(-2.0), -0.5);
        assert_eq!(super::clamp_zoom(3.0), 1.5);
        assert_eq!(super::clamp_pan(0.123), 0.12);
        assert_eq!(super::clamp_pan(-1.0), -0.5);
        assert_eq!(super::clamp_pan(1.0), 0.5);
        assert_eq!(super::clamp_audio_delay(0.05), 0.05);
        assert_eq!(super::clamp_audio_delay(5.0), 2.0);
        assert_eq!(super::clamp_sub_delay(-12.0), -10.0);
    }

    #[test]
    fn video_filter_combines_mirror_and_sharpen() {
        assert_eq!(super::build_video_filter(false, "off"), "");
        assert_eq!(super::build_video_filter(true, "off"), "hflip");
        assert_eq!(
            super::build_video_filter(false, "subtle"),
            "lavfi=[unsharp=5:5:0.5:5:5:0.0]"
        );
        assert_eq!(
            super::build_video_filter(true, "crisp"),
            "hflip,lavfi=[unsharp=5:5:0.9:5:5:0.0]"
        );
    }

    #[test]
    fn parse_lrc_and_active_index_handle_multi_tags_and_metadata() {
        let raw =
            "[ar:Artist]\n[00:12.50][01:05.00]Chorus line\n[00:05]First line\n[00:20:25]Final line";
        let parsed = super::parse_lrc(raw);
        assert_eq!(parsed.len(), 4);
        assert_eq!(parsed[0], (5.0, "First line".to_string()));
        assert_eq!(parsed[1], (12.5, "Chorus line".to_string()));
        assert!((parsed[2].0 - 20.25).abs() < 1e-6);
        assert_eq!(parsed[3], (65.0, "Chorus line".to_string()));
        assert_eq!(super::active_lrc_index(&parsed, 1.0), None);
        assert_eq!(super::active_lrc_index(&parsed, 5.0), Some(0));
        assert_eq!(super::active_lrc_index(&parsed, 15.0), Some(1));
        assert_eq!(super::active_lrc_index(&parsed, 70.0), Some(3));
    }

    #[test]
    fn parse_vtt_lyrics_extracts_cues() {
        let raw = "WEBVTT\n\n00:05.500 --> 00:08.000\nFirst VTT line\n\n01:02:03.250 --> 01:02:06.000\nHour line\nstill second line\n";
        let cues = super::parse_vtt_lyrics(raw);
        assert_eq!(cues.len(), 2);
        assert!((cues[0].0 - 5.5).abs() < 1e-6);
        assert_eq!(cues[0].1, "First VTT line");
        assert!((cues[1].0 - 3723.25).abs() < 1e-6);
        assert_eq!(cues[1].1, "Hour line still second line");
    }
}
