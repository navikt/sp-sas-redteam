# Speilvakt

Holder styr på Speilvakt i Team SAS, slik at både de som har vakt og de som trenger hjelp, vet hvem som er på vakt hvilken dag. Speilvakt het tidligere red team, og koden bruker fortsatt det navnet.

Imaget heter `sp-sas-redteam` som repoet, men Nais-applikasjonen heter av historiske grunner `red-team` og ikke `sp-sas-redteam`.

## Hva appen gjør

- **Kalender:** Viser hvem som har speilvakt hver arbeidsdag. Det er bare de som er valgt for dagen. Dager der ingen er valgt, har ingen på vakt. En speilvakt kan ikke lagres tom, så du bytter personer i stedet for å fjerne alle. Helger og helligdager hoppes over.
- **Valg av speilvakt:** På https://speilvakt.ansatt.nav.no velger du hvem som har speilvakt (se [frontend/](frontend/README.md)). Alle i teamkanalen #team-sas kan velges. Nye i kanalen kan velges innen ti minutter.
- **Slack:** Poster dagens speilvakt i kanalen til teamet hver morgen og oppdaterer Slack-gruppa for Speilvakt. Meldingene lenker til rutinen for Speilvakt på sas-whiteboard og til dashboardet for Speilvakt i Grafana. Endres hvem som har vakt samme dag, redigerer appen morgenmeldingen i stedet for å poste en ny. Slack varsler ikke om omtaler i en redigert melding, så de som er nye, tagges i tråden. Nye meldinger postes mellom kl. 08 og 20, og de som har vakt, tagges bare på arbeidsdager mellom kl. 08 og 16. Ellers står navnene i meldingen. På helger og helligdager poster appen en morgenmelding uten speilvakt, så oversikten kommer likevel. Den tagger ingen og lar Slack-gruppa være i fred. På vaktdager der ingen er valgt, ber morgenmeldingen om at noen velger speilvakt, og tagger Slack-gruppa. Gruppa har da fortsatt de som hadde vakt sist, fordi en Slack-gruppe ikke kan være tom.
- **Oversikt over vaktsaker:** Svarer i tråden under morgenmeldingen med en oversikt over åpne vaktsaker fra coachene i #helseytelser-coach-speilvakt, og oppdaterer den når som helst på døgnet. Et kort sammendrag med antall åpne saker og alderen på den eldste redigeres inn i selve morgenmeldingen, så de som har vakt, ikke blir tagget på nytt. Status leses fra emojiene, og hver gruppe viser den eldste vaktsaken først. Hastegraden (A, B eller C) leses fra valget i workflowen, og resten av meldingsteksten tas aldri med.
- **Oversikt over Jira-saker:** Svarer også i tråden med en egen melding over åpne saker i #team-sas-jira. Status leses fra de samme emojiene som for vaktsakene. Meldingen har bare én telling øverst og ingen hastegrad, alder eller statistikk. Den hentes og oppdateres høyst én gang i minuttet. Et sammendrag med antall åpne Jira-saker, fordelt på ikke tatt og under arbeid, redigeres inn i morgenmeldingen under sammendraget av vaktsakene.

## Integrasjoner

- **Leser** hvem som kan ha speilvakt, fra medlemmene i #team-sas. Bots og deaktiverte brukere tas ikke med.
- **Leser** medlemmene i #team-sas-sosialt og tagger to av dem i fredagstullet der. Før tullet postes, leser appen historikken i kanalen, så det bare kommer én tullemelding og én mememelding per fredag, også når appen startes på nytt. Det krever scopet `channels:history`, eller `groups:history` hvis kanalen er privat, og at boten er med i kanalen.
- Medlemslistene krever scopet `channels:read` (eller `groups:read` for private kanaler) og `users:read`.
- **Lagrer** hvem som er valgt, i en GCP-bøtte.
- **Leser** vaktsaker og emojier fra #helseytelser-coach-speilvakt og Jira-saker og emojier fra #team-sas-jira i Slack. Begge kanalene er private, så boten må være invitert til dem og trenger scopet `groups:history`.
- **Sender** meldinger og oppdaterer brukergruppa i Slack.

## Se meldingene lokalt

`./gradlew forhandsvisInnmeldinger` lager morgenmeldingen og oversikten i tråden med oppdiktede saker. Du trenger ikke Slack-token. For hver melding skrives det ut en lenke til en lokal side i `build/forhandsvisning/`, som åpner meldingen i Block Kit Builder (krever innlogging i Slack). Der ser du den slik den ser ut i Slack.

## Persistens

I lang tid forsvant endringer av hvem som har speilvakt på en gitt dag, hver gang appen ble startet på nytt, for eksempel ved deploy. For å bøte på dette har vi implementert en enkel form for persistens.

#### Hva lagres?

Vi lagrer hvem som er valgt til å ha speilvakt per dag. Det er hele kalenderen: dager uten noe lagret har ingen på vakt.

#### Hvordan lagrer vi det?

Vi lagrer en json-struktur i en GCP-bucket. Vi lagrer _hele_ strukturen _hver_ gang det lages en overstyring. Vi leser opp strukturen hver gang applikasjonen starter.

#### Pros and cons

Vi risikerer at dagbestemmelse-strukturen blir veldig stor over tid, da vi tar var på alle bestemmelser som noensinne er gjort. Dette kan mitigeres ved at vi gjør en manuell redigering av json-strukturen på bøtta i GCP-konsollet.

~Vi implementerte en minste mulige endring, så kjernen av algoritmen er uendret.~

Vi erstattet idéen om overstyring med _dagbestemmelse_ som bare sier hvem som har ansvar hver dag, i stedet for å ta med oss hele kjeden av avløsinger. Vi tror ikke avløser-kjeden ga særlig verdi, og den medførte en del kompleksistet. Bl.a. gjorde den at hele overstyringsopplegget måtte skrives inn på nytt ved nye team-medlemmer.

Før rotasjonen ble fjernet, regnet appen ut hvem som hadde vakt på dager uten dagbestemmelse. De dagene er ikke lagret, så historikken før det har hull.

Navnet og Slack-ID-en lagres sammen med dagen, så dager som allerede er lagret, endres ikke når noen går inn i eller ut av kanalen.

#### Alternativer

- Skrive tilbake til Kubernetes ConfigMap. Dette ville vært en enda mindre endring, men det er ikke anbefalt å skrive til ConfigMap fra podden som bruker ConfigMap. 1) Den er ikke ment å skrives til, 2) det ryktes at podder restartes, når mappet oppdateres
- SQLite. Dette ville likevel krevd en GCP bucket, men gitt oss en større mulighet for historikk. Det ville medført større kode-endring, og det ville blitt vanskeligere å gjøre off-line endringer via GCP-konsollet.
- Redis. Vurdert og forkastet uten noen egentlige argumenter.
- PostgreSQL. Ansett som overkill for dette.

#### Henvendelser

Spørsmål knyttet til koden eller prosjektet kan stilles som issues her på GitHub.

#### For NAV-ansatte

Interne henvendelser kan sendes via Slack i kanalen [#sykepenger-værsågod](https://nav-it.slack.com/archives/C019637N90X).
