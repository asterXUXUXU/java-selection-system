#!/usr/bin/env bash
# Build and run the headless self-test (90 checks).
# The self-test changes demo data: run scripts/init-db.sh again to reset it.
set -euo pipefail
cd "$(dirname "$0")/.."

mvn -q -DskipTests package
java -cp "target/classes:target/lib/*" com.course.selection.tools.SmokeTest
