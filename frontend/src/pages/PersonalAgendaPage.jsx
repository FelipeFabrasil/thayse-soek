import { useEffect, useMemo, useRef, useState } from 'react'
import { api } from '../api'
import {
  Alert,
  Button,
  ButtonLink,
  EmptyState,
  Field,
  PageHeader,
  SkeletonList,
} from '../components/ui'
import { formatBlockWhen, formatDateLong, parseLocal, toInputDate } from '../lib/format'
import { agendaHref } from '../lib/nav'

const emptyForm = {
  date: toInputDate(new Date()),
  allDay: true,
  startTime: '08:00',
  endTime: '10:00',
  reason: '',
}

export default function PersonalAgendaPage() {
  const [items, setItems] = useState([])
  const [form, setForm] = useState(emptyForm)
  const [error, setError] = useState('')
  const [info, setInfo] = useState('')
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const savingRef = useRef(false)

  async function load() {
    setLoading(true)
    setError('')
    try {
      setItems(await api.listPersonalBlocks())
    } catch (err) {
      setError(err.message || 'Não foi possível carregar a agenda pessoal')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    load()
  }, [])

  const sorted = useMemo(
    () =>
      [...items].sort(
        (a, b) => parseLocal(a.startsAt).getTime() - parseLocal(b.startsAt).getTime(),
      ),
    [items],
  )

  async function handleSubmit(event) {
    event.preventDefault()
    if (savingRef.current) return
    savingRef.current = true
    setSaving(true)
    setError('')
    setInfo('')
    try {
      const body = {
        date: form.date,
        allDay: Boolean(form.allDay),
        startTime: form.allDay ? null : form.startTime,
        endTime: form.allDay ? null : form.endTime,
        reason: form.reason.trim() || null,
      }
      const created = await api.createPersonalBlock(body)
      setInfo(
        created.allDay
          ? `Dia ${formatDateLong(parseLocal(`${created.date}T12:00:00`))} bloqueado. Nenhuma cliente pode ser marcada neste dia.`
          : `Bloqueio salvo em ${formatDateLong(parseLocal(`${created.date}T12:00:00`))}, ${formatBlockWhen(created)}.`,
      )
      setForm({ ...emptyForm, date: form.date })
      await load()
    } catch (err) {
      setError(err.message || 'Não foi possível salvar o bloqueio')
    } finally {
      savingRef.current = false
      setSaving(false)
    }
  }

  async function handleDelete(item) {
    const label = formatDateLong(parseLocal(`${item.date}T12:00:00`))
    if (
      !window.confirm(
        `Remover o bloqueio de ${label}? O período volta a ficar livre para marcar clientes.`,
      )
    ) {
      return
    }
    setError('')
    setInfo('')
    try {
      await api.deletePersonalBlock(item.id)
      setInfo('Bloqueio removido. O período voltou a ficar livre.')
      await load()
    } catch (err) {
      setError(err.message || 'Não foi possível remover o bloqueio')
    }
  }

  return (
    <div className="page-stack animate-fade">
      <PageHeader
        title="Agenda pessoal"
        subtitle="Bloqueie o dia inteiro ou uma faixa. Você escolhe o início e o fim. Enquanto o bloqueio existir, nenhuma cliente pode ser marcada nesse período."
        actions={
          <ButtonLink href="/agenda" variant="secondary">
            Ver agenda
          </ButtonLink>
        }
      />

      <section className="card inline-form">
        <h2 className="font-display" style={{ margin: '0 0 16px', fontSize: '1.25rem' }}>
          Novo bloqueio
        </h2>
        <form onSubmit={handleSubmit} style={{ display: 'grid', gap: 16 }}>
          <Field label="Data">
            <input
              className="input"
              type="date"
              value={form.date}
              onChange={(e) => setForm({ ...form, date: e.target.value })}
              required
            />
          </Field>
          <div className="field">
            <span className="field-label">Tipo de bloqueio</span>
            <div className="block-mode" role="radiogroup" aria-label="Tipo de bloqueio">
              <button
                type="button"
                role="radio"
                aria-checked={form.allDay}
                className={`block-mode-option${form.allDay ? ' selected' : ''}`}
                onClick={() => setForm({ ...form, allDay: true })}
              >
                Dia inteiro
              </button>
              <button
                type="button"
                role="radio"
                aria-checked={!form.allDay}
                className={`block-mode-option${!form.allDay ? ' selected' : ''}`}
                onClick={() => setForm({ ...form, allDay: false })}
              >
                Faixa de horário
              </button>
            </div>
            <span className="field-hint">
              Na faixa, você escolhe qualquer início e fim. Exemplo: 08:00–10:00. Fora desse
              intervalo, no mesmo dia, ainda dá para marcar cliente.
            </span>
          </div>
          {!form.allDay ? (
            <div className="grid-form cols-2">
              <Field label="Início" hint="Qualquer horário. Ex.: 08:00">
                <input
                  className="input"
                  type="time"
                  value={form.startTime}
                  onChange={(e) => setForm({ ...form, startTime: e.target.value })}
                  required
                />
              </Field>
              <Field label="Fim" hint="Qualquer horário depois do início. Ex.: 10:00">
                <input
                  className="input"
                  type="time"
                  value={form.endTime}
                  onChange={(e) => setForm({ ...form, endTime: e.target.value })}
                  required
                />
              </Field>
            </div>
          ) : null}
          <Field
            label="Motivo"
            hint="Opcional. Aparece na agenda para você lembrar por que o período está fechado."
          >
            <input
              className="input"
              value={form.reason}
              onChange={(e) => setForm({ ...form, reason: e.target.value })}
              placeholder="Ex.: consulta médica"
              maxLength={200}
            />
          </Field>
          <div className="page-actions">
            <Button type="submit" disabled={saving}>
              {saving ? 'Salvando…' : 'Bloquear'}
            </Button>
          </div>
        </form>
      </section>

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

      {!loading && !error && sorted.length === 0 ? (
        <EmptyState message="Nenhum bloqueio pessoal cadastrado" />
      ) : null}

      {!loading && sorted.length > 0 ? (
        <ul className="list-panel">
          {sorted.map((item) => (
            <li key={item.id} className="list-row" style={{ justifyContent: 'space-between' }}>
              <div style={{ minWidth: 0, flex: 1 }}>
                <div style={{ fontSize: '1.05rem', fontWeight: 600 }}>
                  {formatDateLong(parseLocal(`${item.date}T12:00:00`))}
                </div>
                <div className="muted" style={{ marginTop: 4 }}>
                  {formatBlockWhen(item)}
                  {item.reason ? ` · ${item.reason}` : ''}
                </div>
              </div>
              <div className="row-actions">
                <ButtonLink
                  href={agendaHref({ date: item.date, vista: 'dia' })}
                  variant="secondary"
                >
                  Ver na agenda
                </ButtonLink>
                <Button type="button" variant="ghost" onClick={() => handleDelete(item)}>
                  Remover
                </Button>
              </div>
            </li>
          ))}
        </ul>
      ) : null}
    </div>
  )
}
