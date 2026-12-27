# OWNER-CHECKLIST — 3 клика, которые могут сделать только вы (актуализация 2026-12-27)

Весь технический контур репозитория (CI, релиз, аудит, документация,
подпись) готов и зелёеный. Всё, что токен агента не может изменить, собрано
в один список. Выполняется по шагам ниже, ~5 минут.

## 1. Ruleset привязан к main ✅ (2026-12-11)

Сделано владельцем и проверено токеном: `main: только PR, без force-push`,
`include: ["~DEFAULT_BRANCH"]`, enforcement `active`, bypass пуст.
Прямой пуш и force-push в main запрещены, мердж PR не требует одобрений.

~~Settings → Rules → Rulesets → `123` → **Add target** → **Include default branch** → rename → Save~~

После этого: прямые пуши в main запрещаются даже вам; мердж — только через
PR; force-push и удаление ветки main запрещены. Обходов (bypass) нет — это
как надо, и при форс-мажоре правила отменяются тем же путём (правила можно
редактировать в любой момент с правами владельца).

## 2. About заполнено ✅ (Description и Website) · topics — по решению владельца остались пустыми

Description и Website уже заполнены (проверено токеном):

- Description: `Домашний экран для Android с русским интерфейсом: рабочий стол, каталог приложений, шторка, панель ОЗУ. MIT.`
- Website: `https://github.com/Doxaiz/Doxaiz-android-launcher-/releases/latest`
- Topics: `[]` — **осознанно оставлены пустыми владельцем** (см. AUDIT §94); предлагаемый набор (`android`, `launcher`, `home-screen`, `android-launcher`, `anime`, `open-source`) внедрять не нужно без нового указания.

## 3. Мелочи GitHub (по желанию)

Settings → Features / General:

- **Wiki** и **Projects** можно выключить — не используем ни то, ни другое;
- **Automatically delete head branches** (delete_branch_on_merge) можно
  включить — ветки PR вычищаются сами;
- **Private vulnerability reporting** (Code security and analysis → Private
  vulnerability reporting → Enable) можно включить — сейчас выключена
  (`enabled: false`), SECURITY.md этого не обещает, но приватный канал лучше;
- Fork: включён (`allow_forking: true`, форков фактически **0**). Если форки
  не нужны — Settings → «Allow forking» снять галочку. Токеном не менялось.

## Что уже сделано и оставаться делать не надо

CoC, SECURITY.md, Scorecard-бейдж, Action-пины на SHA, Dependabot
(github-actions + gradle, weekly), gitleaks, полный набор JVM-тестов + Lint +
R8 + эмулятора на каждый push в main, релизы v1.0.1/v1.0.2 с APK/видео
побайтово-синхронными на каждый merge. Кода подписи и публикации это не
касается; секреты релизной подписи — ваши, приватно.

## Состояние на момент записи

main = v1.0.2 тег = релиз (тег `v1.0.2` двигается CI на месте при каждом
push в main; актуальный main — в git log) — тестовая серия,
pre-release; `releases/latest` ведёт на стабильную v1.0.1. Открытых PR и
issues нет.
Готовность 28,5/30 = 95,0 %. F-05 и F-06/F-07 — только на устройстве
(см. `F05-DEVICE-PROTOCOL.md`); установка v1.0.2 поверх 1.0.1 — только с
удалением старого приложения. Действующие пункты «владельца»: Wiki /
Projects / delete_branch_on_merge (по желанию) и настройки в Play Console
(секреты релизной подписи — приватно, не настраиваются здесь).
