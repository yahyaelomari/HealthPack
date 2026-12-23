import '@fontsource-variable/atkinson-hyperlegible-next';
import type { Metadata, Viewport } from 'next';
import { connection } from 'next/server';
import type { ReactNode } from 'react';
import './globals.css';

export const metadata: Metadata = {
  title: { default: 'HealthPack', template: '%s | HealthPack' },
  description: 'Book and follow your appointments at the clinic.',
  // Everything here is behind a login.
  robots: { index: false, follow: false },
};

export const viewport: Viewport = { themeColor: '#0f6b5c' };

export default async function RootLayout({ children }: Readonly<{ children: ReactNode }>) {
  // Every page is made for one request: it holds that person's data, and scripts marked for that answer only.
  await connection();
  return (
    <html lang="en">
      <body>{children}</body>
    </html>
  );
}
