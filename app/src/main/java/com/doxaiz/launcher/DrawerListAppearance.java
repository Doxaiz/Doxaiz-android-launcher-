package com.doxaiz.launcher;

/** Cache-key policy for list-row backgrounds, independent of Android views. */
final class DrawerListAppearance {
    private DrawerListAppearance() {}

    /**
     * Includes the complete visual style: Sakura, Cyberpunk, Graphite and
     * Porcelain may all supply different card colors even when both are dark.
     */
    static int backgroundCacheKey(int glassOpacity, int drawerStyle, int visualStyle) {
        return ((glassOpacity & 0x3) << 4)
                | ((drawerStyle & 0x1) << 3)
                | ((visualStyle & 0x3) << 1)
                | 1;
    }
}
