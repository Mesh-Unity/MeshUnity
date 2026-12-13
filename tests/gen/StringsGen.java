// SPDX-License-Identifier: GPL-3.0-only
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Host tests only: writes R.java and PtStrings.java from app/src/main/res/values-pt/strings.xml, so the classes that
 * call Text.get(R.string.x) compile without Android and answer in Portuguese (tests/host/org/meshunity/app/Text.java).
 * Usage: java StringsGen <values-pt/strings.xml> <output folder>
 */
public final class StringsGen {
    public static void main(String[] args) throws Exception {
        Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new File(args[0]));
        List<String> names = new ArrayList<>(), texts = new ArrayList<>(), pluralNames = new ArrayList<>();
        List<String[]> plurals = new ArrayList<>();
        NodeList strings = doc.getElementsByTagName("string");
        for (int i = 0; i < strings.getLength(); i++) {
            Element e = (Element) strings.item(i);
            names.add(e.getAttribute("name"));
            texts.add(android(e.getTextContent()));
        }
        NodeList groups = doc.getElementsByTagName("plurals");
        for (int i = 0; i < groups.getLength(); i++) {
            Element e = (Element) groups.item(i);
            String one = null, other = null;
            NodeList items = e.getElementsByTagName("item");
            for (int j = 0; j < items.getLength(); j++) {
                Element item = (Element) items.item(j);
                String text = android(item.getTextContent());
                if (item.getAttribute("quantity").equals("one")) one = text;
                if (item.getAttribute("quantity").equals("other")) other = text;
            }
            pluralNames.add(e.getAttribute("name"));
            plurals.add(new String[]{one == null ? other : one, other});
        }
        File out = new File(args[1], "org/meshunity/app");
        out.mkdirs();
        StringBuilder r = new StringBuilder("package org.meshunity.app;\n\nfinal class R {\n    static final class string {\n");
        for (int i = 0; i < names.size(); i++) r.append("        static final int ").append(names.get(i)).append(" = ").append(i).append(";\n");
        r.append("    }\n\n    static final class plurals {\n");
        for (int i = 0; i < pluralNames.size(); i++) r.append("        static final int ").append(pluralNames.get(i)).append(" = ").append(i).append(";\n");
        r.append("    }\n}\n");
        Files.write(new File(out, "R.java").toPath(), r.toString().getBytes(StandardCharsets.UTF_8));
        StringBuilder p = new StringBuilder("package org.meshunity.app;\n\nfinal class PtStrings {\n    static final String[] STRING = {\n");
        for (String text : texts) p.append("        ").append(literal(text)).append(",\n");
        p.append("    };\n\n    static final String[][] PLURALS = {\n");
        for (String[] pair : plurals) p.append("        {").append(literal(pair[0])).append(", ").append(literal(pair[1])).append("},\n");
        p.append("    };\n}\n");
        Files.write(new File(out, "PtStrings.java").toPath(), p.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** The text as Android hands it over: quotes keep spaces, otherwise spaces collapse; backslash escapes resolved. */
    static String android(String raw) {
        StringBuilder out = new StringBuilder();
        boolean quoted = false, space = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\\' && i + 1 < raw.length()) {
                char next = raw.charAt(++i);
                out.append(next == 'n' ? '\n' : next == 't' ? '\t' : next);
                space = false;
            } else if (c == '"') {
                quoted = !quoted;
            } else if (!quoted && Character.isWhitespace(c)) {
                if (!space) out.append(' ');
                space = true;
            } else {
                out.append(c);
                space = false;
            }
        }
        String text = out.toString();
        return raw.trim().startsWith("\"") ? text : text.trim();
    }

    static String literal(String text) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c == '\n') b.append("\\n");
            else if (c == '\t') b.append("\\t");
            else if (c < 32) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }
}
