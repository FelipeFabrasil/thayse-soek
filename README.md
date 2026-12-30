# Thayse Soek — Agenda

MVP de agendamento para **Thayse Soek** (Lash Designer), baseado no fluxo da agenda admin.

- **Backend:** Java 21 + Spring Boot 3 (REST, JPA, Security JWT)
- **Frontend:** React + Vite (área admin da dona)
- **Persistência:** H2 em arquivo por padrão; profile `postgres` pronto
- **WhatsApp:** integração Evolution API (env-driven; stub quando desligada)

Login é **somente da dona**, com **usuário + senha** (sem email). Clientes não autenticam no sistema.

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
cp .env.example .env   # inclui senha de teste local — não use em produção
mvn spring-boot:run
```

API em `http://localhost:8080`.

#### Login local (teste)

Com `backend/.env` a partir do `.env.example`, o seed grava a senha **com hash bcrypt** (nunca texto puro no banco):

| Campo | Valor |
|-------|-------|
| Usuário | `thayse` |
| Senha | `thayse-teste-local` (**somente teste local** — trocar em produção) |
| Nome | Thayse Soek |

Frontend: `cd frontend && npm install && npm run dev` → `http://localhost:5173` → usuário `thayse` + senha acima.

#### Produção / primeiro acesso real

Deixe `OWNER_PASSWORD` **vazio**. O seed cria a dona sem senha; ela usa `OWNER_INVITE_CODE` (gere com `openssl rand -hex 16`) no 1º acesso ou em **Esqueci minha senha** e escolhe a própria senha. Nunca faça commit de senha real.

Serviços seedados (tabela Thayse Soek — Lash Designer):

- Aplicação Volume Brasileiro — R$ 120,00
- Manutenção Vol Brasileiro Preto — R$ 70,00
- Manutenção Vol Brasileiro Marrom — R$ 90,00
- Aplicação Volume Brasileiro Marrom — R$ 140,00
- Hydra Gloss — R$ 60,00
- Lash Lifting — R$ 80,00
- Brow Lamination (sem designer) — R$ 90,00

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
| `OWNER_USERNAME` | Usuário de login (sem email) | `thayse` |
| `OWNER_NAME` | Nome exibido | `Thayse Soek` |
| `OWNER_PASSWORD` | **Só local:** senha de teste (hashed no seed). Vazio em produção | `thayse-teste-local` no `.env.example` |
| `OWNER_INVITE_CODE` | 1º acesso / reset quando não há senha seed | exemplo local; forte em prod |
| `DEV_USERNAME` | Segundo admin opcional; vazio = só a Thayse | vazio |
| `JWT_SECRET` | Segredo HMAC JWT (≥32 chars) | valor de exemplo |
| `JWT_EXPIRATION_MS` | Validade do token | `86400000` |
| `CORS_ALLOWED_ORIGINS` | Origins permitidas | `http://localhost:5173,...` |
| `DATABASE_URL` | JDBC URL | H2 file `./data/thayse-soek` |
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
| CRUD | `/api/services` | JWT | Serviços (`durationMinutes` opcional, só sugestão) |
| GET | `/api/services/price-catalog.pdf` | JWT | PDF A4 “Tabela de valores” (serviços ativos) |
| CRUD | `/api/clients` | JWT | Clientes |
| POST | `/api/clients/import-whatsapp` | JWT | Importa contatos selecionados (`{ contacts: [{ name, phone }] }`); telefone duplicado é ignorado |
| GET/POST/PUT | `/api/appointments` | JWT | Agendamentos (criação/edição usa `durationMinutes` do atendimento para calcular `endsAt` e **bloqueia conflitos** com HTTP 409). Sem duração, cai na sugestão do serviço ou 60 min |
| POST | `/api/appointments/batch` | JWT | Cria vários horários para o mesmo cliente (conflito por slot + entre slots do lote). Com `sendConfirmation=false` devolve preview da mensagem WhatsApp sem enviar |
| POST | `/api/appointments/send-agenda` | JWT | Envia (ou stub) a agenda WhatsApp com a lista de IDs já salvos — não altera `reminderSentAt` |
| POST | `/api/appointments/check-conflict` | JWT | Pré-checagem de conflito (duração informada no atendimento → intervalo; inclui bloqueio pessoal) |
| GET/POST | `/api/personal-blocks` | JWT | Bloqueios da agenda pessoal (dia inteiro ou faixa de horário) |
| DELETE | `/api/personal-blocks/{id}` | JWT | Remove um bloqueio e libera o período |
| POST | `/api/appointments/{id}/cancel` | JWT | Cancelar |
| POST | `/api/appointments/{id}/send-reminder` | JWT | Lembrete WhatsApp (manual; automático 24h antes via scheduler) |
| GET | `/api/whatsapp/status` | JWT | Status da instância Evolution (`conectado` / `desconectado`, `phone` quando aberto) |
| GET | `/api/whatsapp/contacts` | JWT | Contatos Evolution (`nome`+`telefone`, `alreadyClient`); HTTP 503 se WhatsApp desconectado |
| GET | `/api/whatsapp/qr` | JWT | QR (`?force=true` só após confirmar troca de sessão aberta) |
| POST | `/api/whatsapp/pairing-code` | JWT | Código de 8 chars (`{ phone, force? }`). Sem `force`, reutiliza código recente (~50s); `force:true` pede um novo |
| POST | `/api/whatsapp/disconnect` | JWT | Desconecta a instância `EVOLUTION_INSTANCE` |
| POST | `/api/whatsapp/reconnect` | JWT | Logout + recomeça pareamento da mesma instância |

Agenda admin: vistas **dia / semana / mês**, criar e editar/mover pelo calendário. A **agenda pessoal** permite bloquear um dia inteiro ou uma faixa em que a dona escolhe o início e o fim (consulta, compromisso). Enquanto o bloqueio existir, nenhum horário de cliente pode ser marcado nesse período; o bloqueio aparece na agenda para explicar o dia fechado. O fluxo **Marcar horários** é colaborativo: calendário + lista clara de dias/horários escolhidos; a dona informa a **duração daquele atendimento** (a sugestão do serviço só pré-preenche). Depois de salvar, o próximo passo óbvio é **enviar a agenda no WhatsApp** (Evolution ou copiar / abrir no WhatsApp se estiver em stub). Conflitos usam o intervalo `startsAt`–`endsAt` gravado no agendamento, não um tempo fixo do serviço. Não há agendamento público pelo cliente neste MVP.

Com `EVOLUTION_ENABLED=false` (padrão), confirmação de lote e send-reminder **registram stub no log** — útil para testar o fluxo sem Evolution. Com Evolution ligada, a dona pareia em **WhatsApp** / **Conta → Conectar WhatsApp**. Envio de agenda e lembretes usam a instância conectada; se estiver desconectada, a API devolve erro claro (HTTP 503) e a UI avisa. Lembretes automáticos (~24h antes) varrem `SCHEDULED` com `reminderSentAt` nulo na janela `REMINDER_HOURS_BEFORE`, enviam (ou stub) e gravam `reminderSentAt` só em sucesso. Reagendar limpa `reminderSentAt`.

## Postgres

```bash
export SPRING_PROFILES_ACTIVE=postgres
export DATABASE_URL=jdbc:postgresql://localhost:5432/thayse_soek
export DATABASE_USERNAME=thayse
export DATABASE_PASSWORD=thayse
cd backend && mvn spring-boot:run
```

## O que ainda falta (produto completo)

- Agendamento online pelo cliente (sem login)
- Reagendamento via WhatsApp pelo cliente
- Upload de fotos / fichas de unha
- Controle financeiro e pacotes
- Troca de senha / reset e auditoria
- CI contínua
