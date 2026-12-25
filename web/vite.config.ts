import { fileURLToPath, URL } from 'node:url';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

// In development the web app runs on Vite (5173) and calls the server through the proxy: by default on
// http://localhost:8080, or MAGNEST_SERVER (e.g. https://localhost:8443 with its self-signed certificate).
const server = process.env['MAGNEST_SERVER'] ?? 'http://localhost:8080';
const proxy = { target: server, secure: false };

export default defineConfig({
  plugins: [react()],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },
  },
  server: {
    proxy: {
      '/api': proxy,
      '/actuator': proxy,
    },
  },
  build: {
    outDir: 'dist',
    sourcemap: true,
  },
  test: {
    globals: true,
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    include: ['src/**/*.test.{ts,tsx}'],
    // Above the 5 s that findBy… may wait (src/test/setup.ts), so a missing element fails with its own message.
    testTimeout: 10_000,
    css: { modules: { classNameStrategy: 'non-scoped' } },
  },
});
