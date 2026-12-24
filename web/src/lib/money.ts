export interface Money {
  cents: number;
  currency: string;
}

/** "€1,250.00" */
export function inWords({ cents, currency }: Money): string {
  return new Intl.NumberFormat('en-GB', { style: 'currency', currency }).format(cents / 100);
}

/** What somebody typed as an amount, "12.5", in whole cents. Rounded, because 1.15 * 100 is 114.99999999999999. */
export function centsOf(typed: string): number {
  return Math.round(Number(typed) * 100);
}
