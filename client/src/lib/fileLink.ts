// Serialise offers and withdrawals, including when stop races an HTTP response.
type Intent = "login" | "register";
export type FileStatus = "online" | "connecting" | "punching" | "direct" | "retrying" | "failed";
export type FileWork = { status?: FileStatus | null; generation: number; active: boolean; offer: unknown; intent?: Intent };
interface FileClient {
  exchange: (report: object) => Promise<FileWork | null>;
  current: () => { id: number; username: string } | null;
  prompt: (intent: Intent) => void;
  check: () => Promise<number>;
  publish: (offer: unknown) => Promise<{ account: number; peers: unknown[] }>;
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
      if (work?.intent) client.prompt(work.intent);
      if (work) await client.exchange({ logout: true });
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
      await client.exchange({ ...stamp, account: user.id, username: user.username, peers });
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
