use crate::store;
use crate::ui::app::{Route, confirm, navigate, prompt_text};
use crate::ui::cards::*;
use crate::ui::widgets::*;
use crate::ui::*;
use gpui_kit::component::input::{Input, InputState};

#[derive(Clone, Copy, PartialEq)]
enum HistTab {
    Account,
    Device,
    Searches,
}

pub struct HistoryPage {
    filter: Entity<InputState>,
    scroll: ScrollHandle,
    limit: usize,
    tab: HistTab,
    show_insights: bool,
    /// the signed-in account's YouTube watch history
    yt: Option<Load<Vec<crate::api::types::VideoItem>>>,
    yt_cont: Option<String>,
    yt_loading_more: bool,
    yt_serial: u64,
}

fn only_videos(
    items: Vec<crate::api::types::Item>,
) -> impl Iterator<Item = crate::api::types::VideoItem> {
    items.into_iter().filter_map(|i| {
        if let crate::api::types::Item::Video(v) = i {
            Some(v)
        } else {
            None
        }
    })
}

impl HistoryPage {
    pub(crate) fn input_focused(&self, window: &Window, cx: &App) -> bool {
        self.filter.read(cx).focus_handle(cx).is_focused(window)
    }

    pub fn new(window: &mut Window, cx: &mut Context<Self>) -> Self {
        let filter = cx.new(|cx| InputState::new(window, cx).placeholder("Search history"));
        cx.observe(&filter, |_, _, cx| cx.notify()).detach();
        let signed_in = crate::api::auth::signed_in();
        let mut s = Self {
            filter,
            scroll: ScrollHandle::new(),
            limit: 100,
            tab: if signed_in {
                HistTab::Account
            } else {
                HistTab::Device
            },
            show_insights: true,
            yt: None,
            yt_cont: None,
            yt_loading_more: false,
            yt_serial: 0,
        };
        if signed_in {
            s.refresh_yt(cx);
        }
        s
    }

    fn refresh_yt(&mut self, cx: &mut Context<Self>) {
        if !crate::api::auth::signed_in() {
            return;
        }
        crate::ui::app::sync_account_history(cx);
        self.yt_serial += 1;
        let serial = self.yt_serial;
        self.yt_cont = None;
        self.yt_loading_more = false;
        self.yt = Some(Load::Loading);
        cx.spawn(async move |this, cx| {
            let res = blocking(crate::api::auth::history).await;
            let _ = this.update(cx, |t, cx| {
                if t.yt_serial != serial {
                    return;
                }
                t.yt = Some(match res {
                    Ok(page) => {
                        t.yt_cont = page.continuation;
                        Load::Ready(only_videos(page.items).collect())
                    }
                    Err(e) => Load::Error(e.to_string()),
                });
                cx.notify();
            });
        })
        .detach();
        cx.notify();
    }

    fn load_more_yt(&mut self, cx: &mut Context<Self>) {
        let Some(tok) = self.yt_cont.take() else {
            self.yt_loading_more = false;
            return;
        };
        let serial = self.yt_serial;
        cx.spawn(async move |this, cx| {
            let res = blocking(move || crate::api::auth::browse_continue(&tok)).await;
            let _ = this.update(cx, |t, cx| {
                if t.yt_serial != serial {
                    return;
                }
                t.yt_loading_more = false;
                if let Ok(page) = res {
                    t.yt_cont = page.continuation;
                    if let Some(Load::Ready(list)) = &mut t.yt {
                        let seen: std::collections::HashSet<String> =
                            list.iter().map(|v| v.id.clone()).collect();
                        list.extend(only_videos(page.items).filter(|v| !seen.contains(&v.id)));
                    }
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn account_list(&mut self, q: &str, thumb_w: Pixels, cx: &mut Context<Self>) -> Div {
        let mut list = div().flex().flex_col().gap_4().flex_1().min_w_0();
        let has_more = self.yt_cont.is_some();
        let shown: Vec<crate::api::types::VideoItem> = match &self.yt {
            None => {
                return list.child(empty_state(
                    "history",
                    "Sign in to see your YouTube watch history",
                    "",
                    cx,
                ));
            }
            Some(Load::Loading) => return list.child(loading_row(cx)),
            Some(Load::Error(e)) => {
                let e = e.clone();
                return list.child(empty_state(
                    "cloud-off",
                    "Could not load your YouTube history",
                    &e,
                    cx,
                ));
            }
            Some(Load::Ready(videos)) => {
                let ql = q.to_lowercase();
                videos
                    .iter()
                    .filter(|v| {
                        ql.is_empty()
                            || v.title.to_lowercase().contains(&ql)
                            || v.channel_name.to_lowercase().contains(&ql)
                    })
                    .cloned()
                    .collect()
            }
        };
        if shown.is_empty() {
            list = list.child(empty_state(
                "history",
                if q.is_empty() {
                    "Your YouTube watch history is empty"
                } else {
                    "No matches"
                },
                "",
                cx,
            ));
        }
        for v in &shown {
            let id = v.id.clone();
            list = list.child(
                div()
                    .flex()
                    .items_start()
                    .gap_2()
                    .child(div().flex_1().min_w_0().child(video_row(v, thumb_w, cx)))
                    .child(
                        icon_button(SharedString::from(format!("yhx-{}", v.id)), "x", cx).on_click(
                            cx.listener(move |this, _, _, cx| {
                                cx.stop_propagation();
                                this.remove_account_entry(id.clone(), cx);
                            }),
                        ),
                    ),
            );
        }
        if has_more {
            list = list.child(loading_row(cx));
        }
        list
    }

    /// Removes an entry from the YouTube history (and this device's only after remote succeeds).
    fn remove_account_entry(&mut self, id: String, cx: &mut Context<Self>) {
        let Some(Load::Ready(list)) = &mut self.yt else {
            return;
        };
        let Some(pos) = list.iter().position(|v| v.id == id) else {
            return;
        };
        let removed = list.remove(pos);
        cx.notify();
        cx.spawn(async move |this, cx| {
            let id2 = id.clone();
            let res = blocking(move || crate::api::auth::remove_from_history(&id2)).await;
            let _ = this.update(cx, |t, cx| match res {
                Ok(()) => {
                    store::history_remove(&id);
                    cx.default_global::<Watched>().0.remove(&id);
                    toast(cx, "Removed from watch history");
                    cx.notify();
                }
                Err(e) => {
                    if let Some(Load::Ready(list)) = &mut t.yt {
                        list.insert(pos.min(list.len()), removed);
                    }
                    toast(
                        cx,
                        format!(
                            "Couldn't remove it from YouTube: {}",
                            crate::ui::friendly_error(&e.to_string())
                        ),
                    );
                    cx.notify();
                }
            });
        })
        .detach();
    }

    fn search_list(&mut self, q: &str, cx: &mut Context<Self>) -> Div {
        let p = pal(cx);
        let mut list = div().flex().flex_col().gap_1().flex_1().min_w_0();
        let ql = q.to_lowercase();
        let items: Vec<String> = store::search_history("", 500)
            .into_iter()
            .filter(|s| ql.is_empty() || s.to_lowercase().contains(&ql))
            .collect();
        if items.is_empty() {
            return list.child(empty_state(
                "search",
                if q.is_empty() {
                    "No searches yet"
                } else {
                    "No matches"
                },
                "Searches made in this app show here",
                cx,
            ));
        }
        for (i, item) in items.into_iter().enumerate() {
            let (a, b) = (item.clone(), item.clone());
            list = list.child(
                div()
                    .id(SharedString::from(format!("sh-{i}")))
                    .flex()
                    .items_center()
                    .gap_3()
                    .px_3()
                    .py_2()
                    .rounded_lg()
                    .cursor_pointer()
                    .hover(|d| d.bg(p.hover))
                    .on_click(move |_, window, cx| navigate(Route::Search(a.clone()), window, cx))
                    .child(icon("history").size_4().text_color(p.text2))
                    .child(
                        div()
                            .flex_1()
                            .min_w_0()
                            .truncate()
                            .text_color(p.text)
                            .child(item),
                    )
                    .child(
                        icon_button(SharedString::from(format!("shx-{i}")), "x", cx).on_click(
                            cx.listener(move |_, _, _, cx| {
                                cx.stop_propagation();
                                store::search_history_remove(&b);
                                cx.notify();
                            }),
                        ),
                    ),
            );
        }
        list
    }
}

fn loading_row(cx: &App) -> Div {
    let p = pal(cx);
    div()
        .py_6()
        .flex()
        .justify_center()
        .text_color(p.text2)
        .child("Loading…")
}

impl Render for HistoryPage {
    fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let p = pal(cx);
        let s = store::settings_snapshot();
        let q = self.filter.read(cx).value().to_string();
        let mut entries = if self.tab == HistTab::Device {
            store::history_list(&q, self.limit)
        } else {
            Vec::new()
        };
        if near_bottom(&self.scroll, 800.0) {
            match self.tab {
                HistTab::Device if entries.len() >= self.limit => {
                    self.limit += 100;
                    entries = store::history_list(&q, self.limit);
                }
                HistTab::Account if !self.yt_loading_more && self.yt_cont.is_some() => {
                    self.yt_loading_more = true;
                    cx.defer_in_entity(|t, cx| t.load_more_yt(cx));
                }
                _ => {}
            }
        }
        let width = content_width(cx).min(px(1100.));
        let narrow = width < px(960. * s.ui_scale.clamp(0.75, 1.5));
        let thumb_w = if narrow { px(168.) } else { px(246.) };
        let signed_in = crate::api::auth::signed_in();
        let mut tabs = div().flex().flex_wrap().gap_2();
        let tab_defs: Vec<(HistTab, &str)> = if signed_in {
            vec![
                (HistTab::Account, "YouTube history"),
                (HistTab::Device, "On this device"),
                (HistTab::Searches, "Searches"),
            ]
        } else {
            vec![
                (HistTab::Device, "Watched"),
                (HistTab::Searches, "Searches"),
            ]
        };
        for (t, label) in tab_defs {
            tabs = tabs.child(
                chip(
                    SharedString::from(format!("ht-{label}")),
                    label,
                    self.tab == t,
                    cx,
                )
                .on_click(cx.listener(move |this, _, _, cx| {
                    this.tab = t;
                    cx.notify();
                })),
            );
        }
        let mut list = div().flex().flex_col().gap_4().flex_1().min_w_0();
        let mut cur_day = String::new();
        for h in &entries {
            let day = chrono::DateTime::from_timestamp(h.watched_at, 0)
                .map(|d| {
                    d.with_timezone(&chrono::Local)
                        .format("%A, %B %-d, %Y")
                        .to_string()
                })
                .unwrap_or_default();
            if day != cur_day {
                list = list.child(
                    div()
                        .pt_4()
                        .text_lg()
                        .font_weight(FontWeight::BOLD)
                        .text_color(p.text)
                        .child(day.clone()),
                );
                cur_day = day;
            }
            let id = h.video.id.clone();
            list = list.child(
                div()
                    .flex()
                    .items_start()
                    .gap_2()
                    .child(
                        div()
                            .flex_1()
                            .min_w_0()
                            .child(video_row(&h.video, thumb_w, cx)),
                    )
                    .child(
                        icon_button(SharedString::from(format!("hx-{}", h.video.id)), "x", cx)
                            .on_click(cx.listener(move |_, _, _, cx| {
                                cx.stop_propagation();
                                store::history_remove(&id);
                                cx.default_global::<Watched>().0.remove(&id);
                                crate::ui::app::refresh_all_pages(cx);
                            })),
                    ),
            );
        }
        if self.tab == HistTab::Account {
            list = self.account_list(&q, thumb_w, cx);
        } else if self.tab == HistTab::Searches {
            list = self.search_list(&q, cx);
        } else if entries.is_empty() {
            list = list.child(empty_state(
                "history",
                if q.is_empty() {
                    "Your watch history is empty"
                } else {
                    "No matches"
                },
                "",
                cx,
            ));
        }
        let side = div()
            .flex()
            .flex_col()
            .gap_4()
            .w(px(320.))
            .when(narrow, |d| d.w_full())
            .flex_none()
            .child(div().flex().items_center().gap_2().border_b_1().border_color(p.border).pb_1().child(icon("search").size_4().text_color(p.text2)).child(Input::new(&self.filter).appearance(false).cleanable(true)))
            .when(signed_in && self.tab == HistTab::Account, |d| {
                d.child(
                    pill("h-refresh-yt", Some("refresh-cw"), "Refresh history", cx)
                        .on_click(cx.listener(|this, _, _, cx| this.refresh_yt(cx))),
                )
            })
            .child(
                pill("h-clear", Some("trash-2"), "Clear all watch history", cx).on_click(|_, window, cx| {
                    confirm("Clear watch history?", "All watch history on this device and resume positions will be deleted.", "Clear", window, cx, |_, cx| {
                        store::history_clear();
                        cx.default_global::<Watched>().0.clear();
                        crate::ui::app::refresh_all_pages(cx);
                    });
                }),
            )
            .child(
                pill("h-pause", Some(if s.history_enabled { "pause" } else { "play" }), if s.history_enabled { "Pause watch history" } else { "Turn on watch history" }, cx).on_click(cx.listener(|_, _, _, cx| {
                    store::update_settings(|s| s.history_enabled ^= true);
                    cx.notify();
                })),
            )
            .child(
                pill("h-search", Some("search-x"), "Clear search history", cx).on_click(cx.listener(|_, _, _, cx| {
                    store::search_history_clear();
                    toast(cx, "Search history cleared");
                    cx.notify();
                })),
            );
        let insights = self
            .show_insights
            .then(store::watch_insights)
            .filter(|i| i.total_videos > 0);
        let fmt_time = |secs: f64| {
            let s = secs.max(0.0) as u64;
            let h = s / 3600;
            let m = (s % 3600) / 60;
            if h > 0 {
                format!("{h}h {m}m")
            } else {
                format!("{m}m")
            }
        };
        let insights_card = insights.map(|ins| {
            let kpi = |ic: &'static str, label: &'static str, val: String| {
                div()
                    .flex_1()
                    .min_w(px(140.))
                    .p_3()
                    .rounded_xl()
                    .bg(p.bg)
                    .border_1()
                    .border_color(p.border)
                    .flex()
                    .flex_col()
                    .gap_1()
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .gap_1p5()
                            .text_xs()
                            .text_color(p.text2)
                            .child(icon(ic).size_3p5().text_color(p.accent))
                            .child(label),
                    )
                    .child(
                        div()
                            .text_lg()
                            .font_weight(FontWeight::BOLD)
                            .text_color(p.text)
                            .child(val),
                    )
            };
            let max_ch_secs = ins
                .top_channels
                .first()
                .map(|c| c.watched_secs.max(1.0))
                .unwrap_or(1.0);
            div()
                .flex()
                .flex_col()
                .gap_3()
                .p_4()
                .rounded_2xl()
                .bg(p.surface)
                .border_1()
                .border_color(p.border)
                .child(
                    div().flex().items_center().justify_between().child(
                        div()
                            .flex()
                            .items_center()
                            .gap_2()
                            .child(icon("chart-column").size_4().text_color(p.accent))
                            .child(
                                div()
                                    .text_base()
                                    .font_weight(FontWeight::BOLD)
                                    .text_color(p.text)
                                    .child(crate::i18n::t("hist.insights")),
                            ),
                    ),
                )
                .child(
                    div()
                        .flex()
                        .flex_wrap()
                        .gap_3()
                        .child(kpi(
                            "play",
                            crate::i18n::t("hist.videos"),
                            ins.total_videos.to_string(),
                        ))
                        .child(kpi(
                            "clock",
                            crate::i18n::t("hist.watch_time"),
                            fmt_time(ins.total_watched_secs),
                        ))
                        .child(kpi(
                            "award",
                            crate::i18n::t("hist.completed"),
                            ins.completed_videos.to_string(),
                        ))
                        .child(kpi(
                            "flame",
                            crate::i18n::t("hist.streak"),
                            format!("{}d", ins.streak_days),
                        )),
                )
                .when(!ins.top_channels.is_empty(), |d| {
                    d.child(
                        div()
                            .flex()
                            .flex_col()
                            .gap_1p5()
                            .pt_1()
                            .child(
                                div()
                                    .text_xs()
                                    .font_weight(FontWeight::SEMIBOLD)
                                    .text_color(p.text2)
                                    .child(crate::i18n::t("hist.top_channels")),
                            )
                            .children(ins.top_channels.iter().map(|ch| {
                                let ratio = (ch.watched_secs / max_ch_secs).clamp(0.06, 1.0) as f32;
                                div()
                                    .flex()
                                    .items_center()
                                    .gap_3()
                                    .child(
                                        div()
                                            .w(px(160.))
                                            .text_xs()
                                            .text_color(p.text)
                                            .truncate()
                                            .child(ch.channel_name.clone()),
                                    )
                                    .child(
                                        div().flex_1().h(px(6.)).rounded_full().bg(p.chip).child(
                                            div()
                                                .h_full()
                                                .w(relative(ratio))
                                                .rounded_full()
                                                .bg(p.accent),
                                        ),
                                    )
                                    .child(
                                        div()
                                            .w(px(88.))
                                            .flex_none()
                                            .text_right()
                                            .text_xs()
                                            .text_color(p.text2)
                                            .child(format!(
                                                "{} • {}",
                                                ch.videos,
                                                fmt_time(ch.watched_secs)
                                            )),
                                    )
                            })),
                    )
                })
                .when(!ins.daily_activity.is_empty(), |d| {
                    let mut weeks = div().flex().flex_wrap().gap_1();
                    for chunk in ins.daily_activity.chunks(7) {
                        let mut col = div().flex().flex_col().gap_1();
                        for &(_day, count) in chunk {
                            let bg = match count {
                                0 => p.chip,
                                1 => p.accent.opacity(0.35),
                                2..=3 => p.accent.opacity(0.65),
                                _ => p.accent,
                            };
                            col = col.child(div().size(px(10.)).rounded_sm().bg(bg));
                        }
                        weeks = weeks.child(col);
                    }
                    d.child(
                        div()
                            .flex()
                            .flex_col()
                            .gap_1p5()
                            .pt_1()
                            .child(
                                div()
                                    .text_xs()
                                    .font_weight(FontWeight::SEMIBOLD)
                                    .text_color(p.text2)
                                    .child(crate::i18n::t("hist.activity")),
                            )
                            .child(weeks),
                    )
                })
        });
        page_scroll("hist-scroll", &self.scroll).child(
            div().flex().justify_center().px_6().pt_6().pb_24().child(
                div()
                    .w(width)
                    .flex()
                    .flex_col()
                    .gap_4()
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .justify_between()
                            .flex_wrap()
                            .gap_2()
                            .child(section_title(crate::i18n::t("nav.history"), cx).text_3xl())
                            .child(
                                pill(
                                    "h-insights",
                                    Some("chart-column"),
                                    if self.show_insights {
                                        crate::i18n::t("hist.hide_insights")
                                    } else {
                                        crate::i18n::t("hist.show_insights")
                                    },
                                    cx,
                                )
                                .on_click(cx.listener(
                                    |this, _, _, cx| {
                                        this.show_insights ^= true;
                                        cx.notify();
                                    },
                                )),
                            ),
                    )
                    .child(tabs)
                    .children(insights_card)
                    .child(if narrow {
                        div().flex().flex_col().gap_6().child(side).child(list)
                    } else {
                        div().flex().gap_8().child(list).child(side)
                    }),
            ),
        )
    }
}

pub struct LibraryPage {
    scroll: ScrollHandle,
    /// the signed-in account's YouTube playlists
    yt: Option<Load<Vec<crate::api::types::PlaylistItem>>>,
    note_filter: Entity<InputState>,
    _note_sub: Subscription,
    note_tag: &'static str,
}

impl LibraryPage {
    pub(crate) fn input_focused(&self, window: &Window, cx: &App) -> bool {
        self.note_filter
            .read(cx)
            .focus_handle(cx)
            .is_focused(window)
    }

    pub fn new(window: &mut Window, cx: &mut Context<Self>) -> Self {
        let note_filter = cx
            .new(|cx| InputState::new(window, cx).placeholder(crate::i18n::t("lib.search_notes")));
        let note_sub = cx.observe(&note_filter, |_, _, cx| cx.notify());
        let mut s = Self {
            scroll: ScrollHandle::new(),
            yt: None,
            note_filter,
            _note_sub: note_sub,
            note_tag: "",
        };
        if crate::api::auth::signed_in() {
            s.yt = Some(Load::Loading);
            cx.spawn(async move |this, cx| {
                let res = blocking(crate::api::auth::my_playlists).await;
                let _ = this.update(cx, |t, cx| {
                    t.yt = Some(match res {
                        Ok(l) => Load::Ready(l),
                        Err(e) => Load::Error(e.to_string()),
                    });
                    cx.notify();
                });
            })
            .detach();
        }
        s
    }
}

impl Render for LibraryPage {
    fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let p = pal(cx);
        let width = content_width(cx);
        let (_, w) = grid_columns(width, 260.0);
        let pls = store::playlists();
        let mut cards: Vec<AnyElement> = pls
            .iter()
            .map(|pl| {
                let id = pl.id;
                div()
                    .id(SharedString::from(format!("lp-{id}")))
                    .flex()
                    .flex_col()
                    .gap_2()
                    .w(w)
                    .cursor_pointer()
                    .on_click(move |_, window, cx| navigate(Route::LocalPlaylist(id), window, cx))
                    .child(playlist_thumb(
                        pl.thumbnail.clone(),
                        Some(format!("{} videos", pl.count)),
                        w,
                        w * (9. / 16.),
                        cx,
                    ))
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .gap_2()
                            .when(pl.protected, |d| {
                                d.child(
                                    icon(if pl.name == "Watch later" {
                                        "clock"
                                    } else {
                                        "heart"
                                    })
                                    .size_4()
                                    .text_color(p.text2),
                                )
                            })
                            .child(
                                div()
                                    .text_base()
                                    .font_weight(FontWeight::SEMIBOLD)
                                    .text_color(p.text)
                                    .child(pl.name.clone()),
                            ),
                    )
                    .child(div().text_xs().text_color(p.text2).child("Local • Private"))
                    .into_any_element()
            })
            .collect();
        cards.push(
            div()
                .id("lp-new")
                .flex()
                .flex_col()
                .items_center()
                .justify_center()
                .gap_2()
                .w(w)
                .h(w * (9. / 16.))
                .rounded_xl()
                .border_2()
                .border_dashed()
                .border_color(p.border)
                .cursor_pointer()
                .hover(move |s| s.bg(p.surface))
                .child(icon("plus").size_8().text_color(p.text2))
                .child(div().text_sm().text_color(p.text2).child("New playlist"))
                .on_click(|_, window, cx| {
                    prompt_text(
                        "New playlist",
                        "Playlist name",
                        window,
                        cx,
                        |name, _, cx| {
                            store::playlist_create(&name);
                            crate::ui::app::refresh_all_pages(cx);
                        },
                    );
                })
                .into_any_element(),
        );
        let saved = store::saved_playlists();
        let note_q = self.note_filter.read(cx).value().trim().to_string();
        let all_notes = store::video_notes_all(&note_q, 60);
        let note_tag = self.note_tag;
        let notes: Vec<_> = all_notes
            .into_iter()
            .filter(|n| note_tag.is_empty() || n.note.starts_with(note_tag))
            .collect();
        let notes_md_export: Option<String> = (!notes.is_empty()).then(|| {
            let mut out = String::from("# WeTube Stream — All Notes & Bookmarks\n\n");
            for n in &notes {
                let secs = n.timestamp_secs.max(0.0) as u64;
                let ts = crate::api::json::format_duration(secs);
                let title = if n.video_title.is_empty() {
                    &n.video_id
                } else {
                    &n.video_title
                };
                out.push_str(&format!(
                    "- **{title}** ([{ts}](https://youtu.be/{}?t={secs})): {}\n",
                    n.video_id, n.note
                ));
            }
            out
        });
        let has_any_notes = !store::video_notes_all("", 1).is_empty();
        let history: Vec<_> = store::history_list("", 12)
            .into_iter()
            .map(|h| h.video)
            .collect();
        let (_, hw) = grid_columns(width, 220.0);
        page_scroll("lib-scroll", &self.scroll).child(
            div()
                .flex()
                .flex_col()
                .gap_10()
                .px_6()
                .pt_6()
                .pb_24()
                .when(!history.is_empty(), |d| {
                    d.child(
                        div()
                            .flex()
                            .flex_col()
                            .gap_4()
                            .child(
                                div()
                                    .flex()
                                    .items_center()
                                    .justify_between()
                                    .child(section_title("History", cx))
                                    .child(pill("lib-hist", None, "View all", cx).on_click(
                                        |_, window, cx| navigate(Route::History, window, cx),
                                    )),
                            )
                            .child(div().flex().gap_4().overflow_hidden().children(
                                history.iter().take(6).map(|v| video_card(v, hw, true, cx)),
                            )),
                    )
                })
                .when_some(
                    self.yt.as_ref().map(|l| match l {
                        Load::Loading => spinner(cx).into_any_element(),
                        Load::Error(e) => div()
                            .text_sm()
                            .text_color(p.text2)
                            .child(format!("Could not load your YouTube playlists: {e}"))
                            .into_any_element(),
                        Load::Ready(l) if l.is_empty() => div()
                            .text_sm()
                            .text_color(p.text2)
                            .child("No playlists on your account yet")
                            .into_any_element(),
                        Load::Ready(l) => {
                            grid(l.iter().map(|pl| playlist_card(pl, w, cx)).collect(), width)
                                .into_any_element()
                        }
                    }),
                    |d, body| {
                        d.child(
                            div()
                                .flex()
                                .flex_col()
                                .gap_4()
                                .child(section_title("Your YouTube playlists", cx))
                                .child(body),
                        )
                    },
                )
                .child(
                    div()
                        .flex()
                        .flex_col()
                        .gap_4()
                        .child(section_title("On this computer", cx))
                        .child(grid(cards, width)),
                )
                .when(has_any_notes, |d| {
                    let note_cards =
                        notes
                            .into_iter()
                            .map(|n| {
                                let nid = n.id;
                                let vid = n.video_id.clone();
                                let ts = n.timestamp_secs;
                                div()
                                    .id(SharedString::from(format!("ln-{nid}")))
                                    .flex()
                                    .flex_col()
                                    .gap_2()
                                    .w(w)
                                    .p_3()
                                    .rounded_xl()
                                    .bg(p.surface)
                                    .border_1()
                                    .border_color(p.border)
                                    .cursor_pointer()
                                    .hover(move |s| s.bg(p.hover))
                                    .on_click(move |_, window, cx| {
                                        navigate(
                                            Route::Watch {
                                                id: vid.clone(),
                                                playlist: None,
                                                start: Some(ts),
                                            },
                                            window,
                                            cx,
                                        )
                                    })
                                    .child(
                                        div()
                                            .flex()
                                            .items_center()
                                            .justify_between()
                                            .gap_2()
                                            .child(
                                                div()
                                                    .px_2()
                                                    .py_0p5()
                                                    .rounded_full()
                                                    .bg(p.accent)
                                                    .text_xs()
                                                    .font_weight(FontWeight::SEMIBOLD)
                                                    .text_color(p.on_accent)
                                                    .child(crate::api::json::format_duration(
                                                        ts as u64,
                                                    )),
                                            )
                                            .child(
                                                icon_button(
                                                    SharedString::from(format!("lnd-{nid}")),
                                                    "trash-2",
                                                    cx,
                                                )
                                                .size_7()
                                                .on_click(move |_, _, cx| {
                                                    cx.stop_propagation();
                                                    store::video_note_delete(nid);
                                                    crate::player::controller::player(cx)
                                                        .update(cx, |p, _| {
                                                            p.refresh_note_markers()
                                                        });
                                                    crate::ui::app::refresh_all_pages(cx);
                                                }),
                                            ),
                                    )
                                    .child(
                                        div()
                                            .text_sm()
                                            .font_weight(FontWeight::SEMIBOLD)
                                            .text_color(p.text)
                                            .line_clamp(2)
                                            .child(n.note),
                                    )
                                    .child(div().text_xs().text_color(p.text2).truncate().child(
                                        if n.video_title.is_empty() {
                                            n.video_id
                                        } else {
                                            n.video_title
                                        },
                                    ))
                                    .into_any_element()
                            })
                            .collect();
                    let tag_bar = div()
                        .flex()
                        .flex_wrap()
                        .items_center()
                        .gap_2()
                        .child(
                            div()
                                .w(px(220.))
                                .max_w_full()
                                .px_3()
                                .h_8()
                                .flex()
                                .items_center()
                                .gap_2()
                                .rounded_full()
                                .bg(p.chip)
                                .child(icon("search").size_4().text_color(p.text2))
                                .child(
                                    div().flex_1().min_w_0().child(
                                        Input::new(&self.note_filter)
                                            .appearance(false)
                                            .cleanable(true),
                                    ),
                                ),
                        )
                        .children(
                            [
                                ("", "All"),
                                ("[key]", "Key"),
                                ("[quote]", "Quote"),
                                ("[code]", "Code"),
                            ]
                            .into_iter()
                            .enumerate()
                            .map(|(ti, (tag, lbl))| {
                                chip(
                                    SharedString::from(format!("lntg-{ti}")),
                                    lbl,
                                    note_tag == tag,
                                    cx,
                                )
                                .on_click(cx.listener(
                                    move |this, _, _, cx| {
                                        this.note_tag = tag;
                                        cx.notify();
                                    },
                                ))
                            }),
                        )
                        .when_some(notes_md_export, |el, md| {
                            el.child(
                                pill("lib-notes-exp", Some("copy"), "Export MD", cx).on_click(
                                    move |_, _, cx| {
                                        copy_to_clipboard_with_label(
                                            md.clone(),
                                            "All notes copied as Markdown",
                                            cx,
                                        );
                                    },
                                ),
                            )
                        });
                    d.child(
                        div()
                            .flex()
                            .flex_col()
                            .gap_4()
                            .child(
                                div()
                                    .flex()
                                    .flex_wrap()
                                    .items_center()
                                    .justify_between()
                                    .gap_3()
                                    .child(section_title(crate::i18n::t("lib.notes_section"), cx))
                                    .child(tag_bar),
                            )
                            .child(grid(note_cards, width)),
                    )
                })
                .when(!saved.is_empty(), |d| {
                    d.child(
                        div()
                            .flex()
                            .flex_col()
                            .gap_4()
                            .child(section_title("Saved playlists", cx))
                            .child(grid(
                                saved.iter().map(|pl| playlist_card(pl, w, cx)).collect(),
                                width,
                            )),
                    )
                }),
        )
    }
}
