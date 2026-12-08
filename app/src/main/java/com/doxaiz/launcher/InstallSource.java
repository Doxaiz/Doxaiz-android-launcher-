package com.doxaiz.launcher;

import android.content.Context;
import android.content.pm.InstallSourceInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;

/**
 * Откуда приложение установлено — и что из этого следует для ограниченных настроек.
 *
 * <h3>Зачем это нужно</h3>
 * Android 13+ может ограничить включение чувствительных функций для приложения,
 * установленного из локального/скачанного APK. Источник установки помогает
 * показать подходящую подсказку, но сам по себе не подтверждает состояние
 * ограничения.
 *
 * <h3>Почему проверка — эвристика</h3>
 * Публичного API «приложение ограничено» нет: Android закрывает чтение этого
 * app-op обычным приложениям. {@code InstallSourceInfo} сообщает имена
 * установщика/инициатора и, начиная с API 33, общую категорию источника. Нулевые
 * имена могут означать ADB, системную установку или просто отсутствие метаданных;
 * поэтому они не считаются доказательством установки через ADB. В интерфейсе
 * неизвестный источник не превращается в обещание, что ограничений нет.
 */
final class InstallSource {

    /** Источник явно помечен как магазин приложений. */
    static final int SOURCE_STORE = 1;
    /** Похоже на ручную установку APK; Android 13+ может применить ограничение. */
    static final int SOURCE_SIDELOAD = 2;
    /** Метаданных недостаточно, чтобы определить источник или статус ограничения. */
    static final int SOURCE_UNKNOWN = 3;

    /** Известные package ID магазинов; имя пакета не подтверждает состояние app-op. */
    private static final String[] STORE_PACKAGES = {
            "com.android.vending",                  // Google Play
            "com.huawei.appmarket",
            "com.sec.android.app.samsungapps",
            "com.xiaomi.market",
            "com.oppo.market",
            "com.heytap.market",
            "com.bbk.appstore",
            "com.amazon.venezia",
            "org.fdroid.fdroid"
    };

    private InstallSource() {
    }

    /** Источник установки этого приложения. */
    // То же, что и в {@link #classify(String, String, String)}: константа
    // PACKAGE_SOURCE_UNSPECIFIED встраивается в class-файл на этапе компиляции,
    // поэтому обращения к полю платформы в рантайме нет и на API 30–32 это
    // безопасно. См. AUDIT §72.
    @android.annotation.SuppressLint("InlinedApi")
    static int detect(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return SOURCE_UNKNOWN;
        }
        try {
            PackageManager pm = context.getPackageManager();
            InstallSourceInfo info = pm.getInstallSourceInfo(context.getPackageName());
            if (info == null) return SOURCE_UNKNOWN;
            int packageSource = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    ? info.getPackageSource()
                    : PackageInstaller.PACKAGE_SOURCE_UNSPECIFIED;
            return classify(info.getInstallingPackageName(),
                    info.getInitiatingPackageName(),
                    info.getOriginatingPackageName(),
                    packageSource);
        } catch (Throwable t) {
            Diagnostics.record("InstallSource.detect", t);
            return SOURCE_UNKNOWN;
        }
    }

    /**
     * Классификация метаданных установщика для API 30–32 и JVM-тестов.
     *
     * <p>Lint помечает {@code PACKAGE_SOURCE_UNSPECIFIED} как поле из API 33, но
     * это {@code static final int}, то есть константа времени компиляции: javac
     * встраивает её значение в наш class-файл, обращения к полю платформы в
     * рантайме не происходит, и на API 26 падать нечему. Официальное описание
     * проверки InlinedApi говорит ровно это: такие константы «копируются в
     * class-файлы вместо ссылки, поэтому значение доступно и на старых
     * устройствах». См. AUDIT §72.
     */
    @android.annotation.SuppressLint("InlinedApi")
    static int classify(String installing, String initiating, String originating) {
        return classify(installing, initiating, originating,
                PackageInstaller.PACKAGE_SOURCE_UNSPECIFIED);
    }

    /**
     * Чистая классификация метаданных InstallSourceInfo.
     *
     * <p>Категория источника доступна с API 33. Для API 30–32 можно распознать
     * известные магазины по имени пакета, но прочие имена не доказывают ручную
     * установку. Неизвестные или пустые данные остаются UNKNOWN, а не превращаются
     * ни в сайдлоад, ни в утверждение «это точно ADB».
     */
    static int classify(String installing, String initiating, String originating,
                        int packageSource) {
        if (isStore(installing) || isStore(initiating)
                || packageSource == PackageInstaller.PACKAGE_SOURCE_STORE) {
            return SOURCE_STORE;
        }
        if (packageSource == PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE
                || packageSource == PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE) {
            return SOURCE_SIDELOAD;
        }
        if (packageSource == PackageInstaller.PACKAGE_SOURCE_OTHER) {
            return SOURCE_UNKNOWN;
        }
        // Наличие имени установщика/инициатора само по себе не говорит, что это
        // APK из браузера: это может быть OEM-магазин, системный посредник или
        // другая схема установки. Неизвестный пакет оставляем неизвестным.
        return SOURCE_UNKNOWN;
    }

    private static boolean isStore(String pkg) {
        if (pkg == null) return false;
        for (String store : STORE_PACKAGES) {
            if (store.equals(pkg)) return true;
        }
        return false;
    }

    /** Что сказать человеку о доступных метаданных — не о фактическом app-op. */
    static String explain(int source) {
        switch (source) {
            case SOURCE_STORE:
                return "Источник установки указан как магазин. Если Android всё равно "
                        + "показывает серый переключатель, откройте сведения о Doxaiz "
                        + "и проверьте ограниченные настройки вручную.";
            case SOURCE_SIDELOAD:
                return "Источник похож на локальный или скачанный APK. На Android 13+ "
                        + "такой путь может ограничить спецвозможности. Сам статус "
                        + "ограничения обычное приложение прочитать не может; если "
                        + "переключатель серый, откройте сведения о Doxaiz и разрешите "
                        + "ограниченные настройки.";
            case SOURCE_UNKNOWN:
            default:
                return "Доступных данных недостаточно, чтобы определить категорию "
                        + "источника или статус ограничения. Имена установщика и инициатора "
                        + "сами по себе не доказывают установку ни через ADB, ни из APK. "
                        + "Если переключатель серый, откройте сведения о Doxaiz и проверьте "
                        + "ограниченные настройки.";
        }
    }

    /** Короткая пометка для экрана настроек. */
    static String label(int source) {
        switch (source) {
            case SOURCE_STORE:
                return "источник: магазин";
            case SOURCE_SIDELOAD:
                return "источник похож на APK-файл";
            default:
                return "источник/статус неизвестен";
        }
    }
}
