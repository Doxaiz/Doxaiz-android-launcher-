package com.doxaiz.launcher;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Гигиена GitHub Actions: пайплайн как часть цепочки поставки.
 *
 * <h3>Зачем</h3>
 * В марте 2025 скомпрометированный action tj-actions/changed-files переписал
 * историю тега v45 на вредоносный коммит; сборки, ссылавшиеся на @v45 (тег,
 * а не SHA), выполнили чужой код и слили секреты в лог CI. Поэтому «ссылка на
 * тег» — это уже риск, а «ссылка на ветку» (@main, @master) — риск в степени.
 * Политика этого репозитория сознательно строже: официальные экшены только по
 * мажорным тегам vN, токены минимальны (верхний уровень contents: read,
 * запись — только у релизных job), у каждого job есть timeout-minutes.
 *
 * <h3>Что проверяется</h3>
 * <ol>
 *   <li>каждый workflow имеет верхнеуровневый `permissions:` с `contents: read`;</li>
 *   <li>`contents: write` — не более одного раза на workflow и только на уровне
 *       job (на верхнем уровне никогда) — write-all и вовсе запрещён;</li>
 *   <li>ни одного `pull_request_target` (обработчик недоверенного кода с секретами);</li>
 *   <li>каждый job имеет `timeout-minutes`;</li>
 *   <li>каждый `uses:` ссылается либо на локальный action (`./...`), либо на
 *       `owner/repo[/path]@ref`, где ref — `vN[...]` либо полный 40-hex SHA;
 *       @main/@master/@latest/@HEAD и произвольные ветки отвергаются;</li>
 *   <li>верхнеуровневые `permissions:` не содержат `id-token`, `packages`,
 *       `security-events` и т.п. (только содержимое репозитория).</li>
 * </ol>
 */
public final class WorkflowHygieneTest {

    private static int n;

    private static void check(boolean v, String label) {
        if (!v) throw new AssertionError(label);
        n++;
    }

    public static void main(String[] args) throws Exception {
        File root = repoRoot();
        check(root != null, "корень репозитория не найден");

        File dir = new File(root, ".github/workflows");
        check(dir.isDirectory(), ".github/workflows не найден");
        List<File> files = new ArrayList<>();
        for (File f : dir.listFiles()) {
            if (f.isFile() && f.getName().matches(".*\\.ya?ml")) files.add(f);
        }
        check(files.size() >= 1, "в .github/workflows нет workflow-файлов");

        for (File f : files) {
            String text = read(f);
            String name = f.getName();

            // 1. Верхнеуровневый permissions: contents: read
            check(Pattern.compile("(?m)^permissions:\\s*$").matcher(text).find(),
                    name + ": нет верхнеуровневого permissions:");
            check(Pattern.compile("(?m)^permissions:\\s*\\r?\\n\\s+contents:\\s+read\\s*$").matcher(text).find(),
                    name + ": верхнеуровневый permissions должен быть contents: read");

            // 3. Никакого pull_request_target.
            check(!text.contains("pull_request_target"),
                    name + ": найден pull_request_target — у него доступ к секретам при коде из форка");

            // 2. `contents: write` — только на уровне job, ровно один раз на workflow.
            Matcher write = Pattern.compile("(?m)^\\s+contents:\\s+write\\s*$").matcher(text);
            int writes = 0;
            while (write.find()) writes++;
            check(writes <= 1, name + ": 'contents: write' встречается " + writes + " раза — ожидалась максимум одна релизная job");

            // 6. Верхнеуровневый permissions не расширен.
            Matcher headPerm = Pattern.compile("(?ms)^permissions:\\s*\\r?\\n(.*?)^\\S").matcher(text);
            if (headPerm.find()) {
                String scope = headPerm.group(1);
                for (String banned : new String[]{"id-token", "packages", "security-events", "actions", "administration"}) {
                    check(!Pattern.compile("(?m)^\\s+" + banned + ":").matcher(scope).find(),
                            name + ": верхнеуровневый permissions выдаёт " + banned);
                }
            }

            // 4. У каждого job есть timeout-minutes.
            String jobs = text.substring(text.indexOf("\njobs:") + 1);
            Matcher job = Pattern.compile("(?m)^  ([A-Za-z0-9_-]+):\\s*$").matcher(jobs);
            List<int[]> spans = new ArrayList<>();
            List<String> names = new ArrayList<>();
            int start = -1;
            while (job.find()) {
                if (start != -1) spans.add(new int[]{start, job.start()});
                start = job.start();
                names.add(job.group(1));
            }
            if (start != -1) spans.add(new int[]{start, jobs.length()});
            check(spans.size() >= 1, name + ": в разделе jobs нет ни одной job");
            for (int i = 0; i < spans.size(); i++) {
                int[] sp = spans.get(i);
                String block = jobs.substring(sp[0], sp[1]);
                check(block.contains("timeout-minutes:"),
                        name + ": job «" + names.get(i) + "» без timeout-minutes");
            }

            // 5. Привязки экшнов: только ./local, @vN[...] или 40-hex SHA.
            Matcher uses = Pattern.compile("(?m)^\\s*(?:-\\s*)?uses:\\s*(\\S+)").matcher(text);
            while (uses.find()) {
                String ref = uses.group(1).trim();
                if (ref.startsWith("./")) continue; // локальный action
                Matcher at = Pattern.compile("^([A-Za-z0-9_.-]+(?:/[A-Za-z0-9_.-]+){1,2})@([A-Za-z0-9._-]+)$").matcher(ref);
                check(at.matches(), name + ": неподдерживаемая форма uses: " + ref);
                String ver = at.group(2);
                boolean okTag = ver.matches("v[0-9][A-Za-z0-9._-]*");
                boolean okSha = ver.matches("[0-9a-fA-F]{40}");
                check(okTag || okSha,
                        name + ": ссылка на плавающий ref «" + ver + "» в " + ref
                        + " — только @vN либо полный 40-символьный SHA (см. tj-actions/changed-files, 2025-03)");
            }
        }

        System.out.println("WorkflowHygieneTest: " + n + " проверок пройдено по " + files.size() + " workflow");
        System.out.println("WORKFLOW_HYGIENE_TESTS=" + n);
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
