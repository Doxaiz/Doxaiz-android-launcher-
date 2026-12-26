# Документация Doxaiz launcher

Одна страница — карта всех документов репозитория.

## Пользователю

- [RELEASE_NOTES.md](RELEASE_NOTES.md) — заметки к текущему релизу v1.0.2 (тестовая серия, pre-release); история v1.0.1 — в том же файле: что изменилось, ограничения, подпись.
- [maintenance/PLAY-INTERNAL.md](maintenance/PLAY-INTERNAL.md) — как готовить внутренний тест и постоянную подпись при появлении Play Console; чек-лист публикации.
- [maintenance/F05-DEVICE-PROTOCOL.md](maintenance/F05-DEVICE-PROTOCOL.md) — протокол проверки на живом телефоне (F-05): шаги и какие цифры фиксировать (`tiles_last`, `folders_last`, `builds`).

## Разработчику и аудитору

- [maintenance/OWNER-CHECKLIST.md](maintenance/OWNER-CHECKLIST.md) — что доступно только владельцу (ruleset, About, Wiki/Projects, Private Vulnerability Reporting, форки).
- [maintenance/AUDIT.md](maintenance/AUDIT.md) — исчерпывающий журнал аудита: находки F-01…F-21, решения, замеры CI, история готовности 95,0 %.
- [maintenance/F06-ANALYSIS.md](maintenance/F06-ANALYSIS.md) — инвентарь потребителей QUERY_ALL_PACKAGES и варианты решения (манифест `<queries>` против разрешения).
- [RELEASE_NOTES.md](RELEASE_NOTES.md) содержит также раздел «Проверка» — что проходит в CI на каждый push (JVM-тесты, Lint, R8, эмулятор API 36).

## Медиафайлы

- [banner.png](banner.png) — баннер в шапке README.
- [doxaiz-1.0-overview.mp4](doxaiz-1.0-overview.mp4), [doxaiz-launcher-demo.mp4](doxaiz-launcher-demo.mp4) — реконструкция экранов по коду проекта (не съёмка устройства); публикуются как ассеты релиза CI на каждый push в main.
