package com.doxaiz.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

/**
 * Помощник включения службы специальных возможностей.
 *
 * Зачем отдельный класс. Раньше все пути вели на общий экран «Специальные
 * возможности» ({@code Settings.ACTION_ACCESSIBILITY_SETTINGS}) и дальше
 * человек искал «Doxaiz — Панель ОЗУ и блокировка» в списке из десятка служб.
 * Теперь порядок такой:
 *   1. экран самой службы ({@code ACTION_ACCESSIBILITY_DETAILS_SETTINGS},
 *      Android 11+) — открывается сразу на нужном переключателе;
 *   2. если прошивка отказала — общий список спецвозможностей;
 *   3. если и это не открылось — настройки приложения.
 *
 * Отдельная история — «Настройки с ограниченным доступом». На Android 13+
 * система может блокировать чувствительные функции (включая спецвозможности)
 * после некоторых способов установки APK. Точный статус app-op недоступен
 * обычному приложению и зависит от Android/прошивки. Если пользователь видит
 * серый переключатель, он может открыть сведения о Doxaiz и вручную найти
 * «Разрешить ограниченные настройки» (если прошивка показывает этот пункт).
 * Приложение не включает его само. Задача кода — открыть публичный экран
 * сведений о приложении, объяснить дальнейшие шаги и не утверждать, что статус
 * известен. См. {@link #restrictedSettingsIntent(Context)},
 * {@link #restrictedSettingsStep()} и {@link #restrictedSettingsReason()}.
 */
final class AccessibilitySetup {

    /** Название возможного пункта в сведениях о приложении; наличие зависит от прошивки. */
    static final String RESTRICTED_SETTINGS_TITLE = "Разрешить ограниченные настройки";

    private AccessibilitySetup() {
    }

    /** Класс службы, которую нужно включить (для адреса экрана деталей). */
    static ComponentName serviceComponent(Context context) {
        return new ComponentName(context, DoxaizLockService.class.getName());
    }

    /**
     * Адрес экрана «эта служба» в настройках. Для старых версий возвращает
     * null: там отдельного адреса нет, только общий список.
     *
     * Строка действия задана литералом осознанно: константы
     * {@code Settings.ACTION_ACCESSIBILITY_DETAILS_SETTINGS} нет в compileSdk 34,
     * а значение стабильно с Android 11.
     */
    static Intent serviceDetailsIntent(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null;
        Intent intent = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS");
        intent.putExtra("android.provider.extra.ACCESSIBILITY_SERVICE_COMPONENT_NAME",
                serviceComponent(context).flattenToString());
        // Uri тоже передаём: часть прошивок читает адрес именно отсюда.
        intent.setData(Uri.parse("package:" + serviceComponent(context).flattenToString()));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

    /** Адрес общего списка спецвозможностей. */
    static Intent listIntent() {
        Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

    /** Публичный адрес сведений о приложении; нужный пункт может быть доступен не везде. */
    static Intent appDetailsIntent(Context context) {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.parse("package:" + context.getPackageName()));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

    /**
     * Публичного Intent для открытия конкретного переключателя нет.
     * Надёжный публичный путь — сведения о приложении; дальше пункт меню
     * «Разрешить ограниченные настройки» зависит от Android и прошивки.
     */
    static Intent restrictedSettingsIntent(Context context) {
        return appDetailsIntent(context);
    }

    /**
     * Памятка для человека, который увидел системный отказ при включении службы.
     *
     * Если Android применил restricted settings, сначала нужно проверить
     * разрешение в сведениях о приложении. Само наличие пункта не гарантировано;
     * после проверки пользователь возвращается к экрану службы.
     */
    static String restrictedSettingsStep() {
        return "Шаг 1. Сведения о Doxaiz → меню ⋮ → «" + RESTRICTED_SETTINGS_TITLE
                + "» (если пункт есть на этой прошивке)\n"
                + "Шаг 2. Настройки → Специальные возможности → Doxaiz — Панель ОЗУ и блокировка → включить";
    }

    /** Короткое объяснение без обещания, что ограничение можно прочитать из приложения. */
    static String restrictedSettingsReason() {
        return "На Android 13 и новее система может блокировать службу специальных "
                + "возможностей у приложений, установленных из APK. Если переключатель "
                + "серый, разрешите ограниченные настройки в сведениях о Doxaiz, затем "
                + "вернитесь к службе. Пункт меню зависит от Android и прошивки; точный "
                + "статус приложение прочитать не может.";
    }

    /**
     * Открывает настройки и говорит, что включить.
     *
     * @param context контекст активности
     * @param why     короткая причина, зачем это нужно («блокировка экрана»)
     * @return true, если хоть один экран настроек удалось открыть
     */
    static boolean open(Context context, String why) {
        Intent details = serviceDetailsIntent(context);
        if (details != null) {
            try {
                context.startActivity(details);
                toast(context, why);
                return true;
            } catch (Throwable ignored) {
                // Прошивка не знает такого адреса — идём на общий список.
            }
        }
        try {
            context.startActivity(listIntent());
            toast(context, why);
            return true;
        } catch (Throwable ignored) {
            try {
                context.startActivity(appDetailsIntent(context));
                return true;
            } catch (Throwable ignoredToo) {
                return false;
            }
        }
    }

    /** Открывает сведения о приложении, где на части прошивок есть нужный пункт. */
    static boolean openRestrictedSettings(Context context) {
        try {
            context.startActivity(restrictedSettingsIntent(context));
            Toast.makeText(context, "Если пункт есть, включите «" + RESTRICTED_SETTINGS_TITLE
                            + "»; затем вернитесь к спецвозможностям",
                    Toast.LENGTH_LONG).show();
            return true;
        } catch (Throwable ignored) {
            try {
                context.startActivity(appDetailsIntent(context));
                Toast.makeText(context, "Найдите «" + RESTRICTED_SETTINGS_TITLE
                                + "», если этот пункт есть; затем вернитесь к спецвозможностям",
                        Toast.LENGTH_LONG).show();
                return true;
            } catch (Throwable ignoredToo) {
                return false;
            }
        }
    }

    /** Текст подсказки после открытия спецвозможностей. */
    static String hint(Context context) {
        String label;
        try {
            label = context.getString(R.string.lock_service_label);
        } catch (Throwable t) {
            label = "Doxaiz — Панель ОЗУ и блокировка";
        }
        return "Включите «" + label + "» в списке служб. Если система пишет "
                + "«Настройки с ограниченным доступом», проверьте в сведениях о Doxaiz, "
                + "есть ли пункт «" + RESTRICTED_SETTINGS_TITLE + "»; его наличие зависит "
                + "от Android и прошивки.";
    }

    private static void toast(Context context, String why) {
        String text = (why == null || why.isEmpty())
                ? hint(context)
                : why + ": включите службу Doxaiz в списке";
        try {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {
        }
    }
}
