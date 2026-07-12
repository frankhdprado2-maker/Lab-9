package com.lab.lab4.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lab.lab4.Lab4App
import com.lab.lab4.data.remote.model.GeoEventResponse
import com.lab.lab4.ui.viewmodel.SyncCounts
import com.lab.lab4.ui.viewmodel.SyncViewModel

@Composable
fun SyncScreen() {
    val context = LocalContext.current
    val app = context.applicationContext as Lab4App
    val vm: SyncViewModel = viewModel(
        factory = SyncViewModel.Factory(
            app.gpsRepository, app.mediaRepository, app.audioRepository, app.sessionManager
        )
    )
    val counts by vm.counts.collectAsStateWithLifecycle()
    val isSyncing by vm.isSyncing.collectAsStateWithLifecycle()
    val message by vm.syncMessage.collectAsStateWithLifecycle()
    val progress by vm.syncProgress.collectAsStateWithLifecycle()
    val cloudRecords by vm.cloudRecords.collectAsStateWithLifecycle()
    val isLoadingCloud by vm.isLoadingCloud.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.refreshCloudData() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SyncCountsCard(counts) }
        item {
            Button(onClick = vm::sync, enabled = !isSyncing, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.CloudSync, contentDescription = null)
                Text(if (isSyncing) " Sincronizando…" else " Sincronizar ahora")
            }
        }
        if (isSyncing) item { LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth()) }
        message?.let { text -> item { Text(text, color = if (text.startsWith("Error")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) } }
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Datos en la nube (Servidor)", style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = vm::refreshCloudData, enabled = !isLoadingCloud) { Text("Actualizar") }
            }
        }
        if (isLoadingCloud) item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        if (cloudRecords.isEmpty() && !isLoadingCloud) {
            item { Text("No hay datos registrados en el servidor para este usuario.") }
        } else {
            items(cloudRecords, key = { it.id }) { CloudRecordCard(it) }
        }
    }
}

@Composable
private fun SyncCountsCard(counts: SyncCounts) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SyncRow("Google GNSS", counts.gpsGoogle)
            SyncRow("Sensores GNSS", counts.gpsSensors)
            SyncRow("Fotos", counts.photos)
            SyncRow("Videos", counts.videos)
            SyncRow("Audios", counts.audios)
            SyncRow("Total", counts.total, true)
        }
    }
}

@Composable
private fun SyncRow(label: String, value: Int, highlight: Boolean = false) {
    Text("$label: $value", style = if (highlight) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
        fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal)
}

@Composable
private fun CloudRecordCard(record: GeoEventResponse) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .3f))) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ID: ${record.id} • ${record.eventType ?: "GPS"}", fontWeight = FontWeight.SemiBold)
                Text("${record.latitude}, ${record.longitude}")
                Text("Registrado: ${record.recordedAt}", style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Default.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
        }
    }
}
