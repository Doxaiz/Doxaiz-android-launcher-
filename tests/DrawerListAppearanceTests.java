package com.doxaiz.launcher;

/** Regression checks for list-row background cache invalidation across themes. */
public final class DrawerListAppearanceTests {
    private static int n;

    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        n++;
    }

    public static void main(String[] args) {
        int opacity = Prefs.OPACITY_BALANCED;
        int drawerStyle = Prefs.DRAWER_STYLE_INFINIX;
        int[] keys = new int[]{
                DrawerListAppearance.backgroundCacheKey(opacity, drawerStyle, Prefs.STYLE_SAKURA_JADE),
                DrawerListAppearance.backgroundCacheKey(opacity, drawerStyle, Prefs.STYLE_CYBER_ANIME),
                DrawerListAppearance.backgroundCacheKey(opacity, drawerStyle, Prefs.STYLE_CLASSIC_DARK),
                DrawerListAppearance.backgroundCacheKey(opacity, drawerStyle, Prefs.STYLE_CLASSIC_LIGHT)
        };
        for (int i = 0; i < keys.length; i++) {
            for (int j = i + 1; j < keys.length; j++) {
                check(keys[i] != keys[j], "each of the four visual styles invalidates the row background");
            }
        }
        check(keys[2] != DrawerListAppearance.backgroundCacheKey(
                        Prefs.OPACITY_LIGHT, drawerStyle, Prefs.STYLE_CLASSIC_DARK),
                "opacity changes invalidate the row background");
        check(keys[2] != DrawerListAppearance.backgroundCacheKey(
                        opacity, Prefs.DRAWER_STYLE_REDMI, Prefs.STYLE_CLASSIC_DARK),
                "drawer style changes invalidate the row background");

        System.out.println("DRAWER_LIST_APPEARANCE_TESTS=" + n);
    }
}
