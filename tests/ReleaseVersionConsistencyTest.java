package com.doxaiz.launcher;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Согласованность версии: build.gradle ↔ CI ↔ RELEASE_NOTES.
 *
 * <h3>Зачем</h3>
 * Версия публикации живёт в трёх местах: versionCode/versionName в
 * app/build.gradle (источник правды для APK), RELEASE_VERSION/RELEASE_VERSION_CODE
 * в .github/workflows/ci.yml (публикация и сверка badging) и RELEASE_NOTES.md
 * (что пользователь прочитает в релизе). Рассинхрон в любом из них означает
 * «опубликуем одно, покажем другое»: именно так возникает v1.0.2 с
 * versionName 1.0.1 внутри. Тест ловит рассинхрон до сборки, а не после.
 *
 * <h3>Что проверяется</h3>
 * <ol>
 *   <li>versionName из app/build.gradle равен RELEASE_VERSION из ci.yml
 *       (все вхождения, если их несколько);</li>
 *   <li>versionCode равен RELEASE_VERSION_CODE;</li>
 *   <li>docs/RELEASE_NOTES.md упоминает текущий versionName;</li>
 *   <li>versionCode ≥ 1 и строго целое; versionName вида X.Y.Z.</li>
 * </ol>
 */
public final class ReleaseVersionConsistencyTest {

    private static int n;

    private static void check(boolean v, String label) {
        if (!v) throw new AssertionError(label);
        n++;
    }

    public static void main(String[] args) throws Exception {
        File root = repoRoot();
        check(root != null, "корень репозитория не найден");

        String gradle = read(new File(root, "app/build.gradle"));
        Matcher vn = Pattern.compile("versionName\\s+\"([^\"]+)\"").matcher(gradle);
        check(vn.find(), "versionName не найден в app/build.gradle");
        String versionName = vn.group(1);
        Matcher vc = Pattern.compile("versionCode\\s+(\\d+)").matcher(gradle);
        check(vc.find(), "versionCode не найден в app/build.gradle");
        String versionCode = vc.group(1);

        check(versionName.matches("\\d+\\.\\d+\\.\\d+"),
                "versionName «" + versionName + "» не вида X.Y.Z");
        check(Integer.parseInt(versionCode) >= 1,
                "versionCode «" + versionCode + "» не целое больше нуля");

        String ci = read(new File(root, ".github/workflows/ci.yml"));
        List<String> ciVersions = new ArrayList<>();
        Matcher rv = Pattern.compile("RELEASE_VERSION:\\s*'([^']+)'").matcher(ci);
        while (rv.find()) ciVersions.add(rv.group(1));
        check(!ciVersions.isEmpty(), "RELEASE_VERSION не найден в ci.yml");
        for (String v : ciVersions) {
            check(v.equals(versionName),
                    "ci.yml RELEASE_VERSION=" + v + " ≠ versionName=" + versionName
                    + " — APK опубликуется под именем, с которым не совпадает версия в манифесте");
        }

        List<String> ciCodes = new ArrayList<>();
        Matcher rc = Pattern.compile("RELEASE_VERSION_CODE:\\s*'([^']+)'").matcher(ci);
        while (rc.find()) ciCodes.add(rc.group(1));
        check(!ciCodes.isEmpty(), "RELEASE_VERSION_CODE не найден в ci.yml");
        for (String v : ciCodes) {
            check(v.equals(versionCode),
                    "ci.yml RELEASE_VERSION_CODE=" + v + " ≠ versionCode=" + versionCode);
        }

        File notes = new File(root, "docs/RELEASE_NOTES.md");
        check(notes.isFile(), "docs/RELEASE_NOTES.md не найден");
        check(read(notes).contains(versionName),
                "RELEASE_NOTES.md не упоминает текущий versionName " + versionName
                + " — в релизе пользователь увидит ноты не для этой версии");

        System.out.println("ReleaseVersionConsistencyTest: " + n + " проверок пройдено, versionName="
                + versionName + ", versionCode=" + versionCode);
        System.out.println("RELEASE_VERSION_CONSISTENCY_TESTS=" + n);
    }

    private static String read(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static File repoRoot() {
        String[] candidates = {".", "app/..", "..", "../.."};
        for (String c : candidates) {
            File f = new File(c);
            if (new File(f, "app/build.gradle").isFile() && new File(f, "settings.gradle").isFile()) {
                return f;
            }
        }
        return null;
    }
}
