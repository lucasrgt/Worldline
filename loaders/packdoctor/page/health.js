"use strict";
// The render health section of the Doctor report: per run, the verdicts, the pixel proof, the leaking stacks, GL
// errors and uneven exits per phase, the culprit table and the exceptions with their top frames.
// report.js calls window.healthSection(data, el).
window.healthSection = function (data, el) {
  const h = data.health;
  if (!h || !h.runs || !h.runs.length) return null;
  const table = (head, rows) => el("div", { class: "scroll" }, el("table", {},
    el("thead", {}, el("tr", {}, head.map((x) => el("th", {}, x)))), el("tbody", {}, rows)));
  const td = (x, mono) => el("td", mono ? { class: "mono" } : {}, x === undefined || x === "" ? "-" : x);
  const proof = h.proof ? el("p", {}, h.proof.identical
    ? `Pixel hashes of all ${h.proof.frames} frames match a run with every probe off.`
    : `Pixel hashes differ from the run with every probe off: ${h.proof.firstDifference || "frame count"}.`) : null;
  const run = (r) => {
    const verdicts = el("div", { class: "stats" },
      el("div", { class: "stat" }, el("strong", {}, r.verdicts.join(", ")), el("span", {}, r.label)),
      el("div", { class: "stat" }, el("strong", {}, String(r.frames)), el("span", {}, "frames")),
      el("div", { class: "stat" }, el("strong", {}, r.gl), el("span", {}, "GL reads")));
    const leaks = r.leaks.length ? table(["Stack", "Depth", "First frame", "Growth per frame", "Peak frame"],
      r.leaks.map((l) => el("tr", {}, td(l.stack), td(`${l.from} → ${l.to}`, true), td(l.firstFrame, true),
        td(l.ratePerFrame.toFixed(2), true), td(l.peakFrame, true)))) : null;
    const phases = r.phases.length ? table(["Phase", "GL errors", "Uneven exits"], r.phases.map((p) =>
      el("tr", {}, td(p.phase), td(Object.entries(p.errors).map(([k, v]) => `${k} ×${v}`).join(", "), true),
        td(p.uneven, true)))) : null;
    const culprits = r.culprits.length ? table(["Kind", "Where", "Mod", "Detail", "Count", "First frame"],
      r.culprits.map((c) => el("tr", c.first ? { class: "cost-robust" } : {}, td(c.kind), td(c.where, true),
        td(c.owner), td(c.detail), td(c.count, true), td(c.firstFrame, true)))) : null;
    const throws = r.throws.map((x) => el("div", {}, el("p", {}, el("strong", {}, x.type),
      ` ×${x.count} (${x.where}, first in frame ${x.firstFrame}): ${x.message}`),
      x.trace.length ? el("pre", {}, x.trace.join("\n")) : null));
    return [el("h3", {}, r.label), verdicts,
      leaks ? [el("h4", {}, "Leaking stacks"), leaks] : null,
      phases ? [el("h4", {}, "Per phase"), phases] : null,
      culprits ? [el("h4", {}, "Culprits"), culprits] : null,
      throws.length ? [el("h4", {}, "Exceptions"), throws] : null];
  };
  return el("section", { "aria-labelledby": "h-health" }, el("h2", { id: "h-health" }, "Render health"),
    proof, h.runs.map(run));
};
