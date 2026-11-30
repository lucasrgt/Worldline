---
title: Twins
description: Why every oracle runs the official JAR and a mapped build side by side.
status: stable
since: 2.0
---

# Twins

An oracle run executes the same input in two builds of the game:

- the **official** twin: the untouched Mojang JAR, checked by SHA-256;
- the **mapped** twin: the same game recompiled by RetroMCP with readable names, so the recorder
  can read fields and call methods by name.

Each twin runs twice. Matching runs of one twin prove determinism. A matching official and mapped
pair proves that the mapped names read the same state the official JAR has. Only evidence where
all runs match is frozen.

The official twin is the oracle. The mapped twin is a reading aid; it never decides behavior on
its own.
