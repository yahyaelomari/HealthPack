/** What a visitor's browser remembers who chose a language. Whoever never chose reads Arabic. */
export function reading(language: 'ar' | 'fr' | 'en', site: string) {
  const { hostname, protocol } = new URL(site);
  const cookie = {
    name: 'healthpack-language',
    value: language,
    domain: hostname,
    path: '/',
    expires: -1,
    httpOnly: false,
    secure: protocol === 'https:',
    sameSite: 'Lax' as const,
  };
  return { cookies: [cookie], origins: [] };
}
