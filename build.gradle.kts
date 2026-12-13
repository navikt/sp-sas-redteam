plugins {
    alias(libs.plugins.sykepenger.deployable)
}

sykepengerDeployable {
    mainClass = "no.nav.helse.ApplicationKt"
}

jib {
    container {
        // Månedsnavn i Slack-meldingene formateres med Locale.getDefault()
        jvmFlags = jvmFlags + "-Duser.language=nb"
    }
}

tasks.processResources {
    // Frontenden bygges med pnpm utenfor Gradle (se frontend/README.md og .github/actions/bygg-frontend).
    // De ferdigbygde statiske filene pakkes inn som statiske ressurser, og serveres av Ktor (se Application.kt).
    from(layout.projectDirectory.dir("frontend/dist")) {
        into("static")
    }
}

tasks.register<JavaExec>("kjorLokalt") {
    description = "Starter appen på http://localhost:8080 uten Slack og GCP-bøtte, med frontenden fra frontend/dist."
    group = "application"
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "no.nav.helse.LocalAppKt"
    jvmArgs("-Duser.language=nb")
}

tasks.register<JavaExec>("forhandsvisInnmeldinger") {
    description = "Skriver ut oversikten over innmeldinger med oppdiktede saker og en lenke til Block Kit Builder."
    group = "application"
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "no.nav.helse.innmeldinger.ForhandsvisningKt"
    // Samme språk som i imaget, så månedsnavnene blir norske
    jvmArgs("-Duser.language=nb")
}

dependencies {
    implementation(libs.bundles.ktor.client)
    implementation(libs.bundles.ktor.server)
    implementation(libs.jackson.module.kotlin)
    implementation(libs.logback.classic)
    implementation(libs.logstash.logback.encoder)
    implementation(libs.slack.api.client.kotlinExtension)
    implementation(libs.slack.api.model.kotlinExtension)
    implementation(libs.google.cloud.storage)

    testImplementation(libs.mockk)
    testImplementation(libs.ktor.server.testHost)
}
