package worldline.cli;

import static worldline.cli.PlaytestCliTest.invoke;
import static worldline.cli.PlaytestCliTest.require;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import worldline.cli.PlaytestCliTest.RunResult;

/** The part of {@link PlaytestCliTest} for {@code worldline playtest cases|check}. */
final class PlaytestCheckCases {
    private PlaytestCheckCases() {
    }

    /** The frozen light-pair trace is published, so a candidate is compared with it without a game. */
    static void run(Path temp, String copy) throws Exception {
        RunResult list = invoke("playtest", "cases");
        List<String> lines = list.out().lines().toList();
        require(list.status() == 0 && lines.size() == 663 && lines.get(662).equals("662 cases"),
                "cases: " + lines.size() + list.err());
        require(lines.stream().filter(line -> line.contains("\tnot alone: ")).count() == 9,
                "cases that need a group");
        require(invoke("playtest", "cases", "saves/*").out().endsWith("\n28 cases\n"), "a pattern names cases");
        RunResult unknown = invoke("playtest", "check", "saves/no-such-case");
        require(unknown.status() != 0 && unknown.err().contains("no frozen case matches saves/no-such-case"),
                "unknown case: " + unknown.err());
        require(invoke("playtest", "check").status() == 2, "check needs a case");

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
    }
}
