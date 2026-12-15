import { Link } from 'react-router-dom'

export function PageHeader({ title, subtitle, actions }) {
  return (
    <div className="page-header">
      <div className="page-header-copy">
        <h1 className="font-display">{title}</h1>
        {subtitle ? <p>{subtitle}</p> : null}
      </div>
      {actions ? <div className="page-actions">{actions}</div> : null}
    </div>
  )
}

export function Button({ children, variant = 'primary', className = '', ...props }) {
  return (
    <button className={`btn btn-${variant} ${className}`.trim()} {...props}>
      {children}
    </button>
  )
}

export function ButtonLink({ href, children, variant = 'primary', className = '' }) {
  return (
    <Link to={href} className={`btn btn-${variant} ${className}`.trim()}>
      {children}
    </Link>
  )
}

export function Field({ label, children, hint, error }) {
  return (
    <label className="field">
      <span className="field-label">{label}</span>
      {children}
      {hint ? <span className="field-hint">{hint}</span> : null}
      {error ? <span className="field-error">{error}</span> : null}
    </label>
  )
}

export function Alert({ children, tone = 'warn' }) {
  return <div className={`alert alert-${tone}`}>{children}</div>
}

export function EmptyState({ message, action }) {
  return (
    <div className="empty-state">
      <p>{message}</p>
      {action ? <div className="page-actions">{action}</div> : null}
    </div>
  )
}

export function SkeletonList() {
  return (
    <div className="skeleton-list" aria-hidden>
      {[1, 2, 3, 4].map((i) => (
        <div key={i} className="skeleton-row" />
      ))}
    </div>
  )
}

export function StatusPill({ status }) {
  const map = {
    SCHEDULED: { label: 'Agendado', tone: 'warn' },
    CANCELLED: { label: 'Cancelado', tone: 'danger' },
    COMPLETED: { label: 'Concluído', tone: 'ok' },
    ativo: { label: 'Ativo', tone: 'ok' },
    inativo: { label: 'Inativo', tone: 'muted' },
  }
  const item = map[status] || { label: status, tone: 'muted' }
  return <span className={`status-pill status-${item.tone}`}>{item.label}</span>
}
