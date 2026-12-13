# Speilvakt-frontend

React-app (Vite og TypeScript) som viser hvem som har speilvakt de neste 14 dagene. Du velger
hvem som har speilvakt for hvert team hver dag. Med «Kopier til neste dag» kopierer du hvem som har vakt i alle
teamene, fra én dag til neste vaktdag, og med «Kopier ut uken» til resten av vaktdagene samme uke.
Dager der ingen er valgt, har ingen på vakt. Et felt du har endret, må ha minst én person før du kan lagre.
Helger og helligdager hoppes over. UI-komponentene er fra
[Aksel](https://aksel.nav.no).

Ktor bygger ikke frontenden selv, men serverer de ferdigbygde filene fra jaren på samme origin som
API-et. Se `processResources` i `build.gradle.kts` og `configureRouting` i `Application.kt`.

## Kjøre lokalt

Lokalt serverer Ktor de ferdigbygde filene på samme måte som i prod:

1. Bygg frontenden med `pnpm install` og `pnpm run build` i `frontend/`.
2. Start `LocalApp.kt` (i `src/test/kotlin`) fra IntelliJ, eller med `./gradlew kjorLokalt` på rota av repoet. Gradle kopierer `dist/` inn som
   ressurser før appen starter. Appen kjører uten Slack og GCP-bøtte, og leser teamdata fra
   `src/test/resources/test-team-data.json`.
3. Åpne `http://localhost:8080`.

Har du endret frontenden, kjører du `pnpm run build` og starter `LocalApp.kt` på nytt.

### Med automatisk oppdatering

Når du jobber med frontenden, er det enklere å la Vite servere den:

1. Start API-et med `./gradlew kjorLokalt` på rota av repoet.
2. Kjør `pnpm dev` i `frontend/`.
3. Åpne adressen Vite skriver ut, vanligvis `http://localhost:5173`.

Vite oppdaterer siden når du lagrer, og sender kall til `/red-team` videre til Ktor på port 8080.

## Bygge

```bash
pnpm run build
```

Kommandoen lager `dist/`, som Gradle kopierer inn i jaren. Kjør den før `./gradlew build` hvis du
vil ha med frontenden. Finnes ikke `dist/`, bygger Gradle jaren uten frontend. På GitHub bygger
workflowene frontenden før Gradle kjører (se `.github/actions/bygg-frontend`).
