import type { GatewayResult, OutgoingSms, SmsGateway } from "./gateway";

/** Development gateway: prints instead of sending. Every message "succeeds". */
export class ConsoleGateway implements SmsGateway {
  readonly name = "console";
  private counter = 0;

  async send(messages: OutgoingSms[]): Promise<GatewayResult[]> {
    return messages.map((m) => {
      console.info(`[sms:console] to=${m.to.slice(0, 5)}*****${m.to.slice(-3)} chars=${m.body.length}\n${m.body}`);
      return { ref: m.ref, ok: true, gatewayRef: `console-${Date.now()}-${++this.counter}` };
    });
  }
}
