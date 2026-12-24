import type { Paper } from './papers';

const WIDEST = 86;
const MARK = 'PREVIEW - invented people, not a real document';

/**
 * One page of text, written by hand: the real documents are made and signed by document-service, and a whole PDF library
 * would be a lot for this. Only Latin letters, which the fonts that every PDF reader has can show.
 */
export function pdfOf({ title, lines }: Pick<Paper, 'title' | 'lines'>): Buffer {
  const text = lines.flatMap(wrapped);
  const content = [
    'BT',
    '/F2 9 Tf 0.64 0.15 0.11 rg 56 800 Td',
    `(${escaped(MARK)}) Tj`,
    '/F2 20 Tf 0.06 0.42 0.36 rg 0 -40 Td',
    '(HealthPack) Tj',
    '/F2 15 Tf 0.09 0.19 0.17 rg 0 -34 Td',
    `(${escaped(title)}) Tj`,
    '/F1 11 Tf 16 TL 0 -14 Td',
    ...text.map((line) => `T* (${escaped(line)}) Tj`),
    'ET',
  ].join('\n');
  const objects = [
    '<< /Type /Catalog /Pages 2 0 R >>',
    '<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
    '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R /F2 6 0 R >> >> >>',
    `<< /Length ${Buffer.byteLength(content, 'latin1')} >>\nstream\n${content}\nendstream`,
    '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>',
    '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>',
  ];
  let body = '%PDF-1.4\n';
  const starts = objects.map((object, index) => {
    const start = Buffer.byteLength(body, 'latin1');
    body += `${index + 1} 0 obj\n${object}\nendobj\n`;
    return start;
  });
  const table = Buffer.byteLength(body, 'latin1');
  const entries = starts.map((start) => `${String(start).padStart(10, '0')} 00000 n \n`).join('');
  body += `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n${entries}`;
  body += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${table}\n%%EOF\n`;
  return Buffer.from(body, 'latin1');
}

/** The euro sign has a place of its own in this encoding, and what has none becomes a question mark. */
function escaped(text: string): string {
  return text
    .replaceAll('\u2019', "'")
    .replaceAll('\u00a0', ' ')
    .replaceAll(/[^\x20-\x7e\u00a0-\u00ff\u20ac]/g, '?')
    .replaceAll(/[\\()]/g, String.raw`\$&`)
    .replaceAll('\u20ac', String.raw`\200`);
}

function wrapped(line: string): string[] {
  const lines = [''];
  for (const word of line.split(' ')) {
    const last = lines.at(-1) ?? '';
    if (last !== '' && last.length + word.length >= WIDEST) {
      lines.push(word);
    } else {
      lines[lines.length - 1] = last === '' && lines.length === 1 && word === '' ? ' ' : `${last}${last === '' || last.endsWith('  ') ? '' : ' '}${word}`;
    }
  }
  return lines;
}
