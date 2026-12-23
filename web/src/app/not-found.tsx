import Link from 'next/link';
import { Notice } from '@/components/notice';

export default function NotFound() {
  return (
    <Notice title="There is no such page">
      <p>
        The address may be old, or have a typing mistake. <Link href="/">Go to the start page</Link>
      </p>
    </Notice>
  );
}
