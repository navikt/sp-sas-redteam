package no.nav.helse.model

/** Rollene i en speilvakt: fagperson og teknolog. Navnene er de samme som i dagene som er lagret i bøtta. */
internal val roller = listOf("Fag", "Utvikling")

/** En person i teamkanalen. Alle kan velges i begge rollene. */
data class MemberDto(
    val name: String,
    val slackId: String,
)

object Teams {
    data class DayTeam(
        val team: String,
        val redteamMembers: List<RedTeamMember>,
    )

    data class RedTeamMember(
        val name: String,
        val slackId: String,
        val team: String,
    )
}
