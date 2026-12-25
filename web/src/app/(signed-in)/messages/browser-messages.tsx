'use client';

import { useEffect, useState, useTransition } from 'react';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import { Card } from '@/components/card';
import { ProblemNote } from '@/components/problem-note';
import type { Problem } from '@/lib/answer';
import { type BrowserAddress, forgetBrowser, pushKey, rememberBrowser } from './actions';

type State = 'looking' | 'impossible' | 'blocked' | 'off' | 'on';

/** Messages in this one browser. Each browser is asked for itself, so this isn't part of the form. */
export function BrowserMessages() {
  const t = useTranslations('patient.messages.device');
  const problems = useTranslations('problems');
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
      setProblem(await work().catch(() => ({ status: 0, detail: problems('browserRefused'), correlationId: null })));
      setState(await currentState());
    });
  }

  return (
    <Card title={t('title')}>
      <p>{t(state)}</p>
      {state === 'off' && (
        <div>
          <button className={button.quiet} type="button" disabled={busy} onClick={() => run(turnOn)}>
            {t('show')}
          </button>
        </div>
      )}
      {state === 'on' && (
        <div>
          <button className={button.quiet} type="button" disabled={busy} onClick={() => run(turnOff)}>
            {t('stop')}
          </button>
        </div>
      )}
      {problem && <ProblemNote problem={problem} />}
    </Card>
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
