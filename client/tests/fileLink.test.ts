import { test } from "node:test";
import assert from "node:assert/strict";
import { compatiblePublisher, fileHeartbeat, type FileWork } from "../src/lib/fileLink.ts";

function setup() {
  let now = 0;
  let user: { id: number; username: string } | null = { id: 1, username: "alice" };
  let work: FileWork | null = { generation: 1, active: false, offer: null };
  const reports: object[] = [], offers: unknown[] = [], prompts: string[] = [];
  let fail = false;
  let resume: Promise<void> | undefined;
  let checks = 0;
  const link = fileHeartbeat({
    current: () => user,
    prompt: (tab) => prompts.push(tab),
    check: async () => { checks++; return 1; },
    exchange: async (report) => {
      if (Object.keys(report).length === 0) return work;
      reports.push(report);
      if ("showLogin" in report && report.showLogin && work) return { ...work, showLogin: true };
      return null;
    },
    publish: async (offer) => {
      offers.push(offer);
      await resume;
      if (fail) throw new Error("offline");
      return { account: 1, peers: ["pc"] };
    },
  }, () => now);
  return {
    ...link, reports, offers, prompts, checks: () => checks,
    signOut() { user = null; link.invalidate(); },
    set(value: FileWork | null) { work = value; },
    waitFor(promise: Promise<void>) { resume = promise; },
    offline(value: boolean) { fail = value; },
    advance(ms: number) { now += ms; },
  };
}

test("file link stays idle until the companion connects and routes account intents", async () => {
  const h = setup();
  h.set(null);
  await h.tick();
  assert.equal(h.checks(), 0);
  h.signOut();
  for (const intent of ["login", "register"] as const) {
    h.set({ generation: 1, active: false, offer: null, intent });
    await h.tick();
  }
  assert.deepEqual(h.prompts, ["login", "register"]);
  assert.deepEqual(h.reports.slice(-2), Array(2).fill({ logout: true, generation: 1, showLogin: true }));
  assert.deepEqual(h.offers, []);
});

test("restored accounts and passive checks never raise the login window", async () => {
  const h = setup();
  h.set({ generation: 1, active: false, offer: null, intent: "login" });
  await h.tick();
  assert.equal(h.checks(), 1);
  assert.deepEqual(h.prompts, []);
  h.signOut();
  h.set({ generation: 2, active: false, offer: null });
  await h.tick();
  assert.deepEqual(h.reports.at(-1), { logout: true, generation: 2, showLogin: false });
  assert.deepEqual(h.prompts, []);
});

test("file link publishes promptly, throttles, retries and withdraws", async () => {
  const h = setup();
  await h.tick();
  await h.tick();
  assert.equal(h.checks(), 1);
  h.set({ generation: 2, active: true, owner: 1, offer: null });
  await h.tick();
  h.set({ generation: 2, active: true, owner: 1, offer: "endpoint" });
  await h.tick();
  h.advance(2000);
  await h.tick();
  assert.deepEqual(h.offers, ["endpoint"]);
  h.offline(true);
  h.advance(4000);
  await h.tick();
  assert.deepEqual(h.reports.at(-1), { generation: 2, error: true });
  h.offline(false);
  h.advance(4000);
  await h.tick();
  assert.deepEqual(h.reports.at(-1), { generation: 2, published: true, account: 1, username: "alice", peers: ["pc"] });
  h.set(null);
  await h.tick();
  await h.tick();
  assert.deepEqual(h.offers, ["endpoint", "endpoint", "endpoint", null]);
});

test("a new generation publishes immediately even if the previous session was throttled", async () => {
  const h = setup();
  h.set({ generation: 2, active: true, owner: 1, offer: "first" });
  await h.tick();
  h.set({ generation: 3, active: true, owner: 1, offer: "second" });
  await h.tick();
  assert.deepEqual(h.offers, ["first", "second"]);
  assert.equal(Reflect.get(h.reports.at(-1)!, "generation"), 3);
});

test("a pending file request cannot restore a signed-out account", async () => {
  const h = setup();
  const gate = Promise.withResolvers<void>();
  h.waitFor(gate.promise);
  h.set({ generation: 7, active: true, owner: 1, offer: "endpoint" });
  const running = h.tick();
  await Promise.resolve();
  h.signOut();
  gate.resolve();
  await running;
  assert.deepEqual(h.reports, [{ logout: true }]);
});

test("stop during a publish withdraws it after the response", async () => {
  const h = setup();
  const gate = Promise.withResolvers<void>();
  h.waitFor(gate.promise);
  h.set({ generation: 7, active: true, owner: 1, offer: "endpoint" });
  const running = h.tick();
  await Promise.resolve();
  h.set(null);
  await h.tick();
  gate.resolve();
  await running;
  assert.deepEqual(h.offers, ["endpoint", null]);
});

test("retry only a legacy schema rejection, never a changed session", async () => {
  const sent: unknown[] = [];
  const offer = { addr: "primary", alternate: "other" };
  let session = "first";
  const send = async (data: unknown) => {
    sent.push(data);
    if (data === offer) throw Object.assign(new Error("invalid offer"), { status: 400 });
  };
  const publish = compatiblePublisher(send, () => session);
  await publish(offer);
  await publish(offer);
  assert.deepEqual(sent, [offer, { addr: "primary" }, { addr: "primary" }]);
  const switched = compatiblePublisher(async data => { session = "second"; await send(data); }, () => session);
  await assert.rejects(switched(offer));
  assert.equal(sent.length, 4);
});

test("an in-flight logout cannot publish the previous account's endpoint", async () => {
  const h = setup();
  h.set({ generation: 5, active: true, owner: 2, offer: "old" });
  await h.tick();
  assert.deepEqual(h.offers, []);
  assert.deepEqual(h.reports, [{ logout: true, generation: 5 }]);
});

test("an expired cached account prompts once after native confirmation", async () => {
  let user: {id: number; username: string} | null = {id: 1, username: "alice"};
  let intent: FileWork["intent"] = "register";
  const prompts: string[] = [];
  const link = fileHeartbeat({
    current: () => user,
    prompt: (tab) => prompts.push(tab),
    exchange: async (report) => {
      const work = { generation: 3, active: false, offer: null, intent };
      if (!Object.keys(report).length) return work;
      if ("showLogin" in report && report.showLogin) {
        intent = undefined;
        return { ...work, showLogin: true };
      }
      return null;
    },
    check: async () => {
      user = null;
      link.invalidate();
      void link.tick();
      throw new Error("expired");
    },
    publish: async () => { throw new Error("unexpected publication"); }
  });
  await link.tick();
  await link.tick();
  assert.deepEqual(prompts, ["register"]);
});
