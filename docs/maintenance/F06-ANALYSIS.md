# F-06: QUERY_ALL_PACKAGES — инвентарь потребителей и варианты решения

**Дата:** 2026-12-07 · **Статус:** подготовка решения владельца · **Код не менялся.**

## Вопрос

Манифест объявляет `android.permission.QUERY_ALL_PACKAGES` — самое тяжёлое
«широкое» разрешение, которое есть у приложения. §74 оставил его единственному
потребителю; этот документ уточняет инвентарь по всему коду: кто реально
зависит от широкой видимости и что деградирует, если разрешение снять.

## Инвентарь: 25 вызовов PackageManager по классам видимости

### 1. Покрыто `<queries>` (разрешение не нужно)

| Место | Вызов | Что видно через `<queries>` |
| --- | --- | --- |
| `LayoutImporter.java:218` | `queryIntentActivities(HOME)` | intent MAIN/HOME ✓ |
| `LayoutImporter.java:234` | `getPackageInfo(pkg, GET_PROVIDERS)` | pkg из HOME-кандидатов ✓ |
| `CrashGuard.java:247/261` | `resolveActivity/queryIntentActivities(HOME)` | MAIN/HOME ✓ |
| `CrashGuard.java:305` | `isInstalled(pkg)` (pkg из HOME-выдачи) | MAIN/HOME ✓ |
| `MainActivity.java:10247` | `resolveActivity(HOME, MATCH_DEFAULT_ONLY)` | MAIN/HOME ✓ |
| `AppRepository.java:429` | `getPackageInfo(cn.getPackageName())` | cn из LAUNCHER-выдачи ✓ |
| `AppRepository.java:406` | `info.getApplicationInfo()` | ResolvedActivity из LAUNCHER ✓ |
| `RestrictedSettingsFix.java:75` | `getPackageInfo(Shizuku)` | `<package>` moe.shizuku.privileged.api ✓ |
| `NetworkQualityHelper.java:1212/1223` | `getPackageInfo/getLaunchIntentForPackage(NetOptimizer)` | `<package>` com.doxaiz.netoptimizer ✓ |
| `QuickShadeHelper.java:2553/3144` | `getLaunchIntentForPackage(grid pkg)` | LAUNCHER ✓ |
| `HeadsUpBannerHelper.java:533` | `getLaunchIntentForPackage(item.packageName)` | **только если у пакета есть LAUNCHER-активность ⚠** |
| `MainActivity.java:11298` | `getLaunchIntentForPackage(tab.packageName)` | из «последних открытых» — произвольный ⚠ |

### 2. Требуют широкой видимости (деградируют без разрешения)

| Место | Вызов | Что ломается без QUERY_ALL_PACKAGES |
| --- | --- | --- |
| `MemoryHelper.java:274` | `getInstalledApplications(0)` | «Завершить фоновые» в окне ОЗУ: без разрешения выдача виденых пакетов (LAUNCHER+HOME+2) — меньше кандидатов на завершение; молча, без падения |
| `HeadsUpBannerHelper.java:545` | `getApplicationInfo(pkg)` при рендере баннера | метка/иконка уведомления от пакета без LAUNCHER-активности (фоновый сервис, клавиатура, VPN и т.п.) деградирует до `pkg` строкой; молча, без падения |
| `QuickShadeHelper.java:6801` (`loadAppLabelCached`, `loadAppIconCached`) | `getApplicationInfo/getApplicationIcon` | то же для пустых строк уведомлений/последних приложений в шторке; fallback на имя пакета |
| `MainActivity.java:10982` (`resolvePkgLabel`) | `getApplicationInfo(pkg)` | то же в полосе «активные окна» |
| `DoxaizLockService.java:249` (`isTrustedRecentsHost`) | `getApplicationInfo(pkg)` | **молча выключается жест «двойной тап → экран выключен»**: видимость пакета recents-экрана недоступна → `false` всегда. Единственное место, где снятие разрешения выключает функцию целиком |

### 3. Нулевая зависимость (ничего не меняется)

`AppRepository` (LAUNCHER-сетка), `CrashGuard` (HOME), `LayoutImporter` (XOS/HILAUNCHER-провайдеры, открываются только для HOME-пакетов), `MainActivity` (batch-uninstall и installed-проверки по сетке).

## Выводы

1. `<queries>` уже закрывает сетку, значки, HOME-роль и двух именованных пакетов.
2. Широкая видимость нужна **четырём** сценариям, не одному: (a) кандидаты на
   завершение фоновых в MemoryHelper (запасной путь), (b) иконки/метки в
   уведомлениях от пакетов без LAUNCHER-активности, (c) ярлыки в полосе
   «активные окна», (d) `isTrustedRecentsHost` — жест двойного тапа.
3. Везде деградация **молчаливая**: пользователь не увидит ошибку, он увидит
   «строка вместо имени приложения» и «жест, который перестал работать».

## Варианты

**A. Оставить QUERY_ALL_PACKAGES (текущее состояние).**
Стоимость: при публикации в Google Play нужна декларация разрешений
(форма «App content» → QUERY_ALL_PACKAGES) с обоснованием, например
«задача приложения — управление фоновыми процессами (task manager), ему
нужна видимость установленных приложений». Play принимает такое для
task-manager/cleaner сценариев, но решение и текст — владельца.
При раздаче APK через GitHub Release декларация не требуется в принципе.

**B. Снять разрешение, оставить только `<queries>`.**
Эффект: (a) меньше кандидатов «Завершить фоновые» (фоновые сервисы,
клавиатуры, VPN перестанут попадать в список — поведение объяснимо и даже
желательно, но меняет обещание функции); (b)(c) уведомления и «активные
окна» от пакетов без LAUNCHER-иконки показывают имя пакета вместо ярлыка;
(d) **жест «двойной тап → выключить экран» молча отключается на всех
пакетах** (или требует переписывания `isTrustedRecentsHost` — сигнатуры по
имени/классу класса recents-экрана, OEM-зависимо и хрупко).
Кода при этом менять не нужно (всё уже в try/catch с fallback), но нужны
правки документации/нот релиза и решение: жертвовать (d) или переписывать.

**C. Оставить разрешение, но измерить, сколько сценариев (b)–(d) реально
срабатывают у пользователей:** добавить счётчик диагностики
`visibilityFallbacks` (когда `getApplicationInfo` падает с NameNotFound вне
`MemoryHelper`) — тогда решение B можно принять по данным, а не по страху.
Требует одной точечной правки кода (2–4 места, ~20 строк) + недели наблюдения.

**Рекомендация (не решение):** A для GitHub Release; при подготовке к Play
— C (неделя статистики), затем A (декларация) либо B осознанно с принятием
потери (d) и (b)-деградации. Полное снятие сейчас — плохая сделка: жест (d)
умирает молча, против заявленного принципа «падение видно».

## Что решить владельцу

1. Канал: GitHub Release остаётся единственным → A без заявлений.
2. Планируется Play/internal testing → декларация (A) или измерение (C).
3. Если B: разрешаем ли переписывание `isTrustedRecentsHost` по сигнатурам
   (OEM-хрупко) либо осознанно отключаем двойной тап?
