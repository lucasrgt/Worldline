---
title: Driving a mod's own UI
description: How the b1.7.3 client adapter drives a mod UI library's screens through the foreign UI contract, with Butter as the reference consumer.
status: draft
since: 2.0
---

# Driving a mod's own UI

Vanilla screens are driven through `GameUi`. A mod that draws its own screens with a UI library
can be driven the same way, as long as the library offers a small test surface. The b1.7.3
client adapter binds that surface by reflection, so no Worldline module imports the library.

## The contract

A screen is bound when it implements one of the host types listed in the client JVM's
`worldline.ui.hosts` system property (comma-separated class names). The default is
`butter.testing.HostUi`. The host type is read by method name:

| Method | Needed for |
| --- | --- |
| `String screen()`, `List<?> nodes()`, `void click(String name)` | always: the semantic tree and node clicks |
| `void type(char)` and `void backspace()` | text input |
| `void rightClick(String name)` | secondary click |
| `void setValue(String name, int value)` | value input |
| `void press(String key)` | keyboard keys (`SHIFT_TAB` for reverse tab) |

Each node returns `role()`, `name()`, `index()`, `itemId()` and `count()`. Optional getters
`attributes()` (a `Map<String, String>`), `id()`, `label()`, `enabled()` and `focused()` add
attributes; a `focused()` getter turns on focus. A missing optional method only removes its
capability, and an action that needs it fails with `E2302 UI capability unavailable`.

The adapter code is `B173ForeignUi.java` (the bridge) and `B173ForeignUiHosts.java` (the host
list) in `games/b1.7.3/adapters/client/src/main/java/worldline/b173/`.

## The check

Gate step `foreign-ui-contract` (`tools/harness/ForeignUiContractCheck.java`) compiles the bridge
against `worldline.api` only, then runs `B173ForeignUiContract` twice: with the default host list,
where an unlisted host must stay unbound, and with a test host
(`games/b1.7.3/adapters/client/contract-src/foreignui/testing/`) registered in `worldline.ui.hosts`, where
text, focus, secondary click, value, keyboard and provider attributes must all work.

## Reference consumer: Butter

[Butter](https://github.com/lucasrgt/Butter) is a declarative UI library for Beta 1.7.3. Its
`butter.testing.HostUi` test surface has this shape, so Butter screens are bound with no setting.
Another library adds its own host type to `worldline.ui.hosts`.
