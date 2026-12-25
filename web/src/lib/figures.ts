/** A measured value as the reader writes numbers, "6.6" or "6,6", with every digit that was measured: "5.10". */
export function figure(value: number | string, locale: string): string {
  const text = String(value);
  if (!/^-?\d+(\.\d+)?$/.test(text)) {
    return text;
  }
  const digits = text.split('.')[1]?.length ?? 0;
  return new Intl.NumberFormat(locale, {
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
    useGrouping: false,
  }).format(Number(text));
}
