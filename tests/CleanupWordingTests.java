package com.doxaiz.launcher;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Формулировки очистки: интерфейс не имеет права выдавать попытку за результат.
 *
 * <h3>Что именно было неверно</h3>
 * Кнопка-мусорка в оверлее «Недавних» делает четыре разных вещи, и у каждой
 * своя степень достоверности:
 *
 * <ol>
 *   <li>системная команда Recents «Очистить всё» — <b>нажата</b>, если нет
 *       закреплённых карточек и кнопка нашлась; сам факт нажатия не доказывает,
 *       что карточки убраны, а процессы остановлены;</li>
 *   <li>управляемое медиа останавливается — это действительно остановка, но
 *       только того, чем владеет Doxaiz;</li>
 *   <li>доступные уведомления удаляются;</li>
 *   <li>завершение чужих фоновых процессов — на Android 14+ вообще запрещено,
 *       а на более ранних версиях вызов {@code ActivityManager} не возвращает
 *       подтверждения.</li>
 * </ol>
 *
 * <p>Прежние формулировки смешивали эти четыре пункта в одно обещание
 * («очистить всё», «остановить все приложения»). После правки текст различает
 * отправленную команду и неподтверждённую очистку, а при закреплённых карточках
 * прямо говорит, что записи скрыты только в Doxaiz.
 *
 * <h3>Зачем тест</h3>
 * Правка была, а закрепляющей проверки не было: {@code MemoryHelperTests}
 * фиксирует честность сообщений {@code MemoryHelper}, но тост оверлея строился
 * прямо в callback и был проверяем только на устройстве. Формулировка вынесена в
 * {@link DoxaizLockService#recentsCleanupStatus(boolean)}, и теперь обе ветки
 * проверяются в JVM.
 */
public final class CleanupWordingTests {

    /**
     * Слова, которых в сообщениях об очистке быть не должно: все они утверждают
     * завершившийся результат, которого код не подтверждает.
     */
    private static final String[] FORBIDDEN = {
            "все приложения закрыты",
            "приложения закрыты",
            "память освобождена",
            "освобождено озу",
            "полностью очищено",
            "ускорено",
    };

    private static int n;

    private static void check(boolean v, String label) {
        if (!v) throw new AssertionError(label);
        n++;
    }

    public static void main(String[] args) throws Exception {
        // 1. Ветка «системная команда выполнена» — отправлена, не очищена.
        String cleared = DoxaizLockService.recentsCleanupStatus(true);
        check(cleared.contains("отправлена"),
                "успешная ветка обязана говорить об отправленной команде: " + cleared);
        check(cleared.contains("Recents"),
                "успешная ветка обязана называть Recents, а не память: " + cleared);
        assertNoFalsePromise(cleared, "успешная ветка");

        // 2. Ветка «команда не вызывалась» — прямо про локальное скрытие.
        String notCleared = DoxaizLockService.recentsCleanupStatus(false);
        check(notCleared.contains("не подтверждена"),
                "неуспешная ветка обязана признавать, что очистка не подтверждена: " + notCleared);
        check(notCleared.contains("только в Doxaiz"),
                "неуспешная ветка обязана сказать, что записи скрыты только в Doxaiz: "
                        + notCleared);
        assertNoFalsePromise(notCleared, "неуспешная ветка");

        // 3. Ветки обязаны различаться. Если кто-то схлопнет их в одну строку,
        //    пользователь с закреплёнными карточками прочитает про команду,
        //    которая не вызывалась.
        check(!cleared.equals(notCleared),
                "ветки статуса очистки слились в одну строку: " + cleared);

        // 4. Описание кнопки для TalkBack. Оно строится в UI-методе, поэтому
        //    проверяется по исходнику: обязан быть «запросить», а не обещание.
        File dir = sourceDir();
        check(dir != null, "каталог с исходниками не найден");
        String src = read(new File(dir, "DoxaizLockService.java"));
        check(presentOutsideComments(src, "запросить завершение фоновых процессов"),
                "описание кнопки-мусорки обязано говорить «запросить завершение», а не «остановить»");
        check(!presentOutsideComments(src, "остановить все приложения"),
                "описание кнопки-мусорки вернулось к обещанию остановить все приложения");
        check(presentOutsideComments(src, "Очистить список недавних в Doxaiz"),
                "описание кнопки-мусорки обязано уточнять, что список недавних очищается в Doxaiz");

        // 5. Ни одна из запрещённых формулировок не вернулась в файл.
        for (String bad : FORBIDDEN) {
            List<Integer> hits = linesContaining(src, bad);
            check(hits.isEmpty(), "в DoxaizLockService.java вернулось обещание «" + bad
                    + "» (строки " + hits + ")");
        }

        System.out.println("CLEANUP_WORDING_TESTS=" + n);
    }

    /** Ни одна из веток не должна содержать слов, утверждающих результат. */
    private static void assertNoFalsePromise(String text, String where) {
        String lower = text.toLowerCase(java.util.Locale.ROOT);
        for (String bad : FORBIDDEN) {
            check(!lower.contains(bad), where + " содержит необоснованное обещание «" + bad
                    + "»: " + text);
        }
    }

    private static List<Integer> linesContaining(String src, String needle) {
        List<Integer> out = new ArrayList<>();
        String[] rows = src.split("\n");
        for (int i = 0; i < rows.length; i++) {
            if (isComment(rows[i])) continue;
            // Обе стороны приводятся к нижнему регистру. Раньше строка приводилась,
            // а искомый фрагмент нет, поэтому фрагменты с заглавной буквы
            // («Очистить список недавних в Doxaiz») не находились никогда: проверка
            // обязательной формулировки была невыполнима, а запреты с заглавной
            // буквы, наоборот, не срабатывали. Нашлось только в CI (§68).
            if (rows[i].toLowerCase(java.util.Locale.ROOT)
                    .contains(needle.toLowerCase(java.util.Locale.ROOT))) out.add(i + 1);
        }
        return out;
    }

    private static boolean presentOutsideComments(String src, String needle) {
        return !linesContaining(src, needle).isEmpty();
    }

    /**
     * Строка-комментарий. Комментарии в этом файле честно объясняют, почему
     * формулировки именно такие, и цитируют прежние обещания — без фильтра
     * проверка ловила бы их, а не дефект.
     */
    private static boolean isComment(String row) {
        String t = row.trim();
        return t.startsWith("//") || t.startsWith("*") || t.startsWith("/*");
    }

    private static File sourceDir() {
        String[] candidates = {
                "src/main/java/com/doxaiz/launcher",
                "app/src/main/java/com/doxaiz/launcher",
                "../app/src/main/java/com/doxaiz/launcher",
        };
        for (String c : candidates) {
            File f = new File(c);
            if (f.isDirectory()) return f;
        }
        return null;
    }

    private static String read(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }
}
