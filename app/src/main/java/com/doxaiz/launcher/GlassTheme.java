package com.doxaiz.launcher;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

/**
 * Центральная система тем Doxaiz: палитры отличаются не только акцентом, но и тоном поверхностей.
 * - Графит: матовый сланец, стальной синий и мята.
 * - Порцелан: тёплая светлая поверхность, чернильный текст и индиго.
 * - Сакура: ночная слива, лепестковый розовый и мягкий нефрит с восточными уголками.
 * - Киберпанк: чернильный индиго, ультрафиолет, лайм и угловые HUD-скобы.
 */
public final class GlassTheme {
    // Живые цвета активного стиля (обновляются синхронно при вызове GlassTheme.create(...))
    public static volatile int ACTIVE_STYLE      = Prefs.STYLE_CLASSIC_DARK;
    public static volatile boolean ORNAMENTS_ON  = false;

    // Начальные значения соответствуют «Графиту»; createResolved() переключает весь набор атомарно по теме.
    public static volatile int SHADE_BG          = 0xFF0C1116;
    public static volatile int POPUP_BG          = 0xFF171D23;
    public static volatile int SURFACE_ELEVATED  = 0xFF20272F;
    public static volatile int TILE_ACTIVE_BLUE  = 0xFF315C92;
    public static volatile int TILE_ACTIVE_GREEN = 0xFF276247;
    public static volatile int TILE_INACTIVE     = 0xFF252C32;
    public static volatile int TILE_SUB_BG       = 0xFF333B43;
    /** Fixed page-marker colors with a dark plate/outline for arbitrary wallpapers. */
    public static final int PAGE_INDICATOR_PLATE = 0xE60B1016;
    public static final int PAGE_INDICATOR_BORDER = 0x99000000;
    public static final int PAGE_HOME_BORDER = 0xCCFFFFFF;
    /** Bright marker used on the dark wallpaper-label pill, independent of palette surfaces. */
    public static final int WALLPAPER_NEW_APP_MARKER = 0xFF97EAB0;
    public static volatile int NOTIF_CARD        = 0xFF1D242A;
    public static volatile int SLIDER_TRACK      = 0xFF252D35;
    public static volatile int SLIDER_FILL       = 0xFFF0F4F7;
    public static volatile int ACCENT_BLUE       = 0xFF91BCEB;
    public static volatile int ACCENT_GREEN      = 0xFF8AD0A7;
    public static volatile int ACCENT_RED        = 0xFFFF8585;
    public static volatile int ACCENT_AMBER      = 0xFFEFC46E;
    /**
     * Полупрозрачная подложка акцентного действия (плашка «Отменить»,
     * чип стопки, поле быстрого ответа). В отличие от старого синего литерала
     * подложка теперь меняет оттенок вместе с активной темой.
     */
    public static volatile int ACCENT_SOFT_BG    = 0x3091BCEB;
    public static volatile int SWITCH_ON         = 0xFF358461;
    public static volatile int SWITCH_OFF        = 0xFF3D4851;
    /**
     * Кружок выключенного переключателя: светлый на тёмных стилях и тёмный
     * на светлой палитре (см. LIGHT_SURFACES в начале createResolved()).
     */
    public static volatile int SWITCH_THUMB      = 0xFFF7F8FA;
    /**
     * Поверхности шторки светлые (тема «Порцелан»). Используется в местах,
     * где исторически текст и иконки красились белым литералом.
     */
    public static volatile boolean LIGHT_SURFACES  = false;

    /** Цвет текста и глифов поверх ярких тематических заливок. */
    public static int accentForegroundColor() {
        return LIGHT_SURFACES ? 0xFFFFFFFF : 0xFF18181B;
    }

    /** Карточки, поля поиска и строки внутри шторки. */
    public static volatile int SHADE_CARD        = 0xFF171E24;
    /** Поле ввода / неактивная круглая кнопка на шторке. */
    public static volatile int SHADE_FIELD       = 0xFF20272D;
    /** Выключенная круглая плитка быстрых действий. */
    public static volatile int SHADE_TILE_OFF    = 0xFF2B3238;
    /** Цвет подписи на мягкой акцентной подложке; на каждом стиле свой. */
    public static volatile int ACCENT_BLUE_ON_SOFT = 0xFFA6C9EF;
    public static volatile int TEXT_PRIMARY      = 0xFFF2F5F7;
    public static volatile int TEXT_SECONDARY    = 0xD0D6E0E8;
    public static volatile int TEXT_MUTED        = 0xC0B7C1CB;
    public static volatile int DIVIDER           = 0x263D4B58;
    public static volatile int ORNAMENT_COLOR    = 0x00000000;
    public static volatile int ORNAMENT_ACCENT   = 0x00000000;
    public static volatile int GOLD_ACCENT       = 0xFFEFC46E;
    public static volatile int FOLDER_SCRIM      = 0xE606080C;
    public static volatile int DRAWER_SEARCH_BG  = 0xFF1B2228;
    public static volatile int CARD_BORDER_LIVE  = 0x2FB2C1CE;

    public final int styleMode;
    public final boolean ornamentsEnabled;
    public final int homeScrimColor;
    public final int overlayBgColor;
    public final int cardBgColor;
    public final int cardBorderColor;
    /**
     * Не подключены: ни одно место в репозитории не читает эти два поля
     * (проверено поиском по всем .java, включая тесты). Поверхности папок
     * сейчас берут литералы — {@code 0xCC232328} для сквиркла иконки папки и
     * {@code 0x4432343C} для плитки «+ Добавить» в MainActivity, — а не палитру.
     * Контраст от этого не страдает: обе поверхности лежат за FOLDER_SCRIM
     * (86–90 % непрозрачности), худший случай на белых обоях 11,76:1.
     * Поля оставлены и помечены, чтобы читатель палитры не считал папки
     * тематическими; удаление требует правки конструктора в четырёх палитрах.
     * См. docs/maintenance/AUDIT.md §59, находка F-25.
     */
    public final int folderBgColor;
    public final int folderBorderColor;
    public final int pillBgColor;
    public final int pillBorderColor;
    public final int chipInactiveBg;
    public final int chipActiveBg;
    public final int chipActiveBorder;
    public final int chipActiveText;
    public final int dialogBgColor;
    public final int dialogBorderColor;
    public final int dividerColor;
    public final int textPrimary;
    public final int textSecondary;
    public final int textHint;
    public final int accentColor;
    public final int accentSoftBg;
    public final int dotActiveColor;
    public final int dotInactiveColor;
    public final int statusOkColor;
    public final int dangerColor;
    public final int switchTrackOff;
    public final int switchTrackOn;
    public final int switchThumb;
    public final int ornamentColor;
    /**
     * Не читается: палитры передают сюда статический {@code ORNAMENT_ACCENT},
     * но потребители декоративных рамок берут тот же статик напрямую, а не
     * поле экземпляра. Вместе с {@code folderBgColor} и {@code folderBorderColor}
     * это 3 из 31 {@code public final int} поля палитры без читателей (§59, F-25).
     */
    public final int ornamentAccentColor;
    public final int sectionIconColor;

    private GlassTheme(
            int styleMode,
            boolean ornamentsEnabled,
            int homeScrimColor,
            int overlayBgColor,
            int cardBgColor,
            int cardBorderColor,
            int folderBgColor,
            int folderBorderColor,
            int pillBgColor,
            int pillBorderColor,
            int chipInactiveBg,
            int chipActiveBg,
            int chipActiveBorder,
            int chipActiveText,
            int dialogBgColor,
            int dialogBorderColor,
            int dividerColor,
            int textPrimary,
            int textSecondary,
            int textHint,
            int accentColor,
            int accentSoftBg,
            int dotActiveColor,
            int dotInactiveColor,
            int statusOkColor,
            int dangerColor,
            int switchTrackOff,
            int switchTrackOn,
            int switchThumb,
            int ornamentColor,
            int ornamentAccentColor,
            int sectionIconColor
    ) {
        this.styleMode = styleMode;
        this.ornamentsEnabled = ornamentsEnabled;
        this.homeScrimColor = homeScrimColor;
        this.overlayBgColor = overlayBgColor;
        this.cardBgColor = cardBgColor;
        this.cardBorderColor = cardBorderColor;
        this.folderBgColor = folderBgColor;
        this.folderBorderColor = folderBorderColor;
        this.pillBgColor = pillBgColor;
        this.pillBorderColor = pillBorderColor;
        this.chipInactiveBg = chipInactiveBg;
        this.chipActiveBg = chipActiveBg;
        this.chipActiveBorder = chipActiveBorder;
        this.chipActiveText = chipActiveText;
        this.dialogBgColor = dialogBgColor;
        this.dialogBorderColor = dialogBorderColor;
        this.dividerColor = dividerColor;
        this.textPrimary = textPrimary;
        this.textSecondary = textSecondary;
        this.textHint = textHint;
        this.accentColor = accentColor;
        this.accentSoftBg = accentSoftBg;
        this.dotActiveColor = dotActiveColor;
        this.dotInactiveColor = dotInactiveColor;
        this.statusOkColor = statusOkColor;
        this.dangerColor = dangerColor;
        this.switchTrackOff = switchTrackOff;
        this.switchTrackOn = switchTrackOn;
        this.switchThumb = switchThumb;
        this.ornamentColor = ornamentColor;
        this.ornamentAccentColor = ornamentAccentColor;
        this.sectionIconColor = sectionIconColor;
    }

    public static GlassTheme create(int opacityLevel) {
        return create(ACTIVE_STYLE, opacityLevel, ORNAMENTS_ON);
    }

    /**
     * Цвет границы для поверхностей, которые лежат поверх чужих приложений
     * (капсула Dynamic Bar, вырез камеры в её макете).
     *
     * {@link #DIVIDER} в светлой теме — тёмный полупрозрачный (0x1F0B1220): на
     * светлой поверхности он даёт 1,18:1, то есть границы не видно. Поэтому
     * здесь берётся cardBorderColor активного стиля — он рассчитан именно на
     * «граница видна на карточке». Метод статический и не читает Prefs, чтобы
     * значение можно было посчитать в JVM-тесте.
     */
    public static int borderOnElevatedSurface() {
        return createResolved(ACTIVE_STYLE, 1).cardBorderColor;
    }

    public static GlassTheme create(int styleMode, int opacityLevel, boolean ornamentsEnabled) {
        return createResolved(Prefs.sanitizeVisualStyle(styleMode), opacityLevel, ornamentsEnabled);
    }

    /**
     * Вариант по умолчанию: декоративные уголки включены (это же значение
     * возвращает {@code Prefs.isAnimeOrnamentsEnabled()}). Нужен тестам и тем
     * вызовам, которым важен только цвет.
     */
    static GlassTheme createResolved(int safeStyle, int opacityLevel) {
        return createResolved(safeStyle, opacityLevel, true);
    }

    /**
     * То же, что {@link #create(int, int, boolean)}, но принимает уже
     * нормализованный стиль и не трогает {@code Prefs} — поэтому считается
     * и в unit-тестах, где Android-классы недоступны.
     *
     * Видимость package-private: снаружи пользуйтесь {@code create(...)}.
     *
     * <h3>Про ornamentsRequested</h3>
     * Раньше третий аргумент {@code create(...)} молча игнорировался, а внутри
     * стояло жёсткое {@code false} — поэтому уголки «Сакуры» и HUD-скобы
     * «Киберпанка» не рисовались, хотя для них готовы цвета {@code ORNAMENT_*},
     * {@link AnimeStyleDrawable} и настройка {@code Prefs.isAnimeOrnamentsEnabled()}.
     * Теперь запрос уважается; у Графита и Порцелана декоративных рамок нет.
     */
    static GlassTheme createResolved(int safeStyle, int opacityLevel, boolean ornamentsRequested) {
        boolean orn = ornamentsRequested && safeStyle != 3;
        // Числа OPACITY_* продублированы: обращение к Prefs здесь сломало бы
        // расчёт в unit-тестах.
        int d = (opacityLevel == 0) ? -34 : (opacityLevel == 2 ? 32 : 0);

        int cardA = clampLocal(220 + d, 156, 250);
        int pillA = clampLocal(226 + d, 164, 252);
        int overlayA = clampLocal(238 + d / 3, 206, 252);

        ACTIVE_STYLE = safeStyle;
        ORNAMENTS_ON = orn;

        // Числа стилей намеренно захардкожены (Prefs.STYLE_* = 3/0/1/2):
        // так расчёт не зависит от Prefs и работает в unit-тестах.
        if (safeStyle == 3) { // STYLE_CLASSIC_LIGHT
            // Порцелан: тёплый фарфор, чернильный текст и спокойный индиго.
            SHADE_BG = 0xFFF7F4EC; POPUP_BG = 0xFFFFFEFA;
            SURFACE_ELEVATED = 0xFFF0ECE3; TILE_ACTIVE_BLUE = 0xFF2169CD;
            TILE_ACTIVE_GREEN = 0xFF167746; TILE_INACTIVE = 0xFFEAE5DA;
            TILE_SUB_BG = 0xFFDED6C9; NOTIF_CARD = 0xF2FFFEFA;
            SLIDER_TRACK = 0xFFD4D0C6; SLIDER_FILL = 0xFF2169CD;
            ACCENT_BLUE = 0xFF2169CD; ACCENT_GREEN = 0xFF167746;
            ACCENT_RED = 0xFFBD2737; ACCENT_AMBER = 0xFF8A5A00;
            ACCENT_SOFT_BG = 0x222169CD;
            SWITCH_ON = 0xFF167746; SWITCH_OFF = 0xFFCBC6BA;
            SWITCH_THUMB = 0xFF3C4654;
            TEXT_SECONDARY = 0xFF504A41;
            TEXT_MUTED = 0xFF60584E;
            DIVIDER = 0x1F352D20; ORNAMENT_COLOR = 0; ORNAMENT_ACCENT = 0;
            GOLD_ACCENT = 0xFF8A5A00; FOLDER_SCRIM = 0xDC050608;
            DRAWER_SEARCH_BG = 0xFFEDE9E0; CARD_BORDER_LIVE = 0x2D665B4D;
            LIGHT_SURFACES = true;
            TEXT_PRIMARY = 0xFF201E1A;
            SHADE_CARD    = 0xFFF1EEE6;
            SHADE_FIELD   = 0xFFE9E4D8;
            SHADE_TILE_OFF = 0xFFE2D9CA;
            ACCENT_BLUE_ON_SOFT = 0xFF174E9A;
            return new GlassTheme(
                    safeStyle, false,
                    argb(22, 0, 0, 0),
                    0xFFF7F4EC,
                    0xFFFFFEFA,
                    0xFFDED8CC,
                    0xE6F5F1E7,
                    0xFFD7D0C5,
                    0xFFF0ECE3,
                    0xFFD7D0C5,
                    0xFFEDE9E0,
                    0xFF2169CD,
                    0xFF2169CD,
                    0xFFFFFFFF,
                    0xFFFFFEFA,
                    0xFFDCD5C9,
                    0x1F352D20,
                    0xFF201E1A,
                    0xFF504A41,
                    0xFF625C53,
                    0xFF167746,
                    0x22167746,
                    0xFF2169CD,
                    argb(90, 32, 30, 26),
                    0xFF167746,
                    0xFFBD2737,
                    0xFFCBC6BA,
                    0xFF167746,
                    0xFFFFFFFF,
                    0, 0, 0xFF174E9A
            );
        }

        if (safeStyle == 1) { // STYLE_CYBER_ANIME
            LIGHT_SURFACES    = false;
            // Киберпанк: чернильный индиго, ультрафиолет и кислотный лайм.
            TEXT_PRIMARY      = 0xFFF7F5FF;
            SHADE_CARD        = 0xFF17172B;
            SHADE_FIELD       = 0xFF202039;
            SHADE_TILE_OFF    = 0xFF272641;
            ACCENT_BLUE_ON_SOFT = 0xFFD0C2FF;
            SHADE_BG          = 0xFF0B0B18;
            POPUP_BG          = 0xFF141426;
            SURFACE_ELEVATED  = 0xFF1B1C31;
            TILE_ACTIVE_BLUE  = 0xFF4D3C86;
            TILE_ACTIVE_GREEN = 0xFF3F6529;
            TILE_INACTIVE     = 0xFF18182B;
            TILE_SUB_BG       = 0xFF25243C;
            NOTIF_CARD        = 0xFF171728;
            SLIDER_TRACK      = 0xFF24243B;
            SLIDER_FILL       = 0xFFF3EEFF;
            ACCENT_BLUE       = 0xFFB9A0FF;
            ACCENT_GREEN      = 0xFFB7DB61;
            ACCENT_RED        = 0xFFFF7386;
            ACCENT_AMBER      = 0xFFFFD166;
            ACCENT_SOFT_BG    = 0x30B9A0FF;
            SWITCH_ON         = 0xFF6651A3;
            SWITCH_OFF        = 0xFF30304B;
            SWITCH_THUMB      = 0xFFF3EEFF;
            TEXT_SECONDARY    = 0xD4D8D4F5;
            TEXT_MUTED        = 0xC7B5B4D1;
            DIVIDER           = 0x3D9C7BFF;
            ORNAMENT_COLOR    = 0xB39C7BFF;
            ORNAMENT_ACCENT   = 0xCCB7DB61;
            GOLD_ACCENT       = 0xFFB7DB61;
            FOLDER_SCRIM      = 0xE6070713;
            DRAWER_SEARCH_BG  = 0xFF17172B;
            CARD_BORDER_LIVE  = 0x4D9C7BFF;

            return new GlassTheme(
                    safeStyle, orn,
                    argb(18, 8, 7, 20),
                    argb(overlayA, 11, 11, 24),
                    argb(cardA, 23, 22, 44),
                    argb(76, 156, 123, 255),
                    argb(clampLocal(206 + d, 148, 244), 19, 18, 38),
                    argb(96, 156, 123, 255),
                    argb(pillA, 25, 23, 47),
                    argb(78, 156, 123, 255),
                    argb(36, 158, 125, 255),
                    0xFF4E3A83,
                    0xFFB9A0FF,
                    0xFFFFFFFF,
                    argb(252, 16, 15, 34),
                    argb(84, 156, 123, 255),
                    0x3D9C7BFF,
                    0xFFF7F5FF,
                    0xD4D8D4F5,
                    0xC7B5B4D1,
                    0xFFB9A0FF,
                    0x30B9A0FF,
                    0xFFB7DB61,
                    argb(92, 205, 213, 235),
                    0xFFB7DB61,
                    0xFFFF7386,
                    0xFF30304B,
                    0xFF6651A3,
                    0xFFF3EEFF,
                    ORNAMENT_COLOR,
                    ORNAMENT_ACCENT,
                    0xFFB7DB61
            );
        }

        if (safeStyle == 2) { // STYLE_CLASSIC_DARK
            LIGHT_SURFACES    = false;
            // Графит: матовый сланец с холодным стальным синим и мягкой мятой.
            TEXT_PRIMARY      = 0xFFF2F5F7;
            SHADE_CARD        = 0xFF171E24;
            SHADE_FIELD       = 0xFF20272D;
            SHADE_TILE_OFF    = 0xFF2B3238;
            ACCENT_BLUE_ON_SOFT = 0xFFA6C9EF;
            cardA = clampLocal(216 + d, 152, 248);
            pillA = clampLocal(222 + d, 160, 250);
            overlayA = clampLocal(244 + d / 3, 212, 255);
            SHADE_BG          = 0xFF0C1116;
            POPUP_BG          = 0xFF171D23;
            SURFACE_ELEVATED  = 0xFF20272F;
            TILE_ACTIVE_BLUE  = 0xFF315C92;
            TILE_ACTIVE_GREEN = 0xFF276247;
            TILE_INACTIVE     = 0xFF252C32;
            TILE_SUB_BG       = 0xFF333B43;
            NOTIF_CARD        = 0xFF1D242A;
            SLIDER_TRACK      = 0xFF252D35;
            SLIDER_FILL       = 0xFFF0F4F7;
            ACCENT_BLUE       = 0xFF91BCEB;
            ACCENT_GREEN      = 0xFF8AD0A7;
            ACCENT_RED        = 0xFFFF8585;
            ACCENT_AMBER      = 0xFFEFC46E;
            ACCENT_SOFT_BG    = 0x3091BCEB;
            SWITCH_ON         = 0xFF358461;
            SWITCH_OFF        = 0xFF3D4851;
            SWITCH_THUMB      = 0xFFF7F8FA;
            TEXT_SECONDARY    = 0xD0D6E0E8;
            TEXT_MUTED        = 0xC0B7C1CB;
            DIVIDER           = 0x263D4B58;
            ORNAMENT_COLOR    = 0x00000000;
            ORNAMENT_ACCENT   = 0x00000000;
            GOLD_ACCENT       = 0xFFEFC46E;
            FOLDER_SCRIM      = 0xE606080C;
            DRAWER_SEARCH_BG  = 0xFF1B2228;
            CARD_BORDER_LIVE  = 0x2FB2C1CE;

            return new GlassTheme(
                    safeStyle, false,
                    argb(24, 0, 0, 0),
                    argb(overlayA, 12, 17, 22),
                    argb(cardA, 29, 35, 41),
                    argb(50, 178, 193, 207),
                    argb(clampLocal(204 + d, 146, 242), 26, 31, 36),
                    argb(68, 178, 193, 207),
                    argb(pillA, 31, 38, 44),
                    argb(58, 178, 193, 207),
                    argb(30, 255, 255, 255),
                    0xFF315C92,
                    0xFF84B8ED,
                    0xFFFFFFFF,
                    argb(252, 23, 28, 33),
                    argb(46, 178, 193, 207),
                    0x263D4B58,
                    0xFFF2F5F7,
                    0xD0D6E0E8,
                    0xC0B7C1CB,
                    0xFF91BCEB,
                    0x3091BCEB,
                    0xFF84B8ED,
                    argb(86, 230, 238, 244),
                    0xFF8AD0A7,
                    0xFFFF8585,
                    0xFF3D4851,
                    0xFF358461,
                    0xFFF7F8FA,
                    0,
                    0,
                    0xFF84B8ED
            );
        }

        LIGHT_SURFACES    = false;
        // Сакура: тёплая ночная слива, лепестковый розовый и приглушённый нефрит.
        TEXT_PRIMARY      = 0xFFFFF6F2;
        SHADE_CARD        = 0xFF281A23;
        SHADE_FIELD       = 0xFF30212B;
        SHADE_TILE_OFF    = 0xFF362833;
        ACCENT_BLUE_ON_SOFT = 0xFFF2A7C2;
        SHADE_BG          = 0xFF1B1018;
        POPUP_BG          = 0xFF281621;
        SURFACE_ELEVATED  = 0xFF31202C;
        TILE_ACTIVE_BLUE  = 0xFF843B5E;
        TILE_ACTIVE_GREEN = 0xFF286755;
        TILE_INACTIVE     = 0xFF261A23;
        TILE_SUB_BG       = 0xFF382B35;
        NOTIF_CARD        = 0xFF261923;
        SLIDER_TRACK      = 0xFF31242E;
        SLIDER_FILL       = 0xFFFFF2E9;
        ACCENT_BLUE       = 0xFFF0A4BE;
        ACCENT_GREEN      = 0xFF8AD3B3;
        ACCENT_RED        = 0xFFFF8A82;
        ACCENT_AMBER      = 0xFFE6BF74;
        ACCENT_SOFT_BG    = 0x30F0A4BE;
        SWITCH_ON         = 0xFF35806B;
        SWITCH_OFF        = 0xFF54434F;
        SWITCH_THUMB      = 0xFFFFF6F2;
        TEXT_SECONDARY    = 0xD4F4DEE5;
        TEXT_MUTED        = 0xCCD5BCC7;
        DIVIDER           = 0x29E6BF74;
        ORNAMENT_COLOR    = 0xB3E6BF74;
        ORNAMENT_ACCENT   = 0xCC8AD3B3;
        GOLD_ACCENT       = 0xFFE6BF74;
        FOLDER_SCRIM      = 0xE60C060B;
        DRAWER_SEARCH_BG  = 0xFF281923;
        CARD_BORDER_LIVE  = 0x4DE6BF74;

        return new GlassTheme(
                safeStyle, orn,
                argb(14, 12, 5, 9),
                argb(overlayA, 27, 15, 23),
                argb(cardA, 41, 24, 34),
                argb(70, 230, 167, 188),
                argb(clampLocal(206 + d, 148, 244), 36, 20, 29),
                argb(88, 230, 167, 188),
                argb(pillA, 45, 26, 38),
                argb(74, 230, 167, 188),
                argb(34, 255, 219, 231),
                0xFF843B5E,
                0xFFF0A4BE,
                0xFFFFFFFF,
                argb(252, 34, 19, 28),
                argb(80, 230, 167, 188),
                0x29E6BF74,
                0xFFFFF6F2,
                0xD4F4DEE5,
                0xCCD5BCC7,
                0xFFF0A4BE,
                0x30F0A4BE,
                0xFFE6BF74,
                argb(92, 255, 230, 220),
                0xFF8AD3B3,
                0xFFFF8A82,
                0xFF54434F,
                0xFF35806B,
                0xFFFFF6F2,
                ORNAMENT_COLOR,
                ORNAMENT_ACCENT,
                0xFFE6BF74
        );
    }

    /** Возвращает короткое русское название выбранной палитры. */
    public static String getStyleTitle(int styleMode) {
        switch (Prefs.sanitizeVisualStyle(styleMode)) {
            case Prefs.STYLE_CLASSIC_LIGHT: return "Порцелан";
            case Prefs.STYLE_SAKURA_JADE: return "Сакура";
            case Prefs.STYLE_CYBER_ANIME: return "Киберпанк";
            case Prefs.STYLE_CLASSIC_DARK:
            default: return "Графит";
        }
    }

    /**
     * Создаёт тематическую карточку: восточные уголки для Сакуры, HUD-скобы
     * для Киберпанка или чистый прямоугольник для Графита и Порцелана.
     */
    public static Drawable makeStyledCard(
            Context ctx,
            int fillColor,
            int borderColor,
            float radiusDp,
            float strokeDp,
            boolean withOrnaments
    ) {
        if (withOrnaments && ORNAMENTS_ON && ACTIVE_STYLE != Prefs.STYLE_CLASSIC_DARK) {
            float density = ctx.getResources().getDisplayMetrics().density;
            return new AnimeStyleDrawable(
                    ACTIVE_STYLE,
                    true,
                    fillColor,
                    borderColor,
                    ORNAMENT_COLOR,
                    ORNAMENT_ACCENT,
                    radiusDp * density,
                    strokeDp > 0f ? Math.max(1f, strokeDp * density) : 0f,
                    density
            );
        }
        return makeGlassRect(ctx, fillColor, borderColor, radiusDp, strokeDp);
    }

    /** Удобный конструктор фона для центрированных попап-карточек Шторки. */
    public static Drawable makeStyledPopup(Context ctx, float radiusDp) {
        return makeStyledCard(ctx, POPUP_BG, CARD_BORDER_LIVE, radiusDp,
                ACTIVE_STYLE == Prefs.STYLE_CLASSIC_DARK ? 0f : 1f, true);
    }

    /** Удобный конструктор фона для карточек уведомлений / плеера Шторки. */
    public static Drawable makeStyledSurface(Context ctx, int fillColor, float radiusDp, boolean withOrnaments) {
        boolean styled = ACTIVE_STYLE != Prefs.STYLE_CLASSIC_DARK;
        return makeStyledCard(ctx, fillColor, styled ? CARD_BORDER_LIVE : Color.TRANSPARENT,
                radiusDp, styled ? 0.85f : 0f, withOrnaments);
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    /** Копия {@link #clamp(int, int, int)} для чистого расчёта палитры. */
    private static int clampLocal(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }

    /**
     * Копия {@code android.graphics.Color.argb}. Нужна, чтобы расчёт палитры в
     * {@link #createResolved} не зависел от Android-классов и проверялся тестом.
     */
    private static int argb(int a, int r, int g, int b) {
        return ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    public static int dp(Context ctx, float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable makeGlassRect(
            Context ctx,
            int fillColor,
            int borderColor,
            float radiusDp,
            float strokeDp
    ) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fillColor);
        d.setCornerRadius(dp(ctx, radiusDp));
        if (strokeDp > 0f) {
            d.setStroke(Math.max(1, dp(ctx, strokeDp)), borderColor);
        }
        return d;
    }

    public static GradientDrawable makeRoundedRect(int fillColor, int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fillColor);
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static GradientDrawable makeRoundedRect(int fillColor, int radiusPx, int strokeColor, int strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fillColor);
        d.setCornerRadius(radiusPx);
        if (strokePx > 0) {
            d.setStroke(strokePx, strokeColor);
        }
        return d;
    }

    public static GradientDrawable makePill(int fillColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fillColor);
        d.setCornerRadius(999f);
        return d;
    }

    public static GradientDrawable makeCircle(int fillColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fillColor);
        return d;
    }

    /**
     * Dotted indicators sit directly on the wallpaper, so a bare fill cannot keep
     * its edge on a matching extreme. The outline carries the contrast instead.
     */
    public static GradientDrawable makeCircle(int fillColor, int strokeColor, int strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fillColor);
        if (strokePx > 0) {
            d.setStroke(strokePx, strokeColor);
        }
        return d;
    }
}
