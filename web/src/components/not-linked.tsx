import type { Role } from '@/lib/me';

/** Instead of a patient's page, for a login that doesn't stand for a patient. */
export function NotLinked({ roles }: Readonly<{ roles: Role[] }>) {
  if (!roles.includes('PATIENT')) {
    return (
      <>
        <h1>This page is for patients</h1>
        <p>Your login doesn’t belong to a patient, so there is nothing to show here.</p>
      </>
    );
  }
  return (
    <>
      <h1>Your login is not connected yet</h1>
      <p>
        You are logged in, but the clinic still has to connect this login to your patient record. Please ask the
        reception to do it. After that, open this page again.
      </p>
    </>
  );
}
