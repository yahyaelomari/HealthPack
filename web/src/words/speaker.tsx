import type { ReactNode } from 'react';
import { Arabic } from './ar/speaker';
import { English } from './en/speaker';
import { French } from './fr/speaker';
import type { Language } from './languages';

const SPEAKERS = { ar: Arabic, fr: French, en: English };

/** Gives client components their words. Three small modules, so that a browser loads one language and not three. */
export function Speaker({ language, children }: Readonly<{ language: Language; children: ReactNode }>) {
  const Speaks = SPEAKERS[language];
  return <Speaks>{children}</Speaks>;
}
