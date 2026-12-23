'use client';

import button from '@/components/button.module.css';
import { Notice } from '@/components/notice';

/** For bugs. What a service refuses is shown in its place on the page, not here. */
export default function UnexpectedError({ error, retry }: Readonly<{ error: Error & { digest?: string }; retry: () => void }>) {
  return (
    <Notice title="This page could not be shown">
      <p>Something went wrong on our side. Trying again often helps.</p>
      {error.digest && (
        <p>
          Reference for the help desk: <code>{error.digest}</code>
        </p>
      )}
      <p>
        <button className={button.main} type="button" onClick={retry}>
          Try again
        </button>
      </p>
    </Notice>
  );
}
