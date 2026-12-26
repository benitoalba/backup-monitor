#!/usr/bin/env bash
# Backs up a folder to a .tar.gz file and reports the result to backup-monitor.
#
#   BACKUP_TOKEN=... ./backup.sh <folder> <destination> [job]
#
# Optional variables: BACKUP_MONITOR_URL (http://localhost:8080) and BACKUP_SERVER (host name).
# Exit codes: 0 all good, 1 the backup failed, 2 the backup is good but nobody could be told.
set -uo pipefail

if [ $# -lt 2 ]; then
  echo "Usage: BACKUP_TOKEN=... $0 <folder> <destination> [job]" >&2
  exit 64
fi
: "${BACKUP_TOKEN:?Set BACKUP_TOKEN to the token of backup-monitor}"

source_dir=$1
destination=$2
job=${3:-files}
server=${BACKUP_SERVER:-$(hostname)}
url=${BACKUP_MONITOR_URL:-http://localhost:8080}

report() { # status, size, seconds, checksum ("" if there is no file)
  local checksum=null
  [ -n "$4" ] && checksum="\"$4\""
  # The token goes through standard input: in the command line, "ps" would show it to
  # every user of the server.
  printf 'header = "Authorization: Bearer %s"\n' "$BACKUP_TOKEN" |
    curl --config - --fail --silent --show-error --output /dev/null \
      --max-time 10 --retry 3 --retry-connrefused \
      --header 'Content-Type: application/json' \
      --data "{\"server\":\"$server\",\"job\":\"$job\",\"status\":\"$1\",\"sizeBytes\":$2,\"durationSeconds\":$3,\"checksum\":$checksum}" \
      "$url/api/backups"
}

file="$destination/$job-$(date +%Y%m%d-%H%M%S).tar.gz"
SECONDS=0 # Bash adds 1 to this variable every second

# It writes to a .partial file and renames it at the end, so that an interrupted backup can't
# be mistaken for a good one. tar writes to standard output because "tar -f" takes a name with
# a colon, such as "C:/backups", for another computer.
if mkdir -p "$destination" \
  && tar -cz -C "$source_dir" . > "$file.partial" \
  && gzip -t "$file.partial" \
  && mv "$file.partial" "$file"; then
  size=$(wc -c < "$file" | tr -d ' ')
  checksum=$(sha256sum "$file" | cut -d ' ' -f 1)
  echo "Backup created: $file ($size bytes, SHA-256 $checksum)"
  report success "$size" "$SECONDS" "$checksum" || { echo "Could not report the backup" >&2; exit 2; }
else
  rm -f "$file.partial"
  echo "The backup of $source_dir failed" >&2
  report failed 0 "$SECONDS" "" || echo "Could not report the failure either" >&2
  exit 1
fi
