# Batch Ledger

Offline-first fee accounting for coaching centres and private tutors in Bangladesh.

- **Payments.** It books bKash and Nagad payments straight from the payment SMS, by matching the student's ref code (e.g. `M10-04`). It then texts the guardian a confirmation.
- **Dues.** It shows who owes what, month by month.
- **Running it day to day.** It handles cash collection in two taps, expenses, and P&L, and exports to PDF, Excel and CSV.

```
android/   Kotlin · Jetpack Compose (Material 3) · MVVM + clean layers · Room · WorkManager · Hilt · Retrofit
backend/   Next.js App Router · MongoDB/Mongoose · BulkSMSBD / SSL Wireless gateways
docs/      SETUP_AND_RELIABILITY.md: deployment, permissions, battery/OEM guide, Play policy, testing
```

## Where each part of the spec lives

**1. Data layer**

| Piece | Where |
|---|---|
| Room entities, converters, relations | `android/app/src/main/java/com/batchledger/app/data/local/{entity,relation}`, `Converters.kt` |
| DAOs (balances and dues computed in SQL) | `data/local/dao` |
| MongoDB schemas | `backend/src/models`: Batch, Student, MonthlyFeeRecord, Transaction, Expense, SmsLog, Counter |

**2. SMS engine**

| Piece | Where |
|---|---|
| Receiver | `sms/SmsBroadcastReceiver.kt` |
| Inbox re-scan | `sms/SmsInboxScanner.kt` |
| Parser | `domain/sms/MobileMoneyParser.kt` |
| Ref and fuzzy matching | `domain/sms/RefCodeMatcher.kt`, `SmartMatcher.kt` |
| FIFO engine | `domain/engine/FeeAllocator.kt` |
| Pipeline | `data/repository/SmsRepository.kt` |
| Tests | `android/app/src/test` |

**3. Backend API**

| Piece | Where |
|---|---|
| Sync push (idempotent) and pull (cursor) | `backend/src/app/api/sync/{push,pull}` |
| Conflict rules | `src/lib/merge.ts`, `src/lib/sync.ts` |
| SMS dispatch | `src/app/api/sms/{send,bulk}`, `src/lib/sms/*` |

**4. UI**

| Piece | Where |
|---|---|
| Theme | `ui/theme/{Color,Type,Theme}.kt` |
| Components | `ui/components/Components.kt` |
| Screens | `ui/{dashboard,batches,collect,student,sms,expenses,reports,dues,settings,onboarding}` |

**5. Platform**

| Piece | Where |
|---|---|
| Manifest | `android/app/src/main/AndroidManifest.xml` |
| Onboarding and reliability checklist | `ui/onboarding`, `ui/settings/ReliabilityChecklist.kt` |
| OEM handling | `system/Reliability.kt` |
| Guide | `docs/SETUP_AND_RELIABILITY.md` |

## Design decisions

**Money and allocation**

- **Money is integer poisha** (`Long`) end to end. "Tk" in SMS keeps messages in GSM-7, so one SMS part holds 160 characters instead of 70. "৳" in the UI. Lakh grouping (`1,00,000`) is done by hand because the JVM's formatter cannot do it.
- **FIFO allocation is derived, not stored.**
  - A student's balance is Σ charges − Σ live payments.
  - Which months a payment "covers" is recomputed by `FeeAllocator`, oldest charge first.
  - So voiding a payment, waiving a month or editing a fee can never leave stale allocation rows behind.
  - Each payment keeps a human-readable snapshot (`allocationSummary`) for its receipt.
- **Charges have deterministic ids** (`fee:<studentId>:<yyyy-MM>:M`). Accrual is idempotent and two phones accruing the same month converge on the same row.

**SMS pipeline**

- **Trust boundary.**
  - Only SMS whose sender is exactly `bKash` or `NAGAD` (case-insensitive) are processed automatically. The receiver is guarded by `BROADCAST_SMS`.
  - Pasted text is parsed but always sent to review, never auto-credited.
  - A ref that fits two students is quarantined rather than guessed.
- **Idempotency.**
  - Unique indexes on TrxID and message hash locally, and on (centre, TrxID) on the server.
  - Outbox ids double as SMS idempotency keys on the server, and as `csms_id` on SSL Wireless.
  - Retries never double-credit or double-text.

**Sync**

- **No foreign keys in SQLite.** Sync delivers rows in any order. Integrity is kept by the repositories, and deletes are soft.
- **Merge rules.**
  - Last write wins on the client timestamp.
  - A void always wins.
  - The server is the authority on TrxID ownership.
  - Pull pages by a per-centre change counter, with a short settle window so a cursor never skips a slow write.

**Libraries**

- **No Apache POI.** POI adds about 10 MB and needs StAX shims on Android. A ~150-line XLSX writer (`export/XlsxWriter.kt`) produces real spreadsheets with bold headers, money formats and a frozen first row.
- **PDF** uses the platform `PdfDocument`. **Thermal printing** is plain ESC/POS over Bluetooth SPP.

## Build and test

```bash
# Android: JDK 17, Android SDK 35
cd android
./gradlew testDebugUnitTest assembleDebug lintDebug

# Backend: Node 20+
cd backend
npm install
npm test            # unit + MongoDB integration (mongodb-memory-server)
npm run typecheck
npm run build
```

State at hand-off:

| Check | Result |
|---|---|
| Android unit tests | 56 / 56 passing: parser 21, ref matcher 7, smart matcher 5, FIFO 7, accrual 7, ledger/matrix 4, core 5 |
| `assembleDebug` | Succeeds |
| `assembleRelease` (R8) | Succeeds; 2.5 MB unsigned APK |
| `lintDebug` | 0 errors; warnings are dependency-update notices |
| Backend tests | 37 / 37 passing: merge rules, auth, gateway parsing, wire contract, SMS idempotency, and the sync engine against a real MongoDB |
| Backend `tsc` and `next build` | Clean |

## Before going live

1. **SMS gateway APIs.** Check BulkSMSBD and SSL Wireless request and response formats against the API docs in your account. Then send one real test SMS to yourself.
2. **Google Play.** SMS permissions need the "SMS-based money management" declaration. Details are in the guide, section 5.
3. **App basics.** Set a release signing config, a privacy policy URL, and the default server URL in `app/build.gradle.kts`.
4. **No on-device tests yet.** The Compose screens and the Room/WorkManager wiring are compiled and linted, but have not been exercised on a device or by instrumented tests. Do a manual pass of the flows below on a real phone, then add instrumented tests for them:
   - onboarding;
   - collecting a payment;
   - SMS auto-verification, using the debug simulator;
   - assigning from the review queue;
   - the expense flow;
   - exports.
