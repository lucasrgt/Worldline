/** The generator's model of one scripted client: identity, kit inventory, position and state. */
final class GeneratorClient {
  final int index;
  final String name;
  final boolean op;
  final int[][] inventory = new int[36][];
  int free, dimension, x, z, yaw, from;
  boolean online = true, portal;

  GeneratorClient(int index, String name, boolean op) {
    this.index = index;
    this.name = name;
    this.op = op;
  }
}
