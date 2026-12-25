package worldline.cli;

import static worldline.cli.PlaytestCliTest.invoke;
import static worldline.cli.PlaytestCliTest.require;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import worldline.cli.PlaytestCliTest.RunResult;
import worldline.testkit.InstalledMods;

/** The part of {@link PlaytestCliTest} for {@code worldline playtest cases|check}. */
final class PlaytestCheckCases {
    private PlaytestCheckCases() {
    }

    /** The frozen light-pair trace is published, so a candidate is compared with it without a game. */
    static void run(Path temp, String copy) throws Exception {
        RunResult list = invoke("playtest", "cases");
        List<String> lines = list.out().lines().toList();
        require(list.status() == 0 && lines.size() == 1240 && lines.get(1239).equals("1239 cases"),
                "cases: " + lines.size() + list.err());
        require(lines.stream().filter(line -> line.contains("\tnot alone: ")).count() == 85,
                "cases that need a group");
        require(invoke("playtest", "cases", "saves/*").out().endsWith("\n28 cases\n"), "a pattern names cases");
        RunResult mixed = invoke("playtest", "check", "protocol/m115-lever-activation", "lighting/light-pair",
                "--candidate=unused", "--server=unused", "--work=" + temp.resolve("check"), "--jobs=2");
        require(mixed.status() == 1 && mixed.out().contains("a protocol case needs --server, not --candidate")
                && mixed.out().contains("--server is for the protocol cases")
                && mixed.out().indexOf("lighting/") < mixed.out().indexOf("protocol/"), "mixed: " + mixed.out());
        RunResult unknown = invoke("playtest", "check", "saves/no-such-case");
        require(unknown.status() != 0 && unknown.err().contains("no frozen case matches saves/no-such-case"),
                "unknown case: " + unknown.err());
        require(invoke("playtest", "check").status() == 2, "check needs a case");
        require(invoke("playtest", "check", "saves/*", "--jobs=0").status() == 2, "jobs start at 1");

        Path official = Path.of("evidence/b1.7.3/vanilla/lighting/light-pair.trace").toAbsolutePath();
        Path changed = temp.resolve("changed.trace");
        String text = Files.readString(official, StandardCharsets.UTF_8);
        Files.writeString(changed, text.replace("b 6 100 -58 89 0", "b 6 100 -58 50 0"), StandardCharsets.UTF_8);
        require(!Files.readString(changed).equals(text), "the trace has the glowstone");
        RunResult same = invoke("playtest", "check", "lighting/light-pair", "--work=" + temp.resolve("check"),
                "--candidate=" + copy + official + " {output}");
        require(same.status() == 0 && same.out().startsWith("SAME\tlighting/light-pair\t")
                && same.out().contains("\nsame=1\ndifferent=0\nfailed=0\nskipped=0\n"),
                "same: " + same.out() + same.err());
        RunResult differs = invoke("playtest", "check", "lighting/light-pair", "--work=" + temp.resolve("check"),
                "--candidate=" + copy + changed + " {output}", "--out=" + temp.resolve("found"));
        require(differs.status() == 3 && differs.out().contains("first difference at tick 1, block(6,100,-58)")
                && Files.readString(temp.resolve("found/lighting/light-pair.diff")).contains("first.unit=tick 1")
                && Files.isRegularFile(temp.resolve("found/lighting/light-pair.trace")),
                "different: " + differs.out() + differs.err());
        mods(temp);
    }

    /** What the command decides about mods before it starts a server. */
    private static void mods(Path temp) throws Exception {
        String plain = "--mod=" + archive(temp.resolve("plain.jar"), "mod_Plain.class", "");
        Path station = archive(temp.resolve("station.jar"), "fabric.mod.json", "{\"depends\":{\"stationapi\":\"*\"}}");
        Path fabric = archive(temp.resolve("fabric.jar"), "fabric.mod.json", "{\"depends\":{}}");
        require(InstalledMods.of(List.of(temp.resolve("plain.jar")), null, null).loader().equals("modloadermp")
                && InstalledMods.of(List.of(station), null, null).loader().equals("stationapi")
                && InstalledMods.of(List.of(fabric), null, null).loader().equals("ornithe"), "the loader of a mod");
        String work = "--work=" + temp.resolve("check"), light = "lighting/light-pair";
        require(invoke("playtest", "check", light, "--loader=ornithe").status() == 2
                && invoke("playtest", "check", light, plain, "--server=unused").status() == 2, "mod options");
        RunResult mixed = invoke("playtest", "check", light, work, plain, "--mod=" + station);
        require(mixed.status() == 1 && mixed.err().contains("name one with --loader"), "two loaders: " + mixed.err());
        RunResult unknown = invoke("playtest", "check", light, work, plain, "--loader=none");
        require(unknown.status() == 1
                && unknown.err().contains("no loader none for the server-simulation cases; use one of ")
                && unknown.err().contains("modloadermp, ornithe, stationapi"), "unknown loader: " + unknown.err());
        RunResult client = invoke("playtest", "check", "client-simulation/beds", work, plain,
                "--loader=lazuli-loader+modloadermp");
        require(client.status() == 1 && client.err().contains("for the client-simulation cases; use one of "),
                "a loader without a client: " + client.err());
        RunResult saves = invoke("playtest", "check", "saves/region-edge-limits", work, plain);
        require(saves.status() == 1 && saves.out().contains("mods run in the cases of server-simulation, lighting"),
                "mods in saves: " + saves.out());
        RunResult login = invoke("playtest", "check", "protocol/m115-lever-activation", work, plain);
        require(login.status() == 1 && login.out().contains("a server with modloadermp sends a packet of its own"),
                "a loader no client can join: " + login.out());
    }

    private static Path archive(Path file, String entry, String text) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry(entry));
            zip.write(text.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return file;
    }
}
