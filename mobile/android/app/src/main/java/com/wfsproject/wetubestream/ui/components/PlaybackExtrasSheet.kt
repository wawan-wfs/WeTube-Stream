package com.wfsproject.wetubestream.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wfsproject.wetubestream.player.FadeMath
import com.wfsproject.wetubestream.player.PlaybackExtras
import com.wfsproject.wetubestream.player.PlayerController

/** Falls back to [fallback] while a translation key is not in the language pack yet. */
fun trOr(tr: (String) -> String, key: String, fallback: String): String =
    tr(key).takeIf { it.isNotBlank() && it != key } ?: fallback

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlaybackExtrasSheet(
    controller: PlayerController,
    tr: (String) -> String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { PlaybackExtras.ensureInit(context) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Text(
                trOr(tr, "mobile.playback_extras", "Playback extras"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

            ExtrasSwitchRow(
                icon = Icons.Default.VolumeOff,
                title = trOr(tr, "mobile.skip_silence", "Skip silence"),
                subtitle = trOr(tr, "mobile.skip_silence_hint", "Jump over quiet gaps. Good for talks and podcasts."),
                checked = PlaybackExtras.skipSilence,
                onChange = PlaybackExtras::updateSkipSilence
            )

            ExtrasSwitchRow(
                icon = Icons.Default.SwapHoriz,
                title = trOr(tr, "mobile.fade_tracks", "Fade between tracks"),
                subtitle = trOr(tr, "mobile.fade_tracks_hint", "Fade out the end and fade in the next one."),
                checked = PlaybackExtras.fadeEnabled,
                onChange = PlaybackExtras::updateFadeEnabled
            )
            if (PlaybackExtras.fadeEnabled) {
                FlowRow(
                    modifier = Modifier.padding(start = 58.dp, end = 20.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(3, 6, 9, FadeMath.MAX_FADE_SECS).forEach { s ->
                        YouTubeCategoryChip(
                            label = "$s s",
                            selected = PlaybackExtras.fadeSecs == s,
                            onClick = { PlaybackExtras.updateFadeSecs(s) }
                        )
                    }
                }
            }

            if (controller.activeBundle != null && !controller.isLocalMusicMode) {
                ExtrasSwitchRow(
                    icon = Icons.Default.Speed,
                    title = trOr(tr, "mobile.channel_speed_here", "Remember speed for this channel"),
                    subtitle = trOr(tr, "mobile.channel_speed_here_hint", "Uses ${controller.speed}x next time you open this channel."),
                    checked = controller.hasChannelSpeedOverride,
                    onChange = controller::setChannelSpeedOverride
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { controller.cycleAbLoop() }
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Repeat, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(trOr(tr, "player.ab_loop", "A-B repeat"), fontSize = 15.sp)
                    Text(
                        controller.abLoopSummary
                            ?: trOr(tr, "mobile.ab_loop_hint", "Tap to set A, tap again to set B, again to clear."),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (controller.abLoopSummary != null) {
                    Icon(
                        Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ExtrasSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
