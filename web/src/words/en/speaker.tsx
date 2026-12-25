'use client';

import type { ReactNode } from 'react';
import { IntlProvider } from 'use-intl';
import { LOCALE } from '../languages';
import words from '.';

export function English({ children }: Readonly<{ children: ReactNode }>) {
  return (
    <IntlProvider locale={LOCALE.en} messages={words} timeZone="UTC">
      {children}
    </IntlProvider>
  );
}
