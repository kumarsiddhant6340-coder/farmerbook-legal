package `in`.farmerbook.app.data.preferences

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppLanguage(val storageKey: String, val localeTag: String) {
    /**
     * Private-use ISO 639-3 tag 'qaa' never matches values-hi/ or values-en/,
     * forcing Android to resolve strictly to default values/strings.xml (Hinglish)
     * even when the phone system language is English or Hindi.
     */
    HINGLISH("hinglish", "qaa"),
    HINDI("hindi", "hi"),
    ENGLISH("english", "en");

    companion object {
        fun fromKey(key: String?): AppLanguage =
            entries.firstOrNull { it.storageKey == key } ?: HINGLISH
    }
}

enum class AppThemeMode(val storageKey: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): AppThemeMode =
            entries.firstOrNull { it.storageKey == key } ?: SYSTEM
    }
}

data class UserPreferences(
    val language: AppLanguage = AppLanguage.HINGLISH,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val wifiOnlyPhotoUpload: Boolean = false, // default OFF per confirmed choice
    val lowStockNotificationsEnabled: Boolean = false, // default OFF per spec Section 8
    val onboardingCompleted: Boolean = false,
    val demoModeActive: Boolean = false,
    val businessName: String = "",
    val businessLogoPath: String = "",
)

class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(readState())
    val state: StateFlow<UserPreferences> = _state.asStateFlow()

    private fun readState() = UserPreferences(
        language = AppLanguage.fromKey(prefs.getString(KEY_LANGUAGE, AppLanguage.HINGLISH.storageKey)),
        themeMode = AppThemeMode.fromKey(prefs.getString(KEY_THEME, AppThemeMode.SYSTEM.storageKey)),
        wifiOnlyPhotoUpload = prefs.getBoolean(KEY_WIFI_ONLY_PHOTO, false),
        lowStockNotificationsEnabled = prefs.getBoolean(KEY_LOW_STOCK_NOTIF, false),
        onboardingCompleted = prefs.getBoolean(KEY_ONBOARDING_DONE, false),
        demoModeActive = prefs.getBoolean(KEY_DEMO_MODE, false),
        businessName = prefs.getString(KEY_BUSINESS_NAME, "").orEmpty(),
        businessLogoPath = prefs.getString(KEY_BUSINESS_LOGO_PATH, "").orEmpty(),
    )

    fun setLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, language.storageKey).apply()
        _state.value = _state.value.copy(language = language)
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.storageKey).apply()
        _state.value = _state.value.copy(themeMode = mode)
    }

    fun setWifiOnlyPhotoUpload(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WIFI_ONLY_PHOTO, enabled).apply()
        _state.value = _state.value.copy(wifiOnlyPhotoUpload = enabled)
    }

    fun setLowStockNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOW_STOCK_NOTIF, enabled).apply()
        _state.value = _state.value.copy(lowStockNotificationsEnabled = enabled)
    }

    fun setBusinessName(name: String) {
        val cleaned = name.trim()
        prefs.edit().putString(KEY_BUSINESS_NAME, cleaned).apply()
        _state.value = _state.value.copy(businessName = cleaned)
    }

    fun setBusinessLogoPath(path: String) {
        prefs.edit().putString(KEY_BUSINESS_LOGO_PATH, path).apply()
        _state.value = _state.value.copy(businessLogoPath = path)
    }

    fun startDemoMode() {
        prefs.edit()
            .putBoolean(KEY_ONBOARDING_DONE, true)
            .putBoolean(KEY_DEMO_MODE, true)
            .remove(KEY_BILTI_DRAFT)
            .apply()
        _state.value = _state.value.copy(onboardingCompleted = true, demoModeActive = true)
    }

    fun startRealSheetMode() {
        prefs.edit()
            .putBoolean(KEY_ONBOARDING_DONE, true)
            .putBoolean(KEY_DEMO_MODE, false)
            .remove(KEY_BILTI_DRAFT)
            .apply()
        _state.value = _state.value.copy(onboardingCompleted = true, demoModeActive = false)
    }

    fun returnToOnboarding() {
        prefs.edit()
            .putBoolean(KEY_ONBOARDING_DONE, false)
            .putBoolean(KEY_DEMO_MODE, false)
            .remove(KEY_BILTI_DRAFT)
            .apply()
        _state.value = _state.value.copy(onboardingCompleted = false, demoModeActive = false)
    }

    /**
     * Wipes all user-specific local preferences during Account Delete.
     * Language and theme remain readable so the confirmation message renders in the user's chosen language.
     */
    fun clearAllForAccountDelete() {
        prefs.edit()
            .putBoolean(KEY_ONBOARDING_DONE, false)
            .putBoolean(KEY_DEMO_MODE, false)
            .putBoolean(KEY_WIFI_ONLY_PHOTO, false)
            .putBoolean(KEY_LOW_STOCK_NOTIF, false)
            .remove(KEY_BILTI_DRAFT)
            .remove(KEY_BUSINESS_NAME)
            .remove(KEY_BUSINESS_LOGO_PATH)
            .apply()
        _state.value = _state.value.copy(
            onboardingCompleted = false,
            demoModeActive = false,
            wifiOnlyPhotoUpload = false,
            lowStockNotificationsEnabled = false,
            businessName = "",
            businessLogoPath = "",
        )
    }

    fun saveDraftJson(json: String?) {
        val editor = prefs.edit()
        if (json.isNullOrBlank()) editor.remove(KEY_BILTI_DRAFT) else editor.putString(KEY_BILTI_DRAFT, json)
        editor.apply()
    }

    fun readDraftJson(): String? = prefs.getString(KEY_BILTI_DRAFT, null)

    companion object {
        private const val PREFS_NAME = "farmerbook_prefs"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_WIFI_ONLY_PHOTO = "wifi_only_photo_upload"
        private const val KEY_LOW_STOCK_NOTIF = "low_stock_notifications_enabled"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_DEMO_MODE = "demo_mode"
        private const val KEY_BILTI_DRAFT = "bilti_form_draft_v1"
        private const val KEY_BUSINESS_NAME = "business_name"
        private const val KEY_BUSINESS_LOGO_PATH = "business_logo_path"
    }
}
