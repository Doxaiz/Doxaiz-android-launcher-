#!/usr/bin/env bash
# Обёртка вокруг Gradle для сборок в CI: до 3 попыток при апстрим-сбоях
# (Maven Central отдавал 5xx/EOF) — это повторяемый сбой сетевой логики
# резолва зависимостей, не код. Реальная логика Gradle (компиляция, тесты,
# lint, R8) не ретраится: упала — упала, CI остаётся красным.
#
# Использование: bash .github/scripts/gradle-retry.sh <logfile> [gradle args…]
set -uo pipefail

LOG="$1"; shift

# Ошибки Gradle, которые считаем временными (сеть/репозиторий), а не дефектом.
TRANSIENT_RE='(Could not (get resource|resolve|GET|HEAD)|Failed to (digest|download)|Read timed out|Connection (reset|refused|timed out)|UnknownHostException|SocketTimeoutException|unexpected end of stream|EOF|502 Bad Gateway|503 Service|Too Many Requests|SSLHandshakeException|Maven Central|repo\.maven\.apache\.org|services\.gradle\.org)'

attempt=1
while :; do
    echo "== gradle-retry: попытка $attempt =="
    set +e
    ./gradlew --no-daemon --stacktrace "$@" 2>&1 | tee "$LOG"
    rc=${PIPESTATUS[0]}
    set -e
    if [ "$rc" -eq 0 ]; then
        exit 0
    fi
    if grep -qE "$TRANSIENT_RE" "$LOG" && [ "$attempt" -lt 3 ]; then
        echo "== gradle-retry: временной сбой апстрима, повтор через 15 с (попытка $((attempt+1))/3) =="
        sleep 15
        attempt=$((attempt + 1))
        continue
    fi
    exit "$rc"
done
