import { useCallback, useEffect, useState } from 'react';

import {
    Alert,
    BodyShort,
    Box,
    Button,
    Detail,
    HStack,
    Heading,
    Page,
    Table,
    UNSAFE_Combobox,
    VStack,
} from '@navikt/ds-react';

import { hentRedTeam, lagreOverstyringer } from './api';
import type { Day, DayTeam, Overstyring, RedTeamCalendar } from './types';

const helgeemojis = ['🏖️', '🏄', '🥏', '⚽️', '🛌', '🍹', '🌞', '💃', '🎤'];

function helgetekst(fra: string, til: string): string {
    const emoji = helgeemojis[Number(fra.replaceAll('-', '')) % helgeemojis.length];
    return `${emoji} Ikke red team-${fra === til ? 'dag' : 'dager'} ${emoji}`;
}

type Rad = { type: 'dag'; day: Day; dagIndeks: number } | { type: 'fri'; fra: string; til: string };

// Helger og helligdager som følger etter hverandre, slås sammen til én lav rad.
function lagRader(days: Day[]): Rad[] {
    return days.reduce<Rad[]>((rader, day, dagIndeks) => {
        const forrige = rader.at(-1);
        if (day.teams) return [...rader, { type: 'dag', day, dagIndeks }];
        if (forrige?.type === 'fri') return [...rader.slice(0, -1), { ...forrige, til: day.date }];
        return [...rader, { type: 'fri', fra: day.date, til: day.date }];
    }, []);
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

const lavRad = { paddingBlock: 'var(--ax-space-2)' };
const endretCelle = { backgroundColor: 'var(--ax-bg-warning-soft)' };
const lagrelinje = { position: 'sticky', bottom: 0, zIndex: 1 } as const;

function App() {
    const [kalender, setKalender] = useState<RedTeamCalendar | null>(null);
    const [overstyringer, setOverstyringer] = useState<Overstyring[]>([]);
    const [feil, setFeil] = useState<string | null>(null);
    const [lagrer, setLagrer] = useState(false);

    const oppdater = useCallback(
        () =>
            hentRedTeam()
                .then((nyKalender) => {
                    setKalender(nyKalender);
                    setFeil(null);
                })
                .catch((err: unknown) => setFeil(`Får ikke kontakt med red team-API-et: ${String(err)}`)),
        [],
    );

    useEffect(() => {
        void oppdater();
    }, [oppdater]);

    function valgteMedlemmer(date: string, dayTeam: DayTeam): string[] {
        const overstyring = overstyringer.find((it) => it.date === date && it.team === dayTeam.team);
        return overstyring?.redteamMembers ?? dayTeam.redteamMembers.map((member) => member.name);
    }

    function opprinneligeMedlemmer(overstyring: Overstyring): string[] {
        const dayTeam = kalender?.days
            .find((day) => day.date === overstyring.date)
            ?.teams?.find((it) => it.team === overstyring.team);
        return dayTeam?.redteamMembers.map((member) => member.name) ?? [];
    }

    const endringer = overstyringer.filter((it) => !sammeMedlemmer(it.redteamMembers, opprinneligeMedlemmer(it)));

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

    function kopierTilNesteDag(dagIndeks: number) {
        if (!kalender) return;
        const dag = kalender.days[dagIndeks];
        const nesteDag = nesteRedTeamDag(kalender.days, dagIndeks);
        if (!dag.teams || !nesteDag?.teams) return;
        const kopierte = nesteDag.teams.flatMap((nesteDayTeam) => {
            const dayTeam = dag.teams?.find((it) => it.team === nesteDayTeam.team);
            if (!dayTeam) return [];
            return [
                { date: nesteDag.date, team: nesteDayTeam.team, redteamMembers: valgteMedlemmer(dag.date, dayTeam) },
            ];
        });
        setOverstyringer([
            ...overstyringer.filter(
                (it) => it.date !== nesteDag.date || !kopierte.some((kopiert) => kopiert.team === it.team),
            ),
            ...kopierte,
        ]);
    }

    async function lagre() {
        setLagrer(true);
        try {
            await lagreOverstyringer(endringer);
            setOverstyringer([]);
            await oppdater();
        } catch (err) {
            setFeil(`Klarte ikke å oppdatere red team: ${String(err)}`);
        } finally {
            setLagrer(false);
        }
    }

    const teamnavn = kalender ? finnTeamnavn(kalender.days) : [];

    return (
        <Page>
            <Page.Block width="xl" gutters>
                <VStack gap="space-6" paddingBlock="space-8 space-4">
                    <Heading level="1" size="large">
                        Red team
                    </Heading>
                    {feil && <Alert variant="error">{feil}</Alert>}
                    {!kalender && !feil && <BodyShort>Henter red team …</BodyShort>}
                    {kalender && (
                        <Table>
                            <Table.Header>
                                <Table.Row>
                                    <Table.HeaderCell scope="col">Dag</Table.HeaderCell>
                                    {teamnavn.map((navn) => (
                                        <Table.HeaderCell key={navn} scope="col">
                                            {navn}
                                        </Table.HeaderCell>
                                    ))}
                                    <Table.HeaderCell scope="col">Kopier</Table.HeaderCell>
                                </Table.Row>
                            </Table.Header>
                            <Table.Body>
                                {lagRader(kalender.days).map((rad) =>
                                    rad.type === 'fri' ? (
                                        <Table.Row key={rad.fra} shadeOnHover={false}>
                                            <Table.HeaderCell scope="row" textSize="small" style={lavRad}>
                                                {rad.fra === rad.til ? rad.fra : `${rad.fra} – ${rad.til}`}
                                            </Table.HeaderCell>
                                            <Table.DataCell
                                                colSpan={teamnavn.length + 1}
                                                align="center"
                                                textSize="small"
                                                style={lavRad}
                                            >
                                                {helgetekst(rad.fra, rad.til)}
                                            </Table.DataCell>
                                        </Table.Row>
                                    ) : (
                                        <Table.Row key={rad.day.date}>
                                            <Table.HeaderCell scope="row">{rad.day.date}</Table.HeaderCell>
                                            {rad.day.teams?.map((dayTeam) => {
                                                const endret = erEndret(rad.day.date, dayTeam);
                                                return (
                                                    <Table.DataCell
                                                        key={dayTeam.team}
                                                        style={endret ? endretCelle : undefined}
                                                    >
                                                        <VStack gap="space-1">
                                                            <UNSAFE_Combobox
                                                                label={`Red team for ${dayTeam.team} ${rad.day.date}${endret ? ', ikke lagret' : ''}`}
                                                                hideLabel
                                                                size="small"
                                                                isMultiSelect
                                                                options={
                                                                    kalender.teams
                                                                        .find((team) => team.name === dayTeam.team)
                                                                        ?.members.map((member) => member.name) ?? []
                                                                }
                                                                selectedOptions={valgteMedlemmer(rad.day.date, dayTeam)}
                                                                onToggleSelected={(medlem, erValgt) =>
                                                                    velg(rad.day.date, dayTeam, medlem, erValgt)
                                                                }
                                                            />
                                                            {endret && <Detail aria-hidden>Ikke lagret</Detail>}
                                                        </VStack>
                                                    </Table.DataCell>
                                                );
                                            })}
                                            <Table.DataCell>
                                                {nesteRedTeamDag(kalender.days, rad.dagIndeks) && (
                                                    <Button
                                                        variant="tertiary"
                                                        size="small"
                                                        aria-label={`Kopier til neste dag fra ${rad.day.date}`}
                                                        onClick={() => kopierTilNesteDag(rad.dagIndeks)}
                                                    >
                                                        Kopier til neste dag
                                                    </Button>
                                                )}
                                            </Table.DataCell>
                                        </Table.Row>
                                    ),
                                )}
                            </Table.Body>
                        </Table>
                    )}
                    {endringer.length !== 0 && (
                        <Box
                            role="region"
                            aria-label="Endringer som ikke er lagret"
                            background="raised"
                            borderColor="neutral-subtle"
                            borderWidth="1 0 0 0"
                            paddingBlock="space-4"
                            style={lagrelinje}
                        >
                            <HStack gap="space-4" align="center">
                                <BodyShort weight="semibold">
                                    {endringer.length === 1
                                        ? '1 endring er ikke lagret'
                                        : `${endringer.length} endringer er ikke lagret`}
                                </BodyShort>
                                <Button onClick={() => void lagre()} loading={lagrer}>
                                    Lagre
                                </Button>
                                <Button variant="secondary" onClick={() => setOverstyringer([])} disabled={lagrer}>
                                    Forkast
                                </Button>
                            </HStack>
                        </Box>
                    )}
                </VStack>
            </Page.Block>
        </Page>
    );
}

export default App;
