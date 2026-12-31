//! JNI entrypoint bindings exposing `wetube-core` to `com.wfsproject.wetubestream.core.NativeBridge`.
pub mod mp3;
pub mod service;

use jni::JNIEnv;
use jni::objects::{JObject, JString};
use jni::sys::{jboolean, jdouble, jint, jlong, jstring};
use std::panic::{AssertUnwindSafe, catch_unwind};

fn get_str(env: &mut JNIEnv, s: JString) -> Result<String, String> {
    if s.is_null() {
        return Ok(String::new());
    }
    match env.get_string(&s) {
        Ok(js) => Ok(js.into()),
        Err(e) => {
            if env.exception_check().unwrap_or(false) {
                let _ = env.exception_clear();
            }
            Err(format!("JNI string read error: {e}"))
        }
    }
}

fn to_jstring(env: &mut JNIEnv, out: String) -> jstring {
    if env.exception_check().unwrap_or(false) {
        let _ = env.exception_clear();
    }
    match env.new_string(out) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

fn guarded_raw<'a>(env: &mut JNIEnv<'a>, f: impl FnOnce(&mut JNIEnv<'a>) -> String) -> jstring {
    match catch_unwind(AssertUnwindSafe(|| {
        let out = f(env);
        to_jstring(env, out)
    })) {
        Ok(ptr) => ptr,
        Err(_) => to_jstring(
            env,
            service::err_json("Native Rust panic trapped at JNI boundary"),
        ),
    }
}

fn guarded<'a>(env: &mut JNIEnv<'a>, f: impl FnOnce(&mut JNIEnv<'a>) -> String) -> jstring {
    #[cfg(target_os = "android")]
    if !wetube_core::store::is_data_dir_override_set() {
        return to_jstring(env, service::err_json("Core not initialized"));
    }
    guarded_raw(env, f)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_initCore(
    mut env: JNIEnv,
    _this: JObject,
    data_dir: JString,
) -> jstring {
    guarded_raw(&mut env, |env| match get_str(env, data_dir) {
        Ok(dir) => service::init_core(&dir),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getHomeCategories(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::get_home_categories())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getHomeFeed(
    mut env: JNIEnv,
    _this: JObject,
    tab_idx: jint,
    continuation: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, continuation) {
        Ok(c) => {
            let cont = (!c.is_empty()).then_some(c.as_str());
            service::get_home_feed(tab_idx, cont)
        }
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_searchVideos(
    mut env: JNIEnv,
    _this: JObject,
    query: JString,
    continuation: JString,
) -> jstring {
    guarded(&mut env, |env| {
        (|| -> Result<String, String> {
            let q = get_str(env, query)?;
            let c = get_str(env, continuation)?;
            let cont = (!c.is_empty()).then_some(c.as_str());
            Ok(service::search_videos(&q, cont))
        })()
        .unwrap_or_else(service::err_json)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getSuggestions(
    mut env: JNIEnv,
    _this: JObject,
    query: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, query) {
        Ok(q) => service::get_suggestions(&q),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getSuggestionsDetailed(
    mut env: JNIEnv,
    _this: JObject,
    query: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, query) {
        Ok(q) => service::get_suggestions_detailed(&q),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getWatchBundle(
    mut env: JNIEnv,
    _this: JObject,
    video_id: JString,
    quality: jint,
    audio_only: jboolean,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, video_id) {
        Ok(vid) => service::get_watch_bundle(&vid, quality, audio_only != 0),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getWatchBundleNoHistory(
    mut env: JNIEnv,
    _this: JObject,
    video_id: JString,
    quality: jint,
    audio_only: jboolean,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, video_id) {
        Ok(vid) => service::get_watch_bundle_inner(&vid, quality, audio_only != 0, false),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getChannel(
    mut env: JNIEnv,
    _this: JObject,
    channel_id: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, channel_id) {
        Ok(cid) => service::get_channel(&cid),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getSubscriptions(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::get_subscriptions())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getSubscriptionsFeed(
    mut env: JNIEnv,
    _this: JObject,
    refresh: jboolean,
) -> jstring {
    guarded(&mut env, |_| service::get_subscriptions_feed(refresh != 0))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_toggleSubscribe(
    mut env: JNIEnv,
    _this: JObject,
    channel_id: JString,
    name: JString,
    avatar: JString,
) -> jstring {
    guarded(&mut env, |env| {
        (|| -> Result<String, String> {
            let cid = get_str(env, channel_id)?;
            let nm = get_str(env, name)?;
            let av = get_str(env, avatar)?;
            Ok(service::toggle_subscribe(
                &cid,
                &nm,
                (!av.is_empty()).then_some(av.as_str()),
            ))
        })()
        .unwrap_or_else(service::err_json)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getHistory(
    mut env: JNIEnv,
    _this: JObject,
    query: JString,
    limit: jint,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, query) {
        Ok(q) => service::get_history(&q, limit.max(1) as usize),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_recordProgress(
    mut env: JNIEnv,
    _this: JObject,
    video_json: JString,
    progress: jdouble,
    duration: jdouble,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, video_json) {
        Ok(vj) => service::record_progress(&vj, progress, duration),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_clearHistory(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::clear_history())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getWatchInsights(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::get_watch_insights())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getPlaylists(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::get_playlists())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getPlaylistVideos(
    mut env: JNIEnv,
    _this: JObject,
    playlist_id: jlong,
) -> jstring {
    guarded(&mut env, |_| service::get_playlist_videos(playlist_id))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_createPlaylist(
    mut env: JNIEnv,
    _this: JObject,
    name: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, name) {
        Ok(nm) => service::create_playlist(&nm),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_addToPlaylist(
    mut env: JNIEnv,
    _this: JObject,
    playlist_id: jlong,
    video_json: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, video_json) {
        Ok(vj) => service::add_to_playlist(playlist_id, &vj),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getNotes(
    mut env: JNIEnv,
    _this: JObject,
    video_id: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, video_id) {
        Ok(vid) => service::get_notes(&vid),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_addNote(
    mut env: JNIEnv,
    _this: JObject,
    video_json: JString,
    time_secs: jdouble,
    note: JString,
) -> jstring {
    guarded(&mut env, |env| {
        (|| -> Result<String, String> {
            let vj = get_str(env, video_json)?;
            let txt = get_str(env, note)?;
            Ok(service::add_note(&vj, time_secs, &txt))
        })()
        .unwrap_or_else(service::err_json)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_deleteNote(
    mut env: JNIEnv,
    _this: JObject,
    note_id: jlong,
) -> jstring {
    guarded(&mut env, |_| service::delete_note(note_id))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getSettings(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::get_settings())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_updateSettingsPatch(
    mut env: JNIEnv,
    _this: JObject,
    patch_json: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, patch_json) {
        Ok(p) => service::update_settings_patch(&p),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getTranslations(
    mut env: JNIEnv,
    _this: JObject,
    lang: JString,
) -> jstring {
    guarded_raw(&mut env, |env| match get_str(env, lang) {
        Ok(l) => service::get_translations(&l),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_invalidateStream(
    mut env: JNIEnv,
    _this: JObject,
    video_id: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, video_id) {
        Ok(vid) => service::invalidate_stream(&vid),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getComments(
    mut env: JNIEnv,
    _this: JObject,
    token: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, token) {
        Ok(tok) => service::get_comments(&tok),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getShortsFeed(
    mut env: JNIEnv,
    _this: JObject,
    continuation: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, continuation) {
        Ok(c) => {
            let cont = (!c.is_empty()).then_some(c.as_str());
            service::get_shorts_feed(cont)
        }
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_searchVideosFiltered(
    mut env: JNIEnv,
    _this: JObject,
    query: JString,
    sort: jint,
    date: jint,
    duration: jint,
    kind: jint,
    continuation: JString,
) -> jstring {
    guarded(&mut env, |env| {
        (|| -> Result<String, String> {
            let q = get_str(env, query)?;
            let c = get_str(env, continuation)?;
            let cont = (!c.is_empty()).then_some(c.as_str());
            Ok(service::search_videos_filtered(
                &q, sort, date, duration, kind, cont,
            ))
        })()
        .unwrap_or_else(service::err_json)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getSearchHistory(
    mut env: JNIEnv,
    _this: JObject,
    prefix: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, prefix) {
        Ok(p) => service::get_search_history(&p),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_removeSearchHistory(
    mut env: JNIEnv,
    _this: JObject,
    query: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, query) {
        Ok(q) => service::remove_search_history(&q),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_clearSearchHistory(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::clear_search_history())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getChannelTab(
    mut env: JNIEnv,
    _this: JObject,
    channel_id: JString,
    tab_params: JString,
) -> jstring {
    guarded(&mut env, |env| {
        (|| -> Result<String, String> {
            let cid = get_str(env, channel_id)?;
            let tp = get_str(env, tab_params)?;
            let p = (!tp.is_empty()).then_some(tp.as_str());
            Ok(service::get_channel_tab(&cid, p))
        })()
        .unwrap_or_else(service::err_json)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_searchChannel(
    mut env: JNIEnv,
    _this: JObject,
    channel_id: JString,
    query: JString,
) -> jstring {
    guarded(&mut env, |env| {
        (|| -> Result<String, String> {
            let cid = get_str(env, channel_id)?;
            let q = get_str(env, query)?;
            Ok(service::search_channel(&cid, &q))
        })()
        .unwrap_or_else(service::err_json)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getOnlinePlaylist(
    mut env: JNIEnv,
    _this: JObject,
    playlist_id: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, playlist_id) {
        Ok(pid) => service::get_online_playlist(&pid),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_renamePlaylist(
    mut env: JNIEnv,
    _this: JObject,
    id: jlong,
    name: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, name) {
        Ok(nm) => service::playlist_rename(id, &nm),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_deletePlaylist(
    mut env: JNIEnv,
    _this: JObject,
    id: jlong,
) -> jstring {
    guarded(&mut env, |_| service::playlist_delete(id))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_removeFromPlaylist(
    mut env: JNIEnv,
    _this: JObject,
    id: jlong,
    video_id: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, video_id) {
        Ok(vid) => service::playlist_remove(id, &vid),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_moveInPlaylist(
    mut env: JNIEnv,
    _this: JObject,
    id: jlong,
    video_id: JString,
    delta: jlong,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, video_id) {
        Ok(vid) => service::playlist_move(id, &vid, delta),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getSavedPlaylists(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::get_saved_playlists())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_toggleSavePlaylist(
    mut env: JNIEnv,
    _this: JObject,
    playlist_json: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, playlist_json) {
        Ok(pj) => service::toggle_save_playlist(&pj),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_setVideoRating(
    mut env: JNIEnv,
    _this: JObject,
    video_id: JString,
    rating: jint,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, video_id) {
        Ok(vid) => service::set_video_rating(&vid, rating),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getTranscript(
    mut env: JNIEnv,
    _this: JObject,
    caption_url: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, caption_url) {
        Ok(u) => service::get_transcript(&u),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getLiveChat(
    mut env: JNIEnv,
    _this: JObject,
    token: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, token) {
        Ok(tok) => service::get_live_chat(&tok),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getLocaleOptions(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::get_locale_options())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_blockChannel(
    mut env: JNIEnv,
    _this: JObject,
    channel_id: JString,
    name: JString,
) -> jstring {
    guarded(&mut env, |env| {
        (|| -> Result<String, String> {
            let cid = get_str(env, channel_id)?;
            let nm = get_str(env, name)?;
            Ok(service::block_channel(&cid, &nm))
        })()
        .unwrap_or_else(service::err_json)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_unblockChannel(
    mut env: JNIEnv,
    _this: JObject,
    channel_id: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, channel_id) {
        Ok(cid) => service::unblock_channel(&cid),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_exportBackupJson(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::export_backup_json())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_importBackupText(
    mut env: JNIEnv,
    _this: JObject,
    content: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, content) {
        Ok(c) => service::import_backup_text(&c),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_trimOldHistory(
    mut env: JNIEnv,
    _this: JObject,
    days: jlong,
) -> jstring {
    guarded(&mut env, |_| service::trim_old_history(days))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_optimizeDatabase(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::optimize_database())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getDbStats(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::get_db_stats())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getProfiles(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::get_profiles())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_createProfile(
    mut env: JNIEnv,
    _this: JObject,
    name: JString,
    color: jint,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, name) {
        Ok(nm) => service::create_profile(&nm, color as u32),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_deleteProfile(
    mut env: JNIEnv,
    _this: JObject,
    id: jlong,
) -> jstring {
    guarded(&mut env, |_| service::delete_profile(id))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_setProfileChannel(
    mut env: JNIEnv,
    _this: JObject,
    profile_id: jlong,
    channel_id: JString,
    member: jboolean,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, channel_id) {
        Ok(cid) => service::set_profile_channel(profile_id, &cid, member != 0),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_searchVideosFilteredV2(
    mut env: JNIEnv,
    _this: JObject,
    query: JString,
    sort: jint,
    date: jint,
    duration: jint,
    kind: jint,
    features_mask: jint,
    continuation: JString,
) -> jstring {
    guarded(&mut env, |env| {
        (|| -> Result<String, String> {
            let q = get_str(env, query)?;
            let c = get_str(env, continuation)?;
            let cont = (!c.is_empty()).then_some(c.as_str());
            Ok(service::search_videos_filtered_v2(
                &q,
                sort,
                date,
                duration,
                kind,
                features_mask,
                cont,
            ))
        })()
        .unwrap_or_else(service::err_json)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_removeHistoryItem(
    mut env: JNIEnv,
    _this: JObject,
    video_id: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, video_id) {
        Ok(vid) => service::remove_history_item(&vid),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_renameProfile(
    mut env: JNIEnv,
    _this: JObject,
    id: jlong,
    name: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, name) {
        Ok(nm) => service::rename_profile(id, &nm),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getChannelSpeed(
    mut env: JNIEnv,
    _this: JObject,
    channel_id: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, channel_id) {
        Ok(cid) => service::get_channel_speed(&cid),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_setChannelSpeed(
    mut env: JNIEnv,
    _this: JObject,
    channel_id: JString,
    speed: jdouble,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, channel_id) {
        Ok(cid) => service::set_channel_speed(&cid, speed),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getOnlinePlaylistMore(
    mut env: JNIEnv,
    _this: JObject,
    continuation: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, continuation) {
        Ok(tok) => service::get_online_playlist_more(&tok),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getContinueWatching(
    mut env: JNIEnv,
    _this: JObject,
    limit: jint,
) -> jstring {
    guarded(&mut env, |_| {
        service::get_continue_watching(limit.max(1) as usize)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_dismissContinueWatching(
    mut env: JNIEnv,
    _this: JObject,
    video_id: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, video_id) {
        Ok(vid) => service::dismiss_continue_watching(&vid),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getAuthStatus(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::get_auth_status())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_authStartLogin(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::auth_start_login())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_authPollLogin(
    mut env: JNIEnv,
    _this: JObject,
    device_code: JString,
    user_code: JString,
    verification_url: JString,
    interval: jlong,
    expires_in: jlong,
) -> jstring {
    guarded(&mut env, |env| {
        (|| -> Result<String, String> {
            let dc = get_str(env, device_code)?;
            let uc = get_str(env, user_code)?;
            let url = get_str(env, verification_url)?;
            Ok(service::auth_poll_login(
                &dc,
                &uc,
                &url,
                interval.max(1) as u64,
                expires_in.max(1) as u64,
            ))
        })()
        .unwrap_or_else(service::err_json)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_authSignOut(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::auth_sign_out())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_authSyncNow(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::auth_sync_now())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_authMyPlaylists(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::auth_my_playlists())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_authSendLiveChat(
    mut env: JNIEnv,
    _this: JObject,
    channel_id: JString,
    video_id: JString,
    message: JString,
) -> jstring {
    guarded(&mut env, |env| {
        (|| -> Result<String, String> {
            let cid = get_str(env, channel_id)?;
            let vid = get_str(env, video_id)?;
            let msg = get_str(env, message)?;
            Ok(service::auth_send_live_chat(&cid, &vid, &msg))
        })()
        .unwrap_or_else(service::err_json)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_webConnectCookies(
    mut env: JNIEnv,
    _this: JObject,
    cookie_header: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, cookie_header) {
        Ok(hdr) => service::web_connect_cookies(&hdr),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_webImportCookiesTxt(
    mut env: JNIEnv,
    _this: JObject,
    text: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, text) {
        Ok(txt) => service::web_import_cookies_txt(&txt),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_webDisconnect(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::web_disconnect())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_webReportWatch(
    mut env: JNIEnv,
    _this: JObject,
    event: JString,
    video_id: JString,
    position_secs: jdouble,
    duration_secs: jdouble,
    playing: jboolean,
) -> jstring {
    guarded(&mut env, |env| {
        (|| -> Result<String, String> {
            let ev = get_str(env, event)?;
            let vid = get_str(env, video_id)?;
            Ok(service::web_report_watch(
                &ev,
                &vid,
                position_secs,
                duration_secs,
                playing != 0,
            ))
        })()
        .unwrap_or_else(service::err_json)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_clearFeedCache(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::clear_feed_cache())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_clearStreamCache(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::clear_stream_cache())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_prefetchVideo(
    mut env: JNIEnv,
    _this: JObject,
    video_id: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, video_id) {
        Ok(vid) => service::prefetch_video(&vid),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_sponsorViewed(
    mut env: JNIEnv,
    _this: JObject,
    uuid: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, uuid) {
        Ok(id) => service::sponsor_viewed(&id),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_resolveYouTubeUrl(
    mut env: JNIEnv,
    _this: JObject,
    url: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, url) {
        Ok(u) => service::resolve_youtube_url(&u),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getRelatedMore(
    mut env: JNIEnv,
    _this: JObject,
    continuation: JString,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, continuation) {
        Ok(tok) => service::get_related_more(&tok),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_sponsorVote(
    mut env: JNIEnv,
    _this: JObject,
    uuid: JString,
    upvote: jboolean,
) -> jstring {
    guarded(&mut env, |env| match get_str(env, uuid) {
        Ok(id) => service::sponsor_vote(&id, upvote != 0),
        Err(e) => service::err_json(e),
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getSponsorStats(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::get_sponsor_stats())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_getDiagnosticReport(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    guarded(&mut env, |_| service::get_diagnostic_report())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_dedupPlaylist(
    mut env: JNIEnv,
    _this: JObject,
    id: jlong,
) -> jstring {
    guarded(&mut env, |_| service::dedup_playlist(id))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_encodePcmFileToMp3(
    mut env: JNIEnv,
    _this: JObject,
    pcm_path: JString,
    mp3_path: JString,
    sample_rate: jint,
    channels: jint,
    bitrate_kbps: jint,
    title: JString,
    artist: JString,
    album: JString,
) -> jstring {
    guarded_raw(&mut env, |env| {
        let res = (|| -> anyhow::Result<u64> {
            let pcm = get_str(env, pcm_path).map_err(anyhow::Error::msg)?;
            let out = get_str(env, mp3_path).map_err(anyhow::Error::msg)?;
            let ttl = get_str(env, title).map_err(anyhow::Error::msg)?;
            let art = get_str(env, artist).map_err(anyhow::Error::msg)?;
            let alb = get_str(env, album).map_err(anyhow::Error::msg)?;
            let sr = u32::try_from(sample_rate)
                .map_err(|_| anyhow::anyhow!("Invalid sample rate: {sample_rate}"))?;
            let ch = u8::try_from(channels)
                .map_err(|_| anyhow::anyhow!("Invalid channel count: {channels}"))?;
            let br = u16::try_from(bitrate_kbps.clamp(0, 320))
                .map_err(|_| anyhow::anyhow!("Invalid bitrate: {bitrate_kbps}"))?;
            mp3::encode_pcm_file_to_mp3(
                &pcm,
                &out,
                &mp3::Mp3EncodeParams {
                    sample_rate: sr,
                    channels: ch,
                    bitrate_kbps: br,
                    title: &ttl,
                    artist: &art,
                    album: &alb,
                },
            )
        })();
        match res {
            Ok(bytes) => service::ok_json(bytes),
            Err(e) => service::err_json(e.to_string()),
        }
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_postComment(
    mut env: JNIEnv,
    _this: JObject,
    video_id: JString,
    comments_token: JString,
    text: JString,
) -> jstring {
    guarded(&mut env, |env| {
        (|| -> Result<String, String> {
            let vid = get_str(env, video_id)?;
            let tok = get_str(env, comments_token)?;
            let txt = get_str(env, text)?;
            Ok(service::post_comment(&vid, &tok, &txt))
        })()
        .unwrap_or_else(service::err_json)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wfsproject_wetubestream_core_NativeBridge_replyComment(
    mut env: JNIEnv,
    _this: JObject,
    comment_id: JString,
    page_token: JString,
    text: JString,
) -> jstring {
    guarded(&mut env, |env| {
        (|| -> Result<String, String> {
            let cid = get_str(env, comment_id)?;
            let tok = get_str(env, page_token)?;
            let txt = get_str(env, text)?;
            Ok(service::reply_comment(&cid, &tok, &txt))
        })()
        .unwrap_or_else(service::err_json)
    })
}
