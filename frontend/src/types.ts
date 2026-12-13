export type Member = {
    name: string;
    slackId: string;
};

export type DayTeam = {
    team: string;
    redteamMembers: Member[];
};

// Helgedager og helligdager har bare dato-feltet, ikke teams-feltet.
export type Day = {
    date: string;
    teams?: DayTeam[];
};

// Alle i teamkanalen kan velges i begge rollene.
export type RedTeamCalendar = {
    personer: Member[];
    days: Day[];
};

export type Overstyring = {
    date: string;
    team: string;
    redteamMembers: string[];
};
