import type { components as Clinical } from '@/api/clinical';
import type { components as Lab } from '@/api/lab';

type VisitType = Clinical['schemas']['EncounterResponse']['type'];
type VisitStatus = Clinical['schemas']['EncounterResponse']['status'];
type ConditionStatus = Clinical['schemas']['ConditionResponse']['clinicalStatus'];
type Priority = Lab['schemas']['LabOrderResponse']['priority'];

export const VISIT_TYPES: Record<VisitType, string> = {
  AMBULATORY: 'At the clinic',
  VIRTUAL: 'By video or phone',
  EMERGENCY: 'Emergency',
  INPATIENT: 'Stay in hospital',
};

export const VISIT_STATUS: Record<VisitStatus, string> = {
  IN_PROGRESS: 'Going on now',
  FINISHED: 'Finished',
  CANCELLED: 'Cancelled',
};

export const CONDITION_STATUS: Record<ConditionStatus, string> = {
  ACTIVE: 'Active',
  REMISSION: 'In remission',
  RESOLVED: 'Over',
};

export const PRIORITIES: Record<Priority, string> = {
  ROUTINE: 'Routine',
  URGENT: 'Urgent, today',
  STAT: 'At once',
};
