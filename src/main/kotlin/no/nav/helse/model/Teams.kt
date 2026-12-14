package no.nav.helse.model

/** En person i teamkanalen. Alle kan velges til speilvakt. */
data class MemberDto(
    val name: String,
    val slackId: String,
)

/** En som har speilvakt en dag. Navnet og Slack-ID-en lagres, så dagen ikke endres når noen går ut av kanalen. */
data class RedTeamMember(
    val name: String,
    val slackId: String,
)
