'use client';

import Link from 'next/link';
import { usePathname } from 'next/navigation';
import { useEffect, useRef } from 'react';
import { useTranslations } from 'use-intl';
import type { Role } from '@/lib/me';
import type { Words } from '@/words/words';
import { Icon, type IconName } from './icon';
import styles from './navigation.module.css';

interface Entry {
  href: string;
  name: keyof Words['menu'];
  icon: IconName;
  role: Role;
  /** Other pages that belong to this entry. */
  also?: string[];
}

const PAGES: Entry[] = [
  { href: '/home', name: 'home', icon: 'home', role: 'PATIENT' },
  { href: '/appointments', name: 'appointments', icon: 'calendar', role: 'PATIENT', also: ['/book'] },
  { href: '/record', name: 'record', icon: 'heart', role: 'PATIENT', also: ['/results', '/prescriptions', '/documents'] },
  { href: '/chat', name: 'chat', icon: 'chat', role: 'PATIENT' },
  { href: '/invoices', name: 'invoices', icon: 'card', role: 'PATIENT' },
  { href: '/messages', name: 'settings', icon: 'gear', role: 'PATIENT', also: ['/privacy'] },
  { href: '/today', name: 'today', icon: 'calendar', role: 'PRACTITIONER', also: ['/visits'] },
  { href: '/records', name: 'patients', icon: 'people', role: 'PRACTITIONER' },
  { href: '/laboratory', name: 'laboratory', icon: 'flask', role: 'PRACTITIONER' },
  { href: '/chat', name: 'chat', icon: 'chat', role: 'PRACTITIONER' },
  { href: '/counter', name: 'counter', icon: 'pill', role: 'PHARMACIST' },
  { href: '/patients', name: 'patients', icon: 'people', role: 'ADMIN' },
  { href: '/practitioners', name: 'practitioners', icon: 'stethoscope', role: 'ADMIN' },
  { href: '/billing', name: 'billing', icon: 'card', role: 'ADMIN' },
  { href: '/sent', name: 'sent', icon: 'mail', role: 'ADMIN' },
  { href: '/audit', name: 'audit', icon: 'shield', role: 'ADMIN' },
];

/** More entries than this get a row of their own, on all but the widest screens. */
const FEW = 4;

/** Shows what a role has pages for. It hides nothing that matters: the services check every request. */
export function Navigation({ roles }: Readonly<{ roles: Role[] }>) {
  const t = useTranslations('menu');
  const path = usePathname();
  const here = useRef<HTMLAnchorElement>(null);
  const mine = PAGES.filter((page) => roles.includes(page.role));
  // Somebody who works here and is a patient too has one chat, not two
  const pages = mine.filter(({ href }, at) => mine.findIndex((page) => page.href === href) === at);
  const current = pages.find(({ href, also = [] }) => [href, ...also].some((page) => isOpen(path, page)));

  // On a phone the entries are one long row
  useEffect(() => {
    // In braces: newer browsers answer with a promise, which an effect must not return
    here.current?.scrollIntoView?.({ block: 'nearest', inline: 'center' });
  }, [current]);

  return (
    <nav className={styles.menu} aria-label={t('label')} data-many={pages.length > FEW}>
      <ul>
        {pages.map((page) => (
          <li key={page.href}>
            <Link
              ref={page === current ? here : undefined}
              href={page.href}
              aria-current={page === current ? 'page' : undefined}
            >
              <Icon name={page.icon} />
              {t(page.name)}
            </Link>
          </li>
        ))}
      </ul>
    </nav>
  );
}

function isOpen(path: string, href: string): boolean {
  return path === href || path.startsWith(`${href}/`);
}
