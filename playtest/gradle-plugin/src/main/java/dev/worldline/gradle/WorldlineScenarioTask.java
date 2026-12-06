package dev.worldline.gradle;

import java.util.ArrayList;
import java.util.List;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

/** Executes a TestKit 2.0 {@code worldline-scenario 2} file through the Worldline CLI runner. */
public abstract class WorldlineScenarioTask extends JavaExec {
    @Input public abstract Property<String> getScenarioCommand();
    @InputFile @Optional @PathSensitive(PathSensitivity.RELATIVE)
    public abstract RegularFileProperty getScenarioFile();
    @InputFile @Optional @PathSensitive(PathSensitivity.RELATIVE)
    public abstract RegularFileProperty getBaselineTrace();
    @Input @Optional public abstract Property<String> getCandidateCommand();
    @Internal public abstract DirectoryProperty getWorkDirectory();
    @Internal public abstract RegularFileProperty getTraceOutput();
    @Internal public abstract RegularFileProperty getDiffOutput();

    @TaskAction @Override public void exec() {
        List<String> arguments = new ArrayList<String>();
        arguments.add("playtest");
        String command = getScenarioCommand().get();
        arguments.add(command);
        arguments.add(getScenarioFile().get().getAsFile().getAbsolutePath());
        if ("run".equals(command)) {
            if (getWorkDirectory().isPresent()) {
                arguments.add("--work=" + getWorkDirectory().get().getAsFile().getAbsolutePath());
            }
            if (getBaselineTrace().isPresent()) {
                arguments.add("--baseline="
                        + getBaselineTrace().get().getAsFile().getAbsolutePath());
            }
            if (getCandidateCommand().isPresent()
                    && !getCandidateCommand().get().trim().isEmpty()) {
                arguments.add("--candidate=" + getCandidateCommand().get().trim());
            }
            if (getTraceOutput().isPresent()) {
                arguments.add("--out=" + getTraceOutput().get().getAsFile().getAbsolutePath());
            }
            if (getDiffOutput().isPresent()) {
                arguments.add("--diff-out=" + getDiffOutput().get().getAsFile().getAbsolutePath());
            }
        }
        jvmArgs("-Xmx1g");
        setArgs(arguments);
        super.exec();
    }
}
