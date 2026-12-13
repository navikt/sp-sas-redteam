package no.nav.helse.slack

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import no.nav.helse.innmeldinger.BrukerSvar
import no.nav.helse.innmeldinger.tolkBruker
import no.nav.helse.model.MemberDto
import org.slf4j.LoggerFactory
import tools.jackson.module.kotlin.jacksonMapperBuilder
import tools.jackson.module.kotlin.readValue
import java.io.InputStream
import java.text.Collator
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Locale

/**
 * Personene som kan ha speilvakt: alle i teamkanalen, unntatt bots og deaktiverte brukere.
 * Lista hentes på nytt etter ti minutter, så nye i kanalen kan velges uten at appen startes på nytt.
 * Feiler Slack, brukes lista som ble hentet sist.
 */
class Kanalmedlemmer internal constructor(
    private val hentMedlemmer: () -> List<String>,
    private val slåOpp: (String) -> BrukerSvar.Bruker?,
    private val clock: Clock = Clock.systemUTC(),
) : () -> List<MemberDto> {
    private val logger = LoggerFactory.getLogger("red-team-kanalmedlemmer")
    private var personer: List<MemberDto>? = null
    private var hentet: Instant? = null

    @Synchronized
    override fun invoke(): List<MemberDto> {
        val nå = clock.instant()
        val forrige = personer
        if (forrige != null && hentet?.plus(GYLDIGHET)?.isAfter(nå) == true) return forrige
        return try {
            hent().also {
                personer = it
                hentet = nå
            }
        } catch (e: Exception) {
            if (forrige == null) throw e
            logger.warn("Klarte ikke å hente medlemmene i teamkanalen. Bruker lista fra forrige gang.", e)
            forrige
        }
    }

    private fun hent(): List<MemberDto> =
        hentMedlemmer()
            .mapNotNull { id -> slåOpp(id)?.takeUnless { it.erBot || it.erDeaktivert }?.let { MemberDto(it.fulltNavn, id) } }
            .sortedWith(compareBy(Collator.getInstance(Locale.of("nb"))) { it.name })

    companion object {
        private val GYLDIGHET = Duration.ofMinutes(10)

        /** Krever scopet channels:read, eller groups:read hvis kanalen er privat, og users:read. */
        fun fraSlack(
            token: String,
            kanal: String,
        ): Kanalmedlemmer {
            val api = SlackWebApi(token)
            return Kanalmedlemmer(
                hentMedlemmer = { hentMedlemmer(api, kanal) },
                slåOpp = { id ->
                    val svar = api.hent("users.info", mapOf("user" to id), ::tolkBruker)
                    if (!svar.ok) throw RuntimeException("Feil ved oppslag av bruker i Slack: ${svar.error} ${svar.needed.orEmpty()}")
                    svar.user
                },
            )
        }

        private fun hentMedlemmer(
            api: SlackWebApi,
            kanal: String,
        ): List<String> {
            val medlemmer = mutableListOf<String>()
            var cursor: String? = null
            do {
                val parametere = mapOf("channel" to kanal, "limit" to "200", "cursor" to cursor)
                val svar = api.hent("conversations.members", parametere, ::tolkMedlemmer)
                if (!svar.ok) throw RuntimeException("Feil ved henting av medlemmer i teamkanalen: ${svar.error} ${svar.needed.orEmpty()}")
                medlemmer += svar.members
                cursor = svar.responseMetadata?.nextCursor?.takeIf { it.isNotBlank() }
            } while (cursor != null)
            return medlemmer
        }
    }
}

private val mapper = jacksonMapperBuilder().build()

internal fun tolkMedlemmer(json: InputStream): MedlemmerSvar = mapper.readValue(json)

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class MedlemmerSvar(
    val ok: Boolean,
    val error: String? = null,
    val needed: String? = null,
    val members: List<String> = emptyList(),
    @param:JsonProperty("response_metadata") val responseMetadata: Metadata? = null,
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Metadata(
        @param:JsonProperty("next_cursor") val nextCursor: String? = null,
    )
}
