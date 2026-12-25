package `in`.farmerbook.app.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import `in`.farmerbook.app.data.preferences.AppLanguage
import java.util.Locale

/**
 * Wraps the Compose hierarchy with a Context pinned strictly to [language].
 * Guarantees Hinglish remains default even when the phone system locale is English or Hindi.
 *
 * Uses a [ContextWrapper] around [baseContext] and preserves ActivityResultRegistryOwner and
 * OnBackPressedDispatcherOwner so `rememberLauncherForActivityResult`, `BackHandler`, and
 * Activity lookups (Credential Manager / Drive AuthorizationClient) keep working properly.
 */
@Composable
fun LocalizedContent(
    language: AppLanguage,
    content: @Composable () -> Unit,
) {
    val baseContext = LocalContext.current
    val activityResultOwner = LocalActivityResultRegistryOwner.current
        ?: baseContext.findOwner<ActivityResultRegistryOwner>()
    val backPressedOwner = LocalOnBackPressedDispatcherOwner.current
        ?: baseContext.findOwner<OnBackPressedDispatcherOwner>()

    val localizedContext = remember(baseContext, language) {
        createLocalizedContext(baseContext, language)
    }

    val providers = remember(localizedContext, activityResultOwner, backPressedOwner) {
        buildList<ProvidedValue<*>> {
            add(LocalContext provides localizedContext)
            if (activityResultOwner != null) {
                add(LocalActivityResultRegistryOwner provides activityResultOwner)
            }
            if (backPressedOwner != null) {
                add(LocalOnBackPressedDispatcherOwner provides backPressedOwner)
            }
        }.toTypedArray()
    }

    CompositionLocalProvider(*providers) {
        content()
    }
}

fun createLocalizedContext(baseContext: Context, language: AppLanguage): Context {
    val locale = Locale.forLanguageTag(language.localeTag)
    val config = Configuration(baseContext.resources.configuration).apply {
        setLocale(locale)
    }
    val configContext = baseContext.createConfigurationContext(config)
    return object : ContextWrapper(baseContext) {
        override fun getResources(): Resources = configContext.resources
        override fun getAssets(): AssetManager = configContext.assets
    }
}

private inline fun <reified T> Context.findOwner(): T? {
    var current: Context? = this
    while (current != null) {
        if (current is T) return current
        current = (current as? ContextWrapper)?.baseContext
    }
    return null
}
