// @vitest-environment jsdom
import { render as renderBare } from '@testing-library/react';
import { expect, it } from 'vitest';
import { Speaker } from '@/words/speaker';
import { render, screen, within } from '../../test/react';
import { LanguageSwitch } from './language-switch';

it('names each language in its own words and marks the one of the page', () => {
  render(<LanguageSwitch />);

  const buttons = within(screen.getByRole('form', { name: 'Language' })).getAllByRole('button');
  expect(buttons.map((button) => [button.textContent, button.lang, button.getAttribute('aria-pressed')])).toEqual([
    ['العربية', 'ar', 'false'],
    ['Français', 'fr', 'false'],
    ['English', 'en', 'true'],
  ]);
});

it('is a form, so that it works before the page has its scripts', () => {
  renderBare(
    <Speaker language="ar">
      <LanguageSwitch menu />
    </Speaker>,
  );

  const button = screen.getByRole('button', { name: 'Français', hidden: true });
  expect(button).toHaveAttribute('name', 'language');
  expect(button).toHaveValue('fr');
  expect(button.closest('form')).toHaveAttribute('action', '/language');
  expect(button.closest('details')?.querySelector('summary')).toHaveAccessibleName('اللغة: العربية');
});
