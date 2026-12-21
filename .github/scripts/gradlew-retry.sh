#!/usr/bin/env bash
# Запуск Gradle с повторами при сетевых сбоях (например, 429 Too Many Requests
# от Maven Central). Делает до 3 попыток с паузой 25 секунд.
set +e

ATTEMPTS=3
DELAY=25
code=1

for i in $(seq 1 "$ATTEMPTS"); do
  ./gradlew "$@"
  code=$?
  if [ "$code" -eq 0 ]; then
    exit 0
  fi
  echo "Gradle завершился с кодом $code (попытка $i из $ATTEMPTS)"
  if [ "$i" -lt "$ATTEMPTS" ]; then
    echo "Пауза ${DELAY} с перед следующей попыткой..."
    sleep "$DELAY"
  fi
done

exit "$code"
