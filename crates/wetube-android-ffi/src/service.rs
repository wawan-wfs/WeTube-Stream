//! Pure-Rust JSON service layer for WeTube Stream Android (unit-testable on host).
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use std::collections::BTreeMap;
use std::path::PathBuf;
use wetube_core::api::{
    account_sync, auth, innertube, services, streams, transcript, types::*, web,
};
use wetube_core::{feed, i18n, import, locale, proxy, recommend, store};

pub fn ok_json<T: Serialize>(data: T) -> String {
    json!({ "ok": true, "data": data }).to_string()
}

pub fn err_json(msg: impl Into<String>) -> String {
    json!({ "ok": false, "error": msg.into() }).to_string()
}

pub const MOBILE_I18N_KEYS: &[&str] = &[
    "nav.home",
    "nav.shorts",
    "nav.subscriptions",
    "nav.downloads",
    "nav.you",
    "nav.history",
    "nav.playlists",
    "nav.watch_later",
    "nav.favorites",
    "nav.settings",
    "nav.watch",
    "nav.channel",
    "topbar.search_placeholder",
    "topbar.incognito",
    "topbar.incognito_on",
    "topbar.incognito_off",
    "set.ui_lang",
    "set.ui_lang_desc",
    "set.theme",
    "set.accent",
    "set.region",
    "set.content_lang",
    "theme.dark",
    "theme.light",
    "theme.system",
    "theme.oled",
    "theme.high_contrast",
    "home.all",
    "home.for_you",
    "home.popular",
    "home.continue_watching",
    "watch.like",
    "watch.dislike",
    "watch.share",
    "watch.save",
    "watch.chapters",
    "watch.notes",
    "watch.add",
    "cards.download",
    "shorts.comments",
    "shorts.share",
    "shorts.full_watch",
    "subs.refresh",
    "subs.all",
    "chan.subscribe",
    "chan.subscribed",
    "hist.insights",
    "hist.videos",
    "hist.watch_time",
    "hist.completed",
    "hist.streak",
    "lib.new_playlist",
    "lib.notes_section",
    "player.quality",
    "player.quality_auto",
    "player.quality_auto_desc",
    "player.speed",
    "player.captions",
    "player.audio_only",
    "player.ambient",
    "player.ab_loop",
    "player.stats",
    "privacy.incognito",
    "sec.general",
    "sec.player",
    "sec.downloads",
    "sec.sponsorblock",
    "sec.privacy",
    "sec.about",
    "common.cancel",
    "common.retry",
    "common.load_more",
    "common.error_title",
    "common.nothing_here",
    "mobile.skipped_segment",
    "mobile.no_comments",
    "mobile.install",
    "mobile.skip_version",
    "mobile.releases_page",
    "mobile.downloading_apk",
    "mobile.queued_status",
    "mobile.rescanned_media",
    "mobile.media_access_partial",
    "mobile.media_access_needed",
    "common.view_all",
    "common.clear",
    "common.copy",
    "common.delete",
    "common.ok",
    "common.off",
    "common.more",
    "mobile.videos",
    "mobile.live",
    "mobile.tap_to_view",
    "mobile.autoplay_next",
    "mobile.downloaded",
    "mobile.downloading",
    "mobile.offline_ready",
    "mobile.no_downloads",
    "mobile.no_downloads_hint",
    "mobile.go_to_channel",
    "mobile.delete_download_confirm",
    "mobile.local_profile",
    "mobile.no_history",
    "mobile.no_subs_hint",
    "mobile.no_uploads_hint",
    "mobile.bg_play",
    "mobile.ipv4_only",
    "mobile.sb_autoskip",
    "mobile.dearrow_titles",
    "mobile.ryd_toggle",
    "mobile.save_history",
    "mobile.queue",
    "mobile.play_next",
    "mobile.add_to_queue",
    "mobile.queue_empty",
    "mobile.clear_queue",
    "mobile.sleep_timer",
    "mobile.sleep_end_of_video",
    "mobile.sleep_minutes",
    "mobile.lock_screen",
    "mobile.tap_to_unlock",
    "mobile.screen_locked",
    "mobile.audio_fx",
    "mobile.stable_volume",
    "mobile.audio_boost",
    "mobile.eq_preset",
    "mobile.ambient_mode",
    "mobile.jump_ahead",
    "mobile.stats_for_nerds",
    "mobile.transcript",
    "mobile.search_transcript",
    "mobile.no_transcript",
    "mobile.live_chat",
    "mobile.jump_to_live",
    "mobile.replies",
    "mobile.sort_top",
    "mobile.sort_newest",
    "mobile.search_filters",
    "mobile.voice_search",
    "mobile.filter_all",
    "mobile.filter_today",
    "mobile.filter_week",
    "mobile.filter_month",
    "mobile.filter_short",
    "mobile.filter_medium",
    "mobile.filter_long",
    "mobile.sort_relevance",
    "mobile.sort_date",
    "mobile.sort_views",
    "mobile.play_all",
    "mobile.shuffle",
    "mobile.download_all",
    "mobile.save_playlist",
    "mobile.saved_playlists",
    "mobile.rename_playlist",
    "mobile.delete_playlist",
    "mobile.search_channel",
    "mobile.unwatched",
    "mobile.channel_groups",
    "mobile.block_channel",
    "mobile.blocked_channels",
    "mobile.blocked_keywords",
    "mobile.hide_shorts",
    "mobile.content_filters",
    "mobile.wifi_only_downloads",
    "mobile.smart_downloads",
    "mobile.smart_downloads_limit",
    "mobile.run_smart_downloads",
    "mobile.backup_restore",
    "mobile.export_backup",
    "mobile.import_backup",
    "mobile.trim_history_30d",
    "mobile.optimize_db",
    "mobile.db_size",
    "mobile.zoom_fill",
    "mobile.zoom_fit",
    "mobile.brightness",
    "mobile.volume",
    "mobile.music_gallery",
    "mobile.music_gallery_desc",
    "mobile.grid_view",
    "mobile.list_view",
    "mobile.songs",
    "mobile.albums",
    "mobile.artists",
    "mobile.folders",
    "mobile.grant_audio_permission",
    "mobile.no_music_found",
    "mobile.cast_remote",
    "mobile.cast_connect",
    "mobile.cast_connected",
    "mobile.cast_scanning",
    "mobile.cast_manual_ip",
    "mobile.cast_pin",
    "mobile.cast_play_on_desktop",
    "mobile.cast_queue_on_desktop",
    "mobile.cast_disconnect",
    "mobile.desktop_search",
    "mobile.resume_playback",
    "mobile.check_updates",
    "mobile.auto_check_updates",
    "mobile.up_to_date",
    "mobile.outdated",
    "mobile.update_now",
    "mobile.sort_by",
    "mobile.sort_rating",
    "mobile.upload_date",
    "mobile.filter_hour",
    "mobile.filter_year",
    "mobile.duration",
    "mobile.type",
    "mobile.stable_volume_desc",
    "mobile.no_results",
    "mobile.clear_history_confirm",
    "mobile.queued_downloads",
    "mobile.added_to_queue",
    "mobile.playing_next",
    "mobile.saved_to_playlist",
    "mobile.channel_blocked",
    "mobile.minimize",
    "mobile.previous",
    "mobile.next",
    "mobile.play_pause",
    "mobile.eq_flat",
    "mobile.eq_bass",
    "mobile.eq_voice",
    "mobile.eq_cinema",
    "mobile.eq_night",
    "mobile.pause",
    "mobile.resume",
    "mobile.paused",
    "mobile.edit_group",
    "mobile.top_channels",
    "mobile.caption_styling",
    "mobile.caption_size",
    "mobile.caption_bg_opacity",
    "mobile.default_speed",
    "mobile.seek_step",
    "mobile.remember_channel_speed",
    "mobile.distraction_free",
    "mobile.hide_live",
    "mobile.hide_related",
    "mobile.hide_comments",
    "mobile.hide_view_counts",
    "mobile.hide_description",
    "mobile.hide_chapters",
    "mobile.hide_watched_feed",
    "mobile.dearrow_thumbnails",
    "mobile.pinned",
    "mobile.hearted",
    "mobile.qr_pair",
    "mobile.auto_advance",
    "mobile.hd",
    "mobile.four_k",
    "mobile.subtitles_filter",
    "mobile.creative_commons",
    "mobile.show_storyboard",
    "mobile.heatmap",
    "live.badge",
    "mobile.scan_qr",
    "mobile.scan_qr_hint",
    "mobile.qr_from_gallery",
    "mobile.lyrics",
    "mobile.no_lyrics",
    "mobile.tabletop_mode",
    "home.recent",
    "topbar.sign_in",
    "mobile.account",
    "mobile.sign_out",
    "mobile.sync_now",
    "mobile.account_desc",
    "mobile.web_history",
    "mobile.web_history_desc",
    "mobile.connect",
    "mobile.disconnect",
    "mobile.connected_as",
    "mobile.enter_code_at",
    "mobile.open_browser",
    "mobile.import_cookies",
    "mobile.account_playlists",
    "mobile.resumed_at",
    "mobile.start_over",
    "mobile.send_chat_placeholder",
    "mobile.export_notes",
    "set.search_placeholder",
    "set.continue_watching",
    "set.continue_watching_desc",
    "set.clear_feed_cache",
    "set.clear_stream_cache",
    "mobile.top_chat",
    "mobile.live_chat_all",
    "mobile.jump_to_latest",
    "mobile.verify_connect",
    "mobile.about_channel",
    "mobile.play_all_offline",
    "mobile.session_expired",
    "mobile.original_title",
    "mobile.sort",
    "mobile.shuffle_queue",
    "mobile.reverse_queue",
    "mobile.dedup_queue",
    "mobile.save_queue_playlist",
    "mobile.timed_comments",
    "mobile.dynamic_color",
    "mobile.diagnostic_report",
    "mobile.sb_stats",
    "mobile.vote_helpful",
    "mobile.vote_wrong",
    "mobile.back",
    "mobile.fullscreen",
    "mobile.pip",
    "mobile.unskip",
    "mobile.sort_oldest",
    "mobile.tablet_mode",
    "mobile.tablet_layout_mode",
    "mobile.tablet_layout_auto",
    "mobile.tablet_layout_force_tablet",
    "mobile.tablet_layout_force_phone",
    "mobile.tablet_nav_style",
    "mobile.tablet_nav_auto",
    "mobile.tablet_nav_bottom",
    "mobile.tablet_nav_rail",
    "mobile.tablet_grid_columns",
    "mobile.tablet_watch_layout",
    "mobile.tablet_watch_two_pane",
    "mobile.tablet_watch_single",
    "mobile.tablet_pip_size",
    "mobile.tablet_top_search",
    "mobile.delete_local_file",
    "mobile.saved_to_device",
    "mobile.converting_mp3",
    "mobile.muxing_mp4",
    "common.allow",
    "mobile.exit_fullscreen_at_end",
    "mobile.original_audio",
    "mobile.controls_hide_delay",
    "mobile.sb_notify",
    "mobile.sb_min_duration",
    "mobile.hide_upcoming",
    "mobile.save_search_history",
    "mobile.eq_custom",
    "mobile.eq_mixer_title",
    "mobile.eq_preamp",
    "mobile.eq_bass_knob",
    "mobile.eq_treble_knob",
    "mobile.eq_pitch",
    "mobile.eq_surround",
    "mobile.eq_reverb",
    "mobile.eq_reverb_none",
    "mobile.eq_reverb_studio",
    "mobile.eq_reverb_room",
    "mobile.eq_reverb_hall",
    "mobile.eq_reverb_stadium",
    "mobile.karaoke_mode",
    "mobile.karaoke_off",
    "mobile.karaoke_soft",
    "mobile.karaoke_remove",
    "mobile.karaoke_classic",
    "mobile.karaoke_vocals",
    "mobile.comment_add",
    "mobile.comment_post",
    "mobile.comment_reply",
    "mobile.comment_posted",
    "mobile.comment_failed",
    "mobile.comment_sign_in",
    "mobile.comment_needs_browser",
    "mobile.comment_too_long",
    "mobile.sync_failed",
    "mobile.sync_local_only",
    "mobile.karaoke_desc",
    "mobile.auto_download_updates",
    "mobile.auto_download_updates_desc",
    "mobile.update_mode_manual",
    "mobile.update_mode_auto",
    "mobile.eq_curves",
    "mobile.eq_curve_pop",
    "mobile.eq_curve_rock",
    "mobile.eq_curve_jazz",
    "mobile.eq_curve_edm",
    "mobile.eq_curve_acoustic",
    "mobile.eq_curve_vocal",
    "mobile.eq_curve_deep_bass",
    "mobile.eq_curve_bright",
    "mobile.eq_curve_treble",
    "mobile.eq_curve_classical",
    "mobile.eq_curve_hiphop",
    "mobile.eq_curve_dance",
    "mobile.eq_curve_podcast",
    "mobile.eq_curve_loudness",
    "mobile.karaoke_strength",
    "mobile.eq_reset",
    "mobile.eq_bands_hint",
];

#[derive(Serialize)]
pub struct LanguageOption {
    pub code: String,
    pub name: String,
}

#[derive(Serialize)]
pub struct CategoryDto {
    pub index: i32,
    pub title: String,
}

#[derive(Serialize)]
pub struct TranslationsPayload {
    pub lang: String,
    pub strings: BTreeMap<String, String>,
    pub languages: Vec<LanguageOption>,
}

#[derive(Serialize)]
pub struct BlockedChannelDto {
    pub id: String,
    pub name: String,
}

#[derive(Serialize)]
pub struct SettingsDto {
    pub ui_language: String,
    pub theme: String,
    pub accent: u32,
    pub oled_black: bool,
    pub high_contrast: bool,
    pub default_quality: u32,
    pub sponsorblock: bool,
    pub dearrow_titles: bool,
    pub ryd: bool,
    pub background_play: bool,
    pub ipv4_only: bool,
    pub incognito: bool,
    pub history_enabled: bool,
    pub region: String,
    pub content_language: String,
    pub hide_shorts: bool,
    pub blocked_keywords: Vec<String>,
    pub blocked_channels: Vec<BlockedChannelDto>,
    pub ambient_mode: bool,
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
    pub jump_ahead: bool,
    pub resume_playback: bool,
    pub check_updates: bool,
    pub version: String,
    pub dearrow_thumbnails: bool,
    pub hide_live: bool,
    pub hide_related: bool,
    pub hide_view_counts: bool,
    pub hide_comments: bool,
    pub hide_description: bool,
    pub hide_chapters: bool,
    pub hide_watched_in_feed: bool,
    pub default_speed: f64,
    pub remember_speed_per_channel: bool,
    pub seek_step: f64,
    pub captions_enabled: bool,
    pub captions_lang: String,
    pub caption_size: u32,
    pub caption_font: String,
    pub caption_color: u32,
    pub caption_bg_opacity: u32,
    pub caption_edge: String,
    pub show_storyboard: bool,
    pub show_heatmap: bool,
    pub shorts_autoadvance: bool,
    pub show_continue_watching: bool,
    pub sb_actions: std::collections::HashMap<String, String>,
    pub autoplay_next: bool,
    pub hide_upcoming: bool,
    pub search_history_enabled: bool,
    pub sb_min_duration: f64,
    pub sb_notify: bool,
    pub controls_hide_ms: u64,
    pub exit_fullscreen_at_end: bool,
    pub original_audio: bool,
}

fn current_settings_dto() -> SettingsDto {
    let s = store::settings_snapshot();
    SettingsDto {
        ui_language: s.ui_language.clone(),
        theme: s.theme.clone(),
        accent: s.accent,
        oled_black: s.oled_black,
        high_contrast: s.high_contrast,
        default_quality: s.default_quality,
        sponsorblock: s.sponsorblock,
        dearrow_titles: s.dearrow_titles,
        ryd: s.ryd,
        background_play: s.background_play,
        ipv4_only: s.ipv4_only,
        incognito: store::incognito(),
        history_enabled: s.history_enabled,
        region: s.region.clone(),
        content_language: s.language.clone(),
        hide_shorts: s.hide_shorts,
        blocked_keywords: s.blocked_keywords.clone(),
        blocked_channels: s
            .blocked_channels
            .iter()
            .map(|(id, name)| BlockedChannelDto {
                id: id.clone(),
                name: name.clone(),
            })
            .collect(),
        ambient_mode: s.ambient_mode,
        stable_volume: s.stable_volume,
        audio_preset: s.audio_preset.clone(),
        audio_boost_mb: s.audio_boost_mb,
        eq_custom_bands: s.eq_custom_bands.clone(),
        eq_preamp_db: s.eq_preamp_db,
        eq_bass_db: s.eq_bass_db,
        eq_treble_db: s.eq_treble_db,
        eq_pitch_semitones: s.eq_pitch_semitones,
        eq_surround: s.eq_surround,
        eq_reverb: s.eq_reverb.clone(),
        karaoke_mode: s.karaoke_mode.clone(),
        jump_ahead: s.jump_ahead,
        resume_playback: s.resume_playback,
        check_updates: s.check_updates,
        version: env!("CARGO_PKG_VERSION").to_string(),
        dearrow_thumbnails: s.dearrow_thumbnails,
        hide_live: s.hide_live,
        hide_related: s.hide_related,
        hide_view_counts: s.hide_view_counts,
        hide_comments: s.hide_comments,
        hide_description: s.hide_description,
        hide_chapters: s.hide_chapters,
        hide_watched_in_feed: s.hide_watched_in_feed,
        default_speed: s.default_speed,
        remember_speed_per_channel: s.remember_speed_per_channel,
        seek_step: s.seek_step,
        captions_enabled: s.captions_enabled,
        captions_lang: s.captions_lang.clone(),
        caption_size: core_pts_to_android_pct(s.caption_size),
        caption_font: s.caption_font.clone(),
        caption_color: s.caption_color,
        caption_bg_opacity: s.caption_bg_opacity,
        caption_edge: s.caption_edge.clone(),
        show_storyboard: s.show_storyboard,
        show_heatmap: s.show_heatmap,
        shorts_autoadvance: s.shorts_autoadvance,
        show_continue_watching: s.show_continue_watching,
        sb_actions: s.sb_actions.clone(),
        autoplay_next: s.autoplay_next,
        hide_upcoming: s.hide_upcoming,
        search_history_enabled: s.search_history_enabled,
        sb_min_duration: s.sb_min_duration,
        sb_notify: s.sb_notify,
        controls_hide_ms: s.controls_hide_ms,
        exit_fullscreen_at_end: s.exit_fullscreen_at_end,
        original_audio: s.original_audio,
    }
}

pub fn translations_payload(lang: &str) -> TranslationsPayload {
    let resolved = if i18n::is_supported(lang) { lang } else { "en" };
    let mut strings = BTreeMap::new();
    for &key in MOBILE_I18N_KEYS {
        strings.insert(key.to_string(), i18n::t_for(resolved, key).to_string());
    }
    let languages = i18n::UI_LANGUAGES
        .iter()
        .map(|(code, name)| LanguageOption {
            code: (*code).to_string(),
            name: (*name).to_string(),
        })
        .collect();
    TranslationsPayload {
        lang: resolved.to_string(),
        strings,
        languages,
    }
}

pub fn home_categories_for(lang: &str) -> Vec<CategoryDto> {
    [
        CategoryDto {
            index: 0,
            title: i18n::t_for(lang, "home.all").to_string(),
        },
        CategoryDto {
            index: -1,
            title: i18n::t_for(lang, "home.recent").to_string(),
        },
    ]
    .into_iter()
    .chain(
        innertube::active_explore_chips()
            .into_iter()
            .enumerate()
            .map(|(i, chip)| CategoryDto {
                index: (i + 1) as i32,
                title: chip.title,
            }),
    )
    .collect()
}

pub fn get_home_categories() -> String {
    let s = store::settings_snapshot();
    ok_json(home_categories_for(&s.ui_language))
}

pub fn init_core(data_dir: &str) -> String {
    if !data_dir.trim().is_empty() {
        store::set_data_dir(PathBuf::from(data_dir.trim()));
    }
    store::init();
    let settings = current_settings_dto();
    let i18n_bundle = translations_payload(&settings.ui_language);
    let categories = home_categories_for(&settings.ui_language);
    ok_json(json!({
        "settings": settings,
        "i18n": i18n_bundle,
        "categories": categories,
    }))
}

#[derive(Serialize)]
struct FeedPayload {
    videos: Vec<VideoItem>,
    channels: Vec<ChannelItem>,
    playlists: Vec<PlaylistItem>,
    continuation: Option<String>,
}

fn core_pts_to_android_pct(pts: u32) -> u32 {
    (((pts.clamp(20, 120) as f32) / 40.0) * 100.0).round() as u32
}

fn android_pct_to_core_pts(pct: u32) -> u32 {
    (((pct.clamp(50, 300) as f32) / 100.0) * 40.0).round() as u32
}

fn is_watched_completed(
    v: &VideoItem,
    watched: &std::collections::HashMap<String, (f64, f64)>,
) -> bool {
    watched
        .get(&v.id)
        .is_some_and(|&(prog, dur)| dur > 0.0 && (prog / dur) >= 0.90)
}

fn filter_feed_videos(videos: Vec<VideoItem>, s: &store::Settings) -> Vec<VideoItem> {
    if !s.hide_watched_in_feed {
        return videos;
    }
    let watched = store::progress_map();
    videos
        .into_iter()
        .filter(|v| !is_watched_completed(v, &watched))
        .collect()
}

fn split_items(
    items: Vec<Item>,
    s: &store::Settings,
) -> (Vec<VideoItem>, Vec<ChannelItem>, Vec<PlaylistItem>) {
    split_items_opts(items, s, true)
}

fn split_items_opts(
    items: Vec<Item>,
    s: &store::Settings,
    hide_watched: bool,
) -> (Vec<VideoItem>, Vec<ChannelItem>, Vec<PlaylistItem>) {
    let watched = if hide_watched && s.hide_watched_in_feed {
        Some(store::progress_map())
    } else {
        None
    };
    let mut videos = Vec::new();
    let mut channels = Vec::new();
    let mut playlists = Vec::new();
    for item in items {
        match item {
            Item::Video(v) => {
                let watched_hide = watched
                    .as_ref()
                    .is_some_and(|m| is_watched_completed(&v, m));
                if !watched_hide && !store::is_filtered(&v, s) {
                    videos.push(v);
                }
            }
            Item::Channel(c) => channels.push(c),
            Item::Playlist(p) => playlists.push(p),
        }
    }
    (videos, channels, playlists)
}

fn explore_continue(idx: usize, inner_tok: &str, s: &store::Settings) -> String {
    if !inner_tok.trim().is_empty()
        && let Ok(p) = innertube::browse_continue(inner_tok)
    {
        let (videos, channels, playlists) = split_items(p.items, s);
        let next = if let Some(c) = p.continuation {
            Some(format!("exp:{idx}:{c}"))
        } else if idx + 1 < innertube::EXPLORE.len() {
            Some(format!("exp:{}:", idx + 1))
        } else {
            None
        };
        if !videos.is_empty() || !channels.is_empty() || !playlists.is_empty() {
            return ok_json(FeedPayload {
                videos,
                channels,
                playlists,
                continuation: next,
            });
        }
    }

    let start_idx = if !inner_tok.trim().is_empty() {
        idx.saturating_add(1)
    } else {
        idx
    };
    for cur in start_idx..innertube::EXPLORE.len() {
        let Some((_, chan_id)) = innertube::EXPLORE.get(cur) else {
            break;
        };
        if let Ok(p) = innertube::explore(chan_id) {
            let (videos, channels, playlists) = split_items(p.items, s);
            let next = if let Some(c) = p.continuation {
                Some(format!("exp:{cur}:{c}"))
            } else if cur + 1 < innertube::EXPLORE.len() {
                Some(format!("exp:{}:", cur + 1))
            } else {
                None
            };
            if !videos.is_empty() || !channels.is_empty() || !playlists.is_empty() {
                return ok_json(FeedPayload {
                    videos,
                    channels,
                    playlists,
                    continuation: next,
                });
            }
        }
    }

    ok_json(FeedPayload {
        videos: Vec::new(),
        channels: Vec::new(),
        playlists: Vec::new(),
        continuation: None,
    })
}

fn home_recently_uploaded(s: &store::Settings) -> String {
    let mut videos: Vec<VideoItem> = Vec::new();
    let extract = |res: anyhow::Result<Page>, into: &mut Vec<VideoItem>| {
        if let Ok(p) = res {
            into.extend(p.items.into_iter().filter_map(|i| match i {
                Item::Video(v) => Some(v),
                _ => None,
            }));
        }
    };

    let (main_vids, sub_vids) = std::thread::scope(|sc| {
        let h_main = sc.spawn(|| {
            let mut list = Vec::new();
            let mut got_web = false;
            if web::connected()
                && let Ok(first) = web::home()
                && !first.items.is_empty()
            {
                let next = first.continuation.clone();
                got_web = true;
                extract(Ok(first), &mut list);
                if let Some(tok) = next {
                    extract(web::browse_continue(&tok), &mut list);
                }
            }
            if !got_web && auth::signed_in() {
                if let Ok(first) = auth::home() {
                    let next = first.continuation.clone();
                    extract(Ok(first), &mut list);
                    if let Some(tok) = next {
                        extract(auth::browse_continue(&tok), &mut list);
                    }
                }
            } else if !got_web && recommend::available() {
                extract(
                    Ok(Page {
                        items: recommend::for_you(),
                        continuation: None,
                    }),
                    &mut list,
                );
            }
            list
        });
        let h_subs = sc.spawn(|| {
            let mut list = Vec::new();
            if auth::signed_in() {
                extract(auth::subscriptions_feed(), &mut list);
            }
            list
        });
        (
            h_main.join().unwrap_or_default(),
            h_subs.join().unwrap_or_default(),
        )
    });
    videos.extend(main_vids);
    videos.extend(sub_vids);
    if !store::subscriptions().is_empty() {
        let (feed, _) = feed::cached_feed(None);
        videos.extend(feed.into_iter().take(150));
    }
    if videos.is_empty()
        && let Some((_, chan_id)) = innertube::EXPLORE.first()
    {
        extract(innertube::explore(chan_id), &mut videos);
    }

    let now = wetube_core::api::json::now();
    let since = now - 14 * 86400;
    let mut seen = std::collections::HashSet::new();
    let mut recent: Vec<(i64, VideoItem)> = videos
        .into_iter()
        .filter(|v| !v.is_short && !v.is_upcoming && !v.is_live && !store::is_filtered(v, s))
        .filter_map(|v| {
            let ts = v.published_ts.or_else(|| {
                v.published_text
                    .as_deref()
                    .and_then(wetube_core::api::json::parse_relative_time)
            })?;
            (ts >= since && seen.insert(v.id.clone())).then_some((ts, v))
        })
        .collect();
    recent.sort_by_key(|entry| std::cmp::Reverse(entry.0));
    let filtered = filter_feed_videos(
        recent
            .into_iter()
            .map(|(ts, mut v)| {
                v.published_text = Some(wetube_core::api::json::relative_from_ts(ts));
                v
            })
            .collect(),
        s,
    );
    let out: Vec<VideoItem> = filtered.into_iter().take(100).collect();
    ok_json(FeedPayload {
        videos: out,
        channels: Vec::new(),
        playlists: Vec::new(),
        continuation: None,
    })
}

pub fn get_home_feed(tab_idx: i32, continuation: Option<&str>) -> String {
    let s = store::settings_snapshot();
    if let Some(tok) = continuation.filter(|t| !t.trim().is_empty()) {
        if let Some(rest) = tok.strip_prefix("web:") {
            return match web::browse_continue(rest) {
                Ok(p) => {
                    let (videos, channels, playlists) = split_items(p.items, &s);
                    let next = p
                        .continuation
                        .map(|c| format!("web:{c}"))
                        .or_else(|| Some("exp:0:".to_string()));
                    ok_json(FeedPayload {
                        videos,
                        channels,
                        playlists,
                        continuation: next,
                    })
                }
                Err(_) => explore_continue(0, "", &s),
            };
        }
        if let Some(rest) = tok.strip_prefix("acct:") {
            return match auth::browse_continue(rest) {
                Ok(p) => {
                    let (videos, channels, playlists) = split_items(p.items, &s);
                    let next = p
                        .continuation
                        .map(|c| format!("acct:{c}"))
                        .or_else(|| Some("exp:0:".to_string()));
                    ok_json(FeedPayload {
                        videos,
                        channels,
                        playlists,
                        continuation: next,
                    })
                }
                Err(_) => explore_continue(0, "", &s),
            };
        }
        if let Some(rest) = tok.strip_prefix("exp:") {
            let (idx_s, inner) = rest.split_once(':').unwrap_or((rest, ""));
            let idx = idx_s.parse::<usize>().unwrap_or(0);
            return explore_continue(idx, inner, &s);
        }
        return match innertube::browse_continue(tok) {
            Ok(p) => {
                let (videos, channels, playlists) = split_items(p.items, &s);
                ok_json(FeedPayload {
                    videos,
                    channels,
                    playlists,
                    continuation: p.continuation,
                })
            }
            Err(e) => err_json(e.to_string()),
        };
    }

    if tab_idx < -1 {
        return err_json("Invalid category index");
    }

    if tab_idx == -1 {
        return home_recently_uploaded(&s);
    }

    if tab_idx > 0 {
        let idx = (tab_idx - 1) as usize;
        let chips = innertube::active_explore_chips();
        let Some(chip) = chips.get(idx).cloned() else {
            return err_json("Invalid category index");
        };
        if web::connected()
            && let Ok(p) = web::browse_chip(&chip)
            && !p.items.is_empty()
        {
            let (videos, channels, playlists) = split_items(p.items, &s);
            let next = p.continuation.map(|c| format!("web:{c}"));
            return ok_json(FeedPayload {
                videos,
                channels,
                playlists,
                continuation: next,
            });
        }
        if auth::signed_in()
            && let Ok(p) = auth::browse_chip(&chip)
            && !p.items.is_empty()
        {
            let (videos, channels, playlists) = split_items(p.items, &s);
            let next = p.continuation.map(|c| format!("acct:{c}"));
            return ok_json(FeedPayload {
                videos,
                channels,
                playlists,
                continuation: next,
            });
        }
        return match innertube::browse_chip(&chip) {
            Ok(p) => {
                let (videos, channels, playlists) = split_items(p.items, &s);
                ok_json(FeedPayload {
                    videos,
                    channels,
                    playlists,
                    continuation: p.continuation,
                })
            }
            Err(e) => err_json(e.to_string()),
        };
    }

    if web::connected()
        && let Ok(hp) = web::home_with_chips()
        && !hp.page.items.is_empty()
    {
        let (videos, channels, playlists) = split_items(hp.page.items, &s);
        if !videos.is_empty() {
            let next = hp
                .page
                .continuation
                .map(|c| format!("web:{c}"))
                .or_else(|| Some("exp:0:".to_string()));
            return ok_json(FeedPayload {
                videos,
                channels,
                playlists,
                continuation: next,
            });
        }
    }

    if auth::signed_in()
        && let Ok(hp) = auth::home_with_chips()
        && !hp.page.items.is_empty()
    {
        let (videos, channels, playlists) = split_items(hp.page.items, &s);
        if !videos.is_empty() {
            let next = hp
                .page
                .continuation
                .map(|c| format!("acct:{c}"))
                .or_else(|| Some("exp:0:".to_string()));
            return ok_json(FeedPayload {
                videos,
                channels,
                playlists,
                continuation: next,
            });
        }
    }

    if recommend::available() {
        let recs = recommend::for_you();
        if !recs.is_empty() {
            let (mut videos, channels, playlists) = split_items(recs, &s);
            if !store::subscriptions().is_empty() {
                let (sub_feed, _) = feed::cached_feed(None);
                let filtered_subs = filter_feed_videos(
                    sub_feed
                        .into_iter()
                        .filter(|v| !store::is_filtered(v, &s))
                        .collect(),
                    &s,
                );
                let mut subs = filtered_subs.into_iter().take(30);
                let mut mixed = Vec::new();
                let mut seen: std::collections::HashSet<String> =
                    videos.iter().map(|v| v.id.clone()).collect();
                for (i, v) in videos.drain(..).enumerate() {
                    mixed.push(v);
                    if i % 3 == 2
                        && let Some(sv) = subs.next()
                        && seen.insert(sv.id.clone())
                    {
                        mixed.push(sv);
                    }
                }
                videos = mixed;
            }
            if !videos.is_empty() {
                return ok_json(FeedPayload {
                    videos,
                    channels,
                    playlists,
                    continuation: Some("exp:0:".to_string()),
                });
            }
        }
    }

    if !store::subscriptions().is_empty() {
        let (mut subs_feed, oldest) = feed::cached_feed(None);
        let stale = oldest
            .map(|o| wetube_core::api::json::now() - o > 3600)
            .unwrap_or(true);
        if subs_feed.is_empty() || stale {
            subs_feed = feed::refresh(None, |_, _| {}).0;
        }
        if !subs_feed.is_empty() {
            let filtered: Vec<VideoItem> = subs_feed
                .into_iter()
                .filter(|v| !store::is_filtered(v, &s))
                .collect();
            let videos: Vec<VideoItem> = filter_feed_videos(filtered, &s)
                .into_iter()
                .take(80)
                .collect();
            if !videos.is_empty() {
                return ok_json(FeedPayload {
                    videos,
                    channels: Vec::new(),
                    playlists: Vec::new(),
                    continuation: Some("exp:0:".to_string()),
                });
            }
        }
    }

    let lists: Vec<Vec<Item>> = std::thread::scope(|sc| {
        let hs: Vec<_> = innertube::EXPLORE
            .iter()
            .take(4)
            .map(|(_, id)| {
                sc.spawn(move || innertube::explore(id).map(|p| p.items).unwrap_or_default())
            })
            .collect();
        hs.into_iter()
            .map(|h| h.join().unwrap_or_default())
            .collect()
    });
    let mut videos = Vec::new();
    let mut iters: Vec<_> = lists
        .into_iter()
        .map(|l| {
            l.into_iter().filter_map(|i| match i {
                Item::Video(v) => Some(v),
                _ => None,
            })
        })
        .collect();
    let mut seen = std::collections::HashSet::new();
    loop {
        let mut any = false;
        for it in iters.iter_mut() {
            if let Some(v) = it.next() {
                any = true;
                if !store::is_filtered(&v, &s) && seen.insert(v.id.clone()) {
                    videos.push(v);
                }
            }
        }
        if !any || videos.len() >= 80 {
            break;
        }
    }
    let videos = filter_feed_videos(videos, &s);
    if videos.is_empty() {
        return err_json("Could not load home feed");
    }
    let next_exp = if innertube::EXPLORE.len() > 4 {
        Some("exp:4:".to_string())
    } else {
        None
    };
    ok_json(FeedPayload {
        videos,
        channels: Vec::new(),
        playlists: Vec::new(),
        continuation: next_exp,
    })
}

pub fn search_videos_filtered_v2(
    query: &str,
    sort: i32,
    date: i32,
    duration: i32,
    kind: i32,
    features_mask: i32,
    continuation: Option<&str>,
) -> String {
    let s = store::settings_snapshot();
    let res = if let Some(tok) = continuation.filter(|t| !t.trim().is_empty()) {
        innertube::search_continue(tok)
    } else {
        if query.trim().is_empty() {
            return ok_json(FeedPayload {
                videos: Vec::new(),
                channels: Vec::new(),
                playlists: Vec::new(),
                continuation: None,
            });
        }
        store::search_history_add(query.trim());
        let filter = innertube::SearchFilter {
            sort: sort.clamp(0, 3) as u8,
            date: date.clamp(0, 5) as u8,
            duration: duration.clamp(0, 3) as u8,
            kind: kind.clamp(0, 4) as u8,
            hd: (features_mask & 1) != 0,
            subtitles: (features_mask & 2) != 0,
            four_k: (features_mask & 4) != 0,
            live: (features_mask & 8) != 0,
            creative_commons: (features_mask & 16) != 0,
            hdr: (features_mask & 32) != 0,
        };
        innertube::search(query.trim(), &filter)
    };
    match res {
        Ok(p) => {
            let s_search = if (features_mask & 8) != 0 && s.hide_live {
                let mut cloned = s.as_ref().clone();
                cloned.hide_live = false;
                Some(cloned)
            } else {
                None
            };
            let cfg = s_search.as_ref().unwrap_or(s.as_ref());
            let (videos, channels, playlists) = split_items_opts(p.items, cfg, false);
            ok_json(FeedPayload {
                videos,
                channels,
                playlists,
                continuation: p.continuation,
            })
        }
        Err(e) => err_json(e.to_string()),
    }
}

pub fn search_videos_filtered(
    query: &str,
    sort: i32,
    date: i32,
    duration: i32,
    kind: i32,
    continuation: Option<&str>,
) -> String {
    search_videos_filtered_v2(query, sort, date, duration, kind, 0, continuation)
}

pub fn search_videos(query: &str, continuation: Option<&str>) -> String {
    search_videos_filtered(query, 0, 0, 0, 0, continuation)
}

pub fn get_search_history(prefix: &str) -> String {
    ok_json(store::search_history(prefix.trim(), 20))
}

pub fn remove_search_history(query: &str) -> String {
    store::search_history_remove(query.trim());
    ok_json(true)
}

pub fn clear_search_history() -> String {
    store::search_history_clear();
    ok_json(true)
}

pub fn get_suggestions(query: &str) -> String {
    let q = query.trim();
    let mut out = store::search_history(q, 5);
    if !q.is_empty()
        && let Ok(remote) = innertube::suggestions(q)
    {
        for r in remote {
            if !out.iter().any(|existing| existing.eq_ignore_ascii_case(&r)) {
                out.push(r);
            }
        }
    }
    out.truncate(10);
    ok_json(out)
}

pub fn get_suggestions_detailed(query: &str) -> String {
    let q = query.trim();
    let hist = store::search_history(q, 5);
    let mut out: Vec<SearchSuggestion> = hist
        .into_iter()
        .map(|text| SearchSuggestion {
            text,
            is_history: true,
        })
        .collect();
    if !q.is_empty()
        && let Ok(remote) = innertube::suggestions(q)
    {
        let all_hist = store::search_history(q, 50);
        for r in remote {
            if out
                .iter()
                .any(|existing| existing.text.eq_ignore_ascii_case(&r))
            {
                continue;
            }
            let in_history = all_hist.iter().any(|h| h.eq_ignore_ascii_case(&r));
            out.push(SearchSuggestion {
                text: r,
                is_history: in_history,
            });
        }
    }
    out.truncate(10);
    ok_json(out)
}

#[derive(Serialize)]
struct ChapterDto {
    title: String,
    start_secs: f64,
    thumbnail: Option<String>,
}

#[derive(Serialize)]
struct CaptionDto {
    lang: String,
    name: String,
    url: String,
    auto: bool,
}

#[derive(Serialize)]
struct StoryboardDto {
    url_template: String,
    width: u32,
    height: u32,
    count: u32,
    cols: u32,
    rows: u32,
    interval_ms: u32,
}

#[derive(Serialize)]
struct HeatmapPointDto {
    start_secs: f64,
    duration_secs: f64,
    intensity: f32,
}

#[derive(Serialize)]
struct SponsorSegmentDto {
    uuid: String,
    category: String,
    category_name: String,
    action: String,
    start_secs: f64,
    end_secs: f64,
}

#[derive(Serialize)]
struct WatchBundleDto {
    video: VideoItem,
    title: String,
    original_title: Option<String>,
    dearrow_applied: bool,
    views_text: String,
    date_text: String,
    likes_text: Option<String>,
    dislikes: Option<u64>,
    likes_count: Option<u64>,
    description: String,
    channel_id: String,
    channel_name: String,
    channel_avatar: Option<String>,
    subscribers_text: Option<String>,
    is_subscribed: bool,
    is_live: bool,
    duration_secs: u64,
    resume_secs: f64,
    video_url: Option<String>,
    audio_url: Option<String>,
    muxed_url: Option<String>,
    muxed_height: Option<u32>,
    hls_url: Option<String>,
    hls_only: bool,
    stream_source: String,
    comments_token: Option<String>,
    comment_count_text: Option<String>,
    comments_sort_top: Option<String>,
    comments_sort_new: Option<String>,
    live_chat_token: Option<String>,
    live_chat_all_token: Option<String>,
    heatmap_peak_secs: Option<f64>,
    heatmap: Vec<HeatmapPointDto>,
    storyboard: Option<StoryboardDto>,
    user_rating: i8,
    qualities: Vec<u32>,
    selected_quality: u32,
    chapters: Vec<ChapterDto>,
    captions: Vec<CaptionDto>,
    sponsor_segments: Vec<SponsorSegmentDto>,
    related: Vec<VideoItem>,
    related_continuation: Option<String>,
}

pub fn get_watch_bundle(video_id: &str, quality: i32, audio_only: bool) -> String {
    get_watch_bundle_inner(video_id, quality, audio_only, true)
}

pub fn get_watch_bundle_inner(
    video_id: &str,
    quality: i32,
    audio_only: bool,
    record_history: bool,
) -> String {
    let vid = video_id.trim();
    if vid.is_empty() {
        return err_json("Empty video ID");
    }
    let s = store::settings_snapshot();
    let target_q: u32 = if quality < 0 {
        s.default_quality
    } else {
        quality as u32
    };

    let (watch_res, stream_res, sb_res, ryd_res, dearrow_res) = std::thread::scope(|sc| {
        let h_watch = sc.spawn(|| innertube::watch_next(vid, None));
        let h_stream = sc.spawn(|| streams::get_streams(vid));
        let h_sb = sc.spawn(|| {
            if !s.sponsorblock {
                return Vec::new();
            }
            let cats: Vec<String> = s
                .sb_actions
                .iter()
                .filter(|(_, a)| a.as_str() != "off")
                .map(|(c, _)| c.clone())
                .collect();
            services::sponsor_segments(vid, &s.sponsorblock_server, &cats).unwrap_or_default()
        });
        let h_ryd = sc.spawn(|| {
            if s.ryd {
                services::ryd_votes(vid).ok()
            } else {
                None
            }
        });
        let h_da = sc.spawn(|| {
            if s.dearrow_titles || s.dearrow_thumbnails {
                services::dearrow_branding(vid)
            } else {
                None
            }
        });
        (
            h_watch
                .join()
                .unwrap_or_else(|_| Err(anyhow::anyhow!("watch thread failed"))),
            h_stream
                .join()
                .unwrap_or_else(|_| Err(anyhow::anyhow!("stream thread failed"))),
            h_sb.join().unwrap_or_default(),
            h_ryd.join().unwrap_or(None),
            h_da.join().unwrap_or(None),
        )
    });

    let stream_info = match stream_res {
        Ok(i) => i,
        Err(e) => return err_json(format!("Failed to resolve streams: {e}")),
    };
    let watch = watch_res.unwrap_or_default();

    let prefer_hls_abr = target_q == 0 && !audio_only && stream_info.hls_url.is_some();
    let pick_q = if target_q == 0 { 1080 } else { target_q };
    let codec_pref = if cfg!(target_os = "android") {
        "h264"
    } else {
        s.codec_pref.as_str()
    };
    let (picked_v, picked_a) = streams::pick_formats(&stream_info, pick_q, codec_pref, None);
    let hls_audio = streams::hls_audio_choice(&stream_info, None);
    let hls_only_mode = stream_info.hls_only || prefer_hls_abr;
    let video_url = if audio_only || hls_only_mode {
        None
    } else {
        picked_v.and_then(|f| proxy::local_url(&f.url, f.content_length, &f.mime))
    };
    let audio_url = if hls_only_mode {
        None
    } else {
        picked_a.and_then(|f| proxy::local_url(&f.url, f.content_length, &f.mime))
    };
    let best_muxed = stream_info.muxed.iter().max_by_key(|m| m.height);
    let muxed_height = best_muxed.map(|m| m.height).filter(|&h| h > 0);
    let muxed_url = best_muxed.and_then(|m| proxy::local_url(&m.url, m.content_length, &m.mime));
    let use_hls = hls_only_mode
        || stream_info.is_live
        || (!(audio_only && audio_url.is_some()) && video_url.is_none() && muxed_url.is_none());
    let hls_url = if use_hls {
        stream_info
            .hls_url
            .as_deref()
            .and_then(|u| proxy::local_hls(u, target_q, hls_audio.as_deref(), audio_only))
    } else if !(audio_only && audio_url.is_some()) {
        stream_info
            .hls_url
            .as_deref()
            .and_then(|u| proxy::local_hls(u, 0, hls_audio.as_deref(), audio_only))
    } else {
        None
    };

    let mut qualities: Vec<u32> = stream_info
        .video
        .iter()
        .chain(stream_info.muxed.iter())
        .map(streams::fmt_class)
        .filter(|&q| q > 0)
        .collect();
    qualities.sort_unstable_by(|a, b| b.cmp(a));
    qualities.dedup();
    if qualities.is_empty() {
        qualities = vec![1080, 720, 480, 360];
    }

    let raw_title = if !watch.title.is_empty() {
        watch.title.clone()
    } else {
        stream_info.title.clone()
    };
    let original_raw_title = raw_title.clone();
    let (final_title, dearrow_applied) = if s.dearrow_titles {
        if let Some(title) = dearrow_res
            .as_ref()
            .and_then(|b| b.title.as_ref())
            .filter(|t| !t.is_empty())
        {
            (title.clone(), true)
        } else {
            (raw_title, false)
        }
    } else {
        (raw_title, false)
    };
    let original_title = (!original_raw_title.is_empty() && original_raw_title != final_title)
        .then_some(original_raw_title);

    let channel_id = if !watch.channel.id.is_empty() {
        watch.channel.id.clone()
    } else {
        stream_info.channel_id.clone()
    };
    let channel_name = if !watch.channel.name.is_empty() {
        watch.channel.name.clone()
    } else {
        stream_info.author.clone()
    };
    let thumb = if s.dearrow_thumbnails {
        dearrow_res
            .as_ref()
            .and_then(|b| b.thumbnail_time)
            .map(|t| services::dearrow_thumbnail_url(vid, t))
            .unwrap_or_else(|| innertube::default_thumb(vid))
    } else {
        innertube::default_thumb(vid)
    };

    let video_item = VideoItem {
        id: vid.to_string(),
        title: final_title.clone(),
        channel_name: channel_name.clone(),
        channel_id: (!channel_id.is_empty()).then_some(channel_id.clone()),
        channel_avatar: watch.channel.avatar.clone(),
        thumbnail: thumb,
        duration_text: Some(wetube_core::api::json::format_duration(
            stream_info.length_secs,
        )),
        duration_secs: Some(stream_info.length_secs),
        views_text: (!watch.views_text.is_empty()).then_some(watch.views_text.clone()),
        published_text: (!watch.date_text.is_empty()).then_some(watch.date_text.clone()),
        published_ts: None,
        description_snippet: None,
        is_live: stream_info.is_live || watch.is_live,
        is_short: false,
        is_upcoming: false,
    };
    if record_history {
        store::history_add(&video_item);
    }

    let resume_secs = if s.resume_playback {
        store::progress_for(vid)
            .and_then(|(p, d)| (p > 10.0 && (d <= 0.0 || p < d - 15.0)).then_some(p))
            .unwrap_or(0.0)
    } else {
        0.0
    };

    let chapters = watch
        .chapters
        .into_iter()
        .map(|c| ChapterDto {
            title: c.title,
            start_secs: c.start,
            thumbnail: c.thumbnail,
        })
        .collect();
    let captions = stream_info
        .captions
        .into_iter()
        .map(|c| CaptionDto {
            lang: c.lang,
            name: c.name,
            url: c.url,
            auto: c.auto,
        })
        .collect();
    let sponsor_segments = sb_res
        .into_iter()
        .filter(|seg| {
            seg.action == "poi"
                || seg.action == "full"
                || (seg.end - seg.start) >= s.sb_min_duration
        })
        .map(|seg| {
            let act = s
                .sb_actions
                .get(&seg.category)
                .map(String::as_str)
                .unwrap_or("off")
                .to_string();
            SponsorSegmentDto {
                uuid: seg.uuid,
                category_name: services::sponsor_category_name(&seg.category).to_string(),
                category: seg.category,
                action: act,
                start_secs: seg.start,
                end_secs: seg.end,
            }
        })
        .collect();
    let related = watch
        .related
        .into_iter()
        .filter_map(|i| match i {
            Item::Video(v) if !store::is_filtered(&v, &s) => Some(v),
            _ => None,
        })
        .collect();

    let heatmap: Vec<HeatmapPointDto> = watch
        .heatmap
        .iter()
        .map(|&(start_secs, duration_secs, intensity)| HeatmapPointDto {
            start_secs,
            duration_secs,
            intensity,
        })
        .collect();
    let heatmap_peak_secs = watch
        .heatmap
        .iter()
        .filter(|(start, _, intensity)| *start > 15.0 && *intensity >= 0.7)
        .max_by(|a, b| a.2.total_cmp(&b.2))
        .map(|(start, _, _)| *start);
    let storyboard = stream_info.storyboard.map(|sb| StoryboardDto {
        url_template: sb.url_template,
        width: sb.width,
        height: sb.height,
        count: sb.count,
        cols: sb.cols,
        rows: sb.rows,
        interval_ms: sb.interval_ms,
    });
    let user_rating = store::rating(vid);

    ok_json(WatchBundleDto {
        video: video_item,
        title: final_title,
        original_title,
        dearrow_applied,
        views_text: watch.views_text,
        date_text: watch.date_text,
        likes_text: watch.likes_text,
        dislikes: ryd_res.as_ref().map(|v| v.dislikes),
        likes_count: ryd_res.as_ref().map(|v| v.likes),
        description: if watch.description.is_empty() {
            stream_info.description
        } else {
            watch.description
        },
        is_subscribed: store::is_subscribed(&channel_id),
        channel_id,
        channel_name,
        channel_avatar: watch.channel.avatar,
        subscribers_text: watch.channel.subscribers_text,
        is_live: stream_info.is_live || watch.is_live,
        duration_secs: stream_info.length_secs,
        resume_secs,
        video_url,
        audio_url,
        muxed_url,
        muxed_height,
        hls_url,
        hls_only: hls_only_mode,
        stream_source: stream_info.source.to_string(),
        comments_token: watch.comments_token,
        comment_count_text: watch.comment_count_text,
        comments_sort_top: watch.comments_sort.0,
        comments_sort_new: watch.comments_sort.1,
        live_chat_token: watch.live_chat.as_ref().map(|c| c.0.clone()),
        live_chat_all_token: watch.live_chat.as_ref().map(|c| c.1.clone()),
        heatmap_peak_secs,
        heatmap,
        storyboard,
        user_rating,
        qualities,
        selected_quality: target_q,
        chapters,
        captions,
        sponsor_segments,
        related,
        related_continuation: watch.related_continuation,
    })
}

pub fn get_channel_tab(channel_id: &str, tab_params: Option<&str>) -> String {
    let cid = channel_id.trim();
    if cid.is_empty() {
        return err_json("Empty channel ID");
    }
    let s = store::settings_snapshot();
    let params = tab_params.filter(|t| !t.trim().is_empty());
    match innertube::channel(cid, params) {
        Ok(cp) => {
            let (videos, _, playlists) = split_items_opts(cp.page.items, &s, false);
            let tabs: Vec<Value> = cp
                .tabs
                .into_iter()
                .map(|t| {
                    json!({
                        "title": t.title,
                        "params": t.params,
                        "selected": t.selected,
                    })
                })
                .collect();
            ok_json(json!({
                "info": cp.info,
                "banner": cp.banner,
                "tabs": tabs,
                "videos": videos,
                "playlists": playlists,
                "continuation": cp.page.continuation,
                "is_subscribed": store::is_subscribed(&cp.info.id),
            }))
        }
        Err(e) => err_json(e.to_string()),
    }
}

pub fn get_channel(channel_id: &str) -> String {
    get_channel_tab(channel_id, None)
}

pub fn search_channel(channel_id: &str, query: &str) -> String {
    let cid = channel_id.trim();
    let q = query.trim();
    if cid.is_empty() || q.is_empty() {
        return ok_json(FeedPayload {
            videos: Vec::new(),
            channels: Vec::new(),
            playlists: Vec::new(),
            continuation: None,
        });
    }
    let s = store::settings_snapshot();
    match innertube::channel_search(cid, q) {
        Ok(p) => {
            let (videos, channels, playlists) = split_items_opts(p.items, &s, false);
            ok_json(FeedPayload {
                videos,
                channels,
                playlists,
                continuation: p.continuation,
            })
        }
        Err(e) => err_json(e.to_string()),
    }
}

pub fn get_subscriptions() -> String {
    let subs: Vec<Value> = store::subscriptions()
        .into_iter()
        .map(|s| {
            json!({
                "channel_id": s.channel_id,
                "name": s.name,
                "avatar": s.avatar,
            })
        })
        .collect();
    ok_json(subs)
}

pub fn get_subscriptions_feed(refresh: bool) -> String {
    let s = store::settings_snapshot();
    let mut videos: Vec<VideoItem> = if refresh {
        feed::refresh(None, |_, _| {}).0
    } else {
        let (cached, _) = feed::cached_feed(None);
        if cached.is_empty() && !store::subscriptions().is_empty() {
            feed::refresh(None, |_, _| {}).0
        } else {
            cached
        }
    };
    if auth::signed_in()
        && (refresh || videos.is_empty())
        && let Ok(acct_vids) = auth::subscriptions_videos(2)
    {
        let mut seen: std::collections::HashSet<String> =
            videos.iter().map(|v| v.id.clone()).collect();
        for v in acct_vids {
            if seen.insert(v.id.clone()) {
                videos.push(v);
            }
        }
        feed::sort_feed(&mut videos);
    }
    let filtered_raw: Vec<VideoItem> = videos
        .into_iter()
        .filter(|v| !store::is_filtered(v, &s))
        .collect();
    let filtered: Vec<VideoItem> = filter_feed_videos(filtered_raw, &s)
        .into_iter()
        .take(150)
        .collect();
    ok_json(filtered)
}

fn enqueue_account_task(f: impl FnOnce() + Send + 'static) {
    static TX: std::sync::OnceLock<std::sync::mpsc::Sender<Box<dyn FnOnce() + Send>>> =
        std::sync::OnceLock::new();
    let tx = TX.get_or_init(|| {
        let (tx, rx) = std::sync::mpsc::channel::<Box<dyn FnOnce() + Send>>();
        std::thread::Builder::new()
            .name("acct-mut".into())
            .spawn(move || {
                while let Ok(task) = rx.recv() {
                    let _ = std::panic::catch_unwind(std::panic::AssertUnwindSafe(task));
                }
            })
            .ok();
        tx
    });
    let _ = tx.send(Box::new(f));
}

pub fn toggle_subscribe(channel_id: &str, name: &str, avatar: Option<&str>) -> String {
    let cid = channel_id.trim();
    if cid.is_empty() {
        return err_json("Empty channel ID");
    }
    let was_sub = store::is_subscribed(cid);
    let now_sub = !was_sub;
    if was_sub {
        store::unsubscribe(cid);
    } else {
        store::subscribe(cid, name, avatar);
    }
    let can_sync = account_sync::can_sync();
    let synced = can_sync && !store::incognito();
    if synced && let Err(e) = account_sync::set_subscribed(cid, now_sub) {
        // roll back so the UI and the account agree
        if was_sub {
            store::subscribe(cid, name, avatar);
        } else {
            store::unsubscribe(cid);
        }
        return err_json(format!("sync:{}", e.code()));
    }
    ok_json(json!({ "subscribed": now_sub, "synced": synced, "local_only": !can_sync }))
}

pub fn get_history(query: &str, limit: usize) -> String {
    let items: Vec<Value> = store::history_list(query, limit.max(1))
        .into_iter()
        .map(|h| {
            json!({
                "video": h.video,
                "watched_at": h.watched_at,
                "progress": h.progress,
                "duration": h.duration,
            })
        })
        .collect();
    ok_json(items)
}

pub fn record_progress(video_json: &str, progress: f64, duration: f64) -> String {
    let Ok(v) = serde_json::from_str::<VideoItem>(video_json) else {
        return err_json("Invalid video JSON");
    };
    if v.id.trim().is_empty() {
        return err_json("Empty video ID");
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
    store::history_add(&v);
    store::history_progress(&v.id, clean_progress, clean_duration);
    ok_json(true)
}

pub fn clear_history() -> String {
    store::history_clear();
    ok_json(true)
}

pub fn remove_history_item(video_id: &str) -> String {
    let vid = video_id.trim();
    if vid.is_empty() {
        return err_json("Empty video ID");
    }
    store::history_remove(vid);
    if auth::signed_in() && !store::incognito() {
        let vid_owned = vid.to_string();
        enqueue_account_task(move || {
            let _ = auth::remove_from_history(&vid_owned);
        });
    }
    ok_json(true)
}

pub fn get_channel_speed(channel_id: &str) -> String {
    let cid = channel_id.trim();
    ok_json(if cid.is_empty() {
        None
    } else {
        store::channel_speed(cid)
    })
}

pub fn set_channel_speed(channel_id: &str, speed: f64) -> String {
    let cid = channel_id.trim();
    if cid.is_empty() {
        return err_json("Empty channel ID");
    }
    if speed <= 0.0 || !speed.is_finite() {
        store::clear_channel_speed(cid);
        ok_json(Option::<f64>::None)
    } else {
        let clamped = speed.clamp(0.25, 4.0);
        store::set_channel_speed(cid, clamped);
        ok_json(Some(clamped))
    }
}

pub fn get_watch_insights() -> String {
    let wi = store::watch_insights();
    let top: Vec<Value> = wi
        .top_channels
        .into_iter()
        .map(|c| {
            json!({
                "channel_name": c.channel_name,
                "channel_id": c.channel_id,
                "videos": c.videos,
                "watched_secs": c.watched_secs,
            })
        })
        .collect();
    let daily: Vec<Value> = wi
        .daily_activity
        .into_iter()
        .map(|(day, count)| json!({ "day": day, "count": count }))
        .collect();
    ok_json(json!({
        "total_videos": wi.total_videos,
        "total_watched_secs": wi.total_watched_secs,
        "completed_videos": wi.completed_videos,
        "streak_days": wi.streak_days,
        "top_channels": top,
        "daily_activity": daily,
    }))
}

pub fn get_playlists() -> String {
    let list: Vec<Value> = store::playlists()
        .into_iter()
        .map(|p| {
            json!({
                "id": p.id,
                "name": p.name,
                "count": p.count,
                "protected": p.protected,
                "thumbnail": p.thumbnail,
            })
        })
        .collect();
    ok_json(list)
}

pub fn get_playlist_videos(id: i64) -> String {
    ok_json(store::playlist_items(id))
}

pub fn create_playlist(name: &str) -> String {
    let clean = name.trim();
    if clean.is_empty() {
        return err_json("Playlist name cannot be empty");
    }
    let id = store::playlist_create(clean);
    if id <= 0 {
        return err_json("Failed to persist playlist");
    }
    ok_json(json!({ "id": id, "name": clean }))
}

pub fn add_to_playlist(playlist_id: i64, video_json: &str) -> String {
    let Ok(v) = serde_json::from_str::<VideoItem>(video_json) else {
        return err_json("Invalid video JSON");
    };
    if v.id.trim().is_empty() {
        return err_json("Empty video ID");
    }
    store::playlist_add(playlist_id, &v);
    ok_json(true)
}

pub fn get_notes(video_id: &str) -> String {
    let notes = if video_id.trim().is_empty() {
        store::video_notes_all("", 100)
    } else {
        store::video_notes_for(video_id.trim())
    };
    let rows: Vec<Value> = notes
        .into_iter()
        .map(|n| {
            json!({
                "id": n.id,
                "video_id": n.video_id,
                "video_title": n.video_title,
                "channel_name": n.channel_name,
                "thumbnail": n.thumbnail,
                "timestamp_secs": n.timestamp_secs,
                "note": n.note,
                "created_at": n.created_at,
            })
        })
        .collect();
    ok_json(rows)
}

pub fn add_note(video_json: &str, time_secs: f64, note: &str) -> String {
    let Ok(v) = serde_json::from_str::<VideoItem>(video_json) else {
        return err_json("Invalid video JSON");
    };
    if v.id.trim().is_empty() {
        return err_json("Empty video ID");
    }
    let id = store::video_note_add(&v, time_secs, note);
    if id <= 0 {
        return err_json("Failed to persist note");
    }
    ok_json(json!({ "id": id }))
}

pub fn delete_note(id: i64) -> String {
    store::video_note_delete(id);
    ok_json(true)
}

pub fn get_settings() -> String {
    ok_json(current_settings_dto())
}

#[derive(Default, Deserialize)]
#[serde(default)]
pub struct SettingsPatch {
    pub ui_language: Option<String>,
    pub theme: Option<String>,
    pub accent: Option<u32>,
    pub oled_black: Option<bool>,
    pub high_contrast: Option<bool>,
    pub default_quality: Option<u32>,
    pub sponsorblock: Option<bool>,
    pub dearrow_titles: Option<bool>,
    pub ryd: Option<bool>,
    pub background_play: Option<bool>,
    pub ipv4_only: Option<bool>,
    pub incognito: Option<bool>,
    pub history_enabled: Option<bool>,
    pub region: Option<String>,
    pub content_language: Option<String>,
    pub hide_shorts: Option<bool>,
    pub blocked_keywords: Option<Vec<String>>,
    pub ambient_mode: Option<bool>,
    pub stable_volume: Option<bool>,
    pub audio_preset: Option<String>,
    pub audio_boost_mb: Option<i32>,
    pub eq_custom_bands: Option<Vec<f32>>,
    pub eq_preamp_db: Option<f32>,
    pub eq_bass_db: Option<f32>,
    pub eq_treble_db: Option<f32>,
    pub eq_pitch_semitones: Option<f32>,
    pub eq_surround: Option<i32>,
    pub eq_reverb: Option<String>,
    pub karaoke_mode: Option<String>,
    pub jump_ahead: Option<bool>,
    pub resume_playback: Option<bool>,
    pub check_updates: Option<bool>,
    pub dearrow_thumbnails: Option<bool>,
    pub hide_live: Option<bool>,
    pub hide_related: Option<bool>,
    pub hide_view_counts: Option<bool>,
    pub hide_comments: Option<bool>,
    pub hide_description: Option<bool>,
    pub hide_chapters: Option<bool>,
    pub hide_watched_in_feed: Option<bool>,
    pub default_speed: Option<f64>,
    pub remember_speed_per_channel: Option<bool>,
    pub seek_step: Option<f64>,
    pub captions_enabled: Option<bool>,
    pub captions_lang: Option<String>,
    pub caption_size: Option<u32>,
    pub caption_font: Option<String>,
    pub caption_color: Option<u32>,
    pub caption_bg_opacity: Option<u32>,
    pub caption_edge: Option<String>,
    pub show_storyboard: Option<bool>,
    pub show_heatmap: Option<bool>,
    pub shorts_autoadvance: Option<bool>,
    pub show_continue_watching: Option<bool>,
    pub sb_actions: Option<std::collections::HashMap<String, String>>,
    pub autoplay_next: Option<bool>,
    pub hide_upcoming: Option<bool>,
    pub search_history_enabled: Option<bool>,
    pub sb_min_duration: Option<f64>,
    pub sb_notify: Option<bool>,
    pub controls_hide_ms: Option<u64>,
    pub exit_fullscreen_at_end: Option<bool>,
    pub original_audio: Option<bool>,
}

pub fn update_settings_patch(patch_json: &str) -> String {
    let Ok(patch) = serde_json::from_str::<SettingsPatch>(patch_json) else {
        return err_json("Invalid settings patch JSON");
    };
    if let Some(incog) = patch.incognito {
        store::set_incognito(incog);
        if incog {
            web::reset_reporter();
        }
    }
    store::update_settings(|s| {
        if let Some(lang) = patch.ui_language
            && i18n::is_supported(&lang)
        {
            s.ui_language = lang;
        }
        if let Some(theme) = patch.theme
            && matches!(theme.as_str(), "dark" | "light" | "system")
        {
            s.theme = theme;
        }
        if let Some(accent) = patch.accent {
            s.accent = accent;
        }
        if let Some(v) = patch.oled_black {
            s.oled_black = v;
        }
        if let Some(v) = patch.high_contrast {
            s.high_contrast = v;
        }
        if let Some(q) = patch.default_quality {
            s.default_quality = q;
        }
        if let Some(v) = patch.sponsorblock {
            s.sponsorblock = v;
        }
        if let Some(v) = patch.dearrow_titles {
            s.dearrow_titles = v;
        }
        if let Some(v) = patch.ryd {
            s.ryd = v;
        }
        if let Some(v) = patch.background_play {
            s.background_play = v;
        }
        if let Some(v) = patch.ipv4_only {
            s.ipv4_only = v;
        }
        if let Some(v) = patch.history_enabled {
            s.history_enabled = v;
            if !v {
                web::reset_reporter();
            }
        }
        if let Some(r) = patch.region {
            let trimmed = r.trim();
            if (2..=3).contains(&trimmed.len()) && trimmed.bytes().all(|b| b.is_ascii_alphabetic())
            {
                s.region = trimmed.to_ascii_uppercase();
            }
        }
        if let Some(cl) = patch.content_language {
            let trimmed = cl.trim();
            if (2..=12).contains(&trimmed.len())
                && trimmed
                    .bytes()
                    .all(|b| b.is_ascii_alphanumeric() || b == b'-')
            {
                s.language = trimmed.to_string();
            }
        }
        if let Some(v) = patch.hide_shorts {
            s.hide_shorts = v;
        }
        if let Some(kw) = patch.blocked_keywords {
            s.blocked_keywords = kw
                .into_iter()
                .map(|k| k.trim().to_string())
                .filter(|k| !k.is_empty())
                .collect();
        }
        if let Some(v) = patch.ambient_mode {
            s.ambient_mode = v;
        }
        if let Some(v) = patch.stable_volume {
            s.stable_volume = v;
        }
        if let Some(ap) = patch.audio_preset
            && matches!(
                ap.as_str(),
                "flat" | "bass" | "voice" | "cinema" | "night" | "custom"
            )
        {
            s.audio_preset = ap;
        }
        if let Some(v) = patch.audio_boost_mb {
            s.audio_boost_mb = v.clamp(0, 1000);
        }
        if let Some(mut bands) = patch.eq_custom_bands {
            store::sanitize_eq_bands(&mut bands);
            s.eq_custom_bands = bands;
        }
        if let Some(v) = patch.eq_preamp_db
            && v.is_finite()
        {
            s.eq_preamp_db = store::sanitize_eq_db(v);
        }
        if let Some(v) = patch.eq_bass_db
            && v.is_finite()
        {
            s.eq_bass_db = store::sanitize_eq_db(v);
        }
        if let Some(v) = patch.eq_treble_db
            && v.is_finite()
        {
            s.eq_treble_db = store::sanitize_eq_db(v);
        }
        if let Some(v) = patch.eq_pitch_semitones
            && v.is_finite()
        {
            s.eq_pitch_semitones = store::sanitize_eq_db(v);
        }
        if let Some(v) = patch.eq_surround {
            s.eq_surround = v.clamp(0, 100);
        }
        if let Some(rev) = patch.eq_reverb
            && store::EQ_REVERB_MODES.contains(&rev.as_str())
        {
            s.eq_reverb = rev;
        }
        if let Some(km) = patch.karaoke_mode
            && store::KARAOKE_MODES.contains(&km.as_str())
        {
            s.karaoke_mode = km;
        }
        if let Some(v) = patch.jump_ahead {
            s.jump_ahead = v;
        }
        if let Some(v) = patch.resume_playback {
            s.resume_playback = v;
        }
        if let Some(v) = patch.check_updates {
            s.check_updates = v;
        }
        if let Some(v) = patch.dearrow_thumbnails {
            s.dearrow_thumbnails = v;
        }
        if let Some(v) = patch.hide_live {
            s.hide_live = v;
        }
        if let Some(v) = patch.hide_related {
            s.hide_related = v;
        }
        if let Some(v) = patch.hide_view_counts {
            s.hide_view_counts = v;
        }
        if let Some(v) = patch.hide_comments {
            s.hide_comments = v;
        }
        if let Some(v) = patch.hide_description {
            s.hide_description = v;
        }
        if let Some(v) = patch.hide_chapters {
            s.hide_chapters = v;
        }
        if let Some(v) = patch.hide_watched_in_feed {
            s.hide_watched_in_feed = v;
        }
        if let Some(v) = patch.default_speed
            && v.is_finite()
        {
            s.default_speed = v.clamp(0.25, 4.0);
        }
        if let Some(v) = patch.remember_speed_per_channel {
            s.remember_speed_per_channel = v;
        }
        if let Some(v) = patch.seek_step
            && v.is_finite()
        {
            s.seek_step = v.clamp(1.0, 60.0);
        }
        if let Some(v) = patch.captions_enabled {
            s.captions_enabled = v;
        }
        if let Some(v) = patch.captions_lang {
            s.captions_lang = v.trim().to_string();
        }
        if let Some(v) = patch.caption_size {
            s.caption_size = android_pct_to_core_pts(v);
        }
        if let Some(v) = patch.caption_font
            && matches!(v.as_str(), "sans" | "serif" | "mono" | "casual")
        {
            s.caption_font = v;
        }
        if let Some(v) = patch.caption_color {
            s.caption_color = v & 0xFFFFFF;
        }
        if let Some(v) = patch.caption_bg_opacity {
            s.caption_bg_opacity = v.min(100);
        }
        if let Some(v) = patch.caption_edge
            && matches!(v.as_str(), "outline-shadow" | "outline" | "shadow" | "none")
        {
            s.caption_edge = v;
        }
        if let Some(v) = patch.show_storyboard {
            s.show_storyboard = v;
        }
        if let Some(v) = patch.show_heatmap {
            s.show_heatmap = v;
        }
        if let Some(v) = patch.shorts_autoadvance {
            s.shorts_autoadvance = v;
        }
        if let Some(v) = patch.show_continue_watching {
            s.show_continue_watching = v;
        }
        if let Some(map) = patch.sb_actions {
            for (k, val) in map {
                if wetube_core::api::services::SB_CATEGORIES
                    .iter()
                    .any(|c| c.0 == k)
                    && matches!(val.as_str(), "skip" | "ask" | "show" | "off")
                {
                    s.sb_actions.insert(k, val);
                }
            }
        }
        if let Some(v) = patch.autoplay_next {
            s.autoplay_next = v;
        }
        if let Some(v) = patch.hide_upcoming {
            s.hide_upcoming = v;
        }
        if let Some(v) = patch.search_history_enabled {
            s.search_history_enabled = v;
        }
        if let Some(v) = patch.sb_min_duration
            && v.is_finite()
        {
            s.sb_min_duration = v.clamp(0.0, 60.0);
        }
        if let Some(v) = patch.sb_notify {
            s.sb_notify = v;
        }
        if let Some(v) = patch.controls_hide_ms {
            s.controls_hide_ms = v.clamp(1000, 15000);
        }
        if let Some(v) = patch.exit_fullscreen_at_end {
            s.exit_fullscreen_at_end = v;
        }
        if let Some(v) = patch.original_audio {
            s.original_audio = v;
        }
    });
    ok_json(current_settings_dto())
}

pub fn get_translations(lang: &str) -> String {
    ok_json(translations_payload(lang))
}

#[derive(Serialize)]
struct CommentDto {
    id: String,
    author: String,
    author_id: Option<String>,
    author_avatar: Option<String>,
    is_verified: bool,
    text: String,
    published: String,
    likes: String,
    reply_count: String,
    replies_token: Option<String>,
    is_creator: bool,
    is_pinned: bool,
    hearted: bool,
    page_token: Option<String>,
}

fn comment_to_dto(c: Comment) -> CommentDto {
    CommentDto {
        id: c.id,
        author: c.author,
        author_id: c.author_id,
        author_avatar: c.author_avatar,
        is_verified: c.is_verified,
        text: c.text,
        published: c.published,
        likes: c.likes,
        reply_count: c.reply_count,
        replies_token: c.replies_token,
        is_creator: c.is_creator,
        is_pinned: c.is_pinned,
        hearted: c.hearted,
        page_token: c.page_token,
    }
}

/// Post a top-level comment as the connected account. Errors are `sync:<code>`.
pub fn post_comment(video_id: &str, comments_token: &str, text: &str) -> String {
    let tok = comments_token.trim();
    match account_sync::create_comment(video_id, (!tok.is_empty()).then_some(tok), text) {
        Ok(c) => ok_json(comment_to_dto(c)),
        Err(e) => err_json(format!("sync:{}", e.code())),
    }
}

/// Reply to a top-level comment. `page_token` is the page it was listed on.
pub fn reply_comment(comment_id: &str, page_token: &str, text: &str) -> String {
    match account_sync::reply_comment(comment_id, page_token, text) {
        Ok(c) => ok_json(comment_to_dto(c)),
        Err(e) => err_json(format!("sync:{}", e.code())),
    }
}

#[derive(Serialize)]
struct CommentPageDto {
    comments: Vec<CommentDto>,
    continuation: Option<String>,
    count_text: Option<String>,
    sort_top_token: Option<String>,
    sort_new_token: Option<String>,
}

pub fn invalidate_stream(video_id: &str) -> String {
    let vid = video_id.trim();
    if !vid.is_empty() {
        streams::invalidate(vid);
    }
    ok_json(true)
}

pub fn get_comments(token: &str) -> String {
    let tok = token.trim();
    if tok.is_empty() {
        return ok_json(CommentPageDto {
            comments: Vec::new(),
            continuation: None,
            count_text: None,
            sort_top_token: None,
            sort_new_token: None,
        });
    }
    match innertube::comments(tok) {
        Ok(page) => {
            let comments = page.comments.into_iter().map(comment_to_dto).collect();
            ok_json(CommentPageDto {
                comments,
                continuation: page.continuation,
                count_text: page.count_text,
                sort_top_token: page.sort_top_token,
                sort_new_token: page.sort_new_token,
            })
        }
        Err(e) => err_json(e.to_string()),
    }
}

pub fn get_online_playlist(playlist_id: &str) -> String {
    let pid = playlist_id.trim();
    if pid.is_empty() {
        return err_json("Empty playlist ID");
    }
    let s = store::settings_snapshot();
    let signed = auth::signed_in();
    let prefer_auth = signed && (pid == "WL" || pid.starts_with("LL"));
    let res: anyhow::Result<(PlaylistPage, bool)> = if prefer_auth {
        auth::playlist(pid)
            .map(|p| (p, true))
            .or_else(|_| innertube::playlist(pid).map(|p| (p, false)))
    } else {
        match innertube::playlist(pid) {
            Ok(p) if !p.videos.is_empty() || !signed => Ok((p, false)),
            Ok(p) => auth::playlist(pid).map(|ap| (ap, true)).or(Ok((p, false))),
            Err(e) if signed => auth::playlist(pid).map(|ap| (ap, true)).or(Err(e)),
            Err(e) => Err(e),
        }
    };
    match res {
        Ok((pl, from_acct)) => {
            let videos: Vec<VideoItem> = pl
                .videos
                .into_iter()
                .filter(|v| !store::is_filtered(v, &s))
                .collect();
            let continuation = pl.continuation.map(|c| {
                if from_acct && !c.starts_with("acct:") {
                    format!("acct:{c}")
                } else {
                    c
                }
            });
            ok_json(json!({
                "info": pl.info,
                "description": pl.description.unwrap_or_default(),
                "videos": videos,
                "continuation": continuation,
                "is_saved": store::is_playlist_saved(&pl.info.id),
            }))
        }
        Err(e) => err_json(e.to_string()),
    }
}

pub fn get_online_playlist_more(continuation: &str) -> String {
    let tok = continuation.trim();
    if tok.is_empty() {
        return ok_json(json!({ "videos": [], "continuation": Value::Null }));
    }
    let s = store::settings_snapshot();
    let (res, is_acct) = if let Some(rest) = tok.strip_prefix("acct:") {
        (auth::browse_continue(rest), true)
    } else {
        (innertube::browse_continue(tok), false)
    };
    match res {
        Ok(page) => {
            let (videos, _, _) = split_items_opts(page.items, &s, false);
            let next = page.continuation.map(|c| {
                if is_acct && !c.starts_with("acct:") {
                    format!("acct:{c}")
                } else {
                    c
                }
            });
            ok_json(json!({
                "videos": videos,
                "continuation": next,
            }))
        }
        Err(e) => err_json(e.to_string()),
    }
}

pub fn playlist_rename(id: i64, name: &str) -> String {
    let clean = name.trim();
    if clean.is_empty() {
        return err_json("Playlist name cannot be empty");
    }
    store::playlist_rename(id, clean);
    ok_json(true)
}

pub fn playlist_delete(id: i64) -> String {
    store::playlist_delete(id);
    ok_json(true)
}

pub fn playlist_remove(id: i64, video_id: &str) -> String {
    store::playlist_remove(id, video_id.trim());
    ok_json(true)
}

pub fn playlist_move(id: i64, video_id: &str, delta: i64) -> String {
    store::playlist_move(id, video_id.trim(), delta);
    ok_json(true)
}

pub fn get_saved_playlists() -> String {
    ok_json(store::saved_playlists())
}

pub fn toggle_save_playlist(playlist_json: &str) -> String {
    let Ok(pl) = serde_json::from_str::<PlaylistItem>(playlist_json) else {
        return err_json("Invalid playlist JSON");
    };
    if pl.id.trim().is_empty() {
        return err_json("Empty playlist ID");
    }
    let save = !store::is_playlist_saved(&pl.id);
    store::save_playlist(&pl, save);
    ok_json(json!({ "saved": save }))
}

pub fn set_video_rating(video_id: &str, rating: i32) -> String {
    let vid = video_id.trim();
    if vid.is_empty() {
        return err_json("Empty video ID");
    }
    let clamped = rating.clamp(-1, 1) as i8;
    let prev = store::rating(vid);
    store::set_rating(vid, clamped);
    let can_sync = account_sync::can_sync();
    let synced = can_sync && !store::incognito();
    if synced {
        let kind = match clamped {
            1 => "like",
            -1 => "dislike",
            _ => "removelike",
        };
        if let Err(e) = account_sync::rate_video(vid, kind) {
            // roll back so the UI and the account agree
            store::set_rating(vid, prev);
            return err_json(format!("sync:{}", e.code()));
        }
    }
    ok_json(json!({ "rating": clamped, "synced": synced, "local_only": !can_sync }))
}

pub fn get_continue_watching(limit: usize) -> String {
    let hist = store::history_list("", 200);
    let picks = store::continue_watching_candidates(&hist, limit.clamp(1, 24));
    let mut progress_by_id: std::collections::HashMap<String, (f64, f64)> =
        std::collections::HashMap::new();
    for h in &hist {
        progress_by_id.insert(h.video.id.clone(), (h.progress, h.duration));
    }
    let rows: Vec<Value> = picks
        .into_iter()
        .map(|v| {
            let (progress, duration) = progress_by_id.get(&v.id).copied().unwrap_or((0.0, 0.0));
            json!({
                "video": v,
                "progress": progress,
                "duration": duration,
            })
        })
        .collect();
    ok_json(rows)
}

pub fn dismiss_continue_watching(video_id: &str) -> String {
    let vid = video_id.trim();
    if vid.is_empty() {
        return err_json("Empty video ID");
    }
    store::continue_watching_dismiss(vid);
    ok_json(true)
}

pub fn get_auth_status() -> String {
    let signed_in = auth::signed_in();
    let acc = auth::account().filter(|_| signed_in);
    let web_connected = web::connected();
    let web_account_name = web::account_name().filter(|_| web_connected);
    ok_json(json!({
        "signed_in": signed_in,
        "account": acc,
        "web_connected": web_connected,
        "web_account_name": web_account_name,
        "web_expired": web::session_expired(),
    }))
}

pub fn auth_start_login() -> String {
    match auth::start_login() {
        Ok(dc) => ok_json(json!({
            "device_code": dc.device_code,
            "user_code": dc.user_code,
            "verification_url": dc.verification_url,
            "interval": dc.interval,
            "expires_in": dc.expires_in,
        })),
        Err(e) => err_json(e.to_string()),
    }
}

pub fn auth_poll_login(
    device_code: &str,
    user_code: &str,
    verification_url: &str,
    interval: u64,
    expires_in: u64,
) -> String {
    let clean_dc = device_code.trim();
    if clean_dc.is_empty() {
        return err_json("Empty device code");
    }
    let dc = auth::DeviceCode {
        device_code: clean_dc.to_string(),
        user_code: user_code.to_string(),
        verification_url: verification_url.to_string(),
        interval,
        expires_in,
    };
    match auth::poll_login(&dc) {
        Ok(auth::PollResult::Pending) => ok_json(json!({ "status": "pending" })),
        Ok(auth::PollResult::SlowDown) => ok_json(json!({ "status": "slow_down" })),
        Ok(auth::PollResult::Done(acc)) => ok_json(json!({
            "status": "done",
            "account": acc,
        })),
        Err(e) => err_json(e.to_string()),
    }
}

pub fn auth_sign_out() -> String {
    auth::sign_out();
    ok_json(true)
}

pub fn auth_sync_now() -> String {
    if !auth::signed_in() {
        return err_json("Not signed in");
    }
    let s = store::settings_snapshot();
    let (subs_res, search_res, hist_res) = std::thread::scope(|sc| {
        let h_subs = sc.spawn(auth::sync_subscriptions);
        let h_search = sc.spawn(|| {
            if s.search_history_enabled {
                Some(auth::sync_search_history())
            } else {
                None
            }
        });
        let h_hist = sc.spawn(|| {
            if s.history_enabled {
                Some(auth::sync_history(3))
            } else {
                None
            }
        });
        (
            h_subs
                .join()
                .unwrap_or_else(|_| Err(anyhow::anyhow!("subs sync panicked"))),
            h_search
                .join()
                .unwrap_or_else(|_| Some(Err(anyhow::anyhow!("search sync panicked")))),
            h_hist
                .join()
                .unwrap_or_else(|_| Some(Err(anyhow::anyhow!("history sync panicked")))),
        )
    });

    if !auth::signed_in() {
        return err_json("Sign-in expired or revoked");
    }
    let mut first_err: Option<String> = None;
    let mut any_ok = false;
    let subs_added = match subs_res {
        Ok(n) => {
            any_ok = true;
            n
        }
        Err(e) => {
            first_err.get_or_insert_with(|| e.to_string());
            0
        }
    };
    let searches_added = match search_res {
        None => 0,
        Some(Ok(n)) => {
            any_ok = true;
            n
        }
        Some(Err(e)) => {
            first_err.get_or_insert_with(|| e.to_string());
            0
        }
    };
    let history_added = match hist_res {
        None => 0,
        Some(Ok(n)) => {
            any_ok = true;
            n
        }
        Some(Err(e)) => {
            first_err.get_or_insert_with(|| e.to_string());
            0
        }
    };
    if !any_ok && let Some(err) = first_err {
        return err_json(err);
    }
    ok_json(json!({
        "subs_added": subs_added,
        "history_added": history_added,
        "searches_added": searches_added,
    }))
}

pub fn auth_my_playlists() -> String {
    if !auth::signed_in() {
        return ok_json(Vec::<PlaylistItem>::new());
    }
    match auth::my_playlists() {
        Ok(list) => ok_json(list),
        Err(e) => err_json(e.to_string()),
    }
}

pub fn auth_send_live_chat(channel_id: &str, video_id: &str, message: &str) -> String {
    let cid = channel_id.trim();
    let vid = video_id.trim();
    let msg = message.trim();
    if cid.is_empty() || vid.is_empty() {
        return err_json("Missing channel or video ID");
    }
    if msg.is_empty() {
        return err_json("Message cannot be empty");
    }
    if msg.chars().count() > 200 {
        return err_json("Live chat message exceeds 200 characters");
    }
    if !auth::signed_in() {
        return err_json("Not signed in");
    }
    match auth::send_live_chat(cid, vid, msg) {
        Ok(()) => ok_json(true),
        Err(e) => err_json(e.to_string()),
    }
}

pub fn web_connect_cookies(cookie_header: &str) -> String {
    match web::connect_cookie_header(cookie_header) {
        Ok(name) => ok_json(json!({ "account_name": name })),
        Err(e) => err_json(e.to_string()),
    }
}

pub fn web_import_cookies_txt(text: &str) -> String {
    match web::import_cookies_text(text) {
        Ok(name) => ok_json(json!({ "account_name": name })),
        Err(e) => err_json(e.to_string()),
    }
}

pub fn web_disconnect() -> String {
    web::disconnect();
    ok_json(true)
}

pub fn web_report_watch(
    event: &str,
    video_id: &str,
    position_secs: f64,
    duration_secs: f64,
    playing: bool,
) -> String {
    let clean_pos = if position_secs.is_finite() {
        position_secs.max(0.0)
    } else {
        0.0
    };
    let clean_dur = if duration_secs.is_finite() {
        duration_secs.max(0.0)
    } else {
        0.0
    };
    let vid = video_id.trim();
    if event == "flush_stop" {
        web::flush_stop(vid, clean_pos);
        return ok_json(true);
    }
    if vid.is_empty() {
        return err_json("Empty video ID");
    }
    match event {
        "start" => web::report_start_at(vid, clean_dur, clean_pos),
        "progress" => web::report_progress(vid, clean_pos, playing),
        "stop" => web::report_stop(vid, clean_pos),
        _ => return err_json(format!("Unknown watch report event: {event}")),
    }
    ok_json(true)
}

pub fn clear_feed_cache() -> String {
    let removed = store::feed_cache_clear();
    ok_json(json!({ "removed": removed }))
}

pub fn clear_stream_cache() -> String {
    streams::clear_cache();
    ok_json(true)
}

pub fn prefetch_video(video_id: &str) -> String {
    let vid = video_id.trim();
    if vid.is_empty() {
        return err_json("Empty video ID");
    }
    streams::prefetch(vid);
    ok_json(true)
}

pub fn sponsor_viewed(uuid: &str) -> String {
    let uid = uuid.trim();
    if uid.is_empty() {
        return err_json("Empty segment UUID");
    }
    let s = store::settings_snapshot();
    let server = s.sponsorblock_server.clone();
    let uid_owned = uid.to_string();
    enqueue_account_task(move || {
        services::sponsor_viewed(&server, &uid_owned);
    });
    ok_json(true)
}

pub fn resolve_youtube_url(url: &str) -> String {
    let clean = url.trim();
    if clean.is_empty() {
        return err_json("Empty URL");
    }
    let resolved =
        innertube::parse_youtube_url(clean).map_or_else(|| innertube::resolve_url(clean), Ok);
    match resolved {
        Ok(innertube::ResolvedUrl::Video(id)) => ok_json(json!({ "kind": "video", "id": id })),
        Ok(innertube::ResolvedUrl::Channel(id)) => ok_json(json!({ "kind": "channel", "id": id })),
        Ok(innertube::ResolvedUrl::Playlist(id)) => {
            ok_json(json!({ "kind": "playlist", "id": id }))
        }
        Err(e) => err_json(e.to_string()),
    }
}

#[derive(Serialize)]
struct SponsorStatsDto {
    configured: bool,
    user_name: String,
    segments: u64,
    views: u64,
    minutes_saved: f64,
    saved_formatted: String,
    reputation: f64,
    warnings: u64,
    vip: bool,
}

/// Submits a SponsorBlock helpfulness vote (true = upvote, false = downvote),
/// auto-generating a local private SponsorBlock user ID if none exists yet.
pub fn sponsor_vote(uuid: &str, upvote: bool) -> String {
    let clean = uuid.trim();
    if clean.is_empty() {
        return err_json("Segment UUID is required");
    }
    let s = store::settings_snapshot();
    let server = s.sponsorblock_server.clone();
    let user_id = if s.sb_user_id.trim().is_empty() {
        let generated = services::new_sb_user_id();
        store::update_settings(|st| {
            if st.sb_user_id.trim().is_empty() {
                st.sb_user_id = generated.clone();
            }
        });
        store::settings_snapshot().sb_user_id.clone()
    } else {
        s.sb_user_id.clone()
    };
    match services::sponsor_vote(&server, clean, &user_id, upvote) {
        Ok(()) => ok_json(json!({ "voted": true, "upvote": upvote })),
        Err(e) => err_json(e.to_string()),
    }
}

/// Returns the user's SponsorBlock contribution statistics from `/api/userInfo`.
pub fn get_sponsor_stats() -> String {
    let s = store::settings_snapshot();
    if s.sb_user_id.trim().is_empty() {
        return ok_json(SponsorStatsDto {
            configured: false,
            user_name: String::new(),
            segments: 0,
            views: 0,
            minutes_saved: 0.0,
            saved_formatted: "0s".into(),
            reputation: 0.0,
            warnings: 0,
            vip: false,
        });
    }
    match services::sponsor_user_info(&s.sponsorblock_server, &s.sb_user_id) {
        Ok(info) => ok_json(SponsorStatsDto {
            configured: true,
            user_name: info.user_name,
            segments: info.segments,
            views: info.views,
            minutes_saved: info.minutes_saved,
            saved_formatted: services::format_saved_minutes(info.minutes_saved),
            reputation: info.reputation,
            warnings: info.warnings,
            vip: info.vip,
        }),
        Err(e) => err_json(e.to_string()),
    }
}

/// Builds a sanitized local diagnostic summary suitable for support / clipboard copy.
pub fn get_diagnostic_report() -> String {
    ok_json(store::build_diagnostic_report(None, false, false))
}

/// Removes duplicate tracks or recompacts positions inside a local playlist and returns removed count.
pub fn dedup_playlist(id: i64) -> String {
    let removed = store::playlist_recompact_or_dedup(id);
    ok_json(json!({ "removed": removed }))
}

pub fn get_related_more(continuation: &str) -> String {
    let tok = continuation.trim();
    if tok.is_empty() {
        return ok_json(json!({ "videos": [], "continuation": Value::Null }));
    }
    let s = store::settings_snapshot();
    match innertube::related_continue(tok) {
        Ok(page) => {
            let (videos, _, _) = split_items_opts(page.items, &s, false);
            ok_json(json!({
                "videos": videos,
                "continuation": page.continuation,
            }))
        }
        Err(e) => err_json(e.to_string()),
    }
}

pub fn get_transcript(caption_url: &str) -> String {
    let u = caption_url.trim();
    if u.is_empty() {
        return err_json("Empty caption URL");
    }
    match transcript::fetch_vtt(u) {
        Ok(cues) => {
            let rows: Vec<Value> = cues
                .into_iter()
                .map(|c| {
                    json!({
                        "start": c.start,
                        "end": c.end,
                        "text": c.text,
                    })
                })
                .collect();
            ok_json(rows)
        }
        Err(e) => err_json(e.to_string()),
    }
}

pub fn get_live_chat(token: &str) -> String {
    let tok = token.trim();
    if tok.is_empty() {
        return err_json("Empty live chat token");
    }
    match innertube::live_chat(tok) {
        Ok(batch) => {
            let messages: Vec<Value> = batch
                .messages
                .into_iter()
                .map(|m| {
                    let role = match m.role {
                        ChatRole::Viewer => "viewer",
                        ChatRole::Member => "member",
                        ChatRole::Moderator => "moderator",
                        ChatRole::Owner => "owner",
                    };
                    json!({
                        "id": m.id,
                        "author": m.author,
                        "author_photo": m.author_photo,
                        "text": m.text,
                        "role": role,
                        "verified": m.verified,
                        "paid": m.paid,
                    })
                })
                .collect();
            ok_json(json!({
                "messages": messages,
                "next": batch.next,
                "timeout_ms": batch.timeout_ms,
            }))
        }
        Err(e) => err_json(e.to_string()),
    }
}

pub fn get_locale_options() -> String {
    let regions: Vec<Value> = locale::REGIONS
        .iter()
        .map(|(code, name)| json!({ "code": code, "name": name }))
        .collect();
    let languages: Vec<Value> = locale::LANGUAGES
        .iter()
        .map(|(code, name)| json!({ "code": code, "name": name }))
        .collect();
    ok_json(json!({
        "regions": regions,
        "languages": languages,
    }))
}

pub fn block_channel(channel_id: &str, name: &str) -> String {
    let cid = channel_id.trim();
    if cid.is_empty() {
        return err_json("Empty channel ID");
    }
    let cname = if name.trim().is_empty() {
        cid
    } else {
        name.trim()
    };
    store::update_settings(|s| {
        if !s.blocked_channels.iter().any(|(id, _)| id == cid) {
            s.blocked_channels
                .push((cid.to_string(), cname.to_string()));
        }
    });
    ok_json(current_settings_dto())
}

pub fn unblock_channel(channel_id: &str) -> String {
    let cid = channel_id.trim();
    store::update_settings(|s| {
        s.blocked_channels.retain(|(id, _)| id != cid);
    });
    ok_json(current_settings_dto())
}

pub fn export_backup_json() -> String {
    match import::export_backup_json() {
        Ok(body) => ok_json(body),
        Err(e) => err_json(e.to_string()),
    }
}

pub fn import_backup_text(content: &str) -> String {
    match import::import_text(content) {
        Ok(rep) => ok_json(json!({
            "subscriptions": rep.subscriptions,
            "history": rep.history,
            "playlists": rep.playlists,
            "playlist_videos": rep.playlist_videos,
        })),
        Err(e) => err_json(e.to_string()),
    }
}

pub fn trim_old_history(days: i64) -> String {
    let removed = store::history_clear_older_than(days.max(1));
    ok_json(json!({ "removed": removed }))
}

pub fn optimize_database() -> String {
    match store::optimize_db() {
        Ok(status) => ok_json(status),
        Err(e) => err_json(e),
    }
}

pub fn get_db_stats() -> String {
    let bytes = store::db_size_bytes();
    ok_json(json!({
        "db_size_bytes": bytes,
        "db_size_label": store::format_bytes(bytes),
    }))
}

pub fn get_profiles() -> String {
    let rows: Vec<Value> = store::profiles()
        .into_iter()
        .map(|p| {
            json!({
                "id": p.id,
                "name": p.name,
                "color": p.color,
                "channels": p.channels,
            })
        })
        .collect();
    ok_json(rows)
}

pub fn create_profile(name: &str, color: u32) -> String {
    let clean = name.trim();
    if clean.is_empty() {
        return err_json("Group name cannot be empty");
    }
    let id = store::create_profile(clean, color);
    if id <= 0 {
        return err_json("Failed to persist group");
    }
    ok_json(json!({ "id": id, "name": clean }))
}

pub fn delete_profile(id: i64) -> String {
    store::delete_profile(id);
    ok_json(true)
}

pub fn rename_profile(id: i64, name: &str) -> String {
    let clean = name.trim();
    if clean.is_empty() {
        return err_json("Group name cannot be empty");
    }
    store::rename_profile(id, clean);
    ok_json(true)
}

pub fn set_profile_channel(profile_id: i64, channel_id: &str, member: bool) -> String {
    let cid = channel_id.trim();
    if cid.is_empty() {
        return err_json("Empty channel ID");
    }
    store::set_profile_channel(profile_id, cid, member);
    ok_json(true)
}

pub fn get_shorts_feed(continuation: Option<&str>) -> String {
    let s = store::settings_snapshot();
    let tok = continuation.filter(|t| !t.trim().is_empty());
    match innertube::shorts_feed(tok, None) {
        Ok((items, cont)) if !items.is_empty() => {
            let videos: Vec<VideoItem> = items
                .into_iter()
                .filter(|v| {
                    !store::is_filtered(
                        &VideoItem {
                            is_short: false,
                            ..v.clone()
                        },
                        &s,
                    )
                })
                .collect();
            ok_json(FeedPayload {
                videos,
                channels: Vec::new(),
                playlists: Vec::new(),
                continuation: cont,
            })
        }
        _ => {
            let filter = innertube::SearchFilter::default();
            match innertube::search("#shorts", &filter) {
                Ok(p) => {
                    let mut s_no_short_hide = s.as_ref().clone();
                    s_no_short_hide.hide_shorts = false;
                    let (mut videos, channels, playlists) =
                        split_items_opts(p.items, &s_no_short_hide, false);
                    let shorts_only: Vec<VideoItem> = videos
                        .iter()
                        .filter(|v| v.is_short || v.duration_secs.map(|d| d <= 90).unwrap_or(false))
                        .cloned()
                        .collect();
                    if !shorts_only.is_empty() {
                        videos = shorts_only;
                    }
                    ok_json(FeedPayload {
                        videos,
                        channels,
                        playlists,
                        continuation: None,
                    })
                }
                Err(e) => err_json(e.to_string()),
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::{Mutex, OnceLock};

    static SETTINGS_TEST_LOCK: Mutex<()> = Mutex::new(());

    fn ensure_test_dir() {
        static INIT: OnceLock<()> = OnceLock::new();
        INIT.get_or_init(|| {
            let dir = std::env::temp_dir().join(format!("wetube-ffi-test-{}", std::process::id()));
            let _ = std::fs::remove_dir_all(&dir);
            let res: Value = serde_json::from_str(&init_core(&dir.to_string_lossy())).unwrap();
            assert_eq!(res["ok"], true);
        });
    }

    #[test]
    fn account_writes_are_validated_and_local_when_signed_out() {
        ensure_test_dir();
        // validation happens before any network / sign-in check
        let e: Value = serde_json::from_str(&post_comment("vid", "", "   ")).unwrap();
        assert_eq!(
            (e["ok"].as_bool(), e["error"].as_str()),
            (Some(false), Some("sync:empty"))
        );
        let e: Value = serde_json::from_str(&reply_comment("", "", "hi")).unwrap();
        assert_eq!(e["error"], "sync:unavailable");
        let e: Value = serde_json::from_str(&reply_comment("Ugx1", "tok", "")).unwrap();
        assert_eq!(e["error"], "sync:empty");
        // signed out (no TV login, no browser session in the test profile): like / subscribe stay local
        if !account_sync::can_sync() {
            let r: Value = serde_json::from_str(&set_video_rating("sync-test-vid", 1)).unwrap();
            assert_eq!(r["ok"], true);
            assert_eq!(r["data"]["rating"], 1);
            assert_eq!(r["data"]["local_only"], true);
            assert_eq!(r["data"]["synced"], false);
            assert_eq!(store::rating("sync-test-vid"), 1);
            let sub: Value =
                serde_json::from_str(&toggle_subscribe("UCsynctest", "Sync test", None)).unwrap();
            assert_eq!(sub["data"]["subscribed"], true);
            assert_eq!(sub["data"]["local_only"], true);
            toggle_subscribe("UCsynctest", "Sync test", None);
            assert!(!store::is_subscribed("UCsynctest"));
            store::set_rating("sync-test-vid", 0);
        }
    }

    #[test]
    fn translations_cover_all_ten_languages_without_leaking_keys() {
        for (code, _) in i18n::UI_LANGUAGES {
            let raw = get_translations(code);
            let v: Value = serde_json::from_str(&raw).unwrap();
            assert_eq!(v["ok"], true);
            let map = v["data"]["strings"].as_object().unwrap();
            assert_eq!(map.len(), MOBILE_I18N_KEYS.len());
            for (k, val) in map {
                let s = val.as_str().unwrap();
                assert!(!s.is_empty(), "empty translation for {code}:{k}");
                assert_ne!(s, k, "raw key leaked for {code}:{k}");
            }
        }
    }

    #[test]
    fn settings_patch_updates_language_and_theme_safely() {
        let _guard = SETTINGS_TEST_LOCK.lock().unwrap_or_else(|e| e.into_inner());
        ensure_test_dir();
        let prev = store::settings_snapshot();
        let res: Value = serde_json::from_str(&update_settings_patch(
            r#"{"ui_language":"id","theme":"dark","oled_black":true,"audio_boost_mb":1500}"#,
        ))
        .unwrap();
        assert_eq!(res["ok"], true);
        assert_eq!(res["data"]["ui_language"], "id");
        assert_eq!(res["data"]["oled_black"], true);
        assert_eq!(res["data"]["audio_boost_mb"], 1000);

        let bad: Value = serde_json::from_str(&update_settings_patch("not json")).unwrap();
        assert_eq!(bad["ok"], false);
        store::update_settings(|s| *s = prev.as_ref().clone());
    }

    #[test]
    fn settings_patch_sanitizes_custom_eq_mixer_fields() {
        let _guard = SETTINGS_TEST_LOCK.lock().unwrap_or_else(|e| e.into_inner());
        ensure_test_dir();
        let prev = store::settings_snapshot();
        let res: Value = serde_json::from_str(&update_settings_patch(
            r#"{
                "audio_preset": "custom",
                "eq_custom_bands": [-18.0, 4.5, 22.0],
                "eq_preamp_db": -16.0,
                "eq_bass_db": 15.0,
                "eq_treble_db": -15.0,
                "eq_pitch_semitones": 20.0,
                "eq_surround": 140,
                "eq_reverb": "hall",
                "karaoke_mode": "soft"
            }"#,
        ))
        .unwrap();
        assert_eq!(res["ok"], true);
        assert_eq!(res["data"]["audio_preset"], "custom");
        let bands = res["data"]["eq_custom_bands"].as_array().unwrap();
        assert_eq!(bands.len(), store::EQ_BAND_COUNT);
        assert_eq!(bands[0].as_f64().unwrap(), -12.0);
        assert_eq!(bands[1].as_f64().unwrap(), 4.5);
        assert_eq!(bands[2].as_f64().unwrap(), 12.0);
        assert_eq!(bands[9].as_f64().unwrap(), 0.0);
        assert_eq!(res["data"]["eq_preamp_db"].as_f64().unwrap(), -12.0);
        assert_eq!(res["data"]["eq_bass_db"].as_f64().unwrap(), 12.0);
        assert_eq!(res["data"]["eq_treble_db"].as_f64().unwrap(), -12.0);
        assert_eq!(res["data"]["eq_pitch_semitones"].as_f64().unwrap(), 12.0);
        assert_eq!(res["data"]["eq_surround"], 100);
        assert_eq!(res["data"]["eq_reverb"], "hall");
        assert_eq!(res["data"]["karaoke_mode"], "soft");

        let bad_rev: Value = serde_json::from_str(&update_settings_patch(
            r#"{"eq_reverb":"cathedral","karaoke_mode":"invalid"}"#,
        ))
        .unwrap();
        assert_eq!(bad_rev["ok"], true);
        assert_eq!(bad_rev["data"]["eq_reverb"], "hall");
        assert_eq!(bad_rev["data"]["karaoke_mode"], "soft");
        store::update_settings(|s| *s = prev.as_ref().clone());
    }

    #[test]
    fn playlists_and_notes_roundtrip_via_service_layer() {
        ensure_test_dir();
        let pl_raw = create_playlist("Android Favorites");
        let pl: Value = serde_json::from_str(&pl_raw).unwrap();
        assert_eq!(pl["ok"], true);
        let pid = pl["data"]["id"].as_i64().unwrap();

        let video = VideoItem {
            id: "dQw4w9WgXcQ".into(),
            title: "Test Track".into(),
            channel_name: "Channel A".into(),
            ..Default::default()
        };
        let vj = serde_json::to_string(&video).unwrap();
        let added: Value = serde_json::from_str(&add_to_playlist(pid, &vj)).unwrap();
        assert_eq!(added["ok"], true);

        let items: Value = serde_json::from_str(&get_playlist_videos(pid)).unwrap();
        assert_eq!(items["data"].as_array().unwrap().len(), 1);

        let note: Value = serde_json::from_str(&add_note(&vj, 42.0, "Chorus hook")).unwrap();
        let nid = note["data"]["id"].as_i64().unwrap();
        let notes: Value = serde_json::from_str(&get_notes("dQw4w9WgXcQ")).unwrap();
        assert!(
            notes["data"]
                .as_array()
                .unwrap()
                .iter()
                .any(|n| n["id"] == nid)
        );
        delete_note(nid);
    }

    #[test]
    fn all_mobile_i18n_keys_resolve_to_translations() {
        for &key in super::MOBILE_I18N_KEYS {
            let en = i18n::t_for("en", key);
            assert_ne!(en, key, "Missing English translation for mobile key {key}");
            assert!(
                !i18n::t_for("id", key).is_empty(),
                "Empty Indonesian translation for {key}"
            );
        }
    }

    #[test]
    fn kotlin_tr_keys_exist_in_mobile_i18n_bundle() {
        let kotlin_root = std::path::Path::new(env!("CARGO_MANIFEST_DIR"))
            .join("../../mobile/android/app/src/main/java");
        fn collect_kt(dir: &std::path::Path, out: &mut Vec<std::path::PathBuf>) {
            if let Ok(entries) = std::fs::read_dir(dir) {
                for entry in entries.flatten() {
                    let p = entry.path();
                    if p.is_dir() {
                        collect_kt(&p, out);
                    } else if p.extension().and_then(|e| e.to_str()) == Some("kt") {
                        out.push(p);
                    }
                }
            }
        }
        let mut kt_files = Vec::new();
        collect_kt(&kotlin_root, &mut kt_files);
        assert!(
            !kt_files.is_empty(),
            "Expected Kotlin sources at {kotlin_root:?}"
        );
        let mobile_set: std::collections::HashSet<&str> =
            super::MOBILE_I18N_KEYS.iter().copied().collect();
        let mut missing = Vec::new();
        for path in kt_files {
            let Ok(src) = std::fs::read_to_string(&path) else {
                continue;
            };
            let mut rest = src.as_str();
            while let Some(pos) = rest.find("tr(\"") {
                let prev = rest[..pos].chars().next_back();
                let after = &rest[pos + 4..];
                if !prev.is_some_and(|c| c.is_ascii_alphanumeric() || c == '_')
                    && let Some(end) = after.find('"')
                {
                    let key = &after[..end];
                    if !key.is_empty() && !key.contains('$') && !mobile_set.contains(key) {
                        missing.push(format!("{}:{key}", path.display()));
                    }
                }
                rest = after;
            }
        }
        assert!(
            missing.is_empty(),
            "Kotlin tr(...) keys missing from MOBILE_I18N_KEYS: {missing:?}"
        );
    }

    #[test]
    fn profile_rename_channel_speed_and_extended_patch_work() {
        let _guard = SETTINGS_TEST_LOCK.lock().unwrap_or_else(|e| e.into_inner());
        ensure_test_dir();
        let prev = store::settings_snapshot();
        let created: Value = serde_json::from_str(&create_profile("Gaming", 0xFF0033)).unwrap();
        let pid = created["data"]["id"].as_i64().unwrap();
        let renamed: Value = serde_json::from_str(&rename_profile(pid, "Pro Gaming")).unwrap();
        assert_eq!(renamed["ok"], true);
        let list: Value = serde_json::from_str(&get_profiles()).unwrap();
        assert!(
            list["data"]
                .as_array()
                .unwrap()
                .iter()
                .any(|p| p["id"] == pid && p["name"] == "Pro Gaming")
        );
        delete_profile(pid);

        let spd: Value = serde_json::from_str(&set_channel_speed("UCtestSpd1", 1.75)).unwrap();
        assert_eq!(spd["data"], 1.75);
        let got: Value = serde_json::from_str(&get_channel_speed("UCtestSpd1")).unwrap();
        assert_eq!(got["data"], 1.75);
        let cleared: Value = serde_json::from_str(&set_channel_speed("UCtestSpd1", 0.0)).unwrap();
        assert!(cleared["data"].is_null());

        let patched: Value = serde_json::from_str(&update_settings_patch(
            r#"{"dearrow_thumbnails":true,"default_speed":1.25,"seek_step":15.0,"hide_related":true,"caption_size":140,"sb_actions":{"sponsor":"ask"}}"#,
        ))
        .unwrap();
        assert_eq!(patched["ok"], true);
        assert_eq!(patched["data"]["dearrow_thumbnails"], true);
        assert_eq!(patched["data"]["hide_related"], true);
        assert_eq!(patched["data"]["caption_size"], 140);
        assert_eq!(patched["data"]["sb_actions"]["sponsor"], "ask");
        store::update_settings(|s| *s = prev.as_ref().clone());
    }

    #[test]
    fn partial_video_item_and_watched_filter_and_caption_scale_work() {
        let _guard = SETTINGS_TEST_LOCK.lock().unwrap_or_else(|e| e.into_inner());
        ensure_test_dir();
        // Simulates Kotlin Json(encodeDefaults = false) omitting default booleans
        let minimal_json = r#"{"id":"partVid1234","title":"Partial Video","channel_name":"Chan"}"#;
        let prog: Value =
            serde_json::from_str(&record_progress(minimal_json, 95.0, 100.0)).unwrap();
        assert_eq!(prog["ok"], true);
        let note: Value =
            serde_json::from_str(&add_note(minimal_json, 12.0, "Check point")).unwrap();
        assert_eq!(note["ok"], true);
        let nid = note["data"]["id"].as_i64().unwrap();
        delete_note(nid);

        assert_eq!(
            super::core_pts_to_android_pct(super::android_pct_to_core_pts(100)),
            100
        );
        assert_eq!(
            super::core_pts_to_android_pct(super::android_pct_to_core_pts(140)),
            140
        );

        let mut s = store::settings_snapshot().as_ref().clone();
        s.hide_watched_in_feed = true;
        let watched_vid = wetube_core::api::types::VideoItem {
            id: "partVid1234".into(),
            title: "Partial Video".into(),
            ..Default::default()
        };
        let fresh_vid = wetube_core::api::types::VideoItem {
            id: "freshVid999".into(),
            title: "Fresh".into(),
            ..Default::default()
        };
        let kept = super::filter_feed_videos(vec![watched_vid, fresh_vid], &s);
        assert_eq!(kept.len(), 1);
        assert_eq!(kept[0].id, "freshVid999");

        let pls: Value = serde_json::from_str(&get_playlists()).unwrap();
        assert!(
            pls["data"]
                .as_array()
                .unwrap()
                .iter()
                .any(|p| p["protected"].is_boolean())
        );

        let st: Value = serde_json::from_str(&get_auth_status()).unwrap();
        assert_eq!(st["ok"], true);
        assert!(st["data"]["signed_in"].is_boolean());
        assert!(st["data"]["web_connected"].is_boolean());

        let cw: Value = serde_json::from_str(&get_continue_watching(8)).unwrap();
        assert_eq!(cw["ok"], true);
        assert!(cw["data"].is_array());
        let bad_web: Value = serde_json::from_str(&web_connect_cookies("PREF=tz=UTC")).unwrap();
        assert_eq!(bad_web["ok"], false);
    }

    #[test]
    fn wave12_and_wave13_ffi_guards_and_new_endpoints_work() {
        let _guard = SETTINGS_TEST_LOCK.lock().unwrap_or_else(|e| e.into_inner());
        ensure_test_dir();

        // get_home_feed invalid index
        let bad_tab: Value = serde_json::from_str(&get_home_feed(-2, None)).unwrap();
        assert_eq!(bad_tab["ok"], false);

        // explore_continue advances past failing/empty inner token without looping on idx=0
        let last_idx = wetube_core::api::innertube::EXPLORE.len();
        let exp_done: Value = serde_json::from_str(&super::explore_continue(
            last_idx,
            "tok",
            &store::settings_snapshot(),
        ))
        .unwrap();
        assert_eq!(exp_done["ok"], true);
        assert!(exp_done["data"]["continuation"].is_null());

        // auth_poll_login / auth_send_live_chat / auth_sync_now signed-out guards
        let empty_dc: Value = serde_json::from_str(&auth_poll_login(
            "",
            "CODE",
            "https://www.google.com/device",
            5,
            600,
        ))
        .unwrap();
        assert_eq!(empty_dc["ok"], false);

        let too_long_chat = "x".repeat(201);
        let long_chat: Value =
            serde_json::from_str(&auth_send_live_chat("UC1", "vid1", &too_long_chat)).unwrap();
        assert_eq!(long_chat["ok"], false);
        let signed_out_chat: Value =
            serde_json::from_str(&auth_send_live_chat("UC1", "vid1", "hello")).unwrap();
        assert_eq!(signed_out_chat["ok"], false);
        let signed_out_sync: Value = serde_json::from_str(&auth_sync_now()).unwrap();
        assert_eq!(signed_out_sync["ok"], false);

        // web_report_watch input validation
        let empty_vid_rw: Value =
            serde_json::from_str(&web_report_watch("start", "", 0.0, 100.0, true)).unwrap();
        assert_eq!(empty_vid_rw["ok"], false);
        let bad_ev: Value = serde_json::from_str(&web_report_watch(
            "invalid",
            "dQw4w9WgXcQ",
            f64::NAN,
            f64::INFINITY,
            true,
        ))
        .unwrap();
        assert_eq!(bad_ev["ok"], false);
        let ok_progress: Value = serde_json::from_str(&web_report_watch(
            "progress",
            "dQw4w9WgXcQ",
            f64::NAN,
            f64::INFINITY,
            false,
        ))
        .unwrap();
        assert_eq!(ok_progress["ok"], true);

        // New cache / URL / related FFI endpoints
        let fc: Value = serde_json::from_str(&clear_feed_cache()).unwrap();
        assert_eq!(fc["ok"], true);
        let sc: Value = serde_json::from_str(&clear_stream_cache()).unwrap();
        assert_eq!(sc["ok"], true);
        let pf: Value = serde_json::from_str(&prefetch_video("")).unwrap();
        assert_eq!(pf["ok"], false);
        let sv: Value = serde_json::from_str(&sponsor_viewed("")).unwrap();
        assert_eq!(sv["ok"], false);
        let pl_empty: Value = serde_json::from_str(&get_online_playlist_more("")).unwrap();
        assert_eq!(pl_empty["ok"], true);
        let rel_empty: Value = serde_json::from_str(&get_related_more("")).unwrap();
        assert_eq!(rel_empty["ok"], true);
        let resolved: Value = serde_json::from_str(&resolve_youtube_url(
            "https://www.youtube.com/playlist?list=PLtest123",
        ))
        .unwrap();
        assert_eq!(resolved["ok"], true);
        assert_eq!(resolved["data"]["kind"], "playlist");
        assert_eq!(resolved["data"]["id"], "PLtest123");

        // dismiss_continue_watching preserves progress for insights
        let vid_json = r#"{"id":"cwFfiTest01","title":"FFI CW","channel_name":"Chan"}"#;
        let _ = record_progress(vid_json, 120.0, 600.0);
        let before_insights: Value = serde_json::from_str(&get_watch_insights()).unwrap();
        assert!(before_insights["data"]["daily_activity"].is_array());
        let dis: Value = serde_json::from_str(&dismiss_continue_watching("cwFfiTest01")).unwrap();
        assert_eq!(dis["ok"], true);
        let cw_after: Value = serde_json::from_str(&get_continue_watching(24)).unwrap();
        assert!(
            !cw_after["data"]
                .as_array()
                .unwrap()
                .iter()
                .any(|x| x["video"]["id"] == "cwFfiTest01")
        );
        let _ = remove_history_item("cwFfiTest01");
        store::continue_watching_undismiss("cwFfiTest01");

        // Wave 14 guards & offline store endpoints.
        let sv_bad: Value = serde_json::from_str(&sponsor_vote("  ", true)).unwrap();
        assert_eq!(sv_bad["ok"], false);
        let stats: Value = serde_json::from_str(&get_sponsor_stats()).unwrap();
        assert_eq!(stats["ok"], true);
        assert_eq!(stats["data"]["configured"], false);
        let diag: Value = serde_json::from_str(&get_diagnostic_report()).unwrap();
        assert_eq!(diag["ok"], true);
        assert!(diag["data"].as_str().unwrap_or("").len() > 20);
        let dedup_res: Value = serde_json::from_str(&dedup_playlist(0)).unwrap();
        assert_eq!(dedup_res["ok"], true);
        assert_eq!(dedup_res["data"]["removed"], 0);
    }

    #[test]
    fn rejects_empty_ids_and_roundtrips_parity_settings() {
        let _guard = SETTINGS_TEST_LOCK.lock().unwrap_or_else(|e| e.into_inner());
        ensure_test_dir();

        let empty_prog: Value = serde_json::from_str(&record_progress("{}", 10.0, 100.0)).unwrap();
        assert_eq!(empty_prog["ok"], false);
        let empty_pl: Value = serde_json::from_str(&add_to_playlist(1, "{}")).unwrap();
        assert_eq!(empty_pl["ok"], false);
        let empty_note: Value = serde_json::from_str(&add_note("{}", 5.0, "hi")).unwrap();
        assert_eq!(empty_note["ok"], false);
        let empty_save: Value = serde_json::from_str(&toggle_save_playlist("{}")).unwrap();
        assert_eq!(empty_save["ok"], false);
        let flush_res: Value =
            serde_json::from_str(&web_report_watch("flush_stop", "", 0.0, 0.0, false)).unwrap();
        assert_eq!(flush_res["ok"], true);

        let prev = store::settings_snapshot();
        let patch = serde_json::json!({
            "autoplay_next": false,
            "hide_upcoming": true,
            "search_history_enabled": false,
            "sb_min_duration": 3.5,
            "sb_notify": false,
            "controls_hide_ms": 5000,
            "exit_fullscreen_at_end": false,
            "original_audio": false
        })
        .to_string();
        let updated: Value = serde_json::from_str(&update_settings_patch(&patch)).unwrap();
        assert_eq!(updated["ok"], true);
        assert_eq!(updated["data"]["autoplay_next"], false);
        assert_eq!(updated["data"]["hide_upcoming"], true);
        assert_eq!(updated["data"]["search_history_enabled"], false);
        assert_eq!(updated["data"]["sb_min_duration"], 3.5);
        assert_eq!(updated["data"]["sb_notify"], false);
        assert_eq!(updated["data"]["controls_hide_ms"], 5000);
        assert_eq!(updated["data"]["exit_fullscreen_at_end"], false);
        assert_eq!(updated["data"]["original_audio"], false);

        store::update_settings(|s| *s = prev.as_ref().clone());
    }

    #[test]
    fn home_categories_include_hype_and_detailed_suggestions_mark_history() {
        let _guard = SETTINGS_TEST_LOCK.lock().unwrap_or_else(|e| e.into_inner());
        ensure_test_dir();

        let cats: Value = serde_json::from_str(&get_home_categories()).unwrap();
        assert_eq!(cats["ok"], true);
        let arr = cats["data"].as_array().unwrap();
        assert!(arr.iter().any(|c| c["title"] == "Hype"));

        let q = "uniq_karaoke_hist_query";
        store::search_history_add(q);
        let detailed: Value = serde_json::from_str(&get_suggestions_detailed("")).unwrap();
        assert_eq!(detailed["ok"], true);
        let items = detailed["data"].as_array().unwrap();
        assert!(
            items
                .iter()
                .any(|item| item["text"] == q && item["is_history"] == true)
        );
        let _ = remove_search_history(q);
    }
}
