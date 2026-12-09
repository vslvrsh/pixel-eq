package dev.pixeleq.app.ui.i18n

import dev.pixeleq.app.domain.model.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class PixelEqStringsTest {
    @Test
    fun resolveStrings_respectsExplicitRuEnAndSystemLocale() {
        val ru = resolveStrings(AppLanguage.RU, Locale.US)
        assertTrue(ru.isRussian)
        assertEquals("Усиление баса", ru.bassTunerTitle)
        assertEquals("Лимитер", ru.limiterTitle)
        assertEquals("Баланс каналов", ru.balanceTitle)
        assertEquals("Спад", ru.limiterRelease)
        assertEquals("AutoEq", ru.autoEqTitle)

        val en = resolveStrings(AppLanguage.EN, Locale.forLanguageTag("ru-RU"))
        assertFalse(en.isRussian)
        assertEquals("Bass Tuner", en.bassTunerTitle)
        assertEquals("Limiter", en.limiterTitle)
        assertEquals("Channel Balance", en.balanceTitle)
        assertEquals("Release", en.limiterRelease)
        assertEquals("AutoEq", en.autoEqTitle)

        assertTrue(resolveStrings(AppLanguage.SYSTEM, Locale.forLanguageTag("ru-RU")).isRussian)
        assertFalse(resolveStrings(AppLanguage.SYSTEM, Locale.US).isRussian)
    }
}
