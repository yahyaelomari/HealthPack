/** Services keep units as the laboratories send them (UCUM: "Cel", "10*3/uL"). People read "°C" and "10³/µL". */
export function unitInWords(unit: string): string {
  return unit
    .replace(/^Cel$/, '°C')
    .replace(/\[degF\]/, '°F')
    .replace(/mm\[Hg\]/, 'mmHg')
    .replace(/10\*(\d+)/, (_, power: string) => `10${[...power].map((digit) => '⁰¹²³⁴⁵⁶⁷⁸⁹'[Number(digit)]).join('')}`)
    .replace(/(1\.73) ?m2/, '$1 m²')
    .replace(/\bm2\b/, 'm²')
    .replace(/\bu(?=[LgU]|mol)/g, 'µ');
}
