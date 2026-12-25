---
title: Forced states in the lockstep scripts
description: How the Beta 1.7.3 lockstep scripts run branches that need a fault, a stored value or a direct call, and what such a run does not show.
status: stable
since: 2.0
---

# Forced states

Some branches of Beta 1.7.3 run only when something goes wrong, or when a value is one that the game never
makes. The lockstep scripts reach them in three ways: parts, stored values, and calls. Each way runs the
game's own methods on the official JAR and on its mapped twin. The twins must write the same trace.

These cases say what the code does in such a state. They do **not** say that a player can get there.
The [branch account](unreachable-code.md#branch-account-tested-dead-or-listed-beta-173) keeps
the branches that only a call reaches in a column of their own.

## Parts

`@ TICK part NAME` (server) and `@ TICK fault part NAME` (client) run a fixed scene from the driver. A
part builds the game's objects in one exact state and runs the game's method on the calling thread. So a
branch that depends on which thread is first runs on every play, in every order.

| Case | Parts | What they bring about |
| --- | --- | --- |
| `host-parts-tail` (server) | `net-*`, `regions-freed`, `log-lines`, `console-end`, `convert-slow`, `borders`, `walk-length`, `mob-spawn` | Network threads in each order, a freed region file, the console and the log, cells past the edge of the world |
| `host-runs-tail` (server) | `run-*` | A port that is taken, an address that is none, a stop during start-up, a tick of more than two seconds |
| `host-window-tail` (server) | `window-*`, `odd-tags` | The server's own window: log, graph, players, command line |
| `host-low-memory-tail` (server) | none | A start with less memory than the server asks for |
| `fault-parts-net` | `net-*`, `connect-cancelled`, `skin-refused` | The client's network threads in each order, a cancelled connection, a missing skin |
| `fault-parts-files` | `stats-*`, `level-refused`, `pack-folder`, `alpha-*`, `worlds-odd`, `map-numbers` | Folders and files that no run of the world leaves |
| `fault-parts-data` | `clock`, `map-sizes`, `no-names`, `played`, `unknown-kinds`, `star-field`, `last-played` and more | Values that no run makes |
| `fault-parts-damaged` | `damaged-save`, `nameless-folder` | Things that only a changed save holds, used later |
| `fault-parts-borders` | `borders` | The outermost layers and columns of the world |
| `window/parts-loop`, `window/parts-start` | `loop-*`, `start-*`, `unfocused`, `frame-limits`, `closing-load` | The game's own loop and start over a stand-in for its window |
| `window/parts-sound`, `window/parts-web`, `window/parts-iso` | `sound-*`, `resource-thread`, `skins`, `paid`, `iso-*` | Sound, web and map-image code with stand-ins for the sound card and the servers |
| `window/parts-odd` | `odd-*`, `clipboard` | Checks that the game's own callers never fail |

A stand-in is not a real device. These cases compare the game's code up to the call into the
device, and nothing after it.

## Stored values

`@ TICK stored KIND ... PATH=TYPE:VALUE` (client) lets the game save a block entity, an entity, a player, a map, a
chunk or a level into its own NBT tree. It changes the named values, and the game loads the tree again. `-PATH`
removes a value. The three `cov-stored-*-tail` cases use it for values that only a changed save holds, and then
play on with what was loaded.

## Calls over made-up states

Two cases on each side call single methods of the game: `calls-searched-values-tail` and
`calls-made-states-tail`. They are for a check whose answer every caller already ensures, and for shared code that only
the other program runs. The code is in `oracles/harness/direct/`, and both sides use it.

After each call the trace has the result or the kind of the exception. It also has a digest of the
receiver and the arguments (or of every named object of a made state): their numbers, texts and
arrays, one step inside each object. The names in the two JARs differ, so the digest has no names.

### Searched values

`part direct SEED,SEED... OFFICIAL MAPPED` calls one method, given by both of its names. `DirectCalls` draws the
receiver and the arguments from the running game and from the seed: objects of the world, changed
copies of them, and numbers near the ones that the method compares with. The twins read the game's fields in
the same order, so one seed gives both the same values. A seed that starts with `f` first changes what the
method looks at. One that starts with `g` also lets the objects that the method asks give drawn answers.

The seeds were found by trying many of them on the official JAR and keeping those that ran a branch no earlier
one ran. A frozen case holds only the seeds that were kept. No search runs when the case plays, and
the harness has no command for one, because calls with drawn values can start threads without end.

### Made states

`part craft LINE` builds the state by hand. A line has no space, and `;` ends each step. It uses the
mapped names, and `DirectNames` finds the official ones.

| Text | Meaning |
| --- | --- |
| `a=ItemStack{stackSize=0}` | An object made without its constructor, with these fields |
| `w=World{getBlockId(3)=4\|0}` | An object that answers 4 and then 0 when a method of three arguments is asked |
| `ItemStack(1,2,3)`, `Block.blocksList`, `$a.copy()` | A constructor, a static field, a call |
| `any(World)`, `copy($w)` | An object of the running game, and a copy of it |
| `[int:1,2]`, `list(..)`, `set(..)`, `map(k,v,..)` | Arrays and collections |
| `$a.stackSize:=5` | A change. A change of the running game is taken back after the line |
| `!$a.copy()` | A call whose result, or whose exception, goes into the trace |

The comment of `DirectCraft` has the full list. An answer given with `name(count)=value` replaces the game's own
method in that object, on both twins. So a made state can hold what the real method would never answer.
That is why such a test proves nothing about play.

## Limits

- A call runs one method and what it calls. It does not test how the game would arrive there.
- The digest looks one step into an object and counts the entries of a list. A change deeper than that
  is not seen.
- Both twins get the same made-up answers. A wrong answer in a line is wrong on both, and does not
  show as a difference.
- The bundled sound, Ogg Vorbis and JSON libraries are not a target of these cases.
