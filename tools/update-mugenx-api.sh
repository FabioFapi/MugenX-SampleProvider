#!/usr/bin/env bash
# Copies the MugenX provider API (core:model and core:provider-api, JVM build) into libs/.
# The plugin is compiled against these jars; at runtime the app supplies the real classes.
#
# Run it again whenever MugenX changes its provider API, then set providerApiVersion in
# build.gradle.kts to the PROVIDER_API_VERSION printed at the end.
#
# Usage: bash tools/update-mugenx-api.sh [path to the MugenX checkout]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APP="${1:-$HOME/StudioProjects/composestream}"

(cd "$APP" && ./gradlew :core:model:desktopJar :core:provider-api:desktopJar --console=plain -q)
mkdir -p "$ROOT/libs"
cp "$APP"/core/model/build/libs/model-desktop.jar "$ROOT/libs/mugenx-model.jar"
cp "$APP"/core/provider-api/build/libs/provider-api-desktop.jar "$ROOT/libs/mugenx-provider-api.jar"
grep -h "const val PROVIDER_API_VERSION" "$APP"/core/provider-api/src/commonMain/kotlin/com/rix/mugenx/core/providerapi/*.kt
echo "API jars updated in libs/"
