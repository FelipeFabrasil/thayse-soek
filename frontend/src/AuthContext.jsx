import { createContext, useContext, useEffect, useMemo, useState } from 'react'
import { api } from './api'
import {
  SESSION_EXPIRED_EVENT,
  USER_KEY,
  clearStoredSession,
  getStoredToken,
  persistStoredSession,
} from './lib/session'

const AuthContext = createContext(null)

function persistSession(result, setToken, setUser) {
  const user = { username: result.username, name: result.name }
  persistStoredSession(result.token, user)
  setToken(result.token)
  setUser(user)
  return result
}

export function AuthProvider({ children }) {
  const [token, setToken] = useState(() => getStoredToken())
  const [user, setUser] = useState(() => {
    const raw = localStorage.getItem(USER_KEY)
    return raw ? JSON.parse(raw) : null
  })

  useEffect(() => {
    function onExpired() {
      setToken(null)
      setUser(null)
    }
    window.addEventListener(SESSION_EXPIRED_EVENT, onExpired)
    return () => window.removeEventListener(SESSION_EXPIRED_EVENT, onExpired)
  }, [])

  const value = useMemo(
    () => ({
      token,
      user,
      isAuthenticated: Boolean(token),
      async checkPasswordStatus(username) {
        const result = await api.authStatus(username)
        return Boolean(result?.needsPasswordSetup)
      },
      async login(username, password) {
        const result = await api.login(username, password)
        return persistSession(result, setToken, setUser)
      },
      async setupPassword(username, inviteCode, password) {
        const result = await api.setupPassword(username, inviteCode, password)
        return persistSession(result, setToken, setUser)
      },
      async resetPassword(username, inviteCode, password) {
        const result = await api.resetPassword(username, inviteCode, password)
        return persistSession(result, setToken, setUser)
      },
      async changePassword(currentPassword, newPassword) {
        await api.changePassword(currentPassword, newPassword)
      },
      logout() {
        clearStoredSession()
        setToken(null)
        setUser(null)
      },
    }),
    [token, user],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) {
    throw new Error('useAuth must be used within AuthProvider')
  }
  return ctx
}
