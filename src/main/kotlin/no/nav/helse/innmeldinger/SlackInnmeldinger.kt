package no.nav.helse.innmeldinger

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import com.slack.api.Slack
import org.slf4j.LoggerFactory
import tools.jackson.core.JsonParser
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.ValueDeserializer
import tools.jackson.databind.annotation.JsonDeserialize
import tools.jackson.module.kotlin.jacksonMapperBuilder
import tools.jackson.module.kotlin.readValue
import java.io.InputStream
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Leser innmeldinger fra en Slack-kanal. Krever scopet groups:history (privat kanal),
 * og users:read for navn. Boten må være invitert til kanalen.
 *
 * Svarene fra Slack tolkes til typer som bare har feltene vi trenger. Meldingstekst,
 * vedlegg, filer og profilopplysninger blir hoppet over og leses aldri inn i appen.
 */
class SlackInnmeldinger(
    private val token: String,
    private val kanal: String,
    clock: Clock = Clock.system(ZoneId.of("Europe/Oslo")),
) : Innmeldingskilde {
    private val logger = LoggerFactory.getLogger("red-team-innmeldinger")
    private val http = HttpClient.newHttpClient()
    private val navnecache = Navnecache(clock, ::slåOppNavn)

    private val arbeidsområde: String by lazy {
        val svar = Slack.getInstance().methods(token).authTest { it }
        if (!svar.isOk) throw RuntimeException("Feil ved auth.test mot Slack: ${svar.error}")
        svar.url.trimEnd('/')
    }

    override fun hentInnmeldinger(fra: Instant): List<Innmelding> {
        val oldest = fra.epochSecond.toString()
        val meldinger = mutableListOf<SlackMelding>()
        var cursor: String? = null
        do {
            val parametere = mapOf("channel" to kanal, "oldest" to oldest, "limit" to "200", "cursor" to cursor)
            val svar = hent("conversations.history", parametere, ::tolkHistorikk)
            if (!svar.ok) {
                throw RuntimeException("Feil ved henting av innmeldinger fra Slack: ${svar.error} ${svar.needed.orEmpty()}")
            }
            meldinger += svar.messages
            cursor = svar.responseMetadata?.nextCursor?.takeIf { it.isNotBlank() }
        } while (cursor != null)
        logger.debug("Hentet ${meldinger.size} meldinger fra innmeldingskanalen")
        return meldinger.tilInnmeldinger()
    }

    override fun permalenke(innmelding: Innmelding) = "$arbeidsområde/archives/$kanal/p${innmelding.ts.replace(".", "")}"

    override fun navn(brukerId: String): String = navnecache.navn(brukerId) ?: "ukjent"

    private fun slåOppNavn(brukerId: String): String? {
        val svar = hent("users.info", mapOf("user" to brukerId), ::tolkBruker)
        if (!svar.ok || svar.user == null) {
            logger.warn("Fant ikke navn på bruker i Slack: ${svar.error} ${svar.needed.orEmpty()}")
            return null
        }
        return svar.user.navn
    }

    // Svaret strømmes rett til Jackson, som hopper over feltene vi ikke har typer for.
    private fun <T> hent(
        metode: String,
        parametere: Map<String, String?>,
        tolk: (InputStream) -> T,
    ): T {
        val query =
            parametere
                .filterValues { it != null }
                .map { (navn, verdi) -> "$navn=${URLEncoder.encode(verdi, Charsets.UTF_8)}" }
                .joinToString("&")
        val request =
            HttpRequest
                .newBuilder(URI("https://slack.com/api/$metode?$query"))
                .header("Authorization", "Bearer $token")
                .GET()
                .build()
        val respons = http.send(request, HttpResponse.BodyHandlers.ofInputStream())
        return respons.body().use { body ->
            if (respons.statusCode() != 200) throw RuntimeException("Slack svarte ${respons.statusCode()} på $metode")
            tolk(body)
        }
    }
}

/**
 * Husker navnene til og med dagen de ble slått opp, så et nytt visningsnavn i Slack
 * blir med fra neste dag. Mislykkede oppslag huskes ikke og prøves igjen neste gang.
 */
internal class Navnecache(
    private val clock: Clock,
    private val oppslag: (String) -> String?,
) {
    private val navn = mutableMapOf<String, String>()
    private var dato: LocalDate? = null

    fun navn(brukerId: String): String? {
        val idag = LocalDate.now(clock)
        if (idag != dato) {
            navn.clear()
            dato = idag
        }
        return navn[brukerId] ?: oppslag(brukerId)?.also { navn[brukerId] = it }
    }
}

private val mapper = jacksonMapperBuilder().build()

internal fun tolkHistorikk(json: InputStream): HistorikkSvar = mapper.readValue(json)

internal fun tolkBruker(json: InputStream): BrukerSvar = mapper.readValue(json)

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class HistorikkSvar(
    val ok: Boolean,
    val error: String? = null,
    val needed: String? = null,
    val messages: List<SlackMelding> = emptyList(),
    @param:JsonProperty("response_metadata") val responseMetadata: Metadata? = null,
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Metadata(
        @param:JsonProperty("next_cursor") val nextCursor: String? = null,
    )
}

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class SlackMelding(
    val ts: String,
    val subtype: String? = null,
    @param:JsonProperty("thread_ts") val threadTs: String? = null,
    val reactions: List<Reaksjon> = emptyList(),
    // Teksten tolkes til hastegrad med en gang den leses, så selve teksten aldri blir med inn i appen
    @param:JsonProperty("text") @param:JsonDeserialize(using = HastegradFraTekst::class) val hastegrad: Hastegrad? = null,
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Reaksjon(
        val name: String,
        val users: List<String> = emptyList(),
    )
}

internal class HastegradFraTekst : ValueDeserializer<Hastegrad?>() {
    override fun deserialize(
        p: JsonParser,
        ctxt: DeserializationContext,
    ): Hastegrad? = p.valueAsString?.let(Hastegrad::fraTekst)
}

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class BrukerSvar(
    val ok: Boolean,
    val error: String? = null,
    val needed: String? = null,
    val user: Bruker? = null,
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Bruker(
        val name: String,
        @param:JsonProperty("real_name") val realName: String? = null,
        val profile: Profil? = null,
    ) {
        val navn get() = profile?.displayName?.takeIf { it.isNotBlank() } ?: realName?.takeIf { it.isNotBlank() } ?: name
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Profil(
        @param:JsonProperty("display_name") val displayName: String? = null,
    )
}

// Alle toppnivåmeldinger er innmeldinger, også de fra Workflow Builder, uansett subtype.
// Unntaket er systemmeldinger og tråd-svar som også er sendt til kanalen (thread_broadcast).
private val subtyperSomIkkeErInnmeldinger =
    setOf(
        "channel_join",
        "channel_leave",
        "channel_topic",
        "channel_purpose",
        "channel_name",
        "channel_archive",
        "channel_unarchive",
        "channel_posting_permissions",
        "channel_convert_to_private",
        "channel_convert_to_public",
        "group_join",
        "group_leave",
        "group_topic",
        "group_purpose",
        "group_name",
        "group_archive",
        "group_unarchive",
        "pinned_item",
        "unpinned_item",
        "bot_add",
        "bot_remove",
        "reminder_add",
        "tombstone",
        "thread_broadcast",
    )

internal fun List<SlackMelding>.tilInnmeldinger(): List<Innmelding> =
    filter { it.subtype !in subtyperSomIkkeErInnmeldinger }
        .filter { it.threadTs == null || it.threadTs == it.ts }
        .map { melding ->
            Innmelding(
                ts = melding.ts,
                tidspunkt = slackTsTilInstant(melding.ts),
                reaksjoner =
                    melding.reactions
                        .groupBy({ it.name.substringBefore("::") }, { it.users })
                        .mapValues { (_, brukere) -> brukere.flatten().distinct() },
                hastegrad = melding.hastegrad,
            )
        }

private fun slackTsTilInstant(ts: String): Instant {
    val (sekunder, mikro) = ts.split(".").let { it[0].toLong() to (it.getOrNull(1)?.padEnd(6, '0')?.toLong() ?: 0L) }
    return Instant.ofEpochSecond(sekunder, mikro * 1000)
}
