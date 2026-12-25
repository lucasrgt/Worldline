package worldline.direct;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One line that builds a state by hand and calls the game over it, for a branch that no play reaches. The
 * line names classes, fields and methods by their mapped names ({@link DirectNames}) and has no space:
 *
 * <pre>
 * a=ItemStack{stackSize=0}      an object made without its constructor, with these fields
 * w=World{getBlockId(3)=4|0}    one that answers 4, then 0, to a method of three arguments
 * b=ItemStack(1,2,3)            a constructor; Block.blocksList and $a.copy() are a field and a call
 * [int:1,2] [int^9]             arrays; 'text' 1 2L 3f 4d 5s 6b null list(..) set(..) map(k,v,..)
 * any(World) copy($w)           an object of the running game, and one of its own
 * fill(9,$x) huge($a)           a list of nine; an array that says 2^30 entries while the game is called
 * World{func(1)=`$a.b:=2;true`} what is done when the method is asked, and its answer
 * $a.stackSize:=5               a change; a change of the running game is taken back after the line
 * !$a.copy()                    a call whose result, or whose exception, is the line's
 * </pre>
 */
final class DirectCraft extends DirectWords {
  private final DirectNames names;
  private final DirectValues values;
  private final DirectObjects objects;
  private final Map<String, Object> kept = new LinkedHashMap<>();
  private final ArrayDeque<Runnable> undo = new ArrayDeque<>();
  private boolean watched;
  private final List<Object> huge = new ArrayList<>();

  DirectCraft(ClassLoader game, DirectValues values) {
    this.names = new DirectNames(game);
    this.values = values;
    this.objects = values.objects;
  }

  private Place last;

  String line(String given) {
    text = given;
    at = 0;
    kept.clear();
    huge.clear();
    DirectLies.forget();
    StringBuilder out = new StringBuilder();
    try {
      while (at < text.length()) {
        boolean shown = skip('!');
        int start = at;
        String name = word();
        if (!name.isEmpty() && peek() == '=') {
          at++;
          kept.put(name, value());
        } else {
          at = start;
          watched = shown;
          String end = statement();
          if (shown)
            out.append(out.length() == 0 ? "" : ",").append(end);
        }
        if (at < text.length() && !skip(';'))
          throw new IllegalStateException("what is " + text.substring(at));
      }
      StringBuilder after = new StringBuilder();
      for (Object one : kept.values())
        after.append(' ').append(objects.text(one));
      return out + "/" + Integer.toHexString(Arrays.hashCode(after.toString().toCharArray()));
    } finally {
      DirectLies.start(false);
      while (!undo.isEmpty())
        undo.pop().run();
    }
  }

  private String statement() {
    try {
      Object result = value();
      if (peek() != ':')
        return objects.text(result);
      at += 2;
      Place place = last;
      put(place, value());
      return "";
    } catch (Thrown thrown) {
      Throwable cause = thrown.getCause();
      while (at < text.length() && text.charAt(at) != ';')
        at++;
      return cause.getClass().getName().startsWith("java.") ? cause.getClass().getSimpleName() : "game";
    }
  }

  private void put(Place place, Object value) {
    if (place.field == null) {
      Object before = Array.get(place.owner, place.index);
      Array.set(place.owner, place.index, DirectFit.fit(value, place.owner.getClass().getComponentType()));
      undo.push(() -> Array.set(place.owner, place.index, before));
    } else {
      Object before = DirectObjects.read(place.owner, place.field);
      objects.set(place.owner, place.field, DirectFit.fit(value, place.field.getType()));
      undo.push(() -> objects.set(place.owner, place.field, before));
    }
  }

  private Object value() {
    Object one = first();
    for (;;) {
      if (peek() == '.') {
        at++;
        one = member(one, one instanceof Class ? (Class<?>) one : one.getClass(), word());
      } else if (peek() == '[') {
        at++;
        Place here = new Place();
        here.owner = one;
        here.index = ((Number) value()).intValue();
        need(']');
        one = Array.get(here.owner, here.index);
        last = here;
      } else {
        return one;
      }
    }
  }

  private Object member(Object self, Class<?> type, String name) {
    if (peek() == '(')
      return call(self instanceof Class ? null : self, type, name, list(')'));
    last = new Place();
    last.owner = self instanceof Class ? null : self;
    last.field = names.field(type, name);
    return DirectObjects.read(last.owner, last.field);
  }

  /** What a method that answers does when it is asked, and its answer: the last of the statements. */
  private java.util.function.Supplier<Object> later() {
    int end = text.indexOf('`', at + 1);
    String inside = text.substring(at + 1, end);
    at = end + 1;
    return () -> {
      String around = text;
      int here = at;
      boolean shown = watched;
      text = inside;
      at = 0;
      try {
        Object one = null;
        while (at < text.length()) {
          one = value();
          if (peek() == ':') {
            at += 2;
            Place place = last;
            put(place, value());
          }
          skip(';');
        }
        return one;
      } finally {
        text = around;
        at = here;
        watched = shown;
      }
    };
  }

  private Object[] list(char end) {
    at++;
    List<Object> all = new ArrayList<>();
    while (!skip(end)) {
      all.add(value());
      skip(',');
    }
    return all.toArray();
  }

  private Object first() {
    char one = peek();
    if (skip('$')) {
      String name = word();
      if (!kept.containsKey(name))
        throw new IllegalStateException("no value " + name + " in " + text);
      return kept.get(name);
    }
    if (one == '\'')
      return quoted();
    if (one == '`')
      return later();
    if (one == '-' || Character.isDigit(one))
      return number();
    if (skip('[')) {
      Class<?> type = names.type(word());
      if (skip('^')) {
        Object made = Array.newInstance(type, ((Number) value()).intValue());
        need(']');
        return made;
      }
      Object[] all = list(']');
      Object made = Array.newInstance(type, all.length);
      for (int i = 0; i < all.length; i++)
        Array.set(made, i, DirectFit.fit(all[i], type));
      return made;
    }
    if (skip('<')) {
      DirectFit.Typed typed = new DirectFit.Typed();
      typed.type = names.type(word());
      need('>');
      return typed;
    }
    return named(word());
  }

  private Object named(String name) {
    if (name.equals("null"))
      return null;
    if (name.equals("true") || name.equals("false"))
      return name.equals("true");
    if (peek() == '(' && Arrays.asList("list", "set", "map", "copy", "any", "fill", "huge", "again").contains(name)) {
      if (name.equals("any")) {
        at++;
        Class<?> type = names.type(word());
        need(')');
        return values.first(type);
      }
      Object[] all = list(')');
      if (name.equals("copy"))
        return objects.copy(all[0]);
      if (name.equals("again")) {
        Class<?> type = DirectAgain.load((Class<?>) all[0], all.length > 1 ? (String) all[1] : null);
        return peek() == '(' ? call(null, type, "<init>", list(')')) : type;
      }
      if (name.equals("huge")) {
        huge.add(all[0]);
        return all[0];
      }
      return DirectFit.collection(name, all);
    }
    Class<?> type = names.type(name);
    if (peek() == '(')
      return call(null, type, "<init>", list(')'));
    return peek() == '{' ? object(type) : type;
  }

  /** The fields and the answers in braces; a class whose methods answer becomes a class of its own. */
  private Object object(Class<?> type) {
    Map<String, Object> fields = new LinkedHashMap<>();
    List<Method> told = new ArrayList<>();
    List<Object[]> answers = new ArrayList<>();
    for (at++; !skip('}'); skip(',')) {
      String name = word();
      if (skip('(')) {
        int arguments = ((Number) value()).intValue();
        need(')');
        need('=');
        List<Object> all = new ArrayList<>();
        do {
          all.add(value());
        } while (skip('|'));
        for (Executable one : names.methods(type, name, arguments)) {
          Object[] fits = all.toArray();
          for (int i = 0; i < fits.length; i++)
            fits[i] = DirectFit.fit(fits[i], ((Method) one).getReturnType());
          told.add((Method) one);
          answers.add(fits);
        }
        if (told.isEmpty())
          throw new IllegalStateException("no method " + name + " in " + text);
      } else {
        need('=');
        fields.put(name, value());
      }
    }
    boolean made = !told.isEmpty() || Modifier.isAbstract(type.getModifiers());
    Object one = made ? new DirectLies(objects, told, answers).stand(type) : objects.allocate(type);
    for (Map.Entry<String, Object> each : fields.entrySet()) {
      Field field = names.field(type, each.getKey());
      objects.set(one, field, DirectFit.fit(each.getValue(), field.getType()));
    }
    return one;
  }

  private Object call(Object self, Class<?> type, String name, Object[] arguments) {
    Executable found = DirectFit.best(names.methods(type, name, arguments.length), arguments);
    if (found == null)
      throw new IllegalStateException("no method " + name + " of " + type.getName() + " in " + text);
    Object[] given = DirectFit.all(arguments, found.getParameterTypes());
    int[] lengths = objects.stretch(huge);
    DirectLies.start(true);
    try {
      return found instanceof Method ? ((Method) found).invoke(self, given)
          : ((Constructor<?>) found).newInstance(given);
    } catch (InvocationTargetException thrown) {
      if (thrown.getCause() instanceof ThreadDeath)
        throw (ThreadDeath) thrown.getCause();
      if (!watched)
        throw new IllegalStateException(name + " in " + text, thrown.getCause());
      throw new Thrown(thrown.getCause());
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(name + " in " + text, error);
    } finally {
      DirectLies.start(false);
      objects.shrink(huge, lengths);
      Thread.interrupted(); // a call may wake the thread that made it
    }
  }
}
