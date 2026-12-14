package no.nav.helse

import no.nav.helse.model.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate

internal class RedTeamsTest {
    private val team = { genTeam("Sondre", "David", "Christian", "Morten", "Cecilie") }

    @Test
    fun `ingen har speilvakt før noen er valgt`() {
        assertEquals(3.januar(), RedTeam(team).teamFor(3.januar))
        assertEquals(false, (RedTeam(team).teamFor(3.januar) as Workday).harSpeilvakt())
    }

    @Test
    fun `ny speilvakt erstatter den forrige for dagen`() {
        val kalender = RedTeam(team)
        kalender.override(listOf("Cecilie"), 3.januar)
        assertEquals(3.januar("Cecilie"), kalender.teamFor(3.januar))
        kalender.override(listOf("Morten", "Sondre", "David"), 3.januar)
        assertEquals(3.januar("Morten", "Sondre", "David"), kalender.teamFor(3.januar))
        assertEquals(4.januar(), kalender.teamFor(4.januar))
    }

    @Test
    fun `speilvakt kan ikke lagres tom`() {
        val kalender = RedTeam(team)
        kalender.override(listOf("Cecilie"), 3.januar)
        assertThrows<IllegalArgumentException> { kalender.override(emptyList(), 3.januar) }
        assertEquals(3.januar("Cecilie"), kalender.teamFor(3.januar))
    }

    @Test
    fun `kan ikke velge noen som ikke er i kanalen`() {
        val kalender = RedTeam(team)
        assertThrows<IllegalArgumentException> { kalender.override(listOf("Sauron"), 3.januar) }
        assertEquals(3.januar(), kalender.teamFor(3.januar))
    }

    @Test
    fun `dager som er lagret, beholdes når noen går ut av kanalen`() {
        val personer = genTeam("Per", "Askeladden").toMutableList()
        val redTeam = RedTeam { personer }
        redTeam.override(listOf("Askeladden"), 4.januar)
        personer.removeIf { it.name == "Askeladden" }

        assertEquals(4.januar("Askeladden"), redTeam.teamFor(4.januar))
    }

    @Test
    fun `dager lagret med roller blir én speilvakt der hver person står én gang`() {
        val redTeam = RedTeam(team)
        redTeam.byttUtDagbestemmelserFraFastlager(
            """
            {"2022-01-03":[
                {"team":"Fag","name":"Cecilie","slackId":"slackid-Cecilie"},
                {"team":"Utvikling","name":"Sondre","slackId":"slackid-Sondre"},
                {"team":"Utvikling","name":"Cecilie","slackId":"slackid-Cecilie"}
            ]}
            """.trimIndent(),
        )

        assertEquals(3.januar("Cecilie", "Sondre"), redTeam.teamFor(3.januar))
    }

    @Test
    fun `no red-team on weekends`() {
        assertEquals(NonWorkday(2.januar), RedTeam(team).teamFor(2.januar))
    }

    @Test
    fun `no red-team on holidays`() {
        assertEquals(NonWorkday(1.januar), RedTeam(team).teamFor(1.januar))
    }

    @Test
    fun `skal kunne bli overstyrt av den jsonen som den selv produserer`() {
        val redTeamAlpha = RedTeam(team)
        redTeamAlpha.override(listOf("Christian"), 3.januar)

        val redTeamBeta = RedTeam(team)
        redTeamBeta.byttUtDagbestemmelserFraFastlager(redTeamAlpha.dagbestemmelserSomJson())

        assertEquals(3.januar("Christian"), redTeamBeta.teamFor(3.januar))
    }

    private fun Int.januar(vararg speilvakt: String) =
        Workday(
            date = LocalDate.of(2022, 1, this),
            speilvakt = speilvakt.map { RedTeamMember(name = it, slackId = "slackid-$it") },
        )

    private val Int.januar get() = LocalDate.of(2022, 1, this)
}

internal fun genTeam(vararg names: String) = names.map { MemberDto(it, "slackid-$it") }
