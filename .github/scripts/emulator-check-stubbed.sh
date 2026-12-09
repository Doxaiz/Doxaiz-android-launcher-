#!/usr/bin/env bash
# Стенд для .github/scripts/emulator-check.sh БЕЗ эмулятора и устройства.
#
# Зачем: `bash -n` ловит только синтаксис. Класс отказов «bash умер молча под
# set -u» (unbound variable, SIGPIPE, неработающая ветка) виден только при
# исполнении — так §78-блок monkey дал немой код 1 при полностью рабочем
# приложении (AUDIT §78.3). Здесь весь сценарий прогона исполняется за
# секунды против заглушки adb с правдоподобными ответами.
#
# Чего стенд НЕ доказывает: реальной установки APK, рендеринга, кадров и
# «лаунчер — это HOME». Это и не нужно: цель — поймать гибель самого скрипта,
# а не поведение Android. Поэтому второй проход (ONLY_CRASH_SCENARIO, требует
# настоящего сбоя приложения) здесь не гоняется.
#
# Запуск:  bash .github/scripts/emulator-check-stubbed.sh
# Проверка сломанной копии:  SCRIPT_UNDER_TEST=/path/to/broken.sh bash .github/scripts/emulator-check-stubbed.sh
# Код выхода: 0 — скрипт дошёл до штатного итога; иначе — упал (см. хвост лога).
set -uo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SCRIPT_UNDER_TEST="${SCRIPT_UNDER_TEST:-$REPO_ROOT/.github/scripts/emulator-check.sh}"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

mkdir -p "$WORK/bin" "$WORK/apk"
printf 'dummy-apk-bytes' > "$WORK/apk/doxaiz.apk"

cat > "$WORK/bin/sleep" <<'EOF'
#!/usr/bin/env bash
exit 0
EOF

# Заглушка adb: каждый ответ правдоподобен ровно настолько, чтобы скрипт
# прошёл свой путь и дал осмысленный итог. Неизвестный вызов — предупреждение
# в stderr и exit 0 (заглушка не имеет права «ложно краснеть»).
cat > "$WORK/bin/adb" <<'EOF'
#!/usr/bin/env bash
args="$*"
case "$args" in
  devices*) printf 'List of devices attached\nemulator-5554\tdevice\n' ;;
  install*) echo "Success" ;;
  logcat*) exit 0 ;;
  push*) exit 0 ;;
  shell\ settings\ put*) exit 0 ;;
  shell\ wm*) exit 0 ;;
  shell\ getprop\ ro.build.version.sdk*) echo 34 ;;
  shell\ getprop\ ro.build.version.release*) echo 14 ;;
  shell\ getprop\ ro.product.cpu.abi*) echo x86_64 ;;
  shell\ dumpsys\ window*) echo "mCurrentFocus=Window{f00d u0 com.doxaiz.launcher/com.doxaiz.launcher.MainActivity}" ;;
  shell\ dumpsys\ role*) echo "android.app.role.HOME: mRoleHolders=[com.doxaiz.launcher]" ;;
  shell\ dumpsys\ gfxinfo\ *\ reset*) exit 0 ;;
  shell\ dumpsys\ gfxinfo*) printf '%s\n' "Total frames rendered: 512" "Janky frames: 4 (0.78%)" "50th percentile: 12ms" "90th percentile: 18ms" "95th percentile: 24ms" "Number Missed Vsync: 0" "Number Slow UI thread: 0" "Number Slow bitmap uploads: 0" ;;
  shell\ pidof*) echo 1337 ;;
  shell\ am\ force-stop*) exit 0 ;;
  shell\ am\ start\ -W*) printf '%s\n' "Status: ok" "Activity: com.doxaiz.launcher/.MainActivity" "LaunchState: COLD" "TotalTime: 900" "WaitTime: 950" ;;
  shell\ cmd\ package\ resolve-activity*) echo "com.doxaiz.launcher/.MainActivity" ;;
  shell\ cmd\ package\ query-activities*) for i in $(seq 1 12); do echo "com.example.app$i/.MainActivity$i"; done ;;
  shell\ cmd\ role\ add-role-holder*) exit 0 ;;
  shell\ cmd\ package\ set-home-activity*) exit 0 ;;
  shell\ uiautomator\ dump*) echo "UI hierchary dumped to: /sdcard/ui.xml" ;;
  shell\ cat\ /sdcard/*) printf '<hierarchy><node class="FrameLayout" bounds="[0,0][1080,2400]"><node class="FrameLayout" text="Doxaiz" content-desc="" bounds="[0,0][1080,2400]"><node class="TextView" text="Настройки" bounds="[100,100][380,180]"/><node class="ImageButton" text="" content-desc="Все приложения" bounds="[420,2150][660,2300]"/></node></node></hierarchy>' ;;
  shell\ run-as*selfcheck*) printf 'OK экран=shade стиль=порцелан самый_частый=#F7F4EC доля=0.78 поверхности_темы=0.98 чисто_белый=0.00 тёмный_текст=0.14\n' ;;
  shell\ run-as*doxaiz_build_stats.txt*) printf 'builds=7 builds_no_apps=1 tiles=15 folders=2 tiles_last=15 folders_last=2 tiles_no_data=0 pages=2 apps=18 ms_total=120 \n' ;;
  shell\ run-as*doxaiz_filter_stats.txt*) printf 'mediana_ns=4200 count=8\n' ;;
  shell\ run-as*doxaiz_prefs.xml*) printf '%s\n' '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>' '<map><string name="desktop_layout_json">{&quot;seq&quot;:2,&quot;built&quot;:true,&quot;pages&quot;:[[{&quot;type&quot;:&quot;app&quot;,&quot;package&quot;:&quot;com.example.a&quot;,&quot;row&quot;:0},{&quot;type&quot;:&quot;app&quot;,&quot;package&quot;:&quot;com.example.b&quot;,&quot;row&quot;:0},{&quot;type&quot;:&quot;app&quot;,&quot;package&quot;:&quot;com.example.c&quot;,&quot;row&quot;:0},{&quot;type&quot;:&quot;app&quot;,&quot;package&quot;:&quot;com.example.d&quot;,&quot;row&quot;:0},{&quot;type&quot;:&quot;app&quot;,&quot;package&quot;:&quot;com.example.e&quot;,&quot;row&quot;:0},{&quot;type&quot;:&quot;folder&quot;,&quot;row&quot;:0,&quot;apps&quot;:[{&quot;type&quot;:&quot;app&quot;,&quot;package&quot;:&quot;com.example.f&quot;},{&quot;type&quot;:&quot;app&quot;,&quot;package&quot;:&quot;com.example.g&quot;}]}]]}</string></map>' ;;
  shell\ run-as*ls\ -l*) printf 'size  selfcheck_shade.txt\nsize  doxaiz_filter_stats.txt\n' ;;
  shell\ run-as*rm\ -f*) exit 0 ;;
  shell\ run-as*sed\ -i*) exit 0 ;;
  shell\ run-as*mkdir\ -p*) exit 0 ;;
  shell\ run-as*cp\ *) exit 0 ;;
  shell\ input\ *) exit 0 ;;
  exec-out\ screencap*) printf '\x89PNG\r\n\x1a\n' ;;
  shell\ monkey*) printf 'Events injected: 500\n' ;;
  *) echo "stub-adb: unhandled: $args" >&2; exit 0 ;;
esac
exit 0
EOF

chmod +x "$WORK/bin/adb" "$WORK/bin/sleep"

cd "$WORK"
PATH="$WORK/bin:$PATH" SKIP_CRASH_SCENARIO=1 APK_PATH="$WORK/apk" \
  bash "$SCRIPT_UNDER_TEST" > "$WORK/run.log" 2>&1
rc=$?

unhandled="$(grep -c 'stub-adb: unhandled' "$WORK/run.log" || true)"
echo "::group::Хвост вывода проверяемого скрипта"
tail -25 "$WORK/run.log"
echo "::endgroup::"
if [ "$rc" -eq 0 ]; then
  echo "Пройдено: скрипт дошёл до штатного итога под заглушкой (неизвестных вызовов adb: $unhandled)."
else
  echo "::error title=стенд::скрипт завершился с кодом $rc под заглушкой adb — см. хвост вывода выше (неизвестных вызовов adb: $unhandled)"
fi
exit "$rc"
