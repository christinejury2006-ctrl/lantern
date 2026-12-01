import puppeteer from 'puppeteer-core';
import chromium from '@sparticuz/chromium';
import fs from 'fs';
const exe = await chromium.executablePath();
const [,, out, cols='3', ...imgs] = process.argv;
const browser = await puppeteer.launch({args: [...chromium.args], executablePath: exe, headless: 'shell'});
const page = await browser.newPage();
const W = 393, H = 852;
const n = imgs.length;
const c = parseInt(cols);
const rows = Math.ceil(n/c);
await page.setViewport({width: c*W + (c+1)*24, height: rows*H + (rows+1)*24, deviceScaleFactor: 1});
const html = `<html><body style="margin:0;background:#07100d;display:grid;grid-template-columns:repeat(${c},${W}px);gap:24px;padding:24px">
${imgs.map(p=>`<img src="data:image/png;base64,${fs.readFileSync(p).toString('base64')}" style="width:${W}px;height:${H}px;display:block;border-radius:8px">`).join('')}
</body></html>`;
await page.setContent(html, {waitUntil:'networkidle0'});
await new Promise(r=>setTimeout(r,600));
await page.screenshot({path: out});
await browser.close();
console.log('sheet', out);
