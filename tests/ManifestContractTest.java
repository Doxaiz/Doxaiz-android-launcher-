package com.doxaiz.launcher;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Контракт AndroidManifest: то, что нельзя проверить сборкой.
 *
 * <h3>Зачем</h3>
 * Манифест лаунчера — это его публичная поверхность: кто кого может запускать,
 * какие разрешения торчат наружу и что система обязана открывать без спроса.
 * Ошибка класса «случайно выкатили exported=true без permission» видна только
 * по манифесту; Lint часть ловит, но не все, и не как требование проекта (§79).
 *
 * <h3>Что проверяется</h3>
 * <ol>
 *   <li>у каждой activity/service/provider/receiver объявлен android:exported;</li>
 *   <li>MainActivity (HOME-вход) exported=true и содержит intent-filter
 *       action.MAIN + category.HOME (манифестный контракт лаунчера);</li>
 *   <li>application: usesCleartextTraffic="false", allowBackup="false",
 *       fullBackupContent="false";</li>
 *   <li>приложение НЕ запрашивает ACCESS_NETWORK_STATE-конкурирующее
 *       android.permission.INTERNET — лаунчер без сети осознанно (AUDIT §29.5);</li>
 *   <li>компоненты с exported="true", кроме MainActivity, закрыты разрешением:
 *       ShizukuProvider — INTERACT_ACROSS_USERS_FULL, DoxaizLockService —
 *       BIND_ACCESSIBILITY_SERVICE;</li>
 *   <li>разрешение QUERY_ALL_PACKAGES объявлено (документированный статус
 *       F-06: решение о его снятии — владельца, тест лишь фиксирует состояние);</li>
 *   <li>REQUEST_DELETE_PACKAGES объявлено (нужен пункту «Удалить приложение»).</li>
 * </ol>
 */
public final class ManifestContractTest {

    private static int n;

    private static void check(boolean v, String label) {
        if (!v) throw new AssertionError(label);
        n++;
    }

    public static void main(String[] args) throws Exception {
        File root = repoRoot();
        check(root != null, "корень репозитория не найден");
        File manifest = new File(root, "app/src/main/AndroidManifest.xml");
        check(manifest.isFile(), "AndroidManifest.xml не найден");

        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document doc = factory.newDocumentBuilder().parse(manifest);

        // 1. android:exported у всех компонентов.
        String[] tags = {"activity", "service", "provider", "receiver"};
        List<String> unexported = new ArrayList<>();
        for (String tag : tags) {
            NodeList nodes = doc.getElementsByTagName(tag);
            for (int i = 0; i < nodes.getLength(); i++) {
                Element el = (Element) nodes.item(i);
                String exported = el.getAttribute("android:exported");
                if (exported == null || exported.trim().isEmpty()) {
                    unexported.add(tag + ":" + el.getAttribute("android:name"));
                }
            }
        }
        check(unexported.isEmpty(), "android:exported не объявлен у: " + String.join(", ", unexported));

        // 2. MainActivity: HOME-вход.
        Element main = componentNamed(doc, "activity", ".MainActivity");
        check(main != null, ".MainActivity не найден в манифесте");
        check("true".equals(main.getAttribute("android:exported")),
                ".MainActivity должен быть exported=true (HOME-роль)");
        String mainXml = toXml(main);
        check(mainXml.contains("android.intent.action.MAIN")
                        && mainXml.contains("android.intent.category.HOME"),
                ".MainActivity не несёт intent-filter MAIN/HOME — контракт лаунчера нарушен");

        // 3. application: чистый сетевой и резервный профиль.
        NodeList apps = doc.getElementsByTagName("application");
        check(apps.getLength() == 1, "ожидается ровно один <application>");
        Element app = (Element) apps.item(0);
        check("false".equals(app.getAttribute("android:usesCleartextTraffic")),
                "usesCleartextTraffic должен быть false");
        check("false".equals(app.getAttribute("android:allowBackup")),
                "allowBackup должен быть false");
        check("false".equals(app.getAttribute("android:fullBackupContent")),
                "fullBackupContent должен быть false");

        // 4. Никакого INTERNET: лаунчер без сети осознанно (§29.5).
        List<String> perms = permissions(doc);
        check(!perms.contains("android.permission.INTERNET"),
                "объявлено android.permission.INTERNET — противоречит решению «лаунчер без сети» (AUDIT §29.5)");

        // 5. Экспортированные компоненты, кроме MainActivity, закрыты permission.
        List<String> open = new ArrayList<>();
        for (String tag : tags) {
            NodeList nodes = doc.getElementsByTagName(tag);
            for (int i = 0; i < nodes.getLength(); i++) {
                Element el = (Element) nodes.item(i);
                if (!"true".equals(el.getAttribute("android:exported"))) continue;
                String name = el.getAttribute("android:name");
                if (".MainActivity".equals(name)) continue;
                String perm = el.getAttribute("android:permission");
                if (perm == null || perm.trim().isEmpty()) {
                    open.add(tag + ":" + name);
                }
            }
        }
        check(open.isEmpty(),
                "exported=true без android:permission у: " + String.join(", ", open)
                + " — открытая поверхность приложения");

        // 6. QUERY_ALL_PACKAGES — фиксируем осознанный статус (F-06).
        check(perms.contains("android.permission.QUERY_ALL_PACKAGES"),
                "QUERY_ALL_PACKAGES не объявлен: если это осознанное снятие по решению владельца — правьте тест и §74");

        // 7. REQUEST_DELETE_PACKAGES — нужен для пункта «Удалить приложение».
        check(perms.contains("android.permission.REQUEST_DELETE_PACKAGES"),
                "REQUEST_DELETE_PACKAGES не объявлен — пункт «Удалить приложение» сломается молча");

        System.out.println("ManifestContractTest: " + n + " проверок пройдено");
        System.out.println("MANIFEST_CONTRACT_TESTS=" + n);
    }

    private static Element componentNamed(Document doc, String tag, String name) {
        NodeList nodes = doc.getElementsByTagName(tag);
        for (int i = 0; i < nodes.getLength(); i++) {
            Element el = (Element) nodes.item(i);
            if (name.equals(el.getAttribute("android:name"))) return el;
        }
        return null;
    }

    private static List<String> permissions(Document doc) {
        List<String> out = new ArrayList<>();
        NodeList nodes = doc.getElementsByTagName("uses-permission");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element el = (Element) nodes.item(i);
            out.add(el.getAttribute("android:name"));
        }
        return out;
    }

    private static String toXml(Element el) throws Exception {
        javax.xml.transform.TransformerFactory tf = javax.xml.transform.TransformerFactory.newInstance();
        tf.setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING, true);
        javax.xml.transform.Transformer tr = tf.newTransformer();
        tr.setOutputProperty(javax.xml.transform.OutputKeys.OMIT_XML_DECLARATION, "yes");
        java.io.StringWriter sw = new java.io.StringWriter();
        tr.transform(new javax.xml.transform.dom.DOMSource(el),
                new javax.xml.transform.stream.StreamResult(sw));
        return sw.toString();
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
