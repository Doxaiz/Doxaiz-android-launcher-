package com.doxaiz.launcher;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Бюджет зависимостей: в рантайме у приложения ровно одна библиотека.
 *
 * <h3>Зачем</h3>
 * Doxaiz декларирует отсутствие сторонних зависимостей в рантайме (размер APK,
 * отклик, поверхность атаки). Сейчас это не проверяется ничем, кроме
 * добросовестности: одна случайно добавленная «безобидная» библиотека — и
 * APK, политика fail fast? нет, APK молча тяжелеет, а политика приватности
 * перестаёт быть верной. Тест падает с именем строки, которая выбивается из
 * списка, — как SilentCatchBudgetTest, только для графа зависимостей.
 *
 * <h3>Что проверяется</h3>
 * <ol>
 *   <li>app/build.gradle: зависимости ровно из разрешённого списка, ни одной
 *       сверх; версии закреплены точно (androidx.profileinstaller:1.4.1,
 *       junit:4.13.2, org.json:20240303).</li>
 *   <li>В app нет androidTestImplementation вовсе: инструментированных тестов
 *       в проекте нет, появление такой строки — осознанное решение, которое
 *       должно проходить через аудит, а не через «просто добавил».</li>
 *   <li>baselineprofile/build.gradle: ровно три зависимости инструментов
 *       (uiautomator, benchmark, ext:junit) и ничего лишнего.</li>
 *   <li>settings.gradle включает ровно модули {:app, :baselineprofile}:
 *       новый модуль = новый контур проверки, а не «ещё одна папка».</li>
 * </ol>
 *
 * Тест читает файлы, а не запускает сборку: это проверка гигиены графа
 * зависимостей, а не его работоспособности.
 */
public final class DependencyBudgetTest {

    private static int n;

    private static void check(boolean v, String label) {
        if (!v) throw new AssertionError(label);
        n++;
    }

    /** Единственно разрешённое содержимое блока dependencies :app. */
    private static final String[] APP_ALLOWED = {
            "implementation 'androidx.profileinstaller:profileinstaller:1.4.1'",
            "baselineProfile project(':baselineprofile')",
            "testImplementation 'junit:junit:4.13.2'",
            "testImplementation 'org.json:json:20240303'",
    };

    /** Единственно разрешённое содержимое блока dependencies :baselineprofile. */
    private static final String[] PROFILE_ALLOWED = {
            "implementation 'androidx.test.ext:junit:1.1.5'",
            "implementation 'androidx.test.uiautomator:uiautomator:2.3.0'",
            "implementation 'androidx.benchmark:benchmark-macro-junit4:1.2.4'",
    };

    /** Конфигурации, строки которых считаются декларациями зависимостей. */
    private static final String[] CONFIGS = {
            "implementation", "api", "compileOnly", "runtimeOnly",
            "testImplementation", "testCompileOnly", "testRuntimeOnly",
            "androidTestImplementation", "androidTestCompileOnly", "androidTestRuntimeOnly",
            "annotationProcessor", "testAnnotationProcessor", "ksp", "kapt", "kaptTest",
            "debugImplementation", "releaseImplementation", "baselineProfile",
    };

    public static void main(String[] args) throws Exception {
        File root = repoRoot();
        check(root != null, "корень репозитория не найден");

        List<String> appDeps = dependencyLines(new File(root, "app/build.gradle"));
        check(appDeps != null, "блок dependencies :app не разобран");
        for (String allowed : APP_ALLOWED) {
            boolean present = false;
            for (String line : appDeps) {
                if (line.equals(normalize(allowed))) { present = true; break; }
            }
            check(present, ":app потерял обязательную зависимость: " + allowed);
        }
        complainIfUnexpected(appDeps, APP_ALLOWED, ":app");
        check(!containsConfig(appDeps, "androidTestImplementation"),
                ":app объявил androidTestImplementation: инструментированные тесты "
                        + "требуют отдельного решения (AUDIT §78), добавление — через аудит");
        check(!containsConfig(appDeps, "annotationProcessor") && !containsConfig(appDeps, "ksp")
                        && !containsConfig(appDeps, "kapt"),
                ":app объявил обработчик аннотаций: в проекте их не было и не должно появляться молча");

        List<String> profileDeps = dependencyLines(new File(root, "baselineprofile/build.gradle"));
        check(profileDeps != null, "блок dependencies :baselineprofile не разобран");
        for (String allowed : PROFILE_ALLOWED) {
            boolean present = false;
            for (String line : profileDeps) {
                if (line.equals(normalize(allowed))) { present = true; break; }
            }
            check(present, ":baselineprofile потерял обязательную зависимость: " + allowed);
        }
        complainIfUnexpected(profileDeps, PROFILE_ALLOWED, ":baselineprofile");

        String settings = read(new File(root, "settings.gradle"));
        List<String> modules = new ArrayList<>();
        Matcher m = Pattern.compile("include\\s+':([A-Za-z0-9_-]+)'").matcher(settings);
        while (m.find()) modules.add(m.group(1));
        Set<String> moduleSet = new LinkedHashSet<>(modules);
        check(moduleSet.size() == 2 && moduleSet.contains("app") && moduleSet.contains("baselineprofile"),
                "settings.gradle включает модули " + moduleSet + " — ожидались ровно app и baselineprofile");

        System.out.println("DEPENDENCY_BUDGET_TESTS=" + n);
    }

    /**
     * Строки блока dependencies — нормализованные (без комментариев, лишние
     * пробелы схлопнуты). Строки вне конфигураций-зависимостей (комментарии,
     * пустые) в список не попадают.
     */
    private static List<String> dependencyLines(File buildFile) throws Exception {
        String src = read(buildFile);
        int start = src.indexOf("dependencies {");
        if (start < 0) return null;
        int depth = 0;
        int i = src.indexOf('{', start);
        int end = -1;
        for (int j = i; j < src.length(); j++) {
            if (src.charAt(j) == '{') depth++;
            else if (src.charAt(j) == '}') {
                depth--;
                if (depth == 0) { end = j; break; }
            }
        }
        if (end < 0) return null;
        String block = src.substring(i + 1, end);
        List<String> out = new ArrayList<>();
        for (String raw : block.split("\n", -1)) {
            String line = stripComment(raw).trim();
            if (!line.isEmpty()) {
                for (String cfg : CONFIGS) {
                    if (startsWithConfig(line, cfg)) {
                        out.add(normalize(line));
                        break;
                    }
                }
            }
        }
        return out;
    }

    private static String stripComment(String line) {
        int at = line.indexOf("//");
        if (at < 0) return line;
        // «//» внутри строки с кавычками (URL) зависимостью не является — но и
        // зависимость URL никогда не содержит, поэтому комментарий всегда режем.
        return line.substring(0, at);
    }

    private static boolean startsWithConfig(String line, String cfg) {
        if (!line.startsWith(cfg)) return false;
        int len = cfg.length();
        return line.length() == len
                || Character.isWhitespace(line.charAt(len))
                || line.charAt(len) == '(';
    }

    private static String normalize(String line) {
        return line.trim().replaceAll("\\s+", " ");
    }

    private static boolean containsConfig(List<String> deps, String cfg) {
        for (String line : deps) {
            if (line.equals(cfg) || line.startsWith(cfg + " ") || line.startsWith(cfg + "(")) return true;
        }
        return false;
    }

    private static void complainIfUnexpected(List<String> deps, String[] allowed, String module) {
        List<String> unexpected = new ArrayList<>();
        for (String line : deps) {
            boolean known = false;
            for (String ok : allowed) {
                if (line.equals(normalize(ok))) { known = true; break; }
            }
            if (!known) unexpected.add(line);
        }
        check(unexpected.isEmpty(), ":" + module + " содержит неразрешённые зависимости: "
                + String.join(" | ", unexpected)
                + " — добавление библиотеки требует правки этого теста и аудита (§78)");
    }

    private static String read(File f) throws Exception {
        byte[] data = java.nio.file.Files.readAllBytes(f.toPath());
        return new String(data, java.nio.charset.StandardCharsets.UTF_8);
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
