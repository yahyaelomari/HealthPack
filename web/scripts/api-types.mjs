// Turns each service's API description in openapi/ into TypeScript types in src/api/.
// A test in every service keeps its description up to date, so a changed field breaks this build.
import { mkdir, readdir, readFile, writeFile } from 'node:fs/promises';
import openapiTypescript, { astToString } from 'openapi-typescript';

const from = new URL('../openapi/', import.meta.url);
const to = new URL('../src/api/', import.meta.url);

await mkdir(to, { recursive: true });
for (const file of (await readdir(from)).filter((name) => name.endsWith('.json'))) {
  const description = JSON.parse(await readFile(new URL(file, from), 'utf8'));
  const types = astToString(await openapiTypescript(description));
  await writeFile(new URL(file.replace(/\.json$/, '.ts'), to), types);
}
