package no.nav.helse

import no.nav.helse.model.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate

internal class RedTeamsTest {
    private val team: () -> Teams
        get() = {
            Teams(
                TeamDto("Utvikling", genTeam("Sondre", "David", "Christian")),
                TeamDto("Fag", genTeam("Morten", "Cecilie")),
            )
        }

    @Test
    fun `ingen har speilvakt før noen er valgt`() {
        assertEquals(3.januar(dev = emptyList(), fag = emptyList()), RedTeam(team).teamFor(3.januar()))
        assertEquals(false, (RedTeam(team).teamFor(3.januar()) as Workday).harSpeilvakt())
    }

    @Test
    fun override() {
        val kalender = RedTeam(team)
        kalender.override(listOf("Cecilie"), "Fag", 3.januar())
        assertEquals(3.januar(dev = emptyList(), fag = listOf("Cecilie")), kalender.teamFor(3.januar()))
        kalender.override(listOf("Morten"), "Fag", 3.januar())
        kalender.override(listOf("Sondre", "David"), "Utvikling", 3.januar())
        assertEquals(3.januar(dev = listOf("Sondre", "David"), fag = listOf("Morten")), kalender.teamFor(3.januar()))
        assertEquals(4.januar(dev = emptyList(), fag = emptyList()), kalender.teamFor(4.januar()))
    }

    @Test
    fun `speilvakt kan ikke lagres tom`() {
        val kalender = RedTeam(team)
        kalender.override(listOf("Cecilie"), "Fag", 3.januar())
        assertThrows<IllegalArgumentException> { kalender.override(emptyList(), "Fag", 3.januar()) }
        assertEquals(3.januar(dev = emptyList(), fag = listOf("Cecilie")), kalender.teamFor(3.januar()))
    }

    @Test
    fun `override combined with updated team`() {
        val members = mutableListOf("Per", "Pål", "Askeladden")
        val redTeam = RedTeam { Teams(TeamDto("Fag", genTeam(*members.toTypedArray()))) }
        val date = 4.januar()

        redTeam.override(listOf("Askeladden"), "Fag", date)
        members.add(0, "Ny fagperson")

        assertEquals(
            Workday(4.januar(), listOf(Teams.DayTeam("Fag", listOf(Teams.RedTeamMember("Askeladden", "slackid-Askeladden", "Fag"))))),
            redTeam.teamFor(date),
        )
    }

    @Test
    fun `overrides for old team names from bucket are ignored, Fag override still applies`() {
        val overstyringsdag = LocalDate.of(2024, 1, 3)
        val redTeam = RedTeam(team)

        // Bucket contains overrides written when the three old teams existed
        val legacyOverrides =
            """
            {"$overstyringsdag":[
                {"team":"Fag","name":"Cecilie","slackId":"slackid-Cecilie"},
                {"team":"Spleiselaget","name":"Sondre","slackId":"slackid-Sondre"},
                {"team":"Speilvendt","name":"Jakob","slackId":"slackid-Jakob"}
            ]}
            """.trimIndent()
        redTeam.byttUtDagbestemmelserFraFastlager(legacyOverrides)

        val dag = redTeam.teamFor(overstyringsdag) as Workday
        // Fag override applies
        assertEquals(
            listOf("Cecilie"),
            dag.teams
                .find { it.team == "Fag" }!!
                .redteamMembers
                .map { it.name },
        )
        // Utvikling has no override, so nobody from Utvikling is on duty
        assertEquals(
            emptyList<String>(),
            dag.teams
                .find { it.team == "Utvikling" }!!
                .redteamMembers
                .map { it.name },
        )
        // No ghost teams appear for the old names
        assertEquals(listOf("Fag", "Utvikling"), dag.teams.map { it.team }.sorted())
    }

    @Test
    fun `no red-team on weekends`() {
        val kalender = RedTeam(team)
        assertEquals(NonWorkday(2.januar()), kalender.teamFor(2.januar()))
    }

    @Test
    fun `no red-team on holidays`() {
        val kalender = RedTeam(team)
        assertEquals(NonWorkday(1.januar()), kalender.teamFor(1.januar()))
    }

    @Test
    fun `skal kunne overstyre alt via én enkelt json fil`() {
        val redTeam = RedTeam(team)
        val team = redTeam.teamFor(LocalDate.of(2024, 1, 3))
        assertEquals(
            emptyList<String>(),
            (team as Workday)
                .teams
                .find { it.team == "Utvikling" }!!
                .redteamMembers
                .map { it.name },
        )

        val overridesFraBøtta = """{"2024-01-03":[{"team":"Utvikling","name":"Christian","slackId":"slackid-Christian"}]}"""
        redTeam.byttUtDagbestemmelserFraFastlager(overridesFraBøtta)

        val overriddenTeam = redTeam.teamFor(LocalDate.of(2024, 1, 3))
        assertEquals(
            listOf("Christian"),
            (overriddenTeam as Workday)
                .teams
                .find { it.team == "Utvikling" }!!
                .redteamMembers
                .map { it.name },
        )
    }

    @Test
    fun `skal kunne bli overstyrt av den jsonen som den selv produserer`() {
        val overstyringsdag = LocalDate.of(2024, 1, 3)
        val redTeamAlpha = RedTeam(team)
        val teamAlpha = redTeamAlpha.teamFor(overstyringsdag) as Workday
        assertEquals(
            emptyList<String>(),
            teamAlpha.teams
                .find { it.team == "Utvikling" }!!
                .redteamMembers
                .map { it.name },
        )

        redTeamAlpha.override(listOf("Christian"), "Utvikling", overstyringsdag)
        val teamAlphaOverstyrt = redTeamAlpha.teamFor(overstyringsdag) as Workday
        assertEquals(
            listOf("Christian"),
            teamAlphaOverstyrt.teams
                .find { it.team == "Utvikling" }!!
                .redteamMembers
                .map { it.name },
        )

        val redTeamBeta = RedTeam(team)
        val teamBeta = redTeamBeta.teamFor(overstyringsdag) as Workday
        assertEquals(
            emptyList<String>(),
            teamBeta.teams
                .find { it.team == "Utvikling" }!!
                .redteamMembers
                .map { it.name },
        )

        // HER SKJER DET VIKTIGE
        redTeamBeta.byttUtDagbestemmelserFraFastlager(redTeamAlpha.dagbestemmelserSomJson())

        println(redTeamAlpha.dagbestemmelserSomJson())

        val teamBetaOverstyrt = redTeamBeta.teamFor(overstyringsdag) as Workday
        assertEquals(
            listOf("Christian"),
            teamBetaOverstyrt.teams
                .find { it.team == "Utvikling" }!!
                .redteamMembers
                .map { it.name },
        )
    }

    private fun Int.januar(
        dev: List<String>,
        fag: List<String>,
    ) = Workday(
        date = LocalDate.of(2022, 1, this),
        teams =
            listOf(
                Teams.DayTeam("Fag", fag.map { Teams.RedTeamMember(name = it, slackId = "slackid-$it", team = "Fag") }),
                Teams.DayTeam("Utvikling", dev.map { Teams.RedTeamMember(name = it, slackId = "slackid-$it", team = "Utvikling") }),
            ),
    )

    private fun Int.januar() = LocalDate.of(2022, 1, this)
}

internal fun genTeam(vararg names: String) = names.map { MemberDto(it, "slackid-$it") }
