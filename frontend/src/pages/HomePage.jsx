import { Link } from 'react-router-dom'
import { BrandMark } from '../components/BrandMark'
import { useAuth } from '../AuthContext'
import { mainNav } from '../lib/nav'

function firstName(fullName) {
  if (!fullName?.trim()) return 'Sabrina'
  return fullName.trim().split(/\s+/)[0]
}

export default function HomePage() {
  const { user } = useAuth()
  const welcomeName = firstName(user?.name)

  return (
    <div className="agenda-surface animate-fade">
      <div className="home-welcome">
        <BrandMark href={null} size="home" />
        <div>
          <p className="font-brand">Bem-vinda, {welcomeName}</p>
          <p>Sabrina Decker · nail designer — escolha por onde começar</p>
        </div>
      </div>

      <ul className="nav-grid">
        {mainNav.map((item, i) => (
          <li key={item.href}>
            <Link to={item.href} className={`nav-card tone-${i % 3}`}>
              <div>
                <h2 className="font-display">{item.label}</h2>
                <p>{item.description}</p>
              </div>
              <span className="open-hint">Abrir →</span>
            </Link>
          </li>
        ))}
      </ul>
    </div>
  )
}
