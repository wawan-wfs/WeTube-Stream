//! Application shell: routing, top bar, sidebar, overlays, keyboard shortcuts.
use super::app_helpers::{
    MAX_TABS, MINI_MAX_W, MINI_MIN_W, clamp_mini, collect_all_page_ids, deserialize_session_tabs,
    filter_command_indices, menu_nav_index, pop_closed_tab, push_closed_tab,
    serialize_session_tabs, strip_download_section,
};
use super::pages::*;
use super::*;
use crate::api::innertube;
use crate::api::types::{Item, VideoItem};
use crate::player::controller::{Player, PlayerEvent, player};
use crate::player::view::PlayerView;
use crate::store;
use gpui_kit::component::input::{Input, InputEvent, InputState};
use std::collections::VecDeque;

// ───────────────────────── routes ─────────────────────────

#[derive(Clone, Debug, PartialEq)]
pub enum Route {
    Home,
    Explore(usize),
    Shorts(Option<String>),
    Subscriptions,
    Channels,
    History,
    Library,
    LocalPlaylist(i64),
    Playlist(String),
    Search(String),
    Channel(String),
    Watch {
        id: String,
        playlist: Option<String>,
        start: Option<f64>,
    },
    Settings,
    Downloads,
}

impl Route {
    fn title(&self) -> String {
        match self {
            Route::Home => crate::i18n::t("nav.home").into(),
            Route::Explore(i) => innertube::EXPLORE
                .get(*i)
                .map(|e| e.0.to_string())
                .unwrap_or_default(),
            Route::Shorts(_) => crate::i18n::t("nav.shorts").into(),
            Route::Subscriptions => crate::i18n::t("nav.subscriptions").into(),
            Route::Channels => crate::i18n::t("nav.channels").into(),
            Route::History => crate::i18n::t("nav.history").into(),
            Route::Library => crate::i18n::t("nav.playlists").into(),
            Route::LocalPlaylist(_) | Route::Playlist(_) => crate::i18n::t("nav.playlist").into(),
            Route::Search(q) => q.clone(),
            Route::Channel(_) => crate::i18n::t("nav.channel").into(),
            Route::Watch { .. } => crate::i18n::t("nav.watch").into(),
            Route::Settings => crate::i18n::t("nav.settings").into(),
            Route::Downloads => crate::i18n::t("nav.downloads").into(),
        }
    }
}

#[derive(Clone, Copy, Default)]
pub struct UiState {
    pub theater: bool,
    pub fullscreen: bool,
    pub zen: bool,
    pub sidebar_open: bool,
    pub content_width: Pixels,
    pub viewport: Size<Pixels>,
}
impl Global for UiState {}

pub struct AppHandle(pub WeakEntity<AppView>);
impl Global for AppHandle {}

/// The page a YouTube (or `streamtube:`) link opens, if it's one we understand.
pub fn route_from_link(arg: &str) -> Option<Route> {
    let arg = crate::links::normalize(arg);
    let search_arg = arg
        .contains("/results?")
        .then(|| {
            arg.split(['?', '&'])
                .find_map(|kv| kv.strip_prefix("search_query="))
        })
        .flatten()
        .map(|q| crate::api::http::urldecode(&q.replace('+', " ")))
        .filter(|q| !q.trim().is_empty());
    let param = |key: &str| {
        arg.split(['?', '&', '#'])
            .skip(1)
            .find_map(|kv| kv.strip_prefix(key).and_then(|v| v.strip_prefix('=')))
            .map(str::to_string)
    };
    search_arg.map(Route::Search).or_else(|| {
        innertube::parse_youtube_url(&arg).map(|r| match r {
            // a shared position (t=90, t=1m30s) and the playlist it's played from
            innertube::ResolvedUrl::Video(id) => Route::Watch {
                id,
                playlist: param("list").filter(|l| !l.is_empty()),
                start: param("t")
                    .or_else(|| param("start"))
                    .and_then(|t| parse_link_time(&t))
                    .filter(|t| *t > 0.0),
            },
            innertube::ResolvedUrl::Channel(id) => Route::Channel(id),
            innertube::ResolvedUrl::Playlist(id) => Route::Playlist(id),
        })
    })
}

/// "90", "90s", "1m30s" or "1h2m3s" in seconds.
fn parse_link_time(t: &str) -> Option<f64> {
    if let Ok(s) = t.trim_end_matches('s').parse::<f64>() {
        return Some(s);
    }
    let (mut total, mut num) = (0.0, String::new());
    for c in t.chars() {
        if c.is_ascii_digit() || c == '.' {
            num.push(c);
        } else {
            let n: f64 = num.parse().ok()?;
            num.clear();
            total += n * match c {
                'h' => 3600.0,
                'm' => 60.0,
                's' => 1.0,
                _ => return None,
            };
        }
    }
    (num.is_empty()).then_some(total)
}

#[cfg(test)]
mod link_tests {
    use super::{Route, parse_link_time, route_from_link};

    #[test]
    fn links_keep_time_and_playlist() {
        let r = route_from_link(
            "streamtube://open?url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3DdQw4w9WgXcQ%26t%3D1m30s%26list%3DPL123",
        );
        assert!(
            matches!(r, Some(Route::Watch { ref id, playlist: Some(ref l), start: Some(s) }) if id == "dQw4w9WgXcQ" && l == "PL123" && s == 90.0),
            "{r:?}"
        );
        let r = route_from_link("https://youtu.be/dQw4w9WgXcQ?t=42");
        assert!(
            matches!(r, Some(Route::Watch { start: Some(s), playlist: None, .. }) if s == 42.0),
            "{r:?}"
        );
        let r = route_from_link("https://www.youtube.com/watch?v=dQw4w9WgXcQ");
        assert!(
            matches!(
                r,
                Some(Route::Watch {
                    start: None,
                    playlist: None,
                    ..
                })
            ),
            "{r:?}"
        );
        assert_eq!(parse_link_time("1h2m3s"), Some(3723.0));
        assert_eq!(parse_link_time("abc"), None);
    }
}

pub fn navigate(route: Route, window: &mut Window, cx: &mut App) {
    // Ctrl+click (Cmd+click) on any card or link opens it in a new tab, like a browser
    if window.modifiers().secondary(cx) {
        open_in_new_tab(route, false, window, cx);
        return;
    }
    navigate_direct(route, window, cx);
}

/// Navigates unconditionally without honoring modifier keys (used by autoplay and Remote Cast).
pub fn navigate_direct(route: Route, window: &mut Window, cx: &mut App) {
    if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
        app.update(cx, |a, cx| a.go(route, window, cx));
    }
}

pub fn is_shorts_active(cx: &App) -> bool {
    cx.try_global::<AppHandle>()
        .and_then(|h| h.0.upgrade())
        .map(|app| matches!(app.read(cx).route, Route::Shorts(_)))
        .unwrap_or(false)
}

pub fn is_watch_active(cx: &App) -> bool {
    cx.try_global::<AppHandle>()
        .and_then(|h| h.0.upgrade())
        .is_some_and(|app| matches!(app.read(cx).route, Route::Watch { .. }))
}

fn play_autoplay_candidate(v: crate::api::types::VideoItem, cx: &mut App) {
    if is_watch_active(cx)
        && let Some(w) = main_window(cx)
    {
        let next_id = v.id.clone();
        let _ = w.update(cx, |_, window, cx| {
            navigate_direct(
                Route::Watch {
                    id: next_id,
                    playlist: None,
                    start: None,
                },
                window,
                cx,
            );
        });
    } else {
        player(cx).update(cx, |p, cx| p.play(v, None, cx));
    }
}

/// Returns the main desktop window handle (excluding PiP), even when unfocused or minimized.
pub fn main_window(cx: &App) -> Option<AnyWindowHandle> {
    let pip = crate::ui::pip::handle(cx);
    cx.windows().into_iter().find(|w| Some(*w) != pip)
}

/// Opens a page in a new tab, in the background unless `switch` is set.
pub fn open_in_new_tab(route: Route, switch: bool, window: &mut Window, cx: &mut App) {
    if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
        app.update(cx, |a, cx| a.new_tab(route, switch, window, cx));
    }
}

pub fn handle_deep_link(arg: &str, window: &mut Window, cx: &mut App) {
    match crate::links::parse_action(arg) {
        crate::links::DeepLinkAction::Open(url) => {
            if let Some(route) = route_from_link(&url) {
                navigate_direct(route, window, cx);
            }
        }
        crate::links::DeepLinkAction::Queue(id) => {
            let v = VideoItem {
                id: id.clone(),
                title: id,
                ..Default::default()
            };
            crate::player::controller::enqueue(v, cx);
            toast(cx, crate::i18n::t("cards.add_queue"));
        }
        crate::links::DeepLinkAction::Pip(id) => {
            navigate_direct(
                Route::Watch {
                    id,
                    playlist: None,
                    start: None,
                },
                window,
                cx,
            );
            crate::ui::pip::open(cx);
        }
        crate::links::DeepLinkAction::Audio(id) => {
            store::update_settings(|s| s.audio_only = true);
            player(cx).update(cx, |p, _| p.audio_only = true);
            navigate_direct(
                Route::Watch {
                    id,
                    playlist: None,
                    start: None,
                },
                window,
                cx,
            );
        }
        crate::links::DeepLinkAction::Search(q) => {
            navigate_direct(Route::Search(q), window, cx);
        }
        crate::links::DeepLinkAction::Clip { id, a, b } => {
            let v = VideoItem {
                id: id.clone(),
                title: id,
                ..Default::default()
            };
            crate::downloads::start_clip(v, a, b, None, cx);
        }
    }
}

#[allow(dead_code)]
pub fn go_back(window: &mut Window, cx: &mut App) {
    if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
        app.update(cx, |a, cx| a.back(window, cx));
    }
}

/// Leaves the watch page while keeping playback (mini player).
pub fn go_back_keep_playing(window: &mut Window, cx: &mut App) {
    if cx.global::<UiState>().fullscreen {
        toggle_fullscreen(window, cx);
    }
    if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
        app.update(cx, |a, cx| {
            if a.history.is_empty() {
                a.go(Route::Home, window, cx);
            } else {
                a.back(window, cx);
            }
        });
    }
}

pub fn toggle_fullscreen(window: &mut Window, cx: &mut App) {
    let next = !window.is_fullscreen();
    window.toggle_fullscreen();
    let ui = cx.global_mut::<UiState>();
    ui.fullscreen = next;
    refresh_all_pages(cx);
}

/// Called by the player when the queue advances so the watch page follows.
pub fn sync_watch_route(id: String, cx: &mut App) {
    if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
        app.update(cx, |a, cx| {
            if let Route::Watch { .. } = a.route {
                a.pending_watch_sync = Some(id);
                cx.notify();
            }
        });
    }
}

pub fn has_autoplay_next(cx: &App) -> bool {
    cx.try_global::<AutoplayNext>()
        .map(|a| a.0.is_some())
        .unwrap_or(false)
}

/// The video the watch page proposes to autoplay next (first related).
#[derive(Default)]
pub struct AutoplayNext(pub Option<VideoItem>);
impl Global for AutoplayNext {}

const MAX_AUTOPLAY_HISTORY: usize = 12;

/// Recent video IDs played in this session to prevent autoplay A <-> B ping-pong loops.
#[derive(Default)]
pub struct AutoplayHistory(pub VecDeque<String>);
impl Global for AutoplayHistory {}

pub fn record_autoplay_history(id: &str, cx: &mut App) {
    if id.is_empty() {
        return;
    }
    let hist = cx.default_global::<AutoplayHistory>();
    hist.0.retain(|x| x != id);
    hist.0.push_back(id.to_string());
    while hist.0.len() > MAX_AUTOPLAY_HISTORY {
        hist.0.pop_front();
    }
}

pub fn recent_autoplay_ids(cx: &App) -> VecDeque<String> {
    cx.try_global::<AutoplayHistory>()
        .map(|h| h.0.clone())
        .unwrap_or_default()
}

pub fn select_autoplay_next(
    related: &[Item],
    current_id: &str,
    recent_ids: &VecDeque<String>,
    settings: &store::Settings,
) -> Option<VideoItem> {
    let mut fallback: Option<VideoItem> = None;
    for item in related {
        let Some(v) = item.as_video() else { continue };
        if v.is_short
            || v.is_live
            || v.id.is_empty()
            || v.id == current_id
            || store::is_filtered(v, settings)
        {
            continue;
        }
        if fallback.is_none() {
            fallback = Some(v.clone());
        }
        if !recent_ids.iter().any(|r| r == &v.id) {
            return Some(v.clone());
        }
    }
    fallback
}

pub fn play_next(window: &mut Window, cx: &mut App) {
    let p = player(cx);
    let (pos, len, cur_id) = {
        let pl = p.read(cx);
        (
            pl.queue_pos,
            pl.queue.len(),
            pl.video.as_ref().map(|v| v.id.clone()),
        )
    };
    if let Some(i) = pos.filter(|i| i + 1 < len) {
        p.update(cx, |p, cx| p.play_queue_index(i + 1, cx));
        return;
    }
    p.update(cx, |p, _| {
        p.queue.clear();
        p.queue_pos = None;
    });
    if let Some(v) = cx.default_global::<AutoplayNext>().0.clone() {
        navigate_direct(
            Route::Watch {
                id: v.id,
                playlist: None,
                start: None,
            },
            window,
            cx,
        );
        return;
    }
    if let Some(cid) = cur_id.filter(|id| !id.starts_with("local:")) {
        let recent = recent_autoplay_ids(cx);
        cx.spawn(async move |cx| {
            let watch_res = blocking(move || innertube::watch_next(&cid, None)).await;
            cx.update(|cx| {
                let s = store::settings_snapshot();
                let cur_now = player(cx)
                    .read(cx)
                    .video
                    .as_ref()
                    .map(|v| v.id.clone())
                    .unwrap_or_default();
                let cand = watch_res
                    .ok()
                    .and_then(|w| select_autoplay_next(&w.related, &cur_now, &recent, &s));
                if let Some(v) = cand
                    && let Some(w) = main_window(cx)
                {
                    let _ = w.update(cx, |_, window, cx| {
                        navigate_direct(
                            Route::Watch {
                                id: v.id,
                                playlist: None,
                                start: None,
                            },
                            window,
                            cx,
                        );
                    });
                }
            });
        })
        .detach();
    }
}

// ───────────────────────── menus & dialogs ─────────────────────────

type UiCallback = Arc<dyn Fn(&mut Window, &mut App)>;
type TextSubmitCallback = Arc<dyn Fn(String, &mut Window, &mut App)>;
type PaletteAction = Arc<dyn Fn(&mut AppView, &mut Window, &mut Context<AppView>)>;

#[derive(Clone)]
pub struct MenuItem {
    pub icon: &'static str,
    pub label: SharedString,
    pub action: UiCallback,
    pub selected: Option<bool>,
}

impl MenuItem {
    pub fn new(
        icon: &'static str,
        label: impl Into<SharedString>,
        f: impl Fn(&mut Window, &mut App) + 'static,
    ) -> Self {
        Self {
            icon,
            label: label.into(),
            action: Arc::new(f),
            selected: None,
        }
    }

    pub fn selected(mut self, selected: bool) -> Self {
        self.selected = Some(selected);
        self
    }
}

#[derive(Clone, Default)]
pub struct OpenMenu {
    items: Option<(Point<Pixels>, Vec<MenuItem>)>,
    focus: Vec<FocusHandle>,
    previous_focus: Option<FocusHandle>,
    scroll: ScrollHandle,
}
impl Global for OpenMenu {}

fn menu_initial_index(items: &[MenuItem]) -> usize {
    items
        .iter()
        .position(|item| item.selected == Some(true))
        .unwrap_or(0)
}

pub fn open_menu(pos: Point<Pixels>, items: Vec<MenuItem>, window: &mut Window, cx: &mut App) {
    if items.is_empty() {
        return;
    }
    let focus: Vec<_> = items.iter().map(|_| cx.focus_handle()).collect();
    let initial = menu_initial_index(&items);
    let previous_focus = window.focused(cx);
    let scroll = ScrollHandle::new();
    let scroll_init = scroll.clone();
    window.focus(&focus[initial], cx);
    cx.set_global(OpenMenu {
        items: Some((pos, items)),
        focus,
        previous_focus,
        scroll,
    });
    // Scroll after frame 1 lays out the menu and populates ScrollHandleState.
    window.on_next_frame(move |window, _| {
        scroll_init.scroll_to_item(initial);
        window.refresh();
    });
    cx.refresh_windows();
}

fn close_menu(restore_focus: bool, window: &mut Window, cx: &mut App) {
    let previous = cx.global::<OpenMenu>().previous_focus.clone();
    cx.set_global(OpenMenu::default());
    if restore_focus && let Some(focus) = previous {
        window.focus(&focus, cx);
    }
    cx.refresh_windows();
}

pub enum Dialog {
    SignIn,
    /// signing in to youtube.com in a browser, so watches reach the account
    WebSignIn,
    SaveToPlaylist(VideoItem),
    TextPrompt {
        title: String,
        placeholder: String,
        submit: String,
        on_submit: TextSubmitCallback,
    },
    Confirm {
        title: String,
        body: String,
        confirm: String,
        on_confirm: UiCallback,
    },
    /// a newer version is on GitHub
    Update,
    CommandPalette,
    Shortcuts,
    RemoteCast,
}

pub fn open_remote_cast(cx: &mut App) {
    if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
        app.update(cx, |a, cx| {
            a.dialog = Some(Dialog::RemoteCast);
            cx.notify();
        });
    }
}

struct PaletteCommand {
    icon: &'static str,
    title: String,
    category: &'static str,
    shortcut: Option<&'static str>,
    action: PaletteAction,
}

/// Pulls the account's watch history (videos watched on other devices, with resume
/// positions) into the local history, then refreshes progress bars.
pub fn sync_account_history(cx: &mut App) {
    if !crate::api::auth::signed_in() || !store::settings_snapshot().history_enabled {
        return;
    }
    cx.spawn(async move |cx| {
        let res = blocking(|| {
            let _ = crate::api::auth::sync_search_history();
            crate::api::auth::sync_history(3)
        })
        .await;
        if res.is_ok() {
            cx.update(|cx| {
                cx.set_global(crate::ui::cards::Watched(store::progress_map()));
                cx.refresh_windows();
            });
        }
    })
    .detach();
}

/// State of the TV device-code sign-in shown in the sign-in dialog.
#[derive(Default)]
pub struct LoginFlow {
    code: Option<crate::api::auth::DeviceCode>,
    error: Option<String>,
    attempt: u64,
}

/// State of the browser sign-in dialog.
#[derive(Default)]
pub struct WebLoginFlow {
    error: Option<String>,
    browser: Option<String>,
    cancel: Option<Arc<std::sync::atomic::AtomicBool>>,
    attempt: u64,
}

pub fn open_web_sign_in(cx: &mut App) {
    if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
        app.update(cx, |a, cx| a.start_web_sign_in(cx));
    }
}

/// Connects the browser session from a cookies.txt file the user picks.
pub fn import_web_cookies(cx: &mut App) {
    let rx = cx.prompt_for_paths(PathPromptOptions {
        files: true,
        directories: false,
        multiple: false,
        prompt: Some("Use cookies".into()),
    });
    cx.spawn(async move |cx| {
        let Ok(Ok(Some(paths))) = rx.await else {
            return;
        };
        let Some(path) = paths.into_iter().next() else {
            return;
        };
        let res = blocking(move || crate::api::web::import_cookies_txt(&path)).await;
        cx.update(|cx| {
            if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
                app.update(cx, |a, cx| {
                    if matches!(a.dialog, Some(Dialog::WebSignIn)) {
                        if let Some(c) = a.web_login.cancel.take() {
                            c.store(true, std::sync::atomic::Ordering::Relaxed);
                        }
                        a.dialog = None;
                    }
                    cx.notify();
                });
            }
            match res {
                Ok(name) => toast(
                    cx,
                    format!(
                        "Connected as {name}. What you watch now shows in your YouTube history."
                    ),
                ),
                Err(e) => toast(cx, crate::ui::friendly_error(&format!("{e:#}"))),
            }
            if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
                app.update(cx, |a, cx| {
                    a.reload_page = true;
                    cx.notify();
                });
            }
            refresh_all_pages(cx);
        });
    })
    .detach();
}

pub fn disconnect_web(cx: &mut App) {
    crate::api::web::disconnect();
    toast(cx, "Browser sign-in disconnected");
    if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
        app.update(cx, |a, cx| {
            a.reload_page = true;
            cx.notify();
        });
    }
    refresh_all_pages(cx);
}

pub fn sync_full_account(cx: &mut App) {
    if !crate::api::auth::signed_in() {
        return;
    }
    cx.spawn(async move |cx| {
        let s = store::settings_snapshot();
        let res = blocking(move || {
            let subs = crate::api::auth::sync_subscriptions()?;
            let searches = if s.search_history_enabled {
                crate::api::auth::sync_search_history().unwrap_or(0)
            } else {
                0
            };
            let hist = if s.history_enabled {
                crate::api::auth::sync_history(3).unwrap_or(0)
            } else {
                0
            };
            Ok::<_, anyhow::Error>((subs, hist, searches))
        })
        .await;
        cx.update(|cx| {
            match res {
                Ok((subs, hist, searches)) => {
                    toast(
                        cx,
                        format!(
                            "{}: +{subs} subs, +{hist} history, +{searches} searches",
                            crate::i18n::t("mobile.sync_now")
                        ),
                    );
                    if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
                        app.update(cx, |a, cx| {
                            a.reload_page = true;
                            cx.notify();
                        });
                    }
                }
                Err(e) => toast(cx, crate::ui::friendly_error(&e.to_string())),
            }
            cx.refresh_windows();
        });
    })
    .detach();
}

pub fn open_sign_in(_window: &mut Window, cx: &mut App) {
    if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
        app.update(cx, |a, cx| a.start_sign_in(cx));
    }
}

pub fn sign_out(cx: &mut App) {
    crate::api::auth::sign_out();
    toast(cx, "Signed out");
    if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
        app.update(cx, |a, cx| {
            a.reload_page = true;
            cx.notify();
        });
    }
}

pub fn open_save_dialog(v: VideoItem, window: &mut Window, cx: &mut App) {
    open_dialog(Dialog::SaveToPlaylist(v), window, cx);
}

pub fn open_dialog(d: Dialog, window: &mut Window, cx: &mut App) {
    if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
        app.update(cx, |a, cx| {
            if let Dialog::TextPrompt { placeholder, .. } = &d {
                let ph = placeholder.clone();
                a.dialog_input = cx.new(|cx| InputState::new(window, cx).placeholder(ph));
                a.dialog_sub = AppView::subscribe_dialog_input(&a.dialog_input, window, cx);
                let fh = a.dialog_input.read(cx).focus_handle(cx);
                window.focus(&fh, cx);
            } else {
                a.dialog_input
                    .update(cx, |i, cx| i.set_value("", window, cx));
            }
            a.dialog = Some(d);
            cx.notify();
        });
    }
}

pub fn prompt_text(
    title: &str,
    placeholder: &str,
    window: &mut Window,
    cx: &mut App,
    f: impl Fn(String, &mut Window, &mut App) + 'static,
) {
    prompt_text_with(title, placeholder, "Create", window, cx, f);
}

pub fn prompt_text_with(
    title: &str,
    placeholder: &str,
    submit: &str,
    window: &mut Window,
    cx: &mut App,
    f: impl Fn(String, &mut Window, &mut App) + 'static,
) {
    open_dialog(
        Dialog::TextPrompt {
            title: title.into(),
            placeholder: placeholder.into(),
            submit: submit.into(),
            on_submit: Arc::new(f),
        },
        window,
        cx,
    );
}

pub fn confirm(
    title: &str,
    body: &str,
    confirm: &str,
    window: &mut Window,
    cx: &mut App,
    f: impl Fn(&mut Window, &mut App) + 'static,
) {
    open_dialog(
        Dialog::Confirm {
            title: title.into(),
            body: body.into(),
            confirm: confirm.into(),
            on_confirm: Arc::new(f),
        },
        window,
        cx,
    );
}

// ───────────────────────── AppView ─────────────────────────

/// A tab that isn't the one shown. The shown tab lives in AppView's own
/// route/page/history fields; switching swaps them with one of these.
#[derive(Clone)]
struct Tab {
    id: u64,
    route: Route,
    pinned: bool,
    /// built the first time the tab is shown, so a video opened in the
    /// background doesn't start playing on its own
    page: Option<AnyView>,
    history: Vec<(Route, AnyView)>,
    forward: Vec<(Route, AnyView)>,
}

pub struct AppView {
    /// every tab in order; the entry at `active_tab` is a placeholder for the
    /// tab shown through the fields below
    tabs: Vec<Tab>,
    active_tab: usize,
    next_tab_id: u64,
    closed_tabs: Vec<Route>,
    pub route: Route,
    /// space is down: released quickly it toggles pause, held it plays at 2x
    space_down: bool,
    page: AnyView,
    pub history: Vec<(Route, AnyView)>,
    forward: Vec<(Route, AnyView)>,
    search: Entity<InputState>,
    search_sub: Subscription,
    last_lang: String,
    suggestions: Vec<String>,
    history_suggestions: Vec<String>,
    show_suggestions: bool,
    suggestion_serial: u64,
    sel_suggestion: Option<usize>,
    mini_view: Entity<PlayerView>,
    /// Mini player placement: distance from the window's right and bottom edges, and width
    mini_geom: (f32, f32, f32),
    mini_drag: Option<MiniDrag>,
    /// the last press on the mini player's title moved it (so its click doesn't open the video)
    mini_dragged: bool,
    main_view: Entity<PlayerView>,
    preview_view: Entity<crate::player::preview::PreviewView>,
    /// bounded cache for every thumbnail and avatar in this window
    images: Entity<crate::ui::image_cache::LruImageCache>,
    had_video: (bool, bool, bool),
    last_bounds_save: std::time::Instant,
    dialog: Option<Dialog>,
    dialog_input: Entity<InputState>,
    dialog_sub: Subscription,
    palette_input: Entity<InputState>,
    palette_sub: Subscription,
    palette_sel: usize,
    focus: FocusHandle,
    pending_watch_sync: Option<String>,
    last_win_fs: bool,
    login: LoginFlow,
    web_login: WebLoginFlow,
    reload_page: bool,
    /// slide-over sidebar on the watch page
    drawer_open: bool,
    /// sidebar subscriptions list: all channels instead of the first few
    subs_expanded: bool,
    /// downloads dropdown under the topbar button
    dl_panel: bool,
    qr_cache: Option<(String, Arc<RenderImage>)>,
    dock_bar_bounds: std::rc::Rc<std::cell::Cell<Bounds<Pixels>>>,
    _subs: Vec<Subscription>,
}

impl AppView {
    pub fn new(window: &mut Window, cx: &mut Context<Self>) -> Self {
        cx.set_global(AppHandle(cx.entity().downgrade()));
        cx.set_global(UiState {
            sidebar_open: true,
            ..Default::default()
        });
        cx.set_global(OpenMenu::default());
        crate::downloads::load_history(cx);
        cx.set_global(AutoplayNext::default());
        cx.set_global(AutoplayHistory::default());
        cx.set_global(crate::ui::cards::Watched(store::progress_map()));
        let search = cx.new(|cx| {
            InputState::new(window, cx).placeholder(crate::i18n::t("topbar.search_placeholder"))
        });
        let dialog_input = cx.new(|cx| InputState::new(window, cx));
        let palette_input = cx.new(|cx| {
            InputState::new(window, cx).placeholder(crate::i18n::t("dlg.palette_placeholder"))
        });
        let mut subs = Vec::new();
        let search_sub = Self::subscribe_search_input(&search, window, cx);
        let dialog_sub = Self::subscribe_dialog_input(&dialog_input, window, cx);
        let palette_sub = Self::subscribe_palette_input(&palette_input, window, cx);
        let p = player(cx);
        // Only re-render the shell when the mini player appears/disappears; the
        // player views re-render themselves for every frame.
        subs.push(cx.observe(&p, |this: &mut Self, p, cx| {
            let r = p.read(cx);
            let cur = (r.video.is_some(), !r.paused, r.muted);
            if cur != this.had_video {
                this.had_video = cur;
                cx.notify();
            }
        }));
        subs.push(
            cx.subscribe(&p, |this: &mut Self, _, ev: &PlayerEvent, cx| {
                if matches!(ev, PlayerEvent::Ended) {
                    this.on_player_ended(cx);
                }
            }),
        );
        subs.push(
            cx.observe_window_bounds(window, |this: &mut Self, window, _| {
                // persist placement at most twice a second while the user drags/resizes
                if this.last_bounds_save.elapsed() > std::time::Duration::from_millis(500) {
                    this.last_bounds_save = std::time::Instant::now();
                    crate::save_window_bounds(window);
                }
            }),
        );
        // "Background play" off: pause when the window is minimized, resume when restored
        // a hold-for-2x can't outlive the window losing focus (the key/button release goes elsewhere)
        subs.push(
            cx.observe_window_activation(window, |this: &mut Self, window, cx| {
                if !window.is_window_active() {
                    this.space_down = false;
                    player(cx).update(cx, |p, cx| {
                        p.end_boost();
                        cx.notify();
                    });
                }
            }),
        );
        subs.push(window.observe_window_visibility({
            let paused_by_us = std::rc::Rc::new(std::cell::Cell::new(false));
            move |vis, window, cx| {
                let pl = player(cx);
                if !vis.is_visible() {
                    if store::settings_snapshot().background_play
                        || crate::ui::pip::handle(cx).is_some()
                        || !window_minimized(window)
                    {
                        return;
                    }
                    if !pl.read(cx).paused && pl.read(cx).video.is_some() {
                        pl.update(cx, |p, cx| {
                            p.set_paused(true);
                            cx.notify();
                        });
                        paused_by_us.set(true);
                    }
                } else if paused_by_us.replace(false) {
                    pl.update(cx, |p, cx| {
                        p.set_paused(false);
                        cx.notify();
                    });
                }
            }
        }));
        subs.push(
            cx.observe_window_appearance(window, |this: &mut Self, window, cx| {
                if store::settings_snapshot().theme == "system" {
                    apply_theme(Some(window), cx);
                    this.notify_all_pages(cx);
                }
            }),
        );
        window.on_window_should_close(cx, |window, _| {
            crate::save_window_bounds(window);
            if cfg!(windows)
                && !crate::os_desktop::is_quitting()
                && store::settings_snapshot().minimize_to_tray
            {
                crate::os_desktop::hide_main_window(window);
                return false;
            }
            true
        });
        let mini_view = cx.new(|cx| PlayerView::new(p.clone(), true, cx));
        let main_view = cx.new(|cx| PlayerView::new(p.clone(), false, cx));
        let preview_view = cx.new(crate::player::preview::PreviewView::new);
        let images = crate::ui::image_cache::init(cx);
        // re-render (to add or drop the preview layer) only when a preview starts or ends
        subs.push(cx.subscribe(
            &crate::player::preview::preview(cx),
            |_, _, _: &crate::player::preview::PreviewEvent, cx| cx.notify(),
        ));
        cx.set_global(crate::ui::slot::PlayerSlot::default());
        // a YouTube link or deep-link action passed on the command line opens directly
        let raw_arg = std::env::args().nth(1).unwrap_or_default();
        let startup_action =
            (!raw_arg.trim().is_empty()).then(|| crate::links::parse_action(&raw_arg));
        let arg_route = match &startup_action {
            Some(crate::links::DeepLinkAction::Open(url)) => route_from_link(url),
            Some(
                crate::links::DeepLinkAction::Pip(id) | crate::links::DeepLinkAction::Audio(id),
            ) => Some(Route::Watch {
                id: id.clone(),
                playlist: None,
                start: None,
            }),
            Some(crate::links::DeepLinkAction::Search(q)) => Some(Route::Search(q.clone())),
            _ => None,
        };
        if matches!(startup_action, Some(crate::links::DeepLinkAction::Audio(_))) {
            store::update_settings(|s| s.audio_only = true);
            player(cx).update(cx, |p, _| p.audio_only = true);
        }
        let fallback_start = match store::settings_snapshot().start_page.as_str() {
            "subscriptions" => Route::Subscriptions,
            "history" => Route::History,
            _ => Route::Home,
        };
        let (tabs, active_tab, start) = if let Some(arg) = arg_route {
            (
                vec![Tab {
                    id: 1,
                    route: arg.clone(),
                    pinned: false,
                    page: None,
                    history: Vec::new(),
                    forward: Vec::new(),
                }],
                0usize,
                arg,
            )
        } else if store::settings_snapshot().restore_tabs {
            if let Some((routes, active)) =
                store::kv_get("session_tabs").and_then(|raw| deserialize_session_tabs(&raw))
            {
                let ts = routes
                    .into_iter()
                    .enumerate()
                    .map(|(i, (r, pinned))| Tab {
                        id: (i + 1) as u64,
                        route: r,
                        pinned,
                        page: None,
                        history: Vec::new(),
                        forward: Vec::new(),
                    })
                    .collect::<Vec<_>>();
                let active_route = ts[active].route.clone();
                (ts, active, active_route)
            } else {
                (
                    vec![Tab {
                        id: 1,
                        route: fallback_start.clone(),
                        pinned: false,
                        page: None,
                        history: Vec::new(),
                        forward: Vec::new(),
                    }],
                    0,
                    fallback_start,
                )
            }
        } else {
            (
                vec![Tab {
                    id: 1,
                    route: fallback_start.clone(),
                    pinned: false,
                    page: None,
                    history: Vec::new(),
                    forward: Vec::new(),
                }],
                0,
                fallback_start,
            )
        };
        let next_tab_id = tabs.len() as u64 + 1;
        crate::perf::mark("app shell");
        let page = build_page(&start, window, cx);
        crate::perf::mark("start page");
        crate::updater::check_on_startup(cx);
        if let Route::Search(q) = &start {
            let q = q.clone();
            search.update(cx, |st, cx| st.set_value(q, window, cx));
        }
        let focus = cx.focus_handle();
        window.focus(&focus, cx);
        // keep the local subscription list (sidebar, local feed) in step with the
        // account: immediately when it's empty, otherwise once a day
        if crate::api::auth::signed_in() {
            sync_account_history(cx);
            let last = store::kv_get("subs_synced_at")
                .and_then(|s| s.parse::<i64>().ok())
                .unwrap_or(0);
            if store::subscriptions().is_empty() || crate::api::json::now() - last > 24 * 3600 {
                cx.spawn(async move |this, cx| {
                    let res = blocking(crate::api::auth::sync_subscriptions).await;
                    if res.is_ok() {
                        store::kv_set("subs_synced_at", &crate::api::json::now().to_string());
                    }
                    let _ = this.update(cx, |_, cx| cx.notify());
                })
                .detach();
            }
        }
        Self {
            tabs,
            active_tab,
            next_tab_id,
            closed_tabs: Vec::new(),
            route: start,
            page,
            history: Vec::new(),
            forward: Vec::new(),
            search,
            search_sub,
            last_lang: store::settings_snapshot().ui_language.clone(),
            suggestions: Vec::new(),
            history_suggestions: Vec::new(),
            show_suggestions: false,
            suggestion_serial: 0,
            sel_suggestion: None,
            mini_view,
            mini_geom: load_mini_geom(),
            mini_drag: None,
            mini_dragged: false,
            main_view,
            preview_view,
            images,
            had_video: (false, false, false),
            last_bounds_save: std::time::Instant::now(),
            dialog: None,
            dialog_input,
            dialog_sub,
            palette_input,
            palette_sub,
            palette_sel: 0,
            focus,
            pending_watch_sync: None,
            last_win_fs: window.is_fullscreen(),
            login: LoginFlow::default(),
            web_login: WebLoginFlow::default(),
            reload_page: false,
            drawer_open: false,
            subs_expanded: false,
            dl_panel: false,
            space_down: false,
            qr_cache: None,
            dock_bar_bounds: std::rc::Rc::new(std::cell::Cell::new(Bounds::default())),
            _subs: subs,
        }
    }

    fn subscribe_search_input(
        input: &Entity<InputState>,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) -> Subscription {
        cx.subscribe_in(
            input,
            window,
            |this: &mut Self, state, ev: &InputEvent, window, cx| match ev {
                InputEvent::PressEnter { .. } => {
                    let q = if let Some(i) = this.sel_suggestion {
                        this.all_suggestions().get(i).cloned().unwrap_or_default()
                    } else {
                        state.read(cx).value().to_string()
                    };
                    this.submit_search(q, window, cx);
                }
                InputEvent::Change => {
                    this.sel_suggestion = None;
                    let q = state.read(cx).value().to_string();
                    this.update_suggestions(q, cx);
                }
                InputEvent::Focus => {
                    this.show_suggestions = true;
                    let q = state.read(cx).value().to_string();
                    this.update_suggestions(q, cx);
                }
                InputEvent::Blur => {
                    // delay so clicks on suggestions register
                    cx.spawn(async move |this, cx| {
                        cx.background_executor()
                            .timer(std::time::Duration::from_millis(200))
                            .await;
                        let _ = this.update(cx, |a, cx| {
                            a.show_suggestions = false;
                            cx.notify();
                        });
                    })
                    .detach();
                }
            },
        )
    }

    fn subscribe_dialog_input(
        input: &Entity<InputState>,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) -> Subscription {
        cx.subscribe_in(
            input,
            window,
            |this: &mut Self, state, ev: &InputEvent, window, cx| {
                if let InputEvent::PressEnter { .. } = ev {
                    let v = state.read(cx).value().to_string();
                    if let Some(Dialog::TextPrompt { on_submit, .. }) = this.dialog.take()
                        && !v.trim().is_empty()
                    {
                        on_submit(v.trim().to_string(), window, cx);
                    }
                    cx.notify();
                }
            },
        )
    }

    fn subscribe_palette_input(
        input: &Entity<InputState>,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) -> Subscription {
        cx.subscribe_in(
            input,
            window,
            |this: &mut Self, _, ev: &InputEvent, window, cx| match ev {
                InputEvent::Change => {
                    this.palette_sel = 0;
                    cx.notify();
                }
                InputEvent::PressEnter { .. } => {
                    this.run_selected_palette_command(window, cx);
                }
                _ => {}
            },
        )
    }

    fn start_sign_in(&mut self, cx: &mut Context<Self>) {
        use crate::api::auth::{self, PollResult};
        use std::time::{Duration, Instant};
        self.login.attempt += 1;
        let attempt = self.login.attempt;
        self.login.code = None;
        self.login.error = None;
        self.dialog = Some(Dialog::SignIn);
        cx.notify();
        cx.spawn(async move |this, cx| {
            let fail = |this: &WeakEntity<Self>, cx: &mut AsyncApp, msg: String| {
                let _ = this.update(cx, |t, cx| {
                    if t.login.attempt == attempt {
                        t.login.error = Some(msg);
                        cx.notify();
                    }
                });
            };
            let dc = match blocking(auth::start_login).await {
                Ok(dc) => dc,
                Err(e) => return fail(&this, cx, crate::ui::friendly_error(&e.to_string())),
            };
            let deadline = Instant::now() + Duration::from_secs(dc.expires_in);
            let mut interval = dc.interval.max(3);
            let _ = this.update(cx, |t, cx| {
                if t.login.attempt == attempt {
                    t.login.code = Some(dc.clone());
                    cx.notify();
                }
            });
            let mut errors = 0;
            loop {
                cx.background_executor()
                    .timer(Duration::from_secs(interval))
                    .await;
                let waiting = this
                    .update(cx, |t, _| {
                        t.login.attempt == attempt && matches!(t.dialog, Some(Dialog::SignIn))
                    })
                    .unwrap_or(false);
                if !waiting {
                    return;
                }
                if Instant::now() > deadline {
                    return fail(&this, cx, "The code expired. Try again.".into());
                }
                let d = dc.clone();
                match blocking(move || auth::poll_login(&d)).await {
                    Ok(PollResult::Pending) => errors = 0,
                    Ok(PollResult::SlowDown) => interval += 2,
                    Ok(PollResult::Done(acc)) => {
                        let _ = this.update(cx, |t, cx| {
                            t.dialog = None;
                            t.login.code = None;
                            t.reload_page = true;
                            toast(cx, format!("Signed in as {}", acc.name));
                            cx.notify();
                        });
                        // bring the account's history and subscriptions to this device
                        cx.update(sync_account_history);
                        let res = blocking(auth::sync_subscriptions).await;
                        let _ = this.update(cx, |t, cx| {
                            if let Ok(n) = res
                                && n > 0
                            {
                                toast(cx, format!("Added {n} subscriptions from your account"));
                                t.reload_page = true;
                                cx.notify();
                            }
                        });
                        return;
                    }
                    Err(e) => {
                        let msg = e.to_string();
                        // network hiccups don't end the sign-in; a refusal from Google does
                        errors += 1;
                        let refused = msg.contains("expired")
                            || msg.contains("cancelled")
                            || msg.contains("failed");
                        if !refused && errors < 4 {
                            continue;
                        }
                        return fail(&this, cx, crate::ui::friendly_error(&msg));
                    }
                }
            }
        })
        .detach();
    }

    fn start_web_sign_in(&mut self, cx: &mut Context<Self>) {
        use std::sync::atomic::{AtomicBool, Ordering};
        if let Some(c) = self.web_login.cancel.take() {
            c.store(true, Ordering::Relaxed);
        }
        self.web_login.attempt += 1;
        let attempt = self.web_login.attempt;
        let cancel = Arc::new(AtomicBool::new(false));
        self.web_login.cancel = Some(cancel.clone());
        self.web_login.error = None;
        self.web_login.browser = crate::api::web::browser_name();
        self.dialog = Some(Dialog::WebSignIn);
        cx.notify();
        // closing the dialog any way at all stops the sign-in and closes the browser
        let watch = cancel.clone();
        cx.spawn(async move |this, cx| {
            loop {
                cx.background_executor()
                    .timer(std::time::Duration::from_millis(700))
                    .await;
                if watch.load(Ordering::Relaxed) {
                    return;
                }
                let open = this
                    .update(cx, |t, _| {
                        t.web_login.attempt == attempt
                            && matches!(t.dialog, Some(Dialog::WebSignIn))
                    })
                    .unwrap_or(false);
                if !open {
                    watch.store(true, Ordering::Relaxed);
                    return;
                }
            }
        })
        .detach();
        cx.spawn(async move |this, cx| {
            let c2 = cancel.clone();
            let res = blocking(move || crate::api::web::browser_sign_in(c2)).await;
            let _ = this.update(cx, |t, cx| {
                if t.web_login.attempt != attempt {
                    return;
                }
                t.web_login.cancel = None;
                match res {
                    Ok(name) => {
                        if matches!(t.dialog, Some(Dialog::WebSignIn)) {
                            t.dialog = None;
                        }
                        t.reload_page = true;
                        toast(cx, format!("Connected as {name}. What you watch now shows in your YouTube history."));
                        refresh_all_pages(cx);
                    }
                    Err(e) => {
                        if !cancel.load(Ordering::Relaxed) {
                            t.web_login.error = Some(crate::ui::friendly_error(&format!("{e:#}")));
                        }
                    }
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn render_web_sign_in(&self, cx: &mut Context<Self>) -> AnyElement {
        let p = pal(cx);
        let browser = self
            .web_login
            .browser
            .clone()
            .unwrap_or_else(|| "browser".into());
        let mut col = div().flex().flex_col().gap_4().child(
            div()
                .flex()
                .items_center()
                .gap_3()
                .child(icon("history").size_6().text_color(p.text))
                .child(
                    div()
                        .text_lg()
                        .font_weight(FontWeight::SEMIBOLD)
                        .text_color(p.text)
                        .child("Connect your YouTube history"),
                ),
        );
        let cookies_link = div()
            .id("wsi-cookies")
            .text_xs()
            .text_color(p.link)
            .cursor_pointer()
            .hover(|s| s.underline())
            .child("Use a cookies.txt file instead")
            .on_click(|_, _, cx| import_web_cookies(cx));
        let cancel =
            pill("wsi-cancel", None, "Cancel", cx).on_click(cx.listener(|this, _, _, cx| {
                if let Some(c) = this.web_login.cancel.take() {
                    c.store(true, std::sync::atomic::Ordering::Relaxed);
                }
                this.dialog = None;
                cx.notify();
            }));
        if let Some(err) = &self.web_login.error {
            col =
                col.child(div().text_sm().text_color(p.text2).child(err.clone()))
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .justify_between()
                            .child(cookies_link)
                            .child(div().flex().gap_2().child(cancel).child(
                                pill("wsi-retry", Some("refresh-cw"), "Try again", cx).on_click(
                                    cx.listener(|this, _, _, cx| this.start_web_sign_in(cx)),
                                ),
                            )),
                    );
        } else {
            col = col
                .child(
                    div()
                        .flex()
                        .flex_col()
                        .gap_2()
                        .text_sm()
                        .text_color(p.text2)
                        .child(format!("Sign in to YouTube in the {browser} window that opened. It closes by itself when you're done."))
                        .child(
                            div()
                                .text_xs()
                                .text_color(p.text3)
                                .child("Videos you watch in WeTube Stream then show in your YouTube history, and your phone and TV resume them where you stopped. The window uses its own empty profile, which is deleted afterwards."),
                        ),
                )
                .child(
                    div()
                        .flex()
                        .items_center()
                        .justify_between()
                        .child(div().flex().items_center().gap_2().child(inline_spinner(cx)).child(div().text_xs().text_color(p.text3).child("Waiting for sign-in…")))
                        .child(cancel),
                )
                .child(cookies_link);
        }
        col.into_any_element()
    }

    fn render_sign_in(&self, cx: &mut Context<Self>) -> AnyElement {
        let p = pal(cx);
        let mut col = div().flex().flex_col().gap_4().child(
            div()
                .flex()
                .items_center()
                .gap_3()
                .child(icon("circle-user").size_6().text_color(p.text))
                .child(
                    div()
                        .text_lg()
                        .font_weight(FontWeight::SEMIBOLD)
                        .text_color(p.text)
                        .child("Sign in to YouTube"),
                ),
        );
        if let Some(err) = &self.login.error {
            col = col
                .child(div().text_sm().text_color(p.text2).child(err.clone()))
                .child(
                    div()
                        .flex()
                        .justify_end()
                        .gap_2()
                        .child(pill("si-cancel", None, "Cancel", cx).on_click(cx.listener(
                            |this, _, _, cx| {
                                this.dialog = None;
                                cx.notify();
                            },
                        )))
                        .child(
                            pill("si-retry", Some("refresh-cw"), "Try again", cx)
                                .on_click(cx.listener(|this, _, _, cx| this.start_sign_in(cx))),
                        ),
                );
        } else if let Some(dc) = &self.login.code {
            let code = dc.user_code.clone();
            let url = dc.verification_url.clone();
            let shown_url = url
                .trim_start_matches("https://")
                .trim_start_matches("http://")
                .trim_start_matches("www.")
                .to_string();
            let code2 = code.clone();
            let url2 = url.clone();
            col = col
                .child(
                    div()
                        .flex()
                        .flex_col()
                        .gap_1()
                        .text_sm()
                        .text_color(p.text2)
                        .child(
                            div().flex().gap_1().child("1. On any device, go to").child(
                                div()
                                    .id("si-url")
                                    .text_color(p.link)
                                    .cursor_pointer()
                                    .hover(|s| s.underline())
                                    .child(shown_url)
                                    .on_click(move |_, _, _| {
                                        let _ = open::that(&url2);
                                    }),
                            ),
                        )
                        .child("2. Enter this code and pick your account"),
                )
                .child(
                    div()
                        .id("si-code")
                        .flex()
                        .items_center()
                        .justify_center()
                        .py_4()
                        .rounded_lg()
                        .border_1()
                        .border_color(p.border)
                        .bg(p.bg)
                        .cursor_pointer()
                        .hover(move |s| s.bg(p.hover))
                        .text_2xl()
                        .font_weight(FontWeight::BOLD)
                        .text_color(p.text)
                        .child(code.clone())
                        .on_click(move |_, _, cx| copy_to_clipboard(code2.clone(), cx)),
                )
                .child(
                    div()
                        .flex()
                        .items_center()
                        .justify_between()
                        .child(
                            div()
                                .text_xs()
                                .text_color(p.text3)
                                .child("Waiting for approval…"),
                        )
                        .child(
                            div()
                                .flex()
                                .gap_2()
                                .child(pill("si-cancel", None, "Cancel", cx).on_click(cx.listener(
                                    |this, _, _, cx| {
                                        this.dialog = None;
                                        cx.notify();
                                    },
                                )))
                                .child(
                                    primary_pill(
                                        "si-open",
                                        Some("external-link"),
                                        "Copy code & open",
                                        cx,
                                    )
                                    .on_click(
                                        move |_, _, cx| {
                                            copy_to_clipboard(code.clone(), cx);
                                            let _ = open::that(&url);
                                        },
                                    ),
                                ),
                        ),
                );
        } else {
            col = col.child(
                div()
                    .flex()
                    .items_center()
                    .gap_3()
                    .py_4()
                    .child(inline_spinner(cx))
                    .child(div().text_sm().text_color(p.text2).child("Getting a code…")),
            );
        }
        col.into_any_element()
    }

    fn account_button(&mut self, compact: bool, cx: &mut Context<Self>) -> AnyElement {
        let p = pal(cx);
        if !crate::api::auth::signed_in() {
            return div()
                .id("sign-in")
                .focusable()
                .tab_index(0)
                .role(Role::Button)
                .aria_label(crate::i18n::t("topbar.sign_in"))
                .focus_visible(move |s| s.border_color(p.text))
                .flex()
                .flex_none()
                .items_center()
                .gap_2()
                .h_9()
                .px_3()
                .ml_2()
                .rounded_full()
                .border_1()
                .border_color(p.border)
                .text_sm()
                .font_weight(FontWeight::MEDIUM)
                .text_color(p.link)
                .cursor_pointer()
                .hover(move |s| s.bg(p.hover))
                .when(compact, |d| d.size_10().p_0().ml_0().justify_center())
                .child(icon("circle-user").size_5().text_color(p.link))
                .when(!compact, |d| d.child(crate::i18n::t("topbar.sign_in")))
                .on_click(cx.listener(|this, _, _, cx| this.start_sign_in(cx)))
                .into_any_element();
        }
        let acc = crate::api::auth::account().unwrap_or_default();
        div()
            .id("account")
            .focusable()
            .tab_index(0)
            .role(Role::Button)
            .aria_label("Account menu")
            .border_1()
            .border_color(transparent_black())
            .focus_visible(move |s| s.border_color(p.text))
            .flex()
            .flex_none()
            .items_center()
            .justify_center()
            .size_10()
            .ml_1()
            .rounded_full()
            .cursor_pointer()
            .hover(move |s| s.bg(p.hover))
            .child(crate::ui::avatar(
                acc.avatar.as_deref(),
                px(30.),
                &acc.name,
                cx,
            ))
            .on_click(move |ev, window, cx| {
                let label = match &acc.handle {
                    Some(h) => format!("{}  ·  {}", acc.name, h),
                    None => acc.name.clone(),
                };
                let handle = acc.handle.clone();
                let items = vec![
                    MenuItem::new("circle-user", label, |_, _| {}),
                    MenuItem::new("square-user", "Your channel", move |_, cx| {
                        let Some(h) = handle.clone() else {
                            toast(cx, "Channel handle unknown");
                            return;
                        };
                        let url = format!(
                            "https://www.youtube.com/{}",
                            if h.starts_with('@') {
                                h
                            } else {
                                format!("@{h}")
                            }
                        );
                        cx.spawn(async move |cx| {
                            let res = blocking(move || innertube::resolve_url(&url)).await;
                            cx.update(|cx| match res {
                                Ok(innertube::ResolvedUrl::Channel(id)) => {
                                    if let Some(w) = main_window(cx) {
                                        let _ = w.update(cx, |_, window, cx| {
                                            navigate(Route::Channel(id), window, cx)
                                        });
                                    }
                                }
                                _ => toast(cx, "Could not open your channel"),
                            });
                        })
                        .detach();
                    }),
                    MenuItem::new("history", crate::i18n::t("nav.history"), |window, cx| {
                        navigate(Route::History, window, cx)
                    }),
                    MenuItem::new(
                        "list-video",
                        crate::i18n::t("nav.playlists"),
                        |window, cx| navigate(Route::Library, window, cx),
                    ),
                    MenuItem::new("download", crate::i18n::t("nav.downloads"), |window, cx| {
                        navigate(Route::Downloads, window, cx)
                    }),
                    MenuItem::new("settings", crate::i18n::t("nav.settings"), |window, cx| {
                        navigate(Route::Settings, window, cx)
                    }),
                    MenuItem::new("refresh-cw", crate::i18n::t("mobile.sync_now"), |_, cx| {
                        sync_full_account(cx);
                    }),
                    MenuItem::new("users", "Switch account", |_, cx| {
                        sign_out(cx);
                        if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade())
                        {
                            app.update(cx, |a, cx| a.start_sign_in(cx));
                        }
                    }),
                    MenuItem::new("log-out", crate::i18n::t("mobile.sign_out"), |_, cx| {
                        sign_out(cx)
                    }),
                ];
                open_menu(ev.position(), items, window, cx);
            })
            .into_any_element()
    }

    pub fn go(&mut self, route: Route, window: &mut Window, cx: &mut Context<Self>) {
        // items without a known channel/video/playlist have nothing to open
        match &route {
            Route::Channel(id) | Route::Playlist(id) | Route::Watch { id, .. } if id.is_empty() => {
                return;
            }
            _ => {}
        }
        cx.set_global(OpenMenu::default());
        crate::player::preview::stop(cx);
        crate::ui::image_cache::on_navigate(cx);
        self.drawer_open = false;
        if route == self.route {
            // re-navigating to the same place refreshes it (like clicking Home again)
            if !matches!(route, Route::Watch { .. }) {
                self.page = build_page(&route, window, cx);
                cx.notify();
            }
            return;
        }
        if cx.global::<UiState>().fullscreen && !matches!(route, Route::Watch { .. }) {
            toggle_fullscreen(window, cx);
        }
        let page = build_page(&route, window, cx);
        let old_route = std::mem::replace(&mut self.route, route);
        let old_page = std::mem::replace(&mut self.page, page);
        if matches!(old_route, Route::Shorts(_)) && !matches!(self.route, Route::Shorts(_)) {
            let l = store::settings_snapshot().loop_video;
            player(cx).update(cx, |p, _| p.set_loop(l));
        }
        // Don't keep stale watch pages in history for the same video
        self.history.push((old_route, old_page));
        if self.history.len() > 40 {
            self.history.remove(0);
        }
        self.forward.clear();
        window.set_window_title(&format!("{} - WeTube Stream", self.route.title()));
        window.focus(&self.focus, cx);
        self.save_session_tabs();
        cx.notify();
    }

    // ───── tabs ─────

    fn save_session_tabs(&self) {
        if !store::settings_snapshot().restore_tabs {
            return;
        }
        let routes: Vec<(Route, bool)> = self
            .tabs
            .iter()
            .enumerate()
            .map(|(i, t)| {
                let r = if i == self.active_tab {
                    self.route.clone()
                } else {
                    t.route.clone()
                };
                (r, t.pinned)
            })
            .collect();
        store::kv_set(
            "session_tabs",
            &serialize_session_tabs(&routes, self.active_tab),
        );
    }

    pub fn new_tab(
        &mut self,
        route: Route,
        switch: bool,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        match &route {
            Route::Channel(id) | Route::Playlist(id) | Route::Watch { id, .. } if id.is_empty() => {
                return;
            }
            _ => {}
        }
        cx.set_global(OpenMenu::default());
        if self.tabs.len() >= MAX_TABS {
            toast(cx, format!("You can have up to {MAX_TABS} tabs open"));
            return;
        }
        let id = self.next_tab_id;
        self.next_tab_id += 1;
        let pinned_end = self.tabs.iter().take_while(|t| t.pinned).count();
        let at = (self.active_tab + 1).max(pinned_end).min(self.tabs.len());
        self.tabs.insert(
            at,
            Tab {
                id,
                route,
                pinned: false,
                page: None,
                history: Vec::new(),
                forward: Vec::new(),
            },
        );
        if switch {
            self.switch_tab(at, window, cx);
        } else {
            self.save_session_tabs();
            toast(cx, "Opened in a new tab");
            cx.notify();
        }
    }

    pub fn switch_tab(&mut self, index: usize, window: &mut Window, cx: &mut Context<Self>) {
        if index >= self.tabs.len() || index == self.active_tab {
            return;
        }
        cx.set_global(OpenMenu::default());
        crate::player::preview::stop(cx);
        crate::ui::image_cache::on_navigate(cx);
        self.drawer_open = false;
        // park the shown tab
        let prev_route = self.route.clone();
        {
            let cur = &mut self.tabs[self.active_tab];
            cur.route = prev_route.clone();
            cur.page = Some(self.page.clone());
            cur.history = std::mem::take(&mut self.history);
            cur.forward = std::mem::take(&mut self.forward);
        }
        // and show the other one
        self.active_tab = index;
        let next_route = self.tabs[index].route.clone();
        let next_history = std::mem::take(&mut self.tabs[index].history);
        let next_forward = std::mem::take(&mut self.tabs[index].forward);
        let next_page = self.tabs[index].page.take();
        self.route = next_route;
        if matches!(prev_route, Route::Shorts(_)) && !matches!(self.route, Route::Shorts(_)) {
            let l = store::settings_snapshot().loop_video;
            player(cx).update(cx, |p, _| p.set_loop(l));
        }
        self.history = next_history;
        self.forward = next_forward;
        // a watch page for another video than the one playing is built again,
        // which starts its video (the same as going back to it)
        let playing = player(cx).read(cx).video.as_ref().map(|v| v.id.clone());
        let stale = matches!(&self.route, Route::Watch { id, .. } if playing.as_deref() != Some(id.as_str()));
        self.page = match next_page {
            Some(p) if !stale => p,
            _ => build_page(&self.route.clone(), window, cx),
        };
        App::notify(cx, self.page.entity_id());
        if cx.global::<UiState>().fullscreen && !matches!(self.route, Route::Watch { .. }) {
            toggle_fullscreen(window, cx);
        }
        window.set_window_title(&format!("{} - WeTube Stream", self.route.title()));
        window.focus(&self.focus, cx);
        self.save_session_tabs();
        cx.notify();
    }

    pub fn close_tab(&mut self, index: usize, window: &mut Window, cx: &mut Context<Self>) {
        if self.tabs.len() < 2 || index >= self.tabs.len() || self.tabs[index].pinned {
            return;
        }
        let closed_route = if index == self.active_tab {
            self.route.clone()
        } else {
            self.tabs[index].route.clone()
        };
        push_closed_tab(&mut self.closed_tabs, closed_route, 20);
        if index == self.active_tab {
            // show the neighbour first, then drop this one
            let to = if index + 1 < self.tabs.len() {
                index + 1
            } else {
                index - 1
            };
            self.switch_tab(to, window, cx);
        }
        self.tabs.remove(index);
        if index < self.active_tab {
            self.active_tab -= 1;
        }
        self.save_session_tabs();
        cx.notify();
    }

    pub fn toggle_pin_tab(&mut self, index: usize, cx: &mut Context<Self>) {
        if index >= self.tabs.len() {
            return;
        }
        let active_id = self.tabs[self.active_tab].id;
        let mut t = self.tabs.remove(index);
        t.pinned = !t.pinned;
        let dest = if t.pinned {
            self.tabs.iter().take_while(|x| x.pinned).count()
        } else {
            self.tabs.iter().take_while(|x| x.pinned).count()
        };
        self.tabs.insert(dest, t);
        if let Some(pos) = self.tabs.iter().position(|x| x.id == active_id) {
            self.active_tab = pos;
        }
        self.save_session_tabs();
        cx.notify();
    }

    pub fn reopen_closed_tab(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        if let Some(route) = pop_closed_tab(&mut self.closed_tabs) {
            self.new_tab(route, true, window, cx);
        }
    }

    pub fn close_other_tabs(
        &mut self,
        keep_idx: usize,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        if keep_idx >= self.tabs.len() || self.tabs.len() < 2 {
            return;
        }
        if keep_idx != self.active_tab {
            self.switch_tab(keep_idx, window, cx);
        }
        let keep_id = self.tabs[self.active_tab].id;
        for (i, t) in self.tabs.iter().enumerate() {
            if i != self.active_tab && !t.pinned {
                push_closed_tab(&mut self.closed_tabs, t.route.clone(), 20);
            }
        }
        self.tabs.retain(|t| t.id == keep_id || t.pinned);
        self.active_tab = self.tabs.iter().position(|t| t.id == keep_id).unwrap_or(0);
        self.save_session_tabs();
        cx.notify();
    }

    pub fn close_tabs_right(
        &mut self,
        from_idx: usize,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        if from_idx + 1 >= self.tabs.len() {
            return;
        }
        if self.active_tab > from_idx && !self.tabs[self.active_tab].pinned {
            self.switch_tab(from_idx, window, cx);
        }
        let active_id = self.tabs[self.active_tab].id;
        let mut idx = 0;
        self.tabs.retain(|t| {
            let keep = idx <= from_idx || t.pinned;
            if !keep {
                push_closed_tab(&mut self.closed_tabs, t.route.clone(), 20);
            }
            idx += 1;
            keep
        });
        self.active_tab = self
            .tabs
            .iter()
            .position(|t| t.id == active_id)
            .unwrap_or(0);
        self.save_session_tabs();
        cx.notify();
    }

    fn cycle_tab(&mut self, step: isize, window: &mut Window, cx: &mut Context<Self>) {
        let n = self.tabs.len() as isize;
        if n > 1 {
            let i = (self.active_tab as isize + step).rem_euclid(n) as usize;
            self.switch_tab(i, window, cx);
        }
    }

    /// A short name for a tab's page.
    fn tab_label(route: &Route, cx: &App) -> String {
        match route {
            Route::Watch { id, .. } => {
                let p = player(cx).read(cx);
                p.video
                    .as_ref()
                    .filter(|v| &v.id == id && !v.title.is_empty())
                    .map(|v| v.title.clone())
                    .unwrap_or_else(|| "Video".into())
            }
            Route::Channel(id) => store::subscriptions()
                .into_iter()
                .find(|s| &s.channel_id == id)
                .map(|s| s.name)
                .unwrap_or_else(|| "Channel".into()),
            r => r.title(),
        }
    }

    fn tab_icon(route: &Route) -> &'static str {
        match route {
            Route::Home | Route::Explore(_) => "house",
            Route::Shorts(_) => "zap",
            Route::Subscriptions | Route::Channels => "tv",
            Route::History => "history",
            Route::Library | Route::LocalPlaylist(_) | Route::Playlist(_) => "list-video",
            Route::Search(_) => "search",
            Route::Channel(_) => "circle-user",
            Route::Watch { .. } => "play",
            Route::Settings => "settings",
            Route::Downloads => "download",
        }
    }

    fn render_tabs(&mut self, cx: &mut Context<Self>) -> Option<AnyElement> {
        if self.tabs.len() < 2 {
            return None;
        }
        let p = pal(cx);
        let mut strip = div()
            .id("tabs")
            .flex()
            .flex_none()
            .items_center()
            .gap_1()
            .h(px(38.))
            .px_3()
            .bg(p.bg)
            .border_b_1()
            .border_color(p.border)
            .overflow_x_scroll();
        let pl_state = player(cx).read(cx);
        let playing_id = pl_state
            .video
            .as_ref()
            .filter(|_| !pl_state.paused)
            .map(|v| v.id.clone());
        let playing_muted = pl_state.muted || pl_state.volume <= 0.0;
        for i in 0..self.tabs.len() {
            let active = i == self.active_tab;
            let pinned = self.tabs[i].pinned;
            let route = if active {
                self.route.clone()
            } else {
                self.tabs[i].route.clone()
            };
            let id = self.tabs[i].id;
            let label = Self::tab_label(&route, cx);
            let full_label = label.clone();
            let is_playing_here = matches!(&route, Route::Watch { id: vid, .. } if playing_id.as_deref() == Some(vid.as_str()));
            let can_close_others = self
                .tabs
                .iter()
                .enumerate()
                .any(|(j, t)| j != i && !t.pinned);
            let can_close_right = self.tabs.iter().skip(i + 1).any(|t| !t.pinned);
            let has_closed = !self.closed_tabs.is_empty();
            let dup_route = route.clone();
            let mut tab_el = div()
                .id(("tab", id))
                .focusable()
                .tab_index(0)
                .role(Role::Tab)
                .aria_label(label.clone())
                .aria_selected(active)
                .relative()
                .border_1()
                .border_color(transparent_black())
                .focus_visible(move |s| s.border_color(p.text))
                .flex()
                .flex_none()
                .items_center()
                .h(px(30.))
                .rounded_lg()
                .cursor_pointer()
                .when(pinned, |d| d.w(px(44.)).justify_center().px_1())
                .when(!pinned, |d| d.w(px(200.)).gap_2().pl_3().pr_1())
                .when(active, |d| d.bg(p.surface2))
                .when(!active, |d| d.hover(|d| d.bg(p.hover)))
                .tooltip(move |window, cx| {
                    gpui_kit::component::tooltip::Tooltip::new(full_label.clone()).build(window, cx)
                })
                .on_click(cx.listener(move |this, _, window, cx| {
                    if let Some(i) = this.tabs.iter().position(|t| t.id == id) {
                        this.switch_tab(i, window, cx);
                    }
                }))
                // middle click closes, like a browser tab
                .on_mouse_down(
                    MouseButton::Middle,
                    cx.listener(move |this, _, window, cx| {
                        if let Some(i) = this.tabs.iter().position(|t| t.id == id) {
                            this.close_tab(i, window, cx);
                        }
                    }),
                )
                .on_mouse_down(
                    MouseButton::Right,
                    cx.listener(move |_, ev: &MouseDownEvent, window, cx| {
                        cx.stop_propagation();
                        let r_dup = dup_route.clone();
                        let mut items = vec![
                            MenuItem::new(
                                if pinned { "pin-off" } else { "pin" },
                                if pinned {
                                    crate::i18n::t("tab.unpin")
                                } else {
                                    crate::i18n::t("tab.pin")
                                },
                                move |_, cx| {
                                    if let Some(app) =
                                        cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade())
                                    {
                                        app.update(cx, |a, cx| {
                                            if let Some(pos) =
                                                a.tabs.iter().position(|t| t.id == id)
                                            {
                                                a.toggle_pin_tab(pos, cx);
                                            }
                                        });
                                    }
                                },
                            ),
                            MenuItem::new(
                                "copy",
                                crate::i18n::t("tab.duplicate"),
                                move |window, cx| {
                                    open_in_new_tab(r_dup.clone(), true, window, cx);
                                },
                            ),
                        ];
                        if !pinned && can_close_others {
                            items.push(MenuItem::new(
                                "x",
                                crate::i18n::t("tab.close"),
                                move |window, cx| {
                                    if let Some(app) =
                                        cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade())
                                    {
                                        app.update(cx, |a, cx| {
                                            if let Some(pos) =
                                                a.tabs.iter().position(|t| t.id == id)
                                            {
                                                a.close_tab(pos, window, cx);
                                            }
                                        });
                                    }
                                },
                            ));
                        }
                        if can_close_others {
                            items.push(MenuItem::new(
                                "x",
                                crate::i18n::t("tab.close_others"),
                                move |window, cx| {
                                    if let Some(app) =
                                        cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade())
                                    {
                                        app.update(cx, |a, cx| {
                                            if let Some(pos) =
                                                a.tabs.iter().position(|t| t.id == id)
                                            {
                                                a.close_other_tabs(pos, window, cx);
                                            }
                                        });
                                    }
                                },
                            ));
                        }
                        if can_close_right {
                            items.push(MenuItem::new(
                                "x",
                                crate::i18n::t("tab.close_right"),
                                move |window, cx| {
                                    if let Some(app) =
                                        cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade())
                                    {
                                        app.update(cx, |a, cx| {
                                            if let Some(pos) =
                                                a.tabs.iter().position(|t| t.id == id)
                                            {
                                                a.close_tabs_right(pos, window, cx);
                                            }
                                        });
                                    }
                                },
                            ));
                        }
                        if has_closed {
                            items.push(MenuItem::new(
                                "rotate-ccw",
                                crate::i18n::t("tab.reopen"),
                                move |window, cx| {
                                    if let Some(app) =
                                        cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade())
                                    {
                                        app.update(cx, |a, cx| a.reopen_closed_tab(window, cx));
                                    }
                                },
                            ));
                        }
                        open_menu(ev.position, items, window, cx);
                    }),
                )
                .child(icon(Self::tab_icon(&route)).size_4().text_color(if active {
                    p.accent_fg
                } else {
                    p.text2
                }));
            if pinned {
                if is_playing_here {
                    tab_el = tab_el.child(
                        div()
                            .absolute()
                            .top(px(3.))
                            .right(px(4.))
                            .size(px(6.))
                            .rounded_full()
                            .bg(p.accent),
                    );
                } else {
                    tab_el = tab_el.child(
                        div()
                            .absolute()
                            .top(px(3.))
                            .right(px(4.))
                            .size(px(5.))
                            .rounded_full()
                            .bg(p.text3),
                    );
                }
            } else {
                tab_el = tab_el
                    .child(
                        div()
                            .flex_1()
                            .min_w_0()
                            .overflow_hidden()
                            .whitespace_nowrap()
                            .text_ellipsis()
                            .text_sm()
                            .text_color(if active { p.text } else { p.text2 })
                            .child(label),
                    )
                    .when(is_playing_here, |d| {
                        d.child(
                            div()
                                .id(("tab-mute", id))
                                .flex()
                                .flex_none()
                                .items_center()
                                .justify_center()
                                .size(px(20.))
                                .rounded_md()
                                .hover(|d| d.bg(p.hover))
                                .tooltip(move |window, cx| {
                                    gpui_kit::component::tooltip::Tooltip::new(if playing_muted {
                                        "Unmute (M)"
                                    } else {
                                        "Mute (M)"
                                    })
                                    .build(window, cx)
                                })
                                .child(
                                    icon(if playing_muted {
                                        "volume-x"
                                    } else {
                                        "volume-2"
                                    })
                                    .size_3p5()
                                    .text_color(p.accent_fg),
                                )
                                .on_click(|_, _, cx| {
                                    cx.stop_propagation();
                                    player(cx).update(cx, |p, cx| {
                                        p.toggle_mute();
                                        cx.notify();
                                    });
                                }),
                        )
                    })
                    .child(
                        div()
                            .id(("tab-close", id))
                            .flex()
                            .flex_none()
                            .items_center()
                            .justify_center()
                            .size(px(22.))
                            .rounded_md()
                            .hover(|d| d.bg(p.hover))
                            .child(icon("x").size_3p5().text_color(p.text2))
                            .on_click(cx.listener(move |this, _, window, cx| {
                                cx.stop_propagation();
                                if let Some(i) = this.tabs.iter().position(|t| t.id == id) {
                                    this.close_tab(i, window, cx);
                                }
                            })),
                    );
            }
            strip = strip.child(tab_el);
        }
        strip = strip.child(
            div()
                .id("tab-new")
                .flex()
                .flex_none()
                .items_center()
                .justify_center()
                .size(px(30.))
                .rounded_lg()
                .cursor_pointer()
                .hover(|d| d.bg(p.hover))
                .child(icon("plus").size_4().text_color(p.text2))
                .on_click(
                    cx.listener(|this, _, window, cx| this.new_tab(Route::Home, true, window, cx)),
                ),
        );
        Some(strip.into_any_element())
    }

    pub fn back(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        if let Some((r, p)) = self.history.pop() {
            let cur_r = std::mem::replace(&mut self.route, r);
            let cur_p = std::mem::replace(&mut self.page, p);
            if matches!(cur_r, Route::Shorts(_)) && !matches!(self.route, Route::Shorts(_)) {
                let l = store::settings_snapshot().loop_video;
                player(cx).update(cx, |p, _| p.set_loop(l));
            }
            self.forward.push((cur_r, cur_p));
            // If we return to a watch page for a different video than is playing, rebuild it
            if let Route::Watch { id, .. } = &self.route {
                let playing = player(cx).read(cx).video.as_ref().map(|v| v.id.clone());
                if playing.as_deref() != Some(id.as_str()) {
                    self.page = build_page(&self.route.clone(), window, cx);
                }
            }
            window.set_window_title(&format!("{} - WeTube Stream", self.route.title()));
            self.save_session_tabs();
            cx.notify();
        }
    }

    pub fn forward(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        if let Some((r, p)) = self.forward.pop() {
            let cur_r = std::mem::replace(&mut self.route, r);
            let cur_p = std::mem::replace(&mut self.page, p);
            if matches!(cur_r, Route::Shorts(_)) && !matches!(self.route, Route::Shorts(_)) {
                let l = store::settings_snapshot().loop_video;
                player(cx).update(cx, |p, _| p.set_loop(l));
            }
            self.history.push((cur_r, cur_p));
            if let Route::Watch { id, .. } = &self.route {
                let playing = player(cx).read(cx).video.as_ref().map(|v| v.id.clone());
                if playing.as_deref() != Some(id.as_str()) {
                    self.page = build_page(&self.route.clone(), window, cx);
                }
            }
            window.set_window_title(&format!("{} - WeTube Stream", self.route.title()));
            self.save_session_tabs();
            cx.notify();
        }
    }

    fn all_suggestions(&self) -> Vec<String> {
        let mut v = self.history_suggestions.clone();
        for s in &self.suggestions {
            if !v.contains(s) {
                v.push(s.clone());
            }
        }
        v.truncate(14);
        v
    }

    fn update_suggestions(&mut self, q: String, cx: &mut Context<Self>) {
        self.show_suggestions = true;
        self.history_suggestions = store::search_history(&q, if q.is_empty() { 10 } else { 4 });
        self.suggestion_serial += 1;
        let serial = self.suggestion_serial;
        if q.trim().is_empty() || q.contains("youtu") {
            self.suggestions.clear();
            cx.notify();
            return;
        }
        cx.spawn(async move |this, cx| {
            cx.background_executor()
                .timer(std::time::Duration::from_millis(150))
                .await;
            let still = this
                .update(cx, |a, _| a.suggestion_serial == serial)
                .unwrap_or(false);
            if !still {
                return;
            }
            let res = blocking(move || innertube::suggestions(&q).unwrap_or_default()).await;
            let _ = this.update(cx, |a, cx| {
                if a.suggestion_serial == serial {
                    a.suggestions = res;
                    cx.notify();
                }
            });
        })
        .detach();
        cx.notify();
    }

    fn submit_search(&mut self, q: String, window: &mut Window, cx: &mut Context<Self>) {
        let q = q.trim().to_string();
        if q.is_empty() {
            return;
        }
        self.show_suggestions = false;
        self.sel_suggestion = None;
        self.search
            .update(cx, |s, cx| s.set_value(q.clone(), window, cx));
        window.focus(&self.focus, cx);
        // Direct links
        if let Some(route) = route_from_link(&q) {
            self.go(route, window, cx);
            return;
        }
        if q.contains("youtube.com/") || q.starts_with('@') {
            let url = if q.starts_with('@') {
                format!("https://www.youtube.com/{q}")
            } else {
                q.clone()
            };
            cx.spawn_in(window, async move |this, cx| {
                let r = blocking(move || innertube::resolve_url(&url)).await;
                let _ = this.update_in(cx, |a, window, cx| match r {
                    Ok(innertube::ResolvedUrl::Channel(id)) => a.go(Route::Channel(id), window, cx),
                    Ok(innertube::ResolvedUrl::Playlist(id)) => {
                        a.go(Route::Playlist(id), window, cx)
                    }
                    Ok(innertube::ResolvedUrl::Video(id)) => a.go(
                        Route::Watch {
                            id,
                            playlist: None,
                            start: None,
                        },
                        window,
                        cx,
                    ),
                    Err(e) => toast(
                        cx,
                        format!(
                            "Could not open link: {}",
                            crate::ui::friendly_error(&e.to_string())
                        ),
                    ),
                });
            })
            .detach();
            return;
        }
        store::search_history_add(&q);
        self.go(Route::Search(q), window, cx);
    }

    /// Reloads the current page (the watch page keeps the player going).
    pub fn refresh(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        cx.set_global(OpenMenu::default());
        if let Route::Watch { id, playlist, .. } = self.route.clone() {
            let t = player(cx).read(cx).time;
            self.route = Route::Watch {
                id,
                playlist,
                start: Some(t),
            };
        }
        self.page = build_page(&self.route, window, cx);
        cx.notify();
    }

    fn render_dl_button(&mut self, cx: &mut Context<Self>) -> AnyElement {
        let p = pal(cx);
        let (active, prog) = crate::downloads::summary(cx);
        let open = self.dl_panel;
        let mut btn = div()
            .id("dl")
            .focusable()
            .tab_index(0)
            .role(Role::Button)
            .aria_label("Downloads")
            .aria_expanded(open)
            .border_1()
            .border_color(transparent_black())
            .focus_visible(move |s| s.border_color(p.text))
            .relative()
            .flex()
            .flex_none()
            .items_center()
            .justify_center()
            .size_10()
            .rounded_full()
            .cursor_pointer()
            .when(open, |d| d.bg(p.hover))
            .hover(move |s| s.bg(p.hover))
            .on_click(cx.listener(|this, _, _, cx| {
                this.dl_panel ^= true;
                cx.notify();
            }));
        if active > 0 {
            btn = btn
                .child(
                    icon("arrow-down-to-line")
                        .size_5()
                        .text_color(p.text)
                        .with_animation(
                            "dl-bob",
                            Animation::new(std::time::Duration::from_millis(1100))
                                .repeat()
                                .with_easing(pulsating_between(0.35, 1.0)),
                            |svg, d| svg.opacity(d),
                        ),
                )
                // progress track under the icon
                .child(
                    div()
                        .absolute()
                        .left(px(9.))
                        .right(px(9.))
                        .bottom(px(5.))
                        .h(px(3.))
                        .rounded_full()
                        .bg(p.border)
                        .child(
                            div()
                                .h_full()
                                .rounded_full()
                                .bg(p.accent)
                                .w(relative(prog.clamp(0.04, 1.0))),
                        ),
                )
                .child(
                    div()
                        .absolute()
                        .top(px(1.))
                        .right(px(0.))
                        .min_w(px(16.))
                        .h(px(16.))
                        .px(px(4.))
                        .flex()
                        .items_center()
                        .justify_center()
                        .rounded_full()
                        .bg(p.accent)
                        .text_size(px(12.))
                        .font_weight(FontWeight::MEDIUM)
                        .text_color(p.on_accent)
                        .child(active.to_string())
                        .with_animation(
                            SharedString::from(format!("dl-badge-{active}")),
                            Animation::new(std::time::Duration::from_millis(350))
                                .with_easing(ease_out_quint()),
                            |d, t| d.opacity(t),
                        ),
                );
        } else {
            btn = btn.child(icon("download").text_color(p.text));
        }
        btn.into_any_element()
    }

    fn render_dl_panel(&mut self, cx: &mut Context<Self>) -> Option<AnyElement> {
        if !self.dl_panel {
            return None;
        }
        use crate::downloads::{self, JobStatus};
        let p = pal(cx);
        let mut jobs = cx
            .default_global::<downloads::Downloads>()
            .jobs
            .lock()
            .clone();
        jobs.reverse();
        let small_btn = |id: SharedString, ic: &'static str, tip: &'static str| {
            div()
                .id(id)
                .focusable()
                .tab_index(0)
                .role(Role::Button)
                .aria_label(tip)
                .flex()
                .flex_none()
                .items_center()
                .justify_center()
                .size_7()
                .rounded_full()
                .cursor_pointer()
                .border_1()
                .border_color(transparent_black())
                .focus_visible(move |s| s.border_color(p.text))
                .hover(move |s| s.bg(p.hover))
                .tooltip(move |w, cx| gpui_kit::component::tooltip::Tooltip::new(tip).build(w, cx))
                .child(icon(ic).size_4().text_color(p.text2))
        };
        let vp = cx.global::<UiState>().viewport;
        let list_max_h = (vp.height - px(190.)).clamp(px(140.), px(420.));
        let mut list = div()
            .id("dlp-list")
            .flex()
            .flex_col()
            .max_h(list_max_h)
            .overflow_y_scroll()
            .py_1();
        if jobs.is_empty() {
            list = list.child(
                div()
                    .flex()
                    .flex_col()
                    .items_center()
                    .gap_2()
                    .py_8()
                    .child(icon("download").size_8().text_color(p.text3))
                    .child(
                        div()
                            .text_sm()
                            .text_color(p.text2)
                            .child("No downloads yet"),
                    ),
            );
        }
        for j in jobs.iter().take(50) {
            let id = j.id;
            let title = if j.video.title.is_empty() {
                j.video.id.clone()
            } else {
                j.video.title.clone()
            };
            let (line, color, running) = match &j.status {
                JobStatus::Queued => ("Waiting…".to_string(), p.text2, true),
                JobStatus::Running => (
                    format!(
                        "{:.0}%  {}",
                        j.progress * 100.0,
                        j.detail
                            .split("at")
                            .nth(1)
                            .map(|s| format!("· {}", s.trim()))
                            .unwrap_or_default()
                    ),
                    p.text2,
                    true,
                ),
                JobStatus::Done(path) => (
                    std::fs::metadata(path)
                        .map(|m| format!("{:.1} MB · {}", m.len() as f64 / 1e6, j.format))
                        .unwrap_or_else(|_| "File missing".into()),
                    p.text2,
                    false,
                ),
                JobStatus::Failed(e) => (format!("Failed: {e}"), p.danger, false),
                JobStatus::Cancelled => ("Cancelled".into(), p.text2, false),
            };
            let done_path = if let JobStatus::Done(pth) = &j.status {
                Some(pth.clone())
            } else {
                None
            };
            let open_path = done_path.clone();
            let mut row = div()
                .id(SharedString::from(format!("dlp-{id}")))
                .flex()
                .items_center()
                .gap_3()
                .px_3()
                .py_2()
                .mx_1()
                .rounded_lg()
                .hover(move |s| s.bg(p.hover))
                .when(open_path.is_some(), |d| d.cursor_pointer())
                .on_click(move |_, _, cx| {
                    if let Some(pth) = &open_path {
                        downloads::open_file(pth, cx);
                    }
                })
                .child(
                    div()
                        .flex_none()
                        .w(px(72.))
                        .h(px(40.))
                        .rounded_md()
                        .overflow_hidden()
                        .bg(p.chip)
                        .child(
                            img(j.video.thumbnail.clone())
                                .size_full()
                                .object_fit(ObjectFit::Cover),
                        ),
                )
                .child(
                    div()
                        .flex()
                        .flex_col()
                        .flex_1()
                        .min_w_0()
                        .gap_0p5()
                        .child(
                            div()
                                .text_sm()
                                .font_weight(FontWeight::MEDIUM)
                                .text_color(p.text)
                                .truncate()
                                .child(title),
                        )
                        .child(div().text_xs().text_color(color).truncate().child(line))
                        .when(running, |d| {
                            d.child(
                                div()
                                    .mt_1()
                                    .h(px(3.))
                                    .w_full()
                                    .rounded_full()
                                    .bg(p.border)
                                    .child(
                                        div()
                                            .h_full()
                                            .rounded_full()
                                            .bg(p.accent)
                                            .w(relative(j.progress.clamp(0.02, 1.0))),
                                    ),
                            )
                        }),
                );
            if running {
                row = row.child(
                    small_btn(SharedString::from(format!("dlp-c-{id}")), "x", "Cancel").on_click(
                        move |_, _, cx| {
                            cx.stop_propagation();
                            downloads::cancel(id, cx)
                        },
                    ),
                );
            } else {
                if let Some(pth) = done_path.clone() {
                    row = row.child(
                        small_btn(
                            SharedString::from(format!("dlp-f-{id}")),
                            "folder-open",
                            "Show in folder",
                        )
                        .on_click(move |_, _, cx| {
                            cx.stop_propagation();
                            reveal_in_folder(&pth, cx);
                        }),
                    );
                    row = row.child(
                        small_btn(
                            SharedString::from(format!("dlp-d-{id}")),
                            "trash-2",
                            "Delete file",
                        )
                        .on_click(move |_, _, cx| {
                            cx.stop_propagation();
                            downloads::delete_file(id, cx)
                        }),
                    );
                }
                row = row.child(
                    small_btn(
                        SharedString::from(format!("dlp-r-{id}")),
                        "x",
                        "Remove from list",
                    )
                    .on_click(move |_, _, cx| {
                        cx.stop_propagation();
                        downloads::remove(id, cx)
                    }),
                );
            }
            list = list.child(row);
        }
        let footer_btn = |id: &'static str, label: &'static str| {
            div()
                .id(id)
                .px_3()
                .py_1p5()
                .rounded_full()
                .text_sm()
                .font_weight(FontWeight::MEDIUM)
                .text_color(p.link)
                .cursor_pointer()
                .hover(move |s| s.bg(p.hover))
                .child(label)
        };
        let has_finished = jobs
            .iter()
            .any(|j| !matches!(j.status, JobStatus::Running | JobStatus::Queued));
        let top_off = px(64. + if self.tabs.len() >= 2 { 38. } else { 0. });
        Some(
            deferred(
                div()
                    .absolute()
                    .inset_0()
                    .child(
                        div()
                            .id("dlp-scrim")
                            .absolute()
                            .inset_0()
                            .occlude()
                            .on_mouse_down(
                                MouseButton::Left,
                                cx.listener(|this, _, _, cx| {
                                    this.dl_panel = false;
                                    cx.notify();
                                }),
                            ),
                    )
                    .child(
                        div()
                            .id("dlp")
                            .occlude()
                            .absolute()
                            .top(top_off)
                            .right(px(12.))
                            .w(px(400.))
                            .max_w((vp.width - px(24.)).max(px(260.)))
                            .rounded_xl()
                            .bg(p.surface2)
                            .border_1()
                            .border_color(p.border)
                            .shadow_2xl()
                            .flex()
                            .flex_col()
                            .child(
                                div()
                                    .flex()
                                    .items_center()
                                    .justify_between()
                                    .px_4()
                                    .pt_3()
                                    .pb_2()
                                    .child(
                                        div()
                                            .text_base()
                                            .font_weight(FontWeight::SEMIBOLD)
                                            .text_color(p.text)
                                            .child("Downloads"),
                                    )
                                    .when(has_finished, |d| {
                                        d.child(
                                            footer_btn("dlp-clear", "Clear list")
                                                .on_click(|_, _, cx| downloads::clear_history(cx)),
                                        )
                                    }),
                            )
                            .child(list)
                            .child(
                                div()
                                    .flex()
                                    .items_center()
                                    .justify_between()
                                    .px_2()
                                    .py_2()
                                    .border_t_1()
                                    .border_color(p.border)
                                    .child(footer_btn("dlp-folder", "Open folder").on_click(
                                        |_, _, _| {
                                            let d = store::settings_snapshot().download_dir.clone();
                                            let _ = std::fs::create_dir_all(&d);
                                            let _ = open::that(d);
                                        },
                                    ))
                                    .child(footer_btn("dlp-page", "Open downloads page").on_click(
                                        cx.listener(|this, _, window, cx| {
                                            this.dl_panel = false;
                                            this.go(Route::Downloads, window, cx)
                                        }),
                                    )),
                            ),
                    ),
            )
            .with_priority(3)
            .into_any_element(),
        )
    }

    // ───── keyboard ─────

    fn on_key_up(&mut self, ev: &KeyUpEvent, _window: &mut Window, cx: &mut Context<Self>) {
        if cx.global::<OpenMenu>().items.is_some()
            || self.main_view.read(cx).is_locked()
            || player(cx).read(cx).controls_locked
        {
            self.space_down = false;
            return;
        }
        if ev.keystroke.key != "space" || !std::mem::take(&mut self.space_down) {
            return;
        }
        player(cx).update(cx, |pl, cx| {
            if pl.boost.is_some() {
                pl.end_boost();
            } else {
                pl.toggle_pause();
            }
            cx.notify();
        });
    }

    fn any_text_input_focused(&self, window: &Window, cx: &App) -> bool {
        if self.search.read(cx).focus_handle(cx).is_focused(window)
            || self
                .dialog_input
                .read(cx)
                .focus_handle(cx)
                .is_focused(window)
            || self
                .palette_input
                .read(cx)
                .focus_handle(cx)
                .is_focused(window)
        {
            return true;
        }
        let p = &self.page;
        if let Ok(e) = p.clone().downcast::<watch::WatchPage>() {
            return e.read(cx).input_focused(window, cx);
        }
        if let Ok(e) = p.clone().downcast::<channel::ChannelPage>() {
            return e.read(cx).input_focused(window, cx);
        }
        if let Ok(e) = p.clone().downcast::<library::HistoryPage>() {
            return e.read(cx).input_focused(window, cx);
        }
        if let Ok(e) = p.clone().downcast::<library::LibraryPage>() {
            return e.read(cx).input_focused(window, cx);
        }
        if let Ok(e) = p.clone().downcast::<playlist::PlaylistPage>() {
            return e.read(cx).input_focused(window, cx);
        }
        if let Ok(e) = p.clone().downcast::<settings::SettingsPage>() {
            return e.read(cx).input_focused(window, cx);
        }
        if let Ok(e) = p.clone().downcast::<subscriptions::FeedPage>() {
            return e.read(cx).input_focused(window, cx);
        }
        if let Ok(e) = p.clone().downcast::<subscriptions::ChannelsPage>() {
            return e.read(cx).input_focused(window, cx);
        }
        if let Ok(e) = p.clone().downcast::<downloads::DownloadsPage>() {
            return e.read(cx).input_focused(window, cx);
        }
        false
    }

    fn on_key(&mut self, ev: &KeyDownEvent, window: &mut Window, cx: &mut Context<Self>) {
        let search_focused = self.search.read(cx).focus_handle(cx).is_focused(window);
        let dialog_focused = self
            .dialog_input
            .read(cx)
            .focus_handle(cx)
            .is_focused(window);
        let palette_focused = self
            .palette_input
            .read(cx)
            .focus_handle(cx)
            .is_focused(window);
        let k = ev.keystroke.key.as_str();
        let m = &ev.keystroke.modifiers;
        let cmd = if cfg!(target_os = "macos") {
            m.platform
        } else {
            m.control
        };
        if k == "escape" {
            if self.dl_panel {
                self.dl_panel = false;
                cx.notify();
                return;
            }
            if self.dialog.is_some() {
                self.dialog = None;
                window.focus(&self.focus, cx);
                cx.notify();
                return;
            }
            if cx.global::<OpenMenu>().items.is_some() {
                close_menu(true, window, cx);
                cx.notify();
                return;
            }
            if self.drawer_open {
                self.drawer_open = false;
                window.focus(&self.focus, cx);
                cx.notify();
                return;
            }
            if search_focused {
                self.show_suggestions = false;
                window.focus(&self.focus, cx);
                cx.notify();
                return;
            }
            if self.main_view.update(cx, |v, cx| v.close_menu(cx)) {
                return;
            }
            if cx.global::<UiState>().fullscreen {
                toggle_fullscreen(window, cx);
                return;
            }
            if cx.global::<UiState>().zen {
                cx.global_mut::<UiState>().zen = false;
                refresh_all_pages(cx);
                return;
            }
        }
        if cx.global::<OpenMenu>().items.is_some() {
            return;
        }
        if cmd && m.shift && !m.alt && k == "n" {
            let on = store::toggle_incognito();
            toast(
                cx,
                crate::i18n::t(if on {
                    "topbar.incognito_on"
                } else {
                    "topbar.incognito_off"
                }),
            );
            refresh_all_pages(cx);
            return;
        }
        if cmd && m.shift && !m.alt && k == "p" {
            if matches!(self.dialog, Some(Dialog::CommandPalette)) {
                self.dialog = None;
                window.focus(&self.focus, cx);
                cx.notify();
            } else {
                self.show_suggestions = false;
                self.open_command_palette(window, cx);
            }
            return;
        }
        if k == "f5" || (cmd && k == "r" && !search_focused && !dialog_focused && !palette_focused)
        {
            self.refresh(window, cx);
            return;
        }
        if self.dialog.is_some() || self.dl_panel {
            return;
        }
        // tabs: Cmd/Ctrl+T new, Cmd/Ctrl+Shift+T reopen closed, Cmd/Ctrl+W close, Ctrl+Tab / Ctrl+Shift+Tab next / previous, Cmd/Ctrl+1..9 pick
        if (cmd || (m.control && k == "tab")) && !m.alt {
            match k {
                "t" if cmd && !m.shift => {
                    self.new_tab(Route::Home, true, window, cx);
                    return;
                }
                "t" if cmd && m.shift => {
                    self.reopen_closed_tab(window, cx);
                    return;
                }
                "w" if cmd && !m.shift && self.tabs.len() > 1 => {
                    self.close_tab(self.active_tab, window, cx);
                    return;
                }
                "tab" if m.control => {
                    self.cycle_tab(if m.shift { -1 } else { 1 }, window, cx);
                    return;
                }
                "pageup" | "pagedown" if cmd && self.tabs.len() > 1 => {
                    self.cycle_tab(if k == "pageup" { -1 } else { 1 }, window, cx);
                    return;
                }
                d if cmd
                    && self.tabs.len() > 1
                    && matches!(d, "1" | "2" | "3" | "4" | "5" | "6" | "7" | "8" | "9") =>
                {
                    let n: usize = d.parse().unwrap_or(1);
                    // Ctrl+9 is the last tab, as in browsers
                    let i = if n == 9 {
                        self.tabs.len() - 1
                    } else {
                        (n - 1).min(self.tabs.len() - 1)
                    };
                    self.switch_tab(i, window, cx);
                    return;
                }
                _ => {}
            }
        }
        if search_focused || dialog_focused || palette_focused {
            if search_focused && (k == "down" || k == "up") {
                let n = self.all_suggestions().len();
                if n > 0 {
                    self.sel_suggestion = Some(match (self.sel_suggestion, k) {
                        (None, "down") => 0,
                        (None, _) => n - 1,
                        (Some(i), "down") => (i + 1) % n,
                        (Some(i), _) => (i + n - 1) % n,
                    });
                    cx.notify();
                }
            } else if palette_focused && (k == "down" || k == "up") {
                let n = self.filtered_commands(cx).len();
                if n > 0 {
                    self.palette_sel = if k == "down" {
                        (self.palette_sel + 1) % n
                    } else {
                        (self.palette_sel + n - 1) % n
                    };
                    cx.notify();
                }
            }
            return;
        }
        if self.dialog.is_some() || self.dl_panel {
            return;
        }
        if m.alt && k == "left" {
            self.back(window, cx);
            return;
        }
        if m.alt && k == "right" {
            self.forward(window, cx);
            return;
        }
        if (cmd && (k == "l" || k == "k"))
            || (k == "/"
                && !m.shift
                && !m.control
                && !m.platform
                && !m.alt
                && !self.any_text_input_focused(window, cx))
        {
            let fh = self.search.read(cx).focus_handle(cx);
            window.focus(&fh, cx);
            return;
        }
        // Cmd/Ctrl+Left / Right: previous / next chapter (not while typing)
        if cmd
            && !m.shift
            && (k == "left" || k == "right")
            && !self.any_text_input_focused(window, cx)
        {
            let p = player(cx);
            if p.read(cx).video.is_some() {
                p.update(cx, |pl: &mut Player, cx| {
                    if pl.seek_chapter(if k == "right" { 1 } else { -1 }) {
                        if let Some(title) = pl.current_chapter().map(|c| c.title.clone()) {
                            pl.show_osd("list-video", title, cx);
                        } else {
                            cx.notify();
                        }
                    }
                });
            }
            return;
        }
        if (k == "?" || (k == "/" && m.shift))
            && !m.control
            && !m.alt
            && !m.platform
            && !self.any_text_input_focused(window, cx)
        {
            self.dialog = Some(Dialog::Shortcuts);
            cx.notify();
            return;
        }
        if m.control || m.platform || m.alt {
            return;
        }
        if matches!(self.route, Route::Shorts(_))
            && let Ok(page) = self.page.clone().downcast::<shorts::ShortsPage>()
            && (k == "down" || k == "up")
        {
            page.update(cx, |s, cx| {
                s.step(if k == "down" { 1 } else { -1 }, window, cx)
            });
            return;
        }
        // typing in a text field (search, chat, filters, channel search...) isn't a shortcut,
        // while Tab-focused buttons keep single-key playback shortcuts active
        if self.any_text_input_focused(window, cx) {
            return;
        }
        // scrolling from the keyboard: PageUp/PageDown everywhere; the arrows,
        // Home/End and Space too on pages without a big player (on the watch page
        // they seek, change the volume and pause)
        let watching = matches!(self.route, Route::Watch { .. } | Route::Shorts(_));
        let scroll_key = matches!(k, "pageup" | "pagedown")
            || (!watching && matches!(k, "up" | "down" | "home" | "end"))
            || (!watching && k == "space" && player(cx).read(cx).video.is_none());
        if scroll_key && crate::ui::widgets::scroll_page_key(k, m.shift, window) {
            return;
        }
        let p = player(cx);
        if p.read(cx).video.is_none()
            || self.main_view.read(cx).is_locked()
            || p.read(cx).controls_locked
        {
            return;
        }
        let step = store::settings_snapshot().seek_step;
        let held = ev.is_held;
        if k == "space" {
            self.space_down = true;
        }
        let handled = p.update(cx, |pl: &mut Player, cx| {
            let handled = match (k, m.shift) {
                ("space", _) => {
                    // acted on at release (tap) or while held (2x)
                    if held {
                        pl.start_boost();
                        cx.notify();
                    }
                    true
                }
                ("k", false) => {
                    pl.toggle_pause();
                    true
                }
                ("i", true) => {
                    pl.show_stats = !pl.show_stats;
                    cx.notify();
                    true
                }
                ("j", false) => {
                    pl.seek_by(-10.0);
                    pl.show_osd("rewind", "-10s", cx);
                    true
                }
                ("l", false) => {
                    pl.seek_by(10.0);
                    pl.show_osd("fast-forward", "+10s", cx);
                    true
                }
                ("left", _) => {
                    pl.seek_by(-step);
                    pl.show_osd("rewind", format!("-{step:.0}s"), cx);
                    true
                }
                ("right", _) => {
                    pl.seek_by(step);
                    pl.show_osd("fast-forward", format!("+{step:.0}s"), cx);
                    true
                }
                ("up", _) => {
                    let v = (pl.volume + 5.0).round().clamp(0.0, 150.0);
                    pl.set_volume(v);
                    let ic = if v <= 0.0 {
                        "volume-x"
                    } else if v < 50.0 {
                        "volume-1"
                    } else {
                        "volume-2"
                    };
                    pl.show_osd(ic, format!("Volume {v:.0}%"), cx);
                    true
                }
                ("down", _) => {
                    let v = (pl.volume - 5.0).round().clamp(0.0, 150.0);
                    pl.set_volume(v);
                    let ic = if v <= 0.0 {
                        "volume-x"
                    } else if v < 50.0 {
                        "volume-1"
                    } else {
                        "volume-2"
                    };
                    pl.show_osd(ic, format!("Volume {v:.0}%"), cx);
                    true
                }
                ("m", false) => {
                    pl.toggle_mute();
                    let ic = if pl.muted { "volume-x" } else { "volume-2" };
                    let txt = if pl.muted {
                        "Muted".to_string()
                    } else {
                        format!("Volume {:.0}%", pl.volume)
                    };
                    pl.show_osd(ic, txt, cx);
                    true
                }
                ("c", false) => {
                    let next = if pl.caption.is_some() {
                        None
                    } else {
                        let lang = store::settings_snapshot().captions_lang.clone();
                        pl.streams.as_ref().and_then(|s| {
                            s.captions
                                .iter()
                                .position(|c| c.lang.starts_with(&lang))
                                .or(if s.captions.is_empty() { None } else { Some(0) })
                        })
                    };
                    pl.set_caption(next, cx);
                    true
                }
                (",", false) => {
                    pl.frame_step_osd(false, cx);
                    true
                }
                (".", false) => {
                    pl.frame_step_osd(true, cx);
                    true
                }
                (",", true) | ("<", _) => {
                    let s = pl.speed;
                    pl.set_speed(s - 0.25);
                    let sp = pl.speed;
                    pl.show_osd("gauge", format!("Speed {sp:.2}x"), cx);
                    true
                }
                (".", true) | (">", _) => {
                    let s = pl.speed;
                    pl.set_speed(s + 0.25);
                    let sp = pl.speed;
                    pl.show_osd("gauge", format!("Speed {sp:.2}x"), cx);
                    true
                }
                ("home", _) => {
                    pl.seek_to(0.0);
                    true
                }
                ("end", _) => {
                    let d = pl.duration;
                    if d > 1.0 {
                        pl.seek_to(d - 1.0);
                    }
                    true
                }
                (d, false) if d.len() == 1 && d.chars().all(|c| c.is_ascii_digit()) => {
                    let n: f64 = d.parse().unwrap();
                    let dur = pl.duration;
                    pl.seek_to(dur * n / 10.0);
                    true
                }
                ("p", true) => {
                    if let Some(i) = pl.queue_pos.filter(|i| *i > 0) {
                        pl.play_queue_index(i - 1, cx);
                    }
                    true
                }
                ("a", false) => {
                    let a = !pl.audio_only;
                    pl.set_audio_only(a, cx);
                    pl.show_osd(
                        "headphones",
                        if a { "Audio only on" } else { "Video on" },
                        cx,
                    );
                    true
                }
                ("a", true) => {
                    pl.cycle_ab_loop(cx);
                    true
                }
                ("r", true) => {
                    pl.rotate_video_cw(cx);
                    true
                }
                ("b", false) => {
                    if let Some(v) = pl.video.clone() {
                        let t = pl.time.max(0.0);
                        let label = format!(
                            "Bookmark at {}",
                            crate::api::json::format_duration(t as u64)
                        );
                        store::video_note_add(&v, t, &label);
                        pl.refresh_note_markers();
                        pl.show_osd(
                            "bookmark-plus",
                            format!("Bookmarked {}", crate::api::json::format_duration(t as u64)),
                            cx,
                        );
                    }
                    true
                }
                _ => false,
            };
            if handled {
                cx.notify();
            }
            handled
        });
        if handled {
            return;
        }
        match (k, m.shift) {
            ("f", false) if matches!(self.route, Route::Watch { .. }) => {
                toggle_fullscreen(window, cx);
            }
            ("t", false) if matches!(self.route, Route::Watch { .. }) => {
                cx.global_mut::<UiState>().theater ^= true;
                refresh_all_pages(cx);
            }
            ("z", false) if matches!(self.route, Route::Watch { .. }) => {
                let next = {
                    let ui = cx.global_mut::<UiState>();
                    ui.zen = !ui.zen;
                    ui.zen
                };
                p.update(cx, |pl, cx| {
                    pl.show_osd(
                        "focus",
                        if next {
                            "Focus mode on"
                        } else {
                            "Focus mode off"
                        },
                        cx,
                    )
                });
                refresh_all_pages(cx);
            }
            ("o", true) => {
                crate::ui::pip::toggle(cx);
            }
            ("i", false) => {
                if matches!(self.route, Route::Watch { .. }) {
                    if self.history.is_empty() {
                        self.go(Route::Home, window, cx);
                    } else {
                        self.back(window, cx);
                    }
                } else if let Some(v) = p.read(cx).video.clone() {
                    self.go(
                        Route::Watch {
                            id: v.id,
                            playlist: None,
                            start: None,
                        },
                        window,
                        cx,
                    );
                }
            }
            ("n", true) => play_next(window, cx),
            _ => {}
        }
    }

    // ───── chrome ─────

    fn render_topbar(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let p = pal(cx);
        let can_back = !self.history.is_empty();
        let settings = store::settings_snapshot();
        let compact = window.viewport_size().width < px(1040. * settings.ui_scale.clamp(0.75, 1.5));
        let theme = settings.theme.clone();
        let theme_icon = match theme.as_str() {
            "light" => "sun",
            "system" => "monitor",
            _ => "moon",
        };
        let suggestions = if self.show_suggestions {
            self.all_suggestions()
        } else {
            Vec::new()
        };
        let hist: std::collections::HashSet<String> =
            self.history_suggestions.iter().cloned().collect();
        let sel = self.sel_suggestion;
        let maximized = window.is_maximized();
        div()
            .id("topbar")
            .flex()
            .flex_none()
            .items_center()
            .h(px(64.))
            .pl_4()
            .border_b_1()
            .border_color(p.border)
            .bg(p.bg)
            .child(
                div()
                    .flex()
                    .flex_none()
                    .items_center()
                    .gap_2()
                    .child(icon_button("menu", "menu", cx).on_click(cx.listener(
                        |this, _, window, cx| {
                            let scale = store::settings_snapshot().ui_scale.clamp(0.75, 1.5);
                            if this.drawer_open
                                || matches!(this.route, Route::Watch { .. })
                                || window.viewport_size().width < px(1040. * scale)
                            {
                                this.drawer_open ^= true;
                            } else {
                                cx.global_mut::<UiState>().sidebar_open ^= true;
                            }
                            cx.refresh_windows();
                        },
                    )))
                    .child(
                        icon_button("back", "arrow-left", cx)
                            .when(!can_back, |d| d.opacity(0.35).tab_stop(false))
                            .on_click(cx.listener(|this, _, window, cx| this.back(window, cx))),
                    )
                    .child(
                        icon_button("refresh", "rotate-cw", cx)
                            .on_click(cx.listener(|this, _, window, cx| this.refresh(window, cx))),
                    )
                    .child(
                        div()
                            .id("logo")
                            .focusable()
                            .tab_index(0)
                            .role(Role::Button)
                            .aria_label("WeTube Stream home")
                            .rounded_lg()
                            .border_1()
                            .border_color(transparent_black())
                            .focus_visible(move |s| s.border_color(p.text))
                            .flex()
                            .items_center()
                            .gap_2()
                            .ml_2()
                            .cursor_pointer()
                            .on_click(
                                cx.listener(|this, _, window, cx| this.go(Route::Home, window, cx)),
                            )
                            .child(crate::ui::logo(px(32.)))
                            .when(!compact, |d| d.child(crate::ui::wordmark(cx))),
                    ),
            )
            // only the empty gaps move the window: gpui reports the first matching control
            // area, so a drag area around the buttons would swallow their clicks
            .child(drag_gap("drag-l"))
            .child(
                div()
                    .relative()
                    .flex()
                    .items_center()
                    // YouTube-width search box that gives way on narrow windows
                    .flex_shrink(1.)
                    .min_w(px(120.))
                    .w(px(640.))
                    .child(
                        div()
                            .flex()
                            .flex_1()
                            .h_10()
                            .items_center()
                            .pl_4()
                            .rounded_l_lg()
                            .border_1()
                            .border_color(p.border)
                            .bg(p.surface)
                            .child(Input::new(&self.search).appearance(false).cleanable(true)),
                    )
                    .child(
                        div()
                            .id("search-btn")
                            .focusable()
                            .tab_index(0)
                            .role(Role::Button)
                            .aria_label("Search")
                            .focus_visible(move |s| s.border_color(p.text))
                            .flex()
                            .items_center()
                            .justify_center()
                            .w(px(48.))
                            .h_10()
                            .rounded_r_lg()
                            .border_1()
                            .border_l_0()
                            .border_color(p.border)
                            .bg(p.chip)
                            .cursor_pointer()
                            .hover(move |s| s.bg(p.hover))
                            .child(icon("search").text_color(p.text))
                            .on_click(cx.listener(|this, _, window, cx| {
                                let q = this.search.read(cx).value().to_string();
                                this.submit_search(q, window, cx);
                            })),
                    )
                    .when(!suggestions.is_empty(), |d| {
                        d.child(
                            deferred(
                                div()
                                    .id("suggestions")
                                    .absolute()
                                    .top(px(44.))
                                    .left_0()
                                    .right(px(48.))
                                    .py_2()
                                    .rounded_xl()
                                    .bg(p.surface2)
                                    .border_1()
                                    .border_color(p.border)
                                    .shadow_lg()
                                    .children(suggestions.into_iter().enumerate().map(|(i, s)| {
                                        let is_hist = hist.contains(&s);
                                        let s2 = s.clone();
                                        let s3 = s.clone();
                                        div()
                                            .id(SharedString::from(format!("sug-{i}")))
                                            .flex()
                                            .items_center()
                                            .gap_3()
                                            .px_4()
                                            .py_1p5()
                                            .cursor_pointer()
                                            .when(sel == Some(i), |d| d.bg(p.hover))
                                            .hover(move |st| st.bg(p.hover))
                                            .child(
                                                icon(if is_hist { "history" } else { "search" })
                                                    .size_4()
                                                    .text_color(p.text2),
                                            )
                                            .child(
                                                div()
                                                    .flex_1()
                                                    .text_color(p.text)
                                                    .font_weight(FontWeight::MEDIUM)
                                                    .child(s),
                                            )
                                            .when(is_hist, |d| {
                                                d.child(
                                                    div()
                                                        .id(SharedString::from(format!("sugx-{i}")))
                                                        .text_xs()
                                                        .text_color(p.link)
                                                        .child("Remove")
                                                        .on_mouse_down(
                                                            MouseButton::Left,
                                                            cx.listener(move |this, _, _, cx| {
                                                                cx.stop_propagation();
                                                                store::search_history_remove(&s3);
                                                                let q = this
                                                                    .search
                                                                    .read(cx)
                                                                    .value()
                                                                    .to_string();
                                                                this.update_suggestions(q, cx);
                                                            }),
                                                        ),
                                                )
                                            })
                                            .on_mouse_down(
                                                MouseButton::Left,
                                                cx.listener(move |this, _, window, cx| {
                                                    this.submit_search(s2.clone(), window, cx);
                                                }),
                                            )
                                    })),
                            )
                            .with_priority(2),
                        )
                    }),
            )
            .child(drag_gap("drag-r"))
            .child(
                div()
                    .flex()
                    .flex_none()
                    .items_center()
                    .gap_1()
                    .child(self.render_dl_button(cx))
                    .child({
                        let (running, _, _, _) = crate::remote::status_summary();
                        let active = settings.remote_enabled && running;
                        icon_button("cast-btn", "cast", cx)
                            .aria_label("Remote Cast & QR Pairing")
                            .when(active, |b| b.bg(p.chip).border_color(p.accent))
                            .tooltip(move |window, cx| {
                                gpui_kit::component::tooltip::Tooltip::new(if active {
                                    "WeTube Remote active — click for QR pairing"
                                } else {
                                    "Cast & Remote Pairing"
                                })
                                .build(window, cx)
                            })
                            .on_click(cx.listener(|this, _, _, cx| {
                                this.dialog = Some(Dialog::RemoteCast);
                                cx.notify();
                            }))
                    })
                    .when(!compact, |d| {
                        let incog = store::incognito();
                        d.child(
                            icon_button("incognito-btn", "venetian-mask", cx)
                                .aria_label(crate::i18n::t("topbar.incognito"))
                                .when(incog, |b| b.bg(p.chip).border_color(p.accent))
                                .tooltip(move |window, cx| {
                                    gpui_kit::component::tooltip::Tooltip::new(format!(
                                        "{} (Ctrl+Shift+N)",
                                        crate::i18n::t(if incog {
                                            "topbar.incognito_on"
                                        } else {
                                            "topbar.incognito"
                                        })
                                    ))
                                    .build(window, cx)
                                })
                                .on_click(|_, _, cx| {
                                    let on = store::toggle_incognito();
                                    toast(
                                        cx,
                                        crate::i18n::t(if on {
                                            "topbar.incognito_on"
                                        } else {
                                            "topbar.incognito_off"
                                        }),
                                    );
                                    refresh_all_pages(cx);
                                }),
                        )
                    })
                    .when(!compact, |d| {
                        d.child(
                            icon_button("cmd-palette", "command", cx)
                                .aria_label(crate::i18n::t("topbar.command_palette"))
                                .tooltip(|window, cx| {
                                    gpui_kit::component::tooltip::Tooltip::new(format!(
                                        "{} (Ctrl+Shift+P)",
                                        crate::i18n::t("topbar.command_palette")
                                    ))
                                    .build(window, cx)
                                })
                                .on_click(cx.listener(|this, _, window, cx| {
                                    this.open_command_palette(window, cx)
                                })),
                        )
                    })
                    .child({
                        let cur_lang = settings.ui_language.clone();
                        let cur_name = crate::locale::name(crate::i18n::UI_LANGUAGES, &cur_lang);
                        let tip = format!("{}: {cur_name}", crate::i18n::t("set.ui_lang"));
                        icon_button("lang-menu", "languages", cx)
                            .aria_label(tip.clone())
                            .tooltip(move |window, cx| {
                                gpui_kit::component::tooltip::Tooltip::new(tip.clone())
                                    .build(window, cx)
                            })
                            .on_click(move |ev, window, cx| {
                                let current = store::settings_snapshot().ui_language.clone();
                                let items = crate::i18n::UI_LANGUAGES
                                    .iter()
                                    .map(|(code, name)| {
                                        let code_s = (*code).to_string();
                                        let active = current == *code;
                                        MenuItem::new("languages", *name, move |_, cx| {
                                            let c = code_s.clone();
                                            store::update_settings(|s| s.ui_language = c);
                                            refresh_all_pages(cx);
                                        })
                                        .selected(active)
                                    })
                                    .collect();
                                open_menu(ev.position(), items, window, cx);
                            })
                    })
                    .child(
                        icon_button("theme-menu", theme_icon, cx)
                            .aria_label({
                                let theme_label = match theme.as_str() {
                                    "light" => crate::i18n::t("theme.light"),
                                    "system" => crate::i18n::t("theme.system"),
                                    _ => crate::i18n::t("theme.dark"),
                                };
                                format!("{}: {theme_label}", crate::i18n::t("topbar.appearance"))
                            })
                            .tooltip(|window, cx| {
                                gpui_kit::component::tooltip::Tooltip::new(format!(
                                    "{}: {} / {} / {}",
                                    crate::i18n::t("topbar.appearance"),
                                    crate::i18n::t("theme.light"),
                                    crate::i18n::t("theme.dark"),
                                    crate::i18n::t("theme.system")
                                ))
                                .build(window, cx)
                            })
                            .on_click(move |ev, window, cx| {
                                let current = store::settings_snapshot().theme.clone();
                                let items = [
                                    ("light", "sun", crate::i18n::t("theme.light")),
                                    ("dark", "moon", crate::i18n::t("theme.dark")),
                                    ("system", "monitor", crate::i18n::t("theme.system")),
                                ]
                                .into_iter()
                                .map(|(value, icon, label)| {
                                    MenuItem::new(icon, label, move |window, cx| {
                                        store::update_settings(|s| s.theme = value.into());
                                        apply_theme(Some(window), cx);
                                        refresh_all_pages(cx);
                                    })
                                    .selected(current == value)
                                })
                                .collect();
                                open_menu(ev.position(), items, window, cx);
                            }),
                    )
                    .child(icon_button("settings", "settings", cx).on_click(
                        cx.listener(|this, _, window, cx| this.go(Route::Settings, window, cx)),
                    ))
                    .child(self.account_button(compact, cx))
                    .child(
                        div()
                            .id("drag-c")
                            .w_3()
                            .h(px(64.))
                            .window_control_area(WindowControlArea::Drag),
                    )
                    .child(window_controls(maximized, cx)),
            )
    }

    fn render_sidebar(&mut self, drawer: bool, cx: &mut Context<Self>) -> AnyElement {
        let p = pal(cx);
        let ui = *cx.global::<UiState>();
        let route = self.route.clone();
        let s = store::settings_snapshot();
        let scale = s.ui_scale.clamp(0.75, 1.5);
        if !drawer && (!ui.sidebar_open || ui.viewport.width < px(1040. * scale)) {
            // compact rail
            let rail = |id: &'static str,
                        ic: &'static str,
                        label: &'static str,
                        r: Route,
                        active: bool,
                        cx: &mut Context<Self>| {
                div()
                    .id(id)
                    .focusable()
                    .tab_index(0)
                    .role(Role::Button)
                    .aria_label(label)
                    .aria_selected(active)
                    .border_1()
                    .border_color(transparent_black())
                    .focus_visible(move |s| s.border_color(p.text))
                    .flex()
                    .flex_col()
                    .items_center()
                    .gap_2()
                    .py_3()
                    .w(px(88.))
                    .rounded_lg()
                    .cursor_pointer()
                    .when(active, |d| d.bg(p.chip))
                    .hover(move |s| s.bg(p.hover))
                    .child(
                        icon(ic)
                            .size_5()
                            .text_color(if active { p.text } else { p.text2 }),
                    )
                    .child(div().text_size(px(12.)).text_color(p.text).child(label))
                    .on_click(
                        cx.listener(move |this, _, window, cx| this.go(r.clone(), window, cx)),
                    )
            };
            return div()
                .id("sidebar-rail")
                .flex()
                .flex_col()
                .flex_none()
                .gap_1()
                .w(px(96.))
                .h_full()
                .overflow_y_scroll()
                .px_1()
                .pt_1()
                .child(rail(
                    "r-home",
                    "house",
                    crate::i18n::t("nav.home"),
                    Route::Home,
                    route == Route::Home,
                    cx,
                ))
                .when(!s.hide_shorts, |d| {
                    d.child(rail(
                        "r-shorts",
                        "zap",
                        crate::i18n::t("nav.shorts"),
                        Route::Shorts(None),
                        matches!(route, Route::Shorts(_)),
                        cx,
                    ))
                })
                .child(rail(
                    "r-subs",
                    "tv",
                    crate::i18n::t("nav.subscriptions"),
                    Route::Subscriptions,
                    route == Route::Subscriptions,
                    cx,
                ))
                .child(rail(
                    "r-you",
                    "circle-user",
                    crate::i18n::t("nav.you"),
                    Route::Library,
                    route == Route::Library,
                    cx,
                ))
                .child(rail(
                    "r-dl",
                    "download",
                    crate::i18n::t("nav.downloads"),
                    Route::Downloads,
                    route == Route::Downloads,
                    cx,
                ))
                .into_any_element();
        }
        // one row: icon (or avatar) + label, YouTube-like density
        let row = |id: SharedString, lead: AnyElement, label: String, active: bool| {
            div()
                .id(id)
                .focusable()
                .tab_index(0)
                .role(Role::Button)
                .aria_label(label.clone())
                .aria_selected(active)
                .focus_visible(move |s| s.bg(p.hover).border_color(p.text))
                .flex()
                .flex_none()
                .items_center()
                .gap_3()
                .px_3()
                .h_9()
                .rounded_lg()
                .cursor_pointer()
                .text_sm()
                .text_color(p.text)
                .border_l_2()
                .border_color(if active {
                    p.accent
                } else {
                    transparent_black()
                })
                .when(active, |d| d.bg(p.chip).font_weight(FontWeight::MEDIUM))
                .hover(move |s| s.bg(p.hover))
                .child(
                    div()
                        .flex()
                        .flex_none()
                        .items_center()
                        .justify_center()
                        .size(px(24.))
                        .child(lead),
                )
                .child(div().flex_1().min_w_0().truncate().child(label))
        };
        let ic = |name: &str, active: bool| -> AnyElement {
            icon(name)
                .size_5()
                .text_color(if active { p.text } else { p.text2 })
                .into_any_element()
        };
        let entry = |id: &'static str,
                     name: &'static str,
                     label: &str,
                     r: Route,
                     active: bool,
                     cx: &mut Context<Self>| {
            row(id.into(), ic(name, active), label.to_string(), active)
                .on_click(cx.listener(move |this, _, window, cx| this.go(r.clone(), window, cx)))
        };
        let heading = |title: &str| {
            div()
                .flex()
                .items_center()
                .gap_1()
                .px_3()
                .pt_1()
                .pb_1()
                .text_sm()
                .font_weight(FontWeight::SEMIBOLD)
                .text_color(p.text)
                .child(title.to_string())
        };
        let sep = || div().flex_none().mx_3().my_3().h(px(1.)).bg(p.border);

        let mut col = div()
            .id("sidebar")
            .border_r_1()
            .border_color(p.border)
            .flex()
            .flex_col()
            .flex_none()
            .w(px(240.))
            .h_full()
            .px_2()
            .pt_2()
            .pb_24()
            .overflow_y_scroll()
            .child(entry(
                "s-home",
                "house",
                crate::i18n::t("nav.home"),
                Route::Home,
                route == Route::Home,
                cx,
            ))
            .when(!s.hide_shorts, |d| {
                d.child(entry(
                    "s-shorts",
                    "zap",
                    crate::i18n::t("nav.shorts"),
                    Route::Shorts(None),
                    matches!(route, Route::Shorts(_)),
                    cx,
                ))
            })
            .child(entry(
                "s-subs",
                "tv",
                crate::i18n::t("nav.subscriptions"),
                Route::Subscriptions,
                route == Route::Subscriptions,
                cx,
            ))
            .child(sep())
            .child(
                heading(crate::i18n::t("nav.you"))
                    .id("s-you")
                    .cursor_pointer()
                    .rounded_lg()
                    .h_9()
                    .hover(move |s| s.bg(p.hover))
                    .child(icon("chevron-right").size_4().text_color(p.text))
                    .on_click(
                        cx.listener(|this, _, window, cx| this.go(Route::Library, window, cx)),
                    ),
            )
            .child(entry(
                "s-hist",
                "history",
                crate::i18n::t("nav.history"),
                Route::History,
                route == Route::History,
                cx,
            ))
            .child(entry(
                "s-pl",
                "list-video",
                crate::i18n::t("nav.playlists"),
                Route::Library,
                route == Route::Library,
                cx,
            ));
        for pl in store::playlists().into_iter().filter(|p| p.protected) {
            let name = if pl.name == "Watch later" {
                "clock"
            } else {
                "thumbs-up"
            };
            let disp = if pl.name == "Watch later" {
                crate::i18n::t("nav.watch_later").to_string()
            } else if pl.name == "Favorites" {
                crate::i18n::t("nav.favorites").to_string()
            } else {
                pl.name.clone()
            };
            let active = route == Route::LocalPlaylist(pl.id);
            let id = pl.id;
            col = col.child(
                row(
                    SharedString::from(format!("s-lp-{id}")),
                    ic(name, active),
                    disp,
                    active,
                )
                .on_click(cx.listener(move |this, _, window, cx| {
                    this.go(Route::LocalPlaylist(id), window, cx)
                })),
            );
        }
        col = col.child(entry(
            "s-dl",
            "download",
            crate::i18n::t("nav.downloads"),
            Route::Downloads,
            route == Route::Downloads,
            cx,
        ));

        let subs = store::subscriptions();
        if !subs.is_empty() {
            const SHOWN: usize = 7;
            col = col.child(sep()).child(
                div()
                    .flex()
                    .items_center()
                    .justify_between()
                    .pr_1()
                    .child(heading(crate::i18n::t("nav.subscriptions")))
                    .child(
                        div()
                            .id("s-manage")
                            .px_2()
                            .py_1()
                            .rounded_md()
                            .text_xs()
                            .text_color(p.text2)
                            .cursor_pointer()
                            .hover(move |s| s.bg(p.hover).text_color(p.text))
                            .child(crate::i18n::t("nav.manage"))
                            .on_click(cx.listener(|this, _, window, cx| {
                                this.go(Route::Channels, window, cx)
                            })),
                    ),
            );
            let n = if self.subs_expanded {
                subs.len()
            } else {
                subs.len().min(SHOWN)
            };
            for sub in subs.iter().take(n) {
                let cid = sub.channel_id.clone();
                let active = route == Route::Channel(cid.clone());
                col = col.child(
                    row(
                        SharedString::from(format!("s-sub-{}", sub.channel_id)),
                        avatar(sub.avatar.as_deref(), px(24.), &sub.name, cx),
                        sub.name.clone(),
                        active,
                    )
                    .on_click(cx.listener(move |this, _, window, cx| {
                        this.go(Route::Channel(cid.clone()), window, cx)
                    })),
                );
            }
            if subs.len() > SHOWN {
                let expanded = self.subs_expanded;
                col = col.child(
                    row(
                        "s-subs-more".into(),
                        icon(if expanded {
                            "chevron-up"
                        } else {
                            "chevron-down"
                        })
                        .size_5()
                        .text_color(p.text)
                        .into_any_element(),
                        if expanded {
                            "Show fewer".into()
                        } else {
                            format!("Show {} more", subs.len() - SHOWN)
                        },
                        false,
                    )
                    .on_click(cx.listener(|this, _, _, cx| {
                        this.subs_expanded ^= true;
                        cx.notify();
                    })),
                );
            }
        }
        if !s.hide_explore {
            col = col
                .child(sep())
                .child(heading(crate::i18n::t("nav.explore")));
            let icons = [
                "music",
                "gamepad-2",
                "newspaper",
                "trophy",
                "radio",
                "shirt",
                "lightbulb",
            ];
            for (i, (name, _)) in innertube::EXPLORE.iter().enumerate() {
                let active = route == Route::Explore(i);
                col = col.child(
                    row(
                        SharedString::from(format!("s-ex-{i}")),
                        ic(icons.get(i).copied().unwrap_or("compass"), active),
                        name.to_string(),
                        active,
                    )
                    .on_click(cx.listener(move |this, _, window, cx| {
                        this.go(Route::Explore(i), window, cx)
                    })),
                );
            }
        }
        col = col.child(sep()).child(entry(
            "s-set",
            "settings",
            crate::i18n::t("nav.settings"),
            Route::Settings,
            route == Route::Settings,
            cx,
        ));
        col.into_any_element()
    }

    /// Full navigation as a slide-over while watching or in a narrow window.
    fn render_drawer(&mut self, cx: &mut Context<Self>) -> Option<AnyElement> {
        if !self.drawer_open {
            return None;
        }
        let p = pal(cx);
        let side = self.render_sidebar(true, cx);
        let top_off = px(64. + if self.tabs.len() >= 2 { 38. } else { 0. });
        Some(
            div()
                .absolute()
                .left_0()
                .right_0()
                .bottom_0()
                .top(top_off)
                .flex()
                .child(
                    div()
                        .id("drawer")
                        .h_full()
                        .bg(p.bg)
                        .border_r_1()
                        .border_color(p.border)
                        .shadow_2xl()
                        .occlude()
                        .child(side),
                )
                .child(
                    div()
                        .id("drawer-scrim")
                        .flex_1()
                        .h_full()
                        .bg(hsla(0., 0., 0., 0.45))
                        .occlude()
                        .on_click(cx.listener(|this, _, _, cx| {
                            this.drawer_open = false;
                            cx.notify();
                        })),
                )
                .into_any_element(),
        )
    }

    fn is_audio_dock_player(pr: &Player) -> bool {
        let Some(v) = &pr.video else {
            return false;
        };
        pr.local_file
            .as_deref()
            .is_some_and(|p| downloads::is_audio_ext(std::path::Path::new(p)))
            || (v.id.starts_with("local:") && pr.audio_only)
    }

    fn render_mini_player(&mut self, cx: &mut Context<Self>) -> Option<AnyElement> {
        let p = pal(cx);
        let pl = player(cx);
        let (video, is_audio_dock, paused, time, duration, repeat_mode) = {
            let pr = pl.read(cx);
            let v = pr.video.clone()?;
            (
                v,
                Self::is_audio_dock_player(pr),
                pr.paused,
                pr.time,
                pr.duration,
                pr.repeat_mode,
            )
        };
        if matches!(self.route, Route::Watch { .. } | Route::Shorts(_)) {
            return None;
        }
        if crate::ui::pip::handle(cx).is_some() {
            return None;
        }
        let id = video.id.clone();
        if is_audio_dock {
            let frac = if duration > 0.0 {
                (time / duration).clamp(0.0, 1.0) as f32
            } else {
                0.0
            };
            let cur_s = crate::api::json::format_duration(time.max(0.0) as u64);
            let tot_s = crate::api::json::format_duration(duration.max(0.0) as u64);
            let rep_icon = if repeat_mode == crate::player::controller::RepeatMode::One {
                "repeat-1"
            } else {
                "repeat"
            };
            let rep_on = repeat_mode != crate::player::controller::RepeatMode::Off;
            let nav_id = id.clone();
            let dock_b = self.dock_bar_bounds.clone();
            let dock_b2 = self.dock_bar_bounds.clone();
            return Some(
                div()
                    .id("music-dock")
                    .occlude()
                    .absolute()
                    .left(px(16.))
                    .right(px(16.))
                    .bottom(px(12.))
                    .h(px(64.))
                    .rounded_xl()
                    .overflow_hidden()
                    .bg(p.surface2)
                    .shadow_2xl()
                    .border_1()
                    .border_color(p.border)
                    .flex()
                    .flex_col()
                    .child(
                        div()
                            .id("md-seek")
                            .relative()
                            .w_full()
                            .h(px(6.))
                            .bg(p.chip)
                            .cursor_pointer()
                            .child(div().h_full().w(relative(frac)).bg(p.accent))
                            .child(
                                canvas(move |b, _, _| dock_b.set(b), |_, _, _, _| {})
                                    .absolute()
                                    .size_full(),
                            )
                            .on_mouse_down(MouseButton::Left, move |ev: &MouseDownEvent, _, cx| {
                                cx.stop_propagation();
                                let b = dock_b2.get();
                                if b.size.width > px(0.) && duration > 0.0 {
                                    let f = ((f32::from(ev.position.x - b.origin.x))
                                        / f32::from(b.size.width))
                                    .clamp(0.0, 1.0)
                                        as f64;
                                    player(cx).update(cx, |p, cx| {
                                        p.seek_to(f * duration);
                                        cx.notify();
                                    });
                                }
                            }),
                    )
                    .child(
                        div()
                            .flex_1()
                            .flex()
                            .items_center()
                            .justify_between()
                            .px_4()
                            .gap_3()
                            .child(
                                div()
                                    .id("md-open")
                                    .flex()
                                    .items_center()
                                    .gap_3()
                                    .flex_1()
                                    .min_w_0()
                                    .cursor_pointer()
                                    .on_click(cx.listener(move |this, _, window, cx| {
                                        this.go(
                                            Route::Watch {
                                                id: nav_id.clone(),
                                                playlist: None,
                                                start: None,
                                            },
                                            window,
                                            cx,
                                        );
                                    }))
                                    .child(
                                        div()
                                            .size(px(38.))
                                            .flex_none()
                                            .rounded_lg()
                                            .bg(p.chip)
                                            .flex()
                                            .items_center()
                                            .justify_center()
                                            .child(icon("music").size_5().text_color(p.accent_fg)),
                                    )
                                    .child(
                                        div()
                                            .flex()
                                            .flex_col()
                                            .min_w_0()
                                            .child(
                                                div()
                                                    .text_sm()
                                                    .font_weight(FontWeight::SEMIBOLD)
                                                    .text_color(p.text)
                                                    .truncate()
                                                    .child(video.title),
                                            )
                                            .child(
                                                div()
                                                    .text_xs()
                                                    .text_color(p.text2)
                                                    .truncate()
                                                    .child(format!(
                                                        "{} • {cur_s} / {tot_s}",
                                                        video.channel_name
                                                    )),
                                            ),
                                    ),
                            )
                            .child(
                                div()
                                    .flex()
                                    .flex_none()
                                    .items_center()
                                    .gap_1()
                                    .child(icon_button("md-prev", "skip-back", cx).on_click(
                                        |_, _, cx| {
                                            player(cx).update(cx, |p, cx| p.play_prev(cx));
                                        },
                                    ))
                                    .child(
                                        icon_button(
                                            "md-play",
                                            if paused { "play" } else { "pause" },
                                            cx,
                                        )
                                        .bg(p.chip)
                                        .on_click(
                                            |_, _, cx| {
                                                player(cx).update(cx, |p, cx| {
                                                    p.toggle_pause();
                                                    cx.notify();
                                                });
                                            },
                                        ),
                                    )
                                    .child(icon_button("md-next", "skip-forward", cx).on_click(
                                        |_, window, cx| {
                                            let jumped = player(cx).update(cx, |p, cx| {
                                                if let Some(pos) = p.queue_pos
                                                    && pos + 1 < p.queue.len()
                                                {
                                                    p.play_queue_index(pos + 1, cx);
                                                    return true;
                                                }
                                                if p.repeat_mode
                                                    == crate::player::controller::RepeatMode::All
                                                    && !p.queue.is_empty()
                                                    && p.queue_pos.is_some()
                                                {
                                                    p.play_queue_index(0, cx);
                                                    return true;
                                                }
                                                false
                                            });
                                            if !jumped {
                                                play_next(window, cx);
                                            }
                                        },
                                    ))
                                    .child(
                                        icon_button("md-rep", rep_icon, cx)
                                            .when(rep_on, |b| b.text_color(p.accent_fg).bg(p.chip))
                                            .on_click(|_, _, cx| {
                                                player(cx)
                                                    .update(cx, |p, cx| p.cycle_repeat_mode(cx));
                                            }),
                                    )
                                    .child(icon_button("md-close", "x", cx).on_click(
                                        |_, _, cx| {
                                            player(cx).update(cx, |p, cx| p.stop(cx));
                                        },
                                    )),
                            ),
                    )
                    .into_any_element(),
            );
        }
        let (right, bottom, w) = self.mini_geom;
        let h = w * 9.0 / 16.0;
        let start = |resize: bool| {
            cx.listener(move |this: &mut Self, ev: &MouseDownEvent, _, cx| {
                cx.stop_propagation();
                let (right, bottom, w) = this.mini_geom;
                this.mini_drag = Some(MiniDrag {
                    resize,
                    start: ev.position,
                    right,
                    bottom,
                    w,
                    moved: false,
                });
                cx.notify();
            })
        };
        Some(
            div()
                .absolute()
                .right(px(right))
                .bottom(px(bottom))
                .w(px(w))
                .rounded_xl()
                .overflow_hidden()
                .bg(p.surface2)
                .shadow_2xl()
                .border_1()
                .border_color(p.border)
                .child(div().w_full().h(px(h)).child(self.mini_view.clone()))
                .child(
                    div()
                        .id("mini-info")
                        .flex()
                        .flex_col()
                        .px_3()
                        .py_2()
                        // drag to move; a click without dragging opens the video
                        .cursor_grab()
                        .on_mouse_down(MouseButton::Left, start(false))
                        .on_click(cx.listener(move |this, _, window, cx| {
                            if std::mem::take(&mut this.mini_dragged) {
                                return;
                            }
                            let pl = this
                                .history
                                .iter()
                                .rev()
                                .chain(this.forward.iter().rev())
                                .find_map(|(r, _)| match r {
                                    Route::Watch {
                                        id: vid,
                                        playlist: Some(pl),
                                        ..
                                    } if *vid == id => Some(pl.clone()),
                                    _ => None,
                                });
                            this.go(
                                Route::Watch {
                                    id: id.clone(),
                                    playlist: pl,
                                    start: None,
                                },
                                window,
                                cx,
                            )
                        }))
                        .child(
                            div()
                                .text_sm()
                                .font_weight(FontWeight::SEMIBOLD)
                                .text_color(p.text)
                                .truncate()
                                .child(video.title.clone()),
                        )
                        .child(
                            div()
                                .text_xs()
                                .text_color(p.text2)
                                .truncate()
                                .child(video.channel_name.clone()),
                        ),
                )
                // resize from the top and left edges (the player is anchored bottom-right);
                // thin strips, so the player's own buttons stay clickable
                .child(
                    div()
                        .id("mini-resize-top")
                        .absolute()
                        .top_0()
                        .left(px(6.))
                        .right_0()
                        .h(px(4.))
                        .cursor(CursorStyle::ResizeUpDown)
                        .on_mouse_down(MouseButton::Left, start(true)),
                )
                .child(
                    div()
                        .id("mini-resize-left")
                        .absolute()
                        .top(px(6.))
                        .left_0()
                        .bottom_0()
                        .w(px(4.))
                        .cursor(CursorStyle::ResizeLeftRight)
                        .on_mouse_down(MouseButton::Left, start(true)),
                )
                .child(
                    div()
                        .id("mini-resize-corner")
                        .absolute()
                        .top_0()
                        .left_0()
                        .size(px(6.))
                        .cursor(CursorStyle::ResizeUpLeftDownRight)
                        .on_mouse_down(MouseButton::Left, start(true)),
                )
                .into_any_element(),
        )
    }

    /// While the mini player is dragged: a layer over the whole window that follows
    /// the pointer (so nothing underneath reacts) and ends the drag on release.
    fn render_mini_drag(&mut self, cx: &mut Context<Self>) -> Option<AnyElement> {
        self.mini_drag.as_ref()?;
        Some(
            div()
                .id("mini-drag")
                .absolute()
                .inset_0()
                .occlude()
                .cursor(if self.mini_drag.as_ref().is_some_and(|d| d.resize) {
                    CursorStyle::ResizeUpLeftDownRight
                } else {
                    CursorStyle::ClosedHand
                })
                .on_mouse_move(cx.listener(|this, ev: &MouseMoveEvent, window, cx| {
                    let Some(d) = this.mini_drag.as_mut() else {
                        return;
                    };
                    if ev.pressed_button != Some(MouseButton::Left) {
                        this.end_mini_drag(cx);
                        return;
                    }
                    let dx: f32 = (ev.position.x - d.start.x).into();
                    let dy: f32 = (ev.position.y - d.start.y).into();
                    if dx.abs() + dy.abs() > 4.0 {
                        d.moved = true;
                    }
                    let vp = window.viewport_size();
                    let (vw, vh): (f32, f32) = (vp.width.into(), vp.height.into());
                    let (right, bottom, w) = if d.resize {
                        // the edge moved furthest decides (the top edge in width units)
                        let delta = if dx.abs() >= (dy * 16.0 / 9.0).abs() {
                            dx
                        } else {
                            dy * 16.0 / 9.0
                        };
                        let w = (d.w - delta).clamp(
                            MINI_MIN_W,
                            (vw - d.right - 8.0).clamp(MINI_MIN_W, MINI_MAX_W),
                        );
                        (d.right, d.bottom, w)
                    } else {
                        (d.right - dx, d.bottom - dy, d.w)
                    };
                    this.mini_geom = clamp_mini((right, bottom, w), vw, vh);
                    cx.notify();
                }))
                .on_mouse_up(
                    MouseButton::Left,
                    cx.listener(|this, _, _, cx| this.end_mini_drag(cx)),
                )
                .on_mouse_up_out(
                    MouseButton::Left,
                    cx.listener(|this, _, _, cx| this.end_mini_drag(cx)),
                )
                .into_any_element(),
        )
    }

    fn end_mini_drag(&mut self, cx: &mut Context<Self>) {
        if let Some(d) = self.mini_drag.take() {
            self.mini_dragged = d.moved;
            let (r, b, w) = self.mini_geom;
            store::kv_set("mini_geom", &format!("{r:.0},{b:.0},{w:.0}"));
        }
        cx.notify();
    }

    fn render_menu(&mut self, cx: &mut Context<Self>) -> Option<AnyElement> {
        let p = pal(cx);
        let menu = cx.global::<OpenMenu>().clone();
        let (pos, items) = menu.items?;
        let focus = menu.focus;
        let viewport = cx.global::<UiState>().viewport;
        let scale = store::settings_snapshot().ui_scale.clamp(0.75, 1.5);
        let max_w = (viewport.width - px(16.))
            .max(px(200.))
            .min(px(480. * scale));
        let min_w = px(240. * scale).min(max_w);
        let max_h = (viewport.height * 0.7).max(px(160.));
        let key_focus = focus.clone();
        let key_scroll = menu.scroll.clone();
        Some(
            deferred(
                anchored()
                    .position(pos)
                    .snap_to_window_with_margin(px(8.))
                    .child(
                        div()
                            .id("ctx-menu")
                            .role(Role::Menu)
                            .occlude()
                            .flex()
                            .flex_col()
                            .min_w(min_w)
                            .max_w(max_w)
                            .max_h(max_h)
                            .overflow_y_scroll()
                            .track_scroll(&menu.scroll)
                            .py_2()
                            .rounded_xl()
                            .bg(p.surface2)
                            .border_1()
                            .border_color(p.border)
                            .shadow_xl()
                            .on_mouse_down_out(|_, window, cx| close_menu(false, window, cx))
                            .on_key_down(move |ev, window, cx| {
                                let current = key_focus
                                    .iter()
                                    .position(|f| f.is_focused(window))
                                    .unwrap_or(0);
                                if let Some(i) = menu_nav_index(
                                    ev.keystroke.key.as_str(),
                                    current,
                                    key_focus.len(),
                                ) {
                                    window.focus(&key_focus[i], cx);
                                    key_scroll.scroll_to_item(i);
                                    window.refresh();
                                    cx.stop_propagation();
                                    return;
                                }
                                if matches!(ev.keystroke.key.as_str(), "escape" | "tab") {
                                    close_menu(true, window, cx);
                                    if ev.keystroke.key == "tab" {
                                        if ev.keystroke.modifiers.shift {
                                            window.focus_prev(cx);
                                        } else {
                                            window.focus_next(cx);
                                        }
                                    }
                                    cx.stop_propagation();
                                }
                            })
                            .children(items.into_iter().enumerate().map(|(i, it)| {
                                let act = it.action.clone();
                                div()
                                    .id(SharedString::from(format!("mi-{i}")))
                                    .track_focus(&focus[i])
                                    .tab_index(0)
                                    .role(if it.selected.is_some() {
                                        Role::MenuItemRadio
                                    } else {
                                        Role::MenuItem
                                    })
                                    .aria_label(it.label.clone())
                                    .when_some(it.selected, |d, selected| {
                                        d.aria_toggled(if selected {
                                            Toggled::True
                                        } else {
                                            Toggled::False
                                        })
                                    })
                                    .border_1()
                                    .border_color(transparent_black())
                                    .focus_visible(move |s| s.bg(p.hover).border_color(p.text))
                                    .flex()
                                    .flex_none()
                                    .w_full()
                                    .items_center()
                                    .gap_4()
                                    .px_4()
                                    .h_9()
                                    .cursor_pointer()
                                    .text_sm()
                                    .text_color(p.text)
                                    .hover(move |s| s.bg(p.hover))
                                    .when(!it.icon.is_empty(), |d| {
                                        d.child(icon(it.icon).size_5().text_color(p.text))
                                    })
                                    .child(
                                        div().flex_1().min_w_0().truncate().child(it.label.clone()),
                                    )
                                    .when(it.selected == Some(true), |d| {
                                        d.child(icon("check").size_4().text_color(p.text))
                                    })
                                    .on_click(move |_, window, cx| {
                                        close_menu(true, window, cx);
                                        act(window, cx);
                                        cx.refresh_windows();
                                    })
                            })),
                    ),
            )
            .with_priority(3)
            .into_any_element(),
        )
    }

    fn render_update(&mut self, cx: &mut Context<Self>) -> AnyElement {
        use crate::updater::Status;
        let p = pal(cx);
        let status = cx
            .default_global::<crate::updater::Updates>()
            .status
            .clone();
        let (rel, progress) = match status {
            Status::Available(r) => (r, None),
            Status::Downloading(r, f) => (r, Some(f)),
            _ => {
                return div()
                    .p_5()
                    .text_sm()
                    .text_color(p.text2)
                    .child("No update available")
                    .into_any_element();
            }
        };
        // release notes are Markdown; long ones are cut at a line break
        let mut notes = strip_download_section(&rel.notes.replace("\r\n", "\n"));
        if notes.chars().count() > 2400 {
            let cut: String = notes.chars().take(2400).collect();
            notes = cut
                .rsplit_once('\n')
                .map(|(a, _)| a.to_string())
                .unwrap_or(cut)
                + "\n\n…";
        }
        let has_installer = rel
            .asset
            .as_ref()
            .map(crate::updater::supports_in_app_update)
            .unwrap_or(false);
        let size = rel
            .asset
            .as_ref()
            .map(|a| a.size)
            .filter(|s| *s > 0)
            .map(|s| format!("{:.0} MB", s as f64 / 1_048_576.0));
        let version = rel
            .name
            .trim_start_matches("WeTube Stream")
            .trim()
            .trim_start_matches('v')
            .to_string();
        let accent = crate::ui::app_icon::icon_accent(store::settings_snapshot().accent);
        let [c0, _, c2] = crate::ui::app_icon::accent_stops(accent);
        let mut meta = vec![format!("You have {}", crate::updater::current_version())];
        if rel.prerelease {
            meta.push("Pre-release".into());
        }
        if let Some(sz) = size {
            meta.push(sz);
        }

        // hero: accent gradient, glowing logo, the new version in big type
        let hero = div()
            .relative()
            .flex()
            .flex_col()
            .items_center()
            .gap_2()
            .pt_8()
            .pb_6()
            .px_6()
            .overflow_hidden()
            .bg(linear_gradient(
                135.,
                linear_color_stop(rgb(c0), 0.),
                linear_color_stop(rgb(c2), 1.),
            ))
            // soft light spots
            .child(
                div()
                    .absolute()
                    .top(px(-60.))
                    .left(px(-40.))
                    .size(px(180.))
                    .rounded_full()
                    .bg(hsla(0., 0., 1., 0.12)),
            )
            .child(
                div()
                    .absolute()
                    .bottom(px(-80.))
                    .right(px(-30.))
                    .size(px(220.))
                    .rounded_full()
                    .bg(hsla(0., 0., 0., 0.12)),
            )
            .child(
                div()
                    .relative()
                    .size(px(84.))
                    .flex()
                    .items_center()
                    .justify_center()
                    .child(
                        div()
                            .absolute()
                            .inset_0()
                            .rounded_full()
                            .bg(hsla(0., 0., 1., 0.25))
                            .with_animation(
                                "upd-glow",
                                Animation::new(std::time::Duration::from_millis(1800))
                                    .repeat()
                                    .with_easing(pulsating_between(0.0, 1.0)),
                                |d, t| d.opacity(0.25 + 0.55 * t),
                            ),
                    )
                    .child(crate::ui::logo(px(64.))),
            )
            .child({
                let hero_fg = rgb(contrast_for_gradient(c0, c2));
                div()
                    .flex()
                    .flex_col()
                    .items_center()
                    .gap_2()
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .gap_1p5()
                            .mt_2()
                            .px_3()
                            .py_0p5()
                            .rounded_full()
                            .bg(hsla(0., 0., 1., 0.18))
                            .text_xs()
                            .font_weight(FontWeight::SEMIBOLD)
                            .text_color(hero_fg)
                            .child(icon("sparkles").size_3p5().text_color(hero_fg))
                            .child("New version"),
                    )
                    .child(
                        div()
                            .text_3xl()
                            .font_weight(FontWeight::BOLD)
                            .text_color(hero_fg)
                            .child(format!("WeTube Stream {version}")),
                    )
                    .child(
                        div()
                            .text_sm()
                            .text_color(hero_fg.opacity(0.94))
                            .child(meta.join("  ·  ")),
                    )
            });

        let mut body = div().flex().flex_col().gap_4().p_6();
        if !notes.trim().is_empty() {
            body = body
                .child(
                    div()
                        .text_xs()
                        .font_weight(FontWeight::SEMIBOLD)
                        .text_color(p.text2)
                        .child("WHAT'S NEW"),
                )
                .child(
                    div()
                        .id("upd-notes")
                        .when(notes.len() > 280, |d| d.h(px(230.)))
                        .flex_none()
                        .overflow_y_scroll()
                        .pr_2()
                        .text_sm()
                        .text_color(p.text)
                        .child(
                            gpui_kit::base::TextView::markdown("upd-notes-md", notes)
                                .on_link_click(|url, _, _, _| {
                                    open_web(url.as_ref());
                                }),
                        ),
                );
        }
        if let Some(f) = progress {
            let f = f.clamp(0.0, 1.0);
            body = body.child(
                div()
                    .flex()
                    .flex_col()
                    .gap_2()
                    .child(
                        div()
                            .flex()
                            .justify_between()
                            .text_sm()
                            .child(
                                div()
                                    .text_color(p.text)
                                    .font_weight(FontWeight::MEDIUM)
                                    .child(if f >= 0.999 {
                                        "Installing…"
                                    } else {
                                        "Downloading…"
                                    }),
                            )
                            .child(
                                div()
                                    .text_color(p.text2)
                                    .child(format!("{:.0}%", f * 100.0)),
                            ),
                    )
                    .child(
                        div()
                            .relative()
                            .w_full()
                            .h(px(8.))
                            .rounded_full()
                            .overflow_hidden()
                            .bg(p.hover)
                            .child(
                                div()
                                    .relative()
                                    .h_full()
                                    .rounded_full()
                                    .w(relative(f.max(0.02)))
                                    .bg(linear_gradient(
                                        90.,
                                        linear_color_stop(rgb(c0), 0.),
                                        linear_color_stop(rgb(c2), 1.),
                                    ))
                                    .overflow_hidden()
                                    // moving shine
                                    .child(
                                        div()
                                            .absolute()
                                            .top_0()
                                            .bottom_0()
                                            .w(px(60.))
                                            .bg(linear_gradient(
                                                90.,
                                                linear_color_stop(hsla(0., 0., 1., 0.), 0.),
                                                linear_color_stop(hsla(0., 0., 1., 0.45), 1.),
                                            ))
                                            .with_animation(
                                                "upd-shine",
                                                Animation::new(std::time::Duration::from_millis(
                                                    1200,
                                                ))
                                                .repeat(),
                                                |d, t| d.left(relative(-0.3 + 1.3 * t)),
                                            ),
                                    ),
                            ),
                    )
                    .child(
                        div()
                            .text_xs()
                            .text_color(p.text2)
                            .child("WeTube Stream restarts by itself when it's done."),
                    ),
            );
            return div()
                .flex()
                .flex_col()
                .child(hero)
                .child(body)
                .into_any_element();
        }
        body = body.child(
            div()
                .flex()
                .items_center()
                .justify_between()
                .pt_1()
                .child(
                    div()
                        .flex()
                        .gap_4()
                        .text_sm()
                        .text_color(p.text2)
                        .child(
                            div()
                                .id("upd-skip")
                                .cursor_pointer()
                                .hover(|s| s.text_color(p.text))
                                .child("Skip this version")
                                .on_click(cx.listener(|this, _, _, cx| {
                                    crate::updater::skip(cx);
                                    this.dialog = None;
                                    cx.notify();
                                })),
                        )
                        .child(
                            div()
                                .id("upd-later")
                                .cursor_pointer()
                                .hover(|s| s.text_color(p.text))
                                .child("Later")
                                .on_click(cx.listener(|this, _, _, cx| {
                                    this.dialog = None;
                                    cx.notify();
                                })),
                        ),
                )
                .child({
                    let btn_fg = rgb(contrast_for_gradient(c0, c2));
                    div()
                        .id("upd-go")
                        .flex()
                        .items_center()
                        .gap_2()
                        .h(px(44.))
                        .px_6()
                        .rounded_full()
                        .cursor_pointer()
                        .bg(linear_gradient(
                            90.,
                            linear_color_stop(rgb(c0), 0.),
                            linear_color_stop(rgb(c2), 1.),
                        ))
                        .shadow_lg()
                        .hover(|s| s.opacity(0.92))
                        .active(|s| s.opacity(0.8))
                        .text_color(btn_fg)
                        .font_weight(FontWeight::SEMIBOLD)
                        .child(
                            icon(if has_installer {
                                "download"
                            } else {
                                "external-link"
                            })
                            .size_4()
                            .text_color(btn_fg),
                        )
                        .child(if has_installer {
                            "Update now"
                        } else {
                            "Download"
                        })
                        .on_click(cx.listener(move |this, _, _, cx| {
                            if !has_installer {
                                this.dialog = None;
                            }
                            crate::updater::install(cx);
                            cx.notify();
                        }))
                }),
        );
        div()
            .flex()
            .flex_col()
            .child(hero)
            .child(body)
            .into_any_element()
    }

    fn open_command_palette(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        self.palette_sel = 0;
        let ph = crate::i18n::t("dlg.palette_placeholder");
        self.palette_input = cx.new(|cx| InputState::new(window, cx).placeholder(ph));
        self.palette_sub = Self::subscribe_palette_input(&self.palette_input, window, cx);
        let fh = self.palette_input.read(cx).focus_handle(cx);
        window.focus(&fh, cx);
        self.dialog = Some(Dialog::CommandPalette);
        cx.notify();
    }

    fn palette_commands(&self, cx: &App) -> Vec<PaletteCommand> {
        let mut cmds: Vec<PaletteCommand> = Vec::new();
        let mut add = |icon: &'static str,
                       title: String,
                       category: &'static str,
                       shortcut: Option<&'static str>,
                       f: PaletteAction| {
            cmds.push(PaletteCommand {
                icon,
                title,
                category,
                shortcut,
                action: f,
            });
        };

        for (ic, label, route) in [
            ("house", "Go to Home", Route::Home),
            ("tv", "Go to Subscriptions", Route::Subscriptions),
            ("users", "Manage Channels", Route::Channels),
            ("history", "Go to History", Route::History),
            ("list-video", "Go to Playlists", Route::Library),
            ("zap", "Open Shorts", Route::Shorts(None)),
            ("download", "Go to Downloads", Route::Downloads),
            ("settings", "Open Settings", Route::Settings),
        ] {
            add(
                ic,
                label.into(),
                "Navigation",
                None,
                Arc::new(move |this, window, cx| this.go(route.clone(), window, cx)),
            );
        }

        for (val, ic, label) in [
            ("light", "sun", "Theme: Light"),
            ("dark", "moon", "Theme: Dark"),
            ("system", "monitor", "Theme: Follow system"),
        ] {
            add(
                ic,
                label.into(),
                "Appearance",
                None,
                Arc::new(move |_, window, cx| {
                    store::update_settings(|s| s.theme = val.into());
                    apply_theme(Some(window), cx);
                    refresh_all_pages(cx);
                }),
            );
        }
        for (code, name) in crate::i18n::UI_LANGUAGES {
            let code_s = (*code).to_string();
            add(
                "languages",
                format!("UI Language: {name}"),
                "Appearance",
                None,
                Arc::new(move |_, _, cx| {
                    let c = code_s.clone();
                    store::update_settings(|s| s.ui_language = c);
                    refresh_all_pages(cx);
                }),
            );
        }
        add(
            "venetian-mask",
            if store::incognito() {
                "Disable Incognito session".into()
            } else {
                "Enable Incognito session".into()
            },
            "Privacy",
            Some("Ctrl+Shift+N"),
            Arc::new(|_, _, cx| {
                let on = store::toggle_incognito();
                toast(
                    cx,
                    crate::i18n::t(if on {
                        "topbar.incognito_on"
                    } else {
                        "topbar.incognito_off"
                    }),
                );
                refresh_all_pages(cx);
            }),
        );
        add(
            "contrast",
            if store::settings_snapshot().oled_black {
                "Disable OLED pure black".into()
            } else {
                "Enable OLED pure black".into()
            },
            "Appearance",
            None,
            Arc::new(|_, window, cx| {
                store::update_settings(|s| s.oled_black ^= true);
                apply_theme(Some(window), cx);
                refresh_all_pages(cx);
            }),
        );
        add(
            "shield",
            if store::settings_snapshot().high_contrast {
                "Disable High contrast".into()
            } else {
                "Enable High contrast".into()
            },
            "Appearance",
            None,
            Arc::new(|_, window, cx| {
                store::update_settings(|s| s.high_contrast ^= true);
                apply_theme(Some(window), cx);
                refresh_all_pages(cx);
            }),
        );
        add(
            "database",
            crate::i18n::t("set.optimize_db").into(),
            "Maintenance",
            None,
            Arc::new(|_, _, cx| match store::optimize_db() {
                Ok(res) => toast(cx, format!("Database optimized ({res})")),
                Err(e) => toast(cx, format!("Optimize failed: {e}")),
            }),
        );
        add(
            "download",
            crate::i18n::t("set.backup_now").into(),
            "Maintenance",
            None,
            Arc::new(|_, _, cx| match store::run_backup_snapshot(5) {
                Ok(path) => toast(cx, format!("Backup saved to {}", path.display())),
                Err(e) => toast(cx, format!("Backup failed: {e}")),
            }),
        );
        add(
            "activity",
            crate::i18n::t("set.diag_report").into(),
            "Maintenance",
            None,
            Arc::new(|_, _, cx| {
                let ytdlp = crate::api::streams::ytdlp_path();
                let ffmpeg = crate::downloads::ffmpeg_path().is_some();
                match store::export_diagnostic_report(
                    ytdlp.as_deref(),
                    ffmpeg,
                    crate::player::mpv::available(),
                ) {
                    Ok(path) => {
                        toast(cx, format!("Diagnostic report saved to {}", path.display()));
                        let _ = open::that(store::data_dir());
                    }
                    Err(e) => toast(cx, format!("Diagnostic export failed: {e}")),
                }
            }),
        );
        add(
            "zap",
            if store::settings_snapshot().audio_silence_skip {
                "Disable Silence skipper".into()
            } else {
                "Enable Silence skipper".into()
            },
            "Studio",
            None,
            Arc::new(|_, _, cx| {
                let next = !store::settings_snapshot().audio_silence_skip;
                store::update_settings(|s| s.audio_silence_skip = next);
                player(cx).update(cx, |p, cx| {
                    p.apply_settings(cx);
                    p.show_osd("zap", crate::i18n::t("player.silence_skip"), cx);
                });
            }),
        );
        add(
            "audio-waveform",
            if store::settings_snapshot().audio_compressor {
                "Disable Podcast compressor".into()
            } else {
                "Enable Podcast compressor".into()
            },
            "Studio",
            None,
            Arc::new(|_, _, cx| {
                let next = !store::settings_snapshot().audio_compressor;
                store::update_settings(|s| s.audio_compressor = next);
                player(cx).update(cx, |p, cx| {
                    p.apply_settings(cx);
                    p.show_osd("audio-waveform", crate::i18n::t("player.compressor"), cx);
                });
            }),
        );

        let pl = player(cx).read(cx);
        if pl.video.is_some() {
            add(
                if pl.paused { "play" } else { "pause" },
                if pl.paused {
                    "Play video".into()
                } else {
                    "Pause video".into()
                },
                "Playback",
                Some("K"),
                Arc::new(|_, _, cx| {
                    player(cx).update(cx, |p, cx| {
                        p.toggle_pause();
                        cx.notify();
                    });
                }),
            );
            add(
                "rectangle-horizontal",
                "Toggle Theater mode".into(),
                "Studio",
                Some("T"),
                Arc::new(|_, _, cx| {
                    cx.global_mut::<UiState>().theater ^= true;
                    cx.refresh_windows();
                }),
            );
            add(
                "headphones",
                if pl.audio_only {
                    "Show video (disable Audio only)".into()
                } else {
                    "Switch to Audio only".into()
                },
                "Studio",
                Some("A"),
                Arc::new(|_, _, cx| {
                    player(cx).update(cx, |p, cx| {
                        let a = !p.audio_only;
                        p.set_audio_only(a, cx);
                        p.show_osd(
                            "headphones",
                            if a { "Audio only on" } else { "Video on" },
                            cx,
                        );
                    });
                }),
            );
            add(
                "audio-waveform",
                if store::settings_snapshot().stable_volume {
                    "Disable Stable volume".into()
                } else {
                    "Enable Stable volume".into()
                },
                "Studio",
                None,
                Arc::new(|_, _, cx| {
                    let next = !store::settings_snapshot().stable_volume;
                    store::update_settings(|s| s.stable_volume = next);
                    player(cx).update(cx, |p, cx| {
                        p.apply_settings(cx);
                        p.show_osd(
                            "audio-waveform",
                            if next {
                                "Stable volume on"
                            } else {
                                "Stable volume off"
                            },
                            cx,
                        );
                    });
                }),
            );
            add(
                "audio-lines",
                "Cycle Audio preset (EQ)".into(),
                "Studio",
                None,
                Arc::new(|_, _, cx| {
                    let cur = store::settings_snapshot().audio_preset.clone();
                    let list = crate::player::controller::AUDIO_PRESETS;
                    let idx = list.iter().position(|(k, _)| *k == cur).unwrap_or(0);
                    let (next_k, next_l) = list[(idx + 1) % list.len()];
                    store::update_settings(|s| s.audio_preset = next_k.into());
                    player(cx).update(cx, |p, cx| {
                        p.apply_settings(cx);
                        p.show_osd("audio-lines", format!("EQ: {next_l}"), cx);
                    });
                }),
            );
            add(
                "repeat-1",
                "Cycle / clear A–B Loop".into(),
                "Studio",
                Some("Shift+A"),
                Arc::new(|_, _, cx| {
                    player(cx).update(cx, |p, cx| p.cycle_ab_loop(cx));
                }),
            );
            if pl.ab_loop.is_some() {
                add(
                    "x",
                    crate::i18n::t("player.clear_ab").into(),
                    "Studio",
                    None,
                    Arc::new(|_, _, cx| {
                        player(cx).update(cx, |p, cx| p.clear_ab_loop(cx));
                    }),
                );
            }
            for mins in [15u64, 30] {
                add(
                    "timer",
                    format!("Sleep timer: {mins} minutes"),
                    "Studio",
                    None,
                    Arc::new(move |_, _, cx| {
                        player(cx).update(cx, |p, cx| p.set_sleep_minutes(mins, cx));
                    }),
                );
            }
            add(
                "timer",
                "Sleep timer: End of video".into(),
                "Studio",
                None,
                Arc::new(|_, _, cx| {
                    player(cx).update(cx, |p, cx| p.set_sleep_end_of_video(cx));
                }),
            );
            if pl.sleep_timer.is_some() {
                add(
                    "x",
                    "Cancel sleep timer".into(),
                    "Studio",
                    None,
                    Arc::new(|_, _, cx| {
                        player(cx).update(cx, |p, cx| p.cancel_sleep_timer(cx));
                    }),
                );
            }
            add(
                "bookmark-plus",
                "Bookmark current timestamp".into(),
                "Studio",
                Some("B"),
                Arc::new(|_, _, cx| {
                    player(cx).update(cx, |p, cx| {
                        if let Some(v) = p.video.clone() {
                            let t = p.time.max(0.0);
                            let label = format!(
                                "Bookmark at {}",
                                crate::api::json::format_duration(t as u64)
                            );
                            store::video_note_add(&v, t, &label);
                            p.refresh_note_markers();
                            p.show_osd(
                                "bookmark-plus",
                                format!(
                                    "Bookmarked {}",
                                    crate::api::json::format_duration(t as u64)
                                ),
                                cx,
                            );
                        }
                    });
                }),
            );
            add(
                "picture-in-picture",
                "Toggle Picture-in-Picture".into(),
                "Studio",
                Some("Shift+O"),
                Arc::new(|_, _, cx| crate::ui::pip::toggle(cx)),
            );
            add(
                "focus",
                "Toggle Focus / Zen mode".into(),
                "Studio",
                Some("Z"),
                Arc::new(|_, _, cx| {
                    let next = {
                        let ui = cx.global_mut::<UiState>();
                        ui.zen = !ui.zen;
                        ui.zen
                    };
                    player(cx).update(cx, |p, cx| {
                        p.show_osd(
                            "focus",
                            if next {
                                "Focus mode on"
                            } else {
                                "Focus mode off"
                            },
                            cx,
                        )
                    });
                    cx.refresh_windows();
                }),
            );
            add(
                "scroll-text",
                "Toggle Transcript panel".into(),
                "Studio",
                None,
                Arc::new(|_, _, cx| crate::ui::pages::watch::toggle_transcript(cx)),
            );
            add(
                "bookmark",
                "Toggle Video notes panel".into(),
                "Studio",
                None,
                Arc::new(|_, _, cx| crate::ui::pages::watch::toggle_notes(cx)),
            );
            add(
                "rotate-cw",
                "Rotate video 90°".into(),
                "Studio",
                Some("Shift+R"),
                Arc::new(|_, _, cx| player(cx).update(cx, |p, cx| p.rotate_video_cw(cx))),
            );
            add(
                "flip-horizontal-2",
                if pl.video_mirror {
                    "Mirror / Flip H: off".into()
                } else {
                    "Mirror / Flip H: on".into()
                },
                "Studio",
                None,
                Arc::new(|_, _, cx| player(cx).update(cx, |p, cx| p.toggle_mirror(cx))),
            );
            if pl.picture_modified() {
                add(
                    "rotate-ccw",
                    "Reset picture & geometry".into(),
                    "Studio",
                    None,
                    Arc::new(|_, _, cx| {
                        player(cx).update(cx, |p, cx| {
                            p.reset_picture();
                            p.show_osd("rotate-ccw", "Picture reset", cx);
                        });
                    }),
                );
            }
            add(
                "audio-waveform",
                "Audio sync −50ms".into(),
                "Studio",
                None,
                Arc::new(|_, _, cx| player(cx).update(cx, |p, cx| p.adjust_audio_delay(-0.05, cx))),
            );
            add(
                "audio-waveform",
                "Audio sync +50ms".into(),
                "Studio",
                None,
                Arc::new(|_, _, cx| player(cx).update(cx, |p, cx| p.adjust_audio_delay(0.05, cx))),
            );
            if pl.audio_delay.abs() > 0.001 {
                add(
                    "rotate-ccw",
                    "Reset audio sync".into(),
                    "Studio",
                    None,
                    Arc::new(|_, _, cx| player(cx).update(cx, |p, cx| p.reset_audio_delay(cx))),
                );
            }
            if let Some(vid) = pl.video.as_ref().map(|v| v.id.clone()) {
                let notes = store::video_notes_for(&vid);
                if !notes.is_empty() {
                    let vtitle = pl
                        .video
                        .as_ref()
                        .map(|v| v.title.clone())
                        .unwrap_or_default();
                    let md = crate::ui::pages::watch::format_notes_markdown(&vid, &vtitle, &notes);
                    add(
                        "copy",
                        "Copy video notes as Markdown".into(),
                        "Studio",
                        None,
                        Arc::new(move |_, _, cx| {
                            copy_to_clipboard(md.clone(), cx);
                            toast(cx, "Notes copied as Markdown");
                        }),
                    );
                }
            }
            add(
                "activity",
                "Toggle Stats for nerds".into(),
                "Playback",
                Some("Shift+I"),
                Arc::new(|_, _, cx| {
                    player(cx).update(cx, |p, cx| {
                        p.show_stats = !p.show_stats;
                        cx.notify();
                    });
                }),
            );
            add(
                "camera",
                "Take video screenshot".into(),
                "Playback",
                None,
                Arc::new(|_, _, cx| {
                    player(cx).update(cx, |p, cx| p.screenshot(cx));
                }),
            );
        }

        add(
            "plus",
            crate::i18n::t("tab.new").to_string(),
            "Tabs",
            Some(if cfg!(target_os = "macos") {
                "Cmd+T"
            } else {
                "Ctrl+T"
            }),
            Arc::new(|this, window, cx| this.new_tab(Route::Home, true, window, cx)),
        );
        if !self.closed_tabs.is_empty() {
            add(
                "rotate-ccw",
                "Reopen closed tab".into(),
                "Tabs",
                Some("Ctrl+Shift+T"),
                Arc::new(|this, window, cx| this.reopen_closed_tab(window, cx)),
            );
        }
        for (i, tab) in self.tabs.iter().enumerate() {
            if i == self.active_tab {
                continue;
            }
            let label = Self::tab_label(&tab.route, cx);
            let id = tab.id;
            add(
                Self::tab_icon(&tab.route),
                format!("Switch to tab: {label}"),
                "Tabs",
                None,
                Arc::new(move |this, window, cx| {
                    if let Some(pos) = this.tabs.iter().position(|t| t.id == id) {
                        this.switch_tab(pos, window, cx);
                    }
                }),
            );
        }

        for plist in store::playlists() {
            let pid = plist.id;
            add(
                "list-video",
                format!("Open playlist: {}", plist.name),
                "Library",
                None,
                Arc::new(move |this, window, cx| this.go(Route::LocalPlaylist(pid), window, cx)),
            );
        }

        for h in store::history_list("", 5) {
            let vid = h.video.id.clone();
            add(
                "history",
                format!("History: {}", h.video.title),
                "History",
                None,
                Arc::new(move |this, window, cx| {
                    this.go(
                        Route::Watch {
                            id: vid.clone(),
                            playlist: None,
                            start: None,
                        },
                        window,
                        cx,
                    )
                }),
            );
        }

        for sub in store::subscriptions().into_iter().take(5) {
            let cid = sub.channel_id.clone();
            add(
                "tv",
                format!("Channel: {}", sub.name),
                "Subscriptions",
                None,
                Arc::new(move |this, window, cx| this.go(Route::Channel(cid.clone()), window, cx)),
            );
        }

        add(
            "clock",
            if store::settings_snapshot().show_continue_watching {
                "Hide Continue watching on Home".into()
            } else {
                "Show Continue watching on Home".into()
            },
            "Home",
            None,
            Arc::new(|_, _, cx| {
                store::update_settings(|s| s.show_continue_watching = !s.show_continue_watching);
                refresh_all_pages(cx);
            }),
        );

        add(
            "keyboard",
            "Keyboard shortcuts".into(),
            "Help",
            Some("?"),
            Arc::new(|this, window, cx| {
                window.focus(&this.focus, cx);
                this.dialog = Some(Dialog::Shortcuts);
                cx.notify();
            }),
        );
        if cfg!(windows) {
            add(
                "monitor",
                if store::settings_snapshot().minimize_to_tray {
                    "Disable Minimize to system tray".into()
                } else {
                    "Enable Minimize to system tray".into()
                },
                "Desktop",
                None,
                Arc::new(|_, _, cx| {
                    store::update_settings(|s| s.minimize_to_tray ^= true);
                    let s = store::settings_snapshot();
                    crate::os_desktop::sync_settings(
                        s.minimize_to_tray,
                        s.global_media_keys,
                        s.accent,
                    );
                    refresh_all_pages(cx);
                }),
            );
            add(
                "headphones",
                if store::settings_snapshot().global_media_keys {
                    "Disable Global media keys".into()
                } else {
                    "Enable Global media keys".into()
                },
                "Desktop",
                None,
                Arc::new(|_, _, cx| {
                    store::update_settings(|s| s.global_media_keys ^= true);
                    let s = store::settings_snapshot();
                    crate::os_desktop::sync_settings(
                        s.minimize_to_tray,
                        s.global_media_keys,
                        s.accent,
                    );
                    refresh_all_pages(cx);
                }),
            );
        }
        add(
            "sparkles",
            "Cycle Video sharpen (Off / Subtle / Crisp)".into(),
            "Studio",
            None,
            Arc::new(|_, _, cx| {
                let next = match store::settings_snapshot().video_sharpen.as_str() {
                    "off" => "subtle",
                    "subtle" => "crisp",
                    _ => "off",
                };
                store::update_settings(|s| s.video_sharpen = next.into());
                player(cx).update(cx, |p, cx| {
                    p.apply_settings(cx);
                    p.show_osd("sparkles", format!("Sharpen: {next}"), cx);
                });
                refresh_all_pages(cx);
            }),
        );
        add(
            "x",
            "Quit WeTube Stream".into(),
            "Desktop",
            None,
            Arc::new(|_, _, cx| {
                player(cx).update(cx, |p, _| p.save_progress(true));
                crate::os_desktop::mark_quitting();
                crate::remote::stop();
                crate::os_desktop::shutdown();
                cx.quit();
            }),
        );

        cmds
    }

    fn filtered_commands(&self, cx: &App) -> Vec<PaletteCommand> {
        let mut all = self.palette_commands(cx);
        let q = self.palette_input.read(cx).value().to_string();
        let pairs: Vec<(&str, &str)> = all.iter().map(|c| (c.title.as_str(), c.category)).collect();
        let idxs = filter_command_indices(&q, &pairs);
        let mut opts: Vec<Option<PaletteCommand>> = all.drain(..).map(Some).collect();
        idxs.into_iter().filter_map(|i| opts[i].take()).collect()
    }

    fn run_selected_palette_command(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        let cmds = self.filtered_commands(cx);
        if let Some(cmd) = cmds.into_iter().nth(self.palette_sel) {
            self.dialog = None;
            window.focus(&self.focus, cx);
            (cmd.action)(self, window, cx);
            cx.notify();
        }
    }

    fn render_command_palette(&self, cx: &mut Context<Self>) -> AnyElement {
        let p = pal(cx);
        let cmds = self.filtered_commands(cx);
        let sel = self.palette_sel.min(cmds.len().saturating_sub(1));
        let mut list = div()
            .id("cp-list")
            .flex()
            .flex_col()
            .gap_0p5()
            .max_h(px(340.))
            .overflow_y_scroll();
        if cmds.is_empty() {
            list = list.child(
                div()
                    .py_6()
                    .text_center()
                    .text_sm()
                    .text_color(p.text2)
                    .child("No matching commands"),
            );
        } else {
            for (i, cmd) in cmds.into_iter().enumerate() {
                let active = i == sel;
                let act = cmd.action.clone();
                list = list.child(
                    div()
                        .id(SharedString::from(format!("cp-{i}")))
                        .flex()
                        .flex_none()
                        .items_center()
                        .gap_3()
                        .px_3()
                        .h_10()
                        .rounded_lg()
                        .cursor_pointer()
                        .when(active, |d| d.bg(p.hover))
                        .hover(move |s| s.bg(p.hover))
                        .child(icon(cmd.icon).size_4().text_color(if active {
                            p.accent_fg
                        } else {
                            p.text2
                        }))
                        .child(
                            div()
                                .flex_1()
                                .min_w_0()
                                .truncate()
                                .text_sm()
                                .text_color(p.text)
                                .child(cmd.title),
                        )
                        .child(div().text_xs().text_color(p.text3).child(cmd.category))
                        .when_some(cmd.shortcut, |d, sc| d.child(crate::ui::keycap(sc, cx)))
                        .on_click(cx.listener(move |this, _, window, cx| {
                            this.dialog = None;
                            window.focus(&this.focus, cx);
                            act(this, window, cx);
                            cx.notify();
                        })),
                );
            }
        }
        div()
            .flex()
            .flex_col()
            .gap_3()
            .child(
                div()
                    .flex()
                    .items_center()
                    .gap_2()
                    .px_3()
                    .h_10()
                    .rounded_lg()
                    .border_1()
                    .border_color(p.border)
                    .bg(p.bg)
                    .child(icon("command").size_4().text_color(p.text2))
                    .child(
                        div().flex_1().min_w_0().child(
                            Input::new(&self.palette_input)
                                .appearance(false)
                                .cleanable(true),
                        ),
                    )
                    .child(crate::ui::keycap("Esc", cx)),
            )
            .child(list)
            .into_any_element()
    }

    fn render_shortcuts(&self, cx: &mut Context<Self>) -> AnyElement {
        let p = pal(cx);
        let group = |title: &'static str, rows: &[(&'static str, &'static str)]| {
            let mut col = div().flex().flex_col().gap_2().child(
                div()
                    .text_xs()
                    .font_weight(FontWeight::SEMIBOLD)
                    .text_color(p.text2)
                    .child(title),
            );
            for (keys, desc) in rows {
                col = col.child(
                    div()
                        .flex()
                        .items_center()
                        .justify_between()
                        .gap_4()
                        .py_1()
                        .border_b_1()
                        .border_color(p.border)
                        .child(div().text_sm().text_color(p.text).child(*desc))
                        .child(crate::ui::keycap(*keys, cx)),
                );
            }
            col
        };
        div()
            .flex()
            .flex_col()
            .gap_4()
            .child(
                div()
                    .flex()
                    .items_center()
                    .justify_between()
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .gap_2p5()
                            .child(icon("keyboard").size_5().text_color(p.text))
                            .child(
                                div()
                                    .text_lg()
                                    .font_weight(FontWeight::SEMIBOLD)
                                    .text_color(p.text)
                                    .child(crate::i18n::t("dlg.shortcuts")),
                            ),
                    )
                    .child(icon_button("sc-close", "x", cx).on_click(cx.listener(
                        |this, _, window, cx| {
                            this.dialog = None;
                            window.focus(&this.focus, cx);
                            cx.notify();
                        },
                    ))),
            )
            .child(group(
                crate::i18n::t("dlg.playback"),
                &[
                    ("Space / K", "Play / pause (hold Space for 2x)"),
                    ("J / L", "Seek −10s / +10s"),
                    ("Left / Right", "Seek by configured step"),
                    ("Up / Down", "Volume ±5% (0–150%)"),
                    ("Shift+Scroll", "Adjust volume over video"),
                    ("M", "Mute / unmute"),
                    ("C", "Toggle captions"),
                    ("< / >", "Decrease / increase playback speed"),
                    (", / .", "Frame step backward / forward (paused)"),
                    ("Ctrl+Left / Right", "Previous / next chapter"),
                    ("0–9", "Jump to 0%–90% of video"),
                ],
            ))
            .child(group(
                crate::i18n::t("dlg.studio_view"),
                &[
                    ("F", "Toggle fullscreen"),
                    ("T", "Toggle theater mode"),
                    ("Z", "Toggle Focus / Zen mode"),
                    ("A", "Toggle audio-only stage"),
                    ("Shift+A", "Set / cycle / clear A–B loop"),
                    ("Shift+R", "Rotate video 90°"),
                    ("B", "Bookmark current timestamp"),
                    ("I", "Miniplayer / return to watch page"),
                    ("Shift+P / Shift+N", "Previous / next video in queue"),
                    ("Shift+O", "Toggle Picture-in-Picture window"),
                    ("Shift+I", "Toggle Stats for nerds"),
                ],
            ))
            .child(group(
                crate::i18n::t("dlg.nav_tabs"),
                &[
                    (
                        if cfg!(target_os = "macos") {
                            "Cmd+Shift+P"
                        } else {
                            "Ctrl+Shift+P"
                        },
                        "Command palette",
                    ),
                    (
                        if cfg!(target_os = "macos") {
                            "Cmd+Shift+N"
                        } else {
                            "Ctrl+Shift+N"
                        },
                        "Toggle Incognito session",
                    ),
                    ("?", "Show keyboard shortcuts"),
                    (
                        if cfg!(target_os = "macos") {
                            "/ or Cmd+K"
                        } else {
                            "/ or Ctrl+K"
                        },
                        "Focus search",
                    ),
                    ("Alt+Left / Right", "Back / forward"),
                    (
                        if cfg!(target_os = "macos") {
                            "Cmd+T / Cmd+W"
                        } else {
                            "Ctrl+T / Ctrl+W"
                        },
                        "New tab / close tab",
                    ),
                    (
                        if cfg!(target_os = "macos") {
                            "Cmd+Shift+T"
                        } else {
                            "Ctrl+Shift+T"
                        },
                        "Reopen closed tab",
                    ),
                    (
                        if cfg!(target_os = "macos") {
                            "Ctrl+Tab / Cmd+1–9"
                        } else {
                            "Ctrl+Tab / Ctrl+1–9"
                        },
                        "Switch tabs",
                    ),
                    (
                        if cfg!(target_os = "macos") {
                            "F5 / Cmd+R"
                        } else {
                            "F5 / Ctrl+R"
                        },
                        "Refresh current page",
                    ),
                ],
            ))
            .into_any_element()
    }

    fn render_remote_cast(&mut self, cx: &mut Context<Self>) -> AnyElement {
        let p = pal(cx);
        let s = store::settings_snapshot();
        let (running, port, ips, pin) = crate::remote::status_summary();
        let active = s.remote_enabled && running;
        let uri = crate::remote::pairing_uri();
        let addr_str = if ips.is_empty() {
            format!("127.0.0.1:{port}")
        } else {
            ips.iter()
                .map(|ip| format!("{ip}:{port}"))
                .collect::<Vec<_>>()
                .join("  •  ")
        };

        let cached_qr = if let Some((cached_uri, cached_img)) = &self.qr_cache
            && cached_uri == &uri
        {
            Some(cached_img.clone())
        } else if let Some(code) = crate::qr::QrCode::encode(uri.as_bytes()) {
            let rgba = code.to_rgba_image(6, 4);
            let next_img = Arc::new(RenderImage::new(smallvec::smallvec![image::Frame::new(
                rgba
            )]));
            if let Some((_, old_img)) = self.qr_cache.replace((uri.clone(), next_img.clone())) {
                cx.drop_image(old_img, None);
            }
            Some(next_img)
        } else {
            None
        };

        let qr_widget: AnyElement = if let Some(qr_img) = cached_qr {
            div()
                .p_1()
                .bg(white())
                .border_1()
                .border_color(p.border)
                .child(img(ImageSource::Render(qr_img)).w(px(204.)).h(px(204.)))
                .into_any_element()
        } else {
            div()
                .p_4()
                .rounded_xl()
                .bg(p.surface2)
                .text_xs()
                .text_color(p.text2)
                .child("Pair URI too long for QR matrix — use Copy Pair Link below.")
                .into_any_element()
        };

        let uri_copy = uri.clone();
        div()
            .flex()
            .flex_col()
            .gap_4()
            .child(
                div()
                    .flex()
                    .items_center()
                    .justify_between()
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .gap_2()
                            .child(icon("cast").size_5().text_color(if active { p.accent_fg } else { p.text2 }))
                            .child(div().text_lg().font_weight(FontWeight::BOLD).text_color(p.text).child("Cast & Remote Control"))
                            .child(
                                div()
                                    .px_2p5()
                                    .py_0p5()
                                    .rounded_full()
                                    .text_xs()
                                    .font_weight(FontWeight::SEMIBOLD)
                                    .bg(if active { p.accent } else { p.chip })
                                    .text_color(if active { p.on_accent } else { p.text2 })
                                    .child(if active { "Active" } else { "Paused" }),
                            ),
                    )
                    .child(icon_button("dlg-cast-close", "x", cx).on_click(cx.listener(|this, _, window, cx| {
                        this.dialog = None;
                        window.focus(&this.focus, cx);
                        cx.notify();
                    }))),
            )
            .child(
                div()
                    .flex()
                    .flex_wrap()
                    .items_center()
                    .gap_5()
                    .child(qr_widget)
                    .child(
                        div()
                            .flex_1()
                            .min_w_0()
                            .flex()
                            .flex_col()
                            .gap_2p5()
                            .child(
                                div()
                                    .text_sm()
                                    .font_weight(FontWeight::SEMIBOLD)
                                    .text_color(p.text)
                                    .child(crate::remote::device_display_name()),
                            )
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(p.text2)
                                    .child(format!("LAN Address: {addr_str}")),
                            )
                            .child(
                                div()
                                    .flex()
                                    .items_center()
                                    .gap_2()
                                    .child(div().text_xs().text_color(p.text2).child("Pairing PIN:"))
                                    .child(
                                        div()
                                            .px_2p5()
                                            .py_1()
                                            .rounded_md()
                                            .bg(p.surface2)
                                            .border_1()
                                            .border_color(p.border)
                                            .text_sm()
                                            .font_weight(FontWeight::BOLD)
                                            .text_color(p.text)
                                            .child(if s.remote_require_pin { pin } else { "PIN Disabled".into() }),
                                    ),
                            )
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(p.text2)
                                    .child("Scan with WeTube Stream Android -> Cast or paste the wetube://pair link."),
                            )
                            .child(
                                div()
                                    .flex()
                                    .flex_wrap()
                                    .gap_2()
                                    .pt_1()
                                    .child(pill("rc-toggle", Some("cast"), if s.remote_enabled { "Pause Remote" } else { "Enable Remote" }, cx).on_click(cx.listener(|_, _, _, cx| {
                                        let next = !store::settings_snapshot().remote_enabled;
                                        store::update_settings(|st| st.remote_enabled = next);
                                        let ok = crate::remote::reload();
                                        toast(cx, if !next { "WeTube Remote paused" } else if ok { "WeTube Remote active" } else { "Failed to bind remote port" });
                                        cx.notify();
                                    })))
                                    .child(pill("rc-new-pin", Some("rotate-cw"), "New PIN", cx).on_click(cx.listener(|_, _, _, cx| {
                                        let next = store::regenerate_remote_pin();
                                        crate::remote::clear_paired_tokens();
                                        toast(cx, format!("New Remote PIN: {next}"));
                                        cx.notify();
                                    })))
                                    .child(pill("rc-copy-uri", Some("share"), "Copy Pair Link", cx).on_click(move |_, _, cx| {
                                        copy_to_clipboard(uri_copy.clone(), cx);
                                    })),
                            ),
                    ),
            )
            .into_any_element()
    }

    fn render_dialog(&mut self, cx: &mut Context<Self>) -> Option<AnyElement> {
        let p = pal(cx);
        let d = self.dialog.as_ref()?;
        let wide = matches!(d, Dialog::SignIn | Dialog::WebSignIn);
        let extra_wide = matches!(
            d,
            Dialog::CommandPalette | Dialog::Shortcuts | Dialog::RemoteCast
        );
        let hero = matches!(d, Dialog::Update);
        let body: AnyElement = match d {
            Dialog::SignIn => self.render_sign_in(cx),
            Dialog::WebSignIn => self.render_web_sign_in(cx),
            Dialog::CommandPalette => self.render_command_palette(cx),
            Dialog::Shortcuts => self.render_shortcuts(cx),
            Dialog::RemoteCast => self.render_remote_cast(cx),
            Dialog::SaveToPlaylist(v) => {
                let v = v.clone();
                let pls = store::playlists();
                div()
                    .flex()
                    .flex_col()
                    .gap_1()
                    .child(
                        div()
                            .text_base()
                            .font_weight(FontWeight::SEMIBOLD)
                            .text_color(p.text)
                            .pb_2()
                            .child("Save video to…"),
                    )
                    .children(pls.into_iter().map(|pl| {
                        let contains = store::playlist_contains(pl.id, &v.id);
                        let v2 = v.clone();
                        div()
                            .id(SharedString::from(format!("dlg-pl-{}", pl.id)))
                            .flex()
                            .items_center()
                            .gap_3()
                            .py_2()
                            .px_2()
                            .rounded_md()
                            .cursor_pointer()
                            .hover(move |s| s.bg(p.hover))
                            .child(
                                icon(if contains { "square-check" } else { "square" })
                                    .text_color(p.text),
                            )
                            .child(
                                div()
                                    .flex_1()
                                    .text_sm()
                                    .text_color(p.text)
                                    .child(pl.name.clone()),
                            )
                            .child(
                                icon(if pl.protected { "lock" } else { "globe-lock" })
                                    .size_4()
                                    .text_color(p.text3),
                            )
                            .on_click(cx.listener(move |_, _, _, cx| {
                                if store::playlist_contains(pl.id, &v2.id) {
                                    store::playlist_remove(pl.id, &v2.id);
                                    toast(cx, format!("Removed from {}", pl.name));
                                } else {
                                    store::playlist_add(pl.id, &v2);
                                    toast(cx, format!("Saved to {}", pl.name));
                                }
                                cx.notify();
                            }))
                    }))
                    .child(
                        div()
                            .id("dlg-new")
                            .flex()
                            .items_center()
                            .gap_3()
                            .mt_2()
                            .py_2()
                            .px_2()
                            .rounded_md()
                            .cursor_pointer()
                            .hover(move |s| s.bg(p.hover))
                            .child(icon("plus").text_color(p.text))
                            .child(
                                div()
                                    .text_sm()
                                    .text_color(p.text)
                                    .child("Create new playlist"),
                            )
                            .on_click(cx.listener(move |this, _, window, cx| {
                                let v3 = v.clone();
                                this.dialog = None;
                                cx.notify();
                                let v4 = v3.clone();
                                cx.defer_in(window, move |_, window, cx| {
                                    prompt_text(
                                        "New playlist",
                                        "Playlist name",
                                        window,
                                        cx,
                                        move |name, _, cx| {
                                            let id = store::playlist_create(&name);
                                            store::playlist_add(id, &v4);
                                            toast(cx, format!("Saved to {name}"));
                                        },
                                    );
                                });
                            })),
                    )
                    .into_any_element()
            }
            Dialog::TextPrompt { title, submit, .. } => div()
                .flex()
                .flex_col()
                .gap_4()
                .child(
                    div()
                        .text_base()
                        .font_weight(FontWeight::SEMIBOLD)
                        .text_color(p.text)
                        .child(title.clone()),
                )
                .child(
                    div()
                        .border_b_1()
                        .border_color(p.text2)
                        .pb_1()
                        .child(Input::new(&self.dialog_input).appearance(false)),
                )
                .child(
                    div()
                        .flex()
                        .justify_end()
                        .gap_2()
                        .child(pill("dlg-cancel", None, "Cancel", cx).on_click(cx.listener(
                            |this, _, _, cx| {
                                this.dialog = None;
                                cx.notify();
                            },
                        )))
                        .child(primary_pill("dlg-ok", None, submit.clone(), cx).on_click(
                            cx.listener(|this, _, window, cx| {
                                let v = this.dialog_input.read(cx).value().to_string();
                                if let Some(Dialog::TextPrompt { on_submit, .. }) =
                                    this.dialog.take()
                                    && !v.trim().is_empty()
                                {
                                    on_submit(v.trim().to_string(), window, cx);
                                }
                                cx.notify();
                            }),
                        )),
                )
                .into_any_element(),
            Dialog::Update => self.render_update(cx),
            Dialog::Confirm {
                title,
                body,
                confirm,
                ..
            } => div()
                .flex()
                .flex_col()
                .gap_4()
                .child(
                    div()
                        .text_base()
                        .font_weight(FontWeight::SEMIBOLD)
                        .text_color(p.text)
                        .child(title.clone()),
                )
                .child(div().text_sm().text_color(p.text2).child(body.clone()))
                .child(
                    div()
                        .flex()
                        .justify_end()
                        .gap_2()
                        .child(pill("dlg-cancel", None, "Cancel", cx).on_click(cx.listener(
                            |this, _, _, cx| {
                                this.dialog = None;
                                cx.notify();
                            },
                        )))
                        .child(danger_pill("dlg-ok", None, confirm.clone(), cx).on_click(
                            cx.listener(|this, _, window, cx| {
                                if let Some(Dialog::Confirm { on_confirm, .. }) = this.dialog.take()
                                {
                                    on_confirm(window, cx);
                                }
                                cx.notify();
                            }),
                        )),
                )
                .into_any_element(),
        };
        Some(
            deferred(
                div()
                    .id("dialog-backdrop")
                    .absolute()
                    .inset_0()
                    .flex()
                    .items_center()
                    .justify_center()
                    .bg(hsla(0., 0., 0., 0.5))
                    .occlude()
                    .on_click(cx.listener(|this, _, _, cx| {
                        this.dialog = None;
                        cx.notify();
                    }))
                    .child({
                        let vp = cx.global::<UiState>().viewport;
                        let reduced_motion = store::settings_snapshot().reduced_motion;
                        let card = div()
                            .id("dialog")
                            .w(px(if extra_wide {
                                560.
                            } else if hero {
                                520.
                            } else if wide {
                                420.
                            } else {
                                380.
                            }))
                            .max_w((vp.width - px(32.)).max(px(280.)))
                            .max_h(
                                (vp.height - px(32.))
                                    .max(px(240.))
                                    .min(px(if hero || extra_wide { 640. } else { 520. })),
                            )
                            .when(!hero, |d| d.overflow_y_scroll().p_5())
                            .when(hero, |d| d.overflow_hidden())
                            .rounded(px(if hero { 20. } else { 12. }))
                            .bg(p.surface2)
                            .shadow_2xl()
                            .on_click(|_, _, cx| cx.stop_propagation())
                            .child(body);
                        if reduced_motion {
                            card.into_any_element()
                        } else {
                            // open: fade in while rising a little
                            card.with_animation(
                                "dialog-in",
                                Animation::new(std::time::Duration::from_millis(220))
                                    .with_easing(ease_out_quint()),
                                |d, t| d.opacity(t).mt(px((1. - t) * 18.)),
                            )
                            .into_any_element()
                        }
                    }),
            )
            .with_priority(4)
            .into_any_element(),
        )
    }

    fn render_toasts(&mut self, cx: &mut Context<Self>) -> impl IntoElement {
        let p = pal(cx);
        let reduced_motion = store::settings_snapshot().reduced_motion;
        let max_width = (cx.global::<UiState>().viewport.width - px(32.))
            .max(px(240.))
            .min(px(560.));
        let toasts = cx.default_global::<Toasts>().items.clone();
        let dock_visible = !matches!(self.route, Route::Watch { .. } | Route::Shorts(_))
            && crate::ui::pip::handle(cx).is_none()
            && Self::is_audio_dock_player(player(cx).read(cx));
        deferred(
            div()
                .absolute()
                .left_4()
                .when(dock_visible, |d| d.bottom(px(88.)))
                .when(!dock_visible, |d| d.bottom_4())
                .flex()
                .flex_col()
                .gap_2()
                .children(toasts.into_iter().map(|t| {
                    let anim_id = SharedString::from(format!("toast-in-{}", t.id));
                    let card = div()
                        .flex()
                        .flex_wrap()
                        .items_center()
                        .gap_4()
                        .px_4()
                        .py_3()
                        .rounded_lg()
                        .max_w(max_width)
                        .border_1()
                        .border_color(p.border)
                        .bg(p.surface2)
                        .text_sm()
                        .text_color(p.text)
                        .shadow_lg()
                        .child(div().flex_1().min_w(px(160.)).child(t.text.clone()))
                        .when_some(t.action.clone(), |d, (label, f)| {
                            let id = t.id;
                            d.child(
                                pill(SharedString::from(format!("toast-{id}")), None, label, cx)
                                    .text_color(p.link)
                                    .on_click(move |_, window, cx| {
                                        f(window, cx);
                                        cx.default_global::<Toasts>().items.retain(|x| x.id != id);
                                        cx.refresh_windows();
                                    }),
                            )
                        })
                        .children(t.extra.clone().into_iter().enumerate().map(
                            |(i, (label, f))| {
                                let id = t.id;
                                pill(
                                    SharedString::from(format!("toast-{id}-{i}")),
                                    None,
                                    label,
                                    cx,
                                )
                                .text_color(p.link)
                                .on_click(move |_, window, cx| {
                                    f(window, cx);
                                    cx.default_global::<Toasts>().items.retain(|x| x.id != id);
                                    cx.refresh_windows();
                                })
                            },
                        ));
                    if reduced_motion {
                        card.into_any_element()
                    } else {
                        card.with_animation(
                            anim_id,
                            Animation::new(std::time::Duration::from_millis(240))
                                .with_easing(ease_out_quint()),
                            |d, t| d.opacity(t).ml(px((1. - t) * -24.)),
                        )
                        .into_any_element()
                    }
                })),
        )
        .with_priority(5)
    }
}

impl Render for AppView {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        crate::perf::add(&crate::perf::APP_RENDERS, 1);
        crate::display::mark_drawn();
        {
            static FIRST: std::sync::Once = std::sync::Once::new();
            FIRST.call_once(|| crate::perf::mark("first frame"));
        }
        if std::mem::take(&mut self.reload_page) {
            // account changed: feeds that depend on it are rebuilt (the watch page keeps playing)
            if matches!(
                self.route,
                Route::Home | Route::Subscriptions | Route::Channels
            ) {
                self.page = build_page(&self.route, window, cx);
            }
        }
        if let Some(id) = self.pending_watch_sync.take()
            && let Route::Watch {
                id: cur, playlist, ..
            } = &self.route
            && *cur != id
        {
            let r = Route::Watch {
                id,
                playlist: playlist.clone(),
                start: None,
            };
            let page = build_page(&r, window, cx);
            let old = std::mem::replace(&mut self.route, r);
            let old_page = std::mem::replace(&mut self.page, page);
            self.history.push((old, old_page));
            if self.history.len() > 50 {
                self.history.remove(0);
            }
            self.forward.clear();
            window.set_window_title(&format!("{} - WeTube Stream", self.route.title()));
            self.save_session_tabs();
        }
        let win_fs = window.is_fullscreen();
        if win_fs != self.last_win_fs {
            self.last_win_fs = win_fs;
            cx.global_mut::<UiState>().fullscreen = win_fs;
        }
        let p = pal(cx);
        let st_snap = store::settings_snapshot();
        if st_snap.ui_language != self.last_lang {
            self.last_lang = st_snap.ui_language.clone();
            if self.search.read(cx).value().is_empty()
                && !self.search.read(cx).focus_handle(cx).is_focused(window)
            {
                let ph = crate::i18n::t("topbar.search_placeholder");
                self.search = cx.new(|cx| InputState::new(window, cx).placeholder(ph));
                self.search_sub = Self::subscribe_search_input(&self.search, window, cx);
            }
        }
        let scale = st_snap.ui_scale.clamp(0.75, 1.5);
        let reduced_motion = st_snap.reduced_motion;
        if (f32::from(window.rem_size()) - 16.0 * scale).abs() > 0.01 {
            window.set_rem_size(px(16.0 * scale));
        }
        let vp = window.viewport_size();
        let ui = *cx.global::<UiState>();
        let is_watch = matches!(self.route, Route::Watch { .. });
        let sidebar_w = if is_watch {
            0.0
        } else if ui.sidebar_open && vp.width >= px(1040. * scale) {
            240.0
        } else {
            96.0
        };
        {
            let u = cx.global_mut::<UiState>();
            u.viewport = vp;
            u.content_width = vp.width - px(sidebar_w) - px(48. * scale);
        }
        let fullscreen = ui.fullscreen && is_watch;
        let mut root = div()
            .image_cache(self.images.clone())
            .id("app-root")
            .track_focus(&self.focus)
            .key_context("WeTubeStream")
            .size_full()
            .relative()
            .flex()
            .flex_col()
            .bg(p.bg)
            .text_color(p.text)
            .font_family(".SystemUIFont")
            .on_key_down(cx.listener(Self::on_key))
            .on_key_up(cx.listener(Self::on_key_up))
            .on_mouse_down(
                MouseButton::Navigate(NavigationDirection::Back),
                cx.listener(|this, _, window, cx| this.back(window, cx)),
            )
            .on_mouse_down(
                MouseButton::Navigate(NavigationDirection::Forward),
                cx.listener(|this, _, window, cx| this.forward(window, cx)),
            );
        let has_slot = matches!(self.route, Route::Watch { .. } | Route::Shorts(_));
        let page_view = div().size_full().child(
            self.page
                .clone()
                .cached(StyleRefinement::default().size_full()),
        );
        let page_inner = if reduced_motion {
            page_view.into_any_element()
        } else {
            page_view
                .with_animation(
                    SharedString::from(format!("page-in-{}", self.page.entity_id())),
                    Animation::new(std::time::Duration::from_millis(160))
                        .with_easing(ease_out_quint()),
                    |d, t| d.opacity(0.35 + 0.65 * t),
                )
                .into_any_element()
        };
        let page_area = div()
            .relative()
            .overflow_hidden()
            .child(page_inner)
            .when(has_slot, |d| {
                d.child(crate::ui::slot::SlotFollower::new(
                    cx,
                    self.main_view.clone().into(),
                ))
            })
            // only over a thumbnail drawn on this page (the slot is cleared when a
            // preview stops or moves to another video)
            .when(
                crate::player::preview::showing(cx).is_some()
                    && cx
                        .global::<crate::player::preview::PreviewSlot>()
                        .0
                        .get()
                        .is_some(),
                |d| {
                    let slot = cx.global::<crate::player::preview::PreviewSlot>().0.clone();
                    d.child(crate::ui::slot::SlotFollower::with_slot(
                        slot,
                        self.preview_view.clone().into(),
                    ))
                },
            );
        if fullscreen {
            root = root.child(page_area.size_full());
        } else {
            let sidebar = if is_watch {
                // on watch pages the sidebar is an overlay drawer (like YouTube)
                None
            } else {
                Some(self.render_sidebar(false, cx))
            };
            root = root
                .child(self.render_topbar(window, cx))
                .children(self.render_tabs(cx))
                .child(
                    div()
                        .flex()
                        .flex_1()
                        .min_h_0()
                        .children(sidebar)
                        .child(page_area.flex_1().min_w_0().h_full()),
                );
            {
                // a smaller window keeps the mini player on screen
                let vp = window.viewport_size();
                self.mini_geom = clamp_mini(self.mini_geom, vp.width.into(), vp.height.into());
            }
            root = root
                .children(self.render_mini_player(cx))
                .children(self.render_mini_drag(cx));
            root = root.children(self.render_drawer(cx));
        }
        root = root.children(self.render_dl_panel(cx));
        root = root
            .children(self.render_menu(cx))
            .children(self.render_dialog(cx))
            .child(self.render_toasts(cx));
        root
    }
}

/// Maximizes, or restores a maximized window.
#[cfg_attr(target_os = "macos", allow(dead_code))]
pub fn toggle_maximize(window: &mut Window) {
    if !window.is_maximized() {
        window.zoom_window();
        return;
    }
    #[cfg(windows)]
    {
        use raw_window_handle::{HasWindowHandle, RawWindowHandle};
        #[link(name = "user32")]
        unsafe extern "system" {
            fn ShowWindowAsync(hwnd: isize, cmd: i32) -> i32;
        }
        if let Ok(h) = HasWindowHandle::window_handle(&*window)
            && let RawWindowHandle::Win32(w) = h.as_raw()
        {
            const SW_RESTORE: i32 = 9;
            unsafe { ShowWindowAsync(w.hwnd.get(), SW_RESTORE) };
        }
    }
    #[cfg(not(windows))]
    {
        window.zoom_window();
    }
}

/// Brings a minimized window back (leaves maximized/normal windows as they are).
pub fn restore_window(window: &mut Window) {
    if !window_minimized(window) {
        return;
    }
    #[cfg(windows)]
    {
        use raw_window_handle::{HasWindowHandle, RawWindowHandle};
        #[link(name = "user32")]
        unsafe extern "system" {
            fn ShowWindowAsync(hwnd: isize, cmd: i32) -> i32;
        }
        if let Ok(h) = HasWindowHandle::window_handle(&*window)
            && let RawWindowHandle::Win32(w) = h.as_raw()
        {
            const SW_RESTORE: i32 = 9;
            unsafe { ShowWindowAsync(w.hwnd.get(), SW_RESTORE) };
        }
    }
    #[cfg(not(windows))]
    {
        window.zoom_window();
    }
}

/// Empty top-bar space that moves the window (with snap and double-click maximize).
fn drag_gap(id: &'static str) -> impl IntoElement {
    div()
        .id(id)
        .flex_1()
        .min_w(px(8.))
        .h(px(64.))
        .window_control_area(WindowControlArea::Drag)
}

/// Minimize / maximize / close, drawn in the top bar (omitted on macOS which uses native traffic lights).
#[cfg(target_os = "macos")]
fn window_controls(_maximized: bool, _cx: &App) -> impl IntoElement {
    div()
}

#[cfg(not(target_os = "macos"))]
fn window_controls(maximized: bool, cx: &App) -> impl IntoElement {
    let p = pal(cx);
    let btn = |id: &'static str, icon_name: &'static str, area: WindowControlArea, close: bool| {
        div()
            .id(id)
            .group(id)
            .flex()
            .flex_none()
            .items_center()
            .justify_center()
            .w(px(46.))
            .h(px(64.))
            .text_color(p.text)
            .window_control_area(area)
            .when(close, |d| d.hover(|s| s.bg(rgb(0xc42b1c))))
            .when(!close, move |d| d.hover(move |s| s.bg(p.hover)))
            .child(
                icon(icon_name)
                    .size_4()
                    .text_color(p.text)
                    .when(close, move |s| {
                        s.group_hover(id, |st| st.text_color(white()))
                    }),
            )
            // Handle the click ourselves too: Windows only routes it to the caption button
            // when its hit test caught up with the cursor, which isn't always the case.
            // Stopping propagation keeps Windows from acting on it a second time.
            .on_click(move |_, window, cx| {
                cx.stop_propagation();
                match area {
                    WindowControlArea::Min => window.minimize_window(),
                    WindowControlArea::Max => toggle_maximize(window),
                    WindowControlArea::Close => {
                        crate::save_window_bounds(window);
                        if cfg!(windows) && store::settings_snapshot().minimize_to_tray {
                            crate::os_desktop::hide_main_window(window);
                        } else {
                            window.remove_window();
                        }
                    }
                    WindowControlArea::Drag => {}
                }
            })
    };
    div()
        .flex()
        .h_full()
        .self_start()
        .child(btn("win-min", "minus", WindowControlArea::Min, false))
        .child(btn(
            "win-max",
            if maximized { "copy" } else { "square" },
            WindowControlArea::Max,
            false,
        ))
        .child(btn("win-close", "x", WindowControlArea::Close, true))
}

fn build_page(route: &Route, window: &mut Window, cx: &mut App) -> AnyView {
    match route {
        Route::Home => cx.new(|cx| home::HomePage::new(0, window, cx)).into(),
        Route::Explore(i) => cx.new(|cx| home::HomePage::new(i + 1, window, cx)).into(),
        Route::Shorts(id) => cx
            .new(|cx| shorts::ShortsPage::new(id.clone(), window, cx))
            .into(),
        Route::Subscriptions => cx.new(|cx| subscriptions::FeedPage::new(window, cx)).into(),
        Route::Channels => cx
            .new(|cx| subscriptions::ChannelsPage::new(window, cx))
            .into(),
        Route::History => cx.new(|cx| library::HistoryPage::new(window, cx)).into(),
        Route::Library => cx.new(|cx| library::LibraryPage::new(window, cx)).into(),
        Route::LocalPlaylist(id) => cx
            .new(|cx| playlist::PlaylistPage::local(*id, window, cx))
            .into(),
        Route::Playlist(id) => cx
            .new(|cx| playlist::PlaylistPage::remote(id.clone(), window, cx))
            .into(),
        Route::Search(q) => cx
            .new(|cx| search::SearchPage::new(q.clone(), window, cx))
            .into(),
        Route::Channel(id) => cx
            .new(|cx| channel::ChannelPage::new(id.clone(), window, cx))
            .into(),
        Route::Watch {
            id,
            playlist,
            start,
        } => cx
            .new(|cx| watch::WatchPage::new(id.clone(), playlist.clone(), *start, window, cx))
            .into(),
        Route::Settings => cx.new(|cx| settings::SettingsPage::new(window, cx)).into(),
        Route::Downloads => cx
            .new(|cx| downloads::DownloadsPage::new(window, cx))
            .into(),
    }
}

/// Shows a file selected in the system file manager.
pub fn reveal_in_folder(path: &str, cx: &mut App) {
    if !std::path::Path::new(path).exists() {
        toast(cx, "File not found (moved or deleted)");
        return;
    }
    #[cfg(windows)]
    {
        let _ = std::process::Command::new("explorer")
            .args(["/select,", path])
            .spawn();
    }
    #[cfg(not(windows))]
    {
        if let Some(d) = std::path::Path::new(path).parent() {
            let _ = open::that(d);
        }
    }
}

impl AppView {
    fn cached_page_ids(&self) -> Vec<EntityId> {
        let active_history: Vec<_> = self.history.iter().map(|(_, v)| v.entity_id()).collect();
        let active_forward: Vec<_> = self.forward.iter().map(|(_, v)| v.entity_id()).collect();
        let tabs: Vec<_> = self
            .tabs
            .iter()
            .map(|t| {
                (
                    t.page.as_ref().map(|v| v.entity_id()),
                    t.history.iter().map(|(_, v)| v.entity_id()).collect(),
                    t.forward.iter().map(|(_, v)| v.entity_id()).collect(),
                )
            })
            .collect();
        collect_all_page_ids(
            self.page.entity_id(),
            &active_history,
            &active_forward,
            &tabs,
            self.active_tab,
        )
    }

    fn notify_all_pages(&self, cx: &mut Context<Self>) {
        for id in self.cached_page_ids() {
            App::notify(cx, id);
        }
        cx.notify();
    }

    fn on_player_ended(&mut self, cx: &mut Context<Self>) {
        let s = store::settings_snapshot();
        let (ended_id, is_local, looping, has_more_queue) = {
            let pl = player(cx).read(cx);
            let has_more = pl
                .queue_pos
                .map(|pos| pos + 1 < pl.queue.len())
                .unwrap_or(false);
            (
                pl.video.as_ref().map(|v| v.id.clone()),
                pl.local_file.is_some(),
                pl.loop_video,
                has_more,
            )
        };
        if has_more_queue || looping {
            return;
        }
        if let Some(ref cur) = ended_id {
            record_autoplay_history(cur, cx);
        }
        let next = cx
            .try_global::<AutoplayNext>()
            .and_then(|a| a.0.clone())
            .filter(|_| s.autoplay_next);
        let should_exit_fs =
            !s.autoplay_next || (next.is_none() && (is_local || ended_id.is_none()));
        if should_exit_fs
            && s.exit_fullscreen_at_end
            && cx.global::<UiState>().fullscreen
            && let Some(w) = main_window(cx)
        {
            let _ = w.update(cx, |_, window, cx| toggle_fullscreen(window, cx));
        }
        if !s.autoplay_next {
            return;
        }
        if let Some(v) = next {
            toast(cx, format!("Up next: {}", v.title));
            let expected_ended = ended_id.clone();
            cx.spawn(async move |_, cx| {
                cx.background_executor()
                    .timer(std::time::Duration::from_millis(1500))
                    .await;
                cx.update(|cx| {
                    let pl = player(cx).read(cx);
                    let same_ended = pl.eof
                        && pl.video.as_ref().map(|x| x.id.as_str()) == expected_ended.as_deref();
                    if same_ended {
                        play_autoplay_candidate(v, cx);
                    }
                });
            })
            .detach();
            return;
        }
        if !is_local && let Some(cur_id) = ended_id {
            let recent = recent_autoplay_ids(cx);
            let cur_id_bg = cur_id.clone();
            cx.spawn(async move |_, cx| {
                let started = std::time::Instant::now();
                let watch_res = blocking(move || innertube::watch_next(&cur_id_bg, None)).await;
                let elapsed = started.elapsed();
                if elapsed < std::time::Duration::from_millis(1500) {
                    cx.background_executor()
                        .timer(std::time::Duration::from_millis(1500) - elapsed)
                        .await;
                }
                cx.update(|cx| {
                    let s_now = store::settings_snapshot();
                    if !s_now.autoplay_next {
                        return;
                    }
                    let still_ended = {
                        let pl = player(cx).read(cx);
                        pl.eof && pl.video.as_ref().map(|x| x.id.as_str()) == Some(cur_id.as_str())
                    };
                    if !still_ended {
                        return;
                    }
                    let cand = watch_res
                        .ok()
                        .and_then(|w| select_autoplay_next(&w.related, &cur_id, &recent, &s_now));
                    if let Some(v) = cand {
                        toast(cx, format!("Up next: {}", v.title));
                        play_autoplay_candidate(v, cx);
                    } else if s_now.exit_fullscreen_at_end
                        && cx.global::<UiState>().fullscreen
                        && let Some(w) = main_window(cx)
                    {
                        let _ = w.update(cx, |_, window, cx| toggle_fullscreen(window, cx));
                    }
                });
            })
            .detach();
        }
    }
}

/// Redraws every built page (current, back/forward history, and inactive tabs).
/// Pages are cached views, so theme or settings changes only show after their
/// entities are notified.
pub fn refresh_all_pages(cx: &mut App) {
    let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) else {
        return;
    };
    let ids = app.read(cx).cached_page_ids();
    for id in ids {
        cx.notify(id);
    }
    app.update(cx, |_, cx| cx.notify());
    cx.refresh_windows();
}

#[cfg(test)]
mod shell_tests {
    use super::{MenuItem, menu_initial_index};

    #[test]
    fn menu_initial_focus_prefers_selected_item() {
        let items = vec![
            MenuItem::new("", "A", |_, _| {}),
            MenuItem::new("", "B", |_, _| {}).selected(false),
            MenuItem::new("", "C", |_, _| {}).selected(true),
        ];
        assert_eq!(menu_initial_index(&items), 2);
        let none_selected = vec![
            MenuItem::new("", "A", |_, _| {}),
            MenuItem::new("", "B", |_, _| {}),
        ];
        assert_eq!(menu_initial_index(&none_selected), 0);
    }

    #[test]
    fn autoplay_next_skips_current_shorts_live_and_avoids_ping_pong() {
        use super::select_autoplay_next;
        use crate::api::types::{Item, VideoItem};
        use crate::store::Settings;
        use std::collections::VecDeque;

        let mk = |id: &str, is_short: bool, is_live: bool| {
            Item::Video(VideoItem {
                id: id.into(),
                title: format!("Title {id}"),
                is_short,
                is_live,
                ..Default::default()
            })
        };
        let related = vec![
            mk("cur12345678", false, false),
            mk("sht12345678", true, false),
            mk("liv12345678", false, true),
            mk("prev1234567", false, false),
            mk("next1234567", false, false),
        ];
        let s = Settings::default();
        let mut recent = VecDeque::new();
        recent.push_back("prev1234567".to_string());

        // Prefers next1234567 instead of bouncing back to prev1234567
        let chosen = select_autoplay_next(&related, "cur12345678", &recent, &s).expect("candidate");
        assert_eq!(chosen.id, "next1234567");

        // Falls back to first valid candidate if all valid candidates are in recent history
        recent.push_back("next1234567".to_string());
        let fallback =
            select_autoplay_next(&related, "cur12345678", &recent, &s).expect("fallback");
        assert_eq!(fallback.id, "prev1234567");

        // Empty / invalid list returns None
        assert!(
            select_autoplay_next(
                &[mk("cur12345678", false, false)],
                "cur12345678",
                &recent,
                &s
            )
            .is_none()
        );
    }
}

/// True when the window is minimized (iconic). Elsewhere a hidden window counts as minimized.
fn window_minimized(window: &Window) -> bool {
    #[cfg(windows)]
    {
        use raw_window_handle::{HasWindowHandle, RawWindowHandle};
        #[link(name = "user32")]
        unsafe extern "system" {
            fn IsIconic(hwnd: isize) -> i32;
        }
        if let Ok(h) = HasWindowHandle::window_handle(window)
            && let RawWindowHandle::Win32(w) = h.as_raw()
        {
            return unsafe { IsIconic(w.hwnd.get()) } != 0;
        }
        false
    }
    #[cfg(not(windows))]
    {
        let _ = window;
        true
    }
}

struct MiniDrag {
    resize: bool,
    start: Point<Pixels>,
    right: f32,
    bottom: f32,
    w: f32,
    moved: bool,
}

fn load_mini_geom() -> (f32, f32, f32) {
    store::kv_get("mini_geom")
        .and_then(|s| {
            let v: Vec<f32> = s.split(',').filter_map(|x| x.parse().ok()).collect();
            (v.len() == 3).then(|| (v[0], v[1], v[2]))
        })
        .map(|(r, b, w)| (r.max(8.0), b.max(8.0), w.clamp(MINI_MIN_W, MINI_MAX_W)))
        .unwrap_or((16.0, 16.0, 400.0))
}
