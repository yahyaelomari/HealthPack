import type { IconName } from '@/components/icon';
import type { Tone } from '@/components/star';

export interface VisitorLogin {
  username: string;
  /** Its name among the words of the start page. */
  is: 'doctor' | 'patient' | 'pharmacist' | 'admin';
  icon: IconName;
  tone: Tone;
}

/** The logins that infra/production/demo.sh makes. They are public on purpose: only a demo has them. */
export const VISITOR_LOGINS: readonly VisitorLogin[] = [
  { username: 'dr.doe', is: 'doctor', icon: 'stethoscope', tone: 'white' },
  { username: 'pat.jones', is: 'patient', icon: 'heart', tone: 'cobalt' },
  { username: 'sam.lee', is: 'pharmacist', icon: 'pill', tone: 'saffron' },
];

/** The preview has one more: there an administrator can't break anything for the others. */
export const PREVIEW_LOGINS: readonly VisitorLogin[] = [
  ...VISITOR_LOGINS,
  { username: 'alex.kim', is: 'admin', icon: 'shield', tone: 'ink' },
];

export const VISITOR_PASSWORD = 'healthpack-demo';

export const visitorLogin = (username: string | null): string | undefined =>
  VISITOR_LOGINS.find((login) => login.username === username)?.username;
