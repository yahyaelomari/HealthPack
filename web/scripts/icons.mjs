// Draws the icons in public/icons/ from design/. Run it after changing one: node scripts/icons.mjs
import { mkdir } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import sharp from 'sharp';

const path = (name) => fileURLToPath(new URL(`../${name}`, import.meta.url));

await mkdir(path('public/icons'), { recursive: true });
for (const [drawing, size] of [['icon', 192], ['icon', 512], ['badge', 96]]) {
  await sharp(path(`design/${drawing}.svg`), { density: 300 }).resize(size).png().toFile(path(`public/icons/${drawing}-${size}.png`));
}
await sharp(path('design/icon.svg'), { density: 300 }).resize(180).png().toFile(path('src/app/apple-icon.png'));
