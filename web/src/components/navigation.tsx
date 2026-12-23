'use client';

import Link from 'next/link';
import { usePathname } from 'next/navigation';
import type { Role } from '@/lib/me';
import styles from './navigation.module.css';

const PAGES: { href: string; label: string; role: Role }[] = [
  { href: '/', label: 'Home', role: 'PATIENT' },
  { href: '/book', label: 'Book', role: 'PATIENT' },
  { href: '/appointments', label: 'Appointments', role: 'PATIENT' },
  { href: '/documents', label: 'Documents', role: 'PATIENT' },
  { href: '/messages', label: 'Messages', role: 'PATIENT' },
  { href: '/', label: 'Today', role: 'PRACTITIONER' },
  { href: '/', label: 'Patients', role: 'ADMIN' },
];

/** Shows what a role has pages for. It hides nothing that matters: the services check every request. */
export function Navigation({ roles }: Readonly<{ roles: Role[] }>) {
  const path = usePathname();
  const pages = PAGES.filter((page) => roles.includes(page.role));
  return (
    <nav aria-label="Main">
      <ul className={styles.list}>
        {pages.map(({ href, label }) => (
          <li key={label}>
            <Link href={href} aria-current={isOpen(path, href) ? 'page' : undefined}>
              {label}
            </Link>
          </li>
        ))}
      </ul>
    </nav>
  );
}

function isOpen(path: string, href: string): boolean {
  return href === '/' ? path === '/' : path === href || path.startsWith(`${href}/`);
}
