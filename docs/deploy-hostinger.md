# Deploy Sabrina Decker Nails — Hostinger VPS

Guia em PT-BR para colocar o app **inteiro** (Vite/React + Spring Boot + Postgres + Evolution/WhatsApp) no ar em um VPS Hostinger com Ubuntu e SSH.

Arquivos deste caminho:

| Arquivo | Uso |
|---------|-----|
| `docker-compose.prod.yml` | Stack de produção |
| `.env.production.example` | Modelo de segredos (copie para `.env` na VPS) |
| `deploy/Caddyfile` | HTTPS Let’s Encrypt → nginx (Vite estático) |
| `backend/Dockerfile` | Build da API Spring |
| `frontend/Dockerfile` | Build Vite + nginx (proxy `/api`) |

---

## Importante: precisa ser VPS (não hospedagem compartilhada)

Este projeto usa **Docker** (Java, Node/nginx, Postgres, Evolution). Em **hospedagem compartilhada** / “Web Hosting” da Hostinger **não** dá para rodar isso.

No hPanel, confirme um plano **VPS** (KVM) com:

- Acesso **root** por **SSH**
- Ubuntu 22.04 ou 24.04
- IP público fixo
- Ideal: **≥ 4 GB RAM** (recomendado **8 GB** se for subir Evolution + Spring juntos)

Se comprou só shared hosting, faça upgrade / troque para **VPS** antes de seguir.

---

## Visão da stack na VPS

```
Internet → Caddy :443 (HTTPS)
              ↓
         nginx :80  (arquivos Vite + proxy /api → Spring)
              ↓
         Spring :8080 → Postgres do app
                      → Evolution :8081 → WhatsApp
```

Portas **públicas**: só `22` (SSH), `80` e `443`.  
Postgres, Redis e Evolution **não** ficam expostos na internet.

Login é **somente da dona** (Sabrina). Clientes não autenticam no sistema.

**WhatsApp:** use uma instância Evolution **própria** (`EVOLUTION_INSTANCE=sabrina-decker`). Não reutilize a instância da Carol / Estética Deichmann.

---

## 1. Confirmar no hPanel (Hostinger)

1. Entre no [hPanel](https://hpanel.hostinger.com) → **VPS**.
2. Anote:
   - **IP público**
   - SO = Ubuntu
   - Usuário root (ou o usuário que a Hostinger mostrar)
   - Senha root **ou** chave SSH que você cadastrou
3. Se ainda não tiver chave SSH no PC:

```bash
# no seu PC (macOS / Linux / Git Bash)
ssh-keygen -t ed25519 -C "felipe-hostinger-sabrina"
# cole a chave .pub no hPanel → VPS → SSH keys
```

4. Teste o login:

```bash
ssh root@SEU_IP_PUBLICO
```

Segredos (senha root, chave privada, tokens) vão só em **Cursor Secrets** / gerenciador local — **nunca** no chat, PR ou Git.

---

## 2. Preparar o servidor

Na VPS (como root):

### 2.1 Atualizar e firewall

```bash
apt update && apt upgrade -y
apt install -y ufw ca-certificates curl git openssl

ufw allow OpenSSH
ufw allow 80/tcp
ufw allow 443/tcp
ufw --force enable
ufw status
```

### 2.2 Instalar Docker + Compose

```bash
curl -fsSL https://get.docker.com | sh
docker version
docker compose version
```

### 2.3 (Opcional) Usuário sem root

```bash
adduser felipe
usermod -aG sudo,docker felipe
# copie sua chave para /home/felipe/.ssh/authorized_keys
```

---

## 3. Clonar o repositório

```bash
cd /opt
git clone https://github.com/FelipeFabrasil/sabrina-decker.git
cd sabrina-decker
```

Repo privado: use um **Personal Access Token** do GitHub no lugar da senha (não cole o token em chat/PR). Preferível: **deploy key** só-leitura no GitHub.

---

## 4. Configurar o `.env` de produção

```bash
cp .env.production.example .env
nano .env   # ou vim
```

Preencha **obrigatoriamente**:

| Variável | Exemplo / como gerar |
|----------|----------------------|
| `DOMAIN` | `agenda.seudominio.com.br` (já com DNS apontando, ou ajuste depois) |
| `POSTGRES_PASSWORD` | senha forte só do banco do app |
| `JWT_SECRET` | `openssl rand -hex 32` |
| `OWNER_USERNAME` | `Thayse Soek` (usuário de login da dona) |
| `DEV_USERNAME` | `Felipe Fabrasil` (segundo admin, seed sem senha). Vazio = não cria |
| `OWNER_INVITE_CODE` | `openssl rand -hex 16` — código do 1º acesso / “esqueci a senha” (por username) |
| `CORS_ALLOWED_ORIGINS` | `https://agenda.seudominio.com.br` |
| `EVOLUTION_API_KEY` | `openssl rand -hex 32` |
| `EVOLUTION_POSTGRES_PASSWORD` | senha forte (só rede Docker) |
| `EVOLUTION_INSTANCE` | `sabrina-decker` (**não** reutilizar a da Carol) |

**Não** defina `OWNER_PASSWORD` como senha permanente. O seed cria a dona **sem senha**; no primeiro acesso ela usa `OWNER_INVITE_CODE` e escolhe a senha. O mesmo código serve para **Esqueci minha senha** na tela de login (informa o username da conta). Logada, ela pode trocar em **Conta**.

O seed também cria um segundo admin (`DEV_USERNAME`, padrão `Felipe Fabrasil`) **sem senha** e sem alterar a linha da Sabrina. Primeiro acesso: na tela de login, troque o usuário para esse nome → código de convite → criar senha.

`EVOLUTION_BASE_URL` e `EVOLUTION_SERVER_URL` já apontam para `http://evolution-api:8081` (rede interna). Não precisa publicar a Evolution na internet.

---

## 5. DNS (antes do HTTPS)

No registrador do domínio (Hostinger Domínios ou outro):

1. Crie um registro **A**:
   - Nome/host: `agenda` (ou `@` se for o domínio raiz)
   - Valor: **IP da VPS**
   - TTL: 300 (ou default)
2. Aguarde propagar (`dig +short agenda.seudominio.com.br` deve mostrar o IP).
3. Confirme que `DOMAIN` no `.env` é exatamente esse hostname (sem `https://`, sem barra).

O Caddy só emite o certificado Let’s Encrypt se o DNS já apontar para a VPS e as portas 80/443 estiverem abertas.

**Sem domínio ainda?** Suba a stack sem Caddy (seção 10) e acesse pelo IP na porta 8088 só para teste; para produção use domínio + HTTPS.

---

## 6. Subir a stack

Na raiz do repo (`/opt/sabrina-decker`):

```bash
docker compose -f docker-compose.prod.yml up -d --build
```

Primeiro build (Maven + Vite) demora vários minutos. Acompanhe:

```bash
docker compose -f docker-compose.prod.yml ps
docker compose -f docker-compose.prod.yml logs -f api
# Ctrl+C para sair dos logs
```

Health da API (de dentro da rede Docker):

```bash
docker compose -f docker-compose.prod.yml exec api \
  sh -c 'wget -qO- http://127.0.0.1:8080/api/health || true'
```

Se a imagem JRE não tiver `wget`, teste pelo Caddy depois do DNS:

```bash
curl -sS https://SEU_DOMINIO/api/health
# esperado: {"status":"ok","app":"sabrina-decker"}
```

Site: `https://SEU_DOMINIO` → tela de login da dona. No 1º acesso: usuário `Thayse Soek` → código de convite (`OWNER_INVITE_CODE`) → criar senha.

---

## 7. Parear WhatsApp (Evolution)

A dona pareia pelo app (**Conta → Conectar WhatsApp** ou menu **WhatsApp**). O backend cria/usa só a instância `EVOLUTION_INSTANCE` (padrão `sabrina-decker`) e **nunca** altera outras instâncias no mesmo host Evolution (ex.: Carol).

### 7.1 Variáveis no `.env`

| Variável | Valor típico |
|----------|--------------|
| `EVOLUTION_ENABLED` | `true` |
| `EVOLUTION_INSTANCE` | `sabrina-decker` |
| `EVOLUTION_API_KEY` | mesma chave do Evolution (sem colar no frontend) |
| `EVOLUTION_BASE_URL` | **prefira** o Evolution deste compose: `http://evolution-api:8081` (não mexe na Carol) |
| `EVOLUTION_SERVER_URL` | alinhada ao `SERVER_URL` do container Evolution |
| `CONFIG_SESSION_PHONE_CLIENT` | `Chrome` (igual Carol; oficial na v2.3.x) |
| `CONFIG_SESSION_PHONE_NAME` | `Chrome` |
| `CONFIG_SESSION_PHONE_VERSION` | ex. `2.3000.1037170828` (Carol ainda define; na 2.3.1+ pode ser ignorada — confira com `docker exec sabrina-evolution-api env \| grep PHONE`) |

Imagem Evolution neste compose: `evoapicloud/evolution-api:v2.3.8` (dedicada). No boot o Prisma aplica migrações no Postgres interno (`evolution_postgres_data`); backup opcional antes do upgrade 2.2.3 → 2.3.8. Recrie o container com `--force-recreate` para as envs `PHONE_*` entrarem de fato.

**Risco Carol:** este compose **não** altera a Evolution da Carol. Se `EVOLUTION_BASE_URL` apontar para um host compartilhado com `estetica-deichmann`, **não** reinicie/atualize esse host sem combinar.

### 7.2 No app (recomendado)

Link direto (após login): `https://SEU_DOMINIO/whatsapp` (se não estiver logada, o login volta para essa tela).

**No celular (preferido — mesmo aparelho):**

1. Abra o link → **Conectar pelo celular (código)**.
2. Digite o WhatsApp (DDD + número) → **Gerar código**.
3. No WhatsApp: **Aparelhos conectados → Conectar um aparelho → Conectar com número de telefone** → digite o código de 8 caracteres.
4. Espere **Conectado**.

**No computador (alternativa):** aba **QR no computador** → escaneie com o celular.

### 7.3 Fallback CLI (só se a tela falhar)

```bash
cd /opt/sabrina-decker
export EVOLUTION_API_KEY="$(grep '^EVOLUTION_API_KEY=' .env | cut -d= -f2-)"
export INSTANCE="$(grep '^EVOLUTION_INSTANCE=' .env | cut -d= -f2-)"

docker run --rm --network sabrina-net curlimages/curl:8.5.0 \
  -s -X POST "http://evolution-api:8081/instance/create" \
  -H "apikey: ${EVOLUTION_API_KEY}" \
  -H "Content-Type: application/json" \
  -d "{\"instanceName\":\"${INSTANCE}\",\"qrcode\":true,\"integration\":\"WHATSAPP-BAILEYS\"}"
```

### 7.4 Lembretes automáticos (~24h)

Com a instância conectada, o job envia lembretes para agendamentos `SCHEDULED` na janela `REMINDER_HOURS_BEFORE` (padrão **24h**), sem duplicar (`reminderSentAt`). Se o WhatsApp estiver desconectado, o envio falha com aviso claro e **não** marca `reminderSentAt`.

---

## 8. Cutover (checklist de go-live)

1. [ ] Stack Hostinger no ar: `https://SEU_DOMINIO/api/health` → ok  
2. [ ] 1º acesso da dona: `OWNER_USERNAME` (`Thayse Soek`) + `OWNER_INVITE_CODE` → ela cria a senha  
3. [ ] Clientes, serviços e agenda ok  
4. [ ] WhatsApp pareado; teste de lembrete ok  
5. [ ] Avisar Sabrina do **endereço** (favoritos / atalho no celular)  
6. [ ] Backup do Postgres configurado (seção 11)

---

## 9. UptimeRobot (opcional)

1. Conta em [uptimerobot.com](https://uptimerobot.com) (plano free ok).
2. Monitor **HTTPS** → `https://SEU_DOMINIO/api/health` a cada 5 min.
3. Alerta por e-mail/Telegram se falhar.

---

## 10. Sem domínio / só IP (teste)

Para validar Docker antes do DNS:

```bash
# sobe tudo menos o Caddy
docker compose -f docker-compose.prod.yml up -d --build \
  postgres api web evolution-postgres evolution-redis evolution-api

# publica o nginx temporariamente (só para teste; feche depois)
docker compose -f docker-compose.prod.yml run -d --name sabrina-web-tmp \
  -p 8088:80 --network sabrina-net \
  web
```

Acesse `http://SEU_IP:8088`, libere `8088/tcp` no UFW só enquanto testa, depois remova a publicação e use só Caddy.

---

## 11. Operação do dia a dia

```bash
cd /opt/sabrina-decker

# status
docker compose -f docker-compose.prod.yml ps

# logs
docker compose -f docker-compose.prod.yml logs -f --tail=100 api web evolution-api

# atualizar código
git pull

# VPS atual (nginx temporário sabrina-web-tmp): rebuild API + web, sem Caddy
docker compose -f docker-compose.prod.yml up -d --build api
docker compose -f docker-compose.prod.yml up -d --build web
docker rm -f sabrina-web-tmp
docker compose -f docker-compose.prod.yml run -d --name sabrina-web-tmp \
  -p 127.0.0.1:3090:80 --network sabrina-net web

# Stack completa com Caddy (quando o cutover HTTPS estiver ativo):
# docker compose -f docker-compose.prod.yml up -d --build

# Conferir usuários admin (só leitura)
docker compose -f docker-compose.prod.yml exec -T postgres \
  psql -U sabrina -d sabrina_decker -c \
  "SELECT id, username, name,
          (password_hash IS NULL) AS sem_senha,
          must_change_password
     FROM owner_users
    ORDER BY id;"

# Fallback se o seed não criou o segundo admin (não mexe na Sabrina; sem senha)
docker compose -f docker-compose.prod.yml exec -T postgres \
  psql -U sabrina -d sabrina_decker -v ON_ERROR_STOP=1 -c \
  "INSERT INTO owner_users (username, name, email, password_hash, must_change_password, created_at)
   SELECT 'Felipe Fabrasil', 'Felipe Fabrasil', 'dev@thayse-soek.local', NULL, TRUE, NOW()
    WHERE NOT EXISTS (
      SELECT 1 FROM owner_users
       WHERE lower(username) = lower('Felipe Fabrasil')
    )
    AND NOT EXISTS (
      SELECT 1 FROM owner_users
       WHERE lower(email) = lower('dev@thayse-soek.local')
    );"

# backup rápido do Postgres do app
docker compose -f docker-compose.prod.yml exec -T postgres \
  pg_dump -U sabrina -d sabrina_decker -F c > backup-$(date +%F).dump
```

Guarde backups fora da VPS (PC ou object storage). Ajuste `-U` / banco se mudou `POSTGRES_USER` / `POSTGRES_DB` no `.env`.

---

## 12. Troubleshooting

| Sintoma | O que checar |
|---------|----------------|
| Caddy não sobe / sem HTTPS | DNS A aponta para o IP? Portas 80/443 no UFW? `DOMAIN` correto no `.env`? `docker logs sabrina-decker-caddy` |
| Site abre, `/api` 502 | `docker logs sabrina-decker-api`; API ainda buildando? Postgres healthy? |
| API não conecta no banco | `POSTGRES_PASSWORD` igual no `.env`? Container `postgres` up? Profile `postgres` ativo? |
| WhatsApp stub | `EVOLUTION_ENABLED=true` e as três `EVOLUTION_*` no `.env`? `docker compose ... up -d` de novo após editar `.env` |
| QR conecta no número da Carol | Instância errada — use `EVOLUTION_INSTANCE=sabrina-decker` e celular da Sabrina |
| QR não conecta | IPv4 ok na VPS; recreate Evolution; apague instância e crie de novo |
| Pouca RAM / OOM | Suba o plano VPS; reduza `JAVA_OPTS`; `docker stats` |
| Clone privado falhou | PAT ou deploy key; não use senha da conta GitHub |

---

## 13. Checklist rápido

- [ ] VPS Ubuntu + SSH root + IP
- [ ] UFW: 22, 80, 443
- [ ] Docker instalado
- [ ] Repo clonado em `/opt/sabrina-decker`
- [ ] `.env` preenchido a partir de `.env.production.example` (sem senhas de demo)
- [ ] DNS A → IP da VPS
- [ ] `docker compose -f docker-compose.prod.yml up -d --build`
- [ ] Evolution pareada (instância **Sabrina**) + teste WhatsApp
- [ ] Lembretes 24h conferidos / monitor opcional

Segredos **nunca** vão no Git. O arquivo `.env` já está no `.gitignore`.
