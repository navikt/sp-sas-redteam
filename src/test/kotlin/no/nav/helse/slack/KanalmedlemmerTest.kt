package no.nav.helse.slack

import no.nav.helse.innmeldinger.BrukerSvar.Bruker
import no.nav.helse.model.MemberDto
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

internal class KanalmedlemmerTest {
    private var nå = Instant.parse("2026-12-14T08:00:00Z")
    private val klokke =
        object : Clock() {
            override fun getZone(): ZoneId = ZoneId.of("UTC")

            override fun withZone(zone: ZoneId?) = this

            override fun instant() = nå
        }

    private val brukere =
        mutableMapOf(
            "U1" to Bruker(name = "theoden", realName = "Théoden"),
            "U2" to Bruker(name = "eowyn", realName = "Éowyn"),
            "B1" to Bruker(name = "speilvakt", erBot = true),
            "U3" to Bruker(name = "saruman", realName = "Saruman", erDeaktivert = true),
        )
    private var feiler = false
    private val kanalmedlemmer =
        Kanalmedlemmer(
            hentMedlemmer = {
                if (feiler) throw RuntimeException("Slack er nede")
                brukere.keys.toList()
            },
            slåOpp = { brukere[it] },
            clock = klokke,
        )

    @Test
    fun `alle i kanalen unntatt bots og deaktiverte, sortert på navn`() {
        assertEquals(listOf(MemberDto("Éowyn", "U2"), MemberDto("Théoden", "U1")), kanalmedlemmer())
    }

    @Test
    fun `nye i kanalen kommer med etter ti minutter`() {
        kanalmedlemmer()
        brukere["U4"] = Bruker(name = "gamling", realName = "Gamling")
        assertEquals(2, kanalmedlemmer().size)

        nå += Duration.ofMinutes(10)
        assertEquals(3, kanalmedlemmer().size)
    }

    @Test
    fun `bruker lista fra forrige gang når Slack feiler`() {
        val forrige = kanalmedlemmer()
        feiler = true
        nå += Duration.ofMinutes(10)
        assertEquals(forrige, kanalmedlemmer())
    }

    @Test
    fun `feiler når Slack feiler første gang`() {
        feiler = true
        assertThrows<RuntimeException> { kanalmedlemmer() }
    }
}
