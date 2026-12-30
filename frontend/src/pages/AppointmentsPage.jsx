import { useEffect, useMemo, useState } from 'react'
import { Link, useLocation, useSearchParams } from 'react-router-dom'
import { api } from '../api'
import { Alert, Button, ButtonLink, EmptyState, SkeletonList, StatusPill } from '../components/ui'
import {
  addDays,
  addMonths,
  appointmentStatusLabel,
  blocksOnDay,
  buildMonthCells,
  dayHasFullBlock,
  formatBlockLabel,
  formatBlockWhen,
  formatMonthYearUpper,
  formatTime,
  isSameDay,
  overlapsDay,
  parseLocal,
  startOfMonth,
  startOfWeek,
  toInputDate,
  weekdayShort,
} from '../lib/format'
import { agendaHref, appointmentEditHref, appointmentNewHref } from '../lib/nav'

function cardTone(status, index) {
  if (status === 'COMPLETED') return 'completed'
  if (status === 'CANCELLED') return 'cancelled'
  return ['tone-a', 'tone-b', 'tone-c', 'tone-d'][index % 4]
}

function parseVista(value) {
  if (value === 'semana' || value === 'mes') return value
  return 'dia'
}

export default function AppointmentsPage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const location = useLocation()
  const vista = parseVista(searchParams.get('vista'))
  const dateParam = searchParams.get('data')
  const current = dateParam ? parseLocal(`${dateParam}T12:00:00`) : new Date()
  const today = useMemo(() => new Date(), [])

  const [items, setItems] = useState([])
  const [blocks, setBlocks] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [info, setInfo] = useState('')

  useEffect(() => {
    if (location.state?.batchInfo) {
      setInfo(location.state.batchInfo)
      window.history.replaceState({}, document.title)
    }
  }, [location.state])

  const weekStart = useMemo(() => startOfWeek(current), [dateParam]) // eslint-disable-line react-hooks/exhaustive-deps
  const weekDays = useMemo(
    () => Array.from({ length: 7 }, (_, i) => addDays(weekStart, i)),
    [weekStart],
  )
  const monthStart = useMemo(() => startOfMonth(current), [dateParam]) // eslint-disable-line react-hooks/exhaustive-deps
  const monthCells = useMemo(() => buildMonthCells(monthStart), [monthStart])

  function setDate(d, nextVista = vista) {
    const q = new URLSearchParams()
    q.set('data', toInputDate(d))
    if (nextVista === 'semana' || nextVista === 'mes') q.set('vista', nextVista)
    setSearchParams(q)
  }

  async function load() {
    setLoading(true)
    setError('')
    try {
      const [appointments, personalBlocks] = await Promise.all([
        api.listAppointments(),
        api.listPersonalBlocks(),
      ])
      setItems(appointments)
      setBlocks(personalBlocks)
    } catch (err) {
      setError(err.message || 'Não foi possível carregar a agenda')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    load()
  }, [])

  // Cancelados ficam na agenda (histórico); excluídos somem no backend e não retornam na listagem.
  const countsByDay = useMemo(() => {
    const map = {}
    const days = vista === 'mes' ? monthCells : weekDays
    for (const day of days) {
      const key = toInputDate(day)
      let n = 0
      for (const a of items) {
        if (overlapsDay(parseLocal(a.startsAt), parseLocal(a.endsAt), day)) n += 1
      }
      if (n > 0) map[key] = n
    }
    return map
  }, [items, weekDays, monthCells, vista])

  const dayLabel = isSameDay(current, today) ? 'HOJE' : weekdayShort(current)
  const monthLabel = formatMonthYearUpper(monthStart)
  const headerTitle =
    vista === 'mes' ? monthLabel : vista === 'semana' ? 'SEMANA' : dayLabel
  const viewingCurrentMonth =
    monthStart.getFullYear() === today.getFullYear() && monthStart.getMonth() === today.getMonth()

  async function handleCancel(id) {
    if (
      !window.confirm(
        'Cancelar este agendamento? Ele permanece na agenda como histórico da cliente (status Cancelado).',
      )
    ) {
      return
    }
    setError('')
    setInfo('')
    try {
      await api.cancelAppointment(id)
      setInfo('Agendamento cancelado. Continua visível na agenda como histórico.')
      await load()
    } catch (err) {
      setError(err.message)
    }
  }

  async function handleDelete(id) {
    if (
      !window.confirm(
        'Excluir este agendamento permanentemente? Ele sai da agenda e não aparece mais.',
      )
    ) {
      return
    }
    setError('')
    setInfo('')
    try {
      await api.deleteAppointment(id)
      setInfo('Agendamento excluído.')
      await load()
    } catch (err) {
      setError(err.message)
    }
  }

  async function handleReminder(id) {
    setError('')
    setInfo('')
    try {
      const result = await api.sendReminder(id)
      if (result.mode === 'stub') {
        setInfo(`Stub OK: ${result.detail}`)
      } else if (result.sent) {
        setInfo(`Lembrete enviado (${result.mode}).`)
      } else if (result.mode === 'disconnected') {
        setError(
          result.detail ||
            'WhatsApp desconectado. Abra Conta → Conectar WhatsApp e escaneie o QR.',
        )
      } else {
        setError(`Falha no envio: ${result.detail || 'tente de novo'}`)
      }
      await load()
    } catch (err) {
      setError(err.message)
    }
  }

  function stepBack() {
    if (vista === 'mes') setDate(addMonths(monthStart, -1), 'mes')
    else setDate(addDays(weekStart, -7), vista)
  }

  function stepForward() {
    if (vista === 'mes') setDate(addMonths(monthStart, 1), 'mes')
    else setDate(addDays(weekStart, 7), vista)
  }

  const dayItems = items
    .filter((a) => overlapsDay(parseLocal(a.startsAt), parseLocal(a.endsAt), current))
    .sort((a, b) => parseLocal(a.startsAt) - parseLocal(b.startsAt))
  const dayBlocks = blocksOnDay(blocks, current)
  const dayFullyBlocked = dayHasFullBlock(blocks, current)

  return (
    <div className="agenda-surface animate-fade" style={{ paddingBottom: 96 }}>
      <header className="agenda-toolbar">
        <div>
          <p className="eyebrow">
            {vista === 'mes' ? 'CALENDÁRIO' : formatMonthYearUpper(current)}
          </p>
          <h1 className="font-display">{headerTitle}</h1>
          <p className="muted">Thayse Soek · agenda</p>
          <p style={{ margin: '8px 0 0' }}>
            <Link to="/agenda-pessoal" className="btn btn-secondary">
              Agenda pessoal
            </Link>
          </p>
        </div>
        <div className="agenda-controls" role="toolbar" aria-label="Controles da agenda">
          <div
            className={`agenda-nav${vista === 'mes' ? ' is-month' : ''}`}
            role="group"
            aria-label={vista === 'mes' ? 'Navegação do mês' : 'Navegação de data'}
          >
            <Button
              variant="secondary"
              aria-label={vista === 'mes' ? 'Mês anterior' : 'Anterior'}
              onClick={stepBack}
            >
              ◀
            </Button>
            {vista === 'mes' ? (
              <div className="agenda-nav-center">
                <p className="agenda-month-label" aria-live="polite">
                  {monthLabel}
                </p>
                <Button
                  variant={viewingCurrentMonth ? 'secondary' : 'primary'}
                  title="Voltar para o mês atual"
                  onClick={() => setDate(new Date(), 'mes')}
                >
                  Hoje
                </Button>
              </div>
            ) : (
              <Button variant="secondary" onClick={() => setDate(new Date(), 'dia')}>
                Hoje
              </Button>
            )}
            <Button
              variant="secondary"
              aria-label={vista === 'mes' ? 'Próximo mês' : 'Próximo'}
              onClick={stepForward}
            >
              ▶
            </Button>
          </div>
          <div className="agenda-vista" role="group" aria-label="Vista da agenda">
            <Button
              variant={vista === 'dia' ? 'primary' : 'secondary'}
              aria-pressed={vista === 'dia'}
              onClick={() => setDate(current, 'dia')}
            >
              Dia
            </Button>
            <Button
              variant={vista === 'semana' ? 'primary' : 'secondary'}
              aria-pressed={vista === 'semana'}
              onClick={() => setDate(current, 'semana')}
            >
              Semana
            </Button>
            <Button
              variant={vista === 'mes' ? 'primary' : 'secondary'}
              aria-pressed={vista === 'mes'}
              onClick={() => setDate(current, 'mes')}
            >
              Mês
            </Button>
          </div>
        </div>
      </header>

      {vista !== 'mes' ? (
        <div className="week-strip">
          {weekDays.map((day) => {
            const key = toInputDate(day)
            const selected = isSameDay(day, current)
            const count = countsByDay[key] || 0
            return (
              <button
                key={key}
                type="button"
                className={`day-chip${selected ? ' selected' : ''}${dayHasFullBlock(blocks, day) ? ' blocked' : ''}`}
                aria-pressed={selected}
                onClick={() => setDate(day, 'dia')}
              >
                <span className="wd">{weekdayShort(day)}</span>
                <span className="dn">{day.getDate()}</span>
                <span className="dots">
                  {dayHasFullBlock(blocks, day) ? (
                    <span className="block-mark" title="Dia bloqueado">
                      —
                    </span>
                  ) : count > 0 ? (
                    Array.from({ length: Math.min(count, 3) }).map((_, i) => (
                      <span key={i} className="dot" />
                    ))
                  ) : null}
                </span>
              </button>
            )
          })}
        </div>
      ) : null}

      {info ? <Alert tone="ok">{info}</Alert> : null}
      {error ? (
        <Alert tone="error">
          {error}{' '}
          <button type="button" className="btn btn-ghost" onClick={load}>
            Tentar de novo
          </button>
        </Alert>
      ) : null}
      {loading ? <SkeletonList /> : null}

      {!loading && !error && vista === 'mes' ? (
        <div className="month-board animate-rise" key={toInputDate(monthStart)}>
          <div className="month-dow">
            {['SEG', 'TER', 'QUA', 'QUI', 'SEX', 'SÁB', 'DOM'].map((d) => (
              <span key={d}>{d}</span>
            ))}
          </div>
          <div
            className="month-grid"
            role="grid"
            aria-label={`Calendário de ${monthLabel.toLowerCase()}`}
          >
            {monthCells.map((cell, i) => {
              const key = toInputDate(cell)
              const inMonth = cell.getMonth() === monthStart.getMonth()
              const selected = isSameDay(cell, current)
              const isToday = isSameDay(cell, today)
              const dayAppts = items
                .filter(
                  (a) =>
                    inMonth &&
                    overlapsDay(parseLocal(a.startsAt), parseLocal(a.endsAt), cell),
                )
                .sort((a, b) => parseLocal(a.startsAt) - parseLocal(b.startsAt))
              return (
                <div
                  key={`${key}-${i}`}
                  className={`month-cell${inMonth ? '' : ' outside'}${selected ? ' selected' : ''}${isToday ? ' today' : ''}${dayHasFullBlock(blocks, cell) ? ' blocked' : ''}`}
                >
                  <div className="month-cell-head">
                    <button
                      type="button"
                      className="month-day-btn"
                      onClick={() => setDate(cell, 'dia')}
                      aria-label={`${weekdayShort(cell)} ${cell.getDate()}`}
                    >
                      {cell.getDate()}
                    </button>
                    <Link
                      to={appointmentNewHref({ date: key, vista })}
                      className="month-add"
                      aria-label={`Novo em ${key}`}
                    >
                      +
                    </Link>
                  </div>
                  <div className="month-cell-body">
                    {blocksOnDay(blocks, cell).map((block) => (
                      <Link
                        key={`block-${block.id}`}
                        to="/agenda-pessoal"
                        className="month-chip blocked"
                        title={formatBlockLabel(block)}
                      >
                        {block.allDay ? 'Bloqueado' : formatBlockWhen(block)}
                        {block.reason ? ` · ${block.reason}` : ''}
                      </Link>
                    ))}
                    {dayAppts.slice(0, 3).map((a, idx) => (
                      <Link
                        key={a.id}
                        to={
                          a.status === 'CANCELLED'
                            ? agendaHref({ date: key, vista })
                            : appointmentEditHref(a.id, { date: key, vista })
                        }
                        className={`month-chip ${
                          a.status === 'CANCELLED'
                            ? 'cancelled'
                            : ['tone-a', 'tone-b', 'tone-c'][idx % 3]
                        }`}
                        title={`${appointmentStatusLabel(a.status)} · ${formatTime(parseLocal(a.startsAt))}–${formatTime(parseLocal(a.endsAt))} · ${a.clientName}`}
                      >
                        <span className="t">{formatTime(parseLocal(a.startsAt))}</span>{' '}
                        {a.clientName.split(' ')[0]}
                        {a.status === 'CANCELLED' ? ' · canc.' : ''}
                      </Link>
                    ))}
                    {dayAppts.length > 3 ? (
                      <button
                        type="button"
                        className="month-more"
                        onClick={() => setDate(cell, 'dia')}
                      >
                        +{dayAppts.length - 3} mais
                      </button>
                    ) : null}
                  </div>
                </div>
              )
            })}
          </div>
        </div>
      ) : null}

      {!loading && !error && vista === 'dia' && dayBlocks.length > 0 ? (
        <div className="personal-block-banner" role="status">
          {dayBlocks.map((block) => (
            <div key={block.id} className="personal-block-card">
              <strong>{formatBlockLabel(block)}</strong>
              <p className="muted">
                {block.allDay
                  ? 'Este dia está fechado. Nenhuma cliente pode ser marcada enquanto o bloqueio existir.'
                  : 'Neste horário nenhuma cliente pode ser marcada. Fora dessa faixa, o mesmo dia continua livre.'}
              </p>
              <Link to="/agenda-pessoal" className="btn btn-secondary">
                Gerenciar bloqueios
              </Link>
            </div>
          ))}
        </div>
      ) : null}

      {!loading && !error && vista === 'dia' ? (
        dayItems.length === 0 ? (
          <EmptyState
            message={
              dayFullyBlocked
                ? 'Dia bloqueado na agenda pessoal'
                : 'Nenhum horário neste dia'
            }
            action={
              dayFullyBlocked ? (
                <ButtonLink href="/agenda-pessoal" variant="secondary">
                  Ver bloqueio
                </ButtonLink>
              ) : (
                <ButtonLink href={appointmentNewHref({ date: toInputDate(current), vista })}>
                  Novo agendamento
                </ButtonLink>
              )
            }
          />
        ) : (
          <>
            <ul className="timeline">
              {dayItems.map((item, index) => {
                const start = parseLocal(item.startsAt)
                const end = parseLocal(item.endsAt)
                const tone = cardTone(item.status, index)
                return (
                  <li key={item.id} className="timeline-item animate-rise">
                    <span className="timeline-marker">
                      <span className="inner" />
                    </span>
                    <div className={`appt-card ${tone}`}>
                      <div className="appt-card-top">
                        <div>
                          <strong
                            style={{
                              textDecoration:
                                item.status === 'CANCELLED' ? 'line-through' : 'none',
                            }}
                          >
                            {item.clientName}
                          </strong>
                          <div className="meta">
                            {item.serviceName}
                            <span style={{ margin: '0 6px', opacity: 0.6 }}>·</span>
                            {formatTime(start)} – {formatTime(end)}
                            {item.status === 'CANCELLED' ? (
                              <span style={{ marginLeft: 6, fontWeight: 600 }}>
                                · Cancelado
                              </span>
                            ) : null}
                          </div>
                        </div>
                        <span className="time">{formatTime(start)}</span>
                      </div>
                      <div className="appt-card-actions">
                        <StatusPill status={item.status} />
                        <span className="muted" style={{ fontSize: '0.85rem' }}>
                          {item.reminderSentAt ? `Lembrete: enviado` : `Lembrete: —`}
                        </span>
                        {item.status === 'SCHEDULED' ? (
                          <>
                            <ButtonLink
                              href={appointmentEditHref(item.id, {
                                date: toInputDate(current),
                                vista,
                              })}
                              variant="secondary"
                            >
                              Editar / mover
                            </ButtonLink>
                            <Button variant="secondary" onClick={() => handleReminder(item.id)}>
                              Enviar lembrete
                            </Button>
                            <Button variant="secondary" onClick={() => handleCancel(item.id)}>
                              Cancelar
                            </Button>
                            <Button variant="danger" onClick={() => handleDelete(item.id)}>
                              Excluir
                            </Button>
                          </>
                        ) : null}
                        {item.status === 'CANCELLED' ? (
                          <Button variant="danger" onClick={() => handleDelete(item.id)}>
                            Excluir
                          </Button>
                        ) : null}
                      </div>
                    </div>
                  </li>
                )
              })}
            </ul>
            <p
              className="muted"
              style={{ marginTop: 32, textAlign: 'center', fontSize: '0.875rem', fontWeight: 500 }}
            >
              Fim da agenda deste dia
            </p>
          </>
        )
      ) : null}

      {!loading && !error && vista === 'semana' ? (
        <div className="week-board">
          {weekDays.map((day) => {
            const key = toInputDate(day)
            const appts = items
              .filter((a) => overlapsDay(parseLocal(a.startsAt), parseLocal(a.endsAt), day))
              .sort((a, b) => parseLocal(a.startsAt) - parseLocal(b.startsAt))
            return (
              <div
                key={key}
                className={`week-col${dayHasFullBlock(blocks, day) ? ' blocked' : ''}`}
              >
                <div className="week-col-head">
                  <button type="button" onClick={() => setDate(day, 'dia')}>
                    {weekdayShort(day)} {day.getDate()}
                  </button>
                  <Link
                    to={appointmentNewHref({ date: key, vista })}
                    style={{ color: 'var(--accent)', fontWeight: 500 }}
                  >
                    +
                  </Link>
                </div>
                {blocksOnDay(blocks, day).map((block) => (
                  <Link
                    key={`block-${block.id}`}
                    to="/agenda-pessoal"
                    className="week-chip blocked"
                    title={formatBlockLabel(block)}
                  >
                    {block.allDay ? 'Bloqueado' : formatBlockWhen(block)}
                    {block.reason ? ` · ${block.reason}` : ''}
                  </Link>
                ))}
                {appts.length === 0 && blocksOnDay(blocks, day).length === 0 ? (
                  <p className="muted">—</p>
                ) : null}
                {appts.map((a, i) => (
                  <Link
                    key={a.id}
                    to={
                      a.status === 'CANCELLED'
                        ? agendaHref({ date: key, vista })
                        : appointmentEditHref(a.id, { date: key, vista })
                    }
                    className={`week-chip ${
                      a.status === 'CANCELLED' ? 'cancelled' : ['tone-a', 'tone-b', 'tone-c'][i % 3]
                    }`}
                    style={{
                      display: 'block',
                      textAlign: 'left',
                      textDecoration: 'none',
                      background:
                        a.status === 'CANCELLED'
                          ? 'var(--cream)'
                          : i % 3 === 2
                            ? 'var(--accent)'
                            : i % 3 === 0
                              ? 'var(--sage-soft)'
                              : 'var(--accent-soft)',
                      color:
                        a.status === 'CANCELLED'
                          ? 'var(--muted)'
                          : i % 3 === 2
                            ? '#fff'
                            : 'var(--ink)',
                      opacity: a.status === 'CANCELLED' ? 0.65 : 1,
                      textDecorationLine: a.status === 'CANCELLED' ? 'line-through' : 'none',
                    }}
                    title={`${appointmentStatusLabel(a.status)} · ${a.clientName}`}
                  >
                    {formatTime(parseLocal(a.startsAt))} {a.clientName.split(' ')[0]}
                    {a.status === 'CANCELLED' ? ' · canc.' : ''}
                  </Link>
                ))}
              </div>
            )
          })}
        </div>
      ) : null}

      {dayFullyBlocked && vista === 'dia' ? null : (
        <Link
          to={appointmentNewHref({ date: toInputDate(current), vista })}
          className="agenda-fab"
          aria-label="Novo agendamento"
        >
          +
        </Link>
      )}
    </div>
  )
}
