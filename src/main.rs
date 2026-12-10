#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]
pub use wetube_core::{api, feed, i18n, import, locale, perf, recommend, store};
mod assets;
mod display;
mod downloads;
mod links;
mod os_desktop;
mod player;
mod qr;
mod remote;
mod ui;
mod updater;

use gpui_kit::*;

/// Window placement from the last session (size, position, maximized), or a
/// centered default sized to the screen.
fn saved_window_bounds(cx: &App) -> WindowBounds {
    if let Some(v) =
        store::kv_get("window").and_then(|s| serde_json::from_str::<serde_json::Value>(&s).ok())
    {
        let f = |k: &str| v.get(k).and_then(|x| x.as_f64()).unwrap_or(0.0) as f32;
        let (w, h) = (f("w"), f("h"));
        if w >= 640.0 && h >= 400.0 {
            let b = Bounds::new(point(px(f("x")), px(f("y"))), size(px(w), px(h)));
            // ignore positions that are no longer on any display
            let visible = cx.displays().iter().any(|d| d.bounds().intersects(&b));
            if visible {
                return if v
                    .get("maximized")
                    .and_then(|m| m.as_bool())
                    .unwrap_or(false)
                {
                    WindowBounds::Maximized(b)
                } else {
                    WindowBounds::Windowed(b)
                };
            }
        }
    }
    let display = cx
        .primary_display()
        .map(|d| d.bounds().size)
        .unwrap_or(size(px(1600.), px(1000.)));
    let sz = size(
        (display.width * 0.82).min(px(1600.)),
        (display.height * 0.85).min(px(1000.)),
    );
    WindowBounds::Windowed(Bounds::centered(None, sz, cx))
}

pub fn save_window_bounds(window: &Window) {
    let (b, maximized) = match window.window_bounds() {
        WindowBounds::Windowed(b) => (b, false),
        WindowBounds::Maximized(b) => (b, true),
        WindowBounds::Fullscreen(b) => (b, false),
    };
    let v = serde_json::json!({
        "x": f32::from(b.origin.x), "y": f32::from(b.origin.y),
        "w": f32::from(b.size.width), "h": f32::from(b.size.height),
        "maximized": maximized,
    });
    store::kv_set("window", &v.to_string());
}

fn install_crash_log_hook() {
    let prev = std::panic::take_hook();
    std::panic::set_hook(Box::new(move |info| {
        let log_path = store::data_dir().join("crash.log");
        let ts = chrono::Local::now().format("%Y-%m-%d %H:%M:%S");
        let loc = info
            .location()
            .map(|l| format!("{}:{}:{}", l.file(), l.line(), l.column()))
            .unwrap_or_else(|| "unknown".into());
        let msg = if let Some(s) = info.payload().downcast_ref::<&str>() {
            (*s).to_string()
        } else if let Some(s) = info.payload().downcast_ref::<String>() {
            s.clone()
        } else {
            "non-string panic payload".into()
        };
        if let Ok(mut f) = std::fs::OpenOptions::new()
            .create(true)
            .append(true)
            .open(&log_path)
        {
            use std::io::Write;
            let _ = writeln!(f, "[{ts}] {loc}: {msg}");
        }
        prev(info);
    }));
}

fn main() {
    perf::mark("main");
    // the local stream proxy must never be reached through the user's proxy
    // SAFETY: set before any other thread starts
    unsafe {
        std::env::set_var("no_proxy", "127.0.0.1,localhost,::1");
        std::env::set_var("NO_PROXY", "127.0.0.1,localhost,::1");
    }
    perf::init();
    store::init();
    install_crash_log_hook();
    std::thread::spawn(store::maybe_run_auto_backup);
    perf::mark("store");
    display::choose();
    perf::mark("display");
    // one running app: a second launch (e.g. a clicked wetube-stream: link) hands over and exits
    let arg = std::env::args().nth(1).unwrap_or_default();
    if !display::relaunched() && links::forward_to_running(&arg) {
        return;
    }
    let incoming = links::listen();
    let desktop_events = os_desktop::start();
    let remote_events = remote::start();
    perf::mark("links");
    gpui_kit::application()
        .with_assets(assets::Assets)
        .with_http_client(ui::UreqHttp::new())
        .run(|cx: &mut App| {
            perf::mark("gpui running");
            gpui_kit::init(cx);
            perf::mark("gpui_kit init");
            player::preview::init(cx);
            perf::mark("preview init");
            cx.set_global(ui::Pal::new(true, store::settings_snapshot().accent));
            ui::apply_theme(None, cx);
            player::controller::init(cx);
            perf::mark("player init");
            let opts = WindowOptions {
                // Without this the Wayland/X11 window has no identity, so docks and
                // taskbars can't match it to wetube-stream.desktop (StartupWMClass).
                app_id: Some("wetube-stream".into()),
                window_bounds: Some(saved_window_bounds(cx)),
                titlebar: Some(TitlebarOptions {
                    title: Some("WeTube Stream".into()),
                    appears_transparent: true,
                    ..Default::default()
                }),
                window_min_size: Some(size(px(720.), px(480.))),
                ..Default::default()
            };
            gpui_kit::open_window(opts, cx, |window, cx| {
                os_desktop::set_main_window(window);
                let s = store::settings_snapshot();
                os_desktop::sync_settings(s.minimize_to_tray, s.global_media_keys, s.accent);
                ui::apply_theme(Some(window), cx);
                cx.new(|cx| ui::app::AppView::new(window, cx))
            })
            .expect("failed to open window");
            perf::mark("window open");
            ui::app_icon::apply(cx);
            links::register_scheme();
            perf::mark("icon");
            if let Some(mut rx) = incoming {
                cx.spawn(async move |cx| {
                    use futures::StreamExt;
                    while let Some(arg) = rx.next().await {
                        cx.update(|cx| {
                            let pip = ui::pip::handle(cx);
                            let Some(main) = cx.windows().into_iter().find(|w| Some(*w) != pip)
                            else {
                                return;
                            };
                            let _ = main.update(cx, |_, window, cx| {
                                os_desktop::show_main_window(window);
                                ui::app::restore_window(window);
                                window.activate_window();
                                ui::app::handle_deep_link(&arg, window, cx);
                            });
                        });
                    }
                })
                .detach();
            }
            if let Some(mut rx) = desktop_events {
                cx.spawn(async move |cx| {
                    use futures::StreamExt;
                    while let Some(ev) = rx.next().await {
                        cx.update(|cx| {
                            let pip = ui::pip::handle(cx);
                            let main = cx.windows().into_iter().find(|w| Some(*w) != pip);
                            match ev {
                                os_desktop::DesktopEvent::ToggleWindow => {
                                    if let Some(w) = main {
                                        let _ = w.update(cx, |_, window, _| {
                                            os_desktop::toggle_main_window(window);
                                        });
                                    }
                                }
                                os_desktop::DesktopEvent::ShowWindow => {
                                    if let Some(w) = main {
                                        let _ = w.update(cx, |_, window, _| {
                                            os_desktop::show_main_window(window);
                                            window.activate_window();
                                        });
                                    }
                                }
                                os_desktop::DesktopEvent::PlayPause => {
                                    player::controller::player(cx).update(cx, |p, cx| {
                                        p.toggle_pause();
                                        cx.notify();
                                    });
                                }
                                os_desktop::DesktopEvent::Next => {
                                    if let Some(w) = main {
                                        let _ = w.update(cx, |_, window, cx| {
                                            ui::app::play_next(window, cx)
                                        });
                                    }
                                }
                                os_desktop::DesktopEvent::Prev => {
                                    player::controller::player(cx)
                                        .update(cx, |p, cx| p.play_prev(cx));
                                }
                                os_desktop::DesktopEvent::Stop => {
                                    player::controller::player(cx).update(cx, |p, cx| {
                                        p.set_paused(true);
                                        cx.notify();
                                    });
                                }
                                os_desktop::DesktopEvent::ToggleMute => {
                                    player::controller::player(cx).update(cx, |p, cx| {
                                        p.toggle_mute();
                                        cx.notify();
                                    });
                                }
                                os_desktop::DesktopEvent::Quit => {
                                    os_desktop::mark_quitting();
                                    if let Some(w) = ui::app::main_window(cx) {
                                        let _ = w.update(cx, |_, window, _| {
                                            save_window_bounds(window);
                                        });
                                    }
                                    player::controller::player(cx).update(cx, |p, _| {
                                        p.save_progress(true);
                                        if let Some(v) = &p.video
                                            && !v.id.starts_with("local:")
                                        {
                                            crate::api::web::flush_stop(&v.id, p.time);
                                        }
                                    });
                                    remote::stop();
                                    os_desktop::shutdown();
                                    cx.quit();
                                }
                            }
                        });
                    }
                })
                .detach();
            }
            if let Some(mut rx) = remote_events {
                cx.spawn(async move |cx| {
                    use futures::StreamExt;
                    while let Some(cmd) = rx.next().await {
                        cx.update(|cx| {
                            let main = ui::app::main_window(cx);
                            match cmd {
                                remote::RemoteCommand::PlayVideo { video, start_secs } => {
                                    if let Some(w) = main {
                                        let title = video.title.clone();
                                        let vid = video.id.clone();
                                        let same_video = player::controller::player(cx)
                                            .read(cx)
                                            .video
                                            .as_ref()
                                            .map(|v| v.id == vid)
                                            .unwrap_or(false);
                                        if same_video {
                                            player::controller::player(cx).update(cx, |p, cx| {
                                                if p.eof || start_secs.is_some() || p.paused {
                                                    p.seek_to(start_secs.unwrap_or(0.0));
                                                    p.set_paused(false);
                                                    cx.notify();
                                                }
                                            });
                                        }
                                        let _ = w.update(cx, |_, window, cx| {
                                            os_desktop::show_main_window(window);
                                            ui::app::restore_window(window);
                                            window.activate_window();
                                            ui::app::navigate_direct(
                                                ui::app::Route::Watch {
                                                    id: vid,
                                                    playlist: None,
                                                    start: start_secs,
                                                },
                                                window,
                                                cx,
                                            );
                                        });
                                        ui::toast(cx, format!("Remote: Playing {title}"));
                                    }
                                }
                                remote::RemoteCommand::QueueNext(v) => {
                                    let title = v.title.clone();
                                    player::controller::enqueue_next(v, cx);
                                    ui::toast(cx, format!("Remote queue next: {title}"));
                                }
                                remote::RemoteCommand::QueueAdd(v) => {
                                    let title = v.title.clone();
                                    player::controller::enqueue(v, cx);
                                    ui::toast(cx, format!("Remote queued: {title}"));
                                }
                                remote::RemoteCommand::QueuePlayIndex(idx) => {
                                    player::controller::player(cx)
                                        .update(cx, |p, cx| p.play_queue_index(idx, cx));
                                }
                                remote::RemoteCommand::QueueRemove(idx) => {
                                    player::controller::player(cx)
                                        .update(cx, |p, cx| p.queue_remove_at(idx, cx));
                                }
                                remote::RemoteCommand::QueueClear => {
                                    player::controller::player(cx).update(cx, |p, cx| {
                                        p.clear_queue_with_undo(cx);
                                    });
                                }
                                remote::RemoteCommand::TogglePause => {
                                    player::controller::player(cx).update(cx, |p, cx| {
                                        p.toggle_pause();
                                        cx.notify();
                                    });
                                }
                                remote::RemoteCommand::Play => {
                                    player::controller::player(cx).update(cx, |p, cx| {
                                        p.set_paused(false);
                                        cx.notify();
                                    });
                                }
                                remote::RemoteCommand::Pause => {
                                    player::controller::player(cx).update(cx, |p, cx| {
                                        p.set_paused(true);
                                        cx.notify();
                                    });
                                }
                                remote::RemoteCommand::Stop => {
                                    player::controller::player(cx).update(cx, |p, cx| p.stop(cx));
                                }
                                remote::RemoteCommand::SeekTo(secs) => {
                                    player::controller::player(cx).update(cx, |p, cx| {
                                        p.seek_to(secs);
                                        cx.notify();
                                    });
                                }
                                remote::RemoteCommand::SeekBy(delta) => {
                                    player::controller::player(cx).update(cx, |p, cx| {
                                        p.seek_by(delta);
                                        cx.notify();
                                    });
                                }
                                remote::RemoteCommand::Next => {
                                    if let Some(w) = main {
                                        let _ = w.update(cx, |_, window, cx| {
                                            ui::app::play_next(window, cx)
                                        });
                                    }
                                }
                                remote::RemoteCommand::Prev => {
                                    player::controller::player(cx)
                                        .update(cx, |p, cx| p.play_prev(cx));
                                }
                                remote::RemoteCommand::SetVolume(vol) => {
                                    player::controller::player(cx).update(cx, |p, cx| {
                                        p.set_volume(vol);
                                        cx.notify();
                                    });
                                }
                                remote::RemoteCommand::ToggleMute => {
                                    player::controller::player(cx).update(cx, |p, cx| {
                                        p.toggle_mute();
                                        cx.notify();
                                    });
                                }
                                remote::RemoteCommand::SetSpeed(sp) => {
                                    player::controller::player(cx).update(cx, |p, cx| {
                                        p.set_speed(sp);
                                        cx.notify();
                                    });
                                }
                                remote::RemoteCommand::ToggleLoop => {
                                    player::controller::player(cx).update(cx, |p, cx| {
                                        let next = !p.loop_video;
                                        p.set_loop(next);
                                        cx.notify();
                                    });
                                }
                                remote::RemoteCommand::ToggleAudioOnly => {
                                    player::controller::player(cx).update(cx, |p, cx| {
                                        let next = !p.audio_only;
                                        p.set_audio_only(next, cx);
                                    });
                                }
                                remote::RemoteCommand::ToggleFullscreen => {
                                    if let Some(w) = main {
                                        let _ = w.update(cx, |_, window, cx| {
                                            ui::app::toggle_fullscreen(window, cx)
                                        });
                                    }
                                }
                                remote::RemoteCommand::Search(q) => {
                                    if let Some(w) = main {
                                        let _ = w.update(cx, |_, window, cx| {
                                            os_desktop::show_main_window(window);
                                            ui::app::restore_window(window);
                                            window.activate_window();
                                            ui::app::navigate_direct(
                                                ui::app::Route::Search(q),
                                                window,
                                                cx,
                                            );
                                        });
                                    }
                                }
                            }
                        });
                    }
                })
                .detach();

                cx.spawn(async move |cx| {
                    loop {
                        cx.background_executor()
                            .timer(std::time::Duration::from_millis(450))
                            .await;
                        if !store::settings_snapshot().remote_enabled {
                            continue;
                        }
                        cx.update(|cx| {
                            let pl = player::controller::player(cx).read(cx);
                            let v = pl.video.as_ref();
                            let snap = remote::RemotePlayerState {
                                device_name: remote::device_display_name(),
                                video_id: v.map(|x| x.id.clone()),
                                title: v.map(|x| x.title.clone()).unwrap_or_default(),
                                channel_name: v.map(|x| x.channel_name.clone()).unwrap_or_default(),
                                thumbnail: v.map(|x| x.thumbnail.clone()).unwrap_or_default(),
                                is_playing: v.is_some() && !pl.paused,
                                paused: pl.paused,
                                loading: pl.loading,
                                time_secs: pl.time,
                                duration_secs: pl.duration,
                                volume: pl.volume,
                                muted: pl.muted,
                                speed: pl.speed,
                                quality: pl.quality,
                                active_height: pl.current_height(),
                                loop_video: pl.loop_video,
                                audio_only: pl.audio_only,
                                queue_pos: pl.queue_pos,
                                queue: pl
                                    .queue
                                    .iter()
                                    .map(|q| remote::RemoteQueueItem {
                                        id: q.id.clone(),
                                        title: q.title.clone(),
                                        channel_name: q.channel_name.clone(),
                                        thumbnail: q.thumbnail.clone(),
                                        duration_text: q.duration_text.clone(),
                                    })
                                    .collect(),
                            };
                            remote::update_state(snap);
                        });
                    }
                })
                .detach();
            }
            cx.on_window_closed(|cx, _| {
                // the picture-in-picture window alone doesn't keep the app running
                let pip = ui::pip::handle(cx);
                if cx.windows().iter().all(|w| Some(*w) == pip) {
                    os_desktop::mark_quitting();
                    player::controller::player(cx).update(cx, |p, _| {
                        p.save_progress(true);
                        if let Some(v) = &p.video
                            && !v.id.starts_with("local:")
                        {
                            crate::api::web::flush_stop(&v.id, p.time);
                        }
                    });
                    remote::stop();
                    os_desktop::shutdown();
                    cx.quit();
                }
            })
            .detach();
        });
}
