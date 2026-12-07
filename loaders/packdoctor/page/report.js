"use strict";
(function () {
  const data = JSON.parse(document.getElementById("report-data").textContent);
  const SEV = ["broken", "warning", "info"];
  const RANK = { broken: 0, warning: 1, info: 2 };
  const CATS = data.categories;
  const catTitle = Object.fromEntries(CATS.map((c) => [c.id, c.title]));
  const suppressed = data.suppressed || [];
  const all = data.findings.concat(data.fixed, suppressed);
  const byId = Object.fromEntries(all.map((f) => [f.id, f]));
  const authorsOf = Object.fromEntries(data.mods.map((m) => [m.id, m.authors]));
  const FILTERS = ["mod", "author", "category", "severity", "kind", "status", "triage", "q"];

  function el(tag, attrs, ...children) {
    const node = document.createElement(tag);
    for (const [key, value] of Object.entries(attrs || {})) {
      if (value === undefined || value === null || value === false) continue;
      if (key.startsWith("on")) node.addEventListener(key.slice(2), value);
      else if (key === "class") node.className = value;
      else node.setAttribute(key, value === true ? "" : value);
    }
    for (const child of children.flat(Infinity)) {
      if (child === null || child === undefined || child === false) continue;
      node.append(child instanceof Node ? child : document.createTextNode(String(child)));
    }
    return node;
  }

  function readState() {
    const params = new URLSearchParams(location.hash.slice(1));
    const state = { view: params.get("view") || "mods", focus: params.get("focus") || "" };
    for (const key of FILTERS) state[key] = params.get(key) || "";
    return state;
  }

  function writeState(changes) {
    const state = Object.assign(readState(), changes);
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(state)) if (value && !(key === "view" && value === "mods")) params.set(key, value);
    const hash = params.toString();
    if (hash !== location.hash.slice(1)) location.hash = hash;
    else render();
  }

  function matches(f, s) {
    if (s.mod && f.mod !== s.mod) return false;
    if (s.author && !(authorsOf[f.mod] || []).includes(s.author)) return false;
    if (s.category && f.category !== s.category) return false;
    if (s.severity && f.severity !== s.severity) return false;
    if (s.kind && f.kind !== s.kind) return false;
    if (s.status && f.status !== s.status) return false;
    if (s.triage && (f.triage || "untriaged") !== s.triage) return false;
    if (s.q) {
      const text = [f.id, f.mod, f.title, f.class, f.method, f.fix, f.triage || "", f.note || "", ...f.evidence]
        .join(" ").toLowerCase();
      if (!s.q.toLowerCase().split(/\s+/).every((word) => text.includes(word))) return false;
    }
    return true;
  }

  function sev(level) {
    return el("span", { class: "sev " + level }, level);
  }

  function select(name, label, options, current) {
    return el("label", {}, label, el("select", { name, onchange: (e) => writeState({ [name]: e.target.value }) },
      el("option", { value: "" }, "All"),
      options.map(([value, text]) => el("option", { value, selected: value === current }, text))));
  }

  function filters(s) {
    const authors = [...new Set(data.mods.flatMap((m) => m.authors))].sort();
    const statuses = data.baseline ? [["new", "New"], ["known", "Still open"], ["fixed", "Fixed"]] : [["new", "New"]];
    const triages = [["untriaged", "Untriaged"], ["confirmed", "Confirmed"], ["review", "Worth a look"],
                     ["suppressed", "Suppressed"]];
    const views = [["mods", "By mod"], ["categories", "By category"], ["list", "All findings"],
                   ["triaged", "Triaged"], ["suppressed", "Suppressed"]];
    return el("div", { class: "filters", role: "search" },
      select("mod", "Mod", data.mods.map((m) => [m.id, m.id]), s.mod),
      authors.length ? select("author", "Author", authors.map((a) => [a, a]), s.author) : null,
      select("category", "Category", CATS.map((c) => [c.id, c.title]), s.category),
      select("severity", "Severity", SEV.map((v) => [v, v]), s.severity),
      select("kind", "Check type", [["static", "Static"], ["runtime", "Runtime"]], s.kind),
      select("status", "Status", statuses, s.status),
      select("triage", "Triage", triages, s.triage),
      el("label", {}, "Search", el("input", { type: "search", value: s.q, placeholder: "id, class, text",
        onchange: (e) => writeState({ q: e.target.value.trim() }) })),
      el("button", { type: "button", onclick: () => writeState(Object.fromEntries(FILTERS.map((k) => [k, ""]))) }, "Clear"),
      el("div", { class: "views", role: "group", "aria-label": "View" }, views.map(([id, text]) =>
        el("button", { type: "button", "aria-pressed": String(s.view === id), onclick: () => writeState({ view: id }) }, text))));
  }

  function summary(s) {
    const open = data.findings;
    const triagedCount = open.filter((f) => f.triage === "confirmed" || f.triage === "review").length;
    const stats = el("div", { class: "stats" },
      SEV.map((level) => el("div", { class: "stat" },
        el("button", { class: "stat-btn", type: "button",
          onclick: () => writeState({ view: "list", severity: level, triage: "" }) },
          el("strong", {}, open.filter((f) => f.severity === level).length), el("span", {}, level)))),
      el("div", { class: "stat" }, el("button", { class: "stat-btn", type: "button",
        onclick: () => writeState({ view: "triaged", severity: "", triage: "" }) },
        el("strong", {}, triagedCount), el("span", {}, "triaged"))),
      el("div", { class: "stat" }, el("button", { class: "stat-btn", type: "button",
        onclick: () => writeState({ view: "suppressed", severity: "", triage: "" }) },
        el("strong", {}, suppressed.length), el("span", {}, "suppressed"))),
      el("div", { class: "stat" }, el("strong", {}, data.mods.length), el("span", {}, "mods")),
      data.baseline ? el("div", { class: "stat" }, el("strong", {}, data.fixed.length), el("span", {}, "fixed")) : null);
    const perCat = el("div", { class: "stats" }, CATS.map((c) =>
      el("div", { class: "stat" }, el("strong", {}, open.filter((f) => f.category === c.id).length), el("span", {}, c.title))));
    const head = el("tr", {}, el("th", { scope: "col" }, "Mod"), el("th", { scope: "col" }, "Verdict"),
      el("th", { scope: "col" }, "Tier"), CATS.map((c) => el("th", { scope: "col" }, c.title)));
    const rows = data.mods.map((m) => el("tr", {},
      el("th", { scope: "row" }, el("button", { class: "link", type: "button", onclick: () => writeState({ mod: m.id, view: "mods" }) }, m.id)),
      el("td", {}, el("span", { class: "verdict " + m.verdict }, m.verdict)),
      el("td", {}, m.tier),
      CATS.map((c) => {
        const hits = open.filter((f) => f.mod === m.id && f.category === c.id);
        const worst = hits.length ? hits.map((f) => f.severity).sort((a, b) => RANK[a] - RANK[b])[0] : "none";
        return el("td", { class: "cell" }, hits.length
          ? el("button", { type: "button", class: worst, title: `${m.id}: ${c.title}`,
            onclick: () => writeState({ mod: m.id, category: c.id, view: "list" }) }, `${worst} ${hits.length}`)
          : el("span", { class: "muted" }, "·"));
      })));
    const matrix = el("div", { class: "scroll" }, el("table", {}, el("thead", {}, head), el("tbody", {}, rows)));
    return el("section", { "aria-labelledby": "h-summary" }, el("h2", { id: "h-summary" }, "Summary"), stats, perCat,
      el("h3", {}, "Mods by category"), matrix, costs());
  }

  function costs() {
    if (!data.costs.length) return null;
    const table = (key, label, unit) => {
      const rows = data.costs.filter((c) => typeof c[key] === "number").sort((a, b) => b[key] - a[key]).slice(0, 8);
      if (!rows.length) return null;
      return el("div", {}, el("h3", {}, label), el("div", { class: "scroll" }, el("table", {},
        el("thead", {}, el("tr", {}, el("th", {}, "Mod"), el("th", {}, unit), el("th", {}, "Method"))),
        el("tbody", {}, rows.map((c) => el("tr", {}, el("td", {}, c.mod), el("td", { class: "mono" }, c[key].toFixed(2)),
          el("td", {}, c.method || "-")))))));
    };
    return el("div", {}, table("tickMs", "Top tick cost", "ms per tick added"), table("rssMb", "Top memory cost", "MB RSS added"),
      table("worldgenMs", "Top worldgen cost", "ms added to 625 chunks"));
  }

  function finding(f, s) {
    const repro = f.repro ? el("div", {}, f.repro.steps ? el("ol", {}, f.repro.steps.map((step) => el("li", {}, step))) : null,
      f.repro.command ? el("pre", {}, f.repro.command) : null, f.repro.script ? el("pre", {}, f.repro.script) : null) : "None recorded";
    const related = f.related.length ? el("ul", {}, f.related.map((id) => el("li", {}, el("button", { class: "link", type: "button",
      onclick: () => writeState({ focus: id, mod: "", category: "",
        view: byId[id] && byId[id].triage === "suppressed" ? "suppressed" : "list" }) },
      `${id} (${byId[id] ? byId[id].mod : "?"})`)))) : "None";
    const disp = f.triage && f.triage !== "untriaged" ? el("span", { class: "tag triage-" + f.triage }, f.triage) : null;
    return el("article", { class: `finding sev-${f.severity}${f.triage === "suppressed" ? " is-suppressed" : ""}${s.focus === f.id ? " focus" : ""}`, id: "f-" + f.id },
      el("div", { class: "meta" }, sev(f.severity), el("span", { class: "tag" }, catTitle[f.category]),
        el("span", { class: "tag" }, f.kind), el("span", { class: "tag" }, f.status), disp, el("code", {}, f.id)),
      el("h3", {}, `${f.mod}: ${f.title}`),
      el("dl", {}, el("dt", {}, "Class"), el("dd", {}, el("code", {}, f.class)),
        el("dt", {}, "Method"), el("dd", {}, el("code", {}, f.method)),
        f.note ? [el("dt", {}, "Triage note"), el("dd", { class: "note" }, f.note)] : null,
        el("dt", {}, "Evidence"), el("dd", {}, el("ul", {}, f.evidence.map((line) => el("li", {}, line)))),
        el("dt", {}, "Minimal repro"), el("dd", {}, repro),
        el("dt", {}, "Suggested fix"), el("dd", {}, f.fix || "-"),
        el("dt", {}, "Related"), el("dd", {}, related)));
  }

  function group(title, items, s, head) {
    return el("section", {}, el("h2", {}, title), head || null,
      items.length ? items.map((f) => finding(f, s)) : el("p", { class: "empty" }, "No findings match the filters."));
  }

  function body(s) {
    if (s.view === "suppressed" || s.triage === "suppressed") {
      const shown = suppressed.filter((f) => matches(f, s));
      return group(`Suppressed (${shown.length})`, shown, s);
    }
    if (s.view === "triaged") {
      const triagedOpen = data.findings.filter((f) => (f.triage && f.triage !== "untriaged") || f.note).filter((f) => matches(f, s));
      const triagedSup = suppressed.filter((f) => matches(f, s));
      return el("div", {},
        group(`Triaged open (${triagedOpen.length})`, triagedOpen, s),
        triagedSup.length ? group(`Suppressed (${triagedSup.length})`, triagedSup, s) : null);
    }
    const shown = (s.status === "fixed" ? data.fixed : s.status ? data.findings : data.findings.concat(data.fixed))
      .filter((f) => matches(f, s));
    if (s.view === "list") return group(`All findings (${shown.length})`, shown, s);
    if (s.view === "categories") {
      const used = CATS.filter((c) => (s.category ? c.id === s.category : shown.some((f) => f.category === c.id)));
      return used.length ? used.map((c) => group(c.title, shown.filter((f) => f.category === c.id), s))
        : el("p", { class: "empty" }, "No findings match the filters.");
    }
    return data.mods.filter((m) => !s.mod || m.id === s.mod).filter((m) => !s.author || m.authors.includes(s.author)).map((m) => {
      const supCount = suppressed.filter((f) => f.mod === m.id).length;
      return group(m.id, shown.filter((f) => f.mod === m.id), s, el("div", { class: "modhead" },
        el("span", { class: "verdict " + m.verdict }, m.verdict), el("span", { class: "tag" }, "tier: " + m.tier),
        supCount ? el("button", { class: "tag link", type: "button",
          onclick: () => writeState({ mod: m.id, view: "suppressed" }) }, `${supCount} suppressed`) : null,
        el("span", { class: "muted" }, m.detail), el("span", { class: "tag" }, "Java " + m.java),
        el("span", { class: "muted" }, [m.archive, m.version, m.loader, m.authors.join(", ")].filter(Boolean).join(" · "))));
    });
  }

  function render() {
    const s = readState();
    const main = document.getElementById("main");
    const lab = window.profileSection ? window.profileSection(data, el) : null;
    const health = window.healthSection ? window.healthSection(data, el) : null;
    main.replaceChildren(summary(s), ...[lab, health].filter(Boolean), filters(s), el("div", {}, body(s)));
    if (s.focus) {
      const target = document.getElementById("f-" + s.focus);
      if (target) target.scrollIntoView({ block: "center" });
    }
  }

  function theme() {
    const button = document.getElementById("theme");
    let stored = "";
    try { stored = localStorage.getItem("pack-doctor-theme") || ""; } catch (e) { stored = ""; }
    if (stored) document.documentElement.dataset.theme = stored;
    button.addEventListener("click", () => {
      const dark = document.documentElement.dataset.theme
        ? document.documentElement.dataset.theme === "dark" : matchMedia("(prefers-color-scheme: dark)").matches;
      document.documentElement.dataset.theme = dark ? "light" : "dark";
      try { localStorage.setItem("pack-doctor-theme", document.documentElement.dataset.theme); } catch (e) { /* private window */ }
    });
  }

  window.addEventListener("hashchange", render);
  theme();
  render();
})();
