//! Video surface + YouTube-style controls.
use super::controller::Player;
use crate::api::json::format_duration;
use crate::api::services;
use crate::store;
use crate::ui::app::{Route, UiState, navigate};
use crate::ui::{icon, pal};
use gpui_kit::prelude::*;
use gpui_kit::*;
use std::cell::Cell;
use std::rc::Rc;
use std::time::{Duration, Instant};

fn is_audio_only_file(path: &str) -> bool {
    let lower = path.to_ascii_lowercase();
    [".mp3", ".m4a", ".ogg", ".opus", ".flac", ".wav", ".aac"]
        .iter()
        .any(|ext| lower.ends_with(ext))
}

#[derive(Clone, Copy, PartialEq)]
enum Menu {
    Main,
    Quality,
    Speed,
    Captions,
    Audio,
    Sound,
    EqMixer,
    Picture,
    Sleep,
}

pub struct PlayerView {
    player: Entity<Player>,
    /// Repaints "Stats for nerds" every second while it's open (one task, not one per frame)
    stats_tick: Option<Task<()>>,
    /// Single pending controls-hide timer, replacing previous on activity.
    hide_task: Option<Task<()>>,
    pub mini: bool,
    /// shown in the picture-in-picture window
    pub pip: bool,
    show_remaining: bool,
    show_until: Instant,
    hovering: bool,
    menu: Option<Menu>,
    menu_closed_at: std::time::Instant,
    seek_bounds: Rc<Cell<Bounds<Pixels>>>,
    vol_bounds: Rc<Cell<Bounds<Pixels>>>,
    eq_band_bounds: [Rc<Cell<Bounds<Pixels>>>; 10],
    hover_frac: Option<f32>,
    drag_seek: Option<f32>,
    /// A press near the seek bar started a seek; the click layer ignores it.
    zone_seek: Option<Instant>,
    drag_vol: bool,
    drag_eq_band: Option<usize>,
    drag_eq_bands: Option<Vec<f32>>,
    last_click: Option<Instant>,
    /// left button held on the video; after a moment it plays at 2x
    press: Option<Instant>,
    press_boosted: bool,
    /// the player's area, for placing annotations over the picture
    area: Rc<Cell<Bounds<Pixels>>>,
    /// controls hidden behind tap-to-unlock overlay (e.g. touch/fullscreen lock)
    pub locked: bool,
    /// the annotation under the pointer (shows a highlight's rollover text)
    hover_annotation: Option<String>,
    _sub: Subscription,
}

impl PlayerView {
    pub fn is_locked(&self) -> bool {
        self.locked
    }

    pub fn new(player: Entity<Player>, mini: bool, cx: &mut Context<Self>) -> Self {
        let sub = cx.observe(&player, |_, _, cx| cx.notify());
        Self {
            stats_tick: None,
            hide_task: None,
            player,
            mini,
            pip: false,
            show_remaining: false,
            show_until: Instant::now() + Duration::from_secs(3),
            hovering: false,
            menu: None,
            menu_closed_at: std::time::Instant::now()
                .checked_sub(std::time::Duration::from_secs(5))
                .unwrap_or_else(std::time::Instant::now),
            seek_bounds: Rc::new(Cell::new(Bounds::default())),
            vol_bounds: Rc::new(Cell::new(Bounds::default())),
            eq_band_bounds: std::array::from_fn(|_| Rc::new(Cell::new(Bounds::default()))),
            hover_frac: None,
            drag_seek: None,
            zone_seek: None,
            drag_vol: false,
            drag_eq_band: None,
            drag_eq_bands: None,
            last_click: None,
            press: None,
            press_boosted: false,
            area: Rc::new(Cell::new(Bounds::default())),
            locked: false,
            hover_annotation: None,
            _sub: sub,
        }
    }

    fn poke(&mut self, cx: &mut Context<Self>) {
        let hide = Duration::from_millis(store::settings_snapshot().controls_hide_ms.max(800));
        self.show_until = Instant::now() + hide;
        cx.notify();
        let until = self.show_until;
        self.hide_task = Some(cx.spawn(async move |this, cx| {
            cx.background_executor()
                .timer(hide + Duration::from_millis(100))
                .await;
            let _ = this.update(cx, |v, cx| {
                if v.show_until == until {
                    v.hide_task = None;
                    cx.notify();
                }
            });
        }));
    }

    fn frac_in(b: Bounds<Pixels>, x: Pixels) -> f32 {
        let w: f32 = b.size.width.into();
        if w <= 0.0 {
            return 0.0;
        }
        let dx: f32 = (x - b.origin.x).into();
        (dx / w).clamp(0.0, 1.0)
    }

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

    fn controls_visible(&self, paused: bool) -> bool {
        paused
            || self.menu.is_some()
            || self.drag_seek.is_some()
            || self.drag_eq_band.is_some()
            || Instant::now() < self.show_until
    }

    pub fn close_menu(&mut self, cx: &mut Context<Self>) -> bool {
        if self.menu.take().is_some() {
            self.menu_closed_at = Instant::now();
            cx.notify();
            true
        } else {
            false
        }
    }
}

fn speed_label(s: f64) -> String {
    if (s - 1.0).abs() < 0.001 {
        "Normal".into()
    } else {
        format!("{s}")
    }
}

fn render_audio_spectrum(
    phase: f64,
    playing: bool,
    reduced_motion: bool,
    accent: Hsla,
    bar_count: usize,
    max_h: f32,
) -> Div {
    let min_h = (max_h * 0.16).max(4.0);
    div()
        .flex()
        .items_end()
        .justify_center()
        .gap(px(if bar_count > 16 { 4. } else { 3. }))
        .h(px(max_h))
        .children((0..bar_count).map(|i| {
            let norm = if !playing || reduced_motion {
                let s = ((i as f64 * 0.65).sin().abs() * 0.45 + 0.18).min(0.65);
                s as f32
            } else {
                let f1 = (phase * 6.2 + i as f64 * 0.58).sin();
                let f2 = (phase * 9.8 - i as f64 * 0.87).cos();
                let f3 = (phase * 14.1 + i as f64 * 1.23).sin();
                let amp = (0.5 + 0.25 * f1 + 0.15 * f2 + 0.10 * f3).clamp(0.08, 1.0);
                // Taper slightly toward the outer edges for a balanced studio equalizer silhouette
                let center = (bar_count as f64 - 1.0) * 0.5;
                let dist = ((i as f64 - center) / center.max(1.0)).abs();
                let env = 1.0 - 0.38 * dist * dist;
                (amp * env).clamp(0.10, 1.0) as f32
            };
            let h = min_h + (max_h - min_h) * norm;
            let bar_color = if i % 2 == 0 {
                accent
            } else {
                accent.opacity(0.75)
            };
            div()
                .w(px(if bar_count > 16 { 4. } else { 3. }))
                .h(px(h))
                .rounded_full()
                .bg(bar_color)
        }))
}

impl Render for PlayerView {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        crate::perf::add(&crate::perf::VIEW_RENDERS, 1);
        let p = pal(cx);
        let pl = self.player.read(cx);
        let mini = self.mini;
        let paused = pl.paused;
        let time = self
            .drag_seek
            .map(|f| f as f64 * pl.duration)
            .unwrap_or(pl.time);
        let duration = pl.duration;
        let frame = pl.frame.clone();
        let loading = pl.loading || pl.buffering || (pl.seeking && !pl.paused && frame.is_none());
        let error = pl.error.clone().or(pl.init_error.clone());
        let audio_only = pl.audio_only
            || (frame.is_none()
                && pl.local_file.as_deref().is_some_and(|p| {
                    crate::ui::pages::downloads::is_audio_ext(std::path::Path::new(p))
                }));
        let video = pl.video.clone();
        let mpv = pl.mpv();
        let vsize = pl.video_size;
        let area = self.area.clone();
        let can_show_video = !pl.local_file.as_deref().is_some_and(is_audio_only_file);
        let show = self.controls_visible(paused) || mini && self.hovering;
        let ui = *cx.global::<UiState>();
        let scale = window.scale_factor();

        // ── video surface ──
        let surface = div()
            .absolute()
            .inset_0()
            .bg(black())
            .child(
                canvas(
                    move |bounds, _, _| {
                        area.set(bounds);
                        if let Some(m) = &mpv {
                            // Render at the video's own resolution (capped at 1080p): mpv then
                            // only converts colors, and the GPU scales the image for display.
                            let (vw, vh) = (vsize.0 as f32, vsize.1 as f32);
                            if vw > 0.0 && vh > 0.0 {
                                let k = (1920.0 / vw).min(1080.0 / vh).min(1.0);
                                m.set_render_size((vw * k) as u32, (vh * k) as u32);
                            } else {
                                let aw = f32::from(bounds.size.width) * scale;
                                let ah = f32::from(bounds.size.height) * scale;
                                m.set_render_size((aw as u32).min(1280), (ah as u32).min(720));
                            }
                        }
                    },
                    |_, _, _, _| {},
                )
                .absolute()
                .size_full(),
            )
            .when_some(frame.filter(|_| !audio_only), |d, f| {
                d.child(
                    img(ImageSource::Render(f))
                        .absolute()
                        .size_full()
                        .object_fit(ObjectFit::Contain),
                )
            })
            .when(audio_only, |d| {
                let st = store::settings_snapshot();
                let preset_label = super::controller::audio_preset_label(&st.audio_preset);
                let eq_active = st.audio_preset != "flat"
                    && (st.audio_preset != "custom"
                        || super::controller::custom_eq_has_effect(&st));
                let sleep_label = pl.sleep_remaining_label();
                let title = video.as_ref().map(|v| v.title.clone()).unwrap_or_default();
                let channel = video
                    .as_ref()
                    .map(|v| v.channel_name.clone())
                    .unwrap_or_default();
                let thumb = video
                    .as_ref()
                    .map(|v| v.thumbnail.clone())
                    .unwrap_or_default();
                let pp_ao = self.player.clone();
                let pip = self.pip;
                let pip_w: f32 = window.viewport_size().width.into();
                let playing_audio = !paused && !loading && error.is_none();
                if playing_audio && !st.reduced_motion {
                    window.request_animation_frame();
                }
                let anim_phase = std::time::SystemTime::now()
                    .duration_since(std::time::UNIX_EPOCH)
                    .map(|d| d.as_secs_f64())
                    .unwrap_or(time);
                let karaoke_active = st.karaoke_mode != "off";
                let karaoke_lbl = super::controller::karaoke_mode_label(&st.karaoke_mode);
                if mini {
                    // Mini-player already renders title & channel in #mini-info below this 16:9 box.
                    d.child(
                        div()
                            .absolute()
                            .inset_0()
                            .bg(linear_gradient(
                                180.,
                                linear_color_stop(rgb(0x18181b), 0.),
                                linear_color_stop(rgb(0x0d0d0f), 1.),
                            ))
                            .when(!thumb.is_empty(), |d| {
                                d.child(
                                    img(SharedString::from(thumb))
                                        .absolute()
                                        .inset_0()
                                        .size_full()
                                        .object_fit(ObjectFit::Cover),
                                )
                                .child(div().absolute().inset_0().bg(hsla(0., 0., 0., 0.52)))
                            })
                            .child(
                                div()
                                    .absolute()
                                    .inset_0()
                                    .flex()
                                    .flex_col()
                                    .items_center()
                                    .justify_center()
                                    .gap_2()
                                    .child(
                                        div()
                                            .size(px(44.))
                                            .rounded_full()
                                            .bg(p.accent.opacity(0.24))
                                            .border_1()
                                            .border_color(p.accent.opacity(0.6))
                                            .flex()
                                            .items_center()
                                            .justify_center()
                                            .child(icon("headphones").size_5().text_color(white())),
                                    )
                                    .child(render_audio_spectrum(
                                        anim_phase,
                                        playing_audio,
                                        st.reduced_motion,
                                        p.accent,
                                        14,
                                        24.0,
                                    )),
                            )
                            .child(
                                div()
                                    .absolute()
                                    .bottom_2()
                                    .left_2()
                                    .flex()
                                    .items_center()
                                    .gap_1()
                                    .px_2()
                                    .py_0p5()
                                    .rounded_full()
                                    .bg(hsla(0., 0., 0., 0.68))
                                    .border_1()
                                    .border_color(hsla(0., 0., 1., 0.14))
                                    .text_xs()
                                    .text_color(white())
                                    .child(icon("headphones").size_3().text_color(white()))
                                    .child("Audio only"),
                            ),
                    )
                } else if pip {
                    // Compact PiP Studio Audio band: leaves 32px top drag strip and bottom controls clear.
                    d.child(
                        div()
                            .absolute()
                            .inset_0()
                            .bg(linear_gradient(
                                180.,
                                linear_color_stop(rgb(0x18181b), 0.),
                                linear_color_stop(rgb(0x0d0d0f), 1.),
                            ))
                            .pt(px(30.))
                            .pb(px(58.))
                            .px_3()
                            .flex()
                            .items_center()
                            .justify_center()
                            .child(
                                div()
                                    .w_full()
                                    .max_w_full()
                                    .flex()
                                    .items_center()
                                    .gap_3()
                                    .when(!thumb.is_empty() && pip_w >= 340.0, |d| {
                                        d.child(
                                            div()
                                                .relative()
                                                .w(px(108.))
                                                .aspect_ratio(16.0 / 9.0)
                                                .flex_none()
                                                .rounded_lg()
                                                .overflow_hidden()
                                                .border_1()
                                                .border_color(hsla(0., 0., 1., 0.14))
                                                .child(
                                                    img(SharedString::from(thumb.clone()))
                                                        .size_full()
                                                        .object_fit(ObjectFit::Cover),
                                                )
                                                .child(
                                                    div()
                                                        .absolute()
                                                        .inset_0()
                                                        .bg(hsla(0., 0., 0., 0.42))
                                                        .flex()
                                                        .items_center()
                                                        .justify_center()
                                                        .child(
                                                            icon("headphones")
                                                                .size_6()
                                                                .text_color(white()),
                                                        ),
                                                ),
                                        )
                                    })
                                    .when(thumb.is_empty() && pip_w >= 340.0, |d| {
                                        d.child(
                                            div()
                                                .size(px(64.))
                                                .flex_none()
                                                .rounded_full()
                                                .bg(p.accent.opacity(0.22))
                                                .border_1()
                                                .border_color(p.accent.opacity(0.55))
                                                .flex()
                                                .items_center()
                                                .justify_center()
                                                .child(
                                                    icon("headphones")
                                                        .size_7()
                                                        .text_color(white()),
                                                ),
                                        )
                                    })
                                    .child(
                                        div()
                                            .flex_1()
                                            .min_w_0()
                                            .flex()
                                            .flex_col()
                                            .gap_1()
                                            .when(!title.is_empty(), |d| {
                                                d.child(
                                                    div()
                                                        .text_sm()
                                                        .font_weight(FontWeight::SEMIBOLD)
                                                        .text_color(white())
                                                        .truncate()
                                                        .child(title),
                                                )
                                            })
                                            .when(!channel.is_empty(), |d| {
                                                d.child(
                                                    div()
                                                        .text_xs()
                                                        .text_color(hsla(0., 0., 1., 0.7))
                                                        .truncate()
                                                        .child(channel),
                                                )
                                            })
                                            .child(render_audio_spectrum(
                                                anim_phase,
                                                playing_audio,
                                                st.reduced_motion,
                                                p.accent,
                                                14,
                                                20.0,
                                            ))
                                            .child(
                                                div()
                                                    .flex()
                                                    .flex_wrap()
                                                    .items_center()
                                                    .gap_1p5()
                                                    .pt_0p5()
                                                    .child(
                                                        div()
                                                            .flex()
                                                            .items_center()
                                                            .gap_1()
                                                            .px_2()
                                                            .py_0p5()
                                                            .rounded_full()
                                                            .bg(hsla(0., 0., 1., 0.12))
                                                            .text_xs()
                                                            .text_color(white())
                                                            .child(
                                                                icon("headphones")
                                                                    .size_3()
                                                                    .text_color(white()),
                                                            )
                                                            .child("Audio"),
                                                    )
                                                    .when(can_show_video, |d| {
                                                        d.child(
                                                            div()
                                                                .id("ao-show-video")
                                                                .focusable()
                                                                .tab_index(0)
                                                                .role(Role::Button)
                                                                .px_2()
                                                                .py_0p5()
                                                                .rounded_full()
                                                                .bg(hsla(0., 0., 1., 0.18))
                                                                .hover(|s| {
                                                                    s.bg(hsla(0., 0., 1., 0.28))
                                                                })
                                                                .cursor_pointer()
                                                                .text_xs()
                                                                .font_weight(FontWeight::MEDIUM)
                                                                .text_color(white())
                                                                .child("Show video")
                                                                .on_mouse_down(
                                                                    MouseButton::Left,
                                                                    |_, _, cx| {
                                                                        cx.stop_propagation()
                                                                    },
                                                                )
                                                                .on_click(move |_, _, cx| {
                                                                    cx.stop_propagation();
                                                                    pp_ao.update(cx, |p, cx| {
                                                                        p.set_audio_only(false, cx)
                                                                    });
                                                                }),
                                                        )
                                                    }),
                                            ),
                                    ),
                            ),
                    )
                } else {
                    d.child(
                        div()
                            .absolute()
                            .inset_0()
                            .bg(linear_gradient(
                                180.,
                                linear_color_stop(rgb(0x18181b), 0.),
                                linear_color_stop(rgb(0x09090c), 1.),
                            ))
                            .when(!thumb.is_empty(), |d| {
                                d.child(
                                    img(SharedString::from(thumb.clone()))
                                        .absolute()
                                        .inset_0()
                                        .size_full()
                                        .object_fit(ObjectFit::Cover)
                                        .opacity(0.18),
                                )
                                .child(div().absolute().inset_0().bg(hsla(0., 0., 0., 0.55)))
                            })
                            .flex()
                            .flex_col()
                            .items_center()
                            .justify_center()
                            .gap_3()
                            .pt_8()
                            .pb(px(68.))
                            .px_6()
                            .child(
                                div()
                                    .flex()
                                    .items_center()
                                    .gap_4()
                                    .when(!thumb.is_empty(), |d| {
                                        d.child(
                                            div()
                                                .relative()
                                                .w(px(210.))
                                                .max_w(relative(0.5))
                                                .aspect_ratio(16.0 / 9.0)
                                                .rounded_xl()
                                                .overflow_hidden()
                                                .border_1()
                                                .border_color(hsla(0., 0., 1., 0.16))
                                                .shadow_2xl()
                                                .child(
                                                    img(SharedString::from(thumb.clone()))
                                                        .size_full()
                                                        .object_fit(ObjectFit::Cover),
                                                )
                                                .child(
                                                    div()
                                                        .absolute()
                                                        .inset_0()
                                                        .bg(hsla(0., 0., 0., 0.32))
                                                        .flex()
                                                        .items_center()
                                                        .justify_center()
                                                        .child(
                                                            div()
                                                                .size(px(48.))
                                                                .rounded_full()
                                                                .bg(p.accent.opacity(0.28))
                                                                .border_1()
                                                                .border_color(
                                                                    p.accent.opacity(0.65),
                                                                )
                                                                .flex()
                                                                .items_center()
                                                                .justify_center()
                                                                .child(
                                                                    icon("headphones")
                                                                        .size_6()
                                                                        .text_color(white()),
                                                                ),
                                                        ),
                                                ),
                                        )
                                    })
                                    .when(thumb.is_empty(), |d| {
                                        d.child(
                                            div()
                                                .size(px(88.))
                                                .rounded_full()
                                                .bg(p.accent.opacity(0.22))
                                                .border_2()
                                                .border_color(p.accent.opacity(0.65))
                                                .shadow_2xl()
                                                .flex()
                                                .items_center()
                                                .justify_center()
                                                .child(
                                                    icon("headphones")
                                                        .size_10()
                                                        .text_color(white()),
                                                ),
                                        )
                                    }),
                            )
                            .child(render_audio_spectrum(
                                anim_phase,
                                playing_audio,
                                st.reduced_motion,
                                p.accent,
                                24,
                                38.0,
                            ))
                            .when(!title.is_empty(), |d| {
                                d.child(
                                    div()
                                        .flex()
                                        .flex_col()
                                        .items_center()
                                        .gap_1()
                                        .max_w(px(520.))
                                        .child(
                                            div()
                                                .text_base()
                                                .font_weight(FontWeight::SEMIBOLD)
                                                .text_color(white())
                                                .text_center()
                                                .line_clamp(2)
                                                .child(title),
                                        )
                                        .when(!channel.is_empty(), |d| {
                                            d.child(
                                                div()
                                                    .text_xs()
                                                    .text_color(hsla(0., 0., 1., 0.7))
                                                    .child(channel),
                                            )
                                        }),
                                )
                            })
                            .when_some(
                                super::controller::active_lrc_index(&pl.local_lyrics, time).map(
                                    |idx| {
                                        (
                                            pl.local_lyrics[idx].1.clone(),
                                            pl.local_lyrics.get(idx + 1).map(|(_, l)| l.clone()),
                                        )
                                    },
                                ),
                                |d, (cur_line, next_line)| {
                                    d.child(
                                        div()
                                            .flex()
                                            .flex_col()
                                            .items_center()
                                            .gap_1()
                                            .max_w(px(560.))
                                            .px_4()
                                            .py_2()
                                            .rounded_lg()
                                            .bg(hsla(0., 0., 1., 0.06))
                                            .child(
                                                div()
                                                    .text_sm()
                                                    .font_weight(FontWeight::SEMIBOLD)
                                                    .text_color(white())
                                                    .text_center()
                                                    .line_clamp(2)
                                                    .child(cur_line),
                                            )
                                            .when_some(next_line, |d, nxt| {
                                                d.child(
                                                    div()
                                                        .text_xs()
                                                        .text_color(hsla(0., 0., 1., 0.58))
                                                        .text_center()
                                                        .truncate()
                                                        .child(nxt),
                                                )
                                            }),
                                    )
                                },
                            )
                            .child(
                                div()
                                    .flex()
                                    .flex_wrap()
                                    .items_center()
                                    .justify_center()
                                    .gap_2()
                                    .child(
                                        div()
                                            .flex()
                                            .items_center()
                                            .gap_1p5()
                                            .px_2p5()
                                            .py_1()
                                            .rounded_full()
                                            .bg(hsla(0., 0., 1., 0.1))
                                            .text_xs()
                                            .text_color(white())
                                            .child(
                                                icon("headphones").size_3p5().text_color(white()),
                                            )
                                            .child("Audio only"),
                                    )
                                    .when(karaoke_active, |d| {
                                        d.child(
                                            div()
                                                .flex()
                                                .items_center()
                                                .gap_1()
                                                .px_2p5()
                                                .py_1()
                                                .rounded_full()
                                                .bg(p.accent.opacity(0.28))
                                                .border_1()
                                                .border_color(p.accent.opacity(0.6))
                                                .text_xs()
                                                .text_color(white())
                                                .child(
                                                    icon("mic").size_3().text_color(white()),
                                                )
                                                .child(karaoke_lbl),
                                        )
                                    })
                                    .when(eq_active, |d| {
                                        d.child(
                                            div()
                                                .px_2p5()
                                                .py_1()
                                                .rounded_full()
                                                .bg(hsla(0., 0., 1., 0.1))
                                                .text_xs()
                                                .text_color(white())
                                                .child(format!("EQ: {preset_label}")),
                                        )
                                    })
                                    .when(st.audio_boost_mb > 0, |d| {
                                        d.child(
                                            div()
                                                .px_2p5()
                                                .py_1()
                                                .rounded_full()
                                                .bg(hsla(0., 0., 1., 0.1))
                                                .text_xs()
                                                .text_color(white())
                                                .child(format!(
                                                    "Boost: +{} dB",
                                                    st.audio_boost_mb / 100
                                                )),
                                        )
                                    })
                                    .when(st.stable_volume, |d| {
                                        d.child(
                                            div()
                                                .px_2p5()
                                                .py_1()
                                                .rounded_full()
                                                .bg(hsla(0., 0., 1., 0.1))
                                                .text_xs()
                                                .text_color(white())
                                                .child("Stable volume"),
                                        )
                                    })
                                    .when_some(sleep_label, |d, rem| {
                                        d.child(
                                            div()
                                                .flex()
                                                .items_center()
                                                .gap_1()
                                                .px_2p5()
                                                .py_1()
                                                .rounded_full()
                                                .bg(hsla(0., 0., 1., 0.1))
                                                .text_xs()
                                                .text_color(white())
                                                .child(icon("timer").size_3p5().text_color(white()))
                                                .child(rem),
                                        )
                                    })
                                    .when(can_show_video, |d| {
                                        d.child(
                                            div()
                                                .id("ao-show-video")
                                                .focusable()
                                                .tab_index(0)
                                                .role(Role::Button)
                                                .px_3()
                                                .py_1()
                                                .rounded_full()
                                                .bg(hsla(0., 0., 1., 0.18))
                                                .hover(|s| s.bg(hsla(0., 0., 1., 0.28)))
                                                .cursor_pointer()
                                                .text_xs()
                                                .font_weight(FontWeight::MEDIUM)
                                                .text_color(white())
                                                .child("Show video (A)")
                                                .on_mouse_down(MouseButton::Left, |_, _, cx| {
                                                    cx.stop_propagation()
                                                })
                                                .on_click(move |_, _, cx| {
                                                    cx.stop_propagation();
                                                    pp_ao.update(cx, |p, cx| {
                                                        p.set_audio_only(false, cx)
                                                    });
                                                }),
                                        )
                                    }),
                            ),
                    )
                }
            });

        let mut root = div()
            .id(if mini { "player-mini" } else { "player-main" })
            .relative()
            .size_full()
            .overflow_hidden()
            .bg(black())
            .on_hover(cx.listener(|this, h: &bool, _, cx| {
                this.hovering = *h;
                if !*h {
                    this.hover_frac = None;
                    this.press = None;
                    if std::mem::take(&mut this.press_boosted) {
                        this.player.update(cx, |p, _| p.end_boost());
                    }
                }
                cx.notify();
            }))
            .on_mouse_move(cx.listener(|this, ev: &MouseMoveEvent, _, cx| {
                // the pointer hold button was let go somewhere we didn't see (only cancel pointer boost, not keyboard Spacebar boost)
                if this.press_boosted && ev.pressed_button != Some(MouseButton::Left) {
                    this.press_boosted = false;
                    this.press = None;
                    this.player.update(cx, |p, _| p.end_boost());
                }
                // a seek, volume, or EQ fader drag whose release we missed ends here
                if (this.drag_seek.is_some() || this.drag_vol || this.drag_eq_band.is_some())
                    && ev.pressed_button != Some(MouseButton::Left)
                {
                    this.finish_drag(cx);
                }
                if this.drag_seek.is_some() {
                    let f = Self::frac_in(this.seek_bounds.get(), ev.position.x);
                    this.drag_seek = Some(f);
                    this.hover_frac = Some(f);
                } else if this.drag_vol {
                    let f = Self::frac_in(this.vol_bounds.get(), ev.position.x);
                    let v = (f as f64 * 150.0).round().clamp(0.0, 150.0);
                    this.player.update(cx, |p, cx| {
                        p.set_volume(v);
                        let ic = if v <= 0.0 {
                            "volume-x"
                        } else if v < 50.0 {
                            "volume-1"
                        } else {
                            "volume-2"
                        };
                        p.show_osd(ic, format!("Volume {v:.0}%"), cx);
                    });
                } else if let Some(band_idx) = this.drag_eq_band {
                    let db = Self::eq_db_in(this.eq_band_bounds[band_idx].get(), ev.position.y);
                    let mut bands = this.drag_eq_bands.take().unwrap_or_else(|| {
                        let mut b = store::settings_snapshot().eq_custom_bands.clone();
                        b.resize(wetube_core::store::EQ_BAND_COUNT, 0.0);
                        b
                    });
                    if bands.len() < wetube_core::store::EQ_BAND_COUNT {
                        bands.resize(wetube_core::store::EQ_BAND_COUNT, 0.0);
                    }
                    let changed = (bands[band_idx] - db).abs() >= 0.05;
                    bands[band_idx] = db;
                    this.drag_eq_bands = Some(bands.clone());
                    if changed {
                        let mut tmp = (*store::settings_snapshot()).clone();
                        tmp.audio_preset = "custom".into();
                        tmp.eq_custom_bands = bands;
                        this.player
                            .update(cx, |p, _| p.apply_audio_filters_with(&tmp));
                        cx.notify();
                    }
                } else {
                    let sb = this.seek_bounds.get();
                    let near = ev.position.y >= sb.origin.y - px(12.)
                        && ev.position.y <= sb.origin.y + sb.size.height + px(8.);
                    this.hover_frac = if near
                        && ev.position.x >= sb.origin.x
                        && ev.position.x <= sb.origin.x + sb.size.width
                    {
                        Some(Self::frac_in(sb, ev.position.x))
                    } else {
                        None
                    };
                }
                this.poke(cx);
            }))
            // a press anywhere the seek preview shows (just above/below the
            // thin bar) seeks there, the same as pressing the bar itself
            .on_mouse_down(
                MouseButton::Left,
                cx.listener(|this, ev: &MouseDownEvent, _, cx| {
                    if this.mini
                        || this.locked
                        || this.drag_seek.is_some()
                        || this.hover_frac.is_none()
                    {
                        return;
                    }
                    let f = Self::frac_in(this.seek_bounds.get(), ev.position.x);
                    this.drag_seek = Some(f);
                    this.hover_frac = Some(f);
                    this.zone_seek = Some(Instant::now());
                    cx.notify();
                }),
            )
            .on_mouse_up(
                MouseButton::Left,
                cx.listener(|this, _: &MouseUpEvent, _, cx| this.finish_drag(cx)),
            )
            .on_mouse_up_out(
                MouseButton::Left,
                cx.listener(|this, _: &MouseUpEvent, _, cx| this.finish_drag(cx)),
            )
            .when(!mini, |d| {
                d.on_scroll(cx.listener(|this, ev: &ScrollEvent, window, cx| {
                    if this.locked || this.menu.is_some() {
                        return;
                    }
                    let fs = cx.global::<UiState>().fullscreen;
                    if !fs && !ev.modifiers.shift {
                        return;
                    }
                    let dy: f32 = ev.delta.pixel_delta(window.line_height()).y.into();
                    if dy.abs() < 0.01 {
                        return;
                    }
                    cx.stop_propagation();
                    let delta = if dy > 0.0 { 5.0 } else { -5.0 };
                    this.player.update(cx, |p, cx| {
                        let v = (p.volume + delta).round().clamp(0.0, 150.0);
                        p.set_volume(v);
                        let ic = if v <= 0.0 {
                            "volume-x"
                        } else if v < 50.0 {
                            "volume-1"
                        } else {
                            "volume-2"
                        };
                        p.show_osd(ic, format!("Volume {v:.0}%"), cx);
                    });
                }))
            })
            .child(surface);

        // click layer: pause / double-click fullscreen
        root = root.child(
            div()
                .id("click-layer")
                .absolute()
                .inset_0()
                .on_mouse_down(
                    MouseButton::Left,
                    cx.listener(|this, _: &MouseDownEvent, _, cx| {
                        if this.mini || this.pip || this.locked {
                            if this.locked {
                                this.poke(cx);
                            }
                            return;
                        }
                        let at = Instant::now();
                        this.press = Some(at);
                        this.press_boosted = false;
                        cx.spawn(async move |this, cx| {
                            cx.background_executor()
                                .timer(Duration::from_millis(450))
                                .await;
                            let _ = this.update(cx, |this, cx| {
                                if this.press == Some(at) && this.drag_seek.is_none() {
                                    this.press_boosted = true;
                                    this.player.update(cx, |p, _| p.start_boost());
                                    cx.notify();
                                }
                            });
                        })
                        .detach();
                    }),
                )
                .on_mouse_up(
                    MouseButton::Left,
                    cx.listener(|this, _: &MouseUpEvent, _, cx| {
                        this.press = None;
                        if this.press_boosted {
                            this.player.update(cx, |p, _| p.end_boost());
                            cx.notify();
                        }
                    }),
                )
                .on_mouse_up_out(
                    MouseButton::Left,
                    cx.listener(|this, _: &MouseUpEvent, _, cx| {
                        this.press = None;
                        if std::mem::take(&mut this.press_boosted) {
                            this.player.update(cx, |p, _| p.end_boost());
                            cx.notify();
                        }
                    }),
                )
                .on_mouse_down(
                    MouseButton::Right,
                    cx.listener(|this, ev: &MouseDownEvent, window, cx| {
                        if this.mini || this.pip || this.locked {
                            return;
                        }
                        cx.stop_propagation();
                        this.menu = None;
                        let items = context_items(&this.player, cx);
                        crate::ui::app::open_menu(ev.position, items, window, cx);
                    }),
                )
                .on_click(cx.listener(|this, _: &ClickEvent, window, cx| {
                    if this.locked {
                        this.poke(cx);
                        return;
                    }
                    // the release that ends a press-and-hold isn't a click
                    if std::mem::take(&mut this.press_boosted) {
                        return;
                    }
                    if this
                        .zone_seek
                        .take()
                        .map(|t| t.elapsed() < Duration::from_millis(800))
                        .unwrap_or(false)
                    {
                        return;
                    }
                    if this.menu.is_some()
                        || this.menu_closed_at.elapsed() < std::time::Duration::from_millis(400)
                    {
                        this.menu = None;
                        cx.notify();
                        return;
                    }
                    if this.mini {
                        navigate_to_current(this, window, cx);
                        return;
                    }
                    let now = Instant::now();
                    let dbl = this
                        .last_click
                        .map(|t| now.duration_since(t) < Duration::from_millis(300))
                        .unwrap_or(false);
                    this.last_click = Some(now);
                    if dbl && this.pip {
                        this.player.update(cx, |p, _| p.toggle_pause());
                        crate::ui::pip::return_to_watch(window, cx);
                        return;
                    } else if dbl && store::settings_snapshot().double_click_fullscreen {
                        crate::ui::app::toggle_fullscreen(window, cx);
                        // undo the pause toggle from the first click
                        this.player.update(cx, |p, _| p.toggle_pause());
                    } else {
                        this.player.update(cx, |p, _| p.toggle_pause());
                    }
                    this.poke(cx);
                })),
        );

        if !mini
            && !audio_only
            && let Some(layer) = self.render_annotations(time, vsize, cx)
        {
            root = root.child(layer);
        }

        if !mini && self.player.read(cx).boost.is_some() {
            let pip = self.pip;
            root = root.child(
                div()
                    .absolute()
                    .when(pip, |d| d.top_8())
                    .when(!pip, |d| d.top_4())
                    .left_0()
                    .right_0()
                    .flex()
                    .justify_center()
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .gap_1()
                            .when(pip, |d| d.px_2p5().py_0p5().text_xs())
                            .when(!pip, |d| d.px_3().py_1().text_sm())
                            .rounded_full()
                            .bg(hsla(0., 0., 0., 0.6))
                            .text_color(white())
                            .font_weight(FontWeight::SEMIBOLD)
                            .child("2x")
                            .child(crate::ui::icon("fast-forward").size_4().text_color(white())),
                    ),
            );
        } else if !mini
            && let Some(osd) = self
                .player
                .read(cx)
                .osd
                .clone()
                .filter(|o| Instant::now() < o.until)
        {
            let pip = self.pip;
            root = root.child(
                div()
                    .absolute()
                    .when(pip, |d| d.top_8())
                    .when(!pip, |d| d.top_4())
                    .left_0()
                    .right_0()
                    .flex()
                    .justify_center()
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .gap_2()
                            .px_3()
                            .py_1p5()
                            .rounded_full()
                            .bg(hsla(0., 0., 0., 0.75))
                            .border_1()
                            .border_color(hsla(0., 0., 1., 0.16))
                            .text_color(white())
                            .text_sm()
                            .font_weight(FontWeight::MEDIUM)
                            .child(icon(osd.icon).size_4().text_color(white()))
                            .child(osd.text),
                    ),
            );
        }

        if !mini
            && !loading
            && error.is_none()
            && let Some(rem) = self.player.read(cx).sleep_remaining_label()
        {
            let pip = self.pip;
            root = root.child(
                div()
                    .id("sleep-badge")
                    .absolute()
                    .when(pip, |d| d.top(px(34.)).right_2())
                    .when(!pip, |d| d.top_3().right_3())
                    .flex()
                    .items_center()
                    .gap_1p5()
                    .px_2p5()
                    .py_1()
                    .rounded_full()
                    .bg(hsla(0., 0., 0., 0.72))
                    .border_1()
                    .border_color(hsla(0., 0., 1., 0.16))
                    .cursor_pointer()
                    .text_xs()
                    .font_weight(FontWeight::MEDIUM)
                    .text_color(white())
                    .child(icon("timer").size_3p5().text_color(p.accent))
                    .child(rem)
                    .on_mouse_down(MouseButton::Left, |_, _, cx| cx.stop_propagation())
                    .on_click(cx.listener(|this, _, _, cx| {
                        cx.stop_propagation();
                        this.menu = Some(Menu::Sleep);
                        cx.notify();
                    })),
            );
        }

        // loading / error overlays
        if let Some(e) = error {
            let retry_player = self.player.clone();
            root = root.child(
                div()
                    .absolute()
                    .inset_0()
                    .flex()
                    .flex_col()
                    .items_center()
                    .justify_center()
                    .gap_3()
                    .p_6()
                    .bg(hsla(0., 0., 0., 0.85))
                    .child(icon("circle-alert").size_10().text_color(white()))
                    .child(
                        div()
                            .text_color(white())
                            .text_center()
                            .max_w(px(560.))
                            .text_sm()
                            .child(crate::ui::friendly_error(&e)),
                    )
                    .when(!mini, |d| {
                        d.child(
                            div()
                                .id("retry")
                                .px_4()
                                .py_2()
                                .rounded_full()
                                .bg(white())
                                .text_color(black())
                                .text_sm()
                                .cursor_pointer()
                                .child("Retry")
                                .on_click(move |_, _, cx| {
                                    retry_player.update(cx, |p, cx| {
                                        if let Some(v) = p.video.clone() {
                                            if let Some(path) = p.local_file.clone() {
                                                p.play_local_file(v, path, cx);
                                            } else {
                                                let t = p.time;
                                                p.play(v, Some(t), cx);
                                            }
                                        }
                                    });
                                }),
                        )
                    }),
            );
        } else if loading {
            root = root.child(
                div()
                    .absolute()
                    .inset_0()
                    .flex()
                    .items_center()
                    .justify_center()
                    .child(
                        icon("loader-circle")
                            .size_12()
                            .text_color(white())
                            .with_animation(
                                "player-spin",
                                Animation::new(Duration::from_millis(900)).repeat(),
                                |svg, d| {
                                    svg.with_transformation(Transformation::rotate(percentage(d)))
                                },
                            ),
                    ),
            );
        }

        if mini {
            return root
                .child(self.render_mini_controls(show, paused, time, duration, cx))
                .into_any_element();
        }

        // SponsorBlock prompt / highlight
        let pl = self.player.read(cx);
        let prompt = pl.sb_prompt.clone();
        let highlight = pl
            .highlight()
            .cloned()
            .filter(|h| pl.time < h.start && pl.time < 30.0);
        if let Some(seg) = prompt {
            let pp = self.player.clone();
            let end = seg.end;
            root = root.child(
                div()
                    .id("sb-skip")
                    .absolute()
                    .right_4()
                    .bottom(px(84.))
                    .flex()
                    .items_center()
                    .gap_2()
                    .px_4()
                    .py_2()
                    .rounded_md()
                    .bg(hsla(0., 0., 0., 0.75))
                    .border_1()
                    .border_color(hsla(0., 0., 1., 0.3))
                    .text_color(white())
                    .text_sm()
                    .cursor_pointer()
                    .child(
                        div()
                            .size_2()
                            .rounded_full()
                            .bg(rgb(services::sponsor_category_color(&seg.category))),
                    )
                    .child(format!(
                        "Skip {}",
                        services::sponsor_category_name(&seg.category)
                    ))
                    .child(icon("skip-forward").size_4().text_color(white()))
                    .on_mouse_down(MouseButton::Left, |_, _, cx| cx.stop_propagation())
                    .on_click(move |_, _, cx| {
                        cx.stop_propagation();
                        pp.update(cx, |p, _| p.seek_to(end))
                    }),
            );
        } else if let Some(h) = highlight {
            let pp = self.player.clone();
            let start = h.start;
            root = root.child(
                div()
                    .id("sb-hl")
                    .absolute()
                    .right_4()
                    .bottom(px(84.))
                    .flex()
                    .items_center()
                    .gap_2()
                    .px_4()
                    .py_2()
                    .rounded_md()
                    .bg(hsla(0., 0., 0., 0.75))
                    .text_color(white())
                    .text_sm()
                    .cursor_pointer()
                    .child(icon("sparkles").size_4().text_color(rgb(0xff1684)))
                    .child("Jump to highlight")
                    .on_mouse_down(MouseButton::Left, |_, _, cx| cx.stop_propagation())
                    .on_click(move |_, _, cx| {
                        cx.stop_propagation();
                        pp.update(cx, |p, _| p.seek_to(start))
                    }),
            );
        }

        if let Some(resumed) = pl.resumed_from_secs {
            let pp_restart = self.player.clone();
            let pp_close = self.player.clone();
            root = root.child(
                div()
                    .id("resume-banner")
                    .absolute()
                    .left_4()
                    .bottom(px(84.))
                    .flex()
                    .items_center()
                    .gap_2()
                    .px_3()
                    .py_2()
                    .rounded_md()
                    .bg(hsla(0., 0., 0., 0.8))
                    .border_1()
                    .border_color(hsla(0., 0., 1., 0.25))
                    .text_color(white())
                    .text_sm()
                    .on_mouse_down(MouseButton::Left, |_, _, cx| cx.stop_propagation())
                    .child(format!(
                        "{} {}",
                        crate::i18n::t("mobile.resumed_at"),
                        format_duration(resumed as u64)
                    ))
                    .child(
                        div()
                            .id("resume-restart")
                            .px_2()
                            .py_0p5()
                            .rounded_sm()
                            .bg(rgb(0xf0307e))
                            .text_color(white())
                            .font_weight(FontWeight::SEMIBOLD)
                            .cursor_pointer()
                            .child(crate::i18n::t("mobile.start_over"))
                            .on_click(move |_, _, cx| {
                                cx.stop_propagation();
                                pp_restart.update(cx, |p, cx| p.restart_from_beginning(cx));
                            }),
                    )
                    .child(
                        div()
                            .id("resume-close")
                            .p_1()
                            .rounded_sm()
                            .cursor_pointer()
                            .child(icon("x").size_3p5().text_color(hsla(0., 0., 1., 0.75)))
                            .on_click(move |_, _, cx| {
                                cx.stop_propagation();
                                pp_close.update(cx, |p, cx| p.clear_resumed_hint(cx));
                            }),
                    ),
            );
        }

        if self.player.read(cx).show_stats {
            root = root.child(self.render_stats(cx));
        }
        if self.locked {
            if show {
                root = root.child(
                    div()
                        .absolute()
                        .bottom_5()
                        .left_0()
                        .right_0()
                        .flex()
                        .justify_center()
                        .child(
                            div()
                                .id("unlock-controls")
                                .flex()
                                .items_center()
                                .gap_2()
                                .px_4()
                                .py_2()
                                .rounded_full()
                                .bg(hsla(0., 0., 0., 0.8))
                                .border_1()
                                .border_color(hsla(0., 0., 1., 0.2))
                                .text_color(white())
                                .text_sm()
                                .font_weight(FontWeight::MEDIUM)
                                .cursor_pointer()
                                .on_mouse_down(MouseButton::Left, |_, _, cx| cx.stop_propagation())
                                .on_click(cx.listener(|this, _, _, cx| {
                                    cx.stop_propagation();
                                    this.locked = false;
                                    this.player.update(cx, |p, _| p.controls_locked = false);
                                    this.poke(cx);
                                }))
                                .child(icon("lock-open").size_4().text_color(white()))
                                .child("Unlock controls"),
                        ),
                );
            }
        } else {
            if show {
                root = root.child(self.render_controls(time, duration, ui, window, cx));
            }
            if let Some(m) = self.menu {
                root = root.child(self.render_menu(m, window, cx));
            }
        }
        let _ = p;
        root.into_any_element()
    }
}

/// Items of the menu shown on right-clicking the video.
impl PlayerView {
    /// Archived annotations over the video picture (letterboxing left out).
    fn render_annotations(
        &mut self,
        time: f64,
        vsize: (f64, f64),
        cx: &mut Context<Self>,
    ) -> Option<AnyElement> {
        use crate::api::annotations::{Action, Kind};
        if !store::settings_snapshot().annotations {
            return None;
        }
        let list = self.player.read(cx).annotations.clone();
        if list.is_empty() {
            return None;
        }
        let area = self.area.get();
        let (aw, ah) = (f32::from(area.size.width), f32::from(area.size.height));
        // the picture inside the player, as mpv draws it (fit, centered)
        let (vw, vh) = if vsize.0 > 0.0 && vsize.1 > 0.0 {
            (vsize.0 as f32, vsize.1 as f32)
        } else {
            (16.0, 9.0)
        };
        let k = (aw / vw).min(ah / vh);
        let (pw, ph) = (vw * k, vh * k);
        let (ox, oy) = ((aw - pw) / 2.0, (ah - ph) / 2.0);
        let hovered = self.hover_annotation.clone();
        let rgba = |c: u32, a: f32| {
            let mut c = rgb(c);
            c.a = a.clamp(0.0, 1.0);
            c
        };
        let mut layer = div().absolute().inset_0().overflow_hidden();
        // measures the player so the next frame can place everything
        let cell = self.area.clone();
        layer = layer.child(
            canvas(move |b, _, _| cell.set(b), |_, _, _, _| {})
                .absolute()
                .size_full(),
        );
        if pw <= 0.0 || ph <= 0.0 {
            return Some(layer.into_any_element());
        }
        for (i, a) in list.iter().enumerate() {
            let shown = a.visible_at(time)
                || a.rollover_of
                    .as_ref()
                    .is_some_and(|p| hovered.as_deref() == Some(p.as_str()));
            if !shown {
                continue;
            }
            let x = ox + a.x / 100.0 * pw;
            let y = oy + a.y / 100.0 * ph;
            let w = (a.w / 100.0 * pw).max(1.0);
            let h = (a.h / 100.0 * ph).max(1.0);
            let font = (a.text_size / 100.0 * ph).max(8.0);
            let is_hovered = hovered.as_deref() == Some(a.id.as_str());
            let mut el = div()
                .id(("annotation", i))
                .absolute()
                .left(px(x))
                .top(px(y))
                .w(px(w))
                .h(px(h))
                .overflow_hidden()
                .px(px(pw * 0.008))
                .py(px(ph * 0.008))
                .text_size(px(font))
                .line_height(px(font * 1.2))
                .text_color(rgb(a.fg));
            el = match a.kind {
                Kind::Highlight => {
                    // an outline that lights up under the pointer
                    let c = if is_hovered {
                        rgba(a.bg, 0.9)
                    } else {
                        rgba(0x85_7F85, a.bg_alpha.max(0.25))
                    };
                    el.border(px(2.5)).border_color(c)
                }
                Kind::Note if a.rollover_of.is_some() => el,
                Kind::Note => {
                    let alpha = if is_hovered && a.action.is_some() {
                        0.9
                    } else {
                        a.bg_alpha
                    };
                    el.bg(rgba(a.bg, alpha))
                        .when(a.style == "speech" || a.style == "popup", |d| {
                            d.rounded(px(ph * 0.008))
                        })
                }
            };
            if !a.text.is_empty() {
                el = el.child(a.text.clone());
            }
            // rollover text never takes the pointer away from its highlight
            if a.rollover_of.is_none() {
                let id = a.id.clone();
                el = el.on_hover(cx.listener(move |this, h: &bool, _, cx| {
                    if *h {
                        this.hover_annotation = Some(id.clone());
                    } else if this.hover_annotation.as_deref() == Some(id.as_str()) {
                        this.hover_annotation = None;
                    }
                    cx.notify();
                }));
            }
            if let Some(action) = a.action.clone().filter(|_| a.rollover_of.is_none()) {
                el = el
                    .cursor_pointer()
                    // keep the press from pausing or starting 2x playback underneath
                    .on_mouse_down(MouseButton::Left, |_, _, cx| cx.stop_propagation())
                    .on_click(cx.listener(move |this, _: &ClickEvent, window, cx| {
                        cx.stop_propagation();
                        match &action {
                            Action::Seek(t) => {
                                let t = *t;
                                this.player.update(cx, |p, _| p.seek_to(t));
                            }
                            Action::YouTube(url) => {
                                if let Some(route) = crate::ui::app::route_from_link(url) {
                                    crate::ui::app::navigate(route, window, cx);
                                } else {
                                    crate::ui::open_web(url);
                                }
                            }
                            Action::Web(url) => {
                                this.player.update(cx, |p, _| p.set_paused(true));
                                crate::ui::open_web(url);
                            }
                        }
                        this.poke(cx);
                    }));
            }
            layer = layer.child(el);
        }
        Some(layer.into_any_element())
    }
}

fn context_items(player: &Entity<Player>, cx: &App) -> Vec<crate::ui::app::MenuItem> {
    use crate::ui::app::MenuItem;
    let pl = player.read(cx);
    let id = pl.video.as_ref().map(|v| v.id.clone()).unwrap_or_default();
    let t = pl.time.max(0.0) as u64;
    let repeat_mode = pl.repeat_mode;
    let stats = pl.show_stats;
    let is_local = id.starts_with("local:");
    let (p1, p2, p3, p4) = (
        player.clone(),
        player.clone(),
        player.clone(),
        player.clone(),
    );
    let (id1, id2) = (id.clone(), id);
    let mut items = vec![MenuItem::new(
        if repeat_mode == crate::player::controller::RepeatMode::One {
            "repeat-1"
        } else {
            "repeat"
        },
        format!("Repeat: {}", repeat_mode.label()),
        move |_, cx| {
            p1.update(cx, |p, cx| p.cycle_repeat_mode(cx));
        },
    )];
    if !is_local {
        items.push(MenuItem::new("link", "Copy video URL", move |_, cx| {
            crate::ui::copy_to_clipboard(format!("https://youtu.be/{id1}"), cx);
        }));
        items.push(MenuItem::new(
            "clock",
            "Copy video URL at current time",
            move |_, cx| {
                crate::ui::copy_to_clipboard(format!("https://youtu.be/{id2}?t={t}"), cx);
            },
        ));
    }
    items.push(MenuItem::new("camera", "Screenshot", move |_, cx| {
        p2.update(cx, |p, cx| p.screenshot(cx))
    }));
    items.push(MenuItem::new(
        "activity",
        if stats {
            "Hide stats for nerds"
        } else {
            "Stats for nerds"
        },
        move |_, cx| {
            p3.update(cx, |p, cx| {
                p.show_stats = !stats;
                cx.notify()
            })
        },
    ));
    items
        .into_iter()
        .chain(std::iter::once(MenuItem::new(
            "pause",
            "Play / pause",
            move |_, cx| {
                p4.update(cx, |p, cx| {
                    p.toggle_pause();
                    cx.notify()
                })
            },
        )))
        .collect()
}

fn navigate_to_current(this: &mut PlayerView, window: &mut Window, cx: &mut Context<PlayerView>) {
    if let Some(v) = this.player.read(cx).video.clone() {
        navigate(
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

impl PlayerView {
    fn render_mini_controls(
        &self,
        show: bool,
        paused: bool,
        time: f64,
        duration: f64,
        cx: &mut Context<Self>,
    ) -> impl IntoElement {
        let frac = if duration > 0.0 {
            (time / duration).clamp(0.0, 1.0) as f32
        } else {
            0.0
        };
        let pl = self.player.read(cx);
        let muted = pl.muted || pl.volume <= 0.0;
        let is_live = pl.streams.as_ref().map(|s| s.is_live).unwrap_or(false);
        let time_label = if is_live {
            "● LIVE".to_string()
        } else if duration > 0.0 {
            format!(
                "{} / {}",
                format_duration(time as u64),
                format_duration(duration as u64)
            )
        } else {
            format_duration(time as u64)
        };
        let pp = self.player.clone();
        let pp2 = self.player.clone();
        let pp3 = self.player.clone();
        let pp_mute = self.player.clone();
        let pp_seek = self.player.clone();
        let seek_b = self.seek_bounds.clone();
        let seek_b_click = self.seek_bounds.clone();
        let mini_btn = |id: &'static str, name: &'static str, tip: &'static str| {
            div()
                .id(id)
                .focusable()
                .tab_index(0)
                .role(Role::Button)
                .aria_label(tip)
                .flex()
                .items_center()
                .justify_center()
                .size_7()
                .rounded_full()
                .bg(hsla(0., 0., 0., 0.55))
                .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                .cursor_pointer()
                .tooltip(move |window, cx| {
                    gpui_kit::component::tooltip::Tooltip::new(tip).build(window, cx)
                })
                .child(icon(name).size_4().text_color(white()))
        };
        div()
            .absolute()
            .inset_0()
            .when(show, |d| {
                d.bg(hsla(0., 0., 0., 0.4))
                    .child(
                        div()
                            .absolute()
                            .inset_0()
                            .flex()
                            .items_center()
                            .justify_center()
                            .gap_6()
                            .child(
                                div()
                                    .id("mini-prev")
                                    .cursor_pointer()
                                    .child(icon("skip-back").size_6().text_color(white()))
                                    .on_mouse_down(MouseButton::Left, |_, _, cx| {
                                        cx.stop_propagation()
                                    })
                                    .on_click(move |_, _, cx| {
                                        cx.stop_propagation();
                                        pp3.update(cx, |p, cx| {
                                            if let Some(i) = p.queue_pos.filter(|i| *i > 0) {
                                                p.play_queue_index(i - 1, cx);
                                            } else {
                                                p.seek_to(0.0);
                                            }
                                        })
                                    }),
                            )
                            .child(
                                div()
                                    .id("mini-play")
                                    .cursor_pointer()
                                    .child(
                                        icon(if paused { "play" } else { "pause" })
                                            .size_10()
                                            .text_color(white()),
                                    )
                                    .on_mouse_down(MouseButton::Left, |_, _, cx| {
                                        cx.stop_propagation()
                                    })
                                    .on_click(move |_, _, cx| {
                                        cx.stop_propagation();
                                        pp.update(cx, |p, cx| {
                                            p.toggle_pause();
                                            cx.notify()
                                        })
                                    }),
                            )
                            .child(
                                div()
                                    .id("mini-next")
                                    .cursor_pointer()
                                    .child(icon("skip-forward").size_6().text_color(white()))
                                    .on_mouse_down(MouseButton::Left, |_, _, cx| {
                                        cx.stop_propagation()
                                    })
                                    .on_click(move |_, _, cx| {
                                        cx.stop_propagation();
                                        pp2.update(cx, |p, cx| {
                                            if let Some(i) =
                                                p.queue_pos.filter(|i| i + 1 < p.queue.len())
                                            {
                                                p.play_queue_index(i + 1, cx);
                                            }
                                        })
                                    }),
                            ),
                    )
                    .child(
                        div()
                            .absolute()
                            .top_1p5()
                            .left_1p5()
                            .flex()
                            .items_center()
                            .gap_1()
                            .child(
                                mini_btn("mini-expand", "maximize-2", "Expand to Watch")
                                    .on_mouse_down(MouseButton::Left, |_, _, cx| {
                                        cx.stop_propagation()
                                    })
                                    .on_click(cx.listener(|this, _, window, cx| {
                                        cx.stop_propagation();
                                        navigate_to_current(this, window, cx);
                                    })),
                            )
                            .child(
                                mini_btn(
                                    "mini-mute",
                                    if muted { "volume-x" } else { "volume-2" },
                                    if muted { "Unmute" } else { "Mute" },
                                )
                                .on_mouse_down(MouseButton::Left, |_, _, cx| cx.stop_propagation())
                                .on_click(move |_, _, cx| {
                                    cx.stop_propagation();
                                    pp_mute.update(cx, |p, cx| {
                                        p.toggle_mute();
                                        cx.notify();
                                    });
                                }),
                            ),
                    )
                    .child(
                        div()
                            .absolute()
                            .top_1p5()
                            .right_1p5()
                            .flex()
                            .items_center()
                            .gap_1()
                            .child(
                                mini_btn(
                                    "mini-pip",
                                    "picture-in-picture",
                                    "Pop out Picture-in-Picture",
                                )
                                .on_mouse_down(MouseButton::Left, |_, _, cx| cx.stop_propagation())
                                .on_click(|_, _, cx| {
                                    cx.stop_propagation();
                                    crate::ui::pip::open(cx);
                                }),
                            )
                            .child(
                                mini_btn("mini-close", "x", "Close miniplayer")
                                    .on_mouse_down(MouseButton::Left, |_, _, cx| {
                                        cx.stop_propagation()
                                    })
                                    .on_click(cx.listener(|this, _, _, cx| {
                                        cx.stop_propagation();
                                        this.player.update(cx, |p, cx| p.stop(cx));
                                    })),
                            ),
                    )
                    .child(
                        div()
                            .absolute()
                            .bottom_2()
                            .right_2()
                            .px_1p5()
                            .py_0p5()
                            .rounded_md()
                            .bg(hsla(0., 0., 0., 0.68))
                            .text_xs()
                            .font_weight(FontWeight::MEDIUM)
                            .text_color(white())
                            .child(time_label),
                    )
            })
            .child(
                div()
                    .id("mini-seek")
                    .absolute()
                    .bottom_0()
                    .left_0()
                    .w_full()
                    .h(px(10.))
                    .flex()
                    .items_end()
                    .cursor_pointer()
                    .child(
                        canvas(move |b, _, _| seek_b.set(b), |_, _, _, _| {})
                            .absolute()
                            .size_full(),
                    )
                    .child(
                        div()
                            .w_full()
                            .h(if show { px(5.) } else { px(3.) })
                            .bg(hsla(0., 0., 1., 0.22))
                            .child(div().h_full().w(relative(frac)).bg(pal(cx).accent)),
                    )
                    .on_mouse_down(MouseButton::Left, |_, _, cx| cx.stop_propagation())
                    .on_click(move |ev, _, cx| {
                        cx.stop_propagation();
                        let f = Self::frac_in(seek_b_click.get(), ev.position().x);
                        pp_seek.update(cx, |p, cx| {
                            let d = p.duration;
                            if d > 0.0 {
                                p.seek_to(f as f64 * d);
                                cx.notify();
                            }
                        });
                    }),
            )
    }

    fn render_controls(
        &mut self,
        time: f64,
        duration: f64,
        ui: UiState,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) -> impl IntoElement {
        let p = pal(cx);
        let pl = self.player.read(cx);
        let paused = pl.paused;
        let volume = pl.volume;
        let muted = pl.muted;
        let segments = pl.segments.clone();
        let chapters = pl.chapters.clone();
        let cache = pl.cache_time;
        let caption_on = pl.caption.is_some();
        let has_captions = pl
            .streams
            .as_ref()
            .map(|s| !s.captions.is_empty())
            .unwrap_or(false);
        let storyboard = pl.storyboard.clone();
        let st = store::settings_snapshot();
        let heatmap = if st.show_heatmap {
            pl.heatmap.clone()
        } else {
            Vec::new()
        };
        let jump_to = if st.jump_ahead && !self.mini {
            pl.jump_ahead_target()
        } else {
            None
        };
        let has_next = pl
            .queue_pos
            .map(|i| i + 1 < pl.queue.len())
            .unwrap_or(false)
            || crate::ui::app::has_autoplay_next(cx);
        let chapter_title = pl.current_chapter().map(|c| c.title.clone());
        let is_live = pl.streams.as_ref().map(|s| s.is_live).unwrap_or(false);
        let sb_show = store::settings_snapshot().sponsorblock;
        let sb_actions = store::settings_snapshot().sb_actions.clone();
        let ab_loop = pl.ab_loop;
        let sleep_active = pl.sleep_timer.is_some();
        let picture_modified = pl.picture_modified();
        let eq_active = st.audio_preset != "flat"
            && (st.audio_preset != "custom" || super::controller::custom_eq_has_effect(&st));
        let studio_badge = ab_loop.is_some()
            || sleep_active
            || st.stable_volume
            || eq_active
            || st.audio_boost_mb > 0
            || st.video_aspect != "fit"
            || st.video_deband
            || picture_modified
            || pl.audio_delay.abs() > 0.001
            || pl.sub_delay.abs() > 0.001
            || pl.secondary_caption.is_some();
        let frac = if duration > 0.0 {
            (time / duration) as f32
        } else {
            0.0
        };
        let cache_frac = if duration > 0.0 {
            (cache / duration).min(1.0) as f32
        } else {
            0.0
        };
        let hover = self.hover_frac.filter(|_| duration > 0.0 && self.hovering);
        let accent = p.accent;
        let seek_b = self.seek_bounds.clone();
        let vol_b = self.vol_bounds.clone();
        let _ = window;
        // Narrow frames (the Shorts player) only get the essential buttons.
        let bar_w = f32::from(self.seek_bounds.get().size.width);
        let narrow = bar_w > 0.0 && bar_w < 560.0;

        // seek bar: one segment per chapter (2px gaps), hovered chapter grows
        let active = hover.is_some() || self.drag_seek.is_some();
        let hover_t = hover.map(|h| h as f64 * duration);
        let mut spans: Vec<(f32, f32)> = Vec::new();
        if duration > 0.0 && !chapters.is_empty() && !store::settings_snapshot().hide_chapters {
            for (i, c) in chapters.iter().enumerate() {
                let a = (c.start / duration).clamp(0.0, 1.0) as f32;
                let b = chapters
                    .get(i + 1)
                    .map(|n| (n.start / duration) as f32)
                    .unwrap_or(1.0)
                    .clamp(a, 1.0);
                if b > a {
                    spans.push((a, b));
                }
            }
            if let Some(first) = spans.first_mut() {
                first.0 = 0.0;
            }
        }
        if spans.is_empty() {
            spans.push((0.0, 1.0));
        }
        let multi = spans.len() > 1;
        let base_h = if active { 5. } else { 3. };
        let mut bar = div()
            .id("seekbar")
            .relative()
            .w_full()
            .h(px(base_h))
            .cursor_pointer()
            .child(
                canvas(move |b, _, _| seek_b.set(b), |_, _, _, _| {})
                    .absolute()
                    .size_full(),
            );
        for (i, (a, b)) in spans.iter().copied().enumerate() {
            let w = b - a;
            let local = |f: f32| ((f - a) / w).clamp(0.0, 1.0);
            let hovered_here = hover.map(|h| h >= a && h < b).unwrap_or(false);
            let h_px = if hovered_here && multi { 9. } else { base_h };
            let seg = div()
                .relative()
                .size_full()
                .overflow_hidden()
                .bg(hsla(0., 0., 1., 0.25))
                .child(
                    div()
                        .absolute()
                        .top_0()
                        .left_0()
                        .h_full()
                        .w(relative(local(cache_frac)))
                        .bg(hsla(0., 0., 1., 0.4)),
                )
                .when_some(hover, |d, hv| {
                    d.child(
                        div()
                            .absolute()
                            .top_0()
                            .left_0()
                            .h_full()
                            .w(relative(local(hv)))
                            .bg(hsla(0., 0., 1., 0.5)),
                    )
                })
                .child(
                    div()
                        .absolute()
                        .top_0()
                        .left_0()
                        .h_full()
                        .w(relative(local(frac)))
                        .bg(accent),
                );
            bar = bar.child(
                div()
                    .absolute()
                    .left(relative(a))
                    .w(relative(w))
                    .bottom(px(-(h_px - base_h) / 2.))
                    .h(px(h_px))
                    .when(multi && i + 1 < spans.len(), |d| d.pr(px(2.)))
                    .child(seg),
            );
        }
        // "Most replayed" graph above the bar while hovering it, like YouTube
        if active && duration > 0.0 && !heatmap.is_empty() {
            let mut graph = div()
                .absolute()
                .left_0()
                .right_0()
                .bottom(px(base_h + 2.))
                .h(px(34.));
            for (start, len, k) in heatmap.iter().copied() {
                graph = graph.child(
                    div()
                        .absolute()
                        .bottom_0()
                        .left(relative((start / duration) as f32))
                        .w(relative((len / duration) as f32))
                        .h(relative(k.clamp(0.04, 1.0)))
                        .bg(hsla(0., 0., 1., 0.22)),
                );
            }
            bar = bar.child(graph);
        }
        if sb_show && duration > 0.0 {
            for s in &segments {
                if sb_actions
                    .get(&s.category)
                    .map(|a| a == "off")
                    .unwrap_or(true)
                {
                    continue;
                }
                let a = (s.start / duration) as f32;
                let w = (((s.end - s.start) / duration) as f32).max(0.004);
                bar = bar.child(
                    div()
                        .absolute()
                        .top_0()
                        .h_full()
                        .left(relative(a))
                        .w(relative(w))
                        .bg(rgb(services::sponsor_category_color(&s.category))),
                );
            }
        }
        if let Some(ab) = ab_loop.filter(|_| duration > 0.0) {
            let a = (ab.a / duration).clamp(0.0, 1.0) as f32;
            if let Some(b_t) = ab.b {
                let b = (b_t / duration).clamp(a as f64, 1.0) as f32;
                bar = bar.child(
                    div()
                        .absolute()
                        .top(px(-2.))
                        .h(px(base_h + 4.))
                        .left(relative(a))
                        .w(relative((b - a).max(0.004)))
                        .bg(hsla(0.11, 0.95, 0.55, 0.75))
                        .rounded_sm(),
                );
            } else {
                bar = bar.child(
                    div()
                        .absolute()
                        .top(px(-4.))
                        .h(px(base_h + 8.))
                        .left(relative(a))
                        .w(px(3.))
                        .bg(rgb(0xffa000))
                        .rounded_full(),
                );
            }
        }
        if duration > 0.0 && !self.pip {
            for &ts in &pl.note_markers {
                let f = (ts / duration).clamp(0.0, 1.0) as f32;
                bar = bar.child(
                    div()
                        .absolute()
                        .top(px(-3.))
                        .h(px(base_h + 6.))
                        .left(relative(f))
                        .w(px(3.))
                        .rounded_full()
                        .bg(rgb(0x38bdf8)),
                );
            }
        }
        bar = bar.child(
            div()
                .absolute()
                .top(px(base_h / 2. - 6.5))
                .left(relative(frac))
                .ml(px(-6.5))
                .size(px(13.))
                .rounded_full()
                .bg(accent)
                .when(!active, |d| d.invisible()),
        );
        let bar = bar.on_mouse_down(
            MouseButton::Left,
            cx.listener(|this, ev: &MouseDownEvent, _, cx| {
                cx.stop_propagation();
                let f = Self::frac_in(this.seek_bounds.get(), ev.position.x);
                this.drag_seek = Some(f);
                this.hover_frac = Some(f);
                cx.notify();
            }),
        );

        // hover preview: storyboard frame, chapter title, time
        let preview = hover_t.map(|t| {
            let chap = chapters
                .iter()
                .rev()
                .find(|c| c.start <= t)
                .map(|c| c.title.clone())
                .filter(|_| multi);
            let (fw, fh) = storyboard
                .as_ref()
                .map(|sb| {
                    let k = 192.0 / sb.width.max(1) as f32;
                    (px(sb.width as f32 * k), px(sb.height as f32 * k))
                })
                .unwrap_or((px(192.), px(108.)));
            let sb_el = storyboard
                .as_ref()
                .filter(|_| store::settings_snapshot().show_storyboard)
                .and_then(|sb| {
                    let (url, col, row) = sb.frame_at(t, duration)?;
                    Some(
                        div()
                            .relative()
                            .w(fw)
                            .h(fh)
                            .overflow_hidden()
                            .rounded_lg()
                            .border_2()
                            .border_color(white())
                            .bg(black())
                            .child(
                                img(SharedString::from(url))
                                    .absolute()
                                    .left(-(fw * col as f32))
                                    .top(-(fh * row as f32))
                                    .w(fw * sb.cols as f32)
                                    .h(fh * sb.rows as f32),
                            ),
                    )
                });
            let b = self.seek_bounds.get();
            let half = fw / 2.;
            let x = (b.size.width * (t / duration.max(0.001)) as f32)
                .max(half)
                .min((b.size.width - half).max(half));
            div()
                .absolute()
                .bottom(px(64.))
                .left(x + px(12.) - half)
                .flex()
                .flex_col()
                .items_center()
                .gap_1()
                .w(fw)
                .children(sb_el)
                .when_some(chap, |d, c| {
                    d.child(
                        div()
                            .text_sm()
                            .text_color(white())
                            .font_weight(FontWeight::MEDIUM)
                            .truncate()
                            .max_w_full()
                            .child(c),
                    )
                })
                .child(
                    div()
                        .text_sm()
                        .text_color(white())
                        .font_weight(FontWeight::MEDIUM)
                        .child(format_duration(t as u64)),
                )
        });

        let pp = self.player.clone();
        let pip = self.pip;
        let ctl_btn = |id: &'static str, name: &str, label: &'static str| {
            let mut b = div()
                .id(id)
                .focusable()
                .tab_index(0)
                .role(Role::Button)
                .aria_label(label)
                .border_1()
                .border_color(transparent_black())
                .focus_visible(|s| s.border_color(white()))
                .flex()
                .flex_none()
                .items_center()
                .justify_center();
            if pip {
                b = b.size_8();
            } else {
                b = b.size_10();
            }
            b.rounded_full()
                .cursor_pointer()
                .hover(|s| s.bg(hsla(0., 0., 1., 0.15)))
                .tooltip(move |window, cx| {
                    gpui_kit::component::tooltip::Tooltip::new(label).build(window, cx)
                })
                .child(if pip {
                    icon(name).size_4().text_color(white())
                } else {
                    icon(name).size_6().text_color(white())
                })
        };
        let vol_icon = if muted || volume <= 0.0 {
            "volume-x"
        } else if volume < 50.0 {
            "volume-1"
        } else {
            "volume-2"
        };
        let vol_frac = if muted {
            0.0
        } else {
            (volume / 150.0).clamp(0.0, 1.0) as f32
        };
        let base_vol = vol_frac.min(2.0 / 3.0);
        let boost_vol = (vol_frac - 2.0 / 3.0).max(0.0);
        let time_text = if is_live {
            "● LIVE".to_string()
        } else if self.show_remaining && duration > 0.0 {
            format!(
                "-{} / {}",
                format_duration((duration - time).max(0.0) as u64),
                format_duration(duration as u64)
            )
        } else {
            format!(
                "{} / {}",
                format_duration(time as u64),
                format_duration(duration as u64)
            )
        };

        let left = div()
            .flex()
            .flex_1()
            .min_w_0()
            .overflow_hidden()
            .items_center()
            .gap_1()
            .child(
                ctl_btn(
                    "c-play",
                    if paused { "play" } else { "pause" },
                    if paused { "Play (K)" } else { "Pause (K)" },
                )
                .on_click({
                    let pp = pp.clone();
                    move |_, _, cx| {
                        pp.update(cx, |p, cx| {
                            p.toggle_pause();
                            cx.notify()
                        })
                    }
                }),
            )
            .when(has_next, |d| {
                d.child(
                    ctl_btn("c-next", "skip-forward", "Next (Shift+N)")
                        .on_click(|_, window, cx| crate::ui::app::play_next(window, cx)),
                )
            })
            .child(
                div()
                    .flex()
                    .items_center()
                    .group("vol")
                    .child(
                        ctl_btn(
                            "c-mute",
                            vol_icon,
                            if muted { "Unmute (M)" } else { "Mute (M)" },
                        )
                        .on_click({
                            let pp = pp.clone();
                            move |_, _, cx| {
                                pp.update(cx, |p, cx| {
                                    p.toggle_mute();
                                    let ic = if p.muted { "volume-x" } else { "volume-2" };
                                    let txt = if p.muted {
                                        "Muted".to_string()
                                    } else {
                                        format!("Volume {:.0}%", p.volume)
                                    };
                                    p.show_osd(ic, txt, cx);
                                })
                            }
                        }),
                    )
                    .when(!narrow, |d| {
                        d.child(
                            div()
                                .id("vol-slider")
                                .relative()
                                .w(px(72.))
                                .h(px(4.))
                                .mx_2()
                                .rounded_full()
                                .bg(hsla(0., 0., 1., 0.3))
                                .cursor_pointer()
                                .tooltip({
                                    let vol_tip = if muted {
                                        "Muted".to_string()
                                    } else {
                                        format!("Volume {volume:.0}% (up to 150%)")
                                    };
                                    move |window, cx| {
                                        gpui_kit::component::tooltip::Tooltip::new(vol_tip.clone())
                                            .build(window, cx)
                                    }
                                })
                                .child(
                                    canvas(move |b, _, _| vol_b.set(b), |_, _, _, _| {})
                                        .absolute()
                                        .size_full(),
                                )
                                // subtle tick at 100% (2/3 of 150%)
                                .child(
                                    div()
                                        .absolute()
                                        .top(px(-2.))
                                        .left(relative(2.0 / 3.0))
                                        .w(px(1.))
                                        .h(px(8.))
                                        .bg(hsla(0., 0., 1., 0.45)),
                                )
                                .child(
                                    div()
                                        .h_full()
                                        .rounded_l_full()
                                        .w(relative(base_vol))
                                        .bg(white()),
                                )
                                .when(boost_vol > 0.001, |d| {
                                    d.child(
                                        div()
                                            .absolute()
                                            .top_0()
                                            .left(relative(2.0 / 3.0))
                                            .h_full()
                                            .rounded_r_full()
                                            .w(relative(boost_vol))
                                            .bg(accent),
                                    )
                                })
                                .child(
                                    div()
                                        .absolute()
                                        .top(px(-4.))
                                        .left(relative(vol_frac))
                                        .ml(px(-6.))
                                        .size(px(12.))
                                        .rounded_full()
                                        .bg(if boost_vol > 0.001 { accent } else { white() }),
                                )
                                .on_mouse_down(
                                    MouseButton::Left,
                                    cx.listener(|this, ev: &MouseDownEvent, _, cx| {
                                        cx.stop_propagation();
                                        this.drag_vol = true;
                                        let f = Self::frac_in(this.vol_bounds.get(), ev.position.x);
                                        let v = (f as f64 * 150.0).round().clamp(0.0, 150.0);
                                        this.player.update(cx, |p, cx| {
                                            p.set_volume(v);
                                            let ic = if v <= 0.0 {
                                                "volume-x"
                                            } else if v < 50.0 {
                                                "volume-1"
                                            } else {
                                                "volume-2"
                                            };
                                            p.show_osd(ic, format!("Volume {v:.0}%"), cx);
                                        });
                                        cx.notify();
                                    }),
                                )
                                .on_scroll(cx.listener(|this, ev: &ScrollEvent, window, cx| {
                                    cx.stop_propagation();
                                    let dy: f32 =
                                        ev.delta.pixel_delta(window.line_height()).y.into();
                                    if dy.abs() < 0.01 {
                                        return;
                                    }
                                    let delta = if dy > 0.0 { 5.0 } else { -5.0 };
                                    this.player.update(cx, |p, cx| {
                                        let v = (p.volume + delta).round().clamp(0.0, 150.0);
                                        p.set_volume(v);
                                        let ic = if v <= 0.0 {
                                            "volume-x"
                                        } else if v < 50.0 {
                                            "volume-1"
                                        } else {
                                            "volume-2"
                                        };
                                        p.show_osd(ic, format!("Volume {v:.0}%"), cx);
                                    });
                                })),
                        )
                    }),
            )
            .child(
                div()
                    .id("c-time")
                    .ml_2()
                    .px_1p5()
                    .py_0p5()
                    .rounded_md()
                    .cursor_pointer()
                    .hover(|s| s.bg(hsla(0., 0., 1., 0.12)))
                    .tooltip(move |window, cx| {
                        gpui_kit::component::tooltip::Tooltip::new(if is_live {
                            "Jump to live edge"
                        } else {
                            "Toggle remaining time"
                        })
                        .build(window, cx)
                    })
                    .text_sm()
                    .whitespace_nowrap()
                    .text_color(if is_live {
                        rgb(0xff5252).into()
                    } else {
                        white()
                    })
                    .child(time_text)
                    .on_click(cx.listener(move |this, _, _, cx| {
                        if is_live {
                            this.player.update(cx, |p, cx| p.jump_to_live(cx));
                        } else {
                            this.show_remaining ^= true;
                            cx.notify();
                        }
                    })),
            )
            .when_some(
                chapter_title.filter(|_| !narrow && !store::settings_snapshot().hide_chapters),
                |d, c| {
                    d.child(
                        div()
                            .id("c-chapter")
                            .flex()
                            .items_center()
                            .gap_1()
                            .ml_3()
                            .px_2()
                            .py_1()
                            .rounded_md()
                            .cursor_pointer()
                            .hover(|s| s.bg(hsla(0., 0., 1., 0.15)))
                            .text_sm()
                            .text_color(white())
                            .child("•")
                            .child(div().max_w(px(260.)).truncate().child(c))
                            .child(icon("chevron-right").size_4().text_color(white()))
                            // opens the chapter list beside the player
                            .on_click(|_, _, cx| {
                                cx.stop_propagation();
                                crate::ui::pages::watch::toggle_chapters(cx);
                            }),
                    )
                },
            );

        let right = div()
            .flex()
            .items_center()
            .gap_1()
            .when_some(ab_loop.filter(|_| !narrow), |d, ab| {
                let label = if ab.b.is_some() { "A–B" } else { "A set" };
                d.child(
                    div()
                        .id("c-ab")
                        .flex()
                        .items_center()
                        .gap_1()
                        .h_8()
                        .px_2p5()
                        .mr_1()
                        .rounded_full()
                        .bg(hsla(0., 0., 1., 0.16))
                        .hover(|s| s.bg(hsla(0., 0., 1., 0.26)))
                        .cursor_pointer()
                        .text_xs()
                        .font_weight(FontWeight::MEDIUM)
                        .text_color(white())
                        .tooltip(|window, cx| {
                            gpui_kit::component::tooltip::Tooltip::new(
                                "Cycle / clear A–B loop (Shift+A)",
                            )
                            .build(window, cx)
                        })
                        .child(icon("repeat-1").size_3p5().text_color(rgb(0xffa000)))
                        .child(label)
                        .on_click(cx.listener(|this, _, _, cx| {
                            this.player.update(cx, |p, cx| p.cycle_ab_loop(cx));
                            this.poke(cx);
                        })),
                )
            })
            .when_some(
                ab_loop.filter(|ab| !narrow && !self.pip && ab.b.is_some()),
                |d, ab| {
                    let a = ab.a;
                    let b = ab.b.unwrap_or(ab.a);
                    d.child(
                        div()
                            .id("c-ab-clip")
                            .flex()
                            .items_center()
                            .gap_1()
                            .h_8()
                            .px_2p5()
                            .mr_1()
                            .rounded_full()
                            .bg(hsla(0., 0., 1., 0.16))
                            .hover(|s| s.bg(hsla(0., 0., 1., 0.26)))
                            .cursor_pointer()
                            .text_xs()
                            .font_weight(FontWeight::MEDIUM)
                            .text_color(white())
                            .tooltip(|window, cx| {
                                gpui_kit::component::tooltip::Tooltip::new(crate::i18n::t(
                                    "player.export_clip",
                                ))
                                .build(window, cx)
                            })
                            .child(icon("scissors").size_3p5().text_color(white()))
                            .child(crate::i18n::t("player.clip"))
                            .on_click(cx.listener(move |this, _, _, cx| {
                                if let Some(video) = this.player.read(cx).video.clone() {
                                    crate::downloads::start_clip(video, a, b, None, cx);
                                    this.player.update(cx, |p, cx| {
                                        p.show_osd(
                                            "scissors",
                                            crate::i18n::t("player.export_clip"),
                                            cx,
                                        )
                                    });
                                }
                                this.poke(cx);
                            })),
                    )
                },
            )
            .when_some(jump_to.filter(|_| !narrow), |d, t| {
                d.child(
                    div()
                        .id("c-jump")
                        .flex()
                        .items_center()
                        .gap_1()
                        .h_8()
                        .px_3()
                        .mr_1()
                        .rounded_full()
                        .bg(hsla(0., 0., 1., 0.14))
                        .hover(|s| s.bg(hsla(0., 0., 1., 0.24)))
                        .cursor_pointer()
                        .text_sm()
                        .text_color(white())
                        .child(icon("fast-forward").size_4().text_color(white()))
                        .child("Jump ahead")
                        .on_click(cx.listener(move |this, _, _, cx| {
                            this.player.update(cx, |p, _| p.seek_to(t));
                            this.poke(cx);
                        })),
                )
            })
            .when(has_captions, |d| {
                d.child(
                    ctl_btn(
                        "c-cc",
                        if caption_on {
                            "captions"
                        } else {
                            "captions-off"
                        },
                        "Subtitles/CC (C)",
                    )
                    .when(caption_on, |d| {
                        d.child(
                            div()
                                .absolute()
                                .bottom(px(5.))
                                .w(px(14.))
                                .h(px(2.))
                                .rounded_full()
                                .bg(accent),
                        )
                    })
                    .on_click(cx.listener(|this, _, _, cx| {
                        let caption = this.player.read(cx).caption;
                        if caption.is_some() {
                            this.player.update(cx, |p, cx| p.set_caption(None, cx));
                        } else {
                            this.menu = Some(Menu::Captions);
                            cx.notify();
                        }
                    })),
                )
            })
            .when(!narrow && !self.player.read(cx).audio_only, |d| {
                d.child(
                    ctl_btn("c-shot", "camera", "Screenshot").on_click(cx.listener(
                        |this, _, _, cx| {
                            this.player.update(cx, |p, cx| p.screenshot(cx));
                            this.poke(cx);
                        },
                    )),
                )
            })
            .child(
                ctl_btn("c-settings", "settings", "Player settings")
                    .when(studio_badge, |d| {
                        d.child(
                            div()
                                .absolute()
                                .top(px(7.))
                                .right(px(7.))
                                .size(px(6.))
                                .rounded_full()
                                .bg(accent),
                        )
                    })
                    .on_click(cx.listener(|this, _, _, cx| {
                        // a mouse-down here already closed an open menu (outside click); don't reopen it
                        let just_closed =
                            this.menu_closed_at.elapsed() < std::time::Duration::from_millis(400);
                        this.menu = if this.menu.is_some() || just_closed {
                            None
                        } else {
                            Some(Menu::Main)
                        };
                        cx.notify();
                    })),
            )
            .when(!self.pip && !narrow, |d| {
                d.child(
                    ctl_btn("c-mini", "picture-in-picture-2", "Miniplayer (I)").on_click(
                        |_, window, cx| {
                            crate::ui::app::go_back_keep_playing(window, cx);
                        },
                    ),
                )
            })
            .when(!self.pip && !narrow, |d| {
                d.child(
                    ctl_btn("c-pip", "picture-in-picture", "Picture-in-picture")
                        .on_click(|_, _, cx| crate::ui::pip::open(cx)),
                )
            })
            .when(!ui.fullscreen && !self.pip && !narrow, |d| {
                d.child(
                    ctl_btn(
                        "c-theater",
                        if ui.theater {
                            "minimize-2"
                        } else {
                            "rectangle-horizontal"
                        },
                        if ui.theater {
                            "Default view (T)"
                        } else {
                            "Theater mode (T)"
                        },
                    )
                    .when(ui.theater, |d| d.bg(hsla(0., 0., 1., 0.14)))
                    .on_click(|_, _, cx| {
                        cx.global_mut::<UiState>().theater ^= true;
                        crate::ui::app::refresh_all_pages(cx);
                    }),
                )
            })
            .when(self.pip, |d| {
                d.child(
                    ctl_btn("c-pip-return", "maximize-2", "Return to Watch").on_click(
                        |_, window, cx| {
                            crate::ui::pip::return_to_watch(window, cx);
                        },
                    ),
                )
            })
            .when(!self.pip, |d| {
                d.child(
                    ctl_btn("c-lock", "lock", "Lock controls").on_click(cx.listener(
                        |this, _, _, cx| {
                            this.locked = true;
                            this.menu = None;
                            this.player.update(cx, |p, _| p.controls_locked = true);
                            this.poke(cx);
                        },
                    )),
                )
                .child(
                    ctl_btn(
                        "c-fs",
                        if ui.fullscreen {
                            "minimize"
                        } else {
                            "maximize"
                        },
                        if ui.fullscreen {
                            "Exit fullscreen (F)"
                        } else {
                            "Fullscreen (F)"
                        },
                    )
                    .on_click(|_, window, cx| {
                        crate::ui::app::toggle_fullscreen(window, cx);
                    }),
                )
            });

        let _ = p;
        div()
            .absolute()
            .left_0()
            .right_0()
            .bottom_0()
            .flex()
            .flex_col()
            .when(self.pip, |d| d.px_2().pt_6())
            .when(!self.pip, |d| d.px_3().pt_10())
            .bg(linear_gradient(
                0.,
                linear_color_stop(
                    hsla(
                        0.,
                        0.,
                        0.,
                        match store::settings_snapshot().controls_shade.as_str() {
                            "light" => 0.45,
                            "strong" => 0.92,
                            _ => 0.75,
                        },
                    ),
                    0.,
                ),
                linear_color_stop(hsla(0., 0., 0., 0.), 1.),
            ))
            .children(preview)
            .child(
                div()
                    .id("seek-wrap")
                    .when(self.pip, |d| d.py_1())
                    .when(!self.pip, |d| d.py_2())
                    // the click is the bar's release; it's kept from the pause layer,
                    // so the seek it ends is finished here
                    .on_click(cx.listener(|this, _, _, cx| {
                        cx.stop_propagation();
                        this.finish_drag(cx);
                    }))
                    .child(bar),
            )
            .child(
                div()
                    .id("ctl-row")
                    .flex()
                    .items_center()
                    .justify_between()
                    .when(self.pip, |d| d.h_10())
                    .when(!self.pip, |d| d.h_12())
                    // keep clicks on the control row from reaching the click-to-pause layer,
                    // and presses from starting its press-and-hold 2x timer: the row eats
                    // the release, so the layer would think the button is still held
                    .on_mouse_down(MouseButton::Left, |_, _, cx| cx.stop_propagation())
                    .on_click(|_, _, cx| cx.stop_propagation())
                    .child(left)
                    .child(right),
            )
    }

    /// Ends a seek-bar or volume drag: seeks to where the bar was let go.
    fn finish_drag(&mut self, cx: &mut Context<Self>) {
        if let Some(f) = self.drag_seek.take() {
            self.player.update(cx, |p, _| {
                let d = p.duration;
                p.seek_to(f as f64 * d)
            });
        }
        self.drag_vol = false;
        self.drag_eq_band = None;
        if let Some(bands) = self.drag_eq_bands.take() {
            store::update_settings(|s| {
                s.audio_preset = "custom".into();
                s.eq_custom_bands = bands;
            });
            self.player.update(cx, |p, _| p.apply_audio_filters());
        }
        cx.notify();
    }

    /// The "Stats for nerds" panel; refreshes itself every second while open.
    fn render_stats(&mut self, cx: &mut Context<Self>) -> impl IntoElement {
        let rows = self.player.read(cx).stats();
        if self.stats_tick.is_none() {
            self.stats_tick = Some(cx.spawn(async move |this, cx| {
                loop {
                    cx.background_executor()
                        .timer(Duration::from_millis(1000))
                        .await;
                    let open = this.update(cx, |this, cx| {
                        let open = this.player.read(cx).show_stats;
                        if open {
                            cx.notify();
                        } else {
                            this.stats_tick = None;
                        }
                        open
                    });
                    if !matches!(open, Ok(true)) {
                        break;
                    }
                }
            }));
        }
        let player = self.player.clone();
        div()
            .id("stats")
            .absolute()
            .top_3()
            .left_3()
            .max_w(px(470.))
            .p_3()
            .pr_8()
            .rounded_lg()
            .bg(hsla(0., 0., 0., 0.72))
            .text_xs()
            .text_color(white())
            .on_mouse_down(MouseButton::Left, |_, _, cx| cx.stop_propagation())
            .on_click(|_, _, cx| cx.stop_propagation())
            .child(
                div()
                    .id("stats-close")
                    .absolute()
                    .top_2()
                    .right_2()
                    .size_5()
                    .flex()
                    .items_center()
                    .justify_center()
                    .rounded_sm()
                    .cursor_pointer()
                    .hover(|s| s.bg(hsla(0., 0., 1., 0.15)))
                    .child(icon("x").size_4().text_color(white()))
                    .on_click(move |_, _, cx| {
                        cx.stop_propagation();
                        player.update(cx, |p, cx| {
                            p.show_stats = false;
                            cx.notify()
                        })
                    }),
            )
            .children(rows.into_iter().map(|(k, v)| {
                div()
                    .flex()
                    .gap_3()
                    .child(
                        div()
                            .w(px(130.))
                            .flex_none()
                            .text_right()
                            .font_weight(FontWeight::SEMIBOLD)
                            .child(k),
                    )
                    .child(div().flex_1().text_color(hsla(0., 0., 1., 0.85)).child(v))
            }))
            .with_animation(
                "stats-in",
                Animation::new(Duration::from_millis(160)).with_easing(ease_out_quint()),
                |d, t| d.opacity(t),
            )
    }

    fn render_menu(
        &mut self,
        menu: Menu,
        window: &Window,
        cx: &mut Context<Self>,
    ) -> impl IntoElement {
        let pl = self.player.read(cx);
        let area_h: f32 = self.area.get().size.height.into();
        let vh: f32 = window.viewport_size().height.into();
        let bound_h = if area_h > 40.0 { area_h } else { vh };
        let max_h = if menu == Menu::EqMixer {
            if self.pip {
                (bound_h - 60.0).clamp(180.0, 320.0)
            } else {
                (bound_h - 68.0).clamp(220.0, 540.0)
            }
        } else if self.pip {
            (bound_h - 68.0).clamp(110.0, 220.0)
        } else {
            (bound_h - 84.0).clamp(120.0, 380.0)
        };
        let panel_w = if menu == Menu::EqMixer {
            if self.pip { px(290.) } else { px(456.) }
        } else if self.pip {
            px(256.)
        } else {
            px(310.)
        };
        let bottom_off = if self.pip { px(50.) } else { px(64.) };
        let row = |id: SharedString,
                   icon_name: Option<&str>,
                   label: String,
                   value: Option<String>,
                   active: bool| {
            div()
                .id(id)
                .focusable()
                .tab_index(0)
                .role(Role::MenuItem)
                .aria_label(label.clone())
                .border_1()
                .border_color(transparent_black())
                .focus_visible(|s| s.bg(hsla(0., 0., 1., 0.14)).border_color(white()))
                .flex()
                .flex_none()
                .items_center()
                .gap_3()
                .px_4()
                .h_10()
                .w_full()
                .cursor_pointer()
                .text_sm()
                .text_color(white())
                .hover(|s| s.bg(hsla(0., 0., 1., 0.1)))
                .child(
                    div()
                        .w_5()
                        .when_some(icon_name.map(str::to_string), |d, n| {
                            d.child(icon(&n).size_5().text_color(white()))
                        })
                        .when(active && icon_name.is_none(), |d| {
                            d.child(icon("check").size_5().text_color(white()))
                        }),
                )
                .child(div().flex_1().min_w_0().truncate().child(label))
                .when_some(value, |d, v| {
                    d.child(div().text_color(hsla(0., 0., 1., 0.7)).child(v))
                        .child(icon("chevron-right").size_4().text_color(white()))
                })
        };
        let header = |title: &str, cx: &mut Context<Self>| {
            div()
                .id("menu-back")
                .focusable()
                .tab_index(0)
                .role(Role::Button)
                .aria_label(format!("Back from {title}"))
                .border_1()
                .border_color(transparent_black())
                .focus_visible(|s| s.bg(hsla(0., 0., 1., 0.14)).border_color(white()))
                .flex()
                .flex_none()
                .items_center()
                .gap_2()
                .px_3()
                .h_10()
                .border_b_1()
                .border_color(hsla(0., 0., 1., 0.2))
                .cursor_pointer()
                .text_sm()
                .font_weight(FontWeight::SEMIBOLD)
                .text_color(white())
                .child(icon("chevron-left").size_5().text_color(white()))
                .child(title.to_string())
                .on_click(cx.listener(|this, _, _, cx| {
                    this.menu = Some(Menu::Main);
                    cx.notify();
                }))
        };
        let mut panel = div()
            .id("player-menu")
            .role(Role::Menu)
            .flex()
            .flex_col()
            .w(panel_w)
            .max_h(px(max_h))
            .overflow_y_scroll()
            .py_2()
            .rounded_xl()
            .bg(hsla(0., 0., 0.11, 0.94))
            .border_1()
            .border_color(hsla(0., 0., 1., 0.14))
            .on_mouse_down(MouseButton::Left, |_, _, cx| cx.stop_propagation())
            .on_click(|_, _, cx| cx.stop_propagation())
            .on_key_down(cx.listener(|this, ev: &KeyDownEvent, window, cx| {
                match ev.keystroke.key.as_str() {
                    "down" => {
                        window.focus_next(cx);
                        cx.stop_propagation();
                    }
                    "up" => {
                        window.focus_prev(cx);
                        cx.stop_propagation();
                    }
                    "left" | "backspace" if this.menu != Some(Menu::Main) => {
                        this.menu = Some(if this.menu == Some(Menu::EqMixer) {
                            Menu::Sound
                        } else {
                            Menu::Main
                        });
                        cx.notify();
                        cx.stop_propagation();
                    }
                    "escape" => {
                        this.close_menu(cx);
                        cx.stop_propagation();
                    }
                    _ => {}
                }
            }))
            // any press outside the menu closes it, anywhere in the window
            .on_mouse_down_out(cx.listener(|this, _, _, cx| {
                this.close_menu(cx);
            }));
        match menu {
            Menu::Main => {
                let st = store::settings_snapshot();
                let q = if pl.audio_only {
                    "Audio only".to_string()
                } else {
                    let h = pl.current_height();
                    if pl.quality == 0 && h > 0 {
                        format!("{} ({}p)", crate::i18n::t("player.quality_auto"), h)
                    } else if pl.quality == 0 {
                        crate::i18n::t("player.quality_auto").to_string()
                    } else {
                        format!("{}p", if h > 0 { h } else { pl.quality })
                    }
                };
                let caption = pl
                    .caption
                    .and_then(|i| pl.streams.as_ref()?.captions.get(i))
                    .map(|c| c.name.clone())
                    .unwrap_or_else(|| "Off".into());
                let is_local = pl.local_file.is_some();
                let audio_tracks = pl.audio_tracks();
                let audio_only = pl.audio_only
                    || (pl.frame.is_none()
                        && pl.local_file.as_deref().is_some_and(|p| {
                            crate::ui::pages::downloads::is_audio_ext(std::path::Path::new(p))
                        }));
                let speed = pl.speed;
                let source = pl.streams.as_ref().map(|s| s.source).unwrap_or("");
                let eq_active = st.audio_preset != "flat"
                    && (st.audio_preset != "custom"
                        || super::controller::custom_eq_has_effect(&st));
                let sound_val = if eq_active {
                    let base = super::controller::audio_preset_label(&st.audio_preset);
                    if st.audio_boost_mb > 0 {
                        format!("{base} +{}dB", st.audio_boost_mb / 100)
                    } else {
                        base.to_string()
                    }
                } else if st.audio_boost_mb > 0 {
                    format!("+{} dB", st.audio_boost_mb / 100)
                } else if st.stable_volume {
                    "Stable".into()
                } else {
                    "Standard".into()
                };
                let pic_val = if pl.picture_modified() {
                    "Tuned".into()
                } else {
                    super::controller::ASPECT_MODES
                        .iter()
                        .find(|(k, _)| *k == st.video_aspect)
                        .map(|(_, l)| *l)
                        .unwrap_or("Fit")
                        .to_string()
                };
                let ab_loop_full = pl.ab_loop;
                let ab_val = match ab_loop_full {
                    Some(ab) if ab.b.is_some() => "A–B".to_string(),
                    Some(_) => "A set".to_string(),
                    None => "Off".to_string(),
                };
                let sleep_val = pl.sleep_remaining_label().unwrap_or_else(|| "Off".into());
                panel = panel
                    .child(
                        row(
                            "m-q".into(),
                            Some("sliders-horizontal"),
                            crate::i18n::t("player.quality").into(),
                            Some(q),
                            false,
                        )
                        .on_click(cx.listener(|t, _, _, cx| {
                            t.menu = Some(Menu::Quality);
                            cx.notify()
                        })),
                    )
                    .child(
                        row(
                            "m-s".into(),
                            Some("gauge"),
                            crate::i18n::t("player.speed").into(),
                            Some(speed_label(speed)),
                            false,
                        )
                        .on_click(cx.listener(|t, _, _, cx| {
                            t.menu = Some(Menu::Speed);
                            cx.notify()
                        })),
                    )
                    .child(
                        row(
                            "m-c".into(),
                            Some("captions"),
                            crate::i18n::t("player.captions").into(),
                            Some(caption),
                            false,
                        )
                        .on_click(cx.listener(|t, _, _, cx| {
                            t.menu = Some(Menu::Captions);
                            cx.notify()
                        })),
                    )
                    .when(audio_tracks.len() > 1, |d| {
                        let cur = pl.audio_track.clone().unwrap_or_else(|| "Default".into());
                        d.child(
                            row(
                                "m-a".into(),
                                Some("languages"),
                                crate::i18n::t("player.audio_track").into(),
                                Some(cur),
                                false,
                            )
                            .on_click(cx.listener(|t, _, _, cx| {
                                t.menu = Some(Menu::Audio);
                                cx.notify()
                            })),
                        )
                    })
                    .child(
                        row(
                            "m-snd".into(),
                            Some("audio-lines"),
                            crate::i18n::t("player.sound_eq").into(),
                            Some(sound_val),
                            false,
                        )
                        .on_click(cx.listener(|t, _, _, cx| {
                            t.menu = Some(Menu::Sound);
                            cx.notify()
                        })),
                    )
                    .child(
                        row(
                            "m-pic".into(),
                            Some("crop"),
                            crate::i18n::t("player.picture").into(),
                            Some(pic_val),
                            false,
                        )
                        .on_click(cx.listener(|t, _, _, cx| {
                            t.menu = Some(Menu::Picture);
                            cx.notify()
                        })),
                    )
                    .child(
                        row(
                            "m-ab".into(),
                            Some("repeat-1"),
                            crate::i18n::t("player.ab_loop").into(),
                            Some(ab_val),
                            false,
                        )
                        .on_click(cx.listener(|t, _, _, cx| {
                            t.player.update(cx, |p, cx| p.cycle_ab_loop(cx));
                        })),
                    )
                    .when_some(ab_loop_full.filter(|ab| ab.b.is_some()), |d, ab| {
                        let a = ab.a;
                        let b = ab.b.unwrap_or(ab.a);
                        let range = format!(
                            "{}–{}",
                            format_duration(a as u64),
                            format_duration(b as u64)
                        );
                        d.child(
                            row(
                                "m-ab-clip".into(),
                                Some("scissors"),
                                crate::i18n::t("player.export_clip").into(),
                                Some(range.clone()),
                                false,
                            )
                            .on_click(cx.listener(
                                move |t, _, _, cx| {
                                    t.menu = None;
                                    if let Some(video) = t.player.read(cx).video.clone() {
                                        crate::downloads::start_clip(video, a, b, None, cx);
                                        t.player.update(cx, |p, cx| {
                                            p.show_osd(
                                                "scissors",
                                                crate::i18n::t("player.export_clip"),
                                                cx,
                                            )
                                        });
                                    }
                                    cx.notify();
                                },
                            )),
                        )
                        .child(
                            row(
                                "m-ab-clip-audio".into(),
                                Some("headphones"),
                                crate::i18n::t("player.export_clip_audio").into(),
                                Some(range),
                                false,
                            )
                            .on_click(cx.listener(
                                move |t, _, _, cx| {
                                    t.menu = None;
                                    if let Some(video) = t.player.read(cx).video.clone() {
                                        crate::downloads::start_clip(
                                            video,
                                            a,
                                            b,
                                            Some("audio".into()),
                                            cx,
                                        );
                                        t.player.update(cx, |p, cx| {
                                            p.show_osd(
                                                "headphones",
                                                crate::i18n::t("player.export_clip_audio"),
                                                cx,
                                            )
                                        });
                                    }
                                    cx.notify();
                                },
                            )),
                        )
                    })
                    .when(ab_loop_full.is_some(), |d| {
                        d.child(
                            row(
                                "m-ab-clear".into(),
                                Some("x"),
                                crate::i18n::t("player.clear_ab").into(),
                                None,
                                false,
                            )
                            .on_click(cx.listener(|t, _, _, cx| {
                                t.menu = None;
                                t.player.update(cx, |p, cx| p.clear_ab_loop(cx));
                                cx.notify();
                            })),
                        )
                    })
                    .child(
                        row(
                            "m-slp".into(),
                            Some("timer"),
                            crate::i18n::t("player.sleep").into(),
                            Some(sleep_val),
                            false,
                        )
                        .on_click(cx.listener(|t, _, _, cx| {
                            t.menu = Some(Menu::Sleep);
                            cx.notify()
                        })),
                    )
                    .when(!is_local, |d| {
                        d.child(
                            row(
                                "m-ao".into(),
                                Some("headphones"),
                                crate::i18n::t("player.audio_only").into(),
                                Some(if audio_only {
                                    "On".into()
                                } else {
                                    "Off".into()
                                }),
                                false,
                            )
                            .on_click(cx.listener(
                                move |t, _, _, cx| {
                                    t.player
                                        .update(cx, |p, cx| p.set_audio_only(!audio_only, cx))
                                },
                            )),
                        )
                    })
                    .child({
                        let ambient = store::settings_snapshot().ambient_mode;
                        row(
                            "m-amb".into(),
                            Some("sun"),
                            crate::i18n::t("player.ambient").into(),
                            Some(if ambient { "On".into() } else { "Off".into() }),
                            false,
                        )
                        .on_click(cx.listener(move |t, _, _, cx| {
                            store::update_settings(|s| s.ambient_mode = !ambient);
                            t.player.update(cx, |p, cx| {
                                if ambient {
                                    p.ambient = None;
                                }
                                cx.notify()
                            });
                            crate::ui::app::refresh_all_pages(cx);
                        }))
                    })
                    .when(!pl.annotations.is_empty(), |d| {
                        let on = store::settings_snapshot().annotations;
                        d.child(
                            row(
                                "m-ann".into(),
                                Some("message-square"),
                                crate::i18n::t("player.annotations").into(),
                                Some(if on { "On".into() } else { "Off".into() }),
                                false,
                            )
                            .on_click(cx.listener(
                                move |_, _, _, cx| {
                                    store::update_settings(|s| s.annotations = !on);
                                    cx.notify();
                                },
                            )),
                        )
                    })
                    .child({
                        let rep = pl.repeat_mode;
                        let rep_icon = if rep == crate::player::controller::RepeatMode::One {
                            "repeat-1"
                        } else {
                            "repeat"
                        };
                        row(
                            "m-l".into(),
                            Some(rep_icon),
                            crate::i18n::t("player.loop").into(),
                            Some(rep.label().into()),
                            false,
                        )
                        .on_click(cx.listener(|t, _, _, cx| {
                            t.player.update(cx, |p, cx| p.cycle_repeat_mode(cx))
                        }))
                    })
                    .child(
                        row(
                            "m-stats".into(),
                            Some("activity"),
                            crate::i18n::t("player.stats").into(),
                            None,
                            false,
                        )
                        .on_click(cx.listener(|t, _, _, cx| {
                            t.menu = None;
                            t.player.update(cx, |p, cx| {
                                p.show_stats = !p.show_stats;
                                cx.notify()
                            })
                        })),
                    )
                    .child(
                        row(
                            "m-shot".into(),
                            Some("camera"),
                            crate::i18n::t("player.screenshot").into(),
                            None,
                            false,
                        )
                        .on_click(cx.listener(|t, _, _, cx| {
                            t.menu = None;
                            t.player.update(cx, |p, cx| p.screenshot(cx))
                        })),
                    )
                    .child(
                        row(
                            "m-ext".into(),
                            Some("external-link"),
                            crate::i18n::t("player.external").into(),
                            None,
                            false,
                        )
                        .on_click(cx.listener(|t, _, _, cx| {
                            t.menu = None;
                            let (id, time) = {
                                let p = t.player.read(cx);
                                (p.video.as_ref().map(|v| v.id.clone()), p.time)
                            };
                            if let Some(id) = id {
                                t.player.update(cx, |p, _| p.set_paused(true));
                                crate::downloads::open_external_at(&id, time, cx);
                            }
                        })),
                    )
                    .child(
                        div()
                            .px_4()
                            .pt_1()
                            .text_xs()
                            .text_color(hsla(0., 0., 1., 0.5))
                            .child(format!("Source: {source} • libmpv")),
                    );
            }
            Menu::Quality => {
                let cur = pl.quality;
                let h = pl.current_height();
                let quals = pl.available_qualities();
                panel = panel.child(header("Quality", cx));
                let auto_label = if cur == 0 && h > 0 {
                    format!("{} ({}p)", crate::i18n::t("player.quality_auto"), h)
                } else {
                    crate::i18n::t("player.quality_auto").to_string()
                };
                panel = panel.child(
                    row(SharedString::from("q-0"), None, auto_label, None, cur == 0).on_click(
                        cx.listener(|t, _, _, cx| {
                            t.menu = None;
                            t.player.update(cx, |p, cx| p.set_quality(0, cx));
                        }),
                    ),
                );
                for q in quals {
                    panel = panel.child(
                        row(
                            SharedString::from(format!("q-{q}")),
                            None,
                            format!(
                                "{q}p{}",
                                if q >= 2160 {
                                    " 4K"
                                } else if q >= 720 {
                                    " HD"
                                } else {
                                    ""
                                }
                            ),
                            None,
                            q == cur,
                        )
                        .on_click(cx.listener(move |t, _, _, cx| {
                            t.menu = None;
                            // set_quality keeps it as the default only when "Remember last quality" is on
                            t.player.update(cx, |p, cx| p.set_quality(q, cx));
                        })),
                    );
                }
            }
            Menu::Speed => {
                let cur = pl.speed;
                panel = panel.child(header("Playback speed", cx));
                for s in [0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0, 2.5, 3.0, 4.0] {
                    panel = panel.child(
                        row(
                            SharedString::from(format!("s-{s}")),
                            None,
                            speed_label(s),
                            None,
                            (cur - s).abs() < 0.001,
                        )
                        .on_click(cx.listener(move |t, _, _, cx| {
                            t.menu = None;
                            t.player.update(cx, |p, cx| {
                                p.set_speed(s);
                                cx.notify()
                            });
                        })),
                    );
                }
                panel = panel.child(
                    div()
                        .flex()
                        .items_center()
                        .justify_center()
                        .gap_3()
                        .py_2()
                        .child(
                            div()
                                .id("s-dec")
                                .px_3()
                                .py_1()
                                .rounded_md()
                                .bg(hsla(0., 0., 1., 0.15))
                                .cursor_pointer()
                                .text_color(white())
                                .child("− 0.05")
                                .on_click(cx.listener(|t, _, _, cx| {
                                    t.player.update(cx, |p, cx| {
                                        let s = p.speed;
                                        p.set_speed(s - 0.05);
                                        cx.notify()
                                    })
                                })),
                        )
                        .child(
                            div()
                                .text_color(white())
                                .text_sm()
                                .child(format!("{:.2}x", cur)),
                        )
                        .child(
                            div()
                                .id("s-inc")
                                .px_3()
                                .py_1()
                                .rounded_md()
                                .bg(hsla(0., 0., 1., 0.15))
                                .cursor_pointer()
                                .text_color(white())
                                .child("+ 0.05")
                                .on_click(cx.listener(|t, _, _, cx| {
                                    t.player.update(cx, |p, cx| {
                                        let s = p.speed;
                                        p.set_speed(s + 0.05);
                                        cx.notify()
                                    })
                                })),
                        ),
                );
            }
            Menu::Captions => {
                let cur = pl.caption;
                let sec = pl.secondary_caption;
                let sub_delay = pl.sub_delay;
                let tracks = pl
                    .streams
                    .as_ref()
                    .map(|s| s.captions.clone())
                    .unwrap_or_default();
                panel = panel
                    .child(header("Subtitles/CC", cx))
                    .child(
                        div()
                            .flex()
                            .flex_none()
                            .items_center()
                            .justify_between()
                            .px_4()
                            .py_1p5()
                            .border_b_1()
                            .border_color(hsla(0., 0., 1., 0.14))
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(hsla(0., 0., 1., 0.7))
                                    .child("Timing"),
                            )
                            .child(
                                div()
                                    .flex()
                                    .items_center()
                                    .gap_1p5()
                                    .child(
                                        div()
                                            .id("sub-d-dec")
                                            .px_2()
                                            .py_0p5()
                                            .rounded_md()
                                            .bg(hsla(0., 0., 1., 0.12))
                                            .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                            .cursor_pointer()
                                            .text_xs()
                                            .text_color(white())
                                            .child("−0.25s")
                                            .on_click(cx.listener(|t, _, _, cx| {
                                                t.player.update(cx, |p, cx| {
                                                    p.adjust_sub_delay(-0.25, cx)
                                                })
                                            })),
                                    )
                                    .child(
                                        div()
                                            .id("sub-d-rst")
                                            .px_1p5()
                                            .py_0p5()
                                            .rounded_md()
                                            .cursor_pointer()
                                            .hover(|s| s.bg(hsla(0., 0., 1., 0.12)))
                                            .text_xs()
                                            .text_color(white())
                                            .child(format!("{sub_delay:+.2}s"))
                                            .on_click(cx.listener(|t, _, _, cx| {
                                                t.player.update(cx, |p, cx| p.reset_sub_delay(cx))
                                            })),
                                    )
                                    .child(
                                        div()
                                            .id("sub-d-inc")
                                            .px_2()
                                            .py_0p5()
                                            .rounded_md()
                                            .bg(hsla(0., 0., 1., 0.12))
                                            .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                            .cursor_pointer()
                                            .text_xs()
                                            .text_color(white())
                                            .child("+0.25s")
                                            .on_click(cx.listener(|t, _, _, cx| {
                                                t.player.update(cx, |p, cx| {
                                                    p.adjust_sub_delay(0.25, cx)
                                                })
                                            })),
                                    ),
                            ),
                    )
                    .child(
                        row("cap-off".into(), None, "Off".into(), None, cur.is_none()).on_click(
                            cx.listener(|t, _, _, cx| {
                                t.menu = None;
                                t.player.update(cx, |p, cx| p.set_caption(None, cx));
                            }),
                        ),
                    );
                for (i, c) in tracks.iter().enumerate() {
                    panel = panel.child(
                        row(
                            SharedString::from(format!("cap-{i}")),
                            None,
                            format!(
                                "{}{}",
                                c.name,
                                if c.auto && !c.name.contains("auto") {
                                    " (auto-generated)"
                                } else {
                                    ""
                                }
                            ),
                            None,
                            cur == Some(i),
                        )
                        .on_click(cx.listener(move |t, _, _, cx| {
                            t.menu = None;
                            t.player.update(cx, |p, cx| p.set_caption(Some(i), cx));
                        })),
                    );
                }
                panel = panel.child(
                    row(
                        "cap-local".into(),
                        Some("upload"),
                        crate::i18n::t("player.load_sub").into(),
                        None,
                        false,
                    )
                    .on_click(cx.listener(|t, _, _, cx| {
                        t.menu = None;
                        let pl = t.player.clone();
                        let rx = cx.prompt_for_paths(PathPromptOptions {
                            files: true,
                            directories: false,
                            multiple: false,
                            prompt: Some("Load local subtitle (.srt, .vtt, .ass)".into()),
                        });
                        cx.spawn(async move |_, cx| {
                            if let Ok(Ok(Some(paths))) = rx.await
                                && let Some(path) = paths.into_iter().next()
                            {
                                cx.update(|cx| {
                                    pl.update(cx, |p, cx| p.load_local_subtitle(&path, cx));
                                });
                            }
                        })
                        .detach();
                        cx.notify();
                    })),
                );
                if cur.is_some() && tracks.len() > 1 {
                    panel = panel
                        .child(
                            div()
                                .px_4()
                                .pt_2()
                                .pb_1()
                                .border_t_1()
                                .border_color(hsla(0., 0., 1., 0.14))
                                .text_xs()
                                .text_color(hsla(0., 0., 1., 0.55))
                                .child("Secondary subtitle (Dual CC)"),
                        )
                        .child(
                            row(
                                "sec-cap-off".into(),
                                None,
                                "Off".into(),
                                None,
                                sec.is_none(),
                            )
                            .on_click(cx.listener(|t, _, _, cx| {
                                t.player
                                    .update(cx, |p, cx| p.set_secondary_caption(None, cx));
                            })),
                        );
                    for (i, c) in tracks.iter().enumerate() {
                        if cur == Some(i) {
                            continue;
                        }
                        panel = panel.child(
                            row(
                                SharedString::from(format!("sec-cap-{i}")),
                                None,
                                c.name.clone(),
                                None,
                                sec == Some(i),
                            )
                            .on_click(cx.listener(
                                move |t, _, _, cx| {
                                    t.player
                                        .update(cx, |p, cx| p.set_secondary_caption(Some(i), cx));
                                },
                            )),
                        );
                    }
                }
            }
            Menu::Audio => {
                let cur = pl.audio_track.clone();
                let tracks = pl.audio_tracks();
                panel = panel.child(header("Audio track", cx)).child(
                    row(
                        "at-default".into(),
                        None,
                        "Default".into(),
                        None,
                        cur.is_none(),
                    )
                    .on_click(cx.listener(|this, _, _, cx| {
                        this.menu = None;
                        this.player.update(cx, |p, cx| p.set_audio_track(None, cx));
                    })),
                );
                for (i, t) in tracks.into_iter().enumerate() {
                    let active = cur.as_deref() == Some(t.as_str());
                    let t2 = t.clone();
                    panel = panel.child(
                        row(SharedString::from(format!("at-{i}")), None, t, None, active).on_click(
                            cx.listener(move |this, _, _, cx| {
                                this.menu = None;
                                let t3 = t2.clone();
                                this.player
                                    .update(cx, |p, cx| p.set_audio_track(Some(t3), cx));
                            }),
                        ),
                    );
                }
            }
            Menu::Sound => {
                let st = store::settings_snapshot();
                let vol = pl.volume;
                let audio_delay_ms = (pl.audio_delay * 1000.0).round();
                let stable = st.stable_volume;
                let pitch = st.pitch_correction;
                let comp = st.audio_compressor;
                let sil = st.audio_silence_skip;
                let audio_devs = pl.audio_devices();
                let cur_dev = pl.current_audio_device();
                panel = panel
                    .child(header("Sound & EQ", cx))
                    .child(
                        row(
                            "snd-stable".into(),
                            Some("audio-waveform"),
                            "Stable volume".into(),
                            Some(if stable { "On".into() } else { "Off".into() }),
                            false,
                        )
                        .on_click(cx.listener(move |t, _, _, cx| {
                            store::update_settings(|s| s.stable_volume = !stable);
                            t.player.update(cx, |p, cx| {
                                p.apply_settings(cx);
                                p.show_osd(
                                    "audio-waveform",
                                    if !stable {
                                        "Stable volume on"
                                    } else {
                                        "Stable volume off"
                                    },
                                    cx,
                                );
                            });
                        })),
                    )
                    .child(
                        row(
                            "snd-comp".into(),
                            Some("audio-waveform"),
                            crate::i18n::t("player.compressor").into(),
                            Some(if comp { "On".into() } else { "Off".into() }),
                            false,
                        )
                        .on_click(cx.listener(move |t, _, _, cx| {
                            store::update_settings(|s| s.audio_compressor = !comp);
                            t.player.update(cx, |p, cx| {
                                p.apply_settings(cx);
                                p.show_osd(
                                    "audio-waveform",
                                    crate::i18n::t("player.compressor"),
                                    cx,
                                );
                            });
                        })),
                    )
                    .child(
                        row(
                            "snd-sil".into(),
                            Some("zap"),
                            crate::i18n::t("player.silence_skip").into(),
                            Some(if sil { "On".into() } else { "Off".into() }),
                            false,
                        )
                        .on_click(cx.listener(move |t, _, _, cx| {
                            store::update_settings(|s| s.audio_silence_skip = !sil);
                            t.player.update(cx, |p, cx| {
                                p.apply_settings(cx);
                                p.show_osd("zap", crate::i18n::t("player.silence_skip"), cx);
                            });
                        })),
                    )
                    .child(
                        row(
                            "snd-pitch".into(),
                            Some("music"),
                            "Keep original pitch".into(),
                            Some(if pitch { "On".into() } else { "Off".into() }),
                            false,
                        )
                        .on_click(cx.listener(move |t, _, _, cx| {
                            store::update_settings(|s| s.pitch_correction = !pitch);
                            t.player.update(cx, |p, cx| p.apply_settings(cx));
                        })),
                    )
                    .child({
                        let mono = st.audio_mono;
                        row(
                            "snd-mono".into(),
                            Some("headphones"),
                            crate::i18n::t("player.mono").into(),
                            Some(if mono { "On".into() } else { "Off".into() }),
                            false,
                        )
                        .on_click(cx.listener(move |t, _, _, cx| {
                            store::update_settings(|s| s.audio_mono = !mono);
                            t.player.update(cx, |p, cx| p.apply_settings(cx));
                        }))
                    })
                    .child({
                        let bal = st.audio_balance;
                        div()
                            .flex()
                            .items_center()
                            .justify_between()
                            .px_4()
                            .py_2()
                            .border_t_1()
                            .border_color(hsla(0., 0., 1., 0.14))
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(hsla(0., 0., 1., 0.7))
                                    .child(crate::i18n::t("player.balance")),
                            )
                            .child(
                                div().flex().items_center().gap_1().children(
                                    [(-0.6f32, "L"), (0.0f32, "C"), (0.6f32, "R")]
                                        .into_iter()
                                        .map(|(val, lbl)| {
                                            let active = (bal - val).abs() < 0.05;
                                            div()
                                                .id(SharedString::from(format!("bal-{lbl}")))
                                                .px_2()
                                                .py_0p5()
                                                .rounded_md()
                                                .bg(if active {
                                                    hsla(0., 0., 1., 0.3)
                                                } else {
                                                    hsla(0., 0., 1., 0.12)
                                                })
                                                .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                                .cursor_pointer()
                                                .text_xs()
                                                .text_color(white())
                                                .child(lbl)
                                                .on_click(cx.listener(move |t, _, _, cx| {
                                                    store::update_settings(|s| {
                                                        s.audio_mono = false;
                                                        s.audio_balance = val;
                                                    });
                                                    t.player
                                                        .update(cx, |p, cx| p.apply_settings(cx));
                                                }))
                                        }),
                                ),
                            )
                    })
                    .child({
                        let boost = st.audio_boost_mb;
                        div()
                            .flex()
                            .items_center()
                            .justify_between()
                            .px_4()
                            .py_2()
                            .border_t_1()
                            .border_color(hsla(0., 0., 1., 0.14))
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(hsla(0., 0., 1., 0.7))
                                    .child("Audio boost"),
                            )
                            .child(
                                div().flex().items_center().gap_1().children(
                                    [(0i32, "0dB"), (300, "+3"), (600, "+6"), (1000, "+10")]
                                        .into_iter()
                                        .map(|(val, lbl)| {
                                            let active = (boost - val).abs() < 50;
                                            div()
                                                .id(SharedString::from(format!("boost-{val}")))
                                                .px_2()
                                                .py_0p5()
                                                .rounded_md()
                                                .bg(if active {
                                                    hsla(0., 0., 1., 0.3)
                                                } else {
                                                    hsla(0., 0., 1., 0.12)
                                                })
                                                .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                                .cursor_pointer()
                                                .text_xs()
                                                .text_color(white())
                                                .child(lbl)
                                                .on_click(cx.listener(move |t, _, _, cx| {
                                                    store::update_settings(|s| {
                                                        s.audio_boost_mb = val
                                                    });
                                                    t.player.update(cx, |p, cx| {
                                                        p.apply_settings(cx);
                                                        let msg = if val > 0 {
                                                            format!(
                                                                "Audio boost: +{} dB",
                                                                val / 100
                                                            )
                                                        } else {
                                                            "Audio boost off".into()
                                                        };
                                                        p.show_osd("volume-2", msg, cx);
                                                    });
                                                }))
                                        }),
                                ),
                            )
                    })
                    .child(
                        div()
                            .px_4()
                            .pt_2()
                            .pb_1()
                            .text_xs()
                            .text_color(hsla(0., 0., 1., 0.55))
                            .child(crate::i18n::t("mobile.karaoke_mode")),
                    )
                    .child(
                        div()
                            .px_4()
                            .pb_2()
                            .flex()
                            .flex_wrap()
                            .gap_1()
                            .children(wetube_core::store::KARAOKE_MODES.iter().map(|km| {
                                let active = st.karaoke_mode == *km;
                                let km_s = (*km).to_string();
                                let km_lbl = super::controller::karaoke_mode_label(km);
                                div()
                                    .id(SharedString::from(format!("snd-kar-{km}")))
                                    .px_2p5()
                                    .py_1()
                                    .rounded_md()
                                    .bg(if active {
                                        white()
                                    } else {
                                        hsla(0., 0., 1., 0.12)
                                    })
                                    .text_xs()
                                    .font_weight(FontWeight::MEDIUM)
                                    .text_color(if active { black() } else { white() })
                                    .cursor_pointer()
                                    .child(km_lbl.clone())
                                    .on_click(cx.listener(move |t, _, _, cx| {
                                        let m = km_s.clone();
                                        let lbl = km_lbl.clone();
                                        store::update_settings(|s| s.karaoke_mode = m);
                                        t.player.update(cx, |p, cx| {
                                            p.apply_audio_filters();
                                            p.show_osd("mic", format!("Karaoke: {lbl}"), cx);
                                        });
                                        cx.notify();
                                    }))
                            })),
                    )
                    .child(
                        div()
                            .px_4()
                            .pt_2()
                            .pb_1()
                            .border_t_1()
                            .border_color(hsla(0., 0., 1., 0.14))
                            .text_xs()
                            .text_color(hsla(0., 0., 1., 0.55))
                            .child("Audio preset"),
                    );
                for (key, _) in super::controller::AUDIO_PRESETS {
                    let active = st.audio_preset == *key;
                    let key_s = (*key).to_string();
                    let label_s = super::controller::audio_preset_label(key).to_string();
                    let is_custom = *key == "custom";
                    panel = panel.child(
                        row(
                            SharedString::from(format!("eq-{key}")),
                            None,
                            label_s.clone(),
                            if is_custom {
                                Some(crate::i18n::t("mobile.eq_mixer_title").into())
                            } else {
                                None
                            },
                            active,
                        )
                        .on_click(cx.listener(move |t, _, _, cx| {
                            let k = key_s.clone();
                            store::update_settings(|s| s.audio_preset = k);
                            t.player.update(cx, |p, cx| {
                                p.apply_audio_filters();
                                p.show_osd("audio-lines", format!("EQ: {label_s}"), cx);
                            });
                            if is_custom {
                                t.menu = Some(Menu::EqMixer);
                            }
                            cx.notify();
                        })),
                    );
                }
                if audio_devs.len() > 1 {
                    panel = panel.child(
                        div()
                            .px_4()
                            .pt_2()
                            .pb_1()
                            .border_t_1()
                            .border_color(hsla(0., 0., 1., 0.14))
                            .text_xs()
                            .text_color(hsla(0., 0., 1., 0.55))
                            .child(crate::i18n::t("player.output_device")),
                    );
                    for (idx, (name, desc)) in audio_devs.into_iter().take(6).enumerate() {
                        let active = cur_dev == name;
                        panel = panel.child(
                            row(
                                SharedString::from(format!("adev-{idx}")),
                                None,
                                desc.clone(),
                                None,
                                active,
                            )
                            .on_click(cx.listener(
                                move |t, _, _, cx| {
                                    let n = name.clone();
                                    let d = desc.clone();
                                    t.player.update(cx, |p, cx| p.set_audio_device(&n, &d, cx));
                                },
                            )),
                        );
                    }
                }
                panel = panel
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .justify_between()
                            .px_4()
                            .py_2()
                            .border_t_1()
                            .border_color(hsla(0., 0., 1., 0.14))
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(hsla(0., 0., 1., 0.7))
                                    .child("Audio sync"),
                            )
                            .child(
                                div()
                                    .flex()
                                    .items_center()
                                    .gap_1p5()
                                    .child(
                                        div()
                                            .id("ad-dec")
                                            .px_2()
                                            .py_0p5()
                                            .rounded_md()
                                            .bg(hsla(0., 0., 1., 0.12))
                                            .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                            .cursor_pointer()
                                            .text_xs()
                                            .text_color(white())
                                            .child("−50ms")
                                            .on_click(cx.listener(|t, _, _, cx| {
                                                t.player.update(cx, |p, cx| {
                                                    p.adjust_audio_delay(-0.05, cx)
                                                })
                                            })),
                                    )
                                    .child(
                                        div()
                                            .id("ad-rst")
                                            .px_1p5()
                                            .py_0p5()
                                            .rounded_md()
                                            .cursor_pointer()
                                            .hover(|s| s.bg(hsla(0., 0., 1., 0.12)))
                                            .text_xs()
                                            .text_color(white())
                                            .child(format!("{audio_delay_ms:+.0}ms"))
                                            .on_click(cx.listener(|t, _, _, cx| {
                                                t.player.update(cx, |p, cx| p.reset_audio_delay(cx))
                                            })),
                                    )
                                    .child(
                                        div()
                                            .id("ad-inc")
                                            .px_2()
                                            .py_0p5()
                                            .rounded_md()
                                            .bg(hsla(0., 0., 1., 0.12))
                                            .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                            .cursor_pointer()
                                            .text_xs()
                                            .text_color(white())
                                            .child("+50ms")
                                            .on_click(cx.listener(|t, _, _, cx| {
                                                t.player.update(cx, |p, cx| {
                                                    p.adjust_audio_delay(0.05, cx)
                                                })
                                            })),
                                    ),
                            ),
                    )
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .justify_between()
                            .px_4()
                            .py_2()
                            .border_t_1()
                            .border_color(hsla(0., 0., 1., 0.14))
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(hsla(0., 0., 1., 0.7))
                                    .child(format!("Volume {:.0}%", vol)),
                            )
                            .child(div().flex().gap_1().children(
                                [100.0f64, 125.0, 150.0].into_iter().map(|v| {
                                    let active = (vol - v).abs() < 2.0;
                                    div()
                                        .id(SharedString::from(format!("vb-{v:.0}")))
                                        .px_2()
                                        .py_0p5()
                                        .rounded_md()
                                        .cursor_pointer()
                                        .text_xs()
                                        .bg(if active {
                                            hsla(0., 0., 1., 0.25)
                                        } else {
                                            hsla(0., 0., 1., 0.1)
                                        })
                                        .text_color(white())
                                        .child(format!("{v:.0}%"))
                                        .on_click(cx.listener(move |t, _, _, cx| {
                                            t.player.update(cx, |p, cx| {
                                                p.set_volume(v);
                                                p.show_osd(
                                                    "volume-2",
                                                    format!("Volume {v:.0}%"),
                                                    cx,
                                                );
                                            });
                                        }))
                                }),
                            )),
                    );
            }
            Menu::EqMixer => {
                let st = store::settings_snapshot();
                let palette = pal(cx);
                let accent = palette.accent;
                let on_accent = palette.on_accent;
                let pip = self.pip;
                let bands = self.drag_eq_bands.as_ref().cloned().unwrap_or_else(|| {
                    if st.eq_custom_bands.len() == wetube_core::store::EQ_BAND_COUNT {
                        st.eq_custom_bands.clone()
                    } else {
                        vec![0.0; wetube_core::store::EQ_BAND_COUNT]
                    }
                });
                let chip_btn = |id: SharedString, label: String, active: bool| {
                    div()
                        .id(id)
                        .focusable()
                        .tab_index(0)
                        .role(Role::Button)
                        .aria_label(label.clone())
                        .px_2()
                        .py_0p5()
                        .rounded_md()
                        .border_1()
                        .border_color(if active { accent } else { transparent_black() })
                        .focus_visible(|s| s.border_color(white()))
                        .bg(if active {
                            accent
                        } else {
                            hsla(0., 0., 1., 0.12)
                        })
                        .hover(move |s| {
                            if active {
                                s.opacity(0.9)
                            } else {
                                s.bg(hsla(0., 0., 1., 0.22))
                            }
                        })
                        .cursor_pointer()
                        .text_xs()
                        .font_weight(if active {
                            FontWeight::SEMIBOLD
                        } else {
                            FontWeight::NORMAL
                        })
                        .text_color(if active { on_accent } else { white() })
                        .child(label)
                };
                let fmt_signed = |val: f32, suffix: &str| -> String {
                    if val.abs() < 0.05 {
                        format!("0{suffix}")
                    } else if (val - val.round()).abs() < 0.05 {
                        format!("{:+.0}{suffix}", val)
                    } else {
                        format!("{:+.1}{suffix}", val)
                    }
                };
                let label_w = if pip { px(78.) } else { px(110.) };
                let val_w = if pip { px(44.) } else { px(54.) };
                let tone_row =
                    |id_prefix: &'static str,
                     label: String,
                     val: f32,
                     min_v: f32,
                     max_v: f32,
                     step: f32,
                     suffix: &'static str,
                     on_set: fn(&mut store::Settings, f32)| {
                        let is_bipolar = min_v < 0.0 && max_v > 0.0;
                        let lbl_txt = fmt_signed(val, suffix);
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
                            .flex_none()
                            .items_center()
                            .gap_2()
                            .px_3()
                            .py_1()
                            .child(
                                div()
                                    .w(label_w)
                                    .text_xs()
                                    .text_color(hsla(0., 0., 1., 0.8))
                                    .truncate()
                                    .child(label),
                            )
                            .child(
                                div()
                                    .id(SharedString::from(format!("{id_prefix}-dec")))
                                    .focusable()
                                    .tab_index(0)
                                    .role(Role::Button)
                                    .px_2()
                                    .py_0p5()
                                    .rounded_md()
                                    .border_1()
                                    .border_color(transparent_black())
                                    .focus_visible(|s| s.border_color(white()))
                                    .bg(hsla(0., 0., 1., 0.12))
                                    .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                    .cursor_pointer()
                                    .text_xs()
                                    .text_color(white())
                                    .child("−")
                                    .on_click(cx.listener(move |t, _, _, cx| {
                                        let next = (val - step).clamp(min_v, max_v);
                                        store::update_settings(|s| {
                                            s.audio_preset = "custom".into();
                                            on_set(s, next);
                                        });
                                        t.player.update(cx, |p, _| p.apply_audio_filters());
                                        cx.notify();
                                    })),
                            )
                            .child(
                                div()
                                    .relative()
                                    .flex_1()
                                    .h(px(5.))
                                    .rounded_full()
                                    .bg(hsla(0., 0., 1., 0.14))
                                    .overflow_hidden()
                                    .when(is_bipolar, |d| {
                                        d.child(
                                            div()
                                                .absolute()
                                                .left(relative(0.5))
                                                .top_0()
                                                .bottom_0()
                                                .w(px(1.))
                                                .bg(hsla(0., 0., 1., 0.35)),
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
                                                .bg(accent),
                                        )
                                    }),
                            )
                            .child(
                                div()
                                    .id(SharedString::from(format!("{id_prefix}-rst")))
                                    .focusable()
                                    .tab_index(0)
                                    .role(Role::Button)
                                    .w(val_w)
                                    .text_center()
                                    .py_0p5()
                                    .rounded_md()
                                    .border_1()
                                    .border_color(transparent_black())
                                    .focus_visible(|s| s.border_color(white()))
                                    .cursor_pointer()
                                    .hover(|s| s.bg(hsla(0., 0., 1., 0.14)))
                                    .text_xs()
                                    .font_weight(FontWeight::SEMIBOLD)
                                    .text_color(if val.abs() >= 0.05 { accent } else { white() })
                                    .child(lbl_txt)
                                    .on_click(cx.listener(move |t, _, _, cx| {
                                        store::update_settings(|s| {
                                            s.audio_preset = "custom".into();
                                            on_set(s, 0.0);
                                        });
                                        t.player.update(cx, |p, _| p.apply_audio_filters());
                                        cx.notify();
                                    })),
                            )
                            .child(
                                div()
                                    .id(SharedString::from(format!("{id_prefix}-inc")))
                                    .focusable()
                                    .tab_index(0)
                                    .role(Role::Button)
                                    .px_2()
                                    .py_0p5()
                                    .rounded_md()
                                    .border_1()
                                    .border_color(transparent_black())
                                    .focus_visible(|s| s.border_color(white()))
                                    .bg(hsla(0., 0., 1., 0.12))
                                    .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                    .cursor_pointer()
                                    .text_xs()
                                    .text_color(white())
                                    .child("+")
                                    .on_click(cx.listener(move |t, _, _, cx| {
                                        let next = (val + step).clamp(min_v, max_v);
                                        store::update_settings(|s| {
                                            s.audio_preset = "custom".into();
                                            on_set(s, next);
                                        });
                                        t.player.update(cx, |p, _| p.apply_audio_filters());
                                        cx.notify();
                                    })),
                            )
                    };

                panel = panel
                    .child(
                        div()
                            .flex()
                            .flex_none()
                            .items_center()
                            .justify_between()
                            .px_3()
                            .h_10()
                            .border_b_1()
                            .border_color(hsla(0., 0., 1., 0.2))
                            .child(
                                div()
                                    .id("eq-mixer-back")
                                    .focusable()
                                    .tab_index(0)
                                    .role(Role::Button)
                                    .flex()
                                    .items_center()
                                    .gap_2()
                                    .px_1p5()
                                    .py_1()
                                    .rounded_md()
                                    .border_1()
                                    .border_color(transparent_black())
                                    .focus_visible(|s| s.border_color(white()))
                                    .hover(|s| s.bg(hsla(0., 0., 1., 0.1)))
                                    .cursor_pointer()
                                    .text_sm()
                                    .font_weight(FontWeight::SEMIBOLD)
                                    .text_color(white())
                                    .child(icon("chevron-left").size_5().text_color(white()))
                                    .child(crate::i18n::t("mobile.eq_mixer_title"))
                                    .on_click(cx.listener(|this, _, _, cx| {
                                        this.menu = Some(Menu::Sound);
                                        cx.notify();
                                    })),
                            )
                            .child(
                                div()
                                    .id("eq-mixer-reset")
                                    .focusable()
                                    .tab_index(0)
                                    .role(Role::Button)
                                    .px_2p5()
                                    .py_1()
                                    .rounded_md()
                                    .border_1()
                                    .border_color(transparent_black())
                                    .focus_visible(|s| s.border_color(white()))
                                    .bg(hsla(0., 0., 1., 0.12))
                                    .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                    .cursor_pointer()
                                    .text_xs()
                                    .text_color(white())
                                    .child(crate::i18n::t("mobile.eq_reset"))
                                    .on_click(cx.listener(|t, _, _, cx| {
                                        t.drag_eq_bands = None;
                                        store::update_settings(|s| {
                                            s.audio_preset = "custom".into();
                                            s.eq_custom_bands =
                                                vec![0.0; wetube_core::store::EQ_BAND_COUNT];
                                            s.eq_preamp_db = 0.0;
                                            s.eq_bass_db = 0.0;
                                            s.eq_treble_db = 0.0;
                                            s.eq_pitch_semitones = 0.0;
                                            s.eq_surround = 0;
                                            s.eq_reverb = "none".into();
                                        });
                                        t.player.update(cx, |p, cx| {
                                            p.apply_audio_filters();
                                            p.show_osd(
                                                "sliders-horizontal",
                                                crate::i18n::t("mobile.eq_reset").to_string(),
                                                cx,
                                            );
                                        });
                                        cx.notify();
                                    })),
                            ),
                    )
                    .child(
                        div()
                            .flex()
                            .flex_none()
                            .flex_col()
                            .gap_1p5()
                            .px_3()
                            .pt_2()
                            .pb_1p5()
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(hsla(0., 0., 1., 0.6))
                                    .child(crate::i18n::t("mobile.eq_curves")),
                            )
                            .child(div().flex().flex_wrap().gap_1().children(
                                wetube_core::store::EQ_CURVE_PRESETS.iter().map(
                                    |(curve_id, curve_vals)| {
                                        let curve_label_key = match *curve_id {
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
                                        chip_btn(
                                            SharedString::from(format!("eq-curve-{curve_id}")),
                                            crate::i18n::t(curve_label_key).into(),
                                            active,
                                        )
                                        .on_click(cx.listener(
                                            move |t, _, _, cx| {
                                                t.drag_eq_bands = None;
                                                store::update_settings(|s| {
                                                    s.audio_preset = "custom".into();
                                                    s.eq_custom_bands = vals.to_vec();
                                                });
                                                t.player.update(cx, |p, _| p.apply_audio_filters());
                                                cx.notify();
                                            },
                                        ))
                                    },
                                ),
                            )),
                    )
                    .child(
                        div()
                            .flex()
                            .flex_none()
                            .flex_col()
                            .mx_3()
                            .my_1()
                            .p_2()
                            .rounded_lg()
                            .bg(hsla(0., 0., 0.05, 0.7))
                            .border_1()
                            .border_color(hsla(0., 0., 1., 0.1))
                            .child(
                                div()
                                    .flex()
                                    .items_end()
                                    .justify_between()
                                    .when(pip, |d| d.gap_0p5())
                                    .when(!pip, |d| d.gap_1())
                                    .children((0..wetube_core::store::EQ_BAND_COUNT).map(|idx| {
                                        let db = bands[idx].clamp(-12.0, 12.0);
                                        let rail_h = 108.0_f32;
                                        let thumb_r = 6.0_f32;
                                        let usable = rail_h - thumb_r * 2.0;
                                        let norm_y = ((12.0 - db) / 24.0).clamp(0.0, 1.0);
                                        let thumb_top =
                                            (norm_y * usable).clamp(0.0, usable);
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
                                        let db_txt = fmt_signed(db, "");
                                        div()
                                            .flex_1()
                                            .min_w_0()
                                            .flex()
                                            .flex_col()
                                            .items_center()
                                            .gap_1()
                                            .child(
                                                div()
                                                    .id(SharedString::from(format!("eq-val-{idx}")))
                                                    .focusable()
                                                    .tab_index(0)
                                                    .role(Role::Button)
                                                    .px_1()
                                                    .rounded_sm()
                                                    .border_1()
                                                    .border_color(transparent_black())
                                                    .focus_visible(|s| s.border_color(white()))
                                                    .hover(|s| s.bg(hsla(0., 0., 1., 0.12)))
                                                    .text_xs()
                                                    .font_weight(if db.abs() >= 0.05 {
                                                        FontWeight::SEMIBOLD
                                                    } else {
                                                        FontWeight::NORMAL
                                                    })
                                                    .text_color(if db.abs() >= 0.05 {
                                                        accent
                                                    } else {
                                                        hsla(0., 0., 1., 0.65)
                                                    })
                                                    .cursor_pointer()
                                                    .child(db_txt)
                                                    .on_click(cx.listener(move |t, _, _, cx| {
                                                        t.drag_eq_bands = None;
                                                        store::update_settings(|s| {
                                                            s.audio_preset = "custom".into();
                                                            if s.eq_custom_bands.len()
                                                                < wetube_core::store::EQ_BAND_COUNT
                                                            {
                                                                s.eq_custom_bands.resize(
                                                                    wetube_core::store::EQ_BAND_COUNT,
                                                                    0.0,
                                                                );
                                                            }
                                                            s.eq_custom_bands[idx] = 0.0;
                                                        });
                                                        t.player
                                                            .update(cx, |p, _| p.apply_audio_filters());
                                                        cx.notify();
                                                    })),
                                            )
                                            .child(
                                                div()
                                                    .id(SharedString::from(format!(
                                                        "eq-fader-{idx}"
                                                    )))
                                                    .relative()
                                                    .w_full()
                                                    .max_w(px(28.))
                                                    .h(px(rail_h))
                                                    .cursor_pointer()
                                                    .flex()
                                                    .justify_center()
                                                    .child(
                                                        canvas(
                                                            move |b, _, _| bcell.set(b),
                                                            |_, _, _, _| {},
                                                        )
                                                        .absolute()
                                                        .size_full(),
                                                    )
                                                    .child(
                                                        div()
                                                            .w(px(4.))
                                                            .h_full()
                                                            .rounded_full()
                                                            .bg(hsla(0., 0., 1., 0.14)),
                                                    )
                                                    .child(
                                                        div()
                                                            .absolute()
                                                            .top(px(center_y))
                                                            .w(px(12.))
                                                            .h(px(1.))
                                                            .bg(hsla(0., 0., 1., 0.32)),
                                                    )
                                                    .when(bar_h > 0.5, |d| {
                                                        d.child(
                                                            div()
                                                                .absolute()
                                                                .top(px(bar_top))
                                                                .w(px(4.))
                                                                .h(px(bar_h))
                                                                .rounded_full()
                                                                .bg(accent),
                                                        )
                                                    })
                                                    .child(
                                                        div()
                                                            .absolute()
                                                            .top(px(thumb_top))
                                                            .size(px(12.))
                                                            .rounded_full()
                                                            .bg(white())
                                                            .border_2()
                                                            .border_color(accent),
                                                    )
                                                    .on_mouse_down(
                                                        MouseButton::Left,
                                                        cx.listener(
                                                            move |t, ev: &MouseDownEvent, _, cx| {
                                                                cx.stop_propagation();
                                                                t.drag_eq_band = Some(idx);
                                                                let next_db = Self::eq_db_in(
                                                                    t.eq_band_bounds[idx].get(),
                                                                    ev.position.y,
                                                                );
                                                                let mut bands = t
                                                                    .drag_eq_bands
                                                                    .take()
                                                                    .unwrap_or_else(|| {
                                                                        let mut b = store::settings_snapshot()
                                                                            .eq_custom_bands
                                                                            .clone();
                                                                        b.resize(
                                                                            wetube_core::store::EQ_BAND_COUNT,
                                                                            0.0,
                                                                        );
                                                                        b
                                                                    });
                                                                bands[idx] = next_db;
                                                                t.drag_eq_bands = Some(bands.clone());
                                                                let mut tmp = (*store::settings_snapshot()).clone();
                                                                tmp.audio_preset = "custom".into();
                                                                tmp.eq_custom_bands = bands;
                                                                t.player.update(cx, |p, _| {
                                                                    p.apply_audio_filters_with(&tmp)
                                                                });
                                                                cx.notify();
                                                            },
                                                        ),
                                                    ),
                                            )
                                            .child(
                                                div()
                                                    .text_xs()
                                                    .text_color(hsla(0., 0., 1., 0.58))
                                                    .child(
                                                        wetube_core::store::EQ_BAND_LABELS[idx],
                                                    ),
                                            )
                                    })),
                            ),
                    )
                    .child(tone_row(
                        "eq-pre",
                        crate::i18n::t("mobile.eq_preamp").into(),
                        st.eq_preamp_db,
                        -12.0,
                        12.0,
                        1.0,
                        " dB",
                        |s, v| s.eq_preamp_db = v,
                    ))
                    .child(tone_row(
                        "eq-bass",
                        crate::i18n::t("mobile.eq_bass_knob").into(),
                        st.eq_bass_db,
                        -12.0,
                        12.0,
                        1.0,
                        " dB",
                        |s, v| s.eq_bass_db = v,
                    ))
                    .child(tone_row(
                        "eq-treb",
                        crate::i18n::t("mobile.eq_treble_knob").into(),
                        st.eq_treble_db,
                        -12.0,
                        12.0,
                        1.0,
                        " dB",
                        |s, v| s.eq_treble_db = v,
                    ))
                    .child(tone_row(
                        "eq-pitch",
                        crate::i18n::t("mobile.eq_pitch").into(),
                        st.eq_pitch_semitones,
                        -12.0,
                        12.0,
                        0.5,
                        " st",
                        |s, v| s.eq_pitch_semitones = v,
                    ))
                    .child({
                        let val = st.eq_surround.clamp(0, 100);
                        let frac = val as f32 / 100.0;
                        div()
                            .flex()
                            .flex_none()
                            .items_center()
                            .gap_2()
                            .px_3()
                            .py_1()
                            .child(
                                div()
                                    .w(label_w)
                                    .text_xs()
                                    .text_color(hsla(0., 0., 1., 0.8))
                                    .truncate()
                                    .child(crate::i18n::t("mobile.eq_surround")),
                            )
                            .child(
                                div()
                                    .id("eq-surr-dec")
                                    .focusable()
                                    .tab_index(0)
                                    .role(Role::Button)
                                    .px_2()
                                    .py_0p5()
                                    .rounded_md()
                                    .border_1()
                                    .border_color(transparent_black())
                                    .focus_visible(|s| s.border_color(white()))
                                    .bg(hsla(0., 0., 1., 0.12))
                                    .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                    .cursor_pointer()
                                    .text_xs()
                                    .text_color(white())
                                    .child("−")
                                    .on_click(cx.listener(move |t, _, _, cx| {
                                        let next = (val - 10).clamp(0, 100);
                                        store::update_settings(|s| {
                                            s.audio_preset = "custom".into();
                                            s.eq_surround = next;
                                        });
                                        t.player.update(cx, |p, _| p.apply_audio_filters());
                                        cx.notify();
                                    })),
                            )
                            .child(
                                div()
                                    .flex_1()
                                    .h(px(5.))
                                    .rounded_full()
                                    .bg(hsla(0., 0., 1., 0.14))
                                    .overflow_hidden()
                                    .child(
                                        div().h_full().w(relative(frac)).rounded_full().bg(accent),
                                    ),
                            )
                            .child(
                                div()
                                    .id("eq-surr-rst")
                                    .focusable()
                                    .tab_index(0)
                                    .role(Role::Button)
                                    .w(val_w)
                                    .text_center()
                                    .py_0p5()
                                    .rounded_md()
                                    .border_1()
                                    .border_color(transparent_black())
                                    .focus_visible(|s| s.border_color(white()))
                                    .cursor_pointer()
                                    .hover(|s| s.bg(hsla(0., 0., 1., 0.14)))
                                    .text_xs()
                                    .font_weight(FontWeight::SEMIBOLD)
                                    .text_color(if val > 0 { accent } else { white() })
                                    .child(format!("{val}%"))
                                    .on_click(cx.listener(|t, _, _, cx| {
                                        store::update_settings(|s| {
                                            s.audio_preset = "custom".into();
                                            s.eq_surround = 0;
                                        });
                                        t.player.update(cx, |p, _| p.apply_audio_filters());
                                        cx.notify();
                                    })),
                            )
                            .child(
                                div()
                                    .id("eq-surr-inc")
                                    .focusable()
                                    .tab_index(0)
                                    .role(Role::Button)
                                    .px_2()
                                    .py_0p5()
                                    .rounded_md()
                                    .border_1()
                                    .border_color(transparent_black())
                                    .focus_visible(|s| s.border_color(white()))
                                    .bg(hsla(0., 0., 1., 0.12))
                                    .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                    .cursor_pointer()
                                    .text_xs()
                                    .text_color(white())
                                    .child("+")
                                    .on_click(cx.listener(move |t, _, _, cx| {
                                        let next = (val + 10).clamp(0, 100);
                                        store::update_settings(|s| {
                                            s.audio_preset = "custom".into();
                                            s.eq_surround = next;
                                        });
                                        t.player.update(cx, |p, _| p.apply_audio_filters());
                                        cx.notify();
                                    })),
                            )
                    })
                    .child(
                        div()
                            .flex()
                            .flex_none()
                            .flex_col()
                            .gap_1p5()
                            .px_3()
                            .pt_1p5()
                            .pb_2()
                            .border_t_1()
                            .border_color(hsla(0., 0., 1., 0.12))
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(hsla(0., 0., 1., 0.6))
                                    .child(crate::i18n::t("mobile.eq_reverb")),
                            )
                            .child(div().flex().flex_wrap().gap_1().children(
                                wetube_core::store::EQ_REVERB_MODES.iter().map(|mode| {
                                    let active = st.eq_reverb == *mode;
                                    let key = match *mode {
                                        "studio" => "mobile.eq_reverb_studio",
                                        "room" => "mobile.eq_reverb_room",
                                        "hall" => "mobile.eq_reverb_hall",
                                        "stadium" => "mobile.eq_reverb_stadium",
                                        _ => "mobile.eq_reverb_none",
                                    };
                                    let mode_s = (*mode).to_string();
                                    chip_btn(
                                        SharedString::from(format!("eq-rev-{mode}")),
                                        crate::i18n::t(key).into(),
                                        active,
                                    )
                                    .on_click(cx.listener(move |t, _, _, cx| {
                                        let m = mode_s.clone();
                                        store::update_settings(|s| {
                                            s.audio_preset = "custom".into();
                                            s.eq_reverb = m;
                                        });
                                        t.player.update(cx, |p, _| p.apply_audio_filters());
                                        cx.notify();
                                    }))
                                }),
                            )),
                    )
                    .child(
                        div()
                            .flex()
                            .flex_col()
                            .gap_1p5()
                            .pt_1()
                            .border_t_1()
                            .border_color(hsla(0., 0., 1., 0.12))
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(hsla(0., 0., 1., 0.6))
                                    .child(crate::i18n::t("mobile.karaoke_mode")),
                            )
                            .child(div().flex().flex_wrap().gap_1().children(
                                wetube_core::store::KARAOKE_MODES.iter().map(|km| {
                                    let active = st.karaoke_mode == *km;
                                    let km_s = (*km).to_string();
                                    let km_lbl = super::controller::karaoke_mode_label(km);
                                    chip_btn(
                                        SharedString::from(format!("eq-kar-{km}")),
                                        km_lbl.to_string(),
                                        active,
                                    )
                                    .on_click(cx.listener(move |t, _, _, cx| {
                                        let m = km_s.clone();
                                        store::update_settings(|s| s.karaoke_mode = m);
                                        t.player.update(cx, |p, _| p.apply_audio_filters());
                                        cx.notify();
                                    }))
                                }),
                            )),
                    );
            }
            Menu::Picture => {
                let st = store::settings_snapshot();
                let (b, c, sat, g) = (pl.brightness, pl.contrast, pl.saturation, pl.gamma);
                let rotate = pl.video_rotate;
                let mirror = pl.video_mirror;
                let zoom = pl.video_zoom;
                let (pan_x, pan_y) = (pl.video_pan_x, pl.video_pan_y);
                let modified = pl.picture_modified();
                let deband = st.video_deband;
                let sharpen_cur = st.video_sharpen.clone();
                let tone_cur = st.hdr_tone_mapping.clone();
                let chip_btn = |id: SharedString, label: String, active: bool| {
                    div()
                        .id(id)
                        .px_2()
                        .py_0p5()
                        .rounded_md()
                        .bg(if active {
                            white()
                        } else {
                            hsla(0., 0., 1., 0.12)
                        })
                        .hover(move |s| {
                            if active {
                                s
                            } else {
                                s.bg(hsla(0., 0., 1., 0.22))
                            }
                        })
                        .cursor_pointer()
                        .text_xs()
                        .font_weight(if active {
                            FontWeight::SEMIBOLD
                        } else {
                            FontWeight::NORMAL
                        })
                        .text_color(if active {
                            rgb(0x111113).into()
                        } else {
                            white()
                        })
                        .child(label)
                };
                panel = panel
                    .child(header("Picture & aspect", cx))
                    .child(
                        row(
                            "pic-rot".into(),
                            Some("rotate-cw"),
                            "Rotate 90°".into(),
                            Some(format!("{rotate}°")),
                            false,
                        )
                        .on_click(cx.listener(|t, _, _, cx| {
                            t.player.update(cx, |p, cx| p.rotate_video_cw(cx))
                        })),
                    )
                    .child(
                        row(
                            "pic-mir".into(),
                            Some("flip-horizontal-2"),
                            "Mirror (Flip H)".into(),
                            Some(if mirror { "On".into() } else { "Off".into() }),
                            false,
                        )
                        .on_click(cx.listener(|t, _, _, cx| {
                            t.player.update(cx, |p, cx| p.toggle_mirror(cx))
                        })),
                    )
                    .child(
                        div()
                            .flex()
                            .flex_none()
                            .items_center()
                            .justify_between()
                            .px_4()
                            .py_1p5()
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(hsla(0., 0., 1., 0.85))
                                    .child("Zoom"),
                            )
                            .child(
                                div()
                                    .flex()
                                    .items_center()
                                    .gap_2()
                                    .child(
                                        div()
                                            .id("pz-dec")
                                            .px_2()
                                            .py_0p5()
                                            .rounded_md()
                                            .bg(hsla(0., 0., 1., 0.12))
                                            .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                            .cursor_pointer()
                                            .text_xs()
                                            .text_color(white())
                                            .child("−")
                                            .on_click(cx.listener(|t, _, _, cx| {
                                                t.player.update(cx, |p, cx| p.adjust_zoom(-0.1, cx))
                                            })),
                                    )
                                    .child(
                                        div()
                                            .w(px(44.))
                                            .text_center()
                                            .text_xs()
                                            .text_color(white())
                                            .child(format!("{:+.0}%", zoom * 100.0)),
                                    )
                                    .child(
                                        div()
                                            .id("pz-inc")
                                            .px_2()
                                            .py_0p5()
                                            .rounded_md()
                                            .bg(hsla(0., 0., 1., 0.12))
                                            .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                            .cursor_pointer()
                                            .text_xs()
                                            .text_color(white())
                                            .child("+")
                                            .on_click(cx.listener(|t, _, _, cx| {
                                                t.player.update(cx, |p, cx| p.adjust_zoom(0.1, cx))
                                            })),
                                    ),
                            ),
                    )
                    .when(zoom > 0.01, |d| {
                        let pan_btn = |id: &'static str, txt: &'static str| {
                            div()
                                .id(id)
                                .px_2()
                                .py_0p5()
                                .rounded_md()
                                .bg(hsla(0., 0., 1., 0.12))
                                .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                .cursor_pointer()
                                .text_xs()
                                .text_color(white())
                                .child(txt)
                        };
                        d.child(
                            div()
                                .flex()
                                .flex_none()
                                .items_center()
                                .justify_between()
                                .px_4()
                                .py_1p5()
                                .child(div().text_xs().text_color(hsla(0., 0., 1., 0.85)).child(
                                    format!(
                                        "{} ({:.0}%, {:.0}%)",
                                        crate::i18n::t("player.pan"),
                                        pan_x * 100.0,
                                        pan_y * 100.0
                                    ),
                                ))
                                .child(
                                    div()
                                        .flex()
                                        .items_center()
                                        .gap_1()
                                        .child(pan_btn("pan-l", "←").on_click(cx.listener(
                                            |t, _, _, cx| {
                                                t.player.update(cx, |p, cx| {
                                                    p.adjust_pan(-0.08, 0.0, cx)
                                                })
                                            },
                                        )))
                                        .child(pan_btn("pan-u", "↑").on_click(cx.listener(
                                            |t, _, _, cx| {
                                                t.player.update(cx, |p, cx| {
                                                    p.adjust_pan(0.0, -0.08, cx)
                                                })
                                            },
                                        )))
                                        .child(pan_btn("pan-c", "·").on_click(cx.listener(
                                            |t, _, _, cx| {
                                                t.player.update(cx, |p, cx| p.reset_pan(cx))
                                            },
                                        )))
                                        .child(pan_btn("pan-d", "↓").on_click(cx.listener(
                                            |t, _, _, cx| {
                                                t.player
                                                    .update(cx, |p, cx| p.adjust_pan(0.0, 0.08, cx))
                                            },
                                        )))
                                        .child(pan_btn("pan-r", "→").on_click(cx.listener(
                                            |t, _, _, cx| {
                                                t.player
                                                    .update(cx, |p, cx| p.adjust_pan(0.08, 0.0, cx))
                                            },
                                        ))),
                                ),
                        )
                    })
                    .child(
                        div()
                            .px_4()
                            .pt_2()
                            .pb_1()
                            .text_xs()
                            .text_color(hsla(0., 0., 1., 0.55))
                            .child("Aspect & crop"),
                    );
                for (key, label) in super::controller::ASPECT_MODES {
                    let active = st.video_aspect == *key;
                    let key_s = (*key).to_string();
                    let label_s = (*label).to_string();
                    panel = panel.child(
                        row(
                            SharedString::from(format!("asp-{key}")),
                            None,
                            label_s.clone(),
                            None,
                            active,
                        )
                        .on_click(cx.listener(move |t, _, _, cx| {
                            let k = key_s.clone();
                            store::update_settings(|s| s.video_aspect = k);
                            t.player.update(cx, |p, cx| {
                                p.apply_settings(cx);
                                p.show_osd("crop", format!("Aspect: {label_s}"), cx);
                            });
                        })),
                    );
                }
                panel =
                    panel
                        .child(
                            div()
                                .flex()
                                .flex_none()
                                .flex_col()
                                .gap_1p5()
                                .px_4()
                                .py_1p5()
                                .child(
                                    div()
                                        .text_xs()
                                        .text_color(hsla(0., 0., 1., 0.85))
                                        .child(crate::i18n::t("player.sharpen")),
                                )
                                .child(div().flex().flex_wrap().gap_1().children(
                                    super::controller::SHARPEN_MODES.iter().map(|(key, label)| {
                                        let active = sharpen_cur == *key;
                                        let key_s = (*key).to_string();
                                        let label_s = (*label).to_string();
                                        chip_btn(
                                            SharedString::from(format!("shp-{key}")),
                                            label_s.clone(),
                                            active,
                                        )
                                        .on_click(
                                            cx.listener(move |t, _, _, cx| {
                                                let k = key_s.clone();
                                                store::update_settings(|s| s.video_sharpen = k);
                                                t.player.update(cx, |p, cx| {
                                                    p.apply_settings(cx);
                                                    p.show_osd(
                                                        "sparkles",
                                                        format!("Sharpen: {label_s}"),
                                                        cx,
                                                    );
                                                });
                                            }),
                                        )
                                    }),
                                )),
                        )
                        .child(
                            div()
                                .flex()
                                .flex_none()
                                .flex_col()
                                .gap_1p5()
                                .px_4()
                                .py_1p5()
                                .child(
                                    div()
                                        .text_xs()
                                        .text_color(hsla(0., 0., 1., 0.85))
                                        .child(crate::i18n::t("player.hdr_tone")),
                                )
                                .child(div().flex().flex_wrap().gap_1().children(
                                    super::controller::HDR_TONE_MAPPINGS.iter().map(
                                        |(key, label)| {
                                            let active = tone_cur == *key;
                                            let key_s = (*key).to_string();
                                            let label_s = (*label).to_string();
                                            chip_btn(
                                                SharedString::from(format!("hdr-{key}")),
                                                label_s.clone(),
                                                active,
                                            )
                                            .on_click(
                                                cx.listener(move |t, _, _, cx| {
                                                    let k = key_s.clone();
                                                    store::update_settings(|s| {
                                                        s.hdr_tone_mapping = k
                                                    });
                                                    t.player.update(cx, |p, cx| {
                                                        p.apply_settings(cx);
                                                        p.show_osd(
                                                            "contrast",
                                                            format!("Tone map: {label_s}"),
                                                            cx,
                                                        );
                                                    });
                                                }),
                                            )
                                        },
                                    ),
                                )),
                        );
                panel = panel.child(
                    row(
                        "pic-deband".into(),
                        Some("sparkles"),
                        "Debanding filter".into(),
                        Some(if deband { "On".into() } else { "Off".into() }),
                        false,
                    )
                    .on_click(cx.listener(move |t, _, _, cx| {
                        store::update_settings(|s| s.video_deband = !deband);
                        t.player.update(cx, |p, cx| p.apply_settings(cx));
                    })),
                );
                let stepper = |id: &'static str,
                               label: &'static str,
                               val: f64,
                               apply: fn(&mut Player, f64),
                               cx: &mut Context<Self>| {
                    div()
                        .flex()
                        .flex_none()
                        .items_center()
                        .justify_between()
                        .px_4()
                        .py_1p5()
                        .child(
                            div()
                                .text_xs()
                                .text_color(hsla(0., 0., 1., 0.85))
                                .child(label),
                        )
                        .child(
                            div()
                                .flex()
                                .items_center()
                                .gap_2()
                                .child(
                                    div()
                                        .id(SharedString::from(format!("{id}-dec")))
                                        .px_2()
                                        .py_0p5()
                                        .rounded_md()
                                        .bg(hsla(0., 0., 1., 0.12))
                                        .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                        .cursor_pointer()
                                        .text_xs()
                                        .text_color(white())
                                        .child("−")
                                        .on_click(cx.listener(move |t, _, _, cx| {
                                            t.player.update(cx, |p, cx| {
                                                apply(p, -5.0);
                                                cx.notify();
                                            });
                                        })),
                                )
                                .child(
                                    div()
                                        .w(px(36.))
                                        .text_center()
                                        .text_xs()
                                        .text_color(white())
                                        .child(format!("{val:+.0}")),
                                )
                                .child(
                                    div()
                                        .id(SharedString::from(format!("{id}-inc")))
                                        .px_2()
                                        .py_0p5()
                                        .rounded_md()
                                        .bg(hsla(0., 0., 1., 0.12))
                                        .hover(|s| s.bg(hsla(0., 0., 1., 0.22)))
                                        .cursor_pointer()
                                        .text_xs()
                                        .text_color(white())
                                        .child("+")
                                        .on_click(cx.listener(move |t, _, _, cx| {
                                            t.player.update(cx, |p, cx| {
                                                apply(p, 5.0);
                                                cx.notify();
                                            });
                                        })),
                                ),
                        )
                };
                panel = panel
                    .child(stepper(
                        "pb",
                        "Brightness",
                        b,
                        |p, d| p.set_picture(p.brightness + d, p.contrast, p.saturation, p.gamma),
                        cx,
                    ))
                    .child(stepper(
                        "pc",
                        "Contrast",
                        c,
                        |p, d| p.set_picture(p.brightness, p.contrast + d, p.saturation, p.gamma),
                        cx,
                    ))
                    .child(stepper(
                        "ps",
                        "Saturation",
                        sat,
                        |p, d| p.set_picture(p.brightness, p.contrast, p.saturation + d, p.gamma),
                        cx,
                    ))
                    .child(stepper(
                        "pg",
                        "Gamma",
                        g,
                        |p, d| p.set_picture(p.brightness, p.contrast, p.saturation, p.gamma + d),
                        cx,
                    ))
                    .when(modified, |d| {
                        d.child(
                            row(
                                "pic-reset".into(),
                                Some("rotate-ccw"),
                                "Reset picture".into(),
                                None,
                                false,
                            )
                            .on_click(cx.listener(|t, _, _, cx| {
                                t.player.update(cx, |p, cx| {
                                    p.reset_picture();
                                    p.show_osd("rotate-ccw", "Picture reset", cx);
                                });
                            })),
                        )
                    });
            }
            Menu::Sleep => {
                let timer = pl.sleep_timer;
                panel = panel.child(header("Sleep timer", cx)).child(
                    row("slp-off".into(), None, "Off".into(), None, timer.is_none()).on_click(
                        cx.listener(|t, _, _, cx| {
                            t.menu = None;
                            t.player.update(cx, |p, cx| p.cancel_sleep_timer(cx));
                        }),
                    ),
                );
                for mins in [15u64, 30, 45, 60] {
                    panel = panel.child(
                        row(
                            SharedString::from(format!("slp-{mins}")),
                            None,
                            format!("{mins} minutes"),
                            None,
                            false,
                        )
                        .on_click(cx.listener(move |t, _, _, cx| {
                            t.menu = None;
                            t.player.update(cx, |p, cx| p.set_sleep_minutes(mins, cx));
                        })),
                    );
                }
                panel = panel.child(
                    row(
                        "slp-eov".into(),
                        None,
                        "End of video".into(),
                        None,
                        matches!(timer, Some(super::controller::SleepTimer::EndOfVideo)),
                    )
                    .on_click(cx.listener(|t, _, _, cx| {
                        t.menu = None;
                        t.player.update(cx, |p, cx| p.set_sleep_end_of_video(cx));
                    })),
                );
            }
        }
        div()
            .id("player-menu-wrap")
            .absolute()
            .when(self.pip, |d| d.right_2())
            .when(!self.pip, |d| d.right_3())
            .bottom(bottom_off)
            .on_scroll(|_, _, cx| cx.stop_propagation())
            .child(panel.relative())
    }
}
