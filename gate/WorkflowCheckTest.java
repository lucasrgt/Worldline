import java.util.List;

/** Self-test for {@link WorkflowCheck} and the gate-step check of {@link DocsCheck}. */
public final class WorkflowCheckTest {
    private WorkflowCheckTest() { }

    public static void main(String[] arguments) {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        String workflow = "key: a-${{ hashFiles('gate/quality/pins.properties') }}\n  key: >-\n    b-${{ hashFiles(\n"
                + "      'gate/**/*.java',\n      'old/**/*.java'\n    ) }}\n";
        require(WorkflowCheck.globs(workflow).equals(List.of("gate/quality/pins.properties", "gate/**/*.java",
                "old/**/*.java")), "wrong globs: " + WorkflowCheck.globs(workflow));
        require(matches("gate/**/*.java", "gate/Gate.java") && matches("gate/**/*.java", "gate/pins/EvidencePin.java")
                && !matches("gate/**/*.java", "gate/Gate.properties") && !matches("gate/**/*.java", "old/gate/A.java")
                && matches("gate/*.md", "gate/README.md") && !matches("gate/*.md", "gate/pins/README.md"),
                "wrong glob matching");
        String verify = "report.step(\"docs\", a); report.value(\"modules\", b); report.step(\"wire-census\", c);";
        String page = "# Gate\n\n## Default gate steps\n\n1. `docs` and `modules`.\n\n## Other\n\n`wire-census`\n";
        require(DocsCheck.undocumentedSteps(verify, page).equals(List.of("wire-census")),
                "wrong undocumented steps: " + DocsCheck.undocumentedSteps(verify, page));
        System.out.println("  workflow self-test: passed");
    }

    private static boolean matches(String glob, String path) {
        return WorkflowCheck.pattern(glob).matcher(path).matches();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
