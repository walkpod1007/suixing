// Usage: node tests/transparent-browser.cjs page.html out-dir black.mp4 green.mp4 alpha.mov
// Use unedited 10s test recordings from the isolated Android fixture.
const {chromium} = require('playwright');
const {resolve, join, basename} = require('node:path');
const {pathToFileURL} = require('node:url');
const {mkdir, stat} = require('node:fs/promises');
const assert = require('node:assert/strict');

(async () => {
  const [html, output, black, green, alpha] = process.argv.slice(2);
  assert.ok(alpha && output, 'Supply the page, output folder and all three test movies.');
  await mkdir(output, {recursive: true});
  const browser = await chromium.launch({channel: process.env.BROWSER_CHANNEL || 'chrome', headless: true});
  try {
    const page = await browser.newPage({viewport: {width: 1280, height: 940}, acceptDownloads: true});
    const failures = [];
    page.on('pageerror', e => failures.push(e.message));
    page.on('request', req => {
      if (!/^(file|blob|data):/.test(req.url())) failures.push('unexpected external request');
    });
    await page.goto(pathToFileURL(resolve(html)).href);
    const status = page.locator('#status');
    const check = async () => {
      await page.locator('#choose').evaluate(el => new Promise((resolve, reject) => {
        const timeout = setTimeout(() => reject(new Error('Timeout waiting for preview')), 90000);
        const poll = () => {if (!el.disabled) {clearTimeout(timeout); resolve();} else setTimeout(poll, 50);};
        poll();
      }));
      const message = await status.textContent();
      console.log(message);
      assert.notEqual(await status.getAttribute('role'), 'alert', message);
      assert.equal(await page.locator('#download').isVisible(), true);
    };
    const screenshot = name => page.screenshot({path: join(output, name + '.png'), fullPage: true});
    await check();
    for (const [width, height] of [[320, 750], [390, 844], [1280, 940]]) {
      await page.setViewportSize({width, height});
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
      await screenshot('start-' + width);
    }
    await page.locator('#play').click();
    await page.waitForFunction(() => +document.getElementById('clip').value > 100);
    await page.locator('#play').click();
    await page.locator('[data-mode=light]').click();
    assert.equal(await page.locator('#matte').getAttribute('class'), 'light');
    const pick = page.locator('#movie');
    await pick.setInputFiles({name: 'broken.mp4', mimeType: 'video/mp4', buffer: Buffer.from('broken')});
    await page.waitForFunction(() => document.querySelector('#status').getAttribute('role') === 'alert');
    await pick.setInputFiles(green);
    await page.locator('#cancel').click({timeout: 3000});
    await page.waitForFunction(() => document.querySelector('#status').textContent.includes('已取消'));
    for (const [name, source] of Object.entries({black, green, alpha})) {
      await pick.setInputFiles(source);
      await check();
      assert.equal(await page.locator('#filename').textContent(), basename(source));
      const length = +await page.locator('#clip').getAttribute('max');
      assert.ok(Math.abs(length - 10000) <= 2, name + ' duration ' + length);
      await page.locator('#clip').evaluate(el => {el.value = 9200; el.dispatchEvent(new Event('input'));});
      await page.waitForTimeout(120);
      await page.locator('[data-mode=grid]').click();
      await screenshot(name);
      const result = page.waitForEvent('download');
      await page.locator('#download').click();
      const file = join(output, name + '.mov');
      await (await result).saveAs(file);
      console.log(name, length, (await stat(file)).size);
    }
    await page.locator('#scene').setInputFiles(join(output, 'start-390.png'));
    await page.waitForFunction(() => document.querySelector('#image').naturalWidth > 0);
    await page.locator('#scene').setInputFiles(black);
    await page.waitForFunction(() => document.querySelector('#video').readyState > 1);
    await page.locator('#play').click();
    await page.waitForFunction(() => !document.querySelector('#video').paused);
    await page.locator('[data-mode=dark]').click();
    assert.equal(await page.locator('#video').evaluate(v => v.paused && v.hidden), true);
    assert.deepEqual(failures, []);
  } finally {await browser.close();}
})().catch(e => {console.error(e); process.exitCode = 1;});
