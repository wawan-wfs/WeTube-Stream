pub mod app;
pub mod app_helpers;
pub mod app_icon;
pub mod cards;
pub mod image_cache;
pub mod pages;
pub mod pip;
pub mod slot;
pub mod widgets;

pub use gpui_kit::prelude::*;
use gpui_kit::*;
use std::sync::Arc;

// ───────────────────────── palette ─────────────────────────

#[derive(Clone, Copy)]
pub struct Pal {
    pub dark: bool,
    pub bg: Hsla,
    pub surface: Hsla,
    pub surface2: Hsla,
    pub hover: Hsla,
    pub border: Hsla,
    pub text: Hsla,
    pub text2: Hsla,
    pub text3: Hsla,
    pub accent: Hsla,
    pub accent_fg: Hsla,
    pub on_accent: Hsla,
    pub link: Hsla,
    pub success: Hsla,
    pub danger: Hsla,
    pub chip: Hsla,
    pub chip_active_bg: Hsla,
    pub chip_active_fg: Hsla,
    #[allow(dead_code)]
    pub overlay: Hsla,
}

impl Global for Pal {}

impl Pal {
    pub fn new(dark: bool, accent: u32) -> Self {
        Self::with_options(dark, accent, false, false)
    }

    pub fn with_options(dark: bool, accent: u32, oled_black: bool, high_contrast: bool) -> Self {
        if dark {
            let (bg, surface, surface2, hover, border, chip) = if oled_black {
                (
                    rgb(0x000000).into(),
                    rgb(0x0a0a0c).into(),
                    rgb(0x141418).into(),
                    rgb(0x26262c).into(),
                    rgb(if high_contrast { 0x5c5c66 } else { 0x2e2e36 }).into(),
                    rgb(0x18181d).into(),
                )
            } else {
                (
                    rgb(0x111113).into(),
                    rgb(0x1b1b1e).into(),
                    rgb(0x242427).into(),
                    rgb(0x333337).into(),
                    rgb(if high_contrast { 0x646470 } else { 0x36363b }).into(),
                    rgb(0x242427).into(),
                )
            };
            Self {
                dark,
                bg,
                surface,
                surface2,
                hover,
                border,
                text: rgb(if high_contrast { 0xffffff } else { 0xf3f3f5 }).into(),
                text2: rgb(if high_contrast { 0xd8d8e0 } else { 0xb8b8c0 }).into(),
                text3: rgb(if high_contrast { 0xc0c0ca } else { 0xa1a1aa }).into(),
                accent: rgb(accent).into(),
                accent_fg: rgb(dark_accent_fg(accent)).into(),
                on_accent: rgb(contrast_foreground(accent)).into(),
                link: rgb(0x3ea6ff).into(),
                success: rgb(0x75ce87).into(),
                danger: rgb(0xff8a80).into(),
                chip,
                chip_active_bg: rgb(0xf1f1f1).into(),
                chip_active_fg: rgb(0x0f0f0f).into(),
                overlay: hsla(0., 0., 0., 0.8),
            }
        } else {
            Self {
                dark,
                bg: rgb(if high_contrast { 0xffffff } else { 0xf6f6f7 }).into(),
                surface: rgb(0xffffff).into(),
                surface2: rgb(0xf0f0f3).into(),
                hover: rgb(0xe6e6e9).into(),
                border: rgb(if high_contrast { 0x767680 } else { 0xdddddf }).into(),
                text: rgb(if high_contrast { 0x000000 } else { 0x19191d }).into(),
                text2: rgb(if high_contrast { 0x2c2c34 } else { 0x51515b }).into(),
                text3: rgb(if high_contrast { 0x3e3e48 } else { 0x63636d }).into(),
                accent: rgb(accent).into(),
                accent_fg: rgb(light_accent_fg(accent)).into(),
                on_accent: rgb(contrast_foreground(accent)).into(),
                link: rgb(0x065fd4).into(),
                success: rgb(0x207334).into(),
                danger: rgb(0xb3261e).into(),
                chip: rgb(0xececef).into(),
                chip_active_bg: rgb(0x111113).into(),
                chip_active_fg: rgb(0xffffff).into(),
                overlay: hsla(0., 0., 0., 0.8),
            }
        }
    }
}

fn luminance(color: u32) -> f64 {
    let channel = |shift: u32| {
        let v = ((color >> shift) & 255u32) as f64 / 255.;
        if v <= 0.04045 {
            v / 12.92
        } else {
            ((v + 0.055) / 1.055).powf(2.4)
        }
    };
    0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
}

fn contrast_foreground(color: u32) -> u32 {
    if luminance(color) > 0.179 {
        0x000000
    } else {
        0xffffff
    }
}

pub fn contrast_for_gradient(c0: u32, c2: u32) -> u32 {
    let ratio = |fg: u32, bg: u32| -> f64 {
        let l1 = luminance(fg);
        let l2 = luminance(bg);
        let (hi, lo) = if l1 > l2 { (l1, l2) } else { (l2, l1) };
        (hi + 0.05) / (lo + 0.05)
    };
    let white_min = ratio(0xffffff, c0).min(ratio(0xffffff, c2));
    let dark_min = ratio(0x111111, c0).min(ratio(0x111111, c2));
    if dark_min > white_min {
        0x111111
    } else {
        0xffffff
    }
}

fn dark_accent_fg(color: u32) -> u32 {
    match color {
        0xab47bc => 0xc471d4,
        _ => color,
    }
}

fn light_accent_fg(color: u32) -> u32 {
    match color {
        0x3ea6ff => 0x0b6bcb,
        0x00bfa5 => 0x00796b,
        0xffa000 => 0xad5f00,
        0x2ba640 => 0x1e7e34,
        0xff0033 => 0xd5002b,
        0xf0307e => 0xc2185b,
        0xab47bc => 0x8e24aa,
        mut c => {
            for _ in 0..8 {
                if luminance(c) <= 0.14 {
                    break;
                }
                let r = (((c >> 16) & 0xff) as f64 * 0.85).round() as u32;
                let g = (((c >> 8) & 0xff) as f64 * 0.85).round() as u32;
                let b = ((c & 0xff) as f64 * 0.85).round() as u32;
                c = (r.min(255) << 16) | (g.min(255) << 8) | b.min(255);
            }
            c
        }
    }
}

pub fn pal(cx: &App) -> Pal {
    *cx.global::<Pal>()
}

fn theme_is_dark(theme: &str, appearance: Option<WindowAppearance>) -> bool {
    match theme {
        "light" => false,
        "system" => appearance
            .map(|a| matches!(a, WindowAppearance::Dark | WindowAppearance::VibrantDark))
            .unwrap_or(true),
        _ => true,
    }
}

pub fn apply_theme(window: Option<&mut Window>, cx: &mut App) {
    let s = crate::store::settings_snapshot();
    let dark = theme_is_dark(&s.theme, window.as_ref().map(|w| w.appearance()));
    let p = Pal::with_options(dark, s.accent, s.oled_black, s.high_contrast);
    cx.set_global(p);
    gpui_kit::component::Theme::change(
        if dark {
            gpui_kit::component::ThemeMode::Dark
        } else {
            gpui_kit::component::ThemeMode::Light
        },
        window,
        cx,
    );
    // Keep caret, focus rings, and component tokens synchronized with OLED and High Contrast.
    let t = gpui_kit::component::Theme::global_mut(cx);
    t.caret = p.text;
    t.ring = p.text;
    t.selection = p.accent.opacity(0.35);
    t.background = p.bg;
    t.foreground = p.text;
    t.border = p.border;
    t.input = p.border;
    t.muted = p.surface2;
    t.muted_foreground = p.text2;
    t.secondary = p.chip;
    t.secondary_foreground = p.text;
    t.secondary_hover = p.hover;
    t.popover = p.surface;
    t.popover_foreground = p.text;
    t.scrollbar_thumb = p.text3.opacity(0.5);
    t.scrollbar_thumb_hover = p.text2.opacity(0.8);
    cx.refresh_windows();
}

// ───────────────────────── icons ─────────────────────────

pub fn icon(name: &str) -> Svg {
    svg()
        .path(SharedString::from(format!("icons/{name}.svg")))
        .flex_none()
        .size_5()
}

/// Renders an SVG icon inheriting `window.text_style().color` from its enclosing element.
#[derive(IntoElement)]
struct InheritIcon {
    path: SharedString,
}

impl RenderOnce for InheritIcon {
    fn render(self, window: &mut Window, _cx: &mut App) -> impl IntoElement {
        let color = window.text_style().color;
        svg().path(self.path).flex_none().size_5().text_color(color)
    }
}

// ───────────────────────── background work ─────────────────────────

/// Runs blocking work on a dedicated OS thread and returns a future for its result.
pub fn blocking<T: Send + 'static>(
    f: impl FnOnce() -> T + Send + 'static,
) -> impl std::future::Future<Output = T> {
    let (tx, rx) = futures::channel::oneshot::channel();
    std::thread::spawn(move || {
        let _ = tx.send(f());
    });
    async move { rx.await.expect("worker thread panicked") }
}

// ───────────────────────── HTTP client for gpui img() ─────────────────────────

pub struct UreqHttp {
    ua: http_client::http::HeaderValue,
}

impl UreqHttp {
    pub fn new() -> Arc<Self> {
        Arc::new(Self {
            ua: http_client::http::HeaderValue::from_static(crate::api::http::BROWSER_UA),
        })
    }
}

impl http_client::HttpClient for UreqHttp {
    fn user_agent(&self) -> Option<&http_client::http::HeaderValue> {
        Some(&self.ua)
    }

    fn proxy(&self) -> Option<&http_client::Url> {
        None
    }

    fn send(
        &self,
        req: http_client::Request<http_client::AsyncBody>,
    ) -> futures::future::BoxFuture<
        'static,
        anyhow::Result<http_client::Response<http_client::AsyncBody>>,
    > {
        let uri = req.uri().to_string();
        Box::pin(async move {
            let bytes = blocking(move || crate::api::http::get_bytes(&uri, &[])).await?;
            Ok(http_client::Response::builder()
                .status(200)
                .body(http_client::AsyncBody::from(bytes))?)
        })
    }
}

// ───────────────────────── toasts ─────────────────────────

pub type ToastCallback = Arc<dyn Fn(&mut Window, &mut App)>;
pub type ToastAction = (SharedString, ToastCallback);
pub type ToastActions = Vec<ToastAction>;

#[derive(Clone)]
pub struct Toast {
    pub id: u64,
    pub text: SharedString,
    pub action: Option<ToastAction>,
    /// further buttons after `action`
    pub extra: ToastActions,
}

#[derive(Default)]
pub struct Toasts {
    pub items: Vec<Toast>,
    pub next: u64,
}

impl Global for Toasts {}

/// Opens a web link in the browser. Links from comments, descriptions and release
/// notes are untrusted, so only http(s) goes to the system: never files, network
/// shares or other programs' URL schemes.
pub fn open_web(url: &str) {
    if is_web_url(url) {
        let _ = open::that(url.trim());
    }
}

pub fn is_web_url(url: &str) -> bool {
    let u = url.trim().to_ascii_lowercase();
    (u.starts_with("https://") || u.starts_with("http://")) && !u.contains(char::is_whitespace)
}

pub fn toast(cx: &mut App, text: impl Into<SharedString>) {
    toast_with_action(cx, text, None);
}

pub fn toast_with_action(cx: &mut App, text: impl Into<SharedString>, action: Option<ToastAction>) {
    toast_with_actions(cx, text, action.into_iter().collect());
}

pub fn toast_with_actions(cx: &mut App, text: impl Into<SharedString>, mut actions: ToastActions) {
    let action = if actions.is_empty() {
        None
    } else {
        Some(actions.remove(0))
    };
    let t = cx.default_global::<Toasts>();
    t.next += 1;
    let id = t.next;
    t.items.push(Toast {
        id,
        text: text.into(),
        action,
        extra: actions,
    });
    if t.items.len() > 4 {
        t.items.remove(0);
    }
    cx.refresh_windows();
    cx.spawn(async move |cx| {
        cx.background_executor()
            .timer(std::time::Duration::from_secs(4))
            .await;
        cx.update(|cx| {
            cx.default_global::<Toasts>().items.retain(|x| x.id != id);
            cx.refresh_windows();
        });
    })
    .detach();
}

// ───────────────────────── small builders ─────────────────────────

/// Quiet icon control shared by the app chrome.
pub fn icon_button(id: impl Into<ElementId>, name: &str, cx: &App) -> Stateful<Div> {
    let p = pal(cx);
    div()
        .id(id.into())
        .focusable()
        .tab_index(0)
        .role(Role::Button)
        .flex()
        .flex_none()
        .items_center()
        .justify_center()
        .size_10()
        .border_1()
        .border_color(transparent_black())
        .rounded_lg()
        .cursor_pointer()
        .text_color(p.text2)
        .hover(move |s| s.bg(p.hover))
        .active(move |s| s.bg(p.hover))
        .focus_visible(move |s| s.border_color(p.text))
        .aria_label(match name {
            "menu" => "Navigation".to_string(),
            "arrow-left" => "Back".to_string(),
            "rotate-cw" => "Refresh".to_string(),
            "x" => "Close".to_string(),
            _ => name.replace('-', " "),
        })
        .child(InheritIcon {
            path: SharedString::from(format!("icons/{name}.svg")),
        })
}

/// Primary contrast-safe pill action (solid `chip_active_bg` with matching icon & text).
pub fn primary_pill(
    id: impl Into<ElementId>,
    icon_name: Option<&str>,
    label: impl Into<SharedString>,
    cx: &App,
) -> Stateful<Div> {
    let p = pal(cx);
    let label: SharedString = label.into();
    div()
        .id(id.into())
        .focusable()
        .tab_index(0)
        .role(Role::Button)
        .flex()
        .flex_none()
        .items_center()
        .gap_2()
        .h_9()
        .px_4()
        .rounded_lg()
        .bg(p.chip_active_bg)
        .border_1()
        .border_color(transparent_black())
        .cursor_pointer()
        .text_sm()
        .font_weight(FontWeight::MEDIUM)
        .text_color(p.chip_active_fg)
        .hover(|s| s.opacity(0.88))
        .active(|s| s.opacity(0.8))
        .focus_visible(move |s| s.border_color(p.text))
        .aria_label(if label.is_empty() {
            SharedString::from("Action")
        } else {
            label.clone()
        })
        .when_some(icon_name.map(str::to_string), |d, n| {
            d.child(icon(&n).size_4().text_color(p.chip_active_fg))
        })
        .when(!label.is_empty(), |d| d.child(label))
}

/// High-contrast destructive pill action (keeps red bg + white text on hover).
pub fn danger_pill(
    id: impl Into<ElementId>,
    icon_name: Option<&str>,
    label: impl Into<SharedString>,
    cx: &App,
) -> Stateful<Div> {
    let p = pal(cx);
    let label: SharedString = label.into();
    div()
        .id(id.into())
        .focusable()
        .tab_index(0)
        .role(Role::Button)
        .flex()
        .flex_none()
        .items_center()
        .gap_2()
        .h_9()
        .px_4()
        .rounded_lg()
        .bg(rgb(0xcc0000))
        .border_1()
        .border_color(transparent_black())
        .cursor_pointer()
        .text_sm()
        .font_weight(FontWeight::MEDIUM)
        .text_color(white())
        .hover(|s| s.opacity(0.88))
        .active(|s| s.opacity(0.8))
        .focus_visible(move |s| s.border_color(p.text))
        .aria_label(if label.is_empty() {
            SharedString::from("Confirm")
        } else {
            label.clone()
        })
        .when_some(icon_name.map(str::to_string), |d, n| {
            d.child(icon(&n).size_4().text_color(white()))
        })
        .when(!label.is_empty(), |d| d.child(label))
}

/// Secondary action with an optional icon.
pub fn pill(
    id: impl Into<ElementId>,
    icon_name: Option<&str>,
    label: impl Into<SharedString>,
    cx: &App,
) -> Stateful<Div> {
    let p = pal(cx);
    let label: SharedString = label.into();
    div()
        .id(id.into())
        .focusable()
        .tab_index(0)
        .role(Role::Button)
        .flex()
        .flex_none()
        .items_center()
        .gap_2()
        .h_9()
        .px_4()
        .rounded_lg()
        .bg(p.chip)
        .border_1()
        .border_color(p.border)
        .cursor_pointer()
        .text_sm()
        .font_weight(FontWeight::MEDIUM)
        .text_color(p.text)
        .hover(move |s| s.bg(p.hover))
        .active(move |s| s.bg(p.hover))
        .focus_visible(move |s| s.border_color(p.text))
        .aria_label(if label.is_empty() {
            SharedString::from("More options")
        } else {
            label.clone()
        })
        .when_some(icon_name.map(str::to_string), |d, n| {
            d.child(icon(&n).size_4().text_color(p.text))
        })
        .when(!label.is_empty(), |d| d.child(label))
}

pub fn chip(
    id: impl Into<ElementId>,
    label: impl Into<SharedString>,
    active: bool,
    cx: &App,
) -> Stateful<Div> {
    let p = pal(cx);
    div()
        .id(id.into())
        .focusable()
        .tab_index(0)
        .role(Role::Button)
        .flex_none()
        .px_3()
        .h_8()
        .border_1()
        .border_color(transparent_black())
        .focus_visible(move |s| s.border_color(if active { p.chip_active_fg } else { p.text }))
        .aria_selected(active)
        .flex()
        .items_center()
        .rounded_lg()
        .text_sm()
        .font_weight(FontWeight::MEDIUM)
        .cursor_pointer()
        .when(active, |d| {
            d.bg(p.chip_active_bg).text_color(p.chip_active_fg)
        })
        .when(!active, move |d| {
            d.bg(p.chip)
                .text_color(p.text)
                .hover(move |s| s.bg(p.hover))
        })
        .child(label.into())
}

pub fn spinner(cx: &App) -> impl IntoElement {
    let p = pal(cx);
    let reduced = crate::store::settings_snapshot().reduced_motion;
    let body = if reduced {
        icon("loader-circle")
            .size_8()
            .text_color(p.text2)
            .into_any_element()
    } else {
        icon("loader-circle")
            .size_8()
            .text_color(p.text2)
            .with_animation(
                "spin",
                Animation::new(std::time::Duration::from_millis(900)).repeat(),
                |svg, delta| svg.with_transformation(Transformation::rotate(percentage(delta))),
            )
            .into_any_element()
    };
    div().flex().w_full().justify_center().py_8().child(body)
}

pub fn inline_spinner(cx: &App) -> AnyElement {
    let p = pal(cx);
    if crate::store::settings_snapshot().reduced_motion {
        icon("loader-circle")
            .size_4()
            .text_color(p.text2)
            .into_any_element()
    } else {
        icon("loader-circle")
            .size_4()
            .text_color(p.text2)
            .with_animation(
                "spin-inline",
                Animation::new(std::time::Duration::from_millis(900)).repeat(),
                |svg, delta| svg.with_transformation(Transformation::rotate(percentage(delta))),
            )
            .into_any_element()
    }
}

pub fn empty_state(icon_name: &str, title: &str, subtitle: &str, cx: &App) -> Div {
    let p = pal(cx);
    div()
        .flex()
        .flex_col()
        .items_center()
        .justify_center()
        .gap_3()
        .py_20()
        .w_full()
        .child(icon(icon_name).size_10().text_color(p.text3))
        .child(
            div()
                .text_xl()
                .font_weight(FontWeight::SEMIBOLD)
                .text_color(p.text)
                .child(title.to_string()),
        )
        .child(
            div()
                .text_sm()
                .text_color(p.text2)
                .max_w(px(480.))
                .text_center()
                .child(subtitle.to_string()),
        )
}

/// A failed page load: says what went wrong and offers to load the page again.
pub fn error_state(err: &str, cx: &App) -> Div {
    empty_state(
        "circle-alert",
        crate::i18n::t("common.error_title"),
        &friendly_error(err),
        cx,
    )
    .child(
        pill(
            "page-retry",
            Some("refresh-cw"),
            crate::i18n::t("common.retry"),
            cx,
        )
        .on_click(|_, window, cx| {
            let app = cx
                .try_global::<app::AppHandle>()
                .and_then(|h| h.0.upgrade());
            if let Some(app) = app {
                app.update(cx, |a, cx| a.refresh(window, cx));
            }
        }),
    )
}

/// One readable line instead of raw HTTP bodies or error chains.
pub fn friendly_error(err: &str) -> String {
    let lower = err.to_ascii_lowercase();
    let status = lower
        .split("http ")
        .nth(1)
        .and_then(|r| r.get(..3))
        .and_then(|c| c.parse::<u16>().ok());
    match status {
        Some(404) => return "This page isn't available.".into(),
        Some(429) => return "YouTube is rate limiting requests. Try again in a minute.".into(),
        Some(s) if (400..500).contains(&s) => {
            return format!("YouTube rejected the request (HTTP {s}).");
        }
        Some(s) if s >= 500 => return format!("YouTube had a problem (HTTP {s}). Try again."),
        _ => {}
    }
    // a request that never got an answer is reported as just its method and address
    if lower.starts_with("post https://") || lower.starts_with("get https://") {
        return "Couldn't reach YouTube. Check your connection.".into();
    }
    if [
        "dns",
        "timed out",
        "timeout",
        "connect",
        "network",
        "resolve",
    ]
    .iter()
    .any(|k| lower.contains(k))
    {
        return "Couldn't reach YouTube. Check your connection.".into();
    }
    if lower.contains("recording is not available") {
        return "This live stream has ended and its recording isn't available.".into();
    }
    if lower.contains("premieres in") || lower.contains("live event will begin") {
        return "This hasn't started yet.".into();
    }
    if lower.contains("members-only") || lower.contains("join this channel") {
        return "This video is for channel members only.".into();
    }
    if lower.contains("private video") {
        return "This video is private.".into();
    }
    let line = err.lines().next().unwrap_or(err).trim();
    // which YouTube client failed is a detail, not news
    let line = ["visionOS: ", "Android VR: ", "Innertube: ", "yt-dlp: "]
        .iter()
        .fold(line, |l, p| l.strip_prefix(p).unwrap_or(l));
    if line.chars().count() > 160 {
        format!("{}…", line.chars().take(160).collect::<String>())
    } else {
        line.to_string()
    }
}

pub fn avatar(url: Option<&str>, size: Pixels, name: &str, cx: &App) -> AnyElement {
    let p = pal(cx);
    if crate::store::settings_snapshot().hide_channel_avatars {
        return div().size(size).flex_none().into_any_element();
    }
    match url {
        Some(u) if !u.is_empty() => img(SharedString::from(crate::api::json::limit_avatar(u)))
            .size(size)
            .flex_none()
            .rounded_full()
            .object_fit(ObjectFit::Cover)
            .with_fallback({
                let n = name
                    .chars()
                    .next()
                    .unwrap_or('?')
                    .to_uppercase()
                    .to_string();
                move || {
                    div()
                        .size_full()
                        .rounded_full()
                        .bg(rgb(0x5c6bc0))
                        .flex()
                        .items_center()
                        .justify_center()
                        .text_color(white())
                        .child(n.clone())
                        .into_any_element()
                }
            })
            .into_any_element(),
        _ => div()
            .size(size)
            .flex_none()
            .rounded_full()
            .bg(p.hover)
            .flex()
            .items_center()
            .justify_center()
            .text_color(p.text)
            .child(
                name.chars()
                    .next()
                    .unwrap_or('?')
                    .to_uppercase()
                    .to_string(),
            )
            .into_any_element(),
    }
}

pub fn copy_to_clipboard(text: String, cx: &mut App) {
    copy_to_clipboard_with_label(text, "Link copied to clipboard", cx);
}

pub fn copy_to_clipboard_with_label(text: String, label: impl Into<SharedString>, cx: &mut App) {
    cx.write_to_clipboard(ClipboardItem::new_string(text));
    toast(cx, label);
}

/// Brand colors of the WeTube Stream logo.
#[allow(dead_code)]
pub const BRAND_PINK: u32 = 0xF0307E;
#[allow(dead_code)]
pub const BRAND_VIOLET: u32 = 0x7A3CF5;

/// The WeTube Stream app logo.
/// The logo, in the current accent colour.
pub fn logo(size: Pixels) -> Img {
    let accent = app_icon::icon_accent(crate::store::settings_snapshot().accent);
    img(SharedString::from(format!("brand/logo-{accent:06x}.svg")))
        .size(size)
        .flex_none()
}

/// "WeTube Stream" wordmark next to the logo.
pub fn wordmark(cx: &App) -> Div {
    let p = pal(cx);
    div()
        .flex()
        .flex_col()
        .flex_none()
        .child(
            div()
                .flex()
                .items_baseline()
                .gap_1()
                .text_lg()
                .font_weight(FontWeight::SEMIBOLD)
                .child(div().text_color(p.text).child("WeTube"))
                .child(div().text_color(p.text2).child("Stream")),
        )
        .child(div().text_xs().text_color(p.text2).child("by WFS Project"))
}

/// Compact keyboard shortcut badge matching the active palette.
pub fn keycap(label: impl Into<SharedString>, cx: &App) -> Div {
    let p = pal(cx);
    div()
        .flex_none()
        .px_1p5()
        .py_0p5()
        .rounded_md()
        .bg(p.chip)
        .border_1()
        .border_color(p.border)
        .text_xs()
        .font_weight(FontWeight::MEDIUM)
        .text_color(p.text)
        .child(label.into())
}

#[cfg(test)]
mod palette_tests {
    use super::{Pal, contrast_foreground, luminance};

    #[test]
    fn text_roles_meet_contrast_in_both_themes() {
        let hex = |color: gpui_kit::Hsla| {
            let c = color.to_rgb();
            ((c.r * 255.).round() as u32) << 16
                | ((c.g * 255.).round() as u32) << 8
                | (c.b * 255.).round() as u32
        };
        for dark in [true, false] {
            for (oled, hc) in [(false, false), (true, false), (false, true), (true, true)] {
                let p = Pal::with_options(dark, 0xff0033, oled, hc);
                for foreground in [p.text, p.text2, p.text3, p.link, p.success, p.danger] {
                    for background in [p.bg, p.surface, p.surface2, p.hover, p.chip] {
                        let a = luminance(hex(foreground));
                        let b = luminance(hex(background));
                        assert!(
                            (a.max(b) + 0.05) / (a.min(b) + 0.05) >= 4.5,
                            "dark={dark} oled={oled} hc={hc}, {:06x} on {:06x}",
                            hex(foreground),
                            hex(background)
                        );
                    }
                }
            }
        }
    }

    #[test]
    fn accent_labels_meet_text_contrast() {
        for color in super::app_icon::ACCENTS
            .into_iter()
            .chain([0, 0xffffff, 0x757575, 0x767676])
        {
            let a = luminance(color);
            let b = luminance(contrast_foreground(color));
            assert!((a.max(b) + 0.05) / (a.min(b) + 0.05) >= 4.5, "{color:06x}");
        }
    }

    #[test]
    fn theme_preference_overrides_or_follows_system() {
        use gpui_kit::WindowAppearance::*;
        for appearance in [Light, VibrantLight, Dark, VibrantDark] {
            assert!(!super::theme_is_dark("light", Some(appearance)));
            assert!(super::theme_is_dark("dark", Some(appearance)));
            assert_eq!(
                super::theme_is_dark("system", Some(appearance)),
                matches!(appearance, Dark | VibrantDark)
            );
        }
        assert!(super::theme_is_dark("system", None));
        assert!(super::theme_is_dark("unknown", Some(Light)));
    }
}
