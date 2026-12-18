package no.nav.helse.innmeldinger

import org.slf4j.LoggerFactory
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Lager oversikten over åpne saker i #bømlo-bare-jira-saker. Status leses fra de samme emojiene
 * som for vaktsakene. Bare én telling øverst, uten hastegrad, alder eller statistikk.
 * Ut går bare permalenker, tidspunkter og navnet på den som har tatt en sak – aldri meldingstekst.
 */
class Jiraoversikt(
    private val kilde: Innmeldingskilde,
    private val startdato: LocalDate,
) {
    private val logger = LoggerFactory.getLogger("red-team-innmeldinger")

    fun lag(): String {
        val fra = startdato.atStartOfDay(oslo).toInstant()
        val åpne =
            kilde
                .hentInnmeldinger(fra)
                .filter { it.tidspunkt >= fra && it.status.åpen }
                .sortedBy { it.tidspunkt }
        logger.debug("Lager oversikt over Jira-saker: ${åpne.size} åpne")
        val overskrift = "*Jira-saker* (fra og med ${startdato.format(datoformat)}): "
        if (åpne.isEmpty()) return overskrift + "ingen åpne :tada:"
        return (listOf(overskrift + "${åpne.size} åpne") + åpne.map(::linje)).joinToString("\n")
    }

    private fun linje(sak: Innmelding): String {
        val deler =
            buildList {
                add("<${kilde.permalenke(sak)}|${sak.tidspunkt.atZone(oslo).format(tidspunktformat)}>")
                if (sak.status == Status.UNDER_ARBEID) {
                    add("under arbeid")
                    sak.tattAv.takeIf { it.isNotEmpty() }?.let { brukere -> add(brukere.joinToString { escape(kilde.navn(it)) }) }
                }
            }
        return "• " + deler.joinToString(" – ")
    }

    private fun escape(tekst: String) = tekst.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private companion object {
        val oslo: ZoneId = ZoneId.of("Europe/Oslo")
        val datoformat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
        val tidspunktformat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM 'kl.' HH:mm")
    }
}
