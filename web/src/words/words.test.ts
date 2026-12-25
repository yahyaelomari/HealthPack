import { describe, expect, it } from 'vitest';
import { LANGUAGES } from './languages';
import { WORDS } from './words';

type Tree = { [key: string]: string | Tree };

function flat(tree: Tree, before = ''): [string, string][] {
  return Object.entries(tree).flatMap(([key, value]) =>
    typeof value === 'string' ? [[before + key, value] as [string, string]] : flat(value, `${before}${key}.`),
  );
}

/** The names of what is put into a sentence: "{day}", "{count, plural, ...}". */
const holesIn = (text: string) => [...new Set([...text.matchAll(/\{(\w+)[,}]/g)].map(([, name]) => name))].sort();

/** Without what is put into it, and without the names of tags: "<who>{name}</who>: {test}" has no words of its own. */
const ownWords = (text: string) => text.replace(/\{\w+\}|<\/?\w+>/g, '');

const english = new Map(flat(WORDS.en as Tree));

describe.each(LANGUAGES)('the words in %s', (language) => {
  const words = new Map(flat(WORDS[language] as Tree));

  it('are all there, and there are no others', () => {
    expect([...words.keys()].sort()).toEqual([...english.keys()].sort());
  });

  it('have the same things put into them', () => {
    const different = [...words].filter(([key, text]) => String(holesIn(text)) !== String(holesIn(english.get(key) ?? '')));
    expect(different).toEqual([]);
  });

  it('say something, without a straight apostrophe, which has a meaning of its own there', () => {
    expect([...words].filter(([, text]) => text === '' || text.includes("'"))).toEqual([]);
  });
});

it.each([
  ['ar', /[\u0600-\u06ff]/],
  ['fr', /[a-zàâçéèêîôûœ]/i],
] as const)('hardly any of the words in %s are still English', (language, letters) => {
  const same = flat(WORDS[language] as Tree).filter(([key, text]) => text === english.get(key) && ownWords(text).length > 20);
  expect(same).toEqual([]);
  const own = flat(WORDS[language] as Tree).filter(([, text]) => letters.test(text));
  expect(own.length).toBeGreaterThan(english.size * 0.95);
});
