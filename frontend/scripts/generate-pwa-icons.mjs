/**
 * Generates PWA PNG icons from the real Sabrina Decker Nails logo.
 * Source: frontend/public/sabrina-decker-logo.jpg (circular mark used in admin/login).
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
const ICON_VERSION = '2'

const logoPath = join(publicDir, 'sabrina-decker-logo.jpg')

// Interior cream of the circular logo (sampled from the JPEG fill, not the white corners).
const BG = { r: 254, g: 239, b: 234, alpha: 1 }

function circleMask(size) {
  const r = size / 2
  return Buffer.from(
    `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}">
      <circle cx="${r}" cy="${r}" r="${r}" fill="#fff"/>
    </svg>`,
  )
}

/**
 * Trim the JPEG's near-white padding, square-crop, resize, and clip to a circle
 * so the rose-gold ring is the edge (no white corners on the blush canvas).
 */
async function circularLogo(pixelSize) {
  const trimmed = await sharp(logoPath)
    .trim({
      background: { r: 254, g: 254, b: 254 },
      threshold: 12,
    })
    .png()
    .toBuffer()

  const meta = await sharp(trimmed).metadata()
  const side = Math.min(meta.width, meta.height)
  const left = Math.floor(((meta.width ?? side) - side) / 2)
  const top = Math.floor(((meta.height ?? side) - side) / 2)

  const square = await sharp(trimmed)
    .extract({ left, top, width: side, height: side })
    .resize(pixelSize, pixelSize, { fit: 'fill', kernel: 'lanczos3' })
    .ensureAlpha()
    .png()
    .toBuffer()

  return sharp(square)
    .composite([{ input: circleMask(pixelSize), blend: 'dest-in' }])
    .png()
    .toBuffer()
}

/**
 * Solid square (no own corner radius — iOS applies the squircle) + centered circular logo.
 * Flattened: iOS apple-touch-icon does not accept transparency (shows black).
 */
async function renderIcon(size, logoRatio) {
  const logoSize = Math.round(size * logoRatio)
  const logo = await circularLogo(logoSize)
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
  // Comfortable margin so iOS rounding does not clip the ring.
  { name: 'apple-touch-icon.png', size: 180, logoRatio: 0.84 },
  { name: 'icon-192.png', size: 192, logoRatio: 0.86 },
  { name: 'icon-512.png', size: 512, logoRatio: 0.86 },
  // Maskable safe zone is the inner ~80%.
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
