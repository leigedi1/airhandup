// Serialise offers and withdrawals, including when stop races an HTTP response.
type Intent = "login" | "register";
export type FileStatus = "online" | "connecting" | "punching" | "direct" | "retrying" | "failed";
export type FileWork = { owner?: number; showLogin?: boolean; status?: FileStatus | null; generation: number; active: boolean; offer: unknown; intent?: Intent };
interface FileClient {
  exchange: (report: object) => Promise<FileWork | null>;
  current: () => { id: number; username: string } | null;
  prompt: (intent: Intent) => void;
  check: () => Promise<number>;
  publish: (offer: unknown) => Promise<{ account: number; peers: unknown[] }>;
}

// Older presence services reject the optional second mapping. Retry only
// an explicit validation failure and never carry an offer across accounts.
export function compatiblePublisher<T>(send: (offer: unknown) => Promise<T>, current: () => string) {
  let legacy = false;
  return async (offer: unknown): Promise<T> => {
    if (!offer || typeof offer !== "object" || !("alternate" in offer)) return send(offer);
    const { alternate, ...primary } = offer;
    if (legacy) return send(primary);
    const session = current();
    try {
      return await send(offer);
    } catch (error) {
      if (!session || session !== current() || (error as { status?: number })?.status !== 400) throw error;
      const data = await send(primary);
      legacy = true;
      return data;
    }
  };
}

export function fileHeartbeat(client: FileClient, now = () => performance.now()) {
  let disposed = false, busy = false, pending = false, published = false;
  let epoch = 0, generation = -1, next = 0, offered = false;

  async function sync() {
    const start = epoch;
    const current = () => !disposed && epoch === start;
    const work = await client.exchange({});
    if (!current()) return;
    const user = client.current();
    if (!user) {
      if (!work) return;
      const ack = await client.exchange({ logout: true, generation: work.generation, showLogin: !!work.intent });
      if (current() && work.intent && ack?.showLogin && !client.current()) client.prompt(work.intent);
      return;
    }
    // A token change and a native poll can cross. Never publish the previous
    // account's still-live endpoint under a different identity.
    if (work?.active && work.owner !== user.id) {
      await client.exchange({ logout: true, generation: work.generation });
      return;
    }
    const offer = work?.active ? work.offer : null;
    if (published && !offer) {
      // Old account servers can reject this endpoint. Their response must not
      // prevent a subsequent login check, and a lost withdrawal expires by TTL.
      await client.publish(null).catch(() => {});
      if (!current()) return;
      published = false;
    }
    if (!work) { generation = -1; return; }
    if (generation === work.generation && offered === !!offer && now() < next) return;
    generation = work.generation;
    offered = !!offer;
    const stamp = { generation };
    try {
      let peers: unknown[] = [];
      if (offer) {
        // The server may have accepted an offer even if its response is lost.
        published = true;
        const data = await client.publish(offer);
        if (data.account !== user.id || !Array.isArray(data.peers)) throw new Error("Invalid file presence");
        peers = data.peers.slice(0, 16);
      } else if (await client.check() !== user.id) {
        throw new Error("Account changed");
      }
      if (!current()) return;
      next = now() + (offer ? 5500 : 11500);
      await client.exchange({ ...stamp, published: !!offer, account: user.id, username: user.username, peers });
    } catch {
      if (!current()) return;
      next = now() + 3500;
      await client.exchange({ ...stamp, error: true });
    }
  }

  async function tick() {
    if (disposed) return;
    if (busy) { pending = true; return; }
    busy = true;
    try {
      do {
        pending = false;
        await sync();
      } while (pending && !disposed);
    } catch {
      // The console may be closing. An unrenewed offer expires automatically.
    } finally {
      busy = false;
    }
  }
  return {
    tick,
    invalidate() {
      epoch++;
      generation = -1;
      published = false;
      void client.exchange({ logout: true }).catch(() => {});
    },
    dispose() { disposed = true; },
  };
}
