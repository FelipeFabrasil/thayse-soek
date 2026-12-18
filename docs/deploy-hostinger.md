# Deploy Thayse Soek — Hostinger VPS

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
Internet → nginx host :443 (HTTPS, Let’s Encrypt / sslip)
              ↓  proxy → 127.0.0.1:8090
         nginx container (Vite + /api → Spring)
              ↓
         Spring → Postgres / Evolution
```

Go-live: **nginx no host** termina TLS e encaminha para o `web` em `127.0.0.1:8090`.  
URL: **https://thayse-soek.187-4-209-52.sslip.io** (sem porta).  
`CORS_ALLOWED_ORIGINS` deve ser exatamente essa origem (**sem** `:8443`). Origin errada → **403** no browser (Spring CORS); wget interno sem Origin → 400.

Alternativa: Caddy do compose em 8080/8443 (certificado interno).

Login é **somente da dona** (Thayse). Clientes não autenticam no sistema.

**WhatsApp:** use uma instância Evolution **própria** (`EVOLUTION_INSTANCE=thayse-soek`). Não reutilize instâncias de outros apps.

---

## 1. Confirmar no hPanel (Hostinger)

1. Entre no [hPanel](https://hpanel.hostinger.com) → **VPS**.
2. Anote:
   - **IP público** — VPS Thayse: `187.4.209.52`
   - SO = Ubuntu
   - Usuário root (ou o usuário que a Hostinger mostrar)
   - Senha root **ou** chave SSH que você cadastrou
3. Se ainda não tiver chave SSH no PC:

```bash
# no seu PC (macOS / Linux / Git Bash)
ssh-keygen -t ed25519 -C "felipe-hostinger-thayse"
# cole a chave .pub no hPanel → VPS → SSH keys
```

4. Teste o login:

```bash
ssh root@187.4.209.52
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
# Caddy da Thayse (Sabrina já usa 80/443)
ufw allow 8080/tcp
ufw allow 8443/tcp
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
git clone https://github.com/FelipeFabrasil/thayse-soek.git
cd thayse-soek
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
| `DOMAIN` | `thayse-soek.187-4-209-52.sslip.io` (escolha atual; ou domínio próprio) |
| `POSTGRES_PASSWORD` | senha forte só do banco do app |
| `JWT_SECRET` | `openssl rand -hex 32` |
| `OWNER_USERNAME` | `thayse` (login só com usuário + senha; sem email) |
| `DEV_USERNAME` | opcional (segundo admin). Vazio = não cria |
| `OWNER_INVITE_CODE` | `openssl rand -hex 16` — código do 1º acesso / “esqueci a senha” |
| `CORS_ALLOWED_ORIGINS` | Exato: `https://thayse-soek.187-4-209-52.sslip.io` (sem porta). Ou pattern `https://*.sslip.io` (1 label; multi-nível sslip → preferir exato) |
| `EVOLUTION_API_KEY` | `openssl rand -hex 32` |
| `EVOLUTION_POSTGRES_PASSWORD` | senha forte (só rede Docker) |
| `EVOLUTION_INSTANCE` | `thayse-soek` (**instância dedicada**) |

**Não** defina `OWNER_PASSWORD` em produção. O seed cria a dona **sem senha**; no primeiro acesso ela usa `OWNER_INVITE_CODE` e escolhe a senha. O mesmo código serve para **Esqueci minha senha** (informa o username). Logada, ela pode trocar em **Conta**.

`DEV_USERNAME` vazio por padrão (só a Thayse). Se preencher, o segundo admin também usa o mesmo `OWNER_INVITE_CODE` no 1º acesso.

`EVOLUTION_BASE_URL` e `EVOLUTION_SERVER_URL` já apontam para `http://evolution-api:8081` (rede interna). Não precisa publicar a Evolution na internet.

---

## 5. DNS (antes do HTTPS)

VPS IPv4: **`187.4.209.52`**.

### Opção atual: sslip.io (sem domínio pago)

`DOMAIN=thayse-soek.187-4-209-52.sslip.io` já resolve para `187.4.209.52` (confirmado com `dig +short thayse-soek.187-4-209-52.sslip.io`).  
**Não** precisa criar registro A no registrador. Caddy usa esse hostname no `{$DOMAIN}` e pede Let’s Encrypt.

Confirme no `.env`:

- `DOMAIN=thayse-soek.187-4-209-52.sslip.io`
- `CORS_ALLOWED_ORIGINS=https://thayse-soek.187-4-209-52.sslip.io`

URL pública: **https://thayse-soek.187-4-209-52.sslip.io**

### Opção alternativa: domínio próprio

No registrador (Hostinger Domínios ou outro):

1. Crie um registro **A**:
   - Nome/host: `agenda` (ou `@` se for o domínio raiz)
   - Valor: **`187.4.209.52`**
   - TTL: 300 (ou default)
2. Aguarde propagar (`dig +short agenda.seudominio.com.br` deve mostrar `187.4.209.52`).
3. Confirme que `DOMAIN` no `.env` é exatamente esse hostname (sem `https://`, sem barra) e ajuste `CORS_ALLOWED_ORIGINS`.

O Caddy só emite o certificado Let’s Encrypt se o DNS já apontar para a VPS e as portas 80/443 estiverem abertas.

**Sem hostname ainda?** Suba a stack sem Caddy (seção 10) e acesse pelo IP na porta 8088 só para teste; para produção use sslip.io ou domínio + HTTPS.

---

## 6. Subir a stack

### 6.1 Go-live (nginx host → `127.0.0.1:8090`)

```bash
cd /opt/thayse-soek
# CORS = Origin do browser (HTTPS 443 → SEM :porta)
sed -i 's|^CORS_ALLOWED_ORIGINS=.*|CORS_ALLOWED_ORIGINS=https://thayse-soek.187-4-209-52.sslip.io|' .env
grep CORS_ALLOWED_ORIGINS .env

# publique o web só em localhost:8090 (ajuste o compose ou):
docker compose -f docker-compose.prod.yml --env-file .env up -d --build
docker compose -f docker-compose.prod.yml port web 80 2>/dev/null || true
# se ainda não mapeou 8090:
docker update --help >/dev/null
# preferível: no service web do compose, ports: ["127.0.0.1:8090:80"] e recriar
```

No **nginx do host**, site da Thayse deve enviar forwarded headers:

```nginx
proxy_set_header Host $host;
proxy_set_header X-Real-IP $remote_addr;
proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
proxy_set_header X-Forwarded-Proto $scheme;
proxy_set_header X-Forwarded-Host $host;
# Forward JWT (Bearer) — some nginx setups drop Authorization unless set explicitly
proxy_set_header Authorization $http_authorization;
proxy_pass http://127.0.0.1:8090;
```

CSRF off. CORS do Spring Security está **desligado** (`http.cors.disable`) — SPA same-origin + JWT.

**Hostname Docker único:** o nginx do `web` faz `proxy_pass http://thayse-soek-api:8080` (container_name). **Não** use o alias curto `api` — na VPS compartilhada com a Sabrina, `api` pode resolver na API errada (`"app":"sabrina-decker"`) e gerar 403 CORS fantasma. Confirme:

```bash
curl -sS http://127.0.0.1:8090/api/health
# esperado: "app":"thayse-soek" (nunca sabrina-decker)
```

No nginx host: `X-Forwarded-Proto $scheme`.

### 6.2 Alternativas

- Caddy do compose em 8080/8443 (`tls internal`) — aí CORS precisa de `:8443`.
- `docker-compose.behind-sabrina.yml` — legado (proxy no Caddy da Sabrina).

Health da API (de dentro da rede Docker):

```bash
docker compose -f docker-compose.prod.yml exec api \
  sh -c 'wget -qO- http://127.0.0.1:8080/api/health || true'
```

Se a imagem JRE não tiver `wget`, teste pelo Caddy depois do DNS:

```bash
curl -sS https://SEU_DOMINIO/api/health
# esperado: {"status":"ok","app":"thayse-soek"}
```

Site: `https://SEU_DOMINIO` → tela de login da dona. No 1º acesso: usuário `thayse` → código de convite (`OWNER_INVITE_CODE`) → criar senha.

---

## 7. Parear WhatsApp (Evolution)

A dona pareia pelo app (**Conta → Conectar WhatsApp** ou menu **WhatsApp**). O backend cria/usa só a instância `EVOLUTION_INSTANCE` (padrão `thayse-soek`).

### 7.1 Variáveis no `.env`

| Variável | Valor típico |
|----------|--------------|
| `EVOLUTION_ENABLED` | `true` |
| `EVOLUTION_INSTANCE` | `thayse-soek` |
| `EVOLUTION_API_KEY` | mesma chave do Evolution (sem colar no frontend) |
| `EVOLUTION_BASE_URL` | `http://thayse-evolution-api:8081` (**container_name**, não `evolution-api`) |
| `EVOLUTION_SERVER_URL` | mesma URL (vira `SERVER_URL` no container Evolution) |
| `CONFIG_SESSION_PHONE_CLIENT` | `Chrome` |
| `CONFIG_SESSION_PHONE_NAME` | `Chrome` |
| `CONFIG_SESSION_PHONE_VERSION` | ex. `2.3000.1037170828` (confira com `docker exec thayse-evolution-api env \| grep PHONE`) |

Imagem Evolution: `evoapicloud/evolution-api:v2.3.8` (dedicada, porta **interna** 8081). Outras Evolutions na VPS (`sabrina-evolution-api`, `evolution-evolution-api-1` no host `:8080`) **não** recebem o tráfego Docker interno da Thayse — desde que `EVOLUTION_BASE_URL` use `thayse-evolution-api`.

### 7.2 No app (recomendado — QR em outro aparelho)

Link: `https://SEU_DOMINIO/whatsapp`.

1. Abra o painel em **outro aparelho** (computador ou segundo celular) — não dá para escanear o QR na própria tela do WhatsApp da Thayse.
2. Em **Conta → Conectar WhatsApp** (ou menu **WhatsApp**), o status vem de `/api/whatsapp/status`. Se já estiver **Conectado**, a UI **não** chama `/qr`.
3. Se **Desconectado**, a página pede o QR uma vez (`GET /api/whatsapp/qr`). Escaneie: WhatsApp → **Aparelhos conectados → Conectar um aparelho**.
4. Espere o pill **Conectado** (poll de status a cada ~4s). Use **Atualizar QR** só se a imagem não aparecer.
5. Alternativa (código): abra **Tentar com código por número** → DDD+número → **Gerar código** → no celular **Conectar com número de telefone**.

Se a sessão já estiver `open` na Evolution, `/qr` devolve `connected` na hora (sem hang / nginx 502).

### 7.3 Recuperar Evolution na VPS (QR/código falhando)

```bash
cd /opt/thayse-soek

# 1) Confirme hosts únicos e PHONE_*
grep -E '^(EVOLUTION_|CONFIG_SESSION_PHONE)' .env
docker exec thayse-soek-api printenv EVOLUTION_BASE_URL EVOLUTION_INSTANCE EVOLUTION_ENABLED
docker exec thayse-evolution-api env | grep -E 'SERVER_|PHONE_|AUTHENTICATION_API_KEY' | sed 's/AUTHENTICATION_API_KEY=.*/AUTHENTICATION_API_KEY=***/'

# Se ainda tiver evolution-api (sem prefixo), corrija:
sed -i 's|http://evolution-api:8081|http://thayse-evolution-api:8081|g' .env

# 2) Recrie stack Evolution + API (pega SERVER_URL/PHONE_* novos)
docker compose -f docker-compose.prod.yml --env-file .env up -d --force-recreate \
  evolution-postgres evolution-redis evolution-api api

# 3) Quem está pareado? ownerJid = WhatsApp real; number = input do pareamento (pode divergir)
KEY=$(grep '^EVOLUTION_API_KEY=' .env | cut -d= -f2-)
INST=$(grep '^EVOLUTION_INSTANCE=' .env | cut -d= -f2-)
docker exec thayse-evolution-api wget -qO- \
  --header="apikey: $KEY" \
  "http://127.0.0.1:8081/instance/connectionState/$INST"; echo
docker exec thayse-evolution-api wget -qO- \
  --header="apikey: $KEY" \
  "http://127.0.0.1:8081/instance/fetchInstances?instanceName=$INST" | head -c 2000; echo

# 4) Logout + delete (limpa sessão Baileys e contatos syncados no Postgres da Evolution)
docker exec thayse-evolution-api wget -qO- --method=DELETE \
  --header="apikey: $KEY" \
  "http://127.0.0.1:8081/instance/logout/$INST" || true
docker exec thayse-evolution-api wget -qO- --method=DELETE \
  --header="apikey: $KEY" \
  "http://127.0.0.1:8081/instance/delete/$INST" || true

# 5) No app: Conta → WhatsApp → QR em outro aparelho OU código com o número da Thayse
#    (41) 9861-7621 → 554198617621. NÃO use o número do Felipe.
# 6) Confira ownerJid = 554198617621… e Importar do WhatsApp de novo.
# 7) Se ainda falhar, limpe volume de sessões:
# docker compose -f docker-compose.prod.yml --env-file .env stop evolution-api
# docker volume rm thayse-soek_evolution_instances   # nome: docker volume ls | grep evolution
# docker compose -f docker-compose.prod.yml --env-file .env up -d evolution-api
```

### 7.4 Fallback CLI (rede `thayse-net`)

```bash
cd /opt/thayse-soek
export EVOLUTION_API_KEY="$(grep '^EVOLUTION_API_KEY=' .env | cut -d= -f2-)"
export INSTANCE="$(grep '^EVOLUTION_INSTANCE=' .env | cut -d= -f2-)"

docker run --rm --network thayse-net curlimages/curl:8.5.0 \
  -s -X POST "http://thayse-evolution-api:8081/instance/create" \
  -H "apikey: ${EVOLUTION_API_KEY}" \
  -H "Content-Type: application/json" \
  -d "{\"instanceName\":\"${INSTANCE}\",\"qrcode\":false,\"integration\":\"WHATSAPP-BAILEYS\",\"number\":\"55DDDNUMERO\"}"
```

### 7.5 Lembretes automáticos (~24h)

Com a instância conectada, o job envia lembretes para agendamentos `SCHEDULED` na janela `REMINDER_HOURS_BEFORE` (padrão **24h**), sem duplicar (`reminderSentAt`).

---

## 8. Cutover (checklist de go-live)

1. [ ] Stack Hostinger no ar: `https://SEU_DOMINIO/api/health` → ok  
2. [ ] 1º acesso da dona: `OWNER_USERNAME` (`thayse`) + `OWNER_INVITE_CODE` → ela cria a senha  
3. [ ] Clientes, serviços e agenda ok  
4. [ ] WhatsApp pareado; teste de lembrete ok  
5. [ ] Avisar Thayse do **endereço** (favoritos / atalho no celular)  
6. [ ] Backup do Postgres configurado (seção 11)

---

## 9. UptimeRobot (opcional)

1. Conta em [uptimerobot.com](https://uptimerobot.com) (plano free ok).
2. Monitor **HTTPS** → `https://SEU_DOMINIO/api/health` a cada 5 min.
3. Alerta por e-mail/Telegram se falhar.

---

## 10. Sem domínio / só IP (teste)

```bash
# sobe tudo menos o Caddy
docker compose -f docker-compose.prod.yml up -d --build \
  postgres api web evolution-postgres evolution-redis evolution-api

# publica o nginx temporariamente (só para teste; feche depois)
docker compose -f docker-compose.prod.yml run -d --name thayse-web-tmp \
  -p 8088:80 --network thayse-net \
  web
```

Acesse `http://SEU_IP:8088`, libere `8088/tcp` no UFW só enquanto testa, depois remova a publicação e use só Caddy.

---

## 11. Operação do dia a dia

```bash
cd /opt/thayse-soek

# status
docker compose -f docker-compose.prod.yml ps

# logs
docker compose -f docker-compose.prod.yml logs -f --tail=100 api web evolution-api

# atualizar código
git pull

# rebuild API + web
docker compose -f docker-compose.prod.yml up -d --build api web

# Conferir usuários admin (só leitura)
docker compose -f docker-compose.prod.yml exec -T postgres \
  psql -U thayse -d thayse_soek -c \
  "SELECT id, username, name,
          (password_hash IS NULL) AS sem_senha,
          must_change_password
     FROM owner_users
    ORDER BY id;"

# backup rápido do Postgres do app
docker compose -f docker-compose.prod.yml exec -T postgres \
  pg_dump -U thayse -d thayse_soek -F c > backup-$(date +%F).dump
```

Guarde backups fora da VPS. Ajuste `-U` / banco se mudou `POSTGRES_USER` / `POSTGRES_DB` no `.env`.

---

## 12. Troubleshooting

| Sintoma | O que checar |
|---------|----------------|
| Browser 403 em POST `/api/auth/*`, wget interno 400 | `CORS_ALLOWED_ORIGINS` deve bater com o `Origin` (sem `:8443` se URL sem porta). CSRF já está off. |
| Site abre, `/api` 502 | `docker logs thayse-soek-api`; API ainda buildando? Postgres healthy? |
| API não conecta no banco | `POSTGRES_PASSWORD` igual no `.env`? Container `postgres` up? Profile `postgres` ativo? |
| WhatsApp stub | `EVOLUTION_ENABLED=true` e as três `EVOLUTION_*` no `.env`? Recrie após editar `.env` |
| QR no número errado | Confirme `EVOLUTION_INSTANCE=thayse-soek` e o celular da Thayse |
| Import puxa agenda de outro número | `ownerJid` (Baileys) ≠ `number` (pareamento). UI usa `ownerJid`. Logout no app **apaga** a instância; depois pareie **só** o WhatsApp da Thayse. VPS: §7.3 |
| QR não conecta | IPv4 ok na VPS; recreate Evolution; apague instância e crie de novo |
| Pouca RAM / OOM | Suba o plano VPS; reduza `JAVA_OPTS`; `docker stats` |
| Clone privado falhou | PAT ou deploy key |

---

## 13. Checklist rápido

- [ ] VPS Ubuntu + SSH root + IP
- [ ] UFW: 22, 80, 443
- [ ] Docker instalado
- [ ] Repo clonado em `/opt/thayse-soek`
- [ ] `.env` com `CORS_ALLOWED_ORIGINS=https://thayse-soek.187-4-209-52.sslip.io`
- [ ] nginx host → `127.0.0.1:8090` com `X-Forwarded-Proto`
- [ ] Site em `https://thayse-soek.187-4-209-52.sslip.io`
- [ ] Evolution pareada (instância **thayse-soek**) + teste WhatsApp
- [ ] Lembretes 24h conferidos / monitor opcional

Segredos **nunca** vão no Git. O arquivo `.env` já está no `.gitignore`.

---

## Pendências técnicas (não bloqueiam o deploy)

- Pacote Java ainda é `com.sabrinadecker.scheduling` (herdado). Renomear para `com.thaysesoek` é refactor grande (imports, tests, pom) — pode ser feito depois do go-live sem impacto operacional se containers/DB/CORS/Evolution já estiverem com nomes Thayse.
