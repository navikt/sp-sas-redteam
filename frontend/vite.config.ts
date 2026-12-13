import { defineConfig } from 'vite';

import react from '@vitejs/plugin-react';

// https://vite.dev/config/
export default defineConfig({
    plugins: [react()],
    server: {
        // API-et kjører i Ktor. Start det med ./gradlew kjorLokalt på rota av repoet.
        proxy: {
            '/red-team': 'http://localhost:8080',
        },
    },
});
