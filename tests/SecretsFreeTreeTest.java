package com.doxaiz.launcher;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Дерево репозитория без ключей и токенов.
 *
 * <h3>Зачем</h3>
 * Ключи подписи должны жить вне репозитория и вне CI (так заявлено в README и
 * в примечании к релизу). «Просто не коммитить .jks» проверяется этим тестом;
 * то же касается токенов, которые могли попасть в код или документы: GitHub
 * repository secret scanning находит такую утечку уже после пуша, а нужно —
 * до него. Это гигиенический минимум в дополнение к (не вместо) gitleaks:
 * полное сканирование с энтропийным анализом осознанно отнесено к решению
 * владельца (см. AUDIT §79).
 *
 * <h3>Что проверяется</h3>
 * <ol>
 *   <li>ни одного файла с расширением/именем ключевого материала
 *       (*.jks, *.keystore, *.p12, *.pfx, *.pem, *.key, id_rsa, id_ed25519, id_ecdsa);</li>
 *   <li>ни одной строки вида «BEGIN … PRIVATE KEY»;</li>
 *   <li>ни одного AWS Access Key (AKIA/ASIA + 16 заглавных букв/цифр);</li>
 *   <li>ни одного GitHub-токена (ghp_…, github_pat_…);</li>
 *   <li>ни одного Google API key (AIza…, 35 символов) и Slack-токена (xox[baprs]-…).</li>
 * </ol>
 * Бинарные и медиа-файлы не читаются; файл больше мегабайта пропускается.
 * Собственный исходник теста исключён из поиска по содержимому, иначе он
 * находит свои же шаблоны.
 */
public final class SecretsFreeTreeTest {

    private static final long MAX_BYTES = 1_000_000;

    private static int n;

    private static void check(boolean v, String label) {
        if (!v) throw new AssertionError(label);
        n++;
    }

    public static void main(String[] args) throws Exception {
        File root = repoRoot();
        check(root != null, "корень репозитория не найден");
        File base = root.getAbsoluteFile().toPath().normalize().toFile();
        File excludeSelf = new File(base, "tests/SecretsFreeTreeTest.java");

        // 1. Имена файлов с ключевым материалом.
        List<String> named = new ArrayList<>();
        collectKeyFiles(base, base, named);
        check(named.isEmpty(),
                "файлы с ключевым материалом в репозитории: " + String.join(", ", named));

        // 2..6. Содержимое: шаблоны секретов.
        List<Pattern> patterns = new ArrayList<>();
        patterns.add(Pattern.compile("-----BEGIN (RSA |EC |OPENSSH |PGP |ENCRYPTED )?PRIVATE KEY-----"));
        patterns.add(Pattern.compile("(?:AKIA|ASIA)[0-9A-Z]{16}"));
        patterns.add(Pattern.compile("(?:ghp_[A-Za-z0-9]{36,}|github_pat_[A-Za-z0-9_]{22,})"));
        patterns.add(Pattern.compile("AIza[0-9A-Za-z_\\-]{35}"));
        patterns.add(Pattern.compile("xox[baprs]-[0-9A-Za-z-]{10,}"));
        String[] labels = {
                "PRIVATE KEY в тексте",
                "AWS access key",
                "GitHub-токен",
                "Google API key",
                "Slack-токен"
        };
        for (int i = 0; i < patterns.size(); i++) {
            List<String> hits = new ArrayList<>();
            scan(base, base, patterns.get(i), hits, excludeSelf);
            check(hits.isEmpty(), labels[i] + " найден в: " + String.join(", ", hits));
        }

        System.out.println("SecretsFreeTreeTest: " + n + " проверок пройдено (дерево чистое)");
        System.out.println("SECRETS_FREE_TREE_TESTS=" + n);
    }

    private static void collectKeyFiles(File base, File dir, List<String> out) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            String name = f.getName();
            if (f.isDirectory()) {
                if (SKIP_DIRS.contains(name)) continue;
                collectKeyFiles(base, f, out);
                continue;
            }
            String lower = name.toLowerCase(java.util.Locale.ROOT);
            boolean hit = false;
            for (String ext : new String[]{".jks", ".keystore", ".p12", ".pfx", ".pem", ".key"}) {
                if (lower.endsWith(ext)) { hit = true; break; }
            }
            for (String b : new String[]{"id_rsa", "id_ed25519", "id_ecdsa"}) {
                if (lower.equals(b) || lower.startsWith(b + ".")) { hit = true; break; }
            }
            if (hit) out.add(rel(base, f));
        }
    }

    private static void scan(File base, File dir, Pattern p, List<String> hits, File excludeSelf) throws Exception {
        if (hits.size() >= 4) return; // дальше читать не нужно, отчёт всё равно обрезается
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (hits.size() >= 4) return;
            String name = f.getName();
            if (f.isDirectory()) {
                if (SKIP_DIRS.contains(name)) continue;
                scan(base, f, p, hits, excludeSelf);
                continue;
            }
            if (f.equals(excludeSelf)) continue;
            String lower = name.toLowerCase(java.util.Locale.ROOT);
            if (hasSkipExt(lower)) continue;
            if (f.length() > MAX_BYTES) continue;
            byte[] data = Files.readAllBytes(f.toPath());
            if (isBinary(data)) continue;
            String text = new String(data, StandardCharsets.ISO_8859_1);
            if (p.matcher(text).find()) {
                hits.add(rel(base, f));
                if (hits.size() == 4) hits.add("и возможно ещё");
            }
        }
    }

    private static boolean hasSkipExt(String lower) {
        for (String ext : SKIP_EXT) {
            if (lower.endsWith(ext)) return true;
        }
        return false;
    }

    private static String rel(File base, File f) {
        return base.toPath().relativize(f.getAbsoluteFile().toPath().normalize()).toString().replace('\\', '/');
    }

    private static boolean isBinary(byte[] data) {
        int limit = Math.min(data.length, 8000);
        for (int i = 0; i < limit; i++) {
            if (data[i] == 0) return true;
        }
        return false;
    }

    private static final List<String> SKIP_DIRS = java.util.Arrays.asList(
            ".git", "build", "node_modules", ".gradle", ".idea", "dist", "out",
            "coverage", "__pycache__", ".arena", "Unselected files");

    private static final String[] SKIP_EXT = {
            ".png", ".jpg", ".jpeg", ".gif", ".webp", ".ico", ".mp4", ".mp3",
            ".jar", ".apk", ".aab", ".so", ".ttf", ".otf", ".woff", ".woff2", ".pdf"
    };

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
