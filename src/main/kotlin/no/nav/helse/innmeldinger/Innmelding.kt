package no.nav.helse.innmeldinger

import java.time.Instant

/**
 * En innmelding i #helseytelser-coach-speilvakt eller en sak i #bømlo-bare-jira-saker. Bevisst uten meldingstekst:
 * teksten kan inneholde personopplysninger og skal aldri ut av Slack-kallet.
 */
data class Innmelding(
    val ts: String,
    val tidspunkt: Instant,
    // Emoji (uten hudtone) til brukerne som har reagert med den
    val reaksjoner: Map<String, List<String>>,
    // Null når hastegraden ikke står i meldingen, for eksempel hvis skjemaet i workflowen er endret
    val hastegrad: Hastegrad? = null,
) {
    val status: Status
        get() =
            when {
                reaksjoner.keys.any { it in Status.LØST.emojier } -> Status.LØST
                reaksjoner.keys.any { it in Status.EGET_SPOR.emojier } -> Status.EGET_SPOR
                reaksjoner.keys.any { it in Status.UNDER_ARBEID.emojier } -> Status.UNDER_ARBEID
                else -> Status.IKKE_TATT
            }

    val tattAv: List<String>
        get() =
            Status.UNDER_ARBEID.emojier
                .flatMap { reaksjoner[it].orEmpty() }
                .distinct()
}

/**
 * Hastegraden coachen velger i nedtrekkslista i workflowen. Valgene begynner med
 * «A - », «B - » eller «C - », for eksempel «C - Ønsker svar i løpet av uka».
 * Teksten etter bindestreken kan endres uten at tolkingen slutter å virke.
 */
enum class Hastegrad {
    A,
    B,
    C,
    ;

    companion object {
        private val mønster = Regex("""(?<![\p{L}\d])([ABC]) - """)

        fun fraTekst(tekst: String): Hastegrad? =
            mønster
                .find(tekst)
                ?.groupValues
                ?.get(1)
                ?.let(::valueOf)
    }
}

enum class Status(
    val emojier: Set<String>,
    val åpen: Boolean,
) {
    IKKE_TATT(emptySet(), åpen = true),
    UNDER_ARBEID(setOf("eyes"), åpen = true),
    EGET_SPOR(setOf("notert"), åpen = false),
    LØST(setOf("checked", "solved"), åpen = false),
}
