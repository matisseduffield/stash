import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import java.util.zip.*;

/**
 * Makes Stash for Android, with Google's own tools and nothing else in it.
 * java Build.java <Android SDK> <arm64|x64|both> <key file> <file with its password, or env:NAME> [out.apk]
 * Without a key file ("test") it makes one that's only for trying it out.
 */
public class Build {
    static final String VERSION = "0.2.0";
    static final int CODE = 3;
    static final boolean WINDOWS = File.separatorChar == '\\';
    static Path here = Path.of("").toAbsolutePath(), made = here.resolve("made");

    public static void main(String[] ask) throws Exception {
        Path sdk = Path.of(ask[0]);
        List<String> kinds = ask[1].equals("both") ? List.of("arm64", "x64") : List.of(ask[1]);
        Path tools = newest(sdk.resolve("build-tools")), jar = newest(sdk.resolve("platforms")).resolve("android.jar"), app = here.resolve("app/src/main");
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
        // Only the one for trying things out can be looked into and photographed.
        if (ask[2].equals("test")) manifest = manifest.replaceFirst("<application", "<application android:debuggable=\"true\"");
        Files.writeString(made.resolve("AndroidManifest.xml"), manifest);
        run(here, Map.of(), exe(tools, "aapt2"), "link", "-o", made.resolve("bare.apk").toString(), "-I", jar.toString(), "--manifest", made.resolve("AndroidManifest.xml").toString(), "--java", made.resolve("r").toString(),
            "--min-sdk-version", "30", "--target-sdk-version", "36", "--version-code", "" + CODE, "--version-name", VERSION, "-A", app.resolve("assets").toString(), "-0", "bin", made.resolve("res.zip").toString());

        List<String> java = new ArrayList<>(List.of(home("javac"), "--release", "17", "-encoding", "UTF-8", "-cp", jar.toString(), "-d", made.resolve("classes").toString()));
        java.addAll(files(app.resolve("java"), ".java"));
        java.addAll(files(made.resolve("r"), ".java"));
        run(here, Map.of(), java.toArray(String[]::new));
        List<String> d8 = new ArrayList<>(List.of(home("java"), "-cp", tools.resolve("lib/d8.jar").toString(), "com.android.tools.r8.D8", "--release", "--min-api", "30", "--lib", jar.toString(), "--output", made.toString()));
        d8.addAll(files(made.resolve("classes"), ".class"));
        run(here, Map.of(), d8.toArray(String[]::new));

        // Nobody's folders go along.
        String mine = System.getProperty("user.home").replace('\\', '/');
        for (String one : Stream.concat(files(made.resolve("lib"), ".so").stream(), files(made, ".dex").stream()).toList())
            if (new String(Files.readAllBytes(Path.of(one)), StandardCharsets.ISO_8859_1).replace('\\', '/').contains(mine)) throw new IOException(one + " says where it was made");

        Path loose = made.resolve("loose.apk"), even = made.resolve("even.apk"), out = Path.of(ask.length > 4 ? ask[4] : made.resolve("Stash-" + VERSION + (kinds.size() == 1 ? "" : "-both") + ".apk").toString());
        try (ZipFile in = new ZipFile(made.resolve("bare.apk").toFile()); ZipOutputStream to = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(loose)))) {
            for (ZipEntry one : Collections.list(in.entries())) put(to, one.getName(), in.getInputStream(one).readAllBytes(), one.getMethod() == ZipEntry.STORED);
            put(to, "classes.dex", Files.readAllBytes(made.resolve("classes.dex")), false);
            for (String lib : files(made.resolve("lib"), ".so")) put(to, made.relativize(Path.of(lib)).toString().replace('\\', '/'), Files.readAllBytes(Path.of(lib)), true);
        }
        run(here, Map.of(), exe(tools, "zipalign"), "-f", "-P", "16", "4", loose.toString(), even.toString());
        Path key = Path.of(ask[2]);
        String word;
        if (ask[2].equals("test")) {
            key = here.resolve("test.p12");
            Path only = here.resolve("test.txt");
            word = "file:" + only;
            if (!Files.exists(key)) {
                Files.writeString(only, "only for trying it out");
                run(here, Map.of(), home("keytool"), "-genkeypair", "-keystore", key.toString(), "-storetype", "PKCS12", "-storepass:file", only.toString(), "-alias", "stash", "-keyalg", "EC", "-groupname", "secp256r1", "-validity", "10000", "-dname", "CN=Stash test");
            }
        } else word = ask[3].startsWith("env:") ? ask[3] : "file:" + Path.of(ask[3]).toAbsolutePath();
        run(here, Map.of(), home("java"), "-jar", tools.resolve("lib/apksigner.jar").toString(), "sign", "--ks", key.toString(), "--ks-pass", word, "--ks-key-alias", "stash", "--v1-signing-enabled", "false", "--out", out.toString(), even.toString());
        run(here, Map.of(), home("java"), "-jar", tools.resolve("lib/apksigner.jar").toString(), "verify", "--print-certs", out.toString());
        run(here, Map.of(), exe(tools, "aapt2"), "dump", "permissions", out.toString());
        System.out.println("Made " + out + ", " + Files.size(out) / 1024 + " KB");
    }

    static void put(ZipOutputStream to, String name, byte[] what, boolean stored) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(315619200000L);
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
