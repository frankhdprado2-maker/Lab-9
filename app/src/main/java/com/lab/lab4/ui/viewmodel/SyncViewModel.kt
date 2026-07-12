package com.lab.lab4.ui.viewmodel

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lab.lab4.data.remote.NetworkConstants
import com.lab.lab4.data.remote.RetrofitClient
import com.lab.lab4.data.remote.model.GeoEventRequest
import com.lab.lab4.data.remote.model.GeoEventResponse
import com.lab.lab4.data.repository.AudioRepository
import com.lab.lab4.data.repository.GpsRepository
import com.lab.lab4.data.repository.MediaRepository
import com.lab.lab4.data.session.SessionManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SyncCounts(
    val gpsGoogle: Int = 0,
    val gpsSensors: Int = 0,
    val photos: Int = 0,
    val videos: Int = 0,
    val audios: Int = 0
) {
    val total: Int get() = gpsGoogle + gpsSensors + photos + videos + audios
}

class SyncViewModel(
    private val gpsRepository: GpsRepository,
    mediaRepository: MediaRepository,
    audioRepository: AudioRepository,
    private val sessionManager: SessionManager
) : ViewModel() {
    private fun isoTimestamp(timestamp: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date(timestamp))

    val counts = combine(
        gpsRepository.googleCount,
        gpsRepository.sensorsCount,
        mediaRepository.photoCount,
        mediaRepository.videoCount,
        audioRepository.count
    ) { gpsGoogle, gpsSensors, photos, videos, audios ->
        SyncCounts(gpsGoogle, gpsSensors, photos, videos, audios)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SyncCounts())

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing = _isSyncing.asStateFlow()
    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage = _syncMessage.asStateFlow()
    private val _syncProgress = MutableStateFlow(0f)
    val syncProgress = _syncProgress.asStateFlow()
    private val _cloudRecords = MutableStateFlow<List<GeoEventResponse>>(emptyList())
    val cloudRecords = _cloudRecords.asStateFlow()
    private val _isLoadingCloud = MutableStateFlow(false)
    val isLoadingCloud = _isLoadingCloud.asStateFlow()

    fun sync() {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            _syncProgress.value = 0f
            try {
                val userId = sessionManager.userId.first()
                val token = sessionManager.accessToken.first()
                if (userId.isNullOrBlank() || token.isNullOrBlank()) {
                    _syncMessage.value = "Error: vuelve a iniciar sesión para obtener tu UUID."
                    return@launch
                }
                val google = gpsRepository.googlePoints.first()
                val sensors = gpsRepository.sensorsPoints.first()
                    .filter { it.latitude != null && it.longitude != null }
                val total = google.size + sensors.size
                if (total == 0) {
                    _syncMessage.value = "No hay datos GPS para sincronizar."
                    return@launch
                }
                val syncedGoogle = mutableListOf<Long>()
                val syncedSensors = mutableListOf<Long>()
                var processed = 0
                val auth = "Bearer $token"

                google.forEach { point ->
                    val request = GeoEventRequest(
                        userId = userId,
                        latitude = point.latitude,
                        longitude = point.longitude,
                        accuracy = point.accuracy?.toDouble(),
                        speed = point.speed?.toDouble(),
                        heading = point.bearing?.toDouble(),
                        eventType = "gps_google",
                        deviceId = sessionManager.getDeviceId(),
                        appVersion = "1.0",
                        deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                        recordedAt = isoTimestamp(point.timestamp)
                    )
                    try {
                        val response = RetrofitClient.apiService.createGeoEventORM(
                            NetworkConstants.PROJECT_SLUG, auth, request
                        )
                        if (response.isSuccessful && response.body() != null) syncedGoogle += point.id
                    } catch (_: Exception) { /* se conserva localmente */ }
                    processed++
                    _syncProgress.value = processed.toFloat() / total
                }
                sensors.forEach { point ->
                    val request = GeoEventRequest(
                        userId = userId,
                        latitude = point.latitude!!,
                        longitude = point.longitude!!,
                        altitude = point.altitude,
                        eventType = "gps_sensors",
                        deviceId = sessionManager.getDeviceId(),
                        appVersion = "1.0",
                        deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                        recordedAt = isoTimestamp(point.timestamp)
                    )
                    try {
                        val response = RetrofitClient.apiService.createGeoEventORM(
                            NetworkConstants.PROJECT_SLUG, auth, request
                        )
                        if (response.isSuccessful && response.body() != null) syncedSensors += point.id
                    } catch (_: Exception) { /* se conserva localmente */ }
                    processed++
                    _syncProgress.value = processed.toFloat() / total
                }
                gpsRepository.deleteSynced(syncedGoogle, syncedSensors)
                val successes = syncedGoogle.size + syncedSensors.size
                val failures = total - successes
                _syncMessage.value = "Sincronizados $successes de $total registros" +
                    if (failures > 0) "; $failures permanecen locales." else "."
                refreshCloudData()
            } catch (e: Exception) {
                _syncMessage.value = "Error de sincronización: ${e.message ?: "desconocido"}"
            } finally {
                _isSyncing.value = false
            }
        }
    }

    fun refreshCloudData() {
        if (_isLoadingCloud.value) return
        viewModelScope.launch {
            _isLoadingCloud.value = true
            try {
                val userId = sessionManager.userId.first()
                val token = sessionManager.accessToken.first()
                val response = RetrofitClient.apiService.listGeoEventsORM(
                    NetworkConstants.PROJECT_SLUG,
                    token?.let { "Bearer $it" },
                    userId = userId,
                    limit = 10
                )
                if (response.isSuccessful) _cloudRecords.value = response.body().orEmpty()
            } finally {
                _isLoadingCloud.value = false
            }
        }
    }

    class Factory(
        private val gpsRepository: GpsRepository,
        private val mediaRepository: MediaRepository,
        private val audioRepository: AudioRepository,
        private val sessionManager: SessionManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SyncViewModel(gpsRepository, mediaRepository, audioRepository, sessionManager) as T
    }
}
