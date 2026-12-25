---
title: Driving a UI
description: Open a screen, find its nodes by role and slot, click and type, and check what the screen shows.
status: draft
since: 2.0
order: 3
---

# Driving a UI

Test a screen the way a player uses it: open it, click its slots and buttons, and check what it shows. `ctx.ui()`
returns the open screen as a tree of nodes, each with a role, a name and, for slots, an item.

## Open a screen and check it

```java title="src/playtest/java/example/InventorySpec.java"
package example;

import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.ui.GameUi;
import org.lazuria.playtest.ui.GameUiNode;
import org.lazuria.playtest.vanilla.Items;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

public final class InventorySpec extends PlaytestSpec {
    @Override protected void define() {
        test("moves a stack with two clicks", game().run(ctx -> {
            ctx.player().give(Blocks.COBBLESTONE, 16);
            GameUi ui = ctx.ui();
            ui.openInventory();
            expect(ui.getByRole(GameUiNode.SLOT)).toExist().within(5);

            ui.getSlot(36).click();
            ui.getSlot(9).click();
            ctx.tick();

            expect(ui.getSlot(9)).toHaveItem(Blocks.COBBLESTONE, 16);
            expect(ui.getSlot(36)).toBeEmpty();
        }));
    }
}
```

`give` merges stacks the vanilla way, so the cobblestone lands in the first hotbar slot, 36. `within(5)` waits up to
five ticks for the inventory to draw its slots; see [waiting for the game](../learn/ticking-the-game.md).

## Run it

```bash
./gradlew playtest --file=InventorySpec
```

```playtest-output
 PLAYTEST  v2.0.0 · b1.7.3 · modloader

 ✓ InventorySpec (1 test) 819ms
   ✓ moves a stack with two clicks 819ms

 Tests  1 passed
```

## Find nodes

| Locator | Finds |
| --- | --- |
| `ui.getSlot(index)` | The slot with that container index |
| `ui.getByRole(role)` | Every node with a role, such as `GameUiNode.SLOT` or `GameUiNode.BUTTON` |
| `ui.getByRole(role, name)` | One role and name |
| `ui.getByName(name)`, `getById(id)`, `getByLabel(label)`, `getByText(text)` | By that attribute |

Locators read the screen when you act or check, so the same locator follows the screen across ticks. In the player
inventory, slots 0 to 4 are crafting, 5 to 8 armor, 9 to 35 the main inventory and 36 to 44 the hotbar.

## Act and check

Actions return the locator, so an action and its check fit on one line:

```java
expect(ui.getSlot(9).click()).toHaveItem(Blocks.COBBLESTONE, 16);
```

UI checks use `expect` like every other check; the
[UI API reference](../../../reference/playtest/api-reference/ui-and-runtime-api.md) lists them. Each action needs a
capability of the screen. Check with `ui.supports(capability)`, or fail early with `ui.require(capability)`:

| Capability | Actions and checks |
| --- | --- |
| `INVENTORY_LIFECYCLE` | `openInventory()`, `close()` |
| `NODE_CLICK` | `click()` |
| `SECONDARY_CLICK` | `rightClick()` |
| `POINTER` | `hover()`, clicks at coordinates |
| `DRAG_DROP` | `dragTo(query)` |
| `GEOMETRY` | `bounds()`, `viewport()`, `toBeWithinViewport()`, `notToOverlap(query)` |
| `FOCUS` | `focus()`, `toBeFocused()` |
| `TEXT_INPUT`, `TEXT_REPLACE` | `type(text)`, `fill(text)` |
| `VALUE_INPUT` | `setValue(n)` |
| `KEYBOARD` | `press(key)` |
| `SCREENSHOT` | `ui.screenshot()`, `ctx.screenshot(name)` |

The vanilla Beta 1.7.3 screens have `SEMANTIC_TREE`, `INVENTORY_LIFECYCLE`, `NODE_CLICK`, `SECONDARY_CLICK`,
`POINTER`, `DRAG_DROP` and `GEOMETRY`. A missing capability fails with
`E2302 UI capability unavailable: <capability>`.

## Read a failure

When a test fails with a screen open, Playtest saves `failure.gui.txt` with the test's report: the screen id and one
line per node with its index, role, name, slot index, item and count. Attach it to a bug report.

## Drive a mod's own screens

A mod that draws its screens with a UI library can be driven the same way when the library exposes a test surface.
Playtest binds any screen that implements a host type named in the client JVM's `playtest.ui.hosts` system property
(comma-separated class names). The host type is read by method name:

| Method | Gives |
| --- | --- |
| `String screen()`, `List<?> nodes()`, `void click(String name)` | The tree and clicks (required) |
| `void type(char)` and `void backspace()` | `TEXT_INPUT` |
| `void rightClick(String name)` | `SECONDARY_CLICK` |
| `void setValue(String name, int value)` | `VALUE_INPUT` |
| `void press(String key)` | `KEYBOARD` (`SHIFT_TAB` for reverse tab) |
| A node with `focused()` | `FOCUS` |

Each node returns `role()`, `name()`, `index()`, `itemId()` and `count()`, and optionally `attributes()`, `id()`,
`label()`, `enabled()` and `focused()`. A missing optional method only removes its capability. The details are in
the [foreign UI contract](../../foreign-ui.md).

## Next

- [Client input](../learn/client-input.md): keys, typing and screens from the keyboard
- [UI API reference](../../../reference/playtest/api-reference/ui-and-runtime-api.md)
