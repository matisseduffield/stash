import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import java.util.zip.*;

/**
 * Makes Stash for Android, with Google's own tools and nothing else in it.
 * java Build.java <Android SDK> <arm64|x64|both> <key file> <file with its password, or env:NAME> [out.apk]
 * Without a key file ("test") it makes one that's only for trying it out. A key that isn't called "stash" in its file is asked for as file#name.
 * After out.apk: <what the old key signed for the new one, a file of "apksigner rotate"> <new key file#name> <file with its password>.
 * Then both sign, so it goes over an app with only the old key, and after it one with only the new key does too.
 * With an out.aab and Google's bundletool.jar after it, it's the one for the Play Store: that leaves its renewing to the store,
 * so it has no part that goes online. The key is then the one the store knows us by, not the one phones look at.
 */
public class Build {
    static final String VERSION = "0.3.0";
    /** Odd ones are the app from GitHub. The store's has the even one after it, so that it goes over the same version from GitHub. */
    static final int CODE = 21;
    static int code = CODE;
    static final boolean WINDOWS = File.separatorChar == '\\';
    static Path here = Path.of("").toAbsolutePath(), made = here.resolve("made");

    public static void main(String[] ask) throws Exception {
        Path sdk = Path.of(ask[0]);
        List<String> kinds = ask[1].equals("both") ? List.of("arm64", "x64") : List.of(ask[1]);
        Path tools = newest(sdk.resolve("build-tools")), jar = newest(sdk.resolve("platforms")).resolve("android.jar"), app = here.resolve("app/src/main");
        boolean store = ask.length > 4 && ask[4].endsWith(".aab");
        if (store && ask.length < 6) throw new IOException("Where is bundletool.jar?");
        if (!store && ask.length > 5 && ask.length != 8) throw new IOException("To hand over it takes three things: the file from apksigner rotate, the new key and its password");
        if (store) code++;
        wipe(made);
        Files.createDirectories(made.resolve("classes"));

        // The Rust part, the same as in Stash on the PC.
        for (String kind : kinds) {
            String target = kind.equals("arm64") ? "aarch64-linux-android" : "x86_64-linux-android";
            Path bin = newest(sdk.resolve("ndk")).resolve("toolchains/llvm/prebuilt/" + (WINDOWS ? "windows-x86_64" : "linux-x86_64") + "/bin");
            String clang = bin.resolve(target + "30-clang" + (WINDOWS ? ".cmd" : "")).toString(), ar = bin.resolve("llvm-ar" + (WINDOWS ? ".exe" : "")).toString();
            String name = target.replace('-', '_');
            run(here.resolve("core"), Map.of("CARGO_TARGET_" + name.toUpperCase() + "_LINKER", clang, "CC_" + name, clang, "AR_" + name, ar,
                "CARGO_ENCODED_RUSTFLAGS", String.join("\u001f", "-Clink-arg=-Wl,-z,max-page-size=16384",
                // Otherwise the finished app says in which folder of whose PC it was made.
                "--remap-path-prefix=" + System.getProperty("user.home") + "=home", "--remap-path-prefix=" + here + "=stash")), "cargo", "build", "--release", "--lib", "--locked", "--target", target);
            Path to = made.resolve("lib/" + (kind.equals("arm64") ? "arm64-v8a" : "x86_64"));
            Files.createDirectories(to);
            Files.copy(here.resolve("core/target/" + target + "/release/libstash.so"), to.resolve("libstash.so"));
        }

        run(here, Map.of(), exe(tools, "aapt2"), "compile", "--dir", app.resolve("res").toString(), "-o", made.resolve("res.zip").toString());
        String manifest = Files.readString(app.resolve("AndroidManifest.xml")).replaceFirst("<manifest ", "<manifest package=\"cc.taskbar.stash\" ");
        if (store) {
            manifest = manifest.replaceFirst("(?s)    <!-- Only for new versions.*?<!-- up to here[^\n]*\n", "").replaceAll(" *<receiver android:name=\"\\.Renew[^\n]*\n", "");
            if (manifest.contains("INTERNET") || manifest.contains("PACKAGES") || manifest.contains("NETWORK") || manifest.contains("NOTIFICATIONS") || manifest.contains("Renew")) throw new IOException("The one for the store asks for too much");
        }
        // Only the one for trying things out can be looked into and photographed.
        if (ask[2].equals("test")) manifest = manifest.replaceFirst("<application", "<application android:debuggable=\"true\"");
        Files.writeString(made.resolve("AndroidManifest.xml"), manifest);
        link(tools, jar, app, made.resolve("bare.apk"), "--java", made.resolve("r").toString());

        List<String> java = new ArrayList<>(List.of(home("javac"), "--release", "17", "-encoding", "UTF-8", "-cp", jar.toString(), "-d", made.resolve("classes").toString()));
        // The store's Renew comes instead of the other one, never beside it.
        java.addAll(files(app.resolve("java"), ".java").stream().filter(one -> !store || !one.endsWith("Renew.java")).toList());
        if (store) java.addAll(files(here.resolve("app/src/store/java"), ".java"));
        java.addAll(files(made.resolve("r"), ".java"));
        run(here, Map.of(), java.toArray(String[]::new));
        List<String> d8 = new ArrayList<>(List.of(home("java"), "-cp", tools.resolve("lib/d8.jar").toString(), "com.android.tools.r8.D8", "--release", "--min-api", "30", "--lib", jar.toString(), "--output", made.toString()));
        d8.addAll(files(made.resolve("classes"), ".class"));
        run(here, Map.of(), d8.toArray(String[]::new));

        // Nobody's folders go along.
        for (String one : Stream.concat(files(made.resolve("lib"), ".so").stream(), files(made, ".dex").stream()).toList()) quiet(one, Files.readAllBytes(Path.of(one)));

        if (store) {
            bundle(ask, tools, jar, app);
            return;
        }
        Path loose = made.resolve("loose.apk"), even = made.resolve("even.apk"), out = Path.of(ask.length > 4 ? ask[4] : made.resolve("Stash-" + VERSION + (kinds.size() == 1 ? "" : "-both") + ".apk").toString());
        try (ZipFile in = new ZipFile(made.resolve("bare.apk").toFile()); ZipOutputStream to = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(loose)))) {
            for (ZipEntry one : Collections.list(in.entries())) put(to, one.getName(), in.getInputStream(one).readAllBytes(), one.getMethod() == ZipEntry.STORED);
            put(to, "classes.dex", Files.readAllBytes(made.resolve("classes.dex")), false);
            for (String lib : files(made.resolve("lib"), ".so")) put(to, made.relativize(Path.of(lib)).toString().replace('\\', '/'), Files.readAllBytes(Path.of(lib)), true);
        }
        run(here, Map.of(), exe(tools, "zipalign"), "-f", "-P", "16", "4", loose.toString(), even.toString());
        List<String> sign = new ArrayList<>(List.of(home("java"), "-jar", tools.resolve("lib/apksigner.jar").toString(), "sign", "--v1-signing-enabled", "false", "--out", out.toString()));
        // From Android 11 on the new key counts, which is every phone Stash runs on.
        if (ask.length == 8) sign.addAll(List.of("--lineage", ask[5], "--rotation-min-sdk-version", "30"));
        sign.addAll(List.of("--ks", key(ask).toString(), "--ks-pass", word(ask), "--ks-key-alias", name(ask[2])));
        if (ask.length == 8) sign.addAll(List.of("--next-signer", "--ks", file(ask[6]).toString(), "--ks-pass", word(ask[7]), "--ks-key-alias", name(ask[6])));
        sign.add(even.toString());
        run(here, Map.of(), sign.toArray(String[]::new));
        run(here, Map.of(), home("java"), "-jar", tools.resolve("lib/apksigner.jar").toString(), "verify", "--print-certs", out.toString());
        run(here, Map.of(), exe(tools, "aapt2"), "dump", "permissions", out.toString());
        System.out.println("Made " + out + ", " + Files.size(out) / 1024 + " KB");
    }

    static void link(Path tools, Path jar, Path app, Path out, String... more) throws Exception {
        List<String> all = new ArrayList<>(List.of(exe(tools, "aapt2"), "link", "-o", out.toString(), "-I", jar.toString(), "--manifest", made.resolve("AndroidManifest.xml").toString(),
            "--min-sdk-version", "30", "--target-sdk-version", "36", "--version-code", "" + code, "--version-name", VERSION, "-A", app.resolve("assets").toString(), "-0", "bin", made.resolve("res.zip").toString()));
        all.addAll(List.of(more));
        run(here, Map.of(), all.toArray(String[]::new));
    }

    /** What the Play Store takes: the parts of the app in Google's own order. The store makes the apps for the phones from it. */
    static void bundle(String[] ask, Path tools, Path jar, Path app) throws Exception {
        Path parts = made.resolve("parts.apk"), base = made.resolve("base.zip"), how = made.resolve("how.json"), out = Path.of(ask[4]).toAbsolutePath();
        // Without the last word it notes from which folder on this PC every colour and picture came.
        link(tools, jar, app, parts, "--proto-format", "--exclude-sources");
        try (ZipFile in = new ZipFile(parts.toFile()); ZipOutputStream to = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(base)))) {
            for (ZipEntry one : Collections.list(in.entries())) put(to, one.getName().equals("AndroidManifest.xml") ? "manifest/AndroidManifest.xml" : one.getName(), in.getInputStream(one).readAllBytes(), false);
            put(to, "dex/classes.dex", Files.readAllBytes(made.resolve("classes.dex")), false);
            for (String lib : files(made.resolve("lib"), ".so")) put(to, made.relativize(Path.of(lib)).toString().replace('\\', '/'), Files.readAllBytes(Path.of(lib)), false);
        }
        // The Rust part lies open and even, for phones with big memory pages too, and so do the logos.
        Files.writeString(how, "{\"optimizations\": {\"uncompressNativeLibraries\": {\"enabled\": true, \"alignment\": \"PAGE_ALIGNMENT_16K\"}}, \"compression\": {\"uncompressedGlob\": [\"assets/**.bin\"]}}");
        Files.deleteIfExists(out);
        run(here, Map.of(), home("java"), "-jar", ask[5], "build-bundle", "--modules=" + base, "--config=" + how, "--output=" + out);
        String word = word(ask);
        run(here, Map.of(), home("jarsigner"), "-keystore", key(ask).toString(), "-storetype", "PKCS12", word.startsWith("env:") ? "-storepass:env" : "-storepass:file", word.substring(word.indexOf(':') + 1), "-digestalg", "SHA-256", out.toString(), name(ask[2]));
        run(here, Map.of(), home("java"), "-jar", ask[5], "validate", "--bundle=" + out);
        run(here, Map.of(), home("java"), "-jar", ask[5], "dump", "manifest", "--bundle=" + out);
        System.out.println("Made " + out + ", " + Files.size(out) / 1024 + " KB");
    }

    static Path key(String[] ask) throws Exception {
        if (!ask[2].equals("test")) return file(ask[2]);
        Path key = here.resolve("test.p12"), only = here.resolve("test.txt");
        if (!Files.exists(key)) {
            Files.writeString(only, "only for trying it out");
            run(here, Map.of(), home("keytool"), "-genkeypair", "-keystore", key.toString(), "-storetype", "PKCS12", "-storepass:file", only.toString(), "-alias", "stash", "-keyalg", "EC", "-groupname", "secp256r1", "-validity", "10000", "-dname", "CN=Stash test");
        }
        return key;
    }

    static String word(String[] ask) {
        return ask[2].equals("test") ? "file:" + here.resolve("test.txt") : word(ask[3]);
    }

    static String word(String where) { return where.startsWith("env:") ? where : "file:" + Path.of(where).toAbsolutePath(); }

    /** The two halves of file#name. */
    static Path file(String key) { return Path.of(key.contains("#") ? key.substring(0, key.lastIndexOf('#')) : key); }
    static String name(String key) { return key.contains("#") ? key.substring(key.lastIndexOf('#') + 1) : "stash"; }

    /** Whatever goes in the app says nothing about the PC it was made on. */
    static void quiet(String name, byte[] what) throws IOException {
        String said = new String(what, StandardCharsets.ISO_8859_1).replace('\\', '/');
        for (String mine : List.of(System.getProperty("user.home"), here.toString())) if (said.contains(mine.replace('\\', '/'))) throw new IOException(name + " says where it was made");
    }

    static void put(ZipOutputStream to, String name, byte[] what, boolean stored) throws IOException {
        // On Windows aapt2 names a file in a folder of the assets so that no phone finds it. They all lie side by side.
        if (name.indexOf('\\') >= 0) throw new IllegalStateException("No phone would find " + name);
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(315619200000L);
        quiet(name, what);
        if (stored) {
            CRC32 sum = new CRC32();
            sum.update(what);
            entry.setMethod(ZipEntry.STORED);
            entry.setSize(what.length);
            entry.setCrc(sum.getValue());
        }
        to.putNextEntry(entry);
        to.write(what);
        to.closeEntry();
    }

    static Path newest(Path in) throws IOException {
        try (Stream<Path> all = Files.list(in)) {
            return all.filter(Files::isDirectory).max(Comparator.comparing(path -> Arrays.stream(path.getFileName().toString().split("\\D+")).filter(part -> !part.isEmpty()).map(part -> String.format("%012d", Long.parseLong(part))).collect(Collectors.joining(".")))).orElseThrow();
        }
    }

    static List<String> files(Path in, String ending) throws IOException {
        try (Stream<Path> all = Files.walk(in)) { return all.filter(path -> path.toString().endsWith(ending)).map(Path::toString).sorted().toList(); }
    }

    static void wipe(Path what) throws IOException {
        if (!Files.exists(what)) return;
        try (Stream<Path> all = Files.walk(what)) { for (Path one : all.sorted(Comparator.reverseOrder()).toList()) Files.delete(one); }
    }

    static String exe(Path tools, String name) { return tools.resolve(name + (WINDOWS ? ".exe" : "")).toString(); }
    static String home(String name) { return Path.of(System.getProperty("java.home"), "bin", name + (WINDOWS ? ".exe" : "")).toString(); }

    static void run(Path in, Map<String, String> with, String... what) throws Exception {
        // A long list of files doesn't fit on a line in Windows.
        List<String> all = new ArrayList<>(List.of(what));
        if (what[0].contains("java") && String.join(" ", what).length() > 7000) {
            Path list = Files.createTempFile(made, "ask", ".txt");
            int from = what[0].contains("javac") ? 1 : 4;
            Files.write(list, all.subList(from, all.size()).stream().map(one -> from == 1 ? "\"" + one.replace("\\", "\\\\") + "\"" : one).toList());
            all = new ArrayList<>(all.subList(0, from));
            all.add("@" + list);
        }
        ProcessBuilder job = new ProcessBuilder(all).directory(in.toFile()).inheritIO();
        job.environment().putAll(with);
        if (job.start().waitFor() != 0) throw new IOException("Didn't work: " + what[0] + " " + (what.length > 1 ? what[1] : ""));
    }
}
