> Historical draft from 2026-09-21. The then-current inspection of the external server and the
> statements on supported methods, GET views, storage and HTTP errors were not re-verified for this
> documentation version and are not a current server description. For the current app sender,
> [webhook-register.md](../webhook-register.md) applies.

---

# Contract draft: multiple verified ADB transports in the webhook/register contract (#539)

> Archived on 2026-12-02: historical record, not current instructions. Translated from the German original; see git history for the original wording.

Date: 2026-09-21. Applies to the webhook POST of the KeepADB app to
`http://<register-host>:<port>/register/<alias>` and to the read view of the existing
`GET` consumers (`phone-register`, `android-target`, direct `curl` queries).

## 1. Starting point, measured instead of assumed

The issue text of #539 suggests that the contract is still open on both sides. Inspection of the
`phone-register-server` actually running (`~/agent/bin/phone-register-server`,
`~/agent/bin/phone_register_common.py`) shows a different picture:

| Component | Present on the server side | Present on the app side (before #539) |
|---|---|---|
| `contract_version` (value 2) | yes, validated | no |
| Separate transport slots per `method` | yes (`transports`, `merge_transport`) | not applicable |
| Idempotency via `event_id` | yes (`event_status` → `new`/`duplicate`/`stale`) | no |
| Ordering protection via `observed_at` | yes | no |
| Backward-compatible projection `last_successful_reach` | yes (`project_legacy`) | not applicable |
| Write transaction under file lock | yes (`register_lock`) | not applicable |
| Accepted `method` values | `wlan-adb`, `ssh-termux`, `usb-ssh-tunnel` | only `wlan-adb` sent |

The app was thus the only consumer still sending the pre-v2 payload
`{"method":"wlan-adb","endpoint":"IP:Port"}`. The multi-transport part of the contract already
exists on the server side; only two concrete points are missing there (section 7).

**Delimitation from #416.** #416 wanted to design and implement both sides at the same time,
including USB host profiles, host-originated endpoints and SSH fields. This draft starts at a
lower level and is narrower: it describes exactly the part the app produces as a sender, accepts
the already deployed server behavior as given instead of redefining it, introduces no host-profile
or SSH fields and requires no change to the production server to take effect. The USB hybrid
variant from #416 (host reports the usable USB endpoint) remains possible, but here it is neither a
prerequisite nor silently reactivated.

## 2. Event model

A webhook POST describes **exactly one transport at exactly one point in time**, not the overall
state of the device. Multiple verified transports produce multiple POSTs. From this follows
directly the requirement from #539 that Wi-Fi, Tailscale and USB do not delete each other:
by construction, an event can only touch the slot named by its `method`.

There is no "everything else is gone now" mode. If a transport drops out, that is a separate
deactivation event with precisely this `method` (section 4).

## 3. Payload of an active transport

```json
{
  "contract_version": 2,
  "method": "wlan-adb",
  "active": true,
  "endpoint": "192.168.1.50:41234",
  "source": "keepadb-app",
  "observed_at": "2026-09-21T09:41:02.113Z",
  "event_id": "keepadb-v2-wlan-adb-3f1c0a9b2d4e6f81"
}
```

| Field | Required | Meaning |
|---|---|---|
| `contract_version` | yes | Integer `2`. The server rejects any other value; absence means a pre-v2 client. |
| `method` | yes | Transport class, see table below. Determines the slot. |
| `active` | yes | `true` = verified reachable, `false` = deactivation of this slot. |
| `endpoint` | yes for network transports | `IP:Port`, exactly the verified ADB endpoint. Omitted for USB. |
| `source` | yes | `keepadb-app` for app-originated reports; distinguishes them from host-originated ones. |
| `observed_at` | yes | ISO-8601 UTC of the last successful proof, **not** of the send time. |
| `event_id` | yes | Idempotency key, see section 5. |

Transport classes:

| `method` | Transport | Endpoint | Source of verification |
|---|---|---|---|
| `wlan-adb` | Wi-Fi/LAN | `IP:Port` | reachability-checked cache endpoint of the app |
| `tailscale-adb` | Tailscale/VPN | `IP:Port` (CGNAT address `100.64.0.0/10`) | own socket ADB proof |
| `usb-adb` | USB | none | system broadcast `connected` + `configured` + `adb` |

> Addendum #877 (1.10.10): `tailscale-adb` is now called `vpn-adb` and applies product-neutrally to
> any VPN address, not only `100.64.0.0/10`. The app no longer detects or names a VPN product.

Wi-Fi and Tailscale remain **separate slots**, even if they currently share the same ADB port.
They are reachable via different paths and expire independently of each other; a shared slot would
restore exactly the overwriting that #539 is meant to eliminate.

Deliberately **not** in the contract:

- No `primary` field. The server derives the primary choice from the slots (section 6); two
  sources of truth for the same statement would be a source of errors with no counter-value.
- No tokens, keys or hard-coded endpoints. The target remains the user-entered, app-bound webhook
  URL from the SharedPreferences (`AGENTS.md`, section
  "Webhook-Konfiguration" (webhook configuration)). The privacy decision from issue #64 remains
  untouched.
- No host-profile, SSH or fingerprint fields from the app. A fingerprint reference is only
  reliable where it was actually verified, i.e. on the host; the app would only claim it.
  The server continues to accept `verified_fingerprint` and `adb_server_port` from host-originated
  reports and merges them into the same slot.

## 4. Deactivation

```json
{"contract_version": 2, "method": "wlan-adb", "active": false,
 "source": "keepadb-app", "observed_at": "...", "event_id": "..."}
```

The `method` is **mandatorily explicit** here. The server rejects a deactivation without its own
`method`, because otherwise the slot would be inherited from the legacy projection and the same
request would hit a different transport depending on the register history. The historical form
`{"endpoint": ""}` of a pre-v2 client keeps its old, alias-wide behavior; a v2 client must not send
it.

## 5. Idempotency, ordering and stale/TTL behavior

- **`event_id` is derived exclusively from the reported state**
  (`method` + `endpoint` + `active`, as a SHA-256 prefix), not from the time of day. An
  unchanged repetition carries the same key, the server answers `duplicate` and leaves the stored
  slot untouched. Every real state change produces a different key and is applied. Repetitions,
  retries after a network error and concurrently arriving reports of the same state are thus
  without consequence.
- **`observed_at` decides the ordering.** If an event arrives with an older `observed_at` than the
  stored slot, the server answers `409` with `status: "stale"` and discards it. A late-delivered
  old report therefore cannot roll back a newer endpoint.
- **TTL is a read view, not a storage state.** The server does not expire entries, but evaluates
  them on read against `ttl_seconds` (default 86400). A slot beyond the TTL is reported as not
  currently reachable, but remains readable for diagnosis. The app never extends a TTL by merely
  resending the same state — this is the deliberately accepted flip side of the state-based
  `event_id`: a transport that does not change for a long time ages out in the read view instead of
  claiming a reachability that was last checked a day ago. Anyone who needs a refresh reports a
  newly verified state.
- **Only verified things are reported.** A candidate, a bare interface address or an active VPN
  without ADB proof produces no event. In particular, it also produces no deactivation event:
  "nothing verified" is no statement about another slot.

## 6. Primary/compatibility projection for existing `GET` readers

`GET /register/<alias>` continues to deliver `last_successful_reach` as a flat view with
`endpoint`, `ip`, `port`, `method`, `active` and status. The server builds it from the slots:

1. Among all slots with a usable endpoint (active, `endpoint` set, status `available`),
   the most recently updated one wins.
2. If there is no usable one, the most recently updated active slot wins, whose `endpoint` is then
   cleared in the projection — the projection claims no reachability it cannot prove; the slot
   keeps its endpoint for diagnosis.
3. If there is no active one at all, the most recently updated slot overall wins.

A pre-v2 reader thus sees the same structure as before and does not break. A reader that wants to
distinguish multiple transports additionally reads `transports.<method>`.

This projection is deliberately time-based and not prioritized by transport class: the app does not
know the reader's topology. A host on the same Wi-Fi and a host that reaches the device only via
Tailscale would have opposite "correct" orders. The UI-side prioritization from #538 (Wi-Fi/LAN
before Tailscale before USB) is a display decision on the device and is deliberately not carried
over to the register contract.

## 7. Open server side

The app cannot establish two points unilaterally; they are the subject of a separate follow-up
issue, because they require a deployment on the production `phone-register-server`:

1. **`VALID_METHODS` does not know `tailscale-adb` and `usb-adb`.** Both methods are currently
   rejected with HTTP 400.
2. **An active USB event without `endpoint` is rejected.** The merge logic
   (`merge_transport`) already handles the state `awaiting-endpoint`; only the input
   validation unconditionally demands an endpoint for `active: true`.

Until then, the app builds all events completely but only sends the methods from
`KeepADBRegisterPayload.SERVER_SUPPORTED_METHODS` and holds the others back, logged,
instead of producing foreseeable HTTP 400 responses from the running registration. After the server
deployment, exactly this constant is to be extended.

The production caller is already in place: `KeepADBRegisterClient.performUpdateTransaction` reports
after the Wi-Fi POST via `reportAdditionalVerifiedTransports` every further currently verified
transport, from the same trigger, to the same user-entered webhook URL and under the same
`register_webhook_enabled` opt-in. As long as only `wlan-adb` is supported, no additional request
results from this; extending the constant is the only switch needed.
`KeepADBRegisterMultiTransportWiringTest` proves both sides of this.

## 8. Migration and rollback

**Migration, app side (this package).** The Wi-Fi POST is switched from the pre-v2 form to the v2
form. `method` and `endpoint` stay in the same place with the same meaning; everything else is
additive. There is no intermediate state in which a field is missing or renamed, and no data
migration: the register data is not rewritten, only carried forward through the same
`merge_transport` path as before.

**Mixed-version operation.** The server serves both forms in parallel permanently. An older
KeepADB installation (pre-v2 payload without `contract_version`) and a new one side by side are
unproblematic, because both write the same `wlan-adb` slot and the server supplies the missing
fields itself (`observed_at` ← receive time, `event_id` ← generated UUID). Other
device aliases are separate anyway.

**Rollback.** Simply reverting the app commit suffices and is safe at any time:

- The pre-v2 payload continues to be accepted by the server (path `contract_version is None`).
- No register field was removed, renamed or rewritten that a rolled-back client could no longer
  read.
- No state lives in the app that would need a back-migration: the webhook configuration remains
  unchanged in the same SharedPreferences keys.
- The only visible effect of a rollback: repetitions of the same state are no longer idempotent
  (each produces a new event on the server) and late-delivered old reports are no longer
  recognized as `stale`. Both are the state before this package, not data loss.

A rollback of the server side is not required here, because this package does not touch the
server.

## 9. Evidence

Contract adaptation tests in
`app/src/test/java/de/hohnepeople/keepadb/KeepADBRegisterPayloadTest.java`:

- one separate event with its own `method` per verified transport, without endpoint mixing and
  without implicitly deleting a peer slot;
- only a single verified transport → exactly one event, no placeholder for the others;
- empty input → no event (in particular no deactivation event);
- a network transport without a confirmed host/port is not published as reachable;
- repetition of an unchanged state repeats the `event_id` (idempotency) and every change of
  `method`, `endpoint` or `active` changes it (counter-check: a real change must not be swallowed
  as a duplicate);
- required fields of contract v2 as well as unchanged position of `method`/`endpoint`;
- deactivation names its slot explicitly and carries no endpoint.

The existing `KeepADBRegisterClientTest` checks the payload actually sent on the Wi-Fi path
against the same contract commitment.

Both protection directions were proven by mutation testing: a time-dependent `event_id` and a
removed endpoint guard make the corresponding tests fail.

Not part of this package: a run against the production server or against
`~/agent/data/phone_reachability_register.json`. That would be an operational intervention with its
own approval; the server behavior statements above are evidenced from the source code of the
running service, not from a test run against it.
