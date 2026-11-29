use crate::downloads::{Downloads, JobStatus};
use crate::store;
use crate::ui::app::{Route, navigate};
use crate::ui::widgets::*;
use crate::ui::*;

pub struct DownloadsPage {
    scroll: ScrollHandle,
    filter: u8,
}

fn dir_storage_stats(dir: &str) -> (usize, u64) {
    let Ok(rd) = std::fs::read_dir(dir) else { return (0, 0) };
    let mut count = 0usize;
    let mut bytes = 0u64;
    for entry in rd.filter_map(Result::ok) {
        if let Ok(md) = entry.metadata() {
            if md.is_file() {
                count += 1;
                bytes = bytes.saturating_add(md.len());
            }
        }
    }
    (count, bytes)
}

impl DownloadsPage {
    pub fn new(_window: &mut Window, _cx: &mut Context<Self>) -> Self {
        Self { scroll: ScrollHandle::new(), filter: 0 }
    }
}

impl Render for DownloadsPage {
    fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let p = pal(cx);
        let narrow = content_width(cx) < px(760. * store::settings_snapshot().ui_scale.clamp(0.75, 1.5));
        let jobs = cx.default_global::<Downloads>().jobs.lock().clone();
        let active_n = jobs.iter().filter(|j| matches!(j.status, JobStatus::Running | JobStatus::Queued)).count();
        let done_n = jobs.iter().filter(|j| matches!(j.status, JobStatus::Done(_))).count();
        let failed_n = jobs.iter().filter(|j| matches!(j.status, JobStatus::Failed(_) | JobStatus::Cancelled)).count();
        let dir = store::settings_snapshot().download_dir.clone();
        let ytdlp = crate::api::streams::ytdlp_path().is_some();
        let mut list = div().flex().flex_col().gap_3();
        let shown: Vec<_> = jobs
            .iter()
            .rev()
            .filter(|j| match self.filter {
                1 => matches!(j.status, JobStatus::Running | JobStatus::Queued),
                2 => matches!(j.status, JobStatus::Done(_)),
                3 => matches!(j.status, JobStatus::Failed(_) | JobStatus::Cancelled),
                _ => true,
            })
            .collect();
        for j in &shown {
            let id = j.id;
            let vid = j.video.id.clone();
            let (status, color): (String, Hsla) = match &j.status {
                JobStatus::Queued => ("Queued".into(), p.text2),
                JobStatus::Running => (if j.detail.is_empty() { "Starting…".into() } else { j.detail.clone() }, p.text2),
                JobStatus::Done(path) => (format!("Saved to {path}"), p.success),
                JobStatus::Failed(e) => (format!("Failed: {e}"), p.danger),
                JobStatus::Cancelled => ("Cancelled".into(), p.text3),
            };
            let done_path = if let JobStatus::Done(path) = &j.status { Some(path.clone()) } else { None };
            let running = matches!(j.status, JobStatus::Running | JobStatus::Queued);
            let retryable = matches!(j.status, JobStatus::Failed(_) | JobStatus::Cancelled);
            let retry_v = j.video.clone();
            let retry_fmt = j.format.clone();
            list = list.child(
                div()
                    .flex()
                    .flex_wrap()
                    .items_center()
                    .gap_4()
                    .p_3()
                    .rounded_xl()
                    .border_1()
                    .border_color(p.border)
                    .bg(p.surface)
                    .child(
                        div()
                            .id(SharedString::from(format!("dlt-{id}")))
                            .focusable()
                            .tab_index(0)
                            .role(Role::Button)
                            .aria_label(format!("Watch {}", j.video.title))
                            .border_1()
                            .border_color(transparent_black())
                            .rounded_lg()
                            .focus_visible(move |s| s.border_color(p.text))
                            .cursor_pointer()
                            .on_click(move |_, window, cx| navigate(Route::Watch { id: vid.clone(), playlist: None, start: None }, window, cx))
                            .child(img(SharedString::from(j.video.thumbnail.clone())).w(px(160.)).h(px(90.)).rounded_lg().object_fit(ObjectFit::Cover)),
                    )
                    .child(
                        div()
                            .flex()
                            .flex_col()
                            .flex_1()
                            .min_w_0()
                            .when(narrow, |d| d.flex_none().w_full())
                            .gap_2()
                            .child(div().text_base().font_weight(FontWeight::SEMIBOLD).text_color(p.text).truncate().child(j.video.title.clone()))
                            .child(div().text_xs().text_color(p.text2).child(format!("{} • format: {}", j.video.channel_name, j.format)))
                            .when(running, |d| {
                                d.child(div().w_full().h(px(4.)).rounded_full().bg(p.hover).child(div().h_full().rounded_full().w(relative(j.progress.clamp(0.0, 1.0))).bg(p.accent)))
                            })
                            .child(div().text_xs().text_color(color).truncate().child(status)),
                    )
                    .when(running, |d| d.child(pill(SharedString::from(format!("dlc-{id}")), Some("x"), crate::i18n::t("dl.cancel"), cx).on_click(move |_, _, cx| crate::downloads::cancel(id, cx))))
                    .when(retryable, |d| d.child(pill(SharedString::from(format!("dlx-{id}")), Some("refresh-cw"), crate::i18n::t("dl.retry"), cx).on_click(move |_, _, cx| crate::downloads::start(retry_v.clone(), Some(retry_fmt.clone()), cx))))
                    .when_some(done_path, |d, path| {
                        let p2 = path.clone();
                        let p3 = path.clone();
                        let v_play = j.video.clone();
                        let vid_play = j.video.id.clone();
                        d.child(pill(SharedString::from(format!("dlplay-{id}")), Some("play"), crate::i18n::t("dl.play_here"), cx).on_click(move |_, window, cx| {
                            if !std::path::Path::new(&p3).exists() {
                                toast(cx, "Downloaded file not found");
                                return;
                            }
                            crate::player::controller::player(cx).update(cx, |pl, cx| {
                                pl.play_local_file(v_play.clone(), p3.clone(), cx);
                            });
                            navigate(Route::Watch { id: vid_play.clone(), playlist: None, start: None }, window, cx);
                        }))
                        .child(pill(SharedString::from(format!("dlo-{id}")), Some("external-link"), crate::i18n::t("dl.open"), cx).on_click(move |_, _, cx| crate::downloads::open_file(&path, cx)))
                            .child(icon_button(SharedString::from(format!("dlf-{id}")), "folder-open", cx).on_click(move |_, _, cx| crate::ui::app::reveal_in_folder(&p2, cx)))
                            .child(icon_button(SharedString::from(format!("dld-{id}")), "trash-2", cx).on_click(move |_, _, cx| crate::downloads::delete_file(id, cx)))
                    })
                    .when(!running, |d| d.child(icon_button(SharedString::from(format!("dlr-{id}")), "x", cx).on_click(move |_, _, cx| crate::downloads::remove(id, cx)))),
            );
        }
        if jobs.is_empty() {
            list = list.child(empty_state("download", "No downloads yet", "", cx));
        } else if shown.is_empty() {
            list = list.child(empty_state("download", "No downloads in this filter", "", cx));
        }
        let dir2 = dir.clone();
        let filters = div()
            .flex()
            .flex_wrap()
            .gap_2()
            .child(chip("dlf-0", format!("{} ({})", crate::i18n::t("dl.all"), jobs.len()), self.filter == 0, cx).on_click(cx.listener(|this, _, _, cx| { this.filter = 0; cx.notify(); })))
            .child(chip("dlf-1", format!("{} ({active_n})", crate::i18n::t("dl.active")), self.filter == 1, cx).on_click(cx.listener(|this, _, _, cx| { this.filter = 1; cx.notify(); })))
            .child(chip("dlf-2", format!("{} ({done_n})", crate::i18n::t("dl.completed")), self.filter == 2, cx).on_click(cx.listener(|this, _, _, cx| { this.filter = 2; cx.notify(); })))
            .child(chip("dlf-3", format!("{} ({failed_n})", crate::i18n::t("dl.failed")), self.filter == 3, cx).on_click(cx.listener(|this, _, _, cx| { this.filter = 3; cx.notify(); })));
        page_scroll("dl-scroll", &self.scroll).child(
            div().flex().justify_center().px_6().pt_6().pb_24().child(
                div()
                    .w_full()
                    .max_w(px(900.))
                    .min_w_0()
                    .flex()
                    .flex_col()
                    .gap_4()
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .justify_between()
                            .flex_wrap()
                            .gap_4()
                            .child(section_title(crate::i18n::t("nav.downloads"), cx).text_3xl())
                            .child(
                                div()
                                    .flex()
                                    .flex_wrap()
                                    .gap_2()
                                    .when(jobs.iter().any(|j| !matches!(j.status, JobStatus::Running | JobStatus::Queued)), |d| {
                                        d.child(pill("dl-clear", Some("list-x"), crate::i18n::t("dl.clear_list"), cx).on_click(|_, _, cx| crate::downloads::clear_history(cx)))
                                    })
                                    .child(pill("dl-change", Some("folder-cog"), crate::i18n::t("dl.change_folder"), cx).on_click(|_, _, cx| {
                                        let rx = cx.prompt_for_paths(PathPromptOptions { files: false, directories: true, multiple: false, prompt: Some("Save downloads here".into()) });
                                        cx.spawn(async move |cx| {
                                            if let Ok(Ok(Some(paths))) = rx.await {
                                                if let Some(d) = paths.into_iter().next() {
                                                    store::update_settings(|s| {
                                                        s.download_dir = d.to_string_lossy().into_owned();
                                                        s.download_dir_chosen = true;
                                                    });
                                                    let _ = cx.update(|cx| cx.refresh_windows());
                                                }
                                            }
                                        })
                                        .detach();
                                    }))
                                    .child(pill("dl-folder", Some("folder-open"), crate::i18n::t("dl.open_folder"), cx).on_click(move |_, _, _| {
                                        let _ = std::fs::create_dir_all(&dir2);
                                        let _ = open::that(&dir2);
                                    })),
                            ),
                    )
                    .child({
                        let (file_n, file_bytes) = dir_storage_stats(&dir);
                        let sz = store::format_bytes(file_bytes);
                        div().text_sm().text_color(p.text2).child(format!(
                            "Saving to {dir} ({file_n} files • {sz}). Engine: {}",
                            if ytdlp { "yt-dlp (all qualities, SponsorBlock chapters)" } else { "built-in (combined 360p/720p or audio only — install yt-dlp for more)" }
                        ))
                    })
                    .child(filters)
                    .child(list),
            ),
        )
    }
}
