package no.nav.helse.innmeldinger

import no.nav.helse.AbstractRedTeamTest.MutableClock
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals

internal class NavnecacheTest {
    private val klokke = MutableClock(LocalDateTime.of(2026, 12, 14, 9, 0).atZone(ZoneId.of("Europe/Oslo")).toInstant())

    @Test
    fun `slår opp et navn én gang per dag`() {
        val navn = mutableListOf("Kari", "Kari Nordmann")
        val oppslag = mutableListOf<String>()
        val cache =
            Navnecache(klokke) {
                oppslag += it
                navn.removeFirst()
            }

        assertEquals("Kari", cache.navn("U1"))
        klokke += Duration.ofHours(6)
        assertEquals("Kari", cache.navn("U1"))
        assertEquals(1, oppslag.size)

        klokke += Duration.ofHours(12)
        assertEquals("Kari Nordmann", cache.navn("U1"))
        assertEquals(2, oppslag.size)
    }

    @Test
    fun `husker ikke et mislykket oppslag`() {
        val svar = mutableListOf(null, "Kari")
        val cache = Navnecache(klokke) { svar.removeFirst() }

        assertEquals(null, cache.navn("U1"))
        assertEquals("Kari", cache.navn("U1"))
    }
}
