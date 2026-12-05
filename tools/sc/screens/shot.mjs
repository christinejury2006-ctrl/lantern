import puppeteer from 'puppeteer-core';
import chromium from '@sparticuz/chromium';
const [,, url, out, w='1200', h='1100', dpr='2', wait='1500', action='', sel='.device'] = process.argv;
const exe = await chromium.executablePath();
const browser = await puppeteer.launch({args: [...chromium.args, '--force-color-profile=srgb', '--font-render-hinting=none'], executablePath: exe, headless: 'shell'});
const page = await browser.newPage();
await page.setViewport({width: parseInt(w), height: parseInt(h), deviceScaleFactor: parseFloat(dpr)});
await page.goto(url, {waitUntil: 'networkidle0'});
await new Promise(r=>setTimeout(r, parseInt(wait)));
if (action) { await page.evaluate(action); await new Promise(r=>setTimeout(r, 1400)); }
const el = await page.$(sel);
if (el) await el.screenshot({path: out}); else await page.screenshot({path: out});
await browser.close();
console.log('saved', out);
