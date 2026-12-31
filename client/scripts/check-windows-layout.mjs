// npm run test:layout (install a browser once with npx playwright-core install chromium).
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { chromium } from "playwright-core";
import { build } from "vite";

// Build in memory. The fixture never starts a server or connects to an account.
const { output } = await build({
  configFile: false,
  logLevel: "error",
  oxc: { jsx: { runtime: "automatic" } },
  build: { write: false, target: "es2023" },
  plugins: [{
    name: "windows-layout-fixture",
    enforce: "pre",
    load(id) {
      if (id.endsWith("/src/main.tsx")) return readFile(new URL("./windows-layout.jsx", import.meta.url), "utf8");
      if (id.endsWith("/src/lib/backend/web.ts")) return 'export const webBackend = () => ({ kind: "desktop" });';
    },
  }],
});
const assets = new Map(output.map((asset) => ["/" + asset.fileName, asset]));
const types = { html: "text/html", js: "text/javascript", css: "text/css", svg: "image/svg+xml", png: "image/png" };
const browser = await chromium.launch();
try {
  const page = await browser.newPage({ reducedMotion: "reduce", locale: "zh-CN" });
  page.setDefaultTimeout(5000);
  const errors = [];
  page.on("pageerror", (e) => errors.push(e.message));
  await page.route("**/*", (route) => {
    const url = new URL(route.request().url());
    const file = assets.get(url.pathname);
    if (url.origin !== "http://localhost" || !file) return route.abort();
    const contentType = types[file.fileName.split(".").at(-1)] ?? "application/octet-stream";
    return route.fulfill({ contentType, body: Buffer.from(file.code ?? file.source) });
  });
  await page.goto("http://localhost/index.html");
  const settle = () => page.evaluate(() =>
    new Promise((done) => requestAnimationFrame(() => requestAnimationFrame(() => done()))));

  async function check(label, fits = false) {
    await settle();
    const issues = await page.evaluate((fits) => {
      const problems = [];
      const find = (selector) => document.querySelector(selector);
      const pane = find(".uu-main-pane, .settings-body");
      if (pane.scrollWidth > pane.clientWidth + 1) problems.push("horizontal overflow");
      if (fits && pane.scrollHeight > pane.clientHeight + 1) problems.push("unexpected scrollbar");
      const card = find(".uu-main-card")?.getBoundingClientRect();
      if (card) {
        const strip = find(".uu-host-strip").getBoundingClientRect();
        if (card.bottom > strip.top) problems.push("host strip overlaps card");
        for (const el of document.querySelectorAll(".connect-form, .card-actions, .uu-detail, .uu-device-prefs, .uu-dropdown")) {
          const r = el.getBoundingClientRect();
          if (r.top < card.top || r.bottom > card.bottom || r.left < card.left || r.right > card.right)
            problems.push(el.className + " outside card");
        }
      }
      for (const el of document.querySelectorAll(".row-title, .uu-tb-left")) {
        if (el.scrollWidth > el.clientWidth + 1) problems.push(el.className + " overlaps controls");
      }
      return problems;
    }, fits);
    assert.deepEqual(issues, [], label + ": " + issues.join(", "));
  }

  for (const [width, height] of [[1110, 776], [1110, 563], [780, 540], [960, 600]]) {
    await page.setViewportSize({ width, height });
    const label = width + "x" + height;
    await page.evaluate(() => { document.documentElement.dataset.theme = "dark"; });
    await page.locator(".uu-device-row-main").last().click();
    await page.locator(".uu-more-btn").click();
    await check(label + " device menu");
    await page.keyboard.press("Escape");
    await page.locator(".uu-dropdown").waitFor({ state: "detached" });
    await page.locator(".uu-sidebar-add").click();
    await check(label + " code entry", true);
    for (const mode of ["terminal", "application", "viewOnly"]) {
      await page.evaluate((mode) => window.layout.store.patchDraft({ mode }), mode);
      await check(label + " " + mode);
    }
    await page.evaluate(() => window.layout.store.patchDraft({ mode: "extension", pairing: "123456" }));
    await page.locator(".resolution-field").evaluate((el) => { el.open = true; });
    await check(label + " extended form");
    await page.locator(".connect-button").scrollIntoViewIfNeeded();
    await check(label + " scrolled");
    await page.locator(".uu-device-row-main").first().click();
    await settle();
    assert.equal(await page.locator(".uu-main-pane").evaluate((el) => el.scrollTop), 0);
    await page.evaluate(() => window.layout.store.patchDraft({ mode: "desktop", pairing: "" }));
  }

  await page.setViewportSize({ width: 780, height: 540 });
  await page.evaluate(() => {
    const { store, setLang } = window.layout;
    const state = store.get();
    state.servers = [...state.servers, { ...state.servers[0], name: "W".repeat(40), server: "other.invalid:443" }];
    document.documentElement.style.fontSize = "24px";
    document.documentElement.dataset.theme = "light";
    setLang("en");
  });
  await page.locator(".pill-btn.server").click();
  const note = await page.locator(".uu-relay-name-input").boundingBox();
  assert.ok(note && note.height >= 30, "relay name input was compressed");
  await page.keyboard.press("Escape");
  for (const section of ["general", "account", "host", "server", "updates", "about"]) {
    await page.evaluate((s) => window.layout.store.openSettings(s), section);
    await check("large text / " + section);
  }
  assert.deepEqual(errors, []);
  console.log("Windows home, device menu, expanded connection form and settings layouts passed.");
} finally {
  await browser.close();
}
