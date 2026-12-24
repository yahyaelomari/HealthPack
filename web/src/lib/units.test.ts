import { expect, it } from 'vitest';
import { unitInWords } from './units';

it.each([
  ['Cel', '°C'],
  ['[degF]', '°F'],
  ['mm[Hg]', 'mmHg'],
  ['10*3/uL', '10³/µL'],
  ['10*12/L', '10¹²/L'],
  ['kg/m2', 'kg/m²'],
  ['mL/min/1.73m2', 'mL/min/1.73 m²'],
  ['ug/L', 'µg/L'],
  ['umol/L', 'µmol/L'],
  ['mU/L', 'mU/L'],
  ['mmol/L', 'mmol/L'],
  ['beats/min', 'beats/min'],
  ['%', '%'],
])('%s reads as %s', (unit, words) => expect(unitInWords(unit)).toBe(words));
