package worldline.direct;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Calls one method of the game with a receiver and arguments that no play of the world leads to. Both
 * twins build the same values from the same seed: the values come from {@link DirectValues}, which walks
 * the running game in the order the fields are declared, so no name is needed beyond the method's own.
 * A seed was found once, by trying many on the official JAR, and is frozen in a script.
 */
public final class DirectCalls {
  private final ClassLoader game;
  private final DirectValues values;
  private final Random shared = shared();
  private DirectCraft craft;
  private final Map<Executable, DirectFocus> focuses = new HashMap<>();
  private final Map<Executable, DirectLies> lies = new HashMap<>();

  public DirectCalls(ClassLoader game, Object... roots) {
    this.game = game;
    this.values = new DirectValues(roots);
  }

  /** The generator behind {@code Math.random()}. */
  private static Random shared() {
    try {
      Math.random();
      java.lang.reflect.Field field = Class.forName("java.lang.Math$RandomNumberGeneratorHolder")
          .getDeclaredField("randomNumberGenerator");
      field.setAccessible(true);
      return (Random) field.get(null);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot read the generator of Math.random()", error);
    }
  }

  /** {@code SEED,SEED...} over a method given by its official and its mapped name, as in {@code untested.tsv}. */
  public String line(String seeds, String official, String mapped) {
    Executable target = target(official, mapped);
    StringBuilder out = new StringBuilder(mapped.substring(mapped.lastIndexOf('/', mapped.indexOf('#')) + 1,
        mapped.indexOf('(')));
    for (String seed : seeds.split(","))
      out.append(' ').append(call(target, seed));
    return out.toString();
  }

  /** One line of {@link DirectCraft}. */
  public String craft(String text) {
    craft = craft == null ? new DirectCraft(game, values) : craft;
    shared.setSeed(text.hashCode());
    return craft.line(text);
  }

  Executable target(String official, String mapped) {
    Executable found = find(official);
    found = found == null ? find(mapped) : found;
    if (found == null)
      throw new IllegalStateException("no method " + official + " or " + mapped);
    found.setAccessible(true);
    return found;
  }

  private Executable find(String target) {
    int hash = target.indexOf('#'), open = target.indexOf('(');
    String name = target.substring(hash + 1, open), signature = target.substring(open);
    Class<?> owner;
    try {
      owner = Class.forName(target.substring(0, hash).replace('/', '.'), true, game);
    } catch (ClassNotFoundException absent) {
      return null;
    }
    Executable[] all = name.equals("<init>") ? owner.getDeclaredConstructors() : owner.getDeclaredMethods();
    for (Executable one : all) {
      if (signature.equals(signature(one)) && (one instanceof Constructor || one.getName().equals(name)))
        return one;
    }
    return null;
  }

  static String signature(Executable one) {
    StringBuilder text = new StringBuilder("(");
    for (Class<?> type : one.getParameterTypes())
      text.append(descriptor(type));
    return text.append(')').append(one instanceof Method ? descriptor(((Method) one).getReturnType()) : "V")
        .toString();
  }

  static String descriptor(Class<?> type) {
    if (type == void.class)
      return "V";
    return java.lang.reflect.Array.newInstance(type, 0).getClass().getName().substring(1).replace('.', '/');
  }

  /**
   * One call. A seed that starts with {@code f} changes first what the method looks at, by {@link DirectFocus};
   * one with {@code g} also lets the objects it asks answer what the seed says, by {@link DirectLies}.
   * The result is what the call returned or threw, and a digest of the receiver and the arguments after it.
   */
  String call(Executable target, String seed) {
    DirectLies.start(false);
    boolean lying = seed.startsWith("g"), near = lying || seed.startsWith("f");
    DirectFocus focus = near ? focuses.computeIfAbsent(target, DirectFocus::new) : null;
    DirectLies told = lying ? lies.computeIfAbsent(target, one -> new DirectLies(values.objects, focus, one)) : null;
    values.focus(focus, told);
    long number = Long.parseLong(near ? seed.substring(1) : seed);
    shared.setSeed(number); // so that no call depends on how much the one before it drew
    Random random = new Random(number * 0x5DEECE66DL + target.getParameterCount());
    Class<?> owner = target.getDeclaringClass();
    Object self = null;
    if (target instanceof Method && !Modifier.isStatic(target.getModifiers())) {
      self = values.receiver(owner, random);
      if (self == null)
        return "none";
    }
    Class<?>[] types = target.getParameterTypes();
    Object[] arguments = new Object[types.length];
    for (int i = 0; i < types.length; i++)
      arguments[i] = values.argument(types[i], self, random);
    if (lying)
      told.draw(values, random);
    String end;
    DirectLies.start(lying);
    try {
      Object result = target instanceof Method ? ((Method) target).invoke(self, arguments)
          : ((Constructor<?>) target).newInstance(arguments);
      end = values.objects.text(result);
      if (target instanceof Constructor)
        self = result;
    } catch (InvocationTargetException thrown) {
      Throwable cause = thrown.getCause();
      if (cause instanceof ThreadDeath)
        throw (ThreadDeath) cause;
      String name = cause.getClass().getName();
      end = name.startsWith("java.") ? cause.getClass().getSimpleName() : "game";
    } catch (ReflectiveOperationException error) {
      end = error.getClass().getSimpleName();
    }
    DirectLies.start(false);
    shared.setSeed(number + 1);
    Thread.interrupted(); // a call may wake the thread that made it
    StringBuilder after = new StringBuilder(values.objects.text(self));
    for (Object argument : arguments)
      after.append(' ').append(values.objects.text(argument));
    return end + "/" + Integer.toHexString(Arrays.hashCode(after.toString().toCharArray()));
  }
}
