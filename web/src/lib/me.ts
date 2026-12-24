import 'server-only';
import { cache } from 'react';
import type { Answer } from './answer';
import { answerTo, identity } from './gateway';

export type Role = 'PATIENT' | 'PRACTITIONER' | 'PHARMACIST' | 'ADMIN';

export interface Me {
  /** The ID of the login. */
  subject: string;
  username: string;
  roles: Role[];
  patientId: string | null;
  practitionerId: string | null;
}

/** Who is logged in, asked for once per page. The services decide by themselves what each role may do. */
export const me = cache(async (): Promise<Answer<Me>> => {
  const answer = await answerTo(identity().GET('/api/v1/identity/me'));
  if (!answer.ok) {
    return answer;
  }
  const { subject, username, roles, patientId, practitionerId } = answer.data;
  return {
    ok: true,
    data: {
      subject,
      username,
      roles: roles as Role[],
      patientId,
      practitionerId,
    },
  };
});
