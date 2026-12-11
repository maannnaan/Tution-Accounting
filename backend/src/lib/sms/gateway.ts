export interface OutgoingSms {
  /** Client outbox id: stable across retries. */
  ref: string;
  /** 8801XXXXXXXXX */
  to: string;
  body: string;
}

export interface GatewayResult {
  ref: string;
  ok: boolean;
  gatewayRef?: string;
  error?: string;
}

export interface SmsGateway {
  readonly name: string;
  send(messages: OutgoingSms[]): Promise<GatewayResult[]>;
}

export type FetchLike = (url: string, init?: RequestInit) => Promise<Response>;

const BD_MOBILE = /^8801[3-9]\d{8}$/;
export const isBdMobile = (to: string) => BD_MOBILE.test(to);

// GSM 03.38 basic set + extension table. Anything else (Bangla, ৳, emoji) forces UCS-2.
const GSM7 = new Set(
  "@£$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà^{}\\[~]|€",
);
export const isGsm7 = (text: string) => [...text].every((c) => GSM7.has(c));

/** Runs [fn] over [items] with at most [limit] in flight, preserving order. */
export async function mapLimit<T, R>(items: T[], limit: number, fn: (t: T) => Promise<R>): Promise<R[]> {
  const out = new Array<R>(items.length);
  let next = 0;
  const workers = Array.from({ length: Math.min(limit, items.length) }, async () => {
    while (next < items.length) {
      const i = next++;
      out[i] = await fn(items[i]);
    }
  });
  await Promise.all(workers);
  return out;
}

export async function fetchWithTimeout(fetchImpl: FetchLike, url: string, init: RequestInit, ms = 15_000): Promise<Response> {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), ms);
  try {
    return await fetchImpl(url, { ...init, signal: ctrl.signal });
  } finally {
    clearTimeout(timer);
  }
}

export const errorText = (e: unknown) => (e instanceof Error ? (e.name === "AbortError" ? "Gateway timed out" : e.message) : String(e));
