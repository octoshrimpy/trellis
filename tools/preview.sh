#!/bin/bash
# preview.sh <out folder> <files…>: draws layouts to PNG, without Minecraft. CLIENT=<client.jar> adds item textures.
cd "$(dirname "$0")/.."; O=$1; shift; mkdir -p "$O"
"${JAVA_HOME:-$HOME/.sdkman/candidates/java/25-tem}/bin/java" -cp core/build/classes/java/main:core/build/classes/java/tools:core/src/main/resources dev.trellis.tools.Preview "${CLIENT-}" "$O" "$@"
