package dev.androiddex.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Ajustes",
            style = MaterialTheme.typography.headlineMedium,
        )

        SettingRow(
            title = "Modo de conexión",
            value = "LAN local · escritorio extendido y espejo MediaProjection",
        )
        SettingRow(
            title = "Calidad de vídeo",
            value = "H.264 · bitrate adaptativo · resolución configurable en Escritorio",
        )
        SettingRow(
            title = "Emparejamiento",
            value = "PIN temporal de 6 dígitos en la URL de sesión",
        )
        SettingRow(
            title = "Privacidad",
            value = "Sin telemetría. Solo red local.",
        )

        HorizontalDivider()

        Text(
            text = "Sobre Android-Dex",
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = "Versión 0.1.0-alpha01 · Licencia Apache-2.0",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingRow(title: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
