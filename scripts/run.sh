#!/usr/bin/env bash
# Build and start the Swing desktop app.
# Set db.port in db.local.properties if MySQL is not on 3306.
set -euo pipefail
cd "$(dirname "$0")/.."

mvn -q -DskipTests package
java -cp "target/classes:target/lib/*" com.course.selection.App
