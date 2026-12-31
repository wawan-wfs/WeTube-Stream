package com.wfsproject.wetubestream.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wfsproject.wetubestream.core.AuthStatusDto
import com.wfsproject.wetubestream.core.CommentDto
import com.wfsproject.wetubestream.core.SyncFeedback
import com.wfsproject.wetubestream.core.WeTubeRepository
import kotlinx.coroutines.launch

private const val MAX_COMMENT_CHARS = 10_000

/**
 * Comment box shown above the comments list. Signed in (TV login or browser session): text field +
 * send, posting a top-level comment or (when [replyTo] is set) a reply to the connected account.
 * Signed out: a one-line sign-in hint instead of a silent no-op.
 */
@Composable
fun CommentComposer(
    videoId: String,
    commentsToken: String?,
    replyTo: CommentDto?,
    tr: (String) -> String,
    onCancelReply: () -> Unit,
    onPosted: (comment: CommentDto, replyToId: String?) -> Unit,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = false
) {
    var status by remember { mutableStateOf<AuthStatusDto?>(null) }
    LaunchedEffect(Unit) { WeTubeRepository.getAuthStatus().onSuccess { status = it } }
    val st = status ?: return
    val canComment = st.signedIn || (st.webConnected && !st.webExpired)
    if (!canComment) {
        Text(
            tr("mobile.comment_sign_in"),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.fillMaxWidth().padding(vertical = 6.dp)
        )
        return
    }

    var text by rememberSaveable(videoId) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val inputFocusRequester = remember { FocusRequester() }

    LaunchedEffect(autoFocus, replyTo?.id) {
        if (autoFocus) {
            runCatching { inputFocusRequester.requestFocus() }
        }
    }

    Column(modifier = modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        if (replyTo != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${tr("mobile.comment_reply")} · ${replyTo.author}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onCancelReply, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Close, contentDescription = tr("common.cancel"), modifier = Modifier.size(16.dp))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it.take(MAX_COMMENT_CHARS)
                    error = null
                },
                placeholder = { Text(tr("mobile.comment_add"), fontSize = 13.sp) },
                enabled = !busy,
                maxLines = 4,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.weight(1f).focusRequester(inputFocusRequester)
            )
            IconButton(
                enabled = text.isNotBlank() && !busy,
                onClick = {
                    val body = text.trim()
                    if (body.isEmpty() || busy) return@IconButton
                    busy = true
                    error = null
                    scope.launch {
                        val target = replyTo
                        val res = if (target != null) {
                            WeTubeRepository.replyComment(target.id, target.pageToken.orEmpty(), body)
                        } else {
                            WeTubeRepository.postComment(videoId, commentsToken.orEmpty(), body)
                        }
                        res.fold(
                            onSuccess = { c ->
                                text = ""
                                busy = false
                                Toast.makeText(context, tr("mobile.comment_posted"), Toast.LENGTH_SHORT).show()
                                onPosted(c, target?.id)
                            },
                            onFailure = { e ->
                                busy = false
                                error = tr(SyncFeedback.commentErrorKey(e))
                            }
                        )
                    }
                }
            ) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = tr("mobile.comment_post"),
                        tint = if (text.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        error?.let {
            Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
