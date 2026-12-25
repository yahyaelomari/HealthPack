import button from '@/components/button.module.css';
import { Notice } from '@/components/notice';
import { titled, words } from '@/lib/words';

export const generateMetadata = () => titled('loginProblem');

const KNOWN = ['unavailable', 'expired'] as const;

export default async function LoginProblem({ searchParams }: PageProps<'/login/problem'>) {
  const { why } = await searchParams;
  const reason = KNOWN.find((known) => known === why) ?? 'refused';
  const t = await words('start.login');
  return (
    <Notice title={t(`${reason}.title`)} picture="late">
      <p>{t(`${reason}.text`)}</p>
      {/* A plain link: the login leaves this app, which Next.js can't do within a page. */}
      <a className={`${button.main} ${button.big}`} href="/login">
        {t('again')}
      </a>
    </Notice>
  );
}
