#!/usr/bin/env bash
# Proves that the logs reach Elasticsearch: sends a failed backup and a report with a wrong
# token, waits until the saved searches find them, and then runs all the other searches.
set -euo pipefail
cd "$(dirname "$0")/.."

server="log-test-$RANDOM$RANDOM"
token=$(sed -n 's/^BACKUP_TOKEN=//p' .env)
trap 'scripts/remove-server.sh "$server"' EXIT

echo "Sending a failed backup from $server and a report with a wrong token"
BACKUP_TOKEN=$token BACKUP_SERVER=$server clients/bash/backup.sh ./does-not-exist /tmp test 2> /dev/null || true
curl --silent --output /dev/null --request POST --header 'Authorization: Bearer wrong' \
  --data '{}' http://localhost:8080/api/backups

found=
for _ in $(seq 1 40); do
  if [[ $(scripts/search-logs.sh failed-backups 2>&1) == *"$server"* ]] &&
    [[ $(scripts/search-logs.sh rejected-reports 2>&1) == *"wrong token"* ]]; then
    found=yes
    break
  fi
  sleep 2
done
[ -n "$found" ] || { echo "The logs did not reach Elasticsearch in 80 seconds"; exit 1; }
echo "Both are in Elasticsearch"

for saved in reports-by-server slowest-backups problems-per-hour; do
  echo "== $saved"
  scripts/search-logs.sh "$saved"
done
