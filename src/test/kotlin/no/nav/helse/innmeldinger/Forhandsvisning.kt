package no.nav.helse.innmeldinger

import no.nav.helse.model.Teams.DayTeam
import no.nav.helse.model.Teams.RedTeamMember
import no.nav.helse.model.Workday
import no.nav.helse.slack.RedTeamSlack.Companion.medSammendrag
import no.nav.helse.slack.RedTeamSlack.Companion.morgenmeldingstekst
import tools.jackson.module.kotlin.jacksonMapperBuilder
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/**
 * Skriver ut morgenmeldingen og oversikten over innmeldinger med oppdiktede saker, så du kan se hvordan
 * de ser ut uten Slack-token. Lenkene åpner meldingene i Block Kit Builder, som viser dem slik Slack gjør.
 *
 * Kjør med `./gradlew forhandsvisInnmeldinger`.
 */
fun main() {
    val oslo = ZoneId.of("Europe/Oslo")
    val nå = Instant.now()
    val startdato = LocalDate.now(oslo).minusWeeks(9)
    val tilfeldig = Random(42)
    val dag = 24L * 3600
    val lukket = listOf(mapOf("checked" to listOf("U1")), mapOf("checked" to listOf("U2")), mapOf("notert" to listOf("U1")))
    val hastegrader = Hastegrad.entries + listOf(null)

    // Lukkede saker spredt over hele perioden, så statistikken får innhold
    val gamle =
        (0 until 45).map { i ->
            val tidspunkt = nå.minusSeconds(tilfeldig.nextLong(dag, 63 * dag))
            Innmelding("${tidspunkt.epochSecond}.000$i", tidspunkt, lukket.random(tilfeldig), hastegrader.random(tilfeldig))
        }

    // Åpne saker med alle hastegrader, både ikke tatt og under arbeid med én og to personer
    val statuser =
        listOf(
            emptyMap(),
            mapOf("eyes" to listOf("U1")),
            mapOf("eyes" to listOf("U1", "U2")),
        )
    val åpne =
        hastegrader.flatMap { hastegrad ->
            statuser.map { reaksjoner ->
                val tidspunkt = nå.minusSeconds(tilfeldig.nextLong(0, 15 * dag))
                Innmelding("${tidspunkt.epochSecond}.000100", tidspunkt, reaksjoner, hastegrad)
            }
        }
    val innmeldinger = gamle + åpne

    val tekster =
        Innmeldingsoversikt(
            kilde =
                object : Innmeldingskilde {
                    override fun hentInnmeldinger(fra: Instant) = innmeldinger

                    override fun permalenke(innmelding: Innmelding) = "https://nav-it.slack.com/archives/C0/p${innmelding.ts.replace(".", "")}"

                    override fun navn(brukerId: String) = mapOf("U1" to "Kari Nordmann", "U2" to "Ola Nordmann").getValue(brukerId)
                },
            startdato = startdato,
        ).lagTekster(nå)

    // Navn i stedet for omtaler, siden Block Kit Builder ikke kjenner de oppdiktede Slack-id-ene
    val redTeam =
        Workday(
            LocalDate.now(oslo),
            listOf(
                DayTeam("Utvikling", listOf(RedTeamMember("Kari Nordmann", "U1", "Utvikling"))),
                DayTeam("Fag", listOf(RedTeamMember("Ola Nordmann", "U2", "Fag"))),
            ),
        )
    skrivUt("Morgenmeldingen", "morgenmelding", medSammendrag(morgenmeldingstekst(redTeam, tagg = false), tekster.sammendrag))
    skrivUt("Oversikten i tråden", "oversikt", tekster.oversikt)
}

private val mappe: Path = Path.of("build", "forhandsvisning").toAbsolutePath()

private fun skrivUt(
    tittel: String,
    filnavn: String,
    tekst: String,
) {
    val blokker = mapOf("blocks" to listOf(mapOf("type" to "section", "text" to mapOf("type" to "mrkdwn", "text" to tekst))))
    val json = jacksonMapperBuilder().build().writeValueAsString(blokker)
    val url = "https://app.slack.com/block-kit-builder#" + URLEncoder.encode(json, Charsets.UTF_8).replace("+", "%20")
    // Terminaler gjør ikke så lange URL-er klikkbare, så vi lenker til en lokal side som sender deg videre
    val side = Files.createDirectories(mappe).resolve("$filnavn.html")
    Files.writeString(side, "<!doctype html><meta charset=\"utf-8\"><script>location.replace(${jacksonMapperBuilder().build().writeValueAsString(url)})</script>")
    println("$tittel: ${side.toUri()}")
}
