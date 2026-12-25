package `in`.farmerbook.app

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import `in`.farmerbook.app.data.demo.DemoRepository
import `in`.farmerbook.app.data.demo.DemoSeedData
import `in`.farmerbook.app.data.preferences.AppLanguage
import `in`.farmerbook.app.data.preferences.AppPreferences
import `in`.farmerbook.app.domain.Bilti
import `in`.farmerbook.app.domain.BiltiCalculator
import `in`.farmerbook.app.domain.BiltiLine
import `in`.farmerbook.app.domain.LineType
import `in`.farmerbook.app.domain.RateUnit
import `in`.farmerbook.app.domain.RecordStatus
import `in`.farmerbook.app.ui.createLocalizedContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale

/**
 * 8 distinct Robolectric tests for package identity, pinned Hinglish default language,
 * Wi-Fi-only photo preference default, 32-bilti Demo dataset, and Demo CRUD.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FarmerBookPhase2Test {

    @Test
    fun packageName_appName_and_singleSourceSupportEmail() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("in.farmerbook.app", context.packageName)
        assertEquals("FarmerBook", context.getString(R.string.app_name))
        assertEquals("kumarsiddhant6340@gmail.com", context.getString(R.string.support_email))
    }

    @Test
    fun defaultLanguage_staysHinglishWhenPhoneLocaleIsEnglish() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val phoneEnglish = base.createConfigurationContext(
            Configuration(base.resources.configuration).apply { setLocale(Locale.ENGLISH) }
        )
        val pinned = createLocalizedContext(phoneEnglish, AppLanguage.HINGLISH)
        assertEquals("Bikri", pinned.getString(R.string.nav_bikri))
        assertEquals("Ghar", pinned.getString(R.string.nav_home))
    }

    @Test
    fun defaultLanguage_staysHinglishWhenPhoneLocaleIsHindi() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val phoneHindi = base.createConfigurationContext(
            Configuration(base.resources.configuration).apply { setLocale(Locale.forLanguageTag("hi")) }
        )
        val pinned = createLocalizedContext(phoneHindi, AppLanguage.HINGLISH)
        assertEquals("Bikri", pinned.getString(R.string.nav_bikri))
        assertEquals("Ghar", pinned.getString(R.string.nav_home))
    }

    @Test
    fun explicitLanguageSwitch_resolvesHindiAndEnglish() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("बिक्री", createLocalizedContext(base, AppLanguage.HINDI).getString(R.string.nav_bikri))
        assertEquals("Sales", createLocalizedContext(base, AppLanguage.ENGLISH).getString(R.string.nav_bikri))
    }

    @Test
    fun preferences_wifiOnlyPhotoDefaultsToOff() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val prefs = AppPreferences(base)
        assertEquals(AppLanguage.HINGLISH, prefs.state.value.language)
        assertFalse(prefs.state.value.wifiOnlyPhotoUpload)
    }

    @Test
    fun demoSeed_has30PlusFakeBiltisCoveringAllScenarios() {
        val list = DemoSeedData.generateBiltis(LocalDate.of(2026, 12, 24))
        assertTrue("Expected >= 30 demo biltis, got ${list.size}", list.size >= 30)
        assertTrue(list.any { it.lines.size == 1 && it.lines.first().variety.isBlank() }) // simple single crop
        assertTrue(list.any { it.lines.any { l -> l.prakar == LineType.CHHAT } && it.lines.any { l -> l.variety.isNotBlank() } }) // variety + chhat
        assertTrue(list.any { BiltiCalculator.summarizeBilti(it).maalSummaries.size >= 2 }) // multi crop
        assertTrue(list.any { BiltiCalculator.summarizeBilti(it).pendingAmountLineCount > 0 }) // blank rate
        assertTrue(list.any { BiltiCalculator.summarizeBilti(it).isAdvance }) // advance
    }

    @Test
    fun demoRepository_createEditTrashAndRestoreWorkLocally() {
        val repo = DemoRepository { LocalDate.of(2026, 12, 24) }
        val initialCount = repo.biltis.value.size

        val added = Bilti(
            biltiId = "new-demo",
            dinak = LocalDate.of(2026, 12, 24),
            party = "Test Party",
            farm = "Purva Farm",
            lines = listOf(BiltiLine("nl1", "new-demo", 1, "Aloo", LineType.VARIETY, "", BigDecimal("10"), BigDecimal("250"), BigDecimal("12"), RateUnit.KG, BigDecimal("3000"))),
        )
        repo.upsertBilti(added)
        assertEquals(initialCount + 1, repo.biltis.value.size)

        // Edit bumps revision
        repo.upsertBilti(added.copy(note = "Updated"))
        assertEquals(2, repo.biltis.value.first { it.biltiId == "new-demo" }.rev)

        // Trash sets KACHRA (never deletes row)
        repo.moveToTrash("new-demo")
        assertEquals(RecordStatus.KACHRA, repo.biltis.value.first { it.biltiId == "new-demo" }.haalat)
        assertEquals(initialCount + 1, repo.biltis.value.size)

        // Restore sets CHALU again
        repo.restoreFromTrash("new-demo")
        assertEquals(RecordStatus.CHALU, repo.biltis.value.first { it.biltiId == "new-demo" }.haalat)
    }

    @Test
    fun demoReports_neverContainVarietyOrChhatAsMaal() {
        val list = DemoSeedData.generateBiltis(LocalDate.of(2026, 12, 24))
        val keys = BiltiCalculator.reportByMaal(list).map { it.maalKey }.toSet()
        assertFalse(keys.contains("hara"))
        assertFalse(keys.contains("gulabi"))
        assertFalse(keys.contains("kala"))
        assertFalse(keys.contains("ujala"))
        assertFalse(keys.contains("chhat"))
    }
}
