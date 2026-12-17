import { useEffect, useMemo, useState } from 'react'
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

const emptyForm = { name: '', phone: '', email: '', notes: '' }

export default function ClientsPage() {
  const [items, setItems] = useState([])
  const [form, setForm] = useState(emptyForm)
  const [editingId, setEditingId] = useState(null)
  const [showForm, setShowForm] = useState(false)
  const [query, setQuery] = useState('')
  const [error, setError] = useState('')
  const [info, setInfo] = useState('')
  const [loading, setLoading] = useState(true)

  async function load() {
    setLoading(true)
    setError('')
    try {
      setItems(await api.listClients())
    } catch (err) {
      setError(err.message || 'Falha ao buscar clientes')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    load()
  }, [])

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase()
    if (!q) return items
    return items.filter(
      (c) =>
        c.name?.toLowerCase().includes(q) ||
        c.phone?.toLowerCase().includes(q) ||
        c.email?.toLowerCase().includes(q),
    )
  }, [items, query])

  function openCreate() {
    setEditingId(null)
    setForm(emptyForm)
    setShowForm(true)
  }

  function startEdit(item) {
    setEditingId(item.id)
    setForm({
      name: item.name,
      phone: item.phone,
      email: item.email || '',
      notes: item.notes || '',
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
    setInfo('')
    const body = {
      name: form.name,
      phone: form.phone,
      email: form.email || null,
      notes: form.notes || null,
    }
    try {
      if (editingId) {
        await api.updateClient(editingId, body)
      } else {
        await api.createClient(body)
      }
      resetForm()
      await load()
    } catch (err) {
      setError(err.message)
    }
  }

  async function handleDelete(id) {
    if (
      !window.confirm(
        'Excluir este cliente e todos os agendamentos dele? Esta ação não pode ser desfeita.',
      )
    ) {
      return
    }
    setError('')
    setInfo('')
    try {
      await api.deleteClient(id)
      setInfo('Cliente e agendamentos excluídos.')
      await load()
    } catch (err) {
      setError(err.message)
    }
  }

  return (
    <div className="page-stack animate-fade">
      <PageHeader
        title="Clientes"
        subtitle="Cadastro e WhatsApp"
        actions={
          <Button type="button" onClick={openCreate}>
            + Novo cliente
          </Button>
        }
      />

      <div className="page-toolbar">
        <input
          className="input"
          placeholder="Buscar por nome ou WhatsApp…"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          aria-label="Buscar clientes"
        />
      </div>

      {showForm ? (
        <section className="card inline-form">
          <h2 className="font-display" style={{ margin: '0 0 16px', fontSize: '1.25rem' }}>
            {editingId ? 'Editar cliente' : 'Novo cliente'}
          </h2>
          <form onSubmit={handleSubmit} style={{ display: 'grid', gap: 16 }}>
            <div className="grid-form cols-3">
              <Field label="Nome">
                <input
                  className="input"
                  value={form.name}
                  onChange={(e) => setForm({ ...form, name: e.target.value })}
                  required
                />
              </Field>
              <Field label="WhatsApp / telefone">
                <input
                  className="input"
                  value={form.phone}
                  onChange={(e) => setForm({ ...form, phone: e.target.value })}
                  placeholder="11999998888"
                  required
                />
              </Field>
              <Field label="E-mail">
                <input
                  className="input"
                  type="email"
                  value={form.email}
                  onChange={(e) => setForm({ ...form, email: e.target.value })}
                />
              </Field>
            </div>
            <Field label="Observações">
              <textarea
                className="input"
                value={form.notes}
                onChange={(e) => setForm({ ...form, notes: e.target.value })}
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

      {!loading && !error && filtered.length === 0 ? (
        <EmptyState
          message={items.length === 0 ? 'Nenhum cliente' : 'Nenhum resultado na busca'}
          action={
            items.length === 0 ? (
              <Button type="button" onClick={openCreate}>
                Novo cliente
              </Button>
            ) : null
          }
        />
      ) : null}

      {!loading && filtered.length > 0 ? (
        <ul className="list-panel">
          {filtered.map((c) => (
            <li key={c.id} className="list-row" style={{ justifyContent: 'space-between' }}>
              <div style={{ minWidth: 0, flex: 1 }}>
                <div style={{ fontSize: '1.05rem', fontWeight: 600 }}>{c.name}</div>
                <div className="muted" style={{ marginTop: 4 }}>
                  {c.phone}
                  {c.email ? ` · ${c.email}` : ''}
                </div>
                {c.notes ? (
                  <div className="muted" style={{ marginTop: 4, fontSize: '0.875rem' }}>
                    {c.notes}
                  </div>
                ) : null}
              </div>
              <div className="row-actions">
                <ButtonLink href={`/agenda/novo?cliente=${c.id}`}>
                  Agendar
                </ButtonLink>
                <Button type="button" variant="secondary" onClick={() => startEdit(c)}>
                  Editar
                </Button>
                <Button type="button" variant="ghost" onClick={() => handleDelete(c.id)}>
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
