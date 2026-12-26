package com.example.ui.components

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StudioCardElevated

private const val PREFS_NAME = "kroma_coach_marks"

enum class CoachMarkStep(val prefKey: String, val message: String, val stepLabel: String) {
    UNDO_REDO(
        prefKey = "tip_undo_redo_seen",
        message = "Ketuk Undo / Redo di kiri atas untuk batal atau ulangi.",
        stepLabel = "1/3"
    ),
    PINCH_ZOOM(
        prefKey = "tip_pinch_zoom_seen",
        message = "Cubit 2 jari untuk zoom, geser & putar kanvas 360°.",
        stepLabel = "2/3"
    ),
    BRUSH_BAR(
        prefKey = "tip_brush_bar_seen",
        message = "Geser slider opasitas & ketuk lingkaran px untuk ukuran kuas.",
        stepLabel = "3/3"
    )
}

class CoachMarkPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isSeen(step: CoachMarkStep): Boolean = prefs.getBoolean(step.prefKey, false)

    fun markSeen(step: CoachMarkStep) {
        prefs.edit().putBoolean(step.prefKey, true).apply()
    }

    fun resetAll() {
        val editor = prefs.edit()
        CoachMarkStep.entries.forEach { editor.remove(it.prefKey) }
        editor.apply()
    }

    fun nextUnseen(): CoachMarkStep? = CoachMarkStep.entries.firstOrNull { !isSeen(it) }
}

/**
 * Concise, dismissible first-time coach-mark tooltip bubble.
 */
@Composable
fun CoachMarkBubble(
    step: CoachMarkStep?,
    onDismiss: (CoachMarkStep) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = step != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        val active = step ?: return@AnimatedVisibility
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = StudioCardElevated.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, AccentCoral.copy(alpha = 0.65f)),
            shadowElevation = 6.dp,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .testTag("coach_mark_${active.name.lowercase()}")
        ) {
            Row(
                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lightbulb,
                    contentDescription = null,
                    tint = AccentCoral,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "${active.stepLabel} · ${active.message}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    ),
                    color = InkPrimary,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    onClick = { onDismiss(active) },
                    shape = RoundedCornerShape(50),
                    color = AccentIvory.copy(alpha = 0.14f),
                    modifier = Modifier.testTag("coach_mark_ok_btn")
                ) {
                    Text(
                        text = "Oke",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = AccentIvory,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clickable { onDismiss(active) }
                        .testTag("coach_mark_close_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Tutup tips",
                        tint = InkSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun rememberCoachMarkState(context: Context, resetKey: Int = 0): Pair<CoachMarkStep?, (CoachMarkStep) -> Unit> {
    val store = remember(context) { CoachMarkPreferences(context) }
    var current by remember(store, resetKey) { mutableStateOf(store.nextUnseen()) }
    val dismiss: (CoachMarkStep) -> Unit = { step ->
        store.markSeen(step)
        current = store.nextUnseen()
    }
    return current to dismiss
}
