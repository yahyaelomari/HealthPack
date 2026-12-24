import { useSyncExternalStore } from 'react';

const never = () => () => {};

/**
 * False until the scripts of the page have started. A form with `onSubmit` needs it to keep its button off until then:
 * the browser would send the form by itself, which loses it and puts every value in the address, health data included.
 */
export const useLoaded = () =>
  useSyncExternalStore(
    never,
    () => true,
    () => false,
  );
