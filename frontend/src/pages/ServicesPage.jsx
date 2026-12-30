import { useEffect, useMemo, useState } from 'react'
import { api } from '../api'
import {
  Alert,
  Button,
  EmptyState,
  Field,
  PageHeader,
  SkeletonList,
  StatusPill,
} from '../components/ui'
import { copyText, formatMoney, formatPriceCatalogText } from '../lib/format'

const emptyForm = {
  name: '',
  description: '',
  durationMinutes: '',
  price: '',
  active: true,
}

function optionalDuration(value) {
  if (value === '' || value == null) return null
  const minutes = Number(value)
  return Number.isFinite(minutes) ? minutes : null
}

export default function ServicesPage() {
  const [items, setItems] = useState([])
  const [form, setForm] = useState(emptyForm)
  const [editingId, setEditingId] = useState(null)
  const [showForm, setShowForm] = useState(false)
  const [filter, setFilter] = useState('ativos')
  const [error, setError] = useState('')
  const [info, setInfo] = useState('')
  const [loading, setLoading] = useState(true)
  const [copying, setCopying] = useState(false)
  const [exporting, setExporting] = useState(false)

  async function load() {
    setLoading(true)
    setError('')
    try {
      setItems(await api.listServices())
    } catch (err) {
      setError(err.message || 'Falha ao carregar serviços')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    load()
  }, [])

  const visible = useMemo(() => {
    if (filter === 'ativos') return items.filter((s) => s.active)
    return items
  }, [items, filter])

  function openCreate() {
    setEditingId(null)
    setForm(emptyForm)
    setShowForm(true)
  }

  function startEdit(item) {
    setEditingId(item.id)
    setForm({
      name: item.name,
      description: item.description || '',
      durationMinutes: item.durationMinutes ?? '',
      price: item.price ?? '',
      active: item.active,
    })
    setShowForm(true)
  }

  function resetForm() {
    setEditingId(null)
    setForm(emptyForm)
    setShowForm(false)
  }

  async function handleSubmit(event) {
    event.preventDefault()
    setError('')
    const body = {
      name: form.name,
      description: form.description || null,
      durationMinutes: optionalDuration(form.durationMinutes),
      price: form.price === '' ? null : Number(form.price),
      active: Boolean(form.active),
    }
    try {
      if (editingId) {
        await api.updateService(editingId, body)
      } else {
        await api.createService(body)
      }
      resetForm()
      await load()
    } catch (err) {
      setError(err.message)
    }
  }

  async function handleDelete(id) {
    if (!window.confirm('Excluir este serviço?')) return
    try {
      await api.deleteService(id)
      await load()
    } catch (err) {
      setError(err.message)
    }
  }

  async function handleCopyCatalog() {
    setCopying(true)
    setError('')
    setInfo('')
    try {
      const text = formatPriceCatalogText(items)
      await copyText(text)
      setInfo('Copiado para a área de transferência')
    } catch (err) {
      setError(err.message || 'Falha ao copiar tabela de valores')
    } finally {
      setCopying(false)
    }
  }

  async function handleExportPdf() {
    setExporting(true)
    setError('')
    try {
      await api.downloadPriceCatalog()
    } catch (err) {
      setError(err.message || 'Falha ao gerar tabela de valores')
    } finally {
      setExporting(false)
    }
  }

  useEffect(() => {
    if (!info) return undefined
    const timer = window.setTimeout(() => setInfo(''), 3500)
    return () => window.clearTimeout(timer)
  }, [info])

  return (
    <div className="animate-fade">
      <PageHeader
        title="Serviços"
        subtitle="Catálogo e preço. A duração de cada atendimento você informa ao agendar."
        actions={
          <>
            <select
              className="input"
              style={{ width: 'auto' }}
              value={filter}
              onChange={(e) => setFilter(e.target.value)}
            >
              <option value="ativos">Ativos</option>
              <option value="todos">Todos</option>
            </select>
            <Button
              type="button"
              onClick={handleCopyCatalog}
              disabled={copying || loading}
            >
              {copying ? 'Copiando…' : 'Tabela de valores'}
            </Button>
            <Button
              type="button"
              variant="secondary"
              onClick={handleExportPdf}
              disabled={exporting || loading}
            >
              {exporting ? 'Gerando…' : 'Baixar PDF'}
            </Button>
            <Button type="button" onClick={openCreate}>
              + Novo
            </Button>
          </>
        }
      />

      {showForm ? (
        <section className="card inline-form">
          <h2 className="font-display" style={{ margin: '0 0 16px', fontSize: '1.25rem' }}>
            {editingId ? 'Editar serviço' : 'Novo serviço'}
          </h2>
          <form onSubmit={handleSubmit} style={{ display: 'grid', gap: 16 }}>
            <div className="grid-form">
              <Field label="Nome">
                <input
                  className="input"
                  value={form.name}
                  onChange={(e) => setForm({ ...form, name: e.target.value })}
                  required
                />
              </Field>
              <Field
                label="Sugestão de duração (min)"
                hint="Opcional. Não trava a agenda — você informa o tempo ao marcar o horário."
              >
                <input
                  className="input"
                  type="number"
                  min="15"
                  max="720"
                  value={form.durationMinutes}
                  onChange={(e) => setForm({ ...form, durationMinutes: e.target.value })}
                  placeholder="Opcional"
                />
              </Field>
              <Field label="Preço (R$)">
                <input
                  className="input"
                  type="number"
                  step="0.01"
                  min="0"
                  value={form.price}
                  onChange={(e) => setForm({ ...form, price: e.target.value })}
                />
              </Field>
              <Field label="Ativo">
                <select
                  className="input"
                  value={form.active ? 'yes' : 'no'}
                  onChange={(e) => setForm({ ...form, active: e.target.value === 'yes' })}
                >
                  <option value="yes">Sim</option>
                  <option value="no">Não</option>
                </select>
              </Field>
            </div>
            <Field label="Descrição">
              <textarea
                className="input"
                value={form.description}
                onChange={(e) => setForm({ ...form, description: e.target.value })}
              />
            </Field>
            <div className="page-actions">
              <Button type="submit">{editingId ? 'Salvar' : 'Criar'}</Button>
              <Button type="button" variant="secondary" onClick={resetForm}>
                Cancelar
              </Button>
            </div>
          </form>
        </section>
      ) : null}

      {loading ? <SkeletonList /> : null}
      {info ? <Alert tone="ok">{info}</Alert> : null}
      {error ? <Alert tone="error">{error}</Alert> : null}

      {!loading && !error && visible.length === 0 ? (
        <EmptyState
          message="Cadastre o primeiro serviço"
          action={
            <Button type="button" onClick={openCreate}>
              Novo serviço
            </Button>
          }
        />
      ) : null}

      {!loading && visible.length > 0 ? (
        <ul className="list-panel">
          {visible.map((item) => (
            <li key={item.id} className="list-row">
              <span style={{ minWidth: 160, flex: 1, fontSize: '1.05rem', fontWeight: 600 }}>
                {item.name}
                {item.description ? (
                  <span className="muted" style={{ display: 'block', fontWeight: 400, fontSize: '0.875rem' }}>
                    {item.description}
                  </span>
                ) : null}
              </span>
              <span className="muted">
                {item.durationMinutes ? `sugestão ${item.durationMinutes} min` : 'duração no agendamento'}
              </span>
              <span className="muted">{formatMoney(item.price)}</span>
              <StatusPill status={item.active ? 'ativo' : 'inativo'} />
              <div className="row-actions">
                <Button type="button" variant="secondary" onClick={() => startEdit(item)}>
                  Editar
                </Button>
                <Button type="button" variant="ghost" onClick={() => handleDelete(item.id)}>
                  Excluir
                </Button>
              </div>
            </li>
          ))}
        </ul>
      ) : null}
    </div>
  )
}
