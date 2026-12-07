#!/usr/bin/env sh
# ===================================================================
#  Запуск вебзастосунку підтримки діяльності готелю (Linux / macOS)
# ===================================================================
cd "$(dirname "$0")" || exit 1
if ! command -v java >/dev/null 2>&1; then
  echo "Не знайдено Java. Встановіть Java 21 або новішу (https://adoptium.net) та запустіть скрипт повторно."
  exit 1
fi
echo "Запуск вебзастосунку готелю... Після запуску відкрийте http://localhost:8080"
exec java -Dfile.encoding=UTF-8 -jar hotel-management.jar
