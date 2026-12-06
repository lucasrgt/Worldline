---
title: Foreign UI contract
description: Make the screens of your UI library drivable from Playtest specs by exposing a small host type, and know which method gives which capability.
status: draft
since: 2.0
---

# Foreign UI contract

Let modders test the screens they build with your UI library. Expose one small host type, and Playtest drives those
screens with the same `ctx.ui()` calls it uses for vanilla ones; see [driving a UI](playtest/scripts-and-inputs/driving-a-ui.md).

Playtest reads the host type by method name, so your library never depends on Playtest, and Playtest never depends on
your library.

## 1. Write the host type

A screen is drivable when it implements your host type. Three methods are required; each optional one adds a
capability:

```java title="src/main/java/com/example/ui/testing/HostUi.java"
package com.example.ui.testing;

import java.util.List;

public interface HostUi {
    String screen();                 // the screen's id, such as "examplemod:pump"
    List<?> nodes();                 // every node on the screen, in tab order
    void click(String name);         // clicks the node with that name

    void type(char c);               // optional: text input
    void backspace();                // optional: text input
    void rightClick(String name);    // optional: secondary click
    void setValue(String name, int value); // optional: sliders and counters
    void press(String key);          // optional: keyboard keys
}
```

| Method | Gives the capability |
| --- | --- |
| `screen()`, `nodes()`, `click(String name)` | `SEMANTIC_TREE` and `NODE_CLICK`; required |
| `type(char)` and `backspace()` | `TEXT_INPUT` |
| `rightClick(String name)` | `SECONDARY_CLICK` |
| `setValue(String name, int value)` | `VALUE_INPUT` |
| `press(String key)` | `KEYBOARD`; keys are named like `ENTER`, `TAB` and `SHIFT_TAB` |

A missing optional method only removes its capability. A spec that calls an action without it fails with
`E2302 UI capability unavailable: <capability>`.

## 2. Describe each node

Each object that `nodes()` returns is read by method name too:

| Method | Returns | Required |
| --- | --- | --- |
| `role()` | `String`: `button`, `slot`, `textbox`, `slider` or your own | yes |
| `name()` | `String`: the name `click` and `getByRole(role, name)` use | yes |
| `index()` | `int`: the slot index of a slot node | yes |
| `itemId()`, `count()` | `int`: the item in a slot and its stack size | yes |
| `id()`, `label()` | `String`: found by `getById` and `getByLabel` | no |
| `enabled()` | `boolean` | no |
| `focused()` | `boolean`; adds the `FOCUS` capability | no |
| `attributes()` | `Map<String, String>`: anything else a spec should read | no |

Give every node a stable `name`. A spec finds nodes by role and name, so a name that changes between versions of
your library breaks your users' tests.

## 3. Register the host type

Playtest binds screens that implement a host type listed in the `playtest.ui.hosts` system property of the game,
a comma-separated list of class names:

```text
playtest.ui.hosts=com.example.ui.testing.HostUi
```

Butter's `butter.testing.HostUi` is in the list by default, so Butter screens need no setting. A `[ui] hosts` key in
`playtest.toml` that sets the list for a project is planned for 2.0; until then, ask your users to set the system
property on the game.

## 4. Check it from a spec

Open one of your screens and drive it the way a modder would:

```java
test("the pump screen starts the pump", game().run(ctx -> {
    BlockAt pump = ctx.place(block("examplemod:pump")).at(8, 65, 8);
    ctx.useBlock(pump);
    GameUi ui = ctx.ui();

    expect(ui.getByRole(GameUiNode.BUTTON, "start")).toExist().within(5);
    ui.getByRole(GameUiNode.BUTTON, "start").click();
    ctx.tick();

    expect(pump).toBe(block("examplemod:pump").meta(1));
}));
```

When a spec fails with one of your screens open, `failure.gui.txt` lists every node your host returned, one per
line. That file is what your users attach to a bug report.

## Next

- [Driving a UI](playtest/scripts-and-inputs/driving-a-ui.md)
- [UI API reference](../reference/playtest/api-reference/ui-and-runtime-api.md)
