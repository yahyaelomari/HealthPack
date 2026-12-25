import { describe, expect, it } from 'vitest';
import { othersAnswer } from './chat';
import { inLanguage } from './in-language';
import { freshWorld } from './seed';
import { WRITTEN } from './written';

const known = new Set(WRITTEN.map(({ en }) => en));

describe('what the invented people wrote', () => {
  it('is in the visitor’s language, and what a visitor wrote stays as it is', () => {
    const list = { content: [{ reason: 'Back pain' }, { reason: 'My own words' }, { reason: null }], size: 3 };

    expect(inLanguage(list, 'fr')).toEqual({ content: [{ reason: 'Mal de dos' }, { reason: 'My own words' }, { reason: null }], size: 3 });
    expect(inLanguage(list, 'en')).toBe(list);
  });

  it('is translated paragraph by paragraph', () => {
    expect(inLanguage('Thank you, doctor. I’ll do that.\n\nSomething else', 'fr')).toBe('Merci docteur. C’est ce que je vais faire.\n\nSomething else');
  });

  const world = freshWorld('2026-12-22', 'Europe/Paris');
  const written = [
    ...world.appointments.flatMap(({ reason, cancelReason }) => [reason, cancelReason]),
    ...world.encounters.map(({ reason }) => reason),
    ...world.prescriptions.flatMap(({ dosage, cancelReason }) => [dosage, cancelReason]),
    ...world.invoices.map(({ voidReason }) => voidReason),
    ...world.messages.flatMap(({ body }) => body.split('\n\n')),
  ].filter((text) => text !== null);

  it.each([...new Set(written)])('has a translation: %s', (text) => {
    expect(known).toContain(text);
  });

  it.each([
    ['PATIENT', 'Ma tête me fait mal ce matin, une douleur forte', /^I’m sorry/],
    ['PATIENT', 'هل نتائج التحليل جيدة؟', /^I have seen your results/],
    ['PATIENT', 'Good morning', /^Thank you for your message/],
    ['PRACTITIONER', 'Please come on Monday', /^Thank you, doctor/],
  ] as const)('is an answer to what was asked in any of the languages, and has a translation: %s, %s', (sender, body, answer) => {
    const asked = freshWorld('2026-12-22', 'Europe/Paris');
    const roomId = asked.rooms[0]?.id ?? '';
    const id = '77777777-0000-4000-8000-000000000001';
    asked.messages.push({ id, roomId, sender, sentAt: '2026-12-22T09:00:00.000Z', clientId: id, read: false, body, citations: [] });

    othersAnswer(asked, '2026-12-22T09:01:00.000Z');

    const said = asked.messages.at(-1)?.body ?? '';
    expect(said).toMatch(answer);
    expect(said.split('\n\n').filter((paragraph) => !known.has(paragraph))).toEqual([]);
  });
});
