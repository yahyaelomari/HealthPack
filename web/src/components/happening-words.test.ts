import { expect, it } from 'vitest';
import type { Happening } from '@/lib/record';
import { english } from '../../test/words';
import { inWords } from './happening-words';

const happening = (over: Partial<Happening>): Happening => ({
  id: 'h1',
  kind: 'VISIT',
  encounterId: 'e1',
  happenedAt: '2026-12-23T10:00:00Z',
  visitType: null,
  status: null,
  text: null,
  value: null,
  unit: null,
  practitioner: null,
  ...over,
});

it.each<[Partial<Happening>, string, string | null]>([
  [
    { visitType: 'VIRTUAL', status: 'IN_PROGRESS', text: 'Cough', practitioner: { fullName: 'Dr Lena Moreau' } },
    'Visit: by video or phone',
    'Cough, with Dr Lena Moreau, going on now',
  ],
  [{ visitType: 'AMBULATORY', status: 'FINISHED' }, 'Visit: at the clinic', null],
  [{ visitType: 'SOMETHING_NEW' }, 'Visit: something_new', null],
  [{ kind: 'OBSERVATION', text: 'Body weight', value: '84.8', unit: 'kg' }, 'Body weight', '84.8 kg'],
  [{ kind: 'OBSERVATION', text: 'Body temperature', value: '38.20', unit: 'Cel' }, 'Body temperature', '38.20 °C'],
  [{ kind: 'OBSERVATION', text: 'INR', value: '1.1' }, 'INR', '1.1'],
  [{ kind: 'CONDITION', text: 'Asthma', status: 'RESOLVED' }, 'Diagnosis: Asthma', 'Over'],
  [{ kind: 'LAB_REPORT', text: 'Lipid panel', status: 'CRITICAL' }, 'Lab report: Lipid panel', 'A value is dangerous'],
  [{ kind: 'LAB_REPORT', text: null }, 'Lab report: No description', null],
  [{ kind: 'CONDITION', text: 'Asthma', status: 'SOMETHING_NEW' }, 'Diagnosis: Asthma', 'SOMETHING_NEW'],
])('%o', (over, title, detail) => expect(inWords(happening(over), english, String)).toEqual({ title, detail }));
