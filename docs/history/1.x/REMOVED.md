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
