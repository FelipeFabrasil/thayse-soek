/** Main areas — home cards and header context. */
export const mainNav = [
  {
    href: '/agenda',
    label: 'Agenda',
    description: 'Calendário, dia, semana e mês',
  },
  {
    href: '/agenda-pessoal',
    label: 'Agenda pessoal',
    description: 'Bloquear dias e horários seus',
  },
  {
    href: '/clientes',
    label: 'Clientes',
    description: 'Cadastro e WhatsApp',
  },
  {
    href: '/servicos',
    label: 'Serviços',
    description: 'Catálogo e preço',
  },
  {
    href: '/whatsapp',
    label: 'WhatsApp',
    description: 'Conectar número e ver status',
  },
]

function agendaQuery({ date, vista, clientId } = {}) {
  const q = new URLSearchParams()
  if (date) q.set('data', date)
  if (vista === 'semana' || vista === 'mes') q.set('vista', vista)
  if (clientId) q.set('cliente', clientId)
  return q
}

/** `/agenda` with optional date + week/month vista preserved. */
export function agendaHref({ date, vista } = {}) {
  const qs = agendaQuery({ date, vista }).toString()
  return qs ? `/agenda?${qs}` : '/agenda'
}

export function appointmentNewHref({ date, vista, clientId } = {}) {
  const qs = agendaQuery({ date, vista, clientId }).toString()
  return qs ? `/agenda/novo?${qs}` : '/agenda/novo'
}

export function appointmentEditHref(id, { date, vista } = {}) {
  const qs = agendaQuery({ date, vista }).toString()
  return qs ? `/agenda/${id}/editar?${qs}` : `/agenda/${id}/editar`
}
