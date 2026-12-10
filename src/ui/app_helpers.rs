//! Pure shell helpers: tab session serialization, command palette ranking,
//! menu navigation, closed-tab history stack, miniplayer bounds clamping, and
//! release-note section stripping.
use super::app::Route;

/// At most this many tabs; more would only hold pages nobody looks at.
pub const MAX_TABS: usize = 12;

pub const MINI_MIN_W: f32 = 260.0;
pub const MINI_MAX_W: f32 = 960.0;

pub(crate) fn menu_nav_index(key: &str, current: usize, len: usize) -> Option<usize> {
    if len == 0 {
        return None;
    }
    match key {
        "down" => Some((current + 1) % len),
        "up" => Some((current + len - 1) % len),
        "home" => Some(0),
        "end" => Some(len - 1),
        _ => None,
    }
}

pub(crate) fn collect_all_page_ids<T: Copy>(
    active_page: T,
    active_history: &[T],
    active_forward: &[T],
    tabs: &[(Option<T>, Vec<T>, Vec<T>)],
    active_tab: usize,
) -> Vec<T> {
    let mut ids =
        Vec::with_capacity(1 + active_history.len() + active_forward.len() + tabs.len() * 2);
    ids.push(active_page);
    ids.extend_from_slice(active_history);
    ids.extend_from_slice(active_forward);
    for (i, (page, history, forward)) in tabs.iter().enumerate() {
        if i == active_tab {
            continue;
        }
        if let Some(p) = page {
            ids.push(*p);
        }
        ids.extend_from_slice(history);
        ids.extend_from_slice(forward);
    }
    ids
}

pub(crate) fn filter_command_indices(query: &str, entries: &[(&str, &str)]) -> Vec<usize> {
    let q = query.trim().to_lowercase();
    if q.is_empty() {
        return (0..entries.len()).collect();
    }
    let mut ranked: Vec<(u8, usize)> = entries
        .iter()
        .enumerate()
        .filter_map(|(i, (title, cat))| {
            let t = title.to_lowercase();
            let c = cat.to_lowercase();
            if t.starts_with(&q) {
                Some((0, i))
            } else if t.contains(&q) {
                Some((1, i))
            } else if c.contains(&q) {
                Some((2, i))
            } else {
                None
            }
        })
        .collect();
    ranked.sort_by_key(|&(rank, i)| (rank, i));
    ranked.into_iter().map(|(_, i)| i).collect()
}

pub(crate) fn push_closed_tab<T>(stack: &mut Vec<T>, item: T, cap: usize) {
    if cap == 0 {
        return;
    }
    if stack.len() >= cap {
        stack.remove(0);
    }
    stack.push(item);
}

pub(crate) fn pop_closed_tab<T>(stack: &mut Vec<T>) -> Option<T> {
    stack.pop()
}

/// Release notes without "Download" or "Integrity" sections (in-app updater handles both).
pub(crate) fn strip_download_section(notes: &str) -> String {
    let mut out = Vec::new();
    let mut skipping = false;
    for line in notes.lines() {
        let trimmed = line.trim();
        if trimmed.starts_with('#') {
            let heading = trimmed.trim_start_matches('#').trim().to_ascii_lowercase();
            skipping = heading.starts_with("download") || heading.starts_with("integrity");
            if skipping {
                continue;
            }
        }
        if skipping {
            continue;
        }
        let lower = trimmed.to_ascii_lowercase();
        if lower.starts_with("**license:**") || lower.starts_with("**full changelog:**") {
            continue;
        }
        out.push(line);
    }
    out.join("\n").trim().to_string()
}

/// Keeps the mini player (right, bottom, width) inside a vw x vh window while clearing the topbar.
pub(crate) fn clamp_mini((right, bottom, w): (f32, f32, f32), vw: f32, vh: f32) -> (f32, f32, f32) {
    let max_h_fit_w = ((vh - 80.0 - 52.0) * 16.0 / 9.0).clamp(160.0, MINI_MAX_W);
    let w = w
        .clamp(MINI_MIN_W, MINI_MAX_W)
        .min((vw - 16.0).max(MINI_MIN_W))
        .min(max_h_fit_w.max(MINI_MIN_W));
    // video plus the title strip
    let h = w * 9.0 / 16.0 + 52.0;
    let right = right.clamp(8.0, (vw - w - 8.0).max(8.0));
    let bottom = bottom.clamp(8.0, (vh - h - 72.0).max(8.0));
    (right, bottom, w)
}

pub(crate) fn route_to_json(r: &Route) -> serde_json::Value {
    match r {
        Route::Home => serde_json::json!({ "k": "home" }),
        Route::Explore(i) => serde_json::json!({ "k": "explore", "i": *i }),
        Route::Shorts(s) => serde_json::json!({ "k": "shorts", "id": s }),
        Route::Subscriptions => serde_json::json!({ "k": "subs" }),
        Route::Channels => serde_json::json!({ "k": "channels" }),
        Route::History => serde_json::json!({ "k": "history" }),
        Route::Library => serde_json::json!({ "k": "library" }),
        Route::LocalPlaylist(id) => serde_json::json!({ "k": "local_pl", "id": *id }),
        Route::Playlist(id) => serde_json::json!({ "k": "pl", "id": id }),
        Route::Search(q) => serde_json::json!({ "k": "search", "q": q }),
        Route::Channel(id) => serde_json::json!({ "k": "channel", "id": id }),
        Route::Watch {
            id,
            playlist,
            start,
        } => serde_json::json!({ "k": "watch", "id": id, "pl": playlist, "t": start }),
        Route::Settings => serde_json::json!({ "k": "settings" }),
        Route::Downloads => serde_json::json!({ "k": "downloads" }),
    }
}

pub(crate) fn route_from_json(v: &serde_json::Value) -> Option<Route> {
    match v.get("k")?.as_str()? {
        "home" => Some(Route::Home),
        "explore" => {
            let idx = usize::try_from(v.get("i")?.as_u64()?).ok()?;
            (idx < crate::api::innertube::EXPLORE.len()).then_some(Route::Explore(idx))
        }
        "shorts" => Some(Route::Shorts(
            v.get("id").and_then(|x| x.as_str()).map(str::to_string),
        )),
        "subs" => Some(Route::Subscriptions),
        "channels" => Some(Route::Channels),
        "history" => Some(Route::History),
        "library" => Some(Route::Library),
        "local_pl" => Some(Route::LocalPlaylist(v.get("id")?.as_i64()?)),
        "pl" => v
            .get("id")?
            .as_str()
            .filter(|s| !s.is_empty())
            .map(|s| Route::Playlist(s.to_string())),
        "search" => v.get("q")?.as_str().map(|s| Route::Search(s.to_string())),
        "channel" => v
            .get("id")?
            .as_str()
            .filter(|s| !s.is_empty())
            .map(|s| Route::Channel(s.to_string())),
        "watch" => v
            .get("id")?
            .as_str()
            .filter(|s| !s.is_empty())
            .map(|id| Route::Watch {
                id: id.to_string(),
                playlist: v.get("pl").and_then(|x| x.as_str()).map(str::to_string),
                start: v.get("t").and_then(|x| x.as_f64()),
            }),
        "settings" => Some(Route::Settings),
        "downloads" => Some(Route::Downloads),
        _ => None,
    }
}

pub(crate) fn serialize_session_tabs(routes: &[(Route, bool)], active: usize) -> String {
    let tabs: Vec<serde_json::Value> = routes
        .iter()
        .take(MAX_TABS)
        .map(|(r, pinned)| {
            let mut obj = route_to_json(r);
            if *pinned && let Some(m) = obj.as_object_mut() {
                m.insert("pinned".into(), serde_json::Value::Bool(true));
            }
            obj
        })
        .collect();
    serde_json::json!({ "active": active.min(tabs.len().saturating_sub(1)), "tabs": tabs })
        .to_string()
}

pub(crate) fn deserialize_session_tabs(raw: &str) -> Option<(Vec<(Route, bool)>, usize)> {
    let v: serde_json::Value = serde_json::from_str(raw).ok()?;
    let arr = v.get("tabs")?.as_array()?;
    let routes: Vec<(Route, bool)> = arr
        .iter()
        .filter_map(|item| {
            let r = route_from_json(item)?;
            let pinned = item
                .get("pinned")
                .and_then(|p| p.as_bool())
                .unwrap_or(false);
            Some((r, pinned))
        })
        .take(MAX_TABS)
        .collect();
    if routes.is_empty() {
        return None;
    }
    let active = v.get("active").and_then(|a| a.as_u64()).unwrap_or(0) as usize;
    Some((routes.clone(), active.min(routes.len() - 1)))
}

#[cfg(test)]
mod tests {
    use super::{
        MINI_MAX_W, MINI_MIN_W, Route, clamp_mini, collect_all_page_ids, deserialize_session_tabs,
        filter_command_indices, menu_nav_index, pop_closed_tab, push_closed_tab,
        serialize_session_tabs, strip_download_section,
    };

    #[test]
    fn menu_navigation_wraps_and_clamps() {
        assert_eq!(menu_nav_index("down", 0, 0), None);
        assert_eq!(menu_nav_index("down", 0, 3), Some(1));
        assert_eq!(menu_nav_index("down", 2, 3), Some(0));
        assert_eq!(menu_nav_index("up", 0, 3), Some(2));
        assert_eq!(menu_nav_index("up", 1, 3), Some(0));
        assert_eq!(menu_nav_index("home", 2, 5), Some(0));
        assert_eq!(menu_nav_index("end", 0, 5), Some(4));
        assert_eq!(menu_nav_index("enter", 0, 5), None);
    }

    #[test]
    fn page_invalidation_includes_inactive_tabs() {
        let tabs = vec![
            (Some(99u32), vec![98], vec![97]),
            (Some(10), vec![11, 12], vec![13]),
            (None, vec![20], vec![]),
        ];
        let ids = collect_all_page_ids(1, &[2, 3], &[4], &tabs, 0);
        assert_eq!(ids, vec![1, 2, 3, 4, 10, 11, 12, 13, 20]);
    }

    #[test]
    fn command_palette_ranks_prefix_before_substring_and_category() {
        let entries = [
            ("Open Settings", "Navigation"),
            ("Toggle Theater mode", "Studio"),
            ("Theme: Dark", "Appearance"),
            ("Keyboard shortcuts", "Help"),
        ];
        assert_eq!(filter_command_indices("", &entries), vec![0, 1, 2, 3]);
        assert_eq!(filter_command_indices("th", &entries), vec![2, 1]);
        assert_eq!(filter_command_indices("studio", &entries), vec![1]);
        assert!(filter_command_indices("nonexistent", &entries).is_empty());
    }

    #[test]
    fn closed_tab_stack_respects_lifo_and_capacity() {
        let mut stack = Vec::new();
        push_closed_tab(&mut stack, 1, 2);
        push_closed_tab(&mut stack, 2, 2);
        push_closed_tab(&mut stack, 3, 2);
        assert_eq!(pop_closed_tab(&mut stack), Some(3));
        assert_eq!(pop_closed_tab(&mut stack), Some(2));
        assert_eq!(pop_closed_tab(&mut stack), None);
    }

    #[test]
    fn session_tabs_roundtrip_preserves_routes_and_active_index() {
        let routes = vec![
            (Route::Home, true),
            (Route::Search("rust gpui: test/query".into()), false),
            (
                Route::Watch {
                    id: "dQw4w9WgXcQ".into(),
                    playlist: Some("PL123".into()),
                    start: Some(42.5),
                },
                false,
            ),
            (Route::Settings, false),
        ];
        let raw = serialize_session_tabs(&routes, 2);
        let (parsed, active) = deserialize_session_tabs(&raw).expect("valid session");
        assert_eq!(parsed, routes);
        assert_eq!(active, 2);
        assert_eq!(deserialize_session_tabs("{}"), None);
    }

    #[test]
    fn clamp_mini_keeps_player_inside_viewport() {
        let (r, b, w) = clamp_mini((900.0, 900.0, 500.0), 800.0, 600.0);
        let h = w * 9.0 / 16.0 + 52.0;
        assert!((MINI_MIN_W..=MINI_MAX_W).contains(&w));
        assert!(r + w + 8.0 <= 800.0);
        assert!(b >= 8.0 && b + h + 72.0 <= 600.0);
    }

    #[test]
    fn strip_download_section_removes_download_heading() {
        let md = "## Features\n- Fast\n\n## Download\n- Link\n\n### Downloads (14 Standalone Packages)\n| A | B |\n\n### Integrity & Verification\n- sha256\n\n## Fixes\n- Bug\n\n**License:** MIT";
        let stripped = strip_download_section(md);
        assert!(stripped.contains("## Features"));
        assert!(!stripped.contains("## Download"));
        assert!(!stripped.contains("Standalone Packages"));
        assert!(!stripped.contains("Integrity"));
        assert!(!stripped.contains("**License:**"));
        assert!(stripped.contains("## Fixes"));
    }
}
