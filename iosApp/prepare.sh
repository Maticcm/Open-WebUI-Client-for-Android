#!/bin/sh
# Stage the authoritative wrapper and catalog where xcross detects Kotlin.
set -eu
cd "$(dirname "$0")"
mkdir -p gradle/wrapper
cp ../gradle/wrapper/gradle-wrapper.* gradle/wrapper/
cp ../gradle/libs.versions.toml gradle/
tr -d '\r' < ../gradlew > gradlew
chmod +x gradlew
