// Export the architecture excerpts for review using the existing Lighthouse tooling.
import fs from 'node:fs/promises'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { createRequire } from 'node:module'
const here = path.dirname(fileURLToPath(import.meta.url))
const require = createRequire(new URL('../../lighthouse/package.json', import.meta.url))
const puppeteer = require('puppeteer')
const markdown = await fs.readFile(path.join(here, 'architecture-view.md'), 'utf8')
const escape = text => text.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;')
const inline = text => escape(text).replace(/`([^`]+)`/g, '<code>$1</code>')
const blocks = []
for (const block of markdown.trim().split('\n\n')) {
  const figure = block.match(/^!\[(.+)\]\((.+)\)$/)
  if (figure) {
    const image = await fs.readFile(path.join(here, figure[2]))
    blocks.push(`<figure><figcaption>${escape(figure[1])}</figcaption><img alt="${escape(figure[1])}" src="data:image/png;base64,${image.toString('base64')}"></figure>`)
  } else {
    const heading = block.match(/^(#{1,3}) (.+)$/)
    blocks.push(heading ? `<h${heading[1].length}>${inline(heading[2])}</h${heading[1].length}>` : `<p>${inline(block.replaceAll('\n', ' '))}</p>`)
  }
}
const html = `<!doctype html><html lang="en"><meta charset="utf-8"><title>RayVolt architecture excerpts — PT-1742</title><style>
@page { size: A4; margin: 20mm 18mm; }
@page diagram { size: A3 landscape; margin: 15mm; }
body { font: 10.5pt/1.45 Arial,sans-serif; color: #17283b; margin: 0; }
h1 { font-size: 22pt; } h2 { font-size: 16pt; margin-top: 20pt; } h3 { font-size: 12pt; margin-top: 16pt; }
h1,h2,h3 { break-after: avoid; } p { orphans: 3; widows: 3; }
code { font: 9.5pt monospace; overflow-wrap: anywhere; }
figure { page: diagram; break-before: page; break-after: page; margin: 0; height: 258mm; display: flex; flex-direction: column; }
figcaption { font-size: 13pt; font-weight: bold; margin-bottom: 8mm; }
figure img { display: block; width: 100%; height: 230mm; object-fit: contain; }
</style><main><p>Product Specification · Architecture excerpts for review</p>${blocks.join('\n')}</main></html>`
const browser = await puppeteer.launch({ headless: true, executablePath: process.env.PUPPETEER_EXECUTABLE_PATH || undefined,
  args: ['--no-sandbox'] })
try {
  const page = await browser.newPage()
  await page.setContent(html, { waitUntil: 'load' })
  await page.evaluate(() => document.fonts.ready)
  await page.pdf({ path: path.join(here, 'architecture-view.pdf'), printBackground: true, preferCSSPageSize: true,
    displayHeaderFooter: true, headerTemplate: '<span></span>',
    footerTemplate: '<div style="font:8px Arial;width:100%;text-align:center;color:#666">RayVolt · PT-1742 · Architecture excerpts — <span class="pageNumber"></span> / <span class="totalPages"></span></div>' })
  console.log('Exported docs/architecture/architecture-view.pdf')
} finally { await browser.close() }
