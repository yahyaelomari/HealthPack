import type { NextConfig } from 'next';

const config: NextConfig = {
  // The container image holds only what the server needs.
  output: 'standalone',
  poweredByHeader: false,
  // next dev would write an AGENTS.md here. The rules of this project are in its root, and npm run check looks for
  // versions with known vulnerabilities.
  agentRules: false,
  experimental: { agentUpgrade: false },
  // Forms post patient data: never log their contents.
  logging: { serverFunctions: false },
  headers: async () => [
    {
      source: '/:path*',
      headers: [
        { key: 'X-Content-Type-Options', value: 'nosniff' },
        { key: 'X-Frame-Options', value: 'DENY' },
        { key: 'Referrer-Policy', value: 'same-origin' },
        { key: 'Permissions-Policy', value: 'camera=(), microphone=(), geolocation=()' },
      ],
    },
  ],
};

export default config;
