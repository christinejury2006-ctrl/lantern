import puppeteer from 'puppeteer-core';
import chromium from '@sparticuz/chromium';
const exe = await chromium.executablePath();
const browser = await puppeteer.launch({args: [...chromium.args], executablePath: exe, headless: 'shell'});
const page = await browser.newPage();
await page.setViewport({width: 1280, height: 1400, deviceScaleFactor: 1.2});
await page.goto('file:///home/user/lantern/design/spec.html', {waitUntil: 'networkidle0'});
await new Promise(r=>setTimeout(r,1200));
// scroll through to trigger lazy images
const h = await page.evaluate(()=>document.body.scrollHeight);
for (let y=0; y<h; y+=900) { await page.evaluate(v=>window.scrollTo(0,v), y); await new Promise(r=>setTimeout(r,120)); }
await page.evaluate(()=>window.scrollTo(0,0));
await new Promise(r=>setTimeout(r,600));
const anchors = await page.evaluate(()=>[...document.querySelectorAll('.doc h2')].map(el=>({id:el.id, y:el.getBoundingClientRect().top+window.scrollY})));
for (const a of anchors.filter(x=>['6-the-shelf-home','7-book-presentation-selection','8-the-reading-room','10-collections','14-component-library','15-motion-principles'].includes(x.id))) {
  await page.evaluate(v=>window.scrollTo(0,v-40), a.y);
  await new Promise(r=>setTimeout(r,500));
  await page.screenshot({path:`/tmp/sec-${a.id}.png`});
  console.log('shot', a.id);
}
await browser.close();
