package com.doxaiz.launcher;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Проверка формулировок Частного DNS: подпись обязана описывать действие, а не
 * обещать скорость, которую лаунчер не измеряет.
 *
 * <h3>Зачем отдельный тест</h3>
 * До §60 строка настроек называлась «Быстрый Частный DNS (ускорение отклика)»,
 * модалка обещала «ускоряет открытие сайтов», а провайдеры были подписаны
 * «быстрый и стабильный», «минимальная задержка», «быстрый отклик в РФ».
 *
 * <p>Что код делает на самом деле: копирует адрес сервера в буфер и открывает
 * системные настройки сети ({@code NetworkQualityHelper.copyDnsAndOpenSettings}).
 * Замеров задержки нет ни по одному провайдеру — {@code networkHelper.inspect()}
 * возвращает текущее состояние DNS, а не сравнение кандидатов. Частный DNS — это
 * DNS-over-TLS, то есть шифрование запросов; быстрее от него само по себе не
 * становится, а добавляется TLS-рукопожатие.
 *
 * <p>Это тот же класс дефекта, что и в сообщениях об очистке памяти: интерфейс
 * заявляет эффект, которого приложение не производит и не проверяет. Рядом в том
 * же разделе настроек уже была честная формулировка — «Честное объяснение
 * режимов, порогов и границ без root», — поэтому DNS-строка была не нормой, а
 * исключением из собственного стандарта файла.
 *
 * <h3>Почему это регрессионная проверка, а не общий храповик</h3>
 * Общий запрет слов «быстрый» и «мгновенно» дал бы ложные срабатывания:
 * «Мгновенное переключение Wi-Fi» открывает системную панель и действительно
 * мгновенно, а «реакция быстрее» у режима авто-улучшения описывает интервал
 * опроса в 10 с. Отличить измеримое утверждение от неизмеримого разбором строк
 * нельзя, поэтому тест фиксирует конкретные исправленные места — и не делает
 * вид, что ловит что-то ещё.
 */
public final class UiClaimBudgetTest {

    /** Фразы, которых в UI-коде больше не должно быть. */
    private static final String[] FORBIDDEN = {
            "ускорение отклика",
            "ускоряет открытие сайтов",
            "быстрый и стабильный",
            "минимальная задержка",
            "быстрый отклик",
    };

    /**
     * Фрагменты, которые обязаны остаться: они описывают реальное действие.
     * Без этого списка правку можно было бы «закрыть», просто удалив подпись, —
     * и тест остался бы зелёным на пустом месте.
     */
    private static final String[] REQUIRED = {
            "copyDnsAndOpenSettings",
            "DNS-over-TLS",
            "лаунчер её не измеряет",
    };

    private static int n;

    private static void check(boolean v, String label) {
        if (!v) throw new AssertionError(label);
        n++;
    }

    public static void main(String[] args) throws Exception {
        File dir = sourceDir();
        check(dir != null, "каталог с исходниками не найден");
        File main = new File(dir, "MainActivity.java");
        check(main.isFile(), "MainActivity.java не найден");
        String src = read(main);

        // 1. Ни одна из прежних формулировок не вернулась.
        for (String bad : FORBIDDEN) {
            List<Integer> hits = linesContaining(src, bad);
            check(hits.isEmpty(), "в MainActivity.java вернулось необоснованное обещание «"
                    + bad + "» (строки " + hits + "): лаунчер не измеряет скорость DNS");
        }

        // 2. Описание действия на месте — строки не просто вычищены.
        for (String need : REQUIRED) {
            check(presentOutsideComments(src, need),
                    "в MainActivity.java пропало описание реального действия «"
                    + need + "»: подпись Частного DNS должна говорить, что именно делает код");
        }

        // 3. Все пять провайдеров остались и у каждого сохранился адрес —
        //    иначе правка подписей могла потерять саму функцию.
        String[][] providers = {
                {"dns.google", "Google DNS"},
                {"one.one.one.one", "Cloudflare 1.1.1.1"},
                {"common.dot.dns.yandex.net", "Яндекс DNS"},
                {"dns.adguard-dns.com", "AdGuard DNS"},
                {"dns.quad9.net", "Quad9 DNS"},
        };
        for (String[] p : providers) {
            check(src.contains(p[0]), "пропал адрес провайдера " + p[1] + " (" + p[0] + ")");
            check(src.contains(p[1]), "пропало название провайдера " + p[1]);
        }

        // 4. Два свойства, которые действительно принадлежат сервисам, а не
        //    замерам лаунчера, сохранены: фильтрация рекламы и вредоносных
        //    доменов — это то, что эти DNS делают по документации провайдера.
        check(src.contains("фильтрует рекламные домены"),
                "у AdGuard DNS потеряно описание фильтрации");
        check(src.contains("блокирует вредоносные домены"),
                "у Quad9 DNS потеряно описание блокировки");

        System.out.println("UI_CLAIM_TESTS=" + n);
    }

    private static List<Integer> linesContaining(String src, String needle) {
        List<Integer> out = new ArrayList<>();
        String[] rows = src.split("\n");
        for (int i = 0; i < rows.length; i++) {
            if (isComment(rows[i])) continue;
            if (rows[i].contains(needle)) out.add(i + 1);
        }
        return out;
    }

    /**
     * Строка-комментарий. Проверка про пользовательские подписи, а не про prose
     * о них: в §60 комментарии, объясняющие правку, сами цитируют прежние
     * формулировки («ускорение отклика», «минимальная задержка»), и первая
     * версия теста падала именно на них.
     *
     * <p>Фильтр применяется и к обязательным фрагментам: без него подпись можно
     * было бы удалить, оставив только комментарий, и тест остался бы зелёным.
     */
    private static boolean isComment(String row) {
        String t = row.trim();
        return t.startsWith("//") || t.startsWith("*") || t.startsWith("/*");
    }

    /** Обязательные фрагменты ищутся там же, где запрещённые, — вне комментариев. */
    private static boolean presentOutsideComments(String src, String needle) {
        return !linesContaining(src, needle).isEmpty();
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
