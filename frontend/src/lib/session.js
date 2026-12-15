export const TOKEN_KEY = 'sd_token'
export const USER_KEY = 'sd_user'
export const SESSION_EXPIRED_EVENT = 'sd:session-expired'

export function getStoredToken() {
  return localStorage.getItem(TOKEN_KEY)
}

export function persistStoredSession(token, user) {
  localStorage.setItem(TOKEN_KEY, token)
  localStorage.setItem(USER_KEY, JSON.stringify(user))
}

export function clearStoredSession() {
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(USER_KEY)
}

export function notifySessionExpired() {
  clearStoredSession()
  window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT))
}
