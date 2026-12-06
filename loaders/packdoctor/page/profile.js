"use strict";
// The optimization lab section of the Doctor report: verdict, per-metric table (with baseline marks), mod attribution
// by tick or frame phase, type attribution, GC pauses, the frame journey (journey.js) and the flame graphs.
// report.js calls window.profileSection(data, el).
window.profileSection = function (data, el) {
  const p = data.profile;
  if (!p) return null;
  const pct = (x) => (x * 100).toFixed(1) + "%";
  const num = (x) => (Math.abs(x) >= 100 ? x.toFixed(0) : x.toFixed(3));
  const table = (head, rows) => el("div", { class: "scroll" }, el("table", {},
    el("thead", {}, el("tr", {}, head.map((h) => el("th", {}, h)))), el("tbody", {}, rows)));
  const v = p.verdict;
  const verdict = el("div", { class: "stats" },
    el("div", { class: "stat" }, el("strong", {}, v.behaviour),
      el("span", {}, p.lab.journey === "render" ? "behaviour (frame pixels)" : "behaviour (trace)")),
    el("div", { class: "stat" }, el("strong", {}, v.cost),
      el("span", {}, `tick ${pct(v.tickChange)}, noise ${pct(v.noise)}`)),
    el("div", { class: "stat" }, el("strong", {}, v.activation), el("span", {}, "activation")),
    el("div", { class: "stat" }, el("strong", {}, v.instrumentation), el("span", {}, "instrumentation")));
  const marks = p.metrics.some((r) => r.baseline);
  const metrics = table(["Metric", "A", "B", "Delta", "Change", "Noise", "Cost"].concat(marks ? ["Baseline"] : []),
    p.metrics.map((r) => el("tr", { class: "cost-" + r.cost }, el("td", { class: "mono" }, r.metric),
      el("td", { class: "mono" }, num(r.a)), el("td", { class: "mono" }, num(r.b)),
      el("td", { class: "mono" }, num(r.b - r.a)), el("td", { class: "mono" }, pct(r.change)),
      el("td", { class: "mono" }, pct(r.noise)), el("td", {}, r.cost),
      marks ? el("td", {}, r.baseline || "-") : null)));
  const mods = p.mods.length ? table(["Build", "Mod", "Share of samples", "Share of allocation", "MB/s allocated",
    "Entered through"],
    p.mods.map((r) => el("tr", {}, el("td", {}, r.side.toUpperCase()), el("td", {}, r.mod),
      el("td", { class: "mono" }, pct(r.share)),
      el("td", { class: "mono" }, pct(r.allocShare)), el("td", { class: "mono" }, num(r.allocMBps || 0)),
      el("td", { class: "mono" }, r.hooks.join(", "))))) : null;
  const byPhase = p.modPhases || [];
  const phaseNames = [...new Set(byPhase.map((r) => r.phase))].sort();
  const pairs = [...new Set(byPhase.map((r) => r.side + "\u0000" + r.mod))].sort();
  const modPhases = byPhase.length ? table(["Build", "Mod"].concat(phaseNames), pairs.map((key) => {
    const [side, mod] = key.split("\u0000");
    return el("tr", {}, el("td", {}, side.toUpperCase()), el("td", {}, mod), phaseNames.map((name) => {
      const row = byPhase.find((r) => r.side === side && r.mod === mod && r.phase === name);
      return el("td", { class: "mono" }, row ? pct(row.share) : "-");
    }));
  })) : null;
  const types = p.types.length ? table(["Build", "Kind", "Class", "Owner", "Share of samples"],
    p.types.map((r) => el("tr", {}, el("td", {}, r.side.toUpperCase()), el("td", {}, r.kind),
      el("td", { class: "mono" }, r.class),
      el("td", {}, r.owner), el("td", { class: "mono" }, pct(r.share))))) : null;
  const gc = p.gc.length ? table(["Build", "Collections", "Pause ms", "Longest pause ms"],
    p.gc.map((r) => el("tr", {}, el("td", {}, r.side.toUpperCase()), el("td", { class: "mono" }, num(r.count)),
      el("td", { class: "mono" }, num(r.pauseMs)), el("td", { class: "mono" }, num(r.maxPauseMs))))) : null;
  const flames = Object.keys(p.flame).sort().map((key) => {
    const svg = new DOMParser().parseFromString(p.flame[key].svg, "image/svg+xml").documentElement;
    svg.setAttribute("width", "100%");
    return el("div", { class: "scroll" }, document.importNode(svg, true));
  });
  return el("section", { "aria-labelledby": "h-profile" }, el("h2", { id: "h-profile" }, "Optimization lab"),
    el("p", { class: "muted" }, `${p.lab.journey} journey · base ${p.lab.base} · ${p.lab.rounds} A,B,B,A rounds · ` +
      `${p.lab.ticks} ticks · A ${p.lab.a} · B ${p.lab.b}`),
    verdict, v.notes.length ? el("ul", {}, v.notes.map((n) => el("li", {}, n))) : null,
    el("h3", {}, "Per phase"), metrics,
    mods ? [el("h3", {}, "By mod"), mods] : null,
    modPhases ? [el("h3", {}, "By mod and phase"), el("p", { class: "muted" }, "Share of all samples in the " +
      "tick or frame, by the innermost phase each mod ran in."), modPhases] : null,
    window.journeyCharts ? window.journeyCharts(p.journey, el, table) : null,
    types ? [el("h3", {}, "By entity and TileEntity type"), types] : null,
    gc ? [el("h3", {}, "Garbage collection"), gc] : null,
    flames.length ? [el("h3", {}, "Flame graphs"), flames] : null);
};
