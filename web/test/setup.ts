import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterEach, beforeEach, vi } from 'vitest';

// A visitor who never chose reads Arabic. Tests read English, and those about languages say so.
vi.mock('@/lib/language', () => ({ language: async () => 'en' }));

beforeEach(() => {
  vi.stubEnv('SESSION_SECRET', 'only-for-tests-and-long-enough-to-pass');
});

afterEach(cleanup);

// jsdom has the dialog element but not what opens and closes it.
if (typeof HTMLDialogElement !== 'undefined') {
  HTMLDialogElement.prototype.showModal = function showModal() {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function close() {
    this.open = false;
  };
}
