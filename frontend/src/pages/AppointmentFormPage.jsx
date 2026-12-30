import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { api } from '../api'
import { Alert, Button, Field } from '../components/ui'
import {
  blocksOnDay,
  buildMonthCells,
  copyText,
  dayHasFullBlock,
  formatAgendaConfirmationText,
  formatBlockLabel,
  formatDateLong,
  formatMonthYearUpper,
  formatTime,
  isSameDay,
  parseLocal,
  toInputDate,
  toInputTime,
  weekdayShort,
  whatsappShareUrl,
} from '../lib/format'
import { agendaHref } from '../lib/nav'

const TIME_OPTIONS = Array.from({ length: 28 }, (_, i) => {
  const hour = 7 + Math.floor(i / 2)
  const min = i % 2 === 0 ? '00' : '30'
  return `${String(hour).padStart(2, '0')}:${min}`
})

const DEFAULT_DURATION = 60
const MIN_DURATION = 15
const MAX_DURATION = 720

function suggestedDuration(service) {
  const minutes = Number(service?.durationMinutes)
  if (Number.isFinite(minutes) && minutes >= MIN_DURATION) return minutes
  return DEFAULT_DURATION
}

function parseDuration(value, fallback = DEFAULT_DURATION) {
  const minutes = Number(value)
  if (Number.isFinite(minutes) && minutes >= MIN_DURATION && minutes <= MAX_DURATION) {
    return Math.round(minutes)
  }
  return fallback
}

function appointmentDuration(appt, fallback = DEFAULT_DURATION) {
  if (appt?.durationMinutes) return parseDuration(appt.durationMinutes, fallback)
  if (appt?.startsAt && appt?.endsAt) {
    const minutes = Math.round(
      (parseLocal(appt.endsAt).getTime() - parseLocal(appt.startsAt).getTime()) / 60000,
    )
    return parseDuration(minutes, fallback)
  }
  return fallback
}

let slotKeySeq = 1
function newSlot(preset = {}) {
  return {
    key: `slot-${slotKeySeq++}`,
    serviceId: preset.serviceId || '',
    date: preset.date || toInputDate(new Date()),
    time: preset.time || '09:00',
    durationMinutes:
      preset.durationMinutes === '' || preset.durationMinutes == null
        ? DEFAULT_DURATION
        : preset.durationMinutes,
    conflictWarn: '',
    previewEnd: '',
  }
}

function slotStartsAt(slot) {
  return `${slot.date}T${slot.time}:00`
}

function slotsOverlapLocal(a, b, durationA, durationB) {
  const startA = parseLocal(slotStartsAt(a)).getTime()
  const endA = startA + durationA * 60000
  const startB = parseLocal(slotStartsAt(b)).getTime()
  const endB = startB + durationB * 60000
  return startA < endB && endA > startB
}

function formatSlotLabel(slot) {
  const d = parseLocal(`${slot.date}T12:00:00`)
  return `${weekdayShort(d)}, ${d.getDate()}/${String(d.getMonth() + 1).padStart(2, '0')} · ${slot.time}`
}

export default function AppointmentFormPage() {
  const navigate = useNavigate()
  const { id } = useParams()
  const isEdit = Boolean(id)
  const [search] = useSearchParams()
  const presetDate = search.get('data') || toInputDate(new Date())
  const presetClientId = search.get('cliente') || ''
  const returnVista = search.get('vista')
  const goAgenda = (dateValue, navOpts) =>
    navigate(agendaHref({ date: dateValue, vista: returnVista }), navOpts)

  const [clients, setClients] = useState([])
  const [services, setServices] = useState([])
  const [personalBlocks, setPersonalBlocks] = useState([])
  const [clientId, setClientId] = useState('')
  const [serviceId, setServiceId] = useState('')
  const [durationMinutes, setDurationMinutes] = useState(DEFAULT_DURATION)
  const [date, setDate] = useState(presetDate)
  const [time, setTime] = useState('09:00')
  const [notes, setNotes] = useState('')
  const [slots, setSlots] = useState([])
  const [draft, setDraft] = useState(() =>
    newSlot({ date: presetDate, time: '15:00' }),
  )
  const [error, setError] = useState('')
  const [info, setInfo] = useState('')
  const [conflictWarn, setConflictWarn] = useState('')
  const [previewEnd, setPreviewEnd] = useState('')
  const [draftConflict, setDraftConflict] = useState('')
  const [draftPreviewEnd, setDraftPreviewEnd] = useState('')
  const [saving, setSaving] = useState(false)
  const [sendingReminder, setSendingReminder] = useState(false)
  const [sendingAgenda, setSendingAgenda] = useState(false)
  const [copyingAgenda, setCopyingAgenda] = useState(false)
  const [cancelling, setCancelling] = useState(false)
  const [deleting, setDeleting] = useState(false)
  const [status, setStatus] = useState('SCHEDULED')
  const [reminderSentAt, setReminderSentAt] = useState(null)
  const [loadingEdit, setLoadingEdit] = useState(isEdit)
  const [savedBatch, setSavedBatch] = useState(null)
  const [calMonth, setCalMonth] = useState(() => {
    const d = parseLocal(`${presetDate}T12:00:00`)
    return new Date(d.getFullYear(), d.getMonth(), 1)
  })

  useEffect(() => {
    let cancelled = false
    ;(async () => {
      try {
        const [clientList, serviceList, blockList] = await Promise.all([
          api.listClients(),
          api.listServices(),
          api.listPersonalBlocks(),
        ])
        if (cancelled) return
        setClients(clientList)
        const active = serviceList.filter((s) => s.active)
        setServices(active)
        setPersonalBlocks(blockList)

        if (isEdit) {
          const appt = await api.getAppointment(id)
          if (cancelled) return
          setClientId(String(appt.clientId))
          setServiceId(String(appt.serviceId))
          setDurationMinutes(appointmentDuration(appt))
          const start = parseLocal(appt.startsAt)
          setDate(toInputDate(start))
          setTime(toInputTime(start))
          setNotes(appt.notes || '')
          setStatus(appt.status || 'SCHEDULED')
          setReminderSentAt(appt.reminderSentAt || null)
          setCalMonth(new Date(start.getFullYear(), start.getMonth(), 1))
          if (appt.status === 'CANCELLED') {
            setError('Este agendamento está cancelado e não pode ser editado.')
          }
        } else {
          const presetClient = presetClientId
            ? clientList.find((c) => String(c.id) === String(presetClientId))
            : null
          if (presetClient) {
            setClientId(String(presetClient.id))
          } else if (clientList[0]) {
            setClientId(String(clientList[0].id))
          }
          const defaultServiceId = active[0] ? String(active[0].id) : ''
          const defaultDuration = suggestedDuration(active[0])
          if (active[0]) setServiceId(defaultServiceId)
          setDurationMinutes(defaultDuration)
          setDraft((prev) => ({
            ...prev,
            serviceId: prev.serviceId || defaultServiceId,
            durationMinutes: prev.durationMinutes || defaultDuration,
          }))
        }
      } catch (err) {
        if (!cancelled) setError(err.message || 'Falha ao carregar')
      } finally {
        if (!cancelled) setLoadingEdit(false)
      }
    })()
    return () => {
      cancelled = true
    }
  }, [id, isEdit, presetClientId])

  const editorDate = isEdit ? date : draft.date
  const editorTime = isEdit ? time : draft.time
  const editorServiceId = isEdit ? serviceId : draft.serviceId || serviceId
  const editorDuration = isEdit ? durationMinutes : draft.durationMinutes

  const selectedDate = useMemo(() => parseLocal(`${editorDate}T12:00:00`), [editorDate])
  const calendarCells = useMemo(() => buildMonthCells(calMonth), [calMonth])
  const weekdayLabel = weekdayShort(selectedDate)
  const dayNum = selectedDate.getDate()
  const monthShort = formatMonthYearUpper(selectedDate).split(' ')[0].slice(0, 3)
  const selectedService = services.find((s) => String(s.id) === String(editorServiceId))
  const selectedClient = clients.find((c) => String(c.id) === String(clientId))
  const selectedDayBlocks = blocksOnDay(personalBlocks, selectedDate)
  const selectedDayFullyBlocked = dayHasFullBlock(personalBlocks, selectedDate)

  const selectedDates = useMemo(() => new Set(slots.map((s) => s.date)), [slots])

  const sortedSlots = useMemo(
    () =>
      [...slots].sort(
        (a, b) => parseLocal(slotStartsAt(a)).getTime() - parseLocal(slotStartsAt(b)).getTime(),
      ),
    [slots],
  )

  function setEditorDate(next) {
    if (isEdit) {
      setDate(next)
    } else {
      setDraft((prev) => ({ ...prev, date: next }))
    }
  }

  function setEditorTime(next) {
    if (isEdit) {
      setTime(next)
    } else {
      setDraft((prev) => ({ ...prev, time: next }))
    }
  }

  function setEditorServiceId(next) {
    if (isEdit) {
      setServiceId(next)
    } else {
      setDraft((prev) => ({ ...prev, serviceId: next }))
    }
  }

  function setEditorDuration(next) {
    const value = next === '' ? '' : next
    if (isEdit) {
      setDurationMinutes(value)
    } else {
      setDraft((prev) => ({ ...prev, durationMinutes: value }))
    }
  }

  const siblingSlotsKey = useMemo(
    () =>
      slots
        .map((s) => `${s.key}:${s.serviceId}:${s.date}:${s.time}:${s.durationMinutes}`)
        .join('|'),
    [slots],
  )

  useEffect(() => {
    const duration = parseDuration(editorDuration, 0)
    if (!editorServiceId || !editorDate || !editorTime || duration < MIN_DURATION) {
      if (isEdit) {
        setConflictWarn('')
        setPreviewEnd('')
      } else {
        setDraftConflict('')
        setDraftPreviewEnd('')
      }
      return
    }
    let cancelled = false
    const handle = setTimeout(async () => {
      try {
        const result = await api.checkConflict({
          serviceId: Number(editorServiceId),
          startsAt: `${editorDate}T${editorTime}:00`,
          excludeId: isEdit ? Number(id) : null,
          durationMinutes: duration,
        })
        if (cancelled) return

        let warn = result.conflict ? result.message : ''
        const endLabel = formatTime(parseLocal(result.endsAt))

        if (!isEdit) {
          for (const other of slots) {
            if (!other.serviceId || !other.date || !other.time) continue
            const otherDuration = parseDuration(other.durationMinutes, duration)
            if (
              slotsOverlapLocal(
                { date: editorDate, time: editorTime },
                other,
                duration,
                otherDuration,
              )
            ) {
              warn = `Conflito com horário já escolhido (${formatSlotLabel(other)}).`
              break
            }
          }
          setDraftConflict(warn)
          setDraftPreviewEnd(endLabel)
          setDraft((prev) =>
            prev.conflictWarn === warn && prev.previewEnd === endLabel
              ? prev
              : { ...prev, conflictWarn: warn, previewEnd: endLabel },
          )
        } else {
          setPreviewEnd(endLabel)
          setConflictWarn(warn)
        }
      } catch {
        if (!cancelled) {
          if (duration >= MIN_DURATION) {
            const start = parseLocal(`${editorDate}T${editorTime}:00`)
            const end = new Date(start.getTime() + duration * 60000)
            const endLabel = formatTime(end)
            if (isEdit) {
              setConflictWarn('')
              setPreviewEnd(endLabel)
            } else {
              setDraftConflict('')
              setDraftPreviewEnd(endLabel)
              setDraft((prev) =>
                prev.conflictWarn === '' && prev.previewEnd === endLabel
                  ? prev
                  : { ...prev, conflictWarn: '', previewEnd: endLabel },
              )
            }
          }
        }
      }
    }, 280)
    return () => {
      cancelled = true
      clearTimeout(handle)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [
    editorServiceId,
    editorDate,
    editorTime,
    editorDuration,
    id,
    isEdit,
    siblingSlotsKey,
  ])

  const anySlotConflict = !isEdit && slots.some((s) => Boolean(s.conflictWarn))
  const createDisabled =
    saving ||
    !clients.length ||
    slots.length === 0 ||
    anySlotConflict ||
    slots.some(
      (s) =>
        !s.serviceId ||
        !s.date ||
        !s.time ||
        parseDuration(s.durationMinutes, 0) < MIN_DURATION,
    )

  async function onSubmit(event) {
    event.preventDefault()
    setSaving(true)
    setError('')
    setInfo('')
    try {
      if (isEdit) {
        const duration = parseDuration(durationMinutes, 0)
        if (duration < MIN_DURATION) {
          setError('Informe a duração deste atendimento (mínimo 15 minutos).')
          setSaving(false)
          return
        }
        const body = {
          clientId: Number(clientId),
          serviceId: Number(serviceId),
          startsAt: `${date}T${time}:00`,
          notes: notes || null,
          durationMinutes: duration,
        }
        await api.updateAppointment(id, body)
        goAgenda(date)
        return
      }

      const body = {
        clientId: Number(clientId),
        notes: notes || null,
        sendConfirmation: false,
        slots: slots.map((s) => ({
          serviceId: Number(s.serviceId),
          startsAt: slotStartsAt(s),
          notes: null,
          durationMinutes: parseDuration(s.durationMinutes),
        })),
      }
      const result = await api.createAppointmentsBatch(body)
      const confirmation = result.confirmation
      const appointments = result.appointments || []
      const message =
        confirmation?.message ||
        formatAgendaConfirmationText(selectedClient?.name || 'cliente', appointments)
      setSavedBatch({
        appointments,
        message,
        appointmentIds:
          confirmation?.appointmentIds || appointments.map((a) => a.id),
        clientName: selectedClient?.name || appointments[0]?.clientName || '',
        clientPhone: selectedClient?.phone || appointments[0]?.clientPhone || '',
        firstDate: slots[0]?.date || presetDate,
      })
      setInfo(
        appointments.length > 1
          ? `${appointments.length} horários salvos. Envie a agenda no WhatsApp.`
          : 'Horário salvo. Envie a agenda no WhatsApp.',
      )
    } catch (err) {
      setError(err.message || 'Falha ao salvar')
      if (err.status === 409) {
        if (isEdit) setConflictWarn(err.message)
        else setDraftConflict(err.message)
      }
    } finally {
      setSaving(false)
    }
  }

  async function handleSendAgenda() {
    if (!savedBatch?.appointmentIds?.length) return
    setSendingAgenda(true)
    setError('')
    setInfo('')
    try {
      const result = await api.sendAgenda(savedBatch.appointmentIds)
      const message = result.message || savedBatch.message
      setSavedBatch((prev) => (prev ? { ...prev, message, sentResult: result } : prev))
      if (result.mode === 'stub') {
        setInfo(
          `Agenda pronta (WhatsApp em stub). Copie a mensagem ou abra no WhatsApp para enviar.`,
        )
      } else if (result.sent) {
        setInfo('Agenda enviada no WhatsApp.')
      } else if (result.mode === 'disconnected') {
        setError(
          result.detail ||
            'WhatsApp desconectado. Abra Conta → Conectar WhatsApp e escaneie o QR.',
        )
      } else {
        setError(`Envio não concluído: ${result.detail || 'tente copiar a mensagem'}.`)
      }
    } catch (err) {
      setError(err.message || 'Falha ao enviar agenda no WhatsApp')
    } finally {
      setSendingAgenda(false)
    }
  }

  async function handleCopyAgenda() {
    if (!savedBatch?.message) return
    setCopyingAgenda(true)
    setError('')
    try {
      await copyText(savedBatch.message)
      setInfo('Mensagem copiada — cole no WhatsApp da cliente.')
    } catch (err) {
      setError(err.message || 'Falha ao copiar mensagem')
    } finally {
      setCopyingAgenda(false)
    }
  }

  async function handleReminder() {
    if (!isEdit) return
    setSendingReminder(true)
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
      if (result.sent || result.mode === 'stub') {
        setReminderSentAt(new Date().toISOString())
      }
    } catch (err) {
      setError(err.message || 'Falha ao enviar lembrete')
    } finally {
      setSendingReminder(false)
    }
  }

  async function handleCancel() {
    if (!isEdit || status !== 'SCHEDULED') return
    if (
      !window.confirm(
        'Cancelar este agendamento? Ele permanece na agenda como histórico da cliente (status Cancelado).',
      )
    ) {
      return
    }
    setCancelling(true)
    setError('')
    setInfo('')
    try {
      await api.cancelAppointment(id)
      goAgenda(date, {
        state: {
          batchInfo: 'Agendamento cancelado. Continua visível na agenda como histórico.',
        },
      })
    } catch (err) {
      setError(err.message || 'Falha ao cancelar agendamento')
    } finally {
      setCancelling(false)
    }
  }

  async function handleDelete() {
    if (!isEdit) return
    if (
      !window.confirm(
        'Excluir este agendamento permanentemente? Ele sai da agenda e não aparece mais.',
      )
    ) {
      return
    }
    setDeleting(true)
    setError('')
    setInfo('')
    try {
      await api.deleteAppointment(id)
      goAgenda(date, {
        state: { batchInfo: 'Agendamento excluído.' },
      })
    } catch (err) {
      setError(err.message || 'Falha ao excluir agendamento')
    } finally {
      setDeleting(false)
    }
  }

  function durationForSlot(slot, fallback = DEFAULT_DURATION) {
    return parseDuration(slot?.durationMinutes, fallback)
  }

  function findNextFreeTime(base, existingSlots) {
    const duration = durationForSlot(base)
    const startIdx = Math.max(0, TIME_OPTIONS.indexOf(base.time))
    for (let i = startIdx; i < TIME_OPTIONS.length; i += 1) {
      const candidate = { ...base, time: TIME_OPTIONS[i] }
      const overlaps = existingSlots.some((other) =>
        slotsOverlapLocal(candidate, other, duration, durationForSlot(other, duration)),
      )
      if (!overlaps) return TIME_OPTIONS[i]
    }
    // Same-day slots full — keep current time; user can change the day.
    return base.time
  }

  function addDraftToList() {
    if (!draft.serviceId || !draft.date || !draft.time) {
      setError('Escolha serviço, dia e horário antes de adicionar.')
      return
    }
    if (parseDuration(draft.durationMinutes, 0) < MIN_DURATION) {
      setError('Informe a duração deste atendimento (mínimo 15 minutos).')
      return
    }
    if (draftConflict) {
      setError(draftConflict)
      return
    }
    const next = {
      ...draft,
      key: `slot-${slotKeySeq++}`,
      conflictWarn: '',
      previewEnd: draftPreviewEnd || draft.previewEnd || '',
    }
    const withNext = [...slots, next]
    setSlots(withNext)
    setError('')
    setDraftConflict('')
    setInfo('Horário adicionado à lista.')
    // Suggest the next free time on the same day so the draft does not clash
    // with the slot just added (avoids a red conflict right after success).
    const nextTime = findNextFreeTime(draft, withNext)
    setDraft(
      newSlot({
        serviceId: draft.serviceId,
        date: draft.date,
        time: nextTime,
        durationMinutes: parseDuration(draft.durationMinutes),
      }),
    )
  }

  function removeSlot(key) {
    setSlots((prev) => prev.filter((s) => s.key !== key))
  }

  function loadSlotIntoDraft(slot) {
    setDraft({ ...slot })
    const d = parseLocal(`${slot.date}T12:00:00`)
    setCalMonth(new Date(d.getFullYear(), d.getMonth(), 1))
    setSlots((prev) => prev.filter((s) => s.key !== slot.key))
    setInfo('Horário voltou para o seletor — ajuste e adicione de novo.')
  }

  const editorConflict = isEdit ? conflictWarn : draftConflict
  const editorPreviewEnd = isEdit ? previewEnd : draftPreviewEnd

  if (loadingEdit) {
    return (
      <div className="form-shell agenda-surface animate-fade">
        <p className="muted">Carregando agendamento…</p>
      </div>
    )
  }

  if (savedBatch) {
    const waUrl = whatsappShareUrl(savedBatch.clientPhone, savedBatch.message)
    const alreadySent = savedBatch.sentResult?.sent && savedBatch.sentResult?.mode !== 'stub'
    return (
      <div className="form-shell agenda-surface animate-rise">
        <div className="form-shell-top">
          <Link
            to={agendaHref({ date: savedBatch.firstDate, vista: returnVista })}
            className="close-btn"
            aria-label="Fechar"
          >
            ×
          </Link>
          <h1>AGENDA SALVA</h1>
          <span style={{ width: 40 }} />
        </div>

        <div className="agenda-send-panel">
          <p className="agenda-send-kicker">Próximo passo</p>
          <h2 className="font-display agenda-send-title">Enviar agenda no WhatsApp</h2>
          <p className="muted agenda-send-lead">
            {savedBatch.clientName
              ? `Confirme com ${savedBatch.clientName} os dias e horários escolhidos.`
              : 'Confirme com a cliente os dias e horários escolhidos.'}{' '}
            O lembrete automático 24h antes continua ativo em cada horário.
          </p>

          <div className="agenda-message-preview" aria-label="Mensagem da agenda">
            <pre>{savedBatch.message}</pre>
          </div>

          {info ? <Alert tone="ok">{info}</Alert> : null}
          {error ? <Alert tone="error">{error}</Alert> : null}

          <div className="agenda-send-actions">
            <button
              type="button"
              className="btn btn-primary btn-pill"
              onClick={handleSendAgenda}
              disabled={sendingAgenda || copyingAgenda || alreadySent}
            >
              {alreadySent
                ? 'AGENDA ENVIADA'
                : sendingAgenda
                  ? 'ENVIANDO…'
                  : 'ENVIAR AGENDA NO WHATSAPP'}
            </button>
            <button
              type="button"
              className="btn btn-secondary btn-pill"
              onClick={handleCopyAgenda}
              disabled={copyingAgenda || sendingAgenda}
            >
              {copyingAgenda ? 'COPIANDO…' : 'COPIAR MENSAGEM'}
            </button>
            <a
              className="btn btn-secondary btn-pill"
              href={waUrl}
              target="_blank"
              rel="noreferrer"
            >
              ABRIR NO WHATSAPP
            </a>
            <Link
              to={agendaHref({ date: savedBatch.firstDate, vista: returnVista })}
              className="btn btn-ghost btn-pill"
            >
              Ir para a agenda
            </Link>
          </div>
        </div>
      </div>
    )
  }

  return (
    <div className="form-shell form-shell-wide agenda-surface animate-rise">
      <div className="form-shell-top">
        <Link
          to={agendaHref({ date: editorDate, vista: returnVista })}
          className="close-btn"
          aria-label="Fechar"
        >
          ×
        </Link>
        <h1>{isEdit ? 'EDITAR AGENDAMENTO' : 'MARCAR HORÁRIOS'}</h1>
        <span style={{ width: 40 }} />
      </div>

      {!isEdit ? (
        <p className="booking-lead muted">
          Vocês escolhem juntos os dias e horários. Depois de salvar, envie a agenda no WhatsApp
          para ficar registrado.
        </p>
      ) : null}

      <form onSubmit={onSubmit} style={{ display: 'grid', gap: 24 }}>
        <Field label="Cliente">
          <div style={{ display: 'flex', gap: 8 }}>
            <select
              className="input"
              value={clientId}
              onChange={(e) => setClientId(e.target.value)}
              required
              disabled={!isEdit && Boolean(savedBatch)}
            >
              <option value="">Selecione…</option>
              {clients.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name} · {c.phone}
                </option>
              ))}
            </select>
            <Link to="/clientes" className="btn btn-secondary" style={{ flexShrink: 0 }}>
              + Novo
            </Link>
          </div>
        </Field>

        {!isEdit ? (
          <section className="slot-list slot-list-selected" aria-label="Horários escolhidos">
            <div className="slot-list-head">
              <div>
                <p className="slot-list-title">Horários escolhidos</p>
                <p className="muted" style={{ margin: '4px 0 0', fontSize: '0.8rem' }}>
                  {sortedSlots.length === 0
                    ? 'Nenhum ainda — use o calendário abaixo para adicionar.'
                    : `${sortedSlots.length} ${sortedSlots.length === 1 ? 'horário' : 'horários'} na lista`}
                </p>
              </div>
            </div>
            {sortedSlots.length > 0 ? (
              <ul className="slot-rows">
                {sortedSlots.map((slot, index) => {
                  const svc = services.find((s) => String(s.id) === String(slot.serviceId))
                  return (
                    <li key={slot.key}>
                      <button
                        type="button"
                        className={`slot-row${slot.conflictWarn ? ' conflict' : ''}`}
                        onClick={() => loadSlotIntoDraft(slot)}
                        title="Clique para ajustar"
                      >
                        <span className="slot-row-index">{index + 1}</span>
                        <span className="slot-row-body">
                          <strong>
                            {formatSlotLabel(slot)}
                            {slot.previewEnd ? ` → ${slot.previewEnd}` : ''}
                          </strong>
                          <span className="muted">
                            {svc ? svc.name : 'Serviço'}
                            {slot.durationMinutes ? ` · ${parseDuration(slot.durationMinutes)} min` : ''}
                            {slot.conflictWarn ? ' · conflito' : ''}
                          </span>
                        </span>
                      </button>
                      <button
                        type="button"
                        className="slot-remove"
                        aria-label={`Remover horário ${index + 1}`}
                        onClick={() => removeSlot(slot.key)}
                      >
                        ×
                      </button>
                    </li>
                  )
                })}
              </ul>
            ) : (
              <div className="slot-empty">Escolham o primeiro dia e horário abaixo.</div>
            )}
          </section>
        ) : null}

        <Field label={isEdit ? 'Serviço' : 'Serviço deste horário'}>
          <select
            className="input"
            value={editorServiceId}
            onChange={(e) => setEditorServiceId(e.target.value)}
            required={isEdit}
          >
            <option value="">Selecione…</option>
            {services.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </select>
        </Field>

        <Field
          label={isEdit ? 'Duração deste atendimento (min)' : 'Duração deste horário (min)'}
          hint={
            selectedService?.durationMinutes
              ? `Sugestão do serviço: ${selectedService.durationMinutes} min. Você pode mudar para encaixar.${editorPreviewEnd ? ` Termina às ${editorPreviewEnd}.` : ''}`
              : `Informe quanto tempo esta cliente vai levar.${editorPreviewEnd ? ` Termina às ${editorPreviewEnd}.` : ''}`
          }
        >
          <input
            className="input"
            type="number"
            min={MIN_DURATION}
            max={MAX_DURATION}
            value={editorDuration}
            onChange={(e) => setEditorDuration(e.target.value)}
            required
          />
        </Field>

        <div className="datetime-grid">
          <div>
            <p className="muted" style={{ margin: '0 0 8px', fontSize: '0.875rem' }}>
              {isEdit ? 'Data' : 'Dia'} ·{' '}
              <span style={{ fontWeight: 500, color: 'var(--ink)' }}>
                {weekdayLabel}, {dayNum} {monthShort.toLowerCase()}
              </span>
            </p>
            <div className="mini-cal">
              <div className="mini-cal-head">
                <button
                  type="button"
                  aria-label="Mês anterior"
                  onClick={() =>
                    setCalMonth(new Date(calMonth.getFullYear(), calMonth.getMonth() - 1, 1))
                  }
                >
                  ◀
                </button>
                <p>{formatMonthYearUpper(calMonth)}</p>
                <button
                  type="button"
                  aria-label="Próximo mês"
                  onClick={() =>
                    setCalMonth(new Date(calMonth.getFullYear(), calMonth.getMonth() + 1, 1))
                  }
                >
                  ▶
                </button>
              </div>
              <div className="cal-grid" style={{ marginBottom: 4 }}>
                {['S', 'T', 'Q', 'Q', 'S', 'S', 'D'].map((d, i) => (
                  <span key={`${d}-${i}`} className="dow">
                    {d}
                  </span>
                ))}
              </div>
              <div className="cal-grid" role="grid" aria-label="Calendário">
                {calendarCells.map((cell, i) => {
                  if (!cell) return <span key={`e-${i}`} />
                  const selected = isSameDay(cell, selectedDate)
                  const inMonth = cell.getMonth() === calMonth.getMonth()
                  const key = toInputDate(cell)
                  const hasSlot = !isEdit && selectedDates.has(key)
                  const blocked = dayHasFullBlock(personalBlocks, cell)
                  return (
                    <button
                      key={`${key}-${i}`}
                      type="button"
                      role="gridcell"
                      aria-label={`${formatDateLong(cell)}${blocked ? ' · bloqueado' : ''}`}
                      aria-pressed={selected}
                      className={`cal-day${selected ? ' selected' : ''}${inMonth ? '' : ' muted'}${hasSlot ? ' has-slot' : ''}${blocked ? ' blocked' : ''}`}
                      onClick={() => setEditorDate(key)}
                    >
                      {cell.getDate()}
                    </button>
                  )
                })}
              </div>
            </div>
          </div>

          <div>
            <p className="muted" style={{ margin: '0 0 8px', fontSize: '0.875rem' }}>
              Horário · <span style={{ fontWeight: 500, color: 'var(--ink)' }}>{editorTime}</span>
              {editorPreviewEnd ? (
                <span style={{ marginLeft: 6 }}>
                  → <span style={{ fontWeight: 500, color: 'var(--ink)' }}>{editorPreviewEnd}</span>
                </span>
              ) : null}
            </p>
            <label style={{ display: 'block', marginBottom: 8 }}>
              <span className="sr-only">Horário exato</span>
              <input
                className="input"
                type="time"
                value={editorTime}
                onChange={(e) => setEditorTime(e.target.value)}
                required={isEdit}
              />
            </label>
            <div className="time-list" role="listbox" aria-label="Atalhos de horário">
              {TIME_OPTIONS.map((t) => (
                <button
                  key={t}
                  type="button"
                  role="option"
                  aria-selected={t === editorTime}
                  className={`time-option${t === editorTime ? ' selected' : ''}`}
                  onClick={(e) => {
                    setEditorTime(t)
                    e.currentTarget.scrollIntoView({ block: 'nearest', behavior: 'smooth' })
                  }}
                >
                  {t}
                </button>
              ))}
            </div>
          </div>
        </div>

        {!isEdit ? (
          <button
            type="button"
            className="btn btn-secondary btn-pill"
            onClick={addDraftToList}
            disabled={
              !draft.serviceId ||
              !draft.date ||
              !draft.time ||
              parseDuration(draft.durationMinutes, 0) < MIN_DURATION ||
              Boolean(draftConflict)
            }
          >
            + Adicionar horário à lista
          </button>
        ) : null}

        {selectedDayBlocks.length > 0 && !editorConflict ? (
          <Alert tone="warn">
            {selectedDayBlocks.map((block) => formatBlockLabel(block)).join(' · ')}.
            {selectedDayFullyBlocked
              ? ' Nenhuma cliente pode ser marcada neste dia.'
              : ' Horários que cruzarem este bloqueio não podem ser marcados.'}
          </Alert>
        ) : null}

        {editorConflict ? (
          <Alert tone="error">
            {editorConflict}
            <div style={{ marginTop: 6, fontSize: '0.85rem' }}>
              Escolha outro horário. O servidor também bloqueia conflitos.
            </div>
          </Alert>
        ) : null}

        <Field label="Observações">
          <textarea
            className="input"
            rows={3}
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
            placeholder="Anotações para o atendimento…"
          />
        </Field>

        {clients.length === 0 ? (
          <Alert tone="warn">Cadastre um cliente antes de agendar.</Alert>
        ) : null}
        {!isEdit && slots.length === 0 ? (
          <Alert tone="warn">Adicione ao menos um horário à lista antes de salvar.</Alert>
        ) : null}
        {info ? <Alert tone="ok">{info}</Alert> : null}
        {error && error !== editorConflict ? <Alert tone="error">{error}</Alert> : null}

        {isEdit && status === 'SCHEDULED' ? (
          <div className="page-actions" style={{ justifyContent: 'flex-start' }}>
            <Button
              type="button"
              variant="secondary"
              onClick={handleReminder}
              disabled={sendingReminder || cancelling || deleting}
            >
              {sendingReminder ? 'Enviando…' : 'Enviar lembrete'}
            </Button>
            <span className="muted" style={{ fontSize: '0.85rem', alignSelf: 'center' }}>
              {reminderSentAt ? 'Lembrete: enviado' : 'Lembrete: —'}
            </span>
          </div>
        ) : null}

        <button
          type="submit"
          className="btn btn-primary btn-pill"
          disabled={
            isEdit
              ? saving ||
                cancelling ||
                deleting ||
                !clients.length ||
                Boolean(conflictWarn) ||
                parseDuration(durationMinutes, 0) < MIN_DURATION ||
                status === 'CANCELLED'
              : createDisabled
          }
        >
          {saving
            ? 'SALVANDO…'
            : isEdit
              ? 'SALVAR ALTERAÇÕES'
              : slots.length > 1
                ? `SALVAR ${slots.length} HORÁRIOS`
                : 'SALVAR HORÁRIO'}
        </button>

        {!isEdit ? (
          <p className="muted" style={{ margin: 0, fontSize: '0.8rem', textAlign: 'center' }}>
            Depois de salvar, o envio da agenda no WhatsApp fica como próximo passo. Lembretes 24h
            antes seguem automáticos.
          </p>
        ) : null}

        {isEdit && status === 'SCHEDULED' ? (
          <div className="page-actions" style={{ justifyContent: 'stretch', gap: 12 }}>
            <button
              type="button"
              className="btn btn-secondary btn-pill"
              onClick={handleCancel}
              disabled={saving || cancelling || deleting}
              style={{ flex: 1 }}
            >
              {cancelling ? 'CANCELANDO…' : 'CANCELAR AGENDAMENTO'}
            </button>
            <button
              type="button"
              className="btn btn-danger btn-pill"
              onClick={handleDelete}
              disabled={saving || cancelling || deleting}
              style={{ flex: 1 }}
            >
              {deleting ? 'EXCLUINDO…' : 'EXCLUIR AGENDAMENTO'}
            </button>
          </div>
        ) : null}

        {isEdit && status === 'CANCELLED' ? (
          <button
            type="button"
            className="btn btn-danger btn-pill"
            onClick={handleDelete}
            disabled={saving || deleting}
          >
            {deleting ? 'EXCLUINDO…' : 'EXCLUIR AGENDAMENTO'}
          </button>
        ) : null}
      </form>
    </div>
  )
}
