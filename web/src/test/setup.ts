import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterAll, afterEach, beforeAll } from 'vitest';
import '@/i18n';
import { server } from './server';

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
