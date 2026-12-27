package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.retouch.LamaModelStore
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioDivider

/** Settings card that downloads or removes the optional generative fill model. */
@Composable
internal fun LamaModelSection() {
    val state by LamaModelStore.state.collectAsState()
    val (detail, action) = when (val current = state) {
        LamaModelStore.State.Missing ->
            "Unduh sekali (208 MB, sebaiknya pakai Wi-Fi). Setelah itu bekerja offline." to "Unduh model"
        is LamaModelStore.State.Downloading ->
            (if (current.percent < 0) "Mengunduh…" else "Mengunduh… ${current.percent}%") to null
        LamaModelStore.State.Installed -> "Terpasang dan siap dipakai offline." to "Hapus model"
        is LamaModelStore.State.Failed -> current.message to "Coba lagi"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(StudioCard)
            .border(1.dp, StudioDivider, RoundedCornerShape(14.dp))
            .padding(14.dp)
            .testTag("settings_lama_model_section"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Model AI untuk Hapus Objek",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = InkPrimary
        )
        Text(text = detail, style = MaterialTheme.typography.labelSmall, color = InkMuted)
        if (action != null) {
            Text(
                text = action,
                style = MaterialTheme.typography.labelLarge,
                color = AccentCoral,
                modifier = Modifier
                    .clickable {
                        if (state == LamaModelStore.State.Installed) LamaModelStore.delete()
                        else LamaModelStore.download()
                    }
                    .padding(vertical = 8.dp)
            )
        }
    }
}
