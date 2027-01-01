// npm run test:layout (install a browser once with npx playwright-core install chromium).
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { chromium } from "playwright-core";
import { build } from "vite";

// Build in memory. The fixture never starts a server or connects to an account.
const { output } = await build({
  configFile: false,
  define: { "import.meta.env.AIRHAND_ACCOUNT_URL": JSON.stringify("https://account.invalid") },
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
  await page.addInitScript(() => Object.defineProperty(navigator, "platform", { value: "Win32" }));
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
    assert.ok(await page.locator(".uu-dropdown").evaluate(el => el.scrollHeight <= el.clientHeight + 1),
      label + " desktop actions should fit");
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

  await checkDeviceActions(page);
  await checkActionAuthorization(page);
  await page.evaluate(() => {
    const a = window.layout.accountStore;
    window.layout.savedUser = a.get().user;
    a.get().user = null;
    a.closeModal();
  });
  await page.getByText("暂无历史设备，登录后查看").waitFor();
  assert.equal(await page.locator(".uu-device-row").count(), 0);
  await page.locator(".uu-sidebar-login button").click();
  assert.equal(await page.evaluate(() => window.layout.accountStore.get().modalOpen), true);
  await page.evaluate(() => {
    const a = window.layout.accountStore;
    a.get().user = window.layout.savedUser;
    a.closeModal();
  });
  await checkRemoteTabs(page, errors);
  await checkUpdateRecovery(page, check);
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
  console.log("Windows layouts, device operations, timer authorization, remote tab lifecycle and update recovery passed.");
} finally {
  await browser.close();
}

async function checkUpdateRecovery(page, check) {
  await page.setViewportSize({ width: 780, height: 540 });
  await page.evaluate(() => {
    const { store, api, setLang } = window.layout;
    setLang("zh");
    const actions = window.layout.updateCalls = [];
    Object.assign(api.updates, {
      check: async () => actions.push("check"),
      install: async () => actions.push("install"),
      openPage: async () => actions.push("notes"),
    });
    const update = {
      enabled: true, canInstall: true, autoCheck: true, channel: "stable", proxy: null,
      current: "1.0.18", state: "failed", problem: { kind: "corrupted" },
      release: { version: "1.0.19", prerelease: false },
    };
    store.setUpdate(update);
    store.openSettings("updates");
  });
  const actions = () => page.evaluate(() => window.layout.updateCalls);
  await page.waitForFunction(() => window.layout.updateCalls.length > 0);
  assert.deepEqual(await actions(), ["check"]);
  await check("stale update / failed verification");
  await page.locator(".update-links").getByText("检查更新").click();
  await page.locator(".update-head").getByText("重试").click();
  await page.evaluate(() => {
    const { store } = window.layout;
    const { release, ...u } = store.get().update;
    store.setUpdate({ ...u, state: "available", release: { ...release, version: "1.0.20" } });
  });
  await page.locator(".update-state").filter({ hasText: "1.0.20" }).waitFor();
  await page.locator(".update-links").getByText("检查更新").click();
  await page.locator(".update-head .primary-btn").click();
  assert.deepEqual(await actions(), ["check", "check", "install", "check", "install"]);
  await page.evaluate(() => {
    const { store } = window.layout;
    store.setUpdate({ ...store.get().update, state: "downloading", total: 100, received: 1 });
  });
  await page.locator(".update-head .primary-btn").waitFor({ state: "detached" });
  assert.equal(await page.locator(".update-links").getByText("检查更新").count(), 0);
  await page.evaluate(() => {
    const { store } = window.layout;
    store.setUpdate({ ...store.get().update, state: "available", autoCheck: false });
    store.closeSettings();
  });
  await page.locator(".uu-sidebar-add").waitFor();
  await page.evaluate(() => window.layout.store.openSettings("updates"));
  await check("available / automatic checks disabled");
  assert.deepEqual(await actions(), ["check", "check", "install", "check", "install"]);
  await page.locator(".update-links").getByText("检查更新").click();
  assert.deepEqual(await actions(), ["check", "check", "install", "check", "install", "check"]);
  await page.evaluate(() => window.layout.store.closeSettings());
  await page.locator(".uu-sidebar-add").waitFor();
}

async function checkDeviceActions(page) {
  const menu = page.locator(".uu-dropdown");
  const dialog = page.locator(".device-action-dialog");
  const actions = () => page.evaluate(() => window.layout.calls.map(args => args[4]));
  const choose = async (op) => {
    await page.locator(".uu-more-btn").click();
    await menu.getByText(op, { exact: true }).click();
    await dialog.waitFor();
  };
  await choose("关机");
  await dialog.locator(".ghost-btn").click();
  assert.deepEqual(await actions(), []);
  for (const op of ["关机", "重启", "锁屏", "防窥", "定时关机", "定时关机"]) {
    await choose(op);
    if (op === "定时关机") {
      if ((await actions()).length === 4) {
        for (const value of ["0", "1441", "1.5"]) {
          await dialog.locator("input").fill(value);
          assert.ok(await dialog.locator(".primary-btn").isDisabled());
        }
        await dialog.locator("input").fill("25");
      } else {
        await dialog.locator(".text-btn").click();
      }
    }
    await dialog.locator(".primary-btn").click();
    await dialog.getByText("关闭", { exact: true }).click();
  }
  assert.deepEqual(await actions(), ["shutdown", "restart", "lockScreen", "privacyOn",
    { scheduleShutdown: 25 }, "cancelShutdown"]);
  assert.equal(await page.evaluate(() => window.layout.store.get().sessions.length), 0);
  await page.evaluate(() => {
    const {api} = window.layout;
    window.layout.originalAction = api.deviceAction;
    api.deviceAction = async () => "pairingRequired";
  });
  await choose("关机");
  await dialog.locator(".primary-btn").click();
  await dialog.getByText("去配对").click();
  await page.locator("#connect-pairing").waitFor();
  assert.equal(await page.locator("#connect-code").inputValue().then(v => v.replace(/\D/g, "")), "123456");
  assert.equal(await page.evaluate(() => window.layout.store.get().draft.mode), "viewOnly");
  await page.evaluate(() => {
    const {api, originalAction, store} = window.layout;
    api.deviceAction = originalAction;
    store.patchDraft({error:null, mode:"desktop", pairing:""});
  });
  await page.locator(".uu-device-row-main").first().click();
  assert.equal((await actions()).length, 6, "pairing must never replay a shutdown");
}

async function checkRemoteTabs(page, errors) {
  const open = code => page.evaluate(code => window.layout.open(code), code);
  const tabs = () => page.evaluate(() => window.layout.store.get().sessions.map(s =>
    [s.code, s.foreground, s.interactive, s.mainVideo, s.screen.isConnected]));
  const closing = () => page.evaluate(() => window.layout.disconnected);
  const childReady = page.waitForEvent("popup", { timeout: 5000 });
  await open("123456");
  const child = await childReady;
  child.setDefaultTimeout(4000);
  child.on("pageerror", e => errors.push(e.message));
  const strip = child.locator(".remote-tab");
  await child.locator(".remote-tab.selected").waitFor();
  await open("123457");
  await strip.nth(1).waitFor();
  assert.deepEqual(await tabs(), [
    ["123456", false, false, "paused", false], ["123457", true, true, "active", true],
  ]);
  await open("123456");
  assert.deepEqual(await page.evaluate(() => window.layout.clipboard.slice(-2)), [[123457, false], [123456, true]]);
  assert.equal(await strip.count(), 2);
  assert.equal(page.context().pages().length, 2);
  assert.match(await child.locator(".remote-tab.selected").innerText(), /DESKTOP/);
  await open("888888");
  await page.locator("#connect-code").waitFor();
  assert.equal(await page.locator("#connect-code").evaluate(el => el.value.replace(/\D/g, "")), "888888");
  assert.equal(await strip.count(), 2, "pairing error must not close other tabs");
  await child.locator(".uu-cc-trigger").click();
  await child.locator(".uu-cc-menu-wrap").waitFor();
  await child.keyboard.press("Escape");
  await child.locator(".uu-cc-menu-wrap").waitFor({ state: "detached" });
  await child.locator(".remote-add").click();
  await page.locator("#connect-code").waitFor();
  // Simulate the native fullscreen notification without depending on a desktop window manager.
  const fullscreen = on => page.evaluate(on => {
    window.layout.store.get().sessions[0].sessionWindow.applyFullscreenFlag(on);
  }, on);
  await fullscreen(true);
  await child.locator(".addr-title.switcher").evaluate(el => el.click());
  assert.equal(await child.locator(".session-menu .dd-item").count(), 2);
  await child.locator(".session-menu .dd-item").last().evaluate(el => el.click());
  assert.equal((await tabs())[1][1], true);
  await fullscreen(false);
  await strip.nth(1).locator(".remote-select").click();
  assert.equal((await tabs())[1][1], true);
  await strip.nth(1).locator(".remote-close").click();
  assert.deepEqual(await closing(), [123457]);
  assert.deepEqual(await tabs(), [["123456", true, true, "active", true]]);
  for (const code of ["123458", "123459", "123460", "123461"]) await open(code);
  await child.setViewportSize({ width: 480, height: 300 });
  await child.locator(".remote-tab.selected").waitFor();
  const width = await child.locator(".toolbar").evaluate(el => el.scrollWidth);
  assert.ok(width <= 480, "frame buttons extend outside window: " + width);
  assert.ok(await child.locator(".win-btn.close").isVisible());
  await strip.first().locator(".remote-close").click();
  assert.equal((await tabs()).at(-1)[0], "123461");
  await page.evaluate(() => { void window.layout.open("999999"); });
  await child.locator(".remote-tab.pending").waitFor();
  await child.locator(".win-btn.close").click();
  await child.locator(".remote-close-dialog .secondary-btn").click();
  assert.equal((await tabs()).length, 4);
  await child.locator(".win-btn.close").click();
  await child.locator(".remote-close-dialog .danger-btn").click();
  await page.evaluate(() => window.layout.finish());
  assert.deepEqual(await tabs(), []);
  assert.deepEqual((await closing()).sort(), [123456, 123457, 123458, 123459, 123460, 123461, 999999]);
  assert.equal(await page.evaluate(() => window.layout.store.get().draft.busy), false);
  const again = page.waitForEvent("popup", { timeout: 5000 });
  await open("456789");
  const second = await again;
  second.setDefaultTimeout(4000);
  await second.locator(".remote-tab.selected").waitFor();
  await open("456790");
  await second.locator(".remote-tab.selected").waitFor();
  await second.locator(".remote-tab").first().locator(".remote-select").click();
  await page.evaluate(() => { window.layout.clipboard.length = 0; });
  await second.close();
  await page.waitForFunction(() => !window.layout.store.get().sessions.length, null, { timeout: 3000 });
  assert.deepEqual((await closing()).slice(-2).sort(), [456789, 456790]);
  assert.deepEqual(await page.evaluate(() => window.layout.clipboard.filter(([, on]) => on)), [],
    "closing the window must not activate a background clipboard");
  const single = page.waitForEvent("popup", { timeout: 5000 });
  await open("456791");
  const last = await single;
  last.setDefaultTimeout(4000);
  const closed = last.waitForEvent("close");
  await last.locator(".remote-close").click();
  await closed;
  assert.deepEqual(await tabs(), []);
  assert.equal((await closing()).at(-1), 456791);
  await page.evaluate(() => { window.layout.store.get().newWindow = false; });
  await open("456792");
  assert.equal(page.context().pages().length, 1);
  assert.ok(await page.evaluate(() => {
    const { store } = window.layout;
    const s = store.get().sessions[0];
    const ok = !s.sessionWindow && s.id === store.get().view;
    store.remove(s.id);
    return ok;
  }));
  await page.evaluate(() => { window.layout.store.get().newWindow = true; });
}

async function checkActionAuthorization(page) {
  const results = await page.evaluate(async () => {
    const { store, submitDeviceAction: run, accountStore, api } = window.layout;
    const d = store.get().devices[0];
    const savedKey = d.hostKey;
    const original = api.deviceAction;
    const fetch = window.fetch;
    const calls = [], prepared = [];
    let response = "cd".repeat(32);
    const checks = [];
    try {
      api.deviceAction = async (...args) => { calls.push(args); return "accepted"; };
      api.controllerPublicKey = async () => "ef".repeat(32);
      window.fetch = async (url, init) => {
        if (url === "https://account.invalid/api/access/prepare" ||
            url === "https://account.invalid/api/privacy/prepare") {
          const body = JSON.parse(init.body);
          if (body.action === "restart") return Response.json({}, {status: 404});
          if (body.controllerKey !== "ef".repeat(32)) throw new Error("wrong controller");
          return Response.json({ hostKey: response });
        }
        if (url !== "https://account.invalid/api/timer/prepare") throw new Error("wrong endpoint");
        prepared.push(JSON.parse(init.body));
        return Response.json({ hostKey: response });
      };
      accountStore.get().token = "local-test";
      for (const mode of ["desktop", "viewOnly", "application", "extension", "terminal"]) {
        const key = await window.layout.connectionKey(api, d.server, d.code, null, mode);
        checks.push(key === response);
      }
      let mismatch = false;
      try { await window.layout.connectionKey(api, d.server, d.code, savedKey, "desktop"); }
      catch (e) { mismatch = e.kind === "hostKeyChanged"; }
      checks.push(mismatch);
      checks.push(!!await run(d, {scheduleShutdown: 15}) && !calls.length); // pinned key mismatch
      d.hostKey = null;
      checks.push(!!await run(d, "restart") && !calls.length);
      for (const op of ["shutdown", "privacyOn", "privacyOff", "lockScreen"]) {
        checks.push(!await run(d, op) && calls.length === 1 && calls[0][2] === response && !d.hostKey);
        calls.length = 0;
      }
      checks.push(!await run(d, "cancelShutdown") && calls[0][2] === response && !d.hostKey);
      checks.push(!await run(d, {scheduleShutdown: 10}) && calls[1][2] === response && !d.hostKey);
      store.get().devices[0].hostKey = savedKey;
      d.hostKey = savedKey;
      api.deviceAction = async () => { throw {kind:"hostEnded"}; };
      checks.push((await run(d, "restart")).includes("未收到确认"));
      api.deviceAction = async () => "noTimer";
      accountStore.get().token = "";
      checks.push((await run(d, "cancelShutdown")).includes("没有定时"));
      let finish;
      api.deviceAction = () => new Promise(r => { finish = r; });
      const first = run(d, "lockScreen");
      checks.push((await run(d, "restart")).includes("处理中"));
      finish("accepted");
      checks.push(!await first);
      return { checks, prepared: prepared.map(it => it.minutes) };
    } finally {
      d.hostKey = savedKey;
      accountStore.get().token = "";
      api.deviceAction = original;
      window.fetch = fetch;
    }
  });
  assert.deepEqual(results.prepared, [15, 0, 10]);
  assert.ok(results.checks.every(Boolean), JSON.stringify(results));
}
