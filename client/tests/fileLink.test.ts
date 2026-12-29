import { test } from "node:test";
import assert from "node:assert/strict";
import { fileHeartbeat, type FileWork } from "../src/lib/fileLink.ts";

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
  assert.deepEqual(h.offers, []);
});

test("file link publishes promptly, throttles, retries and withdraws", async () => {
  const h = setup();
  await h.tick();
  await h.tick();
  assert.equal(h.checks(), 1);
  h.set({ generation: 2, active: true, offer: null });
  await h.tick();
  h.set({ generation: 2, active: true, offer: "endpoint" });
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
  assert.deepEqual(h.reports.at(-1), { generation: 2, account: 1, username: "alice", peers: ["pc"] });
  h.set(null);
  await h.tick();
  await h.tick();
  assert.deepEqual(h.offers, ["endpoint", "endpoint", "endpoint", null]);
});

test("a pending file request cannot restore a signed-out account", async () => {
  const h = setup();
  const gate = Promise.withResolvers<void>();
  h.waitFor(gate.promise);
  h.set({ generation: 7, active: true, offer: "endpoint" });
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
  h.set({ generation: 7, active: true, offer: "endpoint" });
  const running = h.tick();
  await Promise.resolve();
  h.set(null);
  await h.tick();
  gate.resolve();
  await running;
  assert.deepEqual(h.offers, ["endpoint", null]);
});
