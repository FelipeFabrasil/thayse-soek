#!/usr/bin/env node
/**
 * Local mock Evolution-backed WhatsApp API for UI screenshots.
 * Does not talk to a real Evolution host.
 */
import http from 'node:http'

const PORT = Number(process.env.MOCK_API_PORT || 8080)
let connected = process.env.MOCK_WA_CONNECTED === '1'
const tinyPng =
  'data:image/svg+xml;utf8,' +
  encodeURIComponent(
    `<svg xmlns="http://www.w3.org/2000/svg" width="240" height="240" viewBox="0 0 240 240">
      <rect width="240" height="240" fill="#fff"/>
      <g fill="#5a2a3a">
        <rect x="16" y="16" width="56" height="56"/>
        <rect x="28" y="28" width="32" height="32" fill="#fff"/>
        <rect x="36" y="36" width="16" height="16"/>
        <rect x="168" y="16" width="56" height="56"/>
        <rect x="180" y="28" width="32" height="32" fill="#fff"/>
        <rect x="188" y="36" width="16" height="16"/>
        <rect x="16" y="168" width="56" height="56"/>
        <rect x="28" y="180" width="32" height="32" fill="#fff"/>
        <rect x="36" y="188" width="16" height="16"/>
        <rect x="88" y="24" width="12" height="12"/><rect x="112" y="24" width="12" height="12"/>
        <rect x="136" y="40" width="12" height="12"/><rect x="96" y="56" width="12" height="12"/>
        <rect x="120" y="72" width="12" height="12"/><rect x="88" y="88" width="12" height="12"/>
        <rect x="144" y="88" width="12" height="12"/><rect x="168" y="104" width="12" height="12"/>
        <rect x="192" y="120" width="12" height="12"/><rect x="104" y="120" width="12" height="12"/>
        <rect x="128" y="136" width="12" height="12"/><rect x="160" y="152" width="12" height="12"/>
        <rect x="88" y="168" width="12" height="12"/><rect x="112" y="184" width="12" height="12"/>
        <rect x="144" y="200" width="12" height="12"/><rect x="184" y="184" width="12" height="12"/>
        <rect x="200" y="200" width="12" height="12"/><rect x="72" y="112" width="12" height="12"/>
        <rect x="48" y="96" width="12" height="12"/><rect x="24" y="120" width="12" height="12"/>
      </g>
      <text x="120" y="128" text-anchor="middle" font-family="sans-serif" font-size="11" fill="#be4a6e">MOCK QR</text>
    </svg>`,
  )

function json(res, status, body) {
  const payload = JSON.stringify(body)
  res.writeHead(status, {
    'Content-Type': 'application/json',
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Headers': 'Content-Type, Authorization',
    'Access-Control-Allow-Methods': 'GET,POST,OPTIONS',
  })
  res.end(payload)
}

function statusBody() {
  return {
    configured: true,
    connected,
    status: connected ? 'conectado' : 'desconectado',
    state: connected ? 'open' : 'close',
    instance: 'sabrina-decker',
    detail: connected ? null : 'Aguardando leitura do QR',
    phone: connected ? '5511987654321' : null,
  }
}

function qrBody() {
  if (connected) {
    return {
      configured: true,
      connected: true,
      status: 'conectado',
      state: 'open',
      instance: 'sabrina-decker',
      qrBase64: null,
      pairingCode: null,
      detail: 'WhatsApp já conectado',
    }
  }
  return {
    configured: true,
    connected: false,
    status: 'desconectado',
    state: 'connecting',
    instance: 'sabrina-decker',
    qrBase64: tinyPng,
    pairingCode: 'SABR1NA',
    detail: null,
  }
}

const server = http.createServer((req, res) => {
  if (req.method === 'OPTIONS') {
    return json(res, 204, {})
  }

  const url = req.url.split('?')[0]

  if (url === '/api/health') {
    return json(res, 200, { status: 'ok', app: 'sabrina-decker-mock' })
  }

  if (url === '/api/auth/login' && req.method === 'POST') {
    return json(res, 200, {
      token: 'mock-token',
      username: 'Sabrina Decker',
      name: 'Sabrina Decker',
    })
  }

  if (url === '/api/auth/status') {
    return json(res, 200, { needsPasswordSetup: false })
  }

  if (url === '/api/whatsapp/status') {
    return json(res, 200, statusBody())
  }

  if (url === '/api/whatsapp/qr') {
    const force = String(req.url).includes('force=true')
    if (force && connected) {
      connected = false
    }
    return json(res, 200, qrBody())
  }

  if (url === '/api/whatsapp/pairing-code' && req.method === 'POST') {
    let body = ''
    req.on('data', (chunk) => {
      body += chunk
    })
    req.on('end', () => {
      let phone = ''
      let force = false
      try {
        const parsed = JSON.parse(body || '{}')
        phone = parsed.phone || ''
        force = Boolean(parsed.force)
      } catch {
        phone = ''
      }
      const digits = String(phone).replace(/\D/g, '')
      if (!(digits.length === 12 || digits.length === 13 || digits.length === 10 || digits.length === 11)) {
        return json(res, 400, { error: 'Número inválido. Use DDD + número (ex.: 11987654321)' })
      }
      if (connected) {
        return json(res, 200, {
          configured: true,
          connected: true,
          status: 'conectado',
          state: 'open',
          instance: 'sabrina-decker',
          qrBase64: null,
          pairingCode: null,
          detail: 'WhatsApp já conectado',
        })
      }
      // Stable code unless force — mirrors backend ~50s cache.
      const pairingCode = force ? 'NEWCODE1' : 'SABR1NA8'
      return json(res, 200, {
        configured: true,
        connected: false,
        status: 'desconectado',
        state: 'connecting',
        instance: 'sabrina-decker',
        qrBase64: null,
        pairingCode,
        detail: null,
      })
    })
    return
  }

  if (url === '/api/whatsapp/disconnect' && req.method === 'POST') {
    connected = false
    return json(res, 200, statusBody())
  }

  if (url === '/api/whatsapp/reconnect' && req.method === 'POST') {
    connected = false
    return json(res, 200, qrBody())
  }

  if (url.startsWith('/api/')) {
    return json(res, 200, [])
  }

  json(res, 404, { error: 'not found' })
})

server.listen(PORT, '127.0.0.1', () => {
  console.log(`mock whatsapp api on http://127.0.0.1:${PORT} connected=${connected}`)
})
