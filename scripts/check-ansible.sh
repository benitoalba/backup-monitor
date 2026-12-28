#!/usr/bin/env bash
# Tests the Ansible role from zero, with the three servers of ansible/test/compose.yaml. The first
# run prepares them, the second one must change nothing, and the backups of the three must reach
# backup-monitor, also when it is the timer that starts them.
#
# Needs the .env file. It takes about a minute, plus the first download of the images.
set -euo pipefail
cd "$(dirname "$0")/.."
export MSYS_NO_PATHCONV=1 # Git Bash on Windows would change paths such as /etc

servers=(debian-01 ubuntu-01 alma-01)

compose() { docker compose --env-file .env -f ansible/test/compose.yaml "$@"; }
playbook() { compose exec -T control ansible-playbook playbook.yml "$@"; }
sql() { compose exec -T db psql -U backup_monitor -d backup_monitor -Atc "$1"; }
fail() {
  echo "FAILED: $1" >&2
  exit 1
}

echo "1. Three new servers and an empty backup-monitor"
compose down --volumes 2> /dev/null
compose up --detach --build --wait --quiet-pull

echo "2. The first run prepares the servers"
playbook

echo "3. The second run changes nothing"
second=$(playbook) || fail "the second run ended with an error: $second"
grep 'changed=' <<< "$second"
[ "$(grep -c 'changed=0 ' <<< "$second")" = "${#servers[@]}" ] || fail "the second run changed something: $second"

echo "4. The backup of each server is in the database, with the same SHA-256 as its file"
for server in "${servers[@]}"; do
  # There must be only one file: the second run had no reason to make another backup. The three
  # sums are equal because the servers have the same sample data.
  checksum=$(compose exec -T "$server" sh -c 'sha256sum /var/backups/backup-client/*' | cut -d ' ' -f 1)
  stored=$(sql "SELECT checksum FROM backup_result WHERE server = '$server' AND status = 'success'")
  [ "$checksum" = "$stored" ] || fail "$server has the file $checksum and the service has '$stored'"
  echo "$server $checksum"
done

echo "5. Other users can't read the token"
for server in "${servers[@]}"; do
  [ "$(compose exec -T "$server" stat -c '%a %U' /etc/backup-client.env)" = "400 backup-client" ] ||
    fail "wrong permissions in $server"
  if compose exec -T --user ansible "$server" cat /etc/backup-client.env > /dev/null 2>&1; then
    fail "the user ansible can read the token in $server"
  fi
done

echo "6. The timer starts backups by itself: for this test, every 5 seconds"
playbook -e '{"backup_client_schedule": "*:*:0/5", "backup_client_max_delay": 0}' | grep 'changed='
for _ in $(seq 1 30); do
  waiting=$(sql "SELECT count(*) FROM (SELECT server FROM backup_result WHERE status = 'success'
                 GROUP BY server HAVING count(*) >= 2) AS s")
  [ "$waiting" = "${#servers[@]}" ] && break
  sleep 1
done
[ "$waiting" = "${#servers[@]}" ] || fail "only $waiting servers sent a backup started by the timer"
playbook | grep 'changed=' # back to the normal schedule

echo "All good. The servers are still running. To delete them:"
echo "docker compose --env-file .env -f ansible/test/compose.yaml down --volumes"
