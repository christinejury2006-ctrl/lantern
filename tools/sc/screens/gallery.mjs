import puppeteer from 'puppeteer-core';
import chromium from '@sparticuz/chromium';
const OUT = '/home/user/lantern/design/showcase/img/';
const exe = await chromium.executablePath();
const browser = await puppeteer.launch({args: [...chromium.args], executablePath: exe, headless: 'shell'});

const shots = [
  ['01-home', '', null, null],
  ['02-home-scrolled', '', 520, null],
  ['03-books', '?view=books', null, null],
  ['04-books-list', '?view=books', null, `document.querySelector('[data-lib-view]').click()`],
  ['05-collections', '?view=collections', null, null],
  ['06-collection', '?view=collections', null, `Collections.openDetail('evenings')`],
  ['07-preview', '?book=pride', null, null],
  ['08-reader', '?screen=reader&book=pride', null, null],
  ['09-reader-settings', '?screen=reader&book=pride', null, `document.querySelector('[data-r-more]').click()`],
  ['10-reader-night', '?screen=reader&book=pride', null, `document.querySelector('[data-r-more]').click(); document.querySelector('[data-paper=night]').click(); document.querySelector('[data-r-hide]').click()`],
  ['11-listen', '?view=listen', null, null],
  ['12-player', '?screen=player&book=odyssey', null, null],
  ['13-discover', '?view=discover', null, null],
  ['14-desk', '?view=desk', null, null],
  ['15-search', '?screen=search', null, null],
  ['16-search-results', '?screen=search', null, `(()=>{const i=document.querySelector('[data-s-input]'); i.value='austen'; i.dispatchEvent(new Event('input'));})()`],
  ['17-notifications', '?screen=notifications', null, null],
  ['18-settings', '?screen=settings', null, null],
  ['19-daylight-home', '?light=day', null, null],
  ['20-daylight-preview', '?light=day&book=walden', null, null],
  ['21-preview-audio', '?book=odyssey', null, null],
  ['22-preview-menu', '?book=kindred', null, `document.querySelector('[data-pv-menu]').click()`],
];

for (const [name, query, scroll, actions] of shots) {
  const page = await browser.newPage();
  await page.setViewport({width: 393, height: 852, deviceScaleFactor: 2});
  const errs = [];
  page.on('pageerror', e => errs.push(e.message));
  await page.goto('file:///home/user/lantern/design/index.html' + query, {waitUntil: 'networkidle0'});
  await new Promise(r => setTimeout(r, 1400));
  if (scroll) {
    await page.evaluate(s => { const el = document.querySelector('.scroll'); if (el) el.scrollTop = +s; }, scroll);
    await new Promise(r => setTimeout(r, 700));
  }
  if (actions) { await page.evaluate(actions); await new Promise(r => setTimeout(r, 1200)); }
  await page.screenshot({path: OUT + name + '.png'});
  if (errs.length) console.log('ERR', name, errs);
  await page.close();
  console.log('ok', name);
}
await browser.close();
