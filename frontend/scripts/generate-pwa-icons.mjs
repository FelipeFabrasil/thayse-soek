/**
 * Generates PWA PNG icons from the Thayse Soek monogram mark (ts + eye).
 * Source: frontend/public/thayse-soek-mark.png (transparent square mark).
 *
 * Requires sharp (not a runtime dep): npm i --no-save sharp && npm run icons:generate
 *
 * Bump ICON_VERSION when the artwork changes so iOS fetches a new apple-touch-icon URL.
 *
 * Do NOT circular-clip this mark (unlike Sabrina's ring logo): clipping cuts the
 * script/flourishes and reads as a broken "box" on the home screen. iOS already
 * applies its own squircle mask. Icons are flattened onto opaque blush so Safari
 * never fills transparency with black.
 */
import { copyFileSync, mkdirSync, unlinkSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import sharp from 'sharp'

const __dirname = dirname(fileURLToPath(import.meta.url))
const publicDir = join(__dirname, '../public')
const outDir = join(publicDir, 'icons')
mkdirSync(outDir, { recursive: true })

/** Bump this to cache-bust apple-touch-icon / favicon URLs (iOS caches at add-to-home-screen). */
const ICON_VERSION = '4'

const markPath = join(publicDir, 'thayse-soek-mark.png')

// App --bg / manifest background_color (#ffe3e7) — opaque for iOS apple-touch.
const BG = { r: 255, g: 227, b: 231, alpha: 1 }

/**
 * Resize the transparent mark onto a solid blush square (no circular clip).
 * logoRatio: fraction of canvas used by the mark (rest is safe margin).
 */
async function renderIcon(size, logoRatio) {
  const logoSize = Math.round(size * logoRatio)
  const offset = Math.round((size - logoSize) / 2)

  const logo = await sharp(markPath)
    .resize(logoSize, logoSize, {
      fit: 'contain',
      background: { r: 0, g: 0, b: 0, alpha: 0 },
      kernel: 'lanczos3',
    })
    .ensureAlpha()
    .png()
    .toBuffer()

  return sharp({
    create: {
      width: size,
      height: size,
      channels: 4,
      background: BG,
    },
  })
    .composite([{ input: logo, left: offset, top: offset }])
    .flatten({ background: BG })
    .removeAlpha()
    .png()
    .toBuffer()
}

/**
 * Solid blush splash for iOS launch (avoids dark flash before the SPA paints).
 * Mark centered smaller so it stays clear on tall phone screens.
 */
async function renderSplash(width, height) {
  const short = Math.min(width, height)
  const logoSize = Math.round(short * 0.42)
  const logo = await sharp(markPath)
    .resize(logoSize, logoSize, {
      fit: 'contain',
      background: { r: 0, g: 0, b: 0, alpha: 0 },
      kernel: 'lanczos3',
    })
    .ensureAlpha()
    .png()
    .toBuffer()

  const left = Math.round((width - logoSize) / 2)
  const top = Math.round((height - logoSize) / 2)

  return sharp({
    create: {
      width,
      height,
      channels: 4,
      background: BG,
    },
  })
    .composite([{ input: logo, left, top }])
    .flatten({ background: BG })
    .removeAlpha()
    .png()
    .toBuffer()
}

const targets = [
  // Margin so iOS squircle does not clip script tips / lashes.
  { name: 'apple-touch-icon.png', size: 180, logoRatio: 0.78 },
  { name: 'icon-192.png', size: 192, logoRatio: 0.8 },
  { name: 'icon-512.png', size: 512, logoRatio: 0.8 },
  // Maskable safe zone ≈ inner 80% of the canvas.
  { name: 'icon-512-maskable.png', size: 512, logoRatio: 0.68 },
]

for (const t of targets) {
  const png = await renderIcon(t.size, t.logoRatio)
  const path = join(outDir, t.name)
  writeFileSync(path, png)
  const meta = await sharp(png).metadata()
  console.log(
    'wrote',
    path,
    `(${png.length} bytes, ${meta.width}x${meta.height}, alpha=${meta.hasAlpha})`,
  )
}

const versionedApple = join(outDir, `apple-touch-icon-v${ICON_VERSION}.png`)
copyFileSync(join(outDir, 'apple-touch-icon.png'), versionedApple)
console.log('wrote', versionedApple, '(cache-bust copy)')

// Drop prior cache-bust copies so deploys do not keep stale apple-touch URLs.
for (const stale of ['apple-touch-icon-v2.png', 'apple-touch-icon-v3.png']) {
  const p = join(outDir, stale)
  try {
    unlinkSync(p)
    console.log('removed', p)
  } catch {
    // absent is fine
  }
}

const favicon = await renderIcon(48, 0.8)
const favPath = join(publicDir, 'favicon.png')
writeFileSync(favPath, favicon)
console.log('wrote', favPath, `(${favicon.length} bytes)`)

// Key iPhone portrait splash sizes (opaque blush + mark).
const splashes = [
  { name: 'apple-splash-1170x2532.png', width: 1170, height: 2532 }, // iPhone 14/13/12
  { name: 'apple-splash-1290x2796.png', width: 1290, height: 2796 }, // iPhone 15/14 Pro Max
  { name: 'apple-splash-1179x2556.png', width: 1179, height: 2556 }, // iPhone 15/14 Pro
]

for (const s of splashes) {
  const png = await renderSplash(s.width, s.height)
  const path = join(outDir, s.name)
  writeFileSync(path, png)
  console.log('wrote', path, `(${png.length} bytes, ${s.width}x${s.height})`)
}
