#!/usr/bin/env bash
# Checks that Maven, Gradle and Ant produced the same program: the same classes and resources
# in the jar, and the same libraries next to it. The versions are written in three files, and
# this is what notices when somebody updates only one of them.
set -euo pipefail
cd "$(dirname "$0")/.."

contents() { # folder that has the jar and its lib/ folder
  unzip -Z1 "$1/backup-monitor.jar" | grep -v -e '/$' -e '^META-INF/' | LC_ALL=C sort
  (cd "$1/lib" && LC_ALL=C ls -1 -- *.jar)
}

maven=$(contents target)
gradle=$(contents build/libs)
ant=$(contents ant-build)

diff <(echo "$maven") <(echo "$gradle") || { echo "Maven and Gradle built different things"; exit 1; }
diff <(echo "$maven") <(echo "$ant") || { echo "Maven and Ant built different things"; exit 1; }
echo "The three builds have the same $(echo "$maven" | wc -l) classes, resources and libraries:"
echo "$maven"
