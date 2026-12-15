import { useState } from 'react'
import { Navigate, useSearchParams } from 'react-router-dom'
import { BrandMark } from '../components/BrandMark'
import { PasswordField } from '../components/PasswordField'
import { Alert, Button, Field } from '../components/ui'
import { useAuth } from '../AuthContext'
import { safeNextPath } from '../lib/authRedirect'

const DEFAULT_USERNAME = 'Sabrina Decker'

export default function LoginPage() {
  const { isAuthenticated, login, setupPassword, resetPassword, checkPasswordStatus } = useAuth()
  const [searchParams] = useSearchParams()
  const afterLogin = safeNextPath(searchParams.get('next'), '/')
  const [step, setStep] = useState('username') // username | login | setup | reset
  const [username, setUsername] = useState(DEFAULT_USERNAME)
  const [password, setPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [inviteCode, setInviteCode] = useState('')
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)

  if (isAuthenticated) {
    return <Navigate to={afterLogin} replace />
  }

  function clearSecrets() {
    setPassword('')
    setConfirmPassword('')
    setInviteCode('')
  }

  function backToUsername() {
    setStep('username')
    clearSecrets()
    setError('')
  }

  async function onContinueUsername(event) {
    event.preventDefault()
    setError('')
    setLoading(true)
    try {
      const needsSetup = await checkPasswordStatus(username)
      clearSecrets()
      setStep(needsSetup ? 'setup' : 'login')
    } catch (err) {
      setError(err.message || 'Não foi possível verificar o usuário')
    } finally {
      setLoading(false)
    }
  }

  async function onLogin(event) {
    event.preventDefault()
    setError('')
    setLoading(true)
    try {
      await login(username, password)
    } catch (err) {
      setError(err.message || 'Credenciais inválidas')
    } finally {
      setLoading(false)
    }
  }

  async function onSetup(event) {
    event.preventDefault()
    setError('')
    if (password.length < 8) {
      setError('A senha deve ter pelo menos 8 caracteres')
      return
    }
    if (password !== confirmPassword) {
      setError('As senhas não coincidem')
      return
    }
    setLoading(true)
    try {
      await setupPassword(username, inviteCode, password)
    } catch (err) {
      setError(err.message || 'Não foi possível criar a senha')
    } finally {
      setLoading(false)
    }
  }

  async function onReset(event) {
    event.preventDefault()
    setError('')
    if (password.length < 8) {
      setError('A senha deve ter pelo menos 8 caracteres')
      return
    }
    if (password !== confirmPassword) {
      setError('As senhas não coincidem')
      return
    }
    setLoading(true)
    try {
      await resetPassword(username, inviteCode, password)
    } catch (err) {
      setError(err.message || 'Não foi possível redefinir a senha')
    } finally {
      setLoading(false)
    }
  }

  const subtitle =
    step === 'setup'
      ? 'Criar senha'
      : step === 'reset'
        ? 'Redefinir senha'
        : 'Acesso da dona'

  return (
    <div className="login-page">
      <div className="login-wrap animate-rise">
        <div className="login-hero">
          <BrandMark href={null} size="login" className="animate-brand" />
          <h1 className="sr-only">Sabrina Decker</h1>
          <p className="login-sub">{subtitle}</p>
        </div>

        {step === 'username' ? (
          <form onSubmit={onContinueUsername} className="login-form">
            <Field label="Usuário">
              <input
                className="input"
                type="text"
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                required
                autoComplete="username"
                autoFocus
              />
            </Field>
            {error ? <Alert tone="error">{error}</Alert> : null}
            <Button type="submit" className="btn-primary" disabled={loading} style={{ width: '100%' }}>
              {loading ? 'Verificando…' : 'Continuar'}
            </Button>
          </form>
        ) : null}

        {step === 'login' ? (
          <form onSubmit={onLogin} className="login-form">
            <Field label="Usuário">
              <input className="input" type="text" value={username} readOnly autoComplete="username" />
            </Field>
            <PasswordField
              label="Senha"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              autoComplete="current-password"
              autoFocus
            />
            {error ? <Alert tone="error">{error}</Alert> : null}
            <Button type="submit" className="btn-primary" disabled={loading} style={{ width: '100%' }}>
              {loading ? 'Entrando…' : 'Entrar'}
            </Button>
            <button
              type="button"
              className="login-link"
              onClick={() => {
                clearSecrets()
                setError('')
                setStep('reset')
              }}
            >
              Esqueci minha senha
            </button>
            <button type="button" className="login-link muted" onClick={backToUsername}>
              Trocar usuário
            </button>
          </form>
        ) : null}

        {step === 'setup' ? (
          <form onSubmit={onSetup} className="login-form">
            <p className="login-hint">
              Primeiro acesso: use o código de convite e escolha a senha que quiser.
            </p>
            <Field label="Usuário">
              <input className="input" type="text" value={username} readOnly autoComplete="username" />
            </Field>
            <Field label="Código de convite">
              <input
                className="input"
                type="text"
                value={inviteCode}
                onChange={(e) => setInviteCode(e.target.value)}
                required
                autoComplete="one-time-code"
                autoFocus
              />
            </Field>
            <PasswordField
              label="Nova senha"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              autoComplete="new-password"
              minLength={8}
              hint="Mínimo de 8 caracteres"
            />
            <PasswordField
              label="Confirmar senha"
              value={confirmPassword}
              onChange={(e) => setConfirmPassword(e.target.value)}
              autoComplete="new-password"
              minLength={8}
            />
            {error ? <Alert tone="error">{error}</Alert> : null}
            <Button type="submit" className="btn-primary" disabled={loading} style={{ width: '100%' }}>
              {loading ? 'Salvando…' : 'Criar senha e entrar'}
            </Button>
            <button type="button" className="login-link muted" onClick={backToUsername}>
              Trocar usuário
            </button>
          </form>
        ) : null}

        {step === 'reset' ? (
          <form onSubmit={onReset} className="login-form">
            <p className="login-hint">
              Use o mesmo código de convite do primeiro acesso para criar uma nova senha.
            </p>
            <Field label="Usuário">
              <input className="input" type="text" value={username} readOnly autoComplete="username" />
            </Field>
            <Field label="Código de convite">
              <input
                className="input"
                type="text"
                value={inviteCode}
                onChange={(e) => setInviteCode(e.target.value)}
                required
                autoComplete="one-time-code"
                autoFocus
              />
            </Field>
            <PasswordField
              label="Nova senha"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              autoComplete="new-password"
              minLength={8}
              hint="Mínimo de 8 caracteres"
            />
            <PasswordField
              label="Confirmar senha"
              value={confirmPassword}
              onChange={(e) => setConfirmPassword(e.target.value)}
              autoComplete="new-password"
              minLength={8}
            />
            {error ? <Alert tone="error">{error}</Alert> : null}
            <Button type="submit" className="btn-primary" disabled={loading} style={{ width: '100%' }}>
              {loading ? 'Salvando…' : 'Redefinir senha e entrar'}
            </Button>
            <button
              type="button"
              className="login-link muted"
              onClick={() => {
                clearSecrets()
                setError('')
                setStep('login')
              }}
            >
              Voltar ao login
            </button>
          </form>
        ) : null}
      </div>
    </div>
  )
}
