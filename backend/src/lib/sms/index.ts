import type { SmsGateway } from "./gateway";
import { ConsoleGateway } from "./console";
import { BulkSmsBdGateway } from "./bulksmsbd";
import { SslWirelessGateway } from "./sslwireless";

let cached: { key: string; gateway: SmsGateway } | undefined;

/** The gateway chosen by SMS_PROVIDER. Built lazily so a misconfigured provider fails per request, loudly. */
export function getGateway(): SmsGateway {
  const provider = (process.env.SMS_PROVIDER ?? "console").toLowerCase();
  if (cached?.key === provider) return cached.gateway;
  let gateway: SmsGateway;
  switch (provider) {
    case "bulksmsbd":
      gateway = new BulkSmsBdGateway({
        baseUrl: process.env.BULKSMSBD_BASE_URL ?? "https://bulksmsbd.net/api",
        apiKey: process.env.BULKSMSBD_API_KEY ?? "",
        senderId: process.env.BULKSMSBD_SENDER_ID ?? "",
      });
      break;
    case "sslwireless":
      gateway = new SslWirelessGateway({
        baseUrl: process.env.SSLWIRELESS_BASE_URL ?? "https://smsplus.sslwireless.com/api/v3",
        apiToken: process.env.SSLWIRELESS_API_TOKEN ?? "",
        sid: process.env.SSLWIRELESS_SID ?? "",
      });
      break;
    case "console":
      gateway = new ConsoleGateway();
      break;
    default:
      throw new Error(`Unknown SMS_PROVIDER "${provider}"`);
  }
  cached = { key: provider, gateway };
  return gateway;
}
