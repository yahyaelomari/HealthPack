'use server';

import { labReport } from '@/lib/lab';
import { flagInWords, isCritical } from '@/lib/lab-words';
import { patientNames } from '@/lib/practice';
import { unitInWords } from '@/lib/units';

export interface Dangerous {
  patientName: string | null;
  values: { id: string; inWords: string }[];
}

/** An alert only carries IDs, so what is dangerous comes from lab-service. Null when it doesn't answer. */
export async function dangerousIn(labOrderId: string): Promise<Dangerous | null> {
  const report = await labReport(labOrderId);
  if (!report.ok) {
    return null;
  }
  const { order, values } = report.data;
  const names = await patientNames([order.patientId]);
  return {
    patientName: names.get(order.patientId) ?? null,
    values: values
      .filter(({ flag }) => isCritical(flag))
      .map(({ id, display, value, unit, flag }) => ({
        id,
        inWords: `${display} ${value} ${unitInWords(unit)}, ${flagInWords(flag).toLowerCase()}`,
      })),
  };
}
