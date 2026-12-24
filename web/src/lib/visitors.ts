export interface VisitorLogin {
  username: string;
  title: string;
  about: string;
}

/** The logins that infra/production/demo.sh makes. They are public on purpose: only a demo has them. */
export const VISITOR_LOGINS: readonly VisitorLogin[] = [
  {
    username: 'dr.doe',
    title: 'The doctor',
    about: 'See today’s appointments, write a visit, order tests and prescribe.',
  },
  {
    username: 'pat.jones',
    title: 'The patient',
    about: 'Book an appointment, and read a year of visits, lab results and prescriptions.',
  },
  {
    username: 'sam.lee',
    title: 'The pharmacist',
    about: 'Find a patient’s prescriptions and hand out what is due.',
  },
];

/** The preview has one more: there an administrator can't break anything for the others. */
export const PREVIEW_LOGINS: readonly VisitorLogin[] = [
  ...VISITOR_LOGINS,
  {
    username: 'alex.kim',
    title: 'The administrator',
    about: 'Register people, check and issue invoices, and see who changed what.',
  },
];

export const VISITOR_PASSWORD = 'healthpack-demo';

export const visitorLogin = (username: string | null): string | undefined =>
  VISITOR_LOGINS.find((login) => login.username === username)?.username;
