import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import { WORDS } from '@/words/words';
import { named } from './terms';

const SERVICES = join(import.meta.dirname, '../../../services');
const MIGRATIONS = join(SERVICES, 'billing-service/src/main/resources/db/migration');

/** The second value of each row that a migration puts on the price list. */
const prices = readdirSync(MIGRATIONS)
  .flatMap((file) => [...readFileSync(join(MIGRATIONS, file), 'utf8').matchAll(/INSERT INTO price\b[^;]*;/g)])
  .flatMap(([insert]) => [...insert.matchAll(/^\s*\('[A-Z-]+',\s*'([^']+)'/gm)].map((row) => row[1] ?? ''));

const inArabic = (name: string) => named(name, (term) => WORDS.ar.terms[term]);

describe('what a service writes', () => {
  it('is in the language of the reader for everything on the price list', () => {
    expect(prices).toContain('Written medical report');
    expect(prices.filter((name) => inArabic(name) === name)).toEqual([]);
  });

  it('is found for the filtration rate, whichever formula its official name ends with', () => {
    expect(inArabic('Glomerular filtration rate [Volume Rate/Area] by a formula of the year 3000')).toBe(
      WORDS.ar.terms.filtration,
    );
  });

  it('is there for the reason that the scheduling service writes itself', () => {
    const service = 'com/yahyaelomari/healthpack/scheduling/service/AppointmentService.java';
    const code = readFileSync(join(SERVICES, 'scheduling-service/src/main/java', service), 'utf8');
    const reasons = [...code.matchAll(/\.cancel\("([^"]+)"\)/g)].map((one) => one[1] ?? '');
    expect(reasons.map(inArabic)).toEqual([WORDS.ar.terms.died]);
  });

  it('stays as it came when nobody translated it', () => {
    expect(inArabic('Rubella virus IgG Ab')).toBe('Rubella virus IgG Ab');
  });
});
