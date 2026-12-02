import { createRequire } from 'node:module';
import { resolve } from 'node:path';

const projectUrl = process.env.FLOW_PROJECT_URL || '';
const require = createRequire(resolve(process.cwd(), 'package.json'));
let browser;
let finalUrl = '';
let dialogClosed = false;

try {
  if (!projectUrl) throw new Error('FLOW_PROJECT_URL is empty');
  const { chromium } = require('playwright-core');
  browser = await chromium.connectOverCDP('http://127.0.0.1:9333');
  const context = browser.contexts()[0];
  if (!context) throw new Error('Chrome has no browser context');
  let page = context.pages().find(p => p.url().includes('flow.google.com'));
  if (!page) page = await context.newPage();
  if (!page.url().startsWith('https://flow.google.com/project/')) await page.goto(projectUrl, { waitUntil: 'domcontentloaded' });

  for (let round = 0; round < 8; round++) {
    const marker = page.getByText('View all changelogs', { exact: false }).first();
    if (!(await marker.isVisible().catch(() => false))) break;
    const dialog = page.locator('[role="dialog"]').filter({ hasText: 'View all changelogs' }).first();
    const scope = await dialog.count() ? dialog : page.locator('body');
    const started = scope.getByRole('button', { name: /get started/i }).first();
    if (await started.isVisible().catch(() => false) && await started.isEnabled().catch(() => false)) {
      await started.click();
    } else {
      const buttons = scope.getByRole('button');
      const count = await buttons.count();
      if (!count) break;
      let arrow = null;
      for (let i = 0; i < count; i++) {
        const button = buttons.nth(i);
        const label = `${await button.getAttribute('aria-label') || ''} ${await button.getAttribute('title') || ''}`;
        if (/next|arrow/i.test(label) && await button.isEnabled().catch(() => false)) { arrow = button; break; }
      }
      if (!arrow) arrow = buttons.nth(count - 1);
      if (!(await arrow.isEnabled().catch(() => false))) break;
      await arrow.click();
    }
    await page.waitForTimeout(250);
  }
  const marker = page.getByText('View all changelogs', { exact: false }).first();
  dialogClosed = !(await marker.isVisible().catch(() => false));
  await page.keyboard.press('Escape');
  finalUrl = page.url();
  console.log(JSON.stringify({ ok: finalUrl.startsWith('https://flow.google.com/project/'), url: finalUrl, dialog_closed: dialogClosed }));
  process.exitCode = finalUrl.startsWith('https://flow.google.com/project/') ? 0 : 1;
} catch (error) {
  console.log(JSON.stringify({ ok: false, url: finalUrl, dialog_closed: dialogClosed }));
  process.exitCode = 1;
} finally {
  // Exit without browser.close(): on a CDP connection that can close the Flow window itself.
  process.exit(process.exitCode ?? 0);
}
