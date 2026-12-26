#!/usr/bin/env bash
# Deletes the history of a server. Use it when you retire one; otherwise its "missing backup"
# alert would never go away. The HTTP endpoint can't do this on purpose: with it, somebody
# who steals the token from one server could hide the backups of all the others.
set -euo pipefail
server=${1:?Usage: $0 <server>}
docker exec -i backup-monitor-db-1 \
  psql -q -U backup_monitor -d backup_monitor -v ON_ERROR_STOP=1 -v server="$server" \
  <<< "DELETE FROM backup_result WHERE server = :'server';"
echo "History of $server deleted"
