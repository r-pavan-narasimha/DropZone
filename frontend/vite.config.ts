import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';

const localServer = {
  host: '127.0.0.1',
  port: 5173,
  strictPort: true,
  proxy: { '/api/v1/health': 'http://127.0.0.1:18080' },
};
export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: localServer,
  preview: localServer,
  test: { environment: 'jsdom' },
});
