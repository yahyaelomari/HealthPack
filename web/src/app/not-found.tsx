import Link from 'next/link';
import button from '@/components/button.module.css';
import { Notice } from '@/components/notice';
import { words } from '@/lib/words';

export default async function NotFound() {
  const t = await words('start.notFound');
  return (
    <Notice title={t('title')}>
      <p>{t('text')}</p>
      <Link className={`${button.main} ${button.big}`} href="/">
        {t('home')}
      </Link>
    </Notice>
  );
}
