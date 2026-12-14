package no.nav.helse

import no.nav.helse.model.Overstyring
import no.nav.helse.model.RedTeam
import no.nav.helse.model.TOM_SPEILVAKT
import no.nav.helse.slack.SlackUpdater
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.time.LocalDate

open class RedteamMediator(
    private val slackUpdater: SlackUpdater,
    private val redTeam: RedTeam,
    private val bøtte: Bøtte = object : Bøtte {},
) {
    private val logger: Logger = LoggerFactory.getLogger("red-team-mediator")

    fun override(overstyringer: List<Overstyring>) {
        logger.info("Overriding the following overstyringer: $overstyringer")
        // Sjekkes før noe lagres, så en ugyldig endring ikke stopper midt i lista
        require(overstyringer.all { it.redteamMembers.isNotEmpty() }) { TOM_SPEILVAKT }
        val før = overstyringer.map { it.date }.distinct().associateWith { redTeam.teamFor(it) }
        overstyringer.forEach { overstyring ->
            redTeam.override(overstyring.redteamMembers, overstyring.team, overstyring.date)
        }
        bøtte.lagreDagbestemmelser(redTeam.dagbestemmelserSomJson())
        // Én gang per dag, så flere endringer samme dag gir én oppdatering i Slack
        før.forEach { (dato, speilvaktFør) -> slackUpdater.handleOverride(dato, speilvaktFør) }
        logger.info("Completed override of the following overstyringer: $overstyringer")
    }

    fun update() {
        slackUpdater.update()
    }

    fun teamFor(date: LocalDate) = redTeam.teamFor(date)

    open fun redTeamCalendar(span: Pair<LocalDate, LocalDate>) = redTeam.redTeamCalendar(span)
}
