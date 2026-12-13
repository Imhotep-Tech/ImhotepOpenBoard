package com.imhoteptech.openboard.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.imhoteptech.openboard.ui.theme.AppThemeMode

data class SyncSettings(
    val repo: String,
    val pat: String,
    val passphrase: String,
    val autoSync: Boolean,
    val backgroundSync: Boolean = true,
) {
    val isConfigured: Boolean
        get() = repo.trim().contains("/") && pat.trim().isNotEmpty() && passphrase.isNotEmpty()

    fun parsedOwnerRepo(): Pair<String, String>? {
        val parts = repo.trim().split("/").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size != 2) return null
        return parts[0] to parts[1]
    }
}

class SyncPreferences(context: Context) {
    private val plainPrefs: SharedPreferences =
        context.getSharedPreferences("openboard_prefs", Context.MODE_PRIVATE)

    private val secretPrefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "openboard_secrets",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrElse {
        // Fallback only if Keystore is unavailable on an unusual emulator/device
        context.getSharedPreferences("openboard_secrets_fallback", Context.MODE_PRIVATE)
    }

    var repo: String
        get() = plainPrefs.getString(KEY_REPO, "") ?: ""
        set(value) = plainPrefs.edit().putString(KEY_REPO, value.trim()).apply()

    var pat: String
        get() = secretPrefs.getString(KEY_PAT, "") ?: ""
        set(value) = secretPrefs.edit().putString(KEY_PAT, value.trim()).apply()

    var passphrase: String
        get() = secretPrefs.getString(KEY_PASSPHRASE, "") ?: ""
        set(value) = secretPrefs.edit().putString(KEY_PASSPHRASE, value).apply()

    var autoSync: Boolean
        get() = plainPrefs.getBoolean(KEY_AUTO_SYNC, true)
        set(value) = plainPrefs.edit().putBoolean(KEY_AUTO_SYNC, value).apply()

    var backgroundSync: Boolean
        get() = plainPrefs.getBoolean(KEY_BACKGROUND_SYNC, true)
        set(value) = plainPrefs.edit().putBoolean(KEY_BACKGROUND_SYNC, value).apply()

    var themeMode: AppThemeMode
        get() = AppThemeMode.fromKey(plainPrefs.getString(KEY_THEME_MODE, AppThemeMode.DARK.key))
        set(value) = plainPrefs.edit().putString(KEY_THEME_MODE, value.key).apply()

    fun loadSyncSettings(): SyncSettings = SyncSettings(
        repo = repo,
        pat = pat,
        passphrase = passphrase,
        autoSync = autoSync,
        backgroundSync = backgroundSync,
    )

    fun saveSyncSettings(
        repo: String,
        pat: String,
        passphrase: String,
        autoSync: Boolean,
        backgroundSync: Boolean = this.backgroundSync,
    ) {
        this.repo = repo
        this.pat = pat
        this.passphrase = passphrase
        this.autoSync = autoSync
        this.backgroundSync = backgroundSync
    }

    companion object {
        private const val KEY_REPO = "sync_repo"
        private const val KEY_PAT = "github_pat"
        private const val KEY_PASSPHRASE = "sync_passphrase"
        private const val KEY_AUTO_SYNC = "sync_auto_enabled"
        private const val KEY_BACKGROUND_SYNC = "sync_background_enabled"
        private const val KEY_THEME_MODE = "theme_mode"
    }
}
