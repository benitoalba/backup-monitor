#!/usr/bin/env bash
# Starts the Jenkins job, waits for it, prints its log and fails if the job isn't green.
# Needs JENKINS_ADMIN_PASSWORD, or a .env file that has it.
set -euo pipefail
cd "$(dirname "$0")/.."

if [ -z "${JENKINS_ADMIN_PASSWORD:-}" ]; then
  JENKINS_ADMIN_PASSWORD=$(sed -n 's/^JENKINS_ADMIN_PASSWORD=//p' .env)
fi
jenkins=${JENKINS_URL:-http://localhost:8081}
job="$jenkins/job/backup-monitor"
cookies=$(mktemp)
trap 'rm -f "$cookies"' EXIT

call() { # curl with the user, the password (through standard input) and the session cookie
  printf 'user = "admin:%s"\n' "$JENKINS_ADMIN_PASSWORD" |
    curl --config - --globoff --fail --silent --show-error --cookie "$cookies" --cookie-jar "$cookies" "$@"
}

# Jenkins only accepts changes that carry a "crumb" from the same session. It stops other web
# pages from using the browser of somebody who is signed in (CSRF).
crumb=$(call "$jenkins/crumbIssuer/api/json" | sed -E 's/.*"crumb":"([^"]+)".*/\1/')
item=$(call --request POST --header "Jenkins-Crumb: $crumb" --dump-header - --output /dev/null "$job/build" |
  tr -d '\r' | sed -n 's/^[Ll]ocation: //p')
item="$jenkins/${item#*://*/}"

echo "Waiting for the build to start"
number=
while [ -z "$number" ]; do
  sleep 2
  number=$(call "${item}api/json?tree=executable[number]" | sed -nE 's/.*"number":([0-9]+).*/\1/p')
done

echo "Build $number is running: $job/$number/"
while [[ $(call "$job/$number/api/json?tree=building") == *'"building":true'* ]]; do
  sleep 3
done

call "$job/$number/consoleText"
result=$(call "$job/$number/api/json?tree=result" | sed -E 's/.*"result":"([A-Z_]+)".*/\1/')
tests=$(call "$job/$number/testReport/api/json?tree=passCount,failCount,skipCount" || true)
echo "Build $number: $result $tests"
[ "$result" = SUCCESS ]
