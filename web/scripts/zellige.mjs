// Draws the tile patterns in public/zellige/. Run it after a change here: node scripts/zellige.mjs
//
// A zellige wall is made of eight-pointed stars in a square grid. Between four stars a pointed cross is left over. Every
// tile is cut and glazed by hand, so no two have quite the same colour.
import { mkdir, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';

const EMERALD = '#0b5d48';
const EMERALD_LIGHT = '#0f7359';
const EMERALD_DARK = '#083f31';
const COBALT = '#2340a7';
const COBALT_LIGHT = '#3552c4';
const SAFFRON = '#f4b61f';
const SAFFRON_DARK = '#e0a30f';
const RED = '#b8321c';
const INK = '#0c2620';
const WHITE = '#ffffff';
const JOINT = '#f7fbf9';

/** Where the inner corners of the star are. With this a star is two squares, one turned by 45 degrees. */
const NOTCH = 0.7654;

const point = (x, y) => `${x.toFixed(1)} ${y.toFixed(1)}`;

export function star(cx, cy, r, turned = 0) {
  const corners = Array.from({ length: 16 }, (_, at) => {
    const reach = at % 2 === 0 ? r : r * NOTCH;
    const angle = (Math.PI / 8) * at + turned;
    return point(cx + reach * Math.cos(angle), cy + reach * Math.sin(angle));
  });
  return `M${corners.join('L')}z`;
}

function cross(x, y, r) {
  const near = Math.cos(Math.PI / 8) * r * NOTCH;
  const far = Math.sin(Math.PI / 8) * r * NOTCH;
  const middle = r * Math.cos(Math.PI / 4);
  const arm = [
    [r, 0],
    [r - far, r - near],
    [r - middle, r - middle],
    [r - near, r - far],
  ];
  const corners = [0, 1, 2, 3].flatMap((quarter) =>
    arm.map(([u, v]) => {
      const [cos, sin] = [[1, 0], [0, 1], [-1, 0], [0, -1]][quarter];
      return point(x + u * cos - v * sin, y + u * sin + v * cos);
    }),
  );
  return `M${corners.join('L')}z`;
}

/** A little lighter or darker, always the same for the same place: the files must not change with every run. */
function glazed(color, i, j) {
  const by = [-9, -4, 0, 0, 5, 10][(i * 7 + j * 13 + i * j * 3) % 6];
  const parts = [1, 3, 5].map((at) => Math.max(0, Math.min(255, parseInt(color.slice(at, at + 2), 16) + by)));
  return `#${parts.map((part) => part.toString(16).padStart(2, '0')).join('')}`;
}

/** A wall. `period` repeats the glaze, so that a picture fits to its own other side. `missing` leaves stars out. */
function wall({ columns, rows, r, colors, period = 97, missing = () => false, laid = false }) {
  const { stars, crosses, hearts } = colors;
  const step = 2 * r;
  const parts = [];
  for (let j = 0; j <= rows; j += 1) {
    for (let i = 0; i <= columns; i += 1) {
      if (!missing(i - 0.5, j - 0.5)) {
        const color = glazed(crosses[(i + j) % 2], i % period, j % period);
        parts.push(`<path d="${cross(i * step, j * step, r)}" fill="${color}"/>`);
      }
    }
  }
  for (let j = 0; j < rows; j += 1) {
    for (let i = 0; i < columns; i += 1) {
      if (!missing(i, j)) {
        const [x, y, kind] = [(i + 0.5) * step, (j + 0.5) * step, (i + j) % 2];
        const pieces = [
          [r, stars[kind], 1],
          [r * 0.56, hearts[kind], 2],
          [r * 0.26, stars[1 - kind], 3],
        ].map(([size, color, k]) => `<path d="${star(x, y, size)}" fill="${glazed(color, (i % period) + k, j % period)}"/>`);
        const wait = ((columns - i) * 0.05 + j * 0.06).toFixed(2);
        const move = laid ? ` class="t" style="animation-delay:${wait}s;transform-origin:${x}px ${y}px"` : '';
        parts.push(`<g${move}>${pieces.join('')}</g>`);
      }
    }
  }
  return `<g stroke="${JOINT}" stroke-width="${(r * 0.055).toFixed(1)}" stroke-linejoin="round">${parts.join('')}</g>`;
}

const svg = (width, height, inside, more = '') =>
  `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${width} ${height}" width="${width}" height="${height}"${more}>${inside}</svg>\n`;

const ROLES = {
  patient: { stars: [WHITE, SAFFRON], crosses: [COBALT_LIGHT, EMERALD], hearts: [COBALT, EMERALD] },
  doctor: { stars: [WHITE, SAFFRON], crosses: [EMERALD_LIGHT, COBALT], hearts: [COBALT, EMERALD] },
  pharmacist: { stars: [WHITE, EMERALD], crosses: [COBALT, SAFFRON_DARK], hearts: [COBALT, SAFFRON] },
  admin: { stars: [WHITE, SAFFRON], crosses: ['#1d4338', RED], hearts: [EMERALD, INK] },
  dark: { stars: [SAFFRON, WHITE], crosses: [EMERALD_LIGHT, EMERALD_DARK], hearts: [EMERALD, COBALT] },
};

/** Two stars by two, which fit to each other on all four sides. */
const pattern = (colors) => svg(192, 192, wall({ columns: 2, rows: 2, r: 48, colors, period: 2 }));

const LAYING = `<style>.t{animation:t .7s cubic-bezier(.2,.8,.3,1) backwards}@keyframes t{from{transform:translateX(-90px) rotate(-60deg) scale(.6);opacity:0}}@media (prefers-reduced-motion:reduce){.t{animation:none}}</style>`;

/** A wall that is still being laid: the first tiles are missing, and two wait in front of it. */
function beingLaid() {
  const edge = (j) => 1.4 + 1.1 * Math.sin(j * 1.9 + 0.5);
  const colors = { stars: [WHITE, SAFFRON], crosses: [EMERALD, COBALT], hearts: [COBALT, EMERALD] };
  const loose = [
    [46, 330, 44, 0.25, SAFFRON, EMERALD],
    [120, 500, 40, 0.5, COBALT, SAFFRON],
  ].map(
    ([x, y, r, turned, outer, inner]) =>
      `<path d="${star(x, y, r, turned)}" fill="${outer}"/><path d="${star(x, y, r * 0.56, turned)}" fill="${inner}"/>`,
  );
  return svg(
    840,
    640,
    `${LAYING}${wall({ columns: 9, rows: 7, r: 48, colors, missing: (i, j) => i < edge(j), laid: true })}<g stroke="${JOINT}" stroke-width="3">${loose.join('')}</g>`,
    ' preserveAspectRatio="xMidYMid slice"',
  );
}

/** A wall with one star missing, which lies somewhere else in the picture. */
function piece({ crosses, x, y, turned }) {
  const colors = { stars: [WHITE, SAFFRON], crosses, hearts: [COBALT, EMERALD] };
  const r = 60;
  const fallen = [
    [r, WHITE],
    [r * 0.56, COBALT],
    [r * 0.26, SAFFRON],
  ].map(([size, color]) => `<path d="${star(x, y, size, turned)}" fill="${color}"/>`);
  return svg(
    600,
    600,
    `<rect width="600" height="600" fill="${INK}"/>${wall({ columns: 5, rows: 5, r, colors, missing: (i, j) => i === 2 && j === 2 })}<path d="${star(x + 4, y + 12, r, turned)}" fill="#000" fill-opacity=".3"/><g stroke="${JOINT}" stroke-width="4">${fallen.join('')}</g>`,
    ' preserveAspectRatio="xMidYMid slice"',
  );
}

const FILES = {
  ...Object.fromEntries(Object.entries(ROLES).map(([role, colors]) => [role, pattern(colors)])),
  laying: beingLaid(),
  missing: piece({ crosses: [EMERALD, EMERALD_DARK], x: 150, y: 450, turned: 0.32 }),
  fallen: piece({ crosses: [RED, INK], x: 430, y: 480, turned: -0.5 }),
  late: piece({ crosses: [COBALT, EMERALD], x: 290, y: 514, turned: 0.6 }),
};

const folder = fileURLToPath(new URL('../public/zellige/', import.meta.url));
await mkdir(folder, { recursive: true });
await Promise.all(Object.entries(FILES).map(([name, drawing]) => writeFile(`${folder}${name}.svg`, drawing)));
