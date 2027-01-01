# Invictus hiring platform

## Run the local tour

From the repo root in PowerShell with Java 25, Node 24 and npm installed, build once. The second command starts or reuses the optional local model described below.

```powershell
.\mvnw.cmd --batch-mode --no-transfer-progress verify
. .\scripts\Start-Interview.ps1
npm --prefix frontend run preview:explore
```

Open the printed URL. Use two separate browser profiles for the participant and host. The preview prints a temporary shared password. Everything in the preview database disappears when you stop it with Ctrl+C. The local AI server is independent. The preview always sends payments and enterprise events to loopback simulators. It uses the configured AI endpoint, so use the local launcher for private testing.

| Start here | What to try |
| --- | --- |
| Learn & practice → AI interviews | Choose a role. Answer three written questions. Review coaching or delete the session. |
| Backend engineer | Solve **Peak queue** to apply. Switch to Host studio, shortlist the applicant and invite them to interview. Reopen the application as the participant to start a shareable interview. |
| Product design intern | Read the monitoring disclosure, consent and complete the timed assessment. After applying, inspect the report and save a review note as the host. |
| Design for low bandwidth | Reserve a ₹499 seat. Return without paying to resume or release the hold. Simulate payment, then cancel the booking and check the refund in My activity. |
| Host studio → Integrations | As admin, check the ATS and Slack delivery statuses. Refresh after a few seconds to see the latest responses. |

To keep real records, run `java -jar target/invictus-1.0.0.jar` after [setting up the administrator](../README.md#quick-start). That instance uses the normal H2 store. It never imports the sample accounts or enables simulated checkout. Supply settings from [.env.example](../.env.example) as environment variables to the Java process. Keep secrets outside version control. Restart after changing settings.

## Interview model

The Windows launcher uses a local [Qwen2.5 1.5B Instruct GGUF](https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF) and [llama.cpp server](https://github.com/ggml-org/llama.cpp/tree/master/tools/server). Installation files are ignored by Git and excluded from the application JAR. For a fresh Windows x64 installation, create `.invictus-local/interview-model/` under the repo root.

1. Save [Q4_K_M weights](https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf) as `qwen.gguf`. The tested SHA-256 is `6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e`.
2. Download the [b13880 Windows Vulkan archive](https://github.com/ggml-org/llama.cpp/releases/download/b13880/llama-b13880-bin-win-vulkan-x64.zip). The tested SHA-256 is `7cdfd16bd222b31295d97ef27154d55a0604b097fa6231e773dd00152900b95a`. Use `Get-FileHash` to verify both files. Extract the executable and companion libraries together into `bin/` under the model folder.
3. Dot-source the launcher in the same shell that starts the app. It creates a private local key, selects the RTX 4050 when available and binds the server to loopback port 18740. To shut it down, match the PID in `server.pid` with the path of the running `llama-server.exe` in Task Manager before stopping it.

Alternatively set `INVICTUS_AI_URL` to an HTTPS Chat Completions endpoint with JSON Schema output, `INVICTUS_AI_MODEL` to the served model name and `INVICTUS_AI_KEY` to its bearer credential. Loopback HTTP is accepted for local development. A missing URL disables interview creation. A failed inference leaves the question open.

The current role, question and answer go to the configured model. The app stores the interview and feedback in H2. A participant may keep up to 20 sessions. Only a completed interview started from an active invitation can be shared with the hiring team. Sharing includes questions and answers. Feedback remains private. Participants can revoke access or delete the session. A person who saw the transcript earlier may have saved a copy. All hiring decisions remain manual.

## Code lab and screening

Code lab runs JavaScript `solve(input)` against integer arrays. Run examples or a custom case without saving, or submit to run five additional private cases. Each challenge retains the latest submission until a passing one exists. Later failed attempts preserve that pass. A listing can require a pass, a practice badge and a timed round together.

The packaged worker requires Node 24 on PATH or `INVICTUS_NODE` pointing to its executable. Maven builds the worker and embeds its license. Each request starts a separate Node process with a restricted environment. User source runs inside [QuickJS WebAssembly](https://github.com/justjake/quickjs-emscripten) with a fresh context for each case. The limits are 8 MiB of guest memory, 256 KiB of stack, a 180 ms execution budget per case and a five-second worker timeout. There are two runner slots. Before opening public execution to untrusted traffic, isolate the service with OS-level resource limits and network restrictions and load-test it.

Browser proctoring is optional when creating a timed round. The server requires explicit consent before a monitored attempt. During that attempt the browser reports hidden-page events, paste events and 15-second heartbeats. The server counts gaps longer than 45 seconds between signals. It stores counters and timestamps, with no webcam, audio, screen recording or clipboard content. The report appears for the authorised hiring team after submission and application. These signals can be missed or affected by accessibility tools and network conditions. They never change the score. Agree on retention and accommodation procedures before a real assessment.

## Payments

Configure a [Stripe Checkout](https://docs.stripe.com/api/checkout/sessions/create) account that supports INR card payments. Start with a test key in `INVICTUS_STRIPE_KEY` and set `INVICTUS_STRIPE_ORIGIN` to the exact application origin, such as `http://127.0.0.1:8080` for a local test or an HTTPS origin in production. Use the same origin for login and checkout. Keep test and live databases separate. With no key, new workshops and mentorships are free.

Hosts can charge ₹50–50,000 in whole rupees per seat. A paid listing needs at least 33 minutes of intake. Checkout holds last 32 minutes, so new paid registrations stop 32 minutes before the listing deadline. Fees go to the configured Stripe account. Organiser settlements, taxes and dispute management are outside this implementation.

1. Invictus holds capacity and creates a hosted checkout with the server's fee and a unique order reference. The app does not handle card details.
2. On return, manual refresh or periodic reconciliation, the server [retrieves the session](https://docs.stripe.com/api/checkout/sessions/retrieve) and checks the ID, reference, currency, amount, payment mode and status. URL parameters cannot confirm payment. A verified payment unlocks the meeting link. Expiry releases the seat.
3. A participant or host cancellation before the start queues a [full refund](https://docs.stripe.com/api/refunds/create) using a stable idempotency key. Check **My activity** or the host ledger for the state. Investigate **Refund review** or unusually long pending states in the provider dashboard using the receipt reference and the corresponding stored session and intent IDs.

Reconciliation uses polling. Keep the Java process and persistent database available. An outage may extend a seat hold until Stripe confirms its state. Before accepting money, verify an entire payment, cancellation and refund in your Stripe test account.

## Enterprise connections

Admins can inspect recent events and delivery outcomes under **Host studio → Integrations**. A **Sent** status in the preview confirms delivery to a local simulator.

| Destination | Settings | Behaviour |
| --- | --- | --- |
| Applicant tracking system (ATS) or middleware | `INVICTUS_ATS_URL`, `INVICTUS_ATS_SECRET` | POST of a signed JSON event. Use an independent random signing secret of at least 32 characters. |
| [Slack incoming webhook](https://docs.slack.dev/messaging/sending-messages-using-incoming-webhooks/) | `INVICTUS_SLACK_URL` | POST of a short status update to the configured channel. Treat the full URL as a secret. |
| Event feed | `INVICTUS_FEED_TOKEN` | Send an independent random token of at least 32 characters in the `Authorization: Bearer …` header of `GET /explore/api/events?after=0`. Supply the last processed ID as the next cursor. Each page has at most 100 events. |

The feed covers the entire installation. Restrict credentials to approved services. This is a one-way event interface. Configure a receiver or mapping layer for your particular ATS. The following example uses fictional IDs.

```json
{"id":42,"occurredAt":1798800000000,"listing":3,"application":12,"kind":"response.created","stage":"Applied"}
```

For ATS delivery, verify `X-Invictus-Signature` against `v1=` followed by the lowercase hex HMAC-SHA256 of the raw UTF-8 timestamp, a period and the exact request body bytes. Use the configured secret and the Unix seconds in `X-Invictus-Timestamp`. Reject stale requests. Compare signatures in constant time and deduplicate on the signed event's `id`. `X-Invictus-Event` carries that same ID. The body uses milliseconds for `occurredAt` and may contain a null application ID. The [preview receiver](../frontend/scripts/fixture.mjs) illustrates the payload.

Changes and delivery records commit in the same database transaction. Each configured channel has its own delivery status. Return a 2xx response on success. Requests can be delivered more than once and retries can arrive out of order. The server uses exponential backoff for up to six attempts. Admins can retry failed deliveries. Use the cursor feed to recover older events. Names, contact details, code, answers, proctoring notes and checkout links stay out of these payloads.

## Verification

Run `npm --prefix frontend run test:ui` after packaging. Repeat with `$env:UI_BROWSER='webkit'` for WebKit. [The platform scenarios](../frontend/tests/platform.test.mjs) run a temporary Java app and local receivers. By default a deterministic test responder handles interviews. To exercise the actual local model, dot-source the model launcher, set `$env:INVICTUS_TEST_LOCAL_COACH='yes'` and repeat. The model test accepts only a loopback URL. The tests never need external provider credentials.
