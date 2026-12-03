#!/usr/bin/env bash
set -euo pipefail

manifest="$(cd "$(dirname "$0")" && pwd)/robolectric-sdks.sha256"
mkdir -p "$1"
cd "$1"
while read -r digest jar; do
  if [[ -f "$jar" ]] && echo "$digest  $jar" | sha256sum --check --status; then
    continue
  fi
  version=${jar#android-all-instrumented-}
  path="org/robolectric/android-all-instrumented/${version%.jar}/$jar"
  for repository in https://maven-central.storage-download.googleapis.com/maven2 https://repo.maven.apache.org/maven2; do
    if curl --fail --silent --show-error --location --retry 3 --retry-max-time 90 \
        --connect-timeout 15 --max-time 180 "$repository/$path" -o "$jar.part" &&
        echo "$digest  $jar.part" | sha256sum --check --status; then
      mv "$jar.part" "$jar"
      break
    fi
  done
done < "$manifest"
sha256sum --check "$manifest"
