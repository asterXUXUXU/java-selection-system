#!/usr/bin/env bash
# One-click local setup: import demo database + create app user.
# Usage: scripts/init-db.sh [port]   (default 3306)
# Requires: mysql client in PATH, MySQL service running.
set -euo pipefail
cd "$(dirname "$0")/.."

PORT="${1:-3306}"

echo "[1/2] Import demo database course_selection_dev on port ${PORT} ..."
mysql -h 127.0.0.1 -P "${PORT}" -u root -p --default-character-set=utf8mb4 < sql/10-dev-database.sql

echo "[2/2] Create local app user java_app ..."
mysql -h 127.0.0.1 -P "${PORT}" -u root -p --default-character-set=utf8mb4 < sql/12-create-app-user.sql

echo
echo "Done. Next: copy db.local.properties.example and run scripts/run.sh"
