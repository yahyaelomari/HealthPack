export interface Money {
  cents: number;
  currency: string;
}

/** "€1,250.00" */
export function inWords({ cents, currency }: Money): string {
  return new Intl.NumberFormat('en-GB', { style: 'currency', currency }).format(cents / 100);
}
