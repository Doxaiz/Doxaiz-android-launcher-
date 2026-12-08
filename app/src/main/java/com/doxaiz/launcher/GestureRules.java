package com.doxaiz.launcher;

/**
 * Чистые правила жестов каталога и Quick Shade, проверяемые без телефона.
 *
 * Зачем отдельный класс: логика «каталог закрывается свайпом вниз» жила прямо
 * в {@code MainActivity.dispatchTouchEvent} и зависела от координат ACTION_DOWN.
 * Каталог открывается свайпом вверх по рабочему столу — то есть жест начался,
 * когда экран каталога ещё не был активен, и его ACTION_DOWN ушёл в ветку
 * рабочего стола. Ветка каталога видела только ACTION_MOVE с уже нулевыми
 * стартовыми координатами, и дельта получалась равной всему экрану: контейнер
 * уезжал вниз и каталог закрывался тем же движением, которым его открыли.
 *
 * Отсюда правило: закрывать каталог свайпом вниз можно только жестом,
 * который НАЧАЛСЯ на экране каталога (armed). Всё остальное — не закрытие.
 * Правило вынесено в статический метод, чтобы его проверял обычный JVM-тест.
 */
final class GestureRules {

    /** Множитель наклона: вниз считается только заметно вертикальный жест. */
    static final float DOWN_DRAG_DIRECTION_RATIO = 1.4f;

    /** Минимальная длина жеста вниз в dp, ниже которой это ещё не закрытие. */
    static final float DOWN_DRAG_MIN_DP = 22f;

    private GestureRules() {
    }

    /**
     * Можно ли начать интерактивное закрытие каталога свайпом вниз.
     *
     * @param armed       жест начался на экране каталога (был ACTION_DOWN в его ветке)
     * @param dy          смещение пальца по вертикали, px (вниз — положительное)
     * @param dx          смещение пальца по горизонтали, px (по модулю)
     * @param slopPx      системный touch slop в px
     * @param minPx       минимальная длина движения в px (22dp), ниже — не закрытие
     * @param inTopHeader жест начался в верхней шапке каталога
     * @param listAtTop   список приложений прокручен в самое начало
     * @return true — можно тянуть каталог вниз и закрыть его
     */
    static boolean allowsDrawerDragDown(boolean armed, float dy, float dx,
                                        float slopPx, float minPx,
                                        boolean inTopHeader, boolean listAtTop) {
        if (!armed) return false;
        if (dy <= 0f) return false;
        if (dy <= Math.max(slopPx * DOWN_DRAG_DIRECTION_RATIO, minPx)) return false;
        if (dy <= Math.abs(dx) * DOWN_DRAG_DIRECTION_RATIO) return false;
        return inTopHeader || listAtTop;
    }

    /**
     * Пора ли считать жест вверх сработавшим (открытие каталога, второе
     * приложение иконки, жест вниз).
     *
     * @param dy       смещение пальца по вертикали, px (вверх — отрицательное)
     * @param dx       смещение пальца по горизонтали, px (по модулю)
     * @param slopPx   системный touch slop в px
     * @param minUpPx  минимальная длина жеста, px
     */
    static boolean isVerticalSwipe(float dy, float dx, float slopPx, float minUpPx) {
        float need = Math.max(slopPx * 1.6f, minUpPx);
        return Math.abs(dy) > need && Math.abs(dy) > Math.abs(dx) * 1.35f;
    }

    /**
     * Не обрабатываем жест лаунчера, начавшийся в строке состояния: её свайп
     * зарезервирован за SystemUI. Иначе один и тот же pull-down может открыть
     * системную шторку и собственную панель лаунчера одновременно.
     */
    static boolean startsBelowStatusBar(float startY, float statusBarBottomPx, float safetyPx) {
        float reservedTop = Math.max(0f, statusBarBottomPx) + Math.max(0f, safetyPx);
        return startY >= reservedTop;
    }

    /** Проверяет, начался ли касательный жест внутри нижней зоны заданного окна/вью. */
    static boolean startsInBottomDismissZone(float startY, float bottom, float zoneHeight) {
        if (bottom <= 0f || zoneHeight <= 0f) return false;
        return startY >= bottom - zoneHeight && startY <= bottom;
    }

    /**
     * Разрешает закрыть панель Quick Shade свайпом вверх, не перехватывая
     * прокрутку списка. Внизу панели жест закрытия доступен всегда; над ним —
     * только если вложенный список уже был в конце на ACTION_DOWN (не после
     * прокрутки до конца тем же самым свайпом).
     */
    static boolean shouldDismissShadeOnSwipeUp(boolean startedInDismissZone,
                                                boolean contentAtBottom,
                                                float dy, float dx,
                                                float slopPx, float minSwipePx) {
        float need = Math.max(Math.max(0f, slopPx) * 1.8f, Math.max(0f, minSwipePx));
        if (dy >= -need) return false;
        if (Math.abs(dy) <= Math.abs(dx) * 1.35f) return false;
        return startedInDismissZone || contentAtBottom;
    }
}
