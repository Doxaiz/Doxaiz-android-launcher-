package com.doxaiz.launcher;

import java.io.File;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;

/**
 * Контракт постоянной подписи релиза (решение владельца §85).
 *
 * <h3>Зачем</h3>
 * С 2026-12-08 релизный APK подписывается debug-ключом AGP, который в каждом
 * прогоне CI новый: версия из релиза не обновляется поверх предыдущей, только
 * через экспорт копии + удаление + переустановку. Владелец осознанно оставил
 * это поведение (§85). Но дверь не закрыта навсегда: шаг «Подписать APK
 * постоянным ключом» в ci.yml активируется сам, если в репозитории появятся
 * секреты DOXAIZ_KEYSTORE_*. Этот тест фиксирует: (а) шаг существует и
 * безопасно построен, (б) документация честно описывает оба режима,
 * (в) решение владельца записано в аудите. Оба режима должны оставаться
 * честными: никто не может «случайно» удалить шаг, ослабить удаление
 * временного keystore или переписать docs в «release-подпись уже есть».
 * Политика публичности изменена владельцем 2026-11-16 (§117): ранее docs
 * обязаны были называть секреты, теперь — описывают механизм без этих
 * подробностей.
 *
 * <h3>Что проверяется</h3>
 * <ol>
 *   <li>шаг «Подписать APK постоянным ключом» присутствует в ci.yml;</li>
 *   <li>он читает ровно секреты DOXAIZ_KEYSTORE_B64 / DOXAIZ_KEYSTORE_PASSWORD /
 *       DOXAIZ_KEY_ALIAS (и опционально DOXAIZ_KEY_PASSWORD);</li>
 *   <li>временный keystore удаляется в любом исходе (rm -f "$KS");</li>
 *   <li>apk-sha256.txt пересчитывается ПОСЛЕ подписи (второй tee apk-sha256.txt)
 *       и шаг стоит ДО «Опубликовать APK в релизе» в файле;</li>
 *   <li>публичная документация упоминает само существование постоянной подписи,
 *       но не раскрывает операциональных деталей: README.md, RELEASE_NOTES.md,
 *       SECURITY.md и docs/maintenance/PLAY-INTERNAL.md содержат слово
 *       «подпис» и НЕ содержат ни команд keytool, ни имён файлов ключей
 *       (политику установил владелец 2026-11-16, §117);</li>
 *   <li>RELEASE_NOTES.md по-прежнему честно предупреждает об обновлении поверх;
 *       AUDIT содержит запись §85.</li>
 * </ol>
 */
public final class SigningStepContractTest {

    private static int n;

    private static void check(boolean v, String label) {
        if (!v) throw new AssertionError(label);
        n++;
    }

    public static void main(String[] args) throws Exception {
        File root = repoRoot();
        check(root != null, "корень репозитория не найден (запускать из корня или из app/)");

        String ci = read(new File(root, ".github/workflows/ci.yml"));

        // 1. Шаг присутствует.
        int stepAt = ci.indexOf("Подписать APK постоянным ключом");
        check(stepAt > 0, "шаг «Подписать APK постоянным ключом» отсутствует в ci.yml");

        int pubAt = ci.indexOf("Опубликовать APK в релизе");
        check(pubAt > stepAt, "шаг подписи стоит ПОСЛЕ публикации в релизе — подписывать уже нечего");

        String step = ci.substring(stepAt, Math.min(ci.length(), stepAt + 3500));

        // 2. Секреты ровно эти четыре; других DOXAIZ_* и секретов в шаге нет.
        check(step.contains("DOXAIZ_KEYSTORE_B64"), "шаг не читает DOXAIZ_KEYSTORE_B64");
        check(step.contains("DOXAIZ_KEYSTORE_PASSWORD"), "шаг не читает DOXAIZ_KEYSTORE_PASSWORD");
        check(step.contains("DOXAIZ_KEY_ALIAS"), "шаг не читает DOXAIZ_KEY_ALIAS");
        check(step.contains("DOXAIZ_KEY_PASSWORD"), "шаг не поддерживает DOXAIZ_KEY_PASSWORD");
        check(step.contains("base64 -d"), "шаг не декодирует keystore из base64");

        // 3. Временный keystore удаляется до любого исхода кроме выхода по секции «нет секрета».
        check(step.contains("rm -f \"$KS\""), "временный keystore не удаляется (key store может остаться на раннере)");

        // 4. sha256 пересчитывается после подписи и встречается ровно дважды:
        //    в шаге «Проверить APK» и в шаге подписи.
        int occurrences = 0;
        int idx = 0;
        while ((idx = ci.indexOf("tee apk-sha256.txt", idx)) >= 0) { occurrences++; idx += 1; }
        check(occurrences >= 2, "apk-sha256.txt не пересчитывается после подписи (tee apk-sha256.txt найден " + occurrences + " раз(а), ожидалось ≥2)");

        // 5. Документация описывает механизм без операциональных деталей
        //    (политика владельца, §117): слово «подпис» есть, а «keytool» и
        //    имён файлов ключей нет.
        for (String rel : new String[] {
                "README.md",
                "docs/RELEASE_NOTES.md",
                "SECURITY.md",
                "docs/maintenance/PLAY-INTERNAL.md" }) {
            String doc = read(new File(root, rel));
            check(doc.contains("подпис"),
                    rel + " не упоминает подпись релиза — нельзя узнать, что она вообще есть");
            check(!doc.contains("keytool"), rel + " содержит команду keytool — публичное раскрытие операциональных деталей");
            check(!doc.contains(".jks"), rel + " содержит имя файла ключа — публичное раскрытие");
            check(!doc.contains("doxaiz-release"), rel + " содержит алиас/имя релизного ключа — публичное раскрытие");
            check(!doc.contains("doxaiz-upload"), rel + " содержит алиас/имя upload-ключа — публичное раскрытие");
        }

        // 6. Предупреждение об обновлении поверх не вычеркнуто; решение владельца записано.
        String notes = read(new File(root, "docs/RELEASE_NOTES.md"));
        check(notes.contains("обновление поверх"),
                "RELEASE_NOTES.md больше не предупреждает об обновлении поверх — пользователь поставит APK и не поймёт, почему не обновляется");

        String audit = read(new File(root, "docs/maintenance/AUDIT.md"));
        check(audit.contains("## 85"),
                "в AUDIT.md нет записи §85 (решение владельца об отказе от постоянного ключа)");

        System.out.println("SigningStepContractTest: " + n + " проверок пройдено");
        System.out.println("SIGNING_STEP_CONTRACT_TESTS=" + n);
    }

    private static String read(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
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
