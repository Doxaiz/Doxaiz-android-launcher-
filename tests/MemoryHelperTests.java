package com.doxaiz.launcher;

/** Pure safety and result-message checks for the best-effort RAM cleanup path. */
public final class MemoryHelperTests {

    private static int n;

    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        n++;
    }

    public static void main(String[] args) {
        check(MemoryHelper.clampFreeToTotal(-1L, 100L) == 0L,
                "negative available memory clamps to zero");
        check(MemoryHelper.clampFreeToTotal(140L, 100L) == 100L,
                "available memory cannot exceed a known total");
        check(MemoryHelper.clampFreeToTotal(25L, 0L) == 25L,
                "unknown total preserves non-negative available memory");

        check(MemoryHelper.isSafeToTrimPackage("com.example.app", "com.doxaiz.launcher"),
                "ordinary third-party package can be requested for cleanup");
        check(!MemoryHelper.isSafeToTrimPackage("com.doxaiz.launcher", "com.doxaiz.launcher"),
                "the launcher is never cleaned");
        check(!MemoryHelper.isSafeToTrimPackage("com.android.systemui", "com.doxaiz.launcher"),
                "System UI is protected");
        check(MemoryHelper.canRequestOtherAppBackgroundStop(33),
                "Android 13 can receive best-effort background-stop requests");
        check(!MemoryHelper.canRequestOtherAppBackgroundStop(34),
                "Android 14 blocks cross-app background-stop requests");
        check(!MemoryHelper.canRequestOtherAppBackgroundStop(35),
                "later Android versions keep the restriction");
        java.util.Set<String> locked = new java.util.HashSet<>();
        locked.add("com.example.locked");
        check(!MemoryHelper.isSafeToTrimPackage(
                        "com.example.locked", "com.doxaiz.launcher", locked),
                "user-locked recents stay protected");

        String platformBlocked = MemoryHelper.formatBoostMessage("1 ГБ", 0, true, 0);
        check(platformBlocked.contains("Android 14+: завершение чужих фоновых процессов запрещено"),
                "Android 14+ restriction is explicit");
        check(!platformBlocked.contains("освобождено") && !platformBlocked.contains("очищено"),
                "platform restriction never claims RAM was freed");

        String requested = MemoryHelper.formatBoostMessage("700 МБ", 3, false, 1);
        check(requested.contains("Запросы завершения отправлены: 3"),
                "requests are not falsely described as confirmed kills");
        check(requested.contains("Защищено: 1"), "locked package count is reported");
        String none = MemoryHelper.formatBoostMessage("700 МБ", 0, false, 0);
        check(none.contains("Процессы для запроса не найдены"),
                "empty cleanup reports that nothing was available");
        check(none.contains("Доступно ОЗУ: 700 МБ"),
                "message reports a current snapshot, not a claimed increase");

        System.out.println("MEMORY_HELPER_TESTS=" + n);
    }
}
