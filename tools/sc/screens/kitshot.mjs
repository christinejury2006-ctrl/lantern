import puppeteer from 'puppeteer-core';
import chromium from '@sparticuz/chromium';
const exe = await chromium.executablePath();
const browser = await puppeteer.launch({args: [...chromium.args], executablePath: exe, headless: 'shell'});
const page = await browser.newPage();
await page.setViewport({width: 1200, height: 1000, deviceScaleFactor: 1.5});
const errs=[]; page.on('pageerror', e=>errs.push(e.message));
await page.goto('file:///home/user/lantern/design/components.html', {waitUntil: 'networkidle0'});
await new Promise(r=>setTimeout(r,1400));
for (const [name, y] of [['kit1',0],['kit2',950],['kit3',1900],['kit4',2850],['kit5',3800]]) {
  await page.evaluate(v=>window.scrollTo(0,v), y);
  await new Promise(r=>setTimeout(r,500));
  await page.screenshot({path:`/tmp/${name}.png`});
}
console.log(errs.join('\n')||'no errors');
await browser.close();
