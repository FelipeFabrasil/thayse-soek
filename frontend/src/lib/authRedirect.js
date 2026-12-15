/** Safe in-app path for post-login redirect (?next=/whatsapp). */
export function safeNextPath(raw, fallback = '/') {
  if (!raw || typeof raw !== 'string') return fallback
  const value = raw.trim()
  if (!value.startsWith('/') || value.startsWith('//') || value.includes('://')) {
    return fallback
  }
  return value
}

export function loginPathFor(targetPath) {
  const next = safeNextPath(targetPath, '/')
  if (next === '/') return '/login'
  return `/login?next=${encodeURIComponent(next)}`
}
