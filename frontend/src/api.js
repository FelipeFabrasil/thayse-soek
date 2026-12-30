import { loginPathFor } from './lib/authRedirect'
import { getStoredToken, notifySessionExpired } from './lib/session'

const API_BASE = import.meta.env.VITE_API_BASE_URL || ''

const PUBLIC_PATHS = new Set([
  '/api/auth/login',
  '/api/auth/status',
  '/api/auth/setup-password',
  '/api/auth/reset-password',
  '/api/health',
])

function authHeaders() {
  const token = getStoredToken()
  return token ? { Authorization: `Bearer ${token}` } : {}
}

function pathName(path) {
  return path.split('?')[0]
}

function isPublicPath(path) {
  return PUBLIC_PATHS.has(pathName(path))
}

function parseBody(text) {
  if (!text) return null
  try {
    return JSON.parse(text)
  } catch {
    return null
  }
}

function friendlyMessage(status, data) {
  if (data?.error) return data.error
  if (data?.message) return data.message
  if (status === 401) return 'Sessão expirada. Entre de novo.'
  if (status === 403) return 'Não foi possível carregar. Saia e entre de novo se o problema continuar.'
  if (status === 404) return 'Não encontrado.'
  if (status === 409) return 'Já existe um registro com estes dados.'
  if (status >= 500) return 'Servidor indisponível. Tente de novo em instantes.'
  return `Não foi possível concluir (código ${status}).`
}

function redirectToLogin() {
  if (window.location.pathname === '/login') return
  window.location.assign(
    loginPathFor(`${window.location.pathname}${window.location.search || ''}`),
  )
}

function handleUnauthorized(path) {
  if (isPublicPath(path)) return
  notifySessionExpired()
  redirectToLogin()
}

async function request(path, options = {}) {
  const response = await fetch(`${API_BASE}${path}`, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      ...authHeaders(),
      ...(options.headers || {}),
    },
  })

  if (response.status === 204) {
    return null
  }

  const text = await response.text()
  const data = parseBody(text)

  if (!response.ok) {
    if (response.status === 401) {
      handleUnauthorized(path)
    }
    const message = friendlyMessage(response.status, data)
    const error = new Error(message)
    error.status = response.status
    error.data = data
    throw error
  }

  return data
}

async function downloadBlob(path, fallbackFilename) {
  const response = await fetch(`${API_BASE}${path}`, {
    headers: {
      ...authHeaders(),
    },
  })

  if (!response.ok) {
    if (response.status === 401) {
      handleUnauthorized(path)
    }
    let data = null
    try {
      data = await response.json()
    } catch {
      // non-JSON error body
    }
    const error = new Error(friendlyMessage(response.status, data))
    error.status = response.status
    throw error
  }

  const blob = await response.blob()
  const disposition = response.headers.get('Content-Disposition') || ''
  const match = disposition.match(/filename="?([^"]+)"?/i)
  const filename = match?.[1] || fallbackFilename

  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = filename
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  URL.revokeObjectURL(url)
}

export const api = {
  login: (username, password) =>
    request('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify({ username, password }),
    }),
  authStatus: (username) =>
    request(`/api/auth/status?username=${encodeURIComponent(username)}`),
  setupPassword: (username, inviteCode, password) =>
    request('/api/auth/setup-password', {
      method: 'POST',
      body: JSON.stringify({ username, inviteCode, password }),
    }),
  resetPassword: (username, inviteCode, password) =>
    request('/api/auth/reset-password', {
      method: 'POST',
      body: JSON.stringify({ username, inviteCode, password }),
    }),
  changePassword: (currentPassword, newPassword) =>
    request('/api/auth/change-password', {
      method: 'POST',
      body: JSON.stringify({ currentPassword, newPassword }),
    }),
  health: () => request('/api/health'),
  listServices: () => request('/api/services'),
  downloadPriceCatalog: () =>
    downloadBlob('/api/services/price-catalog.pdf', 'tabela-de-valores.pdf'),
  createService: (body) =>
    request('/api/services', { method: 'POST', body: JSON.stringify(body) }),
  updateService: (id, body) =>
    request(`/api/services/${id}`, { method: 'PUT', body: JSON.stringify(body) }),
  deleteService: (id) => request(`/api/services/${id}`, { method: 'DELETE' }),
  listClients: () => request('/api/clients'),
  createClient: (body) =>
    request('/api/clients', { method: 'POST', body: JSON.stringify(body) }),
  importClientsFromWhatsApp: (contacts) =>
    request('/api/clients/import-whatsapp', {
      method: 'POST',
      body: JSON.stringify({ contacts }),
    }),
  updateClient: (id, body) =>
    request(`/api/clients/${id}`, { method: 'PUT', body: JSON.stringify(body) }),
  deleteClient: (id) => request(`/api/clients/${id}`, { method: 'DELETE' }),
  listPersonalBlocks: () => request('/api/personal-blocks'),
  createPersonalBlock: (body) =>
    request('/api/personal-blocks', { method: 'POST', body: JSON.stringify(body) }),
  deletePersonalBlock: (id) =>
    request(`/api/personal-blocks/${id}`, { method: 'DELETE' }),
  listAppointments: () => request('/api/appointments'),
  getAppointment: (id) => request(`/api/appointments/${id}`),
  createAppointment: (body) =>
    request('/api/appointments', { method: 'POST', body: JSON.stringify(body) }),
  createAppointmentsBatch: (body) =>
    request('/api/appointments/batch', { method: 'POST', body: JSON.stringify(body) }),
  sendAgenda: (appointmentIds) =>
    request('/api/appointments/send-agenda', {
      method: 'POST',
      body: JSON.stringify({ appointmentIds }),
    }),
  updateAppointment: (id, body) =>
    request(`/api/appointments/${id}`, { method: 'PUT', body: JSON.stringify(body) }),
  checkConflict: (body) =>
    request('/api/appointments/check-conflict', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  cancelAppointment: (id) =>
    request(`/api/appointments/${id}/cancel`, { method: 'POST' }),
  deleteAppointment: (id) =>
    request(`/api/appointments/${id}`, { method: 'DELETE' }),
  sendReminder: (id) =>
    request(`/api/appointments/${id}/send-reminder`, { method: 'POST' }),
  whatsappStatus: () => request('/api/whatsapp/status'),
  whatsappContacts: () => request('/api/whatsapp/contacts'),
  whatsappQr: ({ force = false } = {}) =>
    request(`/api/whatsapp/qr${force ? '?force=true' : ''}`),
  whatsappPairingCode: (phone, { force = false } = {}) =>
    request('/api/whatsapp/pairing-code', {
      method: 'POST',
      body: JSON.stringify({ phone, force: Boolean(force) }),
    }),
  whatsappDisconnect: () =>
    request('/api/whatsapp/disconnect', { method: 'POST' }),
  whatsappReconnect: () =>
    request('/api/whatsapp/reconnect', { method: 'POST' }),
}
