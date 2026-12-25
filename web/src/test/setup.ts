import '@testing-library/jest-dom/vitest';
import { cleanup, configure } from '@testing-library/react';
import { afterAll, afterEach, beforeAll } from 'vitest';
import '@/i18n';
import { server } from './server';

// findBy… and waitFor wait up to 5 s instead of 1 s: a busy CI runner can take longer than 1 s to render a full
// page the first time in a file (TurnOnSecondFactorPage's QR code needed 1.4 s). Tests that pass stay as fast.
configure({ asyncUtilTimeout: 5000 });

// jsdom does no layout, so it has no scrolling.
Element.prototype.scrollIntoView = () => undefined;

// Every test talks to a fake server (MSW). Unhandled requests fail the test.
beforeAll(() => {
  server.listen({ onUnhandledFrame: 'error' });
});
afterEach(() => {
  server.resetHandlers();
  server.events.removeAllListeners();
  cleanup();
});
afterAll(() => {
  server.close();
});
