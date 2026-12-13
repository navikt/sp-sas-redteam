package no.nav.helse

import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.jackson3.*
import io.ktor.server.application.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.testing.*
import io.mockk.mockk
import no.nav.helse.model.MemberDto
import no.nav.helse.model.RedTeam
import no.nav.helse.model.TeamDto
import no.nav.helse.model.Teams
import no.nav.helse.slack.SlackUpdater
import org.intellij.lang.annotations.Language
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.time.LocalDate

internal class E2ETest {
    private val startdate = LocalDate.of(2025, 1, 7)

    private fun ApplicationTestBuilder.startApp() {
        val getRedTeam = {
            Teams(
                TeamDto("Utvikling", listOf(MemberDto("Elias", "slack1"), MemberDto("Jakob", "slack2"), MemberDto("Håkon", "slack3"), MemberDto("Amalie", "slack4"))),
                TeamDto("Fag", listOf(MemberDto("Margrethe", "slack5"))),
            )
        }
        val mediator =
            object : RedteamMediator(
                slackUpdater = mockk<SlackUpdater>(relaxed = true),
                redTeam = RedTeam(getRedTeam),
            ) {
                override fun redTeamCalendar(span: Pair<LocalDate, LocalDate>) = super.redTeamCalendar(startdate to startdate.plusDays(14))
            }
        application {
            install(ContentNegotiation) {
                jackson()
            }
            configureRouting(mediator)
        }
    }

    private suspend fun ApplicationTestBuilder.speilvakt(dato: String) =
        jacksonObjectMapper()
            .readTree(client.get("/red-team").bodyAsText())["days"]
            .single { it["date"].asString() == dato }["teams"]
            .flatMap { it["redteamMembers"] }
            .map { it["name"].asString() }
            .toSet()

    @Test
    fun `avviser hele lista når én speilvakt er tom`() =
        testApplication {
            startApp()

            val response =
                client.post("/red-team") {
                    contentType(ContentType.Application.Json)
                    setBody(
                        """[{"date": "2025-01-07", "team": "Fag", "redteamMembers": ["Margrethe"]},
                           {"date": "2025-01-08", "team": "Fag", "redteamMembers": []}]""",
                    )
                }

            assertEquals(HttpStatusCode.BadRequest, response.status)
            assertEquals(emptySet<String>(), speilvakt("2025-01-07"))
        }

    @Test
    fun `red team members can be overriden`() =
        testApplication {
            startApp()

            val response =
                client.post("/red-team") {
                    contentType(ContentType.Application.Json)
                    setBody(jsonBody)
                }
            assertEquals(HttpStatusCode.OK, response.status)

            assertEquals(setOf("Margrethe", "Håkon", "Amalie", "Elias"), speilvakt("2025-01-07"))
            assertEquals(setOf("Håkon"), speilvakt("2025-01-08"))
        }

    @Language("JSON")
    val jsonBody =
        """
        [
          {
            "date": "2025-01-07",
            "team": "Utvikling",
            "redteamMembers": [
              "Håkon",
              "Amalie",
              "Elias"
            ]
          },
          {
            "date": "2025-01-07",
            "team": "Fag",
            "redteamMembers": [
              "Margrethe"
            ]
          },
          {
            "date": "2025-01-08",
            "team": "Utvikling",
            "redteamMembers": [
              "Håkon"
            ]
          }
        ]
        """.trimIndent()
}
