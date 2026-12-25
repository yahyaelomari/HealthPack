import type { MetadataRoute } from 'next';

/** Lets a phone put the app on its home screen, which an iPhone needs before it shows messages. */
export default function manifest(): MetadataRoute.Manifest {
  return {
    name: 'HealthPack',
    short_name: 'HealthPack',
    description: 'Book and follow your appointments at the clinic.',
    start_url: '/',
    display: 'standalone',
    background_color: '#eef4f1',
    theme_color: '#0b5d48',
    icons: [
      { src: '/icons/icon-192.png', sizes: '192x192', type: 'image/png' },
      { src: '/icons/icon-512.png', sizes: '512x512', type: 'image/png' },
      { src: '/icons/icon-512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
    ],
  };
}
