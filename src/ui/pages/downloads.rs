use crate::api::types::VideoItem;
use crate::downloads::{Downloads, JobStatus};
use crate::store;
use crate::ui::app::{Route, navigate};
use crate::ui::widgets::*;
use crate::ui::*;
use rand::seq::SliceRandom;
use std::collections::HashSet;
use std::path::{Path, PathBuf};

#[derive(Clone, Debug, PartialEq)]
pub struct LocalAudioTrack {
    pub title: String,
    pub path: String,
    pub size: u64,
    pub folder: String,
}

pub fn is_audio_ext(path: &Path) -> bool {
    let Some(ext) = path.extension().and_then(|e| e.to_str()) else {
        return false;
    };
    matches!(
        ext.to_ascii_lowercase().as_str(),
        "mp3" | "m4a" | "opus" | "flac" | "wav" | "ogg" | "aac"
    )
}

pub fn local_track_video_item(t: &LocalAudioTrack) -> VideoItem {
    VideoItem {
        id: format!("local:{}", t.path),
        title: t.title.clone(),
        channel_name: t.folder.clone(),
        ..Default::default()
    }
}

fn collect_audio_from_dir(dir: &Path, depth: u8, seen: &mut HashSet<PathBuf>, out: &mut Vec<LocalAudioTrack>) {
    let Ok(rd) = std::fs::read_dir(dir) else { return };
    for entry in rd.filter_map(Result::ok) {
        let path = entry.path();
        let Ok(md) = entry.metadata() else { continue };
        if md.is_dir() {
            if depth == 0 {
                collect_audio_from_dir(&path, 1, seen, out);
            }
            continue;
        }
        if !md.is_file() || !is_audio_ext(&path) {
            continue;
        }
        let key = std::fs::canonicalize(&path).unwrap_or_else(|_| path.clone());
        if !seen.insert(key) {
            continue;
        }
        let title = path
            .file_stem()
            .and_then(|s| s.to_str())
            .filter(|s| !s.is_empty())
            .unwrap_or("Audio Track")
            .to_string();
        let folder = path
            .parent()
            .and_then(|p| p.file_name())
            .and_then(|s| s.to_str())
            .unwrap_or("Local Music")
            .to_string();
        out.push(LocalAudioTrack {
            title,
            path: path.to_string_lossy().into_owned(),
            size: md.len(),
            folder,
        });
    }
}

pub fn scan_local_audio_tracks(download_dir: &str) -> Vec<LocalAudioTrack> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    if !download_dir.is_empty() {
        collect_audio_from_dir(Path::new(download_dir), 0, &mut seen, &mut out);
    }
    if let Some(audio_dir) = dirs::audio_dir() {
        collect_audio_from_dir(&audio_dir, 0, &mut seen, &mut out);
    }
    out.sort_by(|a, b| a.title.to_lowercase().cmp(&b.title.to_lowercase()));
    out
}

pub struct DownloadsPage {
    scroll: ScrollHandle,
    filter: u8,
    music_tracks: Vec<LocalAudioTrack>,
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
        let dir = store::settings_snapshot().download_dir.clone();
        Self {
            scroll: ScrollHandle::new(),
            filter: 0,
            music_tracks: scan_local_audio_tracks(&dir),
        }
    }

    fn refresh_music(&mut self) {
        let dir = store::settings_snapshot().download_dir.clone();
        self.music_tracks = scan_local_audio_tracks(&dir);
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
            .child(chip("dlf-3", format!("{} ({failed_n})", crate::i18n::t("dl.failed")), self.filter == 3, cx).on_click(cx.listener(|this, _, _, cx| { this.filter = 3; cx.notify(); })))
            .child(chip("dlf-4", format!("Music ({})", self.music_tracks.len()), self.filter == 4, cx).on_click(cx.listener(|this, _, _, cx| {
                this.refresh_music();
                this.filter = 4;
                cx.notify();
            })));
        let body: AnyElement = if self.filter == 4 {
            let tracks = self.music_tracks.clone();
            let all_items: Vec<VideoItem> = tracks.iter().map(local_track_video_item).collect();
            let mut mlist = div().flex().flex_col().gap_2();
            if tracks.is_empty() {
                mlist = mlist.child(empty_state(
                    "music",
                    "No offline music found",
                    "Audio files (.mp3, .m4a, .opus, .flac, .wav, .ogg, .aac) in Downloads or Music appear here",
                    cx,
                ));
            } else {
                let items_play = all_items.clone();
                let items_shuf = all_items.clone();
                mlist = mlist.child(
                    div()
                        .flex()
                        .flex_wrap()
                        .items_center()
                        .gap_2()
                        .pb_2()
                        .child(pill("mg-play-all", Some("play"), "Play All", cx).on_click(move |_, window, cx| {
                            let Some(first) = items_play.first().cloned() else { return };
                            let q = items_play.clone();
                            crate::player::controller::player(cx).update(cx, |pl, cx| {
                                pl.play_local_queue(q, 0, cx);
                            });
                            navigate(Route::Watch { id: first.id, playlist: None, start: None }, window, cx);
                        }))
                        .child(pill("mg-shuf-all", Some("shuffle"), "Shuffle All", cx).on_click(move |_, window, cx| {
                            let mut q = items_shuf.clone();
                            q.shuffle(&mut rand::rng());
                            let Some(first) = q.first().cloned() else { return };
                            crate::player::controller::player(cx).update(cx, |pl, cx| {
                                pl.play_local_queue(q, 0, cx);
                            });
                            navigate(Route::Watch { id: first.id, playlist: None, start: None }, window, cx);
                        }))
                        .child(pill("mg-rescan", Some("refresh-cw"), "Rescan", cx).on_click(cx.listener(|this, _, _, cx| {
                            this.refresh_music();
                            cx.notify();
                        }))),
                );
                for (idx, t) in tracks.iter().enumerate() {
                    let q_item = all_items.clone();
                    let nav_id = all_items[idx].id.clone();
                    let reveal_p = t.path.clone();
                    let sz = store::format_bytes(t.size);
                    mlist = mlist.child(
                        div()
                            .flex()
                            .items_center()
                            .justify_between()
                            .gap_3()
                            .p_3()
                            .rounded_xl()
                            .border_1()
                            .border_color(p.border)
                            .bg(p.surface)
                            .child(
                                div()
                                    .flex()
                                    .items_center()
                                    .gap_3()
                                    .flex_1()
                                    .min_w_0()
                                    .child(icon("music").size_5().text_color(p.accent))
                                    .child(
                                        div()
                                            .flex()
                                            .flex_col()
                                            .min_w_0()
                                            .child(div().text_sm().font_weight(FontWeight::SEMIBOLD).text_color(p.text).truncate().child(t.title.clone()))
                                            .child(div().text_xs().text_color(p.text2).truncate().child(format!("{} • {sz}", t.folder))),
                                    ),
                            )
                            .child(
                                div()
                                    .flex()
                                    .items_center()
                                    .gap_1()
                                    .child(pill(SharedString::from(format!("mgplay-{idx}")), Some("play"), crate::i18n::t("dl.play_here"), cx).on_click(move |_, window, cx| {
                                        let q = q_item.clone();
                                        crate::player::controller::player(cx).update(cx, |pl, cx| {
                                            pl.play_local_queue(q, idx, cx);
                                        });
                                        navigate(Route::Watch { id: nav_id.clone(), playlist: None, start: None }, window, cx);
                                    }))
                                    .child(icon_button(SharedString::from(format!("mgf-{idx}")), "folder-open", cx).on_click(move |_, _, cx| {
                                        crate::ui::app::reveal_in_folder(&reveal_p, cx);
                                    })),
                            ),
                    );
                }
            }
            mlist.into_any_element()
        } else {
            list.into_any_element()
        };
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
                    .child(body),
            ),
        )
    }
}

#[cfg(test)]
mod music_gallery_tests {
    use super::{LocalAudioTrack, is_audio_ext, local_track_video_item};
    use std::path::Path;

    #[test]
    fn recognizes_audio_extensions_only() {
        assert!(is_audio_ext(Path::new("song.MP3")));
        assert!(is_audio_ext(Path::new("track.m4a")));
        assert!(is_audio_ext(Path::new("audio.opus")));
        assert!(is_audio_ext(Path::new("lossless.flac")));
        assert!(!is_audio_ext(Path::new("video.mp4")));
        assert!(!is_audio_ext(Path::new("noext")));
    }

    #[test]
    fn builds_local_video_item_with_local_prefix() {
        let track = LocalAudioTrack {
            title: "My Track".into(),
            path: "C:/Music/My Track.mp3".into(),
            size: 1234,
            folder: "Music".into(),
        };
        let item = local_track_video_item(&track);
        assert_eq!(item.id, "local:C:/Music/My Track.mp3");
        assert_eq!(item.title, "My Track");
        assert_eq!(item.channel_name, "Music");
    }
}
