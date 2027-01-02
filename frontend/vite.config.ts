import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';

// Share the Spring Boot port override while keeping the API on loopback.
const apiPort = Number(process.env.SERVER_PORT ?? 18080);
if (!Number.isInteger(apiPort) || apiPort < 1 || apiPort > 65535) {
  throw new Error('SERVER_PORT must be a valid TCP port.');
}
const localServer = {
  host: '127.0.0.1',
  port: 5173,
  strictPort: true,
  proxy: {
    '/api/v1/': `http://127.0.0.1:${apiPort}`,
    '/ws': { target: `ws://127.0.0.1:${apiPort}`, ws: true },
  },
};
export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: localServer,
  preview: localServer,
  test: { environment: 'jsdom' },
});
