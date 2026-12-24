package no.nav.helse.slack

import no.nav.helse.innmeldinger.Innmeldingsoversikt
import no.nav.helse.innmeldinger.Jiraoversikt
import no.nav.helse.model.Day
import no.nav.helse.model.RedTeam
import no.nav.helse.model.Workday
import no.nav.helse.slack.RedTeamSlack.Companion.medSammendrag
import no.nav.helse.slack.RedTeamSlack.Companion.medSammendragFra
import no.nav.helse.slack.RedTeamSlack.Companion.morgenmeldingstekst
import no.nav.helse.slack.RedTeamSlack.Companion.nyeSpeilvakterTekst
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class SlackUpdater(
    private val clock: Clock,
    private val slackClient: RedTeamSlack,
    private val redTeam: RedTeam,
    private val innmeldingsoversikt: Innmeldingsoversikt,
    private val jiraoversikt: Jiraoversikt? = null,
) {
    private val logger = LoggerFactory.getLogger("red-team-slack-updater")
    private val now get() = LocalDateTime.now(clock)
    private val today get() = now.toLocalDate()

    // Nye meldinger postes mellom 8 og 20, og red team tagges bare mellom 8 og 16. Oversikten oppdateres når som helst.
    private val postetimer = 8 until 20
    private val taggetimer = 8 until 16
    private val tagg get() = now.hour in taggetimer
    private val tulletidsrommet = LocalTime.of(8, 30)..LocalTime.of(9, 30)

    // Siste tekst i oversikten, så den bare redigeres når innholdet er endret
    private var sistPostet: Oversikt? = null
    private var sistPostetJira: Oversikt? = null

    // Det er mindre aktivitet blant Jira-sakene, så de hentes bare én gang i minuttet
    private val jiraintervall = Duration.ofMinutes(1)
    private var jiraHentet: Instant? = null

    // Siste sammendrag av Jira-sakene, så det kan redigeres inn uten å hente sakene på nytt
    private var jirasammendrag: String? = null

    private data class Oversikt(
        val ts: String,
        val tekst: String,
    )

    private var tulleLock = false

    /**
     * Endringer samme dag redigeres inn i morgenmeldingen. Slack varsler ikke om omtaler ved redigering,
     * så de som er nye, tagges i tråden. Feil logges, så de ikke stopper lagringen av speilvakta.
     * @param før speilvakta for dagen før endringen
     */
    fun handleOverride(
        overrideDate: LocalDate,
        før: Day,
    ) {
        if (overrideDate != today) return
        val redTeamForDay = redTeam.teamFor(today)
        if (redTeamForDay !is Workday) return
        try {
            // Slack-gruppa kan ikke være tom, så den beholder de forrige når ingen har speilvakt
            if (redTeamForDay.harSpeilvakt()) slackClient.updateRedTeamGroup(redTeamForDay)
        } catch (e: Exception) {
            logger.warn("Klarte ikke å oppdatere Slack-gruppa etter at speilvakt ble endret", e)
        }
        try {
            // Uten morgenmelding er det ingenting å redigere. Den får med endringen når den postes.
            val morgenmelding = slackClient.finnMorgenmelding(today) ?: return
            val skalTagge = tagg
            val nyTekst = medSammendragFra(morgenmelding.tekst, morgenmeldingstekst(redTeamForDay, skalTagge))
            slackClient.oppdaterMorgenmelding(ts = morgenmelding.ts, dato = today, tekst = nyTekst)
            logger.info("Morgenmeldingen er oppdatert med ny speilvakt")
            val tidligere =
                (før as? Workday)
                    ?.speilvakt
                    .orEmpty()
                    .map { it.slackId }
                    .toSet()
            val nye = redTeamForDay.speilvakt.filterNot { it.slackId in tidligere }
            if (skalTagge && nye.isNotEmpty()) slackClient.svarITråden(morgenmelding.ts, nyeSpeilvakterTekst(nye))
        } catch (e: Exception) {
            logger.warn("Klarte ikke å oppdatere morgenmeldingen etter at speilvakt ble endret", e)
        }
    }

    fun update() {
        postMorgenmeldingOgOversikt()
        tulle()
    }

    // Ser i Slack hver gang, så en slettet oversikt blir postet på nytt med en gang
    private fun postMorgenmeldingOgOversikt() {
        val morgenmelding =
            try {
                slackClient.finnMorgenmelding(today)
            } catch (e: Exception) {
                logger.warn("Klarte ikke å se etter dagens morgenmelding i Slack", e)
                return
            }
        if (morgenmelding == null) {
            if (now.hour !in postetimer) return
            val tråd = postMorgenmelding() ?: return
            postInnmeldingsoversikt(tråd)
            oppdaterJiraoversikt(tråd, jiraoversiktTs = null)
            return
        }
        val oversiktTs = morgenmelding.innmeldingsoversiktTs
        val vaktsammendrag =
            if (oversiktTs != null) {
                oppdater(oversiktTs)
            } else {
                if (now.hour in postetimer) postInnmeldingsoversikt(morgenmelding.ts)
                null
            }
        oppdaterJiraoversikt(morgenmelding.ts, morgenmelding.jiraoversiktTs)
        oppdaterSammendrag(morgenmelding, listOfNotNull(vaktsammendrag, jirasammendrag))
    }

    // Egen melding i tråden, med egen feilhåndtering, så en feil her ikke stopper oversikten over vaktsaker
    private fun oppdaterJiraoversikt(
        tråd: String,
        jiraoversiktTs: String?,
    ) {
        val jiraoversikt = jiraoversikt ?: return
        if (jiraoversiktTs == null && now.hour !in postetimer) return
        val nå = clock.instant()
        if (jiraHentet?.let { Duration.between(it, nå) < jiraintervall } == true) return
        jiraHentet = nå
        try {
            val tekster = jiraoversikt.lagTekster()
            jirasammendrag = tekster.sammendrag
            val tekst = tekster.oversikt
            if (jiraoversiktTs == null) {
                sistPostetJira = Oversikt(slackClient.postJiraoversikt(tråd = tråd, tekst = tekst), tekst)
                logger.info("Oversikten over Jira-saker er postet i tråden til dagens red team")
            } else if (sistPostetJira != Oversikt(jiraoversiktTs, tekst)) {
                slackClient.oppdaterJiraoversikt(ts = jiraoversiktTs, tekst = tekst)
                sistPostetJira = Oversikt(jiraoversiktTs, tekst)
                logger.info("Oversikten over Jira-saker er oppdatert")
            }
        } catch (e: Exception) {
            logger.warn("Klarte ikke å poste eller oppdatere oversikten over Jira-saker", e)
        }
    }

    // På dager uten speilvakt kommer oversikten likevel, i tråden til en morgenmelding uten speilvakt.
    // På arbeidsdager der ingen er valgt, tagger den Slack-gruppa, som fortsatt har de som hadde vakt sist.
    private fun postMorgenmelding(): String? {
        val redTeamForDay = redTeam.teamFor(today)
        if (redTeamForDay is Workday && redTeamForDay.harSpeilvakt()) return postMorgenmelding(redTeamForDay)
        return try {
            slackClient.postMorgenmeldingUtenRedTeam(today, manglerVakt = redTeamForDay is Workday, tagg = tagg).also {
                logger.info("Morgenmeldingen for en dag uten red team er postet")
            }
        } catch (e: Exception) {
            logger.warn("Klarte ikke å poste morgenmeldingen for en dag uten red team", e)
            null
        }
    }

    // Gruppa oppdateres først, så en feil der ikke gir en morgenmelding som aldri får oppdatert gruppa
    private fun postMorgenmelding(redTeamForDay: Workday): String? =
        try {
            slackClient.updateRedTeamGroup(redTeamForDay)
            logger.info("Today's red team has been updated in the slack user group")
            slackClient.postRedTeam(redTeamForDay, tagg).also {
                logger.info("Today's red team has been posted to slack")
            }
        } catch (e: Exception) {
            logger.warn("Error occurred attempting to use slack API", e)
            null
        }

    // Egen feilhåndtering, så en feil her ikke stopper morgenmeldingen eller gruppeoppdateringen
    private fun postInnmeldingsoversikt(tråd: String) {
        try {
            val tekst = innmeldingsoversikt.lag(clock.instant())
            val ts = slackClient.postInnmeldingsoversikt(tråd = tråd, tekst = tekst)
            sistPostet = Oversikt(ts, tekst)
            logger.info("Oversikten over innmeldinger er postet i tråden til dagens red team")
        } catch (e: Exception) {
            logger.warn("Klarte ikke å poste oversikten over innmeldinger", e)
        }
    }

    // Sammendragene i morgenmeldingen kommer først etter at oversiktene er postet, og redigeres inn,
    // så red team ikke blir tagget på nytt. Returnerer sammendraget av vaktsakene.
    private fun oppdater(oversiktTs: String): String? {
        val tekster =
            try {
                innmeldingsoversikt.lagTekster(clock.instant())
            } catch (e: Exception) {
                logger.warn("Klarte ikke å lage oversikten over innmeldinger", e)
                return null
            }
        try {
            if (sistPostet != Oversikt(oversiktTs, tekster.oversikt)) {
                slackClient.oppdaterInnmeldingsoversikt(ts = oversiktTs, tekst = tekster.oversikt)
                sistPostet = Oversikt(oversiktTs, tekster.oversikt)
                logger.info("Oversikten over innmeldinger er oppdatert")
            }
        } catch (e: Exception) {
            logger.warn("Klarte ikke å oppdatere oversikten over innmeldinger", e)
        }
        return tekster.sammendrag
    }

    // Alle sammendragene redigeres inn i én og samme redigering
    private fun oppdaterSammendrag(
        morgenmelding: Morgenmelding,
        sammendrag: List<String>,
    ) {
        try {
            val nyTekst = sammendrag.fold(morgenmelding.tekst, ::medSammendrag)
            if (nyTekst != morgenmelding.tekst) {
                slackClient.oppdaterMorgenmelding(ts = morgenmelding.ts, dato = today, tekst = nyTekst)
                logger.info("Sammendraget i morgenmeldingen er oppdatert")
            }
        } catch (e: Exception) {
            logger.warn("Klarte ikke å oppdatere sammendraget i morgenmeldingen", e)
        }
    }

    private fun erITulletidsrommet() = now.dayOfWeek == DayOfWeek.FRIDAY && now.toLocalTime() in tulletidsrommet

    // Historikken i tullekanalen sjekkes før posting, så en omstart ikke gir nytt tull samme fredag.
    // Kan vi ikke se om det er tullet, tuller vi ikke.
    private fun tulle() {
        if (!erITulletidsrommet()) {
            tulleLock = false
            return
        }
        if (tulleLock) return
        try {
            if (!slackClient.harTullet(today)) {
                slackClient.tullOgFjas(today)
                logger.info("Tulla litt")
            }
            tulleLock = true
        } catch (e: Exception) {
            logger.warn("Error occurred attempting to use slack API", e)
        }
    }
}
