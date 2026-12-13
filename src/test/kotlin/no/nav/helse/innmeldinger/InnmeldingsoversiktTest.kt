package no.nav.helse.innmeldinger

import org.junit.jupiter.api.Test
import tools.jackson.module.kotlin.jacksonMapperBuilder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class InnmeldingsoversiktTest {
    private val sone = ZoneId.of("Europe/Oslo")
    private val startdato = LocalDate.of(2026, 11, 23)
    private val nå: Instant = LocalDateTime.of(2026, 12, 11, 7, 0).atZone(sone).toInstant()

    @Test
    fun `løfter fram A-saker som ikke er ferdige, grupperer resten etter status med eldste først og teller per uke`() {
        val ikkeTattLenge = melding(LocalDateTime.of(2026, 11, 24, 9, 0))
        val underArbeidLenge = melding(LocalDateTime.of(2026, 11, 25, 10, 0), "eyes::skin-tone-2" to "U1")
        val ikkeTatt = melding(LocalDateTime.of(2026, 12, 9, 8, 0)) + ("text" to "*Hastegrad:* C - Ønsker svar i løpet av uka")
        val ukjentSubtype =
            melding(LocalDateTime.of(2026, 12, 9, 9, 0)) +
                mapOf("subtype" to "en_ny_subtype", "text" to "A - Det haster veldig <!subteam^S123>")
        val løst = melding(LocalDateTime.of(2026, 12, 10, 8, 0), "eyes" to "U2", "checked" to "U2")
        val egetSpor = melding(LocalDateTime.of(2026, 12, 10, 9, 0), "eyes" to "U2", "notert" to "U2")
        val hasterUnderArbeid = melding(LocalDateTime.of(2026, 12, 10, 10, 0), "eyes" to "U1") + ("text" to "A - Det haster veldig")
        val underArbeid = melding(LocalDateTime.of(2026, 12, 11, 6, 30), "eyes" to "U2") + ("text" to "B - Ønsker svar i løpet av dagen")
        val systemmelding = melding(LocalDateTime.of(2026, 12, 10, 11, 0)) + ("subtype" to "channel_join")
        val trådsvarTilKanalen = melding(LocalDateTime.of(2026, 12, 10, 12, 0)) + ("subtype" to "thread_broadcast")
        val førStart = melding(LocalDateTime.of(2026, 11, 20, 9, 0))

        val oversikt =
            oversikt(
                ikkeTattLenge,
                underArbeidLenge,
                ikkeTatt,
                ukjentSubtype,
                løst,
                egetSpor,
                hasterUnderArbeid,
                underArbeid,
                systemmelding,
                trådsvarTilKanalen,
                førStart,
            ).lag(nå)

        assertEquals(
            """
            |*Vaktsaker* (fra og med 23.11.2026)
            |
            |:rotating_light: *Haster* (2)
            |• *A* – <${lenke(ukjentSubtype)}|09.12 kl. 09:00> (2 arbeidsdager siden) – ikke tatt
            |• *A* – <${lenke(hasterUnderArbeid)}|10.12 kl. 10:00> (1 arbeidsdag siden) – under arbeid – Kari
            |
            |:new: *Ikke tatt* (2)
            |• *?* – <${lenke(ikkeTattLenge)}|24.11 kl. 09:00> (13 arbeidsdager siden)
            |• *C* – <${lenke(ikkeTatt)}|09.12 kl. 08:00> (2 arbeidsdager siden)
            |
            |:eyes: *Under arbeid* (2)
            |• *?* – <${lenke(underArbeidLenge)}|25.11 kl. 10:00> (12 arbeidsdager siden) – Kari
            |• *B* – <${lenke(underArbeid)}|11.12 kl. 06:30> (i dag) – Per
            |
            |:bar_chart: *Statistikk per uke*
            |```
            |Uke  Inn  Løst  Eget spor  Åpne
            | 48    2     0          0     2  🟧🟧
            | 49    0     0          0     0
            | 50    6     1          1     4  🟩🟦🟧🟧🟧🟧 (så langt)
            |
            |🟩 løst · 🟦 eget spor · 🟧 åpne nå
            |```
            """.trimMargin(),
            oversikt,
        )
    }

    @Test
    fun `lager et kort sammendrag til morgenmeldingen`() {
        val haster = melding(LocalDateTime.of(2026, 12, 9, 8, 0)) + ("text" to "A - Det haster veldig")
        val ikkeTatt = melding(LocalDateTime.of(2026, 12, 8, 8, 0)) + ("text" to "B - Ønsker svar i løpet av dagen")
        val underArbeid = melding(LocalDateTime.of(2026, 12, 7, 8, 0), "eyes" to "U1")
        val løst = melding(LocalDateTime.of(2026, 11, 24, 8, 0), "checked" to "U1")

        assertEquals(
            ":inbox_tray: *3 åpne vaktsaker:* :rotating_light: 1 haster, 1 ikke tatt og 1 under arbeid. Den eldste er 4 arbeidsdager gammel.",
            oversikt(haster, ikkeTatt, underArbeid, løst).lagTekster(nå).sammendrag,
        )
        assertEquals(
            ":inbox_tray: *1 åpen vaktsak:* 1 under arbeid. Den er 4 arbeidsdager gammel.",
            oversikt(underArbeid, løst).lagTekster(nå).sammendrag,
        )
        val iDag = melding(LocalDateTime.of(2026, 12, 11, 6, 0))
        val iDagOgså = melding(LocalDateTime.of(2026, 12, 11, 6, 30))
        assertEquals(
            ":inbox_tray: *2 åpne vaktsaker:* 2 ikke tatt. De kom inn i dag.",
            oversikt(iDag, iDagOgså).lagTekster(nå).sammendrag,
        )
        assertEquals(":inbox_tray: *Ingen åpne vaktsaker* :tada:", oversikt(løst).lagTekster(nå).sammendrag)
    }

    @Test
    fun `teller ikke helger og helligdager i alderen`() {
        val julaften = melding(LocalDateTime.of(2026, 12, 24, 9, 0))
        val lørdag = melding(LocalDateTime.of(2026, 12, 26, 9, 0))

        val oversikt = oversikt(julaften, lørdag).lag(LocalDateTime.of(2026, 12, 28, 7, 0).atZone(sone).toInstant())

        assertTrue("|24.12 kl. 09:00> (1 arbeidsdag siden)\n" in oversikt, oversikt)
        assertTrue("|26.12 kl. 09:00> (1 arbeidsdag siden)\n" in oversikt, oversikt)
    }

    @Test
    fun `viser bare statistikken når det ikke er noen åpne saker`() {
        val løst = melding(LocalDateTime.of(2026, 12, 10, 8, 0), "checked" to "U1")

        val oversikt = oversikt(løst).lag(nå)

        assertTrue(oversikt.startsWith("*Vaktsaker* (fra og med 23.11.2026)\n\n:bar_chart:"), oversikt)
    }

    @Test
    fun `skalerer søylene ned når en uke har mange innmeldinger`() {
        val mange = (0 until 40).map { melding(LocalDateTime.of(2026, 12, 7, 8, 0).plusMinutes(it.toLong()), "checked" to "U1") }
        val åpen = melding(LocalDateTime.of(2026, 12, 8, 8, 0))

        val oversikt = oversikt(*(mange + åpen).toTypedArray()).lag(nå)

        assertTrue("\n 48    0     0          0     0\n" in oversikt, oversikt)
        assertTrue("\n 50   41    40          0     1  ${"🟩".repeat(12)}🟧 (så langt)\n" in oversikt, oversikt)
    }

    @Test
    fun `innholdet i meldingen havner aldri i oversikten`() {
        val innhold = "A - Det haster. Falskt org.nr. 999999999 og falsk aktørId 9999999999999 stopper i Speil"
        val innmelding =
            melding(LocalDateTime.of(2026, 12, 10, 8, 0), "eyes" to "U1") +
                mapOf(
                    "text" to innhold,
                    "blocks" to listOf(mapOf("type" to "section", "text" to mapOf("type" to "mrkdwn", "text" to innhold))),
                    "files" to listOf(mapOf("name" to "999999999.png")),
                )

        val oversikt = oversikt(innmelding).lag(nå)

        assertFalse("999999999" in oversikt)
        assertFalse("9999999999999" in oversikt)
        assertFalse("Det haster" in oversikt)
        assertTrue("*A*" in oversikt)
    }

    @Test
    fun `leser hastegraden bare fra valget i nedtrekkslista`() {
        assertEquals(Hastegrad.A, Hastegrad.fraTekst("Hastegrad: A - Det haster veldig <!subteam^S123>"))
        assertEquals(Hastegrad.B, Hastegrad.fraTekst("*B - en ny tekst etter bindestreken*"))
        assertEquals(Hastegrad.C, Hastegrad.fraTekst("Org.nr. A-ordningen\nC - Ønsker svar i løpet av uka"))
        assertNull(Hastegrad.fraTekst("Saken gjelder A-ordningen og fane B"))
        assertNull(Hastegrad.fraTekst("DATA - noe annet"))
    }

    private fun oversikt(vararg meldinger: Map<String, Any?>) =
        Innmeldingsoversikt(
            kilde =
                object : Innmeldingskilde {
                    override fun hentInnmeldinger(fra: Instant) =
                        tolkHistorikk(json.writeValueAsBytes(mapOf("ok" to true, "messages" to meldinger.toList())).inputStream())
                            .messages
                            .tilInnmeldinger()

                    override fun permalenke(innmelding: Innmelding) = "https://slack.test/p${innmelding.ts}"

                    override fun navn(brukerId: String) = mapOf("U1" to "Kari", "U2" to "Per").getValue(brukerId)
                },
            startdato = startdato,
        )

    private fun lenke(melding: Map<String, Any?>) = "https://slack.test/p${melding["ts"]}"

    private fun melding(
        tidspunkt: LocalDateTime,
        vararg reaksjoner: Pair<String, String>,
    ): Map<String, Any?> =
        mapOf(
            "type" to "message",
            "ts" to "${tidspunkt.atZone(sone).toEpochSecond()}.000100",
            "bot_id" to "B0789",
            "reactions" to reaksjoner.map { (emoji, bruker) -> mapOf("name" to emoji, "users" to listOf(bruker), "count" to 1) },
        )

    private val json = jacksonMapperBuilder().build()
}
