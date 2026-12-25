import styles from './icon.module.css';

/** Drawn on 24 by 24, as lines. */
const SHAPES = {
  alert: 'M12 4 2.5 20h19zM12 10v4.5M12 17.2v.3',
  assistant: 'M4 4h16v12H10l-5 4v-4H4zM10 8.5a2 2 0 1 1 2.6 2c-.4.2-.6.5-.6 1M12 13.3v.2',
  attention: 'M12 3.5v10.5M12 20v.3',
  back: 'M19 12H5M11 6l-6 6 6 6',
  bell: 'M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15zM10 21h4',
  book: 'M4 5c3-1 6-1 8 1 2-2 5-2 8-1v14c-3-1-6-1-8 1-2-2-5-2-8-1zM12 6v14',
  calendar: 'M4 6h16v14H4zM4 10h16M8 3v5M16 3v5',
  card: 'M3 6h18v12H3zM3 10h18M7 15h4',
  chat: 'M4 5h16v11H10l-5 4v-4H4z',
  check: 'm5 12.5 5 5 9-11',
  clock: 'M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0M12 7v5l3.5 2',
  cross: 'M7 7l10 10M17 7 7 17',
  document: 'M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6',
  door: 'M6 21V3h12v18M3 21h18M14.5 12v.3',
  download: 'M12 4v11M7 11l5 5 5-5M5 20h14',
  flask: 'M9 3h6M10 3v6L4.5 19a1.5 1.5 0 0 0 1.4 2h12.2a1.5 1.5 0 0 0 1.4-2L14 9V3M7.5 15h9',
  forward: 'M5 12h14M13 6l6 6-6 6',
  gear: 'M8.8 12a3.2 3.2 0 1 0 6.4 0a3.2 3.2 0 1 0 -6.4 0M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.2 2.2M16.2 16.2l2.2 2.2M18.4 5.6l-2.2 2.2M7.8 16.2l-2.2 2.2',
  globe: 'M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0M3 12h18M12 3c3.5 3 3.5 15 0 18M12 3c-3.5 3-3.5 15 0 18',
  heart: 'M12 20C5 15 3 11.5 3 8.5A4.5 4.5 0 0 1 12 7a4.5 4.5 0 0 1 9 1.5c0 3-2 6.5-9 11.5z',
  home: 'M4 11 12 4l8 7M6 10v10h12V10M10 20v-5h4v5',
  key: 'M3.5 15a4.5 4.5 0 1 0 9 0a4.5 4.5 0 1 0 -9 0M11.5 12 20 3.5M16 7.5l3 3M18.5 5l1.5 1.5',
  lock: 'M6 11h12v9H6zM8 11V8a4 4 0 0 1 8 0v3',
  mail: 'M3 6h18v12H3zM3 7l9 7 9-7',
  moon: 'M20 14A8 8 0 1 1 10 4a6.5 6.5 0 0 0 10 10z',
  pencil: 'M4 20l1-4L16 5l3 3L8 19zM14 7l3 3',
  people: 'M5.5 8a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0M2.5 20c.6-4 3-6 6.5-6s5.9 2 6.5 6M16 5a3.5 3.5 0 0 1 0 6.5M18 14.5c2 .8 3.2 2.6 3.5 5.5',
  pill: 'M4.93 13.41 13.41 4.93a4 4 0 0 1 5.66 5.66l-8.48 8.48a4 4 0 0 1-5.66-5.66zM9.17 9.17l5.66 5.66',
  plus: 'M12 5v14M5 12h14',
  question: 'M9 9a3 3 0 1 1 4 3c-1 .5-1 1-1 2M12 17.5v.3',
  search: 'M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0M16 16l5 5',
  send: 'M4 12 20 4l-6 16-3-7z',
  shield: 'M12 3 4.5 6v5.5c0 4.5 3 7.8 7.5 9.5 4.5-1.7 7.5-5 7.5-9.5V6zM8.5 12l2.5 2.5 4.5-5',
  stethoscope: 'M6 3H4v6a5 5 0 0 0 10 0V3h-2M9 14v2a5 5 0 0 0 10 0v-2M16.7 11.5a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0',
  video: 'M3 7h12v10H3zM15 11l6-3v8l-6-3z',
};

export type IconName = keyof typeof SHAPES;

/** These point somewhere, and in Arabic that is the other way. */
const POINTING: ReadonlySet<IconName> = new Set(['back', 'forward', 'send']);

/** A line drawing next to words. It says nothing by itself, so nobody has to hear about it. */
export function Icon({ name, size = 20 }: Readonly<{ name: IconName; size?: number }>) {
  return (
    <svg className={styles.icon} width={size} height={size} viewBox="0 0 24 24" aria-hidden="true">
      <IconShape name={name} />
    </svg>
  );
}

/** The lines alone, for inside another drawing. */
export function IconShape({ name }: Readonly<{ name: IconName }>) {
  return <path className={POINTING.has(name) ? `${styles.lines} ${styles.pointing}` : styles.lines} d={SHAPES[name]} />;
}
