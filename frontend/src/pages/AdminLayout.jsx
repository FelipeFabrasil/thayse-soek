import { Link, Outlet, useLocation, useSearchParams } from 'react-router-dom'
import { BrandMark } from '../components/BrandMark'
import { useAuth } from '../AuthContext'
import { agendaHref } from '../lib/nav'

function backHref(pathname, searchParams) {
  // From novo/editar (or any /agenda/… child), return to the same agenda view.
  if (pathname.startsWith('/agenda/')) {
    return agendaHref({
      date: searchParams.get('data'),
      vista: searchParams.get('vista'),
    })
  }
  return '/'
}

export default function AdminLayout() {
  const { user, logout } = useAuth()
  const location = useLocation()
  const [searchParams] = useSearchParams()
  const isHome = location.pathname === '/'
  const backTo = backHref(location.pathname, searchParams)

  return (
    <div className="app-frame">
      <header className="app-header">
        <div className="app-header-inner">
          <Link to="/" className="brand-link">
            <BrandMark href={null} />
            <span className="font-brand brand-name">Thayse Soek</span>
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
          <Link to={backTo} className="back-link">
            <span aria-hidden>←</span>
            Voltar
          </Link>
        ) : null}
        <Outlet />
      </main>
    </div>
  )
}
