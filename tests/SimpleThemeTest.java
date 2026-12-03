package com.doxaiz.launcher;
public final class SimpleThemeTest {
 static int n; static void check(boolean b){ if(!b)throw new AssertionError("test "+n); n++;}
 public static void main(String[] args) {
  check(Prefs.sanitizeVisualStyle(Prefs.STYLE_CLASSIC_DARK)==Prefs.STYLE_CLASSIC_DARK);
  check(Prefs.sanitizeVisualStyle(Prefs.STYLE_CLASSIC_LIGHT)==Prefs.STYLE_CLASSIC_LIGHT);
  // Цветовые темы сохраняют отдельные ID и не схлопываются в графит.
  // Пары фона и акцента ниже закрепляют их визуальную разницу.
  check(Prefs.sanitizeVisualStyle(Prefs.STYLE_SAKURA_JADE)==Prefs.STYLE_SAKURA_JADE);
  check(Prefs.sanitizeVisualStyle(Prefs.STYLE_CYBER_ANIME)==Prefs.STYLE_CYBER_ANIME);
  check(Prefs.sanitizeVisualStyle(Prefs.STYLE_SAKURA_JADE)!=Prefs.STYLE_CLASSIC_DARK);
  check(Prefs.sanitizeVisualStyle(-1)==Prefs.STYLE_CLASSIC_DARK);
  check(Prefs.sanitizeVisualStyle(999)==Prefs.STYLE_CLASSIC_DARK);
  check(GlassTheme.getStyleTitle(Prefs.STYLE_CLASSIC_DARK).equals("Графит"));
  check(GlassTheme.getStyleTitle(Prefs.STYLE_CLASSIC_LIGHT).equals("Порцелан"));
  check(GlassTheme.getStyleTitle(Prefs.STYLE_SAKURA_JADE).equals("Сакура"));
  check(GlassTheme.getStyleTitle(Prefs.STYLE_CYBER_ANIME).equals("Киберпанк"));
  int[] visualStyles = {Prefs.STYLE_CLASSIC_DARK, Prefs.STYLE_CLASSIC_LIGHT,
          Prefs.STYLE_SAKURA_JADE, Prefs.STYLE_CYBER_ANIME};
  int[] shadeColors = new int[visualStyles.length];
  int[] accentColors = new int[visualStyles.length];
  for (int i = 0; i < visualStyles.length; i++) {
   GlassTheme.createResolved(visualStyles[i], 1);
   shadeColors[i] = GlassTheme.SHADE_BG;
   accentColors[i] = GlassTheme.ACCENT_BLUE;
  }
  for (int i = 0; i < visualStyles.length; i++) for (int j = i + 1; j < visualStyles.length; j++) {
   check(shadeColors[i] != shadeColors[j]);
   check(accentColors[i] != accentColors[j]);
  }
  check(Prefs.sanitizeWallpaperMode(0)==Prefs.WALLPAPER_KURUMI_XIAOBAI);
  check(Prefs.sanitizeWallpaperMode(1)==Prefs.WALLPAPER_SYSTEM);
  check(Prefs.sanitizeWallpaperMode(99)==Prefs.WALLPAPER_KURUMI_XIAOBAI);
  check(AnimeBackdropView.computeSampleSize(941,1672,1080,2400)==1);
  check(AnimeBackdropView.computeSampleSize(2000,4000,500,1000)==4);
  check(AnimeBackdropView.computeScrimAlphas(0)[1]<AnimeBackdropView.computeScrimAlphas(1)[1]);
  check(AnimeBackdropView.computeScrimAlphas(1)[1]<AnimeBackdropView.computeScrimAlphas(2)[1]);
  check(BackupHelper.sanitizeTileCsv("wifi, !@# ,torch").equals("wifi,torch"));
  System.out.println("SIMPLE_THEME_TESTS="+n);
 }
}
