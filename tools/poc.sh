#!/bin/bash
# Rebuilds the proof dialog and shows it in the off-screen client.
set -e; cd "$(dirname "$0")/.."; export JAVA_HOME=$HOME/.sdkman/candidates/java/25-tem
P=run/client/resourcepacks/trellis; rm -rf $P; mkdir -p $P
$JAVA_HOME/bin/java -cp core/build/classes/java/main:core/build/classes/java/tools dev.trellis.tools.Poc $P run/poc.json
