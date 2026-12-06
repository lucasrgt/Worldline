---
title: Client input
description: Drive the client like a player at a keyboard and mouse: hold keys for a number of ticks, type text, move the cursor, scroll, wait for a screen and click a button by its label.
status: draft
since: 2.0
order: 7
---

# Client input

Press keys, move the mouse and click buttons as a player would, and check what the client does with it. Playtest
feeds the input into the game's own keyboard and mouse handling, so key bindings, screens and your mod's input code all
run as in play.

## Find an input

| Input | Does | Ticks the game |
| --- | --- | --- |
| `holdKey(key, ticks)` | Holds a key down for `ticks` ticks, then releases it | yes, `ticks` times |
| `pressKey(key)` | Presses and releases a key in one tick | yes, once |
| `holdMouse(button, ticks)` | Holds a mouse button for `ticks` ticks | yes, `ticks` times |
| `typeChars(text)` | Types the characters into the open screen | no |
| `moveCursor(x, y)` | Moves the cursor to a window position | no |
| `scroll(notches)` | Turns the mouse wheel; positive is up | no |
| `awaitScreen(screen, maxTicks)` | Ticks until `screen` is open | until it opens |
| `clickButton(label)` | Clicks the button with that label on the open screen | no |

Every input is a method of `ctx.input()`. `ctx` is the [test context](../authoring/test-context.md), your handle to
the running game. Inputs that don't tick are read by the game on your next tick.

## Hold a key

`holdKey` takes a physical key from `Key`, so it goes through the player's key bindings like a real key press:

```java
test("walking forward for a second moves about four blocks", game().run(ctx -> {
    // Arrange
    double start = ctx.player().position().z();

    // Act
    ctx.input().holdKey(Key.W, 20);

    // Assert
    expect(ctx.player().position().z() - start).toBeCloseTo(4.3, 0.2);
}));
```

A test that holds `W` checks walking and the key binding together. To test movement alone, move the player directly
with `ctx.player().teleport(pos)`.

## Type into a screen

```java
test("the chat sends what you type", game().run(ctx -> {
    // Act
    ctx.input().pressKey(Key.T);
    ctx.input().awaitScreen(Screens.CHAT, 5);
    ctx.input().typeChars("hello");
    ctx.input().pressKey(Key.RETURN);

    // Assert
    expect(ctx.chat().lastLine()).toEndWith("hello");
}));
```

`typeChars` delivers each character as a typed key, the way a text field receives it, so `\b` is a backspace.

## Wait for a screen

`awaitScreen` ticks until the screen opens, up to `maxTicks`. `Screens` lists the vanilla screens; a mod's screen is
`screen("examplemod:pump")`:

```java
ctx.useBlock(pos(8, 65, 8));
ctx.input().awaitScreen(screen("examplemod:pump"), 5);
```

```playtest-output
 FAIL PumpScreenSpec > opens the pump screen
 screen did not open within 5 ticks

 - Expected  examplemod:pump
 + Received  no screen

 ❯ PumpScreenSpec.java:9
```

## Click a button by its label

`clickButton` finds the button by the text drawn on it, moves the cursor to its centre and clicks the left button:

```java
test("the pump screen starts the pump", game().run(ctx -> {
    // Arrange
    ctx.setBlock(pos(8, 65, 8), block("examplemod:pump"));
    ctx.useBlock(pos(8, 65, 8));
    ctx.input().awaitScreen(screen("examplemod:pump"), 5);

    // Act
    ctx.input().clickButton("Start");
    ctx.tick();

    // Assert
    expect(ctx.at(pos(8, 65, 8))).toBe(block("examplemod:pump").meta(1));
}));
```

When no button has the label, the failure lists the ones that exist:

```playtest-output
 FAIL PumpScreenSpec > the pump screen starts the pump
 no button "Start" on examplemod:pump

   buttons: "Run", "Stop", "Done"

 ❯ PumpScreenSpec.java:9
```

For slots, drag and drop, and the full tree of a screen, use the semantic UI in
[driving a UI](../scripts-and-inputs/driving-a-ui.md).

## Move the cursor and scroll

`moveCursor(x, y)` takes window pixels from the top-left corner. The test window is always 854 by 480, so positions
are the same on every machine:

```java
ctx.input().moveCursor(427, 240);   // centre of the window
ctx.input().scroll(-1);             // next hotbar slot
ctx.tick();
expect(ctx.player().selectedHotbarSlot()).toBe(1);
```

In the world, moving the cursor turns the camera, as moving the mouse does in play.

## Next

- [Servers and players](servers-and-players.md)
- [Driving a UI](../scripts-and-inputs/driving-a-ui.md)
