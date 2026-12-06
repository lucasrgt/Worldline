"use strict";
// The frame journey in the optimization lab section: frame time along the journey (median of each build's runs,
// phase bands, hover per tick), p50 to p99 per journey phase, the transitions and the render phases per journey
// phase. profile.js calls window.journeyCharts(journey, el, table).
window.journeyCharts = function (journey, el, table) {
  if (!journey) return null;
  const builds = ["a", "b"].filter((k) => journey[k]);
  const esc = (s) => String(s).replace(/[&<>"']/g, (c) => "&#" + c.charCodeAt(0) + ";");
  const ms = (x) => (x >= 100 ? x.toFixed(0) : x >= 10 ? x.toFixed(1) : x.toFixed(2));
  const svg = (markup) => {
    const node = new DOMParser().parseFromString(markup, "image/svg+xml").documentElement;
    return el("div", { class: "scroll chart" }, document.importNode(node, true));
  };
  const first = journey[builds[0]];
  const ticks = first.phaseTicks * first.phases.length;
  const legend = el("div", { class: "legend" }, builds.map((k) =>
    el("span", {}, el("i", { class: "swatch series-" + k }), "Build " + k.toUpperCase())));

  // Frame time along the journey.
  const W = 1000, H = 240, L = 46, T = 22, B = 22, R = 8;
  const series = Object.fromEntries(builds.map((k) => [k, new Map(journey[k].series.map(([t, v]) => [t, v]))]));
  const top = Math.max(1, ...builds.flatMap((k) => journey[k].series.map((p) => p[1])));
  const x = (t) => L + (W - L - R) * t / ticks, y = (v) => T + (H - T - B) * (1 - v / top);
  let line = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${W} ${H}" width="${W}" height="${H}" ` +
    `role="img" aria-label="Frame time along the journey" font-size="11">`;
  first.phases.forEach((p, i) => {
    const x0 = x(i * first.phaseTicks);
    line += `<rect x="${x0}" y="${T}" width="${x(first.phaseTicks) - L}" height="${H - T - B}" ` +
      `class="${i % 2 ? "band" : "band-alt"}"/><text x="${x0 + 3}" y="${T - 6}" class="axis">${esc(p.name)}</text>`;
  });
  for (let g = 0; g <= 4; g++) {
    const v = top * g / 4;
    line += `<line x1="${L}" x2="${W - R}" y1="${y(v)}" y2="${y(v)}" class="grid"/>` +
      `<text x="${L - 4}" y="${y(v) + 4}" text-anchor="end" class="axis">${ms(v)}</text>`;
  }
  line += `<text x="${L}" y="${H - 6}" class="axis">ms per frame · journey tick 0 to ${ticks - 1}</text>`;
  builds.forEach((k) => {
    const pts = journey[k].series.map(([t, v]) => `${x(t + 0.5).toFixed(1)},${y(v).toFixed(1)}`).join(" ");
    line += `<polyline points="${pts}" class="trace series-${k}"/>`;
  });
  for (let t = 0; t < ticks; t++) {
    const phase = first.phases[Math.floor(t / first.phaseTicks)].name;
    const values = builds.map((k) => `${k.toUpperCase()} ${series[k].has(t) ? ms(series[k].get(t)) : "-"} ms`);
    line += `<rect x="${x(t)}" y="${T}" width="${x(1) - L}" height="${H - T - B}" class="hit">` +
      `<title>tick ${t} · ${esc(phase)} · ${values.join(" · ")}</title></rect>`;
  }
  line += "</svg>";

  // p50 to p99 per journey phase, one row per build.
  const rowH = 14, gap = 10, PL = 112;
  const ph = first.phases.length * (builds.length * rowH + gap) + 26;
  const worst = Math.max(1, ...builds.flatMap((k) => journey[k].phases.map((p) => p.p99Ms)));
  const px = (v) => PL + (W - PL - R) * v / worst;
  let ranges = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${W} ${ph}" width="${W}" height="${ph}" ` +
    `role="img" aria-label="p50 to p99 frame time per journey phase" font-size="11">`;
  for (let g = 0; g <= 4; g++) {
    const v = worst * g / 4;
    ranges += `<line x1="${px(v)}" x2="${px(v)}" y1="0" y2="${ph - 22}" class="grid"/>` +
      `<text x="${px(v)}" y="${ph - 6}" text-anchor="${g ? "end" : "start"}" class="axis">${ms(v)}</text>`;
  }
  first.phases.forEach((p, i) => {
    const y0 = i * (builds.length * rowH + gap);
    ranges += `<text x="${PL - 6}" y="${y0 + rowH + 2}" text-anchor="end" class="axis">${esc(p.name)}</text>`;
    builds.forEach((k, j) => {
      const r = journey[k].phases[i], cy = y0 + j * rowH + rowH / 2 + 2;
      ranges += `<g><title>Build ${k.toUpperCase()} · ${esc(p.name)} · p50 ${ms(r.p50Ms)} ms · p99 ` +
        `${ms(r.p99Ms)} ms · worst ${ms(r.maxMs)} ms · ${r.hitches} hitches</title>` +
        `<line x1="${px(r.p50Ms)}" x2="${px(r.p99Ms)}" y1="${cy}" y2="${cy}" class="range series-${k}"/>` +
        `<circle cx="${px(r.p50Ms)}" cy="${cy}" r="4" class="dot series-${k}"/>` +
        `<line x1="${px(r.p99Ms)}" x2="${px(r.p99Ms)}" y1="${cy - 4}" y2="${cy + 4}" class="range series-${k}"/>` +
        `</g>`;
    });
  });
  ranges += "</svg>";

  const cell = (r) => r ? `${ms(r.worstMs)} ms · ×${r.ratio.toFixed(1)} · ${r.cause}` : "-";
  const transitions = table(["Transition"].concat(builds.map((k) => "Build " + k.toUpperCase() +
    ": worst, × steady p50, render phase")), first.transitions.map((t, i) => el("tr", {},
    el("td", {}, `${t.from} → ${t.to}`), builds.map((k) => el("td", { class: "mono" },
      cell(journey[k].transitions[i]))))));
  const render = journey[builds[builds.length - 1]].render || [];
  const phases = table(["Journey phase"].concat(render), first.phases.map((p, i) => el("tr", {},
    el("td", {}, p.name), render.map((name) => el("td", { class: "mono" }, builds.map((k) => {
      const r = journey[k].phases[i].render[name];
      return r ? ms(r.p50Ms) : "-";
    }).join(" → "))))));
  return [el("h3", {}, "Frame journey"), legend,
    el("p", { class: "muted" }, "Median frame time of each build's runs along the journey."), svg(line),
    el("h4", {}, "p50 and p99 per phase, ms per frame (dot p50, bar end p99)"), svg(ranges),
    el("h4", {}, "Transitions"), transitions,
    el("h4", {}, "Render phases, p50 ms" + (builds.length > 1 ? " (A → B)" : "")), phases];
};
