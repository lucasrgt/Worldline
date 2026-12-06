import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Stages a throwaway-signed Maven Central Portal bundle from a Maven repository tree and validates
 * all offline Central publishing requirements without contacting any remote registry.
 */
public final class CentralBundleTool {
    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(1980, 2, 1, 0, 0, 0);
    private static final Set<String> PRIMARY_SUFFIXES = Set.of(".pom", ".jar");
    private static final List<String> DIGEST_ALGOS = List.of("MD5", "SHA-1", "SHA-256", "SHA-512");
    private static final List<String> DIGEST_EXTS = List.of(".md5", ".sha1", ".sha256", ".sha512");

    private CentralBundleTool() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length == 1 && "--self-test".equals(arguments[0])) {
            selfTest();
            return;
        }
        String mode = arguments.length > 0 ? arguments[0] : "";
        Path mavenRepo = null;
        Path bundleZip = null;
        Path gnupgHome = null;
        for (int i = 1; i < arguments.length; i++) {
            switch (arguments[i]) {
                case "--repo" -> mavenRepo = Path.of(arguments[++i]).toAbsolutePath().normalize();
                case "--bundle" -> bundleZip = Path.of(arguments[++i]).toAbsolutePath().normalize();
                case "--gnupg" -> gnupgHome = Path.of(arguments[++i]).toAbsolutePath().normalize();
                default -> throw new IllegalArgumentException("unknown argument: " + arguments[i]);
            }
        }
        if ("stage".equals(mode)) {
            if (mavenRepo == null || bundleZip == null || gnupgHome == null)
                throw new IllegalArgumentException("stage requires --repo, --bundle, --gnupg");
            stageBundle(mavenRepo, bundleZip, gnupgHome);
            List<String> problems = validateBundle(bundleZip, gnupgHome);
            if (!problems.isEmpty()) throw new IllegalStateException(String.join("\n", problems));
            System.out.println("WORLDLINE_CENTRAL_DRYRUN=PASS bundle=" + bundleZip);
            printOnlineChecks();
        } else if ("validate".equals(mode)) {
            if (bundleZip == null || gnupgHome == null)
                throw new IllegalArgumentException("validate requires --bundle, --gnupg");
            List<String> problems = validateBundle(bundleZip, gnupgHome);
            if (!problems.isEmpty()) throw new IllegalStateException(String.join("\n", problems));
            System.out.println("WORLDLINE_CENTRAL_VALIDATE=PASS bundle=" + bundleZip);
        } else {
            throw new IllegalArgumentException(
                    "usage: CentralBundleTool stage|validate|--self-test [--repo D --bundle Z --gnupg G]");
        }
    }

    static void stageBundle(Path mavenRepo, Path bundleZip, Path gnupgHome) throws Exception {
        if (!Files.isDirectory(mavenRepo)) throw new IllegalStateException("missing maven repo: " + mavenRepo);
        Path stagingTree = Files.createTempDirectory("worldline-central-tree-");
        try {
            List<Path> allFiles = new ArrayList<>();
            collectRegularFiles(mavenRepo, allFiles);
            TreeMap<String, byte[]> entries = new TreeMap<>();
            for (Path file : allFiles) {
                String rel = mavenRepo.relativize(file).toString().replace('\\', '/');
                if (rel.endsWith("/maven-metadata.xml") || rel.contains("maven-metadata")
                        || rel.endsWith(".module") || endsWithAny(rel, DIGEST_EXTS) || rel.endsWith(".asc")) {
                    continue;
                }
                if (endsWithAny(rel, List.of(".pom", ".jar"))) {
                    byte[] payload = Files.readAllBytes(file);
                    Path staged = stagingTree.resolve(rel);
                    Files.createDirectories(staged.getParent());
                    Files.write(staged, payload);
                    entries.put(rel, payload);

                    for (int d = 0; d < DIGEST_ALGOS.size(); d++) {
                        String hex = digestHex(DIGEST_ALGOS.get(d), payload);
                        entries.put(rel + DIGEST_EXTS.get(d), hex.getBytes(StandardCharsets.US_ASCII));
                    }
                    Path asc = stagingTree.resolve(rel + ".asc");
                    signFile(gnupgHome, staged, asc);
                    entries.put(rel + ".asc", Files.readAllBytes(asc));
                }
            }
            if (entries.isEmpty()) throw new IllegalStateException("no artifacts staged from " + mavenRepo);
            Files.createDirectories(bundleZip.getParent());
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(bundleZip))) {
                for (var entry : entries.entrySet()) {
                    ZipEntry ze = new ZipEntry(entry.getKey());
                    ze.setTimeLocal(FIXED_TIME);
                    zip.putNextEntry(ze);
                    zip.write(entry.getValue());
                    zip.closeEntry();
                }
            }
        } finally {
            deleteTree(stagingTree);
        }
    }

    static List<String> validateBundle(Path bundleZip, Path gnupgHome) throws Exception {
        List<String> problems = new ArrayList<>();
        if (!Files.isRegularFile(bundleZip)) {
            problems.add("missing bundle zip: " + bundleZip);
            return problems;
        }
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipFile zip = new ZipFile(bundleZip.toFile())) {
            var en = zip.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (!e.isDirectory()) entries.put(e.getName(), zip.getInputStream(e).readAllBytes());
            }
        }
        List<String> poms = entries.keySet().stream().filter(k -> k.endsWith(".pom")).sorted().toList();
        if (poms.isEmpty()) problems.add("bundle contains no .pom descriptors");
        Path verifyTmp = Files.createTempDirectory("worldline-central-verify-");
        try {
            for (String pomPath : poms) {
                validateCoordinate(pomPath, entries, verifyTmp, gnupgHome, problems);
            }
        } finally {
            deleteTree(verifyTmp);
        }
        return problems;
    }

    private static void validateCoordinate(
            String pomPath, Map<String, byte[]> entries, Path verifyTmp, Path gnupgHome, List<String> problems)
            throws Exception {
        Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new ByteArrayInputStream(entries.get(pomPath)));
        Element root = doc.getDocumentElement();
        String groupId = text(root, "groupId");
        String artifactId = text(root, "artifactId");
        String version = text(root, "version");
        String packaging = text(root, "packaging");
        if (packaging.isEmpty()) packaging = "jar";
        if (groupId.isEmpty() || artifactId.isEmpty() || version.isEmpty()) {
            problems.add(pomPath + ": missing groupId/artifactId/version");
            return;
        }
        if (version.contains("-SNAPSHOT")) problems.add(pomPath + ": SNAPSHOT version forbidden on Central");
        String expectedPrefix = groupId.replace('.', '/') + "/" + artifactId + "/" + version + "/";
        String base = expectedPrefix + artifactId + "-" + version;
        if (!pomPath.equals(base + ".pom"))
            problems.add(pomPath + ": path does not match coordinate " + expectedPrefix);
        for (String tag : List.of("name", "description", "url")) {
            if (text(root, tag).isEmpty()) problems.add(pomPath + ": missing POM <" + tag + ">");
        }
        if (!hasTag(root, "license")) problems.add(pomPath + ": missing POM <licenses>/<license>");
        if (!hasTag(root, "developer")) problems.add(pomPath + ": missing POM <developers>/<developer>");
        if (!hasTag(root, "scm")) problems.add(pomPath + ": missing POM <scm>");

        List<String> required = new ArrayList<>();
        required.add(base + ".pom");
        if ("jar".equals(packaging)) {
            required.add(base + ".jar");
            required.add(base + "-sources.jar");
            required.add(base + "-javadoc.jar");
        } else {
            required.add(base + "-sources.jar");
        }
        for (String filePath : required) {
            byte[] payload = entries.get(filePath);
            if (payload == null) {
                problems.add("missing required artifact: " + filePath);
                continue;
            }
            verifyPrimaryFile(filePath, payload, entries, verifyTmp, gnupgHome, problems);
            if (filePath.endsWith(".jar")) inspectJarContents(filePath, payload, verifyTmp, problems);
        }
    }

    private static void verifyPrimaryFile(
            String filePath, byte[] payload, Map<String, byte[]> entries,
            Path verifyTmp, Path gnupgHome, List<String> problems) throws Exception {
        for (int d = 0; d < DIGEST_ALGOS.size(); d++) {
            String ext = DIGEST_EXTS.get(d);
            byte[] sidecar = entries.get(filePath + ext);
            if (sidecar == null) {
                problems.add("missing checksum " + filePath + ext);
                continue;
            }
            String actual = digestHex(DIGEST_ALGOS.get(d), payload);
            String recorded = new String(sidecar, StandardCharsets.US_ASCII).trim();
            if (!actual.equals(recorded))
                problems.add("checksum mismatch on " + filePath + ext);
        }
        byte[] asc = entries.get(filePath + ".asc");
        if (asc == null) {
            problems.add("missing GPG signature " + filePath + ".asc");
            return;
        }
        Path payloadFile = verifyTmp.resolve("payload");
        Path ascFile = verifyTmp.resolve("payload.asc");
        Files.write(payloadFile, payload);
        Files.write(ascFile, asc);
        int exit = runProcess(List.of(
                "gpg", "--homedir", gnupgHome.toString(), "--batch", "--verify",
                ascFile.toString(), payloadFile.toString()));
        if (exit != 0) problems.add("GPG signature verification failed for " + filePath);
    }

    private static void inspectJarContents(
            String jarPath, byte[] jarBytes, Path tmp, List<String> problems) throws IOException {
        Path disk = tmp.resolve("inspect.jar");
        Files.write(disk, jarBytes);
        boolean hasLicense = false;
        boolean hasNotices = false;
        try (ZipFile zip = new ZipFile(disk.toFile())) {
            var en = zip.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String name = e.getName();
                if (name.startsWith("net/minecraft/") || name.startsWith("com/mojang/")
                        || name.endsWith(".jar") || name.endsWith(".zip")) {
                    problems.add(jarPath + ": forbidden entry " + name);
                }
                if ("META-INF/LICENSE".equals(name) || "LICENSE".equals(name)) hasLicense = true;
                if ("META-INF/THIRD_PARTY_NOTICES.md".equals(name)
                        || "THIRD_PARTY_NOTICES.md".equals(name)) hasNotices = true;
            }
        }
        if (!hasLicense) problems.add(jarPath + ": missing embedded LICENSE");
        if (!hasNotices) problems.add(jarPath + ": missing embedded THIRD_PARTY_NOTICES.md");
    }

    private static void signFile(Path gnupgHome, Path target, Path asc) throws Exception {
        int exit = runProcess(List.of(
                "gpg", "--homedir", gnupgHome.toString(), "--batch", "--yes",
                "--pinentry-mode", "loopback", "--passphrase", "",
                "--armor", "--detach-sign", "--output", asc.toString(), target.toString()));
        if (exit != 0) throw new IllegalStateException("gpg detach-sign failed for " + target);
    }

    private static int runProcess(List<String> cmd) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        p.getInputStream().readAllBytes();
        return p.waitFor();
    }

    private static String text(Element root, String tag) {
        NodeList nodes = root.getElementsByTagName(tag);
        for (int i = 0; i < nodes.getLength(); i++) {
            if (nodes.item(i).getParentNode() == root) return nodes.item(i).getTextContent().trim();
        }
        return "";
    }

    private static boolean hasTag(Element root, String tag) {
        return root.getElementsByTagName(tag).getLength() > 0;
    }

    private static String digestHex(String algo, byte[] data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance(algo).digest(data));
    }

    private static boolean endsWithAny(String s, List<String> suffixes) {
        for (String suf : suffixes) if (s.endsWith(suf)) return true;
        return false;
    }

    private static void collectRegularFiles(Path dir, List<Path> out) throws IOException {
        List<Path> children;
        try (Stream<Path> s = Files.list(dir)) {
            children = s.sorted().toList();
        }
        for (Path p : children) {
            if (Files.isDirectory(p)) collectRegularFiles(p, out);
            else out.add(p);
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (Stream<Path> s = Files.list(dir)) {
            for (Path p : s.toList()) {
                if (Files.isDirectory(p)) deleteTree(p);
                else Files.delete(p);
            }
        }
        Files.delete(dir);
    }

    private static void printOnlineChecks() {
        System.out.println("ONLINE_ONLY_CENTRAL_CHECKS:");
        System.out.println("  1. Namespace ownership verification for org.lazuria via DNS TXT record or GitHub repo.");
        System.out.println("  2. Sonatype Central Portal bearer token authentication (PORTAL_USER / PORTAL_PASS).");
        System.out.println("  3. Central Portal REST bundle upload & server-side validation state transition.");
        System.out.println("  4. Public keyserver distribution & lookup of the owner's GPG key fingerprint.");
        System.out.println("  5. Immutability check against already-published version coordinates in Maven Central.");
        System.out.println("  6. Remote deployment promotion/drop decision in Sonatype Central Portal.");
    }

    private static void selfTest() throws Exception {
        Path tmp = Files.createTempDirectory("worldline-central-selftest-");
        try {
            Path gpg = tmp.resolve("gnupg");
            Files.createDirectories(gpg);
            Files.setPosixFilePermissions(gpg,
                    java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
            String batch = "%no-protection\nKey-Type: RSA\nKey-Length: 2048\nName-Real: Dry Run Key\n"
                    + "Name-Email: rel-dryrun@lazuria.invalid\nExpire-Date: 0\n%commit\n";
            Path batchFile = tmp.resolve("genkey.batch");
            Files.writeString(batchFile, batch, StandardCharsets.UTF_8);
            int keyExit = runProcess(List.of("gpg", "--homedir", gpg.toString(), "--batch",
                    "--gen-key", batchFile.toString()));
            if (keyExit != 0) throw new IllegalStateException("gpg --gen-key failed");

            Path repo = tmp.resolve("m2/org/lazuria/worldline-api/1.463.0");
            Files.createDirectories(repo);
            Files.writeString(repo.resolve("worldline-api-1.463.0.pom"),
                    "<project><modelVersion>4.0.0</modelVersion><groupId>org.lazuria</groupId>"
                    + "<artifactId>worldline-api</artifactId><version>1.463.0</version>"
                    + "<name>Worldline API</name><description>API</description><url>https://lazuria.org</url>"
                    + "<licenses><license><name>MIT</name><url>https://opensource.org/license/mit</url></license>"
                    + "</licenses><developers><developer><id>lazuria</id></developer></developers>"
                    + "<scm><url>https://github.com/Project-Lazuria/Worldline</url></scm></project>\n");
            for (String suffix : List.of(".jar", "-sources.jar", "-javadoc.jar")) {
                try (ZipOutputStream z = new ZipOutputStream(
                        Files.newOutputStream(repo.resolve("worldline-api-1.463.0" + suffix)))) {
                    z.putNextEntry(new ZipEntry("META-INF/LICENSE"));
                    z.write("MIT\n".getBytes(StandardCharsets.UTF_8));
                    z.closeEntry();
                    z.putNextEntry(new ZipEntry("META-INF/THIRD_PARTY_NOTICES.md"));
                    z.write("# Notices\n".getBytes(StandardCharsets.UTF_8));
                    z.closeEntry();
                }
            }
            Path bundle = tmp.resolve("bundle.zip");
            stageBundle(tmp.resolve("m2"), bundle, gpg);
            List<String> ok = validateBundle(bundle, gpg);
            if (!ok.isEmpty()) throw new IllegalStateException("self-test bundle failed: " + ok);

            // Tamper test: inject broken bundle missing -javadoc.jar.asc
            Map<String, byte[]> tampered = new TreeMap<>();
            try (ZipFile zf = new ZipFile(bundle.toFile())) {
                var en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry ze = en.nextElement();
                    if (!ze.getName().endsWith("-javadoc.jar.asc"))
                        tampered.put(ze.getName(), zf.getInputStream(ze).readAllBytes());
                }
            }
            Path badBundle = tmp.resolve("bad-bundle.zip");
            try (ZipOutputStream zo = new ZipOutputStream(Files.newOutputStream(badBundle))) {
                for (var e : tampered.entrySet()) {
                    zo.putNextEntry(new ZipEntry(e.getKey()));
                    zo.write(e.getValue());
                    zo.closeEntry();
                }
            }
            List<String> failed = validateBundle(badBundle, gpg);
            if (failed.stream().noneMatch(s -> s.contains(".asc")))
                throw new IllegalStateException("expected missing .asc detection, got: " + failed);
            System.out.println("  central bundle tool self-test: passed");
        } finally {
            deleteTree(tmp);
        }
    }
}
