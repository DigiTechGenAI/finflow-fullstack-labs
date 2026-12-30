import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { PAGES, gotoReady } from './pages.js';

// WCAG 2.0, 2.1 and 2.2, levels A and AA, plus axe's best-practice rules.
const TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa', 'best-practice'];

for (const file of PAGES) {
  test(`${file} has no automatically detectable accessibility violations`, async ({ page }) => {
    await gotoReady(page, file);

    const results = await new AxeBuilder({ page }).withTags(TAGS).analyze();

    // Report rule ids and the elements they hit, so a failure says what to fix.
    const violations = results.violations.map(
      (v) => `${v.id} (${v.impact}): ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`);
    expect(violations).toEqual([]);
  });
}
