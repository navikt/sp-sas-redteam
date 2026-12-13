package no.nav.helse

import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import no.nav.helse.model.MemberDto
import no.nav.helse.model.RedTeam
import no.nav.helse.slack.SlackUpdater

// Starter Ktor-appen lokalt på http://localhost:8080 uten Slack og GCP-bøtte. Personene som kan
// velges, er oppdiktet. Ktor serverer frontenden fra static/ på classpath, akkurat som i prod, så kjør
// `pnpm run build` i frontend/ først (se frontend/README.md).
fun main(): Unit =
    runBlocking {
        val personer = listOf("Éomer", "Éowyn", "Gamling", "Háma", "Théoden").map { MemberDto(it, "SLACKID-$it") }
        val redTeam = RedTeam { personer }
        val slackUpdater: SlackUpdater = mockk(relaxed = true)
        val mediator = RedteamMediator(slackUpdater, redTeam, object : Bøtte {})
        ktor(mediator)
        awaitCancellation()
    }
