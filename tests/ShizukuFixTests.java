package com.doxaiz.launcher;

/**
 * Проверки пути «снять ограничение через Shizuku».
 *
 * Что здесь можно проверить без телефона и без самого Shizuku: команду,
 * тексты для человека и то, что в интерфейсе не появляется обещание
 * «автоматически» там, где автоматики нет. Сам протокол binder'а проверяется
 * только на устройстве — об этом честно написано в AUDIT §30.
 */
public final class ShizukuFixTests {

    private static int n;

    private static void check(boolean v, String label) {
        if (!v) throw new AssertionError(label);
        n++;
    }

    public static void main(String[] args) {
        commandIsCorrect();
        messagesExplainOutcome();
        adbCommandMatches();
        adbInstallAlternativeIsConstructed();
        restrictedStatusIsNotReadWithoutPrivilege();
        installSourceClassification();
        noFalsePromises();

        System.out.println("SHIZUKU_FIX_TESTS=" + n);
    }

    private static void commandIsCorrect() {
        String[] cmd = RestrictedSettingsFix.command("com.doxaiz.launcher");
        check(cmd.length == 5, "команда из пяти слов: " + String.join(" ", cmd));
        check(cmd[0].equals("appops"), "первое слово — appops");
        check(cmd[1].equals("set"), "второе — set");
        check(cmd[2].equals("com.doxaiz.launcher"), "третье — имя пакета");
        check(cmd[3].equals("ACCESS_RESTRICTED_SETTINGS"),
                "четвёртое — имя app-op без префикса android:");
        check(cmd[4].equals("allow"), "пятое — allow, а не ignore");
        // Имя app-op внутри AppOpsManager идёт с префиксом, а в команде — без.
        check(RestrictedSettingsFix.OP_ACCESS_RESTRICTED_SETTINGS
                        .equals("android:access_restricted_settings"),
                "app-op в коде — с префиксом android:");
    }

    private static void messagesExplainOutcome() {
        int[] results = {
                RestrictedSettingsFix.RESULT_OK,
                RestrictedSettingsFix.RESULT_NOT_NEEDED,
                RestrictedSettingsFix.RESULT_NO_SHIZUKU,
                RestrictedSettingsFix.RESULT_NO_PERMISSION,
                RestrictedSettingsFix.RESULT_COMMAND_FAILED,
                RestrictedSettingsFix.RESULT_NOT_SUPPORTED
        };
        for (int r : results) {
            String msg = RestrictedSettingsFix.message(r);
            check(msg != null && msg.length() > 10, "есть понятный текст для кода " + r);
        }
        // Ключевое: «не получилось» не выдаётся за успех.
        check(!RestrictedSettingsFix.message(RestrictedSettingsFix.RESULT_COMMAND_FAILED)
                        .toLowerCase(java.util.Locale.ROOT).contains("снято"),
                "при ошибке команды нет слова «снято»");
        check(RestrictedSettingsFix.message(RestrictedSettingsFix.RESULT_NO_SHIZUKU)
                        .contains("вручную"),
                "без Shizuku человек получает ручной путь, а не тупик");
        check(RestrictedSettingsFix.message(RestrictedSettingsFix.RESULT_NO_PERMISSION)
                        .contains("Shizuku"),
                "отказ в праве объяснён через Shizuku");
    }

    private static void adbCommandMatches() {
        String adb = RestrictedSettingsFix.adbCommand("com.doxaiz.launcher");
        check(adb.startsWith("adb shell appops set "), "ADB-команда начинается правильно: " + adb);
        check(adb.contains("com.doxaiz.launcher"), "в ADB-команде имя пакета");
        check(adb.contains("ACCESS_RESTRICTED_SETTINGS allow"), "в ADB-команде нужный app-op");
        // Команда для показа человеку и команда для Shizuku должны совпадать по
        // смыслу, иначе одна из них когда-нибудь разойдётся.
        String[] shizuku = RestrictedSettingsFix.command("com.doxaiz.launcher");
        check(adb.endsWith(String.join(" ", shizuku)), "ADB повторяет ту же команду");
    }

    /** Проверяем синтаксис альтернативной команды ADB; исход её не гарантирует. */
    private static void adbInstallAlternativeIsConstructed() {
        String cmd = RestrictedSettingsFix.adbInstallCommand("com.doxaiz.launcher");
        check(cmd.startsWith("adb install -r "), "установка через ADB с -r: " + cmd);
        check(cmd.contains("doxaiz-" + RestrictedSettingsFix.versionHint() + ".apk"),
                "имя APK совпадает с файлом релиза");
        check(cmd.contains("am start -n com.doxaiz.launcher/.MainActivity"),
                "подсказка запуска указывает на MainActivity");
        // Версия берётся из сборки, а не вписана руками: иначе имя файла
        // разойдётся с релизом при первом же обновлении.
        check(RestrictedSettingsFix.versionHint() != null
                        && !RestrictedSettingsFix.versionHint().isEmpty(),
                "версия для имени файла не пустая");
        // Команда установки и команда снятия app-op — разные действия, и это
        // должно быть видно: первая не должна содержать appops.
        check(!cmd.contains("appops"), "установка не подменяется правкой app-op");
    }

    /** На Android 13+ обычное приложение не имеет права читать этот app-op. */
    private static void restrictedStatusIsNotReadWithoutPrivilege() {
        check(Boolean.TRUE.equals(RestrictedSettingsFix.stateForApi(32)),
                "до Android 13 ограничение не применяется");
        check(RestrictedSettingsFix.stateForApi(33) == null,
                "на Android 13 статус неизвестен без системного доступа");
        check(RestrictedSettingsFix.stateForApi(35) == null,
                "на Android 15 статус остаётся неизвестным без системного доступа");
        check(!RestrictedSettingsFix.message(RestrictedSettingsFix.RESULT_OK)
                        .toLowerCase(java.util.Locale.ROOT).contains("снято"),
                "код 0 от Shizuku не выдаётся за подтверждённое снятие");
        check(RestrictedSettingsFix.message(RestrictedSettingsFix.RESULT_NOT_NEEDED)
                        .contains("не применяются"),
                "на Android до 13 не сообщается, будто ограничение уже снимали");
    }

    /**
     * Классификация источника установки — только эвристика; null не доказывает ADB.
     */
    private static void installSourceClassification() {
        check(InstallSource.classify(null, null, null) == InstallSource.SOURCE_UNKNOWN,
                "пустые метаданные не доказывают установку через ADB");
        check(InstallSource.classify("com.android.vending", "com.android.vending", null)
                        == InstallSource.SOURCE_STORE,
                "Google Play — магазин");
        check(InstallSource.classify("com.google.android.packageinstaller",
                        "com.android.documentsui", null) == InstallSource.SOURCE_UNKNOWN,
                "имя файлового/системного установщика не доказывает категорию APK");
        check(InstallSource.classify("com.android.chrome", "com.android.chrome", null)
                        == InstallSource.SOURCE_UNKNOWN,
                "имя браузера не доказывает категорию установки");
        check(InstallSource.classify(null, "com.miui.market", null) == InstallSource.SOURCE_STORE
                        || InstallSource.classify(null, "com.xiaomi.market", null)
                        == InstallSource.SOURCE_STORE,
                "сторонний магазин распознаётся как магазин");
        check(InstallSource.classify("com.doxaiz.launcher", null, null)
                        == InstallSource.SOURCE_UNKNOWN,
                "неизвестный установщик не выдаётся ни за APK-сайдлоад, ни за ADB");
        check(InstallSource.classify(null, null, null,
                        android.content.pm.PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE)
                        == InstallSource.SOURCE_SIDELOAD,
                "API 33+ пометка local file распознаётся как APK-файл");
        check(InstallSource.classify(null, null, null,
                        android.content.pm.PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
                        == InstallSource.SOURCE_SIDELOAD,
                "API 33+ пометка downloaded file распознаётся как APK-файл");
        check(InstallSource.classify(null, null, null,
                        android.content.pm.PackageInstaller.PACKAGE_SOURCE_STORE)
                        == InstallSource.SOURCE_STORE,
                "API 33+ категория store распознаётся как магазин");
        check(InstallSource.classify(null, null, null,
                        android.content.pm.PackageInstaller.PACKAGE_SOURCE_OTHER)
                        == InstallSource.SOURCE_UNKNOWN,
                "категория other не угадывает sideload или ADB");

        String side = InstallSource.explain(InstallSource.SOURCE_SIDELOAD);
        check(side.contains("может ограничить") && side.contains("прочитать не может"),
                "при APK-источнике показана возможность, а не ложная гарантия");
        String unknown = InstallSource.explain(InstallSource.SOURCE_UNKNOWN);
        check(unknown.contains("не доказывают установку ни через ADB, ни из APK"),
                "имена установщика не выдаются за доказательство ADB или ручной установки");
        check(InstallSource.explain(InstallSource.SOURCE_STORE)
                        .contains("Если Android всё равно"),
                "даже категория store не изображается подтверждением состояния app-op");
        check(!InstallSource.label(InstallSource.SOURCE_UNKNOWN).isEmpty()
                        && !InstallSource.label(InstallSource.SOURCE_UNKNOWN).equals(
                        InstallSource.label(InstallSource.SOURCE_SIDELOAD)),
                "пометки неизвестного и APK-источника различаются");
    }

    private static void noFalsePromises() {
        // Shizuku-путь существует только для Android 13+, где ограничение и появилось.
        check(RestrictedSettingsFix.RESULT_NOT_SUPPORTED != RestrictedSettingsFix.RESULT_OK,
                "«не поддерживается» и «готово» — разные коды");
        // Пакет Shizuku зафиксирован: по нему проверяется «установлен ли».
        check(ShizukuBridge.SHIZUKU_PACKAGE.equals("moe.shizuku.privileged.api"),
                "правильный пакет Shizuku: " + ShizukuBridge.SHIZUKU_PACKAGE);
    }
}
