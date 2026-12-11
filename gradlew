#!/bin/sh
#
# Typhoon Gradle wrapper launcher (POSIX).
#
# The wrapper *jar* is not committed to this repository (binary blobs are
# rejected in review). Generate it once on a machine with Gradle installed:
#
#     gradle wrapper --gradle-version 8.9
#
# ...or with Android Studio's "Sync Project with Gradle Files", which creates
# gradle/wrapper/gradle-wrapper.jar automatically. After that this script works
# exactly like a normal wrapper. Until then it falls back to a system Gradle.

set -e

DIR=$(cd "$(dirname "$0")" && pwd)
JAR="$DIR/gradle/wrapper/gradle-wrapper.jar"

if [ -f "$JAR" ]; then
  exec java -classpath "$JAR" org.gradle.wrapper.GradleWrapperMain "$@"
fi

if command -v gradle >/dev/null 2>&1; then
  echo "gradle-wrapper.jar is missing; using the system Gradle." >&2
  exec gradle "$@"
fi

cat >&2 <<'MSG'
Gradle wrapper is not bootstrapped yet.

Fix it with either of:
  1) gradle wrapper --gradle-version 8.9      (needs Gradle installed)
  2) Open the project in Android Studio and let it sync (creates the wrapper)

Then re-run ./gradlew
MSG
exit 1
