import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Spot VM workers for {@link CaseFleet} on Google Cloud, driven through the {@code gcloud} CLI.
 *
 * <pre>
 * --fleet vm-plan  RUN --vms N --hours H --game-jdk V [--machine T] [--zone Z] [--jobs J] [--usd-per-hour P]
 * --fleet vm-start RUN (same options)   # runs the plan; refuses a bound above WORLDLINE_FLEET_CAP_BRL (default 5)
 * --fleet vm-stop  RUN [--zone Z]       # deletes every instance labelled with the run
 * </pre>
 *
 * <p>The plan uploads a git bundle of HEAD and a tarball of the ignored {@code local/} tree (official JARs, the
 * canonical game JDK) plus the harness JDK (as {@code local/harness-jdk/}) to the run's private prefix of
 * {@link CaseStore#ENV}, then creates
 * {@code N} spot instances ({@code --provisioning-model=SPOT}) with {@code --max-run-duration} {@code H} hours
 * and {@code --instance-termination-action=DELETE}, so no VM outlives its bound. Each VM starts {@code J}
 * workers, each in its own clone so oracles never share build or output trees, and deletes itself when they
 * exit, which they do once the queue is done. A preempted VM loses only its leased tasks, which other workers
 * claim when the leases expire. The printed cost bound is
 * {@code N x H x P} in US dollars and reais; spot prices vary, so pass the zone's current price.
 */
final class CaseFleetCloud {
  private CaseFleetCloud() {
  }

  static void main(Path root, List<String> rest, String gameJdk) throws Exception {
    String command = rest.get(0), run = rest.get(1);
    if (!run.matches("[a-z0-9][a-z0-9-]{0,40}")) throw new IllegalArgumentException("bad run name " + run);
    String zone = value(rest, "--zone", "us-central1-a");
    if (command.equals("vm-stop")) {
      exec(List.of("gcloud", "compute", "instances", "list", "--filter=labels.worldline-run=" + run,
          "--format=value(name)"));
      System.out.println("delete them with: gcloud compute instances delete --zone " + zone + " NAME...");
      return;
    }
    int vms = Integer.parseInt(value(rest, "--vms", "3"));
    double hours = Double.parseDouble(value(rest, "--hours", "2"));
    double usd = Double.parseDouble(value(rest, "--usd-per-hour", "0.14"));
    double brl = Double.parseDouble(System.getenv().getOrDefault("WORLDLINE_FLEET_BRL_PER_USD", "5.8"));
    double cap = Double.parseDouble(System.getenv().getOrDefault("WORLDLINE_FLEET_CAP_BRL", "5"));
    String store = System.getenv().getOrDefault(CaseStore.ENV, "");
    if (!store.startsWith("gs://")) throw new IllegalStateException(CaseStore.ENV + " must be a gs:// prefix");
    List<List<String>> plan = plan(root, run, vms, hours, zone, value(rest, "--machine", "c2d-highcpu-16"),
        Integer.parseInt(value(rest, "--jobs", "4")), gameJdk, store);
    double bound = vms * hours * usd;
    System.out.printf(Locale.ROOT, "cost bound: %d spot VMs x %.1f h x US$%.3f = US$%.2f (R$%.2f at %.2f)%n",
        vms, hours, usd, bound, bound * brl, brl);
    if (command.equals("vm-plan")) {
      plan.forEach(line -> System.out.println("  " + String.join(" ", line)));
      return;
    }
    if (!command.equals("vm-start")) throw new IllegalArgumentException("unknown fleet command " + command);
    if (bound * brl > cap) throw new IllegalStateException("the bound R$" + String.format(Locale.ROOT, "%.2f",
        bound * brl) + " exceeds WORLDLINE_FLEET_CAP_BRL=" + cap + "; lower --vms or --hours");
    for (List<String> line : plan) exec(line);
  }

  /** The commands that upload the inputs and create the VMs; the startup script is written beside them. */
  static List<List<String>> plan(Path root, String run, int vms, double hours, String zone, String machine,
      int jobs, String gameJdk, String store) throws Exception {
    if (gameJdk == null) throw new IllegalArgumentException("pass --game-jdk VERSION");
    if (vms < 1 || vms > 16 || hours <= 0 || hours > 12 || jobs < 1 || jobs > 8)
      throw new IllegalArgumentException("--vms 1..16, --hours up to 12, --jobs 1..8");
    Path directory = Files.createDirectories(root.resolve(".worldline/fleet").resolve(run));
    Path script = directory.resolve("startup.sh");
    Files.writeString(script, startup(), StandardCharsets.UTF_8);
    String prefix = store.endsWith("/") ? store : store + "/";
    String harnessJdk = System.getProperty("java.home");
    List<List<String>> plan = new ArrayList<>();
    plan.add(List.of("git", "bundle", "create", directory.resolve("repo.bundle").toString(), "HEAD"));
    String jdkName = Path.of(harnessJdk).getFileName().toString();
    plan.add(List.of("tar", "--zstd", "-cf", directory.resolve("local.tar.zst").toString(),
        "--transform=s|^" + jdkName + "|local/harness-jdk/" + jdkName + "|", "-C", root.toString(), "local", "-C",
        Path.of(harnessJdk).getParent().toString(), jdkName));
    plan.add(List.of("gcloud", "storage", "cp", directory.resolve("repo.bundle").toString(),
        directory.resolve("local.tar.zst").toString(), prefix + "runs/" + run + "/"));
    for (int index = 1; index <= vms; index++)
      plan.add(List.of("gcloud", "compute", "instances", "create", "wl-" + run + "-" + index, "--zone=" + zone,
          "--machine-type=" + machine, "--provisioning-model=SPOT", "--instance-termination-action=DELETE",
          "--max-run-duration=" + Math.round(hours * 3600) + "s", "--image-family=ubuntu-2404-lts-amd64",
          "--image-project=ubuntu-os-cloud", "--boot-disk-size=40GB", "--scopes=storage-rw,compute-rw",
          "--labels=worldline-run=" + run, "--metadata-from-file=startup-script=" + script,
          "--metadata=worldline-run=" + run + ",worldline-store=" + prefix + ",worldline-jobs=" + jobs
              + ",worldline-game-jdk=" + gameJdk + ",worldline-harness-jdk=" + Path.of(harnessJdk).getFileName()));
    return plan;
  }

  /** The VM's startup script: fetch the tree and the local inputs, run the workers, delete the VM. */
  static String startup() {
    return String.join("\n", "#!/bin/bash", "set -uo pipefail",
        "META=http://metadata.google.internal/computeMetadata/v1/instance",
        "attr() { curl -fs -H Metadata-Flavor:Google \"$META/attributes/$1\"; }",
        "RUN=$(attr worldline-run); STORE=$(attr worldline-store); JOBS=$(attr worldline-jobs)",
        "GAME_JDK=$(attr worldline-game-jdk); HARNESS_JDK=$(attr worldline-harness-jdk)",
        "ZONE=$(curl -fs -H Metadata-Flavor:Google \"$META/zone\" | awk -F/ '{print $NF}')",
        "done_vm() { gcloud storage cp /opt/wl/*.log \"${STORE}runs/$RUN/logs/$(hostname)/\" || true;",
        "  gcloud compute instances delete \"$(hostname)\" --zone \"$ZONE\" --quiet || poweroff; }",
        "trap done_vm EXIT",
        "apt-get -qq update && apt-get -qq install -y git zstd >/dev/null",
        "mkdir -p /opt/wl && cd /opt/wl",
        "gcloud storage cp \"${STORE}runs/$RUN/repo.bundle\" \"${STORE}runs/$RUN/local.tar.zst\" . || exit 1",
        "for i in $(seq 1 \"$JOBS\"); do # one clone per worker: each oracle owns its .worldline and local trees",
        "  git clone -q repo.bundle \"w$i\" && tar --zstd -xf local.tar.zst -C \"w$i\" || exit 1",
        "done",
        "export PATH=\"/opt/wl/w1/local/harness-jdk/$HARNESS_JDK/bin:$PATH\" WORLDLINE_CASE_STORE=\"$STORE\"",
        "export WORLDLINE_EVENTS=stdout",
        "for i in $(seq 1 \"$JOBS\"); do",
        "  (cd \"w$i\" && java -Xmx1g gate/Gate.java --fleet work \"$RUN\" --game-jdk \"$GAME_JDK\" \\",
        "    > \"/opt/wl/worker-$i.log\" 2>&1) &",
        "done",
        "wait", "");
  }

  private static String value(List<String> rest, String name, String fallback) {
    int index = rest.indexOf(name);
    return index < 0 || index + 1 >= rest.size() ? fallback : rest.get(index + 1);
  }

  private static void exec(List<String> command) throws Exception {
    int exit = new ProcessBuilder(command).inheritIO().start().waitFor();
    if (exit != 0) throw new IllegalStateException(String.join(" ", command) + " exited " + exit);
  }
}
