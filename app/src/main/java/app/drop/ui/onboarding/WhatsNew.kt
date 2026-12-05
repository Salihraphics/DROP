package app.drop.ui.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.drop.R
import app.drop.experience.ReleaseNotes
import app.drop.ui.theme.DropTheme

const val WHATS_NEW_TAG = "whats-new"

/** Shown once after an update that has release notes. */
@Composable
fun WhatsNewDialog(notes: ReleaseNotes, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        WhatsNewCard(notes, onDismiss, Modifier.padding(horizontal = 20.dp).widthIn(max = 520.dp))
    }
}

/** What changed in [notes]'s version, with its highlights appearing one after another. */
@Composable
fun WhatsNewCard(notes: ReleaseNotes, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val c = DropTheme.colors
    val reduced = rememberReducedMotion()
    Surface(
        modifier = modifier.testTag(WHATS_NEW_TAG),
        shape = RoundedCornerShape(24.dp),
        color = c.surfaceElevated,
        border = BorderStroke(1.dp, c.border),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, top = 12.dp, end = 12.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(8.dp), color = c.accent) {
                    Text(
                        stringResource(R.string.whatsnew_title, notes.version),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        color = c.onAccent,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("whats-new-close")) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.whatsnew_close), tint = c.textSecondary)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(notes.headline),
                modifier = Modifier.padding(end = 12.dp).semantics { heading() },
                color = c.textPrimary,
                style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(Modifier.height(16.dp))
            notes.highlights.forEachIndexed { i, h ->
                val shown = remember { Animatable(if (reduced) 1f else 0f) }
                LaunchedEffect(Unit) { if (!reduced) shown.animateTo(1f, tween(280, delayMillis = i * 70)) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(end = 12.dp, bottom = 14.dp)
                        .graphicsLayer {
                            alpha = shown.value
                            translationY = (1f - shown.value) * 12.dp.toPx()
                        },
                ) {
                    Box(Modifier.padding(top = 7.dp).size(8.dp).clip(CircleShape).background(c.accentContent))
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(stringResource(h.title), color = c.textPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(h.body), color = c.textSecondary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp, end = 12.dp), horizontalArrangement = Arrangement.End) {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("whats-new-done"),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                ) { Text(stringResource(R.string.whatsnew_done)) }
            }
        }
    }
}
