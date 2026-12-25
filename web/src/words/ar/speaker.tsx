'use client';

import type { ReactNode } from 'react';
import { IntlProvider } from 'use-intl';
import { LOCALE } from '../languages';
import words from '.';

export function Arabic({ children }: Readonly<{ children: ReactNode }>) {
  return (
    <IntlProvider locale={LOCALE.ar} messages={words} timeZone="UTC">
      {children}
    </IntlProvider>
  );
}
