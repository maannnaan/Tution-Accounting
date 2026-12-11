package com.batchledger.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.batchledger.app.BuildConfig
import com.batchledger.app.domain.engine.MessageTemplates
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val centerName: String = "My Coaching Center",
    val centerPhone: String = "",
    val centerAddress: String = "",
    val bkashNumber: String = "",
    val nagadNumber: String = "",
    val apiBaseUrl: String = BuildConfig.DEFAULT_API_BASE_URL,
    val apiKey: String = "",
    val deviceId: String = "",
    val autoConfirm: Boolean = true,
    val confirmationTemplate: String = MessageTemplates.DEFAULT_CONFIRMATION,
    val reminderTemplate: String = MessageTemplates.DEFAULT_REMINDER,
    val instructionsTemplate: String = MessageTemplates.DEFAULT_INSTRUCTIONS,
    val academicYearStartMonth: Int = 1,
    val onboardingDone: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val lastSyncAt: Long = 0,
    val syncCursor: String = "",
    val lastInboxScanAt: Long = 0,
    val printerAddress: String = "",
) {
    val backendConfigured: Boolean
        get() = apiBaseUrl.startsWith("http") && apiKey.isNotBlank() && !apiBaseUrl.contains("example.com")
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object K {
        val centerName = stringPreferencesKey("center_name")
        val centerPhone = stringPreferencesKey("center_phone")
        val centerAddress = stringPreferencesKey("center_address")
        val bkash = stringPreferencesKey("bkash_number")
        val nagad = stringPreferencesKey("nagad_number")
        val apiBaseUrl = stringPreferencesKey("api_base_url")
        val apiKey = stringPreferencesKey("api_key")
        val deviceId = stringPreferencesKey("device_id")
        val autoConfirm = booleanPreferencesKey("auto_confirm")
        val confirmationTemplate = stringPreferencesKey("tpl_confirmation")
        val reminderTemplate = stringPreferencesKey("tpl_reminder")
        val instructionsTemplate = stringPreferencesKey("tpl_instructions")
        val academicStart = intPreferencesKey("academic_start_month")
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val themeMode = stringPreferencesKey("theme_mode")
        val lastSyncAt = longPreferencesKey("last_sync_at")
        val syncCursor = stringPreferencesKey("sync_cursor")
        val lastInboxScanAt = longPreferencesKey("last_inbox_scan_at")
        val printerAddress = stringPreferencesKey("printer_address")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        val d = AppSettings()
        AppSettings(
            centerName = p[K.centerName] ?: d.centerName,
            centerPhone = p[K.centerPhone] ?: d.centerPhone,
            centerAddress = p[K.centerAddress] ?: d.centerAddress,
            bkashNumber = p[K.bkash] ?: d.bkashNumber,
            nagadNumber = p[K.nagad] ?: d.nagadNumber,
            apiBaseUrl = p[K.apiBaseUrl] ?: d.apiBaseUrl,
            apiKey = p[K.apiKey] ?: d.apiKey,
            deviceId = p[K.deviceId] ?: d.deviceId,
            autoConfirm = p[K.autoConfirm] ?: d.autoConfirm,
            confirmationTemplate = p[K.confirmationTemplate] ?: d.confirmationTemplate,
            reminderTemplate = p[K.reminderTemplate] ?: d.reminderTemplate,
            instructionsTemplate = p[K.instructionsTemplate] ?: d.instructionsTemplate,
            academicYearStartMonth = p[K.academicStart] ?: d.academicYearStartMonth,
            onboardingDone = p[K.onboardingDone] ?: d.onboardingDone,
            themeMode = p[K.themeMode]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.themeMode,
            lastSyncAt = p[K.lastSyncAt] ?: d.lastSyncAt,
            syncCursor = p[K.syncCursor] ?: d.syncCursor,
            lastInboxScanAt = p[K.lastInboxScanAt] ?: d.lastInboxScanAt,
            printerAddress = p[K.printerAddress] ?: d.printerAddress,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    /** Stable per-install id used by the backend to attribute pushes. */
    suspend fun deviceId(): String {
        current().deviceId.takeIf { it.isNotBlank() }?.let { return it }
        val id = UUID.randomUUID().toString()
        context.dataStore.edit { it[K.deviceId] = id }
        return id
    }

    suspend fun updateProfile(centerName: String, centerPhone: String, centerAddress: String, bkash: String, nagad: String) {
        context.dataStore.edit {
            it[K.centerName] = centerName.trim()
            it[K.centerPhone] = centerPhone.trim()
            it[K.centerAddress] = centerAddress.trim()
            it[K.bkash] = bkash.trim()
            it[K.nagad] = nagad.trim()
        }
    }

    suspend fun updateBackend(baseUrl: String, apiKey: String) {
        val url = baseUrl.trim().let { if (it.isEmpty() || it.endsWith("/")) it else "$it/" }
        context.dataStore.edit {
            it[K.apiBaseUrl] = url
            it[K.apiKey] = apiKey.trim()
        }
    }

    suspend fun updateTemplates(confirmation: String, reminder: String, instructions: String) {
        context.dataStore.edit {
            it[K.confirmationTemplate] = confirmation.ifBlank { MessageTemplates.DEFAULT_CONFIRMATION }
            it[K.reminderTemplate] = reminder.ifBlank { MessageTemplates.DEFAULT_REMINDER }
            it[K.instructionsTemplate] = instructions.ifBlank { MessageTemplates.DEFAULT_INSTRUCTIONS }
        }
    }

    suspend fun setAutoConfirm(enabled: Boolean) = context.dataStore.edit { it[K.autoConfirm] = enabled }
    suspend fun setAcademicStart(month: Int) = context.dataStore.edit { it[K.academicStart] = month.coerceIn(1, 12) }
    suspend fun setOnboardingDone(done: Boolean) = context.dataStore.edit { it[K.onboardingDone] = done }
    suspend fun setThemeMode(mode: ThemeMode) = context.dataStore.edit { it[K.themeMode] = mode.name }
    suspend fun setPrinterAddress(address: String) = context.dataStore.edit { it[K.printerAddress] = address }
    suspend fun setLastInboxScan(at: Long) = context.dataStore.edit { it[K.lastInboxScanAt] = at }

    suspend fun setSyncState(cursor: String, at: Long) = context.dataStore.edit {
        it[K.syncCursor] = cursor
        it[K.lastSyncAt] = at
    }
}
