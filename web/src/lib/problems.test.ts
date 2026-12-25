import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Language } from '@/words/languages';
import { WORDS } from '@/words/words';
import { ownProblem, problem } from './problems';
import { meaningOf, SENTENCES } from './service-sentences';

const reader = vi.hoisted(() => ({ language: 'en' as Language }));
vi.mock('@/lib/language', () => ({ language: async () => reader.language }));

beforeEach(() => {
  reader.language = 'en';
});

describe('a refusal of a service', () => {
  it('is told in the words of this app when they are known, whatever IDs are in it', async () => {
    const said = 'Encounter 5b8f0000-0000-4000-8000-000000000001 is no longer in progress';

    expect((await problem(409, said, 'abc-1')).detail).toBe(WORDS.en.problems.visitClosed);
    reader.language = 'fr';
    expect(await problem(409, said, 'abc-1')).toEqual({
      status: 409,
      detail: WORDS.fr.problems.visitClosed,
      correlationId: 'abc-1',
    });
  });

  it('that is new is shown as it came, and to those who may not read English below a general sentence', async () => {
    const said = 'The moon is in the wrong place';

    expect((await problem(409, said)).detail).toBe(said);
    reader.language = 'ar';
    expect(await problem(409, said)).toEqual({
      status: 409,
      detail: WORDS.ar.problems.notPossible,
      original: said,
      correlationId: null,
    });
  });

  it('without a word has a general sentence for its status', async () => {
    expect((await problem(401, null)).detail).toBe(WORDS.en.problems.loginEnded);
    expect((await problem(503, null)).detail).toBe(WORDS.en.problems.noAnswer);
    expect((await problem(418, null)).detail).toBe(WORDS.en.problems.unexpected);
  });

  it('about a field names the field, when there is a word for it', async () => {
    reader.language = 'fr';
    const phone = await problem(400, 'phone: must not be blank');
    expect(phone.detail).toContain(WORDS.fr.problems.fields.phone);
    expect(phone.original, 'what is wrong with it').toBe('phone: must not be blank');
    expect((await problem(400, 'quark: must not be blank')).original).toBe('quark: must not be blank');
  });

  it('keeps the number that is in it', async () => {
    const { detail } = await problem(400, 'A question to the assistant can have at most 500 characters');
    expect(detail).toContain('500');
  });
});

it('a refusal of this app itself has its status and its sentence', async () => {
  reader.language = 'ar';
  expect(await ownProblem(403, 'notLinked')).toEqual({
    status: 403,
    detail: WORDS.ar.problems.notLinked,
    correlationId: null,
  });
});

describe('the sentences of the services', () => {
  const root = join(import.meta.dirname, '../../..');
  // The preview answers in the place of the services, and has two sentences of its own
  const code = ['services', 'platform', 'web/src/preview']
    .flatMap((folder) => readdirSync(join(root, folder), { recursive: true, encoding: 'utf8' }).map((path) => join(root, folder, path)))
    .filter((path) => (path.endsWith('.java') && path.includes('/src/main/')) || path.includes('/web/src/preview/'))
    .filter((path) => /\.(java|ts)$/.test(path))
    .map((path) => readFileSync(path, 'utf8'))
    .join('\n')
    // A long sentence is written in pieces: "one " + "two"
    .replace(/"\s*\+\s*"/g, '')
    .toLowerCase();

  it.each(SENTENCES.map(([text]) => text))('are still in their code: %s', (text) => {
    const pieces = text.toLowerCase().split(/[*#]/).map((piece) => piece.trim()).filter((piece) => piece.length > 4);
    expect(pieces.filter((piece) => !code.includes(piece))).toEqual([]);
  });

  it('are known behind the name of a field, and with a space too many', () => {
    expect(meaningOf("hours[0].inOrder: 'to' must be after 'from'")).toEqual({ key: 'hoursBackwards' });
    expect(meaningOf('contactInfo.phone: must be a valid phone number')).toEqual({ key: 'phoneWrong' });
    expect(meaningOf('phone: must be a valid phone number, email: must not be blank')).toEqual({ key: 'field', field: 'phone' });
    expect(meaningOf('No  encounter found with id: 5b8f0000-0000-4000-8000-000000000001')).toEqual({ key: 'notFound' });
  });

  it('tell an administrator from an insurance claim while a patient pays', () => {
    const paying = 'The patient is paying invoice 5b8f0000 right now. ';
    expect(meaningOf(`${paying}Please try again`)).toEqual({ key: 'payingStill' });
    expect(meaningOf(`${paying}If they don't finish, a claim is possible in half an hour`)).toEqual({ key: 'payingNow' });
  });

  it('mean what the first one that fits says', () => {
    expect(meaningOf('This chat is already closed')).toEqual({ key: 'chatClosed' });
    expect(meaningOf('Nothing that anybody wrote')).toBeNull();
  });
});
