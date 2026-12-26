#!/usr/bin/env bash
# Proves that the alerts work in the running stack, from the database to the inbox. It loads the
# sample history and reports a failed backup from a new server. Then it waits until Prometheus
# fires the three alerts it should, and no others, and until the email about that server arrives.
#
# It takes about two minutes. If there were alerts before, it can take seven, because
# Alertmanager only sends news of the same alert every five minutes.
set -euo pipefail
cd "$(dirname "$0")/.."

docker compose exec -T db sh -c \
  'psql -q -v ON_ERROR_STOP=1 -U backup_monitor -d backup_monitor -f /demo/sample-history.sql'

# The new name makes sure that the email is from this run and not from an earlier one.
server="alert-test-$RANDOM$RANDOM"
token=$(sed -n 's/^BACKUP_TOKEN=//p' .env)
trap 'scripts/remove-server.sh "$server"' EXIT
BACKUP_TOKEN=$token BACKUP_SERVER=$server clients/bash/backup.sh ./does-not-exist /tmp test 2> /dev/null || true

count() { # how many firing alerts match these labels
  curl --fail --silent --show-error --get http://localhost:9090/api/v1/query \
    --data-urlencode "query=count(ALERTS{alertstate=\"firing\", $1}) or vector(0)" |
    sed -E 's/.*"value":\[[^,]*,"([0-9]+)"\].*/\1/'
}

emails() { # how many emails in the test inbox have all these words
  curl --fail --silent --show-error --get http://localhost:8025/api/v1/search \
    --data-urlencode "query=$1" | sed -E 's/.*"messages_count":([0-9]+).*/\1/'
}

fired=
for _ in $(seq 1 60); do
  missing=$(count 'alertname="BackupMissing", server="mail-01"')
  never=$(count "alertname=\"BackupMissing\", server=\"$server\"")
  small=$(count 'alertname="BackupTooSmall", server="files-01"')
  if [ "$missing$never$small" = 111 ]; then
    fired=yes
    break
  fi
  sleep 3
done
[ -n "$fired" ] || {
  echo "The alerts did not fire in 3 minutes: mail-01=$missing $server=$never files-01=$small"
  exit 1
}
others=$(count 'server!~"mail-01|files-01|alert-test-.*"')
[ "$others" = 0 ] || { echo "$others alerts that shouldn't be there"; exit 1; }
echo "BackupMissing is firing for mail-01 and $server, BackupTooSmall for files-01, and nothing else is"

for _ in $(seq 1 120); do
  if [ "$(emails "to:admins@example.com FIRING BackupMissing $server")" -gt 0 ]; then
    echo "The email about $server is in the inbox: http://localhost:8025"
    exit 0
  fi
  sleep 3
done
echo "The email about $server did not arrive in 6 minutes"
exit 1
