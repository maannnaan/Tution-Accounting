export default function Home() {
  return (
    <main style={{ maxWidth: 560, margin: "64px auto", padding: "0 20px", lineHeight: 1.5 }}>
      <h1>Batch Ledger API</h1>
      <p>Sync and SMS backend for the Batch Ledger Android app. Point the app at this server&apos;s address in Settings → Cloud backup &amp; SMS gateway.</p>
      <ul>
        <li><code>POST /api/sync/push</code></li>
        <li><code>GET /api/sync/pull?since=&lt;cursor&gt;</code></li>
        <li><code>POST /api/sms/send</code>, <code>POST /api/sms/bulk</code></li>
        <li><code>GET /api/health</code></li>
      </ul>
    </main>
  );
}
