# Batch Ledger: setup, permissions and background reliability

This guide covers:

1. Building and installing the Android app.
2. Deploying the backend (sync plus guardian SMS).
3. What each Android permission is for, and how onboarding asks for it.
4. Keeping SMS auto-verification working in the background on Android 13–15+, including OEM battery killers.
5. Google Play policy for SMS permissions.
6. Testing the SMS pipeline.
7. Troubleshooting.

---

## 1. Android app

**Requirements:** JDK 17, Android SDK 35. Android Studio Ladybug or newer works; so does the command line.

```bash
cd android
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # parser, ref matcher, FIFO, accrual, ledger tests
./gradlew lintDebug
```

**Release builds:**

- Add a `signingConfigs` block, or sign in Android Studio.
- Run `./gradlew assembleRelease` (R8 is enabled; the rules are in `app/proguard-rules.pro`).
- Set the default server address in `app/build.gradle.kts` (`DEFAULT_API_BASE_URL`), or let each centre type it in **Settings → Cloud backup & SMS gateway**.

The app works fully offline with no backend. The backend adds two things:

- backup and multi-phone sync;
- guardian SMS (payment confirmations and due reminders). Without a backend those messages stay in the outbox, and WhatsApp sharing works directly.

---

## 2. Backend (Next.js + MongoDB)

**Requirements:** Node 20+, and a MongoDB database (Atlas free tier is enough for a centre). MongoDB transactions are not used.

```bash
cd backend
cp .env.example .env      # then fill it in
npm install
npm run dev               # http://localhost:3000
npm test                  # unit tests + MongoDB integration tests (downloads a temporary mongod)
npm run build && npm start
```

### Environment

| Variable | Meaning |
|---|---|
| `MONGODB_URI` | Connection string. |
| `API_KEYS` | `tenantId:key` pairs, comma separated, one per coaching centre. Keys must be at least 24 characters. Generate one with `node -e "console.log(require('crypto').randomBytes(32).toString('base64url'))"`. Every document is scoped to the tenant its key maps to. |
| `SMS_PROVIDER` | `console` (prints, for testing), `bulksmsbd` or `sslwireless`. |
| `BULKSMSBD_*` | API key and approved sender ID from your BulkSMSBD panel. |
| `SSLWIRELESS_*` | API token and SID from SSL Wireless SMS Plus. |

> **Verify the gateway APIs before going live.** The request and response formats in `src/lib/sms/bulksmsbd.ts` and `src/lib/sms/sslwireless.ts` follow the providers' published v3/HTTP APIs as of writing. Providers change parameter names and error codes. Check them against the API document in your own account panel, then send one test SMS to your own phone with `SMS_PROVIDER` set to that provider.

### Deploying

- **Any Node host works:** Vercel, Railway, Render, a VPS behind Nginx, and so on.
- **HTTPS is required.** The app refuses `http://` server addresses and Android blocks cleartext traffic.
- **For local testing from a phone,** expose `npm run dev` through an HTTPS tunnel (for example `cloudflared tunnel --url http://localhost:3000`) and paste the tunnel URL into Settings.

### API

All endpoints except `/api/health` require `Authorization: Bearer <key>`. The app also sends `X-Device-Id`.

| Endpoint | Purpose |
|---|---|
| `POST /api/sync/push` | Upload changed rows. Returns `accepted` (id plus the client's `updatedAt`) and `conflicts`. Replays are safe. |
| `GET /api/sync/pull?since=<cursor>&limit=500` | Changes after the cursor, oldest first. Repeat with `nextCursor` while `hasMore` is true. |
| `POST /api/sms/send` | Payment confirmations and instructions. Idempotent per message `id`. |
| `POST /api/sms/bulk` | Due reminders (same guarantees, grouped by `campaignId`). |
| `GET /api/health` | Database liveness. |

### Conflict rules

These are enforced on the server and mirrored in the app.

- **Last write wins** on the client's `updatedAt`, per row.
- **A void always wins.** Once any phone voids a payment it stays voided, even if a later edit arrives from another phone.
- **One credit per TrxID per centre.**
  - If two phones book the same bKash/Nagad TrxID, the second push gets a `conflict` that includes the kept booking's id.
  - The phone voids its own copy and re-pushes it.
  - The server stores that voided copy as `TRXID#DUP-…`.
- **Batch codes and student ref codes are unique per centre.** A clash comes back as a conflict, and Settings shows it after a sync.
- **Pull never skips a row.** Every write takes the next number from a per-centre counter, which is the cursor. Rows newer than 5 seconds are held back (`SYNC_SETTLE_MS`), so a slow write can never slip behind a cursor that has already been handed out.
- **SMS idempotency.**
  - Each outbox message id is claimed in `sms_log` before the gateway is called, so a retry after a timeout never texts a guardian twice.
  - On SSL Wireless, the id is also sent as `csms_id`, which the gateway itself de-duplicates.

---

## 3. Permissions

| Permission | Why | Asked when |
|---|---|---|
| `RECEIVE_SMS`, `READ_SMS` | Read bKash/Nagad payment SMS. The receiver ignores every sender except the exact official IDs `bKash` and `NAGAD`. `READ_SMS` is used to re-scan the inbox for payments missed while the app was stopped. | Onboarding step 3, or the SMS Inbox banner |
| `POST_NOTIFICATIONS` (13+) | "৳1,500 received", and "payment needs review" alerts. | Onboarding step 3 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Shows the system "Let app always run in background?" dialog. See section 5 for Play policy. | Onboarding step 3 |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` | Expedited SMS processing runs as a short foreground service on Android ≤ 11. On 12+ it is an expedited job with no notification. | Never asked (normal permissions) |
| `BLUETOOTH_CONNECT` (12+) | Print receipts on a paired 58/80 mm thermal printer. | Settings → Thermal printer |
| `INTERNET`, `ACCESS_NETWORK_STATE`, `VIBRATE` | Sync, SMS gateway, haptics. | Never asked |

**Onboarding.** The final onboarding step and **Settings → Reliability** show the same live checklist, rechecked every time the user returns from a system screen:

- SMS access
- notifications
- battery exemption
- autostart, only on brands that have an autostart screen

Each item shows a green tick or a **Fix** button that opens the exact system screen. Skipping is allowed. Without SMS access, mobile-money payments are entered by hand or pasted into the SMS Inbox. Pasted payments are always reviewed, never auto-credited.

**"Restricted setting" on sideloaded installs.**

- On Android 13+, an app installed from a file manager or browser can be blocked from SMS access with a "Restricted setting" dialog (Android 15 extended this to more permissions).
- The checklist detects a denied request and tells the user what to do: **App info → ⋮ (top-right) → Allow restricted settings**, then allow SMS.
- This does not happen for Play Store installs.

---

## 4. Background reliability on Android 13–15+

**How a payment flows:**

1. An SMS arrives and `SMS_RECEIVED` is delivered. This broadcast wakes the app even in Doze.
2. The receiver filters by sender and enqueues one **expedited** WorkManager job. It does no parsing in `onReceive`.
3. The job runs, normally within seconds:
   - it parses the SMS;
   - de-duplicates by TrxID and message hash;
   - matches the ref code;
   - books the payment FIFO;
   - queues the guardian confirmation.
4. The outbox job sends the confirmation once there is network. It retries with backoff, up to 5 automatic attempts.

**What can still break it, and the safety nets:**

| Threat | Effect | Safety net |
|---|---|---|
| App put in the *restricted* standby bucket, or battery set to "Restricted" | Jobs are heavily delayed | Battery exemption in onboarding |
| User swipes the app away on an aggressive OEM skin. This is a **force-stop** on many Xiaomi, Oppo, Vivo and Tecno phones. | Android delivers *no* broadcasts to a force-stopped app until it is opened again | On every app start, and every 6 hours via `MaintenanceWorker`, the inbox for the last 3 days is rescanned. Already-booked TrxIDs are skipped. **Settings → SMS inbox** can scan 7 or 60 days by hand. |
| Phone rebooted on an OEM that blocks autostart | Same as force-stop | Autostart item in the checklist |
| No internet | Confirmations wait | Outbox retries; Dashboard shows "failed confirmations" with Retry |
| SMS found by a scan days later | Confirmation would be confusing | Confirmations are only sent for SMS received within 48 hours; older ones book silently |

### Phone settings for teachers (share this section)

Do these once, right after installing.

**All phones**
1. Settings → Apps → Batch Ledger → Battery → **Unrestricted** (or "Don't optimise").
2. Do not use "Clear all" in Recents if your phone closes apps aggressively. Lock the app in Recents instead (long-press its card → lock icon).

**Xiaomi / Redmi / POCO (MIUI, HyperOS)**
1. Security app → **Autostart** → turn ON for Batch Ledger.
2. Settings → Apps → Batch Ledger → Battery saver → **No restrictions**.
3. Lock the app in Recents.

**Samsung (One UI)**
1. Settings → Battery → Background usage limits → **Never sleeping apps** → add Batch Ledger.
2. Settings → Apps → Batch Ledger → Battery → **Unrestricted**.

**Oppo / Realme / OnePlus (ColorOS, realme UI, OxygenOS 12+)**
1. Settings → Apps → Batch Ledger → Battery usage → allow **Background activity** and **Auto launch**.
2. Lock the app in Recents.

**Vivo / iQOO (Funtouch, OriginOS)**
1. i Manager → App manager → **Autostart manager** → allow Batch Ledger.
2. Settings → Battery → Background power consumption → allow **High background usage**.

**Tecno / Infinix / itel (HiOS, XOS)**
1. Phone Master → App management → **Auto-start** → allow Batch Ledger.
2. Settings → Battery → App launch → Batch Ledger → **Manage manually**, all switches ON.

**Huawei / Honor (EMUI, MagicOS)**
1. Settings → Battery → App launch → Batch Ledger → **Manage manually**, all three switches ON.

Menu names move between OS versions. https://dontkillmyapp.com has current, per-model steps.

---

## 5. Google Play policy

**SMS permissions.** `READ_SMS` and `RECEIVE_SMS` are restricted on Google Play.

- Apps that are not the default SMS app must qualify for a listed exception and file a **Permissions Declaration Form** in Play Console.
- The relevant exception is **"SMS-based money management"**: apps that track and manage money using financial SMS.
- What to submit:
  - the core-function description ("automatically records tuition fee payments received by bKash/Nagad SMS");
  - a video of the flow;
  - a privacy policy that says SMS are read only from the official bKash and NAGAD senders, and that only payment records leave the device.
- Approval is Google's decision.
- If you are refused, distribute outside Play: direct APK, or managed Google Play for your own centres. Alternatively, ship a build without the SMS permissions, where payments are pasted or entered by hand. The rest of the app does not depend on SMS access.

**Battery exemption.** `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` is also reviewed. Payment processing that must not be delayed is a reasonable justification, but if Play objects:

- Remove the permission from the manifest.
- `Reliability.requestIgnoreBatteryOptimizations()` already falls back to the battery-optimisation settings list, which needs no permission.

**Foreground services.** Targeting SDK 34+, you must declare the `dataSync` foreground service type in Play Console (App content → Foreground service permissions). It is only used on Android ≤ 11 for expedited work.

---

## 6. Testing the SMS pipeline

- **Unit tests.** `./gradlew testDebugUnitTest` runs 21 parser tests covering real bKash and Nagad message variations:
  - compact and upper-case formats, "Ref" written with the student's name, lakh-grouped amounts, line breaks inside a field;
  - agent cash-in and merchant payments;
  - cashback, which is rejected as not a fee;
  - outgoing "Send Money", which is ignored.

  The ref-matcher tests cover typed refs like `m10-4`, `M1004` and `m-10/4`. FIFO allocation, accrual and the month matrix have their own tests.
- **Debug simulator.** In a **debug** build, **Settings → Developer: simulate payment SMS** pushes a realistic bKash or Nagad message through the real worker pipeline as if it came from the official sender.
  - Set the Ref to one of your students and watch it auto-verify.
  - Use a typo'd ref to see it land in the Unmatched queue.
  - Each sample gets a fresh TrxID.
  - The card is not shown in release builds, and the call is a no-op there.
- **Emulator `adb emu sms send`.** Emulators can only send from numeric senders. The receiver deliberately ignores those (anyone can send an SMS that *looks* like bKash from a phone number), so use the simulator instead.
- **Real device.** Send a small real bKash "Send Money" to the centre's number with a student's ref code as the Reference.
- **Guardian SMS.** With `SMS_PROVIDER=console`, confirmations are printed in the backend log instead of being sent. Use test phone numbers on test students: the simulator really does queue a confirmation to the student's guardian number.

---

## 7. Troubleshooting

| Symptom | Check |
|---|---|
| Payments arrive but are not booked automatically | Settings → Reliability: every item green? Were the SMS from `bKash` / `NAGAD`, not a phone number? If the app was force-stopped, opening it rescans the last 3 days. |
| Payment is in "Needs review" | The Reference was missing, mistyped, or matched two students. Tap a suggested student to assign it; Undo is available for 12 seconds. |
| Confirmation shows FAILED | Open the payment → **Resend**. Persistent failures: server address and key in Settings, gateway balance, sender ID approval. |
| "Server rejected the API key" | The key in Settings must match an `API_KEYS` entry on the server exactly. |
| Sync shows a conflict | Two phones created the same batch code or ref code offline. Rename one and sync again. |
| Thermal printer prints nothing | Pair it in Android Bluetooth settings first (PIN 0000 or 1234), then choose it in Settings → Thermal printer and use **Test print**. |
