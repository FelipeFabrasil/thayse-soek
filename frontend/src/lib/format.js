const weekdays = [
  'domingo',
  'segunda',
  'terça',
  'quarta',
  'quinta',
  'sexta',
  'sábado',
]

const monthsLong = [
  'janeiro',
  'fevereiro',
  'março',
  'abril',
  'maio',
  'junho',
  'julho',
  'agosto',
  'setembro',
  'outubro',
  'novembro',
  'dezembro',
]

const weekdaysShort = ['DOM', 'SEG', 'TER', 'QUA', 'QUI', 'SEX', 'SÁB']

export function parseLocal(iso) {
  if (!iso) return new Date(NaN)
  if (iso.endsWith('Z') || /[+-]\d{2}:\d{2}$/.test(iso)) {
    return new Date(iso)
  }
  return new Date(iso.replace(' ', 'T'))
}

export function toInputDate(d) {
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

export function toInputTime(d) {
  return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
}

export function formatMonthYearUpper(d) {
  return `${monthsLong[d.getMonth()].toUpperCase()} ${d.getFullYear()}`
}

export function weekdayShort(d) {
  return weekdaysShort[d.getDay()]
}

export function isSameDay(a, b) {
  return toInputDate(a) === toInputDate(b)
}

export function dayBounds(d) {
  const start = new Date(d)
  start.setHours(0, 0, 0, 0)
  return { start, end: addDays(start, 1) }
}

export function overlapsDay(rangeStart, rangeEnd, day) {
  const { start, end } = dayBounds(day)
  return rangeStart < end && rangeEnd > start
}

export function formatDateLong(d) {
  const wd = weekdays[d.getDay()]
  return `${wd}, ${d.getDate()} de ${monthsLong[d.getMonth()]} de ${d.getFullYear()}`
}

export function formatTime(d) {
  return toInputTime(d)
}

export function blocksOnDay(blocks, day) {
  const key = toInputDate(day)
  return (blocks || []).filter((block) => block.date === key)
}

export function formatBlockWhen(block) {
  if (block?.allDay) return 'Dia inteiro'
  const start = String(block?.startTime || '').slice(0, 5)
  const end = String(block?.endTime || '').slice(0, 5)
  if (start && end) return `${start}–${end}`
  return 'Horário bloqueado'
}

export function formatBlockLabel(block) {
  const reason = block?.reason ? ` · ${block.reason}` : ''
  return `Bloqueio pessoal · ${formatBlockWhen(block)}${reason}`
}

export function dayHasFullBlock(blocks, day) {
  return blocksOnDay(blocks, day).some((block) => block.allDay)
}

export function formatMoney(value) {
  if (value == null || value === '') return '—'
  return Number(value).toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' })
}

/** Copy plain text — same fallback pattern used for WhatsApp paste flows. */
export async function copyText(text) {
  if (navigator.clipboard?.writeText) {
    await navigator.clipboard.writeText(text)
    return
  }
  const area = document.createElement('textarea')
  area.value = text
  area.setAttribute('readonly', '')
  area.style.position = 'fixed'
  area.style.left = '-9999px'
  document.body.appendChild(area)
  area.select()
  const ok = document.execCommand('copy')
  area.remove()
  if (!ok) throw new Error('Não foi possível copiar')
}

/** Digits-only phone for wa.me links (assumes Brazil when 10–11 digits). */
export function whatsappDigits(phone) {
  const digits = String(phone || '').replace(/\D/g, '')
  if (!digits) return ''
  if (digits.startsWith('55')) return digits
  if (digits.length === 10 || digits.length === 11) return `55${digits}`
  return digits
}

export function whatsappShareUrl(phone, text) {
  const digits = whatsappDigits(phone)
  const encoded = encodeURIComponent(text || '')
  if (!digits) return `https://wa.me/?text=${encoded}`
  return `https://wa.me/${digits}?text=${encoded}`
}

/** Agenda confirmation text aligned with backend batch WhatsApp message. */
export function formatAgendaConfirmationText(clientName, appointments) {
  const lines = [
    `Olá ${clientName}! Seus horários com Thayse Soek foram confirmados:`,
    '',
  ]
  const sorted = [...(appointments || [])].sort(
    (a, b) => parseLocal(a.startsAt) - parseLocal(b.startsAt),
  )
  for (const appointment of sorted) {
    const start = parseLocal(appointment.startsAt)
    const date = start.toLocaleDateString('pt-BR', {
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
    })
    const time = formatTime(start)
    lines.push(`• ${date} às ${time} — ${appointment.serviceName}`)
  }
  lines.push(
    '',
    '🌸 AVISO IMPORTANTE',
    '',
    'Queridas clientes, peço a colaboração de vocês:',
    '',
    '* Cancelamento com menos de 24h: taxa de 50%.',
    '* Atraso acima de 10 minutos: o atendimento pode ser cancelado, com cobrança da taxa.',
    '* Pagamento após o procedimento: Pix, dinheiro, crédito ou débito.',
    '',
    'Obrigada pela compreensão! ❤️',
    'Thayse Soek – Lash Designer',
  )
  return lines.join('\n')
}

/** Plain-text price list for WhatsApp / clipboard paste. */
export function formatPriceCatalogText(services) {
  const active = (services || [])
    .filter((s) => s.active)
    .slice()
    .sort((a, b) => String(a.name).localeCompare(String(b.name), 'pt-BR'))
  const lines = [
    'Thayse Soek',
    'Tabela de Valores',
    '',
    'Cada detalhe, uma extensão da sua beleza.',
    '',
  ]

  if (active.length === 0) {
    lines.push('Nenhum serviço ativo no momento.')
  } else {
    for (const service of active) {
      const price =
        service.price == null || service.price === ''
          ? 'Sob consulta'
          : Number(service.price).toLocaleString('pt-BR', {
              style: 'currency',
              currency: 'BRL',
            })
      lines.push(`${service.name} — ${price}`)
    }
  }

  lines.push('', 'Obrigada pela confiança!')
  return lines.join('\n')
}

export function startOfWeek(d) {
  const result = new Date(d)
  const day = result.getDay()
  const diff = day === 0 ? -6 : 1 - day
  result.setDate(result.getDate() + diff)
  result.setHours(0, 0, 0, 0)
  return result
}

export function startOfMonth(d) {
  return new Date(d.getFullYear(), d.getMonth(), 1)
}

export function addMonths(d, n) {
  return new Date(d.getFullYear(), d.getMonth() + n, 1)
}

export function addDays(d, n) {
  const result = new Date(d)
  result.setDate(result.getDate() + n)
  return result
}

/** Monday-first month grid cells (includes leading/trailing days). */
export function buildMonthCells(monthStart) {
  const year = monthStart.getFullYear()
  const month = monthStart.getMonth()
  const first = new Date(year, month, 1)
  const startPad = (first.getDay() + 6) % 7
  const daysInMonth = new Date(year, month + 1, 0).getDate()
  const cells = []
  for (let i = 0; i < startPad; i += 1) {
    cells.push(addDays(first, i - startPad))
  }
  for (let d = 1; d <= daysInMonth; d += 1) {
    cells.push(new Date(year, month, d))
  }
  while (cells.length % 7 !== 0) {
    const last = cells[cells.length - 1]
    cells.push(addDays(last, 1))
  }
  return cells
}

export function rangesOverlap(aStart, aEnd, bStart, bEnd) {
  return aStart < bEnd && aEnd > bStart
}

export function formatDateTime(value) {
  if (!value) return '—'
  const d = parseLocal(value)
  return d.toLocaleString('pt-BR', {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  })
}

export function appointmentStatusLabel(status) {
  switch (status) {
    case 'SCHEDULED':
      return 'Agendado'
    case 'CANCELLED':
      return 'Cancelado'
    case 'COMPLETED':
      return 'Concluído'
    default:
      return status
  }
}
