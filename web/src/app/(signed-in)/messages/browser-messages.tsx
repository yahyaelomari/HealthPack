'use client';

import { useEffect, useState, useTransition } from 'react';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import type { Problem } from '@/lib/answer';
import { type BrowserAddress, forgetBrowser, pushKey, rememberBrowser } from './actions';
import styles from './messages.module.css';

type State = 'looking' | 'impossible' | 'blocked' | 'off' | 'on';

const TEXT: Record<State, string> = {
  looking: 'Checking this browser…',
  impossible: 'This browser can’t show them. On an iPhone, first add HealthPack to the home screen and open it from there.',
  blocked: 'You have blocked messages from HealthPack in this browser. You can allow them again in its settings.',
  off: 'A short note on this device when something changes. It never says what your appointment is about.',
  on: 'This browser shows you a short note when something changes.',
};

const BROWSER_REFUSED: Problem = {
  status: 0,
  detail: 'This browser did not agree to show messages. Please try again.',
  correlationId: null,
};

/** Messages in this one browser. Each browser is asked for itself, so this isn't part of the form. */
export function BrowserMessages() {
  const [state, setState] = useState<State>('looking');
  const [problem, setProblem] = useState<Problem | null>(null);
  const [busy, startWork] = useTransition();

  useEffect(() => {
    let shown = true;
    currentState()
      .catch((): State => 'impossible')
      .then((found) => {
        if (shown) {
          setState(found);
        }
      });
    return () => {
      shown = false;
    };
  }, []);

  function run(work: () => Promise<Problem | null>) {
    setProblem(null);
    startWork(async () => {
      setProblem(await work().catch(() => BROWSER_REFUSED));
      setState(await currentState());
    });
  }

  return (
    <section className={styles.browser}>
      <h2>On this device</h2>
      <p>{TEXT[state]}</p>
      {state === 'off' && (
        <button className={button.quiet} type="button" disabled={busy} onClick={() => run(turnOn)}>
          Show messages here
        </button>
      )}
      {state === 'on' && (
        <button className={button.quiet} type="button" disabled={busy} onClick={() => run(turnOff)}>
          Stop messages here
        </button>
      )}
      {problem && <ProblemNote problem={problem} />}
    </section>
  );
}

async function currentState(): Promise<State> {
  if (!('serviceWorker' in navigator) || !('PushManager' in globalThis) || !('Notification' in globalThis)) {
    return 'impossible';
  }
  if (Notification.permission === 'denied') {
    return 'blocked';
  }
  const worker = await navigator.serviceWorker.register('/service-worker.js');
  return (await worker.pushManager.getSubscription()) ? 'on' : 'off';
}

async function turnOn(): Promise<Problem | null> {
  // Asked first: some browsers only allow the question right after a click.
  if ((await Notification.requestPermission()) !== 'granted') {
    return null; // the text now says that it is blocked, or the button is still there
  }
  const key = await pushKey();
  if (!key.ok) {
    return key.problem;
  }
  const worker = await navigator.serviceWorker.ready;
  const subscription = await worker.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: key.data });
  const id = await rememberBrowser(addressOf(subscription));
  if (!id.ok) {
    // Otherwise the browser says "on" while the clinic doesn't know it.
    await subscription.unsubscribe();
    return id.problem;
  }
  return null;
}

async function turnOff(): Promise<Problem | null> {
  const worker = await navigator.serviceWorker.ready;
  const subscription = await worker.pushManager.getSubscription();
  if (!subscription) {
    return null;
  }
  const problem = await forgetBrowser(addressOf(subscription));
  // The browser stops either way. An address that stopped working is dropped by the service later.
  await subscription.unsubscribe();
  return problem;
}

function addressOf(subscription: PushSubscription): BrowserAddress {
  const { endpoint, keys } = subscription.toJSON();
  return { endpoint: endpoint ?? '', keys: { p256dh: keys?.p256dh ?? '', auth: keys?.auth ?? '' } };
}
