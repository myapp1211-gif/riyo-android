package com.riyo.app.ui.lio

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyo.app.data.repository.MomentVoices
import com.riyo.app.ui.LioViewModel
import com.riyo.app.ui.theme.RiyoTheme

/** Contract v2.3 #53: a Moment's voice note, its words. DRAFT, not yet approved by name. */
internal object MomentVoiceWords {
    const val RECORD = "Record a voice note"
    const val RECORD_AGAIN = "Record it again"
    const val PLAY = "Play the voice note"
    const val STOP_PLAYING = "Stop playing"
    const val REMOVE = "Remove the voice note"
    const val STOP_AND_KEEP = "Stop and keep"
    const val DONT_KEEP = "Don't keep"
    const val SAVING = "Keeping it…"
    const val NOT_KEPT = "Riyo couldn't keep that recording. Nothing was changed."
    const val CANT_OPEN = "This voice note can't be opened on this phone right now. It's kept."
    const val HAS_ONE = "Has a voice note"
    fun recording(seconds: Long) = "Recording ${clock(seconds)} of ${clock(MomentVoices.MAX_SECONDS.toLong())}"
    private fun clock(s: Long) = "%d:%02d".format(s / 60, s % 60)
}

/** While this Moment records: the time so far, and Stop and keep / Don't keep. Nothing else (no level meter: Riyo never looks inside). */
@Composable
internal fun VoiceNoteStatus(uid: String, hasVoice: Boolean, vm: LioViewModel) {
    val c = RiyoTheme.colors
    val l = lioLook()
    val v by vm.voice.collectAsStateWithLifecycle()
    val mine = v.uid == uid
    when {
        mine && v.state == LioViewModel.VoiceState.RECORDING -> {
            var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(v.startedAt) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(500) } }
            val seconds = ((now - v.startedAt) / 1000).coerceIn(0, MomentVoices.MAX_SECONDS.toLong())
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(MomentVoiceWords.recording(seconds), style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.cancelVoice() }) { Text(MomentVoiceWords.DONT_KEEP) }
                TextButton(onClick = { vm.finishVoice() }) { Text(MomentVoiceWords.STOP_AND_KEEP) }
            }
        }
        mine && v.state == LioViewModel.VoiceState.SAVING ->
            Text(MomentVoiceWords.SAVING, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
        mine && v.notKept ->
            Text(MomentVoiceWords.NOT_KEPT, style = MaterialTheme.typography.bodySmall, color = l.danger, modifier = Modifier.padding(top = 8.dp))
        mine && v.cantOpen ->
            Text(MomentVoiceWords.CANT_OPEN, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
        hasVoice ->
            Text(MomentVoiceWords.HAS_ONE, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
    }
}
