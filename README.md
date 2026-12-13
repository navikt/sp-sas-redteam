# Red team

Holder styr på red team-ordningen i Team SAS, slik at både de som er i rotasjonen og de som trenger red team, vet hvem som er på vakt hvilken dag.

Imaget heter `sp-sas-redteam` som repoet, men Nais-applikasjonen heter av historiske grunner `red-team` og ikke `sp-sas-redteam`.

## Hva appen gjør

- **Kalender:** Regner ut hvem som har red team hver arbeidsdag, ut fra teamene og medlemmene. Helger og helligdager hoppes over.
- **Overstyring:** På https://sykepenger-red-team.ansatt.nav.no og https://sykepenger-red-team.intern.nav.no kan du se og overstyre hvem som har red team (se [frontend/](frontend/README.md)).
- **Slack:** Poster dagens red team i kanalen til teamet hver morgen og oppdaterer Slack-gruppa for red team. Meldingene lenker til rutinen for red team på sas-whiteboard. Endres red team for samme dag, poster appen på nytt. Nye meldinger postes mellom kl. 08 og 20, og red team tagges bare på arbeidsdager mellom kl. 08 og 16. Ellers står navnene i meldingen. På helger og helligdager poster appen en morgenmelding uten red team, så oversikten kommer likevel. Den tagger ingen og lar Slack-gruppa være i fred.
- **Oversikt over innmeldinger:** Svarer i tråden under morgenmeldingen med en oversikt over åpne saker i #helseytelser-saksbehandler, og oppdaterer den når som helst på døgnet. Status leses fra emojiene. Hastegraden (A, B eller C) leses fra valget i workflowen, og resten av meldingsteksten tas aldri med.

## Integrasjoner

- **Leser** teamene og medlemmene fra en ConfigMap.
- **Lagrer** overstyringene i en GCP-bøtte.
- **Leser** innmeldinger og emojier fra #helseytelser-saksbehandler i Slack.
- **Sender** meldinger og oppdaterer brukergruppa i Slack.

## Persistens

I lang tid har overstyringer av hvem som er på red team på en gitt dag forsvunnet hver gang applikasjonen restartes, f.eks ved oppdatering av kode. For å bøte på dette har vi implementert en enkel form for persistens.

#### Hva lagres?
Vi lagrer hvem som har blitt manuelt satt til å være red-team per dag, men ikke den opprinnelige algoritmiske kalenderen.

#### Hvordan lagrer vi det?
Vi lagrer en json-struktur i en GCP-bucket. Vi lagrer _hele_ strukturen _hver_ gang det lages en overstyring. Vi leser opp strukturen hver gang applikasjonen starter.

#### Pros and cons
Vi risikerer at dagbestemmelse-strukturen blir veldig stor over tid, da vi tar var på alle bestemmelser som noensinne er gjort. Dette kan mitigeres ved at vi gjør en manuell redigering av json-strukturen på bøtta i GCP-konsollet.

~Vi implementerte en minste mulige endring, så kjernen av algoritmen er uendret.~

Vi erstattet idéen om overstyring med _dagbestemmelse_ som bare sier hvem som har ansvar hver dag, i stedet for å ta med oss hele kjeden av avløsinger. Vi tror ikke avløser-kjeden ga særlig verdi, og den medførte en del kompleksistet. Bl.a. gjorde den at hele overstyringsopplegget måtte skrives inn på nytt ved nye team-medlemmer.

Selv om vi tar vare på alle dagbestemmelsene, kan vi likevel ikke si at vi har historikk, siden vi ikke sitter med den opprinnelige kalenderen.

Vi mister alt vi tror vi vet om red-team, om vi endrer på team-samensetning, da kjernealgoritmen kalkurerer red-team on-the-fly. Det gjør litt vondt, og vi _kan_ vurdere en enda mer persistent persistens.

#### Alternativer 
- Skrive tilbake til Kubernetes ConfigMap. Dette ville vært en enda mindre endring, men det er ikke anbefalt å skrive til ConfigMap fra podden som bruker ConfigMap. 1) Den er ikke ment å skrives til, 2) det ryktes at podder restartes, når mappet oppdateres
- SQLite. Dette ville likevel krevd en GCP bucket, men gitt oss en større mulighet for historikk. Det ville medført større kode-endring, og det ville blitt vanskeligere å gjøre off-line endringer via GCP-konsollet.
- Redis. Vurdert og forkastet uten noen egentlige argumenter.
- PostgreSQL. Ansett som overkill for dette.

#### Henvendelser
Spørsmål knyttet til koden eller prosjektet kan stilles som issues her på GitHub.

#### For NAV-ansatte
Interne henvendelser kan sendes via Slack i kanalen [#sykepenger-værsågod](https://nav-it.slack.com/archives/C019637N90X).
