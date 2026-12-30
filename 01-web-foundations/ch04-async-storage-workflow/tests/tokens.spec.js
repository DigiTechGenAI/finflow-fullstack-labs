import { test, expect } from '@playwright/test';
import { gotoReady } from './pages.js';
import { readdirSync, readFileSync } from 'node:fs';
import path from 'node:path';
import { contrastRatio } from './contrast.js';

// A literal colour: hex, or a colour function. Named colours are not checked.
const LITERAL_COLOUR = /#[0-9a-f]{3,8}\b|\b(?:rgba?|hsla?|hwb|lab|lch|oklab|oklch)\(/i;

test('only tokens.css contains literal colours', async () => {
  const folder = path.resolve(test.info().project.metadata.folder);   // Chapter 3: pages are served over HTTP
  const offenders = [];
  for (const file of readdirSync(folder).filter((f) => f.endsWith('.css') && f !== 'tokens.css')) {
    readFileSync(path.join(folder, file), 'utf8').split('\n').forEach((line, i) => {
      if (LITERAL_COLOUR.test(line)) offenders.push(`${file}:${i + 1}: ${line.trim()}`);
    });
  }
  expect(offenders).toEqual([]);
});

// Every foreground/background pair the pages use, with the minimum WCAG ratio:
// 4.5:1 for text (1.4.3), 3:1 for borders, focus rings and other UI components (1.4.11).
const PAIRS = [
  ['--color-text', '--color-surface', 4.5],
  ['--color-text', '--color-surface-raised', 4.5],
  ['--color-text-muted', '--color-surface', 4.5],
  ['--color-action', '--color-surface', 4.5],
  ['--color-on-action', '--color-action', 4.5],
  ['--color-error', '--color-surface', 4.5],
  ['--color-border', '--color-surface', 3],
  ['--color-border', '--color-surface-raised', 3],
  ['--color-focus', '--color-surface', 3],
];

test('every token pair meets its contrast minimum in this colour scheme', async ({ page }) => {
  await gotoReady(page, 'index.html');
  const failures = [];
  for (const [fg, bg, minimum] of PAIRS) {
    const colours = await page.evaluate(([f, b]) => {
      const root = getComputedStyle(document.documentElement);
      const missing = [f, b].filter((token) => root.getPropertyValue(token).trim() === '');
      if (missing.length) return { missing };
      const probe = document.createElement('span');
      probe.style.color = `var(${f})`;
      probe.style.backgroundColor = `var(${b})`;
      document.body.append(probe);
      const style = getComputedStyle(probe);
      const result = { fg: style.color, bg: style.backgroundColor };
      probe.remove();
      return result;
    }, [fg, bg]);
    if (colours.missing) {
      failures.push(`${fg} on ${bg}: not defined (${colours.missing.join(', ')})`);
      continue;
    }
    const ratio = contrastRatio(colours.fg, colours.bg);
    if (!(ratio >= minimum)) failures.push(`${fg} on ${bg}: ${ratio.toFixed(2)} < ${minimum} (${colours.fg} / ${colours.bg})`);
  }
  expect(failures).toEqual([]);
});
