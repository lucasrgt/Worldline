---
title: Error codes
description: Every coded Playtest error, the condition that raises it and where it comes from.
status: stable
since: 2.0
order: 6
---

# Error codes

Coded errors carry a stable code at the start of the message. Uncoded messages are listed with
their fixes in [troubleshooting](../../../guides/playtest/troubleshooting/common-errors.md).

## Selectors and writes

| Code | Message | Raised when |
| --- | --- | --- |
| `WLTEST E2101` | `no promoted mapping for <key>` | `block`, `item`, `entity` or `packet` got a key outside the catalog |
| `WLTEST E2102` | `<key> is <kind>, not <kind>` | The key exists with another kind, for example `block("b1.7.3:pig")` |
| `WLTEST E2103` | `block state <state> has no promoted semantic mapping` | `context.setBlock` got a state that `block(String)` did not create |
| `WLTEST E2104` | `<key> has no promoted write mapping; evidence available: read-only <id>` | The selector is read only |

## Runtime selection

| Code | Message | Raised when |
| --- | --- | --- |
| `WLTEST E2201` | `test requires a runtime provider [for <id>]` | The test set `runtime`, `mod` or `world`, or the run has `--mod`, and the run uses `--no-runtime` |
| `WLTEST E2202` | `test requires runtime <id> but provider is <id>` | `worldline().runtime(id)` differs from the provider's runtime id |

## UI

| Code | Message | Raised when |
| --- | --- | --- |
| `E2301` | `runtime does not expose semantic UI` | `context.ui()` on a runtime without a UI tree |
| `E2301` | `runtime returned no semantic UI` | The runtime returned null |
| `E2302` | `UI capability unavailable: <capability>` | An action needs a capability the UI does not declare |
| `E2303` | `UI adapter declares <capability> without its capability interface` | Adapter bug |
| `E2304` | `UI adapter returned no screenshot` | Adapter bug |

`GameUiContract.validate(GameUi)` checks an adapter's tree. Its codes:

| Code | Condition |
| --- | --- |
| `E2310` | `SEMANTIC_TREE` is not declared |
| `E2311` | `GEOMETRY` without `GameUiLayout` |
| `E2312` | `SCREENSHOT` without `GameUiVisual` |
| `E2313` | `screen()` or `nodes()` returned null |
| `E2314` | A closed screen exposed nodes |
| `E2315` | The tree holds a null node |
| `E2316` | Two nodes share role and name |
| `E2317` | The screen does not have exactly one root node |
| `E2318` | The viewport is empty |
| `E2319` | A node has no bounds |
| `E2320` | A visible node is outside the viewport |
| `E2321` | An input capability without `GameUiInput` |
| `E2322` | Two nodes share a tab index |
| `E2323` | More than one node is focused |
| `E2324` | Two nodes share an explicit id |
