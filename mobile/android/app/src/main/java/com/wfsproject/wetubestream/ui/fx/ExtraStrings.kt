package com.wfsproject.wetubestream.ui.fx

import java.util.Locale

/** English/Indonesian fallbacks for strings not yet in the shared i18n bundle. */
object ExtraStrings {
    private val en = mapOf(
        "mobile.fx_title" to "Effects & animations",
        "mobile.fx_master" to "Visual effects",
        "mobile.fx_master_sub" to "Master switch. Off = plain, static interface.",
        "mobile.fx_haptics" to "Haptic feedback",
        "mobile.fx_haptics_sub" to "Light vibration on taps, tabs and likes",
        "mobile.fx_press" to "Press animation",
        "mobile.fx_press_sub" to "Cards and buttons spring when touched",
        "mobile.fx_entrance" to "Entrance animation",
        "mobile.fx_entrance_sub" to "Feed items fade and rise in",
        "mobile.fx_shimmer" to "Loading shimmer",
        "mobile.fx_shimmer_sub" to "Moving highlight on placeholders",
        "mobile.fx_like_burst" to "Like burst",
        "mobile.fx_like_burst_sub" to "Particles when you like a video or Short",
        "mobile.fx_nav_bounce" to "Tab bounce",
        "mobile.fx_nav_bounce_sub" to "Bottom bar icon bounces when selected",
        "mobile.fx_playing_bars" to "Now-playing bars",
        "mobile.fx_playing_bars_sub" to "Animated bars next to the playing item",
        "mobile.fx_dynamic_accent" to "Dynamic accent",
        "mobile.fx_dynamic_accent_sub" to "Watch page tints itself with the video's thumbnail colour",
        "mobile.player_gestures" to "Player gestures",
        "mobile.player_gestures_sub" to "Swipe sideways to seek; in fullscreen swipe the left edge for brightness and the right edge for volume",
        "mobile.gesture_seek_hint" to "Release to seek",
        "mobile.rewind_title" to "Your week",
        "mobile.rewind_hours" to "watched in the last 7 days",
        "mobile.rewind_streak" to "day streak",
        "mobile.rewind_top" to "Top channels",
        "mobile.rewind_empty" to "Watch something and your weekly stats will show up here.",
        "mobile.rewind_record" to "Record watch time",
        "mobile.rewind_record_sub" to "Stored only on this device",
        "mobile.rewind_clear" to "Clear stats",
        "mobile.rewind_paused" to "Recording is off",
        "mobile.fx_system_motion" to "System animations are turned off in Android settings, so motion effects stay disabled.",
        "mobile.upd_required_title" to "Update required",
        "mobile.upd_required_body" to "A newer version has been available for more than 30 days. Update now to keep using WeTube Stream.",
        "mobile.upd_released" to "Released",
        "mobile.upd_days_ago" to "days ago",
        "mobile.upd_state_preparing" to "Preparing download…",
        "mobile.upd_state_downloading" to "Downloading update",
        "mobile.upd_state_verifying" to "Verifying file…",
        "mobile.upd_state_ready" to "Ready to install",
        "mobile.upd_state_failed" to "Download failed",
        "mobile.upd_left" to "left",
        "mobile.upd_checking" to "Checking for updates…",
        "mobile.upd_offline_hint" to "Could not reach GitHub. Check your connection and tap Retry.",
        "mobile.upd_no_apk" to "No installable file was found for this device. Open GitHub Releases to download it.",
        "mobile.upd_notes" to "What's new"
    )
    private val id = mapOf(
        "mobile.fx_title" to "Efek & animasi",
        "mobile.fx_master" to "Efek visual",
        "mobile.fx_master_sub" to "Saklar utama. Mati = tampilan polos tanpa gerak.",
        "mobile.fx_haptics" to "Getar haptik",
        "mobile.fx_haptics_sub" to "Getar halus saat ketuk, ganti tab, dan suka",
        "mobile.fx_press" to "Animasi sentuh",
        "mobile.fx_press_sub" to "Kartu dan tombol memantul saat disentuh",
        "mobile.fx_entrance" to "Animasi muncul",
        "mobile.fx_entrance_sub" to "Item beranda muncul dengan fade dan naik",
        "mobile.fx_shimmer" to "Kilau pemuatan",
        "mobile.fx_shimmer_sub" to "Sorot bergerak pada placeholder",
        "mobile.fx_like_burst" to "Ledakan suka",
        "mobile.fx_like_burst_sub" to "Partikel saat menyukai video atau Short",
        "mobile.fx_nav_bounce" to "Pantulan tab",
        "mobile.fx_nav_bounce_sub" to "Ikon bilah bawah memantul saat dipilih",
        "mobile.fx_playing_bars" to "Batang sedang diputar",
        "mobile.fx_playing_bars_sub" to "Batang animasi di samping item yang diputar",
        "mobile.fx_dynamic_accent" to "Aksen dinamis",
        "mobile.fx_dynamic_accent_sub" to "Halaman tonton diberi rona dari warna thumbnail video",
        "mobile.player_gestures" to "Gestur pemutar",
        "mobile.player_gestures_sub" to "Geser ke samping untuk seek; di layar penuh geser tepi kiri untuk kecerahan dan tepi kanan untuk volume",
        "mobile.gesture_seek_hint" to "Lepas untuk seek",
        "mobile.rewind_title" to "Minggu Anda",
        "mobile.rewind_hours" to "ditonton dalam 7 hari terakhir",
        "mobile.rewind_streak" to "hari beruntun",
        "mobile.rewind_top" to "Channel teratas",
        "mobile.rewind_empty" to "Tonton sesuatu dan statistik mingguan akan muncul di sini.",
        "mobile.rewind_record" to "Catat waktu tonton",
        "mobile.rewind_record_sub" to "Disimpan hanya di perangkat ini",
        "mobile.rewind_clear" to "Hapus statistik",
        "mobile.rewind_paused" to "Pencatatan dimatikan",
        "mobile.fx_system_motion" to "Animasi sistem dimatikan di pengaturan Android, jadi efek gerak tetap nonaktif.",
        "mobile.upd_required_title" to "Pembaruan wajib",
        "mobile.upd_required_body" to "Versi lebih baru sudah tersedia lebih dari 30 hari. Perbarui sekarang agar tetap bisa memakai WeTube Stream.",
        "mobile.upd_released" to "Dirilis",
        "mobile.upd_days_ago" to "hari lalu",
        "mobile.upd_state_preparing" to "Menyiapkan unduhan…",
        "mobile.upd_state_downloading" to "Mengunduh pembaruan",
        "mobile.upd_state_verifying" to "Memverifikasi file…",
        "mobile.upd_state_ready" to "Siap dipasang",
        "mobile.upd_state_failed" to "Unduhan gagal",
        "mobile.upd_left" to "lagi",
        "mobile.upd_checking" to "Memeriksa pembaruan…",
        "mobile.upd_offline_hint" to "Tidak bisa menjangkau GitHub. Periksa koneksi lalu ketuk Coba lagi.",
        "mobile.upd_no_apk" to "Tidak ada file pemasangan untuk perangkat ini. Buka GitHub Releases untuk mengunduhnya.",
        "mobile.upd_notes" to "Yang baru"
    )

    /** App UI language code, kept in sync by WeTubeApp so [trx] follows the in-app language. */
    @Volatile
    var appLang: String? = null

    fun get(key: String, appLang: String? = this.appLang): String? {
        val code = (appLang?.takeIf { it.isNotBlank() } ?: Locale.getDefault().language).lowercase().substringBefore('-')
        val isId = code == "in" || code == "id"
        val table = if (isId) id else en
        return table[key] ?: en[key] ?: EqStrings.get(key, isId)
    }

    /** Every key with a fallback string, per language (used by the i18n key test). */
    fun enKeys(): Set<String> = en.keys + EqStrings.enKeys()
    fun idKeys(): Set<String> = id.keys + EqStrings.idKeys()
}

/** Text for keys that live only in [ExtraStrings] (kept out of the shared i18n bundle). */
fun trx(key: String): String = ExtraStrings.get(key) ?: key
