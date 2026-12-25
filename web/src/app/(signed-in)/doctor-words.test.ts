import { createTranslator } from 'use-intl/core';
import { expect, it } from 'vitest';
import { LOCALE } from '@/words/languages';
import { WORDS, type Words } from '@/words/words';

const arabic = createTranslator<Words>({ locale: LOCALE.ar, messages: WORDS.ar });

// Arabic has six forms for a number and what it counts
it.each([
  [0, 'أول مرة'],
  [1, 'صُرف مرة واحدة من قبل'],
  [2, 'صُرف مرتين من قبل'],
  [3, 'صُرف 3 مرات من قبل'],
  [11, 'صُرف 11 مرة من قبل'],
  [100, 'صُرف 100 مرة من قبل'],
])('says in Arabic that a drug was handed out %i times', (count, said) => {
  expect(arabic('doctor.counter.times', { count })).toBe(said);
});

it.each([
  [30, 0, 'الكمية 30، تكفي 30 يوماً، بدون تجديد'],
  [3, 1, 'الكمية 30، تكفي 3 أيام، تجديد واحد'],
  [2, 2, 'الكمية 30، تكفي يومين، تجديدان'],
  [1, 4, 'الكمية 30، تكفي يوماً واحداً، 4 تجديدات'],
])('says in Arabic that a drug is enough for %i days, with %i refills', (days, refills, said) => {
  expect(arabic('doctor.drug.supply', { quantity: 30, days, refills })).toBe(said);
});
