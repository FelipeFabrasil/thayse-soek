import { Link, Outlet, useLocation } from 'react-router-dom'
import { BrandMark } from '../components/BrandMark'
import { useAuth } from '../AuthContext'

export default function AdminLayout() {
  const { user, logout } = useAuth()
  const location = useLocation()
  const isHome = location.pathname === '/'

  return (
    <div className="app-frame">
      <header className="app-header">
        <div className="app-header-inner">
          <Link to="/" className="brand-link">
            <BrandMark href={null} />
            <span className="font-brand brand-name">Sabrina Decker</span>
          </Link>
          <div className="header-actions">
            <span className="header-user">{user?.name || 'Dona'}</span>
            <Link to="/whatsapp" className="btn btn-ghost">
              WhatsApp
            </Link>
            <Link to="/conta" className="btn btn-ghost">
              Conta
            </Link>
            <button type="button" className="btn btn-ghost" onClick={logout}>
              Sair
            </button>
          </div>
        </div>
      </header>

      <main className="app-main">
        {!isHome ? (
          <Link to="/" className="back-link">
            <span aria-hidden>←</span>
            Voltar
          </Link>
        ) : null}
        <Outlet />
      </main>
    </div>
  )
}
