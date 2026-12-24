package no.nav.helse.innmeldinger

import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals

internal class JiraoversiktTest {
    private val sone = ZoneId.of("Europe/Oslo")
    private val startdato = LocalDate.of(2026, 11, 23)

    @Test
    fun `teller de åpne sakene øverst og lister dem med den eldste først`() {
        val underArbeid = sak(LocalDateTime.of(2026, 12, 10, 10, 0), "eyes" to "U1")
        val ikkeTatt = sak(LocalDateTime.of(2026, 11, 24, 9, 0))
        val løst = sak(LocalDateTime.of(2026, 12, 9, 8, 0), "solved" to "U2")
        val egetSpor = sak(LocalDateTime.of(2026, 12, 9, 9, 0), "notert" to "U2")
        val førStart = sak(LocalDateTime.of(2026, 11, 20, 9, 0))

        assertEquals(
            """
            |*Jira-saker* (fra og med 23.11.2026): 2 åpne
            |• <https://slack.test/p${ikkeTatt.ts}|24.11 kl. 09:00>
            |• <https://slack.test/p${underArbeid.ts}|10.12 kl. 10:00> – under arbeid – Kari
            """.trimMargin(),
            oversikt(underArbeid, ikkeTatt, løst, egetSpor, førStart),
        )
    }

    @Test
    fun `sier fra når ingen saker er åpne`() {
        assertEquals(
            "*Jira-saker* (fra og med 23.11.2026): ingen åpne :tada:",
            oversikt(sak(LocalDateTime.of(2026, 12, 9, 8, 0), "checked" to "U1")),
        )
    }

    @Test
    fun `lager et kort sammendrag til morgenmeldingen`() {
        val underArbeid = sak(LocalDateTime.of(2026, 12, 10, 10, 0), "eyes" to "U1")
        val ikkeTatt = sak(LocalDateTime.of(2026, 11, 24, 9, 0))
        val løst = sak(LocalDateTime.of(2026, 12, 9, 8, 0), "solved" to "U2")

        assertEquals(":ticket: *2 åpne Jira-saker:* 1 ikke tatt og 1 under arbeid.", tekster(underArbeid, ikkeTatt, løst).sammendrag)
        assertEquals(":ticket: *1 åpen Jira-sak:* 1 under arbeid.", tekster(underArbeid).sammendrag)
        assertEquals(":ticket: *Ingen åpne Jira-saker* :tada:", tekster(løst).sammendrag)
    }

    private fun oversikt(vararg saker: Innmelding) = tekster(*saker).oversikt

    private fun tekster(vararg saker: Innmelding) =
        Jiraoversikt(
            kilde =
                object : Innmeldingskilde {
                    override fun hentInnmeldinger(fra: Instant) = saker.toList()

                    override fun permalenke(innmelding: Innmelding) = "https://slack.test/p${innmelding.ts}"

                    override fun navn(brukerId: String) = mapOf("U1" to "Kari", "U2" to "Per").getValue(brukerId)
                },
            startdato = startdato,
        ).lagTekster()

    private fun sak(
        tidspunkt: LocalDateTime,
        vararg reaksjoner: Pair<String, String>,
    ) = Innmelding(
        ts = "${tidspunkt.atZone(sone).toEpochSecond()}.000100",
        tidspunkt = tidspunkt.atZone(sone).toInstant(),
        reaksjoner = reaksjoner.associate { (emoji, bruker) -> emoji to listOf(bruker) },
    )
}
