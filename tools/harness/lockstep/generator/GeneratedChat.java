import java.util.Random;

/** Client chat activities: chat lines, and console commands that also update the client models. */
final class GeneratedChat {
  private final GeneratorPlan plan;
  private final Random random;

  GeneratedChat(GeneratorPlan plan) {
    this.plan = plan;
    random = plan.random;
  }

  int chatter(GeneratorClient client, int tick) {
    char[] xs = new char[110];
    java.util.Arrays.fill(xs, 'x');
    String[] lines = {"hello", "/me waves", "/tell alice hi", "/list", "/help", "/kill", "/time set 6000",
        "/give bob 264 2", "/say hi", "/tp bob alice", "/save-all", "/whitelist list",
        new String(xs), "/tell nobody hi"};
    plan.at(tick, "chat" + plan.p(client) + " " + lines[random.nextInt(lines.length)]);
    return tick + 1;
  }

  int commands(GeneratorClient client, int tick) {
    String other = plan.clients.get(random.nextInt(plan.clients.size())).name;
    String[] lines = {"/time set " + new int[] {0, 6000, 12500, 13800, 18000, 23500}[random.nextInt(6)],
        "/time add " + random.nextInt(2000), "/tp " + client.name + " " + other, "/give " + other + " "
            + (1 + random.nextInt(96)) + " " + (1 + random.nextInt(64)), "/give " + other + " 9999 1",
        "/op " + other, "/deop " + other, "/save-off", "/save-on", "/save-all", "/kick " + other,
        "/ban " + other, "/pardon " + other, "/ban-ip 10.0.0.9", "/pardon-ip 10.0.0.9", "/say tick " + tick,
        "/whitelist add " + other, "/whitelist remove " + other, "/whitelist reload", "/list", "/stop-not"};
    String line = lines[random.nextInt(lines.length)];
    if (line.startsWith("/time set ")) {
      int time = Integer.parseInt(line.substring(10));
      plan.night = time >= 12500 && time < 23000 ? 1 : 0;
    }
    plan.at(tick, "chat" + plan.p(client) + " " + line);
    if (line.startsWith("/kick ") || line.startsWith("/ban "))
      for (GeneratorClient target : plan.clients)
        if (target.name.equals(other) && target != client)
          target.online = false;
    return tick + 1;
  }
}
