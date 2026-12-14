package no.nav.helse.model

import com.fasterxml.jackson.annotation.JsonIgnore
import no.nav.helse.mapper
import no.nav.helse.model.Teams.DayTeam
import no.nav.helse.model.Teams.RedTeamMember
import tools.jackson.databind.JsonNode
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.LocalDate

/**
 * Hvem som har speilvakt, er bare det noen har valgt for dagen. Dager uten valg har ingen på vakt.
 * [personer] er dem som kan velges, i begge rollene.
 */
class RedTeam(
    private val personer: () -> List<MemberDto>,
) {
    private val dagbestemmelser = mutableMapOf<LocalDate, MutableList<RedTeamMember>>()
    private val weekend = listOf(SATURDAY, SUNDAY)

    fun teamFor(date: LocalDate): Day {
        if (erHelligdag(date)) return NonWorkday(date)
        if (date.dayOfWeek in weekend) return NonWorkday(date)
        val valgte = dagbestemmelser[date].orEmpty()
        return Workday(
            date,
            roller.map { rolle -> DayTeam(rolle, valgte.filter { it.team == rolle }) },
        )
    }

    fun override(
        redteamNavn: List<String>,
        teamnavn: String,
        date: LocalDate,
    ) {
        validateDate(date)
        require(redteamNavn.isNotEmpty()) { TOM_SPEILVAKT }
        require(teamnavn in roller) { "Ukjent rolle: $teamnavn" }
        val kandidater = personer()
        val redteamMembers =
            redteamNavn.map { navn ->
                val person = kandidater.find { it.name == navn } ?: throw IllegalArgumentException("$navn er ikke med i teamkanalen")
                RedTeamMember(person.name, person.slackId, teamnavn)
            }
        bestemDag(date, teamnavn, redteamMembers)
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

    private fun bestemDag(
        date: LocalDate,
        teamnavn: String,
        redteamMembers: List<RedTeamMember>,
    ) {
        dagbestemmelser
            .getOrPut(date) {
                mutableListOf()
            }.apply {
                removeIf { it.team == teamnavn }
                addAll(redteamMembers)
            }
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

    private fun JsonNode.somDagbestemmelser(): MutableList<RedTeamMember> {
        if (!this.isArray) return mutableListOf()
        return this
            .values()
            .map {
                RedTeamMember(team = it["team"].asString(), name = it["name"].asString(), slackId = it["slackId"].asString())
            }.toMutableList()
    }
}

internal const val TOM_SPEILVAKT = "Velg minst én person som har speilvakt"

data class Overstyring(
    val date: LocalDate,
    val team: String,
    val redteamMembers: List<String>,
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
    val teams: List<DayTeam>,
) : Day {
    @get:JsonIgnore
    val personer = teams.flatMap { it.redteamMembers }.distinctBy { it.slackId }

    fun harSpeilvakt() = personer.isNotEmpty()
}

data class NonWorkday(
    val date: LocalDate,
) : Day
