import { useState } from 'react'
import { Link } from 'react-router-dom'
import { PasswordField } from '../components/PasswordField'
import { Alert, Button, PageHeader } from '../components/ui'
import { useAuth } from '../AuthContext'

export default function AccountPage() {
  const { changePassword } = useAuth()
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')
  const [loading, setLoading] = useState(false)

  async function onSubmit(event) {
    event.preventDefault()
    setError('')
    setSuccess('')
    if (newPassword.length < 8) {
      setError('A nova senha deve ter pelo menos 8 caracteres')
      return
    }
    if (newPassword !== confirmPassword) {
      setError('As senhas não coincidem')
      return
    }
    setLoading(true)
    try {
      await changePassword(currentPassword, newPassword)
      setCurrentPassword('')
      setNewPassword('')
      setConfirmPassword('')
      setSuccess('Senha alterada com sucesso.')
    } catch (err) {
      setError(err.message || 'Não foi possível alterar a senha')
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="agenda-surface animate-fade">
      <PageHeader
        title="Conta"
        subtitle="Altere a senha enquanto estiver logada. Se esquecer, use o código de convite na tela de login."
      />

      <div className="account-whatsapp-card card">
        <div>
          <h2 className="font-display account-whatsapp-title">WhatsApp</h2>
          <p className="muted">
            Conecte o número da Sabrina para enviar a agenda e os lembretes automáticos de 24h.
          </p>
        </div>
        <Link to="/whatsapp" className="btn btn-primary">
          Conectar WhatsApp
        </Link>
      </div>

      <form onSubmit={onSubmit} className="account-form card">
        <PasswordField
          label="Senha atual"
          value={currentPassword}
          onChange={(e) => setCurrentPassword(e.target.value)}
          autoComplete="current-password"
        />
        <PasswordField
          label="Nova senha"
          value={newPassword}
          onChange={(e) => setNewPassword(e.target.value)}
          autoComplete="new-password"
          minLength={8}
          hint="Mínimo de 8 caracteres"
        />
        <PasswordField
          label="Confirmar nova senha"
          value={confirmPassword}
          onChange={(e) => setConfirmPassword(e.target.value)}
          autoComplete="new-password"
          minLength={8}
        />
        {error ? <Alert tone="error">{error}</Alert> : null}
        {success ? <Alert tone="ok">{success}</Alert> : null}
        <Button type="submit" className="btn-primary" disabled={loading}>
          {loading ? 'Salvando…' : 'Alterar senha'}
        </Button>
      </form>
    </div>
  )
}
