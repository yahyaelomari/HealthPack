'use client';

import { useTranslations } from 'use-intl';
import { PatientSearch } from '../patient-search';
import { WriteTo } from './chat-buttons';

export function FindSomeone() {
  const t = useTranslations('chat.new');
  return (
    <PatientSearch
      actionFor={({ id, fullName }, born) => (
        <WriteTo
          whom={{ patientId: id }}
          label={t('write')}
          about={t('writeToBorn', { name: fullName, born })}
          look="main"
        />
      )}
    />
  );
}
