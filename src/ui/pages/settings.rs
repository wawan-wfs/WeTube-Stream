use crate::api::services::SB_CATEGORIES;
use crate::store::{self, Settings};
use crate::ui::widgets::*;
use crate::ui::*;
use gpui_kit::component::input::{Input, InputEvent, InputState};

#[derive(Clone, Copy, PartialEq)]
enum Section {
    General,
    Player,
    Premium,
    Tweaks,
    SponsorBlock,
    Content,
    Subscriptions,
    Privacy,
    Network,
    Downloads,
    Data,
    About,
}

const SECTIONS: &[(Section, &str, &str)] = &[
    (Section::General, "sec.general", "palette"),
    (Section::Player, "sec.player", "circle-play"),
    (Section::Premium, "sec.playback_extras", "list-video"),
    (Section::Tweaks, "sec.tweaks", "sliders-horizontal"),
    (Section::SponsorBlock, "sec.sponsorblock", "shield-check"),
    (Section::Content, "sec.content", "funnel"),
    (Section::Subscriptions, "sec.subscriptions", "tv"),
    (Section::Privacy, "sec.privacy", "lock"),
    (Section::Network, "sec.network", "network"),
    (Section::Downloads, "sec.downloads", "download"),
    (Section::Data, "sec.data", "database"),
    (Section::About, "sec.about", "info"),
];

pub struct SettingsPage {
    section: Section,
    scroll: ScrollHandle,
    inputs: Vec<(&'static str, Entity<InputState>)>,
    keyword: Entity<InputState>,
    ytdlp_version: Option<String>,
    /// whether FFmpeg was found (None until checked)
    ffmpeg_found: Option<bool>,
    /// downloads::tools_generation() when the tools were last looked for
    tools_gen: u64,
    search: Entity<InputState>,
    search_sub: Subscription,
    last_lang: String,
    /// SponsorBlock contribution stats for the private ID (None while loading)
    sb_stats: Option<Result<crate::api::services::SbUserInfo, String>>,
    sb_serial: u64,
    eq_band_bounds: [std::rc::Rc<std::cell::Cell<Bounds<Pixels>>>; 10],
    drag_eq_band: Option<usize>,
    drag_eq_bands: Option<Vec<f32>>,
    _subs: Vec<Subscription>,
}

type Setter = fn(&mut Settings, String);

impl SettingsPage {
    pub fn new(window: &mut Window, cx: &mut Context<Self>) -> Self {
        let s = store::settings_snapshot();
        let fields: Vec<(&'static str, String, &'static str, Setter)> = vec![
            ("region", s.region.clone(), "US", |s, v| {
                s.region = v.to_uppercase()
            }),
            ("language", s.language.clone(), "en", |s, v| s.language = v),
            (
                "sb_server",
                s.sponsorblock_server.clone(),
                "https://sponsor.ajay.app",
                |s, v| s.sponsorblock_server = v,
            ),
            (
                "ytdlp",
                s.ytdlp_path.clone(),
                "yt-dlp (from PATH)",
                |s, v| s.ytdlp_path = v,
            ),
            (
                "proxy",
                s.proxy.clone(),
                "e.g. socks5://127.0.0.1:9050 or http://host:port",
                |s, v| s.proxy = v,
            ),
            (
                "external",
                s.external_player.clone(),
                "Automatic",
                |s, v| s.external_player = v,
            ),
            (
                "download_dir",
                s.download_dir.clone(),
                "Download folder",
                |s, v| {
                    s.download_dir_chosen = !v.trim().is_empty();
                    s.download_dir = v;
                },
            ),
            ("captions_lang", s.captions_lang.clone(), "en", |s, v| {
                s.captions_lang = v
            }),
            ("sb_min", format!("{}", s.sb_min_duration), "0", |s, v| {
                s.sb_min_duration = v.parse().unwrap_or(0.0)
            }),
            (
                "sb_user_id",
                s.sb_user_id.clone(),
                "Paste your private user ID",
                |s, v| s.sb_user_id = v,
            ),
            (
                "remote_device_name",
                s.remote_device_name.clone(),
                "WeTube Desktop",
                |s, v| s.remote_device_name = v,
            ),
            ("remote_port", s.remote_port.to_string(), "38422", |s, v| {
                if let Ok(p) = v.trim().parse::<u16>()
                    && p >= 1024
                {
                    s.remote_port = p;
                }
            }),
        ];
        let mut inputs = Vec::new();
        let mut subs = Vec::new();
        for (key, val, ph, setter) in fields {
            let st = cx.new(|cx| {
                let mut i = InputState::new(window, cx).placeholder(ph);
                i.set_value(val, window, cx);
                i
            });
            subs.push(cx.subscribe_in(
                &st,
                window,
                move |this: &mut Self, st, ev: &InputEvent, window, cx| {
                    if matches!(ev, InputEvent::Blur | InputEvent::PressEnter { .. }) {
                        let v = st.read(cx).value().trim().to_string();
                        if key == "remote_port"
                            && v.parse::<u16>().ok().filter(|&p| p >= 1024).is_none()
                        {
                            toast(cx, "Port must be 1024–65535");
                            let prev = store::settings_snapshot().remote_port.to_string();
                            st.update(cx, |i, cx| i.set_value(prev, window, cx));
                            return;
                        }
                        let sb_changed =
                            key == "sb_user_id" && v != store::settings_snapshot().sb_user_id;
                        let ytdlp_changed =
                            key == "ytdlp" && v != store::settings_snapshot().ytdlp_path;
                        let changed =
                            v != current_input_value_for(key, &store::settings_snapshot());
                        store::update_settings(|s| setter(s, v));
                        if ytdlp_changed {
                            crate::api::streams::reset_ytdlp_cache();
                            this.check_tools(cx);
                        }
                        if key == "captions_lang" {
                            crate::player::controller::apply_settings(cx);
                        }
                        if sb_changed {
                            this.load_sb_stats(cx);
                        }
                        if changed || matches!(ev, InputEvent::PressEnter { .. }) {
                            after_change(key, window, cx);
                        }
                        if matches!(ev, InputEvent::PressEnter { .. }) {
                            toast(cx, "Saved");
                        }
                    }
                },
            ));
            inputs.push((key, st));
        }
        let keyword =
            cx.new(|cx| InputState::new(window, cx).placeholder("Add a keyword and press Enter"));
        subs.push(
            cx.subscribe_in(&keyword, window, |_, st, ev: &InputEvent, window, cx| {
                if let InputEvent::PressEnter { .. } = ev {
                    let v = st.read(cx).value().trim().to_string();
                    if !v.is_empty() {
                        store::update_settings(|s| {
                            if !s.blocked_keywords.contains(&v) {
                                s.blocked_keywords.push(v)
                            }
                        });
                        st.update(cx, |i, cx| i.set_value("", window, cx));
                        crate::ui::app::refresh_all_pages(cx);
                    }
                }
            }),
        );
        let search = cx.new(|cx| {
            InputState::new(window, cx).placeholder(crate::i18n::t("set.search_placeholder"))
        });
        let search_sub = Self::subscribe_settings_search(&search, window, cx);
        let mut page = Self {
            section: Section::General,
            scroll: ScrollHandle::new(),
            inputs,
            keyword,
            ytdlp_version: None,
            ffmpeg_found: None,
            tools_gen: crate::downloads::tools_generation(),
            search,
            search_sub,
            last_lang: s.ui_language.clone(),
            sb_stats: None,
            sb_serial: 0,
            eq_band_bounds: std::array::from_fn(|_| {
                std::rc::Rc::new(std::cell::Cell::new(Bounds::default()))
            }),
            drag_eq_band: None,
            drag_eq_bands: None,
            _subs: subs,
        };
        page.load_sb_stats(cx);
        page.check_tools(cx);
        page.section = Section::General;
        page
    }

    fn subscribe_settings_search(
        search: &Entity<InputState>,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) -> Subscription {
        cx.subscribe_in(search, window, |_, _, ev: &InputEvent, _, cx| {
            if matches!(ev, InputEvent::Change) {
                cx.notify();
            }
        })
    }

    /// Looks for yt-dlp and FFmpeg (again after either was downloaded).
    fn check_tools(&mut self, cx: &mut Context<Self>) {
        cx.spawn(async move |this, cx| {
            let v = blocking(|| {
                crate::api::streams::ytdlp_path().and_then(|p| {
                    let mut c = std::process::Command::new(p);
                    c.arg("--version");
                    crate::api::streams::hide_window(&mut c);
                    c.output()
                        .ok()
                        .map(|o| String::from_utf8_lossy(&o.stdout).trim().to_string())
                })
            })
            .await;
            let ff = blocking(|| crate::downloads::ffmpeg_path().is_some()).await;
            let _ = this.update(cx, |t, cx| {
                t.ytdlp_version = v;
                t.ffmpeg_found = Some(ff);
                cx.notify();
            });
        })
        .detach();
    }

    fn load_sb_stats(&mut self, cx: &mut Context<Self>) {
        let s = store::settings_snapshot();
        self.sb_serial += 1;
        let serial = self.sb_serial;
        self.sb_stats = None;
        if s.sb_user_id.trim().is_empty() {
            cx.notify();
            return;
        }
        let (server, id) = (s.sponsorblock_server.clone(), s.sb_user_id.clone());
        cx.spawn(async move |this, cx| {
            let r = blocking(move || crate::api::services::sponsor_user_info(&server, &id)).await;
            let _ = this.update(cx, |t, cx| {
                if t.sb_serial == serial {
                    t.sb_stats = Some(r.map_err(|e| crate::ui::friendly_error(&e.to_string())));
                    cx.notify();
                }
            });
        })
        .detach();
        cx.notify();
    }

    pub(crate) fn input_focused(&self, window: &Window, cx: &App) -> bool {
        self.search.read(cx).focus_handle(cx).is_focused(window)
            || self.keyword.read(cx).focus_handle(cx).is_focused(window)
            || self
                .inputs
                .iter()
                .any(|(_, st)| st.read(cx).focus_handle(cx).is_focused(window))
    }

    fn input(&self, key: &str) -> Entity<InputState> {
        self.inputs
            .iter()
            .find(|(k, _)| *k == key)
            .or_else(|| self.inputs.first())
            .map(|(_, e)| e.clone())
            .expect("settings inputs initialized")
    }
}

/// Applies a changed setting to the running app (theme, palette, current playback).
fn after_change(id: &str, window: &mut Window, cx: &mut App) {
    apply_theme(Some(window), cx);
    let s = store::settings_snapshot();
    crate::os_desktop::sync_settings(s.minimize_to_tray, s.global_media_keys, s.accent);
    crate::player::controller::apply_settings(cx);
    if matches!(id, "remote-enabled" | "remote_port") {
        crate::remote::reload();
    }
    crate::ui::app::refresh_all_pages(cx);
}

fn card(cx: &App) -> Div {
    let p = pal(cx);
    div()
        .flex()
        .flex_col()
        .rounded_xl()
        .border_1()
        .border_color(p.border)
        .bg(p.surface)
        .px_6()
        .py_2()
}

thread_local! {
    /// Lower-case settings search text while rendering (rows that don't match hide).
    static QUERY: std::cell::RefCell<String> = const { std::cell::RefCell::new(String::new()) };
    /// Number of visible rows rendered inside the active search pass.
    static QUERY_MATCHES: std::cell::Cell<usize> = const { std::cell::Cell::new(0) };
}

fn current_input_value_for(key: &str, s: &Settings) -> String {
    match key {
        "region" => s.region.clone(),
        "language" => s.language.clone(),
        "sb_server" => s.sponsorblock_server.clone(),
        "ytdlp" => s.ytdlp_path.clone(),
        "proxy" => s.proxy.clone(),
        "external" => s.external_player.clone(),
        "download_dir" => s.download_dir.clone(),
        "captions_lang" => s.captions_lang.clone(),
        "sb_min" => format!("{}", s.sb_min_duration),
        "sb_user_id" => s.sb_user_id.clone(),
        "remote_device_name" => s.remote_device_name.clone(),
        "remote_port" => s.remote_port.to_string(),
        _ => String::new(),
    }
}

const CAPTION_COLORS: &[(u32, &str)] = &[
    (0xFFFFFF, "White"),
    (0xFFFF00, "Yellow"),
    (0x00FF00, "Green"),
    (0x00FFFF, "Cyan"),
    (0x0000FF, "Blue"),
    (0xFF00FF, "Magenta"),
    (0xFF0000, "Red"),
    (0x000000, "Black"),
];
const OPACITIES: &[(u32, &str)] = &[(25, "25%"), (50, "50%"), (75, "75%"), (100, "100%")];

/// How captions will look with the current settings, over a stand-in for video.
fn caption_preview(s: &Settings) -> AnyElement {
    let rgba = |rgb: u32, pct: u32| {
        let mut c: Hsla = rgb_to(rgb);
        c.a = pct.min(100) as f32 / 100.0;
        c
    };
    let text = div()
        .px_2()
        .py_0p5()
        .font_family(crate::player::controller::caption_font(&s.caption_font))
        // the player's caption size is for a 720p frame; this box is about a third of that
        .text_size(px(s.caption_size as f32 * 0.45))
        .text_color(rgba(s.caption_color, s.caption_opacity))
        .when(s.caption_background, |d| {
            d.bg(rgba(s.caption_bg_color, s.caption_bg_opacity))
        })
        .child("Captions look like this");
    div()
        .w(px(320.))
        .max_w_full()
        .h(px(90.))
        .flex()
        .items_end()
        .justify_center()
        .pb_3()
        .rounded_lg()
        .bg(gpui_kit::linear_gradient(
            135.,
            gpui_kit::linear_color_stop(rgb_to(0x5A7FA8), 0.),
            gpui_kit::linear_color_stop(rgb_to(0x2E4A3A), 1.),
        ))
        .child(text)
        .into_any_element()
}

fn rgb_to(c: u32) -> Hsla {
    rgb(c).into()
}

fn row(title: &str, desc: &str, control: impl IntoElement, cx: &App) -> Div {
    let p = pal(cx);
    let hidden = QUERY.with(|q| {
        let q = q.borrow();
        !q.is_empty()
            && !title.to_lowercase().contains(q.as_str())
            && !desc.to_lowercase().contains(q.as_str())
    });
    if hidden {
        return div();
    }
    QUERY_MATCHES.with(|c| c.set(c.get() + 1));
    div()
        .flex()
        .items_center()
        .justify_between()
        // a control too wide to fit beside the text drops below it
        .flex_wrap()
        .gap_x_6()
        .gap_y_2()
        .min_w_0()
        .py_4()
        .border_b_1()
        .border_color(p.border)
        .child(
            div()
                .flex()
                .flex_col()
                .flex_1()
                // lets a long description wrap instead of widening the page,
                // but never narrower than this
                .min_w(px(200.))
                .max_w_full()
                .gap_1()
                .child(
                    div()
                        .text_sm()
                        .font_weight(FontWeight::MEDIUM)
                        .text_color(p.text)
                        .child(title.to_string()),
                )
                .when(!desc.is_empty(), |d| {
                    d.child(div().text_sm().text_color(p.text2).child(desc.to_string()))
                }),
        )
        .child(div().flex_none().max_w_full().child(control))
}

/// A setting whose control is too wide to sit beside its text: the control goes
/// underneath, across the full width of the card.
fn stacked_row(title: &str, desc: &str, control: impl IntoElement, cx: &App) -> Div {
    let p = pal(cx);
    let hidden = QUERY.with(|q| {
        let q = q.borrow();
        !q.is_empty()
            && !title.to_lowercase().contains(q.as_str())
            && !desc.to_lowercase().contains(q.as_str())
    });
    if hidden {
        return div();
    }
    QUERY_MATCHES.with(|c| c.set(c.get() + 1));
    div()
        .flex()
        .flex_col()
        .gap_2()
        .py_4()
        .border_b_1()
        .border_color(p.border)
        .child(
            div()
                .flex()
                .flex_col()
                .gap_1()
                .child(
                    div()
                        .text_sm()
                        .font_weight(FontWeight::MEDIUM)
                        .text_color(p.text)
                        .child(title.to_string()),
                )
                .when(!desc.is_empty(), |d| {
                    d.child(div().text_sm().text_color(p.text2).child(desc.to_string()))
                }),
        )
        .child(div().w_full().min_w_0().child(control))
}

fn toggle_row(
    title: &str,
    desc: &str,
    id: &'static str,
    on: bool,
    set: fn(&mut Settings, bool),
    cx: &App,
) -> Div {
    let p = pal(cx);
    let control = div()
        .id(id)
        .focusable()
        .tab_index(0)
        .role(Role::Switch)
        .aria_label(title.to_string())
        .aria_description(desc.to_string())
        .aria_toggled(if on { Toggled::True } else { Toggled::False })
        .border_1()
        .border_color(transparent_black())
        .focus_visible(move |s| s.border_color(p.text))
        .flex_none()
        .relative()
        .w(px(40.))
        .h(px(24.))
        .rounded_full()
        .cursor_pointer()
        .bg(if on { p.accent } else { p.hover })
        .child(
            div()
                .absolute()
                .top(px(4.))
                .left(if on { px(20.) } else { px(4.) })
                .size(px(16.))
                .rounded_full()
                .bg(if on { p.on_accent } else { p.text2 }),
        )
        .on_click(move |_, window, cx| {
            store::update_settings(|s| set(s, !on));
            after_change(id, window, cx);
        });
    row(title, desc, control, cx)
}

/// Inline segmented control, for settings with a few (3 or fewer) options.
fn segmented<T: PartialEq + Clone + 'static>(
    id: &'static str,
    options: &[(T, &str)],
    cur: T,
    set: fn(&mut Settings, T),
    cx: &App,
) -> Div {
    let p = pal(cx);
    let mut d = div()
        .flex()
        .flex_wrap()
        .flex_none()
        .p_1()
        .gap_1()
        .rounded_lg()
        .bg(p.chip);
    for (i, (v, label)) in options.iter().enumerate() {
        let v2 = v.clone();
        let active = *v == cur;
        d = d.child(
            div()
                .id(SharedString::from(format!("{id}-{i}")))
                .focusable()
                .tab_index(0)
                .role(Role::Button)
                .aria_label(label.to_string())
                .aria_selected(active)
                .border_1()
                .border_color(transparent_black())
                .focus_visible(move |s| {
                    s.border_color(if active { p.chip_active_fg } else { p.text })
                })
                .px_3()
                .h_8()
                .flex()
                .items_center()
                .rounded_md()
                .cursor_pointer()
                .text_sm()
                .when(active, |d| {
                    d.bg(p.chip_active_bg)
                        .text_color(p.chip_active_fg)
                        .font_weight(FontWeight::MEDIUM)
                })
                .when(!active, |d| {
                    d.text_color(p.text).hover(move |s| s.bg(p.hover))
                })
                .child(label.to_string())
                .on_click(move |_, window, cx| {
                    let v3 = v2.clone();
                    store::update_settings(|s| set(s, v3));
                    after_change(id, window, cx);
                }),
        );
    }
    d
}

fn accent_swatches(cur: u32, cx: &App) -> Div {
    let p = pal(cx);
    let mut d = div().flex().flex_wrap().flex_none().items_center().gap_2();
    for (c, name) in [
        (0xff0033u32, "Red"),
        (0xf0307e, "Pink"),
        (0xab47bc, "Purple"),
        (0x3ea6ff, "Blue"),
        (0x00bfa5, "Teal"),
        (0x2ba640, "Green"),
        (0xffa000, "Amber"),
    ] {
        let active = c == cur;
        d = d.child(
            div()
                .id(SharedString::from(format!("accent-{name}")))
                .focusable()
                .tab_index(0)
                .role(Role::RadioButton)
                .aria_label(format!("{name} accent"))
                .aria_toggled(if active {
                    Toggled::True
                } else {
                    Toggled::False
                })
                .focus_visible(move |s| s.border_color(p.text))
                .size(px(28.))
                .rounded_full()
                .p(px(3.))
                .border_2()
                .border_color(if active { p.text } else { hsla(0., 0., 0., 0.) })
                .cursor_pointer()
                .child(
                    div()
                        .size_full()
                        .rounded_full()
                        .bg(rgb(c))
                        .flex()
                        .items_center()
                        .justify_center()
                        .when(active, |d| {
                            d.child(
                                icon("check")
                                    .size_3()
                                    .text_color(rgb(contrast_foreground(c))),
                            )
                        }),
                )
                .on_click(move |_, window, cx| {
                    store::update_settings(|s| s.accent = c);
                    after_change("accent", window, cx);
                    crate::ui::app_icon::apply(cx);
                }),
        );
    }
    d
}

fn text_field(st: &Entity<InputState>, w: f32, cx: &App) -> impl IntoElement {
    let p = pal(cx);
    div()
        .w(px(w))
        .max_w_full()
        .px_3()
        .py_1()
        .rounded_lg()
        .border_1()
        .border_color(p.border)
        .bg(p.bg)
        .child(Input::new(st).appearance(false))
}

impl SettingsPage {
    /// The right control for a choice: inline buttons for up to 3 options, a dropdown above that.
    fn choice<T: PartialEq + Clone + 'static>(
        &self,
        id: &'static str,
        options: &[(T, &str)],
        cur: T,
        set: fn(&mut Settings, T),
        cx: &mut Context<Self>,
    ) -> AnyElement {
        if options.len() <= 3 {
            return segmented(id, options, cur, set, cx).into_any_element();
        }
        let items: Vec<(String, String, bool, T)> = options
            .iter()
            .map(|(v, l)| (l.to_string(), String::new(), *v == cur, v.clone()))
            .collect();
        let label = items
            .iter()
            .find(|i| i.2)
            .map(|i| i.0.clone())
            .unwrap_or_default();
        self.select(id, label, 200., items, set, cx)
    }

    /// Choices share the shell menu's keyboard navigation and focus restoration.
    fn select<T: Clone + 'static>(
        &self,
        id: impl Into<SharedString>,
        label: String,
        width: f32,
        items: Vec<(String, String, bool, T)>,
        set: fn(&mut Settings, T),
        cx: &mut Context<Self>,
    ) -> AnyElement {
        use crate::ui::app::{MenuItem, open_menu};
        let p = pal(cx);
        let id: SharedString = id.into();
        let id_click = id.clone();
        div()
            .id(id.clone())
            .focusable()
            .tab_index(0)
            .role(Role::Button)
            .aria_label(format!("{id}: {label}. Choose option"))
            .focus_visible(move |s| s.border_color(p.text))
            .flex()
            .flex_none()
            .items_center()
            .gap_2()
            .w(px(width))
            .max_w_full()
            .px_3()
            .h_9()
            .rounded_lg()
            .border_1()
            .border_color(p.border)
            .bg(p.bg)
            .cursor_pointer()
            .hover(move |s| s.bg(p.hover))
            .child(
                div()
                    .flex_1()
                    .min_w_0()
                    .truncate()
                    .text_sm()
                    .text_color(p.text)
                    .child(label),
            )
            .child(icon("chevron-down").size_4().text_color(p.text2))
            .on_click(move |ev, window, cx| {
                let id_item = id_click.clone();
                let items = items
                    .iter()
                    .map(|(name, detail, active, value)| {
                        let value = value.clone();
                        let id_cb = id_item.clone();
                        let label = if detail.is_empty() {
                            name.clone()
                        } else {
                            format!("{name}  ·  {detail}")
                        };
                        MenuItem::new("", label, move |window, cx| {
                            store::update_settings(|s| set(s, value.clone()));
                            after_change(&id_cb, window, cx);
                        })
                        .selected(*active)
                    })
                    .collect();
                open_menu(ev.position(), items, window, cx);
            })
            .into_any_element()
    }

    /// A dropdown listing `list` (code, name); picks are written with `set`.
    fn dropdown(
        &self,
        id: &'static str,
        list: &'static [(&'static str, &'static str)],
        cur: String,
        set: fn(&mut Settings, String),
        cx: &mut Context<Self>,
    ) -> AnyElement {
        let label = format!("{}  ·  {}", crate::locale::name(list, &cur), cur);
        let items = list
            .iter()
            .map(|(code, name)| {
                (
                    name.to_string(),
                    code.to_string(),
                    code.eq_ignore_ascii_case(&cur),
                    code.to_string(),
                )
            })
            .collect();
        self.select(id, label, 280., items, set, cx)
    }

    fn premium(&self, cx: &mut Context<Self>) -> Div {
        let s = store::settings_snapshot();
        let p = pal(cx);
        let note =
            QUERY.with(|q| q.borrow().is_empty()).then(|| {
                div()
                    .flex()
                    .items_center()
                    .gap_3()
                    .mb_1()
                    .px_4()
                    .py_3()
                    .rounded_lg()
                    .bg(p.chip)
                    .child(icon("list-video").size_5().text_color(p.text2))
                    .child(div().text_sm().text_color(p.text).child(
                        "Included in WeTube Stream. No YouTube Premium or sign-in required.",
                    ))
            });
        card(cx)
            .children(note)
            .child(toggle_row(
                "Background play",
                "Keep playing when the window is minimized (off: pause, resume on restore)",
                "bgp",
                s.background_play,
                |s, v| s.background_play = v,
                cx,
            ))
            .child(toggle_row(
                "Most replayed graph",
                "Heat line above the seek bar",
                "heat",
                s.show_heatmap,
                |s, v| s.show_heatmap = v,
                cx,
            ))
            .child(toggle_row(
                "Jump ahead",
                "Button to skip to the most replayed part",
                "jump",
                s.jump_ahead,
                |s, v| s.jump_ahead = v,
                cx,
            ))
            .child(toggle_row(
                "Enhanced bitrate",
                "Picks the highest-bitrate stream YouTube offers for the chosen quality",
                "ebr",
                s.enhanced_bitrate,
                |s, v| s.enhanced_bitrate = v,
                cx,
            ))
            .child(toggle_row(
                "Ambient mode",
                "Soft glow of the video's colors around the player",
                "amb",
                s.ambient_mode,
                |s, v| s.ambient_mode = v,
                cx,
            ))
            .child(toggle_row(
                "Annotations",
                "Notes and links on older videos, restored from the Annotations Restored archive",
                "ann",
                s.annotations,
                |s, v| s.annotations = v,
                cx,
            ))
            .child(toggle_row(
                "Force original audio",
                "Play the original language instead of auto-dubbed tracks",
                "orig",
                s.original_audio,
                |s, v| s.original_audio = v,
                cx,
            ))
            .child(toggle_row(
                "Stable volume",
                "Balances quiet dialogue and loud peaks in real time",
                "stab",
                s.stable_volume,
                |s, v| s.stable_volume = v,
                cx,
            ))
            .child(row(
                "Audio preset",
                "Studio equalizer curve & Custom Mixer (bass, treble, pitch, preamp, surround, reverb)",
                self.choice(
                    "eq",
                    &crate::player::controller::AUDIO_PRESETS
                        .iter()
                        .map(|(k, _)| (k.to_string(), crate::player::controller::audio_preset_label(k)))
                        .collect::<Vec<_>>(),
                    s.audio_preset.clone(),
                    |s, v| s.audio_preset = v,
                    cx,
                ),
                cx,
            ))
            .when(s.audio_preset == "custom", |d| {
                d.child(self.eq_mixer_card(&s, cx))
            })
            .child(row(
                "Audio boost",
                "Extra loudness boost above 0 dB for quiet tracks",
                self.choice(
                    "boost",
                    &[
                        ("0".into(), "Off (0 dB)"),
                        ("300".into(), "+3 dB"),
                        ("600".into(), "+6 dB"),
                        ("1000".into(), "+10 dB"),
                    ],
                    s.audio_boost_mb.to_string(),
                    |s, v| s.audio_boost_mb = v.parse().unwrap_or(0),
                    cx,
                ),
                cx,
            ))
            .child(toggle_row(
                "Keep original pitch",
                "Preserve natural pitch when changing playback speed",
                "pitch",
                s.pitch_correction,
                |s, v| s.pitch_correction = v,
                cx,
            ))
            .child(toggle_row(
                "Mono audio",
                "Downmix stereo audio into a single mono channel",
                "amono",
                s.audio_mono,
                |s, v| s.audio_mono = v,
                cx,
            ))
            .child(toggle_row(
                "Dynamic range compressor",
                "Smooth sudden volume spikes and boost quiet speech",
                "acomp",
                s.audio_compressor,
                |s, v| s.audio_compressor = v,
                cx,
            ))
            .child(toggle_row(
                "Skip silence",
                "Fast-forward silent pauses during lectures and podcasts",
                "askip",
                s.audio_silence_skip,
                |s, v| s.audio_silence_skip = v,
                cx,
            ))
            .child(row(
                "Video fill / aspect",
                "Default framing mode inside the player",
                self.choice(
                    "aspect",
                    &crate::player::controller::ASPECT_MODES
                        .iter()
                        .map(|(k, l)| (k.to_string(), *l))
                        .collect::<Vec<_>>(),
                    s.video_aspect.clone(),
                    |s, v| s.video_aspect = v,
                    cx,
                ),
                cx,
            ))
            .child(toggle_row(
                "Video debanding",
                "Smooths color banding in dark gradients and skies",
                "deband",
                s.video_deband,
                |s, v| s.video_deband = v,
                cx,
            ))
            .child(row(
                crate::i18n::t("player.sharpen"),
                "Crispness enhancement filter applied through mpv",
                self.choice(
                    "sharpen",
                    &crate::player::controller::SHARPEN_MODES
                        .iter()
                        .map(|(k, l)| (k.to_string(), *l))
                        .collect::<Vec<_>>(),
                    s.video_sharpen.clone(),
                    |s, v| s.video_sharpen = v,
                    cx,
                ),
                cx,
            ))
            .child(row(
                crate::i18n::t("player.hdr_tone"),
                "Tone mapping algorithm when playing HDR streams on SDR displays",
                self.choice(
                    "hdrtone",
                    &crate::player::controller::HDR_TONE_MAPPINGS
                        .iter()
                        .map(|(k, l)| (k.to_string(), *l))
                        .collect::<Vec<_>>(),
                    s.hdr_tone_mapping.clone(),
                    |s, v| s.hdr_tone_mapping = v,
                    cx,
                ),
                cx,
            ))
    }

    fn tweaks(&self, cx: &mut Context<Self>) -> Div {
        let s = store::settings_snapshot();
        card(cx)
            .child(toggle_row(
                "Shorts: play next automatically",
                "Move to the next Short when one ends",
                "sha",
                s.shorts_autoadvance,
                |s, v| s.shorts_autoadvance = v,
                cx,
            ))
            .child(toggle_row(
                "Open Shorts in the regular player",
                "",
                "shp",
                s.shorts_in_player,
                |s, v| s.shorts_in_player = v,
                cx,
            ))
            .child(toggle_row(
                "Remember last quality",
                "Use the quality you picked last as the default",
                "rq",
                s.remember_quality,
                |s, v| s.remember_quality = v,
                cx,
            ))
            .child(toggle_row(
                "Double-click for fullscreen",
                "",
                "dcf",
                s.double_click_fullscreen,
                |s, v| s.double_click_fullscreen = v,
                cx,
            ))
            .child(toggle_row(
                "Exit fullscreen when a video ends",
                "",
                "efe",
                s.exit_fullscreen_at_end,
                |s, v| s.exit_fullscreen_at_end = v,
                cx,
            ))
            .child(row(
                "Controls shade",
                "Gradient behind the player controls",
                self.choice(
                    "shade",
                    &[
                        ("light".to_string(), "Light"),
                        ("default".to_string(), "Default"),
                        ("strong".to_string(), "Strong"),
                    ],
                    s.controls_shade.clone(),
                    |s, v| s.controls_shade = v,
                    cx,
                ),
                cx,
            ))
    }

    fn general(&self, cx: &mut Context<Self>) -> Div {
        let s = store::settings_snapshot();
        let account = crate::api::auth::account().filter(|_| crate::api::auth::signed_in());
        let account_ctl = if account.is_some() {
            div()
                .flex()
                .items_center()
                .gap_2()
                .child(
                    pill(
                        "acct-sync",
                        Some("refresh-cw"),
                        crate::i18n::t("mobile.sync_now"),
                        cx,
                    )
                    .on_click(|_, _, cx| crate::ui::app::sync_full_account(cx)),
                )
                .child(
                    pill(
                        "acct-out",
                        Some("log-out"),
                        crate::i18n::t("mobile.sign_out"),
                        cx,
                    )
                    .on_click(|_, _, cx| crate::ui::app::sign_out(cx)),
                )
                .into_any_element()
        } else {
            pill(
                "acct-in",
                Some("circle-user"),
                crate::i18n::t("topbar.sign_in"),
                cx,
            )
            .on_click(|_, window, cx| crate::ui::app::open_sign_in(window, cx))
            .into_any_element()
        };
        let account_desc = account
            .map(|a| a.name)
            .unwrap_or_else(|| crate::i18n::t("mobile.account_desc").to_string());
        card(cx)
            .child(row(crate::i18n::t("mobile.account"), &account_desc, account_ctl, cx))
            .child({
                let (desc, ctl) = match crate::api::web::account_name().filter(|_| crate::api::web::connected()) {
                    Some(name) => (
                        format!("{} {name}", crate::i18n::t("mobile.connected_as")),
                        pill("web-out", Some("unlink"), crate::i18n::t("mobile.disconnect"), cx)
                            .on_click(|_, _, cx| crate::ui::app::disconnect_web(cx)),
                    ),
                    None if crate::api::web::session_expired() => (
                        "Session expired — reconnect to resume synced history".to_string(),
                        pill("web-re", Some("refresh-cw"), "Reconnect", cx)
                            .on_click(|_, _, cx| crate::ui::app::open_web_sign_in(cx)),
                    ),
                    None => (
                        crate::i18n::t("mobile.web_history_desc").to_string(),
                        pill("web-in", Some("history"), crate::i18n::t("mobile.connect"), cx)
                            .on_click(|_, _, cx| crate::ui::app::open_web_sign_in(cx)),
                    ),
                };
                row(crate::i18n::t("mobile.web_history"), &desc, ctl, cx)
            })
            .child(row(crate::i18n::t("set.ui_lang"), crate::i18n::t("set.ui_lang_desc"), self.dropdown("dd-ui-lang", crate::i18n::UI_LANGUAGES, s.ui_language.clone(), |s, v| s.ui_language = v, cx), cx))
            .child(row(crate::i18n::t("set.theme"), crate::i18n::t("set.theme_desc"), self.choice("theme", &[("dark".to_string(), crate::i18n::t("theme.dark")), ("light".to_string(), crate::i18n::t("theme.light")), ("system".to_string(), crate::i18n::t("theme.system"))], s.theme.clone(), |s, v| s.theme = v, cx), cx))
            .child(toggle_row(crate::i18n::t("theme.oled"), "Pure #000000 canvas in Dark mode", "oled", s.oled_black, |s, v| s.oled_black = v, cx))
            .child(toggle_row(crate::i18n::t("theme.high_contrast"), "Stronger borders and secondary text contrast", "hc", s.high_contrast, |s, v| s.high_contrast = v, cx))
            .child(toggle_row(crate::i18n::t("theme.reduced_motion"), "Minimize UI transitions and ambient animations", "rmot", s.reduced_motion, |s, v| s.reduced_motion = v, cx))
            .child(row(crate::i18n::t("set.accent"), "Switches, highlights, progress and the seek bar", accent_swatches(s.accent, cx), cx))
            .child(row(crate::i18n::t("set.start_page"), "", self.choice("start", &[("home".to_string(), crate::i18n::t("nav.home")), ("subscriptions".to_string(), crate::i18n::t("nav.subscriptions")), ("history".to_string(), crate::i18n::t("nav.history"))], s.start_page.clone(), |s, v| s.start_page = v, cx), cx))
            .child(toggle_row(crate::i18n::t("set.continue_watching"), crate::i18n::t("set.continue_watching_desc"), "cw", s.show_continue_watching, |s, v| s.show_continue_watching = v, cx))
            .child(toggle_row(crate::i18n::t("set.restore_tabs"), crate::i18n::t("set.restore_tabs_desc"), "rtabs", s.restore_tabs, |s, v| s.restore_tabs = v, cx))
            .when(cfg!(windows), |d| {
                d.child(toggle_row(
                    crate::i18n::t("set.tray"),
                    "Hide the main window to the Windows notification area on close (Windows tray menu stays active)",
                    "tray",
                    s.minimize_to_tray,
                    |s, v| s.minimize_to_tray = v,
                    cx,
                ))
                .child(toggle_row(
                    crate::i18n::t("set.global_media"),
                    "Respond to hardware Play/Pause, Next, Previous and Stop media keys globally on Windows",
                    "gmedia",
                    s.global_media_keys,
                    |s, v| s.global_media_keys = v,
                    cx,
                ))
            })
            .child(row(
                crate::i18n::t("set.break_reminder"),
                "Optional reminder during continuous playback",
                self.choice(
                    "brk",
                    &[(0u32, "Off"), (30, "30m"), (45, "45m"), (60, "60m"), (90, "90m")],
                    s.break_reminder_mins,
                    |s, v| s.break_reminder_mins = v,
                    cx,
                ),
                cx,
            ))
            .child(row(crate::i18n::t("set.ui_scale"), "", self.choice("scale", &[(0.9f32, "90%"), (1.0, "100%"), (1.1, "110%"), (1.25, "125%")], s.ui_scale, |s, v| s.ui_scale = v, cx), cx))
            .child(toggle_row("Always show scrollbars", "Otherwise they appear when the pointer is over a page. Drag one, or click its track, to scroll", "sbar", s.always_scrollbars, |s, v| s.always_scrollbars = v, cx))
            .child(row(crate::i18n::t("set.density"), "", self.choice("density", &[("compact".to_string(), "Compact"), ("default".to_string(), "Default"), ("comfortable".to_string(), "Comfortable")], s.density.clone(), |s, v| s.density = v, cx), cx))
            .child(row(crate::i18n::t("set.thumb_radius"), "", self.choice("radius", &[(0.0f32, "Square"), (6.0, "Small"), (12.0, "Rounded"), (18.0, "Large")], s.thumb_radius, |s, v| s.thumb_radius = v, cx), cx))
            .child(row(crate::i18n::t("set.grid_columns"), "", self.choice("cols", &[(0u32, "Auto"), (3, "3"), (4, "4"), (5, "5"), (6, "6")], s.grid_columns, |s, v| s.grid_columns = v, cx), cx))
            .child(toggle_row("Play videos on hover", "Muted preview when the pointer rests on a thumbnail", "hovp", s.hover_preview, |s, v| s.hover_preview = v, cx))
            .child(row(crate::i18n::t("set.region"), "Trending, Explore and search results", self.dropdown("dd-region", crate::locale::REGIONS, s.region.clone(), |s, v| s.region = v, cx), cx))
            .child(row(crate::i18n::t("set.content_lang"), crate::i18n::t("set.content_lang_desc"), self.dropdown("dd-lang", crate::locale::LANGUAGES, s.language.clone(), |s, v| s.language = v, cx), cx))
    }

    fn player(&self, cx: &mut Context<Self>) -> Div {
        let s = store::settings_snapshot();
        card(cx)
            .child(row(
                "Default quality",
                "Auto adapts to your connection, or pick a maximum resolution",
                self.choice(
                    "q",
                    &[
                        (0u32, crate::i18n::t("player.quality_auto")),
                        (2160, "4K"),
                        (1440, "1440p"),
                        (1080, "1080p"),
                        (720, "720p"),
                        (480, "480p"),
                        (360, "360p"),
                        (240, "240p"),
                        (144, "144p"),
                    ],
                    s.default_quality,
                    |s, v| s.default_quality = v,
                    cx,
                ),
                cx,
            ))
            .child(row("Preferred codec", "", self.choice("codec", &[("vp9".to_string(), "VP9"), ("av1".to_string(), "AV1"), ("h264".to_string(), "H.264")], s.codec_pref.clone(), |s, v| s.codec_pref = v, cx), cx))
            .child(row("Default speed", "", self.choice("speed", &[(0.75f64, "0.75x"), (1.0, "1x"), (1.25, "1.25x"), (1.5, "1.5x"), (1.75, "1.75x"), (2.0, "2x")], s.default_speed, |s, v| s.default_speed = v, cx), cx))
            .child(toggle_row("Remember speed per channel", "", "rsp", s.remember_speed_per_channel, |s, v| s.remember_speed_per_channel = v, cx))
            .child(toggle_row("Autoplay next video", "", "autoplay", s.autoplay_next, |s, v| s.autoplay_next = v, cx))
            .child(toggle_row("Resume where you left off", "", "resume", s.resume_playback, |s, v| s.resume_playback = v, cx))
            .child(toggle_row("Loop videos by default", "", "loop", s.loop_video, |s, v| s.loop_video = v, cx))
            .child(toggle_row("Audio only mode", "", "ao", s.audio_only, |s, v| s.audio_only = v, cx))
            .child(toggle_row("Hardware decoding", "Takes effect after restart", "hw", s.hwdec, |s, v| s.hwdec = v, cx))
            .child(toggle_row("Captions on by default", "", "cc", s.captions_enabled, |s, v| s.captions_enabled = v, cx))
            .child(row("Caption language", "Preferred subtitle track", self.dropdown("dd-cap", crate::locale::LANGUAGES, s.captions_lang.clone(), |s, v| s.captions_lang = v, cx), cx))
            .child(row("Caption size", "", self.choice("capsize", &[(30u32, "Small"), (40, "Medium"), (52, "Large"), (64, "Extra large")], s.caption_size, |s, v| s.caption_size = v, cx), cx))
            .child(row(
                "Caption font",
                "",
                self.choice("capfont", &[("sans".to_string(), "Sans-serif"), ("serif".to_string(), "Serif"), ("mono".to_string(), "Monospace"), ("casual".to_string(), "Casual")], s.caption_font.clone(), |s, v| s.caption_font = v, cx),
                cx,
            ))
            .child(row("Caption color", "", self.choice("capcolor", CAPTION_COLORS, s.caption_color, |s, v| s.caption_color = v, cx), cx))
            .child(row("Caption opacity", "", self.choice("capop", OPACITIES, s.caption_opacity, |s, v| s.caption_opacity = v, cx), cx))
            .child(toggle_row("Caption background", "", "capbg", s.caption_background, |s, v| s.caption_background = v, cx))
            .when(s.caption_background, |d| {
                d.child(row("Background color", "", self.choice("capbgc", CAPTION_COLORS, s.caption_bg_color, |s, v| s.caption_bg_color = v, cx), cx))
                    .child(row("Background opacity", "", self.choice("capbgo", OPACITIES, s.caption_bg_opacity, |s, v| s.caption_bg_opacity = v, cx), cx))
            })
            .when(!s.caption_background, |d| {
                d.child(row(
                    "Character edge",
                    "Around the text when there's no background",
                    self.choice(
                        "capedge",
                        &[("outline-shadow".to_string(), "Outline and shadow"), ("outline".to_string(), "Outline"), ("shadow".to_string(), "Drop shadow"), ("none".to_string(), "None")],
                        s.caption_edge.clone(),
                        |s, v| s.caption_edge = v,
                        cx,
                    ),
                    cx,
                ))
            })
            .child(row("Preview", "", caption_preview(&s), cx))
            .child(row("Hide controls after", "", self.choice("hide", &[(1500u64, "1.5s"), (2500, "2.5s"), (4000, "4s"), (8000, "8s")], s.controls_hide_ms, |s, v| s.controls_hide_ms = v, cx), cx))
            .child(toggle_row("Seek bar preview thumbnails", "", "sbprev", s.show_storyboard, |s, v| s.show_storyboard = v, cx))
            .child(row("Arrow key seek step", "", self.choice("step", &[(5.0f64, "5s"), (10.0, "10s"), (15.0, "15s"), (30.0, "30s")], s.seek_step, |s, v| s.seek_step = v, cx), cx))
            .child(row(
                "External player",
                &match crate::downloads::detect_player() {
                    Some((name, _)) => format!("Leave empty to use {name}, which is installed. Or enter the path to another player"),
                    None => "Leave empty to use VLC or mpv when installed, or your default player. Or enter the path to another player".to_string(),
                },
                text_field(&self.input("external"), 320., cx),
                cx,
            ))
    }

    fn sponsorblock(&self, cx: &mut Context<Self>) -> Div {
        let p = pal(cx);
        let s = store::settings_snapshot();
        let mut c = card(cx)
            .child(toggle_row("Enable SponsorBlock", "", "sb", s.sponsorblock, |s, v| s.sponsorblock = v, cx))
            .child(toggle_row("Show skip notifications", "With an “Unskip” button", "sbn", s.sb_notify, |s, v| s.sb_notify = v, cx))
            .child(row("Minimum segment duration (seconds)", "", text_field(&self.input("sb_min"), 100., cx), cx))
            .child(row("Server", "", text_field(&self.input("sb_server"), 320., cx), cx))
            .child(stacked_row(
                "Private user ID",
                "Paste the ID from the SponsorBlock extension or another app, or generate one. Keep it secret.",
                div()
                    .flex()
                    .items_center()
                    .gap_2()
                    .w_full()
                    .child({
                        let p = pal(cx);
                        div()
                            .flex_1()
                            .min_w_0()
                            .px_3()
                            .py_1()
                            .rounded_lg()
                            .border_1()
                            .border_color(p.border)
                            .bg(p.bg)
                            .child(Input::new(&self.input("sb_user_id")).appearance(false))
                    })
                    .when(!s.sb_user_id.is_empty(), |d| {
                        let id = s.sb_user_id.clone();
                        d.child(pill("sbid-copy", Some("copy"), "Copy", cx).flex_none().on_click(move |_, _, cx| {
                            copy_to_clipboard_with_label(id.clone(), "Private ID copied", cx);
                        }))
                    })
                    .child(pill("sbid-gen", Some("key-round"), "Generate", cx).flex_none().on_click(cx.listener(|this, _, window, cx| {
                        let id = crate::api::services::new_sb_user_id();
                        store::update_settings(|s| s.sb_user_id = id.clone());
                        this.input("sb_user_id").update(cx, |i, cx| i.set_value(id, window, cx));
                        toast(cx, "New SponsorBlock ID created");
                        this.load_sb_stats(cx);
                        after_change("sbid", window, cx);
                    }))),
                cx,
            ));
        for (cat, name, color) in SB_CATEGORIES {
            let cur = s
                .sb_actions
                .get(*cat)
                .cloned()
                .unwrap_or_else(|| "off".into());
            let opts: Vec<(String, &str)> = [
                ("skip", "Auto skip"),
                ("ask", "Ask"),
                ("show", "Show in seek bar"),
                ("off", "Off"),
            ]
            .into_iter()
            .filter(|(v, _)| !(*cat == "poi_highlight" && (*v == "skip" || *v == "ask")))
            .map(|(v, l)| (v.to_string(), l))
            .collect();
            let items = opts
                .iter()
                .map(|(v, l)| {
                    (
                        l.to_string(),
                        String::new(),
                        *v == cur,
                        (cat.to_string(), v.clone()),
                    )
                })
                .collect();
            let label = opts
                .iter()
                .find(|(v, _)| *v == cur)
                .map(|(_, l)| l.to_string())
                .unwrap_or_default();
            let ctl = self.select(
                SharedString::from(format!("sbcat-{cat}")),
                label,
                180.,
                items,
                |s, (c, v): (String, String)| {
                    s.sb_actions.insert(c, v);
                },
                cx,
            );
            c = c.child(row(
                name,
                "",
                div()
                    .flex()
                    .items_center()
                    .gap_3()
                    .child(div().size_3().rounded_full().bg(rgb(*color)))
                    .child(ctl),
                cx,
            ));
        }
        let _ = p;
        div()
            .flex()
            .flex_col()
            .gap_6()
            .child(self.sb_stats_card(cx))
            .child(c)
            .child(
                card(cx)
                    .child(toggle_row(
                        "DeArrow titles",
                        "",
                        "dat",
                        s.dearrow_titles,
                        |s, v| s.dearrow_titles = v,
                        cx,
                    ))
                    .child(toggle_row(
                        "DeArrow thumbnails",
                        "",
                        "dath",
                        s.dearrow_thumbnails,
                        |s, v| s.dearrow_thumbnails = v,
                        cx,
                    ))
                    .child(toggle_row(
                        "Return YouTube Dislike",
                        "",
                        "ryd",
                        s.ryd,
                        |s, v| s.ryd = v,
                        cx,
                    )),
            )
    }

    /// Contribution stats for the private ID, like the extension's popup.
    fn sb_stats_card(&self, cx: &mut Context<Self>) -> AnyElement {
        let p = pal(cx);
        let s = store::settings_snapshot();
        let hidden = QUERY.with(|q| {
            let q = q.borrow();
            !q.is_empty() && !"sponsorblock stats contributions segments saved".contains(q.as_str())
        });
        if s.sb_user_id.trim().is_empty() || hidden {
            return div().into_any_element();
        }
        let stat = |value: String, label: &str| {
            div()
                .flex()
                .flex_col()
                .flex_1()
                .min_w(px(120.))
                .gap_1()
                .p_4()
                .rounded_lg()
                .bg(p.bg)
                .child(
                    div()
                        .text_xl()
                        .font_weight(FontWeight::BOLD)
                        .text_color(p.text)
                        .child(value),
                )
                .child(div().text_xs().text_color(p.text2).child(label.to_string()))
        };
        let body = match &self.sb_stats {
            None => div()
                .py_3()
                .text_sm()
                .text_color(p.text2)
                .child("Loading your stats…")
                .into_any_element(),
            Some(Err(e)) => div()
                .flex()
                .items_center()
                .justify_between()
                .py_3()
                .child(
                    div()
                        .text_sm()
                        .text_color(p.text2)
                        .child(format!("Couldn't load stats: {e}")),
                )
                .child(
                    pill("sb-retry", Some("refresh-cw"), "Retry", cx)
                        .on_click(cx.listener(|this, _, _, cx| this.load_sb_stats(cx))),
                )
                .into_any_element(),
            Some(Ok(u)) => {
                let fmt = crate::api::services::compact_count;
                div()
                    .flex()
                    .flex_col()
                    .gap_3()
                    .py_3()
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .gap_2()
                            .text_sm()
                            .text_color(p.text)
                            .child(icon("shield-check").size_4().text_color(p.text2))
                            .child(if u.user_name.is_empty() {
                                "Your contributions".to_string()
                            } else {
                                format!("{} · your contributions", u.user_name)
                            })
                            .when(u.vip, |d| {
                                d.child(
                                    div()
                                        .px_2()
                                        .rounded_full()
                                        .bg(p.accent)
                                        .text_xs()
                                        .text_color(p.on_accent)
                                        .child("VIP"),
                                )
                            }),
                    )
                    .child(
                        div()
                            .flex()
                            .flex_wrap()
                            .gap_3()
                            .child(stat(fmt(u.segments), "segments submitted"))
                            .child(stat(fmt(u.views), "skips by others"))
                            .child(stat(
                                crate::api::services::format_saved_minutes(u.minutes_saved),
                                "of people's time saved",
                            ))
                            .child(stat(format!("{:.1}", u.reputation), "reputation")),
                    )
                    .when(u.segments == 0, |d| {
                        d.child(div().text_xs().text_color(p.text2).child(
                            "No submissions yet for this ID. Segments you submit will count here.",
                        ))
                    })
                    .when(u.warnings > 0, |d| {
                        d.child(
                            div()
                                .text_xs()
                                .text_color(p.text2)
                                .child(format!("{} active warning(s) on this account", u.warnings)),
                        )
                    })
                    .into_any_element()
            }
        };
        card(cx)
            .child(
                div()
                    .flex()
                    .items_center()
                    .justify_between()
                    .pt_2()
                    .child(
                        div()
                            .text_sm()
                            .font_weight(FontWeight::SEMIBOLD)
                            .text_color(p.text)
                            .child("Your SponsorBlock stats"),
                    )
                    .child(
                        icon_button("sb-refresh", "refresh-cw", cx)
                            .on_click(cx.listener(|this, _, _, cx| this.load_sb_stats(cx))),
                    ),
            )
            .child(body)
            .into_any_element()
    }

    fn content(&self, cx: &mut Context<Self>) -> Div {
        let p = pal(cx);
        let s = store::settings_snapshot();
        let mut kw = div().flex().flex_wrap().gap_2();
        for k in s.blocked_keywords.iter() {
            let k2 = k.clone();
            kw = kw.child(
                div()
                    .id(SharedString::from(format!("kw-{k}")))
                    .flex()
                    .items_center()
                    .gap_1()
                    .px_3()
                    .py_1()
                    .rounded_full()
                    .bg(p.chip)
                    .text_sm()
                    .cursor_pointer()
                    .child(k.clone())
                    .child(icon("x").size_3().text_color(p.text2))
                    .on_click(move |_, _, cx| {
                        let k3 = k2.clone();
                        store::update_settings(|s| s.blocked_keywords.retain(|x| *x != k3));
                        crate::ui::app::refresh_all_pages(cx);
                    }),
            );
        }
        let mut chans = div().flex().flex_col();
        for (id, name) in s.blocked_channels.iter() {
            let id2 = id.clone();
            chans = chans.child(
                div()
                    .flex()
                    .items_center()
                    .justify_between()
                    .py_1()
                    .child(div().text_sm().child(name.clone()))
                    .child(
                        pill(SharedString::from(format!("unb-{id}")), None, "Unblock", cx)
                            .on_click(move |_, _, cx| {
                                let i = id2.clone();
                                store::update_settings(|s| {
                                    s.blocked_channels.retain(|(c, _)| *c != i)
                                });
                                crate::ui::app::refresh_all_pages(cx);
                            }),
                    ),
            );
        }
        div()
            .flex()
            .flex_col()
            .gap_6()
            .child(
                card(cx)
                    .child(toggle_row(
                        "Hide Shorts",
                        "",
                        "hs",
                        s.hide_shorts,
                        |s, v| s.hide_shorts = v,
                        cx,
                    ))
                    .child(toggle_row(
                        "Hide live streams",
                        "",
                        "hl",
                        s.hide_live,
                        |s, v| s.hide_live = v,
                        cx,
                    ))
                    .child(toggle_row(
                        "Hide upcoming / premieres",
                        "",
                        "hu",
                        s.hide_upcoming,
                        |s, v| s.hide_upcoming = v,
                        cx,
                    ))
                    .child(toggle_row(
                        "Hide comments",
                        "",
                        "hcomm",
                        s.hide_comments,
                        |s, v| s.hide_comments = v,
                        cx,
                    ))
                    .child(toggle_row(
                        "Hide related videos",
                        "",
                        "hr",
                        s.hide_related,
                        |s, v| s.hide_related = v,
                        cx,
                    ))
                    .child(toggle_row(
                        "Hide description",
                        "",
                        "hd",
                        s.hide_description,
                        |s, v| s.hide_description = v,
                        cx,
                    ))
                    .child(toggle_row(
                        "Hide view counts",
                        "",
                        "hv",
                        s.hide_view_counts,
                        |s, v| s.hide_view_counts = v,
                        cx,
                    ))
                    .child(toggle_row(
                        "Hide channel avatars",
                        "",
                        "ha",
                        s.hide_channel_avatars,
                        |s, v| s.hide_channel_avatars = v,
                        cx,
                    ))
                    .child(toggle_row(
                        "Hide chapters",
                        "",
                        "hch",
                        s.hide_chapters,
                        |s, v| s.hide_chapters = v,
                        cx,
                    ))
                    .child(toggle_row(
                        "Hide Explore / trending",
                        "",
                        "he",
                        s.hide_explore,
                        |s, v| s.hide_explore = v,
                        cx,
                    ))
                    .child(toggle_row(
                        "Hide watched videos in feeds",
                        "",
                        "hw2",
                        s.hide_watched_in_feed,
                        |s, v| s.hide_watched_in_feed = v,
                        cx,
                    )),
            )
            .child(
                card(cx)
                    .child(row(
                        "Blocked keywords",
                        "",
                        div()
                            .border_b_1()
                            .border_color(p.border)
                            .w(px(280.))
                            .max_w_full()
                            .child(Input::new(&self.keyword).appearance(false)),
                        cx,
                    ))
                    .child(div().py_3().child(kw)),
            )
            .child(
                card(cx)
                    .child(row("Blocked channels", "", div(), cx))
                    .child(div().py_2().child(if s.blocked_channels.is_empty() {
                        div()
                            .text_xs()
                            .text_color(p.text2)
                            .child("None")
                            .into_any_element()
                    } else {
                        chans.into_any_element()
                    })),
            )
    }

    fn subscriptions(&self, cx: &mut Context<Self>) -> Div {
        let s = store::settings_snapshot();
        card(cx)
            .child(row(
                "Feed source",
                "",
                self.choice(
                    "fs",
                    &[("full".to_string(), "Full"), ("rss".to_string(), "RSS")],
                    s.feed_source.clone(),
                    |s, v| s.feed_source = v,
                    cx,
                ),
                cx,
            ))
            .child(toggle_row(
                "Include Shorts in feed",
                "Extra request per channel",
                "fis",
                s.feed_include_shorts,
                |s, v| s.feed_include_shorts = v,
                cx,
            ))
            .child(toggle_row(
                "Include live streams in feed",
                "",
                "fil",
                s.feed_include_live,
                |s, v| s.feed_include_live = v,
                cx,
            ))
    }

    fn privacy(&self, cx: &mut Context<Self>) -> Div {
        let s = store::settings_snapshot();
        let incog = store::incognito();
        card(cx)
            .child({
                let p = pal(cx);
                let toggle = div()
                    .id("incog-set")
                    .focusable()
                    .tab_index(0)
                    .role(Role::Switch)
                    .aria_label(crate::i18n::t("privacy.incognito"))
                    .aria_toggled(if incog { Toggled::True } else { Toggled::False })
                    .border_1()
                    .border_color(transparent_black())
                    .focus_visible(move |s| s.border_color(p.text))
                    .flex_none()
                    .relative()
                    .w(px(40.))
                    .h(px(24.))
                    .rounded_full()
                    .cursor_pointer()
                    .bg(if incog { p.accent } else { p.hover })
                    .child(
                        div()
                            .absolute()
                            .top(px(4.))
                            .left(if incog { px(20.) } else { px(4.) })
                            .size(px(16.))
                            .rounded_full()
                            .bg(if incog { p.on_accent } else { p.text2 }),
                    )
                    .on_click(move |_, _, cx| {
                        let on = store::toggle_incognito();
                        toast(
                            cx,
                            crate::i18n::t(if on {
                                "topbar.incognito_on"
                            } else {
                                "topbar.incognito_off"
                            }),
                        );
                        crate::ui::app::refresh_all_pages(cx);
                    });
                row(
                    crate::i18n::t("privacy.incognito"),
                    "Shortcut: Ctrl+Shift+N",
                    toggle,
                    cx,
                )
            })
            .child(toggle_row(
                "Save watch history",
                "Kept on this computer, and in your YouTube history when connected in General",
                "he2",
                s.history_enabled,
                |s, v| s.history_enabled = v,
                cx,
            ))
            .child(toggle_row(
                "Save search history",
                "",
                "se",
                s.search_history_enabled,
                |s, v| s.search_history_enabled = v,
                cx,
            ))
            .child(row(
                "Clear search history",
                "",
                pill("csh", Some("trash-2"), "Clear", cx).on_click(|_, window, cx| {
                    crate::ui::app::confirm(
                        "Clear search history?",
                        "Saved search suggestions on this device will be removed.",
                        "Clear",
                        window,
                        cx,
                        |_, cx| {
                            store::search_history_clear();
                            toast(cx, "Search history cleared");
                        },
                    );
                }),
                cx,
            ))
            .child(row(
                crate::i18n::t("privacy.clear_old_history"),
                "",
                pill("cwh-30", Some("trash-2"), "Clear > 30d", cx).on_click(|_, window, cx| {
                    crate::ui::app::confirm(
                        "Remove old watch history?",
                        "Entries older than 30 days will be deleted.",
                        "Clear > 30d",
                        window,
                        cx,
                        |_, cx| {
                            let n = store::history_clear_older_than(30);
                            cx.set_global(crate::ui::cards::Watched(store::progress_map()));
                            toast(cx, format!("Removed {n} entries older than 30 days"));
                            cx.refresh_windows();
                        },
                    );
                }),
                cx,
            ))
            .child(row(
                "Clear watch history",
                "",
                pill("cwh", Some("trash-2"), "Clear", cx).on_click(|_, window, cx| {
                    crate::ui::app::confirm(
                        "Clear watch history?",
                        "All watch history and resume positions on this device will be deleted.",
                        "Clear",
                        window,
                        cx,
                        |_, cx| {
                            store::history_clear();
                            cx.default_global::<crate::ui::cards::Watched>().0.clear();
                            toast(cx, "Watch history cleared");
                            crate::ui::app::refresh_all_pages(cx);
                        },
                    );
                }),
                cx,
            ))
    }

    fn network(&self, cx: &mut Context<Self>) -> Div {
        let s = store::settings_snapshot();
        let (running, port, ips, pin) = crate::remote::status_summary();
        let addr_label = if !running {
            "Server paused (enable above to accept connections)".to_string()
        } else if ips.is_empty() {
            format!(
                "Listening on 0.0.0.0:{port} • UDP discovery :{}",
                crate::remote::DISCOVERY_PORT
            )
        } else {
            format!(
                "{} • UDP discovery active",
                ips.iter()
                    .map(|ip| format!("{ip}:{port}"))
                    .collect::<Vec<_>>()
                    .join(", ")
            )
        };
        card(cx)
            .child(row(
                "Playback client",
                "Which YouTube app WeTube Stream presents itself as to get video streams. Try another one if videos stop playing or fail to load.",
                self.choice(
                    "sb2",
                    &[
                        ("auto".to_string(), "Auto (recommended)"),
                        ("visionos".to_string(), "visionOS"),
                        ("android_vr".to_string(), "Android VR"),
                        ("ytdlp".to_string(), "yt-dlp"),
                    ],
                    if s.stream_backend == "innertube" { "visionos".to_string() } else { s.stream_backend.clone() },
                    |s, v| {
                        s.stream_backend = v;
                        crate::api::streams::clear_cache();
                    },
                    cx,
                ),
                cx,
            ))
            .when(cfg!(target_os = "linux"), |d| {
                d.child(row(
                    "Display server",
                    "On Wayland desktops, X11 runs through XWayland. Choose X11 if the window doesn't appear. Takes effect after restart",
                    self.choice(
                        "display",
                        &[("auto".to_string(), "Auto"), ("wayland".to_string(), "Wayland"), ("x11".to_string(), "X11")],
                        s.display_server.clone(),
                        |s, v| s.display_server = v,
                        cx,
                    ),
                    cx,
                ))
            })
            .child(row(
                "yt-dlp path",
                &match &self.ytdlp_version {
                    Some(v) => format!("Detected yt-dlp {v}"),
                    None => "yt-dlp not found — install it for downloads in all qualities and the fallback extractor".into(),
                },
                text_field(&self.input("ytdlp"), 320., cx),
                cx,
            ))
            .child(toggle_row("Use IPv4 only", "Avoids YouTube's “confirm you're not a bot” check on flagged IPv6 networks (restart required)", "ipv4", s.ipv4_only, |s, v| s.ipv4_only = v, cx))
            .child(row("Proxy", "Restart required", text_field(&self.input("proxy"), 320., cx), cx))
            .child(row("Update yt-dlp", "", pill("ytu", Some("refresh-cw"), "Update", cx).on_click(cx.listener(|_this, _, _, cx| {
                cx.spawn(async move |this, cx| {
                    let out = blocking(|| {
                        crate::api::streams::reset_ytdlp_cache();
                        crate::api::streams::ytdlp_path().map(|p| {
                            let mut c = std::process::Command::new(p);
                            c.arg("-U");
                            crate::api::streams::hide_window(&mut c);
                            c.output().map(|o| String::from_utf8_lossy(&o.stdout).lines().last().unwrap_or("").to_string()).unwrap_or_else(|e| e.to_string())
                        })
                    })
                    .await;
                    let _ = this.update(cx, |this, cx| {
                        this.check_tools(cx);
                        toast(cx, out.unwrap_or_else(|| "yt-dlp not found".into()));
                    });
                })
                .detach();
            })), cx))
            .child(toggle_row(
                "WeTube Remote (Mobile -> Desktop)",
                "Allow WeTube Stream Mobile on the same LAN to cast & control this Desktop player without a server",
                "remote-enabled",
                s.remote_enabled,
                |s, v| s.remote_enabled = v,
                cx,
            ))
            .child(toggle_row(
                "Require 6-digit Pairing PIN",
                "Require the PIN below when connecting a mobile controller",
                "remote-pin-req",
                s.remote_require_pin,
                |s, v| s.remote_require_pin = v,
                cx,
            ))
            .child(row(
                "Desktop Remote Name",
                "Shown to mobile devices during LAN discovery",
                text_field(&self.input("remote_device_name"), 260., cx),
                cx,
            ))
            .child(row(
                "Remote TCP Port",
                "Default 38422 (1024-65535, applies immediately)",
                text_field(&self.input("remote_port"), 120., cx),
                cx,
            ))
            .child(row(
                "Desktop Remote Address",
                &addr_label,
                div()
                    .px_2p5()
                    .py_1()
                    .rounded_full()
                    .text_xs()
                    .font_weight(FontWeight::SEMIBOLD)
                    .bg(if s.remote_enabled && running { pal(cx).accent } else { pal(cx).chip })
                    .text_color(if s.remote_enabled && running { pal(cx).on_accent } else { pal(cx).text2 })
                    .child(if s.remote_enabled && running { "Active" } else { "Paused" }),
                cx,
            ))
            .child(row(
                &format!("Pairing PIN: {pin}"),
                "Scan the QR code or enter this 6-digit PIN in WeTube Stream Android -> Cast",
                div()
                    .flex()
                    .items_center()
                    .gap_2()
                    .child(pill("show-qr", Some("cast"), "Show QR Code", cx).on_click(|_, _, cx| {
                        crate::ui::app::open_remote_cast(cx);
                    }))
                    .child(pill("new-pin", Some("refresh-cw"), "New PIN", cx).on_click(cx.listener(|_, _, _, cx| {
                        let next = store::regenerate_remote_pin();
                        crate::remote::clear_paired_tokens();
                        toast(cx, format!("New Remote PIN: {next}"));
                        cx.notify();
                    }))),
                cx,
            ))
    }

    fn downloads(&self, cx: &mut Context<Self>) -> Div {
        let s = store::settings_snapshot();
        card(cx)
            .child(row(
                "Download folder",
                "",
                div()
                    .flex()
                    .items_center()
                    .gap_2()
                    .child(text_field(&self.input("download_dir"), 300., cx))
                    .child(pill("dl-browse", Some("folder-open"), "Browse…", cx).on_click(cx.listener(|_, _, window, cx| {
                        let rx = cx.prompt_for_paths(PathPromptOptions {
                            files: false,
                            directories: true,
                            multiple: false,
                            prompt: Some("Select download folder".into()),
                        });
                        cx.spawn_in(window, async move |this, cx| {
                            if let Ok(Ok(Some(paths))) = rx.await
                                && let Some(dir) = paths.into_iter().next()
                            {
                                let path_str = dir.to_string_lossy().into_owned();
                                let _ = this.update_in(cx, |this, window, cx| {
                                    let p2 = path_str.clone();
                                    store::update_settings(|s| {
                                        s.download_dir = p2;
                                        s.download_dir_chosen = true;
                                    });
                                    this.input("download_dir").update(cx, |i, cx| i.set_value(path_str, window, cx));
                                    toast(cx, "Download folder updated");
                                    crate::ui::app::refresh_all_pages(cx);
                                    cx.notify();
                                });
                            }
                        })
                        .detach();
                    }))),
                cx,
            ))
            .child(row(
                "Default format",
                "",
                self.choice("df", &crate::downloads::FORMATS.iter().map(|(k, l)| (k.to_string(), *l)).collect::<Vec<_>>(), s.download_format.clone(), |s, v| s.download_format = v, cx),
                cx,
            ))
            .child(row(
                "yt-dlp",
                &match &self.ytdlp_version {
                    Some(v) => format!("Installed ({v}). Downloads in every quality, with SponsorBlock chapters"),
                    None => "Needed for downloads above 360p. WeTube Stream can fetch it for you".into(),
                },
                if let Some(f) = crate::downloads::ytdlp_fetch() {
                    fetch_progress("ytdlp-prog", f, cx)
                } else if self.ytdlp_version.is_some() {
                    div().into_any_element()
                } else {
                    pill("get-ytdlp", Some("download"), format!("Get yt-dlp ({})", crate::downloads::YTDLP_SIZE), cx)
                        .on_click(|_, _, cx| crate::downloads::fetch_ytdlp(cx))
                        .into_any_element()
                },
                cx,
            ))
            .child(row(
                "FFmpeg",
                match self.ffmpeg_found {
                    Some(true) => "Installed. Joins the video and audio of downloads above 360p",
                    Some(false) => "Needed to join video and audio above 360p. WeTube Stream can fetch it for you",
                    None => "",
                },
                if let Some(f) = crate::downloads::ffmpeg_fetch() {
                    fetch_progress("ffmpeg-prog", f, cx)
                } else if self.ffmpeg_found == Some(false) {
                    pill("get-ffmpeg", Some("download"), format!("Get FFmpeg ({})", crate::downloads::FFMPEG_SIZE), cx)
                        .on_click(|_, _, cx| crate::downloads::fetch_ffmpeg(cx))
                        .into_any_element()
                } else {
                    div().into_any_element()
                },
                cx,
            ))
            .child(toggle_row(crate::i18n::t("dl.embed_meta"), "Embeds title, artist, chapters & thumbnail via FFmpeg", "dl-meta", s.download_embed_meta, |s, v| s.download_embed_meta = v, cx))
            .child(toggle_row(crate::i18n::t("dl.sb_remove"), "Cuts sponsored segments during yt-dlp downloads (requires FFmpeg)", "dl-sbrm", s.download_sb_remove, |s, v| s.download_sb_remove = v, cx))
            .child(row(
                crate::i18n::t("dl.rate_limit"),
                "Caps yt-dlp download bandwidth",
                self.choice(
                    "dl-rate",
                    &[
                        ("".to_string(), "Unlimited"),
                        ("1M".to_string(), "1 MB/s"),
                        ("2M".to_string(), "2 MB/s"),
                        ("5M".to_string(), "5 MB/s"),
                        ("10M".to_string(), "10 MB/s"),
                    ],
                    s.download_rate_limit.clone(),
                    |s, v| s.download_rate_limit = v,
                    cx,
                ),
                cx,
            ))
    }

    fn data(&self, cx: &mut Context<Self>) -> Div {
        let p = pal(cx);
        let n_subs = store::subscriptions().len();
        let n_hist = store::progress_map().len();
        let n_pl = store::playlists().len();
        let n_notes = store::video_notes_all("", 10_000).len();
        let db_sz = store::format_bytes(store::db_size_bytes());
        div()
            .flex()
            .flex_col()
            .gap_6()
            .child(div().text_sm().text_color(p.text2).child(format!("{n_subs} subscriptions • {n_hist} history entries • {n_pl} playlists • {n_notes} notes • {db_sz} in {}", store::data_dir().display())))
            .child(
                card(cx)
                    .child(row(
                        crate::i18n::t("set.import"),
                        "Takeout, NewPipe, FreeTube, OPML or WeTube Stream backup",
                        pill("imp", Some("upload"), "Choose file…", cx).on_click(|_, _, cx| {
                            let rx = cx.prompt_for_paths(PathPromptOptions { files: true, directories: false, multiple: true, prompt: Some("Import".into()) });
                            cx.spawn(async move |cx| {
                                if let Ok(Ok(Some(paths))) = rx.await {
                                    for path in paths {
                                        let res = blocking(move || crate::import::import_file(&path)).await;
                                        cx.update(|cx| {
                                            match res {
                                                Ok(r) => toast(cx, r.to_string()),
                                                Err(e) => toast(cx, format!("Import failed: {e}")),
                                            }
                                            cx.set_global(crate::ui::cards::Watched(store::progress_map()));
                                            crate::ui::app::refresh_all_pages(cx);
                                        });
                                    }
                                }
                            })
                            .detach();
                        }),
                        cx,
                    ))
                    .child(row(crate::i18n::t("set.export_backup"), "", export_button("exp-all", "wetube-stream-backup.json", ExportKind::Backup, cx), cx))
                    .child(row("Export subscriptions (NewPipe JSON)", "", export_button("exp-np", "subscriptions.json", ExportKind::Subs, cx), cx))
                    .child(row("Export subscriptions (YouTube CSV)", "", export_button("exp-csv", "subscriptions.csv", ExportKind::Subs, cx), cx))
                    .child(row("Export subscriptions (OPML)", "For RSS readers", export_button("exp-opml", "subscriptions.opml", ExportKind::Subs, cx), cx)),
            )
            .child(
                card(cx)
                    .child(div().pt_2().pb_1().text_xs().font_weight(FontWeight::SEMIBOLD).text_color(p.text2).child(crate::i18n::t("set.diagnostics")))
                    .child(row(
                        crate::i18n::t("set.clear_feed_cache"),
                        "Drops cached subscription feeds so the next refresh fetches cleanly",
                        pill("maint-feed", Some("trash-2"), "Clear", cx).on_click(|_, _, cx| {
                            let n = store::feed_cache_clear();
                            toast(cx, format!("Cleared {n} cached channel feeds"));
                            crate::ui::app::refresh_all_pages(cx);
                        }),
                        cx,
                    ))
                    .child(row(
                        crate::i18n::t("set.clear_stream_cache"),
                        "Forces fresh stream & caption resolution on next play",
                        pill("maint-stream", Some("refresh-cw"), "Clear", cx).on_click(|_, _, cx| {
                            crate::api::streams::clear_cache();
                            toast(cx, "Stream cache cleared");
                        }),
                        cx,
                    ))
                    .child(row(
                        crate::i18n::t("set.optimize_db"),
                        "Runs SQLite WAL checkpoint, VACUUM & integrity check",
                        pill("maint-opt", Some("database"), "Optimize", cx).on_click(|_, _, cx| {
                            cx.spawn(async move |cx| {
                                let res = blocking(store::optimize_db).await;
                                cx.update(|cx| match res {
                                    Ok(res) => {
                                        toast(cx, format!("Database optimized ({res})"));
                                        crate::ui::app::refresh_all_pages(cx);
                                    }
                                    Err(e) => toast(cx, format!("Optimize failed: {e}")),
                                });
                            })
                            .detach();
                        }),
                        cx,
                    ))
                    .child(toggle_row(
                        crate::i18n::t("set.obs_now_playing"),
                        "Writes now_playing.json to your data folder during playback",
                        "obs-np",
                        store::settings_snapshot().obs_now_playing,
                        |s, v| s.obs_now_playing = v,
                        cx,
                    ))
                    .child(row(
                        crate::i18n::t("set.auto_backup"),
                        "Keeps the last 5 scheduled snapshots in your data folder",
                        self.choice(
                            "autobk",
                            &[(0u32, "Off"), (1, "Daily"), (7, "Weekly")],
                            store::settings_snapshot().auto_backup_days,
                            |s, v| s.auto_backup_days = v,
                            cx,
                        ),
                        cx,
                    ))
                    .child(row(
                        crate::i18n::t("set.backup_now"),
                        "Saves an immediate snapshot under backups/",
                        pill("maint-bk", Some("download"), "Backup", cx).on_click(|_, _, cx| match store::run_backup_snapshot(5) {
                            Ok(path) => toast(cx, format!("Backup saved to {}", path.display())),
                            Err(e) => toast(cx, format!("Backup failed: {e}")),
                        }),
                        cx,
                    ))
                    .child(row(
                        crate::i18n::t("set.diag_report"),
                        "Writes redacted system status and recent crash.log (no tokens or proxy URLs)",
                        pill("maint-diag", Some("activity"), "Export", cx).on_click({
                            let ytdlp = self.ytdlp_version.clone();
                            let ffmpeg = self.ffmpeg_found == Some(true);
                            move |_, _, cx| match store::export_diagnostic_report(ytdlp.as_deref(), ffmpeg, crate::player::mpv::available()) {
                                Ok(path) => {
                                    toast(cx, format!("Diagnostic report saved to {}", path.display()));
                                    let _ = open::that(store::data_dir());
                                }
                                Err(e) => toast(cx, format!("Diagnostic export failed: {e}")),
                            }
                        }),
                        cx,
                    ))
                    .child(row(
                        crate::i18n::t("set.open_data_folder"),
                        &store::data_dir().display().to_string(),
                        pill("maint-dir", Some("folder-open"), "Open", cx).on_click(|_, _, _| {
                            let _ = open::that(store::data_dir());
                        }),
                        cx,
                    )),
            )
    }

    fn about(&self, cx: &mut Context<Self>) -> Div {
        let mpv = crate::player::mpv::available();
        let ff_status = match self.ffmpeg_found {
            Some(true) => "Installed",
            Some(false) => "Not installed",
            None => "Checking…",
        };
        let db_info = format!(
            "streamtube.db ({})",
            store::format_bytes(store::db_size_bytes())
        );
        let s = store::settings_snapshot();
        let upd_status = cx
            .default_global::<crate::updater::Updates>()
            .status
            .clone();
        let p = pal(cx);
        let (upd_summary, has_update, checking) = match &upd_status {
            crate::updater::Status::Idle => (
                format!(
                    "Current v{} — click Check to query GitHub Releases",
                    crate::updater::current_version()
                ),
                false,
                false,
            ),
            crate::updater::Status::Checking => (
                "Checking GitHub Releases for newer versions…".into(),
                false,
                true,
            ),
            crate::updater::Status::UpToDate(latest) => (
                match latest {
                    Some(t) => format!("Up to date — running latest release {t}"),
                    None => format!(
                        "Up to date — running v{}",
                        crate::updater::current_version()
                    ),
                },
                false,
                false,
            ),
            crate::updater::Status::Available(r) => (
                format!(
                    "Outdated — newer release {} is available (you have v{})",
                    r.tag,
                    crate::updater::current_version()
                ),
                true,
                false,
            ),
            crate::updater::Status::Downloading(r, pct) => (
                format!(
                    "Downloading {} ({:.0}%)",
                    r.tag,
                    (pct * 100.0).clamp(0.0, 100.0)
                ),
                true,
                true,
            ),
            crate::updater::Status::Error(err) => {
                (format!("Update check failed: {err}"), false, false)
            }
        };
        let pkg_mode = if cfg!(windows) {
            if crate::updater::is_windows_portable() {
                "Windows Portable"
            } else {
                "Windows Installer"
            }
        } else if cfg!(target_os = "macos") {
            "macOS"
        } else {
            "Linux"
        };
        card(cx)
            .child(row(
                "WeTube Stream",
                &format!("Version {} ({pkg_mode})", env!("CARGO_PKG_VERSION")),
                div(),
                cx,
            ))
            .child(row(
                "Credits",
                "by WFS Project",
                // the artwork is drawn for a white background, in both themes
                div()
                    .flex_none()
                    .p_1()
                    .rounded_lg()
                    .bg(white())
                    .child(img("brand/project-by-wfs.png").w(px(180.)).h(px(52.))),
                cx,
            ))
            .child(row(
                "Video engine",
                if mpv {
                    "libmpv"
                } else if cfg!(windows) {
                    "libmpv-2.dll not found"
                } else {
                    "libmpv not found (install the libmpv package)"
                },
                div(),
                cx,
            ))
            .child(row(
                "yt-dlp",
                self.ytdlp_version.as_deref().unwrap_or("not installed"),
                div(),
                cx,
            ))
            .child(row("FFmpeg", ff_status, div(), cx))
            .child(row("Database", &db_info, div(), cx))
            .child(row(
                "Updates",
                &upd_summary,
                div()
                    .flex()
                    .items_center()
                    .gap_2()
                    .when(has_update, |d| {
                        d.child(
                            div()
                                .id("upd-open-dlg")
                                .flex()
                                .items_center()
                                .gap_1p5()
                                .h(px(32.))
                                .px_3()
                                .rounded_full()
                                .bg(p.accent)
                                .text_color(p.on_accent)
                                .text_sm()
                                .font_weight(FontWeight::SEMIBOLD)
                                .cursor_pointer()
                                .child(icon("download").size_3p5().text_color(p.on_accent))
                                .child("Update now")
                                .on_click(|_, window, cx| {
                                    crate::ui::app::open_dialog(
                                        crate::ui::app::Dialog::Update,
                                        window,
                                        cx,
                                    );
                                }),
                        )
                    })
                    .child(
                        pill(
                            "upd-chk",
                            Some("refresh-cw"),
                            if checking {
                                "Checking…"
                            } else {
                                "Check for updates"
                            },
                            cx,
                        )
                        .on_click(|_, _, cx| {
                            crate::updater::check_now(true, cx);
                        }),
                    ),
                cx,
            ))
            .child(toggle_row(
                "Check for updates automatically",
                "Check GitHub Releases on startup and prompt when a newer version ships",
                "chk-upd",
                s.check_updates,
                |s, v| s.check_updates = v,
                cx,
            ))
            .child(row(
                "Repository & Releases",
                crate::updater::REPO_URL,
                pill("rel-open", Some("external-link"), "Releases", cx).on_click(|_, _, _| {
                    let _ = open::that(format!("{}/releases", crate::updater::REPO_URL));
                }),
                cx,
            ))
    }
}

#[derive(Clone, Copy)]
enum ExportKind {
    Backup,
    Subs,
}

fn export_button(
    id: &'static str,
    name: &'static str,
    kind: ExportKind,
    cx: &App,
) -> Stateful<Div> {
    pill(id, Some("download"), "Export…", cx).on_click(move |_, _, cx| {
        let dir = dirs::document_dir().unwrap_or_else(std::env::temp_dir);
        let rx = cx.prompt_for_new_path(&dir, Some(name));
        cx.spawn(async move |cx| {
            if let Ok(Ok(Some(path))) = rx.await {
                let p2 = path.clone();
                let res = blocking(move || match kind {
                    ExportKind::Backup => crate::import::export_backup(&p2),
                    ExportKind::Subs => crate::import::export_subscriptions(&p2),
                })
                .await;
                cx.update(|cx| match res {
                    Ok(_) => toast(cx, format!("Exported to {}", path.display())),
                    Err(e) => toast(cx, format!("Export failed: {e}")),
                });
            }
        })
        .detach();
    })
}

impl Render for SettingsPage {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let tools_gen = crate::downloads::tools_generation();
        if tools_gen != self.tools_gen {
            // a tool finished downloading: show it as installed without a reload
            self.tools_gen = tools_gen;
            self.check_tools(cx);
        }
        let st_lang = store::settings_snapshot().ui_language.clone();
        if st_lang != self.last_lang {
            self.last_lang = st_lang;
            if self.search.read(cx).value().is_empty()
                && !self.search.read(cx).focus_handle(cx).is_focused(window)
            {
                let ph = crate::i18n::t("set.search_placeholder");
                self.search = cx.new(|cx| InputState::new(window, cx).placeholder(ph));
                self.search_sub = Self::subscribe_settings_search(&self.search, window, cx);
            }
        }
        let p = pal(cx);
        let query = self.search.read(cx).value().trim().to_lowercase();
        QUERY.with(|q| *q.borrow_mut() = query.clone());
        let scale = store::settings_snapshot().ui_scale.clamp(0.75, 1.5);
        let wide = content_width(cx) >= px(960. * scale);
        let layout = div()
            .flex()
            .justify_center()
            .gap_8()
            .px_6()
            .pt_6()
            .pb_24()
            .when(!wide, |d| d.flex_col().gap_6());
        let mut nav = div()
            .flex()
            .gap_1()
            .flex_none()
            .when(wide, |d| d.flex_col().w(px(224. * scale)))
            .when(!wide, |d| d.flex_wrap().w_full())
            .child(
                div()
                    .flex()
                    .items_center()
                    .gap_2()
                    .mb_3()
                    .w_full()
                    .px_3()
                    .h_9()
                    .rounded_lg()
                    .border_1()
                    .border_color(p.border)
                    .bg(p.bg)
                    .child(icon("search").size_4().text_color(p.text2))
                    .child(
                        div()
                            .flex_1()
                            .child(Input::new(&self.search).appearance(false).cleanable(true)),
                    ),
            );
        for (sec, name, ic) in SECTIONS {
            let active = *sec == self.section;
            let sec = *sec;
            let label = crate::i18n::t(name);
            nav = nav.child(
                div()
                    .id(SharedString::from(format!("sec-{name}")))
                    .focusable()
                    .tab_index(0)
                    .role(Role::Button)
                    .aria_label(label)
                    .aria_selected(active)
                    .border_1()
                    .border_color(transparent_black())
                    .focus_visible(move |s| {
                        s.border_color(if active { p.chip_active_fg } else { p.text })
                    })
                    .flex()
                    .items_center()
                    .gap_3()
                    .px_3()
                    .h_10()
                    .rounded_lg()
                    .cursor_pointer()
                    .text_sm()
                    .text_color(p.text)
                    .when(active, |d| {
                        d.bg(p.chip_active_bg)
                            .text_color(p.chip_active_fg)
                            .font_weight(FontWeight::MEDIUM)
                    })
                    .when(!active, |d| d.hover(move |s| s.bg(p.hover)))
                    .child(icon(ic).size_4().text_color(if active {
                        p.chip_active_fg
                    } else {
                        p.text2
                    }))
                    .child(label.to_string())
                    .on_click(cx.listener(move |this, _, _, cx| {
                        this.section = sec;
                        cx.notify();
                    })),
            );
        }
        let render_section = |this: &Self, sec: Section, cx: &mut Context<Self>| match sec {
            Section::General => this.general(cx),
            Section::Player => this.player(cx),
            Section::Premium => this.premium(cx),
            Section::Tweaks => this.tweaks(cx),
            Section::SponsorBlock => this.sponsorblock(cx),
            Section::Content => this.content(cx),
            Section::Subscriptions => this.subscriptions(cx),
            Section::Privacy => this.privacy(cx),
            Section::Network => this.network(cx),
            Section::Downloads => this.downloads(cx),
            Section::Data => this.data(cx),
            Section::About => this.about(cx),
        };
        let scroller = if !query.is_empty() {
            // search: matching rows from every section (hide sections with 0 matches)
            let mut all = div().flex().flex_col().gap_4();
            let mut total_matches = 0usize;
            for (sec, name, _) in SECTIONS {
                QUERY_MATCHES.with(|c| c.set(0));
                let body = render_section(self, *sec, cx);
                let matched = QUERY_MATCHES.with(|c| c.get());
                if matched > 0 {
                    total_matches += matched;
                    all = all
                        .child(
                            div()
                                .text_sm()
                                .font_weight(FontWeight::MEDIUM)
                                .text_color(p.text2)
                                .child(crate::i18n::t(name).to_string()),
                        )
                        .child(body);
                }
            }
            if total_matches == 0 {
                all = all.child(empty_state("search-x", "No matching settings", "", cx));
            }
            QUERY.with(|q| q.borrow_mut().clear());
            page_scroll("settings-scroll", &self.scroll).child(
                layout.child(nav).child(
                    div()
                        .flex()
                        .flex_col()
                        .gap_4()
                        .flex_1()
                        .max_w(px(860.))
                        .min_w_0()
                        .when(!wide, |d| d.flex_none().w_full())
                        .child(section_title(format!("Results for “{query}”"), cx).text_2xl())
                        .child(all),
                ),
            )
        } else {
            let content = match self.section {
                Section::General => self.general(cx),
                Section::Player => self.player(cx),
                Section::Premium => self.premium(cx),
                Section::Tweaks => self.tweaks(cx),
                Section::SponsorBlock => self.sponsorblock(cx),
                Section::Content => self.content(cx),
                Section::Subscriptions => self.subscriptions(cx),
                Section::Privacy => self.privacy(cx),
                Section::Network => self.network(cx),
                Section::Downloads => self.downloads(cx),
                Section::Data => self.data(cx),
                Section::About => self.about(cx),
            };
            let title = SECTIONS
                .iter()
                .find(|s| s.0 == self.section)
                .map(|s| crate::i18n::t(s.1))
                .unwrap_or("");
            let can_reset = !matches!(self.section, Section::About | Section::Data);
            page_scroll("settings-scroll", &self.scroll).child(
                layout.child(nav).child(
                    div()
                        .flex()
                        .flex_col()
                        .gap_4()
                        .flex_1()
                        .max_w(px(860.))
                        .min_w_0()
                        .when(!wide, |d| d.flex_none().w_full())
                        .child(
                            div()
                                .flex()
                                .items_center()
                                .justify_between()
                                .gap_3()
                                .child(section_title(title, cx).text_2xl())
                                .when(can_reset, |d| {
                                    let sec = self.section;
                                    let weak = cx.entity().downgrade();
                                    d.child(pill("sec-reset", Some("rotate-ccw"), "Reset section", cx).on_click(cx.listener(move |this, _, window, cx| {
                                        if sec == Section::Content {
                                            let weak = weak.clone();
                                            crate::ui::app::confirm(
                                                "Reset Content & Blocklists?",
                                                "This clears blocked keywords, blocked channels, and feed filters.",
                                                "Reset",
                                                window,
                                                cx,
                                                move |window, cx| {
                                                    let _ = weak.update(cx, |this, cx| this.reset_section(Section::Content, window, cx));
                                                },
                                            );
                                        } else {
                                            this.reset_section(sec, window, cx);
                                        }
                                    })))
                                }),
                        )
                        .child(content),
                ),
            )
        };
        div()
            .size_full()
            .on_mouse_move(cx.listener(|this, ev: &MouseMoveEvent, window, cx| {
                let Some(idx) = this.drag_eq_band else {
                    return;
                };
                if ev.pressed_button != Some(MouseButton::Left) {
                    this.finish_eq_drag(window, cx);
                    return;
                }
                let db = Self::eq_db_in(this.eq_band_bounds[idx].get(), ev.position.y);
                let mut bands = this.drag_eq_bands.take().unwrap_or_else(|| {
                    let mut b = store::settings_snapshot().eq_custom_bands.clone();
                    b.resize(wetube_core::store::EQ_BAND_COUNT, 0.0);
                    b
                });
                if bands.len() < wetube_core::store::EQ_BAND_COUNT {
                    bands.resize(wetube_core::store::EQ_BAND_COUNT, 0.0);
                }
                let changed = (bands[idx] - db).abs() >= 0.05;
                bands[idx] = db;
                this.drag_eq_bands = Some(bands.clone());
                if changed {
                    let mut tmp = (*store::settings_snapshot()).clone();
                    tmp.audio_preset = "custom".into();
                    tmp.eq_custom_bands = bands;
                    crate::player::controller::player(cx).update(cx, |p, _| {
                        p.apply_audio_filters_with(&tmp);
                    });
                    cx.notify();
                }
            }))
            .on_mouse_up(
                MouseButton::Left,
                cx.listener(|this, _, window, cx| this.finish_eq_drag(window, cx)),
            )
            .on_mouse_up_out(
                MouseButton::Left,
                cx.listener(|this, _, window, cx| this.finish_eq_drag(window, cx)),
            )
            .child(scroller)
    }
}

impl SettingsPage {
    fn eq_db_in(b: Bounds<Pixels>, y: Pixels) -> f32 {
        let h: f32 = b.size.height.into();
        let thumb_r = 6.0_f32;
        let usable = h - thumb_r * 2.0;
        if usable <= 1.0 {
            return 0.0;
        }
        let dy: f32 = (y - b.origin.y).into();
        let frac = ((dy - thumb_r) / usable).clamp(0.0, 1.0);
        let raw = 12.0 - frac * 24.0;
        ((raw * 2.0).round() / 2.0).clamp(-12.0, 12.0)
    }

    fn finish_eq_drag(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        self.drag_eq_band = None;
        if let Some(bands) = self.drag_eq_bands.take() {
            store::update_settings(|st| {
                st.audio_preset = "custom".into();
                st.eq_custom_bands = bands;
            });
            after_change("eq", window, cx);
        }
    }

    fn eq_mixer_card(&self, s: &Settings, cx: &mut Context<Self>) -> AnyElement {
        let hidden = QUERY.with(|q| {
            let q = q.borrow();
            if q.is_empty() {
                return false;
            }
            let haystack = format!(
                "equalizer eq custom mixer band curve gain preamp bass treble pitch semitone surround 3d reverb studio room hall stadium {} {} {} {} {} {} {} {}",
                crate::i18n::t("mobile.eq_mixer_title"),
                crate::i18n::t("mobile.eq_curves"),
                crate::i18n::t("mobile.eq_preamp"),
                crate::i18n::t("mobile.eq_bass_knob"),
                crate::i18n::t("mobile.eq_treble_knob"),
                crate::i18n::t("mobile.eq_pitch"),
                crate::i18n::t("mobile.eq_surround"),
                crate::i18n::t("mobile.eq_reverb"),
            )
            .to_lowercase();
            !q.split_whitespace().all(|tok| haystack.contains(tok))
        });
        if hidden {
            return div().into_any_element();
        }
        QUERY_MATCHES.with(|c| c.set(c.get() + 1));
        let p = pal(cx);
        let bands = self.drag_eq_bands.as_ref().cloned().unwrap_or_else(|| {
            if s.eq_custom_bands.len() == wetube_core::store::EQ_BAND_COUNT {
                s.eq_custom_bands.clone()
            } else {
                vec![0.0; wetube_core::store::EQ_BAND_COUNT]
            }
        });
        let fmt_signed = |val: f32, suffix: &str| -> String {
            if val.abs() < 0.05 {
                format!("0{suffix}")
            } else if (val - val.round()).abs() < 0.05 {
                format!("{:+.0}{suffix}", val)
            } else {
                format!("{:+.1}{suffix}", val)
            }
        };
        let active_val_color = if p.dark { p.accent } else { p.text };
        let pill_chip = |id: SharedString, label: String, active: bool| {
            div()
                .id(id)
                .focusable()
                .tab_index(0)
                .role(Role::Button)
                .aria_label(label.clone())
                .px_2p5()
                .py_1()
                .rounded_md()
                .border_1()
                .border_color(if active { p.accent } else { p.border })
                .focus_visible(move |st| st.border_color(p.text))
                .bg(if active { p.accent } else { p.surface })
                .hover(move |st| {
                    if active {
                        st.opacity(0.9)
                    } else {
                        st.bg(p.hover)
                    }
                })
                .cursor_pointer()
                .text_xs()
                .font_weight(if active {
                    FontWeight::SEMIBOLD
                } else {
                    FontWeight::NORMAL
                })
                .text_color(if active { p.on_accent } else { p.text })
                .child(label)
        };
        let knob_row = |id: &'static str,
                        label: &'static str,
                        val: f32,
                        min_v: f32,
                        max_v: f32,
                        step: f32,
                        suffix: &'static str,
                        on_set: fn(&mut Settings, f32)| {
            let is_bipolar = min_v < 0.0 && max_v > 0.0;
            let (fill_left, fill_w) = if is_bipolar {
                if val >= 0.05 {
                    let mag = (val / max_v).clamp(0.0, 1.0) * 0.5;
                    (0.5, mag)
                } else if val <= -0.05 {
                    let mag = (val / min_v).clamp(0.0, 1.0) * 0.5;
                    (0.5 - mag, mag)
                } else {
                    (0.5, 0.0)
                }
            } else {
                let w = ((val - min_v) / (max_v - min_v)).clamp(0.0, 1.0);
                (0.0, w)
            };
            div()
                .flex()
                .items_center()
                .gap_3()
                .py_1()
                .child(
                    div()
                        .w(px(145.))
                        .text_xs()
                        .text_color(p.text2)
                        .child(crate::i18n::t(label)),
                )
                .child(
                    div()
                        .id(SharedString::from(format!("{id}-dec")))
                        .focusable()
                        .tab_index(0)
                        .role(Role::Button)
                        .px_2()
                        .py_0p5()
                        .rounded_md()
                        .border_1()
                        .border_color(p.border)
                        .focus_visible(move |st| st.border_color(p.text))
                        .bg(p.surface)
                        .hover(|st| st.bg(p.hover))
                        .cursor_pointer()
                        .text_xs()
                        .text_color(p.text)
                        .child("−")
                        .on_click(cx.listener(move |_, _, window, cx| {
                            let next = (val - step).clamp(min_v, max_v);
                            store::update_settings(|st| {
                                st.audio_preset = "custom".into();
                                on_set(st, next);
                            });
                            after_change("eq", window, cx);
                        })),
                )
                .child(
                    div()
                        .relative()
                        .flex_1()
                        .h(px(6.))
                        .rounded_full()
                        .bg(p.hover)
                        .overflow_hidden()
                        .when(is_bipolar, |d| {
                            d.child(
                                div()
                                    .absolute()
                                    .left(relative(0.5))
                                    .top_0()
                                    .bottom_0()
                                    .w(px(1.))
                                    .bg(p.border),
                            )
                        })
                        .when(fill_w > 0.001, |d| {
                            d.child(
                                div()
                                    .absolute()
                                    .top_0()
                                    .bottom_0()
                                    .left(relative(fill_left))
                                    .w(relative(fill_w))
                                    .rounded_full()
                                    .bg(p.accent),
                            )
                        }),
                )
                .child(
                    div()
                        .id(SharedString::from(format!("{id}-rst")))
                        .focusable()
                        .tab_index(0)
                        .role(Role::Button)
                        .w(px(62.))
                        .text_center()
                        .py_0p5()
                        .rounded_md()
                        .border_1()
                        .border_color(transparent_black())
                        .focus_visible(move |st| st.border_color(p.text))
                        .cursor_pointer()
                        .hover(|st| st.bg(p.hover))
                        .text_xs()
                        .font_weight(FontWeight::SEMIBOLD)
                        .text_color(if val.abs() >= 0.05 {
                            active_val_color
                        } else {
                            p.text
                        })
                        .child(fmt_signed(val, suffix))
                        .on_click(cx.listener(move |_, _, window, cx| {
                            store::update_settings(|st| {
                                st.audio_preset = "custom".into();
                                on_set(st, 0.0);
                            });
                            after_change("eq", window, cx);
                        })),
                )
                .child(
                    div()
                        .id(SharedString::from(format!("{id}-inc")))
                        .focusable()
                        .tab_index(0)
                        .role(Role::Button)
                        .px_2()
                        .py_0p5()
                        .rounded_md()
                        .border_1()
                        .border_color(p.border)
                        .focus_visible(move |st| st.border_color(p.text))
                        .bg(p.surface)
                        .hover(|st| st.bg(p.hover))
                        .cursor_pointer()
                        .text_xs()
                        .text_color(p.text)
                        .child("+")
                        .on_click(cx.listener(move |_, _, window, cx| {
                            let next = (val + step).clamp(min_v, max_v);
                            store::update_settings(|st| {
                                st.audio_preset = "custom".into();
                                on_set(st, next);
                            });
                            after_change("eq", window, cx);
                        })),
                )
        };

        div()
            .flex()
            .flex_col()
            .gap_3()
            .my_2()
            .p_4()
            .rounded_xl()
            .border_1()
            .border_color(p.border)
            .bg(p.bg)
            .child(
                div()
                    .flex()
                    .items_center()
                    .justify_between()
                    .child(
                        div()
                            .flex()
                            .flex_col()
                            .gap_0p5()
                            .child(
                                div()
                                    .text_sm()
                                    .font_weight(FontWeight::SEMIBOLD)
                                    .text_color(p.text)
                                    .child(crate::i18n::t("mobile.eq_mixer_title")),
                            )
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(p.text3)
                                    .child(crate::i18n::t("mobile.eq_bands_hint")),
                            ),
                    )
                    .child(
                        div()
                            .id("set-eq-reset")
                            .focusable()
                            .tab_index(0)
                            .role(Role::Button)
                            .px_3()
                            .py_1()
                            .rounded_lg()
                            .border_1()
                            .border_color(p.border)
                            .focus_visible(move |st| st.border_color(p.text))
                            .bg(p.surface)
                            .hover(|st| st.bg(p.hover))
                            .cursor_pointer()
                            .text_xs()
                            .font_weight(FontWeight::MEDIUM)
                            .text_color(p.text)
                            .child(crate::i18n::t("mobile.eq_reset"))
                            .on_click(cx.listener(|this, _, window, cx| {
                                this.drag_eq_bands = None;
                                store::update_settings(|st| {
                                    st.audio_preset = "custom".into();
                                    st.eq_custom_bands =
                                        vec![0.0; wetube_core::store::EQ_BAND_COUNT];
                                    st.eq_preamp_db = 0.0;
                                    st.eq_bass_db = 0.0;
                                    st.eq_treble_db = 0.0;
                                    st.eq_pitch_semitones = 0.0;
                                    st.eq_surround = 0;
                                    st.eq_reverb = "none".into();
                                });
                                after_change("eq", window, cx);
                            })),
                    ),
            )
            .child(
                div().flex().flex_wrap().gap_1p5().children(
                    wetube_core::store::EQ_CURVE_PRESETS
                        .iter()
                        .map(|(curve_id, curve_vals)| {
                            let key = match *curve_id {
                                "flat" => "mobile.eq_flat",
                                "pop" => "mobile.eq_curve_pop",
                                "rock" => "mobile.eq_curve_rock",
                                "jazz" => "mobile.eq_curve_jazz",
                                "edm" => "mobile.eq_curve_edm",
                                "acoustic" => "mobile.eq_curve_acoustic",
                                "vocal" => "mobile.eq_curve_vocal",
                                "deep_bass" => "mobile.eq_curve_deep_bass",
                                "bright" => "mobile.eq_curve_bright",
                                _ => "mobile.eq_flat",
                            };
                            let active = bands
                                .iter()
                                .zip(curve_vals.iter())
                                .all(|(a, b)| (a - b).abs() < 0.15);
                            let vals = *curve_vals;
                            pill_chip(
                                SharedString::from(format!("set-eq-curve-{curve_id}")),
                                crate::i18n::t(key).into(),
                                active,
                            )
                            .on_click(cx.listener(
                                move |this, _, window, cx| {
                                    this.drag_eq_bands = None;
                                    store::update_settings(|st| {
                                        st.audio_preset = "custom".into();
                                        st.eq_custom_bands = vals.to_vec();
                                    });
                                    after_change("eq", window, cx);
                                },
                            ))
                        }),
                ),
            )
            .child(
                div()
                    .flex()
                    .items_end()
                    .justify_between()
                    .gap_2()
                    .p_3()
                    .rounded_lg()
                    .bg(p.surface)
                    .border_1()
                    .border_color(p.border)
                    .children((0..wetube_core::store::EQ_BAND_COUNT).map(|idx| {
                        let db = bands[idx].clamp(-12.0, 12.0);
                        let rail_h = 96.0_f32;
                        let thumb_r = 6.0_f32;
                        let usable = rail_h - thumb_r * 2.0;
                        let norm_y = ((12.0 - db) / 24.0).clamp(0.0, 1.0);
                        let thumb_top = (norm_y * usable).clamp(0.0, usable);
                        let thumb_center = thumb_top + thumb_r;
                        let center_y = rail_h * 0.5;
                        let (bar_top, bar_h) = if db >= 0.05 {
                            (thumb_center, (center_y - thumb_center).max(1.0))
                        } else if db <= -0.05 {
                            (center_y, (thumb_center - center_y).max(1.0))
                        } else {
                            (center_y, 0.0)
                        };
                        let bcell = self.eq_band_bounds[idx].clone();
                        div()
                            .flex_1()
                            .min_w_0()
                            .flex()
                            .flex_col()
                            .items_center()
                            .gap_1()
                            .child(
                                div()
                                    .id(SharedString::from(format!("set-eq-val-{idx}")))
                                    .focusable()
                                    .tab_index(0)
                                    .role(Role::Button)
                                    .px_1()
                                    .rounded_sm()
                                    .border_1()
                                    .border_color(transparent_black())
                                    .focus_visible(move |st| st.border_color(p.text))
                                    .hover(|st| st.bg(p.hover))
                                    .text_xs()
                                    .font_weight(FontWeight::SEMIBOLD)
                                    .text_color(if db.abs() >= 0.05 {
                                        active_val_color
                                    } else {
                                        p.text2
                                    })
                                    .cursor_pointer()
                                    .child(fmt_signed(db, ""))
                                    .on_click(cx.listener(move |this, _, window, cx| {
                                        this.drag_eq_bands = None;
                                        store::update_settings(|st| {
                                            st.audio_preset = "custom".into();
                                            if st.eq_custom_bands.len()
                                                < wetube_core::store::EQ_BAND_COUNT
                                            {
                                                st.eq_custom_bands
                                                    .resize(wetube_core::store::EQ_BAND_COUNT, 0.0);
                                            }
                                            st.eq_custom_bands[idx] = 0.0;
                                        });
                                        after_change("eq", window, cx);
                                    })),
                            )
                            .child(
                                div()
                                    .id(SharedString::from(format!("set-eq-inc-{idx}")))
                                    .focusable()
                                    .tab_index(0)
                                    .role(Role::Button)
                                    .px_1p5()
                                    .rounded_sm()
                                    .border_1()
                                    .border_color(p.border)
                                    .focus_visible(move |st| st.border_color(p.text))
                                    .bg(p.surface)
                                    .hover(|st| st.bg(p.hover))
                                    .cursor_pointer()
                                    .text_xs()
                                    .text_color(p.text)
                                    .child("+")
                                    .on_click(cx.listener(move |this, _, window, cx| {
                                        this.drag_eq_bands = None;
                                        let next = (db + 0.5).clamp(-12.0, 12.0);
                                        store::update_settings(|st| {
                                            st.audio_preset = "custom".into();
                                            if st.eq_custom_bands.len()
                                                < wetube_core::store::EQ_BAND_COUNT
                                            {
                                                st.eq_custom_bands
                                                    .resize(wetube_core::store::EQ_BAND_COUNT, 0.0);
                                            }
                                            st.eq_custom_bands[idx] = next;
                                        });
                                        after_change("eq", window, cx);
                                    })),
                            )
                            .child(
                                div()
                                    .id(SharedString::from(format!("set-eq-fader-{idx}")))
                                    .relative()
                                    .w_full()
                                    .max_w(px(28.))
                                    .h(px(rail_h))
                                    .cursor_pointer()
                                    .flex()
                                    .justify_center()
                                    .child(
                                        canvas(move |b, _, _| bcell.set(b), |_, _, _, _| {})
                                            .absolute()
                                            .size_full(),
                                    )
                                    .child(div().w(px(5.)).h_full().rounded_full().bg(p.hover))
                                    .child(
                                        div()
                                            .absolute()
                                            .top(px(center_y))
                                            .w(px(14.))
                                            .h(px(1.))
                                            .bg(p.border),
                                    )
                                    .when(bar_h > 0.5, |d| {
                                        d.child(
                                            div()
                                                .absolute()
                                                .top(px(bar_top))
                                                .w(px(5.))
                                                .h(px(bar_h))
                                                .rounded_full()
                                                .bg(p.accent),
                                        )
                                    })
                                    .child(
                                        div()
                                            .absolute()
                                            .top(px(thumb_top))
                                            .size(px(12.))
                                            .rounded_full()
                                            .bg(p.surface)
                                            .border_2()
                                            .border_color(p.accent),
                                    )
                                    .on_mouse_down(
                                        MouseButton::Left,
                                        cx.listener(move |this, ev: &MouseDownEvent, _, cx| {
                                            cx.stop_propagation();
                                            this.drag_eq_band = Some(idx);
                                            let next_db = Self::eq_db_in(
                                                this.eq_band_bounds[idx].get(),
                                                ev.position.y,
                                            );
                                            let mut next_bands =
                                                this.drag_eq_bands.take().unwrap_or_else(|| {
                                                    let mut b = store::settings_snapshot()
                                                        .eq_custom_bands
                                                        .clone();
                                                    b.resize(
                                                        wetube_core::store::EQ_BAND_COUNT,
                                                        0.0,
                                                    );
                                                    b
                                                });
                                            next_bands[idx] = next_db;
                                            this.drag_eq_bands = Some(next_bands.clone());
                                            let mut tmp = (*store::settings_snapshot()).clone();
                                            tmp.audio_preset = "custom".into();
                                            tmp.eq_custom_bands = next_bands;
                                            crate::player::controller::player(cx)
                                                .update(cx, |pl, _| {
                                                    pl.apply_audio_filters_with(&tmp)
                                                });
                                            cx.notify();
                                        }),
                                    ),
                            )
                            .child(
                                div()
                                    .id(SharedString::from(format!("set-eq-dec-{idx}")))
                                    .focusable()
                                    .tab_index(0)
                                    .role(Role::Button)
                                    .px_1p5()
                                    .rounded_sm()
                                    .border_1()
                                    .border_color(p.border)
                                    .focus_visible(move |st| st.border_color(p.text))
                                    .bg(p.surface)
                                    .hover(|st| st.bg(p.hover))
                                    .cursor_pointer()
                                    .text_xs()
                                    .text_color(p.text)
                                    .child("−")
                                    .on_click(cx.listener(move |this, _, window, cx| {
                                        this.drag_eq_bands = None;
                                        let next = (db - 0.5).clamp(-12.0, 12.0);
                                        store::update_settings(|st| {
                                            st.audio_preset = "custom".into();
                                            if st.eq_custom_bands.len()
                                                < wetube_core::store::EQ_BAND_COUNT
                                            {
                                                st.eq_custom_bands
                                                    .resize(wetube_core::store::EQ_BAND_COUNT, 0.0);
                                            }
                                            st.eq_custom_bands[idx] = next;
                                        });
                                        after_change("eq", window, cx);
                                    })),
                            )
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(p.text3)
                                    .child(wetube_core::store::EQ_BAND_LABELS[idx]),
                            )
                    })),
            )
            .child(knob_row(
                "set-eq-pre",
                "mobile.eq_preamp",
                s.eq_preamp_db,
                -12.0,
                12.0,
                1.0,
                " dB",
                |st, v| st.eq_preamp_db = v,
            ))
            .child(knob_row(
                "set-eq-bass",
                "mobile.eq_bass_knob",
                s.eq_bass_db,
                -12.0,
                12.0,
                1.0,
                " dB",
                |st, v| st.eq_bass_db = v,
            ))
            .child(knob_row(
                "set-eq-treb",
                "mobile.eq_treble_knob",
                s.eq_treble_db,
                -12.0,
                12.0,
                1.0,
                " dB",
                |st, v| st.eq_treble_db = v,
            ))
            .child(knob_row(
                "set-eq-pitch",
                "mobile.eq_pitch",
                s.eq_pitch_semitones,
                -12.0,
                12.0,
                0.5,
                " st",
                |st, v| st.eq_pitch_semitones = v,
            ))
            .child({
                let val = s.eq_surround.clamp(0, 100);
                let frac = val as f32 / 100.0;
                div()
                    .flex()
                    .items_center()
                    .gap_3()
                    .py_1()
                    .child(
                        div()
                            .w(px(145.))
                            .text_xs()
                            .text_color(p.text2)
                            .child(crate::i18n::t("mobile.eq_surround")),
                    )
                    .child(
                        div()
                            .id("set-eq-surr-dec")
                            .px_2()
                            .py_0p5()
                            .rounded_md()
                            .border_1()
                            .border_color(p.border)
                            .bg(p.surface)
                            .hover(|st| st.bg(p.hover))
                            .cursor_pointer()
                            .text_xs()
                            .text_color(p.text)
                            .child("−")
                            .on_click(cx.listener(move |_, _, window, cx| {
                                let next = (val - 10).clamp(0, 100);
                                store::update_settings(|st| {
                                    st.audio_preset = "custom".into();
                                    st.eq_surround = next;
                                });
                                after_change("eq", window, cx);
                            })),
                    )
                    .child(
                        div()
                            .flex_1()
                            .h(px(6.))
                            .rounded_full()
                            .bg(p.hover)
                            .overflow_hidden()
                            .child(div().h_full().w(relative(frac)).rounded_full().bg(p.accent)),
                    )
                    .child(
                        div()
                            .id("set-eq-surr-rst")
                            .w(px(62.))
                            .text_center()
                            .py_0p5()
                            .rounded_md()
                            .cursor_pointer()
                            .hover(|st| st.bg(p.hover))
                            .text_xs()
                            .font_weight(FontWeight::SEMIBOLD)
                            .text_color(if val > 0 { active_val_color } else { p.text })
                            .child(format!("{val}%"))
                            .on_click(cx.listener(|_, _, window, cx| {
                                store::update_settings(|st| {
                                    st.audio_preset = "custom".into();
                                    st.eq_surround = 0;
                                });
                                after_change("eq", window, cx);
                            })),
                    )
                    .child(
                        div()
                            .id("set-eq-surr-inc")
                            .px_2()
                            .py_0p5()
                            .rounded_md()
                            .border_1()
                            .border_color(p.border)
                            .bg(p.surface)
                            .hover(|st| st.bg(p.hover))
                            .cursor_pointer()
                            .text_xs()
                            .text_color(p.text)
                            .child("+")
                            .on_click(cx.listener(move |_, _, window, cx| {
                                let next = (val + 10).clamp(0, 100);
                                store::update_settings(|st| {
                                    st.audio_preset = "custom".into();
                                    st.eq_surround = next;
                                });
                                after_change("eq", window, cx);
                            })),
                    )
            })
            .child(
                div()
                    .flex()
                    .items_center()
                    .justify_between()
                    .gap_2()
                    .pt_1()
                    .child(
                        div()
                            .text_xs()
                            .text_color(p.text2)
                            .child(crate::i18n::t("mobile.eq_reverb")),
                    )
                    .child(div().flex().flex_wrap().gap_1().children(
                        wetube_core::store::EQ_REVERB_MODES.iter().map(|mode| {
                            let active = s.eq_reverb == *mode;
                            let key = match *mode {
                                "studio" => "mobile.eq_reverb_studio",
                                "room" => "mobile.eq_reverb_room",
                                "hall" => "mobile.eq_reverb_hall",
                                "stadium" => "mobile.eq_reverb_stadium",
                                _ => "mobile.eq_reverb_none",
                            };
                            let mode_s = (*mode).to_string();
                            pill_chip(
                                SharedString::from(format!("set-eq-rev-{mode}")),
                                crate::i18n::t(key).into(),
                                active,
                            )
                            .on_click(cx.listener(
                                move |_, _, window, cx| {
                                    let m = mode_s.clone();
                                    store::update_settings(|st| {
                                        st.audio_preset = "custom".into();
                                        st.eq_reverb = m;
                                    });
                                    after_change("eq", window, cx);
                                },
                            ))
                        }),
                    )),
            )
            .child(
                div()
                    .flex()
                    .items_center()
                    .justify_between()
                    .gap_2()
                    .pt_2()
                    .border_t_1()
                    .border_color(p.border)
                    .child(
                        div()
                            .flex()
                            .flex_col()
                            .child(
                                div()
                                    .text_xs()
                                    .font_weight(FontWeight::MEDIUM)
                                    .text_color(p.text)
                                    .child(crate::i18n::t("mobile.karaoke_mode")),
                            )
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(p.text3)
                                    .child(crate::i18n::t("mobile.karaoke_desc")),
                            ),
                    )
                    .child(div().flex().flex_wrap().gap_1().children(
                        wetube_core::store::KARAOKE_MODES.iter().map(|km| {
                            let active = s.karaoke_mode == *km;
                            let km_s = (*km).to_string();
                            let km_lbl = crate::player::controller::karaoke_mode_label(km);
                            pill_chip(
                                SharedString::from(format!("set-kar-{km}")),
                                km_lbl.to_string(),
                                active,
                            )
                            .on_click(cx.listener(
                                move |_, _, window, cx| {
                                    let m = km_s.clone();
                                    store::update_settings(|st| st.karaoke_mode = m);
                                    after_change("eq", window, cx);
                                },
                            ))
                        }),
                    )),
            )
            .into_any_element()
    }

    fn reset_section(&mut self, sec: Section, window: &mut Window, cx: &mut Context<Self>) {
        let def = Settings::default();
        store::update_settings(|s| match sec {
            Section::General => {
                s.theme = def.theme;
                s.accent = def.accent;
                s.ui_language = def.ui_language;
                s.start_page = def.start_page;
                s.grid_columns = def.grid_columns;
                s.region = def.region;
                s.language = def.language;
                s.ui_scale = def.ui_scale;
                s.density = def.density;
                s.thumb_radius = def.thumb_radius;
                s.oled_black = def.oled_black;
                s.high_contrast = def.high_contrast;
                s.reduced_motion = def.reduced_motion;
                s.minimize_to_tray = def.minimize_to_tray;
                s.global_media_keys = def.global_media_keys;
                s.always_scrollbars = def.always_scrollbars;
                s.show_continue_watching = def.show_continue_watching;
                s.restore_tabs = def.restore_tabs;
                s.break_reminder_mins = def.break_reminder_mins;
                s.hover_preview = def.hover_preview;
            }
            Section::Player => {
                s.default_quality = def.default_quality;
                s.codec_pref = def.codec_pref;
                s.default_speed = def.default_speed;
                s.remember_speed_per_channel = def.remember_speed_per_channel;
                s.autoplay_next = def.autoplay_next;
                s.resume_playback = def.resume_playback;
                s.volume = def.volume;
                s.hwdec = def.hwdec;
                s.audio_only = def.audio_only;
                s.external_player = def.external_player;
                s.captions_enabled = def.captions_enabled;
                s.captions_lang = def.captions_lang;
                s.loop_video = def.loop_video;
                s.seek_step = def.seek_step;
                s.caption_size = def.caption_size;
                s.caption_background = def.caption_background;
                s.caption_font = def.caption_font;
                s.caption_color = def.caption_color;
                s.caption_opacity = def.caption_opacity;
                s.caption_bg_color = def.caption_bg_color;
                s.caption_bg_opacity = def.caption_bg_opacity;
                s.caption_edge = def.caption_edge;
                s.controls_hide_ms = def.controls_hide_ms;
                s.show_storyboard = def.show_storyboard;
            }
            Section::Premium => {
                s.background_play = def.background_play;
                s.show_heatmap = def.show_heatmap;
                s.jump_ahead = def.jump_ahead;
                s.enhanced_bitrate = def.enhanced_bitrate;
                s.ambient_mode = def.ambient_mode;
                s.annotations = def.annotations;
                s.original_audio = def.original_audio;
                s.stable_volume = def.stable_volume;
                s.audio_preset = def.audio_preset;
                s.audio_boost_mb = def.audio_boost_mb;
                s.eq_custom_bands = def.eq_custom_bands;
                s.eq_preamp_db = def.eq_preamp_db;
                s.eq_bass_db = def.eq_bass_db;
                s.eq_treble_db = def.eq_treble_db;
                s.eq_pitch_semitones = def.eq_pitch_semitones;
                s.eq_surround = def.eq_surround;
                s.eq_reverb = def.eq_reverb;
                s.karaoke_mode = def.karaoke_mode;
                s.pitch_correction = def.pitch_correction;
                s.audio_mono = def.audio_mono;
                s.audio_balance = def.audio_balance;
                s.audio_compressor = def.audio_compressor;
                s.audio_silence_skip = def.audio_silence_skip;
                s.video_aspect = def.video_aspect;
                s.video_deband = def.video_deband;
                s.video_sharpen = def.video_sharpen;
                s.hdr_tone_mapping = def.hdr_tone_mapping;
            }
            Section::Tweaks => {
                s.shorts_in_player = def.shorts_in_player;
                s.shorts_autoadvance = def.shorts_autoadvance;
                s.remember_quality = def.remember_quality;
                s.exit_fullscreen_at_end = def.exit_fullscreen_at_end;
                s.controls_shade = def.controls_shade;
                s.double_click_fullscreen = def.double_click_fullscreen;
            }
            Section::SponsorBlock => {
                s.sponsorblock = def.sponsorblock;
                s.sponsorblock_server = def.sponsorblock_server;
                s.sb_actions = def.sb_actions;
                s.sb_min_duration = def.sb_min_duration;
                s.sb_notify = def.sb_notify;
                s.dearrow_titles = def.dearrow_titles;
                s.dearrow_thumbnails = def.dearrow_thumbnails;
                s.ryd = def.ryd;
            }
            Section::Content => {
                s.hide_shorts = def.hide_shorts;
                s.hide_live = def.hide_live;
                s.hide_upcoming = def.hide_upcoming;
                s.hide_comments = def.hide_comments;
                s.hide_related = def.hide_related;
                s.hide_watched_in_feed = def.hide_watched_in_feed;
                s.hide_view_counts = def.hide_view_counts;
                s.hide_description = def.hide_description;
                s.hide_channel_avatars = def.hide_channel_avatars;
                s.hide_chapters = def.hide_chapters;
                s.hide_explore = def.hide_explore;
                s.blocked_keywords = def.blocked_keywords;
                s.blocked_channels = def.blocked_channels;
            }
            Section::Subscriptions => {
                s.feed_source = def.feed_source;
                s.feed_include_shorts = def.feed_include_shorts;
                s.feed_include_live = def.feed_include_live;
            }
            Section::Privacy => {
                s.history_enabled = def.history_enabled;
                s.search_history_enabled = def.search_history_enabled;
            }
            Section::Network => {
                s.stream_backend = def.stream_backend;
                s.display_server = def.display_server;
                s.ytdlp_path = def.ytdlp_path;
                s.proxy = def.proxy;
                s.ipv4_only = def.ipv4_only;
                s.remote_enabled = def.remote_enabled;
                s.remote_port = def.remote_port;
                s.remote_require_pin = def.remote_require_pin;
                s.remote_device_name = def.remote_device_name;
            }
            Section::Downloads => {
                s.download_dir = def.download_dir;
                s.download_dir_chosen = def.download_dir_chosen;
                s.download_format = def.download_format;
                s.download_embed_meta = def.download_embed_meta;
                s.download_sb_remove = def.download_sb_remove;
                s.download_rate_limit = def.download_rate_limit;
            }
            Section::Data | Section::About => {}
        });
        let snap = store::settings_snapshot();
        for (k, st) in &self.inputs {
            let val = current_input_value_for(k, &snap);
            st.update(cx, |i, cx| i.set_value(val, window, cx));
        }
        if sec == Section::General {
            crate::ui::app_icon::apply(cx);
        } else if sec == Section::Network {
            crate::api::streams::reset_ytdlp_cache();
            crate::api::streams::clear_cache();
            self.check_tools(cx);
        }
        after_change(
            if sec == Section::Network {
                "remote-enabled"
            } else {
                "reset"
            },
            window,
            cx,
        );
        toast(cx, "Section reset to defaults");
        cx.notify();
    }
}

/// "Downloading… 42%" with a bar, shown in place of a tool's Get button.
fn fetch_progress(id: &'static str, f: crate::downloads::ToolFetch, cx: &App) -> AnyElement {
    let p = pal(cx);
    let (label, frac) = match f {
        crate::downloads::ToolFetch::Downloading(n) => {
            (format!("Downloading… {n}%"), n as f32 / 100.0)
        }
        crate::downloads::ToolFetch::Unpacking => ("Unpacking…".to_string(), 1.0),
    };
    div()
        .id(id)
        .flex()
        .flex_col()
        .gap_1()
        .w(px(180.))
        .child(div().text_sm().text_color(p.text2).child(label))
        .child(
            div()
                .h(px(4.))
                .w_full()
                .rounded_full()
                .bg(p.hover)
                .child(div().h_full().w(relative(frac)).rounded_full().bg(p.accent)),
        )
        .into_any_element()
}

#[cfg(test)]
mod tests {
    use super::SECTIONS;

    #[test]
    fn settings_sections_resolve_clean_localized_titles() {
        for (code, _) in crate::i18n::UI_LANGUAGES {
            for (_, key, _) in SECTIONS {
                let label = crate::i18n::t_for(code, key);
                assert!(!label.is_empty(), "{code} empty for {key}");
                assert!(!label.starts_with("sec."), "{code} leaked raw key {label}");
                assert_ne!(label, *key, "{code} returned raw key for {key}");
            }
        }
    }
}
