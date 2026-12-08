# Play internal testing + Pre-launch report: план подготовки

**Дата:** 2026-12-07 · **Статус:** план подготовлен, шаги не выполнялись ·
**Публикация — только из `main`, только владельцем** (standing constraint) ·
**ключ подписи — вне репозитория и вне CI.**

## Зачем

GitHub Release не даёт главного: прогона на ~10 реальных устройствах разных
OEM с отчётом о падениях и ANR. Внутренний трек (internal testing) в Play
Console включает **pre-launch report** автоматически — бесплатно, при любой
загрузке сборки. Это ближайший бесплатный ответ на F-05/F-06-страхи и
единственный законный способ «реального телефона» без покупки устройств.

## Что уже готово в репозитории

- `targetSdk 34`, `minSdk 26` — соответствует требованиям Play.
- Нет `android.permission.INTERNET` вообще; `usesCleartextTraffic=false`;
  `allowBackup=false`; `fullBackupContent=false`; exported-компоненты под
  permission'ами (кроме HOME-активити и `BIND_*_SERVICE`); всё это закреплено
  тестами (`ManifestContractTest`) и не требует доработок.
- Release-сборка с R8 собирается в CI (`Сборка release с R8 (без подписи)`) —
  проверяет, что shrinker не ломает приложение.
- `RELEASE_NOTES.md`, `docs/banner.png`, атрибуция версии в трёх местах
  (`ReleaseVersionConsistencyTest`).

## Что НЕ готово и где узкое место

1. **Play требует App Bundle (AAB), не APK.** Нужен `./gradlew :app:bundleRelease`
   (release c R8). Сегодня CI собирает только release-APK; AAB — одна строка
   Gradle, но артефакт нужно чем-то подписать (см. п. 2).
2. **Ключ загрузки (upload key).** Play App Signing рекомендуют: Google хранит
   ключ подписи приложения, вы загружаете сборки, подписанные *ключом
   загрузки*. Ключ создаёт владелец локально:
   `keytool -genkeypair -v -keystore doxaiz-upload.jks -alias doxaiz-upload -keyalg RSA -keysize 4096 -validity 10000 -storetype JKS`
   — файл в репозиторий не попадает никогда (`SecretsFreeTreeTest` это проверит).
   Автоподписание в CI можно настроить только через secrets
   (`UPLOAD_KEYSTORE_BASE64`, пароли) — и только по явному решению владельца;
   ручная загрузка первой версии через Play Console проще и безопаснее.
3. **Магазинная карточка:** название, иконка 512×512, feature graphic
   1024×500, краткое/полное описание, **скриншоты телефона** (banner.png не
   подходит: нужны экраны устройства, минимум 2, рекомендуется 4–8),
   категория (APP → Personalization? фактически «Launcher» в категорию
   Productivity), контактная почта для Play (обязательна).
4. **Data safety (главный вопрос к этому приложению).** Ответы, которые
   следуют из фактов в репозитории:
   - *Собирает ли приложение данные пользователя?* — **Нет.** Сети нет,
     аналитики нет, телеметрия отсутствует, хранилище — только на устройстве.
   - *Передаёт ли третьим сторонам?* — **Нет.**
   - `ACCESS_NETWORK_STATE`/`CHANGE_NETWORK_STATE` — только тип/качество сети
     для перепроверки канала; данные пользователя не читаются и не передаются
     (считать «данные не собираются», опасения OOB не касается).
   - `QUERY_ALL_PACKAGES` — декларация! Если пойдём в Play, приложение не
     проходит без декларации задачи (task manager / device cleanup) либо без
     снятия разрешения (варианты B/C в `F06-ANALYSIS.md`). Для GitHub Release
     это не требуется — решение A от 2026-12-07.
5. **Content rating (IARC):** 5 минут, ответы «нет UGC, нет насилия и т.д.».
6. **Целевой возраст:** 3+ (или «постарше», на усмотрение владельца).

## Порядок действий (владелец)

1. Play Console (разовый взнос $25) → создать приложение `com.doxaiz.launcher`.
2. Сгенерировать upload key (команда выше), включить **Play App Signing**.
3. `./gradlew :app:bundleRelease` локально (нужен JDK 17) →
   `app/build/outputs/bundle/release/app-release.aab`.
4. Загрузить AAB в **internal testing** (до 100 тестеров по email).
5. Дождаться **pre-launch report** (автоматический Robo-краул, ~10 устройств,
   Android 9+): смотреть Stability (crash/ANR), Performance, Accessibility.
   Краул может «нажать сам по себе» — ложные срабатывания разбираются по
   logcat, а не игнорируются молча.
6. При устранении замечаний → closed testing → staged production
   (1 % → 10 % → 50 % → 100 %), на каждом шаге — Android vitals
   (порог плохого поведения: crash 1,09 %, ANR 0,47 %).

## Чего здесь не будет без отдельного решения

- Загрузка в Play из CI (нужен `r0adkll/upload-google-play` или аналог + три
  секрета: service-account JSON). Не включено: публикация только владельцем.
- Публикация каких-либо ключей, даже «временных», в репозиторий/аннотации/логи.
- Обход pre-launch report ради «быстрее».

## Итог: что нужно от владельца для старта

1. Аккаунт Play Console ($25) + доступ.
2. Upload key (команда выше) — локально, вне репозитория.
3. 4–8 скриншотов телефона (можно снять на эмуляторе).
4. 20–30 минут на форму Data safety по ответам из п. 4.
5. Решение по `QUERY_ALL_PACKAGES` для Play: декларация (A) либо B/C.

## Постоянная подпись релиза на GitHub (секрет для CI)

Зачем: APK в релизе GitHub сейчас подписан debug-ключом, который в каждом
прогоне CI новый, — версия не обновляется поверх предыдущей. Это не «подпись
магазина» (Play подписывает своим ключом), а обычная подпись APK при боковой
установке; она же делает обновление поверх возможным.

Что делает CI (job «Сборка debug-APK», шаг «Подписать APK постоянным ключом»):
если в репозитории заданы секреты `DOXAIZ_KEYSTORE_B64`, `DOXAIZ_KEYSTORE_PASSWORD`,
`DOXAIZ_KEY_ALIAS` (и опционально `DOXAIZ_KEY_PASSWORD`), APK переподписывается
постоянным ключом ДО загрузки артефакта и публикации; `apk-sha256.txt`
пересчитывается для подписанного файла. Секрета нет — поведение прежнее
(debug-подпись) и в прогоне видно `::warning title=подпись::`.
Канон поведения apksigner — [Android Developers, apksigner](https://developer.android.com/tools/apksigner): подпись становится недействительной при любой дальнейшей правке APK, поэтому переподписывание выполняется сразу после сборки.

Как задать (один раз, владелец):

1. Сгенерировать ключ:
   `keytool -genkeypair -v -keystore doxaiz-release.jks -alias doxaiz-release -keyalg RSA -keysize 4096 -validity 10000 -storetype JKS`
   (ключ хранить вне репозитория, как upload key для Play; можно — тот же файл
   или отдельный).
2. В репозитории: Settings → Secrets and variables → Actions → New repository secret:
   - `DOXAIZ_KEYSTORE_B64` — вывод `base64 -w0 doxaiz-release.jks`;
   - `DOXAIZ_KEYSTORE_PASSWORD` — пароль хранилища;
   - `DOXAIZ_KEY_ALIAS` — `doxaiz-release`;
   - `DOXAIZ_KEY_PASSWORD` — пароль ключа (если отличается от пароля хранилища).
3. Слить любой коммит в `main` (или Actions → Android CI → Run workflow на
   `main`) и в логе шага увидеть `apksigner verify --verbose` без ошибок;
   версия из релиза затем обновляется поверх старой установки.
4. Ключ **не вносится в репозиторий ни разу**; `SecretsFreeTreeTest` это проверит.
   Утечка ключа = публикация вне контроля — при подозрении ключ немедленно
   меняется на новый (`keytool -genkeypair ... -storetype JKS` с новым alias/файлом)
   и секреты обновляются.
