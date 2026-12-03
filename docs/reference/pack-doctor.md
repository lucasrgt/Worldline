---
title: Pack Doctor
description: The pack checkup commands, what each check detects, and the pack manifest, report, ID map and heal report formats.
status: draft
since: 2.0
---

# Pack Doctor

Pack Doctor checks a mod pack before players meet its problems. It lives in `tools/packdoctor/` and
runs with Python 3.11 or later and JDK 21. Every input, run directory and report stays in the
ignored `local/pack-doctor/` tree.

## Report format (`pack-doctor-report 1`)

`pack-doctor check` writes `report.json` and a `report.html` that embeds it. The schema is
[`contracts/formats/pack-doctor-report.format`](../../contracts/formats/pack-doctor-report.format);
its evidence is the report of the first-party fixture pack, `tools/packdoctor/fixtures/report.json`.

| Member | Content |
| --- | --- |
| `format`, `version` | `pack-doctor-report` and `1` |
| `pack` | name, base variant, era and mod count |
| `scope` | `null`, or `{"author": NAME}` in a per-author export |
| `categories` | the ten categories with their titles |
| `mods` | id, authors, archive name, SHA-256, version, format, loader, side, Java level, tier and tier detail, verdict and counts per severity |
| `checks` | every check that ran: id, static or runtime, category, title, status and detail |
| `findings` | the open findings |
| `fixed` | the baseline's findings that are gone, with status `fixed` |
| `costs` | per-mod tick, memory and worldgen cost from the runtime checks |
| `baseline` | `null`, or the baseline pack's name, digest and finding count |

A finding has an `id` (`PD-<CATEGORY>-<10 hex>`, stable across runs because it hashes the check,
the mod and the cause), `check`, `kind` (`static` or `runtime`), `category`, `severity` (`broken`,
`warning` or `info`), `mod` and every mod involved in `mods`, `title`, `class` and `method`,
`evidence` lines, `repro` (steps, and a command or script when one exists, or `null`), `fix`,
`root` (the cause digest it shares with related findings), `related` ids and `status` (`new`,
`known` or `fixed`).
