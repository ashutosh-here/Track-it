// Renders every screen in design/screens to design/png at 2x scale.
import { chromium } from 'playwright';
import { readdirSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';

const root = resolve(process.argv[2] ?? 'design');
const screens = join(root, 'screens');
const out = join(root, 'png');
const tall = { '13-Recurring.html': 940, '15-Wealth.html': 1230 };

const browser = await chromium.launch();
const page = await browser.newPage({ deviceScaleFactor: 2 });
for (const file of readdirSync(screens).filter((f) => f.endsWith('.html')).sort()) {
  await page.setViewportSize({ width: 390, height: tall[file] ?? 844 });
  await page.goto(pathToFileURL(join(screens, file)).href, { waitUntil: 'networkidle' });
  await page.evaluate(() => document.fonts.ready);
  await page.screenshot({ path: join(out, file.replace('.html', '.png')) });
  console.log('rendered', file);
}
await browser.close();
