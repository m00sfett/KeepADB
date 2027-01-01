# Webhook: local sender contract

This page describes only what the KeepADB app code configures and sends locally. It does not
establish an external receiver's current state, a server route, a database effect, or any fields
permanently stored by a receiver. An earlier server inspection is kept as a historical, unverified
design in [issue 539](archive/issue-539-multi-transport-register-contract.md).

## Setup and enabling or disabling

Webhook synchronization is off by default. Users enter the target URL and enable synchronization
themselves in app Settings; the setup purpose “Automate” leads there (#1467). Saving a valid URL also enables
synchronization; on the webhook step opened on its own, "Done" applies a newly typed URL the same way (#888). Both values are stored in private app preferences and are not restored
through Android cloud backup or device transfer. They must be entered again after reinstalling,
unless the URL was part of a settings export (#1001, [settings backup](settings-backup.md)); an
import restores the URL but never switches synchronization on.
KeepADB sends only to the URL saved by the user. The URL must use `http` or `https`; the scheme
may be written in any case (`HTTPS://`, also in an imported file) and is stored lower-cased, while
host, path, query and percent-encoding stay unchanged (#1232). User info and fragment are removed
before the URL is stored (#377).

## Current sender path

After successfully verifying a Wifi-ADB endpoint, the app code creates a JSON POST with the
header **Content-Type: application/json; charset=utf-8**. Currently, only the **wlan-adb** method
is allowed to be transmitted. The code also creates drafts for VPN (`vpn-adb`, any VPN product;
named `tailscale-adb` before #877) events but blocks them before the HTTP call. This local allowlist documents the sender's behavior; it does not say
which methods an external server currently accepts. Removing the USB-ADB feature area (#956) took
the `usb-adb` draft out of the app; it never left the device, so the bytes the app sends did not change.

The Wi-Fi event contains:

- **contract_version**: numeric value 2
- **method**: wlan-adb
- **active**: true
- **endpoint**: verified Wifi-ADB host and port
- **source**: keepadb-app
- **observed_at**: ISO-8601 UTC timestamp added by the Wi-Fi sender when sending. It may carry
  fractional seconds: milliseconds, as three digits, or none when the milliseconds are zero (the
  output of `Instant.toString()`), so a receiver must accept both forms
- **event_id**: deterministic, truncated SHA-256-based identifier derived from method, endpoint,
  and active status

Example with placeholder values; the endpoint is shown only to illustrate the host:port form:

~~~json
{"contract_version":2,"method":"wlan-adb","active":true,"endpoint":"192.0.2.10:5555","source":"keepadb-app","observed_at":"2026-10-01T12:34:56Z","event_id":"keepadb-v2-wlan-adb-<truncated-digest>"}
~~~

### Fixed TCP port fields (#1069)

While the opt-in [fixed TCP port](fixed-port.md) is active and verified, the Wi-Fi event gains two
fields right after **endpoint**. Nothing else changes: **endpoint** stays the verified Wifi-ADB
endpoint with Android's TLS port, and **contract_version** stays 2, because the fields are
additive and a receiver that ignores unknown fields keeps working unchanged. While the fixed port
is not active, the event is byte for byte the one above.

- **fixed_endpoint**: the same host with the fixed port, the endpoint KeepADB shows as primary
- **fixed_transport**: always `tcp-unencrypted`, an explicit marker that this endpoint is classic
  ADB over plain TCP without TLS
- **event_id** then also covers the fixed endpoint, so a receiver that deduplicates by event id
  sees the change

~~~json
{"contract_version":2,"method":"wlan-adb","active":true,"endpoint":"192.0.2.10:41234","fixed_endpoint":"192.0.2.10:5555","fixed_transport":"tcp-unencrypted","source":"keepadb-app","observed_at":"2026-12-02T12:34:56Z","event_id":"keepadb-v2-wlan-adb-<truncated-digest>"}
~~~

When the fixed port becomes active or is closed, the app reports the endpoint again (after a
report that is still in flight, if there is one), even if the
Wifi-ADB port did not change. A receiver that wants to use the fixed endpoint should check
**fixed_transport** and treat the connection as unencrypted.

The sender does not include an SSID, BSSID, pairing code, or access token in this
message body. The verified endpoint may still contain a private LAN or VPN address.

Registration uses HTTP POST to the saved URL. The production code also attempts HTTP DELETE when
synchronization is disabled, a previously reported Wifi-ADB endpoint is no longer available, or a
previously used target URL has changed. It uses the last locally reported URL when known; if
synchronization is disabled without such a report, the currently saved URL may be the target.
Failed cleanup requests are queued locally and retried during later sender activity under internal
retry rules. The separate builder for an event with `active=false` is not currently called by the
production path. This repository therefore documents outgoing methods and contents, not the meaning
an external receiver assigns to a POST or DELETE.

When a report fails, a short bounded retry series follows (#866): four retries that wait 5, 15, 30 and
60 seconds after the attempt before them, fixed since #960 (earlier versions offered a timing and a count
setting). If it is given up on while the
endpoint stays the same, a later network change (#867), saving the URL again (#869), or, while the
failure lasts, one single re-attempt at most every 15 minutes on the Keep-Alive service heartbeat
(#881) reports again. The episode is persisted, so these re-attempts also resume after the app
process restarts during it (#884). Without a failure episode, a healthy webhook sends nothing
until the endpoint changes unless the opt-in **Periodic refresh** switch (#976, based on work by
`@inaciopestana`) is turned on. When Periodic refresh is enabled alongside Keep-Alive and Webhook
Sync, `AlarmManager.setAndAllowWhileIdle` re-sends the active Wifi-ADB endpoint on the chosen
schedule, joining any in-flight POST instead of duplicating requests. The app labels the choices
15 min, 30 min, 1 hour, 4 hours (the default), 12 hours and 24 hours. The hour-based choices
actually repeat one minute before the full hour (`59 min`, `3 h 59 min`, `11 h 59 min`,
`23 h 59 min`), so a refresh lands before a receiver's expiry window of the same length runs out
(#976); the labels leave that minute out (#1035).

The HTTP client does not follow redirects. An HTTP status from 200 through 299 counts locally as a
successful request. This does not prove that a receiver accepted the data semantically, stored it
permanently, or made it available to clients.

## Report now and the widgets' synchronization switch (#911, #912)

"Report now" is the button of the webhook failure notification (#893). The control widget has no
such control any more (#912): the receiver action `ACTION_WEBHOOK_REPORT_NOW` stays for the
notification only. It is a manual push into the normal flow of an enabled synchronization, and
nothing else. A tap reports the current, verified Wifi-ADB
endpoint to the saved URL at once, with the same message as any other report, whether or not the
connected network is trusted. It behaves exactly like the automatic report would: a request that is
already running is joined, a retry that is only waiting for its timer is sent at once, and a
debounced resync that is still waiting is dropped, so one tap never sends two requests. Afterwards
everything continues as usual: a failure starts or continues the retry series and the failure
episode, a success ends them, and the opt-out, a URL change and the endpoint loss withdraw the
registration as before.

**With synchronization off, "Report now" does nothing:** no request, no change of any preference,
nothing recorded. It never switches synchronization on; the Auto-sync control of the widget and the
settings form are the way to do that.
Without a valid saved URL, or without a verified Wi-Fi endpoint (Wi-Fi is up and the app holds a
discovered endpoint), nothing is sent either. The cause is returned to the caller and written to the
diagnostics as `register_report skipped reason=needs_setup`, `reason=sync_off` or
`reason=no_endpoint`, never with the URL or the endpoint. It never switches Wifi-ADB on
and never reuses an address while Wi-Fi is down.

The widgets' synchronization switch asks for a target state (on or off), never a flip, so a
repeated tap cannot undo itself. It uses the same enable and disable paths as the settings form:
switching on needs a valid saved URL (without one nothing changes and nothing is sent, and the
widget's setup action leads to the settings). The app, the notification and every widget are
refreshed afterwards.

**Switching off: what happens in which order.** The preference goes off at once; the withdrawal
does not wait for the network. The DELETE at the last reported URL is queued on the sender's single
background thread (behind any request already running or due) and sent from there; the URL is read
when the switch is tapped. Until the DELETE has succeeded, the stored report record (the last
reported URL and endpoint) still names the registration; its success clears the record and shows
the report as withdrawn, its failure keeps the record and shows the last report as failed.

- **While the process is needed:** a switch tapped on a widget keeps its broadcast open until the
  DELETE has been attempted (or the hold limit of the broadcast has passed, which is shorter than
  the system's window), so the process is not stopped with the request still queued. Switching on
  keeps it open until the work queued behind it has run, such as the report of an endpoint the
  process already knows. A freshly started process that still has to discover its endpoint is not
  awaited: the broadcast ends once the refresh is dispatched, synchronization stays on, and the
  report is sent by the next normal synchronization trigger, such as the endpoint being found or a
  network change.
- **If the process dies mid-DELETE, the hold limit passes or the request fails:** the preference is
  already off, so the registration may remain at the receiver. The stored report record still names
  it. Only a DELETE that returned a failure marks the last report as failed; after process death or
  an expired hold the stored status can still read as the earlier success. Nothing sends the DELETE
  again on its own, not at the next start of the app and not on a timer. Tapping "off" again is the
  retry: it withdraws the report record only while the record names the URL that is saved now (a
  record of a replaced or cleared URL is not retried from there), and, like every opt-out, it also
  flushes withdrawals already queued for earlier URLs whose DELETE failed (pending cleanups of
  registrations the app made itself). "Off" again also retries a destination the app may have
  registered to without a record (#923, #935): a possibly delivered report or a queued withdrawal
  that is due. With none of these, "off" while already off sends nothing; queued cleanups that are
  not due yet wait for their retry and the next register activity.
- **A report in flight when you switch off or change the URL (#923):** a POST that is already
  running when synchronization goes off, the URL changes or the endpoint is lost may still register
  at the receiver after the switch. Its answer arrives too late to update the stored report record,
  so the app queues that destination as a pending cleanup instead: it is withdrawn with the next
  register activity, which is the opt-out itself when you switch off, together with the last
  recorded registration (so changing A to B and switching off during the POST to B withdraws both).
  The destination of every POST is also written to the preferences before the request is sent; if
  the process dies with the POST in flight, the next register activity treats it the same way. A
  destination that is still the saved URL with synchronization on is not queued yet; it stays
  recorded as possibly registered until its next successful report, and any withdrawal before that
  (switching off, an endpoint loss, also when nothing else is recorded) takes it along. A failed
  withdrawal stays queued with the usual retry rules (#934: three attempts with growing pauses,
  dropped after 24 hours); when the transaction's own DELETE carried out a due entry, its failure
  counts as one of those attempts. A later endpoint loss or "off" tries it again once it is due. A POST the receiver answered with an HTTP error
  counts as not registered; one that ended with a network error (for example a lost answer) counts
  as possibly registered, because the request may have arrived.

## What the widgets and the tile show of the delivery (#910)

The home-screen widgets and the Quick Settings tile read one projection of the app's own state
(`KeepADBWidgetState`); it reads only and never sends a report, starts a discovery or polls. The
widgets are re-rendered when the state they show changes: a toggle, an endpoint change, the
Keep-Alive or webhook settings, a report being queued and its result.

The webhook part keeps these apart:

- **Configuration:** not configured (no destination), synchronization off, or on.
- **Activity:** nothing in flight, a report being sent, or a retry waiting.
- **Newest outcome, last success, last failure:** what the sender recorded. A success from before
  a later failure stays visible as history and is not the current state.
- **Current delivery:** claimed only while the last report the server accepted names exactly the
  verified endpoint that is current now and the destination that is configured now, and no later
  report failed or was withdrawn. A changed endpoint, a changed or removed destination, a later
  failure, a deregistration, or an endpoint that is lost (also after the app process restarts and
  before the endpoint is found again) ends the claim; the claim is derived from what is current,
  so a late answer to an older report cannot restore it. Without a current endpoint the delivery is
  reported as unknown rather than as a success or a failure.

This is the sender's own evidence (see above): it does not prove what the receiver stored and
does not mean that a computer is connected over ADB. With the privacy switch for widgets and the
tile on (or the stricter option of a single widget), the projection carries no address, port,
Wi-Fi name or destination; whether an endpoint is available stays visible.

## Transport and privacy

HTTPS is recommended. The project also allows HTTP for local or self-hosted destinations
configured by the user; HTTP encrypts neither the URL nor the message body. Android's network
security configuration explicitly allows this sender path, and the app displays a warning for
HTTP. Use unencrypted HTTP only on a network you trust. Remove credentials before sharing a URL or
diagnostic log.

The webhook URL is read from private app preferences. Uninstalling the app deletes this value with
the other app data. If a build changes, check the current sender code against this document and
the sender contract tests again.
