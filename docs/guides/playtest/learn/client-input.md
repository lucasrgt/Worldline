---
title: Client input
description: Press keys, type, move the mouse and click buttons the way a player would.
status: stable
since: 2.0
order: 9
---

# Client input

Press keys, move the mouse and click buttons as a player would, and check what the client does with it. Playtest
feeds the input into the game's own keyboard and mouse handling, so key bindings, screens and your mod's input code all
run as in play.

## Find an input

| Input | Does | Ticks the game |
| --- | --- | --- |
| `holdKey(key, ticks)` | Holds a key down for `ticks` ticks, then releases it | yes, `ticks` times |
| `pressKey(key)` | Presses and releases a key | yes, once |
| `keyDown(key)`, `keyUp(key)` | Press or release one key, for keys held together | no |
| `holdMouse(button, ticks)` | Holds a mouse button for `ticks` ticks | yes, `ticks` times |
| `click(button)` | Presses and releases a mouse button | yes, once |
| `typeChars(text)` | Types the characters into the open screen | no |
| `moveCursor(x, y)` | Moves the cursor to a window position | no |
| `scroll(notches)` | Turns the mouse wheel; positive is up | no |
| `awaitScreen(screen, maxTicks)` | Ticks until `screen` is open | until it opens |
| `clickButton(label)` | Clicks the button with that label on the open screen | no |
| `screen()` | Returns the name of the open screen, or `""` in the world | no |

Every input is a method of `ctx.input()`.

> [!NOTE]
> The game reads inputs that don't tick on your next tick.

## Hold a key

`holdKey` takes a physical key from `Key`, so it goes through the player's key bindings like a real key press:

```java
test("walking forward for a second moves about four blocks", game().run(ctx -> {
    ctx.player().moveTo(8, 65, 8).look(0, 0);
    double start = ctx.player().position().z();

    ctx.input().holdKey(Key.W, 20);

    expect(ctx.player().position().z() - start).toBeCloseTo(4.0, 0.3);
}));
```

To hold two keys together, press the first with `keyDown`:

```java
ctx.input().keyDown(Key.LEFT_SHIFT).holdKey(Key.W, 20).keyUp(Key.LEFT_SHIFT);
```

> [!TIP]
> A test that holds `W` checks walking and the key binding together. To test something at another place, move the
> player directly with `ctx.player().moveTo(x, y, z)`.

## Dig, place and use

Point the player at a block with `lookAt`, then use the mouse. The left button digs for as long as you hold it and the
right button uses the block or places the held one:

```java
test("dirt takes 16 ticks to dig by hand", game().run(ctx -> {
    BlockAt dirt = ctx.place(Blocks.DIRT).at(8, 66, 10);
    ctx.player().moveTo(8, 65, 8).lookAt(dirt);
    ctx.tick();

    ctx.input().holdMouse(MouseButton.LEFT, 16);

    expect(dirt).toBe(Blocks.AIR);
}));

test("the right button places the held block", game().run(ctx -> {
    ctx.player().moveTo(8, 65, 8).give(Blocks.COBBLESTONE, 2).lookAt(8, 64, 10);
    ctx.tick();

    ctx.input().click(MouseButton.RIGHT);

    expect(ctx.block(8, 65, 10)).toBe(Blocks.COBBLESTONE);
    expect(ctx.player().heldItem().count()).toBe(1);
}));
```

`give(item, count)` adds items to the inventory, `selectSlot(n)` picks a hotbar slot and `heldItem()` reads the hand.

## Type into a screen

```java
test("a sign takes what you type", game().run(ctx -> {
    ctx.player().moveTo(8, 65, 8).give(Items.SIGN).lookAt(8, 64, 10);
    ctx.tick();
    ctx.input().click(MouseButton.RIGHT).awaitScreen(Screens.SIGN, 1);

    ctx.input().typeChars("hello").clickButton("Done");
    ctx.tick();

    expect(ctx.input().screen()).toBe("");
}));
```

`typeChars` delivers each character as a typed key, the way a text field receives it: `\b` deletes the last character
and `\n` is Return. It fails with `no screen is open to type into` in the world.

## Wait for a screen

`awaitScreen` ticks until the screen opens, up to `maxTicks`. `Screens` lists the vanilla screens; a mod's screen goes
by its class name:

```java
ctx.input().click(MouseButton.RIGHT);
ctx.input().awaitScreen("GuiPump", 5);
```

```playtest-output
 FAIL PumpScreenSpec > opens the pump screen
 screen did not open within 5 ticks

 - Expected  GuiPump
 + Received  no screen

 ❯ PumpScreenSpec.java:9
```

## Click a button by its label

`clickButton` finds the button by the text drawn on it, moves the cursor to its centre and clicks the left button:

```java
test("Back to game closes the menu", game().run(ctx -> {
    ctx.input().pressKey(Key.ESCAPE).awaitScreen(Screens.PAUSE, 0);

    ctx.input().clickButton("Back to game");
    ctx.tick();

    expect(ctx.input().screen()).toBe("");
}));
```

When no button has the label, the failure lists the ones that exist, and a disabled button fails too:

```playtest-output
 FAIL PumpScreenSpec > the pump screen starts the pump
 no button "Start" on GuiPump

 - Expected  Start
 + Received  "Run", "Stop", "Done"

 ❯ PumpScreenSpec.java:9
```

> [!NOTE]
> For slots, drag and drop, and the full tree of a screen, use the semantic UI in
> [driving a UI](../scripts-and-inputs/driving-a-ui.md).

## Move the cursor and scroll

`moveCursor(x, y)` takes window pixels from the top-left corner. The test window is always 854 by 480, so positions
are the same on every machine:

```java
ctx.input().moveCursor(427, 240);   // centre of the window
ctx.input().scroll(-1);             // next hotbar slot
ctx.tick();
expect(ctx.player().selectedSlot()).toBe(1);
```

The game turns the camera while it draws a frame, which a test does not do. Turn the player with
`ctx.player().look(yaw, pitch)` or `lookAt(block)` instead.

## Next

- [Servers and players](servers-and-players.md)
- [Driving a UI](../scripts-and-inputs/driving-a-ui.md)
