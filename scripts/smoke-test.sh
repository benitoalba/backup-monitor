#!/usr/bin/env bash
# Checks the deployed service from the outside, with a real backup made by the Bash client.
# Needs BACKUP_TOKEN. BACKUP_MONITOR_URL is optional (http://localhost:8080).
set -euo pipefail
cd "$(dirname "$0")/.."

export BACKUP_MONITOR_URL=${BACKUP_MONITOR_URL:-http://localhost:8080}
export BACKUP_SERVER=smoke-test
folder=$(mktemp -d)
clean_up() {
  rm -rf "$folder"
  scripts/remove-server.sh "$BACKUP_SERVER"
}
trap clean_up EXIT

echo "1. The service and its database answer"
curl --fail --silent --show-error --retry 5 --retry-all-errors "$BACKUP_MONITOR_URL/health"
echo

echo "2. A report with a wrong token is rejected"
code=$(curl --silent --output /dev/null --write-out '%{http_code}' --request POST \
  --header 'Authorization: Bearer wrong' --data '{}' "$BACKUP_MONITOR_URL/api/backups")
[ "$code" = 401 ] || { echo "Expected 401, got $code"; exit 1; }

echo "3. The Bash client makes a backup and reports it"
clients/bash/backup.sh clients/sample-data "$folder" sample

echo "4. The backup is in the metrics"
metrics=$(curl --fail --silent --show-error "$BACKUP_MONITOR_URL/metrics")
size=$(cat "$folder"/sample-*.tar.gz | wc -c | tr -d ' ')
line="backup_last_size_bytes{backup_job=\"sample\",server=\"smoke-test\"} $size.0"
grep -F "$line" <<< "$metrics" || { echo "Not found: $line"; exit 1; }

echo "Smoke test passed"
