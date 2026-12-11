# Batch Ledger backend

Sync and guardian-SMS API for the Batch Ledger Android app (Next.js App Router + MongoDB).

```bash
cp .env.example .env   # MONGODB_URI, API_KEYS, SMS_PROVIDER, gateway credentials
npm install
npm run dev
npm test               # unit + MongoDB integration tests
```

Endpoints, conflict rules, gateway setup and deployment notes are in
[`../docs/SETUP_AND_RELIABILITY.md`](../docs/SETUP_AND_RELIABILITY.md#2-backend-nextjs--mongodb).
