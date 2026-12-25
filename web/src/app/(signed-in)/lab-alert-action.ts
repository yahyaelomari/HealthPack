'use server';

import { figures } from '@/lib/clock';
import { labReport } from '@/lib/lab';
import { flagInWords, isCritical } from '@/lib/lab-words';
import { patientNames } from '@/lib/practice';
import { named } from '@/lib/terms';
import { unitInWords } from '@/lib/units';
import { allWords } from '@/lib/words';

export interface Dangerous {
  patientName: string | null;
  values: {
    id: string;
    /** "Potassium" */
    name: string;
    /** "6.8 mmol/L" */
    measured: string;
    /** "far above normal" */
    meaning: string;
  }[];
}

/** An alert only carries IDs, so what is dangerous comes from lab-service. Null when it doesn't answer. */
export async function dangerousIn(labOrderId: string): Promise<Dangerous | null> {
  const report = await labReport(labOrderId);
  if (!report.ok) {
    return null;
  }
  const { order, values } = report.data;
  const [names, t, say] = await Promise.all([patientNames([order.patientId]), allWords(), figures()]);
  return {
    patientName: names.get(order.patientId) ?? null,
    values: values
      .filter(({ flag }) => isCritical(flag))
      .map(({ id, display, value, unit, flag }) => ({
        id,
        name: named(display, (term) => t(`terms.${term}`)),
        measured: `${say(value)} ${unitInWords(unit)}`,
        meaning: flagInWords(flag, t).toLocaleLowerCase(),
      })),
  };
}
