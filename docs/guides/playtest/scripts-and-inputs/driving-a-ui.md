---
title: Driving a UI
description: Open a screen, find nodes by role and slot, click and type, wait for the UI, and drive a mod's own screens through the foreign UI contract.
status: stable
since: 2.0
order: 3
---

# Driving a UI

`context.ui()` returns the current screen as a semantic tree: nodes with a role, a name, an
index and, for slots, an item. You find nodes with locators, act on them, and assert on them,
the way a browser test drives a page.

## 1. Open a screen and wait for it

```java title="tests/src/test/java/example/InventorySpec.java"
package example;

import worldline.api.GameUi;
import worldline.api.GameUiCapability;
import worldline.api.GameUiNode;
import worldline.test.WorldlineSpec;
import static worldline.test.Expect.expect;
import static worldline.test.Worldline.*;

public final class InventorySpec extends WorldlineSpec {
    @Override protected void define() {
        test("moves a stack with two clicks", context -> {
            context.player().give(4, 16);                  // 16 cobblestone
            GameUi ui = context.ui();
            ui.require(GameUiCapability.INVENTORY_LIFECYCLE);
            ui.openInventory();
            context.awaitUi(ui.getByRole(GameUiNode.SLOT), 5);
            expect(ui.screen()).toEqual(GameUiNode.INVENTORY);
            expect(ui.getSlot(36)).toHaveItem(4, 16);      // first hotbar slot
            ui.getSlot(36).click();
            ui.getSlot(9).click();                         // first main slot
            context.tick();
            expect(ui.getSlot(9)).toHaveItem(4, 16);
            expect(ui.getSlot(36)).toBeEmpty();
            context.onFinished(done -> ui.close());
        });
        test("has no screenshot capability", context ->
                expect(context.ui().supports(GameUiCapability.SCREENSHOT)).toBeFalse());
    }
}
```

`awaitUi(query, 5)` checks the query, and ticks and checks again up to five times, until it finds a
node. It fails with `UI assertion did not pass within 5 ticks` otherwise. `give(4, 16)` adds 16
cobblestone with vanilla stack merging; it lands in the first hotbar slot.

## 2. Run it

```bash
worldline-b173 test run classes --provider=worldline.b173.B173TestRuntimeProvider --reporter=verbose
```

```text
 WORLDLINE TEST  v0.3.1  1 files | 2 selected

 ✓ moves a stack with two clicks 819ms
   at InventorySpec.java:12 | attempts 1 | seed 173
 ✓ has no screenshot capability 12ms
   at InventorySpec.java:27 | attempts 1 | seed 173

 Tests  0 failed | 2 passed | 0 flaky | 0 skipped | 0 todo
 Duration  912ms
```

## 3. Find nodes

| Locator | Finds |
| --- | --- |
| `ui.getSlot(index)` | The slot with that container index |
| `ui.getByRole(role)` | Every node with a role, for example `GameUiNode.SLOT` or `GameUiNode.BUTTON` |
| `ui.getByRole(role, name)` | One role and name |
| `ui.getByName(name)`, `getById(id)`, `getByLabel(label)`, `getByText(text)` | By that attribute |

Locators are lazy: they read the tree when you act or assert, so the same locator follows the
screen across ticks. In the player inventory, slots 0 to 4 are crafting, 5 to 8 armor, 9 to 35
the main inventory and 36 to 44 the hotbar.

## 4. Act and assert

Actions return the locator, so an action and its check fit on one line:
`expect(ui.getSlot(9).click()).toHaveItem(4, 16)`. UI checks use `expect` like every other check; the
[UI API reference](../../../reference/playtest/api-reference/ui-and-runtime-api.md) lists them.

Each action needs a capability. Check with `ui.supports(capability)` or fail early with
`ui.require(capability)`, which throws `E2302 UI capability unavailable: <capability>`.

| Capability | Actions |
| --- | --- |
| `INVENTORY_LIFECYCLE` | `openInventory()`, `close()` |
| `NODE_CLICK` | `click()` |
| `SECONDARY_CLICK` | `rightClick()` |
| `POINTER` | `hover()`, clicks at coordinates |
| `DRAG_DROP` | `dragTo(query)` |
| `GEOMETRY` | `bounds()`, `viewport()`, `toBeWithinViewport()`, `not().toOverlap(...)` |
| `FOCUS` | `focus()`, `toBeFocused()` |
| `TEXT_INPUT`, `TEXT_REPLACE` | `type(text)`, `fill(text)` |
| `VALUE_INPUT` | `setValue(n)` |
| `KEYBOARD` | `press(key)` |
| `SCREENSHOT` | `ui.screenshot()`, `context.screenshot(name)` |

The vanilla b1.7.3 screens declare `SEMANTIC_TREE`, `INVENTORY_LIFECYCLE`, `NODE_CLICK`,
`SECONDARY_CLICK`, `POINTER`, `DRAG_DROP` and `GEOMETRY`. The other runtimes have no UI.

## 5. Keep failures readable

When a test fails with a UI open, the runner writes `failure.gui.txt`: the screen id and one
tab-separated line per node with its index, role, name, slot index, item id, count and
attributes. Attach it to a bug report.

## A mod's own screens

A mod that draws its screens with a UI library can be driven the same way when the library
exposes a test surface. The b1.7.3 adapter binds any screen that implements a host type named in
the client JVM's `worldline.ui.hosts` system property (comma-separated class names). The host
type is read by method name:

| Method | Gives |
| --- | --- |
| `String screen()`, `List<?> nodes()`, `void click(String name)` | the tree and clicks (required) |
| `void type(char)` and `void backspace()` | `TEXT_INPUT` |
| `void rightClick(String name)` | `SECONDARY_CLICK` |
| `void setValue(String name, int value)` | `VALUE_INPUT` |
| `void press(String key)` | `KEYBOARD` (`SHIFT_TAB` for reverse tab) |
| a node with `focused()` | `FOCUS` |

Each node returns `role()`, `name()`, `index()`, `itemId()` and `count()`, and optionally
`attributes()`, `id()`, `label()`, `enabled()` and `focused()`. A missing optional method only
removes its capability. The details are in [driving a mod's own UI](../../foreign-ui.md).
