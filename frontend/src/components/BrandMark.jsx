import { Link } from 'react-router-dom'

const LOGO_SRC = '/sabrina-decker-logo.jpg'

const sizes = {
  header: { width: 44, height: 44, className: 'brand-avatar' },
  home: { width: 72, height: 72, className: 'brand-avatar home' },
  login: { width: 280, height: 280, className: 'brand-avatar login' },
}

export function BrandMark({ href = '/', size = 'header', className = '' }) {
  const dims = sizes[size] || sizes.header
  const img = (
    <img
      src={LOGO_SRC}
      alt="Sabrina Decker Nails"
      className={dims.className}
      width={dims.width}
      height={dims.height}
    />
  )

  if (href === null) {
    return <span className={className}>{img}</span>
  }

  return (
    <Link to={href} className={`brand-link ${className}`.trim()}>
      {img}
    </Link>
  )
}

export function BrandWordmark({ compact = false }) {
  return (
    <span className="block">
      <span className={`font-brand brand-name${compact ? '' : ''}`}>Sabrina Decker</span>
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
          Nail Designer
        </span>
      ) : null}
    </span>
  )
}
