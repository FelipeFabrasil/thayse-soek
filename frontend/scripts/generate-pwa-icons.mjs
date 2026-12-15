/**
 * Generates PWA PNG icons from the Thayse Soek monogram mark (ts + eye).
 * Source: frontend/public/thayse-soek-mark.png (transparent square mark).
 *
 * Requires sharp (not a runtime dep): npm i --no-save sharp && npm run icons:generate
 *
 * Bump ICON_VERSION when the artwork changes so iOS fetches a new apple-touch-icon URL.
 */
import { copyFileSync, mkdirSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import sharp from 'sharp'

const __dirname = dirname(fileURLToPath(import.meta.url))
const publicDir = join(__dirname, '../public')
const outDir = join(publicDir, 'icons')
mkdirSync(outDir, { recursive: true })

/** Bump this to cache-bust apple-touch-icon / favicon URLs (iOS caches at add-to-home-screen). */
const ICON_VERSION = '3'

const markPath = join(publicDir, 'thayse-soek-mark.png')

// Soft blush canvas (keeps existing app palette; iOS apple-touch needs opaque).
const BG = { r: 253, g: 242, b: 247, alpha: 1 }

function circleMask(size) {
  const r = size / 2
  return Buffer.from(
    `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}">
      <circle cx="${r}" cy="${r}" r="${r}" fill="#fff"/>
    </svg>`,
  )
}

/**
 * Resize the transparent mark and clip to a circle for avatar-style icons.
 */
async function circularMark(pixelSize) {
  const resized = await sharp(markPath)
    .resize(pixelSize, pixelSize, { fit: 'contain', background: { r: 0, g: 0, b: 0, alpha: 0 } })
    .ensureAlpha()
    .png()
    .toBuffer()

  return sharp(resized)
    .composite([{ input: circleMask(pixelSize), blend: 'dest-in' }])
    .png()
    .toBuffer()
}

/**
 * Solid square + centered circular mark. Flattened for iOS apple-touch-icon.
 */
async function renderIcon(size, logoRatio) {
  const logoSize = Math.round(size * logoRatio)
  const logo = await circularMark(logoSize)
  const offset = Math.round((size - logoSize) / 2)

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

const targets = [
  { name: 'apple-touch-icon.png', size: 180, logoRatio: 0.84 },
  { name: 'icon-192.png', size: 192, logoRatio: 0.86 },
  { name: 'icon-512.png', size: 512, logoRatio: 0.86 },
  { name: 'icon-512-maskable.png', size: 512, logoRatio: 0.8 },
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

const favicon = await renderIcon(48, 0.86)
const favPath = join(publicDir, 'favicon.png')
writeFileSync(favPath, favicon)
console.log('wrote', favPath, `(${favicon.length} bytes)`)
