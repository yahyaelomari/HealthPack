'use client';

import { PatientSearch } from '../patient-search';
import { WriteTo } from './chat-buttons';

export function FindSomeone() {
  return (
    <PatientSearch
      actionFor={({ id, fullName, birthDate }) => (
        <WriteTo whom={{ patientId: id }} label="Write" about={`Write to ${fullName}, born ${birthDate}`} />
      )}
    />
  );
}
