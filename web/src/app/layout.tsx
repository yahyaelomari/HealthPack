import '@fontsource-variable/readex-pro';
import type { Metadata, Viewport } from 'next';
import { connection } from 'next/server';
import type { ReactNode } from 'react';
import { language } from '@/lib/language';
import { words } from '@/lib/words';
import { directionOf } from '@/words/languages';
import { Speaker } from '@/words/speaker';
import './globals.css';

export async function generateMetadata(): Promise<Metadata> {
  const t = await words('app');
  return {
    title: { default: 'HealthPack', template: '%s | HealthPack' },
    description: t('about'),
    // Everything here is behind a login.
    robots: { index: false, follow: false },
  };
}

export const viewport: Viewport = { themeColor: '#0b5d48' };

export default async function RootLayout({ children }: Readonly<{ children: ReactNode }>) {
  // Every page is made for one request: it holds that person's data, and scripts marked for that answer only.
  await connection();
  const spoken = await language();
  return (
    <html lang={spoken} dir={directionOf(spoken)}>
      <body>
        <Speaker language={spoken}>{children}</Speaker>
      </body>
    </html>
  );
}
