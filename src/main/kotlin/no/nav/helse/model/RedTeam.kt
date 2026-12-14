package no.nav.helse.model

import no.nav.helse.mapper
import tools.jackson.databind.JsonNode
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.LocalDate

/**
 * Hvem som har speilvakt, er bare det noen har valgt for dagen. Dager uten valg har ingen på vakt.
 * [personer] er dem som kan velges.
 */
class RedTeam(
    private val personer: () -> List<MemberDto>,
) {
    private val dagbestemmelser = mutableMapOf<LocalDate, List<RedTeamMember>>()
    private val weekend = listOf(SATURDAY, SUNDAY)

    fun teamFor(date: LocalDate): Day {
        if (erHelligdag(date)) return NonWorkday(date)
        if (date.dayOfWeek in weekend) return NonWorkday(date)
        return Workday(date, dagbestemmelser[date].orEmpty())
    }

    fun override(
        redteamNavn: List<String>,
        date: LocalDate,
    ) {
        validateDate(date)
        require(redteamNavn.isNotEmpty()) { TOM_SPEILVAKT }
        val kandidater = personer()
        dagbestemmelser[date] =
            redteamNavn.distinct().map { navn ->
                val person = kandidater.find { it.name == navn } ?: throw IllegalArgumentException("$navn er ikke med i teamkanalen")
                RedTeamMember(person.name, person.slackId)
            }
    }

    fun redTeamCalendar(span: Pair<LocalDate, LocalDate>): RedTeamCalendarDto {
        require(span.first.isBefore(span.second) || span.first == span.second) { "Invalid date span to generate team for" }
        val redTeams =
            span.first
                .datesUntil(span.second)
                .map { teamFor(it) }
                .toList() + teamFor(span.second)
        return RedTeamCalendarDto(personer(), redTeams)
    }

    private fun validateDate(date: LocalDate) {
        require(teamFor(date) is Workday) { "Trying to override red team for a non-workday: $date" }
    }

    fun dagbestemmelserSomJson() = jacksonObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(dagbestemmelser)

    fun byttUtDagbestemmelserFraFastlager(overridesFraBøtta: String) {
        val nyeOverstyringer = jacksonObjectMapper().readTree(overridesFraBøtta)
        val ersatz =
            nyeOverstyringer
                .propertyNames()
                .asSequence()
                .map {
                    LocalDate.parse(it) to nyeOverstyringer[it].somDagbestemmelser()
                }.toMap()

        dagbestemmelser.clear()
        dagbestemmelser.putAll(ersatz)
    }

    // Dager som ble lagret mens speilvakt hadde roller, har et team-felt, og samme person kan stå der to ganger
    private fun JsonNode.somDagbestemmelser(): List<RedTeamMember> {
        if (!this.isArray) return emptyList()
        return this
            .values()
            .map { RedTeamMember(name = it["name"].asString(), slackId = it["slackId"].asString()) }
            .distinctBy { it.slackId }
    }
}

internal const val TOM_SPEILVAKT = "Velg minst én person som har speilvakt"

data class Overstyring(
    val date: LocalDate,
    val speilvakt: List<String>,
)

data class RedTeamCalendarDto(
    val personer: List<MemberDto>,
    val days: List<Day>,
) {
    fun json(): String = mapper.writeValueAsString(this)
}

interface Day {
    fun json(): String = mapper.writeValueAsString(this)
}

data class Workday(
    val date: LocalDate,
    val speilvakt: List<RedTeamMember>,
) : Day {
    fun harSpeilvakt() = speilvakt.isNotEmpty()
}

data class NonWorkday(
    val date: LocalDate,
) : Day
