import puppeteer from 'puppeteer-core';
import chromium from '@sparticuz/chromium';
const exe = await chromium.executablePath();
const [,, name, query='', scroll=null, actions=''] = process.argv;
const browser = await puppeteer.launch({args: [...chromium.args], executablePath: exe, headless: 'shell'});
const page = await browser.newPage();
await page.setViewport({width: 393, height: 852, deviceScaleFactor: 2});
const errs=[]; page.on('pageerror', e=>errs.push(e.message));
await page.goto('file:///home/user/lantern/design/index.html'+query, {waitUntil: 'networkidle0'});
await new Promise(r=>setTimeout(r,1500));
if (scroll) { await page.evaluate(s=>{const el=document.querySelector('.scene.is-active .scroll')||document.querySelector('.scroll'); if(el) el.scrollTop=+s;}, scroll); await new Promise(r=>setTimeout(r,700)); }
if (actions) { await page.evaluate(actions); await new Promise(r=>setTimeout(r,1300)); }
await page.screenshot({path:`/tmp/cap/${name}.png`});
if (errs.length) console.log(name, errs);
await browser.close();
console.log('cap', name);
