#!/usr/bin/env sh
# =====================================================================
#  Збірка вебзастосунку: клієнтська частина (React) + серверна (Spring Boot)
#  Результат: backend/target/hotel-management.jar (містить зібраний фронтенд)
#  Використання:  ./build.sh [--skip-tests]
# =====================================================================
set -e
ROOT="$(cd "$(dirname "$0")" && pwd)"

echo "==> Збірка клієнтської частини (npm)"
cd "$ROOT/frontend"
if [ -f package-lock.json ] && [ ! -d node_modules ]; then npm ci --no-audit --no-fund; else npm install --no-audit --no-fund; fi
npm run build

echo "==> Збірка серверної частини (Maven)"
cd "$ROOT/backend"
if [ "$1" = "--skip-tests" ]; then
  ./mvnw -B clean package -DskipTests
else
  ./mvnw -B clean package
fi

echo "==> Готово: $ROOT/backend/target/hotel-management.jar"
