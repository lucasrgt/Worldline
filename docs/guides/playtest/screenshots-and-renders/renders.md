---
title: Screenshots and visual regression
description: Take a screenshot of the game in a test, compare it with a reference image, and update the reference when a change is on purpose.
status: draft
since: 2.0
order: 1
---

# Screenshots and visual regression

Catch a change in how your mod looks: a screen that lost a button, a block drawn with the wrong texture. A test takes
a screenshot and compares it with a reference image you checked and committed.

Screenshots are planned for Playtest 2.0. Today the built-in screens don't offer them, and `ctx.screenshot(name)`
fails with `E2302 UI capability unavailable: SCREENSHOT`.

## Take a screenshot

`ctx.screenshot(name)` draws the current frame and attaches it to the test's report as `<name>.png`:

```java
test("the pump screen opens", game().run(ctx -> {
    BlockAt pump = ctx.place(block("examplemod:pump")).at(8, 65, 8);
    ctx.useBlock(pump);
    ctx.tick(5);

    ctx.screenshot("pump-screen");
}));
```

The game draws offscreen with a software renderer, so no window opens and the test runs the same on a CI machine
with no display. The image lands in the test's artifact folder, next to its report.

To get a screenshot of every failure, take one in an `onTestFailed` hook; see
[setup and teardown](../learn/setup-and-teardown.md).

## Point the camera

`ctx.camera()` sets what the player sees before a screenshot. Camera control is planned for 2.0:

```java
ctx.camera().at(8, 70, 8).look(90, 30);              // position, then yaw and pitch in degrees
ctx.camera().fov(70);                                // field of view in degrees
ctx.camera().perspective(Perspective.THIRD_PERSON);  // what F5 switches to
```

A journey moves the camera along a fixed path, the same on every run, and ticks while it moves. Use one to check
frame time or rendering over a whole movement instead of one frame:

```java
ctx.camera().journey(Journey.ORBIT);
```

| Journey | Moves the camera |
| --- | --- |
| `STATIC` | Not at all |
| `YAW` | Turning left and right |
| `PITCH` | Looking up and down |
| `STRAFE` | Sideways |
| `DOLLY` | Forward and back |
| `ORBIT` | Around a point |
| `VERTICAL_SCAN` | Up and down through the terrain |
| `OCCLUSION` | Behind blocks that hide what was in view, and out again |
| `CHUNK_TELEPORT` | Jumps to chunks far away, so they load in view |
| `RECOVERY` | Back to the start after the jumps |

## Compare with a reference

`toMatchScreenshot(name)` compares the frame with a reference image and fails when any pixel differs:

```java
test("the pump screen looks right", game().run(ctx -> {
    BlockAt pump = ctx.place(block("examplemod:pump")).at(8, 65, 8);
    ctx.useBlock(pump);
    ctx.tick(5);

    expect(ctx.ui()).toMatchScreenshot("pump-screen");
}));
```

Pass a locator in place of `ctx.ui()` to compare one part of the screen, such as
`ui.getByRole(GameUiNode.BUTTON, "start")`. A part that is smaller than the screen keeps the test from failing when
something else on the screen changes.

Reference images live in `__screenshots__/<SpecName>/`, next to the spec, one PNG per name. Playtest pins its
software renderer, so the same scene draws the same pixels on every run and every machine, and the comparison has no
tolerance to tune.

## Create and update references

A missing reference fails the test, so an image nobody looked at can't become the reference. Write it on purpose:

```bash
./gradlew playtest --update-snapshots --file=PumpSpec   # -u for short
```

Open the new PNG, check that it shows what you expect, and commit it. When a change to your screen is on purpose,
run the same command and review the image diff in Git before you commit.

## Read a failure

A failed comparison names the image and how much of it changed:

```playtest-output
 FAIL PumpSpec > the pump screen looks right
 screenshot pump-screen does not match its reference

 3,200 pixels differ, in the box (0, 0) to (80, 40)

 ❯ PumpSpec.java:9
```

The test's artifact folder holds three images: `pump-screen.expected.png`, `pump-screen.actual.png`, and
`pump-screen.diff.png` with every changed pixel marked. The [report](../reports/reading-results.md) shows them side
by side.

## Keep game textures out of public places

A screenshot holds the game's textures, which belong to Mojang. Commit reference images only to a private
repository, and crop screenshots to your mod's own screens before you attach them to a public bug report.

## Next

- [Driving a UI](../scripts-and-inputs/driving-a-ui.md)
- [Snapshots and vanilla](../learn/snapshots-and-vanilla.md)
