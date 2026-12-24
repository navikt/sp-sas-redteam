package no.nav.helse.innmeldinger

import no.nav.helse.model.erHelligdag
import org.slf4j.LoggerFactory
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields

interface Innmeldingskilde {
    fun hentInnmeldinger(fra: Instant): List<Innmelding>

    fun permalenke(innmelding: Innmelding): String

    fun navn(brukerId: String): String
}

/** Linjen i morgenmeldingen som begynner med dette, er sammendraget og byttes ut når tallene endres. */
const val SAMMENDRAGSMERKE = ":inbox_tray: "

/** Som [SAMMENDRAGSMERKE], men for Jira-sakene. Linjen står under sammendraget av vaktsakene. */
const val JIRASAMMENDRAGSMERKE = ":ticket: "

/** Sammendragene i morgenmeldingen, i den rekkefølgen de står. */
val SAMMENDRAGSMERKER = listOf(SAMMENDRAGSMERKE, JIRASAMMENDRAGSMERKE)

internal fun oppramsing(deler: List<String>) =
    if (deler.size <= 1) {
        deler.joinToString()
    } else {
        deler.dropLast(1).joinToString(", ") + " og " + deler.last()
    }

/** Oversikten i tråden og det korte sammendraget i morgenmeldingen, laget fra samme oppslag i Slack. */
data class Innmeldingstekster(
    val oversikt: String,
    val sammendrag: String,
)

/**
 * Lager den daglige oversikten over innmeldinger. Ut går bare permalenker, tidspunkter,
 * hastegrad, tall og navnet på den som har tatt en sak – aldri meldingstekst.
 * A-saker som ikke er ferdige, løftes fram øverst. Innenfor hver gruppe kommer den eldste saken først.
 * Saker uten hastegrad vises med «?». Alderen regnes i arbeidsdager.
 */
class Innmeldingsoversikt(
    private val kilde: Innmeldingskilde,
    private val startdato: LocalDate,
    private val ukerIStatistikk: Long = 8,
) {
    private val logger = LoggerFactory.getLogger("red-team-innmeldinger")

    fun lag(nå: Instant): String = lagTekster(nå).oversikt

    fun lagTekster(nå: Instant): Innmeldingstekster {
        val idag = nå.dato
        val fra = startdato.atStartOfDay(oslo).toInstant()
        val innmeldinger =
            kilde
                .hentInnmeldinger(fra)
                .filter { it.tidspunkt >= fra }
                .sortedBy { it.tidspunkt }
        val åpne = innmeldinger.filter { it.status.åpen }
        logger.debug("Lager oversikt over innmeldinger: ${innmeldinger.size} totalt, ${åpne.size} åpne")

        val (haster, øvrige) = åpne.partition { it.hastegrad == Hastegrad.A }
        val ikkeTatt = øvrige.filter { it.status == Status.IKKE_TATT }
        val underArbeid = øvrige.filter { it.status == Status.UNDER_ARBEID }
        val oversikt =
            buildString {
                appendLine("*Vaktsaker* (fra og med ${startdato.format(datoformat)})")
                seksjon(":rotating_light: *Haster*", haster, idag, visStatus = true)
                seksjon(":new: *Ikke tatt*", ikkeTatt, idag, visStatus = false)
                seksjon(":eyes: *Under arbeid*", underArbeid, idag, visStatus = false)
                appendLine()
                appendLine(":bar_chart: *Statistikk per uke*")
                appendLine("```")
                ukestatistikk(innmeldinger, idag).forEach { appendLine(it) }
                appendLine()
                appendLine("🟩 løst · 🟦 eget spor · 🟧 åpne nå")
                appendLine("```")
            }.trimEnd()
        return Innmeldingstekster(oversikt, sammendrag(haster, ikkeTatt, underArbeid, idag))
    }

    private fun sammendrag(
        haster: List<Innmelding>,
        ikkeTatt: List<Innmelding>,
        underArbeid: List<Innmelding>,
        idag: LocalDate,
    ): String {
        val åpne = haster + ikkeTatt + underArbeid
        if (åpne.isEmpty()) return "$SAMMENDRAGSMERKE*Ingen åpne vaktsaker* :tada:"
        val eldste = åpne.maxOf { alder(it, idag) }
        val antall = if (åpne.size == 1) "1 åpen vaktsak" else "${åpne.size} åpne vaktsaker"
        val fordeling =
            listOfNotNull(
                ":rotating_light: ${haster.size} haster".takeIf { haster.isNotEmpty() },
                "${ikkeTatt.size} ikke tatt".takeIf { ikkeTatt.isNotEmpty() },
                "${underArbeid.size} under arbeid".takeIf { underArbeid.isNotEmpty() },
            )
        val alder =
            when {
                åpne.size == 1 && eldste == 0L -> "Den kom inn i dag."
                åpne.size == 1 -> "Den er ${arbeidsdager(eldste)} gammel."
                eldste == 0L -> "De kom inn i dag."
                else -> "Den eldste er ${arbeidsdager(eldste)} gammel."
            }
        return "$SAMMENDRAGSMERKE*$antall:* ${oppramsing(fordeling)}. $alder"
    }

    private fun StringBuilder.seksjon(
        overskrift: String,
        innmeldinger: List<Innmelding>,
        idag: LocalDate,
        visStatus: Boolean,
    ) {
        if (innmeldinger.isEmpty()) return
        appendLine()
        appendLine("$overskrift (${innmeldinger.size})")
        innmeldinger
            .sortedBy { it.tidspunkt }
            .forEach { appendLine(linje(it, idag, visStatus)) }
    }

    private fun linje(
        innmelding: Innmelding,
        idag: LocalDate,
        visStatus: Boolean,
    ): String {
        val deler =
            buildList {
                add("*${innmelding.hastegrad ?: "?"}*")
                add(
                    "<${kilde.permalenke(innmelding)}|${innmelding.tidspunkt.atZone(oslo).format(tidspunktformat)}> " +
                        "(${alderTekst(alder(innmelding, idag))})",
                )
                if (visStatus) add(if (innmelding.status == Status.UNDER_ARBEID) "under arbeid" else "ikke tatt")
                if (innmelding.status == Status.UNDER_ARBEID) {
                    innmelding.tattAv
                        .takeIf { it.isNotEmpty() }
                        ?.let { brukere -> add(brukere.joinToString { escape(kilde.navn(it)) }) }
                }
            }
        return "• " + deler.joinToString(" – ")
    }

    private fun ukestatistikk(
        innmeldinger: List<Innmelding>,
        idag: LocalDate,
    ): List<String> {
        val denneUka = idag.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val førsteUke =
            maxOf(
                startdato.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
                denneUka.minusWeeks(ukerIStatistikk - 1),
            )
        val perUke = innmeldinger.groupBy { it.tidspunkt.dato.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
        val uker =
            generateSequence(førsteUke) { it.plusWeeks(1) }
                .takeWhile { !it.isAfter(denneUka) }
                .map { mandag -> mandag to perUke[mandag].orEmpty() }
                .toList()
        val flest = uker.maxOf { (_, uka) -> uka.size }
        val overskrift = rad("Uke", "Inn", "Løst", "Eget spor", "Åpne")
        return listOf(overskrift) +
            uker.map { (mandag, uka) ->
                val tall =
                    rad(
                        "${mandag.get(WeekFields.ISO.weekOfWeekBasedYear())}",
                        "${uka.size}",
                        "${uka.count { it.status == Status.LØST }}",
                        "${uka.count { it.status == Status.EGET_SPOR }}",
                        "${uka.count { it.status.åpen }}",
                    )
                val søyle = søyle(uka, flest).takeIf { it.isNotEmpty() }?.let { "  $it" }.orEmpty()
                tall + søyle + if (mandag == denneUka) " (så langt)" else ""
            }
    }

    // Kolonnene høyrestilles, så tallene står under hverandre i kodeblokken
    private fun rad(
        uke: String,
        inn: String,
        løst: String,
        egetSpor: String,
        åpne: String,
    ) = uke.padStart(3) + inn.padStart(5) + løst.padStart(6) + egetSpor.padStart(11) + åpne.padStart(6)

    // Én rute per innmelding, men skalert ned så den lengste søyla ikke blir bredere enn MAKS_SØYLE.
    // Emoji, fordi blokk- og skyggetegn får ujevn høyde i Slacks skrift.
    private fun søyle(
        uka: List<Innmelding>,
        flest: Int,
    ): String {
        fun tegn(antall: Int) =
            when {
                antall == 0 -> 0
                flest <= MAKS_SØYLE -> antall
                else -> maxOf(1, Math.round(antall.toDouble() * MAKS_SØYLE / flest).toInt())
            }
        return "🟩".repeat(tegn(uka.count { it.status == Status.LØST })) +
            "🟦".repeat(tegn(uka.count { it.status == Status.EGET_SPOR })) +
            "🟧".repeat(tegn(uka.count { it.status.åpen }))
    }

    // Arbeidsdager etter innmeldingsdagen, til og med i dag. En sak fra lørdag er dermed 1 arbeidsdag gammel på mandag.
    private fun alder(
        innmelding: Innmelding,
        idag: LocalDate,
    ) = innmelding.tidspunkt.dato
        .plusDays(1)
        .datesUntil(idag.plusDays(1))
        .filter { it.dayOfWeek != DayOfWeek.SATURDAY && it.dayOfWeek != DayOfWeek.SUNDAY && !erHelligdag(it) }
        .count()

    private fun alderTekst(arbeidsdager: Long) =
        when (arbeidsdager) {
            0L -> "i dag"
            else -> "${arbeidsdager(arbeidsdager)} siden"
        }

    private fun arbeidsdager(antall: Long) = if (antall == 1L) "1 arbeidsdag" else "$antall arbeidsdager"

    private fun escape(tekst: String) = tekst.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private companion object {
        const val MAKS_SØYLE = 12
        val oslo: ZoneId = ZoneId.of("Europe/Oslo")
        val Instant.dato: LocalDate get() = atZone(oslo).toLocalDate()
        val datoformat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
        val tidspunktformat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM 'kl.' HH:mm")
    }
}
