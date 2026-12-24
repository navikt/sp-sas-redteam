package no.nav.helse.slack

import com.slack.api.Slack
import com.slack.api.model.Message
import no.nav.helse.innmeldinger.SAMMENDRAGSMERKER
import no.nav.helse.model.MemberDto
import no.nav.helse.model.RedTeamMember
import no.nav.helse.model.Workday
import no.nav.helse.slack.RedTeamSlack.Companion.manglerSpeilvaktTekst
import no.nav.helse.slack.RedTeamSlack.Companion.morgenmeldingUtenRedTeamTekst
import no.nav.helse.slack.RedTeamSlack.Companion.morgenmeldingstekst
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatterBuilder
import java.time.temporal.ChronoField
import java.util.*

/** Dagens morgenmelding slik den ligger i Slack. ts brukes som tråd for oversikten. */
data class Morgenmelding(
    val ts: String,
    /** ts til oversikten i tråden, hvis den er postet */
    val innmeldingsoversiktTs: String?,
    /** ts til oversikten over Jira-saker i tråden, hvis den er postet */
    val jiraoversiktTs: String? = null,
    /** Teksten slik den ligger i Slack, med omtalene som allerede er der */
    val tekst: String,
)

interface RedTeamSlack {
    fun finnMorgenmelding(dato: LocalDate): Morgenmelding?

    /**
     * @param tagg tagger red team når true, ellers står bare navnene i meldingen
     * @return ts til meldingen, slik at det kan svares i tråden
     */
    fun postRedTeam(
        team: Workday,
        tagg: Boolean,
    ): String

    /**
     * Morgenmeldingen på dager uten speilvakt.
     * @param manglerVakt sann på vaktdager der ingen er valgt, så meldingen ber om at noen velger
     * @param tagg tagger Slack-gruppa, som fortsatt har de som hadde vakt sist
     * @return ts til meldingen, slik at det kan svares i tråden
     */
    fun postMorgenmeldingUtenRedTeam(
        dato: LocalDate,
        manglerVakt: Boolean = false,
        tagg: Boolean = false,
    ): String

    /** @return ts til oversikten, slik at den kan oppdateres */
    fun postInnmeldingsoversikt(
        tråd: String,
        tekst: String,
    ): String

    fun oppdaterInnmeldingsoversikt(
        ts: String,
        tekst: String,
    )

    /** @return ts til oversikten over Jira-saker, slik at den kan oppdateres */
    fun postJiraoversikt(
        tråd: String,
        tekst: String,
    ): String

    fun oppdaterJiraoversikt(
        ts: String,
        tekst: String,
    )

    /** Redigerer morgenmeldingen. Slack varsler ikke om omtaler ved redigering, så red team tagges ikke på nytt. */
    fun oppdaterMorgenmelding(
        ts: String,
        dato: LocalDate,
        tekst: String,
    )

    fun svarITråden(
        tråd: String,
        tekst: String,
    )

    /** Ser i historikken til tullekanalen om fredagstullet allerede er postet i dag, også før en omstart. */
    fun harTullet(dato: LocalDate): Boolean

    fun tullOgFjas(dato: LocalDate)

    fun updateRedTeamGroup(team: Workday)

    companion object {
        fun Workday.toPostText() = speilvakt.joinToString { "<@${it.slackId}>" }

        fun Workday.toNameText() = speilvakt.joinToString { it.name }

        fun Workday.tekst(tagg: Boolean) = if (tagg) toPostText() else toNameText()

        private const val RUTINE = ":book: <https://sas-whiteboard.ansatt.nav.no/speilvakt.html|Rutinen for speilvakt>"
        private const val DASHBOARD = ":grafana: <https://grafana.nav.cloud.nais.io/d/speilvakt/speilvakt?from=now-24h&to=now&timezone=browser&var-datasource=000000021&refresh=1m|Dashboard for speilvakt>"
        private const val LENKER = ":hammer_and_wrench: <https://speilvakt.ansatt.nav.no|Endre speilvakt> · $RUTINE · $DASHBOARD"
        private val formatter =
            DateTimeFormatterBuilder()
                .appendText(ChronoField.DAY_OF_MONTH)
                .appendLiteral(". ")
                .appendText(ChronoField.MONTH_OF_YEAR)
                .toFormatter(Locale.getDefault())

        fun morgenmeldingstekst(
            team: Workday,
            tagg: Boolean,
        ) = ":pilot: :small_airplane: Speilvakt ${team.date.format(formatter)}: ${team.tekst(tagg)}\n" +
            LENKER

        fun morgenmeldingUtenRedTeamTekst(dato: LocalDate) = ":pilot: Ingen har speilvakt ${dato.format(formatter)}. Oversikten over vaktsaker ligger i tråden.\n$LENKER"

        /** @param gruppe ID-en til Slack-gruppa som skal tagges, eller null for ikke å tagge */
        fun manglerSpeilvaktTekst(
            dato: LocalDate,
            gruppe: String?,
        ) = ":pilot: :warning: Ingen har speilvakt ${dato.format(formatter)}. " +
            (gruppe?.let { "<!subteam^$it>, dere hadde vakt sist. " } ?: "") +
            "Velg hvem som har vakt.\n$LENKER"

        fun nyeSpeilvakterTekst(nye: List<RedTeamMember>) = ":pilot: Speilvakt er endret. ${oppramsing(nye.map { "<@${it.slackId}>" })} har vakt nå :thanks:"

        private fun oppramsing(ord: List<String>) = if (ord.size < 2) ord.joinToString() else ord.dropLast(1).joinToString() + " og " + ord.last()

        /** Bytter ut teksten i morgenmeldingen, men beholder sammendragene som står der. */
        fun medSammendragFra(
            morgenmelding: String,
            nyTekst: String,
        ) = morgenmelding
            .lines()
            .filter { linje -> SAMMENDRAGSMERKER.any { linje.startsWith(it) } }
            .fold(nyTekst, ::medSammendrag)

        /**
         * Setter sammendraget inn rett over lenkene på siste linje, eller bytter ut sammendraget
         * av samme slag som står der fra før. Sammendragene står i rekkefølgen i [SAMMENDRAGSMERKER].
         * Resten av teksten, med omtalene, er urørt.
         */
        fun medSammendrag(
            morgenmelding: String,
            sammendrag: String,
        ): String {
            fun merke(linje: String) = SAMMENDRAGSMERKER.indexOfFirst { linje.startsWith(it) }
            val (sammendragene, linjer) = morgenmelding.lines().partition { merke(it) >= 0 }
            val nye = (sammendragene.filterNot { merke(it) == merke(sammendrag) } + sammendrag).sortedBy(::merke)
            val førLenkene = (linjer.size - 1).coerceAtLeast(0)
            return (linjer.take(førLenkene) + nye + linjer.drop(førLenkene)).joinToString("\n")
        }
    }
}

class RedTeamSlackClient(
    private val token: String,
    private val slackChannel: String,
    private val tullekanal: String,
    private val userGroup: String,
    /** De som kan bli tagget i fredagstullet, altså medlemmene i [tullekanal] */
    private val tullefolk: () -> List<MemberDto>,
) : RedTeamSlack {
    private val client: Slack get() = Slack.getInstance()

    // Morgenmeldingen og oversikten merkes med metadata, så appen finner dem igjen uten å huske noe selv
    override fun finnMorgenmelding(dato: LocalDate): Morgenmelding? {
        val historikk =
            client.methods(token).conversationsHistory {
                it
                    .channel(slackChannel)
                    .oldest(dato.atStartOfDay(oslo).toEpochSecond().toString())
                    .includeAllMetadata(true)
                    .limit(200)
            }
        if (!historikk.isOk) {
            throw RuntimeException("Error occured when reading slack history: ${historikk.error}")
        }
        val morgenmelding =
            historikk.messages.firstOrNull {
                it.metadata?.eventType == MORGENMELDING && it.metadata.eventPayload?.get("dato") == dato.toString()
            } ?: return null

        val tråd =
            client.methods(token).conversationsReplies {
                it
                    .channel(slackChannel)
                    .ts(morgenmelding.ts)
                    .includeAllMetadata(true)
                    .limit(200)
            }
        if (!tråd.isOk) {
            throw RuntimeException("Error occured when reading slack thread: ${tråd.error}")
        }
        return Morgenmelding(
            ts = morgenmelding.ts,
            innmeldingsoversiktTs = tråd.messages.firstOrNull { it.metadata?.eventType == INNMELDINGSOVERSIKT }?.ts,
            jiraoversiktTs = tråd.messages.firstOrNull { it.metadata?.eventType == JIRAOVERSIKT }?.ts,
            tekst = morgenmelding.text,
        )
    }

    // Metadata sendes med på nytt, så morgenmeldingen fortsatt kan kjennes igjen etter redigering
    override fun oppdaterMorgenmelding(
        ts: String,
        dato: LocalDate,
        tekst: String,
    ) {
        val response =
            client.methods(token).chatUpdate {
                it
                    .channel(slackChannel)
                    .ts(ts)
                    .text(tekst)
                    .metadata(morgenmeldingsmetadata(dato))
            }
        if (!response.isOk) {
            throw RuntimeException("Error occured when updating message on slack: ${response.error}")
        }
    }

    override fun postRedTeam(
        team: Workday,
        tagg: Boolean,
    ): String {
        val response =
            client.methods(token).chatPostMessage {
                it
                    .channel(slackChannel)
                    .text(morgenmeldingstekst(team, tagg))
                    .metadata(morgenmeldingsmetadata(team.date))
            }

        if (!response.isOk) {
            throw RuntimeException("Error occured when posting to slack: ${response.errors}")
        }
        return response.ts
    }

    override fun postMorgenmeldingUtenRedTeam(
        dato: LocalDate,
        manglerVakt: Boolean,
        tagg: Boolean,
    ): String {
        val tekst = if (manglerVakt) manglerSpeilvaktTekst(dato, userGroup.takeIf { tagg }) else morgenmeldingUtenRedTeamTekst(dato)
        val response =
            client.methods(token).chatPostMessage {
                it
                    .channel(slackChannel)
                    .text(tekst)
                    .metadata(morgenmeldingsmetadata(dato))
            }
        if (!response.isOk) {
            throw RuntimeException("Error occured when posting to slack: ${response.errors}")
        }
        return response.ts
    }

    override fun postInnmeldingsoversikt(
        tråd: String,
        tekst: String,
    ) = postOversikt(tråd, tekst, oversiktsmetadata)

    override fun oppdaterInnmeldingsoversikt(
        ts: String,
        tekst: String,
    ) = oppdaterOversikt(ts, tekst, oversiktsmetadata)

    override fun postJiraoversikt(
        tråd: String,
        tekst: String,
    ) = postOversikt(tråd, tekst, jiraoversiktsmetadata)

    override fun oppdaterJiraoversikt(
        ts: String,
        tekst: String,
    ) = oppdaterOversikt(ts, tekst, jiraoversiktsmetadata)

    private fun postOversikt(
        tråd: String,
        tekst: String,
        metadata: Message.Metadata,
    ): String {
        val response =
            client.methods(token).chatPostMessage {
                it
                    .channel(slackChannel)
                    .threadTs(tråd)
                    .text(tekst)
                    .unfurlLinks(false)
                    .unfurlMedia(false)
                    .metadata(metadata)
            }
        if (!response.isOk) {
            throw RuntimeException("Error occured when posting to slack: ${response.error}")
        }
        return response.ts
    }

    // Metadata sendes med på nytt, så oversikten fortsatt kan kjennes igjen etter redigering
    private fun oppdaterOversikt(
        ts: String,
        tekst: String,
        metadata: Message.Metadata,
    ) {
        val response =
            client.methods(token).chatUpdate {
                it
                    .channel(slackChannel)
                    .ts(ts)
                    .text(tekst)
                    .metadata(metadata)
            }
        if (!response.isOk) {
            throw RuntimeException("Error occured when updating message on slack: ${response.error}")
        }
    }

    override fun svarITråden(
        tråd: String,
        tekst: String,
    ) {
        val response =
            client.methods(token).chatPostMessage {
                it
                    .channel(slackChannel)
                    .threadTs(tråd)
                    .text(tekst)
            }

        if (!response.isOk) {
            throw RuntimeException("Error occured when posting to slack: ${response.errors}")
        }
    }

    override fun harTullet(dato: LocalDate): Boolean {
        val historikk =
            client.methods(token).conversationsHistory {
                it
                    .channel(tullekanal)
                    .oldest(dato.atStartOfDay(oslo).toEpochSecond().toString())
                    .includeAllMetadata(true)
                    .limit(200)
            }
        if (!historikk.isOk) {
            throw RuntimeException("Error occured when reading slack history: ${historikk.error} ${historikk.needed.orEmpty()}")
        }
        return historikk.messages.any {
            it.metadata?.eventType == FREDAGSTULL && it.metadata.eventPayload?.get("dato") == dato.toString()
        }
    }

    override fun tullOgFjas(dato: LocalDate) {
        val kandidater = tullefolk().shuffled().take(2)
        siNoeTull(tulleMessages.shuffled().first()("<@${kandidater.last().slackId}>"), dato)
        siNoeTull(memeMessages.shuffled().first()("<@${kandidater.first().slackId}>"), dato)
    }

    private fun siNoeTull(
        fjas: String,
        dato: LocalDate,
    ) {
        val response =
            client.methods(token).chatPostMessage {
                it
                    .channel(tullekanal)
                    .text(fjas)
                    .metadata(Message.Metadata(FREDAGSTULL, mapOf("dato" to dato.toString())))
            }
        if (!response.isOk) {
            throw RuntimeException("Error occured when posting to slack: ${response.errors}")
        }
    }

    override fun updateRedTeamGroup(team: Workday) {
        val slackIDs = team.speilvakt.map { it.slackId }
        val response = client.methods(token).usergroupsUsersUpdate { it.usergroup(userGroup).users(slackIDs) }
        if (!response.isOk) {
            throw RuntimeException("Error occurred when updating group on slack: ${response.error}")
        }
    }

    private companion object {
        const val MORGENMELDING = "red_team_morgenmelding"
        const val INNMELDINGSOVERSIKT = "red_team_innmeldingsoversikt"
        const val JIRAOVERSIKT = "red_team_jiraoversikt"
        const val FREDAGSTULL = "red_team_fredagstull"
        val oslo: ZoneId = ZoneId.of("Europe/Oslo")
        val oversiktsmetadata = Message.Metadata(INNMELDINGSOVERSIKT, mapOf("innhold" to "innmeldingsoversikt"))
        val jiraoversiktsmetadata = Message.Metadata(JIRAOVERSIKT, mapOf("innhold" to "jiraoversikt"))

        fun morgenmeldingsmetadata(dato: LocalDate) = Message.Metadata(MORGENMELDING, mapOf("dato" to dato.toString()))
    }
}

internal val tulleMessages: List<(person: String) -> String> =
    listOf(
        { ":wave: God fredag, $it! Hvis uka di var en av appene våre, hvilken ville det vært? Spleis, Spesialist, Spøkelse eller noe helt annet? Begrunn gjerne :thinking-ass:" },
        { ":wave: Morning $it :ffingerguns: Oppsummer uka di som en commit-melding med gitmoji. Eksempel: «:fire: Fjerner alle møter»" },
        { ":wave: Hei $it! Beskriv uka di med tre emojier, så gjetter vi andre hva som skjedde :pepe-giggles:" },
        { ":wave: God morgen $it! Vi trenger en ny app. Finn på navnet og hva den gjør. Eneste regel: navnet må begynne med «sp» :rocket:" },
        { ":wave: Hallo $it! Arbeidsgiverperioden er 16 dager. Hvor lang er din personlige oppstartsperiode før hjernen er på jobb om morgenen? :coffee:" },
        { ":wave: Morning $it :sloth: Hvis denne uka var et dyr, hvilket dyr ville det vært?" },
        { ":wave: God fredag $it! Når er skjæringstidspunktet for helgen din? Kl. 15:00, eller er du der allerede? :thinking-ass:" },
        { ":wave: Hei $it :excited: Du har fått 6G å bruke på helgen. Hva gjør du med pengene? :moneybag:" },
        { ":wave: Morning $it! To sannheter og én løgn om deg. Vi gjetter i tråden :male-detective:" },
        { ":wave: Hei $it :jammin_squirtle: Hvilken sang har gått på repeat hos deg denne uka? Lenke i tråden, takk!" },
        { ":wave: Morning $it :pirate: Hva er ukas lille seier? Alt teller." },
        { ":wave: Hei $it :small_airplane: Hva er det rareste du har fått spørsmål om som speilvakt? Anonymiser gjerne :shushing_face:" },
        { ":wave: God fredag $it :yum: Hva er det beste du har spist denne uka?" },
    )

internal val memeMessages: List<(person: String) -> String> =
    listOf(
        { ":wave: Fredagsmeme! $it åpner: del den beste memen du har sett denne uka. Den trenger ikke handle om jobb. Alle andre fyller på i tråden :ffingerguns:" },
        { ":wave: GIF-fredag! $it starter med en GIF som beskriver uka. Alle andre svarer med en GIF tilbake :pepe-giggles:" },
    )
