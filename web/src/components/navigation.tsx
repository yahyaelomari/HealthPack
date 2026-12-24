'use client';

import Link from 'next/link';
import { usePathname } from 'next/navigation';
import { useId, useState } from 'react';
import type { Role } from '@/lib/me';
import styles from './navigation.module.css';

interface Entry {
  href: string;
  label: string;
  role: Role;
  /** Other pages that belong to this entry. */
  also?: string;
}

const PAGES: Entry[] = [
  { href: '/home', label: 'Home', role: 'PATIENT' },
  { href: '/book', label: 'Book', role: 'PATIENT' },
  { href: '/appointments', label: 'Appointments', role: 'PATIENT' },
  { href: '/record', label: 'Record', role: 'PATIENT' },
  { href: '/results', label: 'Lab results', role: 'PATIENT' },
  { href: '/prescriptions', label: 'Prescriptions', role: 'PATIENT' },
  { href: '/documents', label: 'Documents', role: 'PATIENT' },
  { href: '/chat', label: 'Chat', role: 'PATIENT' },
  { href: '/invoices', label: 'Invoices', role: 'PATIENT' },
  { href: '/messages', label: 'Settings', role: 'PATIENT', also: '/privacy' },
  { href: '/today', label: 'Today', role: 'PRACTITIONER', also: '/visits' },
  { href: '/records', label: 'Patients', role: 'PRACTITIONER' },
  { href: '/chat', label: 'Chat', role: 'PRACTITIONER' },
  { href: '/counter', label: 'Hand out', role: 'PHARMACIST' },
  { href: '/patients', label: 'Patients', role: 'ADMIN' },
  { href: '/practitioners', label: 'Practitioners', role: 'ADMIN' },
  { href: '/billing', label: 'Billing', role: 'ADMIN' },
  { href: '/audit', label: 'Audit log', role: 'ADMIN' },
];

/** More entries than this get a row of their own, and a phone shows them behind a button. */
const FEW = 4;

/** Shows what a role has pages for. It hides nothing that matters: the services check every request. */
export function Navigation({ roles }: Readonly<{ roles: Role[] }>) {
  const path = usePathname();
  const list = useId();
  const [open, setOpen] = useState(false);
  const mine = PAGES.filter((page) => roles.includes(page.role));
  // Somebody who works here and is a patient too has one chat, not two
  const pages = mine.filter(({ href }, at) => mine.findIndex((page) => page.href === href) === at);
  const current = pages.find(({ href, also }) => isOpen(path, href) || (also !== undefined && isOpen(path, also)));
  return (
    <nav className={pages.length > FEW ? styles.many : styles.few} aria-label="Main">
      <button
        className={styles.menu}
        type="button"
        aria-expanded={open}
        aria-controls={list}
        onClick={() => setOpen(!open)}
      >
        Menu
      </button>
      <ul id={list} className={styles.list} data-open={open}>
        {pages.map((page) => (
          <li key={page.href}>
            <Link href={page.href} aria-current={page === current ? 'page' : undefined} onClick={() => setOpen(false)}>
              {page.label}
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
