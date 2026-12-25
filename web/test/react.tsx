import { render as renderBare, type RenderResult } from '@testing-library/react';
import { cloneElement, Fragment, isValidElement, type ReactElement, type ReactNode } from 'react';
import { Speaker } from '@/words/speaker';

export * from '@testing-library/react';

/** Like Testing Library's own, for components that speak English here. */
export function render(ui: ReactNode): RenderResult {
  return renderBare(ui, { wrapper: ({ children }) => <Speaker language="en">{children}</Speaker> });
}

/**
 * Renders a page, or a component that runs on the server. Testing Library can't wait for async components, so each of
 * them is called first and what it gives back takes its place. So is one with a function as its child, which may make more
 * of them.
 */
export async function renderPage(page: ReactNode | Promise<ReactNode>): Promise<RenderResult> {
  return render(await ready(await page));
}

async function ready(node: ReactNode): Promise<ReactNode> {
  if (Array.isArray(node)) {
    return Promise.all(node.map((one: ReactNode) => ready(one)));
  }
  if (!isValidElement<Record<string, ReactNode>>(node)) {
    return node;
  }
  const props = Object.fromEntries(
    await Promise.all(
      Object.entries(node.props).map(async ([name, value]) => [name, holdsElements(value) ? await ready(value) : value]),
    ),
  ) as Record<string, ReactNode>;
  if (typeof node.type === 'function' && (node.type.constructor.name === 'AsyncFunction' || typeof props.children === 'function')) {
    const component = node.type as (props: object) => ReactNode | Promise<ReactNode>;
    const made = await ready(await component(props));
    return node.key === null ? made : <Fragment key={node.key}>{made}</Fragment>;
  }
  const { children, ...others } = props;
  const element = node as ReactElement;
  return Array.isArray(children) ? cloneElement(element, others, ...(children as ReactNode[])) : cloneElement(element, props);
}

const holdsElements = (value: unknown): value is ReactNode =>
  Array.isArray(value) ? value.some(holdsElements) : isValidElement(value);
