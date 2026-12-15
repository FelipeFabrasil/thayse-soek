import { useCallback, useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../api'
import { Alert, Button, Field, PageHeader } from '../components/ui'
import { copyText, whatsappDigits } from '../lib/format'

/** Background poll: status only — never POST pairing-code / GET qr. */
const STATUS_POLL_MS = 4000
/** UI expiry hint; backend reuses the same code for ~50s unless force. */
const CODE_TTL_MS = 60_000

const REPLACE_SESSION_CONFIRM =
  'Isso desconecta o WhatsApp atual desta agenda. Continuar?'

function formatPairingCode(code) {
  const raw = String(code || '')
    .replace(/\s+/g, '')
    .toUpperCase()
  if (raw.length === 8) {
    return `${raw.slice(0, 4)}-${raw.slice(4)}`
  }
  return raw
}

function formatCountdown(msLeft) {
  const totalSec = Math.max(0, Math.ceil(msLeft / 1000))
  const m = Math.floor(totalSec / 60)
  const s = totalSec % 60
  return `${m}:${String(s).padStart(2, '0')}`
}

/** Formats Evolution digits (e.g. 5511987654321) for display. */
function formatConnectedPhone(phone) {
  const digits = String(phone || '').replace(/\D/g, '')
  if (!digits) return null
  let rest = digits
  let country = ''
  if (rest.startsWith('55') && rest.length >= 12) {
    country = '+55 '
    rest = rest.slice(2)
  }
  if (rest.length === 11) {
    return `${country}(${rest.slice(0, 2)}) ${rest.slice(2, 7)}-${rest.slice(7)}`
  }
  if (rest.length === 10) {
    return `${country}(${rest.slice(0, 2)}) ${rest.slice(2, 6)}-${rest.slice(6)}`
  }
  return country ? `${country}${rest}` : rest
}

export default function WhatsAppConnectPage() {
  const [status, setStatus] = useState(null)
  const [qr, setQr] = useState(null)
  const [pairing, setPairing] = useState(null)
  const [codeIssuedAt, setCodeIssuedAt] = useState(null)
  const [nowMs, setNowMs] = useState(() => Date.now())
  const [phoneAltOpen, setPhoneAltOpen] = useState(false)
  const [phone, setPhone] = useState('')
  const [error, setError] = useState('')
  const [info, setInfo] = useState('')
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const pollRef = useRef(null)
  const generatingRef = useRef(false)
  const qrRequestedRef = useRef(false)

  const clearPoll = useCallback(() => {
    if (pollRef.current) {
      clearInterval(pollRef.current)
      pollRef.current = null
    }
  }, [])

  const refreshStatus = useCallback(async () => {
    const next = await api.whatsappStatus()
    setStatus(next)
    if (next?.connected) {
      setQr(null)
      setPairing(null)
      setCodeIssuedAt(null)
      qrRequestedRef.current = false
    }
    return next
  }, [])

  const applyConnectedPayload = useCallback((payload) => {
    if (!payload?.connected) return
    setStatus((prev) => ({
      configured: payload.configured,
      connected: true,
      status: 'conectado',
      state: payload.state,
      instance: payload.instance,
      detail: payload.detail,
      phone: prev?.phone || null,
    }))
    setQr(null)
    setPairing(null)
    setCodeIssuedAt(null)
    qrRequestedRef.current = false
  }, [])

  const loadQr = useCallback(
    async ({ force = false } = {}) => {
      const payload = await api.whatsappQr({ force })
      setQr(payload)
      applyConnectedPayload(payload)
      return payload
    },
    [applyConnectedPayload],
  )

  const requestPairingCode = useCallback(
    async (rawPhone, { force = false } = {}) => {
      const digits = whatsappDigits(rawPhone)
      if (!digits || (digits.length !== 12 && digits.length !== 13)) {
        throw new Error('Informe DDD + número (ex.: 11987654321)')
      }
      const payload = await api.whatsappPairingCode(digits, { force })
      setPairing(payload)
      if (payload?.pairingCode) {
        setCodeIssuedAt(Date.now())
      } else {
        setCodeIssuedAt(null)
      }
      applyConnectedPayload(payload)
      return payload
    },
    [applyConnectedPayload],
  )

  const confirmReplaceIfConnected = useCallback(() => {
    if (!status?.connected) return true
    return window.confirm(REPLACE_SESSION_CONFIRM)
  }, [status?.connected])

  const bootstrap = useCallback(async () => {
    setLoading(true)
    setError('')
    try {
      await refreshStatus()
    } catch (err) {
      setError(err.message || 'Não foi possível consultar o WhatsApp')
    } finally {
      setLoading(false)
    }
  }, [refreshStatus])

  useEffect(() => {
    bootstrap()
    return clearPoll
  }, [bootstrap, clearPoll])

  // Load QR once when disconnected — never from the status poll.
  useEffect(() => {
    if (loading || !status?.configured || status?.connected) return undefined
    if (qrRequestedRef.current) return undefined
    qrRequestedRef.current = true
    let cancelled = false
    ;(async () => {
      try {
        const payload = await api.whatsappQr({ force: false })
        if (cancelled) return
        setQr(payload)
        if (payload?.connected) {
          applyConnectedPayload(payload)
        }
      } catch (err) {
        if (!cancelled) {
          setError(err.message || 'Falha ao carregar o QR')
        }
      }
    })()
    return () => {
      cancelled = true
    }
  }, [loading, status?.configured, status?.connected, applyConnectedPayload])

  // Status-only poll while disconnected.
  useEffect(() => {
    clearPoll()
    const needsPoll = status?.configured && !status?.connected
    if (!needsPoll) return undefined

    pollRef.current = setInterval(async () => {
      try {
        const next = await refreshStatus()
        if (next.connected) {
          setInfo('WhatsApp conectado com sucesso.')
          clearPoll()
        }
      } catch {
        // Keep polling; transient Evolution hiccups are common during pairing.
      }
    }, STATUS_POLL_MS)

    return clearPoll
  }, [status?.configured, status?.connected, clearPoll, refreshStatus])

  useEffect(() => {
    if (!pairing?.pairingCode || !codeIssuedAt) return undefined
    setNowMs(Date.now())
    const id = setInterval(() => setNowMs(Date.now()), 1000)
    return () => clearInterval(id)
  }, [pairing?.pairingCode, codeIssuedAt])

  const codeMsLeft =
    pairing?.pairingCode && codeIssuedAt ? CODE_TTL_MS - (nowMs - codeIssuedAt) : 0
  const codeExpired = Boolean(pairing?.pairingCode && codeIssuedAt && codeMsLeft <= 0)
  const hasLiveCode = Boolean(pairing?.pairingCode && !codeExpired)

  async function handleGenerateCode(event, { force = false } = {}) {
    event?.preventDefault()
    if (generatingRef.current) return
    if (!confirmReplaceIfConnected()) return
    generatingRef.current = true
    setBusy(true)
    setError('')
    setInfo('')
    try {
      const wantForce = force || hasLiveCode || Boolean(status?.connected)
      const payload = await requestPairingCode(phone, { force: wantForce })
      setPhoneAltOpen(true)
      if (payload?.pairingCode) {
        setInfo(
          wantForce
            ? 'Novo código gerado. Digite-o no WhatsApp do celular.'
            : 'Código gerado. Digite-o no WhatsApp do celular.',
        )
      } else if (payload?.connected) {
        setInfo('WhatsApp já estava conectado.')
      } else {
        setError(
          payload?.detail ||
            'Código ainda não disponível. Prefira o QR em outro aparelho.',
        )
      }
    } catch (err) {
      setInfo('')
      setError(err.message || 'Falha ao gerar o código')
    } finally {
      generatingRef.current = false
      setBusy(false)
    }
  }

  async function handleCopyCode() {
    const code = pairing?.pairingCode
    if (!code || codeExpired) return
    setBusy(true)
    setError('')
    try {
      await copyText(code)
      setInfo('Código copiado.')
    } catch (err) {
      setError(err.message || 'Não foi possível copiar')
    } finally {
      setBusy(false)
    }
  }

  async function handleRefreshQr() {
    if (!confirmReplaceIfConnected()) return
    setBusy(true)
    setError('')
    setInfo('')
    try {
      await loadQr({ force: Boolean(status?.connected) })
      setInfo('QR atualizado. Escaneie a partir de outro aparelho.')
    } catch (err) {
      setError(err.message || 'Falha ao atualizar o QR')
    } finally {
      setBusy(false)
    }
  }

  async function handleDisconnect() {
    if (!window.confirm('Desconectar o WhatsApp desta agenda?')) return
    setBusy(true)
    setError('')
    setInfo('')
    try {
      const next = await api.whatsappDisconnect()
      setStatus(next)
      setQr(null)
      setPairing(null)
      setCodeIssuedAt(null)
      qrRequestedRef.current = false
      setInfo('WhatsApp desconectado.')
    } catch (err) {
      setError(err.message || 'Falha ao desconectar')
    } finally {
      setBusy(false)
    }
  }

  async function handleReconnect() {
    if (status?.connected && !window.confirm(REPLACE_SESSION_CONFIRM)) return
    setBusy(true)
    setError('')
    setInfo('')
    try {
      await api.whatsappReconnect()
      setQr(null)
      setPairing(null)
      setCodeIssuedAt(null)
      qrRequestedRef.current = false
      const next = await refreshStatus()
      if (next.connected) {
        setInfo('WhatsApp já estava conectado.')
      } else {
        setInfo('Pronto para parear de novo — use o QR em outro aparelho.')
        qrRequestedRef.current = true
        await loadQr({ force: false })
      }
    } catch (err) {
      setError(err.message || 'Falha ao reconectar')
    } finally {
      setBusy(false)
    }
  }

  const connected = Boolean(status?.connected)
  const configured = status?.configured !== false
  const statusLabel = connected ? 'Conectado' : 'Desconectado'
  const displayCode = formatPairingCode(pairing?.pairingCode)
  const connectedPhone = formatConnectedPhone(status?.phone)
  const generateLabel = hasLiveCode
    ? busy
      ? 'Gerando…'
      : 'Gerar novo código'
    : busy
      ? 'Gerando…'
      : 'Gerar código'

  return (
    <div className="agenda-surface animate-fade">
      <PageHeader
        title="Conectar WhatsApp"
        subtitle="Escaneie o QR em outro aparelho. O código por número é só alternativa."
        actions={
          <Link to="/conta" className="btn btn-ghost whatsapp-back-conta">
            Conta
          </Link>
        }
      />

      <div className="whatsapp-connect card">
        <div className="whatsapp-status-row">
          <span className="whatsapp-status-label">Status</span>
          <span
            className={`whatsapp-status-pill ${connected ? 'is-on' : 'is-off'}`}
            aria-live="polite"
          >
            <span className="whatsapp-status-dot" aria-hidden />
            {loading ? 'Verificando…' : statusLabel}
          </span>
        </div>

        {status?.instance ? (
          <p className="muted whatsapp-instance">
            Instância: <strong>{status.instance}</strong>
          </p>
        ) : null}

        {!configured ? (
          <Alert tone="error">
            Evolution API não está configurada neste ambiente. Peça ao responsável pelo deploy
            para definir as variáveis EVOLUTION_* no servidor.
          </Alert>
        ) : null}

        {connected ? (
          <div className="whatsapp-connected-panel">
            <p className="whatsapp-lead">
              WhatsApp conectado. Envio de agenda e lembretes automáticos de 24h usam este número.
            </p>
            {connectedPhone ? (
              <p className="whatsapp-connected-phone font-display">{connectedPhone}</p>
            ) : (
              <p className="muted">Número conectado disponível após a sincronização com a Evolution.</p>
            )}
            <Button
              type="button"
              variant="secondary"
              onClick={handleDisconnect}
              disabled={busy || loading}
            >
              Desconectar
            </Button>
          </div>
        ) : null}

        {!connected && configured ? (
          <>
            <div className="whatsapp-qr-block">
              <ol className="whatsapp-steps">
                <li>
                  Abra esta página em <strong>outro aparelho</strong> (computador ou outro celular).
                  Não dá para escanear o QR na própria tela do WhatsApp da Sabrina.
                </li>
                <li>
                  No celular da Sabrina: <strong>WhatsApp → Aparelhos conectados → Conectar um
                  aparelho</strong> e aponte a câmera para o QR abaixo.
                </li>
              </ol>

              <div className="whatsapp-qr-frame" aria-label="QR Code do WhatsApp">
                {qr?.qrBase64 ? (
                  <img src={qr.qrBase64} alt="QR Code para conectar o WhatsApp" />
                ) : (
                  <p className="muted">
                    {qr?.detail || (busy || loading ? 'Carregando QR…' : 'QR indisponível — toque em Atualizar')}
                  </p>
                )}
              </div>
              <p className="muted whatsapp-poll-hint">
                O status atualiza sozinho até conectar. O QR só muda se você tocar em Atualizar.
              </p>
              <Button
                type="button"
                className="btn-primary"
                onClick={handleRefreshQr}
                disabled={busy || loading}
              >
                {busy ? 'Aguarde…' : 'Atualizar QR'}
              </Button>
            </div>

            <details
              className="whatsapp-alt-details"
              open={phoneAltOpen}
              onToggle={(event) => setPhoneAltOpen(event.currentTarget.open)}
            >
              <summary className="whatsapp-alt-summary">Tentar com código por número</summary>
              <div className="whatsapp-phone-block">
                <Alert tone="error">
                  Em produção o código por número pode não funcionar no WhatsApp. Prefira o QR em
                  outro aparelho.
                </Alert>
                <ol className="whatsapp-steps">
                  <li>Digite o WhatsApp da Sabrina (DDD + número) e toque em Gerar código.</li>
                  <li>
                    No celular: <strong>WhatsApp → Aparelhos conectados → Conectar um aparelho →
                    Conectar com número de telefone</strong>.
                  </li>
                  <li>Digite o código de 8 caracteres (válido por cerca de 1 min).</li>
                </ol>

                <form
                  onSubmit={(event) => handleGenerateCode(event)}
                  className="whatsapp-phone-form"
                >
                  <Field label="WhatsApp (DDD + número)" hint="Ex.: 11987654321">
                    <input
                      className="input"
                      type="tel"
                      inputMode="numeric"
                      autoComplete="tel"
                      placeholder="11987654321"
                      value={phone}
                      onChange={(e) => setPhone(e.target.value)}
                      required
                    />
                  </Field>
                  <Button type="submit" variant="secondary" disabled={busy || loading}>
                    {generateLabel}
                  </Button>
                </form>

                {pairing?.pairingCode ? (
                  <div className="whatsapp-code-panel" aria-live="polite">
                    <p className="whatsapp-code-label">
                      {codeExpired ? 'Código expirado' : 'Seu código'}
                    </p>
                    <p
                      className={`whatsapp-code-value font-display ${codeExpired ? 'is-expired' : ''}`}
                    >
                      {displayCode}
                    </p>
                    {!codeExpired ? (
                      <p className="whatsapp-code-ttl muted">
                        Expira em {formatCountdown(codeMsLeft)}.
                      </p>
                    ) : (
                      <p className="whatsapp-code-ttl muted">
                        Toque em Gerar novo código para pedir outro.
                      </p>
                    )}
                    <div className="whatsapp-code-actions">
                      {!codeExpired ? (
                        <Button
                          type="button"
                          variant="secondary"
                          onClick={handleCopyCode}
                          disabled={busy}
                        >
                          Copiar código
                        </Button>
                      ) : null}
                      <Button
                        type="button"
                        variant="secondary"
                        onClick={(event) => handleGenerateCode(event, { force: true })}
                        disabled={busy || loading}
                      >
                        Gerar novo código
                      </Button>
                    </div>
                  </div>
                ) : pairing?.detail ? (
                  <p className="muted">{pairing.detail}</p>
                ) : null}
              </div>
            </details>
          </>
        ) : null}

        {info ? <Alert tone="ok">{info}</Alert> : null}
        {error ? <Alert tone="error">{error}</Alert> : null}

        <div className="whatsapp-actions">
          {connected ? (
            <Button
              type="button"
              variant="secondary"
              onClick={handleReconnect}
              disabled={busy || loading || !configured}
            >
              Trocar conexão
            </Button>
          ) : (
            <Button
              type="button"
              variant="secondary"
              onClick={handleReconnect}
              disabled={busy || loading || !configured}
            >
              Recomeçar pareamento
            </Button>
          )}
        </div>
      </div>
    </div>
  )
}
