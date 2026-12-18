import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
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

function contactKey(contact) {
  return String(contact?.phone || '').replace(/\D/g, '')
}

export default function ClientsPage() {
  const [items, setItems] = useState([])
  const [form, setForm] = useState(emptyForm)
  const [editingId, setEditingId] = useState(null)
  const [showForm, setShowForm] = useState(false)
  const [query, setQuery] = useState('')
  const [error, setError] = useState('')
  const [info, setInfo] = useState('')
  const [loading, setLoading] = useState(true)

  const [showImport, setShowImport] = useState(false)
  const [importLoading, setImportLoading] = useState(false)
  const [importBusy, setImportBusy] = useState(false)
  const [importError, setImportError] = useState('')
  const [importContacts, setImportContacts] = useState([])
  const [importQuery, setImportQuery] = useState('')
  const [selectedPhones, setSelectedPhones] = useState(() => new Set())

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

  const filteredImport = useMemo(() => {
    const q = importQuery.trim().toLowerCase()
    if (!q) return importContacts
    return importContacts.filter(
      (c) =>
        c.name?.toLowerCase().includes(q) ||
        c.phone?.toLowerCase().includes(q),
    )
  }, [importContacts, importQuery])

  const selectableContacts = useMemo(
    () => importContacts.filter((c) => !c.alreadyClient),
    [importContacts],
  )

  const selectedCount = selectedPhones.size

  function openCreate() {
    setEditingId(null)
    setForm(emptyForm)
    setShowForm(true)
    setShowImport(false)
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
    setShowImport(false)
  }

  function resetForm() {
    setEditingId(null)
    setForm(emptyForm)
    setShowForm(false)
  }

  function closeImport() {
    setShowImport(false)
    setImportContacts([])
    setImportQuery('')
    setSelectedPhones(new Set())
    setImportError('')
  }

  async function openImport() {
    setShowForm(false)
    setShowImport(true)
    setImportLoading(true)
    setImportError('')
    setImportContacts([])
    setSelectedPhones(new Set())
    setImportQuery('')
    setError('')
    setInfo('')
    try {
      const contacts = await api.whatsappContacts()
      setImportContacts(Array.isArray(contacts) ? contacts : [])
    } catch (err) {
      setImportError(
        err.message ||
          'WhatsApp desconectado. Conecte em WhatsApp para importar contatos.',
      )
    } finally {
      setImportLoading(false)
    }
  }

  function toggleContact(contact) {
    if (contact.alreadyClient) return
    const key = contactKey(contact)
    if (!key) return
    setSelectedPhones((prev) => {
      const next = new Set(prev)
      if (next.has(key)) next.delete(key)
      else next.add(key)
      return next
    })
  }

  function selectAllVisible() {
    setSelectedPhones((prev) => {
      const next = new Set(prev)
      for (const contact of filteredImport) {
        if (!contact.alreadyClient) {
          const key = contactKey(contact)
          if (key) next.add(key)
        }
      }
      return next
    })
  }

  function clearSelection() {
    setSelectedPhones(new Set())
  }

  async function handleImport() {
    const selected = selectableContacts.filter((c) =>
      selectedPhones.has(contactKey(c)),
    )
    if (selected.length === 0) return
    setImportBusy(true)
    setImportError('')
    setError('')
    setInfo('')
    try {
      const result = await api.importClientsFromWhatsApp(
        selected.map((c) => ({ name: c.name, phone: c.phone })),
      )
      const created = result?.created ?? 0
      const skipped = result?.skipped ?? 0
      setInfo(
        created > 0
          ? `Importados ${created} cliente${created === 1 ? '' : 's'}${
              skipped ? ` (${skipped} já cadastrado${skipped === 1 ? '' : 's'})` : ''
            }.`
          : skipped
            ? 'Nenhum novo cliente — os selecionados já estavam cadastrados.'
            : 'Nenhum cliente importado.',
      )
      closeImport()
      await load()
    } catch (err) {
      setImportError(err.message || 'Falha ao importar contatos')
    } finally {
      setImportBusy(false)
    }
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
          <>
            <Button type="button" variant="secondary" onClick={openImport}>
              Importar do WhatsApp
            </Button>
            <Button type="button" onClick={openCreate}>
              + Novo cliente
            </Button>
          </>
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

      {showImport ? (
        <section className="card inline-form wa-import" aria-label="Importar do WhatsApp">
          <div className="wa-import-head">
            <h2 className="font-display" style={{ margin: 0, fontSize: '1.25rem' }}>
              Importar do WhatsApp
            </h2>
            <Button type="button" variant="ghost" onClick={closeImport} disabled={importBusy}>
              Fechar
            </Button>
          </div>

          {importLoading ? <SkeletonList /> : null}

          {!importLoading && importError ? (
            <Alert tone="error">
              <div className="wa-import-error">
                <span>{importError}</span>
                <Link to="/whatsapp" className="wa-import-link">
                  Abrir WhatsApp
                </Link>
              </div>
            </Alert>
          ) : null}

          {!importLoading && !importError ? (
            <>
              <p className="muted" style={{ margin: 0 }}>
                Selecione os contatos para cadastrar. Números já cadastrados ficam
                marcados e não são duplicados.
              </p>
              <div className="page-toolbar">
                <input
                  className="input"
                  placeholder="Filtrar contatos…"
                  value={importQuery}
                  onChange={(e) => setImportQuery(e.target.value)}
                  aria-label="Filtrar contatos do WhatsApp"
                />
              </div>
              <div className="page-actions">
                <Button
                  type="button"
                  variant="secondary"
                  onClick={selectAllVisible}
                  disabled={selectableContacts.length === 0}
                >
                  Selecionar visíveis
                </Button>
                <Button
                  type="button"
                  variant="ghost"
                  onClick={clearSelection}
                  disabled={selectedCount === 0}
                >
                  Limpar seleção
                </Button>
              </div>

              {filteredImport.length === 0 ? (
                <EmptyState message="Nenhum contato encontrado no WhatsApp" />
              ) : (
                <ul className="list-panel wa-import-list">
                  {filteredImport.map((contact) => {
                    const key = contactKey(contact)
                    const checked = selectedPhones.has(key)
                    const disabled = Boolean(contact.alreadyClient)
                    return (
                      <li key={key || contact.phone} className="list-row wa-import-row">
                        <label className="wa-import-label">
                          <input
                            type="checkbox"
                            checked={checked}
                            disabled={disabled || importBusy}
                            onChange={() => toggleContact(contact)}
                          />
                          <span className="wa-import-copy">
                            <span className="wa-import-name">{contact.name}</span>
                            <span className="muted">{contact.phone}</span>
                            {disabled ? (
                              <span className="wa-import-badge">Já cadastrado</span>
                            ) : null}
                          </span>
                        </label>
                      </li>
                    )
                  })}
                </ul>
              )}

              <div className="page-actions">
                <Button
                  type="button"
                  onClick={handleImport}
                  disabled={importBusy || selectedCount === 0}
                >
                  {importBusy
                    ? 'Importando…'
                    : `Importar selecionados${selectedCount ? ` (${selectedCount})` : ''}`}
                </Button>
                <Button
                  type="button"
                  variant="secondary"
                  onClick={closeImport}
                  disabled={importBusy}
                >
                  Cancelar
                </Button>
              </div>
            </>
          ) : null}
        </section>
      ) : null}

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
              <div className="page-actions">
                <Button type="button" variant="secondary" onClick={openImport}>
                  Importar do WhatsApp
                </Button>
                <Button type="button" onClick={openCreate}>
                  Novo cliente
                </Button>
              </div>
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
