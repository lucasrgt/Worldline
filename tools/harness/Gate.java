/** Compatibility stub: frozen evidence names this path. The gate is gate/Gate.java. */
public final class Gate {
    public static void main(String[] arguments) throws Exception {
        java.util.List<String> command = new java.util.ArrayList<>();
        command.add(java.nio.file.Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.addAll(java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments());
        command.add("gate/Gate.java");
        command.addAll(java.util.List.of(arguments));
        System.exit(new ProcessBuilder(command).inheritIO().start().waitFor());
    }
}
