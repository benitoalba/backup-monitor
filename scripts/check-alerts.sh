#!/usr/bin/env bash
# Proves that the alerts work in the running stack: loads the sample history and waits until
# Prometheus fires the two alerts it should, and no others. It takes about a minute and a half,
# because an alert must be true for one minute before it fires.
set -euo pipefail
cd "$(dirname "$0")/.."

docker compose exec -T db sh -c \
  'psql -q -v ON_ERROR_STOP=1 -U backup_monitor -d backup_monitor -f /demo/sample-history.sql'

count() { # how many firing alerts match these labels
  curl --fail --silent --show-error --get http://localhost:9090/api/v1/query \
    --data-urlencode "query=count(ALERTS{alertstate=\"firing\", $1}) or vector(0)" |
    sed -E 's/.*"value":\[[^,]*,"([0-9]+)"\].*/\1/'
}

for _ in $(seq 1 60); do
  missing=$(count 'alertname="BackupMissing", server="mail-01"')
  small=$(count 'alertname="BackupTooSmall", server="files-01"')
  if [ "$missing" = 1 ] && [ "$small" = 1 ]; then
    others=$(count 'server!~"mail-01|files-01"')
    [ "$others" = 0 ] || { echo "$others alerts that shouldn't be there"; exit 1; }
    echo "BackupMissing is firing for mail-01 and BackupTooSmall for files-01, and nothing else is"
    exit 0
  fi
  sleep 3
done
echo "The alerts did not fire in 3 minutes: BackupMissing=$missing BackupTooSmall=$small"
exit 1
