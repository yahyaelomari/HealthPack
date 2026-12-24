import Link from 'next/link';
import button from './button.module.css';
import styles from './tabs.module.css';

/** A few pages, or states of a list, next to each other. */
export function Tabs({
  label,
  tabs,
  current,
}: Readonly<{ label: string; tabs: { href: string; label: string }[]; current: string }>) {
  return (
    <nav className={styles.tabs} aria-label={label}>
      {tabs.map((tab) => (
        <Link
          key={tab.href}
          className={button.quiet}
          href={tab.href}
          aria-current={tab.href === current ? 'page' : undefined}
        >
          {tab.label}
        </Link>
      ))}
    </nav>
  );
}

const SETTINGS = [
  { href: '/messages', label: 'Messages' },
  { href: '/privacy', label: 'Privacy' },
];

export function SettingsTabs({ current }: Readonly<{ current: '/messages' | '/privacy' }>) {
  return <Tabs label="Settings" tabs={SETTINGS} current={current} />;
}
