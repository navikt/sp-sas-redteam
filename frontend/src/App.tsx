import { type CSSProperties, useCallback, useEffect, useState } from 'react';

import {
    Alert,
    BodyShort,
    Box,
    Button,
    ErrorMessage,
    HStack,
    Heading,
    Page,
    Skeleton,
    Table,
    Tag,
    UNSAFE_Combobox,
    VStack,
} from '@navikt/ds-react';

import { hentRedTeam, lagreOverstyringer } from './api';
import type { Day, DayTeam, Overstyring, RedTeamCalendar } from './types';

type Rad =
    | { type: 'dag'; day: Day; dagIndeks: number; nyUke: boolean }
    | { type: 'fri'; dagIndeks: number; date: string; nyUke: boolean };

function somDato(date: string): Date {
    return new Date(`${date}T00:00:00Z`);
}

// ISO 8601: uka tilhører året torsdagen i uka ligger i.
function ukenummer(date: string): number {
    const torsdag = somDato(date);
    torsdag.setUTCDate(torsdag.getUTCDate() + 3 - ((torsdag.getUTCDay() + 6) % 7));
    const førsteJanuar = Date.UTC(torsdag.getUTCFullYear(), 0, 1);
    return Math.floor((torsdag.getTime() - førsteJanuar) / 86_400_000 / 7) + 1;
}

const datoformat = new Intl.DateTimeFormat('nb-NO', {
    weekday: 'short',
    day: 'numeric',
    month: 'numeric',
    timeZone: 'UTC',
});

// «Man. 14.12»
function visDato(date: string): string {
    const tekst = datoformat.format(somDato(date)).replace(/\.$/, '');
    return tekst.charAt(0).toUpperCase() + tekst.slice(1);
}

function iDag(): string {
    return new Intl.DateTimeFormat('sv-SE', { timeZone: 'Europe/Oslo' }).format(new Date());
}

function lagRader(days: Day[]): Rad[] {
    return days.map((day, dagIndeks): Rad => {
        const nyUke = dagIndeks === 0 || ukenummer(days[dagIndeks - 1].date) !== ukenummer(day.date);
        return day.teams ? { type: 'dag', day, dagIndeks, nyUke } : { type: 'fri', dagIndeks, date: day.date, nyUke };
    });
}

// Teamene heter Fag og Utvikling i API-et, men vises med nye navn.
const visningsnavn: Record<string, string> = { Fag: 'Fagperson', Utvikling: 'Teknolog' };

function visTeam(team: string): string {
    return visningsnavn[team] ?? team;
}

function sammeMedlemmer(a: string[], b: string[]): boolean {
    return a.length === b.length && a.every((it) => b.includes(it));
}

// Hvis man går inn på siden på en lørdag eller søndag, mangler den første dagen teams.
function finnTeamnavn(days: Day[]): string[] {
    return days.find((day) => day.teams !== undefined)?.teams?.map((team) => team.team) ?? [];
}

function nesteRedTeamDag(days: Day[], dagIndeks: number): Day | undefined {
    return days.slice(dagIndeks + 1).find((day) => day.teams !== undefined);
}

// Datoene er på formatet åååå-mm-dd, så de kan sammenlignes som tekst.
function søndagISammeUke(date: string): string {
    const dato = new Date(`${date}T00:00:00Z`);
    dato.setUTCDate(dato.getUTCDate() + ((7 - dato.getUTCDay()) % 7));
    return dato.toISOString().slice(0, 10);
}

function resterendeRedTeamDagerIUken(days: Day[], dagIndeks: number): Day[] {
    const søndag = søndagISammeUke(days[dagIndeks].date);
    return days.slice(dagIndeks + 1).filter((day) => day.teams !== undefined && day.date <= søndag);
}

// Skrå striper viser at helger og helligdager ikke er vaktdager.
const friRad = {
    paddingBlock: 'var(--ax-space-1)',
    color: 'var(--ax-text-neutral-subtle)',
    background:
        'repeating-linear-gradient(-45deg, var(--ax-bg-neutral-soft) 0 6px, var(--ax-bg-neutral-moderate) 6px 12px)',
};
// Lilla skiller seg fra blått (i dag) og rødt (feil). Streken til venstre gjør endringen lett å se.
const endretCelle = {
    backgroundColor: 'var(--ax-bg-meta-purple-soft)',
    boxShadow: 'inset 3px 0 0 var(--ax-border-meta-purple)',
};
const ukeskille = { borderTop: '2px solid var(--ax-border-neutral)' };

function medUkeskille(rad: Rad, style?: CSSProperties): CSSProperties | undefined {
    // Første rad har allerede streken under tabelloverskriften.
    return rad.nyUke && rad.dagIndeks > 0 ? { ...style, ...ukeskille } : style;
}

const smalCombobox = { maxWidth: '18rem' };
const lagrelinje = { position: 'sticky', bottom: 0, zIndex: 1 } as const;

function App() {
    const [kalender, setKalender] = useState<RedTeamCalendar | null>(null);
    const [overstyringer, setOverstyringer] = useState<Overstyring[]>([]);
    const [feil, setFeil] = useState<string | null>(null);
    const [lagrer, setLagrer] = useState(false);
    const [kvittering, setKvittering] = useState<string | null>(null);

    const oppdater = useCallback(
        () =>
            hentRedTeam()
                .then((nyKalender) => {
                    setKalender(nyKalender);
                    setFeil(null);
                })
                .catch((err: unknown) => setFeil(`Får ikke kontakt med speilvakt-API-et: ${String(err)}`)),
        [],
    );

    useEffect(() => {
        void oppdater();
    }, [oppdater]);

    useEffect(() => {
        if (!kvittering) return;
        const tidsavbrudd = setTimeout(() => setKvittering(null), 5000);
        return () => clearTimeout(tidsavbrudd);
    }, [kvittering]);

    function valgteMedlemmer(date: string, dayTeam: DayTeam): string[] {
        const overstyring = overstyringer.find((it) => it.date === date && it.team === dayTeam.team);
        return overstyring?.redteamMembers ?? dayTeam.redteamMembers.map((member) => member.name);
    }

    function erEndring(overstyring: Overstyring): boolean {
        const dayTeam = kalender?.days
            .find((day) => day.date === overstyring.date)
            ?.teams?.find((it) => it.team === overstyring.team);
        const lagrede = dayTeam?.redteamMembers.map((member) => member.name) ?? [];
        return !sammeMedlemmer(overstyring.redteamMembers, lagrede);
    }

    const endringer = overstyringer.filter(erEndring);
    const harEndringer = endringer.length !== 0;
    const harTomVakt = endringer.some((it) => it.redteamMembers.length === 0);

    useEffect(() => {
        if (!harEndringer) return;
        const advar = (event: BeforeUnloadEvent) => event.preventDefault();
        window.addEventListener('beforeunload', advar);
        return () => window.removeEventListener('beforeunload', advar);
    }, [harEndringer]);

    function erEndret(date: string, dayTeam: DayTeam): boolean {
        return endringer.some((it) => it.date === date && it.team === dayTeam.team);
    }

    function velg(date: string, dayTeam: DayTeam, medlem: string, erValgt: boolean) {
        const forrige = valgteMedlemmer(date, dayTeam);
        const redteamMembers = erValgt ? [...forrige, medlem] : forrige.filter((it) => it !== medlem);
        setOverstyringer([
            ...overstyringer.filter((it) => it.date !== date || it.team !== dayTeam.team),
            { date, team: dayTeam.team, redteamMembers },
        ]);
    }

    function kopier(dagIndeks: number, tilDager: Day[]) {
        if (!kalender) return;
        const dag = kalender.days[dagIndeks];
        if (!dag.teams) return;
        const kopierte = tilDager.flatMap((tilDag) =>
            (tilDag.teams ?? []).flatMap((tilDayTeam) => {
                const dayTeam = dag.teams?.find((it) => it.team === tilDayTeam.team);
                if (!dayTeam) return [];
                return [
                    { date: tilDag.date, team: tilDayTeam.team, redteamMembers: valgteMedlemmer(dag.date, dayTeam) },
                ];
            }),
        );
        setOverstyringer([
            ...overstyringer.filter(
                (it) => !kopierte.some((kopiert) => kopiert.date === it.date && kopiert.team === it.team),
            ),
            ...kopierte,
        ]);
    }

    async function lagre() {
        if (harTomVakt) return;
        setLagrer(true);
        try {
            await lagreOverstyringer(endringer);
            setOverstyringer([]);
            setKvittering(endringer.length === 1 ? 'Lagret 1 endring' : `Lagret ${endringer.length} endringer`);
            await oppdater();
        } catch (err) {
            setFeil(`Klarte ikke å oppdatere speilvakt: ${String(err)}`);
        } finally {
            setLagrer(false);
        }
    }

    const teamnavn = kalender ? finnTeamnavn(kalender.days) : [];
    const idag = iDag();

    return (
        <Page>
            <Page.Block width="xl" gutters>
                <VStack gap="space-6" paddingBlock="space-8 space-4">
                    <Heading level="1" size="large">
                        Speilvakt
                    </Heading>
                    {feil && <Alert variant="error">{feil}</Alert>}
                    {!kalender && !feil && (
                        <VStack gap="space-2" aria-label="Henter speilvakt">
                            {Array.from({ length: 8 }, (_, i) => (
                                <Skeleton key={i} variant="rounded" height="2.5rem" />
                            ))}
                        </VStack>
                    )}
                    {kalender && (
                        <Table size="small">
                            <Table.Header>
                                <Table.Row>
                                    <Table.HeaderCell scope="col">Dag</Table.HeaderCell>
                                    {teamnavn.map((navn) => (
                                        <Table.HeaderCell key={navn} scope="col">
                                            {visTeam(navn)}
                                        </Table.HeaderCell>
                                    ))}
                                    <Table.HeaderCell scope="col">
                                        <span className="aksel-sr-only">Kopier</span>
                                    </Table.HeaderCell>
                                </Table.Row>
                            </Table.Header>
                            <Table.Body>
                                {lagRader(kalender.days).map((rad) =>
                                    rad.type === 'fri' ? (
                                        <Table.Row key={rad.date} shadeOnHover={false}>
                                            <Table.HeaderCell
                                                scope="row"
                                                textSize="small"
                                                style={medUkeskille(rad, friRad)}
                                            >
                                                <HStack gap="space-2" align="center" wrap={false}>
                                                    <span style={{ whiteSpace: 'nowrap' }}>{visDato(rad.date)}</span>
                                                </HStack>
                                            </Table.HeaderCell>
                                            <Table.DataCell
                                                colSpan={teamnavn.length + 1}
                                                textSize="small"
                                                style={medUkeskille(rad, friRad)}
                                            >
                                                <span className="aksel-sr-only">Ingen speilvakt</span>
                                            </Table.DataCell>
                                        </Table.Row>
                                    ) : (
                                        (() => {
                                            const nesteDag = nesteRedTeamDag(kalender.days, rad.dagIndeks);
                                            const restenAvUken = resterendeRedTeamDagerIUken(
                                                kalender.days,
                                                rad.dagIndeks,
                                            );
                                            return (
                                                <Table.Row key={rad.day.date} selected={rad.day.date === idag}>
                                                    <Table.HeaderCell scope="row" style={medUkeskille(rad)}>
                                                        <HStack gap="space-2" align="center" wrap={false}>
                                                            <span style={{ whiteSpace: 'nowrap' }}>
                                                                {visDato(rad.day.date)}
                                                            </span>
                                                            {rad.day.date === idag && (
                                                                <Tag size="xsmall" variant="moderate" data-color="info">
                                                                    I dag
                                                                </Tag>
                                                            )}
                                                        </HStack>
                                                    </Table.HeaderCell>
                                                    {rad.day.teams?.map((dayTeam) => {
                                                        const endret = erEndret(rad.day.date, dayTeam);
                                                        const tom = valgteMedlemmer(rad.day.date, dayTeam).length === 0;
                                                        return (
                                                            <Table.DataCell
                                                                key={dayTeam.team}
                                                                style={medUkeskille(
                                                                    rad,
                                                                    endret ? endretCelle : undefined,
                                                                )}
                                                            >
                                                                <div style={smalCombobox}>
                                                                    <UNSAFE_Combobox
                                                                        label={`Speilvakt for ${visTeam(dayTeam.team)} ${rad.day.date}${endret ? ', ikke lagret' : ''}`}
                                                                        hideLabel
                                                                        size="small"
                                                                        placeholder={tom ? 'Ingen har vakt' : undefined}
                                                                        error={
                                                                            endret && tom
                                                                                ? 'Velg minst én person'
                                                                                : undefined
                                                                        }
                                                                        isMultiSelect
                                                                        options={
                                                                            kalender.teams
                                                                                .find(
                                                                                    (team) =>
                                                                                        team.name === dayTeam.team,
                                                                                )
                                                                                ?.members.map(
                                                                                    (member) => member.name,
                                                                                ) ?? []
                                                                        }
                                                                        selectedOptions={valgteMedlemmer(
                                                                            rad.day.date,
                                                                            dayTeam,
                                                                        )}
                                                                        onToggleSelected={(medlem, erValgt) =>
                                                                            velg(rad.day.date, dayTeam, medlem, erValgt)
                                                                        }
                                                                    />
                                                                </div>
                                                            </Table.DataCell>
                                                        );
                                                    })}
                                                    <Table.DataCell style={medUkeskille(rad)}>
                                                        <HStack gap="space-2" wrap={false}>
                                                            <Button
                                                                variant="tertiary"
                                                                size="small"
                                                                aria-label={`Kopier til neste dag fra ${rad.day.date}`}
                                                                disabled={!nesteDag}
                                                                onClick={() =>
                                                                    nesteDag && kopier(rad.dagIndeks, [nesteDag])
                                                                }
                                                            >
                                                                Kopier til neste dag
                                                            </Button>
                                                            <Button
                                                                variant="tertiary"
                                                                size="small"
                                                                aria-label={`Kopier ut uken fra ${rad.day.date}`}
                                                                disabled={restenAvUken.length === 0}
                                                                onClick={() => kopier(rad.dagIndeks, restenAvUken)}
                                                            >
                                                                Kopier ut uken
                                                            </Button>
                                                        </HStack>
                                                    </Table.DataCell>
                                                </Table.Row>
                                            );
                                        })()
                                    ),
                                )}
                            </Table.Body>
                        </Table>
                    )}
                    {(harEndringer || kvittering) && (
                        <Box
                            role="region"
                            aria-label={harEndringer ? 'Endringer som ikke er lagret' : 'Lagret'}
                            background="raised"
                            borderColor="neutral-subtle"
                            borderWidth="1 0 0 0"
                            paddingBlock="space-4"
                            style={lagrelinje}
                        >
                            {harEndringer ? (
                                <HStack gap="space-4" align="center">
                                    <BodyShort weight="semibold">
                                        {endringer.length === 1
                                            ? '1 endring er ikke lagret'
                                            : `${endringer.length} endringer er ikke lagret`}
                                    </BodyShort>
                                    {harTomVakt && (
                                        <ErrorMessage size="small">
                                            Du kan ikke lagre før alle endrede felt har minst én person.
                                        </ErrorMessage>
                                    )}
                                    <Button onClick={() => void lagre()} loading={lagrer}>
                                        Lagre
                                    </Button>
                                    <Button variant="secondary" onClick={() => setOverstyringer([])} disabled={lagrer}>
                                        Forkast
                                    </Button>
                                </HStack>
                            ) : (
                                <Alert variant="success" size="small" role="status">
                                    {kvittering}
                                </Alert>
                            )}
                        </Box>
                    )}
                </VStack>
            </Page.Block>
        </Page>
    );
}

export default App;
