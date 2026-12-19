#!/usr/bin/env bash
# Gatherly backup: MySQL dump (gzip) + uploaded images volume (tar.gz), keeps the last 7 days.
#
# Run from the folder that holds docker-compose.yml and .env (or set GATHERLY_DIR):
#   ./backup.sh
# Crontab (every night at 03:30, see DEPLOY.md):
#   30 3 * * * /opt/gatherly/backup.sh >> /var/log/gatherly-backup.log 2>&1
#
# Passwords never appear on a command line (not visible in `ps`):
# the MySQL root password is read from .env and passed to mysqldump through a temporary option file
# inside the container (--defaults-extra-file), which is deleted right after.
#
# Settings (environment variables, all optional):
#   GATHERLY_DIR      folder with docker-compose.yml and .env   (default: folder of this script)
#   BACKUP_DIR        where backups are written                  (default: /var/backups/gatherly)
#   KEEP_DAYS         days to keep                                (default: 7)
#   COMPOSE_PROJECT   compose project name                        (default: gatherly, as in docker-compose.yml)
#
# Copy BACKUP_DIR off the server too (another machine or object storage): a backup on the same disk does not
# survive a lost server.
#
# Restore (manually, after checking the file):
#   gunzip -c mysql-YYYY-mm-dd_HHMMSS.sql.gz | docker compose exec -T mysql sh -c 'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD" event_db'
#   docker run --rm -v gatherly_gatherly-images:/data -v "$BACKUP_DIR":/backup alpine \
#     sh -c 'cd /data && tar xzf /backup/images-YYYY-mm-dd_HHMMSS.tar.gz'

set -euo pipefail
umask 077

GATHERLY_DIR="${GATHERLY_DIR:-$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)}"
BACKUP_DIR="${BACKUP_DIR:-/var/backups/gatherly}"
KEEP_DAYS="${KEEP_DAYS:-7}"
COMPOSE_PROJECT="${COMPOSE_PROJECT:-gatherly}"
IMAGES_VOLUME="${COMPOSE_PROJECT}_gatherly-images"
STAMP="$(date +%Y-%m-%d_%H%M%S)"

cd "$GATHERLY_DIR"
[ -f .env ] || { echo "No .env in $GATHERLY_DIR" >&2; exit 1; }
mkdir -p "$BACKUP_DIR"

compose() { docker compose -p "$COMPOSE_PROJECT" "$@"; }

log() { echo "$(date '+%F %T') $*"; }

# ---- MySQL ----
# The container already has MYSQL_ROOT_PASSWORD in its environment (from .env); write it to an option file
# inside the container so it is not on any command line, dump, then remove the file.
DUMP="$BACKUP_DIR/mysql-$STAMP.sql.gz"
log "Dumping MySQL to $DUMP"
compose exec -T mysql sh -c '
  set -e
  umask 077
  f=$(mktemp)
  trap "rm -f \"$f\"" EXIT
  # Quoted value (DEPLOY.md generates hex passwords). No exec below, so the trap deletes the file afterwards.
  printf "[client]\nuser=root\npassword=\"%s\"\n" "$MYSQL_ROOT_PASSWORD" > "$f"
  mysqldump --defaults-extra-file="$f" --single-transaction --quick --routines --triggers \
       --set-gtid-purged=OFF --default-character-set=utf8mb4 event_db
' | gzip -9 > "$DUMP.part"
mv "$DUMP.part" "$DUMP"

# ---- Images volume ----
ARCHIVE="$BACKUP_DIR/images-$STAMP.tar.gz"
log "Archiving volume $IMAGES_VOLUME to $ARCHIVE"
docker volume inspect "$IMAGES_VOLUME" > /dev/null
docker run --rm \
  -v "$IMAGES_VOLUME":/data:ro \
  -v "$BACKUP_DIR":/backup \
  alpine:3.20 \
  tar czf "/backup/images-$STAMP.tar.gz.part" -C /data .
mv "$ARCHIVE.part" "$ARCHIVE"

# ---- Check and rotate ----
gzip -t "$DUMP"
gzip -t "$ARCHIVE"
log "Removing backups older than $KEEP_DAYS days"
find "$BACKUP_DIR" -maxdepth 1 -type f \( -name 'mysql-*.sql.gz' -o -name 'images-*.tar.gz' \) -mtime +"$((KEEP_DAYS - 1))" -print -delete
find "$BACKUP_DIR" -maxdepth 1 -type f -name '*.part' -mtime +1 -delete

log "Done: $(du -h "$DUMP" | cut -f1) database, $(du -h "$ARCHIVE" | cut -f1) images"
