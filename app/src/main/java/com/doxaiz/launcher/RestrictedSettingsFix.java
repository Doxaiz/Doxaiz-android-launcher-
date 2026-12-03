package com.doxaiz.launcher;

import android.content.Context;
import android.os.Build;

/**
 * Попытка снять «Настройки с ограниченным доступом» через Shizuku, если он запущен.
 *
 * <h3>Что происходит на экране</h3>
 * На Android 13+ система может ограничить включение спецвозможностей после
 * некоторых способов установки APK. Если это произошло, переключатель службы
 * серый, а система показывает диалог «Настройки с ограниченным доступом».
 * Состояние связано с app-op {@code ACCESS_RESTRICTED_SETTINGS}. Возможные
 * способы изменить его — без гарантии для каждой прошивки:
 *
 * <ol>
 *   <li>вручную: Настройки → Приложения → Doxaiz → «Разрешить ограниченные
 *       настройки» (несколько шагов, на части прошивок пункт спрятан в меню);</li>
 *   <li>ADB: {@code adb shell appops set <пакет> ACCESS_RESTRICTED_SETTINGS allow};</li>
 *   <li>через уже запущенный Shizuku — та же команда без компьютера.</li>
 * </ol>
 *
 * Этот класс делает третий путь: не читает закрытый app-op, а отправляет
 * команду через {@link ShizukuBridge}, если Shizuku доступен. Код 0 подтверждает
 * только выполнение команды; состояние проверяет пользователь в настройках.
 * Если Shizuku нет — интерфейс показывает ручные шаги. Само приложение не
 * может получить shell-доступ: без уже запущенного Shizuku/root оно лишь
 * отображает ADB-команду, которую пользователь может выполнить отдельно.
 */
final class RestrictedSettingsFix {

    private static final String TAG = "RestrictedSettingsFix";

    /** Имя app-op: в AppOpsManager константы нет, строка стабильна с Android 13. */
    static final String OP_ACCESS_RESTRICTED_SETTINGS = "android:access_restricted_settings";

    /** Коды результата: интерфейс показывает по ним разный текст. */
    static final int RESULT_OK = 0;
    static final int RESULT_NOT_NEEDED = 1;
    static final int RESULT_NO_SHIZUKU = 2;
    static final int RESULT_NO_PERMISSION = 3;
    static final int RESULT_COMMAND_FAILED = 4;
    static final int RESULT_NOT_SUPPORTED = 5;

    private RestrictedSettingsFix() {
    }

    /**
     * Можно ли обычному приложению достоверно узнать состояние ограничения.
     *
     * <p>На Android 13+ {@code ACCESS_RESTRICTED_SETTINGS} помечен системой как
     * app-op с ограниченным чтением. Вызов {@code unsafeCheckOpNoThrow} из
     * стороннего приложения заканчивается {@code SecurityException}
     * {@code verifyIncomingOp}; это видно и в приложенном журнале. Добавлять
     * {@code MANAGE_APP_OPS} нельзя — это привилегия системы. Поэтому не
     * опрашиваем app-op вообще и не записываем ожидаемый отказ в «Диагностику».
     * Точный статус после API 32 неизвестен; доступность службы подтверждается
     * только самим Android после ручного включения.
     *
     * @return TRUE — до Android 13 ограничения нет; null — Android не даёт
     *         обычному приложению прочитать его состояние
     */
    static Boolean isUnrestricted() {
        return stateForApi(Build.VERSION.SDK_INT);
    }

    /** Чистое правило для JVM-теста: после API 32 статус app-op не читаем. */
    static Boolean stateForApi(int sdkInt) {
        return sdkInt < Build.VERSION_CODES.TIRAMISU ? Boolean.TRUE : null;
    }

    /** Есть ли Shizuku в системе (установлен ли). */
    static boolean isShizukuInstalled(Context context) {
        try {
            context.getPackageManager().getPackageInfo(ShizukuBridge.SHIZUKU_PACKAGE, 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Команда, которую выполняет Shizuku. Вынесена, чтобы её проверял тест. */
    static String[] command(String packageName) {
        return new String[]{"appops", "set", packageName, "ACCESS_RESTRICTED_SETTINGS", "allow"};
    }

    /**
     * Попытка снять ограничение через Shizuku. Вызывать НЕ из главного потока:
     * запрос права и команда синхронные.
     *
     * @return один из {@code RESULT_*}
     */
    static int fixViaShizuku(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return RESULT_NOT_NEEDED;
        if (!isShizukuInstalled(context)) return RESULT_NO_SHIZUKU;
        if (!ShizukuBridge.isConnected()) return RESULT_NO_SHIZUKU;
        if (!ShizukuBridge.requestPermission(60_000L)) return RESULT_NO_PERMISSION;
        int code = ShizukuBridge.runShell(command(context.getPackageName()));
        if (code != 0) {
            Diagnostics.record(TAG + ".runShell", new IllegalStateException("exit=" + code));
            return RESULT_COMMAND_FAILED;
        }
        // Публичного чтения этого app-op нет: код 0 подтверждает запуск команды,
        // но не позволяет приложению доказать, что прошивка изменила режим.
        return RESULT_OK;
    }

    /** Текст для человека по коду результата. */
    static String message(int result) {
        switch (result) {
            case RESULT_OK:
                return "Команда выполнена через Shizuku. Вернитесь в спецвозможности и проверьте переключатель службы";
            case RESULT_NOT_NEEDED:
                return "Ограниченные настройки не применяются на этой версии Android";
            case RESULT_NO_SHIZUKU:
                return "Shizuku не запущен: снять ограничение можно вручную или через ADB";
            case RESULT_NO_PERMISSION:
                return "Shizuku не дал разрешение — подтвердите запрос в его окне";
            case RESULT_COMMAND_FAILED:
                return "Shizuku не смог изменить настройку — попробуйте ручной путь";
            case RESULT_NOT_SUPPORTED:
            default:
                return "На этой версии Android ограничение не действует";
        }
    }

    /** Готовая ADB-команда для ручной попытки изменить app-op через shell. */
    static String adbCommand(String packageName) {
        return "adb shell appops set " + packageName + " ACCESS_RESTRICTED_SETTINGS allow";
    }

    /**
     * Команда альтернативной установки через ADB.
     *
     * На некоторых версиях Android такой путь позволяет не попасть под
     * ограничение, но это зависит от версии, установщика и прошивки. Публичного
     * API для проверки результата у приложения нет. Флаг `-r` просит установить
     * APK поверх и сохранить данные; Android всё равно может отказать, например
     * при несовместимой подписи.
     */
    static String adbInstallCommand(String packageName) {
        return "adb install -r doxaiz-" + versionHint() + ".apk   # затем: "
                + "adb shell am start -n " + packageName + "/.MainActivity";
    }

    /** Имя APK в релизе строится из версии — подсказка должна совпадать с файлом. */
    static String versionHint() {
        return BuildConfig.VERSION_NAME;
    }
}
