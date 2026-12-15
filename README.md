# Thayse Soek — Agenda

MVP de agendamento para **Thayse Soek** (Lash Designer), baseado no fluxo da agenda admin.

- **Backend:** Java 21 + Spring Boot 3 (REST, JPA, Security JWT)
- **Frontend:** React + Vite (área admin da dona)
- **Persistência:** H2 em arquivo por padrão; profile `postgres` pronto
- **WhatsApp:** integração Evolution API (env-driven; stub quando desligada)

Login é **somente da dona**. Clientes não autenticam no sistema.

## Estrutura

```
backend/     API Spring Boot
frontend/    Painel React (Vite)
deploy/      Caddy (HTTPS em produção)
docs/        Guias (ex.: deploy Hostinger VPS)
```

## Deploy (produção)

Produção na Hostinger exige **VPS com SSH + Docker** (não shared hosting).  
Guia completo em PT-BR: [`docs/deploy-hostinger.md`](docs/deploy-hostinger.md).

Arquivos: `docker-compose.prod.yml`, `.env.production.example`, `deploy/Caddyfile`.

## Pré-requisitos

- Java 21+
- Maven 3.9+ (ou 3.8+)
- Node.js 20+ / npm

## Como rodar

### 1. Backend

```bash
cd backend
cp .env.example .env   # opcional — variáveis também podem ir no shell
mvn spring-boot:run
```

API em `http://localhost:8080`.

Primeiro acesso (seed sem senha fixa):

| Campo | Valor |
|-------|-------|
| Usuário | `Thayse Soek` (`OWNER_USERNAME`) ou `Felipe Fabrasil` (`DEV_USERNAME`) |
| Código de convite | `OWNER_INVITE_CODE` (ex. local: `thayse-primeira-senha`; em produção use `openssl rand -hex 16`) |

**Senha:** o seed **não** grava senha permanente. No 1º acesso (ou em **Esqueci minha senha**), informe o username + `OWNER_INVITE_CODE` e escolha a senha. `OWNER_PASSWORD` é só legado (migração de hash antigo) — deixe vazio e **nunca** commit uma senha real. Logada, **Conta → Alterar senha**.

Serviços seedados (tabela de valores oficial):

- Mão e Pé — R$ 73,00
- Mão — R$ 35,00
- Pé — R$ 38,00
- Esmaltação em gel na mão — R$ 80,00
- Esmaltação em gel no pé — R$ 75,00
- Blindagem + esmaltação em gel — R$ 80,00
- Spa dos pés — R$ 90,00
- Somente cutícula — R$ 25,00
- Somente esmaltar — R$ 25,00
- Alongamento molde F1 no gel — R$ 150,00
- Manutenção — R$ 100,00

### 2. Frontend

```bash
cd frontend
npm install
npm run dev
```

Painel em `http://localhost:5173` (proxy `/api` → `:8080` no Vite).

## Variáveis de ambiente

### Backend (`backend/.env.example`)

| Variável | Descrição | Default |
|----------|-----------|---------|
| `SERVER_PORT` | Porta HTTP | `8080` |
| `OWNER_USERNAME` | Usuário de login da dona (seed) | `Thayse Soek` |
| `OWNER_INVITE_CODE` | Código do 1º acesso / redefinição (por username) | `thayse-primeira-senha` (só exemplo local) |
| `OWNER_NAME` | Nome exibido da dona | `Thayse Soek` |
| `DEV_USERNAME` | Segundo admin (desenvolvedor); vazio = não cria | `Felipe Fabrasil` |
| `DEV_NAME` | Nome exibido do segundo admin | `Felipe Fabrasil` |
| `DEV_EMAIL` | Placeholder unique (`owner_users.email` é NOT NULL) | `dev@thayse-soek.local` |
| `OWNER_EMAIL` | Legado (só achar contas antigas sem username) | vazio |
| `OWNER_PASSWORD` | Legado (só migra senha seed antiga); **não** use como senha | vazio |
| `JWT_SECRET` | Segredo HMAC JWT (≥32 chars) | valor de exemplo |
| `JWT_EXPIRATION_MS` | Validade do token | `86400000` |
| `CORS_ALLOWED_ORIGINS` | Origins permitidas | `http://localhost:5173,...` |
| `DATABASE_URL` | JDBC URL | H2 file `./data/sabrina-decker` |
| `DATABASE_USERNAME` | Usuário DB | `sa` |
| `DATABASE_PASSWORD` | Senha DB | vazio |
| `DATABASE_DRIVER` | Driver JDBC | `org.h2.Driver` |
| `SPRING_PROFILES_ACTIVE` | Use `postgres` para Postgres | — |
| `EVOLUTION_ENABLED` | Liga envio real WhatsApp | `false` |
| `EVOLUTION_BASE_URL` | Base URL da Evolution API | vazio |
| `EVOLUTION_API_KEY` | API key (`apikey` header) | vazio |
| `EVOLUTION_INSTANCE` | Nome da instância | vazio |
| `REMINDER_HOURS_BEFORE` | Janela do lembrete automático (horas antes do horário) | `24` |
| `REMINDER_CHECK_INTERVAL_MS` | Intervalo do job de lembretes (ms) | `300000` (5 min) |

### Frontend (`frontend/.env.example`)

| Variável | Descrição |
|----------|-----------|
| `VITE_API_BASE_URL` | Base da API. Vazio = mesmo host / proxy Vite |

## Endpoints principais

| Método | Path | Auth | Descrição |
|--------|------|------|-----------|
| POST | `/api/auth/login` | não | Login da dona → JWT |
| GET | `/api/auth/status` | não | Se o usuário ainda precisa criar senha |
| POST | `/api/auth/setup-password` | não | 1º acesso com `OWNER_INVITE_CODE` → JWT |
| POST | `/api/auth/reset-password` | não | Esqueci a senha com o mesmo código → JWT |
| POST | `/api/auth/change-password` | JWT | Troca senha (senha atual + nova) |
| GET | `/api/health` | não | Health check |
| CRUD | `/api/services` | JWT | Serviços |
| GET | `/api/services/price-catalog.pdf` | JWT | PDF A4 “Tabela de valores” (serviços ativos) |
| CRUD | `/api/clients` | JWT | Clientes |
| GET/POST/PUT | `/api/appointments` | JWT | Agendamentos (criação/edição calcula `endsAt` pela duração do serviço e **bloqueia conflitos** com HTTP 409) |
| POST | `/api/appointments/batch` | JWT | Cria vários horários para o mesmo cliente (conflito por slot + entre slots do lote). Com `sendConfirmation=false` devolve preview da mensagem WhatsApp sem enviar |
| POST | `/api/appointments/send-agenda` | JWT | Envia (ou stub) a agenda WhatsApp com a lista de IDs já salvos — não altera `reminderSentAt` |
| POST | `/api/appointments/check-conflict` | JWT | Pré-checagem de conflito (duração do serviço → intervalo) |
| POST | `/api/appointments/{id}/cancel` | JWT | Cancelar |
| POST | `/api/appointments/{id}/send-reminder` | JWT | Lembrete WhatsApp (manual; automático 24h antes via scheduler) |
| GET | `/api/whatsapp/status` | JWT | Status da instância Evolution (`conectado` / `desconectado`, `phone` quando aberto) |
| GET | `/api/whatsapp/qr` | JWT | QR (`?force=true` só após confirmar troca de sessão aberta) |
| POST | `/api/whatsapp/pairing-code` | JWT | Código de 8 chars (`{ phone, force? }`). Sem `force`, reutiliza código recente (~50s); `force:true` pede um novo |
| POST | `/api/whatsapp/disconnect` | JWT | Desconecta a instância `EVOLUTION_INSTANCE` |
| POST | `/api/whatsapp/reconnect` | JWT | Logout + recomeça pareamento da mesma instância |

Agenda admin: vistas **dia / semana / mês**, criar e editar/mover pelo calendário. O fluxo **Marcar horários** é colaborativo: calendário + lista clara de dias/horários escolhidos; depois de salvar, o próximo passo óbvio é **enviar a agenda no WhatsApp** (Evolution ou copiar / abrir no WhatsApp se estiver em stub). Conflitos de horário sobrepostos são bloqueados no backend e avisados no formulário.

Com `EVOLUTION_ENABLED=false` (padrão), confirmação de lote e send-reminder **registram stub no log** — útil para testar o fluxo sem Evolution. Com Evolution ligada, a dona pareia em **WhatsApp** / **Conta → Conectar WhatsApp**. Envio de agenda e lembretes usam a instância conectada; se estiver desconectada, a API devolve erro claro (HTTP 503) e a UI avisa. Lembretes automáticos (~24h antes) varrem `SCHEDULED` com `reminderSentAt` nulo na janela `REMINDER_HOURS_BEFORE`, enviam (ou stub) e gravam `reminderSentAt` só em sucesso. Reagendar limpa `reminderSentAt`.

## Postgres

```bash
export SPRING_PROFILES_ACTIVE=postgres
export DATABASE_URL=jdbc:postgresql://localhost:5432/sabrina_decker
export DATABASE_USERNAME=sabrina
export DATABASE_PASSWORD=sabrina
cd backend && mvn spring-boot:run
```

## O que ainda falta (produto completo)

- Agendamento online pelo cliente (sem login)
- Reagendamento via WhatsApp pelo cliente
- Upload de fotos / fichas de unha
- Controle financeiro e pacotes
- Troca de senha / reset e auditoria
- CI contínua
