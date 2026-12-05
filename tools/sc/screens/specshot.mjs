import puppeteer from 'puppeteer-core';
import chromium from '@sparticuz/chromium';
const exe = await chromium.executablePath();
const browser = await puppeteer.launch({args: [...chromium.args], executablePath: exe, headless: 'shell'});
const page = await browser.newPage();
await page.setViewport({width: 1280, height: 1000, deviceScaleFactor: 1.4});
const errs=[]; page.on('pageerror', e=>errs.push(e.message));
await page.goto('file:///home/user/lantern/design/spec.html', {waitUntil: 'networkidle0'});
await new Promise(r=>setTimeout(r,1200));
const h = await page.evaluate(()=>document.body.scrollHeight);
console.log('height', h);
for (const [name, y] of [['sp1',0],['sp2',1050],['sp3',2150],['sp4',3300]]) {
  await page.evaluate(v=>window.scrollTo(0,v), y);
  await new Promise(r=>setTimeout(r,450));
  await page.screenshot({path:`/tmp/${name}.png`});
}
console.log(errs.join('\n')||'no errors');
await browser.close();
