#!/bin/sh
set -eu
repo_root=$(CDPATH= cd -- "$(dirname -- "$0")/../../.." && pwd)
cd "$repo_root"
lx_jar=repo/com/heronarts/lx/1.1.1-TE.6.GPU-SNAPSHOT/lx-1.1.1-TE.6.GPU-SNAPSHOT.jar
gson_jar="$HOME/.m2/repository/com/google/code/gson/gson/2.10.1/gson-2.10.1.jar"
midi_jar="$HOME/.m2/repository/uk/co/xfactory-librarians/coremidi4j/1.6/coremidi4j-1.6.jar"
verify_dir=$(mktemp -d)
trap 'rm -rf "$verify_dir"' EXIT
classpath="$lx_jar:$gson_jar:$midi_jar"
javac -d "$verify_dir" -cp "$classpath" te-app/script/edge-chains/VerifyEdgeChains.java
java -cp "$verify_dir:$classpath" heronarts.lx.structure.VerifyEdgeChains "$repo_root/te-app"
