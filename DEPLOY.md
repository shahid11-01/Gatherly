# Deploying the Gatherly backend with Docker

The stack is `docker-compose.yml`: **Caddy** (HTTPS on ports 80/443) → **app** (Spring Boot, `prod` profile) →
**MySQL** and **Redis**. The image contains only tracked config (defaults and `${ENV_VAR}` placeholders); every
secret comes from `.env` at runtime.

From outside, only Caddy is reachable. The app's port is published on `127.0.0.1` only (for `curl` on the server
itself); MySQL and Redis have no host ports at all.

## First deployment, in order

Nothing here has been run on a server yet: follow the steps on a fresh Ubuntu/Debian server with Docker Engine
and the Compose plugin installed.

1. **DNS**: create an A (and AAAA, if the server has IPv6) record for your API host, e.g. `api.example.com`,
   pointing to the server. Wait until `dig +short api.example.com` shows the server's IP.
2. **Firewall** (see "Firewall" below): allow 22, 80, 443; deny everything else.
3. **Code**: copy the repository to the server, e.g. `/opt/gatherly` (`git clone`, then `cd /opt/gatherly`).
   Never copy a locally built jar or your local `src/main/resources/application.properties`: they hold
   development secrets.
4. **Secrets**: `cp .env.example .env && chmod 600 .env`, then fill in every value as described in
   "Environment variables" (new random passwords and a new JWT secret; never reuse development values).
5. **Kakao / Google consoles**: the original Kakao app (ID 1500288) has the release key hash registered; the Google
   web client ID in `.env` is the one the app uses (`EXPO_PUBLIC_GOOGLE_WEB_CLIENT_ID`).
6. **Start**: `docker compose up -d --build`
7. **Check**:
   - `docker compose ps`: app, mysql and redis `healthy`, caddy `running`
   - `docker compose logs caddy | grep -i certificate`: certificate obtained for your domain
   - `curl -sI https://api.example.com/api/event/eventAll/0` answers (401/403 without a token is fine)
   - `curl -s -o /dev/null -w '%{http_code}\n' https://api.example.com/v3/api-docs` prints `404`
   - From another machine: `nc -zv <server-ip> 9698`, `3306` and `6379` must all fail
8. **Admin**: if you set `ADMIN_EMAIL`/`ADMIN_PASSWORD`, log in once, then remove `ADMIN_PASSWORD` from `.env` and
   `docker compose up -d` again (the account stays).
9. **Backups**: `chmod +x backup.sh`, run `./backup.sh` once by hand, check the files in `/var/backups/gatherly`,
   then add the crontab line (see "Backups").
10. **Client**: set the EAS `preview`/`production` environments (`EXPO_PUBLIC_API_URL=https://api.example.com`,
    the original Kakao app's native key, the Google web client ID), then build the app.

## Firewall

```bash
sudo ufw default deny incoming
sudo ufw default allow outgoing
sudo ufw allow 22/tcp     # SSH (better: limit to your own IP: sudo ufw allow from <your-ip> to any port 22 proto tcp)
sudo ufw allow 80/tcp     # HTTP: Let's Encrypt challenge and redirect to HTTPS
sudo ufw allow 443/tcp    # HTTPS
sudo ufw allow 443/udp    # HTTP/3 (optional)
sudo ufw enable
sudo ufw status verbose
```

Note: Docker writes its own iptables rules, and a port published as `"9698:9698"` would be reachable from the
internet **even with ufw denying it**. That is why `docker-compose.yml` publishes the app only on
`127.0.0.1:9698` and publishes no MySQL/Redis ports at all. Keep it that way.

## Environment variables

All go into `.env` next to `docker-compose.yml` (`chmod 600 .env`). Generate every secret fresh on the server.

Required:

| Variable | Purpose | How to create |
|---|---|---|
| `DOMAIN` | Public API host, e.g. `api.example.com`; Caddy gets the certificate for it | your DNS name |
| `APP_PUBLIC_BASE_URL` | Origin in front of image URLs: `https://<domain>` (compose defaults it to `https://$DOMAIN`) | `https://api.example.com` |
| `DB_PASSWORD` | Password of the app's MySQL user (compose creates the user) | `openssl rand -hex 24` |
| `MYSQL_ROOT_PASSWORD` | MySQL root password (also used by `backup.sh`) | `openssl rand -hex 24` |
| `REDIS_PASSWORD` | Redis `--requirepass` | `openssl rand -hex 24` |
| `JWT_SECRET` | Signs access/refresh tokens; at least 32 characters. Changing it logs everyone out | `openssl rand -base64 48` |
| `KAKAO_APP_ID` | Only Kakao tokens of this app are accepted | `1500288` (original "Gatherly" app) |
| `GOOGLE_CLIENT_ID` | Google ID token audience; without it every Google login fails | Google Cloud console → OAuth **web** client ID |

Use hex for passwords (no quotes, `$` or backslashes): they then work unchanged in `.env`, Compose and
`backup.sh`. Example to fill in all four secrets at once:

```bash
sed -i "s|^DB_PASSWORD=.*|DB_PASSWORD=$(openssl rand -hex 24)|; \
        s|^MYSQL_ROOT_PASSWORD=.*|MYSQL_ROOT_PASSWORD=$(openssl rand -hex 24)|; \
        s|^REDIS_PASSWORD=.*|REDIS_PASSWORD=$(openssl rand -hex 24)|; \
        s|^JWT_SECRET=.*|JWT_SECRET=$(openssl rand -base64 48 | tr -d '\n/+=')|" .env
```

Optional:

- `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_NAME`: admin account created/promoted on startup when `ADMIN_EMAIL` is set
- `DB_USERNAME` (default `gatherly`), `DB_POOL_SIZE` (default 10), `APP_PORT` (default 9698, loopback only)
- `CORS_ALLOWED_ORIGINS`: comma-separated browser origins (the mobile app does not need CORS)
- `JWT_EXPIRATION`, `JWT_REFRESH_EXPIRATION` (milliseconds), `TZ` (default `Asia/Seoul`)
- `RATE_LIMIT_LOGIN_CAPACITY`/`_PERIOD` (default 10 per `1m`), `RATE_LIMIT_PASSWORD_CAPACITY`/`_PERIOD`
  (5 per `1m`), `RATE_LIMIT_SIGNUP_CAPACITY`/`_PERIOD` (5 per `1m`): see "Rate limiting"
- `TRUSTED_PROXIES`: Java regex of proxy IPs whose `X-Forwarded-For` is trusted (default: Docker's private ranges)
- `KAKAO_CLIENT_ID` (REST API key), `KAKAO_CLIENT_SECRET`, `GOOGLE_CLIENT_SECRET`: not used by the code yet
- `KAKAO_USER_INFO_URI`, `KAKAO_TOKEN_INFO_URI`: Kakao endpoints (defaults are the official ones)

Without compose, the app itself also needs `DB_URL`, `DB_USERNAME`, `REDIS_HOST` and `REDIS_PORT`.

## Kakao and Google keys per environment

There are two Kakao apps on developers.kakao.com, each with its own Native App Key and REST API key:

| | Kakao app | Client app (Gatherly-client) | This server |
|---|---|---|---|
| Local development | **Gatherly-TEST** (ID 1501192) | `KAKAO_NATIVE_APP_KEY` in `.env` and in the EAS `development` environment | local `application.properties` / env vars, local MySQL; `KAKAO_APP_ID` unset (or `1501192`) |
| Preview / production | **Gatherly** (ID 1500288, original) | EAS `preview` / `production` environments | `.env` next to `docker-compose.yml`, server database; `KAKAO_APP_ID=1500288` |

- **Native App Key**: client only (baked into the Android app at build time). **REST API key** (`KAKAO_CLIENT_ID`)
  and **client secret** (`KAKAO_CLIENT_SECRET`): server only, never in the client.
- How login works: the app signs in with the Kakao SDK and sends the Kakao access token to `POST /api/kakao/login`.
  When `KAKAO_APP_ID` is set, the server first asks Kakao which app issued the token (`KAKAO_TOKEN_INFO_URI`) and
  rejects any other app; then it reads the user from `KAKAO_USER_INFO_URI`. Tokens are never logged. The server needs
  no Kakao key and no redirect URI for this. If Kakao asks for a redirect URI to turn on Kakao Login, any valid value of your own works,
  e.g. `https://api.example.com/api/kakao/login`.
- Google: one web client ID for both environments. `GOOGLE_CLIENT_ID` here must equal
  `EXPO_PUBLIC_GOOGLE_WEB_CLIENT_ID` in the app. The server verifies every Google ID token's signature, issuer,
  expiry and audience (= `GOOGLE_CLIENT_ID`), and only accepts accounts whose email Google has verified. The Android OAuth clients (package `com.gatherly.app` + SHA-1)
  live in the same Google Cloud project; the server never needs them.

> **Warning: Kakao user IDs differ between the two Kakao apps.** The same person has one ID in Gatherly-TEST and
> another in Gatherly. The server stores that ID in `users.provider_id` (unique). Never point a development/TEST
> setup and the production server at the same database: the IDs from the two apps would mix, and a TEST-app ID can
> collide with a different real user's ID. Keep the local database (TEST app) and the server database (original
> app) separate, and never copy Kakao users between them.
>
> Set `KAKAO_APP_ID=1500288` on the server so the server enforces this: a development build (TEST app) pointed at
> the production server then gets `KAKAO_APP_MISMATCH` instead of creating a user with a TEST-app Kakao ID.

## Caddy, uploads and client IPs

`Caddyfile` serves `{$DOMAIN}` (from `.env`) over HTTPS with an automatic Let's Encrypt certificate and proxies to
`app:9698`. Certificates live in the `caddy_data` volume.

- **Uploads**: the app accepts up to 10 photos of 10 MB each per request (`max-file-size=10MB`,
  `max-request-size=100MB`); Caddy allows the same (`request_body { max_size 100MB }`). Larger uploads get `413`
  (`FILE_TOO_LARGE` from the app). Parts over 2 MB are buffered in `/app/tmp`.
- **Client IP**: Caddy replaces any `X-Forwarded-For` sent by a client with the real client IP. The app uses
  `server.forward-headers-strategy=native` (Tomcat RemoteIpValve) and applies `X-Forwarded-For`/`-Proto` only
  when the request comes from a trusted proxy (`TRUSTED_PROXIES`), so a client cannot fake its IP.
- **Image URLs** use `APP_PUBLIC_BASE_URL` (`https://<domain>`).

## Rate limiting

The app limits, per client IP (in memory, per app instance):

- login: `POST /api/auth/signin`, `/api/kakao/login`, `/api/google/login`: 10 per minute
- password: `POST /api/auth/changePassword`, `/api/auth/verify`: 5 per minute
- signup: `POST /api/auth/signup`: 5 per minute

Above the limit the answer is `429` with `Retry-After: <seconds>` and the usual error body
(`{"status":429,"code":"TOO_MANY_REQUESTS",...}`). Failed attempts count too. With more than one app instance the
limit applies per instance (move the buckets to Redis then).

## Backups

`backup.sh` writes a gzip MySQL dump and a tar.gz of the `gatherly-images` volume to `/var/backups/gatherly`
(`BACKUP_DIR`) and deletes files older than 7 days (`KEEP_DAYS`). No password appears on a command line: the
root password is read inside the mysql container and passed to `mysqldump` through a temporary option file.

```bash
chmod +x /opt/gatherly/backup.sh
sudo /opt/gatherly/backup.sh          # once by hand, then check /var/backups/gatherly
sudo crontab -e                       # add:
30 3 * * * /opt/gatherly/backup.sh >> /var/log/gatherly-backup.log 2>&1
```

Copy `/var/backups/gatherly` to another machine or object storage regularly (e.g. `rclone` or `rsync` in a second
cron job): a backup on the same disk does not survive a lost server. Test a restore once (commands at the top of
`backup.sh`), on a separate test stack, never over the live database.

## Data

- `mysql-data`: database; `redis-data`: refresh tokens; `gatherly-images`: uploaded images (`/app/images`);
  `caddy_data`/`caddy_config`: TLS certificates and Caddy state
- The schema is only ever updated (`ddl-auto=update`), never dropped.
- `docker compose down` keeps the volumes. `docker compose down -v` **deletes all data**.

## Updating

```bash
cd /opt/gatherly && git pull
./backup.sh
docker compose up -d --build
docker compose ps
```

## Shutdown

`docker compose stop` sends SIGTERM. The app stops accepting new requests, waits up to 20 s for running requests
to finish, then closes the DB pool. `stop_grace_period` is 30 s so Docker does not kill it first. Exit code 143
after a stop is normal (the JVM's answer to SIGTERM).

## Production notes

- Swagger / OpenAPI is disabled in the `prod` profile (`/v3/api-docs` and `/swagger-ui` return 404); Caddy also
  answers 404 for those paths.
- Tokens and passwords are never logged.
- Local development is unchanged: without `SPRING_PROFILES_ACTIVE=prod` and environment variables, the app uses
  `src/main/resources/application.properties` (not committed; template `application.properties.example`) plus
  the defaults in `config/application.properties`.
