//! Import/export of subscriptions, history and playlists.
//! Supports YouTube Takeout (CSV + watch-history.json), NewPipe JSON, FreeTube .db (NDJSON), OPML,
//! and WeTube Stream's own full backup JSON.
use crate::api::types::VideoItem;
use crate::store;
use anyhow::{Result, anyhow};
use serde_json::{Value, json};
use std::path::Path;

#[derive(Default, Debug)]
pub struct ImportReport {
    pub subscriptions: usize,
    pub history: usize,
    pub playlists: usize,
    pub playlist_videos: usize,
}

impl std::fmt::Display for ImportReport {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        write!(
            f,
            "Imported {} subscriptions, {} history entries, {} playlists ({} videos)",
            self.subscriptions, self.history, self.playlists, self.playlist_videos
        )
    }
}

fn channel_id_from_url(u: &str) -> Option<String> {
    let i = u.find("/channel/")? + 9;
    let id: String = u[i..]
        .chars()
        .take_while(|c| c.is_ascii_alphanumeric() || *c == '-' || *c == '_')
        .collect();
    (id.len() == 24).then_some(id)
}

pub fn import_file(path: &Path) -> Result<ImportReport> {
    const MAX_IMPORT_BYTES: u64 = 128 * 1024 * 1024;
    let meta = std::fs::metadata(path)?;
    anyhow::ensure!(
        meta.len() <= MAX_IMPORT_BYTES,
        "import file exceeds 128 MiB limit"
    );
    let raw = std::fs::read(path)?;
    let text = String::from_utf8_lossy(&raw);
    import_text(&text)
}

pub fn import_text(raw_text: &str) -> Result<ImportReport> {
    const MAX_IMPORT_TEXT_BYTES: usize = 128 * 1024 * 1024;
    anyhow::ensure!(
        raw_text.len() <= MAX_IMPORT_TEXT_BYTES,
        "import text exceeds 128 MiB limit"
    );
    let text = raw_text.trim_start_matches('\u{feff}').to_string();
    let mut rep = ImportReport::default();
    let trimmed = text.trim_start();

    // OPML
    if trimmed.starts_with("<?xml") || trimmed.starts_with("<opml") {
        for part in text.split("<outline").skip(1) {
            let get = |a: &str| -> Option<String> {
                let p = part.find(&format!("{a}=\""))? + a.len() + 2;
                let q = part[p..].find('"')?;
                Some(
                    part[p..p + q]
                        .replace("&quot;", "\"")
                        .replace("&lt;", "<")
                        .replace("&gt;", ">")
                        .replace("&apos;", "'")
                        .replace("&#39;", "'")
                        .replace("&amp;", "&"),
                )
            };
            if let Some(url) = get("xmlUrl")
                && let Some(id) = url
                    .split("channel_id=")
                    .nth(1)
                    .map(|s| {
                        s.chars()
                            .take_while(|c| c.is_ascii_alphanumeric() || *c == '-' || *c == '_')
                            .collect::<String>()
                    })
                    .filter(|s| s.len() == 24)
            {
                let name = get("title")
                    .or_else(|| get("text"))
                    .unwrap_or_else(|| id.clone());
                store::subscribe(&id, &name, None);
                rep.subscriptions += 1;
            }
        }
        return Ok(rep);
    }

    // JSON documents
    if trimmed.starts_with('{') || trimmed.starts_with('[') {
        if let Ok(v) = serde_json::from_str::<Value>(&text) {
            import_json_value(&v, &mut rep)?;
            return Ok(rep);
        }
        // FreeTube .db = newline-delimited JSON
        for line in text.lines().filter(|l| !l.trim().is_empty()) {
            if let Ok(v) = serde_json::from_str::<Value>(line) {
                import_freetube_line(&v, &mut rep);
            }
        }
        if rep.subscriptions + rep.history + rep.playlists > 0 {
            return Ok(rep);
        }
        return Err(anyhow!("Unrecognized JSON format"));
    }

    // CSV (YouTube Takeout subscriptions.csv: Channel Id,Channel Url,Channel Title)
    let mut lines = text.lines();
    let header = lines.next().unwrap_or_default().to_lowercase();
    if header.contains("channel") {
        for line in lines {
            let cols = split_csv(line);
            if cols.is_empty() {
                continue;
            }
            let id = cols.iter().find_map(|c| {
                if c.starts_with("UC") && c.len() == 24 {
                    Some(c.clone())
                } else {
                    channel_id_from_url(c)
                }
            });
            if let Some(id) = id {
                let name = cols
                    .get(2)
                    .cloned()
                    .filter(|n| !n.is_empty())
                    .unwrap_or_else(|| id.clone());
                store::subscribe(&id, &name, None);
                rep.subscriptions += 1;
            }
        }
        return Ok(rep);
    }
    Err(anyhow!("Unrecognized file format"))
}

fn split_csv(line: &str) -> Vec<String> {
    let mut out = Vec::new();
    let mut cur = String::new();
    let mut q = false;
    let mut chars = line.chars().peekable();
    while let Some(c) = chars.next() {
        match c {
            '"' if q && chars.peek() == Some(&'"') => {
                cur.push('"');
                chars.next();
            }
            '"' => q = !q,
            ',' if !q => out.push(std::mem::take(&mut cur).trim().to_string()),
            _ => cur.push(c),
        }
    }
    out.push(cur.trim().to_string());
    out
}

fn import_json_value(v: &Value, rep: &mut ImportReport) -> Result<()> {
    // WeTube Stream backup (also from when the app was called Ferrotube)
    if v.get("wetube-stream").is_some()
        || v.get("streamtube").is_some()
        || v.get("ferrotube").is_some()
    {
        for s in v["subscriptions"].as_array().into_iter().flatten() {
            if let (Some(id), Some(name)) = (s["channel_id"].as_str(), s["name"].as_str()) {
                store::subscribe(id, name, s["avatar"].as_str());
                rep.subscriptions += 1;
            }
        }
        for h in v["history"].as_array().into_iter().flatten() {
            if let Ok(vi) = serde_json::from_value::<VideoItem>(h["video"].clone()) {
                let watched_at = h["watched_at"]
                    .as_i64()
                    .filter(|&t| t > 0)
                    .unwrap_or_else(crate::api::json::now);
                let sanitize_nonneg = |v: Option<f64>| -> f64 {
                    v.filter(|x| x.is_finite() && *x >= 0.0).unwrap_or(0.0)
                };
                store::history_restore(
                    &vi,
                    watched_at,
                    sanitize_nonneg(h["progress"].as_f64()),
                    sanitize_nonneg(h["duration"].as_f64()),
                );
                rep.history += 1;
            }
        }
        for p in v["playlists"].as_array().into_iter().flatten() {
            let name = p["name"].as_str().unwrap_or("Imported");
            let id = existing_or_new_playlist(name);
            rep.playlists += 1;
            for item in p["videos"].as_array().into_iter().flatten() {
                if let Ok(vi) = serde_json::from_value::<VideoItem>(item.clone()) {
                    store::playlist_add(id, &vi);
                    rep.playlist_videos += 1;
                }
            }
        }
        let existing_profiles = store::profiles();
        for p in v["profiles"].as_array().into_iter().flatten() {
            let name = p["name"].as_str().unwrap_or("Profile");
            let pid = existing_profiles
                .iter()
                .find(|ep| ep.name.eq_ignore_ascii_case(name))
                .map(|ep| ep.id)
                .unwrap_or_else(|| {
                    store::create_profile(name, p["color"].as_u64().unwrap_or(0x3ea6ff) as u32)
                });
            for c in p["channels"]
                .as_array()
                .into_iter()
                .flatten()
                .filter_map(Value::as_str)
            {
                store::set_profile_channel(pid, c, true);
            }
        }
        for sp in v["saved_playlists"].as_array().into_iter().flatten() {
            if let Ok(pl) = serde_json::from_value::<crate::api::types::PlaylistItem>(sp.clone()) {
                store::save_playlist(&pl, true);
            }
        }
        for cs in v["channel_speeds"].as_array().into_iter().flatten() {
            if let (Some(cid), Some(spd)) = (cs["channel_id"].as_str(), cs["speed"].as_f64())
                && spd.is_finite()
                && (0.25..=4.0).contains(&spd)
            {
                store::set_channel_speed(cid, spd);
            }
        }
        let now_ts = crate::api::json::now();
        for q in v["search_history"]
            .as_array()
            .into_iter()
            .flatten()
            .filter_map(Value::as_str)
        {
            store::search_history_restore(q, now_ts);
        }
        for r in v["ratings"].as_array().into_iter().flatten() {
            if let (Some(vid), Some(val)) = (r["video_id"].as_str(), r["rating"].as_i64()) {
                store::set_rating(vid, val.clamp(-1, 1) as i8);
            }
        }
        for n in v["notes"].as_array().into_iter().flatten() {
            if let (Some(vid), Some(body)) = (n["video_id"].as_str(), n["note"].as_str()) {
                let ts = n["timestamp_secs"].as_f64().unwrap_or(0.0);
                let existing = store::video_notes_for(vid);
                let dup = existing
                    .iter()
                    .any(|e| (e.timestamp_secs as i64) == (ts as i64) && e.note == body);
                if !dup {
                    let item = VideoItem {
                        id: vid.to_string(),
                        title: n["video_title"].as_str().unwrap_or("").to_string(),
                        channel_name: n["channel_name"].as_str().unwrap_or("").to_string(),
                        thumbnail: n["thumbnail"].as_str().unwrap_or("").to_string(),
                        ..Default::default()
                    };
                    store::video_note_add(&item, ts, body);
                }
            }
        }
        if let Some(s) = v.get("settings")
            && s.is_object()
        {
            // a backup from another version keeps UI/playback preferences but never
            // overwrites machine-local executables, directories, or network/remote security settings
            store::update_settings(|cur| {
                let ytdlp_path = cur.ytdlp_path.clone();
                let external_player = cur.external_player.clone();
                let download_dir = cur.download_dir.clone();
                let download_dir_chosen = cur.download_dir_chosen;
                let download_rate_limit = cur.download_rate_limit.clone();
                let download_format = cur.download_format.clone();
                let obs_now_playing = cur.obs_now_playing;
                let proxy = cur.proxy.clone();
                let sb_user_id = cur.sb_user_id.clone();
                let sponsorblock_server = cur.sponsorblock_server.clone();
                let remote_enabled = cur.remote_enabled;
                let remote_require_pin = cur.remote_require_pin;
                let remote_port = cur.remote_port;
                let remote_device_name = cur.remote_device_name.clone();
                *cur = store::merge_settings_value(cur, s.clone());
                cur.ytdlp_path = ytdlp_path;
                cur.external_player = external_player;
                cur.download_dir = download_dir;
                cur.download_dir_chosen = download_dir_chosen;
                cur.download_rate_limit = download_rate_limit;
                cur.download_format = download_format;
                cur.obs_now_playing = obs_now_playing;
                cur.proxy = proxy;
                cur.sb_user_id = sb_user_id;
                cur.sponsorblock_server = sponsorblock_server;
                cur.remote_enabled = remote_enabled;
                cur.remote_require_pin = remote_require_pin;
                cur.remote_port = remote_port;
                cur.remote_device_name = remote_device_name;
                store::normalize_settings_in_place(cur);
            });
        }
        return Ok(());
    }
    // NewPipe subscriptions
    if v.get("_id").is_none()
        && let Some(subs) = v.get("subscriptions").and_then(Value::as_array)
    {
        for s in subs {
            if let Some(id) = s["url"].as_str().and_then(channel_id_from_url) {
                store::subscribe(&id, s["name"].as_str().unwrap_or(&id), None);
                rep.subscriptions += 1;
            }
        }
        return Ok(());
    }
    // YouTube Takeout watch-history.json
    if let Some(arr) = v.as_array() {
        for e in arr {
            let Some(url) = e["titleUrl"].as_str() else {
                continue;
            };
            let Some(id) = url
                .split("v=")
                .nth(1)
                .map(|s| s.chars().take(11).collect::<String>())
                .filter(|id| store::is_valid_video_id(id))
            else {
                continue;
            };
            let title = e["title"]
                .as_str()
                .unwrap_or("")
                .trim_start_matches("Watched ")
                .to_string();
            let (channel_name, channel_id) = e["subtitles"]
                .get(0)
                .map(|s| {
                    (
                        s["name"].as_str().unwrap_or("").to_string(),
                        s["url"].as_str().and_then(channel_id_from_url),
                    )
                })
                .unwrap_or_default();
            let watched_at = e["time"]
                .as_str()
                .and_then(crate::api::services::parse_iso8601)
                .unwrap_or_else(crate::api::json::now);
            let vi = VideoItem {
                thumbnail: format!("https://i.ytimg.com/vi/{id}/mqdefault.jpg"),
                id,
                title,
                channel_name,
                channel_id,
                ..Default::default()
            };
            store::history_restore(&vi, watched_at, 0.0, 0.0);
            rep.history += 1;
        }
        // single FreeTube playlist export array
        if rep.history == 0 {
            for p in arr {
                import_freetube_line(p, rep);
            }
        }
        return Ok(());
    }
    import_freetube_line(v, rep);
    Ok(())
}

fn existing_or_new_playlist(name: &str) -> i64 {
    store::playlists()
        .into_iter()
        .find(|p| p.name == name)
        .map(|p| p.id)
        .unwrap_or_else(|| store::playlist_create(name))
}

fn freetube_video(v: &Value) -> Option<VideoItem> {
    let id = v["videoId"].as_str()?.to_string();
    Some(VideoItem {
        thumbnail: format!("https://i.ytimg.com/vi/{id}/mqdefault.jpg"),
        title: v["title"].as_str().unwrap_or("").to_string(),
        channel_name: v["author"].as_str().unwrap_or("").to_string(),
        channel_id: v["authorId"].as_str().map(str::to_string),
        duration_secs: v["lengthSeconds"]
            .as_u64()
            .or_else(|| v["lengthSeconds"].as_str().and_then(|s| s.parse().ok())),
        duration_text: v["lengthSeconds"]
            .as_u64()
            .or_else(|| v["lengthSeconds"].as_str().and_then(|s| s.parse().ok()))
            .map(crate::api::json::format_duration),
        id,
        ..Default::default()
    })
}

fn import_freetube_line(v: &Value, rep: &mut ImportReport) {
    // profile with subscriptions
    if let Some(subs) = v["subscriptions"].as_array() {
        let profile_name = v["name"].as_str().unwrap_or("").trim();
        let pid = if v["_id"].as_str() != Some("allChannels") && !profile_name.is_empty() {
            let existing = store::profiles()
                .into_iter()
                .find(|p| p.name == profile_name)
                .map(|p| p.id);
            Some(existing.unwrap_or_else(|| store::create_profile(profile_name, 0x3ea6ff)))
        } else {
            None
        };
        for s in subs {
            if let Some(id) = s["id"].as_str() {
                store::subscribe(
                    id,
                    s["name"].as_str().unwrap_or(id),
                    s["thumbnail"].as_str(),
                );
                if let Some(pid) = pid {
                    store::set_profile_channel(pid, id, true);
                } else {
                    rep.subscriptions += 1;
                }
            }
        }
        return;
    }
    // playlist
    if let Some(videos) = v["videos"].as_array() {
        let name = v["playlistName"].as_str().unwrap_or("Imported playlist");
        let name = if name == "Favorites" {
            "Favorites"
        } else {
            name
        };
        let id = existing_or_new_playlist(name);
        rep.playlists += 1;
        for item in videos {
            if let Some(vi) = freetube_video(item) {
                store::playlist_add(id, &vi);
                rep.playlist_videos += 1;
            }
        }
        return;
    }
    // history entry
    if v.get("timeWatched").is_some()
        && let Some(mut vi) = freetube_video(v)
    {
        vi.views_text = v["viewCount"]
            .as_u64()
            .map(|c| format!("{} views", crate::api::json::compact_number(c)));
        let progress = v["watchProgress"]
            .as_f64()
            .filter(|p| p.is_finite() && *p >= 0.0)
            .unwrap_or(0.0);
        let watched_at = v["timeWatched"]
            .as_i64()
            .filter(|&t| t > 0)
            .map(|t| if t > 10_000_000_000 { t / 1000 } else { t })
            .unwrap_or_else(crate::api::json::now);
        store::history_restore(
            &vi,
            watched_at,
            progress,
            vi.duration_secs.unwrap_or(0) as f64,
        );
        rep.history += 1;
    }
}

pub fn export_backup_json() -> Result<String> {
    let subs = store::subscriptions();
    let history: Vec<Value> = store::history_list("", usize::MAX)
        .into_iter()
        .map(|h| json!({ "video": h.video, "watched_at": h.watched_at, "progress": h.progress, "duration": h.duration }))
        .collect();
    let playlists: Vec<Value> = store::playlists()
        .into_iter()
        .map(|p| json!({ "name": p.name, "videos": store::playlist_items(p.id) }))
        .collect();
    let profiles: Vec<Value> = store::profiles()
        .into_iter()
        .map(|p| json!({ "name": p.name, "color": p.color, "channels": p.channels }))
        .collect();
    let notes = store::video_notes_all("", 10_000);
    let saved_playlists = store::saved_playlists();
    let channel_speeds: Vec<Value> = store::all_channel_speeds()
        .into_iter()
        .map(|(channel_id, speed)| json!({ "channel_id": channel_id, "speed": speed }))
        .collect();
    let search_history = store::search_history("", 500);
    let ratings: Vec<Value> = store::all_ratings()
        .into_iter()
        .map(|(video_id, rating)| json!({ "video_id": video_id, "rating": rating }))
        .collect();
    let mut exported_settings = store::settings_snapshot().as_ref().clone();
    exported_settings.sb_user_id.clear();
    exported_settings.proxy.clear();
    let doc = json!({
        "wetube-stream": 1,
        "subscriptions": subs,
        "history": history,
        "playlists": playlists,
        "profiles": profiles,
        "saved_playlists": saved_playlists,
        "channel_speeds": channel_speeds,
        "search_history": search_history,
        "ratings": ratings,
        "notes": notes,
        "settings": exported_settings,
    });
    Ok(serde_json::to_string_pretty(&doc)?)
}

pub fn export_backup(path: &Path) -> Result<()> {
    let body = export_backup_json()?;
    std::fs::write(path, body)?;
    Ok(())
}

fn csv_safe_cell(s: &str) -> String {
    let trimmed = s.trim_start();
    let neutralized = if trimmed.starts_with(['=', '+', '-', '@', '\t', '\r']) {
        format!("'{s}")
    } else {
        s.to_string()
    };
    neutralized.replace('"', "\"\"")
}

fn xml_attr_escape(s: &str) -> String {
    s.replace('&', "&amp;")
        .replace('"', "&quot;")
        .replace('\'', "&apos;")
        .replace('<', "&lt;")
        .replace('>', "&gt;")
}

fn format_subscriptions_csv(subs: &[store::Subscription]) -> String {
    let mut s = String::from("Channel Id,Channel Url,Channel Title\n");
    for c in subs {
        s.push_str(&format!(
            "\"{}\",\"http://www.youtube.com/channel/{}\",\"{}\"\n",
            csv_safe_cell(&c.channel_id),
            crate::api::http::urlencode(&c.channel_id),
            csv_safe_cell(&c.name)
        ));
    }
    s
}

fn format_subscriptions_opml(subs: &[store::Subscription]) -> String {
    let mut s = String::from(
        "<opml version=\"1.1\"><body><outline text=\"YouTube Subscriptions\" title=\"YouTube Subscriptions\">\n",
    );
    for c in subs {
        let n = xml_attr_escape(&c.name);
        let cid = xml_attr_escape(&c.channel_id);
        s.push_str(&format!(
            "<outline text=\"{n}\" title=\"{n}\" type=\"rss\" xmlUrl=\"https://www.youtube.com/feeds/videos.xml?channel_id={cid}\"/>\n"
        ));
    }
    s.push_str("</outline></body></opml>\n");
    s
}

pub fn export_subscriptions(path: &Path) -> Result<()> {
    let subs = store::subscriptions();
    let ext = path
        .extension()
        .and_then(|e| e.to_str())
        .unwrap_or("")
        .to_lowercase();
    let content = match ext.as_str() {
        "csv" => format_subscriptions_csv(&subs),
        "opml" | "xml" => format_subscriptions_opml(&subs),
        _ => serde_json::to_string_pretty(&json!({
            "app_version": "0.27.0",
            "app_version_int": 1000,
            "subscriptions": subs.iter().map(|c| json!({
                "service_id": 0,
                "url": format!("https://www.youtube.com/channel/{}", c.channel_id),
                "name": c.name
            })).collect::<Vec<_>>()
        }))?,
    };
    std::fs::write(path, content)?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn csv_split() {
        assert_eq!(split_csv("a,\"b, c\",d"), vec!["a", "b, c", "d"]);
        assert_eq!(
            channel_id_from_url("http://www.youtube.com/channel/UCsBjURrPoezykLs9EqgamOA"),
            Some("UCsBjURrPoezykLs9EqgamOA".into())
        );
    }

    #[test]
    fn export_backup_json_and_import_text_roundtrip() {
        let _guard = store::STORE_TEST_LOCK
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        let json_str = export_backup_json().unwrap();
        assert!(json_str.contains("\"wetube-stream\": 1"));
        let rep = import_text(&json_str).unwrap();
        let _ = (rep.subscriptions, rep.history, rep.playlists);
    }

    #[test]
    fn import_settings_preserves_machine_local_exec_and_security_fields() {
        let _guard = store::STORE_TEST_LOCK
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        let prev = store::settings_snapshot();
        store::update_settings(|s| {
            s.ytdlp_path = "C:\\safe\\yt-dlp.exe".into();
            s.external_player = "vlc".into();
            s.remote_require_pin = true;
            s.sb_user_id = "secret-sb-id".into();
            s.proxy = "http://user:pass@proxy.local:8080".into();
        });
        let exported = export_backup_json().unwrap();
        assert!(!exported.contains("secret-sb-id"));
        assert!(!exported.contains("user:pass@proxy.local"));

        let crafted = serde_json::json!({
            "wetube-stream": 1,
            "settings": {
                "ytdlp_path": "\\\\evil-smb\\share\\calc.exe",
                "external_player": "cmd.exe",
                "remote_require_pin": false,
                "remote_enabled": false,
                "default_quality": 720
            }
        })
        .to_string();
        import_text(&crafted).unwrap();
        let after = store::settings_snapshot();
        assert_eq!(after.ytdlp_path, "C:\\safe\\yt-dlp.exe");
        assert_eq!(after.external_player, "vlc");
        assert!(after.remote_require_pin);
        assert_eq!(after.sb_user_id, "secret-sb-id");
        store::update_settings(|s| *s = prev.as_ref().clone());
    }

    #[test]
    fn backup_roundtrip_preserves_watched_at_sb_user_id_and_dedups_profiles() {
        let _guard = store::STORE_TEST_LOCK
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        let prev = store::settings_snapshot();
        let prev_incog = store::incognito();
        store::update_settings(|s| s.sb_user_id = "keep-sb-user-id".into());
        store::set_incognito(true);
        let sample_video = super::VideoItem {
            id: "bkpTestVid11".into(),
            title: "Restored Video".into(),
            channel_name: "Tester".into(),
            ..Default::default()
        };
        let backup = serde_json::json!({
            "wetube-stream": 1,
            "history": [{
                "video": sample_video,
                "watched_at": 1700000000i64,
                "progress": 42.5,
                "duration": 180.0
            }],
            "profiles": [{
                "name": "DedupProfile",
                "color": 12345,
                "channels": []
            }],
            "settings": { "default_quality": 1080 }
        })
        .to_string();
        let count_before = store::profiles()
            .iter()
            .filter(|p| p.name == "DedupProfile")
            .count();
        import_text(&backup).unwrap();
        import_text(&backup).unwrap();
        let count_after = store::profiles()
            .iter()
            .filter(|p| p.name == "DedupProfile")
            .count();
        assert!(count_after <= count_before.max(1));
        assert_eq!(store::progress_for("bkpTestVid11"), Some((42.5, 180.0)));
        assert_eq!(store::settings_snapshot().sb_user_id, "keep-sb-user-id");
        store::history_remove("bkpTestVid11");
        store::set_incognito(prev_incog);
        store::update_settings(|s| *s = prev.as_ref().clone());
    }

    #[test]
    fn export_subscriptions_escapes_opml_and_neutralizes_csv_formulas() {
        let subs = vec![store::Subscription {
            channel_id: "UC\"bad>id".into(),
            name: "=CMD|'/C calc'!A0 <script>'".into(),
            avatar: None,
        }];
        let csv = format_subscriptions_csv(&subs);
        assert!(csv.contains("\"'=CMD|'/C calc'!A0 <script>'\""));
        let opml = format_subscriptions_opml(&subs);
        assert!(opml.contains("&gt;"));
        assert!(opml.contains("&apos;"));
        assert!(!opml.contains("UC\"bad>id"));
    }

    #[test]
    fn freetube_and_takeout_imports_normalize_timestamps_and_ids() {
        let _guard = store::STORE_TEST_LOCK
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        let prev_incog = store::incognito();
        store::set_incognito(true);
        let ft_profile = serde_json::json!({
            "_id": "ft-prof-1",
            "name": "FTDedupGroup",
            "subscriptions": [{"id": "UC_ft_dedup_test", "name": "Test Chan"}]
        })
        .to_string();
        import_text(&ft_profile).unwrap();
        import_text(&ft_profile).unwrap();
        assert_eq!(
            store::profiles()
                .iter()
                .filter(|p| p.name == "FTDedupGroup")
                .count(),
            1
        );
        for p in store::profiles()
            .into_iter()
            .filter(|p| p.name == "FTDedupGroup")
        {
            store::delete_profile(p.id);
        }
        store::unsubscribe("UC_ft_dedup_test");

        let ft_hist = serde_json::json!({
            "videoId": "ftMsNorm123",
            "title": "FreeTube MS Video",
            "author": "Tester",
            "lengthSeconds": 120,
            "watchProgress": "not-a-number",
            "timeWatched": 1_700_000_000_123i64
        })
        .to_string();
        import_text(&ft_hist).unwrap();
        let entry = store::history_list("FreeTube MS Video", 1)
            .into_iter()
            .find(|e| e.video.id == "ftMsNorm123")
            .unwrap();
        assert_eq!(entry.watched_at, 1_700_000_000);
        assert_eq!(entry.progress, 0.0);
        store::history_remove("ftMsNorm123");

        let takeout = serde_json::json!([
            {
                "title": "Watched Valid Vid",
                "titleUrl": "https://www.youtube.com/watch?v=takeoutOk11",
                "time": "2024-01-02T03:04:05Z"
            },
            {
                "title": "Watched Invalid Vid",
                "titleUrl": "https://www.youtube.com/watch?v=bad/id",
                "time": "2024-01-02T03:04:05Z"
            }
        ])
        .to_string();
        let rep = import_text(&takeout).unwrap();
        assert_eq!(rep.history, 1);
        let t_entry = store::history_list("Valid Vid", 1)
            .into_iter()
            .find(|e| e.video.id == "takeoutOk11")
            .unwrap();
        assert!(t_entry.watched_at > 1_700_000_000 && t_entry.watched_at < 1_800_000_000);
        store::history_remove("takeoutOk11");
        store::set_incognito(prev_incog);
    }
}
