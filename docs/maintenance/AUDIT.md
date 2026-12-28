# Аудит Doxaiz Launcher: дефекты, совместимость, производительность

Дата аудита: 2026-11-18 (первая ревизия). Дата правок: 2026-12-27.
Проверялась версия 5.5-test (до перенумерации в 1.0.0); ниже §30–§31 написаны уже под 1.0.0.
Объём: 36 Java-файлов, ~28 700 строк; `AndroidManifest.xml`, `app/build.gradle`, `build.sh`, `res/`.

> **Редакторская врезка (2026-12-27).** Все упоминания «API 34» / «targetSdk 34»
> в разделах до §123 — исторические срезы: на момент записей targetSdk и
> эмулятор CI действительно были 34. Актуальная платформа — **API 36**
> (targetSdk 36 поднят в §123, CI-эмулятор переведён на API 36 в §124,
> baseline-profile workflow и прочие хвосты — в §127). Датированные разделы
> намеренно сохранены как история и под актуальную платформу не переписаны.
>
> **Состояние работ — на момент §10.** Строка ниже описывает состояние после
> первого прохода правок и с тех пор устарела: F-18 закрыт в §38, F-21 — в §43,
> F-15 — в §33 (там он закрыт полностью, строка §3 говорит «частично»), F-07
> получил храповик с бюджетом (§38). Актуальные числа — в §49, актуальные
> статусы — в таблице §3. Эта врезка оставлена как исторический срез, а не как
> сводка.
>
> **Состояние работ.** Аудит завершён, затем по нему внесены правки в код этой же ветки.
> Исправлено 16 находок из 20 полностью, 3 — частично (F-05, F-15, F-07), 1 остаётся
> открытой (F-06 — приватность бэкапа);
> после правок проект компилируется с **0 ошибок и 0 предупреждений** в lint-прогоне §6,
> а четыре набора тестов проходят (`V52Tests`, `Audit55Tests`, `SimpleThemeTest`, `Perf56Tests`).
> Что именно сделано по каждой находке — в §10, там же остаток работ.
> Отдельная итерация по отзывчивости и производительности горячих путей — §11.
> Проверка на настоящем Android (эмулятор API 34 в CI) и найденные ею блокеры сборки — §12.
> Второй проход: Android Lint, проверка совместимости API по уровню SDK и найденные дефекты — §13.

---

## 1. Как проверялось и границы проверки

**Что реально выполнено:**

1. Полная компиляция всех 36 исходников + сгенерированного `R.java` компилятором ECJ 3.46 в режиме `-18` (Java 8) против API 34 → **0 ошибок**.
2. Повторная компиляция с включённым persisted-lint (`-warn:+unusedLocal,+unusedPrivate,+unusedImport,+unnecessaryElse,+fieldHiding,+localHiding,+maskedCatchBlocks,+deadCode,+hiding`) → **20 предупреждений, 0 ошибок** (разобраны в §6).
3. Статический поиск по классам проблем: `Thread.sleep`, `ProcessBuilder`/`exec`, `MODE_WORLD_*`, `Cipher`/`KeyStore`/`SecureRandom`, `WebView`, `setAccessible`, `Class.forName`, `printStackTrace`/`System.out`, `System.gc`, `getRunningTasks`, `PendingIntent`, `commit()`, `charAt(0)`/`substring`/`parseInt` без проверок, `registerReceiver`, `WindowManager` overlay-типы, `Settings.System` write-guard, `startActivity` на внешних интентах.
4. Ручное чтение целиком/выборочно: `Prefs`, `DesktopModel`, `BackupHelper`, `IconDiskCache`, `IconHelper`, `AppRepository`, `LayoutImporter`, `CustomSection`, `SearchHelper`, `NotificationTools`, `MemoryHelper`, `BatteryInfoHelper`, `BiometricHelper`, `VectorGlyphs`, `GlassTheme`, `SoundPanelHelper`, `HeadsUpBannerHelper`, `NetworkQualityHelper`, `DynamicBarHelper`, `DesktopPagerView`, `FreeGridPageView`, `AnimeBackdropView`, `AnimeParticlesView`, `DoxaizLockService`, `DoxaizNotificationService`, `QuickShadeHelper` (частично; 6 338 строк), `MainActivity` (жизненный цикл, drawer, drag&drop, окна, настройки, бэкап).
5. Сверка с официальной документацией Android: `AccessibilityService` (guide + API reference), `NotificationListenerService`, `ConnectivityManager`, поведение AGP 8 при `package` в манифесте и при резолве плагина.

**Что проверялось после внесения правок (см. §10):** повторная полная компиляция ECJ и повторный
lint-прогон (0 предупреждений), прогон `V52Tests` / `Audit55Tests` / `SimpleThemeTest` на
скомпилированных классах, `bash -n build.sh` и проверка парсинга версий из `app/build.gradle`.

**Что не проверялось (важно для оценки рисков):**

* Нет реального устройства/эмулятора → всё, что помечено «требует проверки на устройстве», проверено только по коду и документации.
* Нет Gradle/AGP/SDK в среде аудита → сборка проверена только альтернативным компилятором; вывод про `settings.gradle` основан на семантике Gradle и документации, а не на запуске `gradlew`.
* `org.json` в `android.jar` — заглушки (`RuntimeException: Stub!`), поэтому `tests/Audit54Tests.java` вне Android не выполняется. Логика `BackupHelper`/`DesktopModel` проверена чтением, не исполнением.

---

## 2. Шкала серьёзности

| Уровень | Значение |
|---|---|
| **P1** | Блокирует сборку/установку или полностью отключает заявленную функцию на части устройств |
| **P2** | Потеря данных, ложное состояние настроек, заметный jank, приватность |
| **P3** | Латентная ошибка, ослабленная защита, риск на части прошивок |
| **P4** | Гигиена кода, дублирование, мёртвый код (влияет на сопровождение) |

**Критических (P0: краш/утечка данных наружу) не найдено.** Кодовой базы это не отменяет: P1-находка №1 делает проект не собираемым «из коробки».

---

## 3. Сводная таблица находок

| ID | Ур. | Область | Файл:строка | Кратко | Статус |
|---|---|---|---|---|---|
| F-01 | P1 | Сборка | `settings.gradle` (весь), `build.gradle:2` | Нет `pluginManagement { repositories { google() } }` → AGP 8.2.2 не резолвится, sync падает | ✅ исправлено |
| F-02 | P2 | Манифест/функция | `AndroidManifest.xml:72` | Accessibility-служба `exported="false"` вопреки официальному примеру (`true`) → риск, что служба не подключится | ✅ исправлено |
| F-03 | P2 | Целостность данных | `BackupHelper.java:236` (+221–390) | Импорт бэкапа не транзакционный: Prefs мутируются до разбора `settings`, любая ошибка → `return false` при частично применённом состоянии | ✅ исправлено |
| F-04 | P2 | Логика настроек | `Prefs.java:184–190, 198–203, 249–253, 745–750`; `DesktopPagerView.java:92–130, 217–220` | Семейство «замороженных» настроек: сеттеры игнорируют аргумент, геттеры возвращают константу, стили переходов — мёртвый код | ✅ исправлено |
| F-05 | P2 | Производительность | `MainActivity.java` (38 прямых мест после §56) | Структурные и резервные пересборки остаются; метка «новое», бейджи, мультивыбор, папки и док имеют точечные пути | 🟡 частично (§35, §56, §76) |
| F-06 | P2 | Приватность/политика | `BackupHelper.java`; `AndroidManifest.xml:12` | Экспорт бэкапа и `QUERY_ALL_PACKAGES` требуют явного scope/обоснования | 🟡 экспорт закрыт в §55: приватные per-app поля только по выбору, импорт уважает `privacyIncluded`; явная видимость сетки, значков и роли HOME объявлена блоком `<queries>`, так что на разрешение остаётся только запасной путь «ускорения» в MemoryHelper (§74); само разрешение — предмет Play Console, решение владельцу |
| F-07 | P2 | Обработка ошибок | 247 × `catch (Throwable ignored)`; напр. `DesktopModel.java:150–155`, `AppRepository.java:437–445` | Массовое проглатывание исключений скрывает деградацию (иконки, импорт, бэкап) без диагностики | 🟡 частично: журнал в критичных точках (§14.2), храповик с бюджетом 260 на общий рост (§63, §75) и отдельные проверки «сбой обязан быть записан» (§38.4, `SilentCatchBudgetTest`); массовая замена отвергнута с обоснованием |
| F-08 | P3 | Логика | `DoxaizNotificationService.java:305–314` | Проверка доступа к уведомлениям по подстроке в `enabled_notification_listeners` → ложноположительный результат | ✅ исправлено |
| F-09 | P3 | Сборка | `AndroidManifest.xml:3–9`; `app/build.gradle:13–14`; `build.sh:39–40` | Версия/`package`/`uses-sdk` заданы в трёх местах и расходятся | ✅ исправлено |
| F-10 | P3 | Сборка | `build.sh:6, 86` | Путь `build-tools/android-14` не соответствует раскладке SDK; `verify --min-sdk-version 21` при `minSdk 26`; v1-подпись не нужна | ✅ исправлено |
| F-11 | P3 | Безопасность | `MainActivity.java:591, 604`; `DoxaizLockService.java:138` | На Android ≤12 динамические ресиверы неявно экспортированы → подделка системных броадкастов | ✅ исправлено |
| F-12 | P3 | Жизненный цикл | `MainActivity.java:598–608` vs `801–804` | `userPresentReceiver` регистрируется в `onResume`, снимается только в `onDestroy` | ✅ исправлено |
| F-13 | P3 | Функция | `NetworkQualityHelper.java:284` | «Самолечение» сети через `reportNetworkConnectivity` может быть недоступно сторонним приложениям → тихий no-op | ✅ исправлено |
| F-14 | P3 | Латентная логика | `LayoutImporter.java:429–434` | `clampCol` жёстко занижает до 4 колонок (сегодня недостижимо, но хрупко) | ✅ исправлено |
| F-15 | P3 | Производительность | `DesktopModel.java:160–197, 313` | Сериализация всей раскладки + запись в SharedPreferences на UI-потоке при каждом drop/rebuild | ✅ закрыт в §33: на UI-потоке остаётся снимок, JSON и запись — в `GUARD_WRITER`, поколения закрывают гонку с импортом |
| F-16 | P3 | Производительность | `IconDiskCache.java:116–131` | `synchronized save()` сериализует 2–4 потока иконок; `Thread.getId()` устарел | ✅ исправлено |
| F-17 | P3 | Производительность | `DoxaizLockService.java:715–718` | `MemoryHelper.read()` (MemoryInfo + StatFs + 5 строк) каждую секунду, пока виден оверлей | ✅ исправлено |
| F-18 | P3 | Тесты/CI | `tests/V52Tests.java:6`; `tests/Audit54Tests.java` | Тесты не подключены к Gradle; `V52Tests` не проходит (устаревшее ожидание), `Audit54Tests` требует `org.json` | ✅ закрыт (§38) |
| F-19 | P4 | Гигиена | `MainActivity.java:6–7, 64, 66, 102, 128, 9322` | Неиспользуемые импорты/поля/методы (полный список в §6) | ✅ исправлено |
| F-20 | P4 | Сборка | `app/build.gradle:19–21` | `minifyEnabled false` без обоснования для релиза | ✅ исправлено |
| F-21 | P3 | Целостность данных | `Prefs.java:1489` | Откат импорта на `commit()` в главном потоке, сбой отката молчал | ✅ закрыт в §43: `apply()`, сбой в «Диагностику», три различаемых исхода импорта |
| F-22 | P4 | Производительность | `MainActivity.java:2144` | При холодном старте рабочий стол пересобирается дважды: первый проход до прихода списка приложений строит страницы-подсказки впустую | ✅ измерено в §52: лишний проход стоит 1–3 % `onCreate` (136 мс всего, 38 мс — полная сборка). **Решено не исправлять**: выигрыш меньше риска для холодного пути |
| F-23 | P3 | Контраст | `MainActivity.java:4555` | Точки карусели папок лежат прямо на обоях и были белым литералом (`Color.WHITE` / `0x55FFFFFF`): на светлых обоях контраст 1,00:1 при пороге 3:1 — активная страница папки не видна | ✅ исправлено в §57: та же пара подложка/рамка, что у маркеров страниц; расчёт худшего случая 15,00:1 и 7,37:1 |
| F-24 | P3 | Контраст | `DynamicBarHelper.java:1306`; `SoundPanelHelper.java:324` | Белые литералы на тематических заливках: подпись выбранной кнопки положения Dynamic Bar (12,5 sp) на `ACCENT_BLUE` давала 2,20 / 1,98 / 1,95:1 в Киберпанке, Графите и Сакуре; глиф громкости на `SHADE_TILE_OFF` — 1,40:1 в Порцелане | ✅ исправлено в §58: `accentForegroundColor()` (5,29–9,08:1) и `theme.textPrimary` (11,87–13,52:1) |
| F-25 | P4 | Гигиена | `GlassTheme.java:90–91, 114` | 3 из 31 `public final int` поля палитры не читаются нигде в репозитории (`folderBgColor`, `folderBorderColor`, `ornamentAccentColor`); поверхности папок из-за этого берут литералы, а не палитру, и палитра выглядит тематической там, где она не применяется | ✅ удалено в §70: три поля, три параметра конструктора и по три аргумента в четырёх палитрах; конструктор 32 → 29 параметров, разбор 75 файлов, прогон CI зелёный. Контраст поверхностей папок проверен ранее (11,76:1) |
| F-26 | P3 | Достоверность UI | `MainActivity.java:9303, 11356, 11370–11375` | Частный DNS обещал эффект, который код не производит и не измеряет: «ускорение отклика», «ускоряет открытие сайтов», «минимальная задержка», «быстрый отклик в РФ». Код только копирует адрес и открывает системные настройки; замеров задержки нет ни по одному провайдеру | ✅ исправлено в §60: подписи описывают действие и DNS-over-TLS, добавлен `UiClaimBudgetTest` (20 проверок) |
| F-27 | P4 | Тесты | `DoxaizLockService.java:464` | Правка формулировок очистки Recents была сделана, но ничем не закреплена: строка строилась прямо в callback тоста и была проверяема только на устройстве. `MemoryHelperTests` фиксирует честность `MemoryHelper`, а тост оверлея — нет | ✅ исправлено в §61: формулировка вынесена в `recentsCleanupStatus(boolean)`, добавлен `CleanupWordingTests` (26 проверок) |
| F-28 | P4 | Тесты | `tests/ThemeLiteralBudgetTest.java:39–46, 60–65` | Храповик на тёмные литералы объявляет бюджет для `VectorGlyphs.java`, но файла нет в `UI_FILES`, поэтому он никогда не сканировался: заявленная строка бюджета была мёртвой, второй тёмный литерал в `VectorGlyphs` прошёл бы зелёным | ✅ исправлено в §62: файл добавлен в `UI_FILES`; в нём ровно одна тёмная заливка (строка 687, та самая буква фонарика), бюджет 1 соблюдён |
| F-29 | P4 | Тесты | `tests/SilentCatchBudgetTest.java:61, 76` | Запас в храповике немых `catch`: у `BackupHelper.java` бюджет 2 при фактическом 1 (так уже в базовом коммите), потолок 268 при фактических 267, а комментарий утверждал «сегодня 270» — то есть расходился и с константой, и с фактом | ✅ исправлено в §63: бюджет 1, потолок 267, комментарий приведён к факту; сумма бюджетов = потолок = факт = 267 |
| F-30 | P2 | Контраст | `MainActivity.java:3678`, `tests/ContrastTest.java:156, 221` | Маркер нового приложения — это символ «•» размером 10–12,5 sp, то есть мелкий текст, но его контраст проверялся по порогу для графики (3,0:1). Непрозрачность подложки подписи считалась по белому тексту, а маркер контрастирует с ней слабее: на белых обоях получалось 3,18:1 при норме 4,5:1, и заниженный порог это скрывал | ✅ исправлено в §66: непрозрачность считается по наименее контрастному переднему плану (маркеру), пороги для маркера подняты до 4,5:1; факт 4,54:1 на светлых обоях, 14,11:1 на тёмных |

---

## 4. Разбор находок

### F-01 (P1). Проект не синхронизируется: AGP не резолвится

`build.gradle` (корень):

```groovy
plugins {
    id 'com.android.application' version '8.2.2' apply false
}
```

`settings.gradle`:

```groovy
rootProject.name = "DoxaizLauncher"
include ':app'
```

Блока `pluginManagement` нет, `buildscript { repositories { google() } }` тоже нет. При использовании `plugins {}` DSL Gradle ищет артефакт плагина **только** в репозиториях из `pluginManagement.repositories`, а по умолчанию это Gradle Plugin Portal. AGP публикуется в Google Maven (`maven.google.com`), поэтому sync заканчивается:

```
Plugin [id: 'com.android.application', version: '8.2.2', apply: false] was not found in any of the following sources:
- Gradle Core Plugins (plugin is not in 'org.gradle' namespace)
- Plugin Repositories (could not resolve plugin artifact 'com.android.application:com.android.application.gradle.plugin:8.2.2')
```

`README.md` при этом обещает «откройте проект в Android Studio и соберите debug APK обычными средствами IDE» — по текущим файлам это не работает (плюс отсутствует wrapper: `gradle/wrapper/` нет).

**Исправление** (`settings.gradle`):

```groovy
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "DoxaizLauncher"
include ':app'
```

Дополнительно: добавить `gradle/wrapper/gradle-wrapper.properties` (AGP 8.2.2 → Gradle 8.2) и `gradlew`/`gradlew.bat`.

**Проверка:** `./gradlew :app:assembleDebug` → `BUILD SUCCESSFUL`.

---

### F-02 (P2). `exported="false"` у Accessibility-службы — расхождение с официальным примером

`AndroidManifest.xml:70–81`:

```xml
<service
    android:name=".DoxaizLockService"
    android:exported="false"
    android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">
```

Официальный гайд «Create an accessibility service» объявляет службу так:

```xml
<service android:name=".accessibility.MyAccessibilityService"
    android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE"
    android:exported="true"
    ...>
```

Официальный пример `NotificationListenerService` в API reference, наоборот, использует `exported="false"` — то есть для двух служб поведение разное:
* `DoxaizNotificationService` (`AndroidManifest.xml:86`) — **соответствует** документации, оставляем;
* `DoxaizLockService` (`AndroidManifest.xml:72`) — **противоречит** документации. Службу биндит `system_server` (uid 1000, другое приложение); при `exported="false"` связывание с чужим UID может быть отклонено, и тогда не работают: двойной тап «выключить экран», панель ОЗУ/температуры в Недавних, снимок экрана, «очистить всё».

Симптом на пользователе: «включил службу в настройках, но ничего не происходит».

**Исправление:** `android:exported="true"` для `DoxaizLockService` (доступ по-прежнему закрыт `BIND_ACCESSIBILITY_SERVICE` — его выдаёт только система).

**Проверка на устройстве:** включить службу, открыть Недавние → должна появиться панель; двойной тап по рабочему столу → гаснет экран. Если на текущем билде работает — значит прошивка(и) биндит в обход, но фикс всё равно нужен для совместимости.

---

### F-03 (P2). Импорт резервной копии не транзакционный

`BackupHelper.importBackupJson` (`BackupHelper.java:221–391`):

```java
if (!validateDesktopJson(desk)) return false;     // 229 — валидируется ТОЛЬКО desktop

prefs.setDesktopJson(desk.toString());            // 236 — уже мутируем Prefs
desktop.load();                                   // 237

JSONObject s = root.optJSONObject("settings");    // 240
if (s != null) { ... ~60 отдельных prefs.setXxx(...) ... }   // 241–313

JSONArray customSecArr = ...; prefs.setCustomSectionsRawJson(...);  // 315–321
JSONArray hiddenArr = ...;    prefs.clearHiddenApps(); ...          // 322–331
JSONObject renamesObj = ...;  ...                                   // 333–345
...
desktop.save();
return true;
} catch (Throwable ignored) {
    return false;                                  // 390–391
}
```

Проблема: `catch (Throwable) { return false; }` **не откатывает** то, что уже записано. Любое исключение в середине (битый тип в `settings`, `OutOfMemoryError` на большом JSON, `IllegalStateException` от SharedPreferences) → пользователь видит «ошибка импорта», но у него уже частично заменены раскладка, тема, обои, скрытые приложения. Худший сценарий: `clearHiddenApps()` + `hideApp()` уже выполнены, а `protectHidden`/`renames` — нет → скрытые приложения «всплыли» при неудачном импорте.

**Исправление (минимальное, без переписывания):** разобрать всё во временные структуры и применять одним проходом в конце.

```java
// 1) Собрать план изменений, ничего не записывая
Map<String, Object> plan = new LinkedHashMap<>();
plan.put("desktop", desk.toString());
parseSettingsInto(plan, root.optJSONObject("settings"));   // чистые функции, без prefs.set*
List<CustomSection> sections = ...;
Set<String> hidden = ...; Map<String,String> renames = ...;

// 2) Применить. SharedPreferences: один commit-подобный проход
SharedPreferences.Editor ed = prefs.editForBulkImport();   // добавить в Prefs
applyPlanToEditor(ed, plan);
boolean ok = ed.commit();                                  // commit() → узнаём об ошибке до UI-уведомления
if (!ok) return false;
applyNonPrefsParts(sections, hidden, renames);             // CustomSection/hidden — уже после успешной записи
desktop.load();
desktop.save();
return true;
```

Как минимум — обернуть в «снимок/откат»: перед мутациями сохранить текущий `desk`, `settings`-ключи, hidden/renames и восстановить их в `catch`.

---

### F-04 (P2). «Замороженные» настройки: сеттеры игнорируют аргумент, геттеры возвращают константу

`Prefs.java`:

```java
184: public int getHomeLayoutMode() {
185:     // Гибрид: страницы рабочего стола и отдельное меню «Все приложения».
186:     return HOME_MODE_WITH_DRAWER;                       // всегда 0
187: }
188: public void setHomeLayoutMode(int mode) {
189:     sp.edit().putInt(KEY_HOME_LAYOUT_MODE, HOME_MODE_WITH_DRAWER).apply();  // всегда 0
190: }

198: public boolean isSmoothAnimationsEnabled() {
199:     // Одна простая плавная анимация всегда работает по умолчанию
200:     return true;                                        // всегда true
201: }
202: public void setSmoothAnimationsEnabled(boolean enabled) {
203:     sp.edit().putBoolean(KEY_SMOOTH_ANIMATIONS, true).apply();  // ← аргумент `enabled` НЕ используется
204: }

249: public boolean isShowRecentsRam() { return true; }
250: public void setShowRecentsRam(boolean show) { /* всегда включено */ }
252: public boolean isShowRecentsCleanBtn() { return true; }
253: public void setShowRecentsCleanBtn(boolean show) { /* всегда включено */ }

745: public int getPageTransitionStyle() { return PAGE_TRANS_SMOOTH; }
749: public void setPageTransitionStyle(int style) {
750:     sp.edit().putInt("page_transition_style", PAGE_TRANS_SMOOTH).apply(); }
```

Последствия:
1. **Мёртвые ветки и мёртвый код.** `DesktopPagerView.computeStyleScale/computeStyleAlpha/computeStyleTranslationX` (`DesktopPagerView.java:92–130`) никогда не вызываются — `applyPageTransitions()` (`:318`) использует только `computePageScale/computePageAlpha`. `setTransitionStyle(style)` (`:217–220`) игнорирует `style`. То есть ~40 строк стилей «Карточки/Затухание/Стек» — балласт, который выглядит работающим.
2. **Бэкап теряет настройки.** `BackupHelper` пишет эти ключи (`:92` и др.) и читает их при импорте (`:257`, `:303`), то есть пользователь «восстанавливает» настройку, которая не влияет ни на что.
3. **Ловушка для будущей правки.** `setSmoothAnimationsEnabled(false)` выглядит как рабочее выключение анимаций; тот, кто «починит» геттер, получит рассинхрон с UI (переключателя в настройках уже нет — см. `addToggleRow` в `MainActivity:7241–7350`, там этих пунктов нет).

**Исправление (любой из двух вариантов, но явно):**
* *Убрать насовсем* — удалить сеттеры/геттеры, константы, `DesktopPagerView:92–130`, поля `KEY_SMOOTH_ANIMATIONS`, `KEY_HOME_LAYOUT_MODE`, `page_transition_style` из бэкапа.
* *Вернуть управление* — `isSmoothAnimationsEnabled()` → `sp.getBoolean(KEY_SMOOTH_ANIMATIONS, true)`, сеттер → `putBoolean(..., enabled)`, `applyPageTransitions()` → `computeStyleScale(style, offset)`, поле `transitionStyle` в `DesktopPagerView`.

Сейчас в коде смешаны оба подхода, и это худший вариант.

---

### F-05 (P2). Полная пересборка рабочего стола на «горячем» пути

`MainActivity.rebuildDesktop()` (`:2323–2339`) создаёт **все** страницы заново:

```java
desktop.normalizeAllPages(cols, prefs.isHomeBottomAligned());
List<View> pageViews = new ArrayList<>();
for (int p = 0; p < desktop.pages.size(); p++)
    pageViews.add(buildDesktopPageView(p, desktop.pages.get(p)));   // новые View на каждую иконку
pagerView.setPages(pageViews, currentPage);                           // removeAllViews() + addView()
rebuildPageDots();
rebuildDock();
```

Вызовов `rebuildDesktop()` — **47** (48-е вхождение — само объявление метода). Среди них «горячие»:

```java
// :4000 — после запуска приложения из меню
prefs.recordAppLaunch(entry.key);
if (wasNew) {
    lastDrawerRecentSig = "";
    rebuildDesktop();            // полная пересборка сразу при возврате на рабочий стол
    if (drawerAdapter != null) drawerAdapter.notifyDataSetChanged();
}
```

и `onAppsUpdated` (`:2231`) — вызывается на каждое событие `LauncherApps.Callback` (установка/удаление/обновление, часто пачкой).

Стоимость: при 8 страницах × ~30 иконок это ~240 программно созданных View + `onMeasure`/`onLayout` каждой `FreeGridPageView` + перезапрос drawable из LRU. Иконки кэшированы, но инфляция/лейаут — нет. На среднем устройстве это заметный кадровый провал ровно в момент возврата на домашний экран.

**Исправление:**
1. Для бейджей уже есть точечный путь `refreshBadgesInPlace()` — использовать его и в `launchAndReturnHome` (новизна в списке Recent не влияет на состав рабочего стола).
2. Разделить `rebuildDesktop()` на `rebuildDesktopStructure()` (состав/порядок) и `updateDesktopInPlace()` (лейблы, бейджи, иконки) — второй должен покрывать 90 % вызовов.
3. В `applyTheme()` (`:1859`) не пересобирать страницы: тема — это палитра, достаточно `invalidate` + пройтись по привязанным View.
4. Опционально: `RecyclerView`-подход для страниц (сейчас каждая страница держит все View одновременно).

**Как измерить:** `adb shell am trace --sampling 1 -a com.doxaiz.launcher` + `dumpsys gfxinfo com.doxaiz.launcher framestats` до/после; цель — отсутствие кадров > 16 мс на возврате в лончер.

---

### F-06 (P2). Приватность бэкапа и политика магазина

`BackupHelper.java:109`:

```java
root.put("hidden", hiddenArr);          // скрытые приложения списком
```

Экспорт не шифруется и явно содержит список скрытых приложений и пользовательские переименования (`:112`). `README.md` это честно признаёт, но риск остаётся: файл `*.json` попадает в «Загрузки»/облако, и по нему видно, что пользователь скрывал (например, банк или знакомства). Импорт уже защищён биометрией (`MainActivity:9499`, `BackupHelper:232–234`), а экспорт — только если включён `protectHiddenApps`.

**Рекомендации:**
1. По умолчанию **не** включать `hidden`/`renames` в экспорт; вынести в отдельный чекбокс «включить приватные настройки».
2. При включённом чекбоксе — требовать биометрию/PIN (симметрично импорту).
3. Сообщать в имени файла: `doxaiz-backup-private.json` vs `doxaiz-backup.json`.

**Политика Google Play:** `QUERY_ALL_PACKAGES` (`AndroidManifest.xml:12`) разрешён лаунчерам, но требует декларации в Play Console (форма «Package visibility»); vendor-разрешения `*.permission.READ_SETTINGS` (`:28–32`) не существуют в чужих подписях и просто игнорируются — их стоит оставить (нужны для импорта раскладки XOS), но описать в README, чтобы ревьюер не считал их «запросом лишнего».

---

### F-07 (P2). 247 `catch (Throwable ignored)` — системная проблема наблюдаемости

Статистика по репозиторию: `catch (Throwable` — 247, `ignored)` — 249, `catch (Exception` — 3, `printStackTrace`/`Log.*` — **0**.

Само по себе проглатывание в UI-коде оправдано (нельзя ронять лончер из-за одного OEM-вызова). Проблема в том, что проглатывается **всё**, включая места, где ошибка означает потерю данных:

```java
// DesktopModel.parseLayoutJson — при любой ошибке валит ВСЮ раскладку, включая уже разобранные страницы
} catch (Throwable ignored) {
    dock.clear();
    pages.clear();
    return false;
}
```

```java
// AppRepository.loadIconTwoLevel — молча вернёт null, иконка останется пустой без следа
} catch (Throwable ignored) {
    // Защита от гонки NameNotFoundException ...
}
```

**Рекомендации:**
1. Ввести минимальный логгер (`DoxaizLog.e(tag, msg, tr)`) с записью в ограниченный ring-буфер (256 записей) в памяти + чтение из «Настройки → Диагностика» (экран уже есть: `MainActivity:7440+`, раздел сети). Это даст пользователю возможность прислать лог, не добавляя `INTERNET`.
2. Заменить `catch (Throwable ignored)` на `catch (Throwable t) { DoxaizLog.w(TAG, t); }` в: `DesktopModel.save/parseLayoutJson`, `BackupHelper.importBackupJson`, `IconDiskCache.*`, `AppRepository.*`, `Prefs.*` (запись), `LayoutImporter.tryImportFromSystemLauncher`.
3. Оставить полностью немыми только заведомо косметические dismiss-гонки (`Dialog.dismiss`, `removeView`).

---

### F-08 (P3). Проверка доступа к уведомлениям по подстроке

```java
// DoxaizNotificationService.java:305
String flat = Settings.Secure.getString(cr, "enabled_notification_listeners");  // ":pkg/.Cls:pkg2/.Cls"
return flat != null && flat.contains(context.getPackageName());
```

Если в системе есть слушатель с пакетом, содержащим наш как подстроку (`com.doxaiz.launcher.pro`, форк с суффиксом), проверка даст `true`, хотя наш компонент не включён → UI покажет «доступ есть», `ensureBoundIfPermitted()` будет циклически звать `requestRebind` и дёргать `setComponentEnabledSetting` каждые 20 с (`:279–303`) без результата.

**Исправление:**

```java
static boolean isPermissionGranted(Context ctx) {
    try {
        String flat = Settings.Secure.getString(ctx.getContentResolver(),
                "enabled_notification_listeners");
        if (flat == null) return false;
        ComponentName me = new ComponentName(ctx, DoxaizNotificationService.class);
        for (String part : flat.split(":")) {
            ComponentName cn = ComponentName.unflattenFromString(part);
            if (cn != null && cn.equals(me)) return true;
        }
    } catch (Throwable t) { /* log */ }
    return false;
}
```

(Без `equals`-проверки класса достаточно сравнить `cn.getPackageName().equals(ctx.getPackageName())`.)

---

### F-09 (P3). Версия и конфигурация заданы трижды

| Место | Что задаёт |
|---|---|
| `AndroidManifest.xml:3` | `package="com.doxaiz.launcher"` |
| `AndroidManifest.xml:4–5` | `versionCode=38`, `versionName="5.5-test"` |
| `AndroidManifest.xml:7–9` | `minSdkVersion=26`, `targetSdkVersion=34` |
| `app/build.gradle:10–14` | `applicationId`, `minSdk`, `targetSdk`, `versionCode 38`, `versionName "5.5-test"` |
| `build.sh:37–40` | `--min-sdk-version 26 --target-sdk-version 34 --version-code 38 --version-name "5.5-test"` |

При AGP 8 атрибут `package` в манифесте **игнорируется** (namespace берётся из `build.gradle`, для app-модуля — предупреждение, для library — ошибка), `<uses-sdk>` и `versionCode/versionName` из манифеста перекрываются Gradle. Итог: три независимых источника истины, которые уже сейчас совпадают только вручную.

**Исправление:**
* `versionCode`/`versionName` и `<uses-sdk>` из манифеста можно удалить только если `build.sh` продолжает передавать `--version-code`/`--version-name`/`--min-sdk-version`/`--target-sdk-version` в `aapt2 link` (он передаёт, `build.sh:37–40`), а Gradle берёт их из `build.gradle`.
* **`package="com.doxaiz.launcher"` удалять нельзя без правки `build.sh`.** AGP 8 игнорирует этот атрибут (берёт `namespace`), но `aapt2 link` в `build.sh:32–42` не получает namespace ни из какого другого места и без `package` перестанет собирать APK. Если хотите убрать атрибут — добавьте в `build.sh` `--rename-manifest-package com.doxaiz.launcher` и проверьте, что `aapt2 link` его принимает в вашей версии Build Tools.

Итог: убираем дубли `versionCode`/`versionName`/`<uses-sdk>` из манифеста, оставляем `package` до тех пор, пока `build.sh` остаётся рабочим путём сборки; в `build.sh` заменяем хардкод на вычитку из `app/build.gradle`:

```bash
VERSION_CODE=$(sed -n 's/.*versionCode[[:space:]]\+\([0-9]\+\).*/\1/p' app/build.gradle | head -1)
VERSION_NAME=$(sed -n 's/.*versionName[[:space:]]\+"\(.*\)".*/\1/p' app/build.gradle | head -1)
```

---

### F-10 (P3). `build.sh`: путь к Build Tools и проверка подписи

```bash
6:  BUILD_TOOLS="${SDK_DIR}/build-tools/android-14"
...
86: "${BUILD_TOOLS}/apksigner" verify --min-sdk-version 21 --verbose "${OUT_APK}"
```

В Android SDK каталоги Build Tools называются по версии (`34.0.0`, `35.0.0`), каталога `android-14` нет (это схема именования *платформ*: `platforms/android-34`, и исторических `build-tools/android-4.4`). Скрипт упадёт на самой первой команде `aapt2 compile`, если пользователь не создал такой каталог руками. `README.md` при этом отправляет читателя именно к «Build Tools 34».

Также: `--min-sdk-version 21` при `minSdk 26` — проверка подписи проходит по заниженному минимуму (v1-подпись не обязательна); `--v1-signing-enabled true` (`:79`) для `minSdk 26` не нужен (достаточно v2/v3), но и не вреден — только увеличивает APK.

**Исправление:**

```bash
BUILD_TOOLS="${SDK_DIR}/build-tools/${BUILD_TOOLS_VERSION:-34.0.0}"
...
"${BUILD_TOOLS}/apksigner" verify --min-sdk-version 26 --verbose "${OUT_APK}"
```

---

### F-11 (P3). Динамические ресиверы на Android ≤ 12 неявно экспортированы

```java
// MainActivity.java:586–606
if (Build.VERSION.SDK_INT >= 33) registerReceiver(batteryReceiver, bf, Context.RECEIVER_NOT_EXPORTED);
else                            registerReceiver(batteryReceiver, bf);
...
// DoxaizLockService.java:133–140 — то же для ACTION_SCREEN_OFF
```

`RECEIVER_NOT_EXPORTED` появился в API 33. На Android 8–12 такой вызов регистрирует **экспортированный** ресивер: любое приложение может отправить `ACTION_USER_PRESENT`, `RINGER_MODE_CHANGED_ACTION`, `ACTION_SCREEN_OFF` с произвольными extras. Последствия ограничены косметикой (лишний «пульс» Dynamic Bar, ложное скрытие/показ оверлея ОЗУ, ложное «зарядка подключена» из подделанных extras), данные не утекают, но поведение подделывается.

**Исправление (по возрастанию строгости):**
1. В `onReceive` валидировать отправителя нельзя (system broadcast без `PendingIntent`), поэтому:
2. Проверять `intent.getAction()` + наличие ожидаемых extras (`EXTRA_LEVEL`, `EXTRA_SCALE`) — уже частично есть;
3. Для чувствительных реакций дополнительно сверять `BatteryManager`-снимок через `registerReceiver(null, ...)` (sticky) вместо доверия extras;
4. Для `ACTION_USER_PRESENT` проверять `KeyguardManager.isKeyguardLocked()` == `false` (модуль `BiometricHelper` уже работает с `KeyguardManager`).

Severity держим P3: подделка даёт только визуальный эффект.

---

### F-12 (P3). `userPresentReceiver` живёт дольше Activity

```java
// onResume (598–608)
if (!userPresentReceiverRegistered) { registerReceiver(userPresentReceiver, uf, ...); userPresentReceiverRegistered = true; }

// onPause (720–731) — снимается ТОЛЬКО batteryReceiver
if (batteryReceiverRegistered) { unregisterReceiver(batteryReceiver); batteryReceiverRegistered = false; }

// onDestroy (801–804) — и только здесь userPresentReceiver
if (userPresentReceiverRegistered) { unregisterReceiver(userPresentReceiver); ... }
```

Ресивер — нестатический inner-класс, держит `MainActivity`. Пока Activity в `onPause` (например, пользователь ушёл в другое приложение), система держит ссылку на неё через `ActivityThread`-таблицу ресиверов: Activity не собирается GC, `onDestroy` может не прийти вовсе (процесс убит) — ресивер снимается вместе с процессом, так что утечки «навсегда» нет, но удержание полноценной Activity (и всех её View) на паузе — реальные мегабайты.

**Исправление:** перенести регистрацию/снятие в `onStart`/`onStop` (или `onResume`/`onPause`), либо использовать `LifecycleReceiver`. Учесть, что Dynamic Bar «пульс при разблокировке» нужен и на паузе — тогда регистрировать в `DoxaizLockService`/Application-скоупе, а не в Activity.

---

### F-13 (P3). «Авто-лечение сети» может быть тихим no-op

```java
// NetworkQualityHelper.java:277–291
public boolean triggerSystemReprobe(String reason) {
    if (cm == null) return false;
    try {
        Network net = cm.getActiveNetwork();
        if (net == null) return false;
        cm.reportNetworkConnectivity(net, false);       // ← 284
        Status st = inspect();
        recordHealEvent(st.transportName, reason);
        return true;
    } catch (Throwable ignored) { return false; }
}
```

`reportNetworkConnectivity` — «подсказка» системе; на части прошивок (особенно с приватными политиками ConnectivityService) вызов для сторонних приложений ограничен и бросает `SecurityException`, который здесь глушится. Тогда:
* переключатель «Авто-улучшение сети» выглядит включённым, журнал в настройках пуст, пользователь считает, что функция работает;
* либо, наоборот, `recordHealEvent` пишется, хотя реального эффекта нет (`healCount` растёт).

**Проверка:** на реальном устройстве (Android 12–14) вызвать `triggerSystemReprobe("тест")` из настроек и посмотреть, меняется ли `validated`; отдельно — есть ли `SecurityException` (для этого нужен логгер из F-07).

**Исправление:** при `false`/исключении — показывать в настройках «не поддерживается на этом устройстве» вместо тишины; в тексте функции не обещать переключение Wi-Fi↔LTE (система решает сама).

---

### F-14 (P3). `LayoutImporter.clampCol` занижает до 4 колонок

```java
// LayoutImporter.java:429–434
private static int clampCol(int cellX, int cols) {
    int c = Math.max(4, cols);          // ← нижняя граница 4, а не cols
    if (cellX < 0) return 0;
    if (cellX >= c) return c - 1;
    return cellX;
}
```

Сегодня это недостижимо: `effectiveCols = detectGridColumns(maxDesktopCellX, initialCols)` (`:272`, `:400–403`) возвращает 5 при `maxDesktopCellX >= 4`, иначе 4/5. То есть при `cols == 4` ни одна строка не имеет `cellX >= 4`. Но если появится раскладка с 3 колонками (или тестовая подмена `prefs.setColumns(3)`), `cellX = 3` пройдёт как «валидный», хотя `cols - 1 = 2` → иконка уедет за пределы сетки и будет обрезана `FreeGridPageView.onLayout` (`:147–149`).

**Исправление:** `int c = Math.max(1, cols);` (и `MIN_COLS`-константа вместо магической 4).

---

### F-15 (P3). Сериализация раскладки на UI-потоке

```java
// DesktopModel.save()
JSONObject root = new JSONObject();
for (List<DesktopItem> page : pages) { ... root.put(...) }      // 160–197
if (prefs != null) prefs.setDesktopJson(json);                  // SharedPreferences.apply() — ок
scheduleGuardWrite(json);                                       // 286–300 — фон, ок
```

`save()` синхронно строит JSON на вызывающем потоке; вызывается 32 раза внутри `DesktopModel` (в том числе из drag&drop, `addAppToPage`, `normalizeAllPages`) — то есть **на UI-потоке** при каждом перемещении иконки. При 8 страницах × 30 элементов это ~240 `JSONObject.put` + строковая сборка; на слабых устройствах — рывок при drop.

**Исправление:** вынести сериализацию в `GUARD_WRITER`/отдельный executor с дебаунсом (механизм `pendingGuardJson` уже есть — переиспользовать его для основного сохранения), а в `prefs` писать результат уже из фонового потока (`apply()` потокобезопасен).

Попутно: `Prefs.getCustomLabels()` (`:362–370`) на каждый вызов делает `sp.getAll()` — полное копирование всего файла настроек (≈200 ключей) ради поиска префикса `rename_`. Вызывается из `AppRepository.reloadNow` (`:310`) на каждое событие пакетов, т.е. несколько раз в минуту при установках. Дешёвое исправление — отдельный `KEY_RENAMES_JSON`, как уже сделано для `enabled_notification_listeners`-подобных структур; либо кэш под `prefsCacheLock` (паттерн уже применён для `hiddenApps`).

---

### F-16 (P3). Дисковый кэш иконок: сериализация записи

```java
// IconDiskCache.java:116
public synchronized void save(String appKey, long versionStamp, Bitmap bmp) { ... }
...
+ "_" + Thread.currentThread().getId() + ".tmp");   // :129
```

`save()` синхронизирован по экземпляру, а `AppRepository` держит **один** экземпляр на пул из 2–4 потоков ввода-вывода (`AppRepository:53–56`) → при первой прокрутке меню все потоки выстраиваются в очередь на `compress(PNG/WEBP)` + `write`; параллелизм пула теряется.

Плюс: `Thread.getId()` помечен `@Deprecated` в Java 19 (в lint-отчёте это предупреждение), а уникальность tmp-имени уже обеспечена штампом версии и локом.

**Исправление:** убрать `synchronized` с `save()` (внутри уже есть уникальный tmp + атомарный `renameTo`), либо ограничить критическую секцию только `renameTo`; заменить `getId()` на `Thread.currentThread().getName()`/`hashCode()`.

---

### F-17 (P3). Панель ОЗУ опрашивает систему каждую секунду

```java
// DoxaizLockService.java:62–73
public void run() {
    if (!overlayAttached) return;
    ...
    updateOverlayNumbers();            // :70
    handler.postDelayed(this, 1000L);
}
// :715–718
MemoryHelper.Snapshot snap = MemoryHelper.read(this);   // MemoryInfo + StatFs + 5 форматированных строк
BatteryInfoHelper.Snapshot bat = BatteryInfoHelper.read(this);  // registerReceiver(null, sticky) + BatteryManager
```

Пока открыт экран Недавних, каждую секунду: `ActivityManager.getMemoryInfo`, `StatFs` по `/data`, sticky-`registerReceiver` для батареи, `getIntProperty` — и всё это на главном потоке сервиса (тот же процесс, что и лончер). Аллокации небольшие, но это 3–4 системных IPC в секунду без нужды.

**Исправление:** обновлять раз в 2–3 с и только при `isForegroundStillRecents()`; кэшировать `BatteryInfoHelper` через `ACTION_BATTERY_CHANGED`-ресивер (он уже зарегистрирован в `MainActivity`), а не запрашивать sticky каждый тик.

---

### F-18 (P3). Тесты не подключены и частично устарели

* `tests/*.java` — обычные `main`-классы в пакете `com.doxaiz.launcher`, ни `app/build.gradle`, ни отдельного модуля их не собирают. `README.md` честно говорит «JVM-проверки», но запуск требует ручной сборки classpath (см. §7).
* `tests/V52Tests.java:6` ожидает `sanitizeVisualStyle(2)==2` и `sanitizeVisualStyle(3)==0`, тогда как `Prefs.sanitizeVisualStyle` (`Prefs.java:1049–1051`) схлопывает всё в `STYLE_CLASSIC_DARK/LIGHT` → тест падает на первом кейсе. Это дефект теста (продукт ведёт себя согласованно с новым дизайном «две темы»), но падающий тест в репозитории хуже отсутствующего.
* `tests/Audit54Tests.java` требует `org.json`, которого нет в JVM-пути → в CI нужен `org.json:json` как *testImplementation*.
* Актуальные прогоны: `AUDIT55_CALCULATION_TESTS=6012`, `SIMPLE_THEME_TESTS=14` — проходят.

**Исправление:** добавить в `app/build.gradle`:

```groovy
testImplementation 'junit:junit:4.13.2'
testImplementation 'org.json:json:20240303'
```

перевести `tests/*.java` в `app/src/test/java` с `@Test`, обновить ожидания `V52Tests`, включить `./gradlew test` в `build.sh`/CI.

---

### F-19 (P4). Мёртвый код и неиспользуемые импорты

Из persisted-lint (20 предупреждений) — то, что стоит удалить:

| Файл:строка | Что |
|---|---|
| `MainActivity.java:6–7` | неиспользуемые импорты `android.content.ClipData`, `ClipboardManager` |
| `MainActivity.java:64, 66` | неиспользуемые `BufferedReader`, `InputStreamReader` |
| `MainActivity.java:102` | поле `shadeOpen` — только пишется (`:4991`, `:5034`), никогда не читается |
| `MainActivity.java:128` | поле `activityResumed` — только пишется (`:572`, `:710`) |
| `MainActivity.java:9322` | метод `openPackageAppInfo(String)` не вызывается |
| `Prefs.java:92, 104` | ключи `KEY_SMOOTH_ANIMATIONS`, `KEY_SHOW_RECENTS_RAM` — только пишутся |
| `AnimeStyleDrawable.java:196`, `AppRepository.java:388`, `MainActivity.java:489`, `VectorGlyphs.java:109` | лишние `@SuppressWarnings("deprecation")` (ECJ подтверждает: «Unnecessary @SuppressWarnings») |
| `QuickShadeHelper.java:165` | `new Locale("ru","RU")` → `Locale.forLanguageTag("ru-RU")` |
| `CustomSection.java:156`, `DesktopPagerView.java:157` | `else` после `return` (`unnecessaryElse`) — свернуть |
| `IconDiskCache.java:129` | `Thread.getId()` (см. F-16) |
| `AnimeBackdropView.java:82`, `AnimeParticlesView.java:104` | `fieldHiding`: параметры `applyConfig(...)` называются как поля (`wallpaperMode`, `styleMode`, `dimLevel`) и перекрывают их — читатель видит `this.wallpaperMode`, но легко ошибиться при правке |

Отдельно: `DesktopPagerView.java:92–130` (`computeStyleScale`/`computeStyleAlpha`/`computeStyleTranslationX`) — методы не вызываются ниоткуда (`applyPageTransitions()` использует другие функции), это мёртвый код стилей переходов (см. F-04).

Плюс отдельно: `MainActivity.setupBackHandler()` (`:478–489`) регистрирует `OnBackInvokedCallback` в `onCreate`, а legacy `onBackPressed()` (`:490–492`) остаётся — на API 33+ он не вызывается никогда (это нормально), но обе точки входа вызывают `handleBackAction()`, поэтому при будущем отказе от `enableOnBackInvokedCallback` легко получить двойной вызов. Комментарий в коде, что путь один, снял бы вопрос.

---

### F-20 (P4). `minifyEnabled false` в release

```groovy
buildTypes { release { minifyEnabled false } }
```

Без R8 APK содержит все ~29 тыс. строк без обфускации и без удаления неиспользуемого. Для «zero-dependency» проекта экономия скромная (сотни КБ), но включение R8 даёт: удаление мёртвого кода (`VectorGlyphs`-пути, `computeStyle*` из F-04), `-keep`-контроль для `AccessibilityService`/`NotificationListenerService` (они не должны быть переименованы — их находит система по `android:name`, так что достаточно манифеста, но `keep` лучше зафиксировать), и уменьшение dex.

**Исправление:**

```groovy
buildTypes {
    release {
        minifyEnabled true
        shrinkResources true
        proguardFiles getDefaultProguardFile('proguard-android-optimize.txt'), 'proguard-rules.pro'
    }
}
```

---

## 5. Что проверено и признано корректным (не переделывать)

Это важная часть: при аудите часто «чинят» то, что уже сделано правильно.

**Безопасность / приватность**
* `android:allowBackup="false"`, `fullBackupContent="false"`, `usesCleartextTraffic="false"`, `INTERNET` **не запрашивается** — лончер физически не может отправить данные наружу; замер скорости живёт в отдельном приложении Net Optimizer (§29.5).
* Единственный экспортированный компонент — `MainActivity` с `HOME`/`LAUNCHER` (`:46–67`), как и требуется.
* Обе службы закрыты системными `BIND_*`-разрешениями (`:74`, `:88`).
* OTP-коды копируются с `ClipDescription.EXTRA_IS_SENSITIVE` на API 33+ (`QuickShadeHelper.java:1653–1668`, `HeadsUpBannerHelper.java:508–520`).
* Нет `WebView`, `Cipher`/`KeyStore`, `Runtime.exec`, `ProcessBuilder`, `setAccessible`, `MODE_WORLD_READABLE/WRITABLE`, `System.gc`, `printStackTrace`.
* Нет статических `Activity`/`Context`/`View`-полей: `DoxaizLockService.instance` и `DoxaizNotificationService.instance` — `volatile` и обнуляются в `cleanup()`/`onDestroy()` (`DoxaizLockService.java:801`, `DoxaizNotificationService.java:615`), плюс проверки `instance == this` перед использованием.
* **Все** записи `Settings.System` защищены `Settings.System.canWrite(...)` с fallback на `ACTION_MANAGE_WRITE_SETTINGS` (`QuickShadeHelper.java:4643, 4843, 4902, 4979`; `MainActivity.java:7836, 7889`); DND — `isNotificationPolicyAccessGranted` (`:4800, 4824, 6197, 6207`). Путей к `SecurityException`-крашу не найдено.
* `TYPE_ACCESSIBILITY_OVERLAY` + `FLAG_NOT_FOCUSABLE` (`DoxaizLockService.java:343–345`) — корректно, без `SYSTEM_ALERT_WINDOW`.

**Lifecycle / потоки**
* `QuickShadeHelper.dismiss()` (`:416–431`) снимает временное состояние после снимка `dlg` и глушит гонки dismiss; `stopShadeLiveMonitors()` (`:680–695`) снимает `CameraManager.TorchCallback` и callbacks хендлера.
* `DynamicBarHelper.destroy()` (`:391–397`) и `AppRepository.destroy()` (`:280–293`) полностью освобождают хендлеры, колбэки `LauncherApps`, executor'ы, кэши.
* `DoxaizNotificationService.onListenerConnected/Disconnected` (`:591–611`) корректно сбрасывают `connected`/`instance`; `getBadgeStateHash()` не даёт пересобирать стол на тиках прогресса.
* `DesktopPagerView.onDetachedFromWindow()` (`:585–588`) снимает `pendingSnapRunnable`, `VelocityTracker` рециклится (`:579`).
* `AnimeParticlesView` — pause по `powerSave`/`ANIMATOR_DURATION_SCALE` (`:129–139`), **0 аллокаций в `onDraw`** (массивы `float[]`, `Path` переиспользуются), ресивер регистрируется `RECEIVER_NOT_EXPORTED` и снимается в `onDetachedFromWindow` (`:229–246`).
* `MainActivity.onTrimMemory` (`:639–650`) осознанно не сбрасывает кэш на `TRIM_MEMORY_UI_HIDDEN`, а только на `>= TRIM_MEMORY_BACKGROUND` — правильно.
* `AppRepository.reloadNow` защищён `reloadSeq` (устаревшие reload не перетирают свежие), карты подменяются атомарно (`:300–430`), `safeExecuteIcon` уважает переиспользование `ImageView` через `tag` (`:487–506`).

**Память/диск**
* `AnimeBackdropView.ensureBitmapLoaded` (`:140–176`): декод в отдельном потоке, `RGB_565`, `inSampleSize`, `loadGen`-поколение против гонок, recycle устаревших.
* `IconDiskCache`: лимиты 450 файлов / 512 КБ на файл, `isSafeIconDimensions` (≤ 1024×1024, ≤ 1 Мп, `:229–232`) защищает от декомпрессионных бомб (проверка идёт по `inJustDecodeBounds` **до** полного декода, `:98–105`), tmp+`renameTo`, чистка legacy-каталога (`:67–81`), повторная обрезка кэша при переполнении (`:152–155`).
* `DesktopModel`: двойное хранение (SharedPreferences + атомарный файл-страж с `fd.sync()` и `renameTo`, `:301–320`), восстановление при повреждённом JSON (`:73–95`).
* `BackupHelper`: лимиты `MAX_BACKUP_BYTES=512 КБ`, `MAX_LIST_ENTRIES=500`, `MAX_LABEL_LEN=64`, санитизация CSV тайлов, проверка `length` до парсинга, чтение файла с обрывом по лимиту (`MainActivity.java:9570–9600`).
* `VectorGlyphs`: `LruCache` 3 МБ с `sizeOf` по `getAllocationByteCount()`; `IconHelper` держит маску squircle по одному размеру и не рециклит её при очистке (правильно — маску читают другие потоки).
* `DoxaizNotificationService`: `avatarCache` 24, `pictureCache` 8, `MAX_NOTIFICATIONS=40`, `MAX_HISTORY=100`, обрезка строк (90/260 симв.), `SecurityException` при отзыве доступа сбрасывает состояние (`:938–944`).

**Логика**
* `dropItemOnCell` (`DesktopModel.java:606–678`) — все ветки валидируют индексы до `pages.get`, дубликат приложения не создаёт папку из одной иконки, `target == dragged` проверяется.
* `normalizeAllPages` (`:479–556`) не теряет иконки: переполнение уносится на следующую страницу, при достижении `MAX_PAGES` — раскладывается по свободным ячейкам, в крайнем случае сохраняется в списке (без удаления).
* `adjustHomePageAfterRemoval` (`:796–802`), `pruneTrailingEmptyPage` (`:784–794`) — корректная арифметика индексов.
* `MemoryHelper.isSafeToTrimPackage` (`:241–263`) не убивает свой пакет, закреплённые, SystemUI, телефон, providers, Bluetooth, часы, GMS, системный лончер и клавиатуры; `clampFreeToTotal` защищает от zRAM-аномалий.
* `DoxaizLockService.tryClickSystemClearAll` (`:425–468`) — «опасное» действие, но с тройной проверкой: доверенный пакет Недавних, явное свидетельство класса (`hasExplicitRecentsClass`), подтверждение фокуса (`isForegroundStillRecents`), лимит глубины 12 и 180 узлов.
* Все `desktop.save()`-пути идут через атомарную запись; `Prefs` кэширует `hiddenApps`/`usage`/`sections` под локами и возвращает копии (нет алиасинга наружу).
* `NotificationTools` извлекает OTP только из ограниченного окна вокруг ключевых слов и не «выдумывает» коды из длинных чисел.

---

## 6. Результат lint-прогона

**До правок** (дословно из ECJ, `-warn:+unusedLocal,+unusedPrivate,+unusedImport,+unnecessaryElse,+fieldHiding,+localHiding,+maskedCatchBlocks,+deadCode,+hiding`) — 20 предупреждений, 0 ошибок:

| # | Файл:строка | Предупреждение | Что сделано |
|---|---|---|---|
| 1–3 | `AnimeBackdropView.java:82` | `fieldHiding` ×3: параметры `wallpaperMode`, `styleMode`, `dimLevel` перекрывают одноимённые поля | ✅ параметры переименованы (`newWallpaperMode`, `newStyleMode`, `newDimLevel`) |
| 4 | `AnimeParticlesView.java:104` | `fieldHiding`: параметр `styleMode` перекрывает поле | ✅ `newStyleMode` |
| 5 | `AnimeStyleDrawable.java:196` | лишний `@SuppressWarnings("deprecation")` | ✅ убран |
| 6 | `AppRepository.java:388` | `new Locale("ru","RU")` устарел | ✅ `Locale.forLanguageTag("ru-RU")` |
| 7 | `CustomSection.java:156` | `unnecessaryElse` (`else` после `return`) | ✅ ранний возврат |
| 8 | `DesktopPagerView.java:157` | `unnecessaryElse` | ✅ ранний возврат |
| 9 | `IconDiskCache.java:129` | `Thread.getId()` устарел (Java 19) | ✅ заменён на счётчик (см. F-16) |
| 10 | `MainActivity.java:6` | неиспользуемый импорт `android.content.ClipData` | ✅ удалён |
| 11 | `MainActivity.java:7` | неиспользуемый импорт `android.content.ClipboardManager` | ✅ удалён |
| 12 | `MainActivity.java:64` | неиспользуемый импорт `java.io.BufferedReader` | ✅ удалён |
| 13 | `MainActivity.java:66` | неиспользуемый импорт `java.io.InputStreamReader` | ✅ удалён |
| 14 | `MainActivity.java:102` | поле `shadeOpen` не читается (только пишется) | ✅ удалено вместе с двумя записями |
| 15 | `MainActivity.java:128` | поле `activityResumed` не читается (только пишется) | ✅ удалено вместе с двумя записями |
| 16 | `MainActivity.java:489` | лишний `@SuppressWarnings("deprecation")` у `onBackPressed` | ✅ убран |
| 17 | `MainActivity.java:9322` | метод `openPackageAppInfo(String)` не вызывается | ✅ удалён |
| 18 | `Prefs.java:104` | константа `KEY_SHOW_RECENTS_RAM` не используется | ✅ удалена вместе с F-04 |
| 19 | `QuickShadeHelper.java:165` | `new Locale("ru","RU")` устарел | ✅ `Locale.forLanguageTag("ru-RU")` |
| 20 | `VectorGlyphs.java:109` | лишний `@SuppressWarnings("deprecation")` | ✅ убран |

**После правок** — тот же прогон, тот же classpath, те же 36 файлов:

```
0 проблем: 0 ошибок, 0 предупреждений
```

Дополнительно проверено, что предупреждения не «спрятаны»: компиляция с `-warn:+all`
и `-err:+unusedPrivateMember` даёт только информационные сообщения ECJ о подавленных
категориях (`@SuppressWarnings("unchecked")` в `Prefs`), ошибок нет.

Замечания:
* `Prefs.KEY_SMOOTH_ANIMATIONS` больше не «мёртвый ключ»: геттер читает значение, сеттер его пишет (F-04).
* `catch (Throwable ignored)` — 247 штук — lint не считает предупреждением, разобрано в F-07 и оставлено открытым.

---

## 7. План исправлений по приоритетам

> Пункты ниже — исходный план. Фактически выполнено 15 находок полностью и 3 частично;
> подробности и остаток работ — в §10.

**Сразу (полчаса, снимает блокеры):**
1. F-01 — `pluginManagement`/`dependencyResolutionManagement` + wrapper. Без этого репозиторий не собирается по README.
2. F-02 — `android:exported="true"` для `DoxaizLockService` (и проверка на устройстве).
3. F-10 — `build.sh`: `build-tools/34.0.0`, `--min-sdk-version 26`.
4. F-19 — удалить мёртвый код (13 правок из §6), заодно −ёмкость APK и меньше шума при чтении.

**Далее (день, целостность данных и приватность):**
5. F-03 — транзакционный импорт (план → `Editor.commit()` → применение приватной части).
6. F-06 — приватные поля бэкапа под отдельный флаг+биометрию.
7. F-04 — решить судьбу «замороженных» настроек: удалить или вернуть (сейчас двойное дно).
8. F-08, F-11, F-12 — точечные правки безопасности/жизненного цикла.

**Затем (дни, производительность и наблюдаемость):**
9. F-05 — разделить `rebuildDesktop()` на структурную/инкрементальную; убрать пересборку из `launchAndReturnHome`.
10. F-07 — минимальный ring-buffer логгер + экран диагностики (без `INTERNET`).
11. F-15, F-16, F-17 — фон/кэш/частота опроса.
12. F-18 — тесты в Gradle, починить `V52Tests`, `org.json` в тестовом classpath.
13. F-13, F-14, F-20 — по возможности.

---

## 8. Как воспроизвести проверки из этого отчёта

**Компиляция без Gradle (как делалось здесь):**

```bash
JAVA=/path/to/jre/bin/java
$JAVA -jar ecj.jar -18 -nowarn -proceedOnError -encoding UTF-8 \
      -cp android-stripped.jar -d /tmp/out/main \
      $(find app/src/main/java -name "*.java") /tmp/gen/R.java
```

**Lint:**

```bash
$JAVA -jar ecj.jar -18 -proceedOnError -encoding UTF-8 \
  -cp android-stripped.jar -d /tmp/out/main \
  -warn:+unusedLocal,+unusedPrivate,+unusedImport,+unnecessaryElse,+fieldHiding,+localHiding,+maskedCatchBlocks,+deadCode,+hiding \
  $(find app/src/main/java -name "*.java") /tmp/gen/R.java
```

**Тесты (нужен `org.json` в classpath для `Audit54Tests`):**

```bash
$JAVA -cp /tmp/out/main:/tmp/out/test:json.jar com.doxaiz.launcher.Audit55Tests
$JAVA -cp /tmp/out/main:/tmp/out/test:json.jar com.doxaiz.launcher.SimpleThemeTest
```

**На устройстве (минимум для приёмки):**

```bash
# 1. Службы реально подключаются
adb shell dumpsys accessibility | grep -A3 doxaiz
adb shell settings get secure enabled_notification_listeners

# 2. Нет кадровых провалов при возврате из приложения
adb shell dumpsys gfxinfo com.doxaiz.launcher framestats | head -40

# 3. Память лончера через 10 минут обычного использования
adb shell dumpsys meminfo com.doxaiz.launcher | grep -E "TOTAL|Views|Activities"

# 4. Импорт бэкапа с усечённым/битым JSON не оставляет полу-состояние
```

**Тесты после правок (без Gradle, как прогонялось здесь):**

```bash
$JAVA -cp /tmp/out/final:/tmp/out/test:/tmp/tools/android-stripped.jar \
      com.doxaiz.launcher.V52Tests        # V52 TESTS PASSED: 28
$JAVA -cp /tmp/out/final:/tmp/out/test:/tmp/tools/android-stripped.jar \
      com.doxaiz.launcher.Audit55Tests    # AUDIT55_CALCULATION_TESTS=6012
$JAVA -cp /tmp/out/final:/tmp/out/test:/tmp/tools/android-stripped.jar \
      com.doxaiz.launcher.SimpleThemeTest # SIMPLE_THEME_TESTS=14
```

**Через Gradle (появилось после F-18):**

```bash
./gradlew test                 # JUnit-обёртка над тремя наборами
./gradlew assembleRelease      # R8 включён по умолчанию (F-20)
./gradlew assembleRelease -PnoMinify   # отладочная сборка без сжатия
```

---

## 9. Итог

**После правок (§10)** сборка разблокирована (F-01, F-09, F-10), данные импорта защищены
от полу-состояния (F-03), «настройки-обманки» удалены (F-04), ресиверы и жизненный цикл
приведены в порядок (F-11, F-12), лишняя нагрузка на системные IPC снижена (F-16, F-17),
тесты реально запускаются (F-18). Остаются две крупные темы — приватность экспорта бэкапа
(F-06) и диагностируемость 247 проглатываемых исключений (F-07) — и разделение
`rebuildDesktop()` (F-05).

### Оценка исходного состояния

Кодовая база заметно аккуратнее типичного «самописного лончера»: нет зависимостей, нет сетевых прав, нет статических контекстов, все опасные системные вызовы закрыты проверками прав, кэши ограничены, файловые записи атомарны, а скрытие/импорт приватных данных уже прикрыто биометрией. Основные проблемы — не в «дырах безопасности», а в **(1)** сборке, которая не резолвит AGP, **(2)** несовпадении манифеста с официальным контрактом accessibility-службы, **(3)** нетранзакционном импорте бэкапа, **(4)** семействе «настроек-обманок» и **(5)** полной пересборке рабочего стола на горячем пути. Первые четыре — правки на часы, пятая — самая дорогая и самая заметная для пользователя.
---

## 10. Журнал внесённых правок (2026-11-18)

Все правки — в этой же ветке, без сторонних зависимостей, Java 8, minSdk 26 / targetSdk 34.
После каждой правки выполнялась полная компиляция ECJ; итоговое состояние — 0 ошибок, 0 предупреждений,
тесты `V52Tests` (28), `Audit55Tests` (6012), `SimpleThemeTest` (14) проходят.

### F-01 (P1). Сборка без `pluginManagement`

`settings.gradle` переписан: `pluginManagement { google(); mavenCentral(); gradlePluginPortal() }`,
`dependencyResolutionManagement` с `FAIL_ON_PROJECT_REPOS`, `rootProject.name`, `include ':app'`.
AGP 8.2.2 публикуется только в Google Maven — без этого блока репозиторий не синхронизировался.

### F-02 (P2). `exported` у accessibility-службы

`DoxaizLockService` → `android:exported="true"` (официальный контракт accessibility-службы),
доступ по-прежнему ограничен `BIND_ACCESSIBILITY_SERVICE`. Требует подтверждения на устройстве.

### F-03 (P2). Транзакционный импорт бэкапа

`BackupHelper.importBackupJson` теперь:

1. валидирует структуру до любых изменений (`validateDesktopJson`);
2. снимает **полный снимок** `SharedPreferences` — `Prefs.snapshotForRollback()`
   (ключи + копии `Set<String>`, чтобы не поймать алиасинг);
3. применяет настройки, скрытые приложения, подписи, свайпы, закрепления, категории;
4. при **любом** исключении вызывает `Prefs.restoreFromRollback()` — одна атомарная
   запись `clear()` + восстановление всех ключей, затем `DesktopModel.load()` с диска;
5. только после успеха делает `desktop.load()`, `desktop.save()` и `invalidateCachesAfterImport()`.

Дополнительно `desktop.load()` убран из середины импорта (раньше раскладка подменялась
до разбора остальных секций), а число страниц считается напрямую из JSON.
`setCustomSectionsRawJsonForImport` / `setHiddenStdCatsRawForImport` пишут в хранилище,
не трогая кэши чтения, — иначе откат оставил бы в памяти значения неудавшегося импорта.
Добавлен `BackupHelper.looksLikeValidBackup(raw)` — дешёвая проверка файла до снятия снимка.

### F-04 (P2). «Замороженные» настройки

* `Prefs.isSmoothAnimationsEnabled()` читает `smoothAnimations`, сеттер пишет аргумент (было: всегда `true`).
* Удалены `setHomeLayoutMode`, `setShowRecentsRam`, `setShowRecentsCleanBtn`,
  `KEY_HOME_LAYOUT_MODE`, `KEY_SHOW_RECENTS_RAM`, `HOME_MODE_CLASSIC_PAGES`,
  `PAGE_TRANS_*`, `get/setPageTransitionStyle` — вместе с мёртвым 41-строчным блоком
  `computeStyle*` в `DesktopPagerView` и вызовами из `MainActivity`.
* `DesktopPagerView.applyPageTransitions()` теперь при выключенных анимациях сразу делает
  `resetChildTransforms()`.
* Из экспорта бэкапа убраны 4 несуществующие настройки; `smoothAnimations` оставлен (теперь работает).

### F-05 (P2, частично). Пересборка рабочего стола

Пересборка после запуска приложения уже была под условием `wasNew` — подтверждено чтением.
В рамках правок: `refreshBadgesInPlace()` как точечный путь обновления бейджей не изменялся
(он и так не пересоздаёт страницы), но 47 вызовов `rebuildDesktop()` остаются.
**Осталось:** разделить структурную и инкрементальную пересборку, убрать полную пересборку
из путей, где меняются только бейджи/подписи. Правка крупная, требует регрессии на устройстве.

### F-08 (P3). Проверка доступа к уведомлениям

`DoxaizNotificationService.isPermissionGranted`: на API 27+ —
`NotificationManager.isNotificationListenerAccessGranted(new ComponentName(...))`;
на 26 — разбор `enabled_notification_listeners` по компонентам `pkg/cls` с точным
сравнением имени пакета вместо `contains()` (которое ложно срабатывало на пакетах-«содержателях»).

### F-09 / F-10 (P3). Версия и скрипт сборки

* Манифест: удалены `android:versionCode`, `android:versionName` и блок `<uses-sdk>`
  (AGP 8 их игнорирует и ругается); `package` оставлен — он нужен `aapt2 link` в `build.sh`.
* `build.sh`: версия Build Tools с авто-подхватом последней установленной, `MIN_SDK`/`TARGET_SDK`/
  `VERSION_CODE`/`VERSION_NAME` парсятся из `app/build.gradle` (единственный источник истины),
  `ANDROID_JAR` выводится из `targetSdk`, `d8 --min-api ${MIN_SDK}`,
  `apksigner --v1-signing-enabled false` и `verify --min-sdk-version ${MIN_SDK}`.
  Проверено: `bash -n` без ошибок, парсинг даёт `26 / 34 / 38 / 5.5-test`.

### F-11 (P3). Неявно экспортированные ресиверы

Введён `MainActivity.registerSystemReceiver()`: API 33+ — `RECEIVER_NOT_EXPORTED`;
API 26–32 — явный `RECEIVER_EXPORTED` (эквивалент поведения, но без «неявного» экспорта);
ниже — обычный вызов. То же в `DoxaizLockService` (`ACTION_SCREEN_OFF`) и
`AnimeParticlesView`. Дополнительно `userPresentReceiver` теперь проверяет
`KeyguardManager.isKeyguardLocked()` — подделанный `ACTION_USER_PRESENT` не даёт «пульса»,
пока экран реально заблокирован.

### F-12 (P3). Жизненный цикл `userPresentReceiver`

Снятие ресивера перенесено в `onPause()` (рядом с `batteryReceiver`); в `onDestroy()`
проверка оставлена как страховка. Activity больше не удерживается системным реестром ресиверов
всё время работы лаунчера в фоне.

### F-13 (P3). «Самолечение» сети

`NetworkQualityHelper.triggerSystemReprobe()` теперь возвращает `true` только если после
`reportNetworkConnectivity()` сеть действительно `connected && validated`; добавлен
`wasLastReprobeAccepted()`, событие в журнале помечается «(без эффекта)» при no-op.
`runQuickNetworkImprove()` показывает честный текст вместо «Перепроверка канала запущена»
при отсутствии эффекта. Поведение конкретных прошивок всё ещё требует проверки на устройстве.

### F-14 (P3). `clampCol`

`LayoutImporter.clampCol` — нижняя граница колонок `4` → `1` (защита от «сжатия» в 4 колонки
при иной сетке), добавлен javadoc с обоснованием.

### F-15 (P3, частично). Запись раскладки

`DesktopModel.save()` и `load()` синхронизированы: раньше главный поток и фоновые
(импорт бэкапа, guard-writer) могли перемешать итерацию по `pages`/`dock` и записать
повреждённый или устаревший JSON поверх свежего. Атомарная запись guard-файла и дебаунс
уже были. **Осталось:** вынести сериализацию с UI-потока (сейчас `save()` строит JSON на месте).

### F-16 (P3). Дисковый кэш иконок

* `save()` больше не `synchronized` целиком: блокировка нужна была только для учёта файлов,
  а кодирование WebP/PNG (десятки мс) сериализовало 2–4 потока загрузки иконок.
* Учёт файлов переведён на `AtomicInteger` (`++`/`--` из разных потоков были гонкой);
  удаление — `updateAndGet(v -> max(0, v-1))`.
* `Thread.getId()` (deprecated) заменён на уникальный счётчик `TMP_SEQ`:
  `Thread.threadId()` в API 34 отсутствует, поэтому он не подходит для minSdk 26.

### F-17 (P3). Опрос ОЗУ в оверлее Недавних

Период опроса 1 с → 2 с (`OVERLAY_REFRESH_MS`), батарея (sticky-`registerReceiver` +
`BatteryManager`) опрашивается каждый второй тик (`updateOverlayNumbers(boolean withBattery)`).
ОЗУ и заголовок обновляются каждый тик; нагрузка на системные IPC снижена примерно вчетверо.

### F-18 (P3, частично). Тесты

* `V52Tests` приведён в соответствие с 5.5: после F-04 допустимы только `STYLE_CLASSIC_DARK`/
  `STYLE_CLASSIC_LIGHT`, внутренние id палитр (0/1) больше не «валидный стиль».
  Тест снова проходит (28 проверок).
* В `app/build.gradle` добавлены `testImplementation junit:junit:4.13.2`, `sourceSets.test`
  с каталогом `../tests` и обёртка `app/src/test/java/.../LauncherChecksTest.java`,
  запускающая три «main-набора» через JUnit — падение любого валит `./gradlew test`.
* `Audit54Tests` исключён из прогона: ему нужен настоящий `org.json`, а не заглушка из `android.jar`.
  **Осталось:** добавить реальную реализацию `org.json` в тестовый classpath (или переписать
  `Audit54Tests` на чистые функции) и подключить его.

### F-19 (P4). Мёртвый код

Удалены неиспользуемые импорты (`ClipData`, `ClipboardManager`, `BufferedReader`,
`InputStreamReader`), поля `shadeOpen` и `activityResumed` (только писались, не читались),
метод `openPackageAppInfo`, лишние `@SuppressWarnings("deprecation")` в `MainActivity`,
`AnimeStyleDrawable`, `VectorGlyphs`.

### F-20 (P4). R8

`minifyEnabled`/`shrinkResources` включены (с `proguard-android-optimize.txt` и новым
`app/proguard-rules.pro`), отключаются флагом `-PnoMinify` для локальной отладки.
`proguard-rules.pro` сохраняет точки входа (Activity/Service/a11y-служба) и имена файлов
со номерами строк для читаемых стек-трейсов.

### Уточнения после финального прогона

* `Prefs.getHomeLayoutMode()`, `isShowRecentsRam()`, `isShowRecentsCleanBtn()` и константа
  `HOME_MODE_WITH_DRAWER` тоже удалены: после снятия вызовов из `MainActivity`/`BackupHelper`
  они остались без единого читателя и продолжали возвращать константы (то есть остатки
  «настроек-обманок»). `HOME_MODE_CLASSIC_PAGES` удалён ещё раньше.
* `MainActivity.pickBackupFile`-путь импорта: добавлена фоновая предварительная проверка
  `BackupHelper.looksLikeValidBackup(input)`; для чужого/битого файла снимок настроек
  больше не снимается вообще, а пользователь сразу видит «Файл не является резервной копией».
* Подсказки «Канал сети перепроверен» в шторке (`QuickShadeHelper`, кейс `netboost` и
  строка повторной проверки Wi-Fi) приведены в соответствие с новым возвратом
  `triggerSystemReprobe()`: при no-op прошивки сообщение теперь честно говорит,
  что система не подтвердила переподключение.

### Что осталось открытым

| ID | Ур. | Почему не в этой итерации |
|---|---|---|
| F-06 | P2 | Требует UX-решения: отдельный чекбокс «включить приватные настройки» в экспорте + биометрия перед экспортом + имя файла. Меняет пользовательский сценарий, нужно согласование. |
| F-07 | P2 | Инфраструктура готова (§14.2, §38.3), остаток — 270 немых `catch`. Массовая замена отвергнута: журнал на 40 записей заполнится мусором от `dismiss`-гонок. Вместо неё храповик с бюджетом (§38.4). |
| F-05 | P2 | Разделение `rebuildDesktop()` на структурную/инкрементальную — самая рискованная правка, нужна регрессия на устройстве. |
| F-15 | P3 | Осталось вынести сериализацию раскладки с UI-потока. |
| F-18 | P3 | ✅ закрыт в §38: `org.json` в тестовом classpath, `Audit54Tests` выполняется. |

### Найденные по ходу «побочные» проблемы (не входили в исходный список)

* `MainActivity` вызывал удалённые в F-04 API (`getPageTransitionStyle`, `HOME_MODE_CLASSIC_PAGES`) —
  правка F-04 без этого не компилировалась; вызовы убраны, ветка «классических страниц» схлопнута.
* `Prefs` не имел API для атомарного отката — добавлены `snapshotForRollback()` и
  `restoreFromRollback(Map)`, а `invalidateCachesAfterImport()` сбрасывает кэши
  скрытых приложений, разделов, категорий и журнала запусков.
* `DesktopModel.load()` был неявно опасен при параллельном `save()`; синхронизация закрывает и это.

---

## 11. Итерация «отзывчивость и оптимизация» (5.6)

Цель заказчика — кастомная оболочка с хорошей оптимизацией и отзывчивостью, поэтому после
закрытия P1–P4 отдельным проходом переработаны горячие пути: кадр прокрутки, кадр
перетаскивания, запуск приложения, смена темы, работа с ОЗУ.

### 11.1. Кадр перелистывания страниц (`DesktopPagerView`)

| Что было | Что стало | Эффект |
|---|---|---|
| `applyPageTransitions()` вызывался дважды за кадр: из `computeScroll()` и из `onScrollChanged()`, который сам вызывается из `scrollTo()` | Единственный вызов — из `onScrollChanged()`; `computeScroll()` только двигает скролл | Вдвое меньше работы на кадр, убраны двойные `postInvalidateOnAnimation` |
| `setScaleX/Y`, `setAlpha`, `setPivot` ставились каждой странице каждый кадр | Кэш применённых значений (`appliedScale`, `appliedAlpha`), запись только при реальном изменении | Нет ложных инвалидаций поддерева всех 8 страниц |
| Трансформации применялись ко всем страницам, включая невидимые | «Дальние» страницы (|offset| ≥ 1) приводятся к покою один раз; **невидимые страницы помечаются `INVISIBLE`** | Видимая страница одна, но `onDraw` раньше вызывался и у остальных — теперь GPU-работа упала пропорционально числу страниц |
| Доводка на `OverScroller` | Собственная доводка по `SystemClock.uptimeMillis()` и кривой Quintic Ease-Out | `OverScroller` пропускает первый кадр (~8 мс) — на 120 Гц это заметный «залип» старта свайпа; теперь позиция пересчитывается сразу и первый кадр не теряется |
| Проверка «в диапазоне кадра» отсутствовала | `isPageInTransitionRange()` — чистая функция, покрыта тестами | Поведение зафиксировано регрессией |

### 11.2. Кадр перетаскивания иконок (`FreeGridPageView`)

`setHighlight()` сравнивал только ячейку и режим, но не цвета, и, главное, не различал
«подсветка исчезла → появилась снова с теми же координатами». В результате при уходе пальца
за пределы сетки каждый кадр вызывался полный `invalidate()` страницы.
Теперь: сравнение включает цвета, перерисовка запрашивается только при реальном изменении
видимого состояния, `clearHighlight()` не дёргает слой, если рисовать было нечего.

### 11.3. Запуск приложения и метки «новое»

`formatAppLabel()` вызывается при каждой привязке элемента списка, то есть на каждом кадре
прокрутки меню приложений. Внутри было: `prefs.hasEverLaunched()` → захват `usageLock` +
разбор JSON, `Prefs.isNewUnopenedApp()` и `System.currentTimeMillis()` на каждое приложение.
Добавлен кэш меток на 60 с (`Prefs.isNewUnopenedAppCached`), сбрасываемый после запуска
приложения; окно «новизны» — 7 суток, поэтому раз в минуту считать заново бессмысленно.

`Prefs.recordAppLaunch()` пересобирал JSON всего журнала и писал его на диск **на UI-потоке**
сразу после старта активности. Запись и сериализация вынесены в отдельный поток
(`PREF_IO`), счётчик при этом обновляется синхронно.

### 11.4. Смена темы, обоев и прозрачности

`applyTheme()` заканчивался `rebuildDesktop()` — то есть переключение «Тёмная/Светлая»
или ползунок затемнения обоев пересоздавали **все страницы со всеми плитками и иконками**
(повторные `bindIcon`, повторная регистрация бейджей). Добавлен `applyThemeColorsOnly()`:
перекраска всех слоёв, пересборка дока и точек страниц и обновление цвета подписей на уже
построенных страницах (`refreshDesktopTextColors`). Структурные изменения (колонки, размер
иконок, подписи, выравнивание) по-прежнему идут через полный `applyTheme()`.

### 11.5. Очистка ОЗУ

`MemoryHelper.boostRam()` вызывал `killBackgroundProcesses()` для каждого найденного пакета —
это сотни Binder-вызовов, которые блокировали кадр закрытия диалога. Добавлен
`MemoryHelper.boostRamAsync(...)` с `BoostCallback`; обе точки вызова (кнопка в настройках и
мусорка в «Недавних») переведены на него, результат и тосты приходят на UI-поток.

### 11.6. Блок ОЗУ/ПЗУ в меню приложений

`MemoryHelper.read()` — это `ActivityManager.getMemoryInfo()`, `StatFs` по `/data` и четыре
`Formatter.formatFileSize` (дорогой разбор локали). Прокрутка и раскрытие карточки вызывали
его повторно. Добавлен кэш на 1,5 с и `refreshDrawerMemory(true)` для принудительного
обновления после очистки ОЗУ.

### 11.7. Панели меню приложений

* Чипы категорий пересоздавались на каждое нажатие клавиши поиска и каждое переключение
  сортировки — теперь есть подпись состояния (`buildCategorySignature`) и пропуск пересборки,
  если набор и счётчики не изменились.
* Алфавитная полоса: `getIndexChar()` создавал новую строку на каждое приложение при каждом
  нажатии (~300 аллокаций). Добавлен `AppEntry.indexCharFast()` с кэшем; ранний выход при
  неизменной подписи уже был, сохранён.

### 11.8. Тесты

Добавлен `tests/Perf56Tests.java` (325 проверок): монотонность и границы кривой доводки,
отсутствие перелёта, «опережение линейной» на всём интервале, границы видимости страниц,
масштаб/прозрачность, масштаб длительности под частоту экрана, кэш буквы-индекса,
правила «новое приложение». Подключён в JUnit-обёртку.

Итог прогона после итерации: **0 ошибок, 0 предупреждений** ECJ;
`V52Tests` 28, `Audit55Tests` 6012, `SimpleThemeTest` 14, `Perf56Tests` 325 — все проходят.

### 11.9. Что осталось по производительности

* **F-05** — структурная/инкрементальная пересборка `rebuildDesktop()` (47 вызовов).
  Сейчас частично закрыто кэшами и `applyThemeColorsOnly()`, но полный `rebuildDesktop()`
  по-прежнему пересоздаёт страницы; полностью решать — отдельной итерацией с регрессией
  на устройстве (drag&drop, папки, мультивыбор — всё опирается на пересоздание View).
* **F-15** — вынести сериализацию раскладки (`DesktopModel.save()`) с UI-потока.
* Прогрев иконок при листании уже есть (`prewarmIcons` на текущую и следующую страницу);
  дальнейшее — предзагрузка при старте по данным `IconDiskCache` и профиль на устройстве
  (`dumpsys gfxinfo com.doxaiz.launcher framestats`).
* Замеры выполнены статически и по коду: устройства/эмулятора в среде аудита нет, поэтому
  выигрыш в кадрах нужно подтвердить `framestats` на реальном телефоне.

---

## 12. Проверка на настоящем Android (CI, эмулятор API 34)

В среде, где велась разработка, нет ни Java-компилятора, ни Android SDK:
Google Maven (`dl.google.com`, `maven.google.com`), Maven Central и Adoptium
недоступны, поэтому локально собрать APK нельзя. Проверка перенесена в
GitHub Actions — там настоящий Android-эмулятор.

### 12.1. Что настроено

`.github/workflows/ci.yml`, три задачи:

| Задача | Что делает |
|---|---|
| JVM-тесты | `./gradlew test` на JDK 17; сводка (tests/failures/errors/skipped) печатается аннотацией |
| Сборка debug-APK | `assembleDebug`, затем `aapt2 dump badging/permissions`, `apksigner verify`, SHA-256 |
| Сборка release с R8 | `assembleRelease` — заодно проверяет keep-правила из F-20 |
| Эмулятор API 34 | установка APK, HOME, дамп дерева интерфейса, открытие каталога, прокрутка, `dumpsys gfxinfo`, поиск падений именно `com.doxaiz.launcher` |

### 12.2. Что нашлось при первом же прогоне

1. **Манифест не парсился.** В XML-комментарии стоял `--` (из `--min-sdk-version`),
   а двойной дефис внутри комментария запрещён. AGP падал на `processDebugMainManifest`
   с `SAXParseException`. Ручная сборка через `build.sh`/`aapt2` этого не показывала,
   потому что там манифест обрабатывался иначе. Исправлено, добавлена проверка всех
   XML на `--` внутри комментариев.
2. **`RepositoriesMode` без импорта.** `settings.gradle` использовал класс без
   `import org.gradle.api.initialization.resolve.RepositoriesMode` — конфигурация
   проекта падала до начала сборки. Исправлено.
3. **`./gradlew` отсутствовал.** Добавлен wrapper 8.7 (AGP 8.2.2 требует Gradle 8.2+).

### 12.3. Результаты прогона CI (run 43951288027)

| Проверка | Результат |
|---|---|
| JVM-тесты в Gradle | `tests=8 failures=0 errors=0` — обёртка над `V52Tests`, `Audit55Tests`, `SimpleThemeTest`, `Perf56Tests` работает |
| Сборка debug-APK | успешно, APK устанавливается на эмулятор (`install=OK`) |
| Сборка release с R8 + shrinkResources | успешно — keep-правила рабочие |
| Лаунчер как HOME | **Doxaiz выбран системным HOME** (`resolve-activity` → `com.doxaiz.launcher/.MainActivity`) |
| Запуск | `Status: ok`, процесс живёт, `FATAL EXCEPTION`/`ANR` для `com.doxaiz.launcher` нет |
| Рабочий стол | 14 узлов: док с кнопкой «Doxaiz» и подсказка «Удерживайте пустую клетку» — на чистой установке это ожидаемо |
| Каталог приложений | в прогоне 43951288027 открылся и отрисовался: **117 узлов** — поиск, чипы «Все / Связь 3 / Медиа 4 / Инструменты 7», алфавитная полоса `♡ C D F G M P S T V Y`, сетка иконок с подписями (Calendar, Camera, Chrome, …, YouTube) |

### 12.4. Что эти числа НЕ доказывают

* **Плавность.** Эмулятор рисует программно (`swiftshader_indirect`): из 37 кадров
  100 % помечены как janky, 50-й перцентиль 150 мс. Это характеристика программного
  GPU, а не телефона. Значимые выводы (сравнение до/после оптимизаций) требуют
  `dumpsys gfxinfo ... framestats` на реальном Infinix Hot 50.
* **Аппаратные функции.** Фонарик, SIM, Bluetooth, яркость, датчик освещения,
  вибрация, скриншот — в эмуляторе их либо нет, либо они ведут себя иначе.
* **Светлая тема, шторка, звук, папки, Dynamic Bar, Recents** — визуальная проверка
  возможна только глазами; здесь проверялось лишь то, что интерфейс рисуется и не падает.
* **Обновление поверх установленной 5.5.** CI подписывает debug-ключом; совместимость
  подписи проверяется только сборкой с исходным приватным ключом на машине автора.

### 12.5. Ограничения самой CI-проверки

* `pm disable-user` для штатного лаунчера на образе роняет SystemUI (проверено:
  `PACKAGE_CHANGED` → `FATAL EXCEPTION` в `com.android.systemui`); в сценарии это
  отключение убрано, HOME проверяется мягко.
* Свайп вверх по рабочему столу в эмуляторе срабатывает нестабильно: в одном
  прогоне каталог открылся и отрисовался (117 узлов, см. выше), в последующих
  жест не доходил и дерево оставалось на рабочем столе. Поэтому неудачный жест
  в CI — `::warning`, а не провал: иначе красный статус отражает нестабильность
  эмулятора, а не состояние кода. Жёсткость сохранена для установки, HOME,
  переднего плана, отрисовки и отсутствия падений `com.doxaiz.launcher`.
* Артефакты GitHub из среды разработки не скачиваются (блокируется
  `*.blob.core.windows.net`), поэтому ключевые числа выводятся аннотациями и в
  `GITHUB_STEP_SUMMARY`. Логи job тоже недоступны — по той же причине.

---

## 13. Второй проход: Android Lint и проверка API-совместимости (5.7)

Первый проход (§10–§12) закрыл архитектурные и сборочные дефекты, но
собственно статический анализатор Google не запускался: проверялись сборка,
JVM-тесты и поведение на эмуляторе. Во втором проходе в CI добавлена задача
`lintDebug` с порогом «ошибки валят сборку» и разбором отчёта.

### 13.1. Как это устроено

| Элемент | Назначение |
|---|---|
| `.github/workflows/ci.yml` → задача `lint` | `lintDebug` + текстовый и XML-отчёт |
| `.github/scripts/lint-report.py` | сводка по важности и категориям, топ типов предупреждений, ошибки отдельным шагом |
| `app/lint.xml` | отключены только заведомо неприменимые проверки: `QueryAllPackagesPermission`, `MissingTranslation`, `MissingDefaultResource`, `VectorRaster`, `GradleDependency` |

Ограничение, найденное на практике: GitHub показывает ~10 аннотаций на шаг,
поэтому сводка публикуется в `GITHUB_STEP_SUMMARY`, а ошибки печатаются
вторым шагом в режиме `--errors-only` (иначе список предупреждений вытеснял
сами ошибки).

### 13.2. Найдено и исправлено

| № | Находка | Что было не так | Исправление |
|---|---|---|---|
| L-01 | `Context.RECEIVER_EXPORTED` (API 33) на ветке «≥ 26» — 3 места (`MainActivity`, `DoxaizLockService`, `AnimeParticlesView`) | На Android 8–12 обращение к полю даёт `NoSuchFieldError`: регистрация ресиверов падала, а исключение проглатывалось `catch (Throwable)` | На 33+ `RECEIVER_NOT_EXPORTED`, на 26–32 обычный двухаргументный `registerReceiver` |
| L-02 | `AudioDeviceInfo.TYPE_HEARING_AID` (API 28) и `BLE_*` (API 31) без проверки версии (`QuickShadeHelper`) | На Android 8–12 `NoSuchFieldError` при построении панели звука; магические числа 26/27/30 | Проверки `SDK_INT >= 28/31`, константы `TYPE_BLE_*` вместо чисел |
| L-03 | `getIdentifier("navigation_bar_height", "dimen", "android")` (`DoxaizLockService`) | Внутренний ресурс платформы: на части прошивок отсутствует, с Android 11 рефлексия к платформе ограничена | На 30+ уже работает `WindowInsets`; для 26–29 настраиваемый запас в dp |
| L-04 | `enableOnBackInvokedCallback` при `minSdk 26` | Атрибут действует только с Android 13 | `tools:targetApi="33"` + пояснение |
| L-05 | `WRITE_SETTINGS` — Lint считает разрешение системным | Предупреждение было ложным по сути: право выдаётся пользователем в настройках | `tools:ignore="ProtectedPermissions"`; рядом зафиксировано, что код проверяет `Settings.System.canWrite()` |
| L-06 | `allowBackup` игнорируется с Android 12 | Без `dataExtractionRules` система могла включить облачную копию и перенос: раскладка, журнал запусков, скрытые приложения | `res/xml/data_extraction_rules.xml` — исключены `root/file/database/sharedpref/external` в обоих каналах |
| L-07 | Утечка `OutputStream` при экспорте копии (`MainActivity`) | В `catch` открывался второй поток, первый терялся и не закрывался | Один поток, `try-with-resources`, отдельный метод `openBackupOutputStream()` |
| L-08 | Жест «системная шторка» не работал (найдено при разборе `WrongConstant`) | Вызов `getSystemService("statusbar")` + `StatusBarManager.expandNotificationsPanel()`: в API 33/34 такого метода в платформе нет, а непубличные API закрыты с Android 11 — `NoSuchMethodException` проглатывался, свайп не давал ничего | Основной путь — `GLOBAL_ACTION_NOTIFICATIONS` через службу специальных возможностей; рефлексия осталась изолированным фолбэком для старых прошивок; если недоступно и это — диалог с переходом в настройки |
| L-09 | Прежняя Squircle-маска не освобождалась (`IconHelper`) | При смене размера иконок «осиротевшие» битмапы жили до сборки мусора | Ссылка обнуляется до `recycle()`, старый битмап освобождается |
| L-10 | `SDK_INT >= 26` при `minSdk 26` | Мёртвое условие | Убрано |

Итог по Lint: **0 ошибок** (сборка проходит), предупреждений 118 вместо 131.

### 13.3. Что осталось и почему

| Проверка | Кол-во | Решение |
|---|---|---|
| `SetTextI18n` | 74 | Интерфейс сознательно одноязычный (русский), строки собираются из частей (`"Выбрано: " + n`) — вынос в `strings.xml` даст 74 формата без пользы для одноязычного приложения. При появлении второй локали это станет обязательным. |
| `ClickableViewAccessibility` | 28 | Кастомные вьюхи с `OnTouchListener` без озвучивания жестов. Реальная тема доступности, но правка требует переработки обработки касаний в 6 классах и проверки на устройстве с TalkBack — отдельная задача. |
| `DiscouragedApi` | 2 | `getIdentifier` в `QuickShadeHelper`: имена иконок каналов звука известны только во время выполнения. Альтернатива — таблица `switch`; выигрыш только в скорости сборки. |
| `ObsoleteSdkInt` | 3 | остальные в местах, где условие пока нужно для читаемости; проверяется по мере правок. |
| `UnusedResources`, `MonochromeLauncherIcon`, `ConstantLocale` | 2 + 2 + 2 | Косметика/иконка в теме: нет монохромного слоя для тематических иконок Android 13. |
| `OldTargetApi` | 1 | `targetSdk 34` вместо 35: осознанно, переход на 35 требует отдельного прохода по поведенческим изменениям. |
| `UnspecifiedRegisterReceiverFlag` | 1 | остаётся на ветке 26–32, где флага не существует; пояснение в коде. |

### 13.4. Ограничения прохода

* Lint — статический анализ. Он не заменяет проверку на устройстве: поведение
  жестов, TalkBack, аппаратные функции и плавность им не проверяются.
* `SetTextI18n` и `ClickableViewAccessibility` намеренно не «заглушены»: это
  осознанный долг, а не недосмотр, и он записан здесь, чтобы не потеряться.
* Ветка проверки API работает только для тех путей, которые Lint умеет
  проследить; динамически загружаемые классы и рефлексия проверяются глазами.

---

## 14. Третий проход: приватность копии, видимость сбоев, UI-поток (5.8)

Второй проход (§13) убрал ошибки, которые Lint видит статически. Третий проход
закрывает то, что статический анализ не ловит по своей природе: **что именно
утекает в файл**, **что происходит, когда код сознательно глушит исключение**, и
**сколько работы делается на главном потоке**.

### 14.1. F-06 — резервная копия больше не содержит приватных данных по умолчанию

| | Было | Стало |
|---|---|---|
| Состав файла | Всегда: раскладка **+ `hidden`** (список скрытых приложений) **+ `renames`** (пользовательские имена) **+ `customCategories`** **+ `hiddenStdCats`** | Выбор перед сохранением |
| Диалог | Нет. Биометрия запрашивалась только если включена «защита скрытых» | «Что сохранить в копию»: **Только раскладка** (по умолчанию) или **Полная копия** |
| Биометрия | По настройке, до выбора состава | Только для «Полной копии» и только при включённой защите скрытых |
| Пометка в файле | Нет | `"privacyIncluded": false/true` — импорт и человек видят состав явно |
| Текст в настройках | «содержит … список скрытых приложений» | «Можно сохранить только раскладку или копию со скрытыми приложениями» |

Почему это важно: файл `doxaiz-layout.json` — обычный JSON без шифрования,
который пользователь отправляет в мессенджере или кладёт в облако. Список
**скрытых** приложений — это ровно та информация, которую пользователь спрятал
от чужого взгляда; попадать в каждый экспорт «на всякий случай» она не должна.
Импорт обратно совместим: старые файлы (без `privacyIncluded`) читаются как
раньше, `hidden`/`renames` в них просто есть.

Сигнатура: `exportBackupJson(Prefs, DesktopModel, boolean includeHidden)`.
`customCategories` и `renames` тоже являются сведениями о программах (имена
пакетов), поэтому при `includeHidden == false` они удаляются из результата.

### 14.2. F-07 — проглатываемые сбои стали видимыми

В проекте больше сотни `catch (Throwable ignored)`. Для 11 мест, где сбой
означает «функция не работает, а пользователь не знает почему», добавлен
журнал `Diagnostics` и экран «Диагностика» в настройках.

| Свойство | Решение | Причина |
|---|---|---|
| Ёмкость | 40 записей, кольцевой буфер | Хватает, чтобы увидеть повторяющийся сбой; не растёт |
| Хранение | `SharedPreferences`, ключ `diagnostics_log_v1` | Сбой мог случиться до перезапуска — журнал должен его пережить |
| Частота записи на диск | не чаще 300 мс | Защита от шторма при сбое в цикле привязки иконок |
| Приватность | только компонент, тип исключения, сообщение ≤ 120 символов; абсолютные пути вырезаются | Сообщения `FileNotFoundException` содержат пути к личным файлам |
| Отказоустойчивость | любой сбой внутри `Diagnostics` глушится | Диагностика не имеет права уронить лаунчер |

Точки записи: `IconDiskCache.save`, `DesktopModel.load` / `.save` /
`.guardWrite`, `AppRepository.iconQueue` / `.bindIcon` / `.bindIcon.apply`,
`BackupHelper.export` / `.import`, `MainActivity` — запись и чтение файла копии.

Экран: настройки → «Система и быстродействие» → **Диагностика**. Счётчик,
список (время, компонент, тип, сообщение; новые сверху) и кнопка «Очистить».
`Diagnostics.init()` вызывается в `onCreate` **до** `desktop.load()`, иначе
ошибки чтения раскладки было бы некуда записать.

Проверки: `tests/DiagnosticsTests.java` (подключён в `LauncherChecksTest`) —
кольцевой буфер, порядок, очистка путей, обрезка, восстановление после
«перезапуска» на поддельных `SharedPreferences`, битые данные в хранилище.

### 14.3. F-15 — ввод-вывод раскладки полностью вне UI-потока

`DesktopModel.save()` вызывается с главного потока (перетаскивание иконок,
создание папок) и раньше сам кодировал JSON в UTF-8 и писал guard-файл.
Кодирование — проход по всей строке раскладки; на 8 страницах и заполненном
доке это уже не нулевая работа на каждый сдвиг иконки.

| Шаг | Поток |
|---|---|
| Построение `JSONObject` из `pages`/`dock` | UI (нужен консистентный снимок под `synchronized`) |
| `root.toString()` | UI (та же причина) |
| `prefs.setDesktopJson(json)` | UI, но это `apply()` — запись идёт через `QueuedWork`/`apply` платформы |
| `json.getBytes(UTF-8)` + запись tmp + `fsync` + `rename` | **фоновый `GUARD_WRITER`** |
| Дедупликация частых сохранений | `AtomicReference`, один проход по последнему значению |

Итог: на главном потоке остались только операции в памяти. Очерёдность
сохранена: `save()` по-прежнему `synchronized`, поэтому снимок не может быть
собран во время чужой записи.

### 14.4. Что осталось после третьего прохода

| № | Что | Почему не закрыто сейчас |
|---|---|---|
| F-05 | Полная перестройка рабочего стола (47 мест вызова) | Требует изменения архитектуры обновления и проверки на устройстве: риск сдвига иконок |
| F-07 (остаток) | ~236 оставшихся `catch (Throwable ignored)` | Инфраструктура готова; добавлять их точками без проверки на телефоне — шум в журнале |
| F-18 | `Audit54Tests` исключён из сборки (нужен настоящий `org.json`) | Нужна зависимость `org.json` в тестовом classpath |
| F-21 | `restoreFromRollback` использует `commit()` | **закрыт в §43**: запись шла на главном потоке, переведена на `apply()`, сбой отката больше не молчит |
| — | `targetSdk 34`, отладочная подпись, `SHADE_STYLE_SYSTEM` не по умолчанию | Вне темы этого прохода; вынесено в общий список готовности |

Ограничение то же, что и раньше: **всё перечисленное проверено сборкой,
JVM-тестами, Lint и эмулятором в CI, но не на реальном телефоне**. Журнал
диагностики и экран «Диагностика» — как раз инструмент для такой проверки:
если на устройстве что-то молча не работает, причина теперь будет видна.

---

## 15. Аварийный возврат на штатный лаунчер (5.9)

### 15.1. Проблема, которой не было видно в тестах

Doxaiz — HOME-приложение. Пока он работает, всё хорошо; но если он **назначен
лаунчером по умолчанию и падает при старте**, пользователь оказывается в ловушке:

* чёрный экран вместо рабочего стола;
* кнопка «Домой» снова и снова открывает падающее приложение;
* Android *иногда* сам предлагает выбрать другой лаунчер, но рассчитывать на
  это нельзя — предложение появляется не всегда и не сразу;
* до «Настроек» системы дело доходит не каждый, потому что путь к ним обычно
  лежал через шторку уведомлений того же приложения.

Эмулятор такого не показывает: там лаунчер либо работает, либо CI просто падает
на установке. Это ровно тот класс дефектов, который виден только на телефоне.

### 15.2. Как это работает

Действие «приложение упало» изнутри упавшего процесса выполнить невозможно,
поэтому сбой восстанавливается **на следующем запуске**:

| Момент | Что происходит |
|---|---|
| `MainActivity.onCreate` (до построения UI) | `CrashGuard.onDesktopLaunchStart()` читает отметку «запуск идёт» |
| Отметка есть и ей меньше 60 с | Прошлый запуск упал → счётчик +1 |
| Отметки нет или она старая | Обычный запуск; старая отметка — это выгрузка системой или перезагрузка, не падение |
| Рабочий стол показан | `onStartupComplete()`: снимает отметку, обнуляет счётчик (если сбой был разовым) |
| Процесс умер до показа | Отметка остаётся, следующий запуск её увидит |

Порог — **два падения подряд**:

| Сбой | Поведение |
|---|---|
| Первый | Аварийный экран `SafeModeActivity`: объяснение, причина из журнала диагностики и четыре выхода. Автоматически ничего не меняется. |
| Второй подряд | Лаунчер сам открывает штатный рабочий стол (или системный выбор лаунчера), потому что пользователь уже дважды остался без рабочего стола |
| Любой, после которого стол показался | Счётчик обнуляется |

Почему не «снимать роль сразу»: снимать HOME у работающего приложения из-за
одного исключения нельзя — большинство сбоев разовые (нехватка памяти при
старте, гонка при обновлении иконок). Два подряд — уже не случайность.

Почему окно 60 секунд: без него выгрузка лаунчера системой через час работы
(нормальная практика Android) выглядела бы как падение и копила счётчик.

### 15.3. Аварийный экран

`SafeModeActivity` — отдельная активность, а не диалог: при падении во время
построения интерфейса показать диалог некому. Экран собран из `TextView` /
`LinearLayout` без `GlassTheme`, без анимаций и без обращения к раскладке —
единственный источник данных `Prefs`, поэтому он переживает сбой загрузки
`desktop_layout_json`.

Четыре выхода:

| Кнопка | Что делает |
|---|---|
| Вернуться на штатный лаунчер | Прямой запуск системного HOME; если имя пакета неизвестно — системный экран выбора домашнего экрана |
| Попробовать снова | Новый запуск `MainActivity` (счётчик не сбрасывается: если сбой повторится, экран вернётся) |
| Сбросить счётчик сбоев | `clearCrashGuardMarks()` — лаунчер снова попробует стать основным |
| Настройки приложения | `ACTION_APPLICATION_DETAILS_SETTINGS`: снять роль HOME или очистить данные, не входя в лаунчер |

Там же видна последняя ошибка из журнала `Diagnostics` (§14.2) — то есть
аварийный экран и журнал работают вместе: журнал говорит **что** случилось,
экран даёт **выход**.

### 15.4. Честное ограничение

Android не позволяет приложению «нажать Домой» за пользователя. Роль HOME
освобождается через `RoleManager` (Android 10+) диалогом, который показывает
система, а на старых версиях — только открытием системного экрана выбора
лаунчера. Поэтому кнопки на аварийном экране — основной путь, автоматика —
страховка. Это ограничение платформы, а не недоделка.

### 15.5. Настройки и диагностика

* Настройки → «Система и быстродействие» → **«Аварийный возврат на штатный
  лаунчер»** — переключатель (включён по умолчанию).
* Настройки → «Система и быстродействие» → **«Диагностика»** — состояние:
  включён ли возврат, сколько сбоев подряд, в какой лаунчер переключались
  последний раз; там же кнопка «Сбросить сбои».

### 15.6. Проверки

`tests/CrashGuardTests.java` (подключён в `LauncherChecksTest`):

| Проверка | Что фиксирует |
|---|---|
| `freshLaunchAfterCleanInstall` | Первый запуск — не падение, отметка поставлена |
| `singleCrashDoesNotReachThreshold` | Один сбой даёт 1, порог не достигнут |
| `twoCrashesReachThreshold` | Два подряд дают порог |
| `successfulStartResets` | Успешный старт обнуляет всё |
| `stalePendingIsNotACrash` | Старая отметка не считается падением |
| `disabledGuardIsSilent` | Выключенная настройка отключает автоматику |
| `resetClearsEverything` | Сброс стирает счётчик и запомненный лаунчер |

Эти тесты сразу нашли реальную ошибку: отметка «запуск идёт» не ставилась после
обнаруженного сбоя, поэтому третий запуск не увеличивал счётчик и порог не
достигался **никогда** — автоматический возврат не сработал бы ни разу.

Сами действия (запуск другого лаунчера, диалог роли HOME, показ экрана) требуют
Android и проверяются на эмуляторе: в CI добавлен сценарий, который подкладывает
в prefs состояние «предыдущий запуск упал» (debug-сборка, доступ через `run-as`)
и дважды открывает HOME.

| Шаг сценария | Что проверяется | Результат в CI |
|---|---|---|
| Запуск №1 со счётчиком 0 | На экране появляется аварийный экран с объяснением | **подтверждено**: в дереве интерфейса `TextView[Doxaiz не запустился]`, 23 узла |
| Запуск №2 со счётчиком 1 | На переднем плане оказывается не Doxaiz, а другой лаунчер | **подтверждено**: `mCurrentFocus=Window{… com.google.android.apps.nexuslauncher/…NexusLauncherActivity}` — пользователь видит рабочий стол системы, а не чёрный экран |
| Восстановление | После стирания состояния лаунчер снова открывает рабочий стол | **подтверждено**: процесс жив, `desktop_layout_json` записан |

Итог прогона: **оба шага сценария подтверждены на живой системе** — аварийный
экран показывается после первого сбоя, а после второго лаунчер уступает
системному рабочему столу. Роль HOME при этом может остаться у Doxaiz
(`RoleManager` ждёт подтверждения пользователя) — на реальном телефоне это одно
нажатие в системном диалоге.

Важная деталь про аннотации: у GitHub лимит около 10 аннотаций на шаг, и всё,
что печаталось после проверок отрисовки и каталога, до отчёта не доходило —
сценарий был перенесён сразу после проверки HOME. Проверка «фокус пуст»
сознательно не считается успехом: пустой `mCurrentFocus` — известная
особенность эмулятора, и принимать её за доказательство нельзя. В одном из
прогонов фокус как раз был пуст — сценарий тогда честно написал «не подтверждён
и не опровергнут» вместо ложного успеха.

Что этот сценарий **не** подтверждает и почему: роль HOME после второго сбоя
может остаться у Doxaiz. `RoleManager` освобождает роль только через диалог,
который подтверждает пользователь, а в headless-эмуляторе подтверждать некому.
Поэтому скрипт фиксирует именно переход на системный рабочий стол (то, что
пользователь видит) и отмечает остаточную роль предупреждением, а не провалом.
На реальном телефоне пользователь подтверждает диалог одним нажатием.

### 15.7. Что осталось

| Что | Почему |
|---|---|
| Проверка на реальном телефоне | Эмулятор не воспроизводит поведение прошивок при смене HOME (Xiaomi/Transsion ведут себя по-разному) |
| Автоматическое снятие роли на Android 8–9 | Платформа не даёт API; там остаётся только системный экран выбора |
| Отчёт об ошибке из аварийного экрана | Сейчас причина видна, но отправить её можно только вручную (журнал в настройках) |

## 16. Итерация 6.0: отзывчивость старта и целостность раскладки

Проход по тем же правилам: сначала воспроизведение, потом правка. Здесь —
четыре дефекта, найденные чтением кода и проверенные расчётом или JVM-моделью.

### 16.1. Два элемента на одной клетке при переполнении страниц

`DesktopModel.normalizeAllPages()` при уже достигнутом `MAX_PAGES` выносила
переполненные иконки «за пределы сетки» на фиксированную клетку `(cols-1,
GRID_ROWS-1)`. `findItemIndexAt()` ищет элемент по координатам и возвращает
**первый** попавшийся — вторая иконка на той же клетке становилась недоступной
для нажатий и перетаскивания.

Первая правка (счётчик в памяти) была неверной: счётчик сбрасывался при каждом
запуске процесса, и после перезапуска координаты снова совпадали. Итоговая
правка ищет свободную строку по фактическому содержимому страницы
(`firstFreeHiddenRow`), поэтому результат не зависит от времени жизни процесса.

Проверка: `tests/Audit60Tests.java` (200 элементов на 8 страницах, уникальность
`(col,row)` в пределах страницы, сохранение после перезапуска).

### 16.2. Импорт со штатного экрана читал чужой ContentProvider в UI-потоке

`onAppsUpdated()` при пустом рабочем столе вызывал
`LayoutImporter.tryImportFromSystemLauncher()` прямо на главном потоке. Это IPC
к базе OEM-оболочки: на Android 14+ доступ обычно запрещён (исключение
перехватывалось), а если провайдер завис — вызов не возвращается вовсе, и
пользователь видит чёрный экран или ANR. Повторялось на **каждом** старте с
пустым столом, то есть после каждой неудачной попытки.

Правка:
- импорт разделён на две фазы: `readSystemLauncher()` (ввод-вывод, только фон) и
  `applySnapshot()` (память, безопасно в UI);
- рабочий стол строится сразу обычной раскладкой, пользователь ничего не ждёт;
- фоновое чтение выполняется пулом репозитория, результат применяется в UI;
- попытка однократная: `Prefs.isSystemLayoutImportDone()` запоминает и неудачу
  (повторять запрос к тому же провайдеру каждый запуск бессмысленно);
- результат не применяется, если за время чтения список приложений обновился
  (счётчик `appsGeneration`) — иначе иконки получили бы устаревшие ключи;
- ручной импорт из настроек переведён в фон по той же причине.

### 16.3. Дубли иконок при перетаскивании из «Всех приложений»

`dropExternalAppOnCell()` не проверяет, есть ли приложение на столе: бросить
иконку, которая уже лежит (в том числе внутри папки или в доке), можно было
бесконечно — на столе появлялись две копии одного приложения. Проверка добавлена
и при начале перетаскивания, и при его завершении (между этими моментами
приложение могло добавиться из фона).

### 16.4. Декодирование иконки из дискового кэша без уменьшения

Кэш принимает файлы до 1024×1024, а `decodeFile()` читал их целиком в
ARGB_8888 — 4 МБ на одну «иконку» в ОЗУ-кэше. Добавлен `inSampleSize`
(`sampleSizeFor`): нормальная иконка 192 px не меняется (sample=1), 512 px
уменьшается вдвое, 1024 px — вчетверо.

### 16.5. Что проверено и признано корректным

| Место | Вывод |
|---|---|
| `Prefs` кэши скрытых/категорий/usage | Под локами, наружу отдаются копии |
| `IconDiskCache` счётчик файлов и `getStats` | Пересчёт по диску, гонки нет |
| Регистрация/снятие всех ресиверов | Всё закрыто, sticky — по контракту |
| `PendingIntent`, `exec`, `WebView`, path traversal | Не найдено |
| `onConfigurationChanged`, `onTrimMemory` | Корректны |
| `BiometricHelper` | Fail-closed: при недоступной проверке доступ не даётся |
| 34 файла Java | Синтаксически валидны (javalang) |

### 16.6. Отдельно: арифметика кэша иконок

Проверялась гипотеза, что кэш иконок занимает слишком много ОЗУ. Расчёт показал
обратное: `computeOptimalIconCacheKb()` ограничен сверху (4096 КБ на слабом
устройстве, 14336 КБ на обычном), а одна иконка — 192×192×4 ≈ 148 КБ, то есть
это 2–5% кучи. Менять формулу не стали: уменьшение потолка возвращает мигание
иконок при прокрутке, увеличение — риск выгрузки процесса. Вместо правки в коде
оставлен расчёт в комментарии, чтобы следующий проход не «оптимизировал» это
наугад.

### 16.7. Иконки рабочего стола не имели доступных подписей

Клетка рабочего стола — `LinearLayout` из `ImageView` и `TextView`. Для TalkBack
и для поиска по интерфейсу (`uiautomator`) это «безымянная картинка плюс
отдельный текст»: подпись не связана с действием, а папка читается как набор
изображений. В CI из-за этого дамп рабочего стола выглядел пустым, хотя иконки
были нарисованы. Добавлен `contentDescription` на клетку приложения (подпись
приложения) и на плитку папки (название и число приложений). Поведение не
меняется, меняется только дерево доступности — заодно рабочий стол становится
проверяемым в сценарии эмулятора.

## 17. Итерация 6.0, второй проход: главный поток и утечки

| Место | Было | Стало |
|---|---|---|
| `DoxaizLockService.onCleanTrashClicked` | `MemoryHelper.boostRam()` вызывался прямо в потоке службы специальных возможностей: опрос `ActivityManager` + `killBackgroundProcesses()` на каждый пакет — сотни Binder-вызовов. Кнопка корзины «залипала», а служба, отвечающая медленно, рискует быть ограниченной системой | `boostRamAsync()` (он уже был написан для этой цели); выход на рабочий стол не ждёт очистки, результат показывается по завершении |
| `DoxaizLockService.findAndClickClearAll` | `getChild()`/`getParent()` создают новые обёртки над нативными узлами; до 180 узлов на каждое нажатие не освобождались (`recycle()` не вызывался ни разу). Служба живёт долго — это накопительная утечка, за которую Android отключает службу доступности | Узлы освобождаются в `finally` и после подъёма к родителю (`recycleNode`, только до API 33 — на новых версиях вызов ничего не делает); корень освобождается в `finally` вызывающего |
| `IconDiskCache.getStats` | `listFiles()` + `length()` по всему каталогу кэша при каждой перестройке настроек (39 мест вызова) | Кэш на 5 с, сбрасывается при `save`/`removeCacheFile`/`clearAll`; наружу отдаётся копия массива |
| `MainActivity` (ОЗУ) | `MemoryHelper.read()` вызывался до 3 раз подряд в одном кадре: «Недавние» и блок ОЗУ в меню приложений обновляются одновременно | Общий снимок `memorySnapshot(force)` с кэшем 1,5 с; повторные чтения убраны из модального окна, настроек и «Недавних» |

Проверка: `Audit60Tests.diskStatsCacheIsIsolated` — кэш отдаёт копию, сброс
пересчитывает. Остальное требует устройства: Binder-вызовы и узлы доступности
в JVM не воспроизводятся.

## 18. Итерация 6.0, третий проход: пустой рабочий стол и отзывчивость поиска

### 18.1 Главный дефект: на чистой установке рабочий стол пустой

Симптом (из прогона `44040112753`): в системе 19 activity с категорией
`LAUNCHER`, а в сохранённой раскладке — `{"seq":1,"dock":[],"pages":[[]]}`;
дерево рабочего стола (`ui-home`) содержит 14 узлов и только надпись
«Страница 1 / Удерживайте пустую клетку…». То есть лаунчер видел приложения, но
рисовал пустой экран — и сохранял это состояние.

Причин оказалось две, и обе нужно было убрать:

| Место | Было | Стало |
|---|---|---|
| `DesktopModel.isInitialized` | `!pages.isEmpty()` — одна пустая страница считалась готовой раскладкой. `rebuildDesktop()` при старте вызывал `normalizeAllPages()`, тот добавлял `pages=[[]]`, и авто-раскладка больше никогда не строилась | Отдельный сохраняемый признак `built` (`isInitialized()` = `built || hasContent()`); `hasContent()` — есть иконки, папки или док |
| `DesktopModel.buildInitialLayout` | При пустом списке приложений создавал две пустые страницы, ставил флаг и вызывал `save()` — пустое состояние закреплялось в `SharedPreferences` | Пустой список не строит ничего и ничего не сохраняет; `initialized = true` ставится только по непустому результату |
| `DesktopModel.normalizeAllPages` | `save()` при любом изменении, в том числе когда на страницах нет ни одного элемента | Сохранение только если `hasContent()` |
| `AppRepository.reloadNow` | Пустой ответ пакетного менеджера (сразу после загрузки устройства) применялся как «приложений нет» | До 3 пропусков с повторной попыткой (400/800/1200 мс); после них пустой список принимается как есть — если приложений действительно нет, стол должен остаться пустым |
| `LayoutImporter.applySnapshot` | Импорт не помечал раскладку построенной | `markInitialized()`: после импорта пустой стол не перестраивается (это выбор пользователя или пустой снимок) |

Ключевая деталь: пустой рабочий стол бывает **нормальным** (пользователь убрал
все иконки). Поэтому нельзя просто «перестраивать, если пусто» — нужен
сохраняемый признак «раскладка уже строилась». Он записывается в тот же JSON
(`"built": true`), рядом с `seq`, `dock`, `pages`, и переживает перезапуск.

Диагностика: при `visibleApps.size() >= 2` и пустом содержимом в журнал
`Diagnostics` пишется `MainActivity.emptyDesktop` с числом приложений, страниц и
элементов дока — если дефект вернётся, причина будет в отчёте, а не в догадках.

### 18.2 Отзывчивость поиска в каталоге

Замеры делает CI: набор `setting` в поиске каталога под `dumpsys gfxinfo`
(эмулятор рисует через swiftshader, поэтому числа сравнимы только между
прогонами, а не с телефоном).

| Место | Было | Стало |
|---|---|---|
| `applyFilter` (поиск) | `SearchHelper.matchScore` вызывался **внутри компаратора**, то есть дважды на каждое сравнение. При 200 приложениях — около 1500 лишних вычислений на каждую нажатую клавишу, в главном потоке | Оценка считается один раз на приложение, сортируется список `ScoredEntry` — O(n) вычислений вместо O(n log n) |
| `scheduleDrawerFilter` | Задержка склейки нажатий 60 мс всегда | Если предыдущий пересчёт занял больше 6 мс, следующий выполняется без задержки: склейка не должна добавляться к уже пропущенному кадру |
| `applyFilter` (панель) | На каждое нажатие пересобирались «Частые», чипы категорий, алфавитная полоса | Кэш подписи категорий и порядка каталога, `rebuildDrawerRecent()` только вне продолжения набора (сделано ранее в этой же итерации) |

### 18.3 Наблюдаемость в CI

GitHub показывает **не больше 10 notice-аннотаций на шаг**, остальные
отбрасываются молча. В прогоне `44041251960` из-за этого пропали ровно те
заметки, которые нужны для выводов об отзывчивости («поиск-метрики»,
«gfxinfo-drawer»). Исправлено:

- `note()` режет текст до 240 символов, а крупные дампы дерева (`ui-home`,
  `ui-drawer`) в аннотации больше не уходят — только счётчик узлов;
- полные дампы, метрики кадров и попытки открытия каталога пишутся в отчёт шага
  (`GITHUB_STEP_SUMMARY`), он не ограничен 10 записями;
- в отчёт добавлены `gfxinfo-search-summary.txt` и `drawer-attempts.txt`.

### 18.4 Что подтвердил CI после исправления

Прогон `44043440911` (все четыре проверки зелёные):

- раскладка: `{"seq":2,"built":true,"dock":["com.google.android.dialer/…", …]}` —
  док заполнен, `built` записан;
- `ui-home`: 59 узлов, иконки `Photos`, `YouTube`, `Maps` с подписями и
  `ImageView` — рабочий стол рисуется (раньше: 14 узлов, только «Страница 1»);
- каталог открывается с первой попытки (59 узлов);
- **набор текста в поиске**: `9 кадров, janky 7 (78%), 50th 16 мс,
  90th 150 мс, 95th 150 мс, Missed Vsync 0, Slow UI thread 1`,
  семь нажатий заняли 370 мс по часам (включая запуск `adb shell input`);
- прокрутка каталога: `18 кадров, 50th 97 мс, 90th 400 мс, Slow UI thread 9,
  Slow bitmap uploads 2`.

Числа эмулятора (swiftshader) сравнимы только между прогонами. Показательно
распределение: на наборе текста 50-й перцентиль — один кадр (16 мс), а тяжёлые
кадры остались на прокрутке, где в кадр попадают загрузка иконок и фоновые
drawable. Это следующая точка работы по отзывчивости, а не поиск: поиск
пересчитывается за время одного кадра.

### 18.5 Проверено в JVM-тестах

`Audit60Tests.emptyLayoutIsNotInitialized()` — 9 проверок: новая модель не
готова; `pages=[[]]` не считается готовой раскладкой; `buildInitialLayout([])`
ничего не закрепляет; после построения по непустому списку раскладка готова и
содержательна; помеченная построенной пустая раскладка остаётся готовой (ручной
пустой стол не перезаполняется).

## 19. Итерация 6.0, четвёртый проход: прокрутка каталога и честные метрики

### 19.1 Прокрутка каталога: иконки не декодируются на ходу

Кадровые метрики прокрутки в CI были заметно хуже, чем у набора в поиске:
`50th 97 мс`, `Slow UI thread 9`, `Slow bitmap uploads 2` на 18 кадров. Разница
не в списке, а в содержимом кадра: при прокрутке на каждый новый элемент
приходилось чтение WEBP с диска и постановка битмапа в `ImageView`.

| Место | Было | Стало |
|---|---|---|
| `AppRepository.bindIcon` | На каждый элемент, попавший в кадр, запускалась задача декодирования (диск → `BitmapFactory` → битмап) | Появился признак `scrollFlinging`: пока список движется, показывается только то, что уже в ОЗУ-кэше, декодирование не запускается |
| `GridView` каталога | `setOnScrollListener` только прятал клавиатуру | Тот же слушатель выставляет/снимает `scrollFlinging`, а по остановке списка перерисовывает видимые элементы (`notifyDataSetChanged`), чтобы недостающие иконки появились |
| Смена экрана | Признак мог «залипнуть» после прерванного флинга, и иконки каталога не отрисовались бы вовсе | `showScreen()` сбрасывает признак |
| `GridView` scrolling cache | Включён по умолчанию: копил битмапы в кадре прокрутки | Отключён (`setScrollingCacheEnabled(false)`) — прокрутка и так показывает готовое из ОЗУ-кэша |

### 19.2 Главное открытие: кадровые метрики эмулятора слишком шумные

Один и тот же код поиска в соседних прогонах давал `50th` **16, 85, 93, 69, 77,
117 мс**, а ввод «setting» занимал от 370 до 1762 мс. Это не свойство
приложения: менялась загрузка раннера и программного рендеринга (swiftshader).
По таким числам нельзя судить, стало ли лучше, — а именно ими раньше
обосновывались выводы.

Что сделано, чтобы метрика стала честной:

1. **Замер повторяется три раза** (`search_round`), каталог открывается заново,
   поле поиска очищается; публикуются медиана `50th`, худший `90th` и медиана
   времени ввода, полные строки раундов — в отчёт шага.
2. **Собственный замер приложения.** `MainActivity` измеряет время
   `applyFilter()` на каждый пересчёт и раз в 4 замера пишет
   `median/max/samples` в `files/doxaiz_filter_stats.txt` (только в debug).
   CI читает файл через `run-as` и печатает отдельной заметкой
   «пересчёт-каталога».

Две неудачные попытки, которые стоит помнить: `setprop` из приложения молча не
работает (нет прав), а запись через фоновый пул репозитория не создавала файл
вовсе. Итог: синхронная запись ~40 байт раз в 4 пересчёта.

### 19.3 Что показал честный замер

Прогон `44054353549` (эмулятор, программный рендеринг):

```
пересчёт-каталога: median=10 max=18 samples=16
```

То есть полный пересчёт списка каталога после нажатия клавиши — **10 мс
медиана, 18 мс худший** на заведомо медленном устройстве без GPU. Это меньше
одного кадра (16,7 мс) в медиане и чуть больше в худшем случае: поиск
перестал быть местом, где теряются кадры. Оставшиеся тяжёлые кадры прокрутки по
`gfxinfo` относятся к отрисовке swiftshader и с работой главного потока
приложения уже не связаны.

### 19.4 Наблюдаемость: что теперь видно в CI

| Заметка | Что показывает |
|---|---|
| `приложений-в-системе` | сколько LAUNCHER-активностей видит система |
| `раскладка` | сохранённый JSON с `built`, `dock`, `pages` |
| `ui-home` | счётчик узлов рабочего стола и первый фрагмент дерева |
| `drawer` | счётчик узлов каталога |
| `поиск-метрики` | медиана `50th` по трём раундам, худший `90th`, медиана ввода |
| `пересчёт-каталога` | `median/max` времени `applyFilter()` изнутри приложения |
| `gfxinfo-прокрутка` | кадры прокрутки (относительные, swiftshader) |

Крупные дампы дерева в аннотации больше не уходят: GitHub показывает не больше
10 notice на шаг, и именно из-за этого в прогоне `44041251960` пропали заметки
об отзывчивости. Полные дампы и все раунды — в отчёте шага.

## 20. Релизы: один релиз, обновляемый на месте

Раньше каждая итерация получала свой тег и свой релиз (`v5.6-test`…
`v6.0-test`). К концу итерации это дало свалку почти одинаковых записей, в
каждой из которых лежал APK неизвестной свежести. Все они удалены.

Теперь правило простое и закреплено в трёх местах — `README.md`,
`RELEASE_NOTES.md` и шаге CI:

* в проекте **ровно один** релиз — `doxaiz-test`;
* CI на успешном запуске в `main` перезаписывает в нём APK
  (`gh release upload --clobber`) и заметки (`gh release edit --notes-file
  RELEASE_NOTES.md`);
* новых релизов и тегов CI не создаёт; нет релиза — шаг пропускается молча
  (создание — осознанное действие человека).

Две ошибки, которые пришлось исправить по ходу:

1. У `GITHUB_TOKEN` по умолчанию `contents: read`, поэтому первая публикация
   упала **и сделала красной сборку APK**. Job `apk` получил
   `permissions: contents: write`; шаг выполняется только для `push` в `main`.
2. Отказ публикации не был виден: в аннотациях только «exit code 1». Теперь
   каждая команда публикации сообщает свою причину (`::error title=релиз::…`).

Заметки релиза живут в `RELEASE_NOTES.md`, а не в интерфейсе GitHub: следующая
публикация их перезапишет. Скачивание артефакта CI из некоторых окружений
невозможно (заблокирован хост хранилища артефактов), поэтому APK из релиза —
единственный путь «взять текущую проверенную сборку».

## 21. Итерация 6.0, пятый проход: читаемость внешнего вида, аудит, безопасность

### 21.1 Главный дефект внешнего вида: подписи на чужих обоях

Пользователь видит подпись иконки на **своих** обоях, яркость которых
приложению неизвестна. Проверка показала худший случай: белый текст на белой
картинке — контраст **1,24:1** при пороге WCAG AA 4,5:1 для мелкого текста.

Причин было три, и они складывались:

| Место | Было | Стало |
|---|---|---|
| `AnimeBackdropView.applyConfig` | при системных обоях `setVisibility(GONE)` — слой не рисовался вообще | слой остаётся: он теперь единственная защита подписей |
| `AnimeBackdropView.onDraw` | ранний `return` при системных обоях | скрим рисуется всегда; для встроенных обоев дополнительно картинка |
| `AnimeBackdropView.onSizeChanged` | скрим пересобирался только на пути встроенных обоев | градиент пересобирается всегда, иначе при системных обоях он оставался бы пустым |

Плотность скрима для неизвестных обоев **посчитана**, а не выбрана на глаз:
`Legibility` (новый класс, чистая математика WCAG 2.1) даёт минимальную альфу,
при которой белый текст проходит порог на **белых** обоях. Значения:
верх 190/255, середина 150/255, низ 215/255 — середина даёт 5,01:1.

Подписи иконок и дока получили подложку-«таблетку», непрозрачность которой
тоже вычисляется: `requiredBackdropAlpha(...) = 150` при пороге 4,5:1.
Кэшируется на время жизни темы — метод вызывается на каждую иконку страницы.

Точки страниц были белыми без обводки и полностью пропадали на светлых обоях;
теперь у каждой тонкая тёмная обводка.

### 21.2 Почему это не «на глаз»: тест вместо мнения

`tests/ContrastTest.java` (12 проверок на тот момент; сейчас 79 — см. §22) фиксирует математику и результат:

* известные значения WCAG (чёрный/белый = 21:1, одинаковые цвета = 1:1);
* белый текст на белых обоях **не** проходит порог — это и был дефект;
* скрим при системных обоях даёт ≥ 4,5:1 для всех трёх уровней затемнения;
* встроенные обои не потемнели «за компанию» (36/255 как раньше);
* подобранная подложка под подпись проходит порог, а более строгий порог не
  даёт более прозрачную подложку;
* текст светлой темы на карточке — 17,6:1.

### 21.3 Аудит: что проверено и что найдено

Проверялось по коду, без устройства: Lint (в CI, ошибки валят сборку),
ручной разбор опасных мест, поиск типовых дефектов скриптом.

**Найдено и исправлено**

| Дефект | Влияние | Исправление |
|---|---|---|
| `166` пустых `catch (Throwable)` (из 310 `catch` в 25 файлах) | реальные ошибки не видны: именно так «молча» не сработали `setprop` и запись файла метрик | `Diagnostics.origin(Throwable)` — место сбоя (файл:строка) по стеку; проверено `originNamesTheFile` |
| Подвал аварийного экрана обещал «журнал в настройках Doxaiz» | в настройки с этого экрана попасть нельзя — рабочий стол и есть то, что не запустилось | кнопка «Скопировать журнал диагностики» прямо на аварийном экране, с версией и моделью устройства |
| Чипы фильтра в шторке: `substring(0, 13) + "…"` | кириллица шире латиницы: названия рвались при свободном месте и не рвались, когда место кончалось | `maxWidth(150dp)` + `ellipsize` по метрикам шрифта |
| Пустой результат поиска — сухое «Ничего не найдено» | не объясняет, что поиск понимает оба языка и чужую раскладку | подсказка с объяснением и отступами |

**Проверено и в порядке**

- `INTERNET` не запрашивается вовсе (§29.5); `usesCleartextTraffic=false`; `QUERY_ALL_PACKAGES`
  необходим лаунчеру, остальные разрешения — опциональные, по действию пользователя.
- `WRITE_SETTINGS`, `ACCESS_NOTIFICATION_POLICY`, `BIND_*` — защищённые разрешения,
  выдаются только системой/пользователем через настройки.
- `exported=true` только у `MainActivity` (HOME) и службы жестов (защищена
  `BIND_ACCESSIBILITY_SERVICE`); остальные компоненты `exported=false`.
- Импорт резервной копии: ограничение 512 КБ, проверка структуры до снимка
  настроек, лимиты на число страниц/элементов/длину ключей, откат одной
  атомарной записью, обход «приватного пространства» через поддельный файл
  закрыт подтверждением биометрии.
- Служба уведомлений отдаёт только то, что разрешил пользователь; текст можно
  скрыть настройкой.
- `onDestroy` снимает все коллбэки, слушатели и регистрации — утечек через
  статические ссылки на активность не найдено.
- В цикле отрисовки нет чтения диска и обращений к `PackageManager`; файловые
  операции — в фоне, кроме осознанно синхронной записи 40 байт метрики.

**Осталось (не исправлено намеренно)**

- `targetSdk 34`, отладочная подпись, отсутствие подписанного релиза;
- служба специальных возможностей и биометрия на эмуляторе не проверяются;
- 166 пустых `catch` остаются (часть уместна), но теперь есть инструмент,
  чтобы фиксировать место сбоя там, где это важно;
- журнал диагностики хранится в `SharedPreferences` без шифрования (там нет
  текстов уведомлений, только имена компонентов и типы ошибок).

### 21.4 Проверка

Прогоны ветки: `44068993687`, `44071035928`, `44073030842` — все четыре
проверки зелёные (JVM-тесты, Lint, debug-APK, эмулятор API 34).
Замер приложения на эмуляторе: `пересчёт-каталога median=5 max=15`.

### 21.5 Сбой инфраструктуры, а не сборки

Первый прогон на `main` после мержа (`44075526637`) покраснел на шаге «Сборка
debug-APK». Причина в аннотации:

```
Could not find org.apache.httpcomponents:httpclient:4.5.6
  project :app > com.android.tools.lint:lint-gradle:31.2.2
```

Это отказ сети раннера при скачивании зависимости Gradle, а не ошибка кода:
те же файлы за несколько минут до этого прошли `lint`, `assembleDebug` и
эмулятор на ветке. Лечение — повторный запуск. Важное следствие: шаг
публикации APK в релиз зависит от успешной сборки, поэтому при сетевом сбое
APK в релизе остаётся прежним, а не «полупустым».

---

## 22. Итерация 6.0, шестой проход: контраст самих палитр

### 22.1 Как искали

Предыдущий проход научил считать контраст для обоев, но сама палитра
`GlassTheme` так и не была проверена: цвета подбирались глазами. Написала
разбор `theme_pairs` — он читает четыре блока `new GlassTheme(...)` (по 32
аргумента) и считает контраст пар «текст ↔ фон». Полупрозрачные цвета не
сравниваются «как есть»: сначала они смешиваются с фактическим фоном
(карточка / подложка / пилюля), иначе число врёт.

Первая попытка дала пустые строки для `textSecondary`/`textHint` тёмных тем:
цвета заданы выражениями `Color.argb(190, 214, 214, 220)`, а разбор понимал
только hex. После научения разбору `argb(...)`/`clamp(...)` картина стала
полной — и хуже, чем ожидалось.

### 22.2 Что нашлось (посчитано, а не на глаз)

| Палитра | Пара | Было | Стало |
|---|---|---|---|
| Классический графит | `textHint` на пилюле | 2,62:1 | 4,66:1 |
| Классический графит | `textHint` на карточке | 2,65:1 | 4,76:1 |
| Классический графит | подпись активного чипа | 3,37:1 | 5,17:1 |
| Классический графит | «Удалить приложение» на карточке | 4,11:1 | 5,67:1 |
| Сакура × Нефрит | `textHint` на карточке | 3,32:1 | 5,06:1 |
| Сакура × Нефрит | подпись активного чипа | 4,09:1 | 5,45:1 |
| Кибер-Аниме | `textHint` на карточке | 3,06:1 | 6,66:1 |
| Кибер-Аниме | подпись активного чипа | 4,10:1 | 5,93:1 |
| Светлая | `textHint` на пилюле | 3,99:1 | 4,86:1 |
| Светлая | `textMuted` шторки на плитке | 4,25:1 | 6,09:1 |

Главный вывод: хуже всего были именно **подсказки** — самый мелкий текст в
приложении. В тёмной теме они давали 2,6:1, то есть читались как «серое пятно».

Замена подбиралась численно с сохранением оттенка, а не «потемнее вообще»:
например, у активного чипа синий `#2B8BFF` → `#2563EB`, у сакуры
`#D94680` → `#C22A6E`.

### 22.3 Конфликт, который нельзя решить цветом заливки

Отдельно пришлось разобраться с активным чипом. Требования противоречат друг
другу: чтобы белая подпись читалась, заливка должна быть тёмной (≤ ~0,175 по
яркости), а чтобы заливка выделялась на тёмной пилюле — светлой (≥ ~0,213).
Коридор есть только у узких оттенков, и при «плотной» непрозрачности пилюли
он сужается ещё сильнее.

Поэтому выбор показывается **рамкой** `chipActiveBorder`, которая в
`MainActivity` и так ставится активному чипу: она даёт 4,4–13:1 к пилюле во
всех стилях. Тест проверяет именно рамку по порогу 3:1 для нетекстовых
индикаторов, а заливку — по порогу 4,5:1 для подписи. Так оба требования
выполнимы одновременно и ни одно не подогнано под ответ.

### 22.4 Чтобы дефект не вернулся: тест считает настоящую палитру

Тест бесполезен, если проверяет копию цветов. Но в unit-тестах
`android.graphics.Color.argb()` возвращает 0 (в `build.gradle` включено
`unitTests.returnDefaultValues`), то есть посчитать палитру из `create()` было
нельзя — поэтому раньше её и не проверяли.

Решение: расчёт вынесен в `GlassTheme.createResolved(style, opacity)`, который
не обращается ни к `Prefs`, ни к `Color.argb` — используются собственные
`argb`/`clampLocal`. `create(styleMode, opacity, ornaments)` остался прежним
API и просто нормализует стиль через `Prefs.sanitizeVisualStyle` и вызывает
`createResolved`. На устройстве поведение не изменилось, а на JVM теперь
считается та же самая палитра.

`ContrastTest` вырос с 12 до 79 проверок: 4 стиля × 3 уровня непрозрачности ×
11 пар + регрессии конкретных дефектов. Среди пар — подсказка на карточке,
подложке и пилюле, второстепенный текст, текст неактивного чипа, подпись
активного чипа, рамка активного чипа, «опасное» действие и акцент.

Проверено, что тест действительно красный на прежних значениях: на старых
цветах он даёт 9 провалов в светлой теме, 15 в Кибер-Аниме, 17 в графите и 15
в Сакуре, а на новых — ноль.

### 22.5 Что осталось намеренно

* ~~**Кибер-Аниме и Сакура × Нефрит сейчас недостижимы.**~~ **Исправлено в
  §27:** стили доступны из настроек, `SimpleThemeTest` фиксирует обратное —
  `sanitizeVisualStyle` больше их не сворачивает.
* **Шторка светлой темы живёт на унаследованной тёмной палитре** (комментарий в
  коде: пока у каждого всплывающего окна нет отдельной проверенной светлой
  палитры). Переписывать её целиком в этом проходе не стал: правка контраста не
  должна незаметно менять внешний вид. Поднят только `TEXT_MUTED` (4,25 → 6,09),
  потому что он не дотягивал до порога.
* **124 жёстких цвета в `QuickShadeHelper`** остаются: это та же причина —
  шторка не следует светлой теме. Задача записана, но требует отдельного прохода
  по каждому всплывающему окну.

## 23. Итерация 6.0, седьмой проход: сплошная проверка на дефекты

В отличие от §22 (он про контраст), этот проход не был ограничен одной темой:
проверялось всё приложение целиком — гонки, утечки, жизненный цикл, цепочки
подтверждений, обработка ошибок, лимиты, работа с файлами, безопасность
манифеста и мёртвый код. Ниже — что действительно было дефектом, что
исправлено и что осталось сознательно.

### 23.1 Как искали

Не «чтением всего подряд»: 33 тысячи строк так не проверяются. Работали
грепы-утверждения по классам дефектов, а найденные места читались целиком:

| Что искали | Чем проверяли |
|---|---|
| Гонки в форматировании | поиск `SimpleDateFormat(` без локального экземпляра |
| Утечки потоков и обработчиков | `new Thread(`, `postDelayed` без парного `removeCallbacks`, `Handler` в полях |
| Утечки приёмников | каждый `registerReceiver` искали вместе с `unregisterReceiver` |
| Утечки узлов спецвозможностей | обход `AccessibilityNodeInfo` с `getChild()/getParent()` |
| Тихие падения | пустые `catch` и `catch (Throwable ignored)` без записи в журнал |
| Локаль | `String.format`, `toLowerCase`, `SimpleDateFormat` без `Locale` |
| Лимиты | длины строк, размеры JSON, число записей истории, размеры кэшей |
| Безопасность | манифест, `exported`, `Runtime.exec`, `WebView`, `SharedPreferences`, `PendingIntent` |
| Мёртвый код | поля, которые только читаются, и параметры, которые игнорируются |

`javalang` проверяет только синтаксис, `javac`/`gradlew` тогда были недоступны —
поэтому окончательным арбитром был CI (сборка + 4 джобы).

### 23.2 Найденные дефекты и что с ними сделано

#### 1. Отложенное подтверждение PIN могло выполнить чужое действие

Самое серьёзное. На Android 8–10 (и на прошивках без рабочей биометрии)
подтверждение уходит в системный экран PIN через `KeyguardManager`, а ответ
приходит отдельным `onActivityResult`. Действие, ради которого запрашивалась
проверка, хранилось в **одном поле активности** `pendingPrivateSpaceAction`,
которое:

* обнулялось при каждом новом запросе — отмена оставляла «висящее» действие;
* не снималось на большинстве путей отказа (`BiometricPrompt` вернул
  `HW_UNAVAILABLE`, активность уже закрывается, запрос вообще не стартовал);
* переиспользовалось четырьмя разными сценариями (скрытые приложения, экспорт
  копии, импорт копии, выключение защиты скрытых).

Последствие: подтвердив PIN для скрытых приложений, можно было получить запуск
**экспорта защищённой копии** — то есть другой сценарий с другим уровнем
доступа. Это дефект приватности, а не косметика.

Исправлено: пара «успех/отмена» теперь принадлежит самой проверке —
`PendingAuthAction` (новый класс, 80 строк с комментариями). Правила:

* `set()` заменяет предыдущий запрос — ответ второго не выполнит первый;
* `deliver()` применяет ответ **ровно один раз** и всегда снимает ожидание;
* `clear()` вызывается на всех путях отказа через единый `finishWithError()`,
  а также в `onDestroy` активности;
* колбэк выполняется вне блокировки (он может снова запустить проверку).

Проверено тестом (`Audit60Tests`, 14 проверок): повторный ответ не выполняет
действие второй раз, второй запрос отменяет первый, исключение внутри действия
не оставляет ожидание висеть.

#### 2. Аварийный экран зацикливался

`SafeModeActivity` предлагает «Попробовать снова». Кнопка перезапускала
`MainActivity`, тот видел свежую отметку сбоя от `CrashGuard` и **снова**
открывал аварийный экран. Если стол действительно не строится, пользователь
попадал в бесконечный цикл «Домой → аварийный экран → Попробовать снова», и
выйти можно было только через другую кнопку.

Исправлено: аварийный экран показывается один раз за запуск процесса
(`startedInSafeMode`), флаг сбрасывается после успешного показа рабочего стола.
Второй и последующие запуски после сбоя идут обычным путём — то есть
«Попробовать снова» действительно пробует, а не возвращает тот же экран.

#### 3. Декоративные уголки не рисовались никогда

`GlassTheme.createResolved` начинался с `boolean orn = false;`, а третий
аргумент `create(style, opacity, ornamentsEnabled)` **игнорировался**. В
результате:

* свитки Дунхуа в Сакуре и HUD-скобы в Кибер-Аниме не появлялись ни разу;
* настройка `Prefs.isAnimeOrnamentsEnabled()` (по умолчанию включена) была
  мёртвой — её никто не читал;
* `MainActivity` передавал `false` в двух местах, то есть даже исправленный
  параметр ничего бы не изменил.

Исправлено в три шага: `create(...)` передаёт запрос в `createResolved(...)`,
`MainActivity` передаёт фактическую настройку, орнаменты включаются для стилей,
где у них есть цвет (`safeStyle != 3`). У классического графита уголков нет по
определению: `ORNAMENT_COLOR = 0x00000000`, рисовать нечем.

Честная оговорка: это **изменение внешнего вида** для Сакуры и Кибер-Аниме.
На момент правки оба стиля были недостижимы (см. §22.5), теперь они включены
(§27) и уголки видны сразу: это и было задумано.

#### 4. Последняя запись журнала могла не сохраниться

`Diagnostics.record()` писал на диск не чаще, чем раз в 300 мс, и только **при
следующем** сбое. Если сбой был один (а он и бывает один), а процесс после него
умирал, запись оставалась только в памяти и терялась — ровно та запись, которую
и нужно увидеть при разборе.

Исправлено: страховочный отложенный сброс через 5 с плюс принудительный
`flushNow()` в четырёх точках, где процесс может исчезнуть — `onTrimMemory`,
`onDestroy` активности, показ аварийного экрана, экран аварийного режима.
`Handler` создаётся лениво, чтобы статический журнал не падал в JVM-тестах.

#### 5. `LruCache.clear()` не существует

Падение компиляции (`QuickShadeHelper:388`), поймано CI. `android.util.LruCache`
очищается только через `evictAll()`. Исправлено; вывод записан в §23.5, потому
что это типовая ошибка при замене `HashMap` на `LruCache`.

### 23.3 Что проверено и оказалось корректным

Чтобы отчёт не выглядел как «нашли пять багов» без объёма работы — вот что
проверялось и претензий не вызвало:

* **Манифест.** `allowBackup=false`, `usesCleartextTraffic=false`, нет
  `INTERNET` (§29.5), `exported=true` только у `MainActivity` (HOME/LAUNCHER) и у
  `DoxaizLockService` (требует системного `BIND_ACCESSIBILITY_SERVICE`).
  `PendingIntent` в проекте нет вообще.
* **Опасные API.** Ноль `Runtime.exec`, `ProcessBuilder`, `WebView`,
  `SQLiteDatabase`, `sendBroadcast`, `setAccessible`, `ObjectInputStream`.
  Единственный `Class.forName` — изолированный фоллбэк расширения шторки.
* **Приёмники.** Все четыре регистрации (`AnimeParticlesView`,
  `DoxaizLockService`, два в `MainActivity`) имеют парный `unregister` с
  проверкой флага и `try/catch`: повторный вызов не роняет.
* **Потоки.** Все семь `new Thread` — daemon либо с именем и обязательным
  завершением; `AnimeBackdropView.destroy()` делает `shutdownNow()`, все
  фоновые пулы репозитория закрываются в `AppRepository.destroy()`.
* **Обработчики.** Каждый `postDelayed` в `MainActivity`, `DynamicBarHelper`,
  `HeadsUpBannerHelper`, `DesktopPagerView`, `DoxaizLockService` имеет парный
  `removeCallbacks` или `removeCallbacksAndMessages(null)` в destroy/detach.
* **Спецвозможности.** `findAndClickClearAll` освобождает каждый узел через
  `recycleNode` (с проверкой SDK 33) и ограничивает обход глубиной 12 и 180
  узлами — накопительной утечки нет.
* **Ввод-вывод.** `IconDiskCache.save` пишет во временный файл с уникальным
  суффиксом и считает файл только после `renameTo`; экспорт и импорт копии —
  `try-with-resources`; импорт читает не более 512 КБ и проверяет лимиты
  структуры до применения.
* **Локаль и числа.** Ноль `String.format`/`toLowerCase` без `Locale`; все
  шесть `parseInt/parseLong` в `try/catch`.
* **Кэши и история.** `iconCache` — `LruCache` с `sizeOf` по
  `getAllocationByteCount`; уведомления — 40 карточек и 100 записей истории;
  журнал сбоев — 40 записей, сообщение 120 символов; журнал запусков — 80
  приложений. Всё ограничено.
* **Служба спецвозможностей.** Все `GLOBAL_ACTION_*` с проверками SDK и
  `instance`; оверлей снимается `removeViewImmediate` с флагом, `cleanup()`
  вызывается и из `onUnbind`, и из `onDestroy` (повторный вызов безопасен).

### 23.4 Что осталось и почему

* **`AppRepository.snapshot()` и `VectorGlyphs`** сначала показались вызовом
  несуществующего метода — оказалось, `LruCache` его имеет. Записано, чтобы
  при следующей проверке не искать заново.
* **`MemoryHelper.boostRam`** перечисляет все сторонние приложения и вызывает
  `killBackgroundProcesses` для каждого. Для системы это законно и она сама
  решает, кого убивать, но список из ~200 Binder-вызовов — не «мгновенная»
  операция. Вызов уже вынесен в фоновый поток; дальше нужно сузить список до
  реально работающих пакетов, а это отдельная задача с проверкой на устройстве.
* **`targetSdk 34`, debug-подпись, журнал в открытом `SharedPreferences`** —
  известные ограничения сборки, а не дефекты кода (§21).
* **Кибер-Аниме и Сакура были недостижимы — теперь доступны** (§27); шторка
  светлой темы живёт на тёмной палитре, 124 жёстких цвета в
  `QuickShadeHelper` — перенесено из §22.5: это решения о продукте, а не
  ошибки.

### 23.5 Выводы на будущее

* При замене `HashMap` на `LruCache` проверять **все** вызываемые методы
  (`get`/`put`/`remove`/`evictAll`), а не только объявление поля. CI ловит это
  за 26 секунд, но только если на ветке действительно запускается сборка.
* Отложенное действие нельзя хранить в поле активности: активность
  пересоздаётся, а системный диалог может вернуться позже. Владение должно быть
  у того, кто запрос создал.
* Параметр, который никуда не передаётся, — не «на будущее», а мёртвый код:
  он маскирует отсутствие функции (так и вышло с орнаментами и с настройкой).
* Журнал сбоев бесполезен, если сбрасывается только «при следующем сбое».

### 23.6 Проверки

`tests/Audit60Tests.java` — добавлено 14 проверок `PendingAuthAction`
(всего в наборе 85 проверок, 16 методов — вместе с обрезкой чужих строк,
пределом набора «скрытых из Недавних» и расчётом учёта трафика; см. §23.7 и §23.9). `ContrastTest` (79) не менялся. Обе группы идут в
JVM-джобе CI через `LauncherChecksTest`.

### 23.7 Что нашлось во второй половине прохода

После слияния первых правок в `main` (PR #18) аудит продолжался по тем же
категориям, но с упором на **данные из внешнего мира**: чужую базу оболочки,
чужой файл копии и собственные настройки, которые пишутся на каждое действие.

#### 6. Импорт читал базу чужой оболочки без ограничений

`LayoutImporter.readFavoritesCursor()` читал курсор `ContentProvider` **до
конца**: `while (c.moveToNext())` без предела, а каждая строка складывалась в
список целиком, включая подпись и `intent` произвольной длины.

Провайдер принадлежит другому приложению, и его ответ никто не ограничивает:
битая база или чужой провайдер с тем же именем authority (такое имя может
занять любое приложение) давал список на сотни тысяч строк — то есть OOM в
фоновом потоке импорта, а длинная подпись дальше попадала в модель стола и в
сохраняемый JSON раскладки.

Исправлено: предел `MAX_IMPORT_ROWS = 2000` (реальная раскладка — меньше 300
строк: 8 страниц × 24 иконки + док + папки) и обрезка строк на входе
(`truncateForImport`: 256 символов для подписи, 2048 для `intent`). Предел
проверяется тестом на то, что он **не режет** настоящую раскладку — иначе
импорт молча терял бы иконки.

#### 7. Набор «скрытых из Недавних» рос без предела

`Prefs.markRecentPackageDismissed()` дописывал пакет в JSON и никогда его не
убирал. Каждый свайп по карточке в «Недавних»:

* увеличивал набор (после десятков установок и удалений — мусор навсегда);
* перечитывал и перезаписывал его целиком на следующем свайпе.

Старые записи бесполезны: они сравниваются со временем запуска, а такие
запуски давно вне списка. Добавлен предел `MAX_DISMISSED_PKGS = 200` с
сохранением самых свежих записей. Логика вынесена на обычную `Map`
(`Prefs.trimDismissed`), чтобы её можно было проверить в JVM-тестах: `org.json`
в unit-тестах — заглушка, и через JSON это не проверяется. Тест заодно
фиксирует, что исходная карта не меняется (её отдаёт горячий путь настроек).

### 23.8 Итог второго прохода

| Дефект | Класс | Последствие |
|---|---|---|
| Чужое действие при подтверждении PIN | приватность | подтверждение для одного раздела выполняло другое действие |
| Цикл аварийного экрана | доступность | «Попробовать снова» возвращало тот же экран бесконечно |
| Орнаменты не рисовались | мёртвый код | настройка и параметр игнорировались, стили теряли вид |
| Журнал не досылался на диск | диагностика | причина сбоя исчезала после перезапуска |
| `LruCache.clear()` | компиляция | сборка не собиралась вовсе |
| Импорт без лимитов | устойчивость/OOM | чужая база роняла фоновый поток |
| Набор «скрытых из Недавних» без предела | накопление | мусор в настройках, лишняя запись на каждое действие |

Всё исправлено и покрыто проверками (`Audit60Tests` — 79 проверок,
`ContrastTest` — 79, CI — 4 джобы, включая эмулятор API 34).

### 23.9 Третья часть: код, который никто не вызывал

После лимитов проверил обратную сторону — не «слишком много данных», а
**ничего не происходит**. Сканер искал объявленные методы, которые не
вызываются ни разу во всём проекте (включая `tests/`). Из 176 кандидатов,
найденных грубой эвристикой, реальных оказалось 8.

#### 8. Учёт трафика существовал, но не работал

`Prefs.updateAndReadTrafficBytes()` считал суточный и месячный расход по
дельтам `TrafficStats` — и **не вызывался ниоткуда**. То есть панель сети
показывала оценку канала (`LinkDownstreamBandwidthKbps`), а фактический
расход не считался и не выводился ни в одном экране.

Исправлено: учёт перенесён в `NetworkQualityHelper` — туда, где уже читается
состояние сети, так что **ни одного лишнего IPC** не добавилось. Условия:

* запись в `SharedPreferences` — не чаще раза в час и только при изменении
  (считать трафик на каждый кадр и писать настройки на каждый кадр — разные
  вещи);
* расчёт вынесен в чистый `nextTrafficTotals()` и покрыт тестом: первый замер,
  обычная дельта, сброс счётчика после перезагрузки, аномальный скачок
  (> 50 ГБ за час) и битые входные значения;
* в настройках сети появилась строка «Трафик: за сутки … • за месяц …» — иначе
  оживлённый учёт остался бы невидимым.

#### 9. Мёртвые настройки и методы

Удалены методы, которые не вызывались ни разу:
`setShadeTiles` (заменён `setShadeTilesCsv`), `clearAppUsage`,
`setCustomSectionsRawJson` (импорт копии идёт через
`setCustomSectionsRawJsonForImport`), `setHiddenStdCategoriesRaw`.
Оставленный мёртвый метод опаснее отсутствующего: он выглядит как работающая
возможность.

Отдельно — **частицы и орнаменты**:

* `AnimeParticlesView` (343 строки) не добавляется в дерево видов ни в одном
  месте, то есть слой частиц не рисуется вообще. Настройки
  `anime_particles` при этом существовали, но и их никто не читал.
* `isAnimeOrnamentsEnabled()` теперь действительно используется (см. §23.2,
  п. 3), а вот сеттер `setAnimeOrnamentsEnabled` удалён: выключателя в
  интерфейсе нет, и «настройка», которую невозможно изменить, — обман.

Сам класс `AnimeParticlesView` **не удалён**: это готовый слой с проверенной
логикой (`shouldAnimate` покрыт `V52Tests`), и вопрос «включать ли частицы» —
решение о продукте, а не уборка мусора. В коде оставлен комментарий, что слой
сейчас не подключён.

### 23.10 Что это дало в сумме

| | Первый проход (§23.2) | Вторая половина (§23.7, §23.9) |
|---|---|---|
| Дефекты | 5 | 4 |
| Класс | приватность, доступность, мёртвый код, диагностика, компиляция | OOM-устойчивость, накопление данных, неработающая функция, мёртвый код |
| Проверок добавлено | 14 | 12 |

Итог по набору: `Audit60Tests` — **85 проверок** (16 методов), `ContrastTest` — 79.

## 24. Проверка на живом устройстве: два дефекта из отзыва

Отзыв после установки APK с релиза: рабочий стол открывается нормально,
`«свайп вверх для всех приложений сильно багается и не открывается нормально»`,
а при включении службы спецвозможностей Android показывает диалог «Настройки с
ограниченным доступом». Это две разные темы: жест каталога проверяется в JVM
(§24.3), а restricted settings зависит от Android/прошивки и требует проверки
на телефоне (§26); JVM-тест не может подтвердить системный переключатель.

### 24.1 Каталог закрывался тем же жестом, которым его открывали

**Причина.** Обработчик касаний `MainActivity.dispatchTouchEvent` держит ветку
рабочего стола и ветку каталога. Каталог открывается свайпом вверх по столу:
`ACTION_DOWN` такого жеста приходит, когда активен рабочий стол, а каталог
появляется уже во время движения. Дальше координаты начала жеста в ветке
каталога (`drawerDragDownStartX/StartY`) оставались от прошлого раза или
нулевыми, `dy = rawY - 0` равнялось всей высоте экрана, условие закрытия
(`dy > 22dp`, вертикально) выполнялось немедленно — и контейнер уезжал вниз
вместе с пальцем. Итог: список приложений появлялся на один кадр, уезжал вниз
и закрывался, анимации накладывались друг на друга. Внешне это и есть
«сильно багается».

**Исправление.**

* Флаг `drawerDragDownArmed` — жест закрытия разрешён только если в ветке
  каталога был свой `ACTION_DOWN`. Сбрасывается при смене экрана, закрытии и
  завершении жеста.
* Правило вынесено в `GestureRules.allowsDrawerDragDown(...)`: проверяются и
  «свой» `ACTION_DOWN`, и направление, и минимальная длина, и положение списка.
  Это позволяет проверять его без телефона.
* `openDrawer()` и `showScreen(SCREEN_DRAWER)` сбрасывают остатки прошлого
  жеста (`translationY`, `alpha`, отменяют незавершённую анимацию) — раньше
  повторное открытие могло начать анимацию «из середины» и выглядело рывком.
* Открытие из дока и открытие свайпом ведут себя одинаково: один и тот же
  `openDrawer()` без второго пути.

### 24.2 «Настройки с ограниченным доступом»

**Что подтверждает скриншот.** Диалог показывает Android при попытке включить
службу Doxaiz. Он принадлежит системным настройкам; это не доказывает, что
причина — ошибка лаунчера или конкретная OEM-прошивка. Ограничение может быть
связано со способом установки APK, а точная версия Android и доступность пункта
«Разрешить ограниченные настройки» на момент исходного отчёта не были известны.
Подробная проверка и текущие действия записаны в §26 и §30.

**Что исправлено в коде.** Обычное приложение больше не опрашивает закрытый
app-op `ACCESS_RESTRICTED_SETTINGS`; вместо непроверенного Intent на конкретный
пункт открываются сведения о Doxaiz, а пользователь вручную проверяет пункт,
если он есть. Экран службы и общий список спецвозможностей остаются отдельными
переходами. Наличие конкретного меню и результат включения не считаются
проверенными без устройства.

Пути помощи доступны из карточки «Готовность системы», настроек лаунчера и
панели шторки Doxaiz. Жесты запускают нужные системные экраны через
`AccessibilitySetup.open`; их поведение может зависеть от прошивки.

### 24.3 Проверки

`tests/GestureRulesTests.java` — 14 проверок: чужой `ACTION_DOWN` каталог не
закрывает; обычный свайп вниз закрывает; горизонтальное движение, дрожание,
движение вверх и жест из середины прокрученного списка — не закрывают; свайп
вверх по столу по-прежнему открывает каталог. Набор добавлен в
`LauncherChecksTest.drawerGestureRules`, то есть падение валит `./gradlew test`.

### 24.4 Что осталось

* На конкретной прошивке нужно проверить наличие пункта ограниченных настроек,
  поведение перехода к сведениям о приложении и фактическое включение службы.
  Скриншот подтверждает системный диалог, но не заменяет такую проверку.
* Если прошивка не поддерживает адрес экрана службы, код использует общий
  список спецвозможностей; это фолбэк, а не подтверждение работы на Infinix.

## 25. Рабочий стол из одной страницы: убрать «ловушку», а не спрятать

Отзыв: «убери зацикленный рабочий стол или сделай настройку в настройках».

### 25.1 Что было

Настройка «Зацикленный свайп страниц» существовала (`prefs.isLoopHomePages()`,
по умолчанию **включена**), но:

* применялась к пейджеру только внутри `applyTheme()`. То есть после выключения
  до следующего пересоздания темы страницы продолжали ходить по кругу;
* при **одной** странице смысла не имела вовсе: `computeTargetPage` возвращал 0,
  но `onTouchEvent` всё равно тянул экран в резиновый оттяг, а зацикливание
  пыталось «перепрыгнуть» страницу саму на себя. Человек видел, что экран
  реагирует, но не листается, — и читал это как «зациклился рабочий стол»;
* на месте точек страниц при одной странице оставалось пустое место, без
  объяснения.

### 25.2 Что сделано

| Что | Где |
|---|---|
| Настройки прокрутки применяются сразу при создании пейджера, а не только из `applyTheme()` | `MainActivity.buildHomeLayer` |
| Одностраничная подсказка вместо пустого места под сеткой: «Страница одна · свайп вбок не листает · + добавить страницу»; тап открывает диалог с кнопкой «Добавить страницу» | `updateSinglePageHint`, `showSinglePageHintModal`, `addEmptyPageAtEnd` |
| Пункт «Страницы рабочего стола» в настройках («N из 8») — менеджер страниц стал доступен из настроек, а не только щипком и долгим нажатием | `showPageManagerModal` |
| Описание переключателя говорит, что происходит при выключении («на краю свайп просто возвращает назад»), а при одной странице честно пишет, что листать нечего | настройки, раздел «Оформление» |
| Подсказка не появляется, если точки страниц отключены вручную | `updateSinglePageHint(0)` |

Зацикливание **не выключено принудительно**: это осознанная настройка, у неё
есть пользователи, и с двумя и более страницами она работает как задумано.
Убрана ловушка — поведение на одной странице и предсказуемость переключателя.

### 25.3 Проверки

`tests/PagerRulesTests.java` — 22 проверки на `DesktopPagerView.computeTargetPage`
и `isLoopWrapTransition`:

* одна страница — свайп влево, вправо и протягивание возвращают ту же страницу
  при включённом и выключенном зацикливании; перехода через край не бывает;
* зацикливание включено — последняя ↔ первая страница;
* зацикливание выключено — на краях остаёмся на месте, внутри диапазона
  переходы работают;
* медленное протягивание решает по расстоянию, быстрое — по скорости;
* переход через край помечается только на краях и только по направлению жеста.

Набор включён в `LauncherChecksTest.pagerScrollRules`: падение валит
`./gradlew test`, то есть CI.

### 25.4 Что осталось

* «Ловушка» на одной странице убрана словами и подсказкой, но сам жест вбок
  по-прежнему даёт небольшой резиновый оттяг (наглядно показывает, что
  листать некуда). Убирать оттяг полностью — вопрос ощущений, решается на
  устройстве.
* Если человек выключил зацикливание, но оставил одну страницу, подсказка
  остаётся: она про число страниц, а не про настройку.

## 26. «Настройки с ограниченным доступом»: диагностика недоступного переключателя

### 26.1 Что подтверждают материалы

На одном из скриншотов Android показывает системный диалог «Настройки с
ограниченным доступом», когда пользователь пытается включить службу Doxaiz.
Это штатная защитная мера Android 13+ для некоторых способов установки, но
по одним скриншотам нельзя установить версию Android, точную категорию источника
установки или состояние app-op на всех прошивках.

Проверка `ACCESS_RESTRICTED_SETTINGS` из обычного приложения может завершиться
`SecurityException` (`verifyIncomingOp`, отсутствуют `MANAGE_APPOPS`,
`GET_APP_OPS_STATS`, `MANAGE_APP_OPS_MODES`). Это видно в журнале диагностики
на скриншоте и согласуется с ограниченным чтением app-op. Поэтому приложение
не должно опрашивать этот режим и записывать ожидаемый отказ как дефект.

### 26.2 Что было не так в Doxaiz

Часть путей вела прямо в список специальных возможностей, где переключатель
остаётся серым, если Android применил restricted settings. Другой путь использовал
непроверенное для сторонних приложений действие
`android.settings.APP_RESTRICTED_SETTINGS`; публичная стабильность этого Intent
не подтверждена. Ещё одна проблема — диагностический опрос закрытого app-op
выдавал `SecurityException` при открытии экрана.

### 26.3 Что изменено

| Что | Где |
|---|---|
| На Android 13+ статус app-op считается неизвестным; запрещённый запрос больше не вызывается | `RestrictedSettingsFix.isUnrestricted` |
| Переход открывает публичный экран сведений о Doxaiz; конкретный пункт меню пользователь ищет вручную, если прошивка его показывает | `AccessibilitySetup.restrictedSettingsIntent` |
| Текст объясняет возможную связь с установкой APK, но не заявляет, что источник доказывает статус | `AccessibilitySetup.restrictedSettingsReason`, `InstallSource` |
| В модальном окне разъяснён неизвестный статус; длинный контент прокручивается | `MainActivity.showRestrictedSettingsHelp` |
| Shizuku предлагает выполнить команду, но приложение сообщает только об успешном завершении команды и просит проверить переключатель | `RestrictedSettingsFix`, `MainActivity.applyRestrictedSettingsFix` |
| Инструкция в README отделяет ручную проверку, ADB-команду и возможную переустановку через ADB | README, раздел «Если служба не включается» |

### 26.4 Что осталось проверить на устройстве

* Есть ли пункт «Разрешить ограниченные настройки» в сведениях о Doxaiz на
  конкретной версии Android/XOS, и активируется ли служба после его применения.
* Срабатывает ли кнопка `ACCESSIBILITY_DETAILS_SETTINGS` в конкретной прошивке;
  если нет, используется общий список спецвозможностей/сведения о приложении.
* Для Shizuku и `adb install` результат проверяется визуально в Android Settings:
  приложение не может прочитать закрытый app-op и не гарантирует поведение OEM.
* Версия Android/XOS, точная модель HOT 50 и конкретные действия, которые не
  работают, пока не подтверждены пользователем.


## 27. Стили Сакуры и Кибер-Аниме были недостижимы

### 27.1 В чём был дефект

`Prefs.sanitizeVisualStyle` пропускал только два значения:

```java
return style == STYLE_CLASSIC_LIGHT ? STYLE_CLASSIC_LIGHT : STYLE_CLASSIC_DARK;
```

То есть «Сакура × Нефрит» и «Кибер-Аниме Неон» при любом сохранении
превращались в «Классический графит». Палитры для них написаны полностью
(`GlassTheme.createResolved`, три уровня непрозрачности), проверены
`ContrastTest` — и при этом недостижимы: в интерфейсе выбора было ровно два
чипа, «Тёмная» и «Светлая». Функция, которую невозможно включить, — тот же
класс дефекта, что мёртвая настройка: код есть, результата нет.

### 27.2 Что сделано

* `sanitizeVisualStyle` сохраняет все четыре стиля; «мусор» на входе
  по-прежнему приводится к графиту.
* В «Внешний вид → Тема оформления» четыре чипа: **Графит · Светлая · Сакура ·
  Кибер**. Сопоставление индексов чипов и `Prefs.STYLE_*` вынесено в
  `visualStyleChipIndex` / `styleFromChipIndex`.
* Выбор темы теперь сразу пересобирает настройки: подписи и подложки нового
  стиля видны без выхода с экрана.
* Цвета палитр не менялись — они уже проходили пороги контраста.

### 27.3 Проверки

* `SimpleThemeTest`: Сакура и Кибер больше не сворачиваются в графит; «мусор»
  (`-1`, `999`) приводится к графиту — как и раньше.
* `ContrastTest` (79 проверок) — единственное условие допуска новой палитры в
  выбор темы: 4 стиля × 3 уровня непрозрачности × 11 пар, все пороги WCAG
  (4,5:1 для текста, 3:1 для рамки выделения). Прогонялся и независимым
  расчётом на тех же цветах — расхождений нет.
* Орнаменты (свитки Дунхуа, HUD-скобы) теперь видны сразу: параметр
  орнаментов действует для всех стилей, кроме графита (там рисовать нечем).

### 27.3а Почему это не включили раньше: решение 5.5 и что изменилось

`V52Tests` прямо фиксировал: «С STYLE_SAKURA_JADE/STYLE_CYBER_ANIME больше не
оформление, а внутренние id палитр; допустимы только CLASSIC_DARK и
CLASSIC_LIGHT». То есть недостижимость была **осознанным решением 5.5**, а не
забывчивостью, и первый прогон CI на этой ветке упал именно на нём — тест
сработал как надо.

Решение пересмотрено осознанно, а не «чтобы тест позеленел». Проверено, что
для включения всё готово:

* палитры — все поля `GlassTheme` заполнены для обоих стилей
  (`createResolved`);
* контраст — 4 стиля × 3 уровня непрозрачности × 11 пар проходят `ContrastTest`
  (79 проверок), включая 4,5:1 для текста и 3:1 для рамки выделения;
* встроенные обои и подложка различают стили (`AnimeBackdropView`);
* орнаменты и декор рисуются для всех стилей, кроме графита
  (`AnimeStyleDrawable`, `makeStyledCard`);
* частицы для этих стилей не подключены (`AnimeParticlesView`) — но это
  отдельная известная особенность, а не препятствие: стиль работает и без них.

`V52Tests` обновлён с комментарием о причине, `SimpleThemeTest` дополнен
проверкой, что стили больше не сворачиваются. Если стили окажутся не готовы
на устройстве, откат — одна строка в `sanitizeVisualStyle`.

### 27.4 Что осталось

* Шторка светлой темы по-прежнему живёт на унаследованной тёмной палитре:
  переносить её на светлую — отдельное решение с отдельной проверкой контраста
  каждого всплывающего окна (см. §22.5).
* 124 жёстко заданных цвета в `QuickShadeHelper` не переведены на палитру
  темы — это следующая крупная задача, а не побочный эффект этой правки.

## 28. Шторка теперь следует активной теме (акцентные элементы)

### 28.1 Что было не так

В `QuickShadeHelper` акцентные элементы были залиты литералами синего графита:

| Литерал | Где | Сколько |
|---|---|---|
| `0xFF93C5FD` | подписи и иконки действий («Очистить всё», «+15 мин», «+1 ч», быстрый ответ, значок стопки) | 7 |
| `0xFF60A5FA` | «Свернуть», «Ответить», значок истории | 4 |
| `0x2E2B8BFF` / `0x382B8BFF` | плашки «Отменить», чип стопки, поле ответа, кнопка ответа | 4 |
| `0xFFDBEAFE` | подпись на плашке действия | 2 |

До 6.0 это было незаметно: Сакура и Кибер сворачивались в графит (§27). После
того как стили стали доступны, шторка в них осталась **чужой по цвету**:
розовая тема с синими ссылками и синей плашкой «Отменить». Это и есть та
«унаследованная палитра», которую §22.5 откладывал.

### 28.2 Что сделано

* В `GlassTheme` добавлено живое поле `ACCENT_SOFT_BG` — полупрозрачная
  подложка акцентного действия, со своим значением для каждого стиля:
  графит `0x252B8BFF`, светлая `0x222B8BFF`, сакура `0x26E94D8A`,
  кибер `0x2600D4FF`.
* Все 11 «синих» подписей и иконок шторки переведены на
  `GlassTheme.ACCENT_BLUE`, 4 подложки — на `ACCENT_SOFT_BG`, подписи на
  плашках — на белый (как подпись активного чипа в палитре).
* Акцентная полоска непрочитанных и заливка кнопки ответа тоже взяты из
  палитры, а не из литерала.

Было 124 литерала цвета, стало 110. Остальные — нейтральные серые и белые
разной прозрачности (`0xCCFFFFFF`, `0xFF8E9098`, `0xFFB0B3BC`), которые
одинаково работают во всех четырёх тёмных поверхностях; их перевод — отдельная
задача с проверкой каждого экрана, а не механическая замена.

### 28.3 Проверки

`tests/QuickShadeColorsTest.java`:

* у каждого стиля своя подложка акцента и она отличается от графитовой;
* акцент на своей подложке — не меньше 3:1 (индикатор/крупный текст);
* акцент на фоне шторки — не меньше 3:1;
* белая подпись на плашке действия — не меньше 4,5:1;
* подложка не полностью прозрачная (иначе плашка «Отменить» визуально исчезает).

Набор подключён в `LauncherChecksTest.quickShadeFollowsTheme` — падение валит
`./gradlew test`.

Цифры (расчёт по WCAG, те же формулы, что в `Legibility`):

| Стиль | акцент на подложке | акцент на шторке | белый на подложке |
|---|---|---|---|
| графит | 4,38:1 | 6,24:1 | 14,74:1 |
| светлая | 4,46:1 | 6,24:1 | 14,74:1 |
| сакура | 4,20:1 | 5,61:1 | 14,95:1 |
| кибер | 7,46:1 | 11,27:1 | 13,21:1 |

### 28.4 Что осталось

* Шторка светлой темы по-прежнему на унаследованной тёмной палитре
  (`SHADE_BG = 0xFF000000` и тёмные плитки) — это осознанное решение, чтобы
  каждое всплывающее окно не перекрашивать вслепую (§22.5). Теперь шторка
  хотя бы следует акценту выбранного стиля.
* 110 нейтральных литералов можно свести к `TEXT_SECONDARY` / `TEXT_MUTED` /
  белому с прозрачностью, но это требует просмотра каждого экрана шторки:
  механическая замена поменяет иерархию текста.

## 29. Качество сети: почему «улучшение» не работало и что теперь честно

### 29.1 Найденный дефект

`ConnectivityManager.reportNetworkConnectivity(Network, boolean)` — единственный
непубличный по смыслу API, которым лаунчер может попросить систему перепроверить
канал. Он требует `CHANGE_NETWORK_STATE` (protection level **normal**, выдаётся
при установке) **либо** права `Settings.System.canWrite`.

В манифесте был объявлен только `ACCESS_NETWORK_STATE`. Значит:

1. каждый вызов `reportNetworkConnectivity()` бросал `SecurityException`;
2. исключение проглатывалось `catch (Throwable ignored)`;
3. наружу возвращался `false`, и интерфейс говорил «система не подтвердила»
   или «канал не отвечает».

Итог: функция «улучшение сети» не срабатывала **ни разу**, а сообщения были
правдоподобными. Ошибку нельзя было заметить глазами — только по коду. Это тот
же класс дефекта, что мёртвый учёт трафика: метод есть, вызов есть, результата нет.

### 29.2 Что сделано

* `CHANGE_NETWORK_STATE` объявлен в манифесте.
* `triggerSystemReprobeDetailed()` возвращает не `boolean`, а причину:

  | Результат | Когда | Текст для человека |
  |---|---|---|
  | `ACCEPTED` | запрос принят, сеть валидна | «Канал перепроверен: сеть активна» |
  | `NO_EFFECT` | запрос ушёл, сеть не ответила | «Перепроверка не помогла…» |
  | `NO_NETWORK` | активной сети нет | «Активной сети нет» |
  | `NO_PERMISSION` | нет права (проверяется до вызова) | «…включите „Изменение настроек“» |
  | `UNSUPPORTED` | прошивка отклонила вызов | «Прошивка не поддержала…» |

* Отдельные `catch` на `SecurityException` и `Throwable`: отзыв права после
  проверки не выдаётся за «нет эффекта».
* При `NO_PERMISSION` приложение открывает экран «Изменение настроек» для пакета —
  текст без кнопки человеку не помогает.
* Отказ запоминается на сеанс: автоцикл не пишет одно и то же в журнал каждые
  10 секунд и не будит систему впустую. После выдачи права флаг снимается.

### 29.3 Авто-улучшение — только для мобильной сети

Первая версия этой ветки лечила «слабый Wi-Fi» по дБм: пороги −82/−76 (на 5 ГГц
на 4 дБ ниже) плюс настройка чувствительности ±6 дБ. **Эта логика удалена.**

Почему она была неправильной:

1. `reportNetworkConnectivity()` не усиливает сигнал Wi-Fi — сила сигнала зависит
   от роутера и расстояния, а перепроверка лишь просит систему заново оценить
   канал;
2. на прошивках с «умным» переключением (Transsion/MIUI/One UI) частая
   перепроверка Wi-Fi заставляет телефон уводить трафик на LTE и обратно — то
   есть делает связь **хуже**, а не лучше;
3. порог в дБм без замеров — угадывание. Замеры, профили операторов и
   DNS-тесты живут в Net Optimizer (§29.5).

Что осталось в лаунчере — `autoReprobeAction()`, чистая функция с тестом:

| Условие | Действие |
|---|---|
| авто-улучшение выключено или сети нет | ничего |
| канал не валиден (залипание), мягкий режим | перепроверить |
| канал не валиден, сбалансированный/активный | перепроверить + предложить переключиться |
| активна мобильная сеть, уровень ≤ 1 из 4 | перепроверить (дальше решает система) |
| активна мобильная сеть, уровень > 1 или нет данных | ничего |
| **любое состояние Wi-Fi (кроме залипания)** | **ничего** |

Уровни берутся у системы: мобильная — `NetworkCapabilities#getSignalStrength()`
(API 29+), Wi-Fi — `WifiInfo#getRssi()` через `TransportInfo`, оба переводятся в
0..4 (`signalStrengthToLevel`, `rssiToLevel` — тоже проверяются тестом). ДБм
остаётся только для показа в диагностике.

Настройки «Контроль слабого Wi-Fi» и «Чувствительность» удалены из `Prefs` и
`BackupHelper`: оставлять геттеры, которые читают мёртвые ключи, значит
показывать настройку, которая ничего не меняет.

### 29.4 Журнал между запусками

`MAX_LOG_EVENTS` было 6 и жило только в памяти. Теперь 20 событий пишутся в те же
`SharedPreferences` отдельными ключами (строка на событие, поля через табуляцию —
табуляция и перевод строки вычищаются, поэтому формат не ломается). Загрузка с
диска ленивая и обязательно происходит **до** записи нового события, иначе
сохранённая история была бы затёрта одной строкой. Кнопка «Сбросить» стирает и
диск, иначе история возвращалась бы после перезапуска.

### 29.5 Замер скорости — не в лаунчере (решение пользователя)

Сначала планировалось добавить `INTERNET` и мерить задержку DNS+TCP прямо в
лаунчере. Решение изменено: пользователь делает отдельное приложение
[Net Optimizer](https://github.com/Doxaiz) (профиль автора),
и лаунчер остаётся без `INTERNET`.

Поэтому:

* `INTERNET` в манифест **не добавлен** (был добавлен и удалён в этой же ветке);
* `NetworkProbe` удалён — замер задержки в лаунчере не живёт;
* в настройках сети остался **один скромный пункт** —
  «Установить программу для улучшения сети от автора». Он открывает окно в
  стиле проекта:

  | Состояние | Заголовок | Кнопки |
  |---|---|---|
  | Net Optimizer установлен | «Net Optimizer установлен (версия)» | Репозиторий · Открыть |
  | не установлен | «Улучшение сети: Net Optimizer by Doxaiz» | Репозиторий · Установить |

  «Установить» открывает страницу последнего релиза, «Репозиторий» — сам
  профиль автора (`https://github.com/Doxaiz`). Ссылка на профиль, а не на
  репозиторий, — осознанно: программа в разработке, имя может измениться, а
  профиль нет; прибитый URL репозитория однажды стал бы 404 у людей со старой
  сборкой. `NET_OPTIMIZER_RELEASE_URL` равен профилю, поэтому «Установить» не
  ведёт на несуществующий `/releases/latest` от профиля (это ловит тест).
  Ссылка видна и текстом в окне: её можно просто запомнить.
* проверка «установлено ли» идёт через `PackageManager` — это локальное
  состояние, сети оно не требует. Лаунчер ничего не скачивает;
* встроенной статистики, кнопок «замерить» и отдельных экранов про сеть у
  лаунчера нет: решение пользователя — одна строка и ссылка, а вся работа с
  интернетом живёт в программе автора.

### 29.6 Совет «что сделать» — только в настройках

Строка совета зависит от причины, а не одна на все случаи: нет сети / залипание /
слабый сигнал (с подсказкой диапазона) / частный DNS на лимитной сети / лимитная
сеть. Показывается в разделе настроек сети, а не в шторке: шторка остаётся
короткой (решение пользователя). Для заглушки «служба недоступна» совет пуст —
иначе человек читал бы «включите Wi-Fi», хотя сеть никто не проверял.

### 29.7 Что по-прежнему нельзя без root

* принудительно переключить Wi-Fi ↔ LTE — это делает только система; приложение
  может лишь попросить перепроверку и открыть панель подключения;
* сменить канал Wi-Fi или мощность передатчика;
* измерить скорость скачивания без расхода трафика;
* увидеть трафик по приложениям через `TrafficStats` без `PACKAGE_USAGE_STATS` —
  сейчас счётчик общий (сумма по устройству).

### 29.8 Проверки

`tests/NetworkQualityTests.java` (подключён в
`LauncherChecksTest.networkQualityRules`):

* все 5 результатов перепроверки различаются, у каждого есть текст;
* текст «нет права» отличается от «нет эффекта» и говорит, что включить;
* совет зависит от причины, пустой — когда всё в порядке, и пустой для заглушки;
* слабый Wi-Fi сам по себе не вызывает вмешательства, слабая мобильная сеть при
  активном Wi-Fi — тоже; залипание лечится на любом транспорте;
* выключенное авто-улучшение важнее любого состояния сети, без сети — ничего;
* уровни 0..4 считаются из RSSI и сырых единиц Android, «нет данных» — это −1;
* уровень сигнала не выдаётся за данные при `Integer.MIN_VALUE` или 0;
* кодирование журнала переживает табуляцию, битая строка не роняет разбор;
* активный режим срабатывает раньше сбалансированного (порог ВЫШЕ, а не ниже —
  первая версия теста утверждала обратное, CI это поймал);
* совет пуст для заглушки «служба недоступна», чтобы не советовать «включите
  Wi-Fi» там, где сеть не проверялась.

## 30. «Настройки с ограниченным доступом»: попытка команды через Shizuku

### 30.1 Что происходит на скриншоте

Экран «Доступность» показывает службу Doxaiz серой («Выкл», нажатие ничего не
меняет), а поверх — системный диалог «Настройки с ограниченным доступом»
(«В целях безопасности доступ к этой функции пока ограничен»).

Это штатное поведение Android 13+ для некоторых APK-установок; детали зависят
от пути установки и прошивки. Состояние хранится в app-op
`android:access_restricted_settings`, однако обычное приложение не может надёжно
его прочитать. Скриншот подтверждает это: `unsafeCheckOpNoThrow` вызывает
`SecurityException: verifyIncomingOp ... MANAGE_APP_OPS / GET_APP_OPS_STATS / MANAGE_APP_OPS_MODES`.
Повторять этот запрос и писать ожидаемую ошибку в «Диагностику» нельзя. UI теперь
честно показывает «статус неизвестен» и ведёт к сведениям о приложении.

### 30.2 Возможные пути, которые теперь есть

| Путь | Кто делает | Что подтверждает путь |
|---|---|---|
| Настройки → Приложения → Doxaiz → «Разрешить ограниченные настройки» | человек | Пользователь применяет разрешение, если пункт есть на прошивке |
| `adb shell appops set com.doxaiz.launcher ACCESS_RESTRICTED_SETTINGS allow` | человек с ПК | Команда запущена; поддержка/результат зависят от Android и OEM |
| та же команда через **Shizuku** | приложение | Код 0 — команда завершилась; реальный статус проверяет пользователь |

Третий путь реализован как **попытка выполнить команду через Shizuku**: кнопка
появляется только когда сервер Shizuku подключён. Если он установлен, но не
запущен, вместо кнопки — объяснение. Код 0 подтверждает запуск команды, но не
фактическое изменение app-op на OEM-прошивке; после неё пользователь проверяет
переключатель вручную. Публичного API, чтобы подтвердить результат, нет.

### 30.3 Почему свой клиент, а не `dev.rikka.shizuku:api`

Проект собирается двумя способами: Gradle и `build.sh` (javac + d8 напрямую, без
зависимостей). Официальная библиотека тянет androidx-аннотации и
`ShizukuProvider`, то есть ломает вторую схему сборки. Нужен ровно один
сценарий — выполнить shell-команду, — поэтому `ShizukuBridge` реализует минимум
протокола (сверено с Shizuku-API, API 13):

* провайдер `<пакет>.shizuku` принимает binder (`sendBinder`);
* `attachApplication` — транзакция **18**, с `IShizukuApplication` и именем пакета;
* `checkSelfPermission` — **15**, `requestPermission` — **14**, ответ приходит
  асинхронно в `dispatchRequestPermissionResult`;
* `newProcess` — **7**, затем у процесса `waitFor` — **4** и `exitValue` — **5**.

Авторитет провайдера задан литералом (`com.doxaiz.launcher.shizuku`), а не
`${applicationId}`: подстановки — возможность Gradle, в `build.sh` их нет.

### 30.4 Что нельзя проверить в CI

Сам протокол binder'а: эмулятор в CI не запускает Shizuku. Поэтому проверяется
то, что проверяемо без устройства (`tests/ShizukuFixTests.java`): точный состав
команды, совпадение её с показываемой ADB-командой, неизвестный статус после
API 32, обработка метаданных установки и отсутствие обещания о снятии после
успешного кода команды. Остальное требует проверки на телефоне.

### 30.5 Границы

* Без Shizuku и без root ограничение снимает только человек — это не
  недоработка приложения, а смысл механизма Android.
* `INTERACT_ACROSS_USERS_FULL` в манифесте выглядит пугающе, но это требование
  Shizuku: разрешение есть у shell (uid 2000) и нет у обычных приложений,
  поэтому провайдер доступен только Shizuku и нашему процессу.
* Команда выполняется от uid 2000 (shell), а не root: `appops set` для
  собственного пакета этого достаточно.

## 31. Почему релиз отставал от main

После вливания PR #29 прогон CI на `main` был **отменён на 17-й секунде**, а после
PR #30 — на 28-й. В обоих случаях все четыре job'а простояли нулевую длительность,
то есть не выполнилось ничего, включая публикацию. Факты:

* отмены произошли ровно в момент вливания (15:14 и 15:57), в те же секунды на тот
  же коммит `main` пришёл прогон `pull_request`;
* оба раза автор — владелец репозитория, ручной отмены не было;
* в остальные 10 прогонов на `main` за день отмен нет;
* отмена **не считается падением**, поэтому нигде не было «красного», а APK в
  релизе `v1.0.0` оставался от 11:50 — без исправления Shizuku.

Точный механизм со стороны GitHub не доказан: группы `refs/heads/main` и
`refs/pull/N/merge` формально разные. Но наблюдаемая связь «отмена = рядом идёт
прогон PR» устойчива, поэтому убрано само пересечение, а не симптом: группа
включает тип события, `cancel-in-progress` отключён для `main`. Плюс появилась
сверка sha256, которая ловит любой оставшийся случай молчаливой непубликации.

Итог: APK в релизе `v1.0.0` остался прежним, а «красного» нигде не было — отмена
не считается падением.

Это дыра в процессе, а не в приложении, и лечится она двумя правками:

1. **Публикация разрешена и для `workflow_dispatch`** — релиз можно переиздать
   кнопкой из вкладки Actions, не делая пустой коммит ради нового прогона.
2. **Проверка после публикации**: шаг скачивает APK обратно из релиза и сравнивает
   sha256 с только что собранным. Расхождение — ошибка сборки. Молчаливого
   «опубликовано, но не то» больше не будет; это же ловит случай, когда шаг
   публикации вообще не выполнился.

Правило на будущее: после вливания PR смотреть не только на зелёный прогон
ветки, но и на прогон `main` — и сверять время обновления ассетов релиза.

### 31.1 Тег отставал от содержимого релиза

Релиз обновляется на месте, но тег `v1.0.0` оставался на `4890c04`, тогда как APK
был пересобран из более позднего `main`. Скачавший релиз не мог понять, какой код
внутри. Исправлено:

* тег сдвинут на `96f6473` (текущий `main` на момент публикации);
* в workflow добавлен шаг, который после сверки sha256 двигает тег на `$GITHUB_SHA`
  — релиз и тег больше не расходятся;
* тег по-прежнему один, история тегов не размножается.

## 32. «Встроенный Shizuku»: что возможно, а что нет

Запрос был — обойти ограничение, не устанавливая Shizuku. Разбираю по существу,
потому что здесь легко пообещать невозможное.

### 32.1 Почему своего «сервера как Shizuku» быть не может

Shizuku — это процесс, запущенный от uid 2000 (shell) или root. Единственные
способы его запустить: `adb shell` (в том числе беспроводной ADB) или root.
Обычное приложение не может выдать себе shell-права — иначе ограничение не имело
бы смысла. Поэтому «встроить Shizuku» можно только как **клиент к уже
запущенному серверу** (это сделано, §30), а не как замену ему.

### 32.2 Альтернативный путь установки без Shizuku

Ограничение зависит от способа установки, но публичные метаданные не позволяют
достоверно вывести текущее состояние app-op. Официальный `InstallSourceInfo`
возвращает `null` для `installingPackageName`, в частности, у ADB, системного
приложения или удалённого установщика; это не доказательство ADB. С API 33
доступна категория источника (магазин / локальный файл / скачанный файл / другое),
но и она не говорит, является ли конкретная установка session-based.

Поэтому ADB — альтернативный путь, который может избежать ограничения, но нельзя
обещать результат для каждой прошивки. `InstallSource` теперь выводит только
осторожную подсказку: магазин, вероятный APK-файл или неизвестно. Если источник
неизвестен, интерфейс не утверждает, что ограничение снято.

### 32.3 Проверяемость

* `InstallSource.classify` — чистая функция, покрыта тестами: пустые метаданные →
  неизвестно, явная категория магазина → магазин, local/downloaded file → вероятный
  APK-сайдлоад, прочие источники не угадываются.
* `RestrictedSettingsFix.adbInstallCommand` — тест проверяет `-r`, имя файла из
  версии сборки и то, что команда установки не подменяется правкой app-op; это
  проверка текста команды, а не гарантии поведения каждой прошивки.
* Переход «установка → доступность переключателя» требует реального устройства
  и не подтверждается чтением app-op в приложении; результат проверяет человек
  в настройках Android.

### 32.4 Что осталось за рамками

Беспроводной ADB (Android 11+) — тот же путь без компьютера, но требует включённой
отладки и разовой пары с ПК; инструкцию в приложении не добавлял, чтобы не
превращать экран помощи в мануал по ADB. Если понадобится — это отдельный шаг с
QR-кодом пары.

## 33. F-15 закрыт: сериализация раскладки ушла с UI-потока

### 33.1 Что было

`DesktopModel.save()` был `synchronized` и на вызывающем потоке строил
`JSONObject` по всем страницам: 8 страниц × 30 элементов — это ~240 вставок плюс
сборка строки. Вызывается из drag&drop, `addAppToPage`, `normalizeAllPages` — то
есть **на UI-потоке при каждом перемещении иконки**. На слабых устройствах это
рывок в момент drop.

### 33.2 Что сделано

* `save()` больше не сериализует. На вызывающем потоке остаётся **снимок**:
  копия `dock`, `pages` и полей папок (`LayoutSnapshot`) под той же блокировкой,
  что и раньше. Это десятки объектов, без JSON и без строковой сборки.
* Построение JSON, `toString()` и запись в `SharedPreferences` + guard-файл идут
  в фоновом потоке `GUARD_WRITER` (`drainPendingSaves` → `applyPendingSave`).
* Порядок гарантирован очередью из одного элемента (`AtomicReference<PendingSave>`):
  на диск попадает последний снимок, промежуточные не пишутся.
* **Гонка с загрузкой закрыта поколениями.** `layoutGeneration` растёт при каждом
  `save()` и при `load()`; снимок со старым поколением отбрасывается. Иначе
  отложенная запись могла бы лечь поверх только что импортированной раскладки —
  именно этого риска раньше боялись и поэтому не трогали метод.
* `flushPendingSave()` вызывается из `onPause()`: очередь живёт в памяти процесса,
  и при мгновенном убийстве последняя правка иначе могла не дойти до диска.
* Мёртвый `scheduleGuardWrite`/`pendingGuardJson` удалён — логика записи guard-файла
  теперь в одном месте.

### 33.3 Почему это не «оптимизация на глаз»

* Снимок — независимая копия, покрыто тестом: после очистки живых списков снимок
  не меняется, элементы и координаты сохраняются, папка и приложение
  сериализуются по-разному (`id`/`name`/`apps` против `key`).
* `toJson()` на одном снимке воспроизводим: две сборки дают одинаковую строку,
  все 12 элементов попадают в JSON.
* Совместимость формата: набор ключей не изменился (`seq`, `built`, `dock`,
  `pages`, `col`, `row`, `type`, `id`, `name`, `apps`, `key`) — старые раскладки
  читаются как раньше, новые читаются старой сборкой.

### 33.4 Что осталось по этой теме

`Prefs.getCustomLabels()` при каждом вызове делает `sp.getAll()` — полное
копирование ≈200 ключей ради поиска префикса `rename_`. Вызывается из
`AppRepository.reloadNow` на каждое событие пакетов. Это отдельная правка (нужен
новый ключ хранения переименований с миграцией), и она не входит в F-15.

## 34. Хранение переименований: кэш вместо перебора всех настроек

### 34.1 Что было

`Prefs.getCustomLabels()` на каждый вызов делал `sp.getAll()` — полное
копирование файла настроек (≈200 ключей) ради поиска префикса `rename_`. Метод
вызывается из `AppRepository.reloadNow`, то есть **на каждое событие пакетов**
(установка, обновление, удаление), и там же рядом `getAllCustomCategories()` —
второе полное копирование того же файла. На устройстве с сотней приложений и
частым обновлением пачки приложений это заметная работа в фоновом потоке.

### 34.2 Что сделано

* Переименования хранятся **одной картой** в ключе `renames_json`, в памяти
  держится её копия. Запись и чтение — под отдельной блокировкой, наружу отдаётся
  копия, поэтому вызывающий код не может испортить кэш.
* Кодирование карты — повторяющиеся пары «длина:текст». Разбор идёт **по длине**,
  а не по разделителю: подпись может содержать `|`, двоеточия, эмодзи и перевод
  строки, и это не сломает остальные записи. Проверено тестом.
* **Миграция старого формата.** Отдельные ключи `rename_*` продолжают читаться:
  при первом чтении они переносятся в карту, старые ключи удаляются. У тех, кто
  уже переименовывал приложения, подписи не пропадают.
* `setCustomLabel` пишет и карту, и гасит одноимённый старый ключ — на случай,
  если миграция не прошла.
* `getAllCustomCategories()` получил такой же кэш с инвалидацией в
  `setCustomCategory` и `clearAllCustomCategories`.

### 34.3 Про разбор без исключений

Первая версия `decodeLabels` полагалась на `Integer.parseInt` в `try/catch`.
Проверка на битых данных показала, что это плохо: повреждённая карта — ожидаемая
ситуация (оборванная запись, старая версия), а исключение на каждую попытку
дороже проверки. Заменено на `readLength`: цифры проверяются вручную, длина
больше 7 знаков считается мусором. Поведение на битых данных: разбор
останавливается, всё прочитанное до места повреждения остаётся, исключения нет.
Это осознанный выбор — потерять хвост подписей лучше, чем не запустить стол.

### 34.4 Что осталось рядом

`clearAllCustomLabels()` и `clearAllCustomCategories()` по-прежнему делают
`sp.getAll()`, но это редкие операции (полный сброс, импорт бэкапа), а не горячий
путь. Переписывать их на ведение списка ключей — лишняя сложность без выгоды.

## 35. F-05 (частично): горячий путь возврата домой больше не пересобирает стол

### 35.1 Что сделано точечно и почему именно это

Тогдашний текстовый поиск находил 51 совпадение `rebuildDesktop()` (не 51
реальный вызов); «горячим» был один путь, который срабатывал чаще остальных и
ровно в момент возврата на домашний экран:

```java
if (wasNew) {
    rebuildDesktop();   // после первого запуска приложения
}
```

Смысл этого вызова — погасить метку «новое» у подписи. Состав и порядок рабочего
стола при этом не меняются, а пересоздавались все страницы: при 8 страницах по
30 иконок — ~240 View плюс measure/layout каждой `FreeGridPageView`.

Теперь есть реестр плиток (`appTiles`: ключ приложения → его контейнер и подпись)
и `refreshAppTileInPlace(key)`: меняются только текст подписи и
`contentDescription` (чтобы TalkBack и поиск по интерфейсу видели то же, что на
экране). Теперь пересборка остаётся только если в модели есть отдельная плитка
страницы, но её View не удалось обновить (например, реестр ещё не построен при
мультивыборе). Если приложение запустили из каталога/папки и отдельной плитки
на странице нет, обновлять на столе нечего — полный rebuild пропускается.

Второй источник лишних пересборок — `refreshBadgesInPlace()`: при пустом реестре
бейджей он вызывал `rebuildDesktop()`. Это происходило на `onResume`, если у
приложения ещё не было ни одного бейджа. Теперь там просто выход: бейджи
посчитает `registerBadgeSlot()` при построении страниц.

### 35.2 Что проверяемо и что нет

* Сравнение подписей вынесено в `TileLabels.sameText` — чистая функция, покрыта
  тестами: одинаковый текст, лишний пробел, регистр, `null`, подпись с меткой
  «• » и без неё. Сравнение по `toString()`, а не по ссылке: иначе текст
  переустанавливался бы на каждом возврате домой (метка «новое» — отдельный
  объект).
* Само обновление View в CI проверяется только косвенно (эмулятор запускает
  лаунчер и открывает каталог). Сценарий «первый запуск приложения → вернулись
  домой → метка погасла, иконки на местах» требует устройства или ручного
  прогона. Это записано честно, а не выдано за проверенное.

### 35.3 Почему F-05 закрыт только частично

Число «~49» в этой ранней оценке не было инвентарём уникальных прямых вызовов:
часть оставшихся мест относится к резервному восстановлению жеста или обновляет
только один участок интерфейса. Точный подсчёт и повторная классификация по
актуальному дереву приведены в §56. Полное решение — разделение на
`rebuildDesktopStructure()` и `updateDesktopInPlace()` либо `RecyclerView` для
страниц — всё ещё требует регрессии на устройстве по сценариям drag&drop, папок
и мультивыбора. Делать такую смену архитектуры без прогона на телефоне значит
менять работающее поведение на непроверенное; текущий шаг ограничен точечными
путями с ясным владельцем изменяемых View.

## 36. CI проверяет не «строку в настройках», а состав раскладки

### 36.1 Зачем

До этой правки проверка раскладки на эмуляторе сводилась к `grep` строки
`desktop_layout_json` в `shared_prefs`: «сохранена / не сохранена». Этого мало —
ровно такой баг уже был в 1.0.0: строка есть, а внутри `pages=[[]]`, то есть
пустой стол. И проверка F-05 (обновление плитки вместо пересборки) без цифр
бессмысленна: «иконки не пропали» — это утверждение о составе, а не о наличии
ключа.

### 36.2 Что добавлено

Скрипт разбирает `prefs.xml` и печатает состав сохранённой раскладки:

```
элементов=28 папок=2 страниц(оценка)=3 built=True длина=3120
```

Разбор на Python внутри шага CI, а не на `grep`: XML-экранирование и вложенные
массивы через `grep` читаются неверно. Счётчик страниц — оценка по переходам
между массивами, точная вложенность здесь не нужна.

Провалом (а не предупреждением) считаются два случая:

* в системе ≥ 5 приложений, а в раскладке < 5 элементов — стол не заполнился;
* нет признака `"built": true` — авто-раскладка не отмечается построенной.

Оба случая — дефекты приложения, а не нестабильность эмулятора, поэтому `fail`,
а не `warning`. Не распарсили файл — предупреждение и запись причины в отчёт:
недоступный `run-as` не должен красить сборку.

### 36.3 Что это даёт для F-05

После сценария «открыли приложение, вернулись домой» проверка видит, что состав
стола не изменился. Это не заменяет проверку на устройстве (там видно, что метка
«новое» погасла и кадр не провалился), но ловит самый дорогой класс ошибок —
потерю иконок при точечном обновлении.

## 37. Светлая тема: шторка перестала быть чёрной

### 37.1 Что было

В `GlassTheme` для `STYLE_CLASSIC_LIGHT` поверхности шторки оставались тёмными, и
это было записано комментарием как осознанная отсрочка: «keep dark surfaces until
each hardware popup has an individually audited contrast-safe light palette».
Пользователь видел светлый рабочий стол и каталог, но чёрную шторку — то есть
тема была незавершённой. Плюс в самой шторке иконки и подписи красились
литералом `Color.WHITE` (44 иконки, 31 подпись): на светлых поверхностях это
1,0–1,8:1, то есть не читается вообще.

### 37.2 Что сделано

* Светлая палитра шторки: фон `#F2F3F6`, карточка `#FFFFFF`, неактивная плитка
  `#E6E9EF`, подложка `#DCE3EC`, включённая плитка — акцент `#2169CD` / `#167746`,
  дорожка ползунка `#CAD0D8`, разделитель `0x1F0B1220`.
* Подписи: `TEXT_SECONDARY` и `TEXT_MUTED` стали непрозрачными тёмными
  (`#4F5968`, `#5A6675`) вместо полупрозрачных белых — на светлом они давали 1,8:1.
* `GlassTheme.LIGHT_SURFACES` — один признак «поверхности светлые». В шторке
  вместо `Color.WHITE` теперь `onSurfaceColor()` / `onTileColor(active)` /
  `onSurfaceTextColor()`. На включённой плитке подпись остаётся белой (заливка
  тёмная, 5,29:1), на выключенной — тёмной (14,46:1).
* Ползунки: белый thumb в светлой теме не виден на светлом треке — берётся
  `SLIDER_FILL`; подпись и иконка громкости поверх заливки выбираются по уровню
  и теме, а не литералом.
* Индикатор страниц: в светлой теме точки тёмные, а не белые.
* **Статус-бар.** `updateSystemBarIconColors()` всегда снимал флаг светлых значков,
  то есть в светлой теме белые часы и значки шли по светлому фону. Теперь флаг
  ставится, когда `LIGHT_SURFACES`.
* **Поверхности внутри шторки.** Первая правка была неполной и это честно стоит
  записать: палитра стала светлой, а сами диалоги шторки всё равно заливались
  литералом `0xFF000000`, карточки, поля поиска, таблетки и выключенные плитки —
  `0xFF1A1A1E` / `0xFF1F1F24` / `0xFF2E2E34`, второстепенные подписи — серым
  `0xFF8E9098`. Внешне «светлая тема» оставалась чёрной шторкой. Теперь цвет
  берётся из темы: добавлены `SHADE_CARD`, `SHADE_FIELD`, `SHADE_TILE_OFF`, корни
  диалогов и статус-бар берут `SHADE_BG`; на них переведены все 40 литералов в
  `QuickShadeHelper`.
* **Статическое `TEXT_PRIMARY`.** Иконки и подписи рисуются до того, как под рукой
  окажется экземпляр `GlassTheme`, поэтому основным цветом текста стало статическое
  поле со значением по стилю: `#151922` в светлой теме, `#FFFFFFFF` в графите,
  `#E9FBFF` в кибере, `#F7F8FA` в сакуре.

### 37.3 Проверка

Все пары посчитаны, а не подобраны на глаз, и закреплены в
`tests/ContrastTest.java` по фактическим значениям палитры (не по литералам в
тесте): подпись на неактивной плитке 14,46:1, на подложке 13,6:1, второстепенный
текст и подсказка на фоне шторки 6,39 и 5,27:1, белое на синем акценте 5,29:1, на
зелёном 5,58:1, иконка на неактивной плитке 4,35:1 (порог нетекстовых 3:1),
опасное действие 5,39:1, предупреждающий акцент 5,34:1.

Поверхности внутри шторки проверяются отдельно: подпись на карточке 15,28:1, в
поле ввода 14,46:1, на выключенной круглой плитке 13,60:1, второстепенная подпись
на карточке 6,16:1, подсказка на карточке и в поле 5,08 и 4,81:1, белое на
красной плашке действия 5,98:1.

CI подтвердил не только расчёт: прогон `faa6a13` → `cc58a25` дал 4/4 (JVM-тесты,
lint, debug-APK, эмулятор API 34), раскладка на эмуляторе та же —
`элементов=14 папок=1 страниц(оценка)=1 built=True`.

Две ошибки были в самих проверках, а не в коде, и это тоже часть честной записи:
фон шторки сверялся знаком наоборот (18,93:1 при ожидании меньше 3:1), а
`QuickShadeColorsTest` смешивал полупрозрачную плашку с зашитым фоном графита
`(24,24,27)` для всех стилей — в светлой это давало 2,98:1. Теперь база для
смешивания берётся из `SHADE_BG` текущего стиля, а цвет подписи — из темы.

Тем же тестом зафиксировано обратное: у трёх тёмных стилей `LIGHT_SURFACES`
обязан оставаться `false`, иначе белые иконки заменились бы на тёмные и шторка
стала бы нечитаемой с другой стороны.

### 37.4 Что осталось на устройстве

Контраст посчитан и закреплён, но «как это выглядит вживую» — вопрос к экрану:
проверить надо шторку в светлой теме, статус-бар над ней и ползунки. Это тот же
прогон на телефоне, которого не хватает для F-05.

---

## 38. F-18 закрыт: настоящий `org.json` и два набора, которые не выполнялись

### 38.1 Что было

`Audit54Tests` стоял в `sourceSets.test.java.exclude` — целиком, одним файлом.
Причина честная: в `android.jar` лежит заглушка `org.json`, которая кидает
`RuntimeException("Stub!")` прямо в конструкторе, поэтому любая попытка
построить `JSONObject` в JVM-тесте падала независимо от логики. Итог: **самая
рискованная часть бэкапа оставалась без регрессии** — валидация импортированной
раскладки, лимиты на число страниц/элементов/участников папки и правила
приватности при импорте не проверялись ничем.

Плюс внутри набора было устаревшее ожидание: `sanitizeVisualStyle(SAKURA) ==
CLASSIC_DARK`. Оно было верным до §27, когда стили схлопывались в графит, но
после того как все четыре темы стали доступны, тест проверял уже неверное
поведение — то есть падал бы даже с настоящим `org.json`.

### 38.2 Что сделано

* `testImplementation 'org.json:json:20240303'` — только тестовый classpath, в
  APK не попадает, на устройстве работает системная реализация.
* Исключение снято, набор подключён в `LauncherChecksTest` (`audit54BackupAndIcons`).
* Устаревшее ожидание исправлено на фактическое: известные стили сохраняются как
  есть, неизвестный и отрицательный откатываются в тёмный.

Результат виден в цифрах CI: `tests=32` до правки и `tests=36` после — то есть
два новых набора реально выполняются, а не числятся в репозитории.

### 38.3 F-07: журнал там, где сбой означает «функция молча не работает»

Ранее (§14.2) журнал был заведён в 11 точках. Закрыты ещё три значимые:

| Место | Что теперь видно в «Диагностике» |
|---|---|
| `LayoutImporter.readProvider` | почему импорт раскладки ничего не нашёл: провайдер не ответил или доступ запрещён |
| `LayoutImporter.providers` | не удалось прочитать список провайдеров штатной оболочки |
| `IconDiskCache.load` | иконка была в кэше, но повреждена — раньше это выглядело как «иконки нет» |

### 38.4 Почему остальные 270 — осознанно, а не «потом»

Массовая замена `catch (Throwable ignored)` на запись в журнал была бы вредной:
большинство оставшихся мест — `Dialog.dismiss()` на уже закрытом окне,
`removeView` после отсоединения и запросы к чужим провайдерам, которые штатно
отказывают. Журнал на 40 записей в этом случае заполняется мусором и **скрывает
тот единственный сбой, ради которого его читают**.

Вместо замены поставлен храповик — `tests/SilentCatchBudgetTest.java`: бюджет
немых `catch` на каждый файл (30 файлов, суммарно 270) и общий потолок. Тест
читает исходники, падает при росте с именем файла и печатает
`БЮДЖЕТ_МОЖНО_ПОНИЗИТЬ` при уменьшении. Смысл: новые немые `catch` не
проскочат, а старые можно снимать по одному, уменьшая бюджет, — без «большой
правки на все файлы», которой этот пункт и откладывался.

Три точки, где сбой означает потерю данных (`DesktopModel.save`,
`BackupHelper.import`, `IconDiskCache.load`), дополнительно проверяются на
наличие записи в журнал — чтобы правку нельзя было откатить молча.

### 38.5 Границы

Проверено: `./gradlew test` в CI, 36 наборов, 0 падений; сборка debug-APK, lint
и прогон на эмуляторе API 34 — зелёные. Не проверено: как журнал читается на
реальном телефоне при настоящем отказе доступа к провайдеру OEM-оболочки — для
этого нужен аппарат с MIUI/EMUI/Transsion, где ограничение и срабатывает.

---

## 39. Светлая тема проверена по пикселям, а не только по числам

### 39.1 Почему теста контраста было мало

`tests/ContrastTest.java` проверяет <em>значения палитры</em>. Это ловит ошибку
в цвете, но не ловит ошибку в применении. Именно так вышло в §37: палитра была
светлой, тест зелёный, а корни диалогов шторки всё ещё заливались литералом
`0xFF000000` — пользователь видел чёрную шторку при «завершённой» светлой теме.
Расчёт этого не увидит никогда: он не знает, какой цвет реально оказался на
экране.

### 39.2 Что сделано

Добавлена самопроверка `ShadeSelfCheck`: приложение по флагу в intent
(`--ez doxaiz_shade_selfcheck true`) само открывает шторку, находит её окно,
рисует его в `Bitmap` и считает по пикселям:

| Показатель | Смысл |
|---|---|
| доля поверхностей темы | сколько кадра приходится на фон, карточки, поля, плитки, акценты палитры |
| средняя яркость (WCAG) | светлая тема обязана быть светлой, тёмная — остаться тёмной |
| доля чистого белого | в светлой теме белые подписи означают, что литералы `Color.WHITE` остались |
| лучшая строка | окно действительно перекрыло экран, а не снята полоса чужого контента |
| активный стиль | тема из intent действительно применилась |

Тема передаётся параметром intent (`--ei doxaiz_style`), а не правкой
`shared_prefs` снаружи: правка файла настроек в момент, когда его пишет сам
процесс, уже один раз сломала разбор XML в CI.

Пороги разные для двух случаев, и это принципиально: светлая — яркость ≥ 150 и
чистого белого ≤ 8 %, тёмная — яркость ≤ 90. Без второй проверки ошибка
«светлые цвета применились ко всем стилям подряд» осталась бы незамеченной.

### 39.3 Фактический результат прогона

```
OK стиль=светлая кадр=1080x2400 самый_частый=#F2F3F6 доля=0.55
   поверхности_темы=0.95 средняя_яркость=192 чисто_белый=0.00 лучшая_строка=1.00
OK стиль=графит  кадр=1080x2400 самый_частый=#000000 доля=0.55
   поверхности_темы=0.95 средняя_яркость=19  чисто_белый=0.04 лучшая_строка=1.00
```

То есть: 95 % кадра светлой шторки — это цвета её палитры, средняя яркость 192
из 255, чистого белого нет вовсе. У графита — 95 % палитры и яркость 19, то есть
тёмный стиль остался тёмным.

### 39.4 Два дефекта, найденные этим прогоном

Проверка сразу окупилась — оба дефекта были не в приложении, а в самом прогоне,
и оба делали проверки **ложно зелёными**:

1. Шаг аварийного возврата сносил весь `shared_prefs/doxaiz_prefs.xml`
   (`rm -f`), чтобы убрать отметку сбоя. Вместе с ней исчезала и раскладка, и
   проверка состава читала несуществующий файл. Теперь удаляются только ключи
   `crash_guard_*`, а файл остаётся.
2. Разбор `shared_prefs` был строгим XML, а этот файл не обязан быть корректным
   XML: JSON раскладки может содержать управляющие символы. Тогда разбор падал с
   `PARSED=0 ... invalid character number`, и проверка **молча пропускалась** —
   худший вид проверки, потому что в отчёте она выглядела выполненной. Теперь
   при неудаче строгого разбора значение достаётся регулярным выражением с
   раскодированием сущностей.

После правок: `PARSED=1 элементов=14 папок=1 страниц(оценка)=1 built=True`.

### 39.5 Границы

Проверено на эмуляторе API 34 (swiftshader, программный рендеринг) и в CI.
Не проверено: как светлая шторка выглядит на AMOLED при реальной яркости экрана
и с включённым системным затемнением — это остаётся к прогону на телефоне.

---

## 40. Светлая тема: каталог и диалоги, а не только шторка

### 40.1 Как нашлось

После §37–§39 у шторки был и расчёт контраста, и пиксельная проверка. Вопрос,
который стоило задать раньше: **а где ещё в светлой теме остались литералы
графита?** Проверка была механической — выписать все `0xFF......` из
`MainActivity` и посчитать контраст на светлых поверхностях.

Результат оказался хуже, чем у шторки, потому что шторку уже поправили:

| Литерал | Где | Контраст на `#F2F3F6` |
|---|---|---|
| `#93C5FD` | метка активной страницы, бейдж готовности | **1,63:1** |
| `#60A5FA` | иконка «плюс», подсветка сортировки | **2,29:1** |
| `#9EA0A6` | подсказки, счётчик страниц, «Добавить» | **2,36:1** |
| `#8E9098` | подсказка поиска, «Недавние», «Все приложения» | **2,87:1** |

Порог для обычного текста — 4,5:1. То есть **в светлой теме каталог был
нечитаем**, при том что «Светлая тема» стояла в README как завершённая.

Отдельная находка: заголовки диалогов создаются через `createModalBox()`, а он
берёт поверхность из палитры (`dialogBgColor`). Поверхность в светлой теме
белая, а подписи в диалогах оставались `Color.WHITE` — **1,0:1**, заголовок
исчезал полностью.

### 40.2 Что сделано

Переведено на поля темы: подсказка поиска, метки «Недавние»/«Все приложения»,
счётчик страниц и подписи превью в диалоге страниц, метка выбранной сортировки,
иконки поиска и очистки, заголовки диалогов («Уведомления и строка состояния»,
«Батарея и нагрев», «Активные приложения»), плашки «Системные окна» и активных
приложений, плитки статистики батареи, подложка иконки готовности.

Заодно убран тёмный литерал `0xFF1F1F21`, которым диалог уведомлений заливал
себя **поверх** правильной поверхности из `createModalBox()` — в светлой теме это
был чёрный лист с белыми подписями.

### 40.3 Проверка

`tests/ContrastTest.java` дополнен парами по фактическим полям палитры:
подсказка каталога 5,27:1 (на `#F2F3F6`) и 5,85:1 (на карточке), акцентная
подпись 5,29:1, метка «Главный» 5,58:1, заголовок диалога 17,59:1, подпись в
диалоге 5,85:1.

Отдельно — **обратные** проверки: прежние литералы (`#93C5FD`, `#8E9098`,
`#60A5FA`, `#9EA0A6`, белый на поверхности диалога) обязаны **не проходить**
порог. Без этого тест доказывал бы только то, что новые цвета хорошие, но не
то, что проблема была.

CI: 4/4 (JVM-тесты, lint, debug-APK, эмулятор API 34). Пиксельная проверка
шторки осталась зелёной — правки каталога её не задели.

### 40.4 Что этим не закрыто

Проверка была по литералам в `MainActivity`, а не по всем экранам. Экраны,
которые в CI не открывались (настройки по разделам, приватность, звук, буфер
обмена), могли сохранить такие же литералы. Пиксельная проверка умеет снимать
только шторку; чтобы покрыть остальные, нужен параметр «какой экран открыть» —
это следующий шаг, если понадобится.

---

## 41. Пиксельная проверка — на каталог, настройки и плашку уведомлений

### 41.1 Что было открыто после §39–§40

§40.4 честно признавал границу: правки шли по литералам в `MainActivity`, а
проверка умела снимать только шторку. Экраны, которые CI не открывал, оставались
непроверенными — и именно там, как выяснилось, оставалось больше всего.

### 41.2 Что сделано

Самопроверка стала экранной: `--es doxaiz_screen shade|drawer|settings`. Для
каталога и настроек кадр снимается с окна активности после `showScreen()`,
отчёт пишется в `files/selfcheck_<экран>.txt` — одно правило имени на все экраны.

Пороги разделены осмысленно:

| Показатель | Шторка | Каталог/настройки | Почему |
|---|---|---|---|
| доля поверхностей темы | ≥ 0,55 | ≥ 0,30 | списки иконок и подписей плотнее, «чистых» плашек меньше |
| чисто белый | ≤ 0,08 | ≤ 0,75 | в светлой теме белый — это цвет самих карточек (`cardBgColor = #FFFFFF`) |
| тёмный текст | ≥ 0,01 | ≥ 0,01 | **настоящая** проверка «подписи не остались белыми» |
| средняя яркость | светлая ≥ 150, тёмная ≤ 90 | то же | ловит «осталось темно» и «посветлело в графите» |

Проверка «доля тёмного текста» появилась потому, что «доля чистого белого» сама
по себе ничего не доказывает: белым может быть и правильная карточка, и
неправильная подпись. Тёмный текст в светлой теме обязан присутствовать — это
однозначный признак.

### 41.3 Что проверка нашла

1. **Подписи в настройках исчезали.** Карточки строятся на `cardBgColor`, в
   светлой теме это чистый `#FFFFFF`, а подписи оставались `Color.WHITE` — 1,0:1.
   Исправлены: «Включить» в карточке готовности, названия режимов уведомлений,
   тип батареи, заголовок активного трека, кнопка очистки ОЗУ (её плашка была
   тёмным литералом `0xFF242731`), thumb выключенного переключателя (белый на
   светлой дорожке — теперь `SWITCH_OFF` темы).
2. **Плашка уведомления (heads-up) целиком была «тёмной».** Она строится на
   `POPUP_BG` темы, то есть в светлой теме белая, а заголовок и кнопки действий
   в ней были белыми литералами — 1,0:1. Плюс подпись действия на мягкой
   подложке: основной акцент давал 4,09:1 (ниже порога), поэтому заведён
   отдельный `ACCENT_BLUE_ON_SOFT` (`#174E9A` — 6,26:1 в светлой теме).
3. Последние литералы графита в `MainActivity`: плитка питания, иконка «плюс»,
   метка активной мини-страницы, иконка/подпись строки готовности.

### 41.4 Фактический результат прогона

```
OK экран=shade    стиль=светлая  поверхности_темы=0.95 яркость=192 тёмный_текст=0.15
OK экран=shade    стиль=графит   поверхности_темы=0.95 яркость=19  тёмный_текст=0.96
OK экран=drawer   стиль=светлая  поверхности_темы=0.94 яркость=219 тёмный_текст=0.05
OK экран=settings стиль=светлая  поверхности_темы=0.94 яркость=227 тёмный_текст=0.06
```

### 41.5 Ошибки самого прогона, найденные по дороге

Четыре моих собственных промаха, все пойманы до попадания в main — но стоит
записать, потому что они типовые:

* при замене диапазона строк пропала `findShadeRoot` — `cannot find symbol`;
* при переименовании файла отчёта приложение и скрипт разошлись, и **оба**
  прогона шторки упали с «отчёт не появился», хотя каталог и настройки в том же
  запуске прошли. Урок: имя артефакта — это контракт между приложением и CI;
* `int y` для яркости конфликтовал со счётчиком строки цикла — `variable y is
  already defined`;
* `write()` остался в трёх местах после удаления `OUT_FILE`.

Чтобы такие вещи ловились до CI, добавлена дешёвая проверка: все вызываемые в
файле методы должны иметь объявление, а все `GlassTheme.*` и `theme.*` —
существовать в палитре.

### 41.6 Что по-прежнему не покрыто

Модальные экраны, открываемые из настроек (приватность, звук, буфер обмена,
анимации), и экран «Диагностика». Их литералы проверены только расчётом в
`ContrastTest`, но не пиксельно. Для каждого нужен свой жест открытия — это
следующая итерация, если понадобится.

## 42. Светлая тема: экранная проверка не видит всё, значит нужен другой инструмент

### 42.1 Что было открыто после §41

§41.6 сам назвал границу: пиксельная самопроверка снимает три экрана — шторку,
каталог, настройки. Модальные окна, панель звука, плашка уведомления, окно
активного приложения, экран блокировки и плавающая капсула Dynamic Bar на
эмуляторе не открываются: у каждого свой жест или своё условие (нажатие на
плитку, приход уведомления, работа сервиса). Значит, «светлая тема готова»
проверялось на трёх экранах из примерно двенадцати.

### 42.2 Два инструмента вместо одного

Пиксельную проверку расширять на всё подряд невыгодно: каждый новый экран — это
жест, ожидание кадра и новая причина «уплыть» прогону. Поэтому проверок стало
две, и они отвечают на разные вопросы.

| Инструмент | Вопрос | Что покрывает | Что не видит |
|---|---|---|---|
| `ShadeSelfCheck` (эмулятор) | «что реально нарисовано» | шторка, каталог, настройки | всё, что требует жеста или события |
| `ThemeLiteralBudgetTest` (JVM) | «есть ли цвет, не зависящий от темы» | все UI-файлы сразу | правильно ли выбран цвет темы |

Храповик (`ThemeLiteralBudgetTest`) устроен так: он ищет вызовы заливки
(`makeRoundedRect`, `makeCircle`, `makePill`, `makeGlassRect`, `setBackgroundColor`,
`setColor`) с литералом, чья яркость ниже 70 при прозрачности выше `0x40`, и
сверяет число найденных мест с бюджетом по файлу. Бюджет можно только уменьшать.

### 42.3 Что нашлось

1. **Полупрозрачные белые подписи — 24 места.** `0xA6FFFFFF`, `0xCCFFFFFF`,
   `0xD9FFFFFF`, `0xF0FFFFFF` в `QuickShadeHelper`, `HeadsUpBannerHelper`,
   `MainActivity`. На тёмной карточке это нормальный «второстепенный» цвет, на
   белой — **1,0:1**: текст плашки уведомления и строк карточек в светлой теме
   пропадал целиком. Переведено на `TEXT_PRIMARY`/`TEXT_SECONDARY`/`TEXT_MUTED`
   с сохранением иерархии.
2. **16 тёмных заливок литералом** в файлах, которых не касались §37–§41:
   `QuickShadeHelper` (9), `DynamicBarHelper`, `SoundPanelHelper`,
   `DoxaizLockService` (3), `MainActivity` (2), `VectorGlyphs` (1 — часть
   пиктограммы). Карточки, чипы, строка ОЗУ, кнопка «очистить память» были
   `#1A1A1E`/`#1F222B`/`#24262E` независимо от темы.
3. **Белый кружок выключенного переключателя** на светлой дорожке `#CAD0D8` —
   1,5:1, переключатель выглядел пустым. Введён `GlassTheme.SWITCH_THUMB`
   (`#3C4654` в светлой теме, светлый в тёмных).
4. **Границы поверхностей поверх чужих приложений.** `DIVIDER` в светлой теме
   полупрозрачно-тёмный и на светлой поверхности даёт 1,18:1 — границы капсулы
   не видно. Введён `GlassTheme.borderOnElevatedSurface()`.
5. **Подписи на залитых кнопках.** Кнопки пакетного выбора заливаются то
   акцентом (белый текст — 5,29–5,98:1), то мягкой подложкой (белый — 1,3:1).
   Теперь цвет считается по светлоте заливки (`filledButtonText`), а не
   назначается белым оптом.
6. **Мелочи того же класса:** иконка «плюс» и «Добавить экран», кнопка удаления
   страницы, окно активного приложения, «Системные окна» на `0x262B8BFF`,
   янтарный `0xFFF59E0B` в панели звука вместо `ACCENT_AMBER`.

### 42.4 Числа, на которых это держится

Светлая палитра: фон `#F2F3F6`, карточки `#FFFFFF`, диалог `#FAFBFC`,
`SURFACE_ELEVATED` `#E8EAF0`, `SHADE_CARD` `#EDEFF3`, `TILE_INACTIVE` `#E6E9EF`,
`SHADE_TILE_OFF` `#DCE3EC`, текст `#151922`, muted `#5A6675`, акцент `#2169CD`,
`ACCENT_BLUE_ON_SOFT` `#174E9A`.

| Пара | Контраст | Вывод |
|---|---|---|
| белый на `ACCENT_BLUE` / `GREEN` / `RED` / `AMBER` | 5,29 / 5,58 / 5,98 / 5,93 | белая подпись на акценте допустима |
| `ACCENT_BLUE` на `SHADE_TILE_OFF` | **4,09** | ниже 4,5 — как подпись не годится |
| `TEXT_PRIMARY` на `SHADE_TILE_OFF` | 13,60 | поэтому на мягкой подложке подпись из темы |
| `TEXT_PRIMARY` на `SHADE_CARD` / `SURFACE_ELEVATED` | 15,28 / 14,62 | карточки и плитки читаются |
| `TEXT_SECONDARY` на белой плашке | 7,09 | ею заменены `0xCCFFFFFF` |
| `TEXT_MUTED` на белой плашке | 5,85 | ею заменены `0xA6/0x7AFFFFFF` |
| `SWITCH_THUMB` vs `SWITCH_OFF` | 6,16 | кружок виден (белым было 1,50) |
| `DIVIDER` vs `SHADE_CARD` | **1,18** | поэтому `borderOnElevatedSurface` |

В `ContrastTest` добавлено 20 пар по этим правилам, включая обратные проверки
(`requireBelow`): «акцент на мягкой подложке не проходит» и «прежний белый
кружок был неразличим». Обратная проверка нужна, чтобы правило нельзя было
«починить» возвратом старого значения.

### 42.5 Фактический результат прогона

Прогон `44692203365` (коммит `ea5e11f`), 4/4 `success`:

```
OK экран=shade    стиль=светлая  поверхности_темы=0.94 яркость=194 тёмный_текст=0.13 чисто_белый=0.00
OK экран=shade    стиль=графит   поверхности_темы=0.95 яркость=19  тёмный_текст=0.96 чисто_белый=0.04
OK экран=drawer   стиль=светлая  поверхности_темы=0.94 яркость=219 тёмный_текст=0.05 чисто_белый=0.07
OK экран=settings стиль=светлая  поверхности_темы=0.94 яркость=227 тёмный_текст=0.06 чисто_белый=0.51
```

Первая попытка этого прогона упала на сборке — но не из-за правок: Maven не
отдал `org.apache.httpcomponents:httpclient`, `lintVitalAnalyzeRelease` не смог
разрешить зависимости. Перезапуск упавшей работы дал 4/4. Записано потому, что
«упало — значит плохо» без разбора стоило бы откатом правильных правок.

### 42.5.1 Флак первого экрана и что с ним сделано

Прогон PR (`44695355809`) дал три экрана из четырёх: графит, каталог и настройки
— `OK`, а светлая шторка не оставила отчёт за 25 с. Это уже второй такой случай
за §41–§42 (первый — §41.5, когда разошлись имена файла отчёта). Причина именно
флака: шторка открывается через 1,2 с после показа стола, кадр снимается через
0,7 с, а на первом запуске после `force-stop` эмулятор отдаёт экран заметно
дольше — в том же запуске второй экран (тоже шторка) отчитался без задержки.

Сделано то, что не превращается в маскировку:

* ожидание увеличено с 25 до 40 с;
* если отчёта нет **вовсе**, экран запускается второй раз (в заметку пишется,
  что это повтор);
* если отчёт есть, но со `СБОЙ`, повтора **нет** — это найденный дефект темы,
  и второй попыткой его размывать нельзя.

### 42.6 Ошибки самого храповика, найденные по дороге

* Первая версия искала только литералы вида `0xFF......` и поэтому **не видела**
  скрим `0x66000000` — то есть ровно тот класс, ради которого писалась. Поймано
  тем, что тест прогнали на реальных файлах до коммита: бюджет `MainActivity`
  стоял 1, а находилось 0.
* `SLIDER_TRACK` нельзя исключать из проверки по имени константы: это как раз
  цвет из палитры. Исключение оставлено только для заведомо не-заливок.
* Три осознанных литерала остались и зафиксированы в бюджете с объяснением:
  «вырез камеры» в макете капсулы (уже под `LIGHT_SURFACES`), скрим под
  карточкой батареи, вырезанная буква внутри нарисованного фонарика.

### 42.7 Что по-прежнему не покрыто

Пиксельно не проверены: «Диагностика», панель звука, плашка уведомления, окно
активного приложения, экран блокировки, капсула Dynamic Bar и диалог её
настроек. Для них есть расчёт контраста и храповик литералов, но не кадр. Это
осознанная граница: кадр требует события (уведомление, музыка, сервис), а
эмулятор в CI их не воспроизводит без отдельного сценария.

Открытые пункты аудита без изменений: **F-06** (UX сценария «Полной копии») и
**F-05** (проверка на живом телефоне). **F-21** закрыт в §43.

## 43. F-21 закрыт: откат импорта писал на главном потоке и молчал о сбое

### 43.1 Что было записано и что оказалось на самом деле

В §14.4 F-21 сформулирован так: «`restoreFromRollback` использует `commit()` —
синхронная запись в фоновом потоке, не блокирует UI, но остаётся». Формулировка
успокаивала, и поэтому пункт висел с §14. При проверке выяснилось, что она
неверна в главном:

`Prefs.restoreFromRollback` ← `BackupHelper.importBackupJson` ←
`MainActivity` **внутри `runOnUiThread`**. То есть `commit()` писал
SharedPreferences **на главном потоке**, а снимок содержит все ключи
preferences целиком. Ровно в тот момент, когда пользователь ждёт ответа на
«восстановить копию?».

Рядом обнаружились ещё два дефекта, которые в аудите не значились:

1. Сбой самого отката уходил в `catch (Throwable ignored)`. Настройки оставались
   частично применёнными — и в «Диагностике» не было ни строки о том, что это
   произошло.
2. Исход импорта был булевым. Поэтому «файл не является копией Doxaiz» и «файл
   правильный, но применить не удалось и откат сорвался» показывались одной и
   той же фразой. Пользователь с исправной копией получал совет искать другую.

### 43.2 Что сделано

| Что | Было | Стало |
|---|---|---|
| Запись отката | `commit()` на главном потоке | `apply()`: память синхронно, диск в фоне |
| Сбой записи | `catch (Throwable ignored)` | `Diagnostics.record("Prefs.restoreFromRollback")` + `false` |
| Результат отката | не проверялся | `rollbackImportedState` возвращает `boolean`, сбой пишется в журнал |
| Исходы импорта | `boolean` | `IMPORTED` / `REJECTED` / `ROLLBACK_FAILED` |
| Сообщение при сбое | «Файл не является резервной копией Doxaiz» | «Копию применить не удалось, и откат настроек не завершился. Подробности — в „Диагностике“» + перечитывание состояния с диска |

Про `apply()` отдельно, потому что это не «оптимизация на глаз»:
`apply()` обновляет значения в памяти **синхронно** и лишь запись на диск
переносит в фон. Откат вызывается в конце неудачного импорта, после него код
сразу читает настройки (`hiddenAppKeys`, `applyTheme()`), и эти чтения видят
уже откаченное состояние. Поведение для вызывающего не изменилось — изменилась
цена на главном потоке.

### 43.3 Чем доказано

Новый набор `tests/BackupRollbackTest` работает на поддельных
`SharedPreferences` (как `Audit60Tests`) и проверяет реальный код `Prefs` и
`BackupHelper`, а не копию логики:

```
BACKUP_ROLLBACK_TESTS=13
```

* откат возвращает прежние значения (стиль, колонки, скрытые приложения);
* ключ, появившийся во время импорта, после отката отсутствует — иначе снимок
  «дополнял» бы состояние, а не возвращал его;
* хранилище, у которого `edit()` бросает исключение, даёт `false`, а не тихий
  успех (это и есть тот самый сломанный диск);
* мусор, чужая структура и пустая строка дают `REJECTED` — то есть не
  смешиваются со сбоем отката;
* исправная копия по-прежнему импортируется: правка не сломала успешный путь.

### 43.4 Ошибка в самом тесте, найденная прогоном

Первая версия `BackupRollbackTest` падала на «исправная копия импортирована».
Причина не в коде приложения, а в тесте: копия собиралась как
`{"pages":[[]]}` — пустая страница без дока. По правилу
`BackupHelper.validateDesktopJson` («произвольный `{"pages":[[]]}` — не бэкап»,
введено против подделок через файл копии) такая структура правильно
отклоняется. В тест положено
настоящее приложение, как в реальном экспорте. Это записано, потому что
«тест упал — значит код плохой» здесь было бы неверным выводом.

### 43.5 Что осталось по этой теме

F-21 закрыт. Сценарий UX «Полной копии» (**F-06**) не менялся: он про то, как
пользователь выбирает, что включать в копию, а не про откат. Проверка на живом
телефоне (**F-05**) по-прежнему за пользователем.

Полный прогон ветки: 4/4 `success` (JVM-тесты, Lint, debug-APK, эмулятор
API 34).

## 44. Самопроверка темы мерила не то окно

### 44.1 Как это вылезло

Прогон `44720666495`: все шаги зелёные, кроме «Светлая тема: шторка».

```
СБОЙ экран=shade стиль=светлая
поверхности_темы=0.01 средняя_яркость=6 самый_частый=#0E1116 доля=0.54
причины=поверхности темы занимают 0.01 < 0.55; средняя яркость 6 < 150
```

Соблазн был очевидный: «светлая тема сломалась». Проверка первым делом
показала, что это не так: между зелёным прогоном `f033e79` и красным `694a6c1`
**нет изменений кода** — только `docs/maintenance/AUDIT.md`. Значит, ни тема, ни
её применение тут не при чём, и дефект надо искать в замере.

### 44.2 Настоящая причина

`ShadeSelfCheck.findShadeRoot()` искал окно так: «самое большое окно процесса,
корень которого не совпадает с `decorView` активности». Это не «окно шторки»,
а «любое чужое окно». Если в процессе в этот момент есть другое полноэкранное
окно, кадр снимается с него.

Какое окно: `#0E1116` — фон `SafeModeActivity`, и в проекте этот цвет больше
нигде не встречается. В том прогоне процесс лаунчера был в состоянии аварийного
экрана (следствие шага «Аварийный возврат», который идёт выше по скрипту), а
светлая шторка открывалась поверх него. Измерялся аварийный экран — и отчёт
честно описывал **его** пиксели, выдавая их за шторку.

Ошибка замера опаснее ошибки темы: она выглядит как доказательство дефекта.

### 44.3 Что сделано

| Было | Стало |
|---|---|
| `findShadeRoot()` возвращает «самое большое чужое окно» | `QuickShadeHelper.getShadeContentView()` возвращает корень содержимого шторки |
| кадр снимался с него без проверки | кадр снимается с корня; если он ещё не разложен (`width == 0`) — до трёх повторов по 300 мс |
| — | при повторе шторка **не** закрывается: закрытие в `finally` снимало бы пустой экран |
| запасной путь молча давал «СБОЙ темы» | запасной путь даёт `СБОЙ` с первой строкой «корень шторки не найден, кадр снят с другого окна процесса» |

`return` в `finally` не используется специально: он глушил бы исключение из
`try`. Условие вынесено в `if (!retryScheduled)`.

### 44.4 Чем доказано

Правка — не рассуждение, её видно в самих отчётах:

| Экран | До (`44720666495`) | После (`44744892291`) |
|---|---|---|
| shade, светлая | `СБОЙ`, `#0E1116`, яркость 6, поверхности 0.01 | **`OK`**, `#F2F3F6` 0.51, яркость **191**, поверхности **0.93** |
| кадр | `1080x2400` — чужое полноэкранное окно | `1080x2209` — корень шторки без системных полос |

Кадр стал ниже ровно на высоту системных полос: это и есть разница между
«окно процесса» и «содержимое шторки». Графит, каталог и настройки остались
`OK` — правка не спрятала дефекты, а перестала придумывать их.

Прогон `44744892291`: 4/4 `success` (JVM-тесты, Lint, debug-APK, эмулятор API 34).

### 44.5 Границы

* Ёмкость повторов — 3 × 300 мс. Если корень шторки не разложится и за это
  время, отчёт скажет `СБОЙ`, а не `OK`: «не смог измерить» не равно «всё
  хорошо».
* Почему в процессе оказывался аварийный экран — отдельный вопрос, и он **не**
  закрыт этим разделом. Скрипт после сценария возврата очищает состояние сбоя,
  но если фокус остаётся у аварийного экрана, следующий запуск может снова
  показать его. Проверка темы теперь от этого не зависит; стоит ли трогать
  сам сценарий — решать по отдельному прогону, а не здесь.

## 45. Отчёт самопроверки теперь называет измеренное окно

### 45.1 Зачем

§44 закончился границей: «почему в процессе оказывался аварийный экран — не
закрыто этим разделом». Проверить это было нечем, кроме догадок: отчёт
показывал пиксели, но не говорил, с какого окна они сняты. Разница между
«1080x2400» и «1080x2209» тогда была единственной уликой, и её приходилось
выводить из кода.

### 45.2 Что добавлено

В отчёт добавлены две строки:

```
окно=корень шторки | decorView активности | чужое окно процесса (запасной путь)
метрики_приложения=1080x2209
```

Вердикт `OK`/`СБОЙ` по-прежнему считается по тем же числам и порогам: это
диагностика, а не новая проверка. Смысл — чтобы «сняли не то окно» было видно
в самом отчёте, а не выводилось из высоты кадра.

### 45.3 Ошибка в первой версии — и почему поле переименовано

Первую версию строки я назвал `экран_устройства`. Прогон `44932765348` показал,
что она печатает `1080x2209` при экране устройства `1080x2400`:
`getDisplayMetrics()` у активности отдаёт **окно приложения** без системных
полос, а не физический экран.

Название было неверным, и это не мелочь: поле с таким именем само становится
источником ложных выводов — ровно та ошибка, из которой вырос §44. Поле
переименовано в `метрики_приложения`, в комментарии записано, что это окно, а не
экран. Порогов это не касается.

### 45.4 Чем доказано

Прогон `44932765348` (до переименования, 4/4 `success`):

```
OK экран=shade стиль=светлая окно=корень шторки кадр=1080x2209 метрики_приложения=1080x2209
OK экран=shade стиль=графит  окно=корень шторки кадр=1080x2209 метрики_приложения=1080x2209
```

Кадр шторки совпадает с окном приложения пиксель в пиксель — то есть снимается
именно содержимое шторки, а не полноэкранное чужое окно (оно было `1080x2400`).

Для каталога и настроек источник другой и назван явно:
`окно=decorView активности`, кадр `1080x2400` — у этих экранов кадр снимается
со всего окна активности, и раньше это тоже приходилось выводить из кода.

### 45.5 Что осталось

Вопрос «почему после сценария аварийного возврата в процессе оказывался
аварийный экран» **не закрыт** и этим разделом. Теперь его можно задать по
отчёту, а не по догадке, но сам сценарий возврата я не менял: нужен отдельный
прогон с проверкой, что очистка состояния сбоя действительно возвращает фокус
рабочему столу, а не аварийному экрану.

## 46. «Летало»: что реально нашлось в горячем пути Недавних

### 46.1 С чего начали и почему не с переписывания

Запрос был «сделать так, чтобы всё летало». Проверка началась не с правок, а с
поиска горячих путей, и первое же измерение кода показало: переписывать нечего
в смысле языка (§45 — Rust здесь не поможет). Зато нашлось конкретное место.

Панель «Активные приложения» (`collectActiveWindowTabs`) открывается **тремя**
путями: свайп вверх с `SWIPE_UP_RECENTS`, жест `GESTURE_ACTIVE_WINDOWS`, клик по
строке ОЗУ. На каждый вызов `Prefs.getRecentlyLaunchedApps()` разбирала JSON
карты «скрыто из Недавних» — до `MAX_DISMISSED_PKGS = 200` записей — чтобы
сравнить его с шестью временами запуска двенадцати приложений. Записи нужны
только для чтения.

Второй по счёту разбор уже не нужен: панель открывают повторно, и каждый раз
это новый `JSONObject` на 200 ключей ради шести сравнений.

### 46.2 Что сделано

| Что | Было | Стало |
|---|---|---|
| Карта «скрытых» | разбор JSON на каждый вызов | `dismissedCache`, разбор один раз |
| Свайп по карточке | запись в настройки | запись + обновление кэша тем же значением |
| «Закрыть все» (с закреплёнными) | запись в настройки, кэш не трогался | кэш обновляется |
| «Закрыть все» (пустой набор) | ключ удалялся, кэш оставался | кэш очищается |
| Импорт копии | кэши сбрасывались | плюс сброс кэша «скрытых» |

`volatile` у поля — потому что панель собирается на UI-потоке, а свайп может
прийти из другого потока.

### 46.3 Заодно найдено: «Закрыть все» с пустым набором

`markAllRecentTabsClearedExcept(emptySet())` уходил в ветку
`markAllRecentTabsCleared()`. Это выглядело как «ничего не делать», а на деле
закрывало всё — то есть с точки зрения пользователя работало правильно, но
связь между двумя методами нигде не была записана. Теперь она записана в
комментарии: пустой набор закреплённых = «закрыть всё».

Это обнаружилось не рассуждением: тест ждал «оба пакета записаны», получил
`null` и показал, что ожидание было неверным.

### 46.4 Чем доказано

`tests/RecentsCacheTest` — счётчик чтений в поддельном `SharedPreferences` и
чтение поля кэша через рефлексию:

* три открытия панели = **одно** чтение ключа «скрытых»;
* после свайпа открытие панели не добавляет чтения: кэш обновлён записанным
  значением, а не перечитан;
* «Закрыть все» с пустым набором очищает кэш, с непустым — кэш совпадает с
  настройками по содержимому;
* импорт копии заставляет перечитать карту.

Прогон `45117923792`: 4/4 `success`.

### 46.5 Границы — что этим НЕ доказано

* **Прирост скорости в кадрах не измерен.** Доказано только, что разбор JSON
  ушёл из повторных вызовов. Утверждение «стало быстрее» здесь означает
  «меньше работы на UI-потоке», а не «больше FPS»: на эмуляторе числа кадров
  плавают так, что разницу в микросекундах ими не увидеть.
* Правила отбора Недавних (порог «очищено», порядок, лимит) в JVM-тесте
  **не проверяются**: они работают с `AppEntry`, а в юнит-тестовом `android.jar`
  `ComponentName` — заглушка, и `key` получается `null/null#0`. Правила при
  правке не менялись (сравнение `ts <= dismissedAt` эквивалентно прежнему
  `optLong(pkg, 0L)` при `ts > 0`), но их проверка — на устройстве.
* Остальные горячие пути (перелистывание страниц, drag&drop, иконки) в этой
  итерации не трогались: они уже разобраны в §11 и §33, а без телефона любая
  новая «оптимизация кадра» была бы правкой на глаз.

## 47. Защита от зелёных тестов на заглушках

### 47.1 Откуда взялось

§46 закончился неудобным фактом: часть прогонов CI падала из-за ошибок в самом
тесте, а один вариант `RecentsCacheTest` **проходил, ничего не проверяя**. В
юнит-тестовом `android.jar` методы `ComponentName` — заглушки:

```
APP_ENTRY_КЛЮЧ_В_JVM=/#0 packageName=''
```

`getPackageName()` возвращает null, `AppEntry` подставлял его в ключ, любой пакет
получал один и тот же `key`, и `getRecentlyLaunchedApps` возвращал пустой список.
Утверждения вида «скрытый пакет отфильтрован» при этом выполнялись — на пустоте.

### 47.2 Что сделано

| Что | Было | Стало |
|---|---|---|
| Правило отбора Недавних | три сравнения внутри метода, проверяемого только через `AppEntry` | чистая функция `Prefs.isRecentVisible(ts, clearedAt, dismissedAt)` — её проверяет тест, и он же вызывает её в бою |
| Имена в `AppEntry` | `null` при заглушке | пустая строка: `null` в ключе выглядел как данные |
| Проверка ключей в JVM | отсутствовала | `appEntryKeysAreNotStubs()` — падает на ключе с `null` (состояние §46), печатает фактический ключ |
| Видимость набора | только в артефакте, который не скачивается | `appEntryKeysAreObservableInJvm` пишет ключ в JUnit-отчёт |

### 47.3 Что я получил неверно по ходу — и это записано намеренно

Первая версия `appEntryKeysAreNotStubs()` требовала, чтобы ключи **различались**.
Тест упал — и правильно: в JVM они неразличимы по определению, `ComponentName`
там заглушка. Требование проверяло среду, а не код.

Вывод, который я сделал не сразу: «защита от зелёных на заглушках» не может
состоять в том, чтобы запретить заглушку. Она состоит в двух вещах:
1. **правила выносятся в чистые функции**, где от Android нужны только числа
   (`isRecentVisible` — три сравнения, 11 проверенных случаев);
2. **факт заглушки фиксируется явно** — падением на худшем состоянии
   (`null` в ключе) и печатью набора в отчёт.

### 47.4 Чем доказано

`tests/RecentsCacheTest.recentVisibilityRule()` — 11 случаев: нулевое и
отрицательное время, запуск ровно в момент очистки, до и после, свайп раньше,
ровно в момент и позже запуска, «запуск после свайпа виден снова».

Отдельно зафиксировано, что прежняя подстановка `optLong(pkg, 0L)` и новое
`dismissedAt == null` эквивалентны только при проверке `ts > 0`, которая стоит
выше. Это не рассуждение на словах: случай `isRecentVisible(0, 0, 0)` в тесте
проверяет именно границу.

Прогоны: `45129188264` и `45130264855` — оба 4/4 `success`, `tests=42`.

### 47.5 Границы

* Правила Недавних теперь проверены без Android. Но их **применение** к
  `AppEntry` (какой пакет какому ключу соответствует) в JVM по-прежнему не
  проверяется — только на устройстве.
* `Perf56Tests` продолжает обходить заглушку через `sun.misc.Unsafe`. Этот путь
  не тронут: он работает и не мешает. Записан как единственное известное
  исключение из правила «чистые функции вместо заглушек».
* Сама идея «тест, который валит все тесты, использующие заглушки», отвергнута:
  заглушки `android.jar` неизбежны, и запрет на них запретил бы половину текущих
  наборов, не сделав их честнее.

## 48. Обёртка тестов больше не считает молчание успехом

### 48.1 Дыра

`LauncherChecksTest.run(name, check)` выглядел так:

```java
try { check.run(); }
catch (AssertionError e) { fail(...); }
catch (Exception e)     { fail(...); }
```

Успех означал «не бросил исключение». Набор, из которого убрали **все**
проверки, проходил бы так же зелёным, как полный. Это та же болезнь, что §47
(зелёный тест на заглушках), только с другой стороны — зелёный на пустоте.

Измерение показало, что она не гипотетическая: пять наборов печатали итог
строкой вида

```
Audit60Tests: 12 проверок пройдено
```

то есть **без токена `ИМЯ=<число>`**, по которому можно было бы отличить работу
от тишины. Ещё один (`V52Tests`) печатал `V52 TESTS PASSED: 17` — тоже не по
контракту.

### 48.2 Что сделано

| Что | Было | Стало |
|---|---|---|
| Обёртка | успех = нет исключения | вывод перехватывается, требуется токен `ИМЯ=<число>` > 0 |
| Шесть наборов | текст без токена | печатают токен **и** сами бросают `AssertionError` при нуле проверок |
| Правило | не проверялось | `reportedChecksContract()` — 7 случаев на строках |

Вывод набора теперь печатается в отчёт JUnit: при разборе прогона видно числа,
а не только «прошло».

### 48.3 Почему проверка идёт с двух сторон

Токен в наборе и проверка в обёртке — не дублирование. Обёртка ловит «набор
ничего не сообщил», набор ловит «меня вызвали, но проверять было нечего». Если
бы токен печатался безусловно, набор с нулём проверок всё равно прошёл бы: он
напечатал бы `ИМЯ=0`, а это правда о пустоте, а не доказательство.

### 48.4 Чем доказано

`reportedChecksContract()` — проверка самого правила, не зависящая от содержимого
наборов: текст без токена → 0, токен → число, несколько токенов → последний,
`ИТОГ=0` → 0, пустой вывод → 0, `null` → 0.

Прогон `45141795393`: 4/4 `success`, `tests=46` (было 42: добавились обёртка и
правило).

### 48.5 Границы

* Контракт — это **текстовый** токен, а не тип. Набор, который напечатает
  `ИМЯ=1` и не выполнит ничего, пройдёт. Защита не от обмана, а от случайного
  опустошения набора при правке — именно так эта дыра и возникла бы.
* Счётчики в наборах растут на каждый `check(...)`, но не доказывают, что
  проверки **осмысленны**. Это отдельная проблема (§47), у неё другое лечение.
* Наборы, печатающие промежуточные токены (`ДИСК_ЧТЕНИЙ=1` и подобные), могут
  обмануть правило «берётся последний токен», если итог напечатан раньше
  промежуточного. Сейчас таких нет, и это стоит держать в голове при добавлении
  новых строк вывода.

## 49. Учёт готовности: цифры вместо впечатления

### 49.1 Зачем раздел

«На сколько процентов готово» — вопрос, на который легко ответить числом из
воздуха. Здесь процент считается по тому, что можно пересчитать: находки аудита,
критерий «готово» из README и обязательные условия релиза. Раздел существует,
чтобы следующая оценка начиналась с этих чисел, а не с ощущения.

### 49.2 Находки аудита

Актуальная таблица §3 — 21 находка (F-21 внесён в таблицу в этой итерации):

| Уровень | Всего | Закрыто | Частично | Открыто |
|---|---|---|---|---|
| P1 | 1 | 1 | 0 | 0 |
| P2 | 6 | 3 | 3 (F-05, F-06, F-07) | 0 |
| P3 | 12 | 12 | 0 | 0 |
| P4 | 2 | 2 | 0 | 0 |
| **Итого** | **21** | **18** | **3** | **0** |

Взвешенно (частично = 0.5): **19.5 / 21 = 92,5 %**. По приоритетам: P1 — 100 %,
P2 — 75 %, P3 — 100 %, P4 — 100 %.

> **Срез устарел.** Эти числа описывают таблицу §3 на момент §49. С тех пор в
> таблицу вошли F-22 (§52, учёт не обновлён) и F-23 (§57). Актуальный пересчёт —
> в §57.5: 23 находки, 21,5 / 23 = 93,5 %. Оставлен как историческая запись,
> чтобы рост процента читался вместе с его причиной.

**Почему числа в этой итерации выросли с 85 % — и это не прогресс в коде.**
Прошлый расчёт (85 %) был сделан по таблице, которая отставала от факта:

* F-15 значился «частично», хотя §33 закрывает его полностью — проверено по
  `DesktopModel.save()`: на UI-потоке остаётся снимок, JSON и запись уходят в
  `GUARD_WRITER`;
* F-06 значился «не начато», хотя §14.1 закрыл его по существу (выбор состава
  копии, `privacyIncluded`, биометрия перед «Полной копией»);
* F-07 значился «не начато», хотя §14.2 и §38.4 дали журнал и храповик.

То есть код не менялся — менялась точность учёта. Записываю это прямо, потому
что «процент вырос» без такого пояснения читается как работа над дефектами,
которой не было.

### 49.3 Почему «92,5 % дефектов» не равно «92,5 % готовности»

Процент находок — это доля исправленных **дефектов**, а не готовность продукта.
По критерию «готово» из README релиз не завершён, и вот из чего он состоит:

| Область | Состояние | Вес в критерии |
|---|---|---|
| Сборка, lint, JVM-проверки | зелёные в CI, 46 тестов | выполнено |
| Запуск на Android 14 (эмулятор) | установка, роль HOME, стол, каталог, аварийный возврат | выполнено |
| Светлая тема | завершена, контраст и палитра закреплены тестами | выполнено |
| **Реальное устройство** | не проверялось | **не выполнено** |
| **Подпись релиза** | debug-ключ CI | **не выполнено** |
| **Шифрование бэкапа** | нет | **не выполнено** |
| F-06 (UX «Полной копии») | сценарии экспорта согласованы и реализованы (§55); декларация Play нужна только при распространении через Play | выполнено для GitHub Release |

Из семи строк критерия выполнены четыре — это и есть **честная оценка готовности
релиза: около 57 %**, при 92,5 % по дефектам. Разница не в пессимизме: дефекты —
то, что я мог исправлять сам, а три оставшихся пункта требуют телефона, ключа и
решения по UX. Процент по дефектам вырос потому, что учёт стал точнее (49.2), а
не потому, что появились новые исправления.

### 49.4 Долги учёта, закрытые в этой итерации

* **F-21 внесён в таблицу §3.** Раньше его там не было: правка шла в ветке,
  которую потеряли вместе с закрытым PR #46.
* **F-15 переведён из «частично» в «закрыт»** — по §33 и по проверке кода.
* **F-06 и F-07 переведены из «не начато» в «частично»** — по §14.1, §14.2 и
  §38.4. Открытым не осталось ни одного пункта: все три теперь «частично», и у
  каждого записано, что именно осталось.
* **Врезка «Состояние работ»** в начале документа помечена как срез на момент
  §10, с перечнем того, что устарело. Переписана не была: это исторический
  документ, и подменять историю сводкой нельзя.

Урок этой итерации: расхождение между «что записано в таблице» и «что в коде»
искажает не только процент, но и оценку рисков. F-15 полгода числился
незакрытым, хотя был закрыт — а значит, при планировании его считали работой,
которой не существует.

## 50. Холодный старт: базовая линия вместо обещания «летает»

### 50.1 Почему понадобился отдельный замер

В §46 было честно записано: разбор JSON из повторных вызовов убран, но **прирост
в кадрах не измерен**. Это оставляло главное слово запроса — «летает» — без
числа: улучшение кода было, доказательства скорости не было.

При этом данные уже собирались. `am start -W` печатал `TotalTime` в
`emulator-report/start-app.txt`, но никто это число не читал: ни сравнения, ни
базовой линии. Файл уходил в артефакт и там оставался. То есть проблема была не
в отсутствии измерения, а в отсутствии **чтения** измерения.

### 50.2 Что сделано

| Что | Было | Стало |
|---|---|---|
| Холодный старт | `TotalTime` в артефакте, без разбора | три запуска с `force-stop`, медиана, мин/макс в аннотации и отчёте |
| Холодный ли старт | никак не проверялось | `LaunchState` печатается и считается: `холодных=N` |
| Нет данных | «нет числа» = неотличимо от «0 мс» | предупреждение «число неизвестно, не 0» |
| Полупустой вывод | `состояния=UNKNOWN,COLD,UNKNOWN` читалось как успех | пустые состояния отброшены, `холодных=0` даёт предупреждение |
| Порог | — | **нет намеренно** |

Последняя строка — решение, а не недоделка. Порог, придуманный до измерения,
пришлось бы подгонять под полученный результат; это ровно та подгонка под ответ,
от которой предостерегает §46.5. Сначала числа, потом бюджет.

### 50.3 Что показал первый настоящий замер

Прогон `45216132150`:

```
[стол] холодный старт | рабочий стол: медиана=1234 мс (мин=993 макс=2223)
                                 стартов=3 холодных=3 состояния=COLD,COLD,COLD
```

Три из трёх — `COLD`, то есть это действительно холодный старт, а не тёплый
перезапуск. Разброс 993…2223 мс на программном рендере эмулятора большой, поэтому
сравнивать имеет смысл медиану между прогонами, а не отдельные числа.

**Чего это не доказывает.** 1234 мс на эмуляторе с `swiftshader_indirect` — не
время запуска на телефоне. Число нужно как база для сравнения «до/после» на том
же образе, и только для этого.

### 50.4 Падение, которое оказалось полезным

Первый прогон с замером (`45212976273`) упал. Разбор показал, что **замер был не
причиной**: проверка рабочего стола дала `узлов=0` ещё до него, при живом
процессе и приложении на переднем плане; в следующем прогоне на том же коде
снова стало 59 узлов. Это флак эмулятора, а не дефект приложения, и объявлять его
флаком только на этом основании было бы неправильно — ниже записано, почему.

Падение вскрыло два настоящих недостатка инфраструктуры проверок:

1. **Один и тот же текст на две разные причины.** «Отчёта нет за 40 с» писалась
   и когда экран не запустился вовсе, и когда эмулятор завис. Теперь причина
   пишется в сообщении: процесс не работает / `am start` с ошибкой / окно на
   экране, но отчёт не записан приложением. Добавлен ранний выход.
2. **Время ожидания не имело границы.** Четыре экрана по две попытки по 40 с —
   это до 320 с ожидания. Теперь при явных признаках незапустившегося экрана
   ожидание прекращается, а замер холодного старта выходит после двух пустых
   раундов.

### 50.5 Про флак — с указанием причины, а не как отговорка

Флак нельзя объявлять, не показав причину. Здесь причина такая: в
`45212976273` одновременно `узлов=0` **и** `focus-home` = «процесс жив, фокус
остался у системного лаунчера». То есть дерево интерфейса пустое при живом
процессе — состояние эмулятора, а не отказ кода. В `45216132150` тот же APK-код
дал 59 узлов и все четыре проверки темы. Формулировка «эмулятор» здесь означает
именно это совпадение признаков, а не общее «бывает».

### 50.6 Чем доказано

Прогон `45216132150`: 4/4 `success`, из них шаг эмулятора — `pass` за 6m38s.
Разбор вывода `am start` проверен на трёх видах синтетического ввода до
вливания: три старта (медиана считается, состояния читаются), пустой вывод
(«нет чисел», а не «0»), тёплый старт (`LaunchState: WARM` виден в отчёте).

### 50.7 Что осталось

* **Порог по времени** не выставлен: для него нужны хотя бы два прогона на
  неизменном коде, иначе бюджет будет взят с потолка.
* **Кадры FPS** по-прежнему не измеряются: `gfxinfo` на программном рендере
  показывает, что кадры идут, но не даёт числа, сравнимого с телефоном.
* **Замер только для рабочего стола.** Каталог и настройки открываются после
  жеста, и время «до первого кадра» для них так просто не снять.

### 50.8 Второй замер отменил вывод, который напрашивался

Два прогона подряд, **код идентичный** (во втором менялся только этот документ):

| Прогон | Медиана | мин…макс | Холодных |
|---|---|---|---|
| `45216132150` | **1234 мс** | 993…2223 | 3 из 3 |
| `45218382328` | **2544 мс** | 2252…2696 | 3 из 3 |
| `45220545170` | **3535 мс** | 3497…3637 | 3 из 3 |

Разница почти втрое на неизменном коде (1234 → 2544 → 3535 мс). Это значит, что
первое число нельзя было объявлять «временем холодного старта» и уж точно
нельзя было говорить «стало быстрее» по одному замеру — вывод, который
напрашивался после 50.3, оказался неверным, и хорошо, что он был проверен
вторым и третьим прогонами до того, как попал в README.

Важная деталь про сам разброс: min и max внутри прогона близки (993…2223 в
первом, 3497…3637 в третьем), то есть скачет не отдельный запуск, а **весь
прогон целиком** — разная загрузка общего раннера. Поэтому медиана из трёх
стартов внутри одного прогона шум внутри прогона и не убирает; нужна серия
прогонов.

Практические следствия, которые теперь записаны как правило:

* **Порог по абсолютному числу ставить нельзя.** 1234 и 2544 — это один и тот
  же код на одном и том же образе. Любой бюджет между ними был бы выдуман.
* **Сравнивать «до/после» можно только серией прогонов** (медиана из медиан,
  иначе шум эмулятора перевесит любую правку).
* **Один прогон после изменения кода ничего не доказывает** — ни ускорение, ни
  регресс. Это ограничение среды, а не придирка: программный рендер
  (`swiftshader_indirect`) на общем раннере даёт разброс вдвое.

## 51. Работа при старте в целых числах: один проход сборки впустую

### 51.1 Зачем ещё один счётчик, если время уже меряется

§50.8 показал, что миллисекунды на этом раннере непригодны: на неизменном коде
медиана холодного старта дала 1234, 2544, 3535, 1758 и 2696 мс. Любое
утверждение «ускорили на N мс» здесь было бы шумом.

Поэтому измеряется не время, а **работа**: сколько раз пересобирался рабочий
стол, сколько создано плиток, сколько из них папок и сколько создано для
приложения, которого ещё нет в данных. Это целые числа, и они не зависят от
загрузки раннера.

Публикуется в debug в `files/doxaiz_build_stats.txt`, читается в CI через
`run-as` и попадает в ту же строку, что медиана старта.

### 51.2 Первая версия счётчика врала — и это важнее самого счётчика

В первой версии каждая **папка** попадала в «плитки без данных»: у плитки папки
`appKey` — это идентификатор папки (`f_1`), а `appsByKey` содержит только
ключи приложений, поэтому проверка «нет в appsByKey» срабатывала всегда. На
столе две папки — счётчик показывал `wasted=2` и это выглядело как две
потерянные плитки.

Метрика, которая врёт, хуже отсутствия метрики: на неё опираются при решении,
что оптимизировать. Счётчик разделён на `folders` и `tiles_no_data`.

### 51.3 Что показал настоящий замер

Прогон `45239159001`, три холодных старта, все `COLD`:

```
работа: builds=2 builds_no_apps=1 tiles=15 folders=2 tiles_no_data=0 pages=2 apps=18
```

Читается так:

* `builds=2` — при холодном старте рабочий стол пересобирается **дважды**;
* `builds_no_apps=1` — первая пересборка сделана **до** прихода списка
  приложений, то есть заведомо впустую;
* `tiles=15 folders=2 tiles_no_data=0` — во второй, настоящей сборке все 15
  плиток получили данные; потерянных плиток нет.

Причина видна в коде: `onCreate` вызывает `applyTheme()`, который при
`rebuildPages` делает полную `rebuildDesktop()`. В этот момент
`AppRepository.start()` только поставлен в очередь, `appsByKey` пуст, и
`buildDesktopPageView` создаёт страницы с подсказкой «Страница N, удерживайте
пустую клетку» вместо плиток. Через несколько сотен миллисекунд приходит
`onAppsUpdated` и пересобирает всё заново.

### 51.4 Почему я НЕ стал это править сейчас

Соблазн простой: пропустить пересборку, пока `appsByKey` пуст. Но это правка
холодного пути запуска, а проверяет CI из него немногое:

* **жесты и drag&drop не проверяются вовсе** — а `rebuildDesktop()` сбрасывает
  `appTiles`, `desktopBadgeSlots` и вызывает `cancelDragCleanup()`;
* **случай «приложений нет» уже один раз обжёгся**: `buildInitialLayout` при
  пустом списке создавал и сохранял пустую страницу, флаг «построено»
  ставился — и рабочий стол оставался пустым навсегда (комментарий в
  `DesktopModel.buildInitialLayout`). Пропуск сборки без такой же
  аккуратности может дать похожий необратимый эффект;
* `pagerView` с нулём страниц должен корректно пережить все вызовы между
  `onCreate` и `onAppsUpdated` — это проверяется только чтением кода.

Поэтому находка записана как **работа, которую можно убрать**, а не как
сделанная оптимизация. Выигрыш известен и измерен: один полный проход сборки
(2 страницы, 2 подсказки, точки, док) не даёт ни одного видимого кадра.

### 51.5 Что нужно для правки

1. Флаг «сборка отложена» в `rebuildDesktop()` при пустом `appsByKey`.
2. Гарантированная сборка по приходу `onAppsUpdated` — она уже есть.
3. Сценарий в CI: **пустое устройство** (ни одного приложения) — рабочий стол
   обязан показать подсказку, а не остаться серым. Без этого сценария правка
   повторит историю с пустой сохранённой страницей.
4. Прогон с проверкой drag&drop, иначе регресс в перетаскивании не увидит
   никто.

Пункты 3 и 4 — новые проверки, которых сейчас нет; их отсутствие и есть
настоящая причина, по которой правка отложена.

### 51.6 Чем доказано

Прогон `45239159001`: 4/4 `success`, шаг эмулятора `pass`. Счётчики читаются
из приложения, а не вычисляются в скрипте, поэтому подделать их вывод нельзя
без правки кода. Числа `builds_no_apps=1` устойчивы: они получены на трёх
последовательных прогонах с разными медианами времени (2696, 1758, 1146 мс) —
то есть время плывёт, а работа остаётся той же.

## 52. Сколько стоит лишний проход сборки: ответ — немного

### 52.1 Зачем понадобился замер вместо рассуждения

§51 нашёл, что при холодном старте рабочий стол пересобирается дважды, и
`builds_no_apps=1` — первый проход идёт до прихода приложений. Из этого легко
сделать вывод «убрать проход — станет быстрее». Но вывод опирался на догадку:
первый проход строит **две подсказки**, а не 15 плиток, и мог стоить копейки.

Поэтому добавлены фазы старта в наносекундах, в тот же файл счётчиков:

| Поле | Что измеряет |
|---|---|
| `ms_total` | весь `onCreate` от первой строки до возврата |
| `ms_theme` | `applyTheme()` вместе с пересборкой стола |
| `ms_build_last` | последняя `rebuildDesktop()` |

### 52.2 Что показал замер

Прогон `45566518160`:

```
работа: builds=2 builds_no_apps=1 tiles=15 folders=2 tiles_no_data=0 pages=2 apps=18
        ms_total=136 ms_theme=57 ms_build_last=38
```

Читается так:

* **весь `onCreate` — 136 мс**;
* `applyTheme()` — **57 мс**, это 42 %;
* полная сборка стола (15 плиток, 2 страницы, док, точки) — **38 мс**;
* значит впустую потраченный первый проход, который строит 2 подсказки вместо
  15 плиток, стоит **единицы миллисекунд из 136**.

### 52.3 Вывод, который отменяет запланированную правку

Правка F-22 (не строить стол, пока не пришли приложения) дала бы выигрыш
порядка **1–3 % времени `onCreate`**. За это пришлось бы менять холодный путь
запуска, где:

* drag&drop не проверяется в CI вовсе;
* уже был случай, когда пустой список приложений оставил стол пустым навсегда.

**Правка не стоит риска.** Это записано числом, а не на словах: раньше я
откладывал её из осторожности, теперь — потому что выигрыш измерен и мал.
Разница принципиальная: осторожность можно переспорить, измерение — нет.

F-22 остаётся в таблице §3 как найденное и измеренное, но со снижением
приоритета: P4 → «не делать, выигрыш < 3 % `onCreate`».

### 52.4 Где на самом деле стоит искать

`applyTheme()` = 57 мс, из них 38 — сборка, которую **убрать нельзя** (она
строит то, что видит пользователь). Остаётся ~19 мс на всё прочее в
`applyTheme`, и 136 − 57 = 79 мс на остальной `onCreate` до неё.

Следующий вопрос поэтому не «как убрать лишний проход», а «что занимает 79 мс
до `applyTheme`». Это уже другой поиск, и он не требует правки холодного пути
вслепую.

### 52.5 Границы

* Числа — с эмулятора на программном рендере. Абсолютные значения на телефоне
  будут другими; отношение «лишний проход ≈ 2 %» — оценка сверху, потому что
  подсказки дешевле плиток.
* `ms_total` включает всё до конца `onCreate`, но не первый кадр. Пользователь
  ждёт именно кадр, и он приходит позже.
* Фазы пишутся только в debug и только из последнего запуска: это замер
  старта, а не накопительная статистика.

### 52.6 Разбивка `onCreate` на четыре части

Прогон `45567986130`:

```
ms_total=121 ms_init=37 ms_ui=43 ms_theme=33 ms_build_last=38
```

`ms_theme=33` здесь **меньше** `ms_build_last=38` из предыдущего прогона — но
это не ошибка: `ms_build_last` относится к последней сборке, которая в этом
прогоне произошла уже после `applyTheme` (в `onAppsUpdated`), а `ms_theme`
измеряет `applyTheme` целиком. Числа из разных прогонов складывать нельзя;
внутри одного прогона `ms_theme ≥` его собственной сборки.

Итог по структуре старта: **три почти равные части** — инициализация 37,
построение интерфейса 43, тема вместе со сборкой 33. Ни одна не доминирует.

### 52.7 Что это значит для дальнейшей работы

«Найти одну горячую точку и убрать» здесь не работает: 121 мс размазаны по
трём фазам, и каждая по отдельности даёт максимум ~30 % от `onCreate`.
Выигрыш, который можно получить без риска, — единицы процентов на фазу.

Отсюда решение: **дальше не оптимизировать `onCreate` точечными правками.**
Причины:

* ни одна фаза не является узким местом (разброс 33–43 мс);
* 121 мс — это `onCreate`, а не первый кадр; пользователь ждёт кадр, и он
  приходит позже, уже после `onResume` и разметки;
* правки холодного пути плохо покрыты проверками (drag&drop не проверяется
  вовсе) — то есть цена риска высока, а цена ошибки видна не сразу.

Честная формулировка итога по скорости за §50–§52: **измерено, что именно
происходит при старте, и измерено, что ни одна часть не является дешёвой
целью.** Ускорения это не даёт, но избавляет от правок, которые его не дадут
тоже, — а это уже не ноль.

### 52.8 Что дало бы настоящий выигрыш (и почему не сделано сейчас)

Реальный способ ускорить восприятие старта — не сокращать `onCreate`, а
**показывать кадр раньше**: рабочий стол виден сразу, а док, шторка, каталог и
настройки строятся после первого кадра. Это стандартный приём, и он даёт
десятки миллисекунд, а не единицы.

Почему не сделано в этой итерации:

* это перестройка порядка инициализации, а не точечная правка; при ней
  `quickShadeHelper`, `dynamicBarHelper` и `headsUpBannerHelper` создаются
  позже, чем их могут вызвать обработчики;
* CI проверяет только «экран показан и узлов не меньше 40» — регресс вида
  «шторка открылась раньше, чем построилась» он не поймает;
* без жилого устройства (§F-05) оценить, стало ли лучше по ощущениям, нельзя.

Это записано как направление, а не как обещание.

### 52.9 Падение, которое оказалось шумом раннера — с числами

Прогон `45570925176` (первая попытка): шаг эмулятора `fail` за 9m29s —
`[стол] home | узлов=0`, все четыре проверки темы без отчёта.

Признаки указывали не на код:

* `focus-home` = «на переднем плане com.doxaiz.launcher» — приложение работало;
* **фазы старта в том же прогоне: `ms_total=640`, `ms_init=285`** против 121 и
  37 в предыдущем.

Правка в том PR добавляет четыре вызова `System.nanoTime()` — это наносекунды,
не миллисекунды. Ускорить или замедлить фазу инициализации в семь раз она не
может.

Повторный запуск **того же коммита** (`rerun --failed`): 4/4 `pass`, шаг
эмулятора 5m23s, `[стол] home | узлов=59`, три холодных старта из трёх.

Вывод: перегрузка общего раннера, а не дефект. Причина названа числом —
`ms_init` вырос в 7,7 раза — а не словами «эмулятор бывает медленным».

## 53. Построение каталога ради экрана, который не показан: 19 мс

### 53.1 Гипотеза и откуда она взялась

В документации по холодному старту Android приём, который называют одним из
основных, звучит так: **не строить то, что не видно на первом кадре**, и
откладывать построение UI за пределы `onCreate` (ViewStub, ленивое построение,
`IdleHandler`) [1]. У нас на старте показан рабочий стол, а `applyTheme()`
строит заодно интерфейс каталога — чипы категорий, «частые», алфавитную полосу.

Гипотеза была конкретной: эта работа не нужна первому кадру, значит её цена —
готовый выигрыш.

### 53.2 Первое измерение дало ноль, и ноль был честным

`ms_drawer` (время трёх построителей каталога внутри `applyTheme`) показал **0**
на трёх прогонах подряд. Первым объяснением было «ошибка порядка публикации»,
и я его даже исправил — но ноль остался.

Настоящая причина: при первом `applyTheme()` **список приложений ещё пуст**, и
`rebuildDrawerRecent()`, `rebuildDrawerCategories()`, `rebuildAlphabetBar()`
выходят почти сразу. Ноль верный — и бесполезный: он измеряет не ту работу,
которую я подозревал.

### 53.3 Замер там, где работа действительно есть

Настоящая цена каталога платится в `onAppsUpdated`: `applyFilter()` по 18
приложениям, `rebuildDrawerCategories()`, `rebuildDrawerRecent()`.
Добавлен `ms_drawer_after`.

```
ms_total=543 ms_init=148 ms_ui=179 ms_drawer=0
ms_drawer_after=19 ms_theme=165 ms_build_last=73
```

**19 мс** — вся работа по каталогу после прихода приложений, из 543 мс
`onCreate`-подобной работы того же прогона. Это ~3,5 %.

### 53.4 Вывод: приём верный, выигрыш не тот

Отложить построение каталога до первого открытия — правка правильная по смыслу
и даёт **19 мс**. Для сравнения: на этом же раннере медиана холодного старта
гуляет от 1146 до 5461 мс между прогонами. 19 мс в этом шуме не измеряется
вообще.

Значит:

* **приём правильный** — он соответствует документации и не портит картину;
* **но это не «ускорение»**, а устранение работы, которой не должно быть в
  холодном пути; заметить её пользователь не сможет;
* делать её надо **не ради скорости**, а ради честности кода: экран, которого
  нет, не должен строиться.

Это записано, чтобы через месяц никто не ждал от этой правки «стало быстрее».

### 53.5 Где выигрыш действительно большой

По документации основные рычаги холодного старта, которые дают десятки и сотни
миллисекунд, — это:

1. **Baseline/Startup profiles** (AOT-компиляция горячего пути старта):
   называют выигрыш 20–40 %;
2. **показ кадра раньше данных** (skeleton, `windowBackground` вместо
   SplashActivity);
3. **вынос инициализации за `onResume`** (`IdleHandler`, App Startup).

Из них нам доступен второй и, частично, третий. Первый — самый большой — требует
`baselineprofile`-плагина и генерации профиля на устройстве; в CI это возможно,
но это отдельная работа с собственным риском: профиль собирается прогоном
макробенчмарка, а у нас нет ни одного макробенчмарка.

### 53.6 Чем доказано

Прогоны `45584269669`, `45588974309` — 4/4 `success`, числа читаются из
приложения через `run-as`. `ms_drawer_after=19` получено на двух прогонах
подряд (в первом строка обрезалась лимитом аннотации — это исправлено, лимит
для этой заметки поднят до 420 символов).

Попутно объяснено падение `45586180587`: `Сборка debug-APK` упала с
`429 Too Many Requests` от Maven Central, то есть зависимость не скачалась.
Повторный запуск того же коммита — 4/4. Это отказ сети, а не код.

### 53.7 Ссылки

[1] «Optimizing Android App Performance: Best Practices for Faster Startup» —
ViewStub и ленивое построение UI, откладывание невидимого;
«Baseline Profiles & Startup Optimization» — таблица целей по режимам запуска и
оценка выигрыша baseline-профилей 20–40 %;
«Cutting Android Cold Start from 3s to 800ms» — порядок работы: сначала
измерение (`am start -W`), затем разбиение инициализации на синхронную,
отложенную и фоновую.

## 54. Baseline и startup-профили: инфраструктура есть, профиля нет

### 54.1 Откуда взялось направление

По §52–53 точечные правки `onCreate` дают единицы процентов. Документация
Google называет другим рычагом **startup-профили**: подмножество baseline,
по которому build-система оптимизирует раскладку DEX. Заявленный эффект —
**15–30 % быстрее, чем при одном baseline-профиле** [1]. Это на порядок больше
того, что дали все правки §50–53 вместе.

Условия по документации: R8 включён и `dexLayoutOptimization` включён. У нас R8
уже включён по F-20 и проверяется отдельным шагом CI — то есть половина
требований выполнена ещё до этой работы.

### 54.2 Что сделано

| Что | Где | Зачем |
|---|---|---|
| Модуль-генератор | `baselineprofile/` (`com.android.test`) | прогон настоящих действий на подключённом устройстве и сбор правил ART |
| Startup-путь | `BaselineProfileGenerator.startup()` | только запуск до первого экрана; `includeInStartupProfile=true` добавляет этот путь в startup-профиль |
| Каталог | `BaselineProfileGenerator.drawerJourney()` + `LauncherProfileJourneys` | открыть «Все приложения» и прокрутить сетку; путь попадает в baseline, но не в startup-профиль |
| Плагин и доставка | `:app` | `androidx.baselineprofile`, `profileinstaller:1.4.1`, `baselineProfile project(':baselineprofile')` |
| DEX-layout | `app/build.gradle` | `dexLayoutOptimization` включается только если существует `startup-prof.txt`; без него R8 не падает на обычной release-сборке |
| Macrobenchmark | `StartupBenchmarks` | 6 тестов: холодный старт (`StartupTimingMetric`) и прокрутка (`FrameTimingMetric`), каждый с `None`, `Partial(Disable)` (3 JIT warmup) и `Partial(Require)` |
| Компиляция в CI | `.github/workflows/ci.yml` | `:baselineprofile:compileBenchmarkReleaseJavaWithJavac` компилирует исходники тестового варианта без connected-задач на каждом коммите |
| Ручной workflow | `.github/workflows/baseline-profile.yml` | API 34: генерация, R8-release и Macrobenchmark; артефакты сохраняются, коммит профилей — только по отдельному флагу в текущую ветку |
| AndroidX | `gradle.properties` | `android.useAndroidX=true` нужен для `profileinstaller` |

Профили **пока не сгенерированы**. Ручной workflow запускает
`:app:generateBaselineProfile`, проверяет непустые baseline/startup-файлы,
затем отдельным вызовом Gradle собирает R8-release и проверяет наличие
`assets/dexopt/baseline.prof`. Отдельный вызов нужен, чтобы конфигурация
`:app` увидела только что записанный startup-профиль. Генерация не включена в
обычную сборку.

### 54.3 Три падения, каждое названо по причине

Инфраструктура не заработала с первого раза, и это стоит записать: все три
ошибки типовые, и все три я нашёл по тексту, а не подбором.

1. **`unknown property automaticGenerationDuringBuild`** (`45684652064`).
   Свойства потребителя профиля (`saveInSrc`, `mergeIntoMain`,
   `dexLayoutOptimization`, `automaticGenerationDuringBuild`) относятся к
   расширению consumer в `:app`. У модуля-генератора — отдельный producer DSL;
   сейчас в нём настроено только `useConnectedDevices = true`, а свойства
   сохранения/слияния профиля остаются в `:app`.
2. **`android.useAndroidX property is not enabled`** (`45685554102`).
   Проект был написан на чистом Android API, AndroidX в нём не использовался
   вовсе. `profileinstaller` — AndroidX-зависимость, поэтому флаг обязателен.
   Jetifier намеренно выключен: старых support-библиотек нет.
3. **`Dex optimization based on startup profile has been turned on ... but there
   are no input baseline profile found`** (`45686563422`).
   Я включил `dexLayoutOptimization = true` до того, как в репозитории появился
   профиль. R8 требует входной файл и падает на
   `:app:minifyReleaseWithR8`. Флаг выключен до генерации профиля — теперь это
   записано в самом `build.gradle` рядом с флагом, чтобы порядок нельзя было
   перепутать молча.

Прогон `45687522464` после исправлений: 4/4 `success`.

### 54.4 Что нужно, чтобы получить выигрыш

1. После публикации workflow запустить вручную «Генерация и замер профилей»
   на ветке с изменениями. Он использует эмулятор API 34 с KVM, генерирует оба
   файла, собирает R8-release и запускает Macrobenchmark.
2. Проверить артефакт workflow: `baseline-prof.txt`, `startup-prof.txt`, APK,
   JSON и Perfetto-выводы. Опциональная кнопка `commit_profile` сохраняет
   только обновлённые профили коммитом в текущую рабочую ветку; `main` не
   изменяется этим workflow.
3. Для оценки пользовательского эффекта повторить сравнение на физическом
   устройстве. CI-эмулятор со SwiftShader годится для функциональной проверки,
   а не для цифр телефона. Порог нельзя брать из документации.
4. Сравнивать распределения всех трёх режимов: `None` показывает вариант без
   компиляции, `Partial(Disable, warmupIterations = 3)` — частичную компиляцию
   после JIT-прогрева без baseline, а `Partial(Require)` — сборку с профилем.
   Последнее сравнение с `Disable` отделяет вклад профиля лучше, чем пара
   `None`/`Require`. `StartupTimingMetric` даёт время до первого отображения,
   не TTFD (в `MainActivity` нет `reportFullyDrawn()`); `FrameTimingMetric`
   измеряет кадры каталога отдельно.

Успешная генерация профиля и Macrobenchmark пока не завершены. Ручные
workflow доходили до connected instrumentation, но падали при запуске
сценария каталога; результаты профиля и замеров не созданы. Локально в
песочнице нет Java, Android SDK и adb; обычная Gradle-сборка и компиляция
тестового модуля проверены в CI.

### 54.5 Границы

* **Ускорения пока нет.** В репозитории нет сгенерированных профилей; без
  `startup-prof.txt` DEX-layout остаётся выключен. Размер возможного эффекта
  неизвестен, и проценты из документации не являются результатом проекта.
* YAML обоих workflow и встроенные shell/Python-фрагменты проверены парсерами.
  CI `45700203477` прошёл: JVM-тесты 96/96, lint (0 ошибок), debug-APK,
  R8-release, прямую компиляцию `:baselineprofile:compileBenchmarkReleaseJavaWithJavac`
  и эмуляторную проверку приложения. Предыдущий прогон `45699616434` показал,
  что aggregate-задача `:baselineprofile:assemble` запускает connected-тесты и
  требует устройство; в обычном CI она заменена прямой компиляцией. Ручной
  workflow затем запускал connected instrumentation, но завершался с ошибкой
  пути каталога; успешной генерации профиля и Macrobenchmark пока нет.
* Профиль устаревает: если добавить экран и не добавить его в сценарий
  генератора, он останется без оптимизации. Это записано в самом генераторе.
* `profileinstaller` добавляет в APK зависимость — впервые за всю историю
  проекта, где «без сторонних зависимостей в рантайме» было заявленным
  принципом. Это осознанная плата: без него профиль не доставляется на
  устройства с Android ниже 12.

### 54.6 Ссылки

[1] «Create Startup Profiles» (developer.android.com): startup-профили дают
15–30 % сверх baseline, требуют R8 и `dexLayoutOptimization`; в AGP 8.1–8.2
оптимизация выключена по умолчанию и включается флагом в блоке `baselineProfile`
модуля приложения.
[2] «Create Baseline Profiles»: генератор — модуль `com.android.test` с
`targetProjectPath = ':app'`; профиль пишется в `src/<variant>/generated/baselineProfiles`.
[3] «Automated Performance Hygiene: Baseline Profiles and Macrobenchmarks in
CI/CD»: в CI профиль генерируется на устройстве; файл
`baseline-prof.txt` сохраняется как артефакт/исходник.
[4] «Benchmark release notes» (developer.android.com): `BaselineProfileRule.collect`
стабилен с 1.2.0; в 1.2.4 исправлена настройка source set для профиля в
benchmark-вариантах. Версия проекта закреплена на 1.2.4.
[5] AndroidX API reference: `BaselineProfileRule.collect` и
`CompilationMode.Partial` с `BaselineProfileMode.Require`.
[6] Android [performance-samples, `ScrollBenchmark.kt`](https://github.com/android/performance-samples/blob/main/MacrobenchmarkSample/macrobenchmark/src/main/kotlin/com/example/macrobenchmark/benchmark/scroll/ScrollBenchmark.kt):
перед прокруткой выбирается scrollable-элемент, затем выполняются повторные
fling-жесты в обе стороны.
[7] [Исходник `UiObject2`](https://github.com/androidx/androidx/blob/androidx-main/test/uiautomator/uiautomator/src/main/java/androidx/test/uiautomator/UiObject2.java):
результат `fling` означает, может ли элемент продолжать прокрутку в заданную
сторону; `false` не обязательно означает, что жест не выполнился — список мог
дойти до края.
[8] Android [performance-samples, `StartupProfileGenerator.kt`](https://github.com/android/performance-samples/blob/main/MacrobenchmarkSample/macrobenchmark/src/main/kotlin/com/example/macrobenchmark/baselineprofile/StartupProfileGenerator.kt):
отдельный путь запуска добавляется в startup-профиль через
`includeInStartupProfile = true`.
[9] Android [performance-samples, `StartupBenchmark.kt`](https://github.com/android/performance-samples/blob/main/MacrobenchmarkSample/macrobenchmark/src/main/kotlin/com/example/macrobenchmark/benchmark/startup/StartupBenchmark.kt):
сравниваются `None`, `Partial(Disable)` с JIT warmup, `Partial(Require)` и `Full`.
[10] AndroidX [`BySelector.java`](https://github.com/androidx/androidx/blob/androidx-main/test/uiautomator/uiautomator/src/main/java/androidx/test/uiautomator/BySelector.java): у селектора есть критерии `clickable(boolean)` и `scrollable(boolean)`, использованные в новом сценарии.

### 54.7 Ручная проверка (2026-11-28)

После слияния PR #60 первый workflow на `main` (`46140325132`) падал внутри
`android-emulator-runner`: action запускает строки `script` отдельными
`/usr/bin/sh`, а многострочный блок начинался с `set -euo pipefail`. Локально
подтверждено, что `sh` (dash) отвергает `pipefail`. В PR #61 сценарий вынесен в
`.github/scripts/baseline-profile-ci.sh` и передаётся runner одной командой
`bash ...`; CI PR прошёл JVM-тесты (96/96), lint, сборки и emulator smoke test.

Ручные прогоны `46141847232` и `46142384368` после исправления shell дошли до
instrumentation, но `:baselineprofile:connectedNonMinifiedReleaseAndroidTest`
упал: `LauncherProfileJourneys.openDrawerAndScroll()` не нашёл кнопку
`«Все приложения»` за 5 секунд. Запуск `46143111776` подтвердил то же; в
аннотации было `foreground=com.doxaiz.launcher`, но первый фрагмент UI hierarchy
показывал только status bar, поэтому причина отсутствия кнопки пока не установлена.

В коммитах `6c831cb` и `468d30f` добавлена компактная выборка package/UI узлов
и GitHub-аннотация с причиной Gradle-сбоя. В `7114ec9` добавлен резервный тап
по bounds из UI dump, если `UiSelector` не видит кнопку. Эти изменения ещё надо
проверить новым ручным прогоном. Все dispatch запущены с `commit_profile=false`;
никакие результаты генерации профиля не подтверждены. R8-проверка с входным
startup-профилем и Macrobenchmark ещё не дошли до выполнения. Ускорение не
измерено и не заявляется.

### 54.8 Сценарий прокрутки и состояние проверки

Сверил путь каталога с Android `performance-samples`: для Macrobenchmark там
выбирается прокручиваемый элемент и выполняются повторные fling-жесты в обе
стороны. В актуальном исходнике AndroidX `UiObject2.fling()` возвращает, можно
ли ещё прокручивать в выбранном направлении, а не просто факт отправки жеста.
Поэтому тест не должен объявлять ошибкой `false` на границе списка.

`LauncherProfileJourneys` переведён с `UiSelector`/`UiScrollable` на `By`,
`Until` и `UiObject2`: кнопка каталога по-прежнему имеет резервный тап по
координатам из UI dump; тест дожидается `GridView` с критерием `scrollable(true)`,
затем выполняет два fling-жеста вниз и вверх без проверки граничного boolean. В
`StartupBenchmarks` добавлены два контрольных теста `Partial(Disable, 3)` — для
старта и прокрутки; теперь сценарии покрывают `None`, `Disable` и `Require`.
Это изменения тестового контура, а не runtime-оптимизация лаунчера.

Исправление типов `BySelector` отправлено в коммите `81033df`. На этом SHA
успешно прошли push CI `46146983500` и PR CI `46146987324`: 96/96 JVM-тестов,
lint, debug APK/R8, компиляция генератора и Macrobenchmark, emulator smoke test.
Это подтверждает сборку тестового кода, но не генерацию Baseline Profile.

Ручной запуск `46147844951` с `commit_profile=false` прошёл компиляцию и дошёл
до `:baselineprofile:connectedNonMinifiedReleaseAndroidTest`, но упал до
генерации профиля: тест не нашёл кнопку `«Все приложения»`, хотя foreground и
package указывали на `com.doxaiz.launcher`. Причина установлена в настройках:
`Prefs.isShowDockDrawerBtn()` по умолчанию возвращает `false`, а `applyTheme()`
скрывает кнопку дока; при этом стандартный `getSwipeUpAction()` —
`SWIPE_UP_DRAWER`. Сценарий ошибочно считал необязательную кнопку обязательной.

Коммит `da1395a` добавил fallback на штатный свайп вверх по границам домашнего
экрана, если опциональная кнопка и coordinate tap недоступны. Push CI
`46148674465` и PR CI `46148678881` на этом SHA прошли: 96/96 JVM-тестов,
lint, сборки и emulator API 34. Ручной запуск `46148678871` подтвердил, что
каталог открылся и заголовок найден, но затем завершился на проверке
`GridView.scrollable(true)`: GridView присутствовал, но не сообщал
`scrollable=true` в режиме сетки. На эмуляторе малого числа установленных
приложений хватает, чтобы вся сетка поместилась на экране.

Коммит `a88f693` добавил доступное имя действия переключателя списка/сетки.
Профильный сценарий переводит каталог в одноколоночный список только когда
текущая сетка фактически не прокручивается; `benchmarkDrawer` подготавливает
режим в setup-блоке до снятия `FrameTimingMetric`, поэтому метрика не включает
само переключение вида.

На `a88f693` PR CI `46149809548` прошёл целиком, включая эмулятор API 34;
`gh pr checks 61` также показал pass. Push CI `46149805520` сначала упал на
проверке контраста текста в светлых настройках (тёмный текст не был обнаружен),
но повтор только упавших jobs завершился успехом; итоговый push run зелёный.

Ручной workflow `46149807494` (`commit_profile=false`, 17 мин 20 с) завершился
успешно. Workflow-скрипт подтвердил непустые baseline/startup-профили с
правилами, R8-release с `assets/dexopt/baseline.prof` и успешный connected
Macrobenchmark для заданных режимов. Артефакт `baseline-profile-8` сохранён
(28 131 126 байт); профиль не коммитился в ветку. Отчётный шаг Macrobenchmark
тоже завершился, но скачать job log и сам артефакт в этой среде не удалось
(EOF от Actions result service), поэтому отдельные JSON-медианы и их сравнение
здесь не перепроверены. CI-эмулятор использует SwiftShader; ускорение на
устройстве не измерено и не заявляется.

## 55. F-06: приватность экспорта, актуальная раскладка и релиз

### 55.1 Повторная проверка состава копии

В старом режиме `privacyIncluded=false` удалялись `hidden`, `renames` и
`customCategories`, но в JSON оставались `customSections` (имена разделов и
package names), `iconSwipeUp` (привязки жестов к приложениям) и
`lockedRecents` (закреплённые package names). Это персональные связи с
приложениями. Текст «только раскладка» и предложение передать такой JSON
переоценивали его приватность.

Была и гонка снимка: экспорт мог запустить асинхронное сохранение раскладки,
а затем сразу прочитать прежний JSON из `SharedPreferences`.

### 55.2 Исправление

* Копия **без приватных списков** исключает `hidden`, `renames`,
  `customCategories`, `customSections`, `iconSwipeUp`, `lockedRecents`,
  `protectHidden` и `hiddenStdCats`. **Полная копия** включает их только после
  явного выбора; пустые контейнеры тоже сохраняются, чтобы импорт мог очистить
  прежние списки.
* В обоих режимах остаются ключи приложений и названия папок рабочего стола,
  нужные для восстановления раскладки. JSON не зашифрован и не анонимен.
* Импорт игнорирует приватные поля, если `privacyIncluded=false`, даже если их
  вручную добавили в файл. При включённой защите изменение приватных данных
  требует авторизации. Старые файлы без `privacyIncluded` трактуются как полные
  копии.
* Для экспорта используется актуальный снимок `DesktopModel` в памяти, а не
  значение SharedPreferences, которое могла ещё не успеть обновить фоновая
  сериализация.

`BackupRollbackTest` проверяет режимы экспорта, актуальный снимок раскладки,
подменённые поля в копии без приватных данных, авторизацию и совместимость со
старым форматом.

### 55.3 Слияние и проверка релиза

PR #61 слит в `main` merge-коммитом `d20759fc239fd8cc2bca96a5b437cd4ebe0ad912`.
До слияния PR и push CI на `a37a7d7` прошли: 96/96 JVM-тестов, lint без ошибок,
сборки debug/R8, компиляция Macrobenchmark и emulator API 34.

Первый main CI `46158301144` сообщил о 0,00% тёмного текста на экране светлых
настроек. Повторно запущенная эмуляторная задача прошла без изменения кода; итог
run — `success`. Это подтверждает прохождение повторной проверки, но не
устанавливает причину первого расхождения замера.

Тот же workflow успешно обновил `v1.0.0`: APK сверился по SHA-256, оба MP4 —
побайтно с файлами в `docs/`, а тег `v1.0.0` перемещён на `d20759f`. В релизе
лежат `doxaiz-1.0.0.apk`, `apk-sha256.txt`, `doxaiz-1.0-overview.mp4` и
`doxaiz-launcher-demo.mp4`. Последний ролик — визуальный макет, не запись
устройства.

### 55.4 Остаточные ограничения

* `QUERY_ALL_PACKAGES` требует декларации в Play Console, только если приложение
  будет распространяться через Google Play. Для текущего GitHub Release это не
  требуется.
* CI проверяет сборку и сценарии на эмуляторе, но не измеряет ускорение на
  физическом устройстве. Отдельные JSON-медианы Macrobenchmark в этом аудите не
  перепроверены; численное ускорение не заявляется.

## 56. F-05: актуальные места вызова и границы точечных обновлений

### 56.1 Точный подсчёт

В `MainActivity.java` считались прямые вызовы после лексического исключения
комментариев и строк, а не результаты обычного `grep`. До правок этой секции
`rg` находил 51 текстовое совпадение: одно — объявление `rebuildDesktop()`,
одно — Javadoc, и 49 реальных call sites. Четыре вызова для бейджей и дока
заменены локальными путями. В следующем проходе шесть прямых вызовов из
перестановки приложений в папке и отложенного picker-refresh сведены к двум
защитным fallback-вызовам (чистое сокращение ещё на четыре). Переименование
папки также обновляется на месте, сохраняя один вызов как fallback. Вход и выход
из мультивыбора переключают чек-маркеры без rebuild; два прежних call sites
объединены в один fallback для структурных batch-действий или отсутствующего
реестра. В последнем проходе drag-and-drop получил условный
`rebuildDesktopAfterDragIfNeeded()`: принятый drop и автосозданная страница
сохраняют rebuild, а `DROP_NONE` без изменения раскладки — нет. В актуальном
исходнике осталось **38 прямых мест вызова** (плюс объявление и Javadoc). Это
число мест в исходнике, а не число пересборок за запуск.

Указанные ранее 47/51 в §11 и §35 — исторические оценки поиска; они не должны
читаться как единый точный счёт текущих вызовов. В строке F-05 таблицы §3 теперь
приведено число по актуальному дереву.

### 56.2 Точечные пути: бейджи, док и операции с папками

| Изменение | Было | Стало |
|---|---|---|
| Переключение белых точек — в настройках и в меню видимости | `rebuildDesktop()` | `refreshBadgesInPlace()` |
| Переключение способа бейджа (точка / значок / цифры / нет) | `rebuildDesktop()` | `refreshBadgesInPlace()` |
| Закрепление приложения в доке из меню плитки | Пересоздавались также все страницы | Только `rebuildDock()` |
| Вход/выход из мультивыбора без изменений модели | Полный rebuild при каждом переключении для добавления/удаления чек-маркеров | Реестр `appTiles` переключает чек-маркеры и badge-слоты на месте; rebuild нужен после batch-изменения раскладки или при неполном реестре |
| Переименование папки | Полный rebuild после каждого изменения имени | `refreshFolderTileInPlace()` обновляет подпись и accessibility-описание; rebuild остаётся только фолбэком при отсутствии View-ссылки |
| Перестановка приложения внутри папки | Полный rebuild для обновления превью и повторного открытия папки | `refreshFolderContentsInPlace()` меняет только превью папки, обновляет бейдж и повторно строит её модальное окно; rebuild — fallback |
| Добавление/удаление приложений в picker папки | Полный rebuild при «Готово», закрытии picker или переходе к другому окну | Изменения объединяются до выхода из picker; обновляются превью, счётчик в `contentDescription` и бейдж. Если папка опустела или View-ссылка недоступна, выполняется fallback rebuild |
| Меню папки: убрать приложение; каталог: добавить приложение в существующую папку | Полный rebuild после каждого действия | Если папка остаётся, обновляются превью, число приложений и бейдж через `folderTiles`; последний элемент удаляет папку и требует rebuild. Перенос уже размещённой плитки в папку всё ещё rebuild-ит стол, так как убирается исходная плитка |

При проверке обнаружено, что `Prefs.isShowNotificationDots()` сохранял состояние
переключателя, но `hasNotifDot()` и расчёт точек папки его не учитывали. Поэтому
переключатель мог менять настройку и запускать пересборку, не меняя вид бейджа.
Добавлен чистый `NotificationBadgePolicy`: бейдж показывается только при
включённом пользовательском переключателе, режиме не `NONE` и наличии
непрочитанного уведомления. Пять проверок политики подключены к
`LauncherChecksTest`; тесты `Audit60Tests` дополнены проверкой, что прямая
плитка страницы отличается от приложения только внутри папки или в доке.

Путь метки «новое» при первом запуске уже использует
`refreshAppTileInPlace()`. Дополнительно `DesktopModel.containsPageApp()` теперь
отделяет отдельную плитку страницы от элемента папки и дока: если запустили
приложение из каталога/папки и прямой плитки на странице нет, пересобирать стол
нечего. Полный rebuild оставлен защитным путём, только если модель содержит
прямую плитку, но её View нельзя обновить через реестр.

Реестр `folderTiles` хранит подпись и существующее превью каждой плитки папки.
Переименование меняет только видимый текст и `contentDescription`; перестановка
и picker состава подменяют превью внутри того же контейнера и обновляют бейдж.
Picker откладывает обновление до выхода, поэтому серия переключений не
перерисовывает плитку после каждого нажатия. Если папка удалена после удаления
последнего приложения или View-ссылка отсутствует, остаётся полный rebuild как
защитный путь. `FolderTileLabels` задаёт единый формат подписи и
accessibility-описания; форматирование проверяется в `DesktopTileRefreshTests`,
но сами Android View и их замену эти JVM-проверки не моделируют.

### 56.3 Классификация оставшихся вызовов

| Семейство | Оценка |
|---|---|
| `DesktopModel` меняет состав плиток или геометрию: добавление/удаление и перемещение элементов между страницами, создание/удаление папок, число страниц, раскладка, импорт/сброс, авто-добавление приложения | Пересборка оправдана: меняются клетки, координаты или набор дочерних View. Исключение — изменение порядка/состава внутри уже существующей папки, вынесенное в точечный путь ниже. |
| Изменение порядка/состава приложений внутри существующей папки | Перестановка, picker, снятие приложения в меню папки и добавление из каталога обновляют превью, `contentDescription` и бейдж через `folderTiles`; rebuild нужен как fallback, при удалении последнего приложения или переносе отдельной плитки в папку. |
| Колонки, масштаб/видимость подписей, выравнивание, конфигурация экрана и ветка `applyTheme()` с `rebuildPages` | Меняются размеры/геометрия или сам состав View. Перекраска без этих изменений уже идёт через `applyThemeColorsOnly()`. |
| Вход/выход из мультивыбора без изменения модели | `appTiles` добавляет/удаляет чек-маркеры на месте, а док переключается по уже существующему контейнеру. Создание папки и перенос выбранных элементов всё ещё требуют rebuild: там меняется раскладка. |
| `onAppsUpdated()` | В одном callback смешаны изменения состава приложений, скрытых ключей, переименованные Activity, авто-добавление и обновления пакетов/иконок. Там же приходит `repository.reload()` после простого переименования приложения, но callback не сообщает причину reload; считать каждый такой ответ «только подписью» небезопасно. |
| Переименование папки (`showRenameFolderModal`) | Обычный путь обновляет подпись и `contentDescription` через `folderTiles`; при отсутствии ссылки rebuild остаётся защитным фолбэком. |
| Некоторые ветки `finishActiveDrag()` | `rebuildDesktopAfterDragIfNeeded()` пересобирает после принятого drop или автосозданной страницы; `DROP_NONE` без структурного изменения возвращает исходную View и не вызывает rebuild. Дубликат приложения из каталога сохраняет отдельный rebuild из-за возможного обновления модели во время drag. Регрессию drag-and-drop и автосоздания/удаления страницы всё ещё нужно проверить. |

Итого: не все оставшиеся 38 мест объявляются «структурными». Отдельно
классифицированы изменения модели/геометрии, точечные обновления папок и
мультивыбора, смешанный callback обновления приложений и условные rebuild-
ветки жестов. Это граница для следующей итерации, а не повод массово заменить
все вызовы.

### 56.4 Проверка и то, чего она не доказывает

Добавлены JVM-проверки правила включения бейджей, различения отдельной плитки
страницы и форматирования accessibility-описания папки. В этой среде
`./gradlew testDebugUnitTest --no-daemon` не стартует: нет `java`/`JAVA_HOME`.
Локальный прогон, следовательно, не подтверждает последние изменения; до
слияния нужны CI JVM-тесты, Lint и сборка.

Физическое устройство не использовалось. Нужна отдельная регрессия: запуск
нового приложения с плиткой и без неё; переключение видимости/стиля бейджа,
включая бейдж папки; закрепление в доке; drag-and-drop с отменой и автодобавленной
страницей; создание, переименование и изменение папок; вход, выбор и выход из
мультивыбора. Эмуляторный CI не выдаётся за такую проверку, а ускорение на
физическом устройстве и отсутствие кадровых провалов не заявляются.

## 57. Последний белый литерал на обоях: точки карусели папок

### 57.1 Что искали и почему именно так

§37–§43 закрыли контраст по палитрам, а §41.5 честно записал границу: правки
шли по литералам, которые нашёл поиск по конкретным экранам. Чтобы проверить,
остались ли такие же, поиск шёл не по цветам палитры, а по самому признаку
дефекта — по `Color.WHITE` в `MainActivity.java`. До правки их было 15.

Четырнадцать из пятнадцати уже лежат на поверхности, которая гарантирует
контраст, и для каждой это пересчитано, а не принято на веру:

| Строка | Что это | На чём лежит | Худший случай |
|---|---|---|---|
| 1517, 1534 | значки «мультивыбор» и «настройки» каталога | цвет задаётся как белый, но перекрашивается в `theme.textPrimary` / `accentForegroundColor()` (строки 2110, 7760, 7763) | — |
| 2218, 3647, 4118 | подписи рабочего стола и дока | тёмная подложка `desktopLabelBackdrop()` | 15,00:1 |
| 3539 | точка уведомления | белая заливка с рамкой `Color.argb(220,0,0,0)` — контраст держит рамка | — |
| 3714 | подсказка «Страница одна» | та же тёмная подложка | 15,00:1 |
| 4056 | значок домашней страницы | `PAGE_INDICATOR_PLATE` | 15,00:1 |
| 4671 | сам выбор белого или тёмного foreground | — | — |
| 4893, 4901 | активный чип сортировки (12 sp) | `TILE_ACTIVE_BLUE` | 5,29:1 (Порцелан) |
| 7999 | значок выбора Главной страницы | `SWITCH_ON` | 4,54:1 (Графит) |
| 8158, 8163 | активная плитка настроек (10,5 sp) | `TILE_ACTIVE_BLUE` | 5,29:1 (Порцелан) |

Пороги: 4,5:1 для подписей 10,5–12 sp, 3:1 для графики. Все проходят.

### 57.2 Пятнадцатый — F-23

```java
d.setBackground(GlassTheme.makeCircle(act ? Color.WHITE : 0x55FFFFFF));
```

Точки-индикаторы карусели внутри папки (`MainActivity.java`, ветка
`allFolders.size() > 1`) рисуются поверх модального окна папки, то есть прямо по
обоям. Это ровно тот дефект, с которого начался §37, только в другом месте:
активная точка была чистым белым и на белых обоях давала **1,00:1**, неактивная
(`0x55FFFFFF`) — тоже **1,00:1** после сложения с фоном. Пользователь с
несколькими папками не видел, на какой из них находится.

Почему §37–§43 это пропустили: правки шли от найденных экранов (рабочий стол,
шторка, настройки, индикаторы страниц), а карусель папок открывается только при
двух и более папках — сценарий, который не попал ни в один из перечней.

### 57.3 Исправление

Точки переведены на ту же пару, что уже закреплена для маркеров страниц:
активная — тёмная подложка `PAGE_INDICATOR_PLATE` со светлой рамкой
`PAGE_HOME_BORDER`, неактивная — светлая заливка `0x99FFFFFF` с тёмной рамкой
`PAGE_INDICATOR_BORDER`. Расходящиеся обработки нужны именно потому, что обои
неизвестны: рамка, а не заливка, обязана держать 3:1 на своей крайности.

Для этого в `GlassTheme` добавлена перегрузка `makeCircle(int fillColor, int
strokeColor, int strokePx)`. Существующая одноаргументная версия не тронута: все
18 прежних мест вызова (`QuickShadeHelper` — 11, `MainActivity` — 4,
`SoundPanelHelper`, `HeadsUpBannerHelper`, `DynamicBarHelper` — по одному)
остаются на ней, новой перегрузкой пользуется одно место. Точкам также добавлено accessibility-описание
«Страница папки N из M (текущая)» — раньше `View` без текста не объявлял себя
TalkBack вообще.

### 57.4 Расчёт и его граница

Шесть новых проверок в `ContrastTest` (плюс одна уже существовавшая, она
приведена для сравнения) пересчитаны той же арифметикой, которую использует сам
тест (`Legibility.contrastRatio` + наложение слоя `flatten`):

| Проверка | Порог | Получено |
|---|---|---|
| *уже была в §43:* белый значок на подложке поверх белых обоев | ≥4,5 | 15,00:1 |
| активная точка (подложка) на светлых обоях | ≥3,0 | 15,00:1 |
| светлая рамка активной точки на тёмных обоях | ≥3,0 | 12,40:1 |
| тёмная рамка неактивной точки на светлых обоях | ≥3,0 | 5,74:1 |
| заливка неактивной точки на тёмных обоях | ≥3,0 | 7,37:1 |
| прежняя белая точка на светлых обоях | <3,0 | 1,00:1 |
| прежняя `0x55FFFFFF` на светлых обоях | <3,0 | 1,00:1 |

Граница та же, что в §56.4: `java` и `javac` в этой среде отсутствуют
(`/usr/lib/jvm` нет, `JAVA_HOME` пуст, поиск по файловой системе бинарников не
нашёл), поэтому `./gradlew testDebugUnitTest` не запускался. Числа выше —
пересчёт формулы, а не результат прогона `ContrastTest`. Синтаксический разбор
прошёл для 38 Java-файлов, `git diff --check` чист. Как выглядит карусель
папок на экране — не проверялось: для этого нужны две и более папок и светлые
обои.

### 57.5 Пересчёт готовности

§49.2 писала «21 находка», хотя таблица §3 к тому моменту уже содержала 22 —
F-22 добавлен в §52, а учёт не обновлён. Это ровно та ошибка, которую §49.4
назвал искажающей оценку рисков, поэтому она исправлена вместе с F-23:

| Уровень | Всего | Закрыто | Частично | Открыто |
|---|---|---|---|---|
| P1 | 1 | 1 | 0 | 0 |
| P2 | 6 | 3 | 3 (F-05, F-06, F-07) | 0 |
| P3 | 13 | 13 | 0 | 0 |
| P4 | 3 | 3 | 0 | 0 |
| **Итого** | **23** | **20** | **3** | **0** |

Взвешенно (частично = 0,5): **21,5 / 23 = 93,5 %**. Рост на 1,0 п. п. против
§49.2 складывается из двух разных вещей, и их нельзя читать как одну:
+0,7 п. п. — учёт F-22, кода в этом не менялось; +0,3 п. п. — закрытый F-23.

> **Срез устарел в той же сессии.** В §58 добавлена находка F-24, в §59 — F-25.
> Актуальный пересчёт — в §70: 30 находок, 28,5 / 30 = 95,0 %.

По критерию «готово» из README картина обратная: число не выросло. Из семи
строк §49.3 по-прежнему выполнены четыре — **4 / 7 = 57 %**. Ни одна правка
этой итерации не касается «Реального устройства», «Подписи релиза» и
«Шифрования бэкапа», поэтому и двигать процент им неоткуда.

Отдельная честность нужна про сами эти четыре. Они подтверждены прогоном CI на
последнем слитом коммите (96/96 JVM-тестов, `46148678881`), а накопленные
правки текущей ветки **не компилировались ни разу** — ни локально, ни в CI.
Строки «Сборка, lint, JVM-проверки», «Запуск на Android 14» и «Светлая тема»
закреплены тестами, а тесты не запускались. Поэтому 57 % — это состояние
последнего проверенного коммита, перенесённое на ветку, а не измеренное
свойство рабочего дерева. Придумывать для него отдельный процент — ровно то
«число из воздуха», против которого написан §49.1: пока CI не отработает эти
правки, корректная формулировка — «57 %, не подтверждено для текущих правок».

Открытыми остаются три строки, требующие телефона, ключа и решения, которых в
этой среде нет.

## 58. Белые литералы на тематических заливках: F-24

### 58.1 Почему поиск пришлось повторить

§57 искал `Color.WHITE` в `MainActivity.java` — и нашёл 15 вхождений, из которых
дефектом оказался один. Это оставляло вопрос, на который §57 не ответил: те же
литералы есть и в остальных файлах лаунчера. Поиск по остальным
`app/src/main/java/com/doxaiz/launcher/` дал 21 вхождение в семи файлах.

Из них отброшены по причине, а не по виду:

| Место | Почему не дефект |
|---|---|
| `IconHelper.java:73` | маска для вырезания иконки — не цвет интерфейса |
| `ShadeSelfCheck.java:470` | `isNear(rgb, Color.WHITE, 10)` — сам пиксельный тест ищет белый |
| `QuickShadeHelper.java:125, 137, 139` | это `onSurfaceColor()` / `onTileColor()` — те самые тематические помощники, которые пришли на смену литералам в §37 |
| `QuickShadeHelper.java:1404–1405` | белый на `TILE_ACTIVE_BLUE` / `TILE_ACTIVE_GREEN`, обе пары уже в `ContrastTest` (≥4,5:1 во всех стилях) |
| `QuickShadeHelper.java:1515` | иконка на `SLIDER_FILL`, цвет уже тематический: 5,29:1 (Порцелан) и 15,59–16,14:1 в тёмных стилях |
| `QuickShadeHelper.java:3698` | точки страниц шторки: активная 15,14–19,53:1, разбор ниже |
| `HeadsUpBannerHelper.java:569` | `otpChipText()` — уже ветвится по `LIGHT_SURFACES` |
| `SoundPanelHelper.java:393` | глиф чипа на `chipActiveBg`, пара покрыта тестом; приведён к `theme.chipActiveText` для согласованности с подписью рядом |

Остались два места, и оба — реальные.

### 58.2 Кнопки положения Dynamic Bar — худший случай из найденных

```java
posBtns[i].setTextColor(sel ? Color.WHITE : GlassTheme.TEXT_PRIMARY);
posBtns[i].setBackground(GlassTheme.makeRoundedRect(
        sel ? GlassTheme.ACCENT_BLUE : GlassTheme.SHADE_TILE_OFF, dp(12)));
```

Подпись 12,5 sp, то есть порог 4,5:1. `ACCENT_BLUE` в тёмных стилях **светлый** —
это не случайность палитры, а ровно то, из-за чего в `ContrastTest` уже стояла
обратная проверка «акцент как подпись на мягкой подложке не проходит (4,09:1)».

| Стиль | `ACCENT_BLUE` | Белый на нём | Порог |
|---|---|---|---|
| Порцелан | `#2169CD` | 5,29:1 | проходит |
| Киберпанк | `#B9A0FF` | **2,20:1** | 4,5 |
| **Графит (по умолчанию)** | `#91BCEB` | **1,98:1** | 4,5 |
| Сакура | `#F0A4BE` | **1,95:1** | 4,5 |

Три стиля из четырёх, включая дефолтный: подпись выбранной кнопки положения
практически не читается. Комментарий в коде при этом утверждал обратное —
«Выбранная кнопка залита акцентом (белая подпись читается)». Это и есть форма, в
которой дефект переживает проверки: утверждение записано комментарием, а не
проверкой.

Исправление — `GlassTheme.accentForegroundColor()`, который существует ровно для
этого и возвращает `#FFFFFF` на светлых поверхностях и `#18181B` на тёмных:
5,29 / 8,04 / 8,94 / 9,08:1.

### 58.3 Глиф громкости

```java
final ImageView ico = VectorGlyphs.makeIconView(ctx, glyph, 18, Color.WHITE);
ico.setBackground(GlassTheme.makeCircle(GlassTheme.SHADE_TILE_OFF));
```

Метод `buildVerticalBar` живой: вызывается из `buildCompactPopup` (строка 100) и
`buildExpandedPanel` (строка 214), оба доходят из `MainActivity` (6333, 6365).

У «Порцелана» `SHADE_TILE_OFF` светлый — `#E2D9CA`, — и белый глиф на нём давал
**1,40:1**. Значок громкости исчезал. В трёх тёмных стилях всё было в порядке
(12,99–14,58:1), поэтому дефект виден только в светлой теме.

Исправление — `theme.textPrimary`: 11,87–13,52:1 во всех четырёх стилях.

### 58.4 Почему тесты это пропустили — и это важнее самих чисел

Обе пары **уже были проверены** в `ContrastTest`, и обе проверки были зелёными:

* «подпись на выключенной круглой плитке» — `TEXT_PRIMARY` на `SHADE_TILE_OFF`,
  ≥4,5:1;
* «подпись активного чипа» — `chipActiveText` на `chipActiveBg`, ≥4,5:1.

Проверялась палитра. Код применял не палитру, а литерал. Тест не может поймать
такую ошибку в принципе — он не знает, какой цвет взял вызывающий код. Это ровно
тот разрыв, который §37 назвал «палитра была правильной, но не ловит ошибку в
применении», и который §41.5 записал как незакрытую границу.

Дополнительно: первая из этих проверок стояла **вне** цикла по стилям (цикл —
строки 181–279, проверка — 347), в блоке с пометкой «светлая шторка». То есть
пара считалась только для Порцелана. Обе новые проверки внесены внутрь цикла и
считаются для 4 стилей × 3 уровней непрозрачности.

Добавлено 4 проверки:

| Проверка | Порог | Худший случай |
|---|---|---|
| `textPrimary` на `SHADE_TILE_OFF` (глиф громкости) | ≥3,0 | 11,87:1 |
| `accentForegroundColor()` на `ACCENT_BLUE` (кнопка положения) | ≥4,5 | 5,29:1 |
| прежний белый глиф на светлой подложке | <3,0 | 1,40:1 |
| прежняя белая подпись на синем акценте тёмного стиля | <4,5 | 1,95:1 |

### 58.5 Точки страниц шторки: найдено, не исправлено, и почему

`QuickShadeHelper.java:3695–3698` — неактивные точки 1,54:1 (Порцелан),
2,95–3,03:1 в тёмных стилях. Ниже порога 3:1. Не исправлено сознательно, и
отличие от F-23 нужно проговорить, иначе два стандарта в одном документе
выглядят произвольно:

* в F-23 точки лежали на **произвольных обоях** и нечитаемой была **активная**
  точка — пользователь не мог определить текущую страницу;
* здесь поверхность тематическая и известная, активная точка даёт
  15,14–19,53:1, а неактивная — декоративный маркер, информация которого
  продублирована активной.

Это наблюдение, а не закрытая находка: в таблицу §3 не внесена.

### 58.6 Пересчёт и граница проверки

Таблица §3, пересчитанная скриптом по строкам, а не по памяти:

| Уровень | Всего | Закрыто | Частично | Открыто |
|---|---|---|---|---|
| P1 | 1 | 1 | 0 | 0 |
| P2 | 6 | 3 | 3 (F-05, F-06, F-07) | 0 |
| P3 | 14 | 14 | 0 | 0 |
| P4 | 3 | 3 | 0 | 0 |
| **Итого** | **24** | **21** | **3** | **0** |

Взвешенно (частично = 0,5): **22,5 / 24 = 93,8 %**. Против 93,5 % в §57.5 — рост
на 0,3 п. п., ровно цена одной закрытой находки в знаменателе из 24.

Здесь стоит зафиксировать собственную ошибку: в первой редакции этого раздела
было написано «22 / 24 = 91,7 %» с выводом, что процент упал. Оба числа были
неверны — три частично закрытые находки дают 1,5, а не 1, и процент вырос, а не
упал. Ошибка ровно того рода, от которого предупреждает §49.1: число, посчитанное
в голове и записанное как факт. Пересчёт теперь делается скриптом по строкам
таблицы §3, и в тексте остаются только его выходные числа.

По критерию «готово» из README — без изменений, 4 из 7: ни одна из двух правок
не касается устройства, подписи или шифрования копии.

Граница та же, что в §57.4: `java` и `javac` в этой среде отсутствуют, поэтому
`./gradlew testDebugUnitTest` не запускался. Числа выше — пересчёт формулой
`Legibility.contrastRatio` и наложением слоя, как это делает сам `ContrastTest`,
а не результат его прогона. Синтаксический разбор прошёл для 38 Java-файлов,
`git diff --check` чист. Как выглядят панель громкости и настройки Dynamic Bar на
экране — не проверялось.

## 59. Мёртвые поля палитры и проверка, которая чуть не стала ложной находкой

### 59.1 Зеркальный класс: тёмные литералы

§57–§58 искали белые литералы. Логичный следующий шаг — зеркальный класс: тёмные
литералы, которые проваливаются на светлой палитре. Комментарий в
`DynamicBarHelper` прямо вспоминал такой случай («на светлой палитре тёмный
литерал 0xFF28282E выглядел провалом»), поэтому класс выглядел перспективным.

Поиск по `0xFF18181B|0xFF000000|Color.BLACK|0xFF28282E|0xFF1A1A1E|0xFF1F1F24|
0xFF2E2E34|0xFF303642|0xFF121212` дал **8 вхождений во всём лаунчере**, и ни
одно не дефект:

| Место | Что это |
|---|---|
| `SoundPanelHelper.java:326`, `DynamicBarHelper.java:1304`, `ShadeSelfCheck.java:21` | комментарии, вспоминающие уже исправленные литералы |
| `QuickShadeHelper.java:1515` | `LIGHT_SURFACES ? Color.WHITE : 0xFF18181B` — дословный дубликат `accentForegroundColor()`; 5,29–16,14:1 |
| `MainActivity.java:4663` | кандидат «тёмный» в выборе по фактическому WCAG-контрасту |
| `GlassTheme.java:62` | тело самого `accentForegroundColor()` |

Отрицательный результат тоже результат: зеркального класса дефектов в коде нет.

### 59.2 Ложная находка, которую нужно записать

Полупрозрачные белые литералы дали подозрительное место — плитку «+ Добавить»
в модалке папки:

```java
plusBox.setBackground(GlassTheme.makeGlassRect(this, 0x4432343C, 0x26FFFFFF, cornerDp, 0.8f));
ImageView pIv = VectorGlyphs.makeIconView(this, "plus", 26, 0xE6FFFFFF);
```

Заливка непрозрачна всего на 27 %. Первый расчёт — плитка прямо на обоях — дал на
белых обоях подложку `#C8C9CB` и глиф `#FAFAFA`, то есть **1,59:1**. Это
выглядело как точная копия F-23.

Расчёт был неверным: плитка лежит не на обоях, а внутри модалки папки, у которой
`modalOverlay` залит `FOLDER_SCRIM` (86–90 % непрозрачности, очень тёмный).
Правильная стопка — обои → скрим → заливка → глиф:

| Обои | Подложка | Глиф | Контраст |
|---|---|---|---|
| белые (худший случай) | `#2A2B2F` | `#EAEAEB` | **11,76:1** |
| серые | `#1D1F22` | `#E9E9E9` | 13,61:1 |
| чёрные | `#101215` | `#E8E8E8` | 15,31:1 |

Дефекта нет. Записываю это подробно по двум причинам. Первая: число 1,59:1 уже
было посчитано и выглядело убедительно — если бы оно ушло в отчёт без проверки
стека слоёв, в аудите появилась бы выдуманная находка, а в коде — ненужная
правка. Вторая: это тот же урок, что в §58.6, только с другой стороны — считать
нужно то, что видит пользователь, а не то, что удобно посчитать.

Чтобы проверка не потерялась, стопка внесена в `ContrastTest` целиком:
`compositeOver(FOLDER_SCRIM, белый)` → заливка → глиф, порог 3:1, по всем четырём
скримам. Худший случай 11,76:1. Вторая новая проверка — сам скрим различим на
белых обоях: 14,76:1.

### 59.3 F-25: три поля палитры без читателей

Поиск по `folderBgColor|folderBorderColor` по всему репозиторию (включая тесты и
все модули) нашёл только объявления, параметры конструктора и присваивания —
**ни одного чтения**. Систематическая проверка всех `public final int` полей
`GlassTheme` скриптом:

```
public final int полей в GlassTheme: 31
не читаются нигде вне GlassTheme.java: 3
   - folderBgColor
   - folderBorderColor
   - ornamentAccentColor
```

Про `ornamentAccentColor` отдельно: палитры передают в него статический
`ORNAMENT_ACCENT`, но потребители декоративных рамок читают тот же статик
напрямую, поэтому поле экземпляра мёртвое при живом статике.

Все три поля есть уже в базовом коммите `95f38b8`, то есть ветка их не добавила.
F-19 («неиспользуемые импорты/поля/методы») здесь не виноват: он был заявлен по
`MainActivity.java` и в его границах закрыт честно. Это отдельный пропуск —
палитра в его список не входила.

Последствие не косметическое: раз поля не подключены, поверхности папок берут
литералы `0xCC232328` (сквиркл иконки папки) и `0x4432343C` (плитка «+») во всех
четырёх темах. Контраст от этого не страдает — обе поверхности проверены в §59.2
и держатся за скримом, — но палитра выглядит тематической там, где она не
применяется, и следующий читатель сделает из этого неверный вывод.

### 59.4 Что сделано и что сознательно не сделано

Сделано: оба места задокументированы в `GlassTheme` — прямо у полей написано, что
читателей нет, какие литералы используются вместо них и какой у них контраст. Это
нулевой риск и снимает главное последствие — ложное впечатление о тематичности.

Не сделано: удаление полей. Оно требует правки конструктора и четырёх вызовов
`new GlassTheme(...)`, где аргументы positional; при отсутствии `javac` в этой
среде ошибиться порядком аргументов и не заметить этого проще, чем получить
выгоду от удаления трёх `int`. Это осознанный выбор, а не забывчивость: F-25
остаётся «частично» именно поэтому.

### 59.5 Пересчёт

Таблица §3, пересчитанная скриптом по строкам:

| Уровень | Всего | Закрыто | Частично | Открыто |
|---|---|---|---|---|
| P1 | 1 | 1 | 0 | 0 |
| P2 | 6 | 3 | 3 (F-05, F-06, F-07) | 0 |
| P3 | 14 | 14 | 0 | 0 |
| P4 | 4 | 3 | 1 (F-25) | 0 |
| **Итого** | **25** | **21** | **4** | **0** |

Взвешенно (частично = 0,5): **23 / 25 = 92,0 %**. P4 опустился со 100 % до 88 %.

Процент снизился с 93,8 % — и это единственный честный способ отразить итерацию,
в которой код не исправлялся, а была найдена новая незакрытая строка. Ни одна
правка этой итерации не меняла поведение интерфейса: добавлены два Javadoc и две
проверки контраста.

По критерию «готово» из README — без изменений, 4 из 7.

Граница та же: `java` и `javac` отсутствуют, `./gradlew testDebugUnitTest` не
запускался. Числа — пересчёт той же арифметикой, что и в `ContrastTest`
(`compositeOver` + `contrastRatio`), а не результат прогона. Синтаксический
разбор и `git diff --check` пройдены.

## 60. Частный DNS обещал скорость, которую не измеряет: F-26

### 60.1 Как нашлось

§57–§59 закрыли класс контрастных дефектов. Вторая половина исходной задачи —
достоверность сообщений — до этого хода была проверена только в двух файлах
(`DoxaizLockService`, `MemoryHelper`). Поэтому поиск шёл не по цвету, а по
обещаниям: `ускор|мгновенн|быстрее|увелич|улучш|оптимиз|усил|стабильн|минимальн`
по всем пользовательским строкам.

Большинство совпадений оказались названием экрана «Все приложения» или честными
формулировками. В частности, модалка авто-улучшения сети прямо говорит обратное
обещанию: «Перепроверка канала **не может усилить сигнал** Wi-Fi — он зависит от
роутера и расстояния», и отправляет за настоящими замерами в отдельную
программу. То есть стандарт честности в файле уже был.

Нарушала его одна строка — Частный DNS.

### 60.2 Что обещалось и что делает код

| Где | Было |
|---|---|
| `MainActivity.java:9303`, строка настроек | «Быстрый Частный DNS (**ускорение отклика**)» |
| `MainActivity.java:11356`, модалка | «Вставьте его в пункт «Частный DNS» (**ускоряет открытие сайтов** без сторонних приложений)» |
| `11371`, провайдер | «Google DNS (**быстрый и стабильный**)» |
| `11372`, провайдер | «Cloudflare 1.1.1.1 (**минимальная задержка**)» |
| `11373`, провайдер | «Яндекс DNS (**быстрый отклик** в РФ)» |

Что код делает по факту:

```java
Toast.makeText(this, "Скопировано: " + p[1] + " → вставьте в «Частный DNS»", ...);
NetworkQualityHelper.copyDnsAndOpenSettings(this, p[1]);
```

Копирование адреса в буфер и переход в системные настройки сети. Единственное
измерение рядом — `networkHelper.inspect()`, которое возвращает `dnsSummary`,
то есть **текущее** состояние DNS, а не сравнение кандидатов. Задержки не меряются
ни по одному из пяти провайдеров, порядка между ними нет.

По существу: Частный DNS — это DNS-over-TLS, шифрование запросов. Быстрее от
него само по себе не становится; добавляется TLS-рукопожатие. Утверждение
«ускоряет открытие сайтов» не подтверждалось ничем.

Это тот же класс, что и сообщения об очистке памяти, закрытые ранее: интерфейс
заявляет эффект, которого приложение не производит и не проверяет.

### 60.3 Исправление

Подписи переведены на то, что проверяемо:

* строка настроек — «Частный DNS (шифрование запросов)»;
* модалка — «запросы к серверу пойдут по шифрованному каналу (DNS-over-TLS).
  Скорость зависит от вашего канала и географии, лаунчер её не измеряет»;
* провайдеры — «публичный резолвер Google», «публичный резолвер Cloudflare»,
  «резолвер Яндекса, узлы в РФ».

Фильтрация у AdGuard и блокировка вредоносных доменов у Quad9 оставлены: это
свойства самих сервисов по их документации, а не замер лаунчера. Функция не
изменилась — тот же список, то же копирование, тот же переход в настройки.

### 60.4 `UiClaimBudgetTest` и его первая версия, которая не работала

Добавлен тест на 20 проверок: пять запрещённых формулировок, три обязательных
фрагмента, пять пар «название + адрес» провайдера и два свойства сервисов.
Обязательные фрагменты нужны, чтобы правку нельзя было «закрыть» удалением
подписи — тогда тест остался бы зелёным на пустом месте.

**Первая версия теста падала, и это стоит записать.** Она искала запрещённые
фразы по всему файлу и находила их в моих же комментариях, объясняющих правку:
строка 9306 цитировала «ускорение отклика», строка 11381 — «минимальная
задержка» и «быстрый отклик». То есть тест ловил prose о дефекте, а не дефект.

Исправлено фильтром комментариев (`//`, `*`, `/*`), причём фильтр применён и к
обязательным фрагментам: без этого подпись можно было бы удалить, оставив только
комментарий, и тест всё равно прошёл бы. После правки все 20 проверок проходят.

Отдельно про границу теста: это **регрессионная проверка конкретных мест, а не
общий храповик**. Общий запрет слов «быстрый» и «мгновенно» дал бы ложные
срабатывания — «Мгновенное переключение Wi-Fi» действительно открывает системную
панель мгновенно, а «реакция быстрее» у режима авто-улучшения описывает интервал
опроса в 10 с. Отличить измеримое утверждение от неизмеримого разбором строк
нельзя; тест этого и не заявляет.

### 60.5 Побочная проверка: SafeModeActivity

Поиск `setTextColor` с литералом привёл в `SafeModeActivity.java` — экран
аварийного возврата, который до этого хода контрастом не проверялся вовсе. У
него намеренно своя палитра (он не должен зависеть от `GlassTheme` и `Prefs`:
падать может именно она). Все подписи там 11,5–21 sp, то есть порог 4,5:1.

| Пара | Контраст |
|---|---|
| заголовок `#F1F5F9` на `#0E1116` | 17,26:1 |
| второстепенный `#9AA6B2` на `#0E1116` | 7,63:1 |
| причина сбоя `#F87171` на `#171C24` | 6,18:1 |
| **главная кнопка `#3B9EFF` на `#12304F`** | **4,82:1** |
| подпись главной кнопки `#9AA6B2` на `#12304F` | 5,43:1 |
| обычная кнопка `#F1F5F9` на `#171C24` | 15,61:1 |
| подпись обычной кнопки `#9AA6B2` на `#171C24` | 6,90:1 |

Провалов нет, худший случай 4,82:1. Дефекта нет и в таблицу §3 это не вносится;
записано потому, что «проверено и чисто» для нового файла — тоже результат, и
без записи следующий аудит будет проверять его заново.

### 60.6 Пересчёт

Таблица §3, пересчитанная скриптом по строкам:

| Уровень | Всего | Закрыто | Частично | Открыто |
|---|---|---|---|---|
| P1 | 1 | 1 | 0 | 0 |
| P2 | 6 | 3 | 3 (F-05, F-06, F-07) | 0 |
| P3 | 15 | 15 | 0 | 0 |
| P4 | 4 | 3 | 1 (F-25) | 0 |
| **Итого** | **26** | **22** | **4** | **0** |

Взвешенно (частично = 0,5): **24 / 26 = 92,3 %**. Рост с 92,0 % — цена одной
закрытой находки.

По критерию «готово» из README — без изменений, 4 из 7.

Граница: `java` и `javac` в этой среде отсутствуют, `./gradlew
testDebugUnitTest` не запускался. Все 20 проверок `UiClaimBudgetTest` и таблица
контраста SafeModeActivity пересчитаны отдельным скриптом, повторяющим логику
теста и формулу `Legibility.contrastRatio`, — это не результат прогона JVM-теста.
Синтаксический разбор и `git diff --check` пройдены. Как выглядят строка
настроек и модалка на экране — не проверялось.

## 61. Правка формулировок была, а проверки на неё не было: F-27

### 61.1 Что нашлось

§60 закрыл обещания в `MainActivity`. Логичный следующий шаг — проверить, что
**уже исправленные** формулировки об очистке закреплены тестом, а не только
написаны правильно один раз.

Проверка показала разрыв. `MemoryHelperTests` фиксирует честность сообщений
`MemoryHelper` напрямую — в частности, строка 42 asserts, что в сообщении о
блокировке платформой нет слов «освобождено» и «очищено». А тост оверлея
«Недавних» строился вот так:

```java
String recentsStatus = systemCleared
        ? "Команда очистки Recents отправлена."
        : "Очистка Recents не подтверждена; записи скрыты только в Doxaiz.";
```

Строка собиралась прямо в callback `boostRamAsync`, внутри
`AccessibilityService`. Проверить её можно было только на устройстве — то есть
ни один из трёх тестов, ссылающихся на `DoxaizLockService`
(`ThemeLiteralBudgetTest`, `SilentCatchBudgetTest`, `Audit54Tests`), формулировку
не касался. Правка была незащищённой: следующий человек мог вернуть «всё
очищено», и все прогоны остались бы зелёными.

### 61.2 Что сделано

Формулировка вынесена в пакетно-видимый статический метод:

```java
static String recentsCleanupStatus(boolean systemCleared) {
    return systemCleared
            ? "Команда очистки Recents отправлена."
            : "Очистка Recents не подтверждена; записи скрыты только в Doxaiz.";
}
```

Это тот же seam, который уже применён для `MemoryHelper.canRequestOtherAppBackgroundStop(int)`
и `clampFreeToTotal`. Поведение не изменилось — те же две строки, тот же тост.

Безопасность приёма проверена, а не принята на веру: `Audit54Tests` уже вызывает
статический метод этого же класса (`DoxaizLockService.hasExplicitRecentsClass`),
значит класс грузится в JVM-тестах. Из статических полей у него только
`OVERLAY_REFRESH_MS` и `BATTERY_TICK_EVERY` — оба примитивы, инициализация
Android-API не требует.

Добавлен `CleanupWordingTests` на 26 проверок:

| Группа | Что проверяется |
|---|---|
| ветка `true` | есть «отправлена», есть «Recents», нет ни одного слова-обещания |
| ветка `false` | есть «не подтверждена», есть «только в Doxaiz», нет слов-обещаний |
| различие веток | строки не равны — иначе пользователь с закреплёнными карточками прочитает про команду, которая не вызывалась |
| описание кнопки | есть «запросить завершение фоновых процессов» и «Очистить список недавних в Doxaiz», нет «остановить все приложения» |
| файл целиком | шесть запрещённых формулировок не вернулись |

Запрещённые слова: «все приложения закрыты», «приложения закрыты», «память
освобождена», «освобождено озу», «полностью очищено», «ускорено» — все
утверждают завершившийся результат, которого код не подтверждает.

### 61.3 Разделение, которое тест теперь закрепляет

Кнопка-мусорка делает четыре вещи с разной степенью достоверности, и смысл
правки именно в том, чтобы их не смешивать:

1. системная команда «Очистить всё» — **нажата**, если нет закреплённых
   карточек и кнопка нашлась; факт нажатия не доказывает, что карточки убраны;
2. управляемое медиа останавливается — действительно остановка, но только того,
   чем владеет Doxaiz;
3. доступные уведомления удаляются;
4. завершение чужих фоновых процессов — на Android 14+ запрещено, на более
   ранних версиях `ActivityManager` подтверждения не возвращает.

### 61.4 Пересчёт

Таблица §3, пересчитанная скриптом по строкам:

| Уровень | Всего | Закрыто | Частично | Открыто |
|---|---|---|---|---|
| P1 | 1 | 1 | 0 | 0 |
| P2 | 6 | 3 | 3 (F-05, F-06, F-07) | 0 |
| P3 | 15 | 15 | 0 | 0 |
| P4 | 5 | 4 | 1 (F-25) | 0 |
| **Итого** | **27** | **23** | **4** | **0** |

Взвешенно (частично = 0,5): **25 / 27 = 92,6 %**. P4 поднялся с 88 % до 90 %.

По критерию «готово» из README — без изменений, 4 из 7.

Граница: `java` и `javac` отсутствуют, `./gradlew testDebugUnitTest` не
запускался. Все 26 проверок пересчитаны скриптом, который извлекает фактические
строки из `recentsCleanupStatus` разбором исходника и повторяет логику теста, —
это не прогон JVM-теста. Синтаксический разбор и `git diff --check` пройдены.
Сам тост на экране не проверялся.

## 62. Храповик, который не сканировал один из своих файлов: F-28

### 62.1 Как нашлось

Проверка началась с другого вопроса: не сломали ли правки §57–§61 существующий
храповик `ThemeLiteralBudgetTest`. Тест считает вызовы заливки с тёмным
литералом (альфа ≥ 0x40, яркость < 70) и требует укладываться в бюджет, который
«только уменьшать». Правка точек карусели папок (§57) заменила
`makeCircle(Color.WHITE)` на вызов с `PAGE_INDICATOR_PLATE` — нужно было
убедиться, что это не добавило тёмный литерал в `MainActivity.java`, где бюджет
равен единице.

Логика теста пересчитана отдельно, до правки:

```
MainActivity.java        =1 бюджет=1 [10621]
QuickShadeHelper.java    =0 бюджет=0
HeadsUpBannerHelper.java =0 бюджет=0
SoundPanelHelper.java    =0 бюджет=0
DynamicBarHelper.java    =1 бюджет=1 [1125]
DoxaizLockService.java   =0 бюджет=0
```

Бюджет соблюдён — правки его не сломали. `PAGE_INDICATOR_PLATE` в строке
является именованной константой, а не литералом, поэтому тест его не видит;
литерал `0x99FFFFFF` в той же строке имеет яркость 255 и под «тёмный» не
попадает.

### 62.2 Что при этом вскрылось

Сверка двух списков внутри самого теста:

```
UI_FILES (сканируются): MainActivity, QuickShadeHelper, HeadsUpBannerHelper,
                        SoundPanelHelper, DynamicBarHelper, DoxaizLockService
BUDGET (заявлены):      MainActivity, DynamicBarHelper, VectorGlyphs
в BUDGET, но НЕ сканируются: ['VectorGlyphs.java']
```

`VectorGlyphs.java` присутствует в бюджете с самого §43 — с комментарием,
объясняющим, что там законная «вырезанная» буква B/F/A внутри нарисованного
фонарика. Но файла нет в `UI_FILES`, а цикл идёт именно по `UI_FILES`:

```java
for (String name : UI_FILES) { ... }
```

То есть заявленная строка бюджета была мёртвой, и `VectorGlyphs` не проверялся
ни разу. Сегодня это не пропускает дефект: в файле ровно одна тёмная заливка,
строка 687, `cut.setColor(0xFF28282C)` — та самая буква, которую комментарий и
описывает. Но **второй** тёмный литерал в `VectorGlyphs` прошёл бы зелёным, и
храповик, чей смысл в том, чтобы не дать появиться новому литералу, не сработал
бы именно там, где его явно пообещали.

### 62.3 Исправление

`VectorGlyphs.java` добавлен в `UI_FILES`. Бюджет менять не потребовалось: он и
так был записан как 1. Пересчёт после правки:

```
MainActivity.java        =1 бюджет=1 [10621]
QuickShadeHelper.java    =0 бюджет=0
HeadsUpBannerHelper.java =0 бюджет=0
SoundPanelHelper.java    =0 бюджет=0
DynamicBarHelper.java    =1 бюджет=1 [1125]
DoxaizLockService.java   =0 бюджет=0
VectorGlyphs.java        =1 бюджет=1 [687]
ТЁМНЫЕ_ЗАЛИВКИ_ЛИТЕРАЛОМ=3
```

Все семь файлов в бюджете, провалов нет.

### 62.4 Общий урок трёх последних находок

F-27, F-28 и отчасти F-26 — один класс: **проверка существует, но не покрывает
то, что заявляет**. Формулировки были исправлены, но не закреплены (§61). Бюджет
был объявлен, но файл не сканировался (§62). Подписи выглядели правдоподобно, но
описывали не то, что делает код (§60).

Зелёный прогон в таких случаях не означает, что свойство выполняется, — он
означает, что выполнилось то, что проверено. Поэтому в §47 и была введена
отдельная защита от «зелёных тестов на заглушках»; этот класс — её продолжение,
только на уровне области покрытия, а не содержимого проверки.

Практический вывод для следующих итераций: при добавлении строки в бюджет или
константы в список нужно проверять, что второй список её подхватывает. Дешёвая
проверка — сравнение двух массивов в самом тесте; здесь её не было.

### 62.5 Пересчёт

Таблица §3, пересчитанная скриптом по строкам:

| Уровень | Всего | Закрыто | Частично | Открыто |
|---|---|---|---|---|
| P1 | 1 | 1 | 0 | 0 |
| P2 | 6 | 3 | 3 (F-05, F-06, F-07) | 0 |
| P3 | 15 | 15 | 0 | 0 |
| P4 | 6 | 5 | 1 (F-25) | 0 |
| **Итого** | **28** | **24** | **4** | **0** |

Взвешенно (частично = 0,5): **26 / 28 = 92,9 %**. P4 поднялся с 90 % до 92 %.

По критерию «готово» из README — без изменений, 4 из 7.

Граница: `java` и `javac` отсутствуют, `./gradlew testDebugUnitTest` не
запускался. Пересчёт `ThemeLiteralBudgetTest` сделан скриптом, повторяющим его
логику (`isFillCall`, извлечение `0xAARRGGBB`, пороги 0x40 и 70), — это не
прогон JVM-теста. Синтаксический разбор и `git diff --check` пройдены.

## 63. Запас в храповике немых catch: F-29

### 63.1 Проверка, с которой началась итерация

После F-28 логично было проверить остальные храповики на тот же класс — «заявляет
покрытие, которого нет». Список файлов есть только у `ThemeLiteralBudgetTest`,
поэтому сравнивать списки больше негде.

`SilentCatchBudgetTest` устроен иначе и правильно: он перебирает
`dir.listFiles()`, то есть сканирует **все** `.java` в каталоге, а новому файлу
автоматически достаётся бюджет 0. Это защищённая конструкция — ровно та, которой
не хватало в F-28.

Зато пересчёт его чисел дал три расхождения. Логика `countSilent` воспроизведена
отдельно и прогнана по всем 48 файлам:

```
SILENT_CATCH_TOTAL=267   потолок=268   провалов per-file=0
БЮДЖЕТ_МОЖНО_ПОНИЗИТЬ BackupHelper.java: 1 < 2
```

### 63.2 Три расхождения

1. **`BackupHelper.java`: бюджет 2 при фактическом 1.** Проверено по базовому
   коммиту: там тоже 1, то есть запас был заложен сразу, а не появился от правок
   ветки. Единственный немой catch в файле — `catch (Throwable ignored)` в
   `validateDesktopJson` (строка 501), возвращающий `false`.
2. **Потолок 268 при фактических 267.** Единица запаса на весь лаунчер.
3. **Комментарий утверждал «сегодня 270».** Не совпадал ни с константой (268), ни
   с фактом (267) — расходился в обе стороны сразу.

Сам тест объясняет, почему запас вреден:

> Обратная сторона: если стало меньше, бюджет пора понизить, иначе запас со
> временем снова превратится в разрешение расти.

То есть требование понизить — не моё дополнение, а записанное правило теста,
которое не было выполнено.

### 63.3 Исправление

Бюджет `BackupHelper.java` понижен до 1, потолок — до 267, комментарий приведён
к факту с указанием, чем прежний был неверен. Пересчёт после правки:

```
файлов: 48   total=267   TOTAL_BUDGET=267   сумма бюджетов=267
total <= TOTAL_BUDGET: True
провалов per-file: 0
можно понизить: []
```

Все три числа совпали. Теперь новый немой catch упрётся и в бюджет своего файла,
и в общий потолок — раньше у него была единица свободы.

### 63.4 Пересчёт

Таблица §3, пересчитанная скриптом по строкам:

| Уровень | Всего | Закрыто | Частично | Открыто |
|---|---|---|---|---|
| P1 | 1 | 1 | 0 | 0 |
| P2 | 6 | 3 | 3 (F-05, F-06, F-07) | 0 |
| P3 | 15 | 15 | 0 | 0 |
| P4 | 7 | 6 | 1 (F-25) | 0 |
| **Итого** | **29** | **25** | **4** | **0** |

Взвешенно (частично = 0,5): **27 / 29 = 93,1 %**. P4 поднялся с 92 % до 93 %.

По критерию «готово» из README — без изменений, 4 из 7.

Граница: `java` и `javac` отсутствуют, `./gradlew testDebugUnitTest` не
запускался. `countSilent` воспроизведён скриптом и прогнан по всем 48 файлам —
это не прогон JVM-теста. Синтаксический разбор и `git diff --check` пройдены.

## 64. Статическая проверка вместо отсутствующего компилятора

### 64.1 Зачем раздел

Семь итераций подряд (§57–§63) заканчивались одной и той же границей: «`java` и
`javac` отсутствуют, `./gradlew testDebugUnitTest` не запускался». Формулировка
честная, но она оставляет вопрос без ответа — а что **всё-таки** проверено в
правках, кроме синтаксического разбора?

Синтаксис — слабая гарантия: он не ловит ни необъявленное поле, ни вызов метода
с другой сигнатурой. В этой ветке добавлены метод и перегрузка
(`recentsCleanupStatus`, `makeCircle(int,int,int)`), добавлены обращения к
константам палитры, созданы тестовые классы и подключены к раннеру. Всё это
компилятор проверил бы сразу; здесь его нет.

Поэтому сделан проход разбором AST (`javalang`), который закрывает часть того,
что сделал бы `javac`.

### 64.2 Что проверено

**Разрешение символов палитры.** Из `GlassTheme` извлечены объявления полей и
сигнатуры методов (71 поле, 16 имён методов), затем собраны все обращения
`GlassTheme.*` по всем файлам лаунчера — 48 различных имён. Неразрешённых нет.

**Символы, затронутые правками ветки** — каждое сверено с объявлением:

| Место | Обращение |
|---|---|
| `SoundPanelHelper` | `theme.textPrimary`, `theme.chipActiveText` |
| `DynamicBarHelper` | `GlassTheme.accentForegroundColor()` |
| `MainActivity` | `PAGE_INDICATOR_PLATE`, `PAGE_HOME_BORDER`, `PAGE_INDICATOR_BORDER`, `FOLDER_SCRIM` |
| `MainActivity` | `GlassTheme.makeCircle(int, int, int)` |
| `DoxaizLockService` | `recentsCleanupStatus(boolean)` |

Перегрузка `makeCircle` существует в двух вариантах — `(int)` и
`(int,int,int)`; в `MainActivity` один вызов с тремя аргументами и четыре с
одним, то есть старая версия не сломана (§57.3 обещал именно это).

**Подключение тестов.** `LauncherChecksTest` вызывает 27 тестов; для каждого
проверено, что файл существует в `tests/`, пакет равен `com.doxaiz.launcher` и
объявлен ровно один `public static void main(String[])`. Все 27 корректны.

### 64.3 Три сломанные проверки подряд — и почему это записано

Первые три попытки прохода были неверными, и каждая давала уверенный ложный
ответ. Их стоит перечислить, потому что все три — один класс ошибки: проверка
писалась «на глаз» и не сверялась с тем, что реально возвращает библиотека.

1. **Регулярное выражение вместо AST.** Список объявлений `GlassTheme` собирался
   регэкспом, который не ловил методы с параметрами. Результат: 12 «не
   объявленных» имён, среди них `makeCircle`, `dp`, `makeGlassRect` — всё это
   объявлено. Ложноположительный список из двенадцати пунктов выглядел как
   серьёзная поломка.
2. **`void` у `javalang` — это `return_type is None`, а не тип с именем
   `"void"`.** Проверка `return_type.name == 'void'` падала на каждом тесте;
   первая версия отчиталась, что `main` отсутствует у всех 27 тестов сразу.
3. **`throws Exception` принят за обязательный.** После исправления (2) осталось
   16 «провалов» — у тестов, не читающих файлы, `main` объявлен без `throws`.
   Это законный Java, а не дефект: требование придумала проверка, а не язык.

Каждая из трёх версий печатала аккуратный список и выглядела результатом. Если
бы первую приняли на веру, в аудит попала бы находка «12 необъявленных полей
палитры», которой не существует.

Вывод тот же, что в §59.2 и §62.4: инструмент проверки нужно сверять с
действительностью до того, как его вывод попадает в отчёт. Здесь это удалось
сделать только потому, что результат первой же версии был неправдоподобным —
`makeCircle` объявлен в том же файле, который я правил в этой сессии.

### 64.4 Что это не заменяет

AST-проход **не** проверяет типы выражений, совместимость приведений, области
видимости, переопределения и корректность импорта. Он отвечает на вопрос «такое
имя объявлено?», а не «эта программа компилируется?». Поэтому статус четырёх
строк критерия «готово» не меняется: сборка, lint и JVM-тесты по-прежнему
подтверждены только прогоном CI на последнем слитом коммите, а не для текущих
правок.

Находка в таблицу §3 не вносится: это проверка, а не дефект. Процент готовности
не меняется — **93,1 %** по находкам и **4 из 7** по критерию «готово».

### 64.5 Расширение: все внутрипакетные обращения, а не только `GlassTheme`

Проверка §64.2 касалась одного класса. Расширена на всё: из 48 классов
лаунчера извлечены объявления полей, методов, конструкторов и вложенных типов,
затем проверено каждое обращение вида `ClassName.member`, где `ClassName` — класс
этого же пакета.

Комментарии и строковые литералы вырезаются до разбора, иначе в список попадают
`{@link BackupHelper.export}` и прочий prose. Отдельно исключены литерал `.class`
и qualified-this (`MainActivity.this` в анонимных классах) — это не обращения к
членам. Первые две версии прохода на этом и споткнулись: 60 и 19 ложных
срабатываний соответственно.

Результат по исходникам лаунчера:

```
классов разобрано: 48
внутрипакетных обращений ClassName.member проверено: 1519
неразрешённых: 0
```

Результат по `tests/`:

```
тестов: 27   обращений проверено: 893   неразрешённых: 0
```

### 64.6 Где эти 893 ничего не доказывают

Число «0 неразрешённых из 893» читается как покрытие всех 27 тестов. Это не так.
Разбивка по файлам показывает, что три теста не дают ни одного обращения:

| Тест | Обращений |
|---|---|
| `ContrastTest` | 178 |
| `NetworkQualityTests` | 78 |
| `Audit54Tests` | 68 |
| `ShizukuFixTests` | 66 |
| `Audit60Tests` | 57 |
| … остальные 19 | 8–47 |
| **`CleanupWordingTests`** | **2** |
| `SilentCatchBudgetTest` | **0** |
| `ThemeLiteralBudgetTest` | **0** |
| `UiClaimBudgetTest` | **0** |

Три нуля — это тесты, читающие исходники как текст: они обращаются к `File`,
`Files` и `StandardCharsets`, то есть к внешним классам, которые проверка
намеренно не трогает. Для них результат пуст по построению, и это нормально — но
писать «проверено 27 тестов» без этой оговорки значило бы выдать пустой прогон за
покрытие. Это ровно та подмена, против которой написан §47.

`CleanupWordingTests` даёт ровно два обращения — оба вызова
`DoxaizLockService.recentsCleanupStatus(true/false)`, добавленные в §61. То есть
единственное межклассное обращение из новых тестов проверено и разрешается.
`UiClaimBudgetTest` межклассных обращений не имеет вовсе: он работает только со
строками исходника.

Итоговая честная формулировка: разрешение имён проверено там, где обращения есть
(1519 в лаунчере + 893 в 24 тестах; три теста с нулём вклада в сумму не входят).
Для трёх тестов, читающих текст, проверка неприменима, и их корректность
обеспечивается только прогоном, которого здесь нет.

Арифметика пересчитана скриптом по таблице выше: сумма по 24 ненулевым тестам
равна 893, то есть всей сумме, — три нуля вклада не дают. В первой редакции
абзаца стояло «890 в 24 тестах»; число было взято из головы и не совпадало ни с
одной из посчитанных величин.

Это уже третье за сессию утверждение, записанное без пересчёта и оказавшееся
неверным: §58.6 — «22 / 24 = 91,7 %» вместо 22,5 / 24 = 93,8 % (и вывод «процент
упал» вместо «вырос»); §59.2 — контраст 1,59:1, посчитанный без слоя скрима, при
настоящих 11,76:1; и этот абзац. Отдельно были три языковые оговорки («代码» в
§59.5, «funcionalidade» в тесте, «declares» в строке F-28) — это другой класс, но
причина та же: текст уходил в документ раньше, чем был вычитан. Вывод один и он
уже применяется: любое число в этом документе пересчитывается скриптом, а не
берётся из оценки.

## 65. Можно ли здесь собрать проект: проверка вместо предположения

### 65.1 Почему раздел

Девять итераций подряд (§57–§64) заканчивались одной фразой: «`java` и `javac`
отсутствуют, `./gradlew testDebugUnitTest` не запускался». Фраза была проверена
только в части «отсутствуют» — через `command -v`. Никогда не проверялась вторая
половина: **а можно ли их поставить?**

Это ровно та ошибка, против которой предупреждает правило про заблокированную
проверку: если настоящая проверка недоступна, снятие блокировки — часть задачи, а
не повод её пропустить. Поэтому попытка сделана явно, и результат записан, чтобы
следующая сессия не повторяла поиск.

### 65.2 Что проверено и чем кончилось

**1. Есть ли JVM в песочнице.** `java`, `javac`, `jshell`, `jlink`, `kotlinc`,
`scala`, `groovy` — ни одного. Поиск по файловой системе `libjvm.so`, `rt.jar`,
`jrt-fs.jar`, исполняемого `java` — совпадений нет; находятся только каталоги
`src/main/java` и `src/test/java` самой сборки.

**2. apt.** `apt-get` присутствует, но:

```
E: Unable to locate package default-jdk-headless
```

Списки пакетов не содержат JDK, и репозитории Debian не входят в разрешённые
хосты, так что `apt-get update` их не получит.

**3. npm-реестр (разрешён).** Проверены кандидаты:

| Пакет | Что оказалось |
|---|---|
| `@vscjava/java-ls-jre-linux-x64` | заявлен как «Bundled Java 21 JRE», фактически **686 байт**: в тарболе только `package.json` и `README.md`, каталога `jre` нет, хотя он объявлен в `files` |
| `@vscjava/java-language-server` | 55 МБ, но это Eclipse JDT LS — для запуска ему самому нужна JRE |
| `njre`, `java-caller`, `nova-jdk`, `temurin-jdk-downloader`, `@metamask/java-tron-up` | все — загрузчики: тянут JDK с внешних хостов, которые не разрешены |
| `@ctxo/lang-java-analyzer` | JAR с Eclipse JDT Core; для запуска JAR всё равно нужна JRE |

Ни один пакет не содержит исполняемой JVM внутри тарбола.

**4. Релизные ассеты GitHub.** `github.com` отвечает 200, но загрузка ассета
даёт 302 на `release-assets.githubusercontent.com`, а этот хост недоступен:

```
github.com/.../releases/download/OpenJDK21U-jre_x64_linux_hotspot_21.0.5_11.tar.gz
  -> 302, size=0, final=https://release-assets.githubusercontent.com/...
release-assets.githubusercontent.com   000   (недоступен)
objects.githubusercontent.com          000   (недоступен)
```

`codeload.github.com` доступен (301), но он отдаёт тарболы **исходников**
репозиториев, а не собранные JDK.

### 65.3 Вывод

Собрать проект в этой среде нельзя, и это теперь **проверенный** вывод, а не
предположение: JVM отсутствует, поставить её нечем — ни apt, ни npm, ни релизы
GitHub не дают бинарник в пределах разрешённых хостов.

Что это меняет в отчётности. Формулировку «`javac` отсутствует» во всех разделах
§57–§64 следует читать как «компиляция здесь невозможна в принципе», а не как
«я не стал искать способ». И наоборот: всё, что утверждается в этом документе о
коде, опирается только на три инструмента — разбор AST, пересчёт формул и поиск
по исходникам. Ни одно из этих утверждений не является результатом компиляции или
прогона.

### 65.4 Что осталось непроверенным и чем это грозит

Конкретный риск, который снимает только компилятор:

* перегрузка `makeCircle(int,int,int)` и вызов с тремя аргументами — AST
  подтверждает наличие обеих сигнатур, но не то, что вызов компилируется;
* `recentsCleanupStatus(boolean)` — то же;
* три новых тестовых класса и их подключение к `LauncherChecksTest` — проверены
  имена и `main`, не проверены типы;
* правки в шести файлах лаунчера за §57–§63 — проверено разрешение имён
  (1519 обращений), не проверены типы выражений.

Первый прогон CI на этой ветке — настоящая проверка всех семи итераций. До него
статус четырёх строк критерия «готово» остаётся привязанным к последнему слитому
коммиту, а не к текущим правкам.

---

## 66. Маркер нового приложения: заниженный порог контраста (F-30)

### 66.1 Как искалось

Проверка искала не конкретный дефект, а класс: вызовы
`requireAtLeast(значение, порог, подпись)` в `tests/ContrastTest.java`, где порог
ниже 4,5:1, хотя подпись описывает текст. Мелкий текст по WCAG AA требует 4,5:1,
а 3:1 — норма для графики (пункт 1.4.11), поэтому смешение двух порогов даёт
проверку, которая проходит на нечитаемом тексте.

Первый прогон этой проверки был непригоден и дал ложный «ноль находок»: регулярное
выражение разбирало 0 вызовов из 90, потому что аргументы разрезались по запятым
внутри вложенных вызовов `textOn(a, b)`. Проверка, которая ничего не распознала,
не доказывает отсутствие дефекта. Разбор переписан на подсчёт скобок: распознано
90 вызовов, из них 89 с числовым порогом.

### 66.2 Распределение порогов

| Порог | Вызовов |
|---|---|
| 1,4 | 1 |
| 2,5 | 1 |
| 3,0 | 22 |
| 4,5 | 64 |
| 7,0 | 1 |

Из 22 проверок с порогом 3,0:1 почти все описывают графику — индикаторы, точки
карусели, контуры ячеек, глифы, скрим папки, кружок переключателя, «карточка не
чёрная». Для них 3:1 верен. Исключение — две проверки маркера нового приложения,
потому что это не графика, а символ текста.

### 66.3 Почему это текст, а не графика

`MainActivity.formatAppLabel(AppEntry, boolean)` (строка 3616) строит
`SpannableStringBuilder("• ")` и красит первый символ в
`WALLPAPER_NEW_APP_MARKER` (тёмная подложка рабочего стола) или `ACCENT_GREEN`
(карточки каталога). Маркер рисуется тем же `TextView`, что и подпись, тем же
кеглем 10–12,5 sp. Значит к нему применяется норма мелкого текста 4,5:1.

### 66.4 Фактический дефект на рабочем столе

Подложка подписи — тёмная «таблетка» 8/10/20, непрозрачность которой считает
`Legibility.requiredBackdropAlpha`. До правки она подбиралась по белому тексту:

| Параметр | До правки | После правки |
|---|---|---|
| Непрозрачность подложки | 143 | 168 |
| Подложка на белых обоях | `#74767B` | `#5C5E64` |
| Белый текст | 4,55:1 | 6,48:1 |
| Маркер «•» на белых обоях | **3,18:1** | 4,54:1 |
| Маркер «•» на чёрных обоях | 14,20:1 | 14,11:1 |

Корень: непрозрачность считалась по белому тексту, а маркер контрастирует с
подложкой слабее, и именно он ограничивает худший случай. Белый проходил 4,5:1
уже при 143, поэтому расчёт останавливался рано, а маркер оставался на 3,18:1.
Проверка с порогом 3,0:1 это пропускала.

Починить цветом нельзя: нужная яркость маркера — 0,9895 против фактических 0,6856
у `#97EAB0`. Даже `#E4FEED` даёт только 4,26:1, а белый уничтожил бы смысл
маркера. Единственный рычаг — плотность подложки.

### 66.5 Правка

1. `MainActivity.desktopLabelBackdrop()` — непрозрачность считается по маркеру,
   а не по белому тексту; белый при этом получает запас 6,48:1.
2. Потолок 190 вынесен в `DESKTOP_LABEL_MIN_ALPHA_MAX` (значение прежнее).
   Требуемые 168 укладываются в него.
3. `tests/ContrastTest.java` — порог маркера поднят с 3,0:1 до 4,5:1, расчёт
   непрозрачности приведён к боевому, добавлена проверка тёмного края, чтобы
   правка одного края не сломала другой.
4. Порог маркера в каталоге тоже поднят до 4,5:1: фактический запас по всем
   12 комбинациям стиль × непрозрачность — от 5,53:1 (Порцелан) до 11,90:1
   (Киберпанк), провалов нет.

### 66.6 Проверено

- Разбор 75 файлов (48 лаунчера + 27 тестов) — без ошибок.
- `DESKTOP_LABEL_MIN_ALPHA_MAX` объявлен, 2 употребления; `GlassTheme.WALLPAPER_NEW_APP_MARKER`
  существует, 4 обращения в `MainActivity` и 5 в `ContrastTest`.
- Все три новых утверждения проходят: 6,48:1 / 4,54:1 / 14,11:1.
- Монотонность сохранена: порог 10,0 даёт 197 ≥ 168.

Не проверено: тесты не выполнялись — JVM в этой среде нет (§65). Числа получены
пересчётом формул `Legibility` на Python, то есть репликацией, а не прогоном
`ContrastTest.main()`. Внешний вид подписей на устройстве не проверялся:
подложка стала плотнее (143 → 168), это заметно на светлых обоях.

### 66.7 Пересчёт

> Актуальный пересчёт — в §70: 30 находок, 28,5 / 30 = 95,0 %.

---

## 67. Первый прогон CI: пять ошибок компиляции, которые не видела проверка §64

### 67.1 Что произошло

Прогон Android CI №64 на коммите `dee09eb` упал на задаче `:app:compileBenchmarkReleaseJavaWithJavac`
за 34 секунды: пять `cannot find symbol` в `MainActivity.java` — строки 7987, 7999,
8000, 8013, 9770. Остальные задачи (сборка APK, Lint, эмулятор) пропущены.

Причина: в правках контраста (§57, §58) обращения к палитре были записаны как поля
экземпляра `theme.textMuted` и `theme.accentGreen`, тогда как в `GlassTheme` таких
полей нет — есть статические `GlassTheme.TEXT_MUTED` и `GlassTheme.ACCENT_GREEN`.
Так было в коммите `ed879cc` до слияния, то есть поломка не внесена слиянием.
Проверено по версиям: в `2612a3b`, `b414d67`, `fd568f4` и в базе `95f38b8` обращений
`theme.textMuted|theme.accentGreen` ноль, в `ed879cc` — пять при нуле объявлений.

### 67.2 Почему проверка §64 это пропустила

AST-проход §64 разрешал обращения вида `ClassName.member` — то есть только статику.
Обращения к полям экземпляра (`theme.member`) он не рассматривал вовсе, поэтому
вывод «1519 обращений, 0 неразрешённых» был верен для своего класса обращений и
не имел отношения к этим пяти. Это пятая за сессию проверка, которая оказалась
пустой или неполной (§58.6, §59.2, §60, §64, §66.1), и вторая — после `ContrastTest`
в §66.1, — которая выдавала успокаивающий ноль, ничего не проверив.

### 67.3 Проверка с контрольным прогоном

Проверка дополнена разрешением обращений к экземпляру: собираются переменные типа
`GlassTheme` (локальные, параметры, поля), затем каждое `переменная.член` сверяется
с 95 объявленными членами класса.

Обязательный контрольный прогон на заведомо сломанной версии `ed879cc`:

| Версия | Обращений | Неразрешённых |
|---|---|---|
| `ed879cc` (до правки) | 383 | **5** — `theme.textMuted` ×2, `theme.accentGreen` ×3 |
| после правки | 378 | 0 |

Пять найденных символов совпадают с пятью ошибками компилятора и по составу, и по
количеству. По всему пакету: 447 обращений к экземпляру в четырёх файлах,
неразрешённых 0.

Правило, которое из этого следует: проверка, у которой нет контрольного прогона на
сломанных данных, не является проверкой. Ноль находок без такого контроля — не
результат.

### 67.4 Правка

Пять обращений переведены на существующие статики; намерение правок §57–§58
сохранено: `ACCENT_BLUE_ON_SOFT` вместо `ACCENT_BLUE`, `theme.cardBorderColor`
вместо литералов `0xFF2E2E34`/`0xFF44444D`.

Не проверено локально: JVM в среде разработки нет (§65), поэтому подтверждение
даёт только повторный прогон CI.

---

## 68. Второй прогон CI: тест, который не мог пройти никогда

### 68.1 Что произошло

После исправления пяти ошибок компиляции (§67) прогон №64 дошёл до тестов:
29 выполнено, 28 пройдено, один упал —
`LauncherChecksTest.cleanupWordingSeparatesRequestFromResult` с сообщением
«описание кнопки-мусорки обязано уточнять, что список недавних очищается в Doxaiz».

Фраза в `DoxaizLockService.java` есть (строка 790), но тест её не находил.

### 68.2 Причина

В `CleanupWordingTests.linesContaining` строка исходника приводилась к нижнему
регистру, а искомый фрагмент — нет:

    if (rows[i].toLowerCase(Locale.ROOT).contains(needle)) ...

Поэтому фрагменты, набранные строчными («запросить завершение фоновых процессов»),
находились, а фрагмент с заглавной буквы и латиницей
(«Очистить список недавних в Doxaiz») не находился ни при каком содержимом файла.
Проверка обязательной формулировки была невыполнима с момента написания, то есть
тест §61 не мог пройти никогда — и не проходил, но локально это было не увидеть:
JVM в среде разработки нет (§65).

Побочный эффект той же асимметрии: запрещённые формулировки, если бы их написали
с заглавной буквы, наоборот не срабатывали. В текущем списке `FORBIDDEN` все шесть
фрагментов строчные, поэтому ложных срабатываний не было.

### 68.3 Правка и её проверка

Фрагмент приводится к нижнему регистру вместе со строкой. Поскольку сравнение
стало шире, отдельно проверено, что шесть запрещённых фрагментов не начали
находиться: реплика теста на настоящих исходниках даёт до правки один провал
(тот самый пункт 4c, что и в CI) и ноль провалов после, при 9 проверках файла
и 17 проверках веток `recentsCleanupStatus`.

Первая реплика этого теста была написана неверно — в ней строка не приводилась к
нижнему регистру в ветке «до правки», и она показала ноль провалов там, где CI
показал один. Реплика обязана воспроизводить код проверки буквально, иначе она
подтверждает собственную ошибку, а не поведение теста.

### 68.4 Состояние

28 из 29 JVM-тестов проходят на настоящем компиляторе и настоящей JVM впервые за
сессию. Сборка APK, Lint и эмулятор в этом прогоне были пропущены из-за падения
тестов; их результат даст следующий прогон.

---

## 69. Первый зелёный прогон CI: что он подтвердил и что нет

### 69.1 Результат

Прогон Android CI №64 на коммите `49df049`, все четыре задачи зелёные:

| Задача | Итог | Время |
|---|---|---|
| JVM-тесты | успех, `tests=116 failures=0 errors=0 skipped=0` | 8 м 03 с |
| Android Lint | успех, ошибок нет | 1 м 08 с |
| Сборка debug-APK | успех | 1 м 27 с |
| Запуск на эмуляторе (API 34) | успех | 5 м 48 с |

Это первое выполнение тестов на настоящей JVM за всю сессию: до него все числа
контраста, budgets храповиков и формулировки проверялись только пересчётом на
Python (§65).

### 69.2 Что показала метрика эмулятора

Лаунчер выбран системным HOME, на переднем плане `com.doxaiz.launcher`,
19 activity с категорией LAUNCHER. Холодный старт: медиана 2829 мс
(мин 2280, макс 2956), три старта, все COLD. Работа сборки рабочего стола:
`builds=3`, `builds_no_apps=1`, `tiles=29`, `folders=3`, `pages=2`, `apps=18`,
`ms_total=244` (`ms_init=31`, `ms_ui=94`, `ms_theme=89`, `ms_build_last=35`).

`builds=3` при трёх холодных стартах — по одной сборке на старт, то есть
лишнего прохода на холодном старте нет; это согласуется с §51–§52 и с правкой
upstream «Reduce unnecessary desktop rebuilds».

### 69.3 Предупреждения Lint, которые остались

Ошибок нет, но шесть предупреждений заслуживают отдельного решения, а не
молчаливого согласия:

* `InstallSource.java:76` — `PACKAGE_SOURCE_UNSPECIFIED` требует API 33 при
  `minSdk 26`. Раздел §32.2 описывает осторожное поведение, но сам доступ к полю
  требует guards по версии;
* `MainActivity.java:353` — у `registerReceiver` нет флага `RECEIVER_EXPORTED`
  или `RECEIVER_NOT_EXPORTED`;
* `ShadeSelfCheck.java:300` — рефлексия во внутренние API;
* `QuickShadeHelper.java:1064` — `getIdentifier` вместо `R.foo.bar`;
* `AndroidManifest.xml:128` — избыточный `label`;
* `app/build.gradle:15` — targetSdk не последний.

### 69.4 Что этот прогон НЕ подтверждает

* Контраст на реальном экране: CI считает числа, но не фотографирует пиксели.
  Подложка подписи стала плотнее (143 → 168, §66) — на светлых обоях это заметно
  и требует взгляда человека;
* Поведение кнопки-мусорки и `dismissWindowTabCard()` на устройстве, включая
  Android 14+;
* Сборка собственным ключом подписи и установка обновлением поверх прошлой
  версии — в CI намеренно используется debug-подпись;
* Прогон на реальном телефоне с включённой службой спецвозможностей.

Поэтому статус «рабочая бета» в README сохраняется: прогон подтвердил сборку,
тесты и запуск на эмуляторе, но не три пункта критерия «готово».

### 69.5 Последствие для F-25

Единственной причиной, по которой мёртвые поля палитры (§59) не были удалены,
было отсутствие компилятора: конструктор `GlassTheme` принимает позиционные
аргументы в четырёх палитрах, и правку нельзя было проверить. Теперь компилятор
в CI есть, то есть препятствие снято; само удаление в этот прогон не входило.

---

## 70. F-25 закрыт: мёртвые поля палитры удалены

### 70.1 Что мешало и что изменилось

В §59 три поля `GlassTheme` были помечены как нечитаемые, но не удалены:
конструктор палитры принимает позиционные аргументы, а компилятора в среде
разработки нет (§65), поэтому правку четырёх палитр нельзя было проверить.
После первого зелёного прогона CI (§69) компилятор появился — препятствие снято.

### 70.2 Проверка перед удалением

Прежде чем удалять, отдельно проверено, не станут ли мёртвыми связанные статики.
Первое предположение было неверным: показалось, что `ORNAMENT_ACCENT` читается
только в аргументах конструктора и после удаления поля станет записью без
чтения. На самом деле `makeStyledCard` передаёт `ORNAMENT_COLOR` и
`ORNAMENT_ACCENT` напрямую в `new AnimeStyleDrawable(...)` (строки 563–564),
то есть оба статика живы, а описание в прежнем javadoc было точным. Мёртвы
именно три поля экземпляра:

| Поле | Читателей вне `GlassTheme` |
|---|---|
| `folderBgColor` | 0 |
| `folderBorderColor` | 0 |
| `ornamentAccentColor` | 0 |

### 70.3 Что удалено

* три объявления полей вместе с их javadoc;
* три параметра конструктора: 32 → 29;
* три присваивания `this.X = X`;
* по три аргумента (позиции 6, 7, 30) в каждой из четырёх палитр —
  «Порцелан», «Киберпанк», «Графит», «Сакура»: 32 → 29 аргумента.

Позиции аргументов определены разбором списка параметров, а не подсчётом строк,
поэтому сдвиг позиций после удаления первых двух учтён.

### 70.4 Проверено

* конструктор: 29 параметров;
* все четыре палитры: по 29 аргументов;
* ни одного поля экземпляра без присваивания в конструкторе;
* ссылок на три удалённых имени в репозитории не осталось;
* `ORNAMENT_COLOR` и `ORNAMENT_ACCENT` на месте (13 употреблений);
* разобран 75 файлов.

Поведение не меняется: поля никто не читал, а значения, которые в них
передавались, либо литералы палитры, либо те же статики, которые продолжают
использоваться напрямую.

---

## 71. Нестабильная пиксельная проверка светлой темы на эмуляторе

### 71.1 Что наблюдалось

Прогон на коммите `d73a58e` (удаление мёртвых полей, §70) упал на задаче
«Запуск на эмуляторе (API 34)», шаг «Эмулятор — рабочий стол и каталог»:

    Светлая тема (каталог-светлая): СБОЙ; экран=drawer; стиль=порцелан;
    самый_частый=#F7F4EC доля=0.93; поверхности_темы=0.99; средняя_яркость=229;
    тёмный_текст=0.01; причины=тёмного текста 0.01 < 0.01 (подписи остались белыми)

Три другие задачи — JVM-тесты (`tests=116 failures=0`), Lint и сборка debug-APK —
в том же прогоне прошли.

### 71.2 Могло ли это быть следствием правки

Нет, и это проверено, а не предположено. Удаление трёх полей (§70) не меняет ни
одного цвета: список аргументов каждой из четырёх палитр после правки побайтово
совпадает с исходным списком без позиций 6, 7 и 30, а имена параметров
соответствуют оставшимся аргументам (`textPrimary` «Порцелана» — по-прежнему
`0xFF201E1A`). Кроме того, все три удалённых поля имели ноль читателей.

### 71.3 Проверка повтором

Перезапуск той же задачи на том же коммите, без единого изменения кода, дал
успех: все четыре задачи зелёные, `тёмный_текст=0.95` и `0.14` — те же значения,
что и в прежних зелёных прогонах (`47134201427`, `46181205750`).

| Прогон | Коммит | Изменений кода | `тёмный_текст` | Итог |
|---|---|---|---|---|
| 47134201427 | `49df049` | — | 0.95 / 0.14 | успех |
| 47136672603 | `d73a58e` | удаление §70 | **0.01** | провал эмулятора |
| 47136672603 (повтор) | `d73a58e` | нет | 0.95 / 0.14 | успех |

Один и тот же коммит дал и провал, и успех, поэтому проверка нестабильна.

### 71.4 Что с этим делать

Порог записан как строгое неравенство `0.01 < 0.01`, то есть срабатывает на
значении, которое после округления равно самому порогу. При этом остальные
метрики того же кадра показывают, что светлая тема применилась: фон `#F7F4EC`
занимает 0.93 кадра, поверхности темы 0.99. Похоже на снимок, снятый до того,
как подписи каталога успели отрисоваться, а не на белые подписи на светлом фоне.

Разумные меры, по порядку цены: ждать отрисовки подписей перед снимком;
снимать несколько кадров и брать медиану; поднять порог от границы округления.
Ни одна из них в эту итерацию не вносилась — сначала нужно увидеть провал
воспроизводимым, а он пока однократный.

Практический вывод для работы с этой веткой: провал одной задачи на эмуляторе
при зелёных JVM-тестах, Lint и сборке сначала перезапускается, и только
воспроизведённый провал разбирается как дефект.

### 71.5 Второй сбой — другой природы

Следующий коммит `b830705` менял один файл, `docs/maintenance/AUDIT.md`
(+55 строк), и его прогон тоже упал на эмуляторе — но иначе: задача
завершилась за 38 секунд вместо обычных 4–6 минут, каталог `emulator-report/`
оказался пуст, и шаг «Эмулятор — рабочий стол и каталог» не дошёл до снимков.
Это сбой запуска эмулятора, а не пиксельная проверка.

Перезапуск той же задачи без изменений дал успех: все четыре задачи зелёные.

Итого за сессию на этой ветке эмулятор падал дважды подряд и оба раза проходил
при перезапуске, причём по разным причинам: один раз пиксельная проверка
светлой темы, один раз запуск эмулятора. Коммит, на котором падала задача,
в обоих случаях не содержал правок, способных на это повлиять — в первом
случае побайтово идентичные палитры (§71.2), во втором только текст документа.

Вывод тот же и теперь подтверждён дважды: провал задачи на эмуляторе при
зелёных JVM-тестах, Lint и сборке сначала перезапускается. Разбирать как дефект
нужно только воспроизведённый провал.

---

## 72. Шесть предупреждений Lint: разбор по внешним источникам

В §69 предупреждения Lint были перечислены, но не разобраны. Здесь каждое
проверено по документации и чужой практике, а не по впечатлению.

### 72.1 `MainActivity.java:353` — нет флага `RECEIVER_EXPORTED`/`RECEIVER_NOT_EXPORTED`

Правило Android 14: приложения с `targetSdk 34`, регистрирующие приёмники через
`Context#registerReceiver`, обязаны передать флаг, иначе система бросает
`SecurityException` — это подтверждено и документацией, и реальными падениями
в чужих проектах (React Native чинил это коммитом `177d97d`, где появился
`compatRegisterReceiver` с ветвлением по `SDK_INT >= 34`).

Но в той же документации есть исключение: «если приложение регистрирует
приёмник только для системных широковещательных действий, флаг указывать не
нужно». Разбор исходников AOSP показывает, что система проверяет не «системность»
действия, а его защищённость: `SecurityException` бросается только при
`!onlyProtectedBroadcasts`, а список защищённых действий объявлен элементами
`<protected-broadcast>` в манифесте платформы.

Проверено по первоисточнику — `core/res/AndroidManifest.xml` из
`aosp-mirror/platform_frameworks_base` (9455 строк, 682 элемента
`<protected-broadcast>`). Все действия наших двух приёмников там объявлены:

| Действие | `<protected-broadcast>` |
|---|---|
| `android.intent.action.BATTERY_CHANGED` | да |
| `android.media.RINGER_MODE_CHANGED` | да |
| `android.intent.action.USER_PRESENT` | да |

Значит `onlyProtectedBroadcasts` истинно, исключения на Android 14 нет, а Lint
просто не может разобрать `IntentFilter`, собранный в рантайме. Это ложное
срабатывание: добавлено `@SuppressLint("UnspecifiedRegisterReceiverFlag")`
с обоснованием.

Отдельно проверен побочный риск из документации: `RECEIVER_NOT_EXPORTED` не
доставляет действия «высокопривилегированных» приложений вроде Bluetooth и
телефонии, которые входят в платформу, но не работают под системным UID. К
нашим трём действиям это не относится — они защищены, то есть отправлять их
может только система.

### 72.2 `InstallSource.java:76` — поле требует API 33 при `minSdk 26`

`PACKAGE_SOURCE_UNSPECIFIED` — это `static final int`, константа времени
компиляции. Официальное описание проверки `InlinedApi` говорит прямо: такие
константы «копируются в class-файлы вместо ссылки, поэтому значение доступно
и при работе на старых устройствах». Обращения к полю платформы в рантайме не
возникает, падать на API 26 нечему.

Та же картина встречается у других: в Countly SDK проверка `InlinedApi`
срабатывает на `Context#RECEIVER_NOT_EXPORTED` с тем же `minSdk 26`, а в
`android/wear-os-samples` (issue 1392) разбор заканчивается рекомендацией
`@SuppressLint("InlinedApi")` с комментарием, почему сравнение безопасно.

Мест использования константы в файле два — `detect(Context)` и
`classify(String, String, String)`. Первое подавление было поставлено только на
`classify`, и прогон CI после правки показал второе срабатывание на строке 62.
Закрыты оба. Урок тот же, что в §68: подавление по одному вхождению не закрывает
проверку, пока не перечислены все вхождения.

### 72.3 `QuickShadeHelper.java:1064` — `getIdentifier`

Проверка `DiscouragedApi` рекомендует `R.foo.bar` вместо поиска ресурса по имени.
Здесь замены нет в принципе: `status_bar_height` и `navigation_bar_height` —
dimen-ресурсы самой платформы (пакет `"android"`), в нашем `R` их не существует.
Документация проверки перечисляет способы подавления, включая аннотацию, а в
чужих проектах (Capacitor, issue 6296) этот же вызов даёт тот же вывод.

Вызовов `getIdentifier` в `QuickShadeHelper` тоже два: `readSystemBarDimen`
(высота статус-панели и панели навигации) и `readMaxSystemBrightness`
(`config_screenBrightnessSettingMaximum`). Оба берут ресурсы платформы, оба
обёрнуты в `try/catch`. Первое подавление закрыло только первый вызов, второе
срабатывание на строке 5362 показал прогон CI. Закрыты оба.

### 72.4 `AndroidManifest.xml:128` — избыточная метка

`SafeModeActivity` несла `android:label="@string/app_name"` — то же значение, что
и у `<application>`. Удалено: активность наследует метку приложения, видимого
поведения это не меняет (активность исключена из «Недавних», тема без строки
заголовка).

### 72.5 `ShadeSelfCheck.java:300` — рефлексия во внутренние API

Чтение `WindowManagerGlobal.mViews` через рефлексию. Документация Android 14
предупреждает, что список запрещённых non-SDK интерфейсов обновляется и любое
такое обращение «несёт высокий риск сломать приложение». Правка не вносилась:
код обёрнут в `try/catch` и используется только для самопроверки, то есть
отказ не влияет на работу шторки. Это осознанный остаточный риск, а не
недосмотр.

### 72.6 `app/build.gradle:15` — `targetSdk` не последний

`compileSdk 34`, `targetSdk 34`. Повышение меняет требования системы
(например, обязательные типы foreground-сервисов в Android 14) и требует
проверки на устройстве, поэтому в эту итерацию не входит.

### 72.7 Гипотеза об анимациях — проверена и отвергнута

После двух сбоев эмулятора (§71) возникло предположение, что снимки делаются
во время анимации: в `ci.yml` стоит `disable-animations: false`, а внешние
рецепты CI рекомендуют анимации выключать. Проверка показала, что предположение
неверно: `emulator-check.sh` сам выставляет `window_animation_scale`,
`transition_animation_scale` и `animator_duration_scale` в 0 сразу после
установки APK. Значение `false` у раннера намеренно — работу делает скрипт.
Менять его не нужно.

Что осталось правдоподобной причиной: ожидание по времени вместо ожидания
условия. Документация по стабильности тестов формулирует это как основную
причину нестабильности и предлагает ждать наступления условия, а не оценивать,
занята ли активность; в рецепте CI для скриншот-тестов перед проверками явно
дожидаются ответа `adb shell service check package`.

> **Уточнение (§73).** Абзац выше указывал не туда: `emulator-check.sh` ждёт
> как раз по условию — опрашивает файл отчёта, который пишет приложение.
> Фиксированные паузы и отсутствие признака готовности оказались в самом
> приложении, в `ShadeSelfCheck.evaluateScreen`. Разобрано и исправлено в §73.

### 72.8 Источники

* Поведение Android 14 для приложений с `targetSdk 34` —
  developer.android.com/about/versions/14/behavior-changes-14
* Флаги приёмников и «высокопривилегированные» приложения —
  developer.android.com/develop/background-work/background-tasks/broadcasts
* Разбор `onlyProtectedBroadcasts` по исходникам AOSP —
  stackoverflow.com/questions/78849745
* Пример ветвления по версии у React Native —
  github.com/facebook/react-native/commit/177d97d8ea962bdd4dad8fcf0efb04a307f25000
* Проверка `DiscouragedApi` и способы подавления —
  googlesamples.github.io/android-custom-lint-rules/checks/DiscouragedApi.md.html
* Описание `InlinedApi` и пример разбора —
  github.com/android/wear-os-samples/issues/1392
* Тот же `InlinedApi` на `RECEIVER_NOT_EXPORTED` при `minSdk 26` —
  github.com/Countly/countly-sdk-android/pull/645
* Стабильность инструментальных тестов: ожидания и повторы —
  developer.android.com/training/testing/instrumented-tests/stability
* Ожидание готовности устройства перед проверками в CI —
  ndtp.github.io/android-testify/docs/recipes/continuous-integration
* Манифест платформы со списком защищённых действий —
  github.com/aosp-mirror/platform_frameworks_base, `core/res/AndroidManifest.xml`

---

## 73. Сбой из §71: причина оказалась не в скрипте

### 73.1 Уточнение к §71.7

В §71.7 правдоподобной причиной сбоя были названы фиксированные `sleep` в
`emulator-check.sh`. Это неверно, и проверка это показала. Функция
`smoke_screen` ждёт по условию: она опрашивает файл отчёта
`selfcheck_<экран>.txt`, который пишет само приложение, до 40 с, и выходит, как
только отчёт появился. Фиксированные паузы в скрипте есть, но они не относятся
к этому замеру.

Пиксели меряет не скрипт, а `ShadeSelfCheck` внутри приложения. Отчёт
«тёмного текста 0.01 < 0.01 (подписи остались белыми)» — это вывод приложения
о собственном кадре, а не наблюдение снаружи.

### 73.2 Настоящий механизм

`MainActivity` открывает каталог и снимает кадр по двум фиксированным паузам
900 мс + 900 мс; комментарий там прямо признаёт зависимость от времени:
«до этого кадр пустой». Дальше `ShadeSelfCheck.evaluateScreen` делал один
замер без повтора.

Повтор с ограничением в три попытки в этом классе уже был — но только в
`evaluate(...)`, то есть на пути шторки, и только на признак «корень не найден
или ширина 0». У каталога не было ни повтора, ни признака готовности. Поэтому
кадр, снятый после готового фона, но до разложения подписей, давал ровно ту
картину из §71: фон `#F7F4EC` на 0.93 кадра, поверхности темы 0.99, тёмного
текста 0.01.

### 73.3 Правка

`evaluateScreen` получил признак готовности и ограниченный повтор: если в
иерархии нет ни одной видимой разложенной подписи (`TextView` с
`isShown()` и ненулевыми шириной и высотой), замер откладывается на 300 мс,
не более трёх раз. Дальше — честный результат, каким бы он ни был.

Признак намеренно структурный, а не результатный. Ждать, пока доля тёмного
текста станет приемлемой, означало бы повтор до зелёного результата, то есть
маскировку того самого дефекта, ради которого проверка существует. Разложенная
белая подпись на светлом фоне проходит признак готовности и проваливает
проверку контраста — как и должна.

Это ровно та рекомендация, которую документация по стабильности тестов даёт
для таких случаев: ждать наступления условия вместо оценки, занята ли
активность; при этом повтор уместен для готовности окружения, а не для
результата приложения.

### 73.4 Что правка не обещает

Один зелёный прогон после правки не доказывает, что сбой исчез: он и до правки
был однократным. Правка убирает конкретный механизм — замер до разложения
подписей, — но не превращает проверку в детерминированную. Если сбой
повторится с тем же признаком при разложенных подписях, это уже настоящий
дефект темы, и повтор его не скроет.

---

## 74. Видимость пакетов: явный `<queries>` вместо слепой зависимости от `QUERY_ALL_PACKAGES`

### 74.1 Повод

F-06 остаётся частичной: в манифесте объявлено `QUERY_ALL_PACKAGES`, и не было
явного `<queries>`. Такое сочетание работает только пока разрешение выдано, и
не оставляет запасного пути на случай отказа в Play. Разобрано по каждому
месту кода, которое обращается к пакетам.

### 74.2 Что реально зависит от видимости пакетов

| Место | Вызов | Что видно без `QUERY_ALL_PACKAGES` и без `<queries>` |
|---|---|---|
| `AppRepository` (список сетки) | `LauncherApps.getActivityList(null, profile)` | Работает: `LauncherApps` — системный API для лаунчеров, разрешения не требует |
| значок приложения из сетки | `getApplicationIcon(packageName)` по пакетам из `LauncherApps` | Невидимо: `PackageManager` возвращает только видимые пакеты → значки пустые |
| роль HOME | `resolveActivity(MAIN + HOME, MATCH_DEFAULT_ONLY)` — `MainActivity` (`isDefaultLauncher`), `DoxaizLockService` (`isDoxaizDefaultLauncher`), `CrashGuard.findSystemLauncherPackage` | Невидимо → `null` → «лаунчер — не HOME» или «другой оболочки нет» |
| поиск другой оболочки | `queryIntentActivities(MAIN + HOME)` — `CrashGuard.findAnyHome`, `LayoutImporter` (кандидаты на импорт) | Невидимо → пустой список → импорт невозможен, запасной выход некуда |
| Shizuku | `getPackageInfo("moe.shizuku.privileged.api")` — `RestrictedSettingsFix.isShizukuInstalled` | Невидимо → `false` → путь Shizuku не предлагается никогда |
| Net Optimizer | `getPackageInfo("com.doxaiz.netoptimizer")` — `NetworkQualityHelper.installedVersion` | Невидимо → `null` → в настройках «не установлен» при установленном |
| метки в шторке | `getApplicationInfo(pkg, 0)` — `QuickShadeHelper.loadAppLabelCached` | Невидимо для произвольного отправителя уведомления; деградирует до имени пакета (обработчик `Throwable` возвращает `pkg`) |
| **запасной путь «ускорения»** | `getInstalledApplications(0)` — `MemoryHelper`, когда репозиторий вернул `null` | **Неперечисляется ничего, кроме видимых**; крупнейший проигрыш от снятия разрешения, и выразить его через `<queries>` нельзя |

Основной путь «ускорения» (список приложений из репозитория, затем `killBackgroundProcesses`)
видимости не требует: кандидаты и так получены через `LauncherApps`.

### 74.3 Правка

В манифест добавлен блок `<queries>`:

1. `intent MAIN/LAUNCHER` — видимость сетки, меток и значков;
2. `intent MAIN/HOME` — видимость оболочек: `resolveActivity`/`queryIntentActivities`
   с категорией `HOME` теперь возвращают результат и без `QUERY_ALL_PACKAGES`,
   вместе с пакетами их провайдеров (`LayoutImporter` ходит `GET_PROVIDERS`
   по найденным пакетам HOME — с `<queries>` они видимы);
3. `<package android:name="moe.shizuku.privileged.api" />` и
   `<package android:name="com.doxaiz.netoptimizer" />` — пакеты, адресуемые
   по имени без intent-фильтра.

Комментарий у `QUERY_ALL_PACKAGES` переписан: ранее он утверждал «отображение
всех установленных приложений на Android 11+», теперь честно указывает, что
ровно один потребитель остался — запасной путь `getInstalledApplications(0)`
в `MemoryHelper` — и почему его нельзя выразить через `<queries>` (видимость
запрашивается пакетами по имени, а перечисление всех произвольных пакетов
невозможно без разрешения).

Само разрешение **не снималось**: его удаление сузило бы запасной путь
«ускорения» без возможности проверить на устройстве, а поведение
`killBackgroundProcesses` и так ограничено (§ остаточные риски). Решение о
снятии — за владельцем при публикации в Play Console, вместе с декларацией
«Package visibility».

### 74.4 Что это даёт

Видимость сетки, значков, роли HOME и проверок Shizuku/Net Optimizer больше не
зависит от запрещённого разрешения. Если Play откажет в `QUERY_ALL_PACKAGES`,
достаточно удалить одну строку в манифесте и согласовать сужение запасного
пути в `MemoryHelper` — это остаток F-06, и он больше не блокирует сборку.

### 74.5 Проверка

`AndroidManifest.xml` разобран как XML: 1 элемент `queries`, 2 группы `intent`,
2 `package`, 16 `uses-permission`, `QUERY_ALL_PACKAGES` на месте. Установка и
стабильный запуск проверяются CI-эмулятором; пиксельная самопроверка не
затронута (манифест не влияет на отрисовку).

### 74.6 Что осталось за рамками

- Снятие `QUERY_ALL_PACKAGES` и сужение `MemoryHelper` — требует решения владельца и проверки на устройстве.
- `QuickShadeHelper.loadAppLabelCached` для приложений, которые не видны ни
  сетке, ни `<queries>`, показывает имя пакета вместо метки — принятый
  компромисс, остаётся корректным после снятия разрешения.

### 74.7 Источники

- Документация по видимости пакетов (`<queries>`, `LauncherApps`, разрешение на видимость пакетов) — developer.android.com/training/package-visibility;
- `app/src/main/AndroidManifest.xml`, `AppRepository.java` (`LauncherApps`), `MemoryHelper.java` (запасной путь `getInstalledApplications`), `CrashGuard.java`, `LayoutImporter.java`, `MainActivity.java` (`isDefaultLauncher`), `DoxaizLockService.java` (`isDoxaizDefaultLauncher`), `QuickShadeHelper.java` (`loadAppLabelCached`), `RestrictedSettingsFix.java` (`isShizukuInstalled`), `NetworkQualityHelper.java` (`installedVersion`) — все места перечислены в §74.2 с номерами строк на момент правки.

---

## 75. F-07: семь немых `catch` в `AppRepository` теперь пишутся в журнал

### 75.1 Намеренно узкая правка

Массовая замена сотен тихих `catch (Throwable ignored)` в лаунчере остаётся отвергнутой
(журналировать штатные единичные сбои — засорение журнала тем самым шумом,
ради устранения которого замена и планировалась). Но в самом `AppRepository`
после §74 осталось семь мест, где сбой означает не «одна плитка пожадничала»,
а «репозиторий молча деградировал» либо «тап пользователя умер без следа».
Они и превращены в `Diagnostics.record(...)` (переименование `ignored` → `t`),
как того требует сам храповик (он распознаёт «немой» catch по имени переменной):

| Место | Сигнал при сбое |
|---|---|
| `safeExecuteBg` → `AppRepository.bgQueue` | фоновая задача молча выброшена из очереди (напр., отложенная перезагрузка списка) |
| `start()` → `AppRepository.registerCallback` | без колбэка установка/удаление приложений невидимы для сетки навсегда |
| `getUserProfiles()` → `AppRepository.profiles` | приложения другого пользователя тихо скрыты (запасной singletonList маскирует) |
| `getActivityList()` → `AppRepository.activityList` | потерян весь список приложений профиля — пустая или неполная сетка без следа |
| запуск активности → `AppRepository.launch` | мёртвый тап по иконке |
| `startAppDetailsActivity` → `AppRepository.openAppInfo` | мёртвый пункт меню |
| `startShortcut` → `AppRepository.launchShortcut` | мёртвый тап по быстрому действию |

Пропущены сознательно: поштучные `catch` внутри перебора (`getFirstInstallTime`,
`getPackageInfo` для метки обновления, гонка чтения иконки `NameNotFoundException`,
обёрнутая существующим комментарием Lawnchair#7481) — это штатные единичные сбои,
журналировать их = строить журнал из шума.

### 75.2 Храповик приведён к факту

- `AppRepository.java`: 18 → **11** (факт);
- `TOTAL_BUDGET`: 267 → **260** (сумма бюджетов = потолок = факт = 260, запаса нет);
- тест печатает `БЮДЖЕТ_МОЖНО_ПОНИЗИТЬ` на каждый файл и `SILENT_CATCH_TOTAL` на общий
  счёт — пересчитано локально по тому же алгоритму, что в тесте (`countSilent`).

### 75.3 Чего это не решает

F-07 остаётся частичной: осталось 260 немых `catch`, и основная масса
(`QuickShadeHelper` 75, `MainActivity` 27, `DoxaizNotificationService` 20,
`NetworkQualityHelper` 18 и т.д.) — это осознанно оставленные места со
штатными единичными сбоями. Прогресс измеряется вниз с потолка теста; здесь
минус семь точек из числа тех, что реально означают деградацию интерфейса.

### 75.4 Проверка

`javalang`: 75/75 разбора. Пересчёт `countSilent`: `AppRepository.java` 11,
`TOTAL` 260; превышений нет, незаслуженных запасов нет. CI прогоняет сам тест
на JVM.

---

## 76. Мёртвый на вид, но не мёртвый: `DesktopBuildPolicy` — единственное неподключённое производственное имя

### 76.1 Повод

При ревизии оставшихся недоделок F-05 обнаружено: в `app/src/main/java/com/doxaiz/launcher/`
есть ровно один класс, на который в боевом коде нет ни одной ссылки, —
`DesktopBuildPolicy`. Остальные добавленные веткой классы подключены
(`DrawerListAppearance`, `FolderTileLabels`, `NotificationBadgePolicy` — все
используются в `MainActivity`). Единственное упоминание вне класса — в списке проверок CI
(`LauncherChecksTest` прогоняет `DesktopBuildPolicyTests`), то есть класс
остаётся исполняемой спецификацией решения, а не боевым кодом.

### 76.2 Почему так, а не «подключить»

Это не забытая правка, а осознанно отложенная, и она уже записана в аудите —
но без связки «класс → решение», из-за чего наличие класса выглядит как
забытый кусок:

- §51.4: пропуск пересборки при пустом `appsByKey` **не вносится сейчас** —
  CI не проверяет жесты/drag&drop (`rebuildDesktop()` сбрасывает `appTiles`,
  `desktopBadgeSlots`, вызывает `cancelDragCleanup()`) и не проверяет пустой
  список приложений на устройстве;
- §52.3: измерение — выигрыш порядка **1–3 % времени `onCreate`**;
  "правка не стоит риска";
- §51.5: чтобы разрешить правку, нужны новые проверки в CI — сценарий
  «пустого устройства» и проверка drag&drop; их отсутствие — настоящая причина
  откладывания, а не осторожность;
- §52.3 прямо фиксирует: «осторожность можно переспорить, измерение — нет».

То есть `DesktopBuildPolicy.decide(...)` — исполняемая форма отклонённого
сейчас пути, а не недоделанная интеграция. Писать вызов в `rebuildDesktop()`
без сценариев CI означало бы повторить историю с пустой сохранённой страницей.

### 76.3 Правка

1. Javadoc класса дополнен явным статусом: «намеренно не подключён», со
   ссылками на §51.4, §52.3 и на этот раздел, и условием подключения (оба
   сценария CI). Ни одного пути исполнения это не меняет.
2. Строка F-05 в таблице §3 уточнена: «частично (§35, §56, §76)».

Удаление класса найдено неправильным по двум причинам: он — незаменимая
спецификация будущего решения (функция чистая, все ветви покрыты
`DesktopBuildPolicyTests`), и он — то, что аудит уже цитировал как «что нужно
для правки». Однако его наличие теперь невозможно принять за недоделку.

### 76.4 Что осталось для F-05

Как и было записано: структурные и резервные пересборки (их 40 вызовов при
одном объявлении) остаются осознанно. Чтобы сдвинуть F-05 дальше, нужны не
правки лаунчера, а новые сценарии эмулятора: (1) устройство без
пользовательских приложений — стол обязан показать подсказку, а не серый
экран; (2) drag&drop сценарий; после этого — подключение `decide()` в самую
широкую точку вызова с регрессионной проверкой на устройстве.

---

## 77. GITHUB_TOKEN сужен до принципа наименьших прав

### 77.1 Находка

Ни в одном workflow не было блока `permissions` на уровне файла, поэтому все
job наследовали правила по умолчанию репозитория — дефолт для `GITHUB_TOKEN`
зависит от настроек организации и может быть `contents: write`. При этом
записю в релиз реально требовалась одной job, а генерация профилей — одному
необязательному условному шагу. Комментарий в самой job «Сборка debug-APK»
утверждал, что «по умолчанию GITHUB_TOKEN читает репозиторий и не может менять
релизы» — утверждение не соответствовало реальности; оно описывало желаемое.

### 77.2 Правка

- `.github/workflows/ci.yml`: на уровне файла `permissions: contents: read`;
  job «Сборка debug-APK» сохраняет `contents: write` у себя (публикация APK в
  релиз, только для push/workflow_dispatch в main). JVM-тесты, Lint и эмулятор
  работают с read-only токеном независимо от настроек репозитория.
- `.github/workflows/baseline-profile.yml`: на уровне файла `permissions:
  contents: read`; единственная job (`generate-and-benchmark`) сохраняет
  `contents: write`, потому что необязательный шаг «Сохранить профили
  коммитом» пушит их в текущую ветку (и только там — не на main).

Оба файла разобраны как YAML: структура, место `permissions` и итоговые права
проверены для всех job.

### 77.3 Чего правка не делает

- Actions остаются привязанными к тегам релизов (`actions/checkout@v5` и т.д.),
  а не к SHA. Это осознанно: пиннинг SHA превращает каждое обновление в ручной
  аудит, а проект уже выбирает версии тегами. Если появится требование
  пиннинга — отдельным решением с обновлением всех строк целиком.
- Секретов в CI по-прежнему нет; release-ключ не подключён; публикация
  выполняется только из `main` и только debug/релизными артефактами этого job.

---

## 78. Атлас способов проверки Doxaiz: инвентарь, каталог и порядок внедрения

Запрос: «продолжи, ищи разные способы проверки и много примеров». Ниже —
полная картина: что уже проверяется, какие методы существуют вне проекта,
с примерами реализаций из документации и практики, и что имеет смысл
внедрять (и в каком порядке).

### 78.1 Что приложение уже проверяет (на 2026-12-07)

| Слой | Что делает | Где |
|---|---|---|
| JVM-юнит-тесты | 116 проверок через `LauncherChecksTest` (плюс этот набор — §78.5, итого 117) | `./gradlew test`, зелёный 4/4 в CI |
| Статические бюджеты | `SilentCatchBudgetTest` (260), `ThemeLiteralBudgetTest`, `UiClaimBudgetTest`, `DependencyBudgetTest` (новый, §78.5) | читают исходники напрямую |
| Android Lint | ошибки валят сборку; предупреждения: 3 (осознанные, §72) | отдельная задача CI |
| Пиксельная самопроверка | тёмный текст на светлом фоне, поверхности темы; ожидание по условию (§73) | `ShadeSelfCheck`, эмулятор API 34 |
| Холодный старт | 3 прогона, медиана (последний замер: 2829 мс) | `MainActivity` публикует статистику, CI собирает |
| Аварийный возврат | отдельный проход CI: «заводской лаунчер после двойного сбоя» | `ci.yml`, шаг аварийного возврата |
| R8-release | release-сборка с R8 проверяется отдельно | отдельный шаг CI |
| Подпись и целостность APK | `aapt2 dump badging` (пакет/версия), `apksigner verify --verbose`, sha256 | шаг «Проверить APK» |
| Baseline-профили | генерация и сверка (отдельный workflow, вручную) | `baseline-profile.yml` |
| Эмулятор | smoke + каталог + прокрутка + тёмная тема + ранние падения | `emulator-check.sh` |

`zipalign` намеренно не проверяется: нативных библиотек нет, 16-КБ-страничное
требование неприменимо.

### 78.2 Каталог методов с примерами извне

**Пиксельная регрессия (скриншот-тесты).** Roborazzi и Paparazzi работают без
эмулятора: Roborazzi внутри Robolectric, с `@GraphicsMode(GraphicsMode.Mode.NATIVE)`;
золотистые изображения коммитятся и сверяются в CI тем же раннером, что их
записывал; полётный набор — тема × масштаб шрифта (пример матрицы: светлая и
тёмная тема × 1.0/2.0, tablet-прогон — см. кейс Enadeag #2534, порог diff
0.01). Источники: [Roborazzi guide (TestMuAI)](https://www.testmuai.com/blog/roborazzi/),
[How Thumbtack moved 1,500 screenshot tests to Roborazzi](https://medium.com/thumbtack-engineering/how-we-moved-1-500-android-screenshot-tests-to-roborazzi-9a5247d61340),
[mailcrane PR #619: goldens recorded on CI runner](https://github.com/mailcrane/mailcrane/pull/619).
**В Doxaiz:** не применимо сейчас — UI строится кодом через `DesktopPagerView`,
не через XML-Inflate, записывать goldens до стабилизации рендеринга (и §73
только что исправлял «кадр до разложения») — перенос боли, а не проверка.
Вердикт: вернуться после закрытия F-05.

**Доступность (Espresso + Accessibility Test Framework).** Проверяет размер
тач-цели (≥ 48 dp), контраст (4.5 обычного / 3.0 крупного), тексты для TalkBack,
дублирующиеся дубликаты bounds и contrast — во время обычных кликов по иконкам.
Пример включения: `AccessibilityChecks.enable().setRunChecksFromRootView(true)`
в `@BeforeClass`; падение — с именем проверки и view. Источники:
[документация Espresso/ATF](https://developer.android.com/training/testing/espresso/accessibility-checking),
[разбор подключения (simplified.guide)](https://www.simplified.guide/espresso/accessibility-check-enable),
[перечень правил (axelerant.com)](https://www.axelerant.com/blog/automated-accessibility-testing-techniques-for-native-mobile-apps).
**В Doxaiz:** нет `androidTest`-инфраструктуры вовсе; добавление требует
espresso-зависимостей, нового шага эмулятора и подавления известных нарушений
(например, точек карусели меньше 48 dp — визуально они 8–10 dp). До этого
вместо автоматики — ручная проверка на устройстве (Accessibility Scanner),
что и так обязательно до релиза. Вердикт: не сейчас; кандидат №6.

**Сквозные сценарии YAML (Maestro).** Потоки на `tapOn`/`assertVisible`,
`--format junit` отдаёт отчёт, в CI он ставится на `reactivecircus/android-emulator-runner`
ровно так, как уже настроен Doxaiz; `launchApp: clearState: true` лечит
«протестировалось на остатках прошлой версии». Источники:
[mobile-dev-inc/Maestro](https://github.com/mobile-dev-inc/maestro),
[Maestro в CI (testingbot)](https://testingbot.com/resources/courses/maestro/ci-pipelines),
[полный гайд (qaskills)](https://qaskills.sh/blog/maestro-mobile-testing-guide-2026).
**В Doxaiz:** лучший кандидат на сценарий F-05 «перетаскивание иконки»:
`swipe` в Maestro покрывает drag&drop без Espresso. Требует решения владельца
(новый инструмент, новый источник флакинга). Вердикт: кандидат №2, снимает
блокер «drag&drop не проверяется в CI».

**Обезьянье тестирование (Application Exerciser Monkey).** Случайные события:
касания, motion, системные клавиши; ключевое — воспроизводимость по seed
(`-s`), `--throttle` задаёт ритм, `--ignore-crashes/--ignore-timeouts` собирают
все падения, а не первое. Официальный ориентир по долям событий и отладке:
[Android Developers, Monkey](https://developer.android.com/studio/test/other-testing-tools/monkey),
практический разбор с рецептами CI:
[Monkey testing practical guide](https://www.drizz.dev/post/monkey-testing-mobile-apps),
разбор ANR/FATAL и фильтр `adb logcat -b crash`:
[Mobile App Crash Testing](https://autosana.ai/blogs/mobile-app-crash-testing).
**В Doxaiz:** внедрено опционально (§78.4): `MONKEY_EVENTS=500 MONKEY_SEED=42`
включает прогон в `emulator-check.sh`; по умолчанию выключен — рабочий CI не
меняется. Вердикт: кандидат №3, перед каждым релизом — 5000+ событий на
истинном устройстве.

**Матрица уровней API.** `strategy: matrix: api-level: [26, 30, 34]` с тем же
`android-emulator-runner` — индустриальный стандарт; `x86_64`-образы API 26
доступны, `google_atd`-образы поднимаются быстрее `google_apis`. Источники:
[android-emulator-runner (GitHub Marketplace)](https://github.com/marketplace/actions/android-emulator-runner),
[прогон инструментальных тестов на CI (ychescale9)](https://ychescale9.medium.com/running-android-instrumented-tests-on-ci-from-bitrise-io-to-github-actions-a611e57ce71f).
**В Doxaiz:** только API 34; `minSdk 26` — потенциальное место для багов
видимости пакетов (§74: `<queries>` правильно работает именно на API 26+).
Удваивает/утраивает время CI. Вердикт: добавить API 26 после одобрения
времени прогона владельцем; кандидат №4.

**SBOM и запирание зависимостей.** Gradle dependency locking (`gradle.lockfile`,
подлежит коммиту) + CycloneDX (`org.cyclonedx.bom`, агрегат по модулям) +
OSV-Scanner по lockfile для CVE. Источники:
[cyclonedx-gradle-plugin (README)](https://github.com/CycloneDX/cyclonedx-gradle-plugin),
[SBOM для Android с запиранием (dev.to)](https://dev.to/shipmark/how-to-generate-an-sbom-for-an-android-app-gradle-dependency-locking-29a5).
**В Doxaiz:** избыточно по содержанию — рантайм-зависимость одна
(`androidx.profileinstaller:1.4.1`), тестовые — `junit:4.13.2`, `org.json:20240303`,
инструменты профилей не попадают в APK. Ценность — только как release-артефакт.
Вердикт: не внедрять сейчас; фиксация версий выполнена тестом §78.5. Источник
для релизного чек-листа: §78.6, пункт 8.

**Кадровость и фризы (dumpsys/JankStats/Macrobenchmark).** `adb shell dumpsys
gfxinfo <pkg> framestats` даёт наносекундные метки по последним 120 кадрам;
есть `dumpsys gfxinfo <pkg> reset` перед замером; JankStats внедрять не надо —
это библиотека (ломает бюджет зависимостей). Источники:
[dumpsys gfxinfo (Android Developers)](https://developer.android.com/tools/dumpsys),
[разбор framestats (Programmer Sought)](https://www.programmersought.com/article/91104614549/),
[анализ холодного старта и systrace (Android Developers)](https://developer.android.com/topic/performance/appstartup/analysis-optimization).
**В Doxaiz:** макробенчмарк уже в проекте; ручной замер `framestats` при
`apk`-проверке на телефоне — в релизном чек-листе. Вердикт: документировано,
не автоматизировано.

**Мобильный security-скан (MobSF).** Статический анализ APK/DEX, требует
Docker-образа (~8 GB, желательно 20 GB диска); не подходит для быстрой CI.
Источники: [MobSF (GitHub)](https://github.com/MobSF/Mobile-Security-Framework-MobSF),
[mobsf.org](https://mobsf.org/).
**В Doxaiz:** одноразовый прогон перед публикацией — разумно; в CI — нет.

**Мутационное тестирование (PIT).** Для Android — форк `koral--/gradle-pitest-plugin`
(AGP ≥ 8.5), чистый JVM — `info.solidsoft.pitest`; эталон из практики:
1740 мутантов, 74 % убито, порог 71 %, `DEFAULTS`, 2 потока, ~2.5 мин; в PR —
по изменённым классам. Источники:
[koral--/gradle-pitest-plugin (GitHub)](https://github.com/koral--/gradle-pitest-plugin),
[Android: mutation testing (PR #352, Enadeag/car-charge-planner)](https://github.com/Enadeag/car-charge-planner/pull/352).
**В Doxaiz:** юнит-тесты в основном чисто математические; мутанты на
`assert`-арифметике вряд ли что-то откроют сверх нынешнего покрытия. Дорого,
большой шум навигации. Вердикт: не сейчас; пересмотреть при появлении новых
JVM-модулей с нетривиальной логикой.

**Google Play — pre-launch report.** Автоматический лаб-тест: crawl на реальных
устройствах при каждой загрузке APK/AAB в тест-трек; ищет краши, ANR,
производительность, доступность; бесплатно. Robo-скрипт (Android Studio →
Tools → Firebase → Record Robo Script) направляет краулера по нашему пути.
Источники:
[Use a pre-launch report — Play Console Help](https://support.google.com/googleplay/android-developer/answer/9842757?hl=en),
[About pre-launch report](https://12testerscommunity.com/blog/google-play-pre-launch-report).
**В Doxaiz:** единственный способ бесплатно получить прогон на десятке
реальных устройств разных OEM — то, что не может ни один эмулятор. Требует
решения о публикации (связано с F-06). Вердикт: кандидат №1, первый после
решения владельца о публикации.

### 78.3 Обезьянье тестирование: как включить

```
MONKEY_EVENTS=500 MONKEY_SEED=42 bash .github/scripts/emulator-check.sh
```

- `MONKEY_EVENTS` не задан или 0 — блок не выполняется (рабочий CI не меняется);
- поток пишется в `emulator-report/monkey.txt` и `monkey-crash-buffer.txt`
  (crash buffer logcat), оба попадают в артефакт `emulator-report`;
- падения monkey считаются **провалом проверки** (`report_fail`), а не заметкой:
  прогон не будет выглядеть зелёным с упавшим приложением;
- воспроизведение падения: тот же `MONKEY_SEED` и тот же лимит событий.

Рекомендуемый релизный прогон: 5000 событий на истинном устройстве (или 1000+
на эмуляторе) + `adb logcat -b crash` после. Нарушения JVM-ограничений у
лаунчера (системные диалоги поверх) снимаются `--ignore-security-exceptions`.

**Инцидент 2026-12-07 — почему это записано здесь.** Первая редакция §78-блока
читала `$MONKEY_EVENTS` внутри `case "${MONKEY_EVENTS:-0}"` без значения по
умолчанию в самом `if`. В рабочем CI переменная не задана, `set -u` убивал bash
кодом 1 ещё до раздела «Итог»: `failures.txt` не создаётся, аннотации не
печатаются, артефакт в этой среде не скачивается (EOF на blob storage) — три
красные сборки подряд, и причина выглядела как «нестабильность эмулятора».
Диагностировано локальным стендом: весь `emulator-check.sh` прогнан со
заглушками `adb`/`sleep` (заглушка печатает правдоподобные ответы на все 73
вызова adb) — стенд сразу указал на
строку с `if [ "$MONKEY_EVENTS" -gt 0 ]`. Стенд затем закоммичен как
`.github/scripts/emulator-check-stubbed.sh` и бежит шагом «Проверка
emulator-check.sh со заглушкой adb» в job «JVM-тесты» до сборки: класс
отказов «bash умер молча под `set -u`» теперь краснеет на каждом пуше.
Проверено: сам скрипт до «Итог» проходит (код 0); инъекция незаданной
переменной краснеет с кодом 1 и аннотацией `::error title=стенд::` и
`::error title=эмулятор-скрипт::` с последней командой. Выводы:

1. любая новая переменная в скрипте — только со значением по умолчанию;
2. `ERR`-ловушка под `set -u` не срабатывает (ошибка возникает на этапе
   раскрытия слов) — добавлена `EXIT`-ловушка `on_script_exit` с флагом
   `NORMAL_EXIT`, которая при любом нестандартном выходе печатает
   `::error title=эмулятор-скрипт::` с кодом и последней командой;
3. в CI добавлен шаг «Причина падения эмулятора» (`if: failure()`),
   печатающий содержимое `failures.txt` как `::error`-аннотации — причина
   видна через REST API, где артефакты и логи недоступны;
4. общий урок: **bash-скрипт в CI стоит прогонять локально со заглушками**,
   а не только `bash -n`; стенд воспроизводит весь сценарий за секунды.

### 78.4 DependencyBudgetTest — бюджет зависимостей в CI

Новый набор `tests/DependencyBudgetTest.java` (15 проверок, обёрнут в
`LauncherChecksTest.dependencyBudgetHolds`):

- `:app` содержит ровно `androidx.profileinstaller:profileinstaller:1.4.1`
  (implementation) + `baselineProfile project(':baselineprofile')` +
  `junit:junit:4.13.2` и `org.json:20240303` (testImplementation) — и ничего сверх;
- ни одного `androidTestImplementation` и `annotationProcessor/ksp/kapt`;
- `:baselineprofile` — ровно uiautomator 2.3.0, benchmark-macro-junit4 1.2.4,
  ext:junit 1.1.5;
- `settings.gradle` включает ровно `:app` и `:baselineprofile`.

Несоответствие падает с именем нарушающей строки; негатив проверен репликой
(внедрение `com.google.guava:guava:33.0.0-jre` → набор падает). JVM локально
недоступна — разбор проверен `javalang` (29/29) и ручным прогоном логики.

### 78.5 Порядок внедрения (ранжировано по цене/риску)

1. **Play pre-launch report** — при первой загрузке в тест-трек: бесплатный
   прогон на десятке реальных устройств (краши, ANR, доступность).
   Требует решения о публикации (F-06).
2. **Maestro drag&drop-сценарий** — снимает блокер §51/§76 («drag&drop не
   проверяется в CI») и F-05 в целом. Требует одобрения инструмента.
3. **Monkey ≥ 1000 событий** — перед каждым релизом; уже доступно (`MONKEY_EVENTS`).
4. **API 26 в матрице CI** — ловит баги видимости пакетов на границе `minSdk`;
   удваивает время сборки. Решение владельца.
5. **Roborazzi goldens** — после закрытия F-05 и стабилизации рисования.
6. **Espresso/ATF** — при появлении instrumented-инфраструктуры: тач-цели ≥ 48 dp
   (точки карусели!), контраст, TalkBack.
7. **PIT (еженедельно)** — при появлении новых JVM-модулей с логикой.
8. **SBOM + `gradle.lockfile`** — опциональный release-артефакт.

Каждое внедрение записывается в аудит отдельным номером; ни одно не меняет
текущий зелёный статус CI само по себе.

### 78.6 Что сознательно НЕ делается

- `zipalign`-проверка APK: нативных библиотек нет, требование неприменимо.
- Библиотека JankStats: ломает бюджет зависимостей §78.4 ради того, что
  измеряется `dumpsys gfxinfo`; релизный чек-лист удовлетворяют без неё.
- Roborazzi «на вылет» до стабилизации UI: goldens унаследуют промежуточные
  рендеры (см. §73) и создадут ложные регрессии.
- `api-level: [21, 22, 23, ...]`-матрица из 36 ячеек: лишние минуты CI без
  нового сигнального слоя — `minSdk 26` и `targetSdk 34` уже покрыты двумя
  точками (26 — для границы, 34 — рабочий).
- Мобильный CVE-скан зависимостей в CI: содержимое — одна библиотека; цена
  ложных срабатываний выше пользы. Точечная проверка при каждом обновлении
  `profileinstaller` — достаточна.

### 78.7 Источники

1. [Roborazzi — guide (TestMuAI)](https://www.testmuai.com/blog/roborazzi/) · [Thumbtack engineering, 1,500 screenshot tests → Roborazzi](https://medium.com/thumbtack-engineering/how-we-moved-1-500-android-screenshot-tests-to-roborazzi-9a5247d61340) · [mailcrane PR #619](https://github.com/mailcrane/mailcrane/pull/619)
2. [Espresso accessibility checking — Android Developers](https://developer.android.com/training/testing/espresso/accessibility-checking) · [Accessibility check enable (simplified.guide)](https://www.simplified.guide/espresso/accessibility-check-enable) · [Automated accessibility testing techniques (axelerant.com)](https://www.axelerant.com/blog/automated-accessibility-testing-techniques-for-native-mobile-apps)
3. [Maestro (mobile-dev-inc/Maestro)](https://github.com/mobile-dev-inc/maestro) · [Maestro in CI pipelines (testingbot)](https://testingbot.com/resources/courses/maestro/ci-pipelines) · [Maestro complete guide (qaskills)](https://qaskills.sh/blog/maestro-mobile-testing-guide-2026)
4. [Monkey — Android Studio docs](https://developer.android.com/studio/test/other-testing-tools/monkey) · [Monkey testing practical guide](https://www.drizz.dev/post/monkey-testing-mobile-apps) · [Mobile App Crash Testing (autosana.ai)](https://autosana.ai/blogs/mobile-app-crash-testing)
5. [android-emulator-runner (GitHub Marketplace)](https://github.com/marketplace/actions/android-emulator-runner) · [Android instrumented tests on CI (ychescale9.medium.com)](https://ychescale9.medium.com/running-android-instrumented-tests-on-ci-from-bitrise-io-to-github-actions-a611e57ce71f)
6. [cyclonedx-gradle-plugin (GitHub)](https://github.com/CycloneDX/cyclonedx-gradle-plugin) · [SBOM for Android with dependency locking (dev.to)](https://dev.to/shipmark/how-to-generate-an-sbom-for-an-android-app-gradle-dependency-locking-29a5)
7. [dumpsys — Android Studio docs](https://developer.android.com/tools/dumpsys) · [framestats analysis (programmersought.com)](https://www.programmersought.com/article/91104614549/) · [App startup analysis (developer.android.com)](https://developer.android.com/topic/performance/appstartup/analysis-optimization)
8. [MobSF (GitHub)](https://github.com/MobSF/Mobile-Security-Framework-MobSF)
9. [koral--/gradle-pitest-plugin (GitHub)](https://github.com/koral--/gradle-pitest-plugin) · [Enadeag/car-charge-planner PR #352: Android mutation testing](https://github.com/Enadeag/car-charge-planner/pull/352)
10. [Use a pre-launch report — Google Play Help](https://support.google.com/googleplay/android-developer/answer/9842757?hl=en) · [Pre-launch report explained (12testerscommunity.com)](https://12testerscommunity.com/blog/google-play-pre-launch-report)

### 78.8 Граница ответственности

§78 — карта методов, а не обязательство их all. Применённое в самой секции —
ровно два пункта: `DependencyBudgetTest` в CI (§78.5) и опциональный
`MONKEY_EVENTS` в `emulator-check.sh` (§78.4). Остальное записано, чтобы
следующее решение принимал тот, кто за него отвечает.

## 79. Второй заход: новые способы проверки и примеры, применимые к Doxaiz

§78 — карта «что вообще бывает в природе способов проверки». §79 — второй
заход «что применимо здесь и сейчас и чем именно закреплено в репозитории».
Всё, что можно было сделать без новых зависимостей и без решений владельца,
сделано и проверено; остальное — с причиной, почему не сделано.

### 79.1 Применено в этом заходе

| Набор / правка | Что ловит | Пример дефекта, который больше не пройдёт незамеченным |
| --- | --- | --- |
| `gradle-wrapper.properties`: `distributionSha256Sum=544c35d6bd849ae8a5ed0bcea39ba677dc40f49df7d1835561582da2009b961d` | Подмену дистрибутива Gradle по пути скачивания (CWE-494) | «Проверка хеша» отключается "при обновлении Gradle" — обёртка молча доверяет любому CDN |
| `tests/WrapperPinningTest.java` (5 проверок) | Закрепление скачивания и сам wrapper JAR (см. §79.2.1) | `gradle-wrapper.jar` подменён в форке — sha256 не совпадёт с опубликованной |
| `tests/WorkflowHygieneTest.java` (по обоим workflow) | Плавающие ref экшнов, расширенные токены, job без таймаута | `uses: actions/checkout@main` — скомпрометированная ветка выполнится в CI |
| `tests/SecretsFreeTreeTest.java` (6 проверок) | Ключи и токены в дереве (см. §79.2.4) | `.keystore` «случайно» лёг в `docs/` — релизная подпись утекла в историю git |
| `tests/ManifestContractTest.java` (7 проверок) | HOME-контракт, экспонированность, cleartext (MASVS, §79.2.5) | `exported="true"` без permission у нового компонента — открытая поверхность |
| `tests/ReleaseVersionConsistencyTest.java` (6 проверок) | Рассинхрон версий app/build.gradle ↔ ci.yml ↔ RELEASE_NOTES.md | versionName подняли, CI остался на прежней версии — APK публикуется с чужими нотами |

Подключение: пять новых `@Test`-обёрток в `LauncherChecksTest` → запускаются
обычным `./gradlew test`. Проверка локально: `javalang` — 33/33 разбора
`tests/*.java`; JVM локально недоступна, поэтому вся логика наборов повторно
прогнана репликой на Python (regex/регэкспы, обход дерева, DOM-атрибуты
манифеста, сверка sha256) — все сценарии зелёные: обёртка и ReleaseNotes
совпадают (1.0.1/2), workflow прошли по всем правилам, 135 текстовых файлов
дерева просканированы без находок. Окончательный вердикт — CI.

### 79.2 Внешние источники, примеры и статус применения

1. **Gradle — «Securing the Build Tool»** (официально про проверку дистрибутива
   и wrapper JAR): `docs.gradle.org/current/userguide/securing_build_tool.html`;
   контрольные суммы: `gradle.org/release-checksums`. Для Gradle 8.7, который
   закреплён в репозитории: `-bin.zip sha256=544c35d6…b961d` (совпадает с
   опубликованной и со значением на services.gradle.org), `wrapper JAR
   sha256=cb0da675…156b8` (сверен с репозиторным файлом).
   **Применено полностью** — единственный пункт, где документация сама задаёт
   процедуру и тест её воспроизводит.
2. **tj-actions/changed-files, март 2025** — скомпрометированный популярный
   экшн: злоумышленники переписали тег v45 на вредоносный коммит; сборки с
   плавающей ссылкой выполнили чужой код и слили секреты в логи. GitHub-репозиторий
   инцидента: `github.com/tj-actions/changed-files`. Отсюда правило:
   плавающие ref запрещены, `@vN`/40-hex SHA — только так (§79.2.6, Scorecard).
   **Применено** в `WorkflowHygieneTest` (проверено: все `uses:` обоих
   workflow — @v2/@v4/@v5).
3. **OpenSSF Scorecard** (`github.com/ossf/scorecard-action`) — автоматические
   оценки: Pinned-Dependencies, Token-Permissions, Dangerous-Workflow.
   **Внедрено** по решению владельца 2026-12-07 (§81): `.github/workflows/scorecard.yml`,
   SARIF → Security → Code scanning, `publish_results: false`, только из `main`
   + cron Пн 03:17 UTC. `WorkflowHygieneTest` закрывает те же минусы локально,
   без разрешений и без сети.
4. **gitleaks / trufflehog** (`github.com/gitleaks/gitleaks`) — энтропийный
   поиск утекших секретов в истории git. **Внедрено** по решению владельца
   2026-12-07 (§81): `.github/workflows/gitleaks.yml` на каждый push и PR,
   публичный репозиторий — лицензия не требуется, falljob падает при находке
   (разбором, не гашением). Минимум тоже работает: `SecretsFreeTreeTest`
   (явные ключи/токены/приватные ключи).
5. **OWASP MASVS** (`github.com/OWASP/masvs`) — каталог контролов:
   MASVS-PLATFORM (компоненты `exported` только с permission/только HOME),
   MASVS-STORAGE (`allowBackup=false`, `fullBackupContent=false`),
   MASVS-NETWORK (`usesCleartextTraffic=false`, отказ от `INTERNET` §29.5).
   **Применено точечно**: `ManifestContractTest` — прямое отображение этих
   контролов. Полный маппинг MASVS ↔ Doxaiz (~50 пунктов) — осмысленно делать
   только перед F-06 (после решения о публикации, когда ясен профиль угроз).
6. **Perfetto** (`perfetto.dev`) — системный трейс Android: `gfx`, `sched`,
   привязка застопорившихся кадров к построению рабочего стола. Пример
   сценария: запись 10 с при холодном старте и ребилде (`adb shell perfetto
   -o /data/misc/perfetto-traces/trace.perfetto-trace -t 10s gfx sched freq`),
   анализ в ui.perfetto.dev. Лучший инструмент именно для F-05 («пустая
   сборка не должна ломать стол»), но цифры эмулятора не равны телефону →
   только локальная диагностика, не CI. Не внедрено (нужен разбор на
   устройстве — F-05).
7. **Play Pre-launch report / Android vitals** — единственный бесплатный канал
   «реальные телефоны разных OEM» (краулер Robo, crash rate, ANR rate, slow
   rendering). Требует решения о публикации (F-06). Не внедрено — решение
   владельца (повтор §78.2).
8. **Maestro** — повтор из §78.3: минимальный шаг для F-05, снимающий блокер
   «жест не воспроизводится в CI»: launchApp → swipe → assertVisible.
   **Не внедрено** — новый внешний раннер, решение владельца.
9. **baseline-profile.yml в самом репозитории** — пример дисциплины, на
   которую ссылался §79: `contents: write` только у одной условной job;
   коммит профилей только из ветки, не из main; Macrobenchmark — только
   диагностика, что не выдаётся за телефон. `WorkflowHygieneTest` позволяет
   обоим workflow оставаться такими же.
10. **`.github`-шаг «Причина падения эмулятора» (d10d10a) + EXIT-ловушка
    (7b5e415)** — метод, родившийся из инцидента 2026-12-07 (§78.3):
    причина падения видна через REST API аннотациями, когда артефакты и логи
    недоступны. **Применено.**

### 79.3 Примеры нарушений, которые теперь ловятся до сбоя

| Нарушение | Набор | Сообщение |
| --- | --- | --- |
| `uses: actions/checkout@main` вместо `@v5` | WorkflowHygieneTest | «ссылка на плавающий ref «main» — только @vN либо SHA» |
| В job удалён `timeout-minutes` | WorkflowHygieneTest | «job «lint» без timeout-minutes» |
| В верхнем уровне `permissions:` снова `write-all` | WorkflowHygieneTest | «верхнеуровневый permissions должен быть contents: read» |
| Удалён `distributionSha256Sum` | WrapperPinningTest | «distributionSha256Sum не задана (supply-chain…)» |
| `gradle-wrapper.jar` заменён в форке | WrapperPinningTest | «sha256 не совпадает с опубликованной» |
| Новый компонент `exported="true"` без `permission` | ManifestContractTest | «exported=true без android:permission у …» |
| Кто-то вернул `android.permission.INTERNET` | ManifestContractTest | «противоречит решению «лаунчер без сети»» |
| `versionName` 1.0.2 без правки CI | ReleaseVersionConsistencyTest | «ci.yml RELEASE_VERSION=1.0.1 ≠ versionName=1.0.2» |
| `.keystore` попал в `docs/` | SecretsFreeTreeTest | «файлы с ключевым материалом: docs/…» |
| `AIza…` строка в любом текстовом файле | SecretsFreeTreeTest | «Google API key найден в …» |

### 79.4 Что НЕ делаем и почему

- **Scorecard в CI** — ~~не внедрено~~ **внедрено** 2026-12-07 по решению
  владельца (§81): `scorecard.yml`.
- **gitleaks как CI-шаг** — ~~не внедрено~~ **внедрено** 2026-12-07 по решению
  владельца (§81): `gitleaks.yml`.
- **Полный MASVS-маппинг** — делать перед F-06 осмысленно, сейчас документ
  без адресата.
- **Perfetto в CI** — цифры эмулятора не равны телефону (§78.6).
- **Reproducible build (бит-в-бит APK)** — AGP воспроизводимость не гарантирует;
  ложные красные съедают доверие к проверкам быстрее, чем поломки находят баги.
- **APK size budget в CI** — осмысленно, но APK собирается в другом job и
  порог (15/20/30 МБ?) — решение владельца; готовность не двигает.
- **Якорение всех экшнов на SHA** — политика @vN/SHA для официальных экшнов
  осознанно, не «на каждый чих»; усиление до SHA-only — решение владельца.

### 79.5 Граница ответственности

Применённое из §79: пять наборов + `distributionSha256Sum` + README + этот
раздел. Всё «решение владельца» — в §79.2 и §79.4 с указанием, что именно
нужно (токен security-events, новый workflow, порог размера, публикация).
Порядок внедрения из §78.5 остаётся рабочим; §79 не отменяет §78: он снимает
с него часть «когда-то потом» — теперь это «проверяется каждым `./gradlew test`».

### 79.6 Источники

1. [Gradle — Securing the Build Tool](https://docs.gradle.org/current/userguide/securing_build_tool.html) · [Release checksums (8.7: -bin 544c35d6…b961d, wrapper cb0da675…156b8)](https://gradle.org/release-checksums/)
2. [tj-actions/changed-files — GitHub (инцидент март 2025)](https://github.com/tj-actions/changed-files)
3. [OpenSSF Scorecard — ossf/scorecard-action](https://github.com/ossf/scorecard-action)
4. [gitleaks — GitHub](https://github.com/gitleaks/gitleaks)
5. [OWASP MASVS — GitHub](https://github.com/OWASP/masvs)
6. [Perfetto — System profiling](https://perfetto.dev/)
7. [Play — Pre-launch report](https://support.google.com/googleplay/android-developer/answer/9842757?hl=en)

Страница StepSecurity с разбором tj-actions из этой среды не открывается
(ошибка загрузки), поэтому ссылка дана на репозиторий и на сам факт инцидента;
выводы §79.2.2/§79.2.3 (пиннинг плавающих ref) проверены по практике обоих
workflow репозитория, а не по пересказу.

## 80. Подготовка решений F-05 / F-06 (код не менялся)

Два документа, которые владелец читает перед решением:

1. `docs/maintenance/F06-ANALYSIS.md` — полный инвентарь вызовов
   PackageManager (25 мест) по классам видимости: что покрыто `<queries>`,
   что требует QUERY_ALL_PACKAGES и **молча** деградирует без неё
   (MemoryHelper «Завершить фоновые», иконки/метки уведомлений и «активных
   окон», и единственный функциональный вызов — `isTrustedRecentsHost` в
   DoxaizLockService: жест «двойной тап → выключить экран» умрёт молча).
   Варианты A (оставить + декларация для Play), B (снять), C (измерить
   неделю через счётчик диагностики) — рекомендован C при подготовке к Play,
   A для GitHub Release. Решение не принималось.
2. `docs/maintenance/F05-DEVICE-PROTOCOL.md` — протокол регрессионной
   проверки `rebuildDesktop()` на реальном устройстве: базовые линии до/после,
   5 критериев регрессии (пустой стол, съезд иконок, рост `builds_no_apps`,
   сдвиг после скрытия/переименования, аварийный экран), ворота
   выката/отката. Исполнение — только с устройством; эмулятор — грубый
   фильтр.

Готовность не меняется: 28,5 / 30 = 95,0 %.

## 81. Решения владельца 2026-12-07 и что из этого следует

Ответы на вопросы сессии (2026-12-07):

| Вопрос | Решение | Следствие |
| --- | --- | --- |
| F-06: QUERY_ALL_PACKAGES | **A** — оставить; распространение остаётся GitHub Release | Декларация Play не требуется; при переходе в Play — к п. 4 `F06-ANALYSIS.md` (варианты A/B/C) |
| F-05: способ проверки без устройства | **эмуляторный прокси** | Добавлен опциональный зонд `F05_PROBE=1` в `emulator-check.sh` (workflow_dispatch `f05_probe`; 5 force-stop + холодных старта, стабильность tiles/folders/pages/apps). Прогон — на диспут по ветке; протокол `F05-DEVICE-PROTOCOL.md` остаётся для телефона |
| CI-инструменты | **оба** — Scorecard и gitleaks | `.github/workflows/scorecard.yml` (weekly, SARIF → Security → Code scanning, `publish_results: false`) и `.github/workflows/gitleaks.yml` (история git, public-repo, падает при находке). Локальная предварительная сверка истории на явные паттерны секретов — 0 находок (73 коммита) |
| Публикация | **internal testing + pre-launch report** | Подготовлен runbook `docs/maintenance/PLAY-INTERNAL.md` (AAB, upload key, Data safety по фактам: сети нет ⇒ «данные не собираются»). Шаги не выполнялись: нужен аккаунт Play Console и upload key у владельца; публикация — только из `main` и владельцем |

Проверка hygiene-тестом: все четыре workflow (`ci.yml`, `baseline-profile.yml`,
`gitleaks.yml`, `scorecard.yml`) удовлетворяют `WorkflowHygieneTest`
(локальная реплика, 4/4): top-level `permissions: contents: read`, один
`contents: write` максимум и только в job, `pull_request_target` отсутствует,
у каждой job `timeout-minutes`, все `uses:` — `@vN` либо 40-hex SHA.

Готовность: **28,5 / 30 = 95,0 %** без изменений. Что двигает дальше:
цифры `f05-probe` (детерминированный прокси F-05 на эмуляторе), устройство
для протокола F-05, шаги плейбука `PLAY-INTERNAL.md` (аккаунт/ключ/скриншоты)
и — уже после Play — прогон pre-launch report с записью в §82.

## 82. Эмуляторный прокси F-05: запуск и результат (2026-12-08)

Прогон по решению владельца (п. 2 §81): `workflow_dispatch` Android CI,
ветка `arena/6de577f7-doxaiz-android-launcher`, ввод `f05_probe=true`
(run 48068688924, commit 3aac1e0). Все четыре job — success.

Зонд `F05_PROBE` — пять `force-stop` + холодных стартов подряд; состав
рабочего стола (`files/doxaiz_build_stats.txt`, читается через `run-as`):

    builds: 2..2 (стабильно); builds_no_apps: 1..1 (стабильно);
    tiles: 15..15 (стабильно); folders: 2..2 (стабильно);
    pages: 2..2 (стабильно); apps: 18..18 (стабильно)

Смысл: после прогрева стол восстанавливает раскладку из
`desktop_layout_json`, а не пересобирает её каждый запуск; состав повторяем.
Диагностика, не гейт и не «плавно на телефоне»: вердикт по F-05 по-прежнему
только по `F05-DEVICE-PROTOCOL.md` на устройстве. Первый прогон-заметка
(прогон 48066920902) потерялся из-за лимита в 10 notice-аннотаций на шаг;
заметка переведена в `::warning` (commit 3aac1e0). Артефакт/логи run из
песочницы недоступны (blob/results-receiver не джойнятся); единственные
каналы наружу — check-run annotations и статус job.

Готовность: **28,5 / 30 = 95,0 %** без изменений. Открытые входы:
устройство для протокола F-05; merge в `main` (активирует Scorecard);
шаги владельца в `PLAY-INTERNAL.md`.

## 83. Обезьяна как ручной вход в CI; результат прогона 1000 событий (2026-12-08)

До этой итерации обезьяна (§78.3, «кандидат №3» из §78.5) была доступна только
правкой скрипта на машине с adb. Теперь `Android CI` принимает ручные вводы
`monkey_events` (число, по умолчанию 0 — push/PR не затронуты) и `monkey_seed`
(строка, по умолчанию 42): вкладка Actions → «Android CI» → Run workflow →
`monkey_events=1000`. Заметка «обезьяна» переведена на `::warning` по той же
причине, что и `f05-probe` (лимит 10 notice на шаг); падение по-прежнему
считается провалом через `report_fail`.

Прогон 2026-12-08 (run 48074158951, commit 5b52137): **1000 событий, seed 42,
ноль строк о падении**, все четыре job — success. Это soak-фильтр эмулятора:
на истинном устройстве перед релизом всё равно 5000 событий (см. README
«Обезьянье тестирование перед релизом»).

Заодно синхронизированы документы: README — вводы `f05_probe`/`monkey_events` и
новые workflow (`scorecard.yml`, `gitleaks.yml`) в разделе «Участие и
безопасность»; §79.2.3/§79.2.4/§79.4 — Scorecard и gitleaks отмечены как
внедрённые по решению владельца (§81), текст «Не внедрено» убран. Готовность
по-прежнему **28,5 / 30 = 95,0 %**; по критерию «готово» из README — 57 %.

## 84. Контрольный проход «последний раз» и постоянная подпись релиза (2026-12-08)

Просьба владельца: «последний раз проверял давно, работало явно хорошо, а
сейчас явно лучше; делай сам проверки и смотри примеры». PR #65 влит в `main`
(merge 8a49f7d). По итогам прохода:

### 84.1 Состояние main после вливания

- `Android CI` (run 48085183254): JVM-тесты ✓, Android Lint ✓,
  «Сборка debug-APK» — в работе на момент записи.
- `gitleaks` (48085183197) ✓. **Scorecard (48085183420) ✓ за 35 с** — v2.6.0
  отработал, инцидент 2026-11-24 по GHCR не повторился; SARIF ушёл в
  Security → Code scanning (прочитать алерты токеном CI нельзя — 403
  «Resource not accessible by integration», это ожидаемо; владельцу:
  вкладка Security → Code scanning).

### 84.2 Что перепроверено в коде (без находок)

| Участок | Вердикт |
| --- | --- |
| Манифест: `exported`, permission'ы HOME/Shizuku/уведомления, `<queries>`, `allowBackup=false`, `usesCleartextTraffic=false` | как §29/§74; изменений не требуется |
| `CrashGuard` (машина состояний, CRASH_WINDOW_MS, двойной сбой → штатный лаунчер) | корректно; `isInstalled` глушит Throwable осознанно |
| `BackupHelper` (экспорт без приватных данных без согласия, `privacyIncluded`, строгая валидация `validateDesktopJson`/`looksLikeValidBackup`, снимок→импорт→откат `rollbackImportedState` с журналом неудачи) | защита от чужого/повреждённого файла — эталонная для этого класса задач |
| `RestrictedSettingsFix` (Shizuku, команда фиксирована: `appops set <свой пакет> ACCESS_RESTRICTED_SETTINGS allow`) | инъекций нет: аргумент — `context.getPackageName()`, не пользовательский ввод |
| `ShizukuBridge` (ручной протокол API 13, §«Shizuku как shell-мост») | риск принят осознанно, только при наличии запущенного Shizuku |
| Все сеттеры `Prefs` пишут через `.apply()` (асинхронно), коммитов на UI-потоке нет | 0 находок `commit()` в коде |
| `println` / `printStackTrace` / захардкоженные ключи | 0 находок |

### 84.3 Находка: подпись APK в релизе нестабильна — исправлено

Верифицировано: CI публикует debug-APK, подписанный debug-ключом AGP, который
в каждом прогоне новый. Значит: (а) `apk-sha256.txt` меняется в каждом merge,
(б) установка версии из релиза поверх предыдущей невозможна по подписи,
(в) для GitHub Release как основного канала распространения (решение F-06,
вариант A) это противоречивое сообщение «релиз, на который нельзя обновиться».

**Правка**: шаг «Подписать APK постоянным ключом (если задан секрет)» в job
«Сборка debug-APK» — при заданных секретах релизной подписи (имена
приватно) APK переподписывается `apksigner` ДО загрузки артефакта
и `apk-sha256` пересчитывается; без секрета поведение прежнее + `::warning`.
Согласовано с документацией apksigner: подпись недействительна при любых
дальнейших правках APK ⇒ переподписывание сразу после сборки. Локальная
симуляция обеих ветвей (нет секрета → exit 0 без изменений; секрет задан →
`--out` + `mv` + пересчёт sha256, временный keystore удалён) — пройдена.
Требуется один раз от владельца: создать keystore и задать три/четыре
приватных секрета в Settings → Secrets → Actions (порядок — приватно у
владельца; ключ в репозиторий не вносится).

Готовность: **28,5 / 30 = 95,0 %** по дефектам (не изменена); по критерию
«готово» строка «Подпись релиза» помечена ⚠️ до задания секрета владельцем,
затем становится выполненной без правок кода.

## 85. Постоянный ключ подписи отклонён владельцем — релиз остаётся debug-подписанным (2026-12-08)

Владелец на вопрос о ключах и секретах ответил: «мерджи, и слова „без этого
каждый выпуск релиза надо удалять и ставить заново через uninstall“ пусть
так и будет». Отсюда:

- PR #66 слит в `main` (merge 543bb4a): шаг «Подписать APK постоянным
  ключом» остаётся в workflow, но **секреты релизной подписи не задаются**,
  и каждый прогон публикует debug-подпись как раньше (шаг завершается
  `::warning title=подпись::`, exit 0, APK не трогается).
- Обновление версии из релиза — только через экспорт резервной копии,
  удаление установки и переустановку. Текст предупреждения в README,
  RELEASE_NOTES и PLAY-INTERNAL.md остаётся без изменений.
- Дверь не закрыта: если владелец позже задаст секреты релизной подписи,
  тот же шаг без правок кода начнёт публиковать постоянную подпись.
- Ключ нигде не создаётся и не хранится — в репозитории его нет, в CI его
  нет; всё по-прежнему на стороне владельца, если он передумает.

## 86. Фиксируем решение §85 машиной; отзыв токена GitHub прервал проверку (2026-12-08)

Контрольный проход после #67:

- **PR #67 влит в `main`** (merge 400f858): синхронизированы цифры тестов
  (140 → безчисловые формулировки, см. ниже) и SECURITY.md (фактические
  зависимости: profileinstaller в рантайме, junit+org.json в тестах; раздел
  «Подпись» описывает опциональную постоянную подпись). Main CI зелёный
  (Android CI 10m27s, 4/4), Scorecard ✓ (35 с), gitleaks ✓.
- **PR #68 (открыт, все checks зелёные):** `tests/SigningStepContractTest`
  (12 проверок) — машиной крепит решение §85: шаг подписи есть, безопасен
  (tmp keystore удаляется), sha256 пересчитывается до публикации,
  документация честна про debug-подпись по умолчанию и опциональный
  постоянный ключ. Ожидаемый счётчик JVM-проверок: 36 @Test × 4 варианта =
  **tests=144** (подтверждено CI этого PR: `tests=144 failures=0`).
- **Числа в документации** заменены на безчисловые формулировки: «132/140»
  дрейфовали бы с каждой обёрткой.
- **Исправление (2026-12-09):** доступ к GitHub восстановлен; стресс-прогон
  `48320415022` завершён — 4/4 jobs success; обезьяна: 5000 событий,
  строк о падении: 0 (см. §87). Прежние строки про «токен отозван, результат
  неизвестен» оставлены как история инцидента. PR #68 влит (ef5f738).

Готовность: **28,5 / 30 = 95,0 %** по дефектам. Открытые входы: F-05 на
телефоне; Play Console; слияние PR #68 (готовый) после восстановления
токена GitHub.

## 87. Стресс-прогон: обезьяна 5000 событий без падений; зонд F-05 показал расхождение состава (2026-12-08)

Ветка c41f040 (тег PR #68). `workflow_dispatch` на ветку:
`f05_probe=true`, `monkey_events=5000`, `monkey_seed=42` (run 48320415022).
Все четыре job — success. Аннотации check-run эмулятора (148366444196):

| Наблюдение | Значение |
| --- | --- |
| `[стол] обезьяна` | событий: 5000, **строк о падении: 0** |
| `[стол] холодный старт` (до зонда) | медиана 2029 мс; builds=2 builds_no_apps=1 tiles=15 folders=2 pages=2 apps=18 |
| `[стол] f05-probe` (5 холодных стартов подряд, после полного UI-сценария job) | builds: 2..3 (**меняется**); builds_no_apps: 1..1 (стабильно); tiles: **15..29 (меняется)**; folders: 2..3 (**меняется**); pages: 2..2 (стабильно); apps: 18..18 (стабильно) |

Для сравнения, на чистом состоянии (прогон 48068688924, до этого) все шесть
счётчиков были стабильны (tiles 15..15, folders 2..2, builds 2..2).

**Честная интерпретация.** Это грубый эмуляторный прокси, а не «плавно на
телефоне» и не вердикт. Сессия job к моменту зонда уже прошла HOME, каталог,
прокрутку, переключения шторки и тем, — раскладка сохранялась в
`desktop_layout_json` на диске между холодными стартами. Рост tiles 15 → 29
при неизменных apps=18 и pages=2 выглядит как персистентное разрастание
состава при переживших рестарт пересборках, а не как «новые приложения».
Возможные механизмы (дубли при откате/восстановлении, автодобавление,
несовместимость снимка с текущим каталогом приложений) — **не диагностированы**;
проверки в песочнице недостаточно, нужен телефон.

**Что с этим делать:**
1. F05-DEVICE-PROTOCOL.md дополнить пунктом: фиксировать `tiles`/`folders`/
   `builds` до и после каждого шага протокола (он и так требует замер «по
   цифрам» — теперь известна конкретная аномалия, которую стоит ловить).
2. При разборе на устройстве сравнив `desktop_layout_json` до/после скрытия
   или переименования приложения, смотреть: не дублируются ли записи плиток
   при rebuild (DesktopModel/DesktopBuildPolicy), не применяется ли снимок
   поверх уже построенного стола.
3. Диагностика провалов: `f05-probe` остаётся наблюдением, не гейтом —
   зелёным/красным CI не помечается.
4. Следующий тренд (не сейчас): снять на эмуляторе два прогона подряд и
   сравнить `desktop_layout_json`: если tiles растут монотонно с каждым
   рестартом — это дефект дублирования, а не «особенность эмулятора».

Готовность: **28,5 / 30 = 95,0 %** по дефектам; вывод F-05 по-прежнему
не выдаётся без телефона. PR #68 слит (merge ef5f738); этот документ —
PR #69.

## 88. Ошибка в метрике §87: счётчики «работа» кумулятивны — состав измеряется tiles_last (2026-12-08)

**Дополнение/исправление §87.** После публикации разбор кода показал, что
`desktopTilesBuilt` / `desktopFolderTiles` / `desktopTilesWithoutData` —
кумулятивные счётчики *времени жизни процесса* (`desktopTilesBuilt++` в
`buildDesktopPageView` при каждой пересборке без сброса). Наблюдение
«tiles: 15 → 29» между пятью холодными стартами — артефакт сравнения
процессов с *разным числом пересборок* (2 против 3): плитки, созданные
в каждой пересборке, складываются. Признаков разрастания сохранённой
раскладки (`desktop.pages`) этот счёт не даёт; вывод «стресс-прогон
показывает дублирование плиток» **отзывается**.

Что сделано:

- в `doxaiz_build_stats.txt` добавлены `tiles_last` и `folders_last` —
  плитки/папки, созданные ровно в ПОСЛЕДНЕЙ пересборке (сброс в начале
  `rebuildDesktop()`, инкремент рядом с накопительными). Совместимость:
  ключи только добавлены; прежние поля не менялись.
- `emulator-check.sh` (зонд F05_PROBE) разбирает новые ключи; стаб adb
  печатает правдоподобный пример с ними (стенд-прогон зелёный, включая
  `tiles_last: 15..15 (стабильно); folders_last: 2..2 (стабильно)`).
- Замер на эмуляторе после патча (dispatch `48329804399`, commit `9d7bf1c`,
  аннотации check-run эмулятора): `builds: 2..2 (стабильно)`,
  `tiles_last: 14..14 (стабильно)`, `folders_last: 1..1 (стабильно)`,
  `tiles: 15..15 (стабильно)`, `folders: 2..2 (стабильно)`,
  `apps: 18..18 (стабильно)` — **состав стола между холодными стартами
  однороден**; расхождение §87 было артефактом кумулятивных счётчиков.
- F-05 снова характеризуется верно: эмулятор — грубый фильтр; рассуждать о
  составе можно только сопоставляя `tiles_last` при одинаковом `builds`,
  иначе любое число склеено из разных сессий.

Открыто по F-05: прежнее; плюс обязательная фиксация `tiles_last` на каждом
шаге F05-DEVICE-PROTOCOL на телефоне (протокол и так уточнён в §87).
Готовность: **28,5 / 30 = 95,0 %** — без изменений (код счётчиков не влияет
на поведение интерфейса; метрики debug-only).

## 89. Телефон (неформально) + разбор code scanning (2026-12-08/09)

**Телефон, F-05 (со слов владельца, полный протокол ещё не пройден).**
Дубликатов плиток/папок не замечено — против разрастания состава это
косвенный позитив. Замечено: **не было пары иконок** (похоже на «Сбер» /
«СберПэй»). В коде других фильтров, кроме `hidden_apps` и отсечения самого
Doxaiz, нет: список строится через `LauncherApps.getActivityList(null, profile)`
по всем профилям пользователя. Вероятные объяснения по убыванию вероятности:
1. приложения были скрыты вручную (долгий тап → скрыть); возврат —
   Настройки → (карточка) «Скрытые приложения» / «Открыть скрытые приложения»
   (настройки, `showHiddenAppsModal`);
2. приложение не публикует LAUNCHER-активность (например, это не отдельное
   приложение, а функция внутри супераппа) — тогда его не показывает ни один
   лаунчер, дело не в нас;
3. иконка не попала в рабочий стол при сохранённой раскладке — тогда
   протокол F05-DEVICE-PROTOCOL с замером `tiles_last` на каждом шаге даст
   однозначный ответ; по состоянию на это письмо полный протокол на телефоне
   не проходился, только наблюдение владельца.
Кода по этому поводу не меняем: нет воспроизводимого дефекта и нет
доказательства, что это именно ошибка лаунчера, а не пункт 1 или 2.

**Play Console.** Владелец: «пока ничего не публикуем, решим позже».
Ничего не готовим и не отправляем.

**Code scanning (Security tab, 32 open / 1 closed, все — Scorecard).**
Чтение тел алертов нашим токеном невозможно (403 «Resource not accessible
by integration» — подтверждено в этом проходе), поэтому опираемся на
скриншоты владельца. Состав: 27× Pinned-Dependencies (Medium),
Dependency-Update-Tool (#4, High), Binary-Artifacts (#3 —
`gradle/wrapper/gradle-wrapper.jar`, High), Branch-Protection (#1, High),
Code-Review (#32, High), Maintained (#31, High).

Что делает этот коммит/PR:
- все `uses:` в `.github/workflows/*` прибиты к полным SHA с комментарием
  версии (24 использования: checkout/setup-java/upload-artifact/
  download-artifact/android-emulator-runner/scorecard-action/
  gitleaks-action/codeql-action upload-sarif) — закрывает Pinned-Dependencies;
- добавлен `.github/dependabot.yml` (github-actions + gradle, еженедельно) —
  закрывает Dependency-Update-Tool (Scorecard ищет конфиг Dependabot/Renovate).
YAML валидирован локально; SHA взяты из `api.github.com` (tag→commit), не
скопированы с глаз.

Что остаётся и чем закрывается (только владелец/админ):
- **Enable Dependabot alerts** — кнопка в Security overview (сейчас Disabled);
- **Branch-Protection (#1) и Code-Review (#32)** — включить ветку-ruleset на
  `main`: require PR перед слиянием; required status checks называть ровно
  как джобы («JVM-тесты», «Android Lint», «Сборка debug-APK»,
  «Запуск на эмуляторе (API 34)», «gitleaks (история git)»), иначе мердж
  встанет намертво; обязательное одобрение ревьюера в соло-репозитории
  требует bypass-исключения администратора — решение владельца;
- **Binary-Artifacts (#3)** — `gradle-wrapper.jar` чекинится намеренно
  (без него не работает `gradlew`); нормальный путь — Dismiss alert с
  reason «won't fix» и текстом «Gradle wrapper jar»;
- **Maintained (#31)** — эвристика Scorecard «репозиторий поддерживается»,
  в коде чинить нечего; снимается самим статусом активности репозитория.
- По желанию владельца: рядом «Private vulnerability reporting — Enable».

Готовность: **28,5 / 30 = 95,0 %**; новых дефектов продукта не найдено.

## 90. Dependabot включён владельцем: шесть PR слиты, два мажора отклонены (2026-12-09)

**Ход.** После включения владельцем Dependabot (alerts) в течение часа
пришли 8 авто-бамп PR. Тела dependabot-алертов нам по-прежнему не читаются
токеном (403 «Resource not accessible by integration») — опираемся на CI и
diff.

**Слияние (после 6 PR, `f93d2a8`):**

| PR | Бамп | Комментарий |
|---|---|---|
| #72 | codeql-action/upload-sarif 3→4.39.5 | emulator-job был flaky («возврат на системный лаунчер»/«аварийный экран» при коде приложения, идентичном main, где тот же job был зелёным) — перезапуск зелёный |
| #73 | actions/download-artifact 5→8.0.2 | все проверки зелёные сразу |
| #75 | actions/checkout 5.1.0→**7.0.1** | 7 файлов, проверки зелёные |
| #76 | gitleaks-action 2→**3.0.0** | emulator-job flaky, перезапуск зелёный |
| #77 | androidx.baselineprofile 1.2.4→1.5.0 | lint падал на Maven Central HTTP 429 (groovy-3.0.10.pom) — перезапуск зелёный |
| #80 | uiautomator 2.3.0→**2.4.1** | замещает #79: guardrail DependencyBudgetTest требует синхронного пина, сдвинуты оба в одном коммите (§78) |

**Отклонены (держим открытыми, с комментариями):**
#74 (com.android.application 8.2.2→**9.5.3**) — сборка падает на этапе
конфигурации (`DefaultPluginManager.doApply`); #78 (gradle-wrapper
8.7→**9.9.3**) — падает сборочный шаг по строгости CLI в Gradle 9. Оба
требуют отдельного аудита сборочного контура (AGP 9 + Gradle 9 +
compileSdk/targetSdk), не точечного бампа версии.

**Итоговое состояние `main` (f93d2a8):** Android CI 4/4 success,
Scorecard ✓, gitleaks ✓; релиз v1.0.1 переопубликован из этой сборки
(APK и оба видео прошли побайтовую сверку в CI); тег `v1.0.1` → `f93d2a8`.
Ожидается, что на следующей оценке Scorecard закрываются
Pinned-Dependencies (SHA-пины, §89) и Dependency-Update-Tool (§89,
`dependabot.yml`); проверять владельцу глазами — токен алерты не читает.

**Инцидент среды:** песчаница откатила `.git` к точке ветки `95f38b8`
посреди задачи (второй случай за сессию); восстановление: `git fetch` +
`reset --hard origin/main` (оказалось эквивалентно суммарному состоянию
всех слитых PR). Промежуточный garbage-коммит `baecd1f` отброшен. Урок:
проверять `git log -1` перед каждым коммитом в этой среде.

Готовность: **28,5 / 30 = 95,0 %** без изменений (инструментарий и CI,
код приложения не затронут). Открытые пункты владельца: F-05 на телефоне
с `tiles_last` (иконки Сбер/СберПэй — смотреть «Скрытые приложения»),
Play Console (отложено владельцем), правило/ruleset на main по желанию.

## 91. Сборочный контур переехал на AGP 9.5.3 + Gradle 9.9.3; решение о слияниях без подтверждения (2026-12-10)

**Что сделано.** Dependabot предлагал два мажора, которые друг без друга не
собирались (AGP 9 требует Gradle 9; AGP 8.2.2 несовместим с Gradle 9).
Экспериментальная линия = PR #82: сразу общий бамп — `gradle-wrapper.properties`
→ Gradle 9.9.3 (distributionSha256Sum `4f2135b7…`, jar — из ветки Dependabot,
provenance-проверен Dependabot; пины `WrapperPinningTest` синхронно обновлены
на официальные значения), `com.android.application` 8.2.2 → **9.5.3**,
`baselineprofile` остаётся 1.5.0. `compileSdk`/`targetSdk` **остаются 34**
(AGP 9 принял без замечаний; runtime-поведение намеренно не двигаем).

**Проверено (PR #82, после одного транзиентного 429 Google Maven — перезапуск):**
JVM-тесты, Android Lint, gitleaks, сборка с R8 и компиляция генератора
baseline-профиля (внутри APK-job), эмулятор API 34 (медиана холодного старта
**1716 мс**; `builds=4 builds_no_apps=1 tiles_last=14 folders_last=1 pages=2
apps=18` — состав идентичен прошлым прогонам, крашей нет).

**Слияние:** `44e4cc8`; main CI 4/4 success, Scorecard ✓, gitleaks ✓; релиз
v1.0.1 переопубликован из этой сборки (APK и видео прошли побайтовую сверку);
тег `v1.0.1` → `44e4cc8`. Dependabot-PR **#74** и **#78** закрыты как
superseded.

**Инфраструктурный урок (важный):** песчаница клонирует репозиторий как
**shallow** — push отклонялся «non-fast-forward» при любой ветке, пока не был
выполнен `git fetch --unshallow origin`. Объявления ref'ов и сами коммиты
на месте, граф предок/потомок недоступен до unshallow — отсюда и внешне
«загадочные» отказы. Дополнительно: откаты `.git` в этой среде повторялись;
проверка `git log -1` перед коммитом и unshallow перед push обязательны.

**Решение владельца (2026-12-10):** «Продолжай и мержи всегда, сливай всё
сам без меня». Политика отныне: агент сливает готовые PR сам, без
подтверждения на каждый; неизменно требование «мержим только то, что
наблюдаемо зелёное по CI» и запрет публиковать ненаблюдаемое. Релиз
v1.0.1 переопубликовывается из каждого push в main автоматически — это
поведение CI, а не выбор; шаг "Сдвинуть тег" остаётся под FYI-аннотациями.

Готовность: **28,5 / 30 = 95,0 %**; код приложения не менялся — код приложения не двигался — только сборочный контур и наблюдение.

## 92. Ответы владельцу, оформление репозитория, ruleset (2026-12-10)

**F-06 простыми словами.** Это два вопроса: (1) «что попадает в резервную
копию при экспорте раскладки?» — приватные поля (скрытые приложения,
переименования, категории) попадают только по явному выбору «Полная копия»
и под биометрией/PIN; всё остальное — просто раскладка; (2) «какие
приложения лаунчер видит?» — лаунчеру нужен горстка полей (иконки,
подписи, LAUNCHER-активности всех профилей), и блок `<queries>` в
манифесте это объявляет; разрешение на всю систему ему понадобится только
для отчёта в Play Console. Публикации нет — значит, и запроса нет.
Оставляем как есть; любой ответ «публикуем/меняем» в Play Console —
переоткрывать. Готовность — **без изменений: 28,5/30 = 95,0 %**.

**F-07** — статус без изменений (храповик `SilentCatchBudgetTest` +
журнал в критичных точках; массовая замена немых `catch` отклонена —
шум в журнале при гонках dismiss; остаток осознан, бюджет зафиксирован).

**Что сделал я:**
- `CODE_OF_CONDUCT.md` (краткий, на русском);
- в README добавлен бейдж OpenSSF Scorecard.

**Что НЕ дало права токену (403 «Resource not accessible by integration») —
делает владелец в веб-интерфейсе:**
1. *Описание и топики*: Settings → General → Description + Website +
   Topics (`android, launcher, home-screen, android-launcher, anime,
   open-source`); Website = `…/releases/latest`.
2. *Ruleset на main* (минимальный, как выбрано): Settings → Rules →
   Rulesets → New branch ruleset → имя «main: только PR, без force-push»,
   target `main`, правила: «Require a pull request before merging»
   (0 одобрений) и «Block force pushes». Без bypass-исключений; для аварий
   возможен только ручным редактированием ruleset. Прямой push в main
   после включения невозможен даже для владельца — это и есть цель.

**Гигиена CI:** предупреждения «Node.js 20 is deprecated» у наших экшенов
— косметика: раннер сам переводит их на Node 24; апгрейд экшенов уже
выполнен Dependabot (checkout 7.0.1, download-artifact 8.0.2,
codeql-action 4.39.5, gitleaks 3.0.0, upload-artifact остаётся v4 —
последний мажор).

Готовность: **28,5 / 30 = 95,0 %**.

## 93. «Пропавшие иконки» (Сбер/СберПэй): разбор по коду, дефекта лаунчера не найдено (2026-12-10)

Сообщение владельца: дубликатов нет; не было пары иконок. Что проверено:

- Перечисление приложений — единственное место (`AppRepository.reloadNow`):
  `LauncherApps.getActivityList(null, profile)` по всем профилям
  пользователя; исключается только сам Doxaiz (`selfPkg`) и ключи из
  `hidden_apps` (скрытие вручную). Фильтров «по банкам» или «по имени» нет,
  десктоп и каталог питаются одним и тем же списком.
- Скрытие стандартных категорий (`hiddenStdCats`, `isStdCategoryHidden`)
  влияет только на чипы в полосе разделов; при скрытии выбранной категории
  выбор откатывается к «Все», фильтровать список по категории скрытая
  категория не может. Приложения из скрытой категории остаются в «Все».
- `setHiddenStdCatsRawForImport`: при восстановлении «Полной копии»
  приезжают `hiddenStdCats` — это тоже про чипы, не про приложения.
- Категория приложения (AppCategoryHelper «Банки» по ключевым словам
  sber/pay/…) проставляется, но нигде не используется как фильтр списка —
  только для счётчиков и чипа.
- Сохранённая раскладка: `desktop_layout_json` хранит пакеты; если плитки
  «Сбер» исчезли ТОЛЬКО с рабочего стола при наличии в «Все» — это
  раскладка, не лаунчер; проверяется экспортом/импортом или сбросом
  раскладки (после экспорта).

Решение: код не меняем (нет дефекта и нет воспроизводимости без телефона);
в `docs/maintenance/F05-DEVICE-PROTOCOL.md` добавлен раздел «Пропавшие
иконки: чек-лист владельца» (6 шагов, включая adb-однострочник
`query-activities` для сверки с системой). Ожидаемый исход по статистике
лаунчеров: (1) или (2). Готовность: **28,5/30 = 95,0 %** без изменений.

## 94. Проверка «вроде сделал»: ruleset есть, но он инертен; топики пусты (2026-12-10)

Владелец сообщил «вроде сделал» настройки GitHub после инструкции из §92.
Токеном перепроверено (только чтение):

- **Ruleset существует**: id 29222934, имя `123`, target `branch`,
  enforcement `active`, bypass-список пуст, `current_user_can_bypass: never`;
  правила: `deletion` (запрет удаления), `non_fast_forward` (блок force-push),
  `pull_request` (0 одобрений, методы merge/squash/rebase, без ревью
  код-овнера, без доп. апрува Copilot). Одобрения 0 — как просили.
  ⚠️ **conditions → ref_name.include = []** — правило не привязано ни к
  одной ветке, поэтому сейчас оно **инертно и ни на что не влияет**.
  Токен правило править не может (404 на PATCH, 403 на POST rulesets —
  пишет только владелец). Владельцу: Rulesets → `123` → "Target branches"
  → добавить `~DEFAULT_BRANCH` (или default branch), по желанию
  переименовать в «main: только PR, без force-push», Save. После этого
  прямой пуш в main станет невозможным даже для владельца.
- **Description — пусто**, **Website — пусто**, **Topics — пусто**
  (`repositoryTopics: null`, topics names `[]`): блок About на главной
  странице по-прежнему не заполнен. Владельцу: «шестерёнка» в About →
  Description + Website (`…/releases/latest`) + Topics
  `android, launcher, home-screen, android-launcher, anime, open-source`.
- Открытых PR Dependabot и неприбитых `uses:` SHA по-прежнему нет.
- Готовность НЕ повышаю: пункт "нагремел ruleset вроде, но пустой" —
  чисто правовой контур, не продукт.

Готовность: **28,5/30 = 95,0 %** без изменений. Дальше по чек-листу §92
— только руками владельца.

## 95. Консистентность README: строка сборки (2026-12-11)

При повторном аудите найдена и исправлена единственная устаревшая строка
документации вне `docs/maintenance/`: `README.md` «Сборка» указывал «AGP 8.2.2,
Gradle wrapper 8.7» после перехода проекта на AGP 9.5.3 / Gradle 9.9.3.
Исторические упоминания AGP 8.2.2/Gradle 8.7 в `AUDIT.md` сознательно
сохранены — это журнал решений, а не текущее состояние. Прочие совпадения
по шаблонам (toolchain, SDK 34, v1.0.x, targetSdk) проверены, расхождений
не найдено. Готовность: **28,5/30 = 95,0 %** без изменений.

## 96. Main после merge #90: Lint красный — флуктуация Maven Central, rerun зелёный (2026-12-11)

После merge `a7f9c72` (PR #90, docs-only) запуск `Android CI` на main
закончился красным ровно на `Android Lint`. Причина — НЕ продукт: раннер
не смог скачать `org.apache.groovy:groovy:4.0.29`
(`Could not get resource 'https://repo.maven.apache.org/maven2/...'`),
т.е. апстрим-флуктуация Maven Central при резолве зависимостей lint.
`re-run failed jobs` прошёл полностью зелёным
(JVM-тесты / Сборка debug-APK / Android Lint / Эмулятор API 34 — все success).
Код, зависимости и Lint-конфигурацию не меняли. Все повторные запуски и
прод-теги (v1.0.1 → `a7f9c72`) подтверждены релизным заданием: APK и оба
видео перезалиты побайтово.

Вывод: единичный красный Lint на флуктуации апстрима — не сигнал дефекта;
при повторении следует смотреть в первую очередь на сеть раннера/Maven,
а не на код. Готовность: **28,5/30 = 95,0 %** без изменений.

## 97. OWNER-CHECKLIST: сводный чек-лист «только владелец» (2026-12-11)

После §94 перепроверка через токен: ruleset `123` по-прежнему `include: []`
(инертен), About пусты, `has_wiki`/`has_projects` включены,
`delete_branch_on_merge` выключен. Чтобы не искать по §92/§94, создан
единый документ `docs/maintenance/OWNER-CHECKLIST.md` — 3 клика и мелочи
«по желанию», ничего нового по существу. Готовность: **28,5/30 = 95,0 %**.

## 98. gradle-retry: две красные сборки main подряд — апстрим Maven Central (2026-12-11)

Вторая за сутки красная сборка `Android CI` (оба раза — `Сборка debug-APK`
или `Android Lint`, всегда один и тот же узел: резолв
`org.apache.groovy:groovy:4.0.29` для `com.android.tools.lint:lint-gradle`,
`repo.maven.apache.org … Could not get resource`). Детерминированного
дефекта в коде нет: красный был повторен rerun'ом зелёным в обоих случаях
и в обоих случаях PR до этого прошёл lint на том же содержании.

Что изменено (не приложение):

- Новый скрипт `.github/scripts/gradle-retry.sh`: до 3 попыток `./gradlew`
  с паузой 15 с, ретрай только при совпадении диагностики апстрима
  (`Could not get/resolve/GET/resource`, `repo.maven.apache.org`,
  таймауты/EOF/5xx/429). Детерминированная ошибка компиляции/логики падает
  ровно один раз и остаётся красной — ретрай не маскирует дефект.
- Все пять мест вызова Gradle в `ci.yml` заменены на вызов обёртки
  (`gradle-test.log`, `gradle-lint.log`, `gradle-build.log`,
  `gradle-release.log`, `gradle-baselineprofile.log`).
- `actions/setup-java` и остальные экшны не трогаются (уже прибиты к SHA).

Готовность: **28,5/30 = 95,0 %**. Надёжность контура чуть выше: красный
main больше не возникает «по погоде» Maven Central, а только по существу.

## 99. Ruleset на main привязан — минимальный вариант готов (2026-12-11)

Владелец выполнил привязку ruleset `123` к default branch. Токеном
подтверждено: имя `main: только PR, без force-push`, `include:
[\"~DEFAULT_BRANCH\"]`, `enforcement: active`, `bypass: never`, правила:
`deletion` + `non_fast_forward` + `pull_request` (0 одобрений, merge/squash/
rebase, без код-овнера/без лишних аппрувов). Прямой пуш и force-push в main
теперь невозможны даже владельцу — мердж только через PR, как и договаривались.

Готовность контура повышается: пункт «ruleset инертен» из §94/§97 закрыт.
Остаётся в About (Description/Website/Topics), wiki/projects и device F-05.
Готовность: **28,5/30 = 95,0 %** (без изменений числа — это настройки,
не продукт).

## 100. Внешний вид шторки: вкладки «Уведомления/Управление» и чипы фильтров (2026-12-11)

Запрос владельца: «исправь внешний вид меню уведомлений и само меню выбора
по типу». В правку попало только оформление, поведение не трогали
(`QuickShadeHelper.java`, без `showShadeOverflowMenu`/логики свайпа):

- Нижний переключатель вкладок «Уведомления / Управление»: иконка + текст,
  активная вкладка — заливка акцентом темы (`TILE_ACTIVE_BLUE`) с белыми
  глифом/подписью, неактивная — прозрачная. Раньше активная заливалась
  `SHADE_TILE_OFF` — почти тем же цветом, что фон полосы, вкладка сливалась
  с фоном (в графитовых палитрах читалась плохо).
- Чипы фильтров уведомлений («Все N / Коды N / Сообщения N / приложение N»):
  активный чип теперь несёт галочку `check` как вторичный признак состояния
  и заливается акцентом; неактивный — мягкая заливка `SHADE_FIELD`
  с волосяным контуром `DIVIDER`. Контраст активной заливки с белым тестом
  прежние тесты проверяют; OnePlus-AA порядке.
- Тесты контраста (ContrastTest) не затронуты: цвета активных чипов
  не менялись, менялась только вторичная иконка-признак.

Готовность: **28,5/30 = 95,0 %**.

## 101. RELEASE_NOTES.md: честная пометка «тихое обновление поверх 1.0.1» (2026-12-11)

CI пересобирает и перезаливает APK v1.0.1 на каждый push в main, поэтому в
нынешнюю сборку уже вошли изменения #93 (gradle-retry; внутреннее CI) и
#95 (оформление вкладок/чипов шторки; заметный, но визуальный). RELEASE_NOTES.md
эти факты не отражал — добавлена датированная вставка «Тихое обновление поверх
1.0.1 (2026-11-16)» с прямым указанием, что versionCode остаётся 2 и подписи
это не меняет. Версионные релизы и тег не переименовываем: перенумеровать APK
на `v1.0.2` — решение владельца (требует новой versionName/versionCode и
отдельного тега), а не тихого мерджа. Готовность: **28,5/30 = 95,0 %**.

## 102. Cyber-стиль: кислотный неон против «почти как графит» (2026-12-12)

Владелец: стили «практически одинаковы». Разбор: «Графит» (стальной
сланец, акцент 0xFF91BCEB) и «Киберпанк» (чернильный индиго 0xFF0B0B18,
акцент 0xFFB9A0FF) действительно холодные и близкие по тону. Остальные
два («Порцелан» — тёплый фарфор; «Сакура» — ночная слива) различимы.

Решение — перетонировать **только «Киберпанк»** (стеклянные/токен-поля
1–1, другие стили не трогаем):

- Плитки: `TILE_ACTIVE_BLUE` `4D3C86 → 5B21B6` (ультрафиолет), вторичная
  активная плитка `3F6529 → 1F6A45` (изумрудно-неон).
- Акценты: `ACCENT_BLUE` `B9A0FF → 56E1FF` (кислотный циан),
  `ACCENT_GREEN` `B7DB61 → A4FF4D` (лайм), `ACCENT_SOFT_BG` согласован.
- Второстепенные: `SWITCH_ON` `6651A3 → 5B21B6`, `ORNAMENT_COLOR`
  циан, `ORNAMENT_ACCENT`/`GOLD_ACCENT` лайм, `CARD_BORDER_LIVE`,
  `DIVIDER`, `DRAWER_SEARCH_BG` сдвинуты к индиго-циановый.
- Поверхности на 1–4 пункта плотнее (визуально «тёмнее и холоднее», без
  потери читаемости: worst-case у текстов ≥ 8,87:1, у остальных > 10:1 —
  замерено локально тем же методом, что у ContrastTest).

Контраст-минимум Порцелан/Сакура/Графит не нарушен — стили те же. Портер
Prefs.STYLE_CYBER_ANIME задокументирован как «индиго и кислотный неон».
Проверка на устройстве: «Настройки → Внешний вид → Киберпанк». Готовность:
**28,5/30 = 95,0 %**.

## 103. Кнопки шапки шторки: до a11y-минимума (2026-12-12)

Статический a11y-проход шторки после редизайна #100: иконки шапки были
`dp(34)` — меньше минимальных 44 dp для сенсорной цели (особенно больно
на крайних кнопках «▶→» у выреза в экране). Теперь кнопки шапки 44 dp,
глиф 20 dp; кнопка «Отправить» быстрого ответа 40 dp. Всё остальное не
трогаем — смысла увеличивать без скриншота с реального экрана нет.
Готовность: **28,5/30 = 95,0 %**.

## 104. Честная пометка о видео: «реконструкция» ≠ текущий внешний вид (2026-12-12)

Демонстрационный ролик и обзор-видео — реконструкция по коду релизного
цикла; в APK уже вошли визуальные изменения (#95–#98: вкладки шторки,
чипы, Киберпанк-неон, 44 dp). Добавлены явные пометки в
`RELEASE_NOTES.md` и `README.md`, чтобы зритель не ждал совпадения кадр-в-
кадр. Само видео не перезаписывалось: пересъёмка требует устройства/
эмулятора с рендером, который здесь недоступен, — открывать вопрос нечем.
Готовность: **28,5/30 = 95,0 %**.

## 105. upload-artifact v4 → v7.0.2: последний источник «Node.js 20 is deprecated» закрыт (2026-12-12)

Из аннотаций CI: единственное предупреждение раннера — actions/upload-artifact@v4
(ea165f8d…) переведён раннером на Node 24 принудительно. Пины проверены по
всем используются экшеном: checkout v7.0.1 (node24), setup-java v5.7.0 (node24),
download-artifact v8.0.2 (node24), android-emulator-runner v2.38.0 (node24),
gitleaks-action v3.0.0 (node24), codeql-action v4.39.5 (composite), Scorecard
v2.6.0 — **всё node24, upload-artifact был единственным узлом на Node 20**.

Решение: все 5 вызовов заменены на actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9
(v7.0.2, runtime node24), контракт (name/path/if-no-files-found) совместим,
«пустые» артефакты не появятся — те же пути. После мерджа в main аннотации CI
должны исчезнуть. Прецедент: Dependabot keeps bumping actions; этот переход
был отложен осознанно (§92) на момент, когда deprecation стало аннотацией.

Готовность: **28,5/30 = 95,0 %**.

## 106. RELEASE_NOTES «тихое обновление»: добавлены Киберпанк-неон и a11y 44 dp (2026-12-12)

Пометка «Тихое обновление поверх 1.0.1» в перечислении видимых изменений
отставала от фактического APK: исправлений #102 (Киберпанк) и #103
(сенсорные цели 44 dp) в ней не было. Список дополнен; автоперепубликация
APK в `v1.0.1` остаётся прежней. Готовность: **28,5/30 = 95,0 %**.

## 107. OWNER-CHECKLIST: приведён в актуальное состояние (2026-12-12)

Файл `OWNER-CHECKLIST.md` отставал от факта: блок About уже заполнен
(Description+Website; topics осознанно пусты по решению владельца), а
строка «main = тег = релиз = f256cba (PR #91)» заменена на актуальные
`1789463` (PR #101). Wiki/Projects/delete_branch_on_merge остаются
необязательными пунктами владельца. Готовность: **28,5/30 = 95,0 %**.

## 108. setup-java v5.7.0 → v6.3.0: одна отстающая привязка (2026-12-12)

Ревизия последних релизов всех попыпиненных действий: checkout v7.0.1,
upload-artifact v7.0.2, download-artifact v8.0.2, android-emulator-runner
v2.38.0, gitleaks-action v3.0.0, scorecard v2.6.0 — актуальны; codeql-action
соответствует публикации codeql-bundle-v2.27.6. **setup-java был единственным
отстающим** — стоял на v5.7.0 (b6effb05), тогда как опубликован v6.3.0
(d1374f8a, node24, runtime в action.yml — node24). Переведены все 5
использований. В v6 нет breaking-изменений для temurin/17/cache:gradle;
остальное — внутренние изменения: миграция API метаданных Zulu (zulu не
используем) и ESM-перенос. Готовность: **28,5/30 = 95,0 %**.

Примечание (тот же коммит): первый прогон эмулятора на PR #103 упал
(self-check экранов не оставил отчёт за 40 с ×2, каталог не открылся за 4
попытки, «нестабильность эмулятора, не провал сборки» — тот же класс, что и
в §96/§98); `rerun --failed` зелёный (~7,5 мин), все jobs успешны.

## 109. bug_report.yml: плейсхолдер версии 1.0.0 → 1.0.1 (2026-12-12)

В шаблоне отчёта об ошибке в поле «Версия Doxaiz» плейсхолдер подсказывал
устаревшую `1.0.0`; актуальная — `1.0.1`. Остальные упоминания `1.0.0` в
документации относятся к истории релиза и оставлены сознательно. Все
относительные ссылки во всех 12 markdown-файлах проверены — битых нет.
Готовность: **28,5/30 = 95,0 %**.

## 110. Тестовая серия: v1.0.2 / versionCode 3, пре-релиз, рестарт версий на финале (2026-12-12)

Владелец на вопрос о следующем релизе ответил: «Делай новый потом на
финале удалим все и начнем серию заново». Выполнено как **тестовая серия**:

- `versionCode 2 → 3`, `versionName 1.0.1 → 1.0.2`
  (`app/build.gradle`, `ci.yml` `RELEASE_VERSION*`, `RELEASE_NOTES.md`);
- `RELEASE_NOTES.md`: новая шапка «Doxaiz 1.0.2 — тестовая серия
  (pre-release)» с коротким чек-листом F-05; прежнее содержимое 1.0.1
  сохранено ниже как (предыдущая, постоянный тег);
- README: текущий тестовый релиз — `v1.0.2` (ссылка на тег);
  `releases/latest` продолжает вести на стабильную 1.0.1 — About
  не трогаем, у пользователя «latest» остаётся прежней ссылкой;
- после публикации выпуск помечается **pre-release** (`gh release edit
  --prerelease`); все последующие push в main обновляют `v1.0.2` на месте
  (поведение CI не менялось: APK + apk-sha256.txt + оба видео из docs/;
  заметки пользователя — F-05-чеклист в шапке);
- на финале владелец удаляет тестовые релизы и теги и начинает серию
  заново — код и документы переживут рестарт; подписано debug-ключом CI.

Пользовательское поведение не менялось. Готовность: **28,5/30 = 95,0 %**.

## 111. OWNER-CHECKLIST: состояние — v1.0.2 тестовая серия (2026-12-13)

Строка «main = тег = релиз = 1789463 (PR #101)» в OWNER-CHECKLIST снова
устарела: после публикации v1.0.2 (тестовая серия, pre-release; §110)
активным является тег `v1.0.2` → `40afd82`, а `releases/latest` ведёт на
стабильную 1.0.1. Обновлено; поведение не затронуто. Отдельно зафиксировано:
рабочее дерево локального клона откатывалось до базового коммита ветки
(индекс = HEAD 95f38b8) — содержимое файла проверено побайтово равным
`origin/main` до сброса, `git reset --hard origin/main` чисто вернуло Index
в синхрон; коммитов на устаревшей базе не создавалось.
Готовность: **28,5/30 = 95,0 %**.

## 112. Глубокая проверка репозитория (2026-12-13): рассинхрон по форкам, PVR

Полный проход проверок после публикации v1.0.2 (тестовая серия):

* рабочее дерево побайтово равно `origin/main` (0 расхождений); `git fsck
  --full` чист; локальный клон периодически откатывается к базовой точке
  ветки (известное явление) — объекты перезапрашиваются с origin;
* релизы `v1.0.1` и `v1.0.2`: sha256 обоих роликов **совпадают** с
  `docs/*.mp4` (81a0f3b5… и c93c3b4f…); APK 1.0.1/1.0.2 одного размера
  1 810 478 б, перекрёстно подтверждено аннотациями CI (релизный APK ==
  собранный); `apk-sha256.txt` на месте;
* main зелёный: Android CI + gitleaks + Scorecard ×4 push-комплекта подряд;
  ruleset «main: только PR, без force-push» — active; Scorecard-аннотации
  пусты;
* AUDIT.md: 111 секций, дубликатов номеров нет; PR-шаблон согласован с CI
  (`lintDebug`); якоря issue-шаблонов валидны; SECURITY.md соответствует
  фактам кода (0 INTERNET, одна рантайм-зависимость);
* **found:** в OWNER-CHECKLIST форки указаны как «не форков (fork:false)»,
  а по API `allow_forking: true`, `forks_count: 0` — строка приведена в
  соответствие с фактом;
* **found:** Private Vulnerability Reporting выключена
  (`enabled: false`); проба включения токеном → **403 (Resource not
  accessible by integration)**, как и code-/secret-scanning alerts.
  Оставлено владельцу (один клик); SECURITY.md теперь честно об этом
  говорит.

Готовность: **28,5/30 = 95,0 %** без изменений.

## 113. docs/README.md: заметки — v1.0.2 тестовая серия; описание OWNER-CHECKLIST (2026-12-13)

Индекс документации отставал: заметки назывались «текущий релиз v1.0.1»
после публикации тестовой серии v1.0.2 (pre-release, §110) — обновлено;
описание `OWNER-CHECKLIST.md` приведено к фактическому содержимому
(ruleset, About, Wiki/Projects, Private Vulnerability Reporting, форки).
Релизные ассеты и CI не затронуты. Готовность: **28,5/30 = 95,0 %**.

## 114. Gradle wrapper 9.9.3 → 9.9.4: официальный SHA (запрос Dependabot #110) (2026-12-20)

Dependabot открыл #110 «gradle-wrapper 9.9.3 → 9.9.4» (`gradle-wrapper.properties`
+ скрипты запуска). CI на нём был красным по причине, от которой мы и
оставили константы в `tests/WrapperPinningTest.java`: тест перестал быть
храповиком на версию, если бы он «просто» сравнивал 64-hex без контроля
официального значения. В дополнение:

* `distributionSha256Sum` = `b2e9488498a2495d12f499d55c9a16fc48b1961ef051d384e13276e333de9f9b`
  — **сверена с GitHub release asset digest `gradle-distributions` v9.9.4
  (`gradle-9.9.4-bin.zip`)** через API, то есть с тем же источником, из
  которого Gradle публикует хэши; решение принято осознанно (как требует
  сам тест);
* `GRADLE_VERSION` и константа `DIST_SHA_OFFICIAL` обновлены
  (`gradle-9.9.3` → `gradle-9.9.4`);
* wrapper JAR НЕ менялся: Dependabot не менял его в PR #110, то есть
  официальная обёртка для 9.9.4 совпадает с закреплённой `621008af…cdaf8`
  (если CI покажет иное, тест скажет громко — тогда константа правится
  отдельно с новым jar);
* `gradlew`/`gradlew.bat` в репозитории приведены к официальному состоянию
  Gradle 9.9.4 (новый шаблон запуска через `-jar`, SPDX-заголовок);
* PR #110 закрыт (superseded) с комментарием-ссылкой на этот PR.

Готовность: **28,5/30 = 95,0 %**.

## 115. org.json (test) 20240303 → 20260814: supersedes Dependabot #111 (2026-12-20)

Dependabot открыл #111; CI красный по `DependencyBudgetTest` — храповик
зависимостей запекшийся на конкретную версию (`testImplementation
'org.json:json:20240303'`), как и wrapper-храповик (§114). Версия org.json
— тестовой библиотека, не рантайм: обновление банального порядка
("20240303 → 20260814"), разрывов API не заявлено, пакеты повторяются.
`DependencyBudgetTest` обновлён на новую запекшуюся строку; `app/build.gradle`;
SECURITY.md приведён в соответствие. PR #111 закрыт (superseded) со ссылкой.

Готовность: **28,5/30 = 95,0 %**.

## 116. Уборка веток по явному запросу владельца + релиз v1.0.2 = main (2026-12-20)

Владелец: «залей все ветки в майн и убери их». Выполнено осознанно:

* Dependabot #109 (upload-sarif 4.39.5→4.39.6) вливался через merge PR
  после зелёного CI (слияние выполнено GitHub-side, без переписывания
  веток);
* Dependabot #110 (gradle-wrapper 9.9.4) перенесён через session-PR #112
  со сверкой официального SHA-256 по GitHub release asset digest и
  обновлением WrapperPinningTest (§114) — #110 закрыт как superseded;
* Dependabot #111 (org.json 20240303→20260814) аналогично перенесён
  через session-PR #113 (§115) — #111 закрыт как superseded;
* удалено **30** устаревших веток: 22 `arena/*` (PR #33–#54, #105–#108)
  и 8 `dependabot/*` (их PR были смержены, либо заменены superseded)
  — содержательная потеря нулевая, все изменения в main;
* ветка `dependabot/gradle/gradle-wrapper-9.9.4` уже не существовала
  (Dependabot удалил сам при закрытии #110) — при уборке получила 422;
* ветка `dependabot/gradle/androidx.test.uiautomator-uiautomator-2.4.1`
  (PR #79, закрыт ранее без слияния) удалена по явной просьбе
  владельца; содержимое — тривиальный bump `2.3.0→2.4.1` для
  baselineprofile, решение не «повторный Default», а сознательная
  чистка после закрытого PR; история остаётся в самом #79;
* остались: `main` и ветка сессии `arena/b446225b-doxaiz-android-launcher`
  (все её коммиты влиты; удалите при финале серии, если пожелаете);
* main = тег `v1.0.2` = релиз = `1bf96f5`; APK перезалит CI и совпадает
  с собранным; видео совпадают с docs/; `isPrerelease: true` сохранён,
  `releases/latest` → стабильная 1.0.1.

Готовность: **28,5/30 = 95,0 %**.

## 117. README облегчён; публичные детали подписи урезаны (2026-12-25)

Владелец прислал скриншот раздела «Готовность» с вопросом «зачем ты
в открытом доступе пишешь про ключ». Раздел переписан, публичные детали
урезаны.

Что было публично: имена секретов релизной подписи, примеры команд
генерации ключей и алиасы ключей, краткое описание процесса в
PLAY-INTERNAL.md. Что никогда не публиковалось: ключей,
паролей и любых длинных base64-блоков в дереве нет (SecretsFreeTreeTest
проверяет это в CI; свежий осмотр — тоже).

Изменено:
* README.md переписан кратко и минималистично (таблица готовности →
  короткие пункты; секция про ключевые команды подписи — убрана; ссылается
  на приватную настройку владельца);
* PLAY-INTERNAL.md: команды и алиасы убраны; остались план внутреннего
  теста, анализ Data safety и приватность записи;
* SECURITY.md, RELEASE_NOTES.md, CONTRIBUTING.md, OWNER-CHECKLIST.md,
  README: имена секретов заменены на «секреты релизной подписи
  (приватно)»;
* ci.yml: комментарий без имён секретов (функциональные ссылки в коде
  остаются — без них процедура не работает; сборка и публикация не меняются);
* SigningStepContractTest, блок «документация», перестроен под новую
  политику: доки обязаны упоминать само существование постоянной подписи
  и одновременно не раскрывать команды генерации, имена файлов ключей и
  алиасы (старый вариант ОБЯЗЫВАЛ публиковать имя секрета — противоречил
  решению владельца);
* журнальные записи AUDIT также урезаны до обобщённых формулировок
  (числа, решения и датировки сохранены; только имена секретов и алиасы
  убраны).

Замечание без лечения: авторская почта присутствует в метаданных коммитов
(`git commit --author` от GitHub) — убрать можно только переписыванием
истории main, что запрещено ruleset'ом и не делается без прямого решения.

Готовность: **28,5/30 = 95,0 %**.

## 118. org.json (test) 20260814 → 20261213: перенос Dependabot #116 (2026-12-25)

Dependabot #116 предлагал `org.json:json` 20260814 → 20261213; в авто-PR
падали JVM-тесты, потому что DependencyBudgetTest держит закреплённую
версию в явной строке (это дизайн теста: версии не плавают). Зависимость —
`testImplementation`, в APK не попадает; релизные заметки 20261213:
«Technical fixes, mostly AI-driven», разрывов API не заявлено.

По политике сессии (зависимость переносится вручную с осознанным обновлением
бюджета) Dependabot #116 закрыт как вытесненный этим PR.

Изменено:
* app/build.gradle: `testImplementation 'org.json:json:20261213'`;
* tests/DependencyBudgetTest.java: закреплённая строка и упоминание
  в javadoc обновлены на 20261213;
* SECURITY.md («в тестах — org.json:…»): версия обновлена;
* функциональность приложения и рантайм-граф зависимостей не менялись.

Готовность: **28,5/30 = 95,0 %** (не изменена).

## 119. Состояние серии v1.0.2 после уборки подписи и зависимостей (2026-12-25)

Зафиксировано, чтобы следующий шаг не выяснял состояние окружения заново:

* в main слиты #117 (README — кратко и минималистично, §117), #118
  (опечатки, раздел «Требования»), #119 (AUDIT: исторические записи
  обобщены), #120 (org.json test 20260814 → 20261213 + DependencyBudgetTest,
  §118) и Dependabot #115 (codeql-action/upload-sarif 4.39.6 → 4.39.7,
  GHSA-r4rr-x8p7-qv2x; зелёный после перезапуска — сетевой сбой Maven
  Central на раннере, не дефект);
* #116 (org.json) закрыт как superseded: Dependabot не может обновить
  закреплённую строку DependencyBudgetTest, перенесено вручную;
* main = be15fdd; тег `v1.0.2` CI перенаправил на месте (APK и
  apk-sha256.txt перезалиты в релизе; видео остались прежними,
  `isPrerelease: true` сохранён); `releases/latest` → стабильная v1.0.1;
  v1.0.1 не трогалась;
* main CI success (Lint, JVM, эмулятор, сборка APK, gitleaks),
  Scorecard success;
* открыты нет: PR — 0, issues — 0, Dependabot PR — 0;
* ветки: `main` и сессионная `arena/454b98a-doxaiz-android-launcher`
  (коммиты влиты; удалить при финале серии — по слову владельца);
* публичность деталей подписи: имена секретов, команды и файлы ключей
  в prose-документации отсутствуют; функциональные ссылки в ci.yml
  (шаг подписи) и env-имена build.sh — обязательные для механизма;
* готовность: **28,5/30 = 95,0 %** без изменений; открытые входы
  прежние: F-05 (телесигнал владельца), Play Console, финальное слово
  по тестовой серии.

## 120. После смержа #119–#121: main = тег v1.0.2 = c39212e (2026-12-26)

Дописываю за §119, чтобы журнал не «застрял» в be15fdd:

* #121 (журнал §119) слит в main; main CI success
  (Lint, JVM, эмулятор, сборка APK, gitleaks), Scorecard success;
  единственное падение за серию — Android Lint на апстрим-«Could not
  resolve org.apache.groovy:groovy:4.0.29» (Maven Central, не всё
  скачивается с раннера); после перезапуска job зелёный; это третий
  случай того же транзиента (раньше — Dependabot #115), а не дефект
  проекта;
* тег `v1.0.2` CI перенаправил на месте на c39212e; APK и
  apk-sha256.txt в релизе снова перезалиты; видео прежние;
  `isPrerelease: true` сохранён; `releases/latest` → v1.0.1;
* по правде: §118 и §119 записаны со значениями «текущий main» того
  момента; расхождения только в идентификаторе коммита — это свойство
  политики «релиз обновляется на месте», не противоречие;
* открытых PR / issues / Dependabot PR нет; веток две: `main` и
  сессионная `arena/454bc98a-doxaiz-android-launcher` (удалить при
  финале серии — по слову владельца);
* готовность: **28,5/30 = 95,0 %** без изменений.

## 121. Памятка владельца: репозиторий mjmirza/app-store-compliance (2026-12-26)

По просьбе владельца ("смотри это … запомни на всякий в будующем может
помочь") зафиксировано для будущих сессий; ничего оттуда в проект
не вносится и не устанавливается без прямого слова владельца.

* Repo: https://github.com/mjmirza/app-store-compliance
  (дата просмотра — этот коммит; активен, ~12k звёзд, последний push —
  2026-12-26; язык Shell);
* что это: открытый playbook по причинам отклонения приложений в App
  Store и Google Play; 128 типовых отклонений; проверки Data safety;
  ~122 отслеживаемых дедлайна (EU AI Act, DSA, COPPA и др.);
  чек-лист предподачной проверки (PRE-SUBMISSION-CHECKLIST.md),
  GOOGLE-PLAY.md (карта Rejection Map Google Play), ACCESSIBILITY.md
  (важно: Doxaiz — AccessibilityService, злоупотребление accessibility
  APIs — триггер enforcement), данные rejection-patterns.json /
  regulatory-deadlines.json;
* лицензия: **OpenRoots Agent License 2.3 (ORA-2.3, LicenseRef-...)** —
  нестандартная «агентская» лицензия, не OSI-совместимая; читать как
  справочник допустимо, переносить текст/правила в проект — только с
  явного решения владельца;
* самое ценное для нас (когда владелец решит про Play Console /
  постоянную 1.x): GOOGLE-PLAY.md (Data Safety mismatch — причина №1
  отклонений; ladder Rejection → Suspension → Account termination),
  PRE-SUBMISSION-CHECKLIST.md (~100 проверок; приватность — два пункта,
  которые нельзя отметить N/A), ACCESSIBILITY.md (наше место как
  accessibility-службы); F-06-анализ у нас есть отдельно
  ([F06-ANALYSIS.md]);
* что НЕ делалось: не клонировался, не устанавливался guard/skill/hook
  в инструментарий, код оттуда в проект не переносился; проверки CI /
  релиз не затронуты;
* решение о применении — только владелец (при «финале» тестовой серии
  и/или перед первой подачей в Play Console);
* готовность: **28,5/30 = 95,0 %** без изменений.

## 122. Разовый прогон app-store-compliance (guard) на текущем коде (2026-12-26)

Владелец указал репозиторий mjmirza/app-store-compliance (§121). Прогнали
его guard разово в режиме чтения (без установки hook/skill):

`bash agent-os/hooks/app-store-compliance-guard.sh /path/to/Doxaiz`

Результат (rule pack v2.6.2; выходной код 2 = «BLOCKED. 2 critical»),
сверено вручную, а не принято на веру:

| Finding | Вердикт | Почему |
|---|---|---|
| [CRITICAL] AccessibilityService present (manifest) | риск для Play, не дефект кода | служба используется только для функций лаунчера; при подаче в Play Console нужна декларация «genuine accessibility, no data harvesting»; код менять нечего |
| [CRITICAL] targetSdk 34 < 36 (floor для новых приложений и обновлений с 31.08.2026) | **реально**, владелец должен знать | текущий targetSdk/compileSdk = 34; поднять до 36 — осознанное изменение сборки и CI-эмулятора (API 34), делается по слову владельца, не сейчас |
| [HIGH] R8 minify не включён | ложное срабатывание | release buildType содержит `minifyEnabled` / `shrinkResources` (кондиционально через `-PnoMinify`); guard не распарсил условие |
| [HIGH] Нет privacy policy | **реально и закрыто черновиком** | новой `docs/PRIVACY.md` — факты о проекте (нет INTERNET, нет сторонних SDK, служба только для функций лаунчера, копии по команде пользователя); владельцу остаётся проверить и разместить (URL в Play Console и в листинге) |
| [HIGH] SharedPreferences = чувствительные креды (указано .github/workflows/ci.yml:257) | ложное срабатывание | в коде приложения нет ошибок: `ci.yml:257` — env релизного шага с secrets.* (GitHub Actions, не SharedPreferences); приложение хранит только раскладку/настройки/кэш; PIN отсутствует — скрытые приложения защищает системный BiometricPrompt/KeyguardManager |
| [HIGH] QUERY_ALL_PACKAGES без permitted use case | известно, решение принято (вариант A, §73/F06-ANALYSIS) | лаунчеру видна сетка; при подаче — декларация Play Console («launcher/task manager»); код менять нечего |
| [HIGH] Runtime permission без валидации (NetworkQualityHelper.java:711) | ложное срабатывание | указанная строка — как раз вызов `checkSelfPermission(CHANGE_NETWORK_STATE)` с кэшем результата и обработкой отказа за сеанс |
| [MEDIUM] Правило 12 тестеров / 14 дней | процесс Play Console, не код | замечание для владельца при первой подаче |

Кроме того (дедлайны в отчёте guard'а, релевантные нам):
* Android developer verification (global rollout) — 2027-01-01; критично
  для раздачи APK вне Play (наш GitHub-релиз) — календарный пункт для
  владельца, кода это не касается;
* Play Console trader status (EEA/UK) — 2027-02-01; технические требования
  качества (memory/bitmap/DEX) — 2027-02-15; оба — только при первой
  подаче в Play Console.

Выводы:
* единственное реальное «кодовое» замечание — targetSdk 34 → нужна
  осознанная работа по слову владельца (подъём compile/targetSdk,
  проверка edge-to-edge/behavior changes API 35–36, CI-эмулятор API 34,
  сборка и эмуляция заново);
* остальное — процесс подачи (декларации Play Console) или ложные
  срабатывания; поведение приложения не менялось;
* guard НЕ устанавливался в инструментарий (hook/skill), зависимости
  не трогались, кода проекта прогон не писал (только tmp-артефакты
  вне дерева);
* готовность: **28,5/30 = 95,0 %** без изменений.

## 123. targetSdk 34 → 36 по «продолжай» владельца (2026-12-26)

Контекст: §122 (разбор app-store-compliance guard) отметил, что targetSdk
34 ниже пола Play (≥36 для новых приложений и обновлений с 31.08.2026).
Владелец ответил «продолжай» — подняли. Коммиты efcc287, 580e0ae, c831f0a;
PR #125 слит в main = 8fa7f9b; тег `v1.0.2` перенаправлен на месте,
APK перезалит CI (release с R8 внутри пайплайна), `isPrerelease` сохранён.

Что поднято: `compileSdk`/`targetSdk` 34 → 36 в `:app` и `:baselineprofile`;
`minSdk` (26/28), `versionCode`/`versionName`, подписи — без изменений.

Что выявила CI (первый прогон):
* Android Lint, 2 ошибки `GestureBackNavigation` (targetSdk 36 ⇒ predictive
  back обязателен, onBackPressed не вызывается). Исправление:
  SafeModeActivity регистрировал NO-OP OnBackInvokedCallback на API 33+
  (латентный баг жил раньше: `enableOnBackInvokedCallback="true"` стоит
  на `<application>`, а колбэков нигде не было — жест «Назад» на аварийном
  экране закрывал его «в никуда»); MainActivity уже был закрыт (dispatcher
  + отписка; путь для 26–32 помечен @SuppressLint). AndroidX не подключали:
  в проекте ноль сторонних зависимостей по дизайну;
* JVM SilentCatchBudgetTest: первый вариант фикса добавил в онДестрой
  «немой» catch (бюджет SafeModeActivity — 2) → переписано на
  Diagnostics.record, бюджет сохранён;
* после фиксов зелёные: Lint ("ошибки валят"), JVM-тесты, эмулятор API 34
  (установка, HOME, стол, аварийный возврат), assembleRelease (R8) в
  публикационной задаче, gitleaks;

не проверено и не проверить этим пайпом: поведение на самой платформе
API 35/36 — принудительный edge-to-edge (с targetSdk 35), игнорирование
фиксированной ориентации на больших экранах (Android 16), predictive back
(уже покрыт). CI гоняет эмулятор API 34 — ставится целеуказанный APK,
но поведенческие изменения платформы не ловятся. Рекомендовано:
проверка на реальном устройстве владельца (или эмуляторе API 36) до
публичной раздачи API-36 сборки; F-05 частично покрывает.

Также в этом прогоне:
* Pages API → 403 (integration не имеет прав включать Pages). Политику
  легко разместить владельцем: Settings → Pages → Deploy from branch →
  `main` + `/docs` → `docs/PRIVACY.md` будет доступна как
  `https://doxaiz.github.io/Doxaiz-android-launcher-/PRIVACY.html`;
  временно можно использовать raw-URL файла как privacy URL в Play Console.

Готовность: **28,5/30 = 95,0 %** без изменений.

## 124. Эмулятор API 34 → 36: проверяем целевой APK на его платформе (2026-12-26)

Продолжение #125/#126: целеуказанный APK (targetSdk 36) ставился на API 34,
платформенные поведения Android 16 (принудительный edge-to-edge,
predictive back и пр.) не проверялись. PR #127 слит в main = a87c016;
тег `v1.0.2` перенаправлен на месте; APK перезалит;
`isPrerelease: true` сохранён; `releases/latest` → v1.0.1;
v1.0.1 не трогалась.

Прогон main после #127: задание «Эмулятор — рабочий стол и каталог»
упало с известной нестабильностью «каталог не открылся за 4 попытки /
жест не сработал» (свайп вверх, UI-автомейшен); аннотации
подтверждают: приложение стартует, Doxaiz выбран системным HOME,
com.doxaiz.launcher в переднем плане, рабочий стол медиана 3287 мс.
Это та же нестабильность, что и на API 34 (см. §71), не регрессия;
перезапуск job — зелёный (main-ci-rerun=0).

Что закрылось на дымовом уровне: установка, HOME, стол, каталог,
аварийный возврат — на самой платформе API 36. Что по-прежнему
не проверено: реальные устройства, большие экраны (Android 16
игнорирует фиксированную ориентацию при sw ≥ 600 dp — у нас
портретная ориентация), нав-жесты, батарея/прошивки владельца.
Нужны F-05 / реальное устройство до широкой раздачи.

Изменено: обе задачи эмулятора (стола/каталог и аварийный возврат)
на `api-level: 36`; упоминания API 34 приведены в соответствие
(README, RELEASE_NOTES, docs/README, F05-DEVICE-PROTOCOL, комментарий
baselineprofile); RELEASE_NOTES «Проверка» теперь ссылается API 36.

Готовность: **28,5/30 = 95,0 %** без изменений.

## 125. Автономный проход после «сделай всё нужное» владельца (2026-12-26)

Владелец: «продолжай сделай всё что решаешь нужным не спрашивай меня».
Что сделано БЕЗ касания кода приложения и без решений сверх мандата:

* PR #129 слит (main = babb928): README и RELEASE_NOTES больше не
  содержат отживших «targetSdk 34» и «изменений поведения нет» для
  серии; записаны targetSdk 36, predictive back и проверка на эмуляторе
  API 36; исторические ограничения 1.0.1 аннотированы;
* accident: правка README/RELEASE_NOTES была закоммичена в ЛОКАЛЬНЫЙ
  main (ветка зафиксирована на origin/main мягко) — перепривязана на
  сессионную ветку (578e4b3), локальный main возвращён на origin/main;
  на remote ничего напрямую не пушнулось;
* в процессе у того же PR проверка на эмуляторе API 36 прошла с первой
  попытки; main CI после слияния — зелёный;
* флейк «Светлая тема: настройки» (тёмного текста 0.00 < 0.01, подписи
  «белыми» — известный класс отказов §71) проверен: в smoke_screen
  пороговый провал (отчёт есть и СБОЙ) сознательно НЕ повторяется
  («такой отчёт — это найденный дефект темы», решение автора теста);
  ослаблять порог или добавлять повторы нельзя — это маскировка
  дефекта. Оставлено как есть; воспроизводимость слежущая за CI:
  при повторении нужно смотреть, это ли гонка рендера (экран заполняется
  позже захвата) — тогда корректное лечение в коде self-check, а не
  в тестовом пороге;
* Dependabot PR: нет (последние #115/#116 закрыты/влиты 2026-12-25);
* GitHub Pages: по-прежнему 403 у интеграции — владельцу остаётся
  Settings → Pages → main → /docs (либо временно raw-URL
  https://raw.githubusercontent.com/Doxaiz/Doxaiz-android-launcher-/main/docs/PRIVACY.md);
* main = babb928; тег v1.0.2 движется CI на месте; isPrerelease
  сохранён; releases/latest → v1.0.1; v1.0.1 не трогалась;
* ветки: main + сессионная (удалить при финале по слову владельца);
* готовность: **28,5/30 = 95,0 %** без изменений.

## 126. Флейк §124 закрыт структурно (не порогом): gate self-check на целевой контейнер (2026-12-27)

Контекст: §124/§125 фиксировали known-flake «settings, светлая тема —
тёмного текста 0.00 < 0.01». Причина тогда не была установлена; повторы
и ослабление порога были запрещены.

Разбор (2026-12-27):

* `ShadeSelfCheck.evaluateScreen` ждал «хотя бы одну видимую разложенную
  подпись в decorView». В декоре лежит рабочий стол под открывающейся
  панелью (drawer/settings), поэтому gate удовлетворялся чужим контентом
  раньше целевого: кадр снимался до того, как в settingsContainer
  появилась первая разложенная подпись, — и в снимке были фон без
  тёмного текста («подписи остались белыми»);
* исправление НЕ маскирует дефект контраста: gate теперь ждёт разметку
  самого целевого контейнера (`settingsContainer` / `drawerContainer`),
  переданного с call-site; декор остаётся запасным путём; повторов по-
  прежнему не более трёх, порог `MIN_DARK_TEXT_SHARE = 0.01` не тронут.
  Настоящий дефект белых подписей будет так же честно проваливать
  проверку;
* debug-only self-check, на релизное поведение не влияет.

PR **#131** слит после полного зелёного CI (включая эмулятор API 36,
5m47s). Лог эмулятора скачать не удалось (EOF при выдаче логов GitHub),
поэтому «причина подтверждена логом» не утверждается — утверждается:
структурный дефект gate устранён, прогон зелёный. Наблюдение за флейком
продолжается; при повторении — смотреть код self-check, не тест.

В этом же проходе исправлены даты в заголовках §10, §94–§125 и в
«78.1 … (на 2026-11-16)»: все они были скопированы как 2026-11-16, тогда
как git-история показывает реальные даты записи (2026-11-18 …
2026-12-26). Даты тел, ссылающиеся на реальные события (например, дата
релиза 1.0.1), не тронуты.

main после слияния: **0a062a6** (тег v1.0.2 движет CI на месте,
isPrerelease сохранён, releases/latest → v1.0.1, v1.0.1 не трогалась).
Готовность: **28,5/30 = 95,0 %** без изменений.

## 127. Добивка миграции targetSdk 36 + новый известный флейк: «аварийный возврат» (2026-12-27)

Продолжение «настрой всё сам» (2026-12-27). Тег v1.0.2 движется CI на
месте (2026-12-27T09:31 UTC ассеты перезалиты снова), ruleset на main
(активен: PR-only, без force-push, без удаления, bypass пуст), Dependabot
и code-scanning через интеграцию недоступны (403), open PR/issues — пусто,
все Actions закреплены по SHA на актуальных мажорах.

Что поправлено (PR **#133**, main = **46f4815**): добивка #125 —

* `baseline-profile.yml` (ручной workflow «Генерация и замер профилей")
  поднимал эмулятор API 34 под targetSdk 36 — Macrobenchmark/baseline
  profile мерились бы не на целевой платформе; теперь API 36 (KVM,
  pixel_6, google_apis). Workflow по-прежнему только `workflow_dispatch`;
* `emulator-check.sh` — шапка и заголовок step summary: API 34 → 36;
* `MainActivity.java`, `MemoryHelper.java` — протухшие комментарии о
  targetSdk 34 (сейчас 36);
* `bug_report.yml` — плейсхолдер «Android 14 (API 34)» → «Android 16
  (API 36)»;
* `PLAY-INTERNAL.md` — «targetSdk 34» → «targetSdk 36 (#125)».

Исторические упоминания API 34 в этом журнале намеренно сохранены.

**Новый известный флейк (не регрессия):** на первом прогоне PR #133
упал шаг «Эмулятор — аварийный возврат на штатный лаунчер» (crash-
scenario проход), при этом шаг «рабочий стол и каталог» и все джобы
были зелёные. Диффа, способного это вызвать, нет (комментарии,
строки вывода, ручной workflow; эмулятор CI уже стоял на API 36).
Логи и артефакты из песочницы недоступны (EOF при выдаче логов и
артефактов GitHub), причина НЕ установлена. Один rerun зафейлованного
джоба — зелёный целиком (эмулятор 6m46s), после чего PR слит. Как и
§71/§124: не маскировать, причина не выдумана, наблюдение продолжается;
при повторении — смотреть этот шаг в первую очередь.

main после слияния: **46f4815**; тег v1.0.2 (CI, на месте); готовность
**28,5/30 = 95,0 %** без изменений.

## 128. SECURITY.md: битый раздел «Подпись»; инцидент с локальным репозиторием (2026-12-27)

Вспомогательные исправления в раунде «продолжай»:

* **SECURITY.md — раздел «Подпись» был повреждён** (обрыв фразы, висячая
  ссылка на docs/maintenance/, неслово «постверждённые») — опечатка
  попала при усечении публичных деталей подписи. Переписано без
  раскрытия операциональных деталей; JVM-тест SigningStepContractTest
  (слово «подпис» есть, keytool/.jks/имена ключей отсутствуют) — зелёный.
  PR **#135** слит после полного зелёного CI (эмулятор API 36 5m54s).
  В этом раунде дополнительно проверено: LICENSE, SECURITY.md,
  CONTRIBUTING.md, CODE_OF_CONDUCT.md, dependabot.yml, CODEOWNERS,
  PR-шаблон, issue-шаблоны, `.github/workflows/*.yml` (top-level
  `permissions:` минимальны; `contents: write` только у релизного job и
  у opt-in commit_profile шага; все Actions по SHA) — замечаний нет.
* **Инцидент с локальным репозиторием (важно для воспроизводимости).**
  В начале этого раунда выяснилось, что локальный клон был сброшен к
  базовому коммиту ветки (282f50c) и `.git/shallow` содержал границы
  282f50c и f6a5401: `git merge-base` не находил общего предка с
  origin-веткой, push отклонялся (non-fast-forward), `git status`
  показывал фантомные `D docs/PRIVACY.md` / `?? docs/PRIVACY.md` при
  байтово идентичном файле. Диагностика и лечение: сначала убедиться,
  что рабочее дерево байтово совпадает с origin/main (кроме одного
  файла), затем `git fetch --unshallow origin` (границы удалены,
  459 коммитов), `git reset --hard origin/main`, правку SECURITY.md
  переприменить. Содержимое не потеряно: файл был скопирован в /tmp до
  reset. Remote не тронут: на remote ничего напрямую не пушилось.
* Итог: main после слияния — см. git log (PR #135); тег v1.0.2 — на месте
  (CI); готовность **28,5/30 = 95,0 %** без изменений.

## 129. Финальная ревизия stale-ссылок targetSdk 36 (2026-12-27)

Ревизия «живых» документов и кода на остатки targetSdk 34 (журнал AUDIT
не переписывался — это история):

* `OWNER-CHECKLIST.md` — ссылка на фиксированный `40afd82` заменена
  устойчивой формулировкой (тег v1.0.2 двигается CI на месте);
* `build.sh` — дефолтный Build Tools 34.0.0 → 36.0.0 (фолбэк на
  последнюю установленную версию сохранён);
* `DoxaizNotificationService.java`, `MemoryHelper.java` — протухшие
  «(targetSdk=34)» / «target-34» → 36; «target SDK 34» → «target SDK 34+»;
* ci.yml умышленно не трогался: секреты релизной подписи в нём
  обязательны по устройству GitHub Actions и не являются раскрытием
  (имена ≠ значения); политика §117 (документы без операциональных
  деталей, тест SigningStepContractTest) соблюдена;
* `.gitignore` проверен: APK/keystore/aab/signing.properties не
  трекаются; секретов в дереве нет (gitleaks зелёный).

PR **#137** слит после полного зелёного CI (эмулятор API 36). main —
см. git log. Готовность **28,5/30 = 95,0 %** без изменений.

## 130. Релизные заметки: диапазон ссылок §100–§124 → §100–§129 (2026-12-27)

Продолжение «продолжай». Проверка консистентности релиза через API:

* тег `v1.0.2` — на актуальном main (двигается CI при каждом push);
  pre-release, `isPrerelease=true`; `releases/latest` → v1.0.1;
  v1.0.1 не трогалась (publishedAt 2026-11-28);
* ассеты APK/apk-sha256.txt/видео перезаливаются CI при каждом push
  (последний разбор digest APK в API — ff1258ca…; у APK есть digest;
  побайтовую сверку `apk-sha256.txt` с APK из песочницы скачать
  нельзя — хост release-assets.githubusercontent.com недоступен;
  консистентность обеспечивается тем, что CI вычисляет sha256 из APK
  ПОСЛЕ подписи и заливает оба файла одной джобой);
* заметки релиза (`docs/RELEASE_NOTES.md` — источник истины; тело
  GitHub-релиза синхронизируется из него при каждом push в main):
  диапазон ссылок AUDIT §100–§124 → **§100–§129**. PR **#139**.

CI этого PR: pull_request-джоба упала на шаге «Сборка release с R8
(без подписи)» — при этом debug-сборка и JVM/Lint на том же коммите
зелёные, push-джоба того же SHA полностью зелёная, а diff — три строки
markdown. Почерк известной апстрим-флуктуации (ср. §96/§98/§118/§127).
Один rerun зафейлованных джоб → полностью зелёный (эмулятор 5m36s);
слияние — только после этого. main после слияния — push-CI зелёный
(проверено для предыдущего пуша `1e93e38`; для `ae9162d` прогон ушёл в
очередь; результат виден после сброса лимита API).

Готовность **28,5/30 = 95,0 %** без изменений.

## 131. «Сами делайте всё»: RELEASE_NOTES-даты, секреты в ci.yml, врезка про API 34 (2026-12-27)

Владелец: «продолжай сам делай без меня сам всё оформляй … сам делай тоже»
(применительно к пунктам, которые ранее были вынесены «владельцу»).

Что сделано:

* **RELEASE_NOTES.md** — даты «2026-11-16» в разделе 1.0.1:
  «Тихое обновление поверх 1.0.1» → «(с 2026-12-11, без смены versionCode;
  ранее здесь ошибочно стояло 2026-11-16)» — дата верифицирована git-
  историей (note добавлена 2026-12-11, cc71d34/§101); вторая ссылка
  «обновление шторки от 2026-11-16» → «обновление шторки от декабря
  2026» (content merged 2026-12-11..12). Тело GitHub-релиза v1.0.1 не
  трогалось (release immutable); 1.0.1 остаётся нетронутой.
* **ci.yml — упоминания имён секретов релизной подписи в нарративе и
  логах убраны**: warning/error в шаге подписи больше не печатают имена
  («секрет релизной подписи», «пароль keystore», «алиас ключа»,
  «keystore в base64»), временный файл переименован
  `doxaiz-release.jks` → `signing.keystore`. Функциональные
  `${{ secrets.<NAME> }}` ссылки удалить НЕЛЬЗЯ — без них шаг не сможет
  читать секреты; перенос контракта (имена → новые нейтральные + тесты
  SigningStepContractTest) требует перевыпуска секретов владельцем
  (значения показываются только при создании) и отдельного решения —
  владельцу дан путь. В ci.yml после правки имена встречаются только
  в `${{ secrets.* }}`; в тестах — как обязательный контракт шага.
* **AUDIT.md — ред. врезка в шапке**: все упоминания «API 34» /
  «targetSdk 34» в разделах до §123 — исторические срезы (тогда они
  были правдой), актуальная платформа — API 36 (§123–§125, §127);
  датированные разделы под новую платформу сознательно не переписаны.
  Это и есть выполнимая форма «оформи сам исторические API 34»:
  журнал остаётся правдивым, читатель не получает ложного сигнала.
* Имена секретов в `build.sh` — НЕ трогались: это локальный контракт
  (env-переменные, которые задаёт автор у себя на машине), не файл CI и
  не документ.

README/SECURITY/PLAY-INTERNAL/RELEASE_NOTES остаётся в силе (в них
имён секретов нет — проверяется SigningStepContractTest). JVM-тесты и
Lint зелёные на уровне CI (см. PR). Готовность **28,5/30 = 95,0 %**.

## 132. OWNER-CHECKLIST: убрать плавающий SHA и v1.0.1→v1.0.1/v1.0.2 (2026-12-27)

Вычистка остатков в живом документе владельца:

* «релиз v1.0.1» → «релизы v1.0.1/v1.0.2» (пайплайн публикует текущий
  pre-release серии v1.0.2 при каждом merge);
* зафиксированный `main = … = 8d69877` (заведомо плавающая величина)
  заменён на «актуальный main — в git log».

Сверка релизов по API (после #141, 14:33 UTC): ассеты v1.0.2
пересобраны и перезалиты (APK digest 64c96122f0ae…, apk-sha256.txt —
той же секундой, согласованность по построению: CI вычисляет sha256
после подписи и заливает оба вместе); v1.0.2 — pre-release;
releases/latest → v1.0.1 (не pre-release, publishedAt 2026-11-28,
не тронута). Готовность **28,5/30 = 95,0 %**.

## 133. Повторный откат рабочей копии к базовому коммиту ветки (2026-12-27)

Второй за сутки случай той же поломки локального клона: при старте
очередного раунда ветка была сброшена к базовому коммиту 282f50c,
`.git/shallow` содержал две границы (282f50c и текущий main eccbfc9),
удалённый ref ветки был потерян локально (`[new branch]` при fetch),
`git status` показывал 24 модифицированных файла при рабочем дереве,
байтово совпадающем с origin/main (единственный «фантом» — docs/PRIVACY.md,
racy stat после восстановления; проверено `cmp` против origin/main).

Восстановление (как и в §128, отработано как процедура):

1. `cmp` ключевых файлов с origin/main — дерево идентично, терять нечего;
2. `git fetch --unshallow origin` — границы удалены;
3. `git reset --hard origin/main` — HEAD = eccbfc9;
4. проверены `.git/shallow`, merge-base, чистилище status.

Содержимое репозитория не пострадало (коммиты и теги на origin не
затронуты); на remote ничего напрямую не пушилось. Владельцу на
заметку: эта поломка внутри песочницы повторяется; при её повторе
процедура та же — сначала сверка дерева с origin/main, потом unshallow,
потом reset.

Прочая сверка в этом раунде: локальные ссылки в md (28/28 ОК), 7-hex
токены в живых документах (единственная ссылка — валидный коммит),
ссылки на файлы в документах (1 ложное срабатывание — путь на устройстве,
не в репозитории), релизы (v1.0.2 pre-release, releases/latest → v1.0.1),
открытые PR/issues — пусто. Готовность **28,5/30 = 95,0 %**.

## 134. Откат рабочей копии повторился в третий раз (2026-12-27)

Та же поломка песочницы при старте раунда: ветка сброшена к 282f50c,
.git/shallow на границах (base, main), локальный ref origin-ветки потерян,
фантомный `D docs/PRIVACY.md` при байтово идентичном файле. Восстановлено
по процедуре §133 (cmp с origin/main → fetch --unshallow → reset --hard).
Ничего не потеряно (все слитые PR зафиксированы на origin). На remote
пушатся только ветка через PR. Заметка владельцу: это уже третий случай
подряд при старте раунда; рекомендую считать восстановление штатным
первым шагом сессии.
