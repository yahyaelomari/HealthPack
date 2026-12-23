import type { CookieReader, CookieWriter } from '@/lib/session';

/** A browser's cookies: what is set can be read back, and a cookie set to end at once is gone. */
export class CookieJar implements CookieReader, CookieWriter {
  readonly values = new Map<string, string>();

  get(name: string) {
    const value = this.values.get(name);
    return value === undefined ? undefined : { value };
  }

  set(name: string, value: string, options: { maxAge?: number }) {
    if (options.maxAge === 0) {
      this.values.delete(name);
    } else {
      this.values.set(name, value);
    }
  }
}
