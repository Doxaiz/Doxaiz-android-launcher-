package com.doxaiz.launcher;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Environment;
import android.os.Process;
import android.os.StatFs;
import android.text.format.Formatter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Считывает текущее состояние ОЗУ (занято / доступно / всего) и встроенной памяти устройства
 * без дополнительных разрешений и фоновых процессов.
 */
public final class MemoryHelper {

    public static final class Snapshot {
        public final long ramUsed;
        public final long ramFree;
        public final long ramTotal;
        public final int ramUsedPercent;

        public final long storageUsed;
        public final long storageFree;
        public final long storageTotal;
        public final int storageUsedPercent;

        public final String ramUsedStr;
        public final String ramFreeStr;
        public final String ramTotalStr;
        public final String ramShortText;
        public final String storageShortText;
        public final String oneLineSummary;
        public final String recentsHeadline;
        public final String recentsSubline;

        public Snapshot(
                long ramUsed, long ramFree, long ramTotal, int ramUsedPercent,
                long storageUsed, long storageFree, long storageTotal, int storageUsedPercent,
                String ramUsedStr, String ramFreeStr, String ramTotalStr,
                String ramShortText, String storageShortText, String oneLineSummary,
                String recentsHeadline, String recentsSubline
        ) {
            this.ramUsed = ramUsed;
            this.ramFree = ramFree;
            this.ramTotal = ramTotal;
            this.ramUsedPercent = ramUsedPercent;
            this.storageUsed = storageUsed;
            this.storageFree = storageFree;
            this.storageTotal = storageTotal;
            this.storageUsedPercent = storageUsedPercent;
            this.ramUsedStr = ramUsedStr;
            this.ramFreeStr = ramFreeStr;
            this.ramTotalStr = ramTotalStr;
            this.ramShortText = ramShortText;
            this.storageShortText = storageShortText;
            this.oneLineSummary = oneLineSummary;
            this.recentsHeadline = recentsHeadline;
            this.recentsSubline = recentsSubline;
        }
    }

    private MemoryHelper() {}

    /** Защита от прошивок с zRAM / виртуальным расширением ОЗУ, где avail может кратковременно превысить total. */
    static long clampFreeToTotal(long freeBytes, long totalBytes) {
        long safeTotal = Math.max(0L, totalBytes);
        long safeFree = Math.max(0L, freeBytes);
        return (safeTotal > 0L) ? Math.min(safeTotal, safeFree) : safeFree;
    }

    public static Snapshot read(Context context) {
        long ramTotal = 0L;
        long ramFree = 0L;
        long ramUsed = 0L;
        int ramPct = 0;

        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                ramTotal = Math.max(0L, mi.totalMem);
                ramFree = clampFreeToTotal(mi.availMem, ramTotal);
                ramUsed = Math.max(0L, ramTotal - ramFree);
                if (ramTotal > 0L) {
                    ramPct = (int) Math.max(0, Math.min(100, (ramUsed * 100L) / ramTotal));
                }
            }
        } catch (Throwable ignored) {
        }

        long stTotal = 0L;
        long stFree = 0L;
        long stUsed = 0L;
        int stPct = 0;

        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
            stTotal = Math.max(0L, stat.getTotalBytes());
            stFree = clampFreeToTotal(stat.getAvailableBytes(), stTotal);
            stUsed = Math.max(0L, stTotal - stFree);
            if (stTotal > 0L) {
                stPct = (int) Math.max(0, Math.min(100, (stUsed * 100L) / stTotal));
            }
        } catch (Throwable ignored) {
        }

        String ramUsedStr = fmt(context, ramUsed);
        String ramFreeStr = fmt(context, ramFree);
        String ramTotalStr = fmt(context, ramTotal);
        String stFreeStr = fmt(context, stFree);
        String stTotalStr = fmt(context, stTotal);

        String ramShort = ramUsedStr + " / своб. " + ramFreeStr;
        String stShort = "своб. " + stFreeStr + " / " + stTotalStr;
        String summary = "ОЗУ: занято " + ramUsedStr + " • доступно " + ramFreeStr
                + "  •  Память: своб. " + stFreeStr;
        String recentsHead = "Занято " + ramUsedStr + "  |  Доступно " + ramFreeStr + " из " + ramTotalStr;
        String recentsSub = "Занято " + ramUsedStr + " • Доступно " + ramFreeStr;

        return new Snapshot(
                ramUsed, ramFree, ramTotal, ramPct,
                stUsed, stFree, stTotal, stPct,
                ramUsedStr, ramFreeStr, ramTotalStr,
                ramShort, stShort, summary,
                recentsHead, recentsSub
        );
    }

    public static final class BoostResult {
        public final long ramFreeAfter;
        /** Number of calls that returned without throwing; Android does not confirm process termination. */
        public final int requestedCount;
        /** True when Android 14+ prevents this target-36 launcher from stopping other apps. */
        public final boolean blockedByPlatform;
        public final String message;

        public BoostResult(long ramFreeAfter, int requestedCount,
                           boolean blockedByPlatform, String message) {
            this.ramFreeAfter = ramFreeAfter;
            this.requestedCount = requestedCount;
            this.blockedByPlatform = blockedByPlatform;
            this.message = message;
        }
    }

    public static BoostResult boostRam(Context context, List<AppEntry> installedApps) {
        return boostRam(context, installedApps, null);
    }

    /**
     * Best-effort requests to terminate background processes on Android versions
     * that permit it. Android 14+ with target SDK 34+ blocks stopping other apps;
     * this method then reports only the current available-RAM snapshot.
     */
    public interface BoostCallback {
        void onBoostFinished(BoostResult result);
    }

    /** Initialized only for async calls, so pure policy tests do not load Android's Handler stub. */
    private static final class MainThreadHandler {
        static final android.os.Handler INSTANCE =
                new android.os.Handler(android.os.Looper.getMainLooper());
    }

    private static void postBoostResult(BoostCallback callback, BoostResult result) {
        if (callback == null) return;
        MainThreadHandler.INSTANCE.post(() -> callback.onBoostFinished(result));
    }

    public static void boostRamAsync(
            final Context context,
            final List<AppEntry> installedApps,
            final Set<String> lockedPackages,
            final BoostCallback callback
    ) {
        if (context == null) {
            postBoostResult(callback, new BoostResult(0L, 0, false,
                    "Не удалось получить контекст для очистки ОЗУ"));
            return;
        }
        final Context applicationContext = context.getApplicationContext();
        final Context appCtx = applicationContext != null ? applicationContext : context;
        // Make immutable call-time snapshots: repository reloads must not mutate
        // the inputs while the worker traverses them.
        final List<AppEntry> appSnapshot = installedApps == null
                ? null : new ArrayList<>(installedApps);
        final Set<String> lockedSnapshot = lockedPackages == null
                ? null : new HashSet<>(lockedPackages);
        Thread worker = new Thread(() -> {
            try {
                // Process.setThreadPriority affects the calling thread. Keep it
                // inside run(); calling it before start() lowers the UI thread.
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            } catch (Throwable ignored) {
            }
            final BoostResult result;
            try {
                result = boostRam(appCtx, appSnapshot, lockedSnapshot);
            } catch (Throwable ignored) {
                postBoostResult(callback, new BoostResult(0L, 0, false,
                        "Не удалось выполнить очистку ОЗУ"));
                return;
            }
            postBoostResult(callback, result);
        }, "doxaiz-ram-boost");
        worker.setDaemon(true);
        worker.start();
    }

    public static BoostResult boostRam(Context context, List<AppEntry> installedApps, Set<String> lockedPackages) {
        if (context == null) {
            return new BoostResult(0L, 0, false,
                    "Не удалось получить контекст для очистки ОЗУ");
        }
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) {
            return new BoostResult(0L, 0, false,
                    "Диспетчер памяти Android недоступен");
        }

        // Apps targeting API 34+ cannot terminate other apps' background processes
        // on Android 14+. Do not make futile calls or imply that this is a RAM cleaner.
        boolean blockedByPlatform = !canRequestOtherAppBackgroundStop(
                android.os.Build.VERSION.SDK_INT);
        if (blockedByPlatform) {
            long freeAfter = readAvailableRam(am);
            int lockedCount = (lockedPackages != null) ? lockedPackages.size() : 0;
            String msg = formatBoostMessage(fmt(context, freeAfter), 0, true, lockedCount);
            return new BoostResult(freeAfter, 0, true, msg);
        }

        String selfPkg = context.getPackageName();
        Set<String> targets = new HashSet<>();

        // 1) Приложения с активными фоновыми службами из NotificationListener
        for (String bgPkg : DoxaizNotificationService.snapshotBackgroundApps().keySet()) {
            if (isSafeToTrimPackage(bgPkg, selfPkg, lockedPackages)) {
                targets.add(bgPkg);
            }
        }
        // 1.5) Текущие запущенные процессы (где доступны системе)
        try {
            List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
            if (procs != null) {
                for (ActivityManager.RunningAppProcessInfo p : procs) {
                    if (p != null && p.pkgList != null) {
                        for (String pp : p.pkgList) {
                            if (isSafeToTrimPackage(pp, selfPkg, lockedPackages)) {
                                targets.add(pp);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        // 2) User apps; on Android versions where allowed, request termination of background processes.
        if (installedApps != null) {
            for (AppEntry e : installedApps) {
                if (e != null && !e.isSystemApp && isSafeToTrimPackage(e.packageName, selfPkg, lockedPackages)) {
                    targets.add(e.packageName);
                }
            }
        } else {
            try {
                android.content.pm.PackageManager pm = context.getPackageManager();
                List<android.content.pm.ApplicationInfo> apps = pm.getInstalledApplications(0);
                if (apps != null) {
                    for (android.content.pm.ApplicationInfo ai : apps) {
                        if (ai == null) continue;
                        boolean isSys = (ai.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
                        if (!isSys && isSafeToTrimPackage(ai.packageName, selfPkg, lockedPackages)) {
                            targets.add(ai.packageName);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        int requested = 0;
        for (String pkg : targets) {
            try {
                am.killBackgroundProcesses(pkg);
                requested++;
            } catch (Throwable ignored) {
            }
        }

        long freeAfter = readAvailableRam(am);
        int lockedCount = (lockedPackages != null) ? lockedPackages.size() : 0;
        String msg = formatBoostMessage(fmt(context, freeAfter), requested, false, lockedCount);
        return new BoostResult(freeAfter, requested, false, msg);
    }

    private static long readAvailableRam(ActivityManager am) {
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        return clampFreeToTotal(info.availMem, info.totalMem);
    }

    static boolean canRequestOtherAppBackgroundStop(int sdkInt) {
        return sdkInt < android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE;
    }

    static boolean isSafeToTrimPackage(String pkg, String selfPkg) {
        return isSafeToTrimPackage(pkg, selfPkg, null);
    }

    static boolean isSafeToTrimPackage(String pkg, String selfPkg, Set<String> lockedPackages) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(selfPkg)) return false;
        if (lockedPackages != null && lockedPackages.contains(pkg)) return false;
        String low = pkg.toLowerCase(Locale.ROOT);
        if (low.equals("android")
                || low.startsWith("com.android.systemui")
                || low.startsWith("com.android.phone")
                || low.startsWith("com.android.providers")
                || low.equals("com.android.bluetooth")
                || low.equals("com.android.deskclock")
                || low.equals("com.google.android.gms")
                // Не трогаем системный хост-лаунчер (отвечает за жесты и Recents на Android 14 / XOS)
                || low.equals("com.transsion.xoslauncher")
                || low.equals("com.transsion.hilauncher")
                || low.equals("com.transsion.launcher")
                // Не убиваем системную клавиатуру (убирает лаг первого ввода)
                || low.contains("inputmethod")
                || low.contains("gboard")
                || low.contains("latinime")) {
            return false;
        }
        return true;
    }

    static String formatBoostMessage(String freeAfterStr, int requestedCount,
                                     boolean blockedByPlatform, int lockedCount) {
        String base;
        if (blockedByPlatform) {
            base = "Android 14+: завершение чужих фоновых процессов запрещено"
                    + " • Доступно ОЗУ: " + freeAfterStr;
        } else if (requestedCount > 0) {
            base = "Запросы завершения отправлены: " + requestedCount
                    + " • Доступно ОЗУ: " + freeAfterStr;
        } else {
            base = "Процессы для запроса не найдены"
                    + " • Доступно ОЗУ: " + freeAfterStr;
        }
        if (lockedCount > 0) {
            return base + " • Защищено: " + lockedCount;
        }
        return base;
    }

    private static String fmt(Context context, long bytes) {
        if (bytes <= 0L) return "—";
        try {
            return Formatter.formatShortFileSize(context, bytes);
        } catch (Throwable t) {
            double gb = bytes / (1024.0 * 1024.0 * 1024.0);
            return String.format(Locale.getDefault(), "%.1f ГБ", gb);
        }
    }
}
