// Renders every screen in <dir>/screens to <dir>/png at 2x scale, and reports layout faults:
// text cut off inside a no-wrap box, or anything sticking out past the phone frame.
import { chromium } from 'playwright';
import { readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';

const root = resolve(process.argv[2] ?? 'design');
const screens = join(root, 'screens');
const out = join(root, 'png');
const tall = { '13-Recurring.html': 940, '15-Wealth.html': 1230 };

const browser = await chromium.launch();
const page = await browser.newPage({ deviceScaleFactor: 2 });
const report = [];
for (const file of readdirSync(screens).filter((f) => f.endsWith('.html')).sort()) {
  // Each screen says its own frame on the outer box (width: W px; height: H px).
  const own = /width: (\d+)px; height: (\d+)px/.exec(readFileSync(join(screens, file), 'utf8'));
  const width = own ? Number(own[1]) : 390;
  await page.setViewportSize({ width, height: tall[file] ?? (own ? Number(own[2]) : 844) });
  await page.goto(pathToFileURL(join(screens, file)).href, { waitUntil: 'networkidle' });
  await page.evaluate(() => document.fonts.ready);
  const faults = await page.evaluate((w) => {
    const found = [];
    for (const el of document.body.querySelectorAll('*')) {
      const cs = getComputedStyle(el);
      const r = el.getBoundingClientRect();
      if (r.width === 0 || r.height === 0 || el.closest('svg')) continue;
      const label = (el.getAttribute('aria-label') || el.textContent || el.tagName).trim().slice(0, 40);
      if (r.right > w + 0.5 || r.left < -0.5) found.push(`outside the frame: ${label}`);
      const clips = cs.whiteSpace === 'nowrap' || cs.overflow === 'hidden' || cs.overflowX === 'hidden';
      if (clips && cs.textOverflow !== 'ellipsis' && el.scrollWidth > el.clientWidth + 1 && el.children.length === 0)
        found.push(`text cut off: ${label}`);
    }
    return [...new Set(found)];
  }, width);
  await page.screenshot({ path: join(out, file.replace('.html', '.png')) });
  report.push(`${file}: ${faults.length ? faults.join('; ') : 'ok'}`);
  console.log('rendered', file, faults.length ? `(${faults.length} layout faults)` : '');
}
writeFileSync(join(out, 'layout-report.txt'), report.join('\n') + '\n');
await browser.close();
