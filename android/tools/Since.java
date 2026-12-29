import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.stream.*;
import javax.xml.parsers.*;
import org.w3c.dom.*;

/** What the app uses that the oldest Android it's for doesn't have yet: java Since.java <api-versions.xml> <made/classes> <oldest> */
public class Since {
    record Type(int since, List<String> up, Map<String, Integer> has) {}
    static final Map<String, Type> all = new HashMap<>();

    static int since(String type, String what) {
        Type of = all.get(type);
        if (of == null) return 0;
        int least = of.has.containsKey(what) ? Math.max(of.since, of.has.get(what)) : Integer.MAX_VALUE;
        for (String up : of.up) {
            int there = since(up, what);
            if (there > 0) least = Math.min(least, there);
        }
        return least == Integer.MAX_VALUE ? 0 : least;
    }

    public static void main(String[] ask) throws Exception {
        NodeList types = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new File(ask[0])).getElementsByTagName("class");
        for (int i = 0; i < types.getLength(); i++) {
            Element type = (Element) types.item(i);
            int since = number(type, 1);
            Type out = new Type(since, new ArrayList<>(), new HashMap<>());
            for (Node one = type.getFirstChild(); one != null; one = one.getNextSibling()) if (one instanceof Element e) {
                String name = e.getAttribute("name");
                if (e.getTagName().equals("extends") || e.getTagName().equals("implements")) out.up.add(name);
                else out.has.put(name, number(e, since));
            }
            all.put(type.getAttribute("name"), out);
        }
        int oldest = Integer.parseInt(ask[2]);
        List<String> run = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "javap").toString(), "-c", "-p"));
        try (Stream<Path> files = Files.walk(Path.of(ask[1]))) { files.filter(f -> f.toString().endsWith(".class")).forEach(f -> run.add(f.toString())); }
        Process javap = new ProcessBuilder(run).redirectErrorStream(true).start();
        Pattern use = Pattern.compile("// (?:Interface)?(Method|Field) ([\\w/$]+)\\.\"?([\\w<>$]+)\"?:(\\S+)");
        Pattern in = Pattern.compile("^(?:.* )?(?:class|interface|record) ([\\w.$]+)");
        Map<String, Set<String>> found = new TreeMap<>();
        int looked = 0;
        String where = "";
        for (String line : new BufferedReader(new InputStreamReader(javap.getInputStream())).lines().toList()) {
            Matcher now = in.matcher(line);
            if (!line.startsWith(" ") && now.find()) where = now.group(1);
            Matcher m = use.matcher(line);
            if (!m.find()) continue;
            String what = m.group(1).equals("Field") ? m.group(3) : m.group(3) + m.group(4);
            int since = since(m.group(2), what);
            looked++;
            if (since > oldest) found.computeIfAbsent(since + "  " + m.group(2) + "." + what, k -> new TreeSet<>()).add(where);
        }
        System.out.println(looked + " uses looked at");
        found.forEach((what, who) -> System.out.println(what + "  in " + who));
    }

    static int number(Element of, int otherwise) {
        String text = of.getAttribute("since").split("\\.")[0];
        return text.isEmpty() ? otherwise : Integer.parseInt(text);
    }
}
