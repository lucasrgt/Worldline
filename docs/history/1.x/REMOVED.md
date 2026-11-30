# Removed in Worldline 2.0

## Aero (AeroModelLib)

Worldline 1.x built and measured the user's AeroModelLib mod as if it were part of the oracle.
Worldline 2.0 removes it completely. Nothing in Worldline points at an Aero repository.

Extracted to `~/Projects/AeroModelLib-extract` (a clone of github.com/lucasrgt/AeroModelLib),
branch `worldline-tests`, directory `worldline-tests/`, from Worldline commit
`2fc7b3afc3deb146db4d61e0f8a9da17c6b91a4c`. The branch is local and was not pushed.

Removed: the 77 smokes below, their 71 runners in `tools/smoke/`, `smokes/shared/`,
`adapters/aero-model-lib`, `tools/experiments/aero`, the Aero docs, `quality/aero-scene-budgets.properties`,
the Aero harness checks and `AtlasAeroHypotheses`. `modules/profiling` stays: the CLI, the client
adapter and the StationAPI driver use it.

The StationAPI smokes `m620-stationapi-testkit-driver` and `b173-stationapi-world-controls-cycle`
used AeroModelLib as their mod project. They now name a configured path and are marked
`refreeze.status=pending-first-party-probe` until a first-party probe mod exists.

Smoke IDs:

- `betavault-item-reference`
- `m100-rebuild-budget-one-fallback`
- `m101-rebuild-budget-zero-direct`
- `m102-unlimited-rebuild-sentinel`
- `m103-pages-disabled-immediate-direct`
- `m104-paired-pages-control`
- `m105-paired-cache-capacity`
- `m106-paired-min-instances`
- `m107-paired-skip-individual`
- `m108-paired-cell-size`
- `m109-cell-size-floor`
- `m10-native-render`
- `m110-cell-size-ceiling`
- `m11-aero-attribution`
- `m12-aero-reproduction`
- `m13-aero-differential`
- `m14-chunk-backlog`
- `m15-chunk-contract`
- `m16-adaptive-chunks`
- `m17-scheduler-hardening`
- `m18-save-attribution`
- `m19-forced-autosave`
- `m68-aero-multiplayer-login`
- `m69-peer-swing`
- `m70-aero-combat-window`
- `m71-paired-aero-window`
- `m72-aero-server-content`
- `m73-paired-aero-content`
- `m74-complete-aero-census`
- `m75-aero-density-ladder`
- `m768-aero-historical-tower-replay`
- `m769-aero-unified-runtime-timeline`
- `m76-renderer-decomposition`
- `m770-aero-gpu-present-attribution`
- `m771-aero-counterbalanced-hitch-rate`
- `m772-aero-incremental-autosave-drain`
- `m773-aero-chunk-work-scheduler`
- `m774-aero-profiler-cpu-adoption`
- `m775-aero-profiler-page-cache-prebake-matrix`
- `m776-aero-profiler-gl-prewarm-lod-matrix`
- `m777-aero-adaptive-prewarm-repeatability`
- `m778-aero-culling-visual-integrity`
- `m779-aero-animated-visual-integrity`
- `m77-direct-stage-timing`
- `m780-aero-smooth-light-resolved-cache`
- `m781-aero-smooth-light-default-lifecycle`
- `m782-aero-chunk-scheduler-lifecycle-soak`
- `m783-aero-chunk-scheduler-visual-latency`
- `m784-aero-high-memory-cell-pages`
- `m787-aero-loading-first-frame-integrity`
- `m788-aero-ordered-template-performance`
- `m789-aero-cell-page-queue-reuse`
- `m78-paged-stage-timing`
- `m790-aero-default-rollback`
- `m792-aero-batch-emission-pareto`
- `m795-aero-legacy-consumer`
- `m79-cold-page-rebuild`
- `m80-natural-membership-rebuild`
- `m81-natural-multipage-rebuild`
- `m82-natural-wave-ladder`
- `m83-page-topology-contrast`
- `m84-four-page-topology-contrast`
- `m85-natural-membership-recovery`
- `m86-repeated-membership-recovery`
- `m87-two-cell-membership-recovery`
- `m88-reverse-two-cell-membership-recovery`
- `m89-sibling-cell-membership-recovery`
- `m90-larger-page-sibling-recovery`
- `m91-larger-page-depletion-recovery`
- `m92-third-member-depletion-recovery`
- `m93-full-page-depletion-recovery`
- `m94-default-ttl-page-recovery`
- `m95-page-capacity-thrash`
- `m96-page-capacity-two-thrash`
- `m97-page-capacity-one-thrash`
- `m98-zero-capacity-floor`
- `m99-rebuild-budget-fallback`

## Tooling orphans

- `m19-html`: HTML report cycle with no consumer; removed with `tools/smoke/HtmlCycle.java`.

## Protocol scenarios moved to the server-simulation lockstep

These protocol scenarios watched pure block physics through a client: no packet, window or
session behavior was under test, and several waited on random ticks with fixed poll caps that
the official server misses now and then. The farmland ones could never pass over the wire:
`Block.requiresSelfNotify[60]` is false in b1.7.3, so the official server sends no Packet53 when
farmland hydrates from 60:0 to 60:7 (the region file shows it). `m179` missed hydration after
10,700 polls for that reason. Lazuli passes `m156`, so it sends a BlockChange vanilla does not;
a protocol scenario that checks for the absent Packet53 (and sees 60:7 only on a chunk resend)
would expose that divergence and is still to be written. The lockstep case `block-physics`
(`tools/harness/lockstep/evidence/block-physics.script`, seeded `Random`) records the same
properties tick by tick on the official and mapped servers. Their last sources are in Git
history before the commit that removed them.

- `m120-horizontal-water`: still water flows one cell sideways to metadata 1
- `m138-horizontal-lava`: lava flows sideways to metadata 2
- `m139-water-lava-reaction`: flowing water meets lava and leaves cobblestone or obsidian
- `m152-fire-wool-consumption`: netherrack fire burns adjacent wool
- `m156-farmland-hydration`: farmland beside water reaches metadata 7 on a random tick
- `m179-wheat`: a hoe tills dirt beside water, seeds go on the farmland, the farmland hydrates
- `m274-falling-gravel`: gravel over air falls and lands
- `m354-farmland-hydrate-set`: farmland held by a crop stays dry while watered plots hydrate
- `m413-fire-spread-set`: fire spreads to planks, leaves and wool

`m574-mushroom-spread-set` watched brown and red mushrooms spread onto dark stone under a roof.
At 46 source-target pairs and a 1/1800 chance per random tick of a pair, its 32,000-poll window
missed the spread in 13.6% of official runs, and a bound under 10^-9 needs 332,149 ticks (4.6
hours). The lockstep case `mushroom-spread` (`tools/harness/lockstep/evidence/mushroom-spread.script`)
records the same rule tick by tick with seeded `Random`: 113 mushrooms in a dark walled room, five
spreads in 6,000 ticks, none onto the three glass floor cells.

- `m574-mushroom-spread-set`: mushrooms spread onto dark opaque cells and never onto glass
