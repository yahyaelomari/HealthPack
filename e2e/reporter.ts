import type { FullResult, Reporter, TestCase, TestError, TestResult, TestStep } from '@playwright/test/reporter';

const LINES_OF_AN_ERROR = 12;

/** One line for each flow. For one that failed also where, why, and the folder with its pictures. */
export default class OneLineEach implements Reporter {
  private flows = 0;

  onTestEnd(test: TestCase, { status, duration, steps, errors, attachments }: TestResult): void {
    this.flows++;
    const took = `(${Math.round(duration / 1000)} s)`;
    if (status === 'passed') {
      console.log(`  ok    ${test.title} ${took}`);
      return;
    }
    console.log(`  FAIL  ${test.title} ${took}`);
    const at = failedStep(steps);
    if (at) {
      console.log(`        while: ${at}`);
    }
    errors.forEach((error) => console.log(shortened(error)));
    attachments.forEach(({ path }) => path && console.log(`        ${path.replace(/^\/results\//, '.factory/e2e/')}`));
  }

  /** What went wrong outside of a flow, such as a file with a typing error. */
  onError(error: TestError): void {
    console.log(shortened(error));
  }

  onEnd({ status, duration }: FullResult): void {
    console.log(`  ${this.flows} flows in ${Math.round(duration / 1000)} s: ${status}`);
  }

  printsToStdio(): boolean {
    return true;
  }
}

/** The innermost step with words of ours. */
function failedStep(steps: TestStep[]): string | null {
  const failed = steps.find(({ category, error }) => category === 'test.step' && error);
  return failed ? (failedStep(failed.steps) ?? failed.title) : null;
}

function shortened({ message, value, location }: TestError): string {
  const text = (message ?? value ?? 'no reason given').replace(/\u001b\[\d+m/g, '');
  const lines = text.split('\n').filter((line) => line.trim() !== '');
  const where = location ? [`at ${location.file.replace(/^.*\/e2e\//, 'e2e/')}:${location.line}`] : [];
  return [...lines.slice(0, LINES_OF_AN_ERROR), ...where].map((line) => `        ${line}`).join('\n');
}
