import { createHash } from 'node:crypto';
import { existsSync, readFileSync } from 'node:fs';
import { fileURLToPath, URL } from 'node:url';
import react from '@vitejs/plugin-react';
import type { Plugin } from 'vite';
import { defineConfig } from 'vitest/config';

// The browser icons keep fixed names in public/ (browsers ask for /favicon.ico by name). Their links in index.html
// get ?v=<first 8 hex digits of the file's SHA-256>, so a changed icon has a new address and replaces a cached one.
function iconVersions(): Plugin {
  return {
    name: 'magnest-icon-versions',
    transformIndexHtml: (html) =>
      html.replace(/href="\/([\w.-]+\.(?:ico|svg|png))"/g, (link, file: string) => {
        const path = fileURLToPath(new URL(`./public/${file}`, import.meta.url));
        if (!existsSync(path)) return link;
        const version = createHash('sha256').update(readFileSync(path)).digest('hex').slice(0, 8);
        return `href="/${file}?v=${version}"`;
      }),
  };
}

// In development the web app runs on Vite (5173) and calls the server through the proxy: by default on
// http://localhost:8080, or MAGNEST_SERVER (e.g. https://localhost:8443 with its self-signed certificate).
const server = process.env['MAGNEST_SERVER'] ?? 'http://localhost:8080';
const proxy = { target: server, secure: false };

export default defineConfig({
  plugins: [react(), iconVersions()],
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
