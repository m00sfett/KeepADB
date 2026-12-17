# Automation interface

Since 1.16.0, automation apps such as **Tasker**, **MacroDroid** and **Automate** can control
KeepADB and read its status. Typical uses include turning Wifi-ADB on when plugging into power at
home, toggling Keep-Alive from a profile, or forwarding the current address and port to a computer or
Home Assistant.

The interface is **off by default**. Enable it under **Settings → Automation → Allow automation
apps**. KeepADB then creates an **access token**, which you can show, copy or replace there.

The security model is described in [SECURITY.md](../SECURITY.md#automation-interface).

## Quick start: choose your method

There are two ways to talk to KeepADB:

1. **Plugin (recommended for Tasker, MacroDroid and Automate):** Pick an action or condition in a
   configuration screen. KeepADB inserts the token automatically — no manual action names or extras
   needed.
2. **Broadcast intents:** Send explicit Android broadcasts directly. Useful for custom apps,
   scripts, `adb` testing, or automation tools without Locale/Tasker plugin support.

| App / tool | Plugin action | Plugin condition | Broadcast intent |
|---|:-:|:-:|:-:|
| **Tasker** | Yes | Yes | Yes |
| **Automate** | Yes | Yes | Yes |
| **MacroDroid** | Yes | No *(app limitation)* | Yes |
| **`adb` / custom apps** | – | – | Yes |

**Open KeepADB once after installing it or after "Force stop".** Android does not deliver
broadcasts or plugin triggers to an app in the "stopped" state until it has been opened once. A
normal reboot does not cause this; only a fresh install or "Force stop" in Android's app info does.

---

## Plugin (Tasker, MacroDroid, Automate)

Instead of typing action names and copying the token, add KeepADB as a **plugin action** (in
Tasker: *Add action → Plugin → KeepADB action*; MacroDroid and Automate list Locale/Tasker plugins
as well).

The KeepADB configuration screen offers one request per action: Wifi-ADB on, off or toggle,
Keep-Alive on or off, or status only. KeepADB inserts the current access token into the saved
action automatically.

- **The interface must be on.** While **Settings → Automation** is off, the configuration screen
  links to Settings, and any saved action does nothing (`%kadb_result` = `disabled`).
- **Same rules as broadcasts.** The plugin uses the same checks as broadcast intents: token
  validation, network protection, flood damping and the rejected-request counter are shared.
- **The token is stored inside the automation app.** On, toggle and status actions save the token
  in the action's configuration, so it becomes part of that app's backups, exports and shared
  tasks/projects. Share tasks only without the KeepADB action, or generate a **New token** in
  Settings afterwards. The two "off" actions need no token and do not store one.
- **Replacing the token** invalidates saved on, toggle and status actions (`rejected_token`). Open
  each saved KeepADB action once and save it again so KeepADB inserts the new token.
- **Caller check on save.** The configuration screen shows which app will receive the settings.
  For any app other than Tasker, MacroDroid, Automate or Locale it asks for confirmation before
  saving; opened without a calling app it saves nothing.

### Plugin result variables

After the action runs, the automation host sets these local variables:

| Variable | Value |
|---|---|
| `%kadb_result` | `ok`, `rejected_token`, `rejected_network`, `failed_permission`, `failed`, `disabled` (interface off) or `invalid_config` |
| `%kadb_state` | Wifi-ADB `on` or `off` (not set while the interface is off) |
| `%kadb_keep_alive` | Keep-Alive `on` or `off` (not set while the interface is off) |
| `%kadb_ip`, `%kadb_port` | Only for an action with a valid token, while Wifi-ADB is on and KeepADB knows the endpoint (always the TLS Wifi-ADB endpoint, not the optional fixed TCP port) |

Any result other than `ok` marks the action as failed and puts the result string into `%errmsg`.
Enable Tasker's *Continue Task After Error* if you want to handle errors in your task.

> **Timeout note:** When saving an action, KeepADB requests a 15-second timeout from the host and
> answers immediately (using the host's completion intent when supported, otherwise the ordered
> broadcast result). If a Tasker action has its timeout set to *None*, Tasker sends an unordered
> broadcast and does not populate the variables — set a timeout above *None* or re-save the action.
>
> A request with a wrong token, or without the token that its action needs, gets no completion
> intent (#1205), and neither does a request that ends as `disabled` (interface off) or
> `invalid_config`: Tasker still ends the action at once through the ordered broadcast result,
> while MacroDroid waits for its timeout. The "off" actions and the status need no token and are answered
> through the completion intent as usual.

### Plugin condition (Tasker, Automate)

KeepADB also provides a **plugin condition** for profiles (Tasker: *Add state → Plugin → KeepADB
state*; Automate: *Plug-in decision?*):

| Condition | True while |
|---|---|
| Wifi-ADB is on | Wifi-ADB is switched on |
| Wifi-ADB is on and its address is known | Wifi-ADB is on and KeepADB knows the address and port |

- **Token & variables:** Checking the condition itself needs no token (like `STATUS`), but KeepADB
  still saves the token with the condition so it can return `%kadb_ip` and `%kadb_port` (the same
  backup/sharing warning applies). After generating a new token, the condition keeps working but
  stops returning the address and port — and each query counts as a rejected request — until you
  open and save it again.
- **While the interface is off**, the condition reports *unknown* and Tasker keeps its last state.
- **Instant updates:** Whenever Wifi-ADB changes or the endpoint appears/disappears, KeepADB sends
  a Locale `REQUEST_QUERY` broadcast so profiles react right away instead of polling. It carries no
  data and is sent only while the interface is on. On Android 11+, KeepADB declares Tasker,
  MacroDroid, Automate and Locale in `<queries>` so it can reach them without querying other apps.
- A query only reads state (never switches anything), and repeated queries write at most one
  diagnostic journal line every 10 seconds.
- **MacroDroid** does not support Locale/Tasker plugin conditions — only plugin actions.

The address and port returned to the plugin follow the same rule as broadcasts: only with a valid
token. The masking switches under **Settings → Privacy** only hide the endpoint on KeepADB's own
screens, notifications and widgets; they do not mask values returned to your configured automation
app.

---

## Broadcast intents

Use this interface if you are calling KeepADB from a script, custom app, or an automation tool
without plugin support.

### Actions and rules

| Action (`de.hohnepeople.keepadb.action.…`) | Token | What it does |
|---|---|---|
| `WIFI_ADB_ON` | required | Switches Wifi-ADB on, only on a network allowed by your Protection settings |
| `WIFI_ADB_OFF` | – | Switches Wifi-ADB off |
| `WIFI_ADB_TOGGLE` | required | Switches on when off, off when on |
| `KEEP_ALIVE_ON` | required | Turns the Keep-Alive setting on (Wifi-ADB itself is left to Keep-Alive) |
| `KEEP_ALIVE_OFF` | – | Turns the Keep-Alive setting off |
| `STATUS` | optional | Replies with current state; with a valid token also includes `ip` and `port` |

- **Interface off:** Every request is ignored with no reply.
- **Network protection still applies:** Wifi-ADB is switched on only while Wi-Fi is connected and
  your settings under **Protection** allow an automatic enable on the current network; otherwise
  the request fails with `rejected_network`. With the default settings, untrusted, blocked, open
  and sign-in Wi-Fi networks are refused. The rules match Keep-Alive, including its exceptions: a
  running **Force mode** allows every network, open/sign-in Wi-Fi is refused only while **Turn off
  on open Wi-Fi** is on, and the legacy "All Wi-Fi networks" setting allows every non-blocked
  network. An automation request never exempts a network the way a manual tap does.
- **Locked screen:** Works while the phone is locked; the token is the authorization.
- **Counts as your own decision:** Like a manual tap, an automation "off" stays off and Keep-Alive
  does not switch Wifi-ADB back on. Any on or off request ends a running timer, and an "off" also
  ends Force mode.
- **Rejected requests:** A missing or wrong token (where required) is rejected and counted.
  **Settings → Automation** displays the count and timestamp of the last rejection. Generating a
  new token resets the counter.
- **Flood damping:** Requests without a valid token write at most one diagnostic journal line per
  kind every 10 seconds (the next line notes how many were skipped), and the rejection count is
  saved at most once every 10 seconds. An "off" request without a token that finds the same state
  as one that changed nothing in the last 10 seconds gets that request's result without switching
  or refreshing again (#1211); a changed state, a request with a valid token or any "on" request
  ends this shortcut.

### Sending a request

Send an **explicit broadcast** to package `de.hohnepeople.keepadb` (debug builds:
`de.hohnepeople.keepadb.debug`) with one of the actions above.

| Extra | Type | Meaning |
|---|---|---|
| `token` | String | The access token from **Settings → Automation** |
| `reply_package` | String, optional | Package name that should receive the reply, e.g. `net.dinglisch.android.taskerm` |
| `request_id` | String, optional | Up to 128 characters, echoed unchanged in the reply to match it to your request; never logged |

### Receiving a reply

When `reply_package` is set (and the interface is on), KeepADB sends an explicit broadcast to that
package only:

Action: `de.hohnepeople.keepadb.action.RESULT`

| Extra | Type | Meaning |
|---|---|---|
| `request` | String | Request action without prefix, e.g. `WIFI_ADB_ON` |
| `request_id` | String | The `request_id` from the request, if provided |
| `result` | String | `ok`, `rejected_token`, `rejected_network`, `failed_permission` (missing `WRITE_SECURE_SETTINGS`), `failed` |
| `wifi_adb` | boolean | Whether Wifi-ADB is on after the request |
| `keep_alive` | boolean | Whether Keep-Alive is on |
| `ip`, `port` | String, int | Only with a valid token, while Wifi-ADB is on and KeepADB knows the endpoint (always the TLS Wifi-ADB endpoint, not the optional fixed TCP port) |

New extras may be added in future versions; existing names and values stay backwards-compatible.

`ok` means the request was **accepted**, not that Wifi-ADB has already changed. A `WIFI_ADB_ON`
right after an off waits up to 100 ms before the write, so its reply can say `ok` with
`wifi_adb=false`. In that time a newer switch, such as a `WIFI_ADB_OFF` or a tap on the tile,
cancels it, and a Wi-Fi change, a network that does not allow Wifi-ADB or turning the interface off
stops it, without a second reply. `wifi_adb` is always the state when the reply was sent. If your
task depends on the outcome, send `STATUS` a moment later and read `wifi_adb` there.

> **Security note:** A reply is **information, not authorization**. Any app can send a request
> naming your automation app as `reply_package`, causing unsolicited `RESULT` broadcasts. Never
> trigger a sensitive action from a reply alone — include a `request_id` and act only on replies
> matching yours.

---

## Broadcast examples

Replace `TOKEN` with the access token from **Settings → Automation**.

*(Note: broadcast replies expose extras directly — e.g. `%result`, `%wifi_adb`, `%keep_alive`,
`%ip`, `%port` in Tasker — without the `kadb_` prefix used by the plugin.)*

### Tasker

- **Switch Wifi-ADB on:** *Task → System → Send Intent*
  - Action: `de.hohnepeople.keepadb.action.WIFI_ADB_ON`
  - Extra: `token:TOKEN`
  - Package: `de.hohnepeople.keepadb`
  - Target: *Broadcast Receiver*
- **Read the status (with endpoint):** Same setup with action
  `de.hohnepeople.keepadb.action.STATUS`, extra `token:TOKEN`, and a second extra
  `reply_package:net.dinglisch.android.taskerm`. Receive the reply via the profile event
  *System → Intent Received* with action `de.hohnepeople.keepadb.action.RESULT` (local variables:
  `%request`, `%request_id`, `%result`, `%wifi_adb`, `%keep_alive`, `%ip`, `%port`).

### MacroDroid

Action *Connectivity → Send Intent*: target *Broadcast*, action
`de.hohnepeople.keepadb.action.WIFI_ADB_ON`, package `de.hohnepeople.keepadb`, extra `token` =
`TOKEN`. For a reply, add extra `reply_package` = `com.arlosoft.macrodroid` and use the trigger
*Intent Received* with action `de.hohnepeople.keepadb.action.RESULT`.

### Automate

Block *Broadcast send*: package `de.hohnepeople.keepadb`, action
`de.hohnepeople.keepadb.action.WIFI_ADB_ON`, extras `{"token": "TOKEN"}`. For a reply, add
`"reply_package": "com.llamalab.automate"` and wait with *Broadcast receive* for action
`de.hohnepeople.keepadb.action.RESULT`; its output variable *Dictionary with broadcast extras*
holds the reply. Start the receiving flow before sending the request — a reply sent before
*Broadcast receive* is listening is not buffered.

### `adb` (for testing)

```bash
adb shell am broadcast \
  -a de.hohnepeople.keepadb.action.STATUS \
  -p de.hohnepeople.keepadb \
  --es token TOKEN
```

`am broadcast` does not print reply extras. Check the diagnostic journal (**Settings → Diagnostics
& Maintenance → Export diagnostics**) to see how KeepADB handled the request (`automation ...
accepted/rejected/ignored`; the token itself is never logged by KeepADB).

> **Warning:** Android's `adbd` writes every `adb shell` command line to `logcat`, including your
> token. Only test with the token on a device you control, and tap **New token** in Settings
> afterwards.

---

## Current limitations

- **No timer action yet:** Starting Wifi-ADB with a timed duration ("on for N minutes") is not
  exposed via automation yet.
- **MacroDroid plugin conditions:** MacroDroid supports Locale/Tasker plugins only as actions, not
  as conditions.
- **Broadcast delivery:** Whether an automation app receives `RESULT` broadcasts sent to its
  package depends on the app; the Automate flow above has been verified on-device, while the
  Tasker and MacroDroid broadcast examples follow their documented intent APIs (the plugin itself
  is verified on Tasker, MacroDroid and Automate).
