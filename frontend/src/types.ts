export type Member = {
    name: string;
    slackId: string;
};

// Helgedager og helligdager har bare dato-feltet, ikke speilvakt-feltet.
export type Day = {
    date: string;
    speilvakt?: Member[];
};

// Alle i teamkanalen kan velges til speilvakt.
export type RedTeamCalendar = {
    personer: Member[];
    days: Day[];
};

export type Overstyring = {
    date: string;
    speilvakt: string[];
};
