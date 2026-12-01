import puppeteer from 'puppeteer-core';
import chromium from '@sparticuz/chromium';
const exe = await chromium.executablePath();
const browser = await puppeteer.launch({args: [...chromium.args], executablePath: exe, headless: 'shell'});
const page = await browser.newPage();
await page.setViewport({width: 393, height: 852, deviceScaleFactor: 2});
const errs=[]; page.on('pageerror', e=>errs.push(e.message));
await page.goto('file:///home/user/lantern/design/index.html', {waitUntil: 'networkidle0'});
const w = (ms=900)=>new Promise(r=>setTimeout(r,ms));
await w(1500);
const steps = JSON.parse(process.argv[2] || '[]');
for (const [name, js, extra] of steps) {
  if (js) await page.evaluate(new Function(js));
  await w(extra || 900);
  await page.screenshot({path:`/tmp/p2/${name}.png`});
}
console.log(errs.join('\n')||'no errors');
await browser.close();
