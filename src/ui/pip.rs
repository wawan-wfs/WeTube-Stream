//! Picture-in-picture: the player in a small always-on-top window that stays
//! visible over other apps.
use crate::player::controller::player;
use crate::player::view::PlayerView;
use crate::store;
use crate::ui::*;

#[derive(Default)]
struct PipWindow(Option<AnyWindowHandle>);
impl Global for PipWindow {}

pub struct PipView {
    view: Entity<PlayerView>,
    focus: FocusHandle,
}

pub fn handle(cx: &App) -> Option<AnyWindowHandle> {
    cx.try_global::<PipWindow>().and_then(|p| p.0)
}

fn default_pip_bounds(cx: &App) -> Bounds<Pixels> {
    let sz = size(px(480.), px(270.));
    let origin = cx
        .primary_display()
        .map(|d| {
            let b = d.bounds();
            point(
                b.origin.x + b.size.width - sz.width - px(24.),
                b.origin.y + b.size.height - sz.height - px(72.),
            )
        })
        .unwrap_or(point(px(80.), px(80.)));
    Bounds::new(origin, sz)
}

fn load_pip_bounds(cx: &App) -> Bounds<Pixels> {
    if let Some(v) =
        store::kv_get("pip_geom").and_then(|s| serde_json::from_str::<serde_json::Value>(&s).ok())
    {
        let f = |k: &str| v.get(k).and_then(|x| x.as_f64()).unwrap_or(0.0) as f32;
        let (w, h) = (f("w"), f("h"));
        if w >= 256.0 && h >= 144.0 {
            let b = Bounds::new(point(px(f("x")), px(f("y"))), size(px(w), px(h)));
            if cx.displays().iter().any(|d| d.bounds().intersects(&b)) {
                return b;
            }
        }
    }
    default_pip_bounds(cx)
}

fn save_pip_bounds(window: &Window) {
    let b = match window.window_bounds() {
        WindowBounds::Windowed(b) | WindowBounds::Maximized(b) | WindowBounds::Fullscreen(b) => b,
    };
    let w = f32::from(b.size.width);
    let h = f32::from(b.size.height);
    if w >= 256.0 && h >= 144.0 {
        let v = serde_json::json!({
            "x": f32::from(b.origin.x),
            "y": f32::from(b.origin.y),
            "w": w,
            "h": h,
        });
        store::kv_set("pip_geom", &v.to_string());
    }
}

pub fn toggle(cx: &mut App) {
    if let Some(h) = handle(cx) {
        if h.update(cx, |_, window, cx| close(window, cx)).is_ok() {
            return;
        }
        cx.set_global(PipWindow(None));
    }
    open(cx);
}

pub fn open(cx: &mut App) {
    if let Some(h) = handle(cx) {
        if h.update(cx, |_, window, _| window.activate_window())
            .is_ok()
        {
            return;
        }
        cx.set_global(PipWindow(None));
    }
    let bounds = load_pip_bounds(cx);
    let opts = WindowOptions {
        window_bounds: Some(WindowBounds::Windowed(bounds)),
        titlebar: None,
        kind: WindowKind::PopUp,
        is_resizable: true,
        is_minimizable: false,
        window_min_size: Some(gpui_kit::size(px(256.), px(144.))),
        ..Default::default()
    };
    let res = gpui_kit::open_window(opts, cx, |window, cx| {
        let pl = player(cx);
        let view = cx.new(|cx| {
            let mut v = PlayerView::new(pl, false, cx);
            v.pip = true;
            v
        });
        let focus = cx.focus_handle();
        window.focus(&focus, cx);
        cx.new(|_| PipView { view, focus })
    });
    match res {
        Ok((h, _)) => {
            let _ = h.update(cx, |_, window, cx| {
                window.on_window_should_close(cx, move |window, cx| {
                    save_pip_bounds(window);
                    cx.set_global(PipWindow(None));
                    true
                });
            });
            cx.set_global(PipWindow(Some(h)));
        }
        Err(e) => toast(cx, crate::ui::friendly_error(&e.to_string())),
    }
    cx.refresh_windows();
}

pub fn close(window: &mut Window, cx: &mut App) {
    save_pip_bounds(window);
    cx.set_global(PipWindow(None));
    window.remove_window();
    cx.refresh_windows();
}

pub fn return_to_watch(window: &mut Window, cx: &mut App) {
    let vid = player(cx).read(cx).video.as_ref().map(|v| v.id.clone());
    let main = crate::ui::app::main_window(cx);
    close(window, cx);
    if let Some(main) = main {
        let _ = main.update(cx, |_, win, cx| {
            crate::os_desktop::show_main_window(win);
            crate::ui::app::restore_window(win);
            win.activate_window();
            if let Some(id) = vid {
                crate::ui::app::navigate_direct(
                    crate::ui::app::Route::Watch {
                        id,
                        playlist: None,
                        start: None,
                    },
                    win,
                    cx,
                );
            }
        });
    }
}

impl Render for PipView {
    fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let title = player(cx)
            .read(cx)
            .video
            .as_ref()
            .map(|v| v.title.clone())
            .unwrap_or_default();
        let top_btn = |id: &'static str, name: &'static str, tip: &'static str| {
            div()
                .id(id)
                .flex()
                .flex_none()
                .items_center()
                .justify_center()
                .size(px(30.))
                .rounded_md()
                .cursor_pointer()
                .hover(|s| s.bg(hsla(0., 0., 1., 0.16)))
                .tooltip(move |window, cx| {
                    gpui_kit::component::tooltip::Tooltip::new(tip).build(window, cx)
                })
                .child(icon(name).size_4().text_color(white()))
        };
        div()
            .id("pip")
            .track_focus(&self.focus)
            .group("pip")
            .relative()
            .size_full()
            .bg(black())
            .on_key_down(cx.listener(|this, ev: &KeyDownEvent, window, cx| {
                let k = ev.keystroke.key.as_str();
                let m = &ev.keystroke.modifiers;
                if k == "escape" {
                    if !this.view.update(cx, |v, cx| v.close_menu(cx)) {
                        close(window, cx);
                    }
                    return;
                }
                if m.control || m.alt || m.platform {
                    return;
                }
                let step = store::settings_snapshot().seek_step;
                let pl = player(cx);
                if this.view.read(cx).is_locked() || pl.read(cx).controls_locked {
                    return;
                }
                let held = ev.is_held;
                let handled = pl.update(cx, |p, cx| match (k, m.shift) {
                    ("space", _) | ("k", false) => {
                        if k == "space" && held {
                            return false;
                        }
                        p.toggle_pause();
                        cx.notify();
                        true
                    }
                    ("m", false) => {
                        p.toggle_mute();
                        let ic = if p.muted { "volume-x" } else { "volume-2" };
                        let txt = if p.muted {
                            "Muted".into()
                        } else {
                            format!("Volume {:.0}%", p.volume)
                        };
                        p.show_osd(ic, txt, cx);
                        true
                    }
                    ("left", _) => {
                        p.seek_by(-step);
                        p.show_osd("rewind", format!("-{step:.0}s"), cx);
                        true
                    }
                    ("right", _) => {
                        p.seek_by(step);
                        p.show_osd("fast-forward", format!("+{step:.0}s"), cx);
                        true
                    }
                    ("j", false) => {
                        p.seek_by(-10.0);
                        p.show_osd("rewind", "-10s", cx);
                        true
                    }
                    ("l", false) => {
                        p.seek_by(10.0);
                        p.show_osd("fast-forward", "+10s", cx);
                        true
                    }
                    ("up", _) => {
                        let v = (p.volume + 5.0).round().clamp(0.0, 150.0);
                        p.set_volume(v);
                        let ic = if v <= 0.0 {
                            "volume-x"
                        } else if v < 50.0 {
                            "volume-1"
                        } else {
                            "volume-2"
                        };
                        p.show_osd(ic, format!("Volume {v:.0}%"), cx);
                        true
                    }
                    ("down", _) => {
                        let v = (p.volume - 5.0).round().clamp(0.0, 150.0);
                        p.set_volume(v);
                        let ic = if v <= 0.0 {
                            "volume-x"
                        } else if v < 50.0 {
                            "volume-1"
                        } else {
                            "volume-2"
                        };
                        p.show_osd(ic, format!("Volume {v:.0}%"), cx);
                        true
                    }
                    ("a", false) => {
                        let a = !p.audio_only;
                        p.set_audio_only(a, cx);
                        p.show_osd(
                            "headphones",
                            if a { "Audio only on" } else { "Video on" },
                            cx,
                        );
                        true
                    }
                    ("a", true) => {
                        p.cycle_ab_loop(cx);
                        true
                    }
                    _ => false,
                });
                if handled {
                    cx.stop_propagation();
                }
            }))
            .child(self.view.clone())
            // top strip: subtle title + drag to move + return to watch + close
            .child(
                div()
                    .absolute()
                    .top_0()
                    .left_0()
                    .right_0()
                    .h(px(32.))
                    .px_1()
                    .flex()
                    .items_center()
                    .gap_1()
                    .invisible()
                    .group_hover("pip", |s| s.visible())
                    .bg(linear_gradient(
                        180.,
                        linear_color_stop(hsla(0., 0., 0., 0.72), 0.),
                        linear_color_stop(hsla(0., 0., 0., 0.), 1.),
                    ))
                    .child(
                        div()
                            .id("pip-drag")
                            .flex_1()
                            .min_w_0()
                            .h_full()
                            .px_2()
                            .flex()
                            .items_center()
                            .window_control_area(WindowControlArea::Drag)
                            .when(!title.is_empty(), |d| {
                                d.child(
                                    div()
                                        .text_xs()
                                        .font_weight(FontWeight::MEDIUM)
                                        .text_color(hsla(0., 0., 1., 0.85))
                                        .truncate()
                                        .child(title),
                                )
                            }),
                    )
                    .child(
                        top_btn("pip-return", "maximize-2", "Return to Watch").on_click(
                            |_, window, cx| {
                                cx.stop_propagation();
                                return_to_watch(window, cx);
                            },
                        ),
                    )
                    .child(
                        top_btn("pip-close", "x", "Close Picture-in-Picture").on_click(
                            |_, window, cx| {
                                cx.stop_propagation();
                                close(window, cx);
                            },
                        ),
                    ),
            )
    }
}
