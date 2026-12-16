import { Link } from 'react-router-dom'

/** Full wordmark + monogram (login / wide). */
const LOGO_FULL = '/thayse-soek-logo.png'
/** Monogram ts + eye (header / home circular mark). */
const LOGO_MARK = '/thayse-soek-mark.png'

const sizes = {
  header: { width: 44, height: 44, className: 'brand-avatar', src: LOGO_MARK },
  home: { width: 72, height: 72, className: 'brand-avatar home', src: LOGO_MARK },
  // Full wordmark is 944×352 — keep native ratio; dark frame CSS handles contrast on light login.
  login: { width: 944, height: 352, className: 'brand-avatar login', src: LOGO_FULL },
}

export function BrandMark({ href = '/', size = 'header', className = '' }) {
  const dims = sizes[size] || sizes.header
  const img = (
    <img
      src={dims.src}
      alt="Thayse Soek Lash Designer"
      className={dims.className}
      width={dims.width}
      height={dims.height}
      decoding="async"
    />
  )

  const wrapped =
    size === 'login' ? (
      <span className="login-brand-frame">{img}</span>
    ) : (
      img
    )

  if (href === null) {
    return <span className={className}>{wrapped}</span>
  }

  return (
    <Link to={href} className={`brand-link ${className}`.trim()}>
      {wrapped}
    </Link>
  )
}

export function BrandWordmark({ compact = false }) {
  return (
    <span className="block">
      <span className={`font-brand brand-name${compact ? '' : ''}`}>Thayse Soek</span>
      {!compact ? (
        <span
          style={{
            display: 'block',
            marginTop: 6,
            fontSize: 10,
            fontWeight: 500,
            letterSpacing: '0.2em',
            textTransform: 'uppercase',
            color: 'var(--muted)',
          }}
        >
          Lash Designer
        </span>
      ) : null}
    </span>
  )
}
