import 'server-only';
import { cache } from 'react';
import { LOCALE } from '@/words/languages';
import { figure } from './figures';
import { language } from './language';
import { moneyIn } from './money';
import { settings } from './settings';
import { clinicTimes } from './times';

/** The clinic's clock, in the language of whoever asked for this page. */
export const clock = cache(async () => clinicTimes(settings().clinicTimeZone, LOCALE[await language()]));

/** Amounts, in the language of whoever asked for this page. */
export const amounts = cache(async () => moneyIn(LOCALE[await language()]));

/** Measured values, in the language of whoever asked for this page. */
export const figures = cache(async () => {
  const locale = LOCALE[await language()];
  return (value: number | string) => figure(value, locale);
});
