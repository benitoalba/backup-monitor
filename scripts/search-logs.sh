#!/usr/bin/env bash
# Runs one of the saved searches of elasticsearch/queries, or lists them.
#   scripts/search-logs.sh failed-backups
# The .json files use Query DSL, the classic language. The .esql ones use ES|QL, which looks
# more like SQL and returns a table. Needs ELASTIC_PASSWORD, or a .env file that has it.
set -euo pipefail
cd "$(dirname "$0")/.."

if [ -z "${ELASTIC_PASSWORD:-}" ]; then
  ELASTIC_PASSWORD=$(sed -n 's/^ELASTIC_PASSWORD=//p' .env)
fi
elasticsearch=${ELASTICSEARCH_URL:-http://localhost:9200}
file=elasticsearch/queries/${1:-}

search() { # path, body
  printf 'user = "elastic:%s"\n' "$ELASTIC_PASSWORD" |
    curl --config - --fail-with-body --silent --show-error \
      --header 'Content-Type: application/json' --data "$2" "$elasticsearch/$1"
}

if [ -n "${1:-}" ] && [ -f "$file.json" ]; then
  search 'logs-backup_monitor-default/_search?pretty&filter_path=hits.total.value,hits.hits._source,aggregations' "@$file.json"
elif [ -n "${1:-}" ] && [ -f "$file.esql" ]; then
  query=$(tr '\n' ' ' < "$file.esql" | sed 's/"/\\"/g')
  search '_query?format=txt' "{\"query\": \"$query\"}"
else
  echo "Usage: $0 <search>. There are these:"
  for saved in elasticsearch/queries/*; do
    saved=${saved##*/}
    echo "  ${saved%.*}"
  done
  exit 64
fi
