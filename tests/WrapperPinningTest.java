package com.doxaiz.launcher;

import java.io.File;
import java.security.MessageDigest;
import java.nio.file.Files;

/**
 * Защита цепочки поставки сборки (supply chain): Gradle обёртка закреплена.
 *
 * <h3>Зачем</h3>
 * Оболочка скачивает дистрибутив Gradle с services.gradle.org и молча ему
 * доверяет, пока не указана контрольная сумма. Проверка «скачали то, что
 * опубликовал Gradle» — минимальная защита от подмены бинарника по пути
 * (CWE-494): без distributionSha256Sum любой скомпрометированный CDN или
 * TLS-перехват даёт исполнение чужого кода в сборке. Процедура закрепления
 * и проверка wrapper JAR описаны в официальном руководстве
 * «Securing the Build Tool» (gradle.org/release-checksums).
 *
 * <h3>Что проверяется</h3>
 * <ol>
 *   <li>distributionUrl указывает на https services.gradle.org/distributions/</li>
 *   <li>distributionSha256Sum задана и равна 64-шестнадцатеричным символам;</li>
 *   <li>она равна официальной sha256 для gradle-9.9.4-bin.zip (страница
 *       gradle.org/release-checksums; сверена также с GitHub release asset
 *       digest gradle/gradle-distributions v9.9.4, bin.zip);</li>
 *   <li>validateDistributionUrl=true;</li>
 *   <li>сам gradle/wrapper/gradle-wrapper.jar совпадает по sha256 с
 *       опубликованной для Gradle 9.9.3 (621008af…cdaf8) — обёртка 9.9.4 не
 *       меняла jar относительно 9.9.3; это то, что документированный процесс
 *       называет "Verify the wrapper JAR".</li>
 * </ol>
 */
public final class WrapperPinningTest {

    private static final String GRADLE_VERSION = "9.9.4";
    private static final String DIST_SHA_OFFICIAL =
            "b2e9488498a2495d12f499d55c9a16fc48b1961ef051d384e13276e333de9f9b";
    private static final String WRAPPER_JAR_SHA_OFFICIAL =
            "621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8";

    private static int n;

    private static void check(boolean v, String label) {
        if (!v) throw new AssertionError(label);
        n++;
    }

    public static void main(String[] args) throws Exception {
        File root = repoRoot();
        check(root != null, "корень репозитория не найден (запускать из корня или из app/)");

        File props = new File(root, "gradle/wrapper/gradle-wrapper.properties");
        check(props.isFile(), "gradle-wrapper.properties не найден");
        String text = read(props);

        // 1. Дистрибутив только по https с официального хоста.
        java.util.regex.Matcher url = java.util.regex.Pattern
                .compile("(?m)^distributionUrl=(\\S+)").matcher(text);
        check(url.find(), "distributionUrl не задан");
        String distUrl = url.group(1);
        check(distUrl.startsWith("https\\://services.gradle.org/distributions/")
                        || distUrl.startsWith("https://services.gradle.org/distributions/"),
                "distributionUrl не с официального https-хоста Gradle: " + distUrl);

        // 2. distributionSha256Sum задана и 64-шестнадцатерична.
        java.util.regex.Matcher sum = java.util.regex.Pattern
                .compile("(?m)^distributionSha256Sum=([0-9a-fA-F]{64})").matcher(text);
        check(sum.find(), "distributionSha256Sum не задана (supply-chain: обёртка "
                + "скачивает дистрибутив без проверки). Значение для gradle-" + GRADLE_VERSION
                + "-bin.zip: см. gradle.org/release-checksums");
        String pinned = sum.group(1).toLowerCase(java.util.Locale.ROOT);

        // 3. Она совпадает с официальной sha256 gradle-9.9.4-bin.zip.
        check(DIST_SHA_OFFICIAL.equals(pinned),
                "distributionSha256Sum=" + pinned + " не совпадает с официальной SHA-256 для "
                + GRADLE_VERSION + " (" + DIST_SHA_OFFICIAL + "). Если версия Gradle менялась —"
                + " снимите официальное значение с gradle.org/release-checksums и правьте константу в этом тесте осознанно.");

        // 4. Проверка схемы URL включена.
        check(java.util.regex.Pattern.compile("(?m)^validateDistributionUrl=true").matcher(text).find(),
                "validateDistributionUrl=true отсутствует");

        // 5. Официальная проверка wrapper JAR: sha256 файла в репозитории.
        File jar = new File(root, "gradle/wrapper/gradle-wrapper.jar");
        check(jar.isFile(), "gradle-wrapper.jar не найден в репозитории");
        String jarSha = sha256(jar);
        check(WRAPPER_JAR_SHA_OFFICIAL.equals(jarSha),
                "gradle-wrapper.jar sha256=" + jarSha + " не совпадает с опубликованной для "
                + GRADLE_VERSION + " (" + WRAPPER_JAR_SHA_OFFICIAL + ")");

        System.out.println("WrapperPinningTest: " + n + "/5 проверок пройдено");
        System.out.println("WRAPPER_PINNING_TESTS=" + n);
    }

    private static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[8192];
        try (java.io.InputStream in = Files.newInputStream(f.toPath())) {
            int r;
            while ((r = in.read(buf)) != -1) md.update(buf, 0, r);
        }
        StringBuilder sb = new StringBuilder(64);
        for (byte b : md.digest()) sb.append(String.format("%02x", b));
        return sb.toString();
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
