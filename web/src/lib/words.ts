import 'server-only';
import type { Metadata } from 'next';
import { createTranslator, type NamespaceKeys, type NestedKeyOf } from 'use-intl/core';
import { LOCALE } from '@/words/languages';
import type { Speak } from '@/words/speak';
import { WORDS, type Words } from '@/words/words';
import { language } from './language';

export type Area = NamespaceKeys<Words, NestedKeyOf<Words>>;

/** The words of one part of the app, for what is rendered on the server. Client components have useTranslations. */
export async function words<A extends Area>(area: A) {
  const spoken = await language();
  return createTranslator<Words, A>({ locale: LOCALE[spoken], messages: WORDS[spoken], namespace: area });
}

/** Every word by its whole name, for the helpers that take a `Speak`. */
export async function allWords(): Promise<Speak> {
  const spoken = await language();
  return createTranslator<Words>({ locale: LOCALE[spoken], messages: WORDS[spoken] });
}

/** What `words` gives back, for a function that gets it from its caller. */
export type Said<A extends Area> = Awaited<ReturnType<typeof words<A>>>;

/** The title of a page, for generateMetadata. */
export async function titled(name: keyof Words['titles']): Promise<Metadata> {
  const t = await words('titles');
  return { title: t(name) };
}
