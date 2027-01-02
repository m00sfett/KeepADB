# Changelog

All notable changes to **KeepADB** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## How to read this changelog

`CHANGELOG.md` is the technical maintainer history: issue references and implementation details
remain useful here when they explain behavior, risk, or traceability. User-facing release notes
are kept separately in `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`; those
entries lead with the user benefit and omit implementation-only details. `Added`, `Changed`,
`Deprecated`, `Removed`, `Fixed`, and `Security` are the primary categories. `Documentation`,
`Testing`, and retrospective notes are intentional secondary categories when they explain the
project history rather than a product change.

## Release status

`1.18.0` (versionCode 356) is the stable release that follows `1.17.6`. Its publication tag is `v1.18.0`. `v1.18.0-beta.1` (353) and `v1.18.0-beta.2` (354) were GitHub prereleases only. The release candidate with versionCode 355 was never tagged or published. The minor step was approved on 2026-12-24: new user-visible features (Reset App takes back the system permission, an opt-in kept pairing key and ten more languages) alongside the internal refactoring.

`1.17.6` (versionCode 352) is the stable security and reliability patch for `1.17.5`. Its publication tag is `v1.17.6`.

`1.17.5` (versionCode 351) is the stable security and reliability patch for `1.17.3`. It combines the unreleased `1.17.4` candidate below, which was never published on its own, with the `1.17.5` changes. Its publication tag is `v1.17.5`.

`1.17.3` (versionCode 349) is the stable security patch for `1.17.2`. Its publication tag is `v1.17.3`.

`1.17.2` (versionCode 348) is the stable patch for `1.17.1`. Its publication tag is `v1.17.2`.

`1.17.1` (versionCode 347) is the stable patch for `1.17.0`. Its publication tag is `v1.17.1`.

`1.17.0` (versionCode 346, tag `v1.17.0`) is the stable release that follows `1.16.0`. It combines the unreleased `1.16.1` through `1.16.33` candidates below, one section each; of these, `v1.16.25-beta.1`, `v1.16.26-beta.2`, `v1.16.28-beta.3`, and `v1.16.31-beta.4` were published as GitHub prereleases, followed by release candidates `v1.17.0-rc.1` (2026-12-10, `versionCode 343`), `v1.17.0-rc.2` (2026-12-12, `versionCode 344`), and `v1.17.0-rc.3` (2026-12-12, `versionCode 345`).

`1.16.0` (versionCode 309, tag `v1.16.0`) is the stable release that follows `1.14.1`. It ships the code of `v1.15.27-beta.2` unchanged and combines the unreleased `1.14.2` through `1.14.3` and `1.15.0` through `1.15.27` candidates below, one section each; of these, only `v1.15.15-beta.1` and `v1.15.27-beta.2` were published, as GitHub prereleases. The minor step from `1.14.1` was approved on 2026-11-29: new user-visible features (Wifi-ADB timer, automation interface with Tasker/Locale plugin, settings backup) and a changed protection default (turn off on open Wi-Fi for new installations).
`1.14.1` (versionCode 277, tag `v1.14.1`) is the stable release that follows `1.11.0`. It combines the unreleased `1.11.1` through `1.11.9`, `1.12.0` through `1.12.8`, `1.13.0` and `1.14.0` candidates below, one section each; none of them was published on its own. `1.11.0` is the stable release that follows `v1.8.38` (tag `v1.11.0`, GitHub release 2026-11-02). `1.11.0` combines the unreleased `1.9.1` through `1.9.52` and `1.10.0` through `1.10.18` candidates below, one section each (`1.9.1` was never published on its own); of these, only `v1.10.5-beta.1` and `v1.10.15-beta.2` were published, as GitHub prereleases. `v1.4.5` was the
latest public release before `v1.8.38` was published. Sections from `1.4.6` through `1.7.3`
record development snapshots; their dates describe implementation history, not publication proof.
A version is released only when a corresponding tag or public release exists. `1.4.1` and `1.4.2`
are retrospective issue-version records and were never published as separate releases.

## [Unreleased] - 1.19.0 development

### Added

- Settings → Privacy uses fictional examples to show which details are visible in the app, in notifications, on the lock screen and in widgets and the Quick Settings tile (#1497).
- KeepADB appears in the Android TV launcher. The remote can move focus through Home, setup and Settings, and Back returns from a Settings topic to the list. TV setup puts keeping the device available and automation first. Profile tiles, widget and lock screen options, and command copying are hidden on TV (#1451).
- On wide screens, Settings shows the topic list beside the open page. Each side scrolls independently. Home and the first setup page also use two columns when the text fits. Larger text brings back one column and full-width Home shortcuts (#1468, #1452).
- Help & feedback offers searchable troubleshooting examples for self-pairing, revoking access and closing a fixed port. Each can open an optional problem report with its context; diagnostics remain opt-in (#1360).
- Pairing, reset and fixed-port failure states offer a contextual problem report without sending anything automatically (#1360).

- The idea dialog and the problem report under Settings → Help & feedback offer “Write an email” next to the website and sharing. It opens a filled draft to `feedback@roteson.de` in the user's email app and sends nothing itself. Diagnostics stay opt-in and redacted. Without an email app, a message names the address and the text stays (#1359).
- Settings → Automation now shows step-by-step setup guides for Tasker, MacroDroid and Automate, linking to App access without enabling it and explaining that network protection still applies (#1470).
- Choose Light, Dark or Same as Android under Settings → Display. New installations follow
  Android. Existing installations stay dark until you choose another theme. Widgets keep
  their own colors (#1464).
- Home uses a polite screen reader announcement for new warnings. When another issue joins
  an existing warning, the announcement names the new reason (#1464).
- Home names what switched Wifi-ADB off when it was not the user: the timer, an automation or the network protection. The cause is stored for display only, a manual off replaces it and the next “on” drops it; a current Keep-Alive block always takes the line instead (#1446).
- The setup assistant asks what KeepADB is for: only switching Wifi-ADB on, controlling the device from a computer, developing apps, keeping it reachable, an app on the device, or automation. Each purpose asks only its own questions and for the missing permissions it needs; a skipped one is named with its consequence. A preview lists every change, lets each one be left out and says whether Wifi-ADB starts now. Trusting the current Wi-Fi is always an explicit choice. Opened again later, it shows only the differences and keeps everything else (#1467).
- Leaving the setup keeps the answers; Home offers to continue or discard them, also after a restart in the middle of the first setup, and neither starts Wifi-ADB. Once the user confirms that the first computer is paired, Home offers the shortcuts that fit the purpose, one time (#1467).
- The setup checks the network protection again at the moment it switches Wifi-ADB on, and keeps Wifi-ADB off if the user had switched it off and no start was part of the changes. Its preview names the resulting shortcuts and says when applying would switch a running Wifi-ADB off; the last page shows whether Wifi-ADB is on, off or still switching, apart from settings that could not be changed (#1467).
- Home shortcuts “App instructions” and “Automation” (#1467).
- Up to three shortcuts on Home, chosen and ordered by the user (#1465).
- Home warns while the unencrypted fixed port is open and while the current network is unknown or blocked. These rows follow the live state and cannot be hidden (#1466).

### Changed

- Home, Settings and the first setup screen adapt to the available width and text size. On large text, setup actions scroll with the page (#1468, #1452).

- Light and dark themes use neutral surfaces with subtle shading and smaller corners. On Home, a fine upper highlight and soft shadow separate the main controls, webhook and shortcuts from the background. The session state and address sit in a recessed area. The primary address now follows the order of the copied connection command.
- Below Keep-Alive, Home shows a webhook switch and the last report status even when sync is off. Tap the text for details. Hide the setup prompt until needed or restore it in Webhook settings. A configured webhook always appears.
- Home starts with warnings and the current Wifi-ADB session: state, address, network and Keep-Alive, then the optional webhook row and shortcuts. PC pairing and diagnostics only appear below the shortcuts when they have no tile. Force mode and a start blocked by the network have their own state. The webhook details are in Settings only. A tap on a hidden address shows it and copies nothing; the next tap copies (#1443).
- Home warnings are compact rows. Their explanation and “Hide” open from an info button, one at a time (#1466).
- Sharing an idea under Settings → Help & feedback now opens a lightweight single-field dialog without a Markdown template or device details, separate from the guided problem report (#1358).
- Reset App resets only KeepADB's settings by default. Returning the system permission, the battery optimization exemption and switching Wifi-ADB off are separate choices, and the dialog names what stays, including computer pairings. Ticking a permission while Wifi-ADB is off also ticks switching it off again. A notification link to the open settings page closes dialogs covering its target (#1469).
- The gear on Home opens Settings directly instead of a menu. Wi-Fi networks, the setup assistant and the language are reached from there (#1444).
- The Quick Settings tile and the widgets say “Ready” instead of “Connected” and “No address” instead of “Disconnected”. KeepADB knows the phone's own ADB address there, not whether a computer is connected (#1445).
- Settings open with an overview in three groups: connection and protection, automation and integrations, app and help. Each topic shows its current value and has its own page. The timer shortcut's length is under Timer, muted warnings, backup and the reset under Diagnostics & Maintenance, the key kept for a reset under Connection, Force mode under Keep-Alive, and the problem report and ideas under Help & feedback (#1441).
- Search in Settings, at the top of the overview: it finds a function by its name, its purpose or a common word such as "night mode", in the language of the app. A result names its topic and what has to be on or off first, and leads there without changing anything (#1442).
- Back in Settings returns to the row or search result that was used, with the search and the scroll position; the first Back on the overview ends a search. A notification tapped while Settings is open now opens its page there, and Back returns to the page before (#1444).

- The setup assistant no longer walks through Keep-Alive, protection, permissions, Wi-Fi and webhook in a fixed order. Each of these pages still opens on its own from Settings, warnings and notifications. The webhook is set up in Settings (#1467).

### Fixed

- The configured Home webhook status reserves space for changing outcomes, so the controls below do not jump when its report changes (#1443).
- Returning from a settings topic or the warnings list by touch no longer leaves a keyboard outline on the previous control. Keyboard and TV users can still see where navigation resumes.
- On Android TV, Back from the protection level returns through the Wi-Fi list to the original search results. Focused Wi-Fi groups keep their text and icons legible in both themes (#1492, #1493).
- Settings search opens the shutdown rules for open and untrusted Wi-Fi without asking users to enable permanent Keep-Alive (#1494).
- The language picker keeps its filter, text selection, scroll position and keyboard focus when the screen rotates or the window changes size (#1495).
- The webhook row replaces the shortcut. Its previous selection stays saved until three other actions occupy the slots. Choosing a server during setup still leads to the webhook settings so users can enter the URL (#1496).
- On Android 17, Wifi-ADB stays off when the phone moves to an untrusted, blocked, unidentified or open (with its rule on) Wi-Fi while a recovery pulse is running, also in the moment of a handover in which Android has not reported the new Wi-Fi yet. Before, the pulse switched it back on there; the network protection turned it off again only afterwards, or not at all with “Turn off on untrusted Wi-Fi” off. Keep-Alive switches it on again on a trusted network (#1458).
- An “on” without a timer that Android accepts but that leaves Wifi-ADB off no longer ends a running timer. An “on” that takes effect late still does (#1457).
- The widget refresh job no longer removes the waiting notification while a timer's switch-on of Wifi-ADB is still pending (#1461).
- The overview widget says “turned off manually” only when KeepADB knows that the user did it, no longer after the timer, an automation or an off of unknown origin (#1446).
- The widgets no longer show an address, or call the current endpoint reported, while Wifi-ADB is off (#1445).
- After pairing the fixed TCP port key, report a skipped activation and link to the port status.
  Distinguish an unreadable Wi-Fi identity from an untrusted or open network. Returning to Settings
  never retries activation automatically (#1370).
- Dismiss the pairing result on tap and clear a skipped activation message when the fixed port
  is successfully activated later, without removing a new pairing prompt (#1379).
- Shorten the profile message when KeepADB cannot identify the Wi-Fi network and name the
  button to retry fixed-port activation (#1380).
- Suggest checking Wi-Fi sign-in and network rules when the fixed-port check cannot give a more
  specific explanation. Use a separate compact message on the profile tile (#1381).
- Prevent a freeze when a background restart of Wifi-ADB met a redraw of the open home screen: each
  waited for the other's lock. Screens now redraw after the endpoint callback instead of inside it
  (#1456).
- The notification permission text in all 29 languages no longer promises an alert when the connection drops. KeepADB sees the Wifi-ADB state, not whether a computer is connected (#1459).
- On TV, Back from Wi-Fi networks opened through Protection search returns to the focused search result. The glossary and each network group's Show more or Show less control keep remote focus when toggled (#1451).
- On TV, Back from either direct Wi-Fi networks entry in Protection returns to the focused Settings list. After editing a saved network, remote focus returns to its updated control or a remaining control (#1451).

## [1.18.0] - 2026-12-30

### Added

- Add Bengali, Urdu (RTL), and Persian (RTL) app localizations and store metadata (#1302).
- Add Romanian, Swedish, Greek, and Finnish app localizations and store metadata (#1302).
- Add Malay, Filipino, and Croatian app localizations and store metadata (#1302).
- Let “Reset App” take back the system permission and the battery exemption over Wifi-ADB before it deletes the app data, with a choice of what to take back and whether Wifi-ADB is switched off afterwards. On failure or cancel nothing is deleted. Without a usable key, including after a grant over WebUSB or `adb`, it offers to pair once, to delete only the app data, or to cancel (#1268).
- Add an unticked option to the on-device grant that keeps the pairing key in the Android Keystore for a later reset. While it is stored, KeepADB shows a “less secure” warning and a delete button under Settings → Computer pairings, and points out Android's 7-day expiry and the option to keep all pairings without a time limit (#1268).

### Changed

- Offer the full setup assistant below “Setup missing” on Home instead of a second “Instructions” button; the warning card keeps the direct way to the permission step (#1345).
- Surface the USB/Wifi-ADB revoke commands and the WebUSB pointer (`keepadb.roteson.de/setup`) in the “Reset App” dialog when no pairing key is available, after a failed kept-key or in-dialog pairing reset, and after a cancelled active reset run while the dialog remains open (#1308).
- Improve the language picker for 29+ locales with a pinned System default entry, instant search (endonym, localized name, English name, and language tag), deterministic alphabetical sorting by endonym, and two-line rows (#1310).
- Keep both trusted network ID counters and their shared allocation limit with the network store (#1246).
- Group permission deep-link targets with onboarding step IDs and let the shared location request own its request code (#1246).
- Keep the Wifi-ADB setting key and observer URI lookup together in the Android settings adapter (#1246).
- Isolate address masking and webhook URL redaction in the privacy package (#1246).
- Share widget text formatting and keep legacy overview sizing in the renderer (#1246).
- Share Keep-Alive waiting reasons between the home status and timer without coupling their controllers (#1246).
- Route webhook log formatting directly through the URL redactor (#1246).
- Centralize webhook timeouts and reuse the request deadline for the report-now broadcast (#1246).
- Separate custom access point name handling from network trust decisions (#1246).
- Share network labels and privacy scope between list rows and dialogs (#1246).
- Isolate Android discovery adapters behind the endpoint discovery interfaces (#1246).
- Share the review target focus sequence between the Settings and Protection pages (#1246).
- Restore the previous toggle intent in one place when a guard, a settled timer or a refused write stops a switch (#1246).

### Fixed

- When Home sees an external permission grant on connected Wi-Fi, explain that Keep-Alive is waiting and offer a manual switch-on without changing Wifi-ADB automatically (#1351).
- On Android 11 and 12, keep looking for the pairing window while Android is busy, explain how to retry and check later ADB connection ports if the first is stale. Discard refused pairing ports even if Android omits the loss event, keep retries independent and avoid a new search after Android rejects a saved reset key (#1352).
- Greet people who open the setup assistant themselves with a neutral title and say that current values are kept, instead of announcing an update (#1347).
- Refresh the Home warning and both switches after an external system permission grant or revocation while Home stays visible (#1342).
- Keep the radio circle of the chosen setup card filled after a rotation or a language change (#1337).
- Keep the title of the Home warning readable after returning from the instructions, instead of breaking it into many short lines (#1339).
- Mirror the layout right after switching to or from a right-to-left language in the app below Android 13, not only after a restart (#1328).
- Close the fixed port’s pairing instructions once the pairing has succeeded (#1327).
- Log a permission that Android refuses to take back during “Reset App”, and still try the remaining ones; the data is cleared as before (#1325).
- Raise the contrast of the debug build warning in Settings above 4.5:1; release builds do not show it (#1338).
- Keep expanded Settings sections open, with focus and scroll position, when the device is rotated or unfolded. A new visit still starts collapsed (#1336).
- Let the setup assistant’s buttons scroll with the page when a large font meets little height, such as a small phone in landscape at 200 %, so the text is no longer squeezed into a strip (#1335).
- Stop the Wi-Fi networks list and the setup assistant from calling Keep-Alive “paused” while it is switched off and the network cannot be read. They name only the reason and keep the fitting action, follow Keep-Alive when automation switches it while the page is open, and suggest “Allow all the time” only where it applies; the network policy is unchanged (#1333).
- Stop the setup summary from reporting “Setup complete” and an available Keep-Alive while the system permission is missing. It names the blocker, points to the Permissions row, counts optional permissions separately, marks a stored Keep-Alive “On” as blocked, and updates when the assistant regains the focus or a grant on the phone ends (#1331).
- Let the explanations of the optional grant checkboxes, including the full ADB access warning for a kept pairing key, follow the Android font size (#1332).
- Switch Wifi-ADB back off before deleting app data when Reset App turned it on for a kept-key reset (#1326).
- Show the port beside the symbol of the controls widget's main control when a wide widget is too low to stack them, instead of cutting both in half (#1315, thanks @bjspi).
- Set locale text direction on prose TextViews (and keep explicit LTR on commands, URLs, tokens, BSSIDs, and raw endpoint previews) so RTL strings starting with ASCII terms stay right-aligned (#1307).
- Close an open fixed TCP port before “Reset App” deletes the app data. If that fails, nothing is deleted, and the dialog names the port and the restart that closes it and leaves the decision to the user (#1293).
- Keep all buttons of the “Reset App?” dialog visible on small screens with larger text (#1301).
- Name the Android user in every permission command, on the device and in the commands shown for a computer, so KeepADB in a work profile or as a secondary user receives its own grant instead of user 0 (#1292).
- Name the paired-device entry “KeepADB-reset” when a pairing meant to keep its key fails after Android registered it (#1298).
- Leave no reset record behind when the user changes Wifi-ADB between the tap on “Reset” and its start, so a later process start cannot undo that choice (#1296).
- Do not show the setup assistant's “done” message when KeepADB puts Wifi-ADB back after an interrupted reset (#1297).
- Keep a reset's “off” when its switch-on is delayed right after another toggle (#1299).
- Honor a cancel that arrives while a reset waits to switch Wifi-ADB off, show no pairing instructions for a fixed port that was switched off meanwhile, and keep the reset dialog open if Android refuses the deletion after a cancel (#1294).
- Document how to revoke `WRITE_SECURE_SETTINGS` from a computer with explicit user-ID and package checks after an app-data-only reset, and align the reset and security documentation with the kept reset key (#1268).
- Show the access point capacity message instead of asking users to unlock their device when a pending or previously blocked access point cannot be stored (#1284).
- Report an access point grant that could not be stored (no free allowlist ID) as failed instead of allowed, keep its prompt, history and repeat marker, never attempt an enable for it, and name the actual cause in the toast. A trust action now dismisses the trust prompt only when it asks about that access point (#1280).
- Blocking an access point or Wi-Fi name dismisses the trust prompt only when the block covers the network it asks about (#1281).

### Testing

- Track XML inputs to the variant label test so Gradle reruns it after release-only resource edits (#1343).
- Normalize CRLF line endings from `aapt2` output (and look up `aapt2.exe`) in `KeepADBResourceContractTest` so resource contract tests pass on Windows (#1319, reported by @bjspi).
- Make `KeepADBOverviewWidgetTest` and `KeepADBWidgetApi30Test` deterministic by confirming reachability through the coordinator probe seam and running verification inline instead of racing a real socket probe (#1320, reported by @bjspi).
- Use dynamically allocated unused loopback ports in FixedPortEngineTest activation failure tests so verification does not collide with a local Android emulator on port 5555 (#1309).
- Track the Java files of all subpackages as inputs of the contract tests (#1299).
- Gradle now tracks the documentation, store listings, locales and raw source files read by contract tests. Fastlane checks use the configured version code to select the current release notes (#1290).
- Fix four flaky unit test races (#1323): a message left over from an earlier test no longer runs while Robolectric sets up the next one, the start-up reconcile ends before a test takes over the self-pairing cleanup, and two ADB client tests no longer depend on when a socket closes. Failed unit tests now print their full stack trace.

### Security

- Pin CI actions and separate unsigned builds, approved signing and verified draft publication (#1329).
- Verify the signed GitHub APK against the expected signing certificate, full version name and version code before upload. Require a higher code than all other release tags, including betas and release candidates (#1322).

### Documentation

- Invite users to GitHub Discussions near the top of the README and link the automation guide there.
- Link GitHub Discussions from the README, issue chooser, and device/OEM docs, including community threads for [device/OEM reports](https://github.com/m00sfett/KeepADB/discussions/1371), [hardware verification](https://github.com/m00sfett/KeepADB/discussions/1372), [translations](https://github.com/m00sfett/KeepADB/discussions/1373), and the [1.18.x automation poll](https://github.com/m00sfett/KeepADB/discussions/1374) (#1368).
- Clarify when a copied ADB endpoint carries the sensitive clipboard flag and how Android handles the preview (#1344).

## [1.17.6] - 2026-12-20

### Added
- Home's "Restart Wifi-ADB" now shows a short hint when its "on" is skipped because the Wi-Fi
  network could not be confirmed (another access point, Wi-Fi lost, unknown access point on an
  untrusted network, or the pause ran too long), instead of leaving Wifi-ADB off silently. The
  hint names no network and only appears for the restart the user just tapped, not for one
  resumed after a process death; the guards from #1254 are unchanged (#1263).

### Changed
- The release workflow now checks the signed APK it publishes, before upload, with the new
  `bin/check-variant-labels --release <apk>` mode: package `de.hohnepeople.keepadb`, the plain
  `KeepADB` label without `DBG`, and no debuggable flag. Before, only `bin/verify` ran the check,
  on a separate CI build (#1214).
- The release workflow and `KeepADBFastlaneChangelogContractTest` now check the Fastlane release
  note for the current `versionCode` in every locale under `fastlane/metadata/android/`, not only
  `en-US`: it must exist, must not be empty and must stay within F-Droid's 500-character limit
  (#1260).
- Settings import now accepts a webhook URL whose scheme is not lower-case, such as a hand-edited
  `HTTPS://`, and stores it with a lower-case scheme. `WebhookUrlCodec.isValid` matches `http://` and
  `https://` case-insensitively (RFC 3986 section 3.1); host, path, query and percent-encoding stay
  unchanged, and other schemes, hostless URLs and control characters are still rejected. Settings
  and the setup assistant already normalized the scheme before validating (#1232).
- The issue-report draft copy now uses the shared `KeepADBClipboard.markSensitive` marker instead of
  setting `ClipDescription.EXTRA_IS_SENSITIVE` itself. Content, toast and failure handling are
  unchanged; a test checks the marker on Android 11 as well (#1234).
- The pending webhook cleanup comparison key no longer double-brackets an IPv6 host
  (`[[::1]]`): `URI.getHost()` already returns the brackets. Comparison results do not change;
  tests cover implicit and explicit default ports, paths and queries (#1231).

### Fixed
- The fixed TCP port now checks every Wi-Fi connection when Android 12 or later is connected to
  two Wi-Fi networks at once (STA/STA). Before, only the connection reported by
  `WifiManager.getConnectionInfo()` counted, so an open second connection could neither block an
  activation nor close the port, although the plain-TCP listener binds on every interface. With
  two or more Wi-Fi networks in `ConnectivityManager` (VPN networks excluded), an open, captive,
  unknown or unreadable security tier on any of them now blocks activation and tears the port
  down, trusted access points included; the teardown diagnostics event adds `concurrent_wifi=1`.
  With a single Wi-Fi connection nothing changes. The second connection is not matched against the
  trust lists, since its access point is redacted. Real-device STA/STA verification is pending
  (#1257).
- A recovery pulse no longer switches Wifi-ADB back on when a running timer's deadline passes
  during its 800 ms off pause. The enable stage now checks, under the same lock as its write, for
  a timer whose time is up or whose shutdown is still pending, and cancels with
  `stage=enable reason=timer_expired`. This also covers the Android 17 restore path, which
  otherwise writes on even when the network preconditions changed (#1255).
- Home's "Restart Wifi-ADB" no longer switches Wifi-ADB back on when the device moved to another
  access point or lost Wi-Fi during the one-second pause. The access point is now read before the
  off, and the in-process "on" uses the same checks as a restart resumed after process death:
  same access point, Wi-Fi connected, at most 60 seconds since the off, and a write-time guard.
  With an unknown access point the "on" runs only on a trusted network and grants no manual
  untrusted-network exemption (#1254).
- Allowing an access point from the network trust prompt no longer switches Wifi-ADB on when the
  device roams during the short re-enable delay after an off. The enable now carries a write-time
  guard that re-checks the network generation, Keep-Alive, Wi-Fi and trust; the saved trust
  decision for the confirmed access point stays (#1256).
- An unauthenticated `WIFI_ADB_OFF` automation request that finds Wifi-ADB already off now voids a
  Quick Settings tile tap still waiting for the unlock, like the coalesced repeat already did. The
  older tap can no longer switch Wifi-ADB on after the unlock; the no-op still writes no settings
  and refreshes no surfaces (#1259).
- A failed webhook `DELETE` at `/register` is no longer dropped from the retry queue when the
  `POST` to the new URL `/register/` succeeds. The pending-cleanup comparison key now keeps a
  trailing slash, matching the exact paths the transport sends, so `/register` and `/register/`
  are separate resources; an empty path still equals `/` (#1258).
- When Wi-Fi briefly drops during a reconnect, the log and the `recovery_or_stop` /
  `recheck_result` diagnostics no longer call the network "untrusted". An unreadable network
  identity is now reported as `identity_unavailable` and an open network as `open_network`; a
  readable, untrusted or blocked network stays `untrusted_network`. Behavior is unchanged (#1245).

### Testing
- **The mDNS resolve queue bound is tested through discovery and stop** (#1225). A Robolectric
  test floods the discovery callbacks with duplicate and excess services while a resolve is
  stalled. It checks that only the in-flight resolve plus a full queue of 32 get resolved, that
  stop writes one `mdns_resolve_queue` diagnostic with the correct drop count, and that a
  restarted discovery counts from zero.

### Documentation
- Rewrite the F-Droid listing and provide descriptions and 1.17.5 release notes in all 19
  app languages. Include all store locales in the release checklist (#1247).
- Public docs name the first stable release instead of internal candidates: the defaults audit
  applies from 1.11.0, the allowlist default change from 1.8.38, and the backup JSON example shows
  `1.17.5`. Migration test references keep the candidate numbers, labelled as internal (#1228).
- Computer pairings: muted warnings are under Settings → Other → Muted warnings. Defaults and timer
  docs now describe the runtime markers `restart_on_pending_bssid` and
  `timer_shutdown_retry_count` (#1229).
- Correct the `KeepADBTaskerPlugin.Outcome.mayComplete` comment: a saved status configuration does
  store the token; without one the basic status still completes (#1230).
- The timer docs and `SECURITY.md` name the one exception to the timer's switch-off obligation: an
  accepted timer off write with an unreadable readback settles it (#1178). The self-pairing cleanup
  comment explains why its claim stays scoped to one boot although Wifi-ADB can survive a reboot on
  Android 17. The docs index rule in `CONTRIBUTING.md` covers Markdown documents and names the media
  exemption (#1261).

## [1.17.5] - 2026-12-17

### Security
- **Sensitive controls ignore touches through overlays and say so** (#1210). The Wifi-ADB and
  Keep-Alive switches, the home status action, the timer's start choices, extend and no-limit
  buttons and the force-mode confirmation, the setup assistant's next button, the automation switch
  and its enable and new-token confirmations, the fixed-port switch, activation and risk
  confirmation, the pairing-timeout risk confirmation, the network card's action and shutdown and
  security-check switches, the protection-level cards, the trust and block choices for networks and
  their confirmations, the webhook switch, save and periodic report switch, the settings-import
  confirmation, the profile editor's fixed-port confirmation and the plugin editor's save controls
  now ignore a touch that reached them through another app's window, and show a short hint instead
  of failing silently. Keyboard and accessibility actions are unaffected. The 1.17.2 entry for
  #1186 claimed this for "the other controls that change Wifi-ADB state", which was not true; it is
  corrected. Saved profiles are applied through the tile or a shortcut, which have no touch target
  in the app; permission requests open Android's own screens.
- **Dialogs follow the Recents and screenshot protection of their screen** (#1221). Below
  Android 13 the screen's `FLAG_SECURE` does not reach its dialog windows: the connection help
  and the Networks dialogs could be captured with an address revealed. They now
  carry the same protection as the screen that opened them, for as long as it lasts. From Android
  13 on, the Recents protection of the screen already covers its dialogs.
- **Recents protection ends only after a masked frame** (#1222). Leaving a screen with the
  automation token or a network address revealed masked the value and dropped the protection in
  the same step, so a Recents snapshot of the last drawn frame could still show it. The protection
  now stays until the screen has committed two frames without the value, also while several
  reveals overlap; a closed screen releases it at once.
- **Timer and status cards get a neutral lock-screen version** (#1233). While the lock screen
  hides sensitive content, the timer companion card and the searching, waiting and
  permission-missing cards now show their title only, without actions or a tap target, as the
  main card's neutral version already did; the platform placeholder is no longer used.

### Testing
- **The settings-import confirmation is tested as shown** (#1224). Robolectric tests cover the
  weaker-file warning, an unchanged file without it, the order of the switches that end up off,
  the omitted security check on Android 11, the webhook destination without credentials, path
  or query, and that Cancel writes nothing while Import applies the file.
- **The automation completion contract and the exported receiver are tested** (#1218, #1226).
  Robolectric tests run an off followed at once by an on through the real toggle path, with the
  on completing, cancelled by a newer off and stopped later by the network guard. The receiver
  tests cover a valid request with its reply, a token of the wrong type rejected without the
  endpoint, and extras that throw while being read, which are dropped without a crash, switch or
  reply.
- **Platform behaviour checked on Android 17** (#1227). On an API 37 emulator, the fixed-port
  Keystore key was created, loaded, used for signing and deleted under an isolated keystore
  namespace. The Wifi-ADB endpoint was withdrawn on Wi-Fi loss and rediscovered with its new port
  on return. Plugin hosts whose receiver inherits an application permission or declares its own
  were rejected, while an unrestricted one was accepted. No platform defect was found.

### Documentation
- **Automation replies document "accepted" versus "done"** (#1218). `docs/automation.md` now says
  that `ok` means accepted: a `WIFI_ADB_ON` right after an off can answer `ok` with
  `wifi_adb=false` while it waits up to 100 ms, a newer off or a changed network can still stop
  it, and callers that depend on the outcome query `STATUS`. The behaviour is unchanged.

## [1.17.4] - 2026-12-17

### Security
- **Settings import compares the security baseline that is in force and warns about Balanced**
  (#1209, follows #1206). When the allowlist names an access point more than once, the import
  preview now takes the security baseline of its first entry, the one the security check uses,
  instead of one picked by hash order, and the confirmation dialog says how many access points the
  file lists twice. Switching from Maximum security to Balanced now shows the warning even while
  the allowlist is empty; other preset changes are judged by the networks they trust.
- **Address masking fails closed for values that are not addresses** (#1213). With the privacy
  mode on, a bracketed value that is not a complete IPv6 literal (such as `[example.test]:1234` or
  `[db:5432]`) used to be shown verbatim or in part; it is now masked completely. Only a numeric
  port may follow the brackets; the port of a valid address stays visible.

### Fixed
- **An endpoint loss withdraws the webhook registration only where one may exist** (#1216). When
  the evidence for a registration belonged to the previous webhook URL (an unanswered POST or a
  queued cleanup there), losing the endpoint after saving a new URL also sent a DELETE to the new
  URL, which had never received a report. The previous URL is still cleaned up; the saved URL is
  withdrawn only with a recorded registration or a cleanup of its own (a POST actually sent there
  leaves one; a POST that was only queued sent nothing). Turning the webhook off still withdraws at
  the saved URL.
- **Periodic webhook refreshes stop as soon as they are no longer allowed** (#1223). When
  Keep-Alive was turned off while the fixed-port watch kept the service running, or a service
  start failed, the refresh alarm stayed armed until it fired and found itself ineligible. Every
  service sync, deferred stop, failed start and shutdown now cancels an ineligible alarm, without
  stopping the watch; an eligible alarm keeps its due time.
- **Repeated automation "off" requests without a token no longer redo work that changed
  nothing** (#1211). When permission was missing, the state was unreadable or watch or cleanup
  work was outstanding, every untokened `WIFI_ADB_OFF` or `KEEP_ALIVE_OFF` ran the full toggle with
  its diagnostics and surface refreshes. A repeat that finds the same state within 10 seconds after
  an attempt that changed nothing is now answered with that attempt's result. The first request,
  any request that finds a changed state (such as a pending enable to cancel), and every request
  with a valid token or after an "on" request still run in full. A shortened "off" still voids a
  tile or shortcut enable that waits for the unlock.
- **Quotation marks in translations are shown again** (#1215). 105 strings in 18 languages wrote
  plain `"` in their text, which the Android resource compiler drops without a warning (for
  example the French setup text lost the quotes around `adb devices`). They are escaped now, and
  `bin/check-i18n` parses the resource XML and fails on an unescaped quote in visible string text
  (CDATA and `&quot;` included), while ignoring comments, attributes and Android's whole-text
  quoting that preserves whitespace.
- **Self-pairing discovery no longer stalls on a silent mDNS resolve** (#1212). A resolve that
  has not answered after 5 seconds no longer blocks the queue; on Android 14 and later it is
  stopped. Before Android 13, where the platform resolves one service at a time, the next service
  waits up to 30 seconds for the late answer instead of spending its retries, and a late answer
  that resolves to a local address still counts. A device that reports no network interfaces
  counts as having no local match instead of failing.
- **The timer card next to the force card no longer stays behind** (#1217). With the
  notification hidden, a force mode and a timer that both ended before the next refresh left the
  timer's companion card (ID 7) in the shade, because the hidden path returned before the
  companion was synced. Both hidden paths now remove it, while the foreground notification the
  running service needs stays.
- **A tile request acts at most once, even when Android recreates its helper screen** (#1219).
  The invisible activity that runs a locked tile's enable or profile after the unlock kept its
  "already done" state only in the instance, so a recreated activity could act on the same
  request again. Every request now carries its own id, claimed by the first instance that acts on
  it or gives it up; an answer to a destroyed instance's unlock prompt is ignored, and the unlock
  gate is unchanged.
- **Open dialogs close with their screen** (#1220). The timer duration chooser on the home screen
  and the manual "add tile" hint of the profile screen (Android 11 and 12) were not tracked, so
  they outlived a destroyed activity. Both are now dismissed on teardown and when replaced.

### Testing
- New unit tests cover both entry orders of a duplicated access point, the empty-allowlist preset
  change, non-ASCII and non-IPv6 bracket values, a silent and an orphaned mDNS resolve, evidence
  for the old webhook URL only, queued versus sent POSTs, the deferred stop with an armed refresh
  alarm, coalesced and voiding automation OFF requests, the hidden companion card, a recreated
  trampoline before and during the unlock prompt, and dialogs on activity teardown.

## [1.17.3] - 2026-12-17

### Security
- **Settings import shows the protection it leaves and warns when a file weakens it** (#1206,
  extends #1179). The confirmation dialog now names the protection level after the import, the
  protection switches that will be off (untrusted Wi-Fi, open Wi-Fi, security check) and the host
  and port of an included webhook URL. It opens with a warning when the file would weaken the
  device's protection: a protection switch going from on to off, a wider level, a new trusted
  access point address or name, a lower or dropped security baseline, or a lifted block. On
  Android 11 the dialog leaves out the security check, which exists from Android 12. `KeepADBSettingsBackup.afterImport` computes
  the values the commit would leave (sharing the key replacement rule with `commit`), and
  `weakensProtection` compares them with the stored ones.
- **Plugin completion intents only for authenticated or tokenless-by-design requests** (#1205).
  `KeepADBPluginFireReceiver` forwarded the host's completion intent for every outcome, so any app
  could send `FIRE_SETTING` with an invalid bundle or a wrong token and have KeepADB broadcast an
  intent of its choosing under KeepADB's identity. `Outcome.mayComplete` now allows the completion
  only for a valid bundle with the valid token, or with no token for a request that needs none
  (Wifi-ADB off, Keep-Alive off, status), so the "off" actions keep ending at once in MacroDroid.
  Other requests, including `disabled` and `invalid_config` outcomes, get the ordered result only:
  Tasker ends the action on it, MacroDroid waits for its timeout. The tokenless path remains a documented residual risk in `SECURITY.md`.
- **mDNS endpoint discovery bounds its resolve queue** (#1207). Any app or LAN peer can announce
  `_adb-tls-connect._tcp` services; `KeepADBEndpoint` queued every one without limit. The queue now
  holds at most 32 services and each service name once (`offerBounded`); dropped announcements are
  counted and logged once per discovery as the diagnostics event `mdns_resolve_queue`.

### Testing
- **Device checks for #1205-#1207** (2026-12-16). Emulator API 36.1: the import dialog in English
  and German with a weakening file (warning, level, switches, webhook host) and an equivalent file
  (no warning); the import applies the values and leaves Wifi-ADB and webhook sync off. Emulator
  API 30: the security check is left out of the dialog. Endpoint discovery found the endpoint via
  mDNS in about one second without dropped services. CUBOT P60 (Android 12) with MacroDroid 6.3.6
  and "wait until finished": a tokenless "Keep-Alive off" and a status read with the valid token
  each got their completion within about 30 ms; a status read with a stale token was rejected and
  got none.

## [1.17.2] - 2026-12-15

### Security
- **Plugin editor save controls ignore touches through overlays** (#1186). The Tasker/Locale
  plugin editor's save button and the positive button of its confirmation dialog set
  `filterTouchesWhenObscured`, so an overlay cannot click them through. (Corrected in 1.17.5,
  #1210: no other control filtered such touches at the time.)
- **Optional webhook requests end at a total deadline** (#1186). Connect and read timeouts only
  bound single socket operations, so a server that trickles bytes could hold a request open
  indefinitely. `KeepADBHttpDeadline` now disconnects a request after twice the per-operation
  timeout, and a response that arrives after that point is treated as a failure; response and
  deadline settle this once, so only the watchdog disconnects on expiry. A stalled DNS
  lookup is not covered by the deadline.

### Changed
- **Build and verification hardening** (#1185). The Gradle wrapper pins the distribution with
  `distributionSha256Sum`. `bin/verify` checks whitespace errors of the whole branch against its
  base (in a CI pull request the merge commit's own base, locally `origin/master`) instead of
  only unstaged changes, and
  `bin/verify` and `bin/gradlew` keep a `JAVA_HOME` that is already set. `keystoreTest` in
  `settings.gradle` is off unless the Gradle property says otherwise. `bin/check-i18n` matches
  `<string>` elements without attributes and checks its own pattern at start.
  `bin/check-variant-labels` also checks each APK's package name and whether it is debuggable.
  The translations of the non-translatable `settings_version_debug_badge` stay: the resource
  contract tests require every key in every locale.
- **Listener cleanup** (#1186). Activities clear the timer, Force mode and endpoint listeners
  only if they are still the registered ones, so a closing activity cannot remove the listener
  of the one that replaced it. Synchronizing `KeepADB.wasLastExplicitIntentOff(Context)` on the
  `KeepADB` monitor was dropped after review: it could deadlock with the endpoint coordinator.
- **Last-intent bookkeeping under its own lock** (#1186). `KeepADB.wasLastExplicitIntentOff(Context)`
  copies a persisted "off" into memory. A newer "on" recorded between that read and the copy
  could be overwritten, so Keep-Alive treated Wifi-ADB as switched off by the user until the
  next toggle. The read-and-copy and every write of the last-intent preference in `KeepADB` now
  share one small lock that calls nothing else, so it cannot deadlock with the `KeepADB` monitor.
  The timer's expiry keeps its own atomic commit; it only ever writes "off".

### Fixed
- **Android 17: status, endpoint and notification follow the system's own Wifi-ADB restarts**
  (#1192). From Android 17 (API 37, "ADB Wi-Fi 2.0") the system stops the Wifi-ADB listener when
  Wi-Fi goes and restarts it on a new port when Wi-Fi returns, while `adb_wifi_enabled` stays `1`,
  so no settings observer fires. Without Keep-Alive the app kept the dead endpoint and never
  searched again. `KeepADBNetwork`'s process-wide Wi-Fi callback now reports connected/disconnected
  transitions on API 37+ to `KeepADBEndpointCoordinator.onWifiTransition()`. On loss (without the
  Keep-Alive service, whose own callback does this) it clears the endpoint, removes the status
  notification and tells the webhook. On return it starts a new discovery with the existing
  bounded retry, also while the service runs (its callback may have read the tracker before the
  new network), unless an endpoint is known or a process-wide discovery runs. That discovery has
  its own process-wide owner: closing the Quick Settings tile cannot cancel it (a running tile
  discovery is adopted after an observed loss, not on the tracker's first snapshot). On API 37+
  without Keep-Alive no discovery sends the recovery pulse: the next Wi-Fi drop could interrupt it
  and leave the setting off with nothing to restore it. The endpoint checks this right before it
  pulses, and the pulse's disable stage checks it again under its write lock, which the Keep-Alive
  setter now also takes, because Keep-Alive may have been turned off since the search started. A
  pulse that has already written off still restores. On API 37+ without Wi-Fi and without
  Keep-Alive the status notification is removed instead of showing the last endpoint, as after a
  failed discovery. On Android 17 the Home status explains that "on" means "wanted": without Wi-Fi it
  says Android restarts Wifi-ADB on networks where it was allowed permanently, and without an
  endpoint that Android may first ask in its Wifi-ADB network dialog (two new strings, all
  languages). Robolectric coverage drives the tracker's real Wi-Fi callback, with a test override
  for the Android 17 check.
- **Android 17: an interrupted Wifi-ADB restart no longer leaves Wifi-ADB off** (#1197). When the
  recovery pulse had already written off and Wi-Fi dropped, the network changed or trust was
  withdrawn during its pause, the pulse cancelled its "on" write. On Android 17 nothing turned
  Wifi-ADB back on once Keep-Alive was off before the reconnect. From API 37 the pulse now
  restores the pre-pulse "on" in that case, as it was without the pulse; Android then starts
  Wifi-ADB again on a network where wireless debugging is allowed. A newer explicit "off" (app,
  tile, automation) still wins, and after every pulse the untrusted/open-network shutdown judges
  the restored state, since an evaluation during the pause saw "off" and skipped. Below Android
  17 the cancel stays as before. Changed in 1.19.0: on a Wi-Fi that allows no automatic "on" the
  pulse stays off (#1458).

### Documentation
- **Android 17 (API 37, "ADB Wi-Fi 2.0")** (#1193). README, `SECURITY.md`,
  `docs/trusted-networks.md` and the store description say that from Android 17 the system keeps
  `adb_wifi_enabled` across Wi-Fi loss and reboots and restarts Wifi-ADB by itself on networks
  confirmed with "Always allow on this network", so Keep-Alive's recovery matters mainly on
  Android 11–16. They name what KeepADB still adds there and warn that the protection rules act
  only while Keep-Alive runs: a manual "on" without Keep-Alive persists across reboots. The texts
  rest on emulator measurements; no physical Android 17 device was available. The store
  description replaces its sentence on "Always allow on this network" with the Android 17 sentence
  and drops the one on backing off after an unconfirmed enable to stay within the 4000-character
  limit; the README keeps the latter.

### Testing
- **More unit coverage** (#1187). New tests for `KeepADBToggleGate`, `KeepADBPrivacySwitches`,
  the pure logic of `KeepADBFixedPortPairService`, `KeepADBHttpDeadline` and endpoint listener
  ownership; more `AdbIdentity` tests (key pair import, distinct keys, encoded lengths); a
  webhook test with a server that trickles its response until the total deadline ends it.
- **Stable fixed-port engine tests** (#1199). `FixedPortEngineTest` binds its plain test servers
  and closed-port checks to ports below the default ephemeral ranges, so a socket that asks the
  system for any free port can no longer take a just-freed port (or connect to itself on it) and
  make a closed port look open.

## [1.17.1] - 2026-12-12

### Security
- **Lockscreen & Recents snapshot hardening** (#1183). Turning Keep-Alive on from the status
  notification now requires device authentication on Android 12+ (`setAuthenticationRequired(true)`)
  and is rejected in `KeepADBReceiver.handleToggleKeepAliveAction()` when `KeyguardManager.isDeviceLocked()`
  is true (re-posting the notification and logging diagnostics; turning Keep-Alive off stays
  immediate). While sensitive values are revealed via "Show", "Show on this screen", or the
  Settings automation token reveal, `KeepADBPrivacy` blocks Recents task snapshots
  (`setRecentsScreenshotEnabled(false)` on Android 13+; `FLAG_SECURE` on Android 11–12), and
  `KeepADBAutomationSection` no longer copies the raw token into `contentDescription`.
- **Automation flood damping & exported activity extra guards** (#1181). Unauthenticated no-op
  `WIFI_ADB_OFF` and `KEEP_ALIVE_OFF` automation requests now log at most one throttled journal
  line per flood window and skip redundant `KeepADB.setEnabled()` / `refreshSurfaces()` work so a
  local flood cannot evict the 128-entry diagnostics ring buffer. `MainActivity` and
  `KeepADBWidgetConfigActivity` now guard Intent extra unparceling against foreign-app
  `BadParcelableException` crashes.

### Fixed
- **Manual "on" side effects wait for permission and guard checks** (#1176). `KeepADB.setEnabled()`
  now defers retiring a running Wifi-ADB timer (`KeepADBManualToggle.onManualOnApplied()`) and
  superseding a self-pairing cleanup claim (`KeepADBSelfPairCleanup.supersede()`) until the manual
  "on" write returns `ToggleResult.APPLIED`, so `PERMISSION_MISSING`, `GUARD_ABORTED`,
  `WRITE_REJECTED`, and `SECURITY_EXCEPTION` failures leave timers and setup claims intact.
- **Network-guarded `KeepADBRestart` resume & recovery pulse observer isolation** (#1177).
  `KeepADBRestart` now persists the starting Wi-Fi BSSID (`restart_on_pending_bssid`) and aborts
  process-death resume if the device moved to a different AP (or requires a trusted network without
  granting a manual untrusted exemption when the starting BSSID was unreadable). `KeepADB` tracks
  an active recovery pulse token so `KeepADBService`'s `ContentObserver` does not attempt to
  re-enable Wifi-ADB during the 800 ms off-stage pause.
- **Exponential backoff and OEM read-lock settlement for pending timer shutdowns** (#1178).
  `KeepADBTimer.settleShutdown()` now backs off retry alarms exponentially (1, 2, 4, 8, 16, 32,
  capped at 60 min) instead of waking every 60 s indefinitely, and settles `timer_shutdown_pending`
  when an accepted shutdown write hits an unreadable `Settings.Global` readback.
- **SSID edge spaces preserved and trust checks run on throttled capabilities** (#1180).
  `KeepADBBlockedNetworkHistory` and `KeepADBTrustedNetwork` no longer trim leading/trailing
  spaces from usable SSIDs on save, and `KeepADBService` runs `checkNetworkTrustWhileActive()` on
  every `onCapabilitiesChanged` callback instead of gating it behind the 5 s `verifyEndpointHealth`
  throttle.
- **Webhook cleanup key, DELETE-backoff race, and retry dedupe** (#1182).
  `PendingCleanupCoordinator.registrationResourceKey()` includes `rawQuery` so query-only URL
  changes retain pending DELETE cleanups; `KeepADBRegisterClient.markUnavailableAsync()` bumps
  `currentOpGeneration` and clears `wlanUpdateInFlight` for in-flight POSTs even during DELETE
  backoff. Returning to the last registered endpoint refreshes a report if a different endpoint
  was being reported. After a restart, a failed re-report of the same endpoint still waits for the
  normal failure-episode heartbeat. Periodic refresh requires effective Keep-Alive even when the
  fixed-port watcher keeps the service running.
- **Onboarding classification frozen at `KeepADBApplication.onCreate()`** (#1184). Calling
  `KeepADBOnboarding.isExistingInstall()` right after first-start migrations prevents a fresh
  install opened via Settings shortcuts or Quick Settings tiles from being misclassified as an
  existing install.

## [1.17.0] - 2026-12-12

### Highlights since 1.16.0
- Up to three profile Quick Settings tiles bundling Keep-Alive, timer, force mode, Webhook Sync
  and the fixed port (#1068).
- Opt-in fixed TCP port (default 5555, unencrypted, off by default, enabled only after a risk
  confirmation) for scripts and VPNs where mDNS does not reach the computer (#1069).
- Changed default (Android 12+): "Check Wi-Fi security of trusted access points" is on for new
  installations; existing installations keep it off until switched on (#1139).
- Settings → Computer pairings: notice and shortcut for Android's 7-day ADB authorization
  timeout (#1120).

### Security
- **Fixed TCP port activation no longer signs ADB challenges from local apps** (#1171). The
  activation check (`FixedPortClient.verifyChallenge`) only waits for adbd's `A_AUTH` challenge and
  never signs it, a reply without authentication (`A_CNXN` without `A_AUTH`) no longer counts as
  active, and `FixedPortEngine` refuses to send `tcpip:` when the target port already answers.
  Teardown sends `usb:` over the TLS Wifi-ADB connection whenever Wifi-ADB is on; the signing
  plain-TCP teardown remains as a documented fallback when Wifi-ADB is off or no TLS port can be
  reached. Threat model and
  residual risk are documented in `SECURITY.md` and `docs/fixed-port.md`.
- **`bin/build-signed-release.sh` keeps signing secrets out of Gradle and argv** (#1173). The Gradle
  build and tests run first, with `--no-daemon` and without `BW_SESSION`; the keystore is restored
  only afterwards, the Vaultwarden session is scoped to the single `vault-get` call, and passwords
  reach `apksigner` via `env:` instead of `pass:`. The APK is signed inside the temporary workspace
  and moved to the output directory only after verification succeeds. The local artifact is named
  `KeepADB-v<versionName>-vc<versionCode>.apk`, so RC and stable builds no longer overwrite each
  other. The GitHub release workflow is unchanged.

### Fixed
- **Webhook URLs keep percent-encoded characters intact** (#1175). `WebhookUrlCodec.sanitize()`
  now assembles the sanitized URL from `getRawPath()` and `getRawQuery()` instead of re-running
  the 7-argument `URI` constructor, preserving `%2B`, `%26`, `%3D`, `%2F`, and `%25` in tokens,
  signatures, and paths across reads and writes.
- **Settings backup import preserves omitted protection defaults and rejects malformed inputs**
  (#1179). Importing an older or minimal file that omits `open_network_shutdown_enabled` or
  `trusted_network_security_check` now keeps the device's current stored values instead of turning
  them off, and notes this in the confirmation dialog and `docs/settings-backup.md`. Import
  validation also rejects JSON nested deeper than 8 levels before parsing (with `job.finish`
  guaranteed in `finally`), caps imported `*_next_id` values at `999_999_999`, and guards
  `KeepADBTrustedNetwork.addBssid()` / `addSsid()` against ID overflow.
- **Periodic webhook refresh no longer runs without Keep-Alive when the fixed-port watcher is
  active** (#1182). `KeepADBPeriodicReport.isEligible()` and the periodic alarm receiver now check
  `KeepADBPreferences.isKeepAliveEffective()` directly instead of `KeepADBService.shouldRun()`.
- **Activating a profile with Keep-Alive off no longer crashes the app** (#1172). When the
  Keep-Alive service was stopped, the profile's toggle requested a foreground-service start and the
  bundle stopped the service in the same main-thread turn
  (`ForegroundServiceDidNotStartInTimeException`). `KeepADBService.stop()` now defers while a
  requested start has not reached `onStartCommand()` (bounded to 20 s); the service then calls
  `startForeground()` and stops itself.

### Changed
- Version `1.17.0` (`versionCode 346`) combines the unreleased `1.16.1` through `1.16.33`
  candidates below; release candidates `v1.17.0-rc.1` (`343`), `v1.17.0-rc.2` (`344`), and
  `v1.17.0-rc.3` (`345`) preceded the stable release.
- **Prerelease builds show their `-rc.N`/`-beta.N` suffix in `versionName`:** `app/build.gradle`
  now carries the full prerelease `versionName` (for example `1.17.0-rc.3`), so Settings → Version,
  Android App Info, bug reports, and settings backups distinguish RCs and betas from stable builds.
  `.github/workflows/release.yml` strictly verifies `versionName` against the full tag without `v`
  while continuing to match `CHANGELOG.md` against the base `X.Y.Z` version.
- **Release workflow & notes:** `.github/workflows/release.yml` and `bin/release-notes` now
  support `vX.Y.Z-rc.N` release-candidate prerelease tags (PR #1166).

### Documentation
- Version references name `1.17.0` (beta-tested as `1.16.x`) instead of unreleased `1.16.x`
  candidate versions across `SECURITY.md`, `docs/fixed-port.md`, `docs/profile-switches.md`,
  `docs/trusted-networks.md`, and `KeepADBNetworkSecurityTest`.
- Corrected documentation and Javadoc inaccuracies found in the `v1.17.0-rc.1` review (#1174):
  `SECURITY.md` (Wifi-ADB timer range 15 minutes to 24 hours, webhook URL copy and privacy display,
  self-pairing key wording, also in `README.md`), Force mode and Keep-Alive behavior, the defaults
  audit and profile keys in `docs/defaults.md`, trust-prompt labels, the store description
  (Keep-Alive is off on fresh installs), optional milliseconds in webhook `observed_at`, and code
  comments on exported receivers, migrations, timer keys and network security tiers.
- `CONTRIBUTING.md` notes `-rc.N` release-candidate tags in the `bin/release-notes` description.
- README release badges are dynamic shields.io GitHub release badges (stable, and betas/RCs via
  the `*-*` tag filter), so a release no longer needs a separate README update (#1169).
- Store metadata updated for `1.17.0`: `fastlane/metadata/android/en-US/full_description.txt`
  adds profile Quick Settings tiles, the opt-in fixed TCP port, the trusted Wi-Fi security
  check default, and computer pairings; `changelogs/346.txt` summarizes all user-visible
  changes since `1.16.0` within the 500-character F-Droid limit.

## [1.16.33] - Unreleased

### Fixed
- **Switching to a profile without the fixed TCP port closes the open fixed port** (#1151).
  `KeepADBProfiles.applyBundle()` now requests fixed-port teardown whenever `!profile.fixedPort`,
  and `KeepADBProfiles.stillConfirmed()` requires `activeSlot(app) == slot` so an in-flight
  activation from a superseded profile aborts right before `tcpip:`.
- **Profiles turning Keep-Alive off with fixed TCP port on no longer stop the watcher before
  requesting the port** (#1152). `KeepADBProfiles.applyBundle()` defers stopping a running
  `KeepADBService` while `requestFixedPort()` runs next, preventing Android 14+ background-start
  refusals when switching from an active watcher to a fixed-port-only profile.
- **Timed profile rollback order, superseded timer cleanup, and unbound-tile safety** (#1157).
  `KeepADBTimer.start()` now completes `restoreAfterFailedStart()` before invoking the caller's
  `settled` callback on immediate failures, rolls back persisted timer state if a debounced timer
  start settles as `SUPERSEDED` without another timer replacing it, and
  `KeepADBProfileTileService.openProfileScreen()` catches `RuntimeException` when a tile is
  unbound before a delayed callback runs.
- **`KeepADBWidgetRefreshJob` stops re-scheduling after a profile ends and refreshes tiles**
  (#1160). `onStartJob()` now refreshes Quick Settings tiles as well and re-arms only while a
  widget is placed or a profile is active; `KeepADBProfiles.deactivate()` and `reconcile()` cancel
  the job when no longer needed.
- **Tile trampoline resume timeout and destroyed-activity guard** (#1162).
  `KeepADBServiceStartActivity` now expires an unlocked request if `onResume()` does not arrive
  within `UNLOCK_RESULT_GRACE_MS` and checks `!isFinishing() && !isDestroyed()` before launching
  `ProfileActivity` from an async profile callback.

## [1.16.32] - Unreleased

### Fixed
- **Fixed port watcher restarts after app updates even with Keep-Alive off** (#1153). `BootReceiver`
  now enters the watcher start branch on `ACTION_MY_PACKAGE_REPLACED` whenever
  `KeepADBFixedPort.needsWatch()` is true, not only when Keep-Alive is enabled, so an open
  unencrypted fixed port does not stay unwatched after an update.
- **Overlapping fixed-port activations and watcher readiness race** (#1154). `KeepADBFixedPort`
  tracks in-flight activations with an `AtomicInteger` instead of a single boolean (and Settings
  disables "Activate" while an activation is running) so a failing first attempt cannot stop the
  watcher while a second attempt is queued. `KeepADBService.onStartCommand()` checks
  `!shouldRun()` before marking `foregroundReady` / `foregroundRunning`, resets both on early
  stop, and announces `foregroundRunning` only after the ADB observer and network callback are
  registered.
- **Fixed-port teardown-failure notification respects Notification Privacy** (#1155). When
  "Hide details in notifications" is on, the teardown-failure warning omits the port number (with a
  port-free `publicVersion` on the lock screen) and re-renders immediately when Notification or
  Lock Screen Privacy is toggled or imported.
- **Keep-Alive AP-roaming wakeup no longer loops on RSSI updates** (#1156).
  `KeepADBService.onCapabilitiesChanged()` wakes `recheckAndEnable()` only while recovery backoff
  is active and only once per changed BSSID (reset on network loss/availability or when backoff
  clears), eliminating repeated main-thread `commit()` calls and diagnostics flooding on an
  untrusted access point.
- **Fixed-port TLS discovery reaches the LAN IPv4 fallback on loopback-blocking OEMs** (#1158).
  `KeepADBFixedPort.tlsPorts()` keeps a known endpoint port as a candidate when the loopback probe
  and loopback scan fail, so `FixedPortEngine.activate()` can fall back to the Wi-Fi IPv4 address.
- **Immediate fixed-port teardown evaluation on trust and import changes** (#1159).
  `KeepADBFixedPort.evaluate()` now runs right away after settings import, network security-check
  activation, access-point removal, network blocking, protection-level changes, and `NOT_VERIFIED`
  activations where the port may be open.
- **Fixed-port protocol error handling** (#1161). Post-handshake malformed or oversized ADB frames
  and non-`A_CNXN` replies no longer trigger a false `NEEDS_REPAIR` prompt; unexpected non-`A_CLSE`
  frames after `A_OPEN` return conservatively so `FixedPortEngine.activate()` verifies whether the
  port opened instead of clearing `portMayBeOpen`.
- **Defensive hardening and cleanup** (#1163). `KeepADBPairingTimeout.write()` now catches
  `RuntimeException`, `KeepADBPairingTimeoutSection` dismisses any prior dialog and disables state
  restoration on its confirmation checkboxes, `AdbGrantClient.checkPackage()` rejects `null` with
  `IllegalArgumentException`, the obsolete `KeepADBUsbReceiver` keep rule was removed from
  `proguard-rules.pro`, and `docs/automation.md` clarifies that automation replies always report
  the TLS Wifi-ADB endpoint.

## [1.16.31] - Unreleased

### Changed
- **GitHub release notes come from `CHANGELOG.md`:** `release.yml` no longer uses GitHub's
  generated pull request list. The new `bin/release-notes` collects every section newer than the
  previous release tag (for a beta the previous beta or stable tag, for a stable release the
  previous stable tag; a beta after a beta of the same version repeats that version), shifts the
  headings one level down, unwraps continuation lines and adds a beta notice and the compare link.
  Notes above GitHub's size limit keep the newest sections in full and shorten older ones to the
  first sentence of each entry, keeping every issue reference. The workflow publishes the text via
  `body_path`. `bin/verify` and the release workflow run its
  self-test. No app behavior changes and no version bump.

### Fixed
- **Automation: the rejected-request counter updates while Settings is open** (#1146). The
  Automation card registers for new rejections while the page is in front; a flood leads to at
  most one pending refresh. The card shows saved plus still pending rejections
  (`KeepADBAutomation.rejectionsForDisplay`) without writing, so the 10-second save window of a
  flood stays in force; the pending rest is saved when the page is opened.

### Documentation
- `SECURITY.md` and `docs/settings-backup.md` name the excluded webhook switch exactly: the main
  on/off switch (`register_webhook_enabled`) is never exported, while the webhook options
  (periodic refresh switch and interval) are, and only take effect while the main switch is on;
  with the webhook already on, an import can start or change the periodic refresh (#1147).

## [1.16.30] - Unreleased

### Fixed
- **Fixed port: the card follows the Wifi-ADB state** (#1141, #1142). With Wifi-ADB known to be
  off, the status no longer says "Ready" or "Wifi-ADB keeps running" but "Wifi-ADB is off. Turn
  Wifi-ADB on, then tap “Activate” in a trusted Wi-Fi.", and "Activate" is disabled until Wifi-ADB
  is on. The card observes `adb_wifi_enabled` while the Settings page is open. After a failed
  activation the sentence "Wifi-ADB keeps running" is only shown while Wifi-ADB is known to be on;
  an unreadable state uses the short form without it.
- **Fixed port: a refused port number says why** (#1143). An out-of-range port shows "Enter a port
  from 1024 to 65535." as text below the field (polite live region) in addition to the field
  error, and the text disappears as soon as the port is edited.
- **Fixed port: the confirmation boxes always start empty** (#1145, hardening; the single
  observation was not reproduced). The dialog's check boxes no longer take part in view state
  saving and are unticked explicitly on every opening.

### Documentation
- `docs/fixed-port.md`: switching off "Wireless debugging" in Android's settings also closes the
  fixed port, because the watch service tears it down on the observed change; turning Wifi-ADB on
  again does not reopen it (#1144).

## [1.16.29] - Unreleased

### Changed
- **Check Wi-Fi security of trusted access points enabled by default on new installations**
  (#1139). Mirrors the first-start rollout pattern of "Turn off on open Wi-Fi" (#997): a new
  installation stores `trusted_network_security_check = true` once during
  `KeepADBApplication.onCreate` (`KeepADBPreferencesMigrations.migrateTrustedNetworkSecurityCheck`),
  right after `migrateOpenNetworkShutdown` and before `migratePrivacySplit`. Existing installations
  (including 1.16.0–1.16.28 installations with only the first-start keys stored) keep their
  previous state (`false` unless the user already enabled it) so an update never tightens an
  existing setup silently. `KeepADBOnboarding.isExistingInstall` and `migratePrivacySplit` ignore
  the first-start key so new installations are still recognized as new.

### Security
- On Android 12+, new installations now detect security-tier downgrades on trusted access points
  (for example WPA2/WPA3-Personal falling to an open network) and fail closed on unreadable tiers
  (`TIER_UNKNOWN`) out of the box, with automatic recovery once the tier becomes readable again and
  explicit re-trust clearing the baseline if an OEM reports an unreadable tier persistently.

### Documentation
- Updated `SECURITY.md`, `docs/defaults.md`, `docs/trusted-networks.md`, and `README.md` for the
  new-installation default of `trusted_network_security_check` (#1139).

## [1.16.28] - Unreleased

Merges the branch `feature/permission-checklist` (#1123) into `master`. Counted as a patch
candidate of the 1.16 line on the owner's decision (2026-12-06), not as a minor step.

### Added
- **Self-pairing: optional permission checklist** (#1123, #1126). Below the self-pairing intro the
  setup assistant offers "Also set up (optional)": precise location, location in the background
  ("Allow all the time", includes precise location) and the exemption from battery optimization.
  Every item is unticked and only shown while Android has not given it. After the required
  `WRITE_SECURE_SETTINGS` grant succeeded, the run sends the fixed commands of the ticked items in
  the same connection, each in its own shell stream; a failed item never fails the run. Afterwards
  each ticked item shows its real state read back from Android, a missing one its manual way, plus
  how to revoke them in the app settings. Fixed-port pairing, WebUSB and manual `adb` are unchanged.
- **Keep permissions when unused** (#1134). The permissions page has a new row that reads
  `PackageManager.isAutoRevokeWhitelisted()`: while Android may remove KeepADB's permissions as an
  unused app, it is recommended and opens Android's switch (`ACTION_AUTO_REVOKE_PERMISSIONS`, app
  details as fallback). A missing location also names this as a possible cause. Emulator
  measurement: on Android 11, use only through the tile counts as unused; from Android 12 on, the
  bound tile counts as use.
- **Self-pairing: restore missing items later** (#1133). Once `WRITE_SECURE_SETTINGS` is granted,
  the permissions page (also opened on its own from the location and battery warnings) offers the
  run again under "Set up missing items with one pairing code" while precise location, background
  location or the battery exemption is missing. Only missing items are shown, all unticked; the
  start button stays disabled until one is ticked. Since the permission is already there, such a
  run only counts as done after an attempt paired; a wrong code keeps it open for a retry, and the
  #982 found-off note survives such an attempt so a retry still switches Wifi-ADB off afterwards.
  Ticked items are cleared once a run starts, and a run that ends without success no longer leaves
  its items as "requested" for a later result.

### Documentation
- SECURITY.md "Opt-in permission checklist" and docs/defaults.md record the allowlist and its
  rules (#1124); command measurements per API level in #1125.

## [1.16.27] - Unreleased

### Fixed
- Keep-Alive opens a fresh recovery window when Wi-Fi moves to a different known access point
  while Android keeps the same network handle (#1122). A routine Wi-Fi update or a masked
  identity leaves the existing retry window in place.

## [1.16.26] - Unreleased

Planned: this new user-facing setting makes the next stable F-Droid release a minor step
(`1.17.0`, agreed on 2026-12-05); development stays on `1.16.x` until then.

### Added
- **Settings → Computer pairings** (#1120): shows Android's ADB authorization timeout
  (`Settings.Global.adb_allowed_connection_time`: "after 7 days", a custom value, or "never") and
  offers the default-off switch "Keep pairings without a time limit", which writes `0` like the
  developer option "Disable adb authorization timeout". Every activation needs a risk dialog with
  two required acknowledgments (no stored confirmation) and offers the developer options for
  "Revoke USB debugging authorizations". Turning it off restores the replaced value
  (`pairing_timeout_previous`) or the AOSP default of 7 days. The system value is authoritative:
  an outside change is followed and only drops the remembered value, also when it happens while
  Settings is open (switching off then writes nothing). `0` is written only after the replaced
  value was stored. An unreadable value reads "Android does not report the time limit" instead of
  an assumed 7 days. Not part of profiles or the
  settings backup; diagnostics record on, off and outside changes (`pairing_timeout`).
- Warning reason `pairing_timeout_off` on the "less secure" card while the timeout is `0`,
  whoever set it; closable and mutable like the other reasons on that card; its action opens the
  new Settings card.

### Fixed
- "Connect a computer" no longer claims that a paired computer "often connects by itself" (#1119).
  Android forgets a computer after the authorization timeout without a connection (7 days by
  default, Wi-Fi and USB "Always allow" keys alike), so a shown endpoint then only gives `failed to
  connect`. The dialog now names the current timeout and says to pair again with steps 1 and 2; while the
  timeout is on, a one-time hint below the endpoint on the home screen says the same and opens the
  dialog (`pairing_hint_dismissed` once closed).

### Security
- Turning the authorization timeout off keeps every computer that was ever paired or allowed over
  USB authorized until it is revoked; SECURITY.md documents the trade-off, the revocation and the
  interaction with Keep-Alive, Force mode and the fixed TCP port.

### Documentation
- New [computer pairings](docs/computer-pairings.md) page; README troubleshooting ("Endpoint shown
  but `adb connect` fails") and the opt-in; SECURITY.md, `docs/defaults.md`,
  `docs/settings-backup.md`, `docs/fixed-port.md`, `docs/warning-display-state.md` and the docs
  index updated.

## [1.16.25] - Unreleased

### Fixed
- Opening Quick Settings after KeepADB was force-stopped no longer shows the "background start refused" toast on Android 15 and later (#1112). Since Android 15 the system sends `BOOT_COMPLETED` to a stopped app when it leaves the stopped state, here when SystemUI binds a KeepADB tile; that delivery carries no background foreground-service exemption, so `BootReceiver` was refused (`ForegroundServiceStartNotAllowedException`, reproduced on the API 36.1 emulator) and `KeepADBService.start()` posted its refusal toast. `BootReceiver` now starts the service without the toast; the refusal stays in diagnostics (`boot_recovery failed`), and Keep-Alive resumes on the next app open or tile tap as before. A real reboot and an app update are unchanged (both start the service).

## [1.16.24] - Unreleased

### Fixed
- The diagnostics ring buffer no longer fills up with `notification_removed` while Wifi-ADB is off (#1111). SystemUI re-binds the tile services every few seconds (about every 5 s on the CUBOT P60), and every bind refreshed the endpoint coordinator, which logged the off event again: 42 entries in four minutes pushed user actions and toggles out of the 128-entry export within about 15 minutes. `KeepADBEndpointCoordinator` now records the off event (`notification_removed` or the Keep-Alive waiting `notification_updated`) once per transition and again only after Wifi-ADB was seen on. The cleanup itself still runs on every refresh.

## [1.16.23] - Unreleased

### Fixed
- A locked enable on the main Quick Settings tile is no longer lost when SystemUI destroys the tile service while the unlock prompt is up (#1110), the same failure mode as #1108. `KeepADBServiceStartActivity.launchEnableAfterUnlock()` now takes every locked enable on all supported versions, not only on Android 14+ when a background start would be refused; the trampoline asks for the unlock and enables afterwards, with the #1022 newer-intent check unchanged. `unlockAndRun` remains only as the fallback when the tile is no longer bound. Unlocked taps and disables are unchanged.

## [1.16.22] - Unreleased

### Fixed
- A locked profile tile now activates its profile after the unlock on Android 11 to 13 as well, and a profile with a force mode then shows the force dialog (#1108). On the CUBOT P60 (Android 12) SystemUI binds only a few tile services at a time and destroyed the tapped tile service about three seconds after the tap, before the PIN was entered; the pending `unlockAndRun` continuation died with that instance, so nothing happened after the unlock. `KeepADBServiceStartActivity.launchProfile()` now takes every locked tap on all supported versions and starts the trampoline with the pre-API-34 `startActivityAndCollapse(Intent)` form below Android 14; the trampoline asks for the unlock itself and survives the tile service. `unlockAndRun` remains only as the fallback when the launch throws (for example when the tile is no longer bound); on Android 11 to 13 the activity start may already have been submitted then, and the #1022 generation check lets only the first of the two continuations activate. Unlocked taps are unchanged.
- The trampoline is stricter about the unlock (#1109 review): a cancelled keyguard prompt ends the request even if the device is unlocked another way before the cancellation arrives; an unlock reported while the activity was paused no longer counts once the device has locked again (`skipped trampoline still_locked`); and an enable or profile request restored after a process death is skipped (`trampoline process_restarted`) instead of passing the in-memory #1022 generation check of the new process. Requests carry a per-process token for this. The delayed lock-state recheck no longer acts on its own, because an unlocked device does not prove that the request was granted; only a keyguard answer acts, and a request without any answer expires at the earlier of two deadlines: 5 s after a poll sees the device unlocked, or 2 minutes of uptime after the request (`trampoline no_unlock_result`; deep sleep pauses both clocks).

## [1.16.21] - Unreleased

### Fixed
- The Quick Settings trampoline `KeepADBServiceStartActivity` is no longer recreated on a configuration change such as a rotation while the keyguard prompt or an async profile activation is pending (#1101). It declares `android:configChanges` in the manifest, so the pending keyguard callback reaches the live instance instead of a destroyed one and the enable or profile activation is not lost. After a process death during the prompt, the restored activity starts over and asks for the unlock again; because the in-memory intent generation was reset, the tap is skipped as superseded unless it was captured at generation 0. That behavior is now documented in the class.
- A locked profile tile with a force mode now shows the force dialog after the unlock on Android 14+ also when KeepADB is exempt from battery optimization or the Keep-Alive service already runs (#1102). `KeepADBServiceStartActivity.launchProfile()` now takes every locked tap on Android 14+, not only those whose background start would be refused, because the system ignores the collapse from an `unlockAndRun` continuation there. The exemption behavior for unlocked taps is unchanged; Android 11 to 13 keep the `unlockAndRun` path.

## [1.16.20] - Unreleased

### Fixed
- Fixed follow-up issues from PR #1104 around refused background starts and fixed-port watcher refusals (#1105):
  - `KeepADBFixedPort.requestActivation()` no longer calls `KeepADBService.sync()` through `afterChange()` right after `watcher.start()` already failed, avoiding a duplicate refusal log and a stray background-start toast when Keep-Alive is enabled.
  - `KeepADBFixedPort.requestActivation()` now returns the synchronous skip reason (including `REASON_NO_WATCHER`), and `KeepADBProfiles.requestFixedPort()` propagates it so profile tiles display the fixed-port refusal toast instead of failing silently.
  - `KeepADBServiceStartActivity.finishWithSync()` also cancels any pending refusal hint queued by a debounced toggle right before the foreground sync.
  - `KeepADBService.start()` wraps `ApplicationContext` with `KeepADBLocaleHelper.wrapContext()` when resolving the refusal toast string so Android 12/12L honors the in-app locale, and reuses a static main-looper `Handler`.
  - Expanded `KeepADBBackgroundStartHintTest` to cover `KeepADBFixedPort.requestActivation()` with `REAL_WATCHER`, `KeepADBProfiles.requestFixedPort()` propagating `REASON_NO_WATCHER`, foreground-running suppression without spending cooldown, queued duplicate refusals, and the exact cooldown boundary.

## [1.16.19] - Unreleased

### Fixed
- Scoped the tile-trampoline suppression of the refused-background-start hint toast and added a rate limit (#1103). Previously `KeepADBServiceStartActivity` suppressed the toast globally for five seconds via `KeepADBService.suppressBackgroundStartHint(5000)`, which also swallowed hints for unrelated refused starts (widget, automation) during that window. Now `KeepADBService.cancelPendingBackgroundStartHint()` bumps a generation counter so only hints already queued during the trampoline's own tap are dropped on purpose, while subsequent unrelated refusals still show their hint. Repeated refusals are rate-limited to one toast per 30 seconds (`BACKGROUND_HINT_COOLDOWN_MS`), and `KeepADBFixedPort`'s watcher calls `KeepADBService.start(app, false)` so the background-start toast cannot overlap the fixed-port refusal toast. Covered by `KeepADBBackgroundStartHintTest`.

## [1.16.18] - Unreleased

### Fixed
- Android 14+: a Quick Settings tile tap now starts the Keep-Alive watcher again (#1099). Android refused the foreground-service start from the tile (`ForegroundServiceStartNotAllowedException`) unless KeepADB was exempt from battery optimization, so Keep-Alive only ran once the app was opened. When no instance is in the foreground and KeepADB is not exempt, the main tile collapses the panel into the new invisible `KeepADBServiceStartActivity` when the watcher should run, and the profile tile does so on every activation, because a profile may turn Keep-Alive on as well. The activity syncs the service from the foreground and finishes. On a locked device the tile starts that activity instead of `unlockAndRun`, because Android 14 ignores a collapse from the unlock continuation; the activity is not shown over the lock screen, asks for the unlock itself if it is resumed early (#586), and only then enables or activates, dropping the action when a newer explicit decision was made (#1022). This also fixes the profile's force confirmation not appearing after an unlock from the tile. With the exemption, or below Android 14, the panel behaves as before. Any other refused background start (widget, automation) logs `background_start_not_allowed` and shows a toast that names the exemption (new string `keep_alive_background_start_refused_toast`, all locales); no toast while an instance already runs.

## [1.16.17] - Unreleased

### Added
- The first page of the full setup assistant offers **Import settings** before the steps start (#1093; single-step flows are unaffected). It reuses the Settings backup's picker, validation, confirmation and apply path (#1001) through `KeepADBSettingsBackupController`, which gains an import-only constructor and a package-visible `startImport()`; no second format, no storage permission. After a confirmed import the first page is rebuilt and every later step reads the stored values, so the imported ones are the baseline and "Next" writes nothing over them. Canceling the picker or the confirmation, or a rejected file, changes nothing and does not mark the assistant closed. The page states that only the supported settings in the file are restored and that an import never turns on Wifi-ADB, Keep-Alive or webhook sync and never grants the system permission (new string `onboarding_import_hint`, all locales). Covered by `OnboardingSettingsImportTest`.
- The settings import's file read no longer keeps a closed screen alive: the worker thread holds only a `Read` job, `destroy()` detaches it, and a recreated screen resumes the one in-flight read of the same file instead of starting a second; a read superseded by a pick of another file is detached at once (#1093 review; also applies to the Settings card).

## [1.16.16] - Unreleased

### Added
- Profile switches, part b of #1068: the fixed TCP port (#1069) as a profile option (`profile_<slot>_fixed_port`). The profile screen enables it only while the global risk confirmation exists and the fixed-port key is paired (`KeepADBProfiles.isFixedPortAvailable`); otherwise it is disabled with a hint and a button to the Settings fixed-port card. Turning it on shows the approved fixed-port warning with the profile's name and asks for the port number to be typed; the confirmation is stored with Save as `profile_<slot>_fixed_port_confirmed` = `<port>:<global confirmation id>:<consent generation>`; the dialog accepts it only if this token is still the one it showed when it opened. The new never-reset counter `fixed_port_risk_confirmation_id` grows with every global confirmation, so a port change or a revoked global confirmation (also after a new one) invalidates every profile confirmation; turning the option off forgets it. A profile with the fixed port and no timer shows a dismissable, non-blocking warning.
- The profile tile never asks for a confirmation. After the switch-on was applied it calls `KeepADBProfiles.requestFixedPort`, which goes through `KeepADBFixedPort.requestActivation` (watcher first, every policy check, the guard before `tcpip:`) only with a valid profile confirmation. A profile guard rides along to the last check before every `tcpip:`: the option must still be on and the stored confirmation still the one captured at "on", so an import or a saved "off" during discovery stops it (`NOT_ALLOWED`). Otherwise, or while the port may not open (feature off, locked, network, Wifi-ADB), the profile stays on without the fixed port and a toast gives the reason. The lock-screen unlock gate of the tile (#586) and the fixed-port lock precondition both stay. The explicit profile off closes the port through the existing teardown on every Wifi-ADB off. No automatic return after a reboot.

### Security
- The settings backup carries the profile's fixed-port option but never a confirmation: `profile_<slot>_fixed_port_confirmed` has no backup rule, and an import removes any stored one and bumps `profile_fixed_port_consent_generation`, so a confirmation given in an open profile screen and not yet saved is void too; after an import the option shows as needing confirmation (owner decision 2026-12-02).

## [1.16.15] - Unreleased

### Fixed
- The fixed-port teardown warning no longer stays until the next reboot when the port is closed by other means after the key is gone (#1089, seen on the CUBOT P60 after "Delete key & disable" and `adb usb`). While a failed teardown is recorded and no fixed-port key exists, the minute service heartbeat calls `KeepADBFixedPort.recheckWithoutKey` on the fixed-port executor, which uses the new `FixedPortEngine.recheckWithoutKey` (the engine's key-less probe, shared with `teardown`). Only `TEARDOWN_OK` (ECONNREFUSED on every address) clears "may be open", the warning card and the notification; an open or unclear port keeps everything. It never sends AUTH or any ADB command, and does nothing while a key exists (the no-blind-retry rule for revoked keys stays). The same re-check runs when the main screen or the Settings fixed-port card is shown (`app_resume`), so it also works without a running service.

## [1.16.14] - Unreleased

### Added
- Profile switches, part a of #1068: up to three user-configured profiles, each with its own Quick Settings tile (static slots `KeepADBProfileTileService$Slot1..3`, protected by `BIND_QUICK_SETTINGS_TILE`). A profile has a name and a bundle of KeepADB's own options: Keep-Alive on/off/unchanged, an optional Wifi-ADB timer (a new profile suggests the default duration, "No timer" shows an explicit warning), an optional force mode and Webhook Sync on/off/unchanged. A tap on an inactive profile turns Wifi-ADB on through the manual toggle path exactly like the main tile (new manual source `profile`; no network gate, the same untrusted-network exemption, Keep-Alive re-enables only where the protection level allows); with a timer the switch-on is the timer's start. The bundle (Keep-Alive, Webhook Sync, ending a running force mode or timer when the profile has none, the active marker and the force confirmation) is applied only after the write of exactly this activation went through, also when it was debounced (`KeepADB.setEnabled` and `KeepADBTimer.start` overloads that report the final result of the intent); a rejected, failed or superseded activation changes nothing and keeps a running timer. A tap on the active profile is the explicit off (Wifi-ADB off, which ends timer and force mode; no snapshot or restore). Only one profile is active at a time, the one activated last; it becomes inactive when Wifi-ADB goes off by any path: KeepADB's own off writes, the network-policy off, any "on" request that finds Wifi-ADB off (a new session), every read that finds it confirmed off, process start, and the content-triggered `KeepADBWidgetRefreshJob`, which now also runs while a profile is active (independent of Keep-Alive).
- Enabling a profile on a locked device goes through `unlockAndRun` like the main tile (#586); the continuation is dropped after a newer explicit decision (#1022). The off stays immediate.
- A tile whose profile is not set up opens the new profile screen (`ProfileActivity`) instead of acting. The screen explains every option and offers "Add tile to Quick Settings" (`StatusBarManager.requestAddTileService` on Android 13+, short manual instructions below). Settings gains a "Profile switches" row.
- Profiles are part of the settings backup (`profile_<1-3>_label|keep_alive|timer|force|webhook`, strictly validated; names follow the screen's rule: trimmed, not empty, at most 30 characters, otherwise the file is rejected). The active profile is run-time state, is not exported and is cleared in the import's commit.

### Security
- A profile never starts the force mode by itself: a profile with a force duration opens the force dialog with its warnings, preselected with that duration, after the switch-on; `KeepADBForceDialog` stays the only caller of `KeepADBForceMode.activate` (#763 contract unchanged).
- The protection level, trusted and blocked networks are not part of a profile: no existing setting maps to a per-tap change without bypassing the trust model.

## [1.16.13] - Unreleased

### Fixed
- Home warning card titles no longer break in the middle of a word on narrow screens (#1090, seen on a 720 px wide CUBOT P60 in German: "Keep-Aliv / e ist einge / schränkt"). `KeepADBWarningRow` now also moves the action below the title when the room next to it would split a word (`breaksWord`), not only when the title needs more than two lines; the title (`view_home_warning.xml`, `view_force_warning.xml`) hyphenates (`hyphenationFrequency="normal"`) when even the full width is too narrow for a long word. Wide screens look the same.

## [1.16.12] - Unreleased

### Added
- Fixed TCP port on the endpoint surfaces, Phase 2b of #1069: while the fixed port is active and verified, the home screen, the notification, every widget size (control widget and overview), the Quick Settings tile and the "Connect a computer" dialog (`adb connect <ip>:<fixed port>`) show the fixed port as the primary endpoint, marked "TCP (unencrypted)" (a status label only, owner decision 2026-12-02). Narrow places (tile subtitle, small widgets, compact overview) show the short marker "Port 5555 · TCP" and always speak the full label to TalkBack. Each render reads the active state and the port in one snapshot, so the port and its label never disagree. While it is not active every surface is unchanged.
- Webhook: while the fixed port is active, the WLAN event gains `fixed_endpoint` and `fixed_transport: "tcp-unencrypted"` right after `endpoint`; `endpoint` stays the TLS Wifi-ADB endpoint and `contract_version` stays 2 (additive fields, existing receivers keep working). The event id covers the fixed endpoint; without it the event is byte for byte unchanged. A fixed-port change is reported even when the Wifi-ADB endpoint is unchanged: the deduplication includes the fixed endpoint, and a change that happens while a POST with the old state is in flight is sent after that POST.
- Home warning card for a failed fixed-port teardown (the port may stay open until the phone restarts; it reuses the text of the teardown notification), shown for as long as the port may be open (it cannot be closed or muted and disappears only when a teardown succeeds or after a reboot), counted as a security warning, leading to the fixed-port settings.

### Documentation
- New `docs/fixed-port.md` with the trade-offs (unencrypted TCP vs. TLS 1.3, stored dedicated key, 7-day pairing expiry, OEM loopback caveats, Android 12 reboot dialog); README, SECURITY.md and `docs/trusted-networks.md` no longer claim TLS for every ADB session; webhook contract updated.

## [1.16.11] - Unreleased

### Added
- Opt-in fixed TCP port, Phase 2a of #1069: an advanced, default-off "Fixed TCP port" card in Settings with a strictly validated port (1024-65535, default 5555). Switching it on needs a global risk confirmation with the approved warning and three required boxes (traffic unencrypted, key stays on the device, port only in trusted Wi-Fi unless "All Wi-Fi networks" is confirmed separately), then a guided one-time pairing of the Keystore key through Android's "Pair device with pairing code" dialog and a notification reply (`KeepADBFixedPortPairService`, which pairs the persistent key and sends no command; the ephemeral grant flow is unchanged). Activation runs off the main thread, only on a user action, never from the lock screen and never by itself after a reboot, and only while Wifi-ADB is on in a trusted Wi-Fi: a trusted access point always; a trusted name or "All Wi-Fi networks" (the latter only with its own confirmation) only on a Wi-Fi whose password protection is known. Open Wi-Fi and captive portals always block it, unknown security fails closed outside trusted access points (Android 11 never reports the security, so there only trusted access points allow it), and the force mode does not count. The watcher service is started during the user action and must run in the foreground, and the "may be open" marker must be saved, before anything is sent; lock state, feature switch, Wifi-ADB and the network policy are checked again before every `tcpip:` attempt and once more after the TLS handshake, immediately before the service request is written (`FixedPortEngine.activate` and `FixedPortClient.sendOverTls` take a go-ahead callback, new reason `NOT_ALLOWED`). A failed activation keeps the TLS Wifi-ADB running, records the reason and offers "Re-pair" when the pairing is no longer accepted. "Delete key & disable" cancels a running pairing (stale replies and results are rejected and their key is deleted; pairing and deletion run on one key thread; from the request until the deletion is done no pairing starts or is accepted, so the deletion never removes a newer key), closes the port (best effort), deletes the key and only then forgets the pairing and the confirmations; a failed deletion keeps a visible "cleanup required" state with a retry. It tells the user to remove the paired-devices entry. A pairing attempt deletes its new key on every unsuccessful exit, unchecked exceptions included.
- Teardown (`usb:`) of the fixed port whenever Wifi-ADB is switched off through KeepADB (app, tile, widget, shortcut, notification, automation, Wifi-ADB timer, the untrusted/open-network policy) or in Android's own settings (content observer, before any recovery or stop), when Wi-Fi is lost, when the network stops allowing the port (network callbacks and the minute heartbeat), and when the user switches the feature off. While the port may be open the Keep-Alive service runs to watch the network and does not stop before the teardown settled. "Port may be open" is cleared only by a successful teardown or a reboot; a failed teardown keeps it, posts a warning notification and is not retried automatically.

### Security
- None of the new fixed-port keys is in the settings backup, so an import never restores a fixed-port confirmation; the key itself stays in the Android Keystore only.

## [1.16.10] - Unreleased

### Added
- Core engine for the opt-in fixed TCP port, Phase 1 of #1069; no UI, setting or visible change yet. A dedicated RSA-2048 key in the Android Keystore under one fixed alias (never in SharedPreferences, files, Android backup or the settings export); the ephemeral self-pairing key stays memory-only. A hard-crippled ADB client that can only open the adbd services `tcpip:<port>` and `usb:`, over TLS with the paired key or over classic plain-TCP ADB with `A_AUTH` token signing (`NONEwithRSA` over `DigestInfo(SHA-1) || token`); a rejected key ends the attempt and the public key is never offered, so Android's "Allow USB debugging?" dialog is not raised. Strict port validation (1024-65535, default 5555), loopback first with fallback to the LAN IPv4 address, the dropped connection after the adbd restart treated as normal, an active check that the fixed port accepts the key before it counts as active, a `usb:` teardown that counts as done only once every address actively refuses the port (a timeout leaves it possibly open), and a result model (active, activation failed with reason, teardown ok, teardown failed with the port possibly still open). A failure never turns Wifi-ADB off.

### Changed
- The TLS 1.3 client signs its CertificateVerify for a Keystore key without explicit PSS parameters: the Keystore rejects `setParameter` and already signs with salt length 32 (device result of #1075). Software keys keep the explicit parameters.

## [1.16.9] - Unreleased

### Testing
- Added the `keystoretest/` spike module from #1075 as a reference for #1069: a separate APK that checks Android Keystore RSA signing (ADB auth `NONEwithRSA` over the SHA-1 DigestInfo, PSS and SHA256withRSA signing) and key survival across reboots. The device findings that PSS must be signed without `setParameter` and that the client certificate must be self-built are recorded in #1075; the module code predates them and does not test those two paths (see the class comment). Gradle includes it only with `-PkeystoreTest`; regular builds, CI, releases and F-Droid are unchanged. `CONTRIBUTING.md` explains how to build and remove it.

## [1.16.8] - Unreleased

### Documentation
- Repository cleanup: outdated material moves to `docs/archive/` instead of being deleted (`res/img/screenshots_v1.4.4/` to `docs/archive/screenshots-v1.4.4/`, the P60 fresh Wi-Fi device test, the #523 language/hard-code report and the #539 multi-transport design note). All German documents, archived ones included, are translated into English per the language policy; `docs/trusted-networks-measurement.md` stays in place. Links, the `docs/README.md` index and code comments that cite the measurement archive ("Addendum 3/5") follow.

## [1.16.7] - Unreleased

### Fixed
- "Connect a computer" opened from the setup assistant follows a replaced or lost endpoint while it stays open, like the home screen (follow-up of the #1080 review, #1081).

## [1.16.6] - Unreleased

### Documentation
- README: Android 12/12L forget “Always allow on this network” on every reboot (AOSP `AdbKeyStore` bug, fixed in Android 13), so Android asks once after each boot. No app can answer that dialog. An earlier request (before the first unlock, or right at unlock) was tested on a CUBOT P60 and brings nothing: SystemUI closes a dialog shown behind the keyguard, and the dialog after the unlock comes no sooner. Documentation only (#1074).

## [1.16.5] - Unreleased

### Changed
- "Connect a computer": while the screen does not hide addresses, `adb pair` shows the device's Wi-Fi IPv4 address and `adb connect` the live endpoint; otherwise, or without a known value, the placeholders stay. A copy button next to each command copies exactly the text shown (flagged sensitive under the existing rule). New string `connect_help_copy_pair` in all languages (#1066).

## [1.16.4] - Unreleased

### Documentation
- New `docs/oem-setup.md` and a short README note on manufacturer checks that block the one-time `WRITE_SECURE_SETTINGS` grant: Xiaomi/Redmi/POCO need “USB debugging (Security settings)”, some OnePlus/OPPO builds reject the grant with a `GRANT_RUNTIME_PERMISSIONS` exception. Written as user reports with sources, without claimed workarounds beyond what is reported (#1067).

## [1.16.3] - Unreleased

### Fixed
- The recovery pulse no longer restarts a listening adbd when mDNS misses the device's own service. Unless the discovery's own loopback scan completed (the regular fallback skipped it within its 60 s scan cooldown, was cut short, or only probed the port of an earlier adbd session), one scan that ignores the cooldown, and waits for a scan that is still running, runs right before the pulse, and the pulse waits for it. Scans of other or replaced discoveries never count. The pulse cooldown limits how often this happens; without a listener the pulse still runs as before (#1072).

## [1.16.2] - Unreleased

### Documentation
- `CONTRIBUTING.md` explains that device tests must turn Keep-Alive off in the app before toggling `adb_wifi_enabled` from a shell. `am force-stop` does not stop the automation while the Quick Settings tile is added, because SystemUI restarts the process and Keep-Alive re-enables Wireless debugging. Intended behavior, no code change (#1073).

## [1.16.1] - Unreleased

### Testing
- CI caches Robolectric's `android-all` runtime jars (`~/.m2/repository/org/robolectric`), keyed on the Robolectric version and the SDK levels the tests request. An intermittent download failure no longer turns the whole test run red once the cache is warm (#1063). No app change.

## [1.16.0] - 2026-11-29

### Changed
- **Stable release:** version `1.16.0` (versionCode 309) with the code of `1.15.27` (`v1.15.27-beta.2`). The version code is above every beta (296, 308), so beta installations update. No code or behavior change.

### Documentation
- Version references name `1.16.0` as the first stable release of the open Wi-Fi setting (#997) and the automation interface (#998), instead of the never publicly released `1.15.0` (`SECURITY.md`, `docs/defaults.md`, `docs/trusted-networks.md`, `docs/automation.md`, `KeepADBAutomation` Javadoc).
- `docs/automation.md` names the real settings path for the event journal: Settings → Diagnostics & Maintenance → Export diagnostics.
- Store note `changelogs/309.txt` (replaces 308) summarizes the changes since `1.14.1` and now leads with the changed defaults and the removed Copy button.
- Store description: the periodic webhook refresh reads "15 min to 24 h", matching the whole-hour labels of #1035.

## [1.15.27] - Unreleased

### Changed
- **Register transactions extracted (#1054):** the update and delete transactions of `KeepADBRegisterClient`, their outcome recording and the episode re-attempt's endpoint probe moved into `RegisterTransactions`. They still run only from the client's register executor tasks, take the client's class monitor for every state read and commit (through package-private `...Locked` callbacks), and send no request inside it; generation, executor and monitor stay owned by the client. `KeepADBRegisterClient` shrinks from 954 to about 760 lines (637 → about 500 code lines). The source contracts scan both files. No behavior, wire-format, timing or persisted-key change.

### Documentation
- Store note `changelogs/308.txt` carries the unchanged summary since 1.14.1 (it replaces 307).

## [1.15.26] - Unreleased

### Fixed
- **IPv6-only Wi-Fi recognized before the first network callback (#1056):** `KeepADBService.isWifiConnected` fell back to the IPv4-only `getWifiIpAddress` while network tracking was not yet authoritative, so an IPv6-only Wi-Fi read as "no Wi-Fi" in that window and the setup assistant's self-pair step refused to start. The fallback now also accepts an active network with a Wi-Fi transport; an authoritative "no Wi-Fi" from the network callback still wins.

### Documentation
- Store note `changelogs/307.txt` carries the unchanged summary since 1.14.1 (it replaces 306).

## [1.15.25] - Unreleased

### Changed
- **Home screen split into section controllers (#1048):** `MainActivity` (1,374 → 460 lines) keeps the lifecycle, the main and Keep-Alive switches and the coordination of its sections, following the `KeepADBTimerSection` pattern. `HomeWarningsController` holds the warning cards, the force card, the security triangle, the feedback bar with undo, mute choice, timeout and swipe, the expanded state and their saved state; `HomeStatusController` the Keep-Alive waiting detail (`KeepAliveWaitingDetail`, `resolveKeepAliveWaitingDetail`, moved from `MainActivity`), the status model, the details dialog and the status actions; `HomeEndpointSection` the endpoint row, its copy action and the listener and transport-overview generation tokens; `HomeWebhookCard` the webhook panel and its copy buttons. No text, layout, accessibility or behavior changes.
- **Fewer allocations per refresh (#1048):** the periodic refresh no longer rebuilds the Keep-Alive line's tap target (theme lookup, accessibility delegate), the status reason's delegate while the explanation is unchanged, or the endpoint row's copy label.

### Documentation
- Store note `changelogs/306.txt` carries the unchanged summary since 1.14.1 (it replaces 305).

## [1.15.24] - Unreleased

### Changed
- **Shared programmatic UI kit (#1051):** `KeepADBUiKit` holds the panel, status badge, responsive title line (stacked at font scale ≥ 1.3 or below 360 dp), primary/secondary/plain buttons, fold toggle and one rounded `dp()`. The network list and the setup assistant build with it; the nine private `dp()` copies delegate to it. Truncating and ceiling copies now round, so a few spacings move by at most one pixel on fractional densities; nothing else in layout, styling, TalkBack or masking changes.
- **Network list split (#1051):** `NetworkListRenderer` (1,083 → 673 lines) keeps the list composition; `NetworkListDialogs` holds the access-point and Wi-Fi-name dialogs, the lift-name-block confirmation and the outcome toasts; `NetworkListViews` the status texts, badges, spoken lines and view wrappers. The band of an address is still only computed in the renderer (`bssidLine`). The assistant-mode flag stays: it carries real differences (no single-line badge, no title ellipsis in the assistant).
- **Setup assistant steps split (#1051):** `OnboardingPermissionsStep` and `OnboardingNetworkStep` are top-level classes; `OnboardingSystemPermissionHelp` holds the three ways to the system permission (on-device self-pairing with progress and result, WebUSB browser guide, USB command line) with their fold and self-pairing state, saved and restored with the step. `OnboardingActionSteps` keeps the shared row builders and the status word.

### Documentation
- Store note `changelogs/305.txt` carries the unchanged summary since 1.14.1 (it replaces 304).

## [1.15.23] - Unreleased

### Changed
- **`KeepADBPreferences` split into focused classes (#1050):** 1,169 → 475 lines. `WebhookUrlCodec` holds the webhook URL validation and authority stripping (pure functions); `PendingWebhookCleanupStore` the #317/#368 FIFO of pending cleanups with its legacy `StringSet` migration; `KeepADBPreferencesMigrations` the #904 privacy split, the #997 open-network default and the removal of obsolete keys (#764, #956, #958, #960); `WebhookReportPrefs` the report snapshot, the #893 last success, the #923 dispatch marker, the #868 failure episode and the fixed #866/#960 retry series; `KeepADBRuntimeMarkers` the per-boot restart-on (#1027) and last-port (#1030) markers. The display masks (`maskWebhookUrlForDisplay`, `maskEndpointForDisplay`, `maskHostForDisplay`) moved to `KeepADBPrivacy`, which owns `isAppMasked`; the plain `maskWebhookUrl` callers use `KeepADBUrlRedaction.forDisplay` directly. The preferences file, every key, default, stored format and the migration order in `KeepADBApplication` are unchanged. The side-effecting setters (`setKeepAliveEnabled`, `setRegisterWebhookEnabled`, `setRegisterWebhookUrl`) stay where they are: moving them would only spread the same side effects over their many callers.

### Documentation
- Store note `changelogs/304.txt` carries the unchanged summary since 1.14.1 (it replaces 303).

## [1.15.22] - Unreleased

### Changed
- **Settings layout split into card layouts (#1052):** `activity_settings.xml` (1,092 lines) includes `view_settings_webhook`, `view_settings_privacy`, `view_settings_misc`, `view_settings_automation`, `view_settings_backup` and `view_settings_diagnostics` (now 336 lines). With the includes expanded, the view hierarchy, every id and every attribute are identical to before; only comments moved. The webhook and privacy cards are split as well, beyond the four the issue names, to reach its size target.
- **One automatic re-enable decision in the service (#1052):** the content observer and the keep-alive heartbeat share `autoEnableBlock()` (trust first, then the #496/#536 readback backoff) and `handleAutoEnableResult()` (permission hint on a missing grant, #795 log otherwise). Their logs, diagnostics events, sources and refreshes are unchanged.
- **Recovery pulse stage helper and `PendingToggle` (#1052):** both locked pulse stages run through `runPulseStage()`, which re-checks the pulse token and the guard inside the write lock (#309) and keeps the #582 readback inside the write's `SecurityException` catch; the five pending-toggle fields that always moved together are one immutable `PendingToggle`. Lock scopes, `Settings.Global` writes and readbacks, and diagnostics are unchanged.

### Documentation
- Store note `changelogs/303.txt` carries the unchanged summary since 1.14.1 (it replaces 302).

## [1.15.21] - Unreleased

### Fixed
- **No leaked dialog windows (#1047):** the multi-reason mute choice on the home screen and the default-duration choice in Settings are tracked and dismissed in `onDestroy()`, like the other dialogs, so rotation or `finish()` while they are open no longer leaks their window.
- **Last webhook success matched against the sanitized URL (#1047):** `getWebhookLastSuccessAt` compared the owner of the success with the raw stored URL; a legacy value with blanks (or other parts the sanitizer drops) hid its own success. It now compares with `getRegisterWebhookUrl`, as every other reader does.

### Changed
- **Code hygiene (#1047):** Settings uses `KeepADBBuildFlags.isDebugBuild` instead of its own copy; the onboarding self-pair step uses `KeepADBService.isWifiConnected` instead of the deprecated `ConnectivityManager.getAllNetworks()`; the muted-warnings row is wired once in `onCreate()` instead of on every `onResume()`. `KeepADBPreferences` reads through its `prefs(Context)` helper everywhere and every direct accessor answers its default for a null context (`getWebhookLastReportStatus` then answers "never"). No preference key, default or user-facing text changes.

### Documentation
- English source policy: the German class Javadoc of `KeepADB` and the "Sonstiges" layout comments are translated. Store note `changelogs/302.txt` carries the unchanged summary since 1.14.1 (it replaces 301).

## [1.15.20] - Unreleased

### Changed
- **Register client split into focused components (#1049):** `KeepADBRegisterClient` (1,546 lines) keeps the operation generation, the single register executor, the class monitor, the report snapshot and the two transactions; the POST retry series moved to `RegisterRetrySeries`, the #562/#576 endpoint-loss DELETE gate to `UnavailableDeleteBackoff`, the deferred withdrawals (#317/#707/#923/#934 flush, queueing, due decision, resource key) to `PendingCleanupCoordinator`, the send paths and the transport seam to `RegisterTransport`, and the listener/notification/widget refresh to `RegisterStateNotifier`. Series and gate are only touched under the client's monitor; the coordinator's flush and the seam send only from the executor, outside it, and neither takes a lock of its own (the coordinator's pure preference bookkeeping, queueing, dropping and the due check, may run under the monitor). The lock order (`KeepADBEndpointCoordinator` before the client, never the reverse), wire format, retry timings, backoff schedule, failure episode and #923 dispatch-marker semantics are unchanged. `saturatingAdd` is shared with `PendingCleanupRetryRepository` instead of duplicated.
- **Typed transport result instead of side channels (#1049):** `HttpTransport` returns a `TransportResult` (`ok`, `outcome`); the global `lastTransportOutcome` / `noteTransportOutcome()` side channel is gone, so a deferred cleanup DELETE can no longer leak its outcome into the report it runs before. The flush returns the due entries it left to the transaction instead of filling the unsynchronized static `entriesLeftToTransaction`.

### Fixed
- **"Report now" decides and dispatches under one monitor acquisition (#1049):** the tap read "nothing running" under the monitor, released it and dispatched afterwards, so a report or an endpoint loss in between could make it answer STARTED for a request it did not cause. It now joins a report that started meanwhile, running or already finished (`JOINED`), and answers `NO_ENDPOINT` without a request when an endpoint loss superseded the endpoint it read. `setRegisterStateListener` and `clearRegisterStateListener()` are synchronized like the conditional clear.

### Documentation
- Store note `changelogs/301.txt` carries the unchanged summary since 1.14.1 (it replaces 300; this refactor has no user-visible change).

## [1.15.19] - Unreleased

### Fixed
- **Settings webhook header: "save the URL first" instead of "enter a valid URL" (#1045):** since #1034 the header switch enables only the saved URL. With nothing saved but a valid URL typed into the field, the refusal said "Please enter a valid HTTP/HTTPS URL", which suggested the typed URL was wrong. It now says to tap "Save URL" (new `settings_webhook_error_save_first`, all 19 languages); an empty or invalid field keeps the old message, and the draft is never rewritten. Found by Codex review round 2 of #1044 (P3).

### Documentation
- Store note `changelogs/300.txt` carries the unchanged summary since 1.14.1 (it replaces 299; this fix is too small for the 500-character note).

## [1.15.18] - Unreleased

### Documentation
- Store note `changelogs/299.txt` (495 characters) summarizes the user-visible changes since 1.14.1, now with the webhook switch in Settings and the copy buttons on the home screen; it replaces the note for 298.

### Changed
- **Home: copy buttons for the webhook URL and the last reported endpoint (#1036):** while Webhook Sync is on, the home panel shows one row per fact (`webhook_status_url`, `webhook_status_endpoint`, `webhook_status_last`, split from the former three-line `webhook_status_hint` in all 19 languages; the hint text remains for "not set up" and "off"). The URL row and the endpoint row each have a 48dp copy button (`webhook_copy_url_action`, `webhook_copy_endpoint_action`). The URL is copied complete, as stored; the endpoint as `host:port` only (an IPv6 literal bracketed). A tap copies the real value while the screen stays masked; the clip is **not** flagged sensitive (maintainer decision in #1036). No button appears for "none yet" or "deregistered"; a deregistered state shows no endpoint even if a value is left over. A tap copies exactly the value of the row as rendered, not a newer one stored meanwhile (Codex review round 1). Each copy logs a `user_action` / `copy` event without the value; below Android 13 a "Copied" toast (`webhook_copy_done`) confirms it. All six `activity_main` layout variants get the rows.
- **Settings: webhook switch and status in the section header (#1034):** the "Webhook & Endpoint Sync" card shows its state and its switch while collapsed. Below the title row (the only row that expands the card) there is a one-line status, "Not set up …", "Webhook Sync is off …" or "On · last reported: <time>" (new `settings_webhook_header_status_on`, all 19 languages; the time words are shared with the home panel through `KeepADBWebhookStatusText`), and then the "Enable Webhook Sync" switch in the Keep-Alive style. It is the only switch: `KeepADBWebhookForm` drives it through the same validated enable path, and the form's own switch row is hidden in Settings (the setup assistant keeps it). The header switch changes only the enabled state: it turns on the saved URL and leaves an unsaved draft in the field alone ("Save URL" stores a new one and turns sync on, as before); the assistant's switch still enables what is typed. Without a saved URL the enable is refused, and the card opens so `settings_webhook_error_missing_url` and the focused URL field are visible. While Settings is open, a report finishing in the background updates the status line (`KeepADBRegisterClient` listener, cleared only by its owner on pause) (Codex review round 1). The layout follows the Impeccable design review posted in #1034.
- **Periodic refresh: whole hours in the interval labels (#1035):** the hour-based choices read "Every hour", "Every 4 hours (default)", "Every 12 hours" and "Every 24 hours" in all 19 languages instead of "Every 59 minutes", "Every 3 hours 59 minutes" and so on. The timing is unchanged (59 min, 3 h 59 min, 11 h 59 min, 23 h 59 min, still pinned by `KeepADBPeriodicReportTest`), as are the stored ids and the backup format. README, `docs/webhook-register.md` and `docs/defaults.md` now explain the one-minute offset: a refresh lands before a receiver's expiry window of the same length runs out (#976). A new test fails if any language mentions the 59 minutes again.

## [1.15.17] - Unreleased

### Documentation
- Store note `changelogs/298.txt` summarizes the user-visible changes since 1.14.1, now with the "Timer" button and 24 h; it replaces the notes of the unreleased candidates before it.

### Changed
- **Timer: one "Timer" button, and 24 h (#1032):** the home card's timer row had "On for 1 h" / "Off in 1 h" (a one-tap start with the default duration) and a chevron for the list. Both are replaced by one "Timer" button (`timer_action_open`, with the timer icon and a chevron) that always opens the duration list; the one-tap start is gone. The list gains **24 h** (`KeepADBTimer.Duration.HOURS_24`, `timer_duration_24h` in all languages), which starts at the 24 h cap. "+1 h" is now offered on the home row and in the notification only while a whole hour still fits under the cap (`KeepADBTimer.extendable`, shared with `extend()`): otherwise a 24 h timer showed it a moment after the start, and a tap added only the seconds that had passed (Codex review round 1). The Settings picker, the launcher shortcut and the settings backup accept 24 h too. The setting "Timer default duration" stays, renamed "Timer shortcut duration": it is what the launcher shortcut "Wifi-ADB with timer" starts. Removed strings: `timer_start_default`, `timer_limit_default`, `timer_choose_duration`. README, `docs/timed-wifi-adb.md`, `docs/defaults.md` and the F-Droid description are updated.
- **Running timer: "No limit" is now "Timer off" (#1033):** the button next to "+1 h" (`timer_action_no_limit`) is renamed in all 19 languages, in README and in `docs/timed-wifi-adb.md`. Its behavior is unchanged: the timer ends and Wifi-ADB stays on with no end time.

## [1.15.16] - Unreleased

### Fixed
- **Self-pairing: cancel now stops a grant that is still connecting (#1038):** "Cancel" only set a flag, which the pairing and grant connections never read while they were connecting, negotiating TLS or waiting for adbd's `CNXN`; a cancelled attempt could still send `pm grant`. The new `Cancellation` closes the socket in use, and the grant client decides under the cancel's lock whether to start the command (`startCommand()`), so a cancel before that point keeps `OPEN` from ever being written. The lock is never held across I/O: a cancel from the main thread returns at once even while a write is stuck, and the retry pause ends with the cancel. A cancel after the command started ends the attempt as `GRANT_UNCONFIRMED` instead of `CANCELLED`, because the command may have reached adbd. Service destruction cancels the same way instead of waiting for the 20 s connection deadline. The permission check after every attempt is unchanged (audit F-01, 2026-11-21; Codex review round 1).
- **Self-pairing: a failing extra pairing listener no longer ends the attempt (#1039):** KeepADB tries the most recently announced pairing service first. Only a refused connection used to move on to the next candidate; any TLS or protocol error ended the attempt with "pairing failed", so a stale or broken listener, or a local app announcing its own, could hide the real dialog. `SelfPairSession.pairFirst()` now moves on after every failure before the code is confirmed, each try with a fresh TLS and SPAKE2 exchange, at most `MAX_PAIR_CANDIDATES` (4) services per attempt and honoring a cancel between tries. A wrong code still ends the attempt at once, and so does any failure after the encrypted PeerInfo went out (`AdbPairingClient.ConfirmationSentException`): from then on the peer can check the code and a lost answer may hide a rejection, so another candidate would be a second guess (audit F-02, 2026-11-21; Codex review round 1).

### Security
- **Self-pairing: stricter TLS Certificate parser (#1040):** `Tls13Channel.parseCertificate()` used to skip each certificate entry's extension block as opaque bytes, so a block too short for an extension header was accepted. The client offers no extension a server may answer per certificate entry, so every non-empty block is now rejected with `IOException`. No authentication bypass existed: the bytes were part of the signed transcript (audit F-03, 2026-11-21).

### Documentation
- Store note `changelogs/297.txt` summarizes the user-visible changes since 1.14.1, now including the self-pairing fixes; it replaces the note for 296, which belonged to the unreleased 1.15.15 candidate (published only as `v1.15.15-beta.1`) and is removed.

### Testing
- **Negative tests for the self-pairing TLS 1.3 client and the pairing header (#1041):** `ScriptedTls13Server` runs a real TLS 1.3 handshake with the app's own key schedule and record cipher and breaks exactly one thing per test: a duplicate, missing or reordered handshake message, a corrupt CertificateVerify signature, a signature over the client's context string, a scheme that was not offered, a bad Finished MAC, a key share off the curve or in compressed form, a plaintext record after the handshake keys, an encrypted ChangeCipherSpec, and a protected record without content type. A test without fault pins the harness itself. Each test asserts the exact guard that fires. `AdbPairingClientTest` adds wrong version and type, empty, negative, oversized and truncated packets, each with its exact message, plus the largest allowed length as the other side of the bound. Every guard was removed once on its own, and each removal turned its test red.

## [1.15.15] - Unreleased

### Documentation
- Release preparation for versionCode 296: the store note `changelogs/296.txt` summarizes all user-visible changes since 1.14.1. It replaces the note for 295, which belonged to the unreleased 1.15.14 candidate and is removed.
- `full_description.txt` is back under F-Droid's 4000-character limit (3688 characters). It now names the automation interface, the settings backup and "Turn off on open Wi-Fi".
- Documentation check before a stable release (CONTRIBUTING.md): store texts, this changelog, the links in README and `docs/` and the Settings paths quoted there were checked against this commit.

## [1.15.14] - Unreleased

### Fixed
- **Endpoint found again when adbd stops announcing it (#1030):** on the CUBOT P60 and the S20, adbd stops announcing `_adb-tls-connect._tcp` over mDNS after a while although its port stays open, so KeepADB showed "Address not found" until Wifi-ADB was restarted (#1027). `KeepADBPortFallback` now starts 1.5 s after mDNS found nothing: it first sends ADB's `CNXN` to the port remembered in this boot (`last_adb_port`, stored with the boot counter whenever an endpoint is found) and otherwise scans loopback ports 30000-65535 with the self-pairing scanner (`LoopbackAdbScan`, #962), at most once a minute and never twice at the same time. A port counts only when it answers with `STLS`, only when exactly one port does, and only when it is also reachable on the device's own Wi-Fi address, which is what gets reported. While the fallback runs, the recovery pulse and the overall discovery timeout wait, because the pulse would restart adbd on a new port; a fallback without result lets both run as before. Test constructors keep the fallback off so discovery tests never scan the build machine. Codex review: a deferred pulse keeps its three-second window before the timeout even when the fallback ends between pulse and timeout, and only the winning delivery remembers a port. A local app that fakes the `STLS` answer can make KeepADB report a wrong port, and a computer that connects there could talk to that app (the adb host does not verify the server certificate; second Codex review); the same trust level as a faked mDNS announcement; documented in `SECURITY.md` as the maintainer's decision.

## [1.15.13] - Unreleased

### Fixed
- **"No Wi-Fi connection" while on Wi-Fi (#1027):** with Wifi-ADB on and the device on Wi-Fi but no endpoint found, the home screen and the widget said "No Wi-Fi connection". They now say "Address not found", and Home offers **Restart Wifi-ADB** with an explanation. Cause on the CUBOT P60 and the S20: adbd stops announcing `_adb-tls-connect._tcp` over mDNS, KeepADB's only discovery path, and the automatic recovery pulse only runs with Keep-Alive. The restart (`KeepADBRestart`) is an ordinary manual off and, after one second, a manual on through the same path as the main switch, so every usual rule applies (a running timer or Force mode ends, the on is the user's decision); the on is dropped when a newer explicit decision was accepted meanwhile (`KeepADB.explicitIntentGeneration`). An earlier version reused the guarded recovery pulse; four Codex reviews of #1029 kept finding network, timer and exemption edge cases, so the maintainer chose the plain manual toggle. A restart disconnects a connected computer briefly and changes the port, so it is never done automatically without Keep-Alive. The owed on is stored (`restart_on_pending_at`, Codex review): if the process dies during the pause, the next process start finishes the restart within 60 seconds and only in the same boot (boot counter stored with it; an unreadable counter drops it, second Codex review); any manual decision clears the record in every process, so a newer decision always wins. The store note 294 mentions the fix.

## [1.15.12] - Unreleased

### Fixed
- **Plugin variables in MacroDroid and Tasker (#1026):** the fire receiver now also answers through the host's completion intent (`net.dinglisch.android.tasker.extras.COMPLETION_INTENT`), which MacroDroid waits for exclusively and Tasker uses as well; hosts without one still read the ordered-broadcast result (Automate, Tasker and MacroDroid all pass one). With a completion intent the ordered reply is only `RESULT_CODE_PENDING`, finished through `goAsync()` before the completion is sent, so each action ends exactly once (Codex review). Residual risk (second Codex review, accepted after device tests): `PendingResult.finish()` is no delivery barrier, Android may defer it while preference writes are pending, so a host could see the completion before PENDING; on the devices the PENDING reply always finished first (4–6 ms ahead of the completion) with Tasker 6.7.9 and Automate, and MacroDroid ignores the ordered reply. The completion intent comes from the sender, so `KeepADBTaskerPlugin.completionIntent` accepts only an explicit, enabled, exported receiver of another app that requires no permission (no borrowing of KeepADB's permissions, Codex review), sends it only as a broadcast and strips URI grant flags, selector and clip data; otherwise KeepADB answers through the ordered broadcast.
- The action edit screen requests a 15 s timeout (`REQUESTED_TIMEOUT`). Without it Tasker set the action's timeout to *None*, sent an unordered broadcast and never read the variables. Actions saved before must be opened and saved once (documented in `docs/automation.md`).

### Testing
- Devices, 2026-11-19: Tasker 6.7.9 on the S20 (status ok three times in a row, `rejected_token` with `%errmsg` after a new token, a newly added action gets the 15 s timeout), MacroDroid on the P60 (`ok`, then `rejected_token`, before the fix the variable stayed empty), Automate on the S20 (it passes a completion intent too; `R=ok`). Fire intents of Tasker and MacroDroid were captured with a local probe build (not committed).

### Documentation
- `docs/automation.md`: how the result returns, the re-save note, MacroDroid has no plugin conditions, device results with Automate, Tasker 6.7.9 and MacroDroid. `SECURITY.md`: completion-intent handling.

## [1.15.11] - Unreleased

### Fixed (second Codex review of PR #1025)
- The plugin receivers no longer crash when a foreign ordered sender passes initial result extras that fail to unparcel. `KeepADBTaskerPlugin.publish` sets the result code first and, if writing `%kadb_*` into the sender's extras throws, replaces them with fresh extras that carry only the variables, so the outcome still arrives.

### Testing
- Receiver-level regression tests send real ordered broadcasts with unreadable initial extras (a parcel with an unknown value type) to both receivers, with a valid and with an unreadable plugin bundle; a fixture test proves the extras really fail on first access. Without the fix three of them crashed.

## [1.15.10] - Unreleased

### Added
- **Tasker/Locale condition plugin (#999, second part, versionCode 291):** "Wifi-ADB is on" and "Wifi-ADB is on and its address is known" as plugin conditions (Tasker: *State → Plugin → KeepADB state*). The exported `KeepADBPluginConditionReceiver` (`QUERY_CONDITION`) answers through `KeepADBTaskerPlugin.query`, which reads the state with a B1a `STATUS` request (`KeepADBAutomation.process`), so no second security path exists: satisfied/unsatisfied, unknown while the interface is off or for an invalid bundle. The conditions need no token (decision Q5); the saved token only adds `%kadb_ip`/`%kadb_port`, and a stale one is counted as a rejection and drops them without breaking the condition. `KeepADBAutomation.Response` gains `endpointKnown` (Wifi-ADB on and an endpoint known, whatever the token), which the broadcast reply does not expose. The exported `KeepADBPluginConditionEditActivity` is the action edit screen in condition mode with the same caller checks.
- **`REQUEST_QUERY` on changes:** `KeepADBWidget.refreshAllState`, the funnel of every state and endpoint change, now calls `KeepADBTaskerPlugin.requestQueryIfChanged`, which sends the data-free Locale broadcast only while the interface is on and only when (Wifi-ADB on, endpoint known) differs from the last announcement. The manifest declares Tasker, MacroDroid, Automate and Locale in `<queries>` so the broadcast reaches them on Android 11+ and the edit screen can show their names.

### Fixed (Codex review of PR #1025)
- Switching the automation interface on or off now resets the `REQUEST_QUERY` state (`KeepADBTaskerPlugin.onInterfaceSwitched`); switching on announces the current state at once, so a host that got "unknown" while the interface was off queries again even if nothing else changed.
- The plugin receivers no longer leave the host's initial result code in place when the intent's bundle fails to unparcel: `fireFromIntent` returns a failure with `invalid_config`, `queryFromIntent` returns unknown, and any other exception still sets a failure/unknown code before the ordered broadcast ends.

### Changed
- Polled status reads (`KeepADBAutomation.process(..., polled = true)`, the condition) throttle their "accepted" journal line like untokened requests, at most one per 10 s; a B1a `STATUS` with the token is still logged every time.
- The plugin edit screen keeps the selection as an id string so one screen serves both modes; contract tests now expect three exported receivers and eight exported components.

### Documentation
- `docs/automation.md` and `SECURITY.md` describe the condition, `REQUEST_QUERY` and the `<queries>` entries. 7 new strings in all locales. The Fastlane note for 291 repeats the 290 text.

## [1.15.9] - Unreleased

### Added
- **Tasker/Locale action plugin (#999, first part, versionCode 290):** KeepADB can now be added as a plugin action (Tasker: *Plugin → KeepADB action*) instead of typing intent names and the token. The new `KeepADBPluginEditActivity` (exported, `EDIT_SETTING`) offers Wifi-ADB on, off or toggle, Keep-Alive on or off, and "only read the status"; KeepADB inserts the current token into the saved configuration itself, and the two "off" requests store no token. `KeepADBPluginFireReceiver` (exported, `FIRE_SETTING`) decides nothing: `KeepADBTaskerPlugin.fire` validates the bundle (version, request id, token type and length, foreign host keys ignored) and passes request and token to `KeepADBAutomation.process`, so the opt-in, the token check, the network protection, flood damping and the rejection counter are the B1a ones. Tasker runs the action synchronously and gets `%kadb_result`, `%kadb_state`, `%kadb_keep_alive` and, only with a valid token, `%kadb_ip`/`%kadb_port`; any result other than `ok` fails the action with the result in `%errmsg`. A disabled interface does nothing and returns `disabled`; an invalid bundle returns `invalid_config` and writes a throttled journal line. The protocol constants are copied from the Locale API and `TaskerPlugin.java`; no library.
- **Edit screen safeguards (maintainer decision Q9, 2026-11-19):** the screen names the calling app (label and package, `getCallingPackage()`), saves nothing without one or while the interface is off (it then links to the Automation card via the new `SettingsActivity.EXTRA_FOCUS_AUTOMATION`), and asks again before saving for any app other than Tasker, MacroDroid, Automate or Locale. A warning explains that the token is stored in the automation app and its backups, exports and shared tasks.

### Changed
- The "Create a new token?" dialog now says that saved KeepADB plugin actions need to be opened and saved once again (all locales).
- `KeepADBAutomationTest`: the manifest contract now expects two exported receivers (automation and plugin fire), and the token-reader guard lists `KeepADBPluginEditActivity`, which hands the token to the host on purpose.

### Documentation
- `docs/automation.md` describes the plugin, its variables and the token storage risk; `SECURITY.md` covers the two new exported components and the residual risk that a known host package name is not checked against a signature; README mentions the plugin. Device tests with Tasker, MacroDroid and Automate are still open. The Fastlane note for 290 replaces "automation for Tasker, MacroDroid and Automate" with "automation and a Tasker plugin" within the 500-character limit.

## [1.15.8] - Unreleased

### Fixed
- An unlock continuation of the tile or a launcher shortcut no longer overrides a newer explicit decision (#1022, versionCode 289). A tap that asks for "on" on a locked phone waits for the unlock (#586); `KeepADBToggleGate.enableStillWanted` used to re-read only the state, so after "on" and an explicit "off" from another surface while the unlock prompt was showing, the old tap still switched Wifi-ADB on. `KeepADB` now counts the explicit decisions `setEnabled` accepts from manual sources (`explicitIntentGeneration`); the tile, the "Toggle Wifi-ADB" shortcut and the timer shortcut capture it at the tap and skip the continuation when it changed (`after_unlock reason=newer_intent` in the journal). Keep-Alive and other automatic requests do not count, so they never cancel a tap. The self-pairing cleanup writes like a manual source but is not the user's decision, so it does not count either (Codex review of #1024). A second continuation after a first one that enabled skips the same way. The Fastlane note for 289 shortens "Fixed: quick double toggles." to "Fixed: toggle races.", which covers #1019 and #1022 within the 500-character limit.

## [1.15.7] - Unreleased

### Testing
- **No real network in register tests (#1020, versionCode 288):** `KeepADBRegisterClientResetRule` now starts every test with `OFFLINE_TRANSPORT`, which refuses each register request at once without a socket or a DNS lookup; a test that needs a transport still sets its own fake. A probe on the default transport showed that `SettingsActivityTest` sent a real DELETE to the webhook URL it saves (`100.111.111.21:50829`): on CI the unreachable address ran the 2000 ms connect timeout into the 2000 ms drain of the rule and failed the drain at random (run 44428326877); on a machine on the tailnet the request reached the real register server and marked the device inactive. `KeepADBNotificationWebhookStatusTest` (`fake.url`) and `KeepADBWidgetApi30Test` (`register.example`) made real DNS lookups the same way. Four test classes also called `resetHttpTransport()` in their `@After`, which runs before the rule drains, so a request still queued went out through the real transport; those calls are gone (the rule resets the transport after the drain). `KeepADBRegisterClientTest` keeps its loopback servers on purpose. The new regression test proves the offline transport by its outcome (`error=OfflineTestTransport`) and waits up to 5 s, so it cannot flake on a slow runner itself (Codex review of #1023). No app change; the Fastlane note for 288 repeats the 287 text.

## [1.15.6] - Unreleased

### Fixed
- Two quick toggles right after an "off" no longer leave Wifi-ADB on (#1019, versionCode 287). A direct "on" after an "off" waits `MANUAL_REENABLE_GAP_MS` (100 ms) while `adb_wifi_enabled` still reads 0, so a second toggle in that window used to request "on" again. The new `KeepADB.desiredOnForToggle` (MainActivity switch, tile, widget, "Toggle Wifi-ADB" shortcut) and the automation `WIFI_ADB_TOGGLE` treat a still-pending manual "on" (`KeepADB.isManualEnablePending`) as on, so the second toggle cancels it. A pending automatic intent does not change what a toggle means. The unlock continuation of the tile and the launcher shortcut (`KeepADBToggleGate.enableStillWanted`, #586) uses the same rule, so two taps on a locked phone no longer request "on" twice and skip the re-enable gap (Codex review of #1021); a continuation overriding a newer explicit "off" from another surface is pre-existing and tracked in #1022. The Fastlane note for 287 adds "Fixed: quick double toggles." to the 286 text.

### Documentation
- `docs/automation.md` after a device test with Automate 1.53.2 on the s20 (Android 13): the Automate example is marked as checked (reply with `request_id` received by a *Broadcast receive* started first); a newly installed or force-stopped KeepADB receives no broadcasts until it is opened once (Android's stopped state); `adb shell am broadcast` puts the token into logcat via the adb daemon, so test only on your own device and replace the token afterwards. Tasker and MacroDroid remain unchecked.

## [1.15.5] - Unreleased

### Added
- Automation interface (#998, versionCode 286): automation apps (Tasker, MacroDroid, Automate, `adb shell am broadcast`) control KeepADB with explicit broadcasts to `KeepADBAutomationReceiver`, the only exported receiver. Actions `de.hohnepeople.keepadb.action.WIFI_ADB_ON`, `WIFI_ADB_OFF`, `WIFI_ADB_TOGGLE`, `KEEP_ALIVE_ON`, `KEEP_ALIVE_OFF`, `STATUS`; extras `token` and `reply_package`; reply `de.hohnepeople.keepadb.action.RESULT` (`request`, `result` = `ok`/`rejected_token`/`rejected_network`/`failed_permission`/`failed`, `wifi_adb`, `keep_alive`, and `ip`/`port` only with a valid token), sent only to the named package. The contract is public and additive-only from here (`docs/automation.md`).
- Settings → Automation: opt-in switch with a risk dialog, the access token masked until "Show", "Copy" (clipboard marked sensitive), "New token" with confirmation, the number and time of rejected requests, and a link to the setup guide. 18 new strings in all 19 locales.
- Optional request extra `request_id` (up to 128 characters), echoed unchanged in the reply so a client can match replies to its own requests; never logged (Codex review of #1018).

### Security
- Decisions of 2026-11-18 (grilling session on #998): the interface is off by default and ignores every request while off (no reply, a journal line only). Everything that can switch something on needs the token (32 bytes from `SecureRandom`, Base64url, generated on the first enable, kept when switched off, compared with `MessageDigest.isEqual`); turning off and the on/off status need none. A rejected token is counted, without lockout. A Wifi-ADB "on" needs a connected Wi-Fi whose network allows an automatic enable, re-checked by an `EnableGuard` inside the toggle lock, and works on a locked phone. Requests use the new manual source `KeepADB.SOURCE_AUTOMATION`: written at once, Keep-Alive respects an automation "off", a running timer ends and an "off" ends Force mode; unlike a tap an automation "on" records no untrusted-network exemption (`KeepADBUntrustedShutdown`), its "off" still ends one. The token and the switch are not in the settings backup (`KeepADBSettingsBackup` exports only ruled keys), the diagnostics journal or webhook payloads; a source contract test pins which classes read the token. SECURITY.md has a new "Automation interface" section.
- Flood damping (Codex review of #1018): requests without a valid token (any installed app can send them in a loop) write at most one diagnostics line per kind every `FLOOD_WINDOW_MS` (10 s), the next line carrying `suppressed=N`, and the rejection counter is kept in memory and saved at most once per window (the first rejection at once; Settings flushes the rest before showing it; `KeepADBPreferences.recordAutomationRejections`). Token-authorized requests are never throttled.

### Fixed
- The Settings text and the risk dialog no longer claim that untrusted, open and sign-in Wi-Fi networks are always blocked: an automation "on" follows the Protection settings like Keep-Alive (Force mode, "Turn off on open Wi-Fi" off and the previous "All Wi-Fi networks" setting are exceptions). Reworded in all 19 locales; `docs/automation.md` and SECURITY.md list the exceptions (Codex review of #1018).

### Documentation
- `docs/automation.md` (contract, examples for Tasker, MacroDroid, Automate and adb), README, `docs/README.md`, `docs/defaults.md` (`automation_enabled` off), `docs/settings-backup.md` (not included), `docs/timed-wifi-adb.md` (an automation request ends a timer). The Fastlane note repeats the summary since 1.14.1 and now names the automation interface.

## [1.15.4] - Unreleased

### Fixed
- Timer start (#1016, versionCode 285): a start inside the manual re-enable gap after an off is debounced (`SCHEDULED`); when that delayed write is then rejected or refused, `KeepADB.applyNow` calls `KeepADBManualToggle.onTimerStartFailed`, and `KeepADBTimer.onDelayedStartFailed` restores the previous state as #1009 does for an immediate failure (a preference write under the monitor; alarm, service and surfaces follow on the main thread). Only the start's own state is undone; a start superseded by a newer intent stays that intent's business (a manual off ends the timer), now pinned by a test. Journal: `timer ... cancelled result=<outcome> delayed [previous_kept]`.

## [1.15.3] - Unreleased

Follow-ups from the reviews of #1000 (versionCode 284). The Fastlane note repeats the summary since
1.14.1; these are fixes to the still unreleased timer.

### Fixed
- Widget (#1007): the Keep-Alive tile shows the stored setting that a tap flips (`KeepADBWidgetState.keepAliveSetting`); with only a timer running it reads "Off" instead of "On" before and after the tap. The status line and the overview row keep the effective state (maintainer decision: no new string).
- Timer end notice (#1008): any manual on, the trust prompt's "Allow" included, now cancels a posted "Wifi-ADB off – timer ended" (`KeepADBTimer.onManualOn`, called by `KeepADBManualToggle` before `KeepADB` takes its lock).
- Timer start (#1009): a start whose switch-on was rejected or refused (`WRITE_REJECTED`, `SECURITY_EXCEPTION`, not only a missing permission) restores the previous state, so no timer waits and ends with an "off" notice for something that never came on; a timer that was already running keeps its deadline. A superseded start is left to the newer intent. Journal: `timer ... cancelled result=<outcome> [previous_kept]`.
- Self-pairing (#1010): a self-pairing "on" settles no outstanding timer switch-off in the write hook, consistent with `onManualToggle`; a self-pairing "off" the readback confirms still settles it (Wifi-ADB is off). The setup currently writes only "off".
- Timer deadline (#1013): with Wifi-ADB already off at the deadline, a debounced automatic enable still pending from KeepADB's own recent write could switch it back on (stored Keep-Alive on) or roll the intent back to "on" (guard abort). `KeepADB.recordTimerOffIntent` now drops a pending automatic "on" and issues a fresh intent token (`KeepADBToggleState.supersedeIntents`) while the off is owed; pending manual intents and pending "off" intents stay. Journal: `toggle_attempt timer_expiry superseded ... reason=timer_off_owed`.
- Timer home row (#1012): the waiting text names the reason the home status resolves (no Wi-Fi, untrusted, open or unreadable network, paused retries, or "switching on"); `timer_status_waiting_reason` and `timer_waiting_reason_switching` in all 19 locales replace `timer_status_waiting`.
- Diagnostics (#1014): `settleShutdown` no longer logs `shutdown_pending result=SUPERSEDED` for an obligation that is already settled; `docs/diagnostics.md` lists the `timer_off_settled` and `timer_off_owed` events.

### Testing
- `KeepADBTimerContractTest` (#1011) pins the `isKeepAliveEffective` reads of every Keep-Alive decision site and that the write hook under the `KeepADB` monitor stays a pure preference write. The debounced timer-off drop branch in `KeepADB.applyNow` is pinned by a test (#1014), and its dependency on `recordTimerOffIntent` running first is documented. Each regression test was checked red without its fix; the tests that pin the other side of a rule (a manual off, a pending timer off, a self-pairing off, the `SECURITY_EXCEPTION` start, which the permission rollback already covered) stay green by design.

## [1.15.2] - Unreleased

### Added
- Wifi-ADB timer (#1000, versionCode 283): Wifi-ADB on for 15 min, 30 min, 1 h, 2 h, 4 h or 8 h, then off. Entry points: "On for 1 h" with a duration chevron below the home switch ("Off in 1 h" while Wifi-ADB is already on without a timer), the new launcher shortcut "Wifi-ADB with timer" (`KeepADBTimerShortcutActivity`, unlock required on a secured locked device, like the toggle shortcut) and the default duration under Settings → Other (`timer_default_duration`, default 1 h, part of the settings backup). While it runs, the home row shows "Off at … · … left" (or "waiting for a trusted Wi-Fi") with "+1 h" and "No limit"; the notification counts down and offers "Off now" and "+1 h" (unlock required). "+1 h" adds an hour to the time left, capped at 24 h left.
- `KeepADBTimer` is a temporary Keep-Alive overlay: `KeepADBPreferences.isKeepAliveEffective` (stored setting or running timer) now decides every keep-alive path (service, boot, endpoint coordinator, untrusted shutdown, trust prompt, self-pairing cleanup, widget state); the stored setting is never written. Network rules are unchanged; the timer holds only where Keep-Alive would. The end is an explicit "off" (`SOURCE_TIMER_EXPIRY`), so a Keep-Alive that is on waits for the next deliberate "on"; between the deadline and the processed end the effective Keep-Alive is off, so a late alarm cannot lead to a re-enable. Any other manual on/off ends the timer (`KeepADBManualToggle`). The end is stored in one commit with the "off" intent and an outstanding switch-off (`timer_shutdown_pending`) that suppresses Keep-Alive and is retried by every driver, an alarm and the next process start until a readback shows Wifi-ADB off, so a crash or a rejected or delayed write cannot leave it on (Codex review); a failed manual off while a timer runs leaves the same obligation (with the "off" intent asserted again even when a reboot already switched Wifi-ADB off), a manual on or a confirmed off (the timer's own delayed write included) clears it, and the end notice waits until the off is confirmed. "No limit", and an end while Wifi-ADB was already off, stop a service that only the timer needed. The timer's off and its intent are written only while still owed, checked under the `KeepADB` monitor, so a manual on that settled the obligation is never switched off again. "Allow" on the trust prompt keeps a running timer (maintainer decision after the review). Reboot with time left continues the timer; an end while the phone was off is finished by the boot receiver before Keep-Alive is evaluated (Wifi-ADB stays off); an untrustworthy clock ends it (fail closed). One-time silent end notice (`KeepADBTimerNotice`, auto-removed after 1 h). Diagnostics journal events `timer`.
- `KeepADBDeadline`: the wall/monotonic clock rules, fail-closed cases and rebind detection extracted from `KeepADBForceMode`, shared by Force mode and the timer; Force mode behaviour unchanged by the extraction.

### Changed
- Force mode (#1000, deliberate change of the #763 rules): while it runs, the status notification is coloured red on its own high-importance channel ("Force mode on – protection off", countdown) with "Off now", "End force mode" and "+1 h" (last, so One UI cuts it off first). "+1 h" (`KeepADBForceMode.extend`, only from the notification receiver, unlock required) adds an hour to a running limited mode, capped at 30 days remaining; it never starts the mode or makes it unlimited, and a stored budget above 30 days reads as damaged. Every manual "off" of Wifi-ADB now ends Force mode as well (journal reason `manual_off`); the self-pairing cleanup's off does not.
- Notification channels: the status channel moves from `keepadb_endpoint` (low importance) to `keepadb_status` (default importance, silent), plus `keepadb_force_active` (high, silent) and `keepadb_timer` (default, silent), so KeepADB's notifications sit among the alerting ones instead of at the bottom. Each new Force episode alerts once more on the same notification id. While a timer holds Wifi-ADB the status text omits the stored "Keep-Alive: off". The old channel is deleted once unused; changes users made to it do not carry over.
- A hidden status notification stays visible while a timer runs, as it already did for Force mode.

### Removed
- The notification's "Copy" action (#951) and its receiver path `ACTION_COPY_ENDPOINT`; copying stays on the home screen's endpoint row. A tap on a card posted before the update does nothing.

### Documentation
- New `docs/timed-wifi-adb.md`; README, `SECURITY.md`, `docs/trusted-networks.md`, `docs/defaults.md`, `docs/diagnostics.md`, `docs/settings-backup.md`, the docs index and the F-Droid description cover the timer, the Force mode notification and extension, the channels and the removed Copy action. 35 new strings in all 19 locales; `notification_action_copy` removed.

## [1.15.1] - Unreleased

### Added
- Settings backup (#1001, versionCode 282): a new **Settings → Settings backup** card exports the settings to a file the user picks (`ACTION_CREATE_DOCUMENT`) and imports one (`ACTION_OPEN_DOCUMENT`); no storage permission, nothing uploaded. `KeepADBSettingsBackup.RULES` is the single list of exported keys: protection level, trusted access points and legacy names, blocked networks, the network rules, the privacy switches, notification and display options, the periodic-refresh options and, unless the user picks "Without webhook URL", the webhook URL. Never exported: the Keep-Alive switch, the webhook on/off state, Force mode and other run-time state, histories, diagnostics, the app language and widget settings (keyed by widget IDs that a reinstall changes); the export reads only rule keys, so a secret such as an automation token cannot reach the file. The export dialog says the file names the user's networks and, optionally, the webhook URL. The file is versioned JSON (`format: keepadb-settings`, `version: 1`); the export validates its own output with the import parser and drops leftover name fields of lifted blocks.
- Strict import: the whole file (at most 256 KiB) is validated before anything is written. Unknown keys are ignored; a wrong format, another version, a wrong type or value, or inconsistent trusted or blocked entries reject the file with its own message and change nothing. After a confirmation with the number of trusted access points and blocked networks, every managed key is replaced in one commit (keys missing from the file return to their defaults). A file without a webhook URL keeps the stored webhook; a different URL replaces the stored one only while synchronization is off and no withdrawal is outstanding (`KeepADBRegisterClient.hasOutstandingWithdrawal`), then stays off until the user turns it on and re-seeds the Settings URL field; otherwise the file's URL is left out and the import says so, so URL changes keep going through the webhook settings' withdrawal rules. Blocked addresses and names must be in the blocklist's canonical form; other network names may contain any character the app accepted. A failed write to storage still reconciles the in-memory values and is then reported, not shown as success; a new pick supersedes an earlier read and its confirmation; a changed refresh interval reschedules the pending refresh alarm. The import marks the protection level and privacy switches as initialized so the one-time migrations keep the imported values, refreshes notification, widgets and warnings, applies the privacy switches to the screen and to a posted "new Wi-Fi" notice (`KeepADBNetworkTrustPrompt.applyNotificationPrivacy`), and re-evaluates the shutdown rules, which can only turn Wifi-ADB off. It never grants a permission and never turns Wifi-ADB or Keep-Alive on. The diagnostics journal records export and import outcomes without file contents. 25 new strings in all 19 locales.

### Documentation
- New `docs/settings-backup.md`; README, `SECURITY.md`, `docs/defaults.md`, `docs/webhook-register.md` and the docs index describe the backup, what it contains and its limits.

## [1.15.0] - Unreleased

### Added
- "Turn off on open Wi-Fi" (#997, versionCode 281), a new switch in the "Automatic behavior" section of the Protection page. While Keep-Alive runs, KeepADB turns Wifi-ADB off, and does not recover it, while the phone is on a Wi-Fi without secure password protection (security tier open: open, Enhanced Open, WEP; Android 12+) or Android reports a captive portal (`NET_CAPABILITY_CAPTIVE_PORTAL`), trusted access points and the legacy "all networks" setting included. `KeepADBOpenNetwork` reads both; `KeepADBTrustedNetwork.evaluateCurrent` answers the new decisions `OPEN_NETWORK` and `CAPTIVE_PORTAL` below Force mode and above every list, so automatic recovery stops there, and `KeepADBUntrustedShutdown` enforces the rule even while "Turn off on untrusted Wi-Fi" is off. Force mode overrides it; a session switched on manually in KeepADB keeps its exemption, which (because the rule needs no readable identity) is also recorded on an unreadable access point as `?` and then covers this rule only: an exempt session falls back to the list decision (`KeepADBTrustedNetwork.evaluateCurrentWithoutOpenRule`), so "Turn off on untrusted Wi-Fi" still applies to it. No trust prompt is raised for an open-network block (`KeepADBNetworkTrustPrompt`), since trusting cannot lift it. An unreadable or unknown security type is not treated as open; Android 11 detects captive portals only. Home and both widgets name the reason ("Keep-Alive paused: insecure Wi-Fi or sign-in page"); the shutdown notice has its own text; the diagnostics journal records `decision=open_network` or `decision=captive_portal` without network names. Seven new strings in all 19 locales.

### Changed
- Default of the new rule: on for new installations, off for existing ones. `KeepADBPreferences.migrateOpenNetworkShutdown` stores it once in `KeepADBApplication.onCreate` before anything else writes (nothing stored yet = new installation); the privacy-split migration ignores the new key when it detects a new installation.

### Documentation
- README, `SECURITY.md`, `docs/defaults.md` and `docs/trusted-networks.md` describe the rule, its default, precedence, manual exemption, Force mode and the Android 11 limit.

## [1.14.3] - Unreleased

### Documentation
- README: new "Why KeepADB?" section (#996, versionCode 280). It compares KeepADB with WADBS (`wireless-adb-switch`), WADB and LADB by purpose and required privilege, each taken from the project's own README, and lists KeepADB's privilege model (one-time `WRITE_SECURE_SETTINGS` grant for switching Wifi-ADB, no root, no Shizuku; other permissions only for individual features), Keep-Alive recovery, network protection and setup without a PC. No negative claims about other projects.
- README: tip for the random Wifi-ADB port. A paired computer can find the phone with `adb mdns services` (`_adb-tls-connect._tcp`); current platform-tools (checked with 37.0.0, `ADB_MDNS_AUTO_CONNECT` defaulting to `adb-tls-connect`) reconnect to it on their own.
- README: "Why KeepADB?" also names automation through Webhook Sync (current Wifi-ADB endpoint pushed to the user's own receiver, optional periodic refresh). README only, no version change.
- README: fork notice in the License section. Forks are welcome under the license, under a different app name and icon.
- Store note `280.txt` also carries the 1.14.2 changes (self-pairing notifications on the lock screen, `SECURITY.md`), since F-Droid shows only the note of the released versionCode.

## [1.14.2] - Unreleased

### Fixed
- The self-pairing notifications (progress, code entry, completion) now follow the "Hide on the lock screen" switch (#993, versionCode 279): they were posted without going through `KeepADBLockScreen`, so the switch had no effect on them. `KeepADBSelfPairServiceTest` covers the option on (progress and completion notification `VISIBILITY_SECRET`) and off.

### Documentation
- Documentation no longer dates removals and renames to the unpublished 1.13.0 (#990): `SECURITY.md`, `docs/defaults.md` and `docs/trusted-networks.md` name 1.14.1, the first public release that contains them (developed as 1.13.0). `docs/design/` and the per-candidate headings of this changelog stay as they are.
- `SECURITY.md` brought in line with 1.14.x (versionCode 278): self-pairing is described as running against the device's own `adbd` (loopback only), with conditional best-effort cleanup, leaving a paired-device entry behind and not checking network trust; the WebUSB and USB `adb` routes name their USB-debugging prerequisite and the resulting ADB authorization of the computer, which "Always allow" keeps after disconnecting; the lock-screen section names the launcher shortcut and widgets (no lock guarantee); the block rule is limited to "outside Force mode"; the feedback link's URL parameters, including the report type, are listed. The reporting section no longer points to GitHub private vulnerability reporting, which is disabled for the repository, and describes the feedback form instead.
- New store screenshots (#991): the ten images in `fastlane/metadata/android/en-US/images/phoneScreenshots/` were retaken with the signed 1.14.1 release on Android 17 (API 37, 1080×2400) in one consistent system look (roteson.de wallpaper, red Material You palette, dark mode, demo status bar at 12:00). New in the set: the home screen with both widgets and the self-pairing code entry in the notification; demo leftovers such as `AndroidWifi` and the `10.0.2.2` webhook URL are gone. Metadata only, no version change; F-Droid shows them with the next stable release.

## [1.14.1] - 2026-11-17

### Added
- Home screen webhook hint (#981, versionCode 275): while Webhook Sync has no valid URL or is switched off, the Webhook panel no longer disappears. It says so (without showing a saved URL) and offers a text button, "Set up Webhook Sync" or "Open Webhook Sync", that opens the Webhook card of Settings (`SettingsActivity.EXTRA_FOCUS_WEBHOOK`). Once Webhook Sync is set up and on, the panel shows the status as before. Four new strings in all 19 locales.

### Fixed
- The self-pairing completion notification no longer gets stuck on "Pairing and granting the permission…" (#985, versionCode 276). When the foreground notification was still deferred, detaching the service queues a post of the notification the service last showed (Android 16 `ActiveServices`), and that could overwrite the completion text posted right after it. The service now hands the completion notification to `startForeground` before it detaches. Found on the emulator (Android 16) in the run that switches Wifi-ADB off again; the setup assistant always showed the right result.
- Self-pairing no longer switches Wifi-ADB off after the grant when it was already on before the run started (#982), for example while a computer is connected over Wireless debugging. The run notes the state when it starts; if it was on (or unreadable), no cleanup claim is recorded and Wifi-ADB stays on. Exceptions keep the cleanup: an earlier run of the same boot found it off within the last 30 minutes and nothing was granted since (a cancelled or killed first try), or that run's cleanup claim is still pending.

### Testing
- `KeepADBWidgetLifecycleTest.aProcessStartWatchesTheSettingAgainWhenAWidgetIsPlacedAndTheJobIsGone` failed once on CI but never locally (#989): the widget placement's background report could be recorded after the test cleared the transport, and was then counted against `KeepADBApplication.onCreate()`. The test now lets the placement settle first, the same fix as in `71a83f30`. Test-only, so the APK and versionCode 277 are unchanged.

### Documentation
- Release-preparation bump (versionCode 277): the store note `277.txt` summarizes the user-visible changes since the stable 1.11.0, leading with on-phone setup, the removed USB-ADB area and webhook retry options, and the new notification privacy default. `full_description.txt` now names the setup assistant and the main-screen warning for the background-location step (the closable card left in #764) and the main-screen webhook hint (#981). `README.md` describes the home-screen webhook hint. `CONTRIBUTING.md` makes the release documentation check its own `versionCode` bump, with the store note covering everything since the last stable release.

## [1.14.0] - Unreleased

### Added
- On-device system permission setup by self-pairing (#962): on Android 11+, Step 3 of the setup assistant ("Permissions › System permission") leads with "Grant on this phone", runs an ephemeral loopback TLS 1.3 + SPAKE2 pairing session using a six-digit pairing code entered via notification reply, grants `WRITE_SECURE_SETTINGS`, switches Wifi-ADB back off when started for setup, and discards its in-memory pairing key afterwards (Android's paired-devices entry can be removed separately).
- Browser-based setup guidance and command sharing (#961): directly underneath self-pairing, Step 3 offers the two computer alternatives in order — first `keepadb.roteson.de/setup` (WebUSB setup in Chrome or Edge, with a "Open developer options" shortcut), then manual USB `adb` with a "Share command" action.
- Opt-in periodic webhook refresh (#976, based on work by `@inaciopestana`): adds a "Periodic refresh" switch (default off) and interval selector (`15 min`, `30 min`, `59 min`, `3 h 59 min` default when enabled, `11 h 59 min`, `23 h 59 min`) to the webhook settings card. Hour-based intervals subtract 1 minute so refreshes land ahead of external expiry windows. While Keep-Alive, Webhook Sync, and Periodic Refresh are enabled, `AlarmManager.setAndAllowWhileIdle` re-sends the active Wifi-ADB endpoint on that schedule and joins any in-flight POST instead of duplicating requests.

### Changed
- Updated `home_warning_system_text` across all 19 locales, `README.md`, and `fastlane/metadata/android/en-US/full_description.txt` to explain granting `WRITE_SECURE_SETTINGS` directly on the phone, via `keepadb.roteson.de/setup` in Chrome or Edge, or manually over USB with `adb`.
- Updated `settings_webhook_retry_subtext` across all 19 locales to clarify that scheduled refreshes only run when turned on in the webhook card.

### Documentation
- Added a prominent `Highlights` overview near the top of `README.md` for self-pairing, WebUSB browser fallback (`keepadb.roteson.de/setup`), USB `adb` fallback, periodic webhook refresh (`@inaciopestana`), launcher shortcuts, widgets, Protection/Force mode, and privacy switches, and updated `SECURITY.md`, `full_description.txt`, and `fastlane/metadata/android/en-US/changelogs/273.txt` (`versionCode 273`).

## [1.13.0] - Unreleased

Block 1 of 1.13.0: five small fixes and additions to the entry points. Block 2 (versionCode 264 and
265): the USB-ADB feature area (#956) and the webhook retry options (#960) are removed. Block 3
(versionCode 266 and 267): the home screen: the security advice (#958), the warning rows (#963), the
status split into a state, a reason and an action (#957), copying the endpoint (#951) and the help
for connecting a computer (#952). Block 4 (versionCode 268): the Protection page (#959): the
Network card of Settings becomes one row that opens its own page, and the "Also trust by Wi-Fi
name" switch is gone. Block 5 (versionCode 269 and 270): one name per thing across the app, the docs and
the store texts (#965), the privacy eye on the tablet and wide-window layouts (#971), and the
centered 800dp content column on sub-pages (#975).
The version carries a minor bump (approved by the
maintainer, because a feature of the public 1.11.0 disappears); later blocks of 1.13.0 keep the
name and raise only the code.

### Added
- **Launcher shortcuts (#954):** a long press on the launcher icon offers "Toggle Wifi-ADB",
  "Wi-Fi networks" and "Settings", in this order (`res/xml/shortcuts.xml`, `android.app.shortcuts`
  on `MainActivity`). The toggle starts the new `KeepADBToggleShortcutActivity`: no UI, not exported,
  no confirmation, toggle source `shortcut` (manual, so it writes at once like the tile). It follows
  the shared click semantics (`KeepADB#desiredOnForClick`), so unlike the tile it also switches
  off while Wifi-ADB is on but disconnected. It enforces what the tile enforces: an enable
  on a device behind a secure lock waits for `KeyguardManager#requestDismissKeyguard` and a
  cancelled unlock toggles nothing, a disable is immediate (#586), the continuation after an unlock
  derives the state again and never disables, and a missing `WRITE_SECURE_SETTINGS` or a rejected
  write shows the tile's toast. `NetworkListActivity` and `SettingsActivity` stay unexported (the
  launcher starts a shortcut with the identity of the publishing app). `android:targetPackage`
  must be the real application id, so the debug build overlays the file
  (`app/src/debug/res/xml/shortcuts.xml`, package id with the `.debug` suffix);
  `KeepADBShortcutsContractTest` checks both against `app/build.gradle`. Labels in all 19 locales.

- **Copy the Wifi-ADB endpoint as an `adb connect` command (#951).** A tap on the endpoint row of
  the home screen ("Port 5555 @ 192.168.0.5") puts exactly `adb connect <host>:<port>` on the
  clipboard (IPv6 hosts in brackets; the command is technical and not translated). The row is a
  48dp borderless tap target with a small copy icon at its end, not the card background, and only
  while an address is known: while it is unknown or still searched, the "unavailable"/"searching"
  text stays in the secondary color, with no icon and no tap. A verified transport row (the debug
  VPN row of #538) copies its own command the same way. With "Hide in the app" on, the row shows the
  masked address, the clip holds the real one and is flagged sensitive
  (`ClipDescription.EXTRA_IS_SENSITIVE` on Android 13+, the string key
  `android.content.extra.IS_SENSITIVE` on 11 and 12); without the switch the clip is not flagged
  (`KeepADBEndpointText#isCopySensitive`: the stored switch, or "Hide on this screen" of the eye
  menu). Feedback: Android 13+ confirms by itself, below that a toast ("Command copied", the string
  of the setup assistant). The assistant's `pm grant` copy and the endpoint share one routine,
  `KeepADBClipboard#copy` (no second copy routine). The status notification gets a "Copy" action
  (`notification_action_copy`) after "Turn off Wifi-ADB" and the Keep-Alive action, so the existing
  actions keep their order, while an address is known and "Hide in notifications" is off; it goes
  through the non-exported `KeepADBReceiver` (`ACTION_COPY_ENDPOINT`), which reads the endpoint at
  the tap, so the intent carries no address, and refuses when details are hidden by then. The
  card keeps at most three actions: while the force mode is on, "End force mode", "Turn off" and
  Keep-Alive fill them (One UI cuts off the fourth, #593), so "Copy" is left out then. TalkBack
  announces the row as "copy adb connect command" through the click action's label
  (`endpoint_copy_action`); the content description is untouched. Two new strings in 19 locales.
  `KeepADBEndpointCopyTest` fails without the sensitive flag, without the action's conditions and
  without the real-address copy; `SECURITY.md` describes the copy. Not verified in this change:
  the clipboard preview on a real Android 13+ device and the notification on One UI (needs the
  emulator and the phone).

- **"Connect a computer" help (#952).** Android needs its own TLS pairing before a new computer can
  connect to Wireless debugging; the app never said so. `KeepADBConnectHelp` is a dialog with three
  steps: on the phone open Developer options > "Wireless debugging" > "Pair device with pairing
  code"; on the computer, once per computer, `adb pair <ip>:<pairing-port>` and enter the code; then
  `adb connect <ip>:<port>` with the address KeepADB shows (a tap copies it, #951). The commands are
  monospace, selectable and not translated; Android's own screens keep Android's names in quotation
  marks (localized as the app already names the setting), KeepADB's switch is "Wifi-ADB". The steps
  scroll, so the dialog also fits at font scale 1.3. Buttons: "Open developer options"
  (`Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS`; a device without that screen gets the
  existing "No app found" toast, `settings_no_browser_found`) and "Close". Reachable from the
  text-style button "Connect a computer…" directly below the endpoint row (in the shared
  `view_home_status.xml`, so in all six layout variants, no extra card) and from the last page of
  the setup assistant (`OnboardingActivity`, the summary); the dialog survives a rotation on both.
  KeepADB cannot read whether a computer is paired, pairs nothing itself and shows no code, so the
  help claims no pairing state (`KeepADBConnectHelpTest` checks that no digit but the step numbers
  appears). The security advice about unexpected pairing prompts is unchanged. Six new strings in
  19 locales; the label wording of Android's own screens ("Pair device with pairing code", "Developer
  options") follows what Android shows per language from memory of its translations, to be checked
  against a device. README and the F-Droid description say where the help is. Not verified in this
  change: the button on the emulator and on One UI, and the tablet layouts (needs the emulators).

### Changed
- **Security advice and privacy switches on the assistant's intro page (#958).** Maintainer
  decision of 2026-11-14 and 2026-11-15. The general "Security & network advice"
  (`advice_banner_title`, `advice_banner_text`, wording unchanged) is a static row directly under
  the intro text of the setup assistant (`OnboardingActivity#securityAdviceRow`, no dismiss button,
  so everyone sees it on a first start, also with "Later") and stays readable through Settings >
  Setup assistant. The four privacy switches below it collapse to one row
  (`OnboardingPrivacyRow`): a summary ("Privacy: nothing hidden" with every switch off, otherwise
  "Privacy: 2 of 4 on", counting app, notifications, lock screen and widgets) and a "Change"
  button; a tap on the button or the row opens the switches in place and the button reads "Done"
  while they are open. The row announces the summary and "Collapsed"/"Expanded" (the existing
  `card_state_*` strings) to TalkBack, the button is a real 48dp button, and an open row stays open
  across a rotation. Keys and behavior of the switches are unchanged, and the row stays on the
  first page, so it still comes before any step that shows a network name (#904). Three new strings
  (`onboarding_privacy_summary_off`, `onboarding_privacy_summary_on`, `onboarding_privacy_change`)
  in 19 locales; "Done" reuses `onboarding_done`. Not verified in this change: the target that the
  intro text, the advice and the collapsed row fit one 360dp phone screen in English and German
  (needs the emulator).
- **Compact warning rows that open on tap (#963).** Maintainer decision of 2026-11-15 after a
  design critique of 1.12.8: each home warning (`view_home_warning.xml`) and the force-mode panel
  (now `view_force_warning.xml`, included as `force_warning_panel` by the six `activity_main.xml`
  variants instead of six copies of the markup) shrink to one row of at least 48dp: warning icon,
  title with a small chevron (`ic_expand_more`/`ic_expand_less`, decorative), the action button in
  its existing style and the 48dp close button. A tap on the row, not on a button, opens the
  explanation below it (aligned with the title, including the list of missing items of "Keep-Alive
  is limited") and a second tap closes it; "Settings" of the force panel moved into its explanation,
  and the remaining time ("Active until 14:30", `force_status_until`/`force_status_unlimited`) is
  state and stays in the collapsed row under the title. No text changed and no string was added.
  `KeepADBWarningRow` lays the row out: the title takes what is left and may use two lines next to
  the action; when it needs more (large font scale, long translation) the action moves to its own
  line below the title, start-aligned with it, instead of squeezing or clipping the title. The
  decision (`KeepADBWarningRow#stackAction`) is made inside the measure pass from the title's
  measured line count, with a second measure of the title only when it applies, so nothing is
  posted and no layout is requested from within a pass. Expanded or collapsed is kept per warning
  in `MainActivity` (not stored): it survives the periodic refresh and a rotation, and a warning
  that goes away and returns starts collapsed. Unchanged: order of the cards, the conditions under
  which each appears, close, undo and mute, the header counter. TalkBack: the row is one focus
  target announced as a button, labelled with the title and carrying the state "Collapsed" or
  "Expanded" (the existing `card_state_*` strings, `View#setStateDescription`); the explanation
  (a polite live region) follows the row in focus order; action and close stay separate targets.
  The list of security reasons (`WarningsActivity`) reuses the card and switches the row to inert
  (`setExpandable(false)`). `MainActivityWarningRowTest` fails without the state handling,
  `KeepADBWarningRowLayoutTest` covers the placement of the action with a title that reports a line
  count (the test runtime does not measure real text). Not verified in this change: the acceptance
  that with two warnings in German at font scale 1.3 on a 360dp phone the main switch and its state
  are visible without scrolling, and the rendering on tablets (needs the emulators).
  - **Follow-up after the emulator check: the explanation of a stacked row.** When a long title
    (large font, long translation) puts the action on its own line, the opened explanation used to
    appear below the button. It now sits between the title and the button. The explanation
    (`warning_details`) is the optional fifth child of `KeepADBWarningRow` in `view_home_warning.xml`
    and `view_force_warning.xml`, so the row can place it; collapsed rows and the side-by-side
    layout are unchanged. A tap on the explanation is not a tap on the row (it does not toggle and
    draws no press feedback), and its text is marked focusable, because a focusable row would
    otherwise hide plain text inside it from TalkBack. `KeepADBWarningRowLayoutTest` pins the order
    for a stacked and an inline action, the unchanged collapsed layouts and the touch behavior.
  - **Checked for the maintainer: "Keep-Alive is limited" and the header warning icon.** The card
    is shown but not counted by the icon, and that is intended: `KeepADBWarningState.Reason` marks
    the three reasons of that card (`NOTIFICATIONS_MISSING`, `BACKGROUND_LOCATION_MISSING`,
    `BATTERY_EXEMPTION_MISSING`) as `security = false`, like `NETWORK_IDENTITY_UNAVAILABLE` of the
    "Keep-Alive paused" card, since #826 introduced the reason table. The icon and its list
    ("Security warnings") count only reasons that weaken protection; a missing permission limits
    reliability and is not a security reason. Nothing changed.
- **Home status split into a state, one reason line and an action button (#957).** Maintainer
  decision of 2026-11-14 and 2026-11-15. The single status text (up to three sentences at 20sp,
  with a card-backed `TextView` as tap target and "(Connected)" for "the phone has Wi-Fi") is now,
  in `view_home_status.xml` (one include in the six `activity_main.xml` variants, so they cannot
  drift): the **state** (`@+id/status`, 20sp, medium weight: "Wifi-ADB is on", "Wifi-ADB is off",
  "Switching…", "Setup missing"), a **reason line** when there is one (14sp, secondary color) and a
  real **button** when the user can act, below it the endpoint row. The mapping from the resolved
  app state to state, reason, long explanation and action is one pure class,
  `KeepADBHomeStatus`, covered row by row by `KeepADBHomeStatusTest` (the issue's table, including
  both "on, but Keep-Alive stays off here" rows); `MainActivity` resolves the inputs
  (`resolveHomeStatus`, the same checks as before) and renders. The state logic itself
  (`KeepADB.State`, when Keep-Alive is blocked) is unchanged. Where a long sentence exists
  (`status_off_keep_alive_*`, `status_on_network_*`, reused unchanged) the reason line ends in an
  info mark, is a 48dp tap target and opens a plain dialog with that sentence and one "OK"; without
  one the line is plain text. Actions: "Decide…" and "Networks" lead where the status line led
  (`statusEntryIntent()`, read at tap time), "Fix" where the "Keep-Alive paused" warning leads,
  "Retry" through the switch's own path (`requestMainSwitchChange()`), "Instructions" where the
  permission warning leads; the button uses the primary style of the warning rows. No clickable
  `TextView` with a card background remains (`makeStatusDecisionEntry` and its twin are gone).
  TalkBack: state and reason are one polite live region (the container `status_summary`, text is
  only set when it changed, so the periodic refresh stays silent), the reason line is announced as
  a button with "Show details" as its click label, and the action is a separate button of at least
  48dp. The endpoint row reads "Port 5555 @ 192.168.0.5" (primary color, 18sp, monospace) with the
  one shared format string `endpoint_port_at_ip` (formerly `notification_text_active`, now used by
  the home screen, the notification and the transport rows; `endpoint_format` is gone); while no
  address is known it keeps the secondary color and size. The widgets no longer say
  "(Connected)"/"(Disconnected)" either: their system line now reads "Wifi-ADB is on" or "Wifi-ADB
  is on · No Wi-Fi connection", and "Wifi-ADB is off" instead of "Wireless Debugging is OFF" for the
  plain off state (`status_on`, `status_enabled_disconnected`, `status_tap_to_decide`,
  `status_tap_to_open_list` and `status_off` are removed in all 19 locales). Fifteen new strings in 19 locales;
  they say "Wifi-ADB" for KeepADB's switch and put Android's own name in quotation marks where
  they point at its setting ("Wireless debugging" in the "dialog not confirmed" reason). The
  glossary test allows "Wifi-ADB" only in the two new state strings. Not verified in this change:
  the acceptance that no state needs more than one state line and one reason line at 360dp in
  English and German and that nothing is cut off at font scale 1.3, and the tablet layouts (needs
  the emulators).
- **Protection page instead of the Network card (#959).** Maintainer decisions of 2026-11-14 and
  2026-11-15 after a UX review of 1.12.8 (expanded, the card alone filled two phone screens and
  offered the one value "trust by Wi-Fi name" three times). Settings shows "Protection" as one row
  (`settings_protection_row`: icon, title, a summary "Protection level: Balanced · 3 trusted · 1
  blocked", chevron; the counts read "Hidden" in the privacy mode) that opens the new
  `ProtectionActivity` (not exported, own red title bar with back button and eye). Nothing of the
  former card expands inline, and `settings_network_beta_*` are gone. The page holds, in this order:
  the current connection with its action (as before), the **protection level**, the **automatic
  behavior** ("Turn off on untrusted Wi-Fi", "Check Wi-Fi security of trusted access points"), the
  force mode, the entry to the "Wi-Fi networks" list with its count, and the detection in the
  background. `KeepADBNetworkCard` (now without the level line, the by-name switch and the head
  subtitle) and `KeepADBForceSection` own their views as before; they were moved, not rewritten,
  and the layout of the force row (`view_force_panel.xml`) is shared with the assistant unchanged.
  - **One control for by-name trust.** The level is chosen on the page itself, with the assistant's
    two choice cards ("Maximum security", "Balanced") and, first and marked, the previous setting
    ("All Wi-Fi networks", "Wi-Fi name list") for as long as it is stored
    (`KeepADBProtectionLevelSection`; its selection is read from `getProtectionLevel` on every
    refresh, a tap writes through `KeepADBOnboarding#commitProtection`, the rule the assistant
    already used, which also syncs the service at once (`KeepADBService.sync`), so the level takes
    effect without a further step; the stored `trust_by_name` keeps its key and meaning and a previous list is
    switched off and not emptied). The jump into the setup assistant is gone; the assistant keeps
    its protection step for the first setup. The switch "Also trust by Wi-Fi name"
    (`settings_trust_by_name_toggle`) is removed from Settings and from the Wi-Fi networks list,
    and so is its twin in the assistant's "Customize" area (the "Balanced" card is the same fact);
    the list shows the level as one row ("Protection level: Balanced ›") that opens the level on
    the page. While the force mode runs, a note under the cards says the level applies after it
    ends, and choosing a level does not end the mode. An old extra that only forwards to the page
    (`focus_force`, `focus_network`, `focus_network_card`) now finishes the Settings shell, so Back
    returns to where the user came from. The level, the default and the trust logic
    are unchanged (`KeepADBTrustedNetwork` decides alone).
  - **Help texts in one line.** `untrusted_shutdown_hint`, `security_check_hint` and the background
    detection status are shown as one line with "More ▾" (`KeepADBHelpHint`; the whole line is the
    48dp touch target, TalkBack gets the collapsed/expanded state and the "More"/"Less" word without
    its arrow glyph); a tap shows the full text,
    unchanged, with "Less ▴", and the current reading ("Right now: ...") with the status. The
    force row's text is unchanged. A refresh (a Wi-Fi change) keeps what is open.
  - **Every way in lands on the page at its section** (one test each in
    `ProtectionEntryPointsTest`): the home Keep-Alive line, the "all Wi-Fi networks" warning
    ("Review"), the widget's network tap and the Wi-Fi networks list's level row go to the level
    (`ProtectionActivity.EXTRA_FOCUS_LEVEL`, was `SettingsActivity.EXTRA_FOCUS_NETWORK`); the force
    card's "Settings", the force-mode warning's "Review" and the notice that force mode ended go to
    the force row (`EXTRA_FOCUS_FORCE`, was `SettingsActivity.EXTRA_FOCUS_FORCE`); the Settings row
    to the top. The background-location dialog's "Choose protection level" scrolls to the level on
    the page instead of opening the assistant. The former extras on `SettingsActivity`
    (`EXTRA_FOCUS_FORCE`, `EXTRA_FOCUS_NETWORK`, `EXTRA_FOCUS_NETWORK_CARD`) stay as constants and
    are forwarded to the page, so a notification or widget of an older version that still carries
    them opens the right place. The gear menu's entries (Settings, Wi-Fi networks) and the status
    action (decision or Wi-Fi networks list) do not lead into the card and are unchanged.
  - **Names.** The page and its Settings row are "Protection" (`protection_title`, replacing
    `settings_section_network` "Network"; German "Schutz"), the list stays "Wi-Fi networks"
    (`networks_title`), and the list's trailing heading reads "Protection". Nine new strings
    (`protection_title`, `protection_automatic_title`, `untrusted_shutdown_hint_short`,
    `security_check_hint_short`, `hint_more`, `hint_less`, `protection_background_short_*`) in 19
    locales; removed in all of them: `settings_section_network`, `network_head_mode`,
    `networks_comfort_title`, `networks_comfort_hint`, `networks_comfort_no_effect`,
    `networks_section_settings`, `network_manage_title`.
  - Not verified in this change: the target of about one and a half screens on a 360dp phone with
    all hints collapsed (a layout estimate, not a measurement; needs the emulator), the look in
    German and at font scale 1.3, and TalkBack on the level cards and the "More" lines.
- **Gear menu with four entries (#964):** Settings, Wi-Fi networks, Setup assistant, Language, in
  this order and without dividers. The per-section links (Network, Webhook Sync, USB-ADB, Privacy,
  Other, Diagnostics & Maintenance) are removed with their ids and dispatch cases; the sections stay
  on the Settings page and the focus extras of warnings and notifications are untouched.
  "All settings" is now "Settings", and `networks_title` is now "Wi-Fi networks" in all 19 locales
  (the menu entry and the list screen share one title; the Networks row on the Settings page reads
  the same). `KeepADBSettingsMenuTest` fails on an extra or missing entry or a left-over id.
- **Tile helpers shared (#954):** the unlock gate, the "never disable after an unlock" re-check and
  the failure toast of the Quick Settings tile moved to `KeepADBToggleGate`; the tile behaves as
  before.
- **One name per thing (#965).** Maintainer decision of 2026-11-15 after a design critique of
  1.12.8: the same feature had been "Wireless Debugging", "Wifi-ADB" and "ADB over Wi-Fi", the
  automation "Keep persistently active" and "Keep-Alive", the endpoint `<ip>:<port>` and "Port
  <port> @ <ip>". Now, in all 19 locales (values files, notification, tile, widgets, TalkBack
  texts), `README.md`, `SECURITY.md`, `docs/` and the store texts:
  - **Wifi-ADB** (this exact spelling in every language) is KeepADB's switch and the state it
    controls: home switch, widget label ("Debugging" is gone), notification channel and service,
    warnings, Protection page, Force mode, setup assistant, webhook text.
  - **Keep-Alive** (exactly) is the automatic re-enabling. "Keep persistently active" and its
    translations are gone as a label; Spanish, German and the two Chinese locales, which had their
    own words for the settings section and the widget label, say "Keep-Alive" too.
  - **Port <port> @ <ip>** is the endpoint (`endpoint_port_at_ip`) in the app, the notification, the
    wide widget status line and the wide overview row. The Quick Settings tile, the hero
    tiles of the control widget and the compact overview row show **Port 34697** only
    (`endpoint_port_only`); the old `tile_state_connected_format` (`%1$s:%2$d`) is deleted.
  - **The app no longer quotes Android's own label** of the setting (maintainer decision of
    2026-11-16): "Wireless debugging" and its per-locale equivalents ("Drahtloses Debugging", ...)
    are replaced by **Wifi-ADB** in `connect_help_step_phone`, `setup_state_offline_body`,
    `toggle_subtext`, `status_off_keep_alive_blocked_recovery_backoff` and `home_reason_backoff`.
    The pairing step now reads "open the Wifi-ADB settings in Developer options" instead of a
    quoted menu path; the glossary test forbids Android's label in any app string. README,
    `SECURITY.md` and the store description name Android's label once, where the term is introduced.
  - **The list is "Wi-Fi networks"**: `home_action_networks` (the button that opens it) and
    `onboarding_network_open_list` no longer say "Networks"/"Networks list"; the docs say "Wi-Fi
    networks list".
  - **Left technical on purpose:** shell commands and code identifiers (`adb connect`, `adb
    pair`, `WRITE_SECURE_SETTINGS`), code comments and log lines, the webhook URL hint
    (`http://host:port/register/device`), and the two places that show exactly what was sent to the
    webhook (the "Last reported endpoint" line and the report history list `host:port` as in the
    payload).
  - **Gate:** `KeepADBGlossaryContractTest` pins the spelling in every locale (the switch and
    widget labels, "Keep-Alive" and no variant spelling, the endpoint format and its port-only
    form, no `ip:port`), lists the five strings that may name Android's setting per locale (and
    requires quotation marks around the name there), and applies the same variant, quoting and
    endpoint rules to `README.md`, `SECURITY.md`, `CONTRIBUTING.md`, `docs/*.md` and the store
    texts. `bin/check-i18n` lists the five product-term labels as identical in every language
    (allowlist). Not verified in this change: the labels and the longer "Port 38203" on the compact
    widgets and the tile at large font scales and in the long languages, on the emulator or the
    phone (the screenshot check of the issue is open).

### Fixed
- **Content width of sub-pages on tablets (#975):** on wide displays and tablets, sub-pages
  (`ProtectionActivity`, `SettingsActivity`, `NetworkListActivity`, `ReportHistoryActivity`,
  `WarningsActivity`, `KeepADBWidgetConfigActivity`, the bottom bar of `OnboardingActivity`, and
  `NetworkDecisionView`) stretched across the entire viewport up to 1200dp+. A shared layout
  `KeepADBContentColumnLayout` (and an equivalent measure cap in `NetworkDecisionView`) centers the
  content column and caps it at `main_content_max_width` (800dp) while remaining full-width on
  phones (<800dp). In the widget configuration, the save button area also aligns with the 800dp column.
  `SubPageContentWidthTest` guards the two-sided invariant and the width cap across all sub-pages
  under tablet and phone configurations.
- **The privacy eye is on the tablet and wide-window layouts (#971):** only `layout/activity_main.xml`
  included `view_privacy_toggle`; the five variants for wide windows and tablets (`layout-w600dp`,
  `-w840dp`, `-sw600dp`, `-sw840dp`, `-sw600dp-w840dp`) had none, so there the screen could not be
  hidden and the privacy switches were out of reach from the home screen (`KeepADBPrivacyToggle#bind`
  returned early without a button, so nothing crashed). Every variant includes the same eye now,
  between the warnings button and the gear. `PrivacyToggleTitleBarsTest` checks that every
  `activity_main.xml` variant includes it in that place and that `MainActivity` shows a wired eye
  in the title bar under phone, tablet and wide qualifiers. Not verified: the 7-inch and 10-inch
  tablet emulators in portrait and landscape.
- **Long press on the Quick Settings tile (#953):** `MainActivity` answers
  `android.service.quicksettings.action.QS_TILE_PREFERENCES`, so the long press opens the home
  screen instead of Android's app-info page. The setup-assistant handover of a first start is
  independent of the intent action and still applies. `KeepADBTilePreferencesContractTest` guards
  the filter.
- **Notification help texts (#955):** "Persistent notification" (both variants) no longer says
  connection details are "controlled separately below"; it names the privacy switch "Hide in
  notifications" under Privacy, with the exact label of each locale. The USB profile text went
  with #956. The `NOTIFICATION_DETAILS` warning already lands on that switch
  (`SettingsActivity.EXTRA_FOCUS_DETAILS`, covered by `MainActivityWarningInteractionTest`).
  `KeepADBNotificationHelpTextContractTest` pins the wording per locale.
- **Keyboard on the webhook entry (#966):** `EXTRA_FOCUS_WEBHOOK` focuses the webhook card header
  (scroll, highlight, TalkBack) instead of the URL field, so the keyboard stays down until the user
  taps the field. The validation path in `KeepADBWebhookForm` that returns focus to the field after
  an invalid URL is unchanged.

### Removed
- **The advice card on the home screen (#958).** `advice_banner` and `btn_dismiss_advice_banner`
  leave all six `activity_main.xml` variants and `MainActivity` (`updateAdviceBannerVisibility`),
  the Settings > Other switch "Show Security & Network Advice" (`settings_advice_banner_toggle` and
  its subtext) goes, and so does the preference `advice_banner_visible`
  (`KeepADBPreferences#isAdviceBannerVisible`/`setAdviceBannerVisible`). The stored key is deleted
  on the first start after the update (`KeepADBPreferences#removeObsoleteAdviceBannerKey`, called
  from `KeepADBApplication#onCreate` like the USB and webhook cleanups; the assistant's
  existing/new decision is frozen first), whether or not the card had been dismissed.
  `KeepADBAdviceBannerRemovalMigrationTest` fails without it. Existing installations lose the card
  on update and do not get the assistant again for this. `security_notice_dismiss`,
  `settings_advice_banner_toggle` and `settings_advice_banner_subtext` are removed from the 19
  locales; the warning cards keep their place above the main switch
  (`MainActivityWarningPositionTest`, replacing the advice position test).
- **The USB-ADB feature area (#956).** Maintainer decision of 2026-11-14: the card, a second
  notification and 48 strings in 19 languages did not serve the purpose of the app, keeping
  Wireless Debugging available, and host profiles were hand-maintained labels because KeepADB
  cannot tell which computer a cable goes to. Gone:
  - the USB-ADB notification (`KeepADBUsbNotification`, channel `keepadb_usb`) with its profile row
    and actions;
  - the host profiles (`KeepADBUsbProfile`, `KeepADBUsbProfileEditor`): create, edit, switch,
    delete;
  - the USB to Wireless Debugging handover (`KeepADBUsbHandover`, modes off, manual and automatic,
    action `USB_HANDOVER_ENABLE`) and the toggle source `usb_handover_manual`;
  - the USB state receiver (`KeepADBUsbReceiver`, `android.hardware.usb.action.USB_STATE` in the
    manifest) and its `refresh()` calls in `MainActivity`, `KeepADBService`, `BootReceiver`, the
    language picker and the privacy switches;
  - the Settings card "USB-ADB" (the gear menu entry went with #964), the USB row of the home
    transport overview (`KeepADBTransportOverview`, `KeepADBTransportEndpoint.Type.USB`; the VPN row
    renders as before), `KeepADBRegisterPayload.Type.USB` and the privacy scope of the profile
    dialog;
  - 48 `usb_*`, `settings_usb_*`, `settings_section_usb_*` and `transport_usb_*` strings in all 19
    locales; `privacy_notifications_body` no longer lists a "USB profile" among the details a
    hidden notification leaves out (reworded in every locale), and the `check-i18n` allowlist lost
    the entries that only existed for these strings;
  - the seven `KeepADBUsb*Test` classes and the USB assertions of other tests (the
    persisted-intent restart test moved to `KeepADBToggleSchedulingTest`).
- **Webhook unchanged on the wire:** the USB event was only ever built and held back before the
  HTTP call (`SERVER_SUPPORTED_METHODS` allows `wlan-adb` only), so nothing a receiver sees
  changes. `KeepADBRegisterWireFormatContractTest` pins the literal bytes of the active and
  inactive WLAN and VPN events, the schema constants, the allowlist and the request that leaves the
  app with a verified VPN; it was added before the removal and passes unchanged after it.

- **The webhook retry selectors (#960).** Maintainer decision of 2026-11-14: "Retry timing" (fast 2,
  5, 10, 20 s; standard 5, 15, 30, 60 s; gentle 15, 30, 60, 120 s) and "Number of retries" (0 to 4),
  added with #866 and shipped in 1.11.0, tuned a background detail few can judge. Gone:
  `KeepADBWebhookRetrySettings`, the two selector rows in the webhook card
  (`settings_webhook_retry_timing_selector`, `settings_webhook_retry_count_selector`) with their
  dialogs and wiring in `SettingsActivity`, the preferences `register_webhook_retry_profile` and
  `register_webhook_retry_count`, the fast and gentle delay tables and their accessors in
  `KeepADBPreferences`, and nine of the ten `settings_webhook_retry_*` strings in all 19 locales.
  The series is fixed: `KeepADBRegisterClient` reads `WEBHOOK_MAX_RETRIES` (4) and the delays 5,
  15, 30 and 60 s from `KeepADBPreferences#webhookRetryDelayMs`, which is what an installation that
  never touched the selectors already did. The one line that stays in the card
  (`settings_webhook_retry_subtext`) now names the fixed numbers, reworded in every locale. Unchanged:
  when a series starts, how it is bounded, what the report history records (`report_history_retry`
  stays), when the alert appears, and the wire format. Tests that used the setter to switch retries
  off use the new test seam `KeepADBRegisterClient#setRetryBudgetForTesting` (reset by
  `resetForTesting`); the test that changed the count while a request was in flight is gone with
  its premise.

### Upgrade notes
- **Stored data is deleted on the first start after the update.** `KeepADBApplication.onCreate`
  (every component of the app runs in that process, so whichever one starts first after the
  update triggers it, right after the privacy split migration of #904 that has to see the old
  keys) removes `usb_notification_enabled`, `usb_profile_notification_enabled`,
  `usb_wlan_handover_mode` and every `usb_profile_*` key (`KeepADBPreferences#removeObsoleteUsbKeys`;
  the profiles held host names and IP addresses), cancels a USB notification that is still
  showing and deletes the channel `keepadb_usb`
  (`KeepADBNotification#removeObsoleteUsbNotification`). It is idempotent, writes nothing on a new
  installation and freezes the setup assistant's existing/new decision before it removes keys
  (like #764). `KeepADBUsbRemovalMigrationTest` covers it and is red without the cleanup.
  "Reset App Completely" clears the whole app data and needed no change; `allowBackup` is off and
  `data_extraction_rules.xml` named no USB key.
- **The webhook retry keys are deleted the same way (#960).** `KeepADBPreferences#removeObsoleteWebhookRetryKeys`
  runs from `KeepADBApplication.onCreate` next to the USB cleanup. An installation set to "fast",
  "gentle" or fewer than four retries changes to the fixed series on update.
  `KeepADBRegisterRetryTest` stores "fast" and one retry, starts the app, and asserts that both keys
  are gone and that a failed report is retried after 5, 15, 30 and 60 s and then given up on; the
  key assertion is red without the cleanup.
- **The Protection page needs no data migration (#959).** No preference key changes its name,
  meaning or default: `trust_by_name` stays the stored value behind "Balanced"
  (`ProtectionLevelSectionTest` pins the key and that level and stored values agree for the two
  presets and both previous settings, and that opening the page writes nothing). The only state
  that was bound to the old screen is the memory that the grant button already asked for the
  location permission (`location_permission_requested`): `Activity#getPreferences` names its file
  after the activity, so `KeepADBNetworkCard` keeps reading and writing the file `SettingsActivity`
  had (`KeepADBNetworkCard#locationAskedFile`, also for the debug variant's package suffix) instead
  of starting an empty file on the new page. The one-time ask marker shared with the other screens
  (#797) is untouched.
- **An installation with the handover mode "automatic" loses that behavior.** Keep-Alive is the
  replacement for switching Wireless Debugging on again unattended; the user-facing note says so
  (`264.txt`).

### Documentation
- The Protection page (#959) is described in `docs/trusted-networks.md` ("The Protection page"); the
  convenience switch is now "trust by name, the level Balanced" there, in `docs/defaults.md` and
  `SECURITY.md`, and "Settings → Network" reads "Settings → Protection" in `README.md`,
  `SECURITY.md` and the guide. The store description names the Protection page.
- `docs/trusted-networks.md` names the entry point "Wi-Fi networks".
- `docs/defaults.md` and `docs/webhook-register.md` describe the fixed retry series.
- The USB-ADB feature area is removed from `README.md`, `SECURITY.md`, `docs/defaults.md` (which
  also records the deleted keys), `docs/trusted-networks.md`, `docs/webhook-register.md` and the
  store description (`full_description.txt`). The dated records under `docs/archive`,
  `docs/release` and `docs/design` keep their original wording.
- The terms of #965 (Wifi-ADB, Keep-Alive, "Port <port> @ <ip>", Android's "Wireless debugging" only where
  the term is introduced) are applied in `README.md`, `SECURITY.md`, `docs/` and the store texts.
- `README.md`, `SECURITY.md`, `docs/defaults.md` and the store description said "three" privacy
  switches; there are four (app, notifications, lock screen, widgets and the tile counted as one)
  and the texts now say so.
- Store screenshots retaken (#947).

## [1.12.8] - Unreleased

### Added
- **"Recently asked" in the Networks list (#949):** access points KeepADB prompted about and nobody
  answered (for example after the prompt was swiped away on a public Wi-Fi) are listed between the
  current network and the saved ones, newest first, with the time the access point was last detected. "Decide…" opens the
  same decision dialog as the notification (#766: trust, block the access point, block the Wi-Fi
  name); "Remove" drops only the record. The source is the existing
  `KeepADBBlockedNetworkHistory` (max. 10 entries); trusted, blocked and current access points are
  left out. Hidden with the rest of the list in privacy mode (#904); diagnostics log only the action.
- **"Networks" in the home menu (#949):** opens the Networks list directly, below "Network".
- **"Block or decide…" in Settings → Network (#949):** next to "Trust this access point", an
  undecided access point gets a second button that opens the Networks list on that access point,
  where the embedded decision offers blocking too.

### Changed
- **Home status line on an untrusted Wi-Fi while Wireless Debugging is on (#949):** with Keep-Alive
  enabled, the line adds that Keep-Alive will not switch it back on here (not trusted, or blocked)
  and becomes the same tap target as the paused state.
- **Status-line tap without a prompt record (#949):** an undecided access point the app has no
  prompt record for now opens the Networks list on it instead of a dialog that could only say
  "expired".
- **Networks list order (#949):** current network, recently asked, saved networks, then a
  "Settings" heading with the convenience switch, Force mode note and glossary (before: glossary and
  settings on top).

## [1.12.7] - Unreleased

### Changed
- **Eye button: a tap hides or shows this screen, a long press opens the privacy switches (#941):**
  every eye button, now also on the home screen left of the gear, toggles "Hide/Show on this
  screen" on a tap (temporary, never stored). A long press opens a menu with the switches
  (in the app, in notifications, on the lock screen, in widgets and the tile) and a
  "Privacy settings…" link to the Privacy card; the menu stays open after a check. TalkBack names
  both gestures (custom click and long-click labels). The lock-screen option (#920) is in this menu
  for the first time.
- **Privacy card in Settings (#941):** the privacy switches move from "Other" into their own collapsible
  card between USB-ADB and Other. The notification-details review (`EXTRA_FOCUS_DETAILS`) now opens
  it; `EXTRA_FOCUS_PRIVACY` opens it from the eye menu and the home menu.
- **Home menu (#940):** Language, All settings, then Setup assistant, Network, Webhook, USB-ADB,
  Privacy, Other and Diagnostics & Maintenance (new, `EXTRA_FOCUS_DIAGNOSTICS`), each with the icon
  of its section. The privacy entries left this menu for the eye's long press.
- **Settings title bar (#942):** a language button replaces the overflow menu whose only entry was
  Language and opens the language selection directly.
- **Icons (#943):** a router replaces the network glyph that read like a clothes hanger; new icons
  for the setup assistant (wand), the Privacy card (shield) and Language (translate).

### Documentation
- `SECURITY.md` and `docs/defaults.md` describe the tap and the long press of the eye and the
  Privacy card. `261.txt` carries the summary since 1.11.0 (CONTRIBUTING documentation check,
  item 2).

## [1.12.6] - Unreleased

### Fixed
- **Queued withdrawals of unrecorded destinations are bounded and retried (#934, #935):** follow-ups
  from the final review of #923.
  - #934: a queued entry that the flush leaves to the following transaction (it deletes or posts the
    same resource) never got a retry record, so it never expired and every endpoint loss resent a
    DELETE (at most every 5 minutes) to a destination that may never have registered. The flush now
    decides on expiry and budget before it leaves an entry to the transaction, and a failed DELETE
    of the transaction is booked on the due entries it was left (not on entries that were not due,
    since the transaction's own attempt is paced by the faster #562 gate).
  - #935: "off" while already off (Settings, widgets) also retries a destination the app may have
    registered to without a record: a dispatch marker or a due queued withdrawal.
    `hasOutstandingWithdrawalAtSavedUrl` is now `hasOutstandingWithdrawal`.

### Testing
- **#936:** `KeepADBRegisterCleanupLifecycleTest.wlanSuccessSnapshotIsWrittenAsASingleApply` counts
  only the writes after the POST started again (one editor transaction for the snapshot, which also
  clears the #923 marker). New tests in `KeepADBRegisterInFlightWithdrawalTest`: the attempt budget
  bounds repeated endpoint losses, an expired entry in use is discarded by the flush, a second "off"
  retries a queued withdrawal, and "off" with nothing outstanding sends nothing; the first, third and
  fourth scenario fail without the fix. docs/webhook-register.md wording.

### Documentation
- Documentation since 1.11.0 checked against the code: the previous network setting is quoted by its
  Settings label (“In all Wi-Fi networks”), the diagnostics export is named “Export diagnostics”,
  `docs/README.md` lists the home-screen widgets, and the store description and `260.txt` cover the
  lock-screen option and the changes since 1.11.0. No app code changed; versionCode is unchanged.

## [1.12.5] - Unreleased

### Fixed
- **Opt-out during a POST to a new URL left the new destination registered (#923):** with a
  registration at A, changing the URL to B (DELETE at A failing) and switching synchronization off
  while the POST to B was in flight, the POST could still register at B; its stale completion
  recorded nothing, and the opt-out withdrew only A. A superseded POST that succeeded now queues
  its destination as a pending cleanup (#317: persisted, retried with backoff, withdrawn at the next
  register activity, here the opt-out itself) unless the report record already names it; while it
  is still the saved URL with synchronization on, it stays recorded as possibly registered (no
  backlog eviction) until its next successful report, and any withdrawal (opt-out, endpoint loss)
  queues it. A POST that ended with a network error instead of an HTTP answer may have arrived and
  counts as possibly registered too, and an endpoint loss also withdraws a destination known only
  through the marker or a due queued entry (review rounds R2/R3). Follow-ups from the final review:
  #934, #935, #936. The destination of every POST is persisted before the
  request (`register_webhook_dispatched_url`, written with `commit()`) and settled afterwards (the
  report snapshot clears it in the same editor transaction), so a POST interrupted by process death
  is withdrawn the same way. The flush in front of a transaction now leaves an entry for the
  resource that transaction deletes or posts to itself, so a resource gets one DELETE instead of two.
  New `KeepADBRegisterInFlightWithdrawalTest` (opt-out A→B, persistence across process death, a POST
  interrupted by process death, a URL change in flight, toggling off and on in flight, an endpoint
  loss in flight, a lost answer, a stale success kept across a restart, an HTTP rejection); the
  scenario tests fail without the fix. `KeepADBFakeHttpTransport` reports a configured non-2xx code
  as an HTTP answer. Source contracts in
  `PendingCleanupRetryRepositoryContractTest` and two lifecycle expectations follow the new shape
  (one DELETE per resource; marker plus snapshot are two editor transactions).
  `docs/webhook-register.md` describes the behaviour.

## [1.12.4] - Unreleased

### Added
- **Hide on the lock screen (#920):** a new opt-in privacy option under “Hide in notifications”, in
  the Settings and on the first page of the setup assistant (`lockscreen_privacy_enabled`, default
  off, a new key, so existing installations keep what they had). When on, every KeepADB notification
  (main, USB, network trust notice with its Allow/Block buttons, webhook warning, Force Mode and
  network shutdown notices) is posted with `VISIBILITY_SECRET`, so none appears on the lock screen,
  whatever Android's sensitive-content setting is; unlocked, the shade shows them as the
  notification switch decides. `VISIBILITY_SECRET` was chosen over swapping content on lock and
  unlock: no keyguard tracking, so no window in which stale details could show. Every post goes
  through the new `KeepADBLockScreen.post` / `startForeground`, which read the option and hand the
  notification to the system under one lock; the option is written under the same lock, so a post
  cannot slip past a change. A change re-renders the main and USB notifications through their
  owners and removes a posted trust notice with details (#904's pattern); notifications without
  network details follow at their next posting. Android applies it only with a secure screen lock,
  which the switch text says. The eye menu
  keeps its three switches; this is a standing preference, not a quick reveal. Strings in all 18
  locales. `KeepADBLockScreenTest` covers the default, the migration, each notification kind with
  counter-checks, the lock between a post and a change (a deterministic interleaving), the
  immediate re-render, the removed trust notice, the Settings switch and a real migration; `KeepADBDefaultsAuditTest`
  classifies the key. Checked on the API 34 emulator with a test PIN: with the option off and
  Android showing all content the lock screen showed port and IP; with it on, KeepADB was not on
  the lock screen (also with Android hiding sensitive content), and the unlocked shade still showed
  the details. Docs: SECURITY.md, docs/defaults.md, README.

## [1.12.3] - Unreleased

### Fixed
- **Pill label clipped at two cells (#927):** the auto-sync pill (`widget_ctl_pill.xml`, control
  widget and overview) kept its label on one line with a floor of 11 sp. At two cells and font scale
  1.3 the Russian "Автосинхр." lost its last character, and the Indonesian "Sinkron otomatis" showed
  only "Sinkron" (a one-line `TextView` drops everything after the first line break). The label may
  now wrap to two lines; label and state take their height from the pill (weights instead of
  `wrap_content`), so autosize is bounded in both directions; the label's floor is 7 sp and the state word's 8 sp (in sp, so they grow with the font scale; at
  2.0 the label is still larger than the normal label at 1.0); start,
  end and symbol gaps are 2 dp narrower. Checked on the API 34 emulator at two cells: en at 1.0 and
  2.0, id at 1.3 and 2.0, ru, es and ar at 1.3, all whole, no ellipsis. The other control anatomies
  keep their one-line, 85 percent contract. The text sits slightly below the pill's middle: an equal
  label/state split (review suggestion) cut a two-line label at font scale 2.0 and was not taken. `KeepADBWidgetViewsTest` pins the pill exception, the new
  `KeepADBWidgetPillLayoutTest` the bounded heights and the floor.

## [1.12.2] - Unreleased

### Fixed
- **Overview 2x2: short delivery words (#928):** in the compact overview (about 2x2), the delivery
  row showed the full sentence ("Current endpoint reported", in other languages the even longer
  "not reported yet" sentence) and fit only by shrinking to the 8 sp minimum. The compact row now
  draws a short word ("Reported", "Not reported", "No endpoint", "Sending…", "Failed"); the wide
  shape keeps the full sentence, and TalkBack reads the full sentence in both shapes. The history
  line under it lost its time at two cells in long languages at font scale 1.3 ("Последняя
  достав…", already at the 8 sp minimum); the compact shape now draws a short form ("Last 14:03",
  "None yet") and TalkBack keeps the full line.
  `KeepADBOverviewContent.Row` carries an optional `shortValue` and the content a
  `lastDeliveryShort`; seven new strings (`overview_delivery_short_*`,
  `overview_last_delivery_short`, `overview_last_delivery_short_none`) in all 18 locales, the
  format string with a resource contract witness. `KeepADBOverviewWidgetTest` checks the
  short words on screen, the full sentences in the description and on the wide shape, and that every
  short form is shorter than its sentence.

## [1.12.1] - Unreleased

Test-only candidate after the 1.12.0 preparation (versionCode 255); no app change.

### Testing
- **Flaky notification privacy test (#922):**
  `SettingsActivityTest.notificationPrivacySwitchAlsoRerendersTheVisibleMainNotification` seeded a
  cached endpoint and called `KeepADBEndpointCoordinator.refresh`, which verifies that endpoint on a
  worker thread with a real socket probe. Against the unroutable test address the probe failed late
  under load and invalidated the endpoint while the assertions ran ("Resolving endpoint on local
  network"). The test now confirms reachability through `setReachabilityProbeForTesting`, runs the
  worker inline through `setWorkerStarterForTesting(Thread::run)` and asserts that exactly one
  verification ran and finished. Counter-check: with a probe that reports "unreachable" the test
  fails with the same message as the flake.

## [1.12.0] - Unreleased

Stable candidate after `1.11.0`. It contains no code change of its own on top of 1.11.9; it bundles
the candidates `1.11.1` through `1.11.9` below. Minor bump by project decision (Tobias, 2026-11-07):
the two new home-screen widgets and the reworked privacy model together are a feature package that
justifies a new minor version instead of another 1.11.x patch.

### Summary since 1.11.0
- **Two home-screen widgets.** *KeepADB controls* (the existing widget, same provider) grows with
  its size, from one large main button to Wireless Debugging, Keep-Alive and webhook auto-sync with
  a status line and settings at 4x2; each widget has its own main action, order and detail setting.
  *KeepADB overview* (new) shows Wireless Debugging with its address, the Wi-Fi network, Keep-Alive
  with its reason and the webhook delivery, and offers only the auto-sync switch. Both share one
  read-only state (no polling, no report from drawing or resizing) and follow external changes of
  Wireless Debugging through a content-triggered job. Widgets placed before keep working.
- **Privacy in three switches.** Hide names and addresses in the app, in notifications, and in
  widgets and the Quick Settings tile; all start off on a new install and sit on the first page of
  the setup assistant and in Settings. Existing installations keep their privacy choices and never
  lose protection: hidden notification details become "hide in notifications", and the former app
  privacy mode also turns on "hide in widgets and the tile", so those widgets now hide the port too.
  The eye in the title bars shows or hides the current screen until it is left, instead of
  switching the persistent setting.
- **Webhook.** Saving the URL sends one report instead of sometimes two; Report now stays in the
  webhook failure notification (it joins a running report or sends a waiting retry at once).
- **Warnings and polish.** Swipe away the feedback bar after closing a warning card; dialog margins
  fixed; documentation brought in line with the app.

### Changed
- **Version:** versionName `1.12.0`, versionCode 254; Fastlane note `254.txt` summarizes everything
  since 1.11.0 within the F-Droid limit. The stable release takes the newest versionCode, so its
  note carries the same summary (`261.txt` at present; CONTRIBUTING documentation check, item 2).

### Documentation
- Release documentation check (CONTRIBUTING.md): `docs/trusted-networks.md` and `docs/defaults.md`
  now quote the current labels ("Current Wi-Fi network is unreadable", "Wi-Fi name list (previous
  setting)", "No end time", "New Wi-Fi / access point detected", "Note", "The selected time is up", "Blocked via the Wi-Fi name …", "Only
  trusted access points", "Host profile selected — details in the app"); the widget defaults row
  no longer lists Report now and names the overview widget's option. The store description
  describes both widgets and the three privacy switches.

## [1.11.9] - Unreleased

### Added
- **Overview widget (#913), "KeepADB overview":** a second home-screen widget (its own provider
  `KeepADBOverviewWidget`, picker label, description and preview; about 2x2 and larger, default
  4x2 on Android 12+) that shows Wireless Debugging with the verified endpoint, the connected Wi-Fi
  name, Keep-Alive with its reason ("Waiting · no Wi-Fi", "Paused · network not trusted") and the
  webhook delivery. Two shapes from the width (`KeepADBOverviewViews`, wide from 250 x font scale
  dp): compact (one card with four rows and a quieter last-delivery line, the auto-sync pill under
  it) and wide (labelled rows, the webhook block with delivery state and last delivery beside
  them). Android 11 gets a picker image of its own (`ic_widget_preview_overview`). Same design language as the
  control widget: dark surface, flat rounded tiles, a symbol variant and a word per state, no
  borders.
- **Informational by design:** Wireless Debugging, Wi-Fi and Keep-Alive are one read-only card whose
  only tap opens the app (or the network card for an untrusted network); it can never toggle them.
  The one control is the automatic webhook synchronization, the same tile and action path as the
  control widget (setup when no URL is saved). Report now is not offered, following the #912
  decision to keep it in the webhook failure notification only.
- **Delivery wording keeps history apart from now:** not set up, sync off, sending, failed, current
  endpoint reported, not reported yet and no endpoint come from the shared projection's
  currentness guard; the time of the last accepted report is shown separately ("Last delivery
  14:03") and never makes the current endpoint read as reported.
- **Projection:** `KeepADBWidgetState` now carries whether Wi-Fi is connected and, only where it may
  be shown, the network name; with the widget privacy switch or the per-widget option the name is
  not even read. Android's placeholder name counts as unreadable ("Name not readable").

### Changed
- **Shared widget lifecycle for both kinds:** `KeepADBWidget.refreshAllState` draws the overview
  widgets too, so every existing refresh signal reaches them; the refresh job is scheduled at
  process start when a widget of either kind is placed; removing the last widget of one kind no
  longer clears the other kind's per-widget settings or cancels the job it still needs.
- **Configure screen:** `KeepADBWidgetConfigActivity` accepts ids of both providers; for an overview
  widget it shows only "Hide connection details in this widget".

### Fixed
- README no longer lists Report now among the control widget's actions (removed in #912).

### Testing
- `KeepADBWidgetLifecycleTest.renderingAndRestoringLeaveTheAppSettingsAlone` failed on CI since the
  #912 merge (master 04238a2c) but never locally: placing the widget may report in the background,
  and on the runner that report wrote its record after the "before" snapshot. The test now lets the
  placement's work finish before the snapshot and waits again after rendering (so a background
  write caused by rendering would still fail it), and names the changed keys on failure.

## [1.11.8] - Unreleased

### Added
- **Adaptive control widget (#912), design "hero and rail":** the placed widget (same provider,
  same component) holds up to three controls: Wireless Debugging, Keep-Alive and automatic webhook
  synchronization. The main action is the *hero*, a large tile that is a yellow gradient while it
  is on; the others are flat pills, upright tiles or square symbol buttons. There are no borders.
  Fill, symbol variant (filled, outlined, with dots, with an exclamation mark) and a word carry
  every state, never the color alone; every text and symbol color has at least 4.5:1 contrast on
  its fill (`KeepADBWidgetColorsTest`). `KeepADBWidgetLayout` chooses one of eight classes from the
  reported size and the font scale `fs` (wide = 250 x `fs`, medium = 136 x `fs` dp; the tall classes
  (stack, grid, panel) need the height of what they stack, see below; in a short widget as many square buttons as fit beside 70 x `fs` dp of room for the hero;
  the thresholds follow what the launchers report, 137/144 dp for two cells and 176/193 dp for
  two rows on Android 11/14):
  1x1 the hero with the short label "ADB" and a short state word (no port), 2x1 the hero with its
  port and one square button, 4x1 the hero and two upright tiles, 2x2 the hero (label, large port)
  over two 48 dp pills, 4x2 the hero over two rows beside two pills that grow with the height,
  plus one status line (endpoint or reason, then the webhook state; "Details hidden" while the
  details are withheld) and the settings gear, which exists only there. Narrow and tall is a stack
  (hero over two square buttons, from 114 dp). A larger font falls back to a smaller class. Android
  12+ gets one view per size the launcher reports and lets it pick while resizing, Android 11 supplies
  both orientations of the class the options select (`onAppWidgetOptionsChanged` rebuilds them). Words shrink to 85 percent before
  they could be cut (never an ellipsis), the port never wraps, controls are at least 48 dp, and
  TalkBack reads "name: state, port N" in full from the control's description even where only a
  symbol or "ADB" is visible. The port is never shown in the 1x1; while the widget privacy switch or
  the per-widget option hides the details it is `•••••`. Replaces the outlined tiles, the dashed
  attention outline and the flat status box; the old `bg_widget_tile_*` drawables, `widget_tile`,
  `widget_keepadb_flat` and the label-gives-way-at-large-fonts rule are gone. New strings (short
  On/Off/Scan words, "Details hidden", the port description) in all 18 locales; "ADB" is not
  translated.
- **Per-widget settings (#912):** `KeepADBWidgetConfigActivity` (the widget's configure and
  reconfigure activity, also reachable from the gear in the larger layouts) sets the main action,
  the order of the three actions and "hide connection details" for that one widget.
  `KeepADBWidgetConfig` stores them per `appWidgetId` in the private file `keepadb_widget_config`,
  never in `keepadb_prefs`; `onDeleted` removes the instance's entry, `onDisabled` all of them.
  The main action is the hero and the only control a small widget shows, the order fixes the
  sequence of the others, so nothing moves when the widget grows. A widget placed before this version has no entry and shows
  the defaults (Debugging, Keep-Alive, Auto-sync).
- **Controls reuse the app's entry points:** Wireless Debugging uses the widget's existing toggle
  broadcast (same action, request code and component as before, so already placed widgets keep
  working), Keep-Alive the notification's action, the webhook controls `KeepADBWebhookActions`.
  A missing grant opens the home screen instead of a failing write; the status line opens the
  relevant place (home screen, network settings, webhook form). The webhook line
  says "sync off" while it is off, never an old failure.
- Widget picker label and description, a preview layout for the default 2x1 (Android 12+: the
  hero with its port and a square button) and a picker image for Android 11, default size 2x1, resizable in both directions, `reconfigurable`;
  on Android 12+ also `configuration_optional` (placed with the defaults, configured from the gear
  or the launcher), Android 11 keeps the settings screen at placement. The settings screen's Save
  button sits below the scrolling part, above the navigation bar; the move buttons are 52 dp.
- **Widgets follow the setting while nothing runs:** `KeepADBWidgetRefreshJob` (a `JobScheduler`
  content trigger on `adb_wifi_enabled`, scheduled while a widget exists) re-renders the widgets
  after a change made elsewhere; read-only, no report, no discovery, no polling. Measured on an
  API 34 emulator: the job fires within a second and survives `install -r`, but a force-stop
  deletes it, so `KeepADBApplication.onCreate` now schedules it again at every process start when
  a widget is placed and no job is pending (idempotent, no network). Remaining limit: between a
  force-stop and the next process start the widget shows its last drawn state. New strings in all 18 locales; `docs/widgets.md`.

### Fixed
- **The Android 12+ entries follow the class choice (#912, re-review):** the responsive map was
  keyed by each class's minimum size, but the host takes the entry with the smallest distance to
  the widget, not the class order: 304 x 140 dp was the stack for `choose()` and the strip for the
  host. `KeepADBWidgetViews.responsive` now builds one entry per size the launcher reports
  (`OPTION_APPWIDGET_SIZES`, else the portrait and landscape sizes of the classic options, else the
  declared default), each drawn as the class `choose()` gives that size, so the host's pick for a
  reported size is that entry. `responsiveWidthDp` and `responsiveHeightDp` are gone. Hardened
  against the platform's rules (re-review R3): at most 16 entries (the platform throws above
  that; the largest sizes by area are kept and a refused map falls back to one view instead of a
  crash), each key 2 dp below the reported size and drawn as the class of that key (an entry fits
  only a widget that is not smaller than its key, so a widget a dp smaller than reported fit
  nothing and got the smallest entry by area), and a 1 x 1 dp entry (the hero alone) that fits
  every widget and so only wins where nothing else fits. Tests run the platform's own selection
  (`RemoteViews.apply(…, size)`) for the reported sizes, a dp or two less, a rotation and a
  widget smaller than every entry.
- **Widget layout on Android 11 and in small rooms (#912, Codex review):** (1) The Android 11 path
  (`KeepADBWidget.legacyViews`) now supplies both orientations with
  `RemoteViews(landscape, portrait)`; a rotation changes neither the options nor sends an update, so a
  widget built for one orientation kept its layout (a 2x2 grid in landscape instead of the strip).
  (2) A tall class is chosen only when its content fits: `SizeClass.minHeightDp` adds the root
  padding, the slot gaps, the fixed 48 dp pills, 52 dp buttons and status line and a hero that holds
  its symbol and port box (stack 134, grid 184, panel 176 dp at font 1.0; 141, 193, 194 at 1.3; 155,
  220, 244 at 2.0), and a room that cannot hold a class gets the next smaller one (panel, grid,
  stack, strip or row). A 152 x 140 dp room used to be a grid whose hero had about 24 dp. Results:
  on the Android 14 launcher (193 dp for two rows) a 2x2 is the grid at font 1.0, the stack at 1.3
  and 2.0, a 4x2 the panel, the stack at 1.3 (its entry is keyed 2 dp below the 193 reported, the grid needs
  193) and at 2.0; on the Android 11 launcher (176 dp)
  a 2x2 is the stack at every font scale and a 4x2 the panel at font 1.0, the stack above.
- **Port and square buttons of the widget (#912, review of round 3):** the port in the 2x2 and 4x2
  hero was shrunk to about 13 sp and looked thin, because the uniform autosize of a
  `wrap_content` box collapsed and the monospace family has no bold face. The port now sits in a
  box of fixed height (28 sp for the 22 sp port, 21 sp for the 16 sp one) in
  `sans-serif-condensed` bold with tabular figures, and uses the full size whenever it fits. The
  square symbol buttons of the one-row classes were stretched to the height of the widget (a
  pillar at font 2.0 in a 4x2); they are now one `ImageView` of 52 x 52 dp, centered in their
  slot (the stack keeps its two buttons, each as wide as its half).
- **The widget settings screen hid its last row (#912):** "Hide connection details in this widget"
  sat half (API 34) or wholly (API 30) behind the edge of the scrolling part until scrolled. The
  Save button was already outside the `ScrollView`, so nothing was drawn under it; the scrolling
  part now fades at its bottom edge to show there is more, and its content ends 24 dp (was 16)
  above the edge, so the row is fully visible when scrolled down, also at font scale 2.0.
- **The widget did not redraw after a language change (#912):** a system language change
  (`ACTION_LOCALE_CHANGED`, now in the widget receiver's filter), the in-app language below
  Android 13 (`KeepADBLocaleHelper.setAppLanguage`) and a language or font scale change of a running
  process (`KeepADBApplication.onConfigurationChanged`, which is how the in-app language arrives on
  Android 13+) redraw the placed widgets from the read-only projection. Nothing is sent and no
  discovery starts.

### Changed
- **Rendering is read-only:** `KeepADBWidget.refreshAll` no longer asks the endpoint coordinator
  for a refresh once per widget; every caller already refreshes the coordinator itself. Resizing
  and state refreshes never send or poll. `onUpdate` (placement and boot) keeps one coordinator
  refresh per update, because with Keep-Alive off nothing else restarts the coordinator after a
  restart (`BootReceiver` starts the service only for Keep-Alive).
- **"Report now" left the widget (#912):** the control widget has three controls (Debugging,
  Keep-Alive, Auto-sync). `KeepADBWebhookActions.reportNow`, the widget tile and the
  `KeepADBWidgetState.Webhook.reportNow` projection are removed, as are the five tile strings only
  that tile used (`widget_state_ready`, `_sending`, `_sent`, `_failed`, `_no_endpoint`, all
  locales) and `ic_widget_report`. Kept: `KeepADBReceiver.ACTION_WEBHOOK_REPORT_NOW`,
  `KeepADBRegisterClient.reportNow` and the "Report now" button of the webhook failure
  notification (#893). A stored widget configuration that names `report_now` still decodes: the
  token is ignored and a main action that was "Report now" becomes Debugging.
- The one-line `widget_text_*` strings are gone; the Wireless Debugging tile uses the tile's
  state words.
- The manifest now has a third exported component, the widget's configure activity, which the
  launcher has to start; it accepts only the id of an existing widget of this app and changes only
  that widget's own display settings. `KeepADBForceContractTest` pins the count and the filter.

### Testing
- `KeepADBWidgetConfigTest`, `KeepADBWidgetLayoutTest`, `KeepADBWidgetViewsTest`,
  `KeepADBWidgetLifecycleTest`, `KeepADBWidgetApi30Test` and `KeepADBWidgetConfigActivityTest`:
  the real RemoteViews per size class (tiles, order, main action, state words, details, touch
  targets), per-instance persistence and cleanup, the privacy precedence, no send or discovery on
  render and resize with a positive control, independent PendingIntent routing per widget, legacy
  instances, the Android 11 fallback and re-applying a view without stacking tiles, and the
  configure screen.

## [1.11.7] - Unreleased

### Added
- **"Report now" for the widgets (#911):** `KeepADBRegisterClient.reportNow` is the one entry
  point of the webhook alert's button and of the widgets' "Report now": a manual push into the
  normal flow of an **enabled** synchronization. It reports the current, verified Wi-Fi ADB
  endpoint to the saved URL at once, whether or not the network is trusted, with the semantics of
  `reportNowFromAlert` (a running POST is joined, a waiting retry is sent at once, a waiting
  debounced resync is dropped, so one tap never sends two requests); afterwards retries, the failure
  episode and the cleanups continue normally.
- **With synchronization off it does nothing:** no request, no preference change, no state; the
  result is `SYNC_OFF` and the widget offers the switch instead. Without a valid saved URL
  (`NEEDS_SETUP`) or without a verified endpoint with Wi-Fi up (`NO_ENDPOINT`) nothing is sent
  either. Each refusal is logged as `register_report skipped reason=...` without the URL or the
  endpoint. Wireless Debugging is never switched on and a cached address is not reused without
  Wi-Fi.
- **`KeepADBWebhookSync`:** the one enable and disable path for automatic synchronization, used by
  the settings form and by the widgets' switch (`setAutomaticSync`). The widget switch asks for a
  target state (never a flip), needs a valid saved URL (without one nothing changes and nothing
  is sent: `NEEDS_SETUP`), keeps the opt-out DELETE and refreshes the app, the notification and
  every widget.
- **`KeepADBWidgetState.Webhook.reportNow`:** needs setup, sync off, no endpoint or ready, in the
  order the action checks, so a widget offers the setup, the switch, nothing or the report.
- **PendingIntents for #912 and #913 (`KeepADBWebhookActions`):** "Report now", enable and disable
  of the synchronization (`ACTION_WEBHOOK_SYNC_ENABLE` and `_DISABLE`) and the setup. Explicit and
  immutable; the broadcasts go to the non-exported receiver and are not in its intent filter. No
  widget uses them yet.

### Fixed
- **A widget's opt-out could lose its DELETE to process death (#911, Codex review):** switching
  synchronization off turns the preference off at once and sends the DELETE asynchronously, but the
  receiver returned immediately, so with no service or screen alive the process could be stopped
  with the DELETE still queued. The widget actions now keep their broadcast open (`goAsync`) until
  the DELETE has been attempted, bounded by the same hold limit as "Report now" and finished only
  once. Enabling holds it until the work queued behind it has run; a freshly started process that
  still has to discover its endpoint is not awaited, and its report is sent by the next normal
  synchronization trigger.
- **Limits, stated rather than hidden:** if the process dies mid-DELETE, the hold limit passes or
  the request fails, the registration may remain at the receiver until the user taps "off" again;
  the app never sends a withdrawal on its own at start or on a timer. That retry withdraws the
  report record only while it names the URL saved now; a record of a replaced or cleared URL is not
  retried from there. Like every opt-out, the retry also flushes withdrawals already queued for
  earlier URLs whose DELETE failed (the existing pending-cleanup list): those are registrations the
  app itself made and still owes a withdrawal for.

### Changed
- **The alert's "Report now" needs Wi-Fi:** like the widgets, it reports only while Wi-Fi is up and
  a valid URL is saved; before, it could send a cached endpoint without Wi-Fi.

### Documentation
- `docs/webhook-register.md` describes "Report now" (a push of an enabled synchronization, nothing
  with it off) and the widgets' switch, including the actual order of an opt-out (preference off at
  once, asynchronous DELETE) and what remains after a failure or a process death, without assuming
  any receiver behavior.

### Testing
- `KeepADBWebhookWithdrawalTest`: the disable and enable broadcasts stay open (real pending result)
  until the DELETE or the queued report is out, a hung DELETE is released by the hold limit and only
  once, a cold-start enable ends after the refresh and the next trigger reports; an outstanding
  withdrawal is never sent on its own (not at the application start, not by any trigger or time),
  "off" again retries it only while the record names the saved URL, and a replaced or cleared URL
  leaves the old destination alone.
- `KeepADBReportNowTest`, `KeepADBWebhookActionsTest`, `KeepADBWebhookSyncTest` and
  `KeepADBWidgetStateReportNowTest`: with synchronization off a tap sends nothing and changes no
  preference, also for repeated taps and hours later; with it on a tap reports at once, joins a
  running POST, sends a waiting retry instead of adding a request, drops a waiting debounced
  resync, never sends in parallel (also for two widgets) and leaves a failure to the normal retry
  flow; a missing or invalid URL, a missing endpoint and Wi-Fi down send nothing; an untrusted
  network does not stop the report; the projection and a tap agree; the PendingIntents are explicit
  and immutable and the actions are not in the manifest.

## [1.11.6] - Unreleased

### Added
- **One shared, read-only widget state (#910):** `KeepADBWidgetState` projects what the existing
  components own, for the widgets and the tile, without a discovery or report loop of its own:
  Wireless Debugging on, off, pending (debounce window) or failing, with the cause told apart
  (grant missing or setting unreadable); Keep-Alive disabled, active, waiting or blocked with an
  actionable reason (manual off, no Wi-Fi, untrusted network, unreadable network identity,
  recovery backoff, missing grant), explained with the same predicates as the status card; the
  verified WLAN endpoint with its availability (available, no Wi-Fi, Wireless Debugging off,
  searching, unknown) independent of the toggle, and no inferred ADB session; and the webhook as
  configuration (unconfigured, off, on), activity (idle, sending, retry waiting), newest outcome,
  historical last success and last failure, and a current-delivery claim.
- **Delivery is claimed only while it is current:** the claim holds while the last accepted report
  names exactly the endpoint that is current now and the destination configured now and is still
  the newest outcome. An endpoint or URL change, a later failure, a deregistration, a lost endpoint
  or a restarted process before the endpoint is found again ends it (unknown without an endpoint,
  otherwise not current); a late answer to an older report cannot restore it. The earlier success
  stays as history. The claim is sender-side evidence, not proof of the receiver's state or of a
  computer being connected.
- **Widgets follow the state:** the Keep-Alive and webhook setters, the queueing of a report and
  every report result re-render the placed widgets through the state-only refresh. Rendering and
  projecting read only: they send no report, start no discovery and add no polling. Placing a
  widget keeps running the provider's existing first update, which asks the coordinator to refresh.

### Changed
- **The widget and the tile read their connection details from the projection:** the widget
  privacy switch (#904) now decides in one place; with it on the projection carries no host, port,
  Wi-Fi name or BSSID, and it takes precedence over a per-widget hide option, which can only add to
  it. No visible change; placed widgets keep working.

### Testing
- `KeepADBWidgetStateTest`, `KeepADBWidgetStateDeliveryTest` and `KeepADBWidgetStateRefreshTest`
  cover every state above, the privacy precedence with a field scan of the projection, endpoint
  A to B while A's report completes, a destination change while a report is on the wire, a failure
  after a success, process recreation and endpoint loss, and the re-render triggers.

## [1.11.5] - Unreleased

### Fixed
- **“Save URL” sent the webhook report twice (#918):** saving the URL while the webhook is on
  kicks a coordinator refresh and then an explicit report (#869). When the refresh's POST had
  already finished, the explicit report did not join it and sent a second, identical POST. It now
  joins any report started since its refresh (`KeepADBRegisterClient.requestResyncNowSince`), so a
  save sends one POST; an explicit save without a report from the refresh still reports at once.
  This also removes the flaky failure of
  `KeepADBWebhookFormTest.savingAValidUrlWhileAlreadyEnabledKeepsTheSavedToastAndRefreshes`.

## [1.11.4] - Unreleased

### Changed
- **Privacy is three independent opt-in switches (#904):** the single privacy mode is split by
  area, each switch masking only its own: **app** (every screen and dialog: setup assistant, trust
  decision, Networks list, report history, webhook field, USB host profiles, shared diagnostics,
  toasts), **notifications** (every KeepADB notification, lock screen included) and **widgets**
  (the home-screen widget and the Quick Settings tile). While a switch is on, no Wi-Fi name and no
  unmasked BSSID or address appears in its area; notifications and widgets omit the data (port
  included) and have no reveal, while the app shows partial masks (see below). All three are off on a new installation (`docs/defaults.md`).
- **App switch with a per-screen “Show”:** the app switch is the former `privacy_mode_enabled`
  (key and stored value unchanged). A
  deliberate “Show” (Networks list placeholder, assistant and dialog decision view, webhook field,
  USB profile dialog) lifts the mask for that one part only (a scope: the list, the assistant
  page, the dialog, the field), never for the rest of the screen; it ends when that part ends
  (assistant page change, dialog dismissed), the screen stops or is recreated, or the switch is
  turned on again, and never changes the stored switch. Home screen, Settings network card,
  report history and the Settings USB line have no “Show” of their own; they follow the eye menu.
  A still-open unmasked USB dialog is closed when the screen stops, the webhook
  field is masked again on return. Every host name (DNS or Tailnet name: webhook address,
  endpoint rows, report history, USB profile hosts) is masked as `***` in the privacy display
  (`KeepADBAddressMask.maskHost`, user decision of 2026-11-08; the log lines that use it are
  stricter for names, never weaker). Inside the app the masks are partial by earlier decisions: an
  IPv4 address keeps its first octet and the port stays visible (`192.*.*.*:41234`), an IPv6
  address keeps its first group (`fe80:***`), a BSSID keeps its first and last octet
  (`AA:*:*:*:*:01`); Wi-Fi names are replaced by a placeholder. The setup
  assistant and the “Trust this network?” dialog no longer show the name and BSSID unmasked in
  privacy mode (the exception of #758/#766 is gone); the card, the trust panel and the dialog mask
  them like everywhere else and carry the “Show”. The Networks list's “Show” used to turn the
  privacy mode off for good; it now reveals the list only.
- **Eye menu instead of a flip (review of PR #917, Q9/Q12–Q15):** the eye in the title bars no
  longer flips the stored app switch. It opens a menu with “Show on this screen” or “Hide on this
  screen” (a temporary override of every part of that screen, also while the switch is off; it
  ends when the screen stops or is recreated, the assistant changes its page, or a switch changes,
  and it is never stored) and the three stored switches as check items. The home screen's header
  menu offers the same entries. The icon shows what the screen currently does (crossed-out eye:
  masked). “Hide on this screen” also hides a part revealed before. Shared diagnostics and toasts
  that name a network stay masked under “Show on this screen” (and under a part's “Show”), because
  they can outlive the screen; both are masked under “Hide on this screen”.
- **No blind trust (Q6):** while the trust decision is masked, “Trust” is disabled until “Show”;
  “Block” stays available. The Settings network card's “Allow this access point” likewise waits
  for the eye while the card is masked.
- **Webhook field and USB profiles masked:** with the app switch on, the saved webhook URL appears
  with its host masked and a “Show” instead of the editable field; the USB host profile list shows
  numbered profiles with masked addresses, hides “Edit” until “Show”, and the Settings line names
  no profile. “Share diagnostics” redacts host, port, BSSID and SSID like the feedback draft.
- **Setup assistant:** the three switches sit on the intro page below the intro text (also in the
  variant for existing installations), before any step shows data; they write at once. The
  “Lock screen” step is removed (5 steps instead of 6): its question is the notification switch.
- **Settings:** the “Show connection details in notifications” row is replaced by a “Privacy”
  section with the three switches.

### Security
- **Deliberate weakening for new installations (#904, decision of 2026-11-07):** the former opt-in
  “notification details” (#592) hid port, IP address, USB profile, Wi-Fi name and BSSID in
  notifications by default. The new notification switch is opt-in like the other two and off by
  default, so a **new** installation shows these details (and the “new Wi-Fi” notice has its
  Allow/Block buttons; Allow still requires an unlocked device, Block works on the lock screen)
  until the switch is turned on, on
  the first page of the assistant or in the Settings. They can appear on the lock screen if
  Android shows sensitive content there. Documented in `SECURITY.md`, `docs/defaults.md` and the
  README.
- **A posted trust notice follows the switch at once:** turning the notification switch on removes
  an already posted “new Wi-Fi” notice with details (name, BSSID, Allow/Block buttons). It is not
  re-posted in the neutral form, because the app cannot reliably tell which access point the
  posted notice was for; removing it decides nothing, and the neutral question returns after the
  usual repeat interval.
- **Nothing is loosened for existing installations:** once, at the first start
  (`KeepADBApplication` → `KeepADBPreferences.migratePrivacySplit`, pattern of #760), the
  notification switch is derived from `notification_details_enabled` (absent or `false` = details
  were hidden, so it becomes **on**; `true` = off) and the widget switch is turned on when the old
  privacy mode was on. The widget and the tile showed the port or host before regardless of the
  old privacy mode (the tile masked the host); the derived widget switch keeps that surface at
  least as quiet as before. `privacy_split_initialized` is bookkeeping. The retired key stays
  stored, unread.

### Fixed
- The widget showed the port and the tile a host masked only by the app privacy mode, and the
  main notification followed the app privacy mode as well; the widget and the tile now follow the
  widget switch, the notifications their own switch, so no area is hidden or shown by another
  area's switch.

### Removed
- `LessSecure.NOTIFICATION_DETAILS` and the home-screen less-secure mark for details in
  notifications: they are the default now, not a deviation. The warning reason id stays in
  `KeepADBWarningState.Reason` (never active) so a stored warning state remains valid.
- Strings `settings_notification_details_toggle/_subtext`, `onboarding_details_*` and
  `menu_item_privacy_mode` (source and all 18 locales); new strings `privacy_*`, `usb_profile_hidden_numbered`,
  and a reworded `onboarding_network_privacy_note`, translated into all 18 locales.

### Testing
- New `KeepADBPrivacySplitTest` (migration matrix: new installation, existing with the old privacy
  mode on/off, existing with `notification_details_enabled` absent/on/off, idempotence, the
  assistant's existing-install check), `KeepADBApplicationTest` (first start, per-screen reveal and
  its end), `KeepADBAppPrivacySurfacesTest` (webhook field, USB profiles, shared diagnostics),
  `OnboardingPrivacySwitchesTest` (intro page, the assistant respecting the switches) and, in
  `KeepADBMultiStateContractTest`, one test that turns each switch on alone and checks that only
  its own area (app, notification, widget, tile) loses the endpoint. `KeepADBDefaultsAuditTest`,
  the decision, Networks list, assistant, notification and warning tests follow the new defaults.
  Each new test was checked against a deliberate violation (mask never applied, notification
  following the app switch, a loosening migration, widget or tile ignoring their switch, reveal
  not ended on stop, intro without switches, unredacted export, raw host names) and went red.

## [1.11.3] - Unreleased

### Added
- **Swipe away the warning feedback bar (#906):** after closing a warning card, the bar ("Warning
  card closed", Undo, Do not show again) can be swiped sideways to remove it at once; a short or
  vertical drag leaves it in place. The card stays closed and nothing is muted. TalkBack offers the
  same as the accessibility action "Dismiss". The timeout is unchanged (10 seconds, longer if the
  accessibility settings ask for more time, #889). New `KeepADBSwipeDismissLayout` replaces the
  bar's `LinearLayout` in all six `activity_main.xml` variants; `MainActivityWarningInteractionTest`
  covers swipe, counterexamples and the accessibility action. A swipe-out still animating never
  dismisses the bar of a card closed meanwhile or runs after the activity is destroyed, and a
  timeout during a drag leaves no offset for the next bar (review findings, with regression tests).

## [1.11.2] - Unreleased

### Fixed
- **Mute dialog inset (#905):** the "Do not show again" dialog for several reasons used a custom
  view without the dialog's content inset, so "Mute selected reasons" reached the right edge of the
  dialog. The list and the button now keep the 24 dp inset of the title.
  `MainActivityWarningInteractionTest` checks the inset on both sides.

### Changed
- **CI:** workflow actions moved to their Node 24 majors (`actions/checkout@v7`,
  `actions/setup-java@v6`, `gradle/actions/setup-gradle@v5`, `softprops/action-gh-release@v3`),
  which removes the Node 20 deprecation warning. `setup-gradle` stays on v5: v6 moves caching into a
  proprietary component with separate terms of use.

## [1.11.1] - Unreleased

Documentation-only candidate after `v1.11.0` (versionCode 245); not published. Later changes may
be added and raise the version again before the next release.

### Documentation

- `docs/package-id.md` no longer says that the F-Droid entry still points to hohnepeople.de; it
  records the 1.11.0 links and the fdroiddata merge request !55473 (merged 2026-11-02) for the
  `WebSite` change.
- The F-Droid store description no longer claims that fresh installs leave trusted-network
  filtering off; since #760 they re-enable Wireless Debugging automatically only at trusted access
  points. The feature list names the Networks list and Force mode instead of the removed Wi-Fi
  observation (#769). Takes effect in the catalog with the next stable release.
- `docs/diagnostics.md` and `SECURITY.md` quote the current Settings labels ("Diagnostics &
  Maintenance", "Report a problem or translation", "Also trust by Wi-Fi name").
- The documentation index links `docs/warning-display-state.md`; the release status records
  `1.11.0` as released.
- `CONTRIBUTING.md` adds a documentation check before every stable release: store texts against
  current defaults, the Fastlane changelog, the CHANGELOG release status, quoted Settings labels,
  the docs index, and external references.

## [1.11.0] - 2026-11-01

Stable release after `v1.8.38` (#899). It contains no code change of its own on top of
1.10.18; it bundles the candidates `1.9.1` through `1.10.18` below. Minor bump by project decision
(Tobias, 2026-11-01): the sum of these changes together with the first public release since
`v1.8.38` justifies a new minor version instead of another 1.10.x patch. versionCode 244 stays above
the beta `v1.10.15-beta.2` (240), so beta users receive the update.

### Summary since 1.8.38
- **Setup and home screen:** a setup assistant (Keep-Alive, protection level, permissions, trusted
  Wi-Fi, notification details, optional webhook) and a home screen that only shows real problems as
  closable warning cards, with the security warnings screen behind the warning triangle and
  per-reason mutes in Settings.
- **Network protection:** a Networks list to trust, block and name Wi-Fi access points; fresh
  installs re-enable Wireless Debugging only at trusted access points; optional Force mode, optional
  auto-off on untrusted Wi-Fi and an optional access-point security check (Android 12+). Optional
  "Allow all the time" location access keeps network identity readable after background starts
  (`ACCESS_BACKGROUND_LOCATION`, `FOREGROUND_SERVICE_LOCATION`, both new since 1.8.38).
- **Privacy and security:** connection details are hidden from notifications and the lock screen by
  default, switching on from the tile or the USB notification requires an unlocked device, network
  trust requires device authentication, device-to-device transfer of settings is blocked and logcat
  and diagnostics redact addresses.
- **Webhook register sync:** paced retries (also after restarts and network changes), a clear failure
  warning with Report now and battery hints, and a 24-hour report history; no VPN-specific checks.
- **Interface:** two-column layout on wide screens, app-styled buttons with a visible disabled state,
  accessibility and contrast fixes; the website and feedback links open keepadb.roteson.de.

### Changed
- **Version:** versionName `1.11.0`, versionCode 244; Fastlane note `244.txt` summarizes everything
  since 1.8.38 within the F-Droid limit.

## [1.10.18] - Unreleased

### Fixed
- **Website link text (#900):** the Settings link opened `keepadb.roteson.de` (#754) but still read "HohnePeople.de", and its accessibility label announced HohnePeople.de, in all 20 languages. Both now name `keepadb.roteson.de`. `SettingsWebLinkTest` checks in every `strings.xml` that the link text equals the host of `SettingsActivity.WEBSITE_URL` and the spoken label contains it. The package ID `de.hohnepeople.keepadb` stays (see `docs/package-id.md`).

### Documentation
- `docs/package-id.md`: the F-Droid `WebSite:` status is dated 2026-11-01 (still `https://hohnepeople.de/keepadb`, changed in the fdroiddata merge request of the next stable release).
- F-Droid store screenshots (`fastlane/metadata/android/en-US/images/phoneScreenshots/`): the single outdated screenshot is replaced by 8 current 1.11.0 screenshots (home, Quick Settings tile, new-Wi-Fi notification, setup help, background location, webhook step, trust prompt, networks list), emulator demo data only (#903).

## [1.10.17] - Unreleased

### Changed
- **App-styled buttons everywhere (#895):** shared styles `Widget.KeepADB.Button.Primary` / `.Secondary` carry the values of the buttons spelled out in the layouts (plus a 48dp minimum width for the touch target) and serve buttons built in code (`new Button(context, null, 0, style)`). `bg_btn_primary` / `bg_btn_secondary` gained a disabled state (dark surface, muted red border; it takes precedence over a pressed or focused state the button still carries, Codex review) and the styles a muted label color, so a disabled button no longer looks enabled. Applied to "Muted warnings" in Settings and to Edit/Delete in the USB profile list. A contract test (`ButtonStyleContractTest`) fails on any layout button without a background or style and on any code-built button without an app style or button background; `ButtonContrastTest` now checks the enabled state explicitly (an empty state set is the disabled state) and the disabled contrast; `PrivacyToggleTitleBarsTest` exempts the warnings screen, which shows no network name or address.
- **Home warning feedback (#896):** after closing a warning card, the feedback sits in a calm panel (`bg_panel`) with "Undo" as primary and "Do not show again" as secondary button instead of two full-width platform-default gray buttons; the same in all six `activity_main.xml` variants. The "Mute selected reasons" button of the follow-up dialog uses the primary style (muted until a reason is selected). Behavior unchanged.
- **Security warnings screen (#897):** `WarningsActivity` uses a layout with the header bar of the other secondary screens (back arrow, yellow condensed title) instead of a gray "Back" button. Each reason is a home-style warning card (icon, title, primary "Review"); the mute switches sit in one panel in the Settings toggle style, the label of a switch that cannot be changed muted, with the inactive note muted below; "Reset all mutes" is a secondary button, visibly disabled when nothing is muted. Behavior, focus return and accessibility labels unchanged; the reused card's forward-focus link to its hidden close button is cleared (Codex review).

## [1.10.16] - Unreleased

### Added
- **VPN battery hint (#891):** found in the s20 webhook outage of 2026-11-01 (Samsung froze the VPN app carrying the webhook route in light idle while KeepADB kept Wireless Debugging alive). The shared webhook form (Settings and setup assistant) shows a calm hint while sync is on: a VPN app such as Tailscale or NetBird needs the same battery exemption, with shortcuts to the system battery optimization list (`ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`) and the VPN settings, each with fallbacks. The onboarding battery row adds one sentence while sync is on. Product names appear in text only: no package query, no detection, manifest unchanged (user decision: compatible with #877). The home warning card shows only its title, so it got no extra sentence.
- **Report history (#892):** a new screen, opened from the webhook section in Settings and by tapping the webhook alert, lists endpoint changes and every report/unregister attempt of the last 24 hours, newest first: time to the second, endpoint, HTTP status or error class (timeout, refused, host not found), retry n of m (both taken when the request is sent, so a series restarting meanwhile does not erase it). Stored in its own app-private preference file (`keepadb_report_history`, at most 300 entries, pruned by age and count, expired entries also leave the file on the service heartbeat and on every read (Codex review), repeated endpoint states recorded once; a lost endpoint is recorded, with its host:port, only when a known one is cleared, on every clearing path, before its report or DELETE is queued; Codex review), never the webhook URL. DELETEs at a previous URL after a URL change and deferred cleanups are recorded too, a deferred cleanup with its retry n of 3, an explicit unregister (webhook switched off) always as a first attempt (Codex review). Full addresses with a notice line on top, masked while the privacy mode is on; Clear history; no share or export path, the diagnostics export is unchanged.

### Changed
- **Webhook alert explains itself (#893):** new title "Current ADB port not reported" (also right when the port did not change, e.g. after a resync; Codex review) and text: the current endpoint could not be reported and the register may still list an old port; an always-present "Disrupted since … · last reported …" line (the success time is stored with the URL that accepted it, so a replaced destination, a late answer from the previous one or an older leftover whose URL is unknown is not shown for the current URL; Codex review); KeepADB keeps trying and the alert disappears by itself once a report gets through; the VPN battery tip. The system time is shown (`setShowWhen`), a tap opens the report history and no longer dismisses the alert (swiping still does), and two actions were added: "Battery tips" (Settings at the #891 hint) and "Report now" (one attempt, no polling: a retry waiting for its timer is sent at once, a running POST is joined, a waiting debounced resync is dropped, and the receiver keeps the process alive via `goAsync` until the attempt is done, for at most 28 seconds: long enough for every due cleanup DELETE, a DELETE at a previous URL and the POST itself, each with its 2 s connect and read timeouts, and inside the 60 s window of a background broadcast; Codex review). The text names no endpoint; the lock screen keeps the title only.

### Removed
- **Freshness switch of the webhook alert (#893):** "Name the last successful report" (`register_webhook_freshness_warning`, #868) is gone because the alert now always names both times; a stored value is ignored.

Version note: user decision of 2026-11-01 to ship these as a patch bump, like the earlier 1.10.x feature candidates.

## [1.10.15] - Unreleased

### Fixed
- **Setup assistant keeps a typed webhook URL (#888):** found while testing the local 1.10.14 beta on s20: with the keyboard open the "Save URL" button is out of view, and "Next" left the webhook step and discarded the typed URL. "Next" now applies a typed URL that differs from the stored one exactly like "Save URL" (validated save that also switches sync on, #733); an invalid URL shows the error and keeps the step open. "Skip" writes nothing, and an empty or unchanged field changes nothing, so a webhook switched off on purpose is not switched back on. New `OnboardingStep#beforeNext` hook.
- **Feedback bar after closing a warning card goes away (#889):** the bar with "Undo" and "Don't show again" stayed until the app was restarted. It now expires after 10 seconds, or the longer time Android recommends via `AccessibilityManager#getRecommendedTimeoutMillis`; the card stays closed.

## [1.10.14] - Unreleased

### Added
- **Optional security check of trusted access points (#860):** a new setting in the network section, off by default and shown on Android 12 and later, compares the connection's security tier (`WifiInfo.getCurrentSecurityType`, via `KeepADBNetworkSecurity`) with the tier recorded when the access point was trusted. Tiers are open/OWE/WEP < Personal (PSK, SAE, WAPI-PSK, DPP) < Enterprise, so PSK on a WPA2/WPA3 transition access point is not a downgrade (s20 mesh data point). Every explicit trust of the access point the phone is on records the baseline per BSSID (`trusted_network_<id>_security`), and trusting again re-confirms it; mesh siblings trusted from elsewhere get none. With the check on, a lower or unreadable tier on an entry with a baseline yields the new decision `SECURITY_MISMATCH`: no automatic enable, a prompt that explains the security change, and the decision dialog and the Networks list treat the access point as undecided so it can be trusted again. Blocks and force mode keep their precedence, neither a trusted name nor the legacy "all networks" policy overrides it (Codex review), and entries without a baseline, Android 11 and manual controls are unchanged. Defense in depth, not authentication; documented in `docs/trusted-networks.md` and `SECURITY.md`. User decisions on #860.

### Fixed
- **Security check names the change (#887):** found in the s20 device test of #860: the prompt for a trusted access point that failed the check kept the title "New Wi-Fi network / access point detected", and the Settings network card showed only the generic "not trusted" cause. Both now name the security change (new title and card cause, 2 strings in 19 locales).
- **Security check applies the untrusted-Wi-Fi shutdown at once (#885):** switching the #860 check on while on a downgraded trusted access point now runs the #864 shutdown immediately, as its own switch does, instead of waiting for the next network callback or heartbeat.
- **Webhook re-attempt after a process restart (#884):** the #881 re-attempt only ran while the in-memory series was marked exhausted, so after a restart during a persisted failure episode with an unchanged endpoint it never started. The absence of any series now counts as given up on as well.
- **No untrusted-Wi-Fi exemption for an enable that did not stick (#880):** a manual ON write that Android accepted but reverted recorded the #864 exemption for the access point, which a later enable in Android's own settings could inherit. The exemption is now recorded only unless the readback shows Wireless debugging off; an unreadable readback keeps the previous behavior.

## [1.10.13] - Unreleased

### Changed
- **Sparse webhook re-attempt during a long failure (#881):** once the #866 retry series was given up on and the endpoint stayed the same, nothing reported again until a network change or app restart, which left s20 unreported for about two hours. `KeepADBRegisterClient.reattemptStaleEpisode`, called on the Keep-Alive service heartbeat, now sends one single report at most every 15 minutes after the series was given up on, as long as the #868 failure episode lasts and webhook sync is on. It is one attempt, not a new series, tracked independently of the retry-count setting so changing that setting during the attempt cannot turn it into a series (Codex review); it never starts while a POST runs or a retry or debounced resync is waiting, and a success ends the episode and the re-attempts. Before the re-attempt the cached endpoint is probed with a real connection; an endpoint that no longer answers (adbd rotated its port without a network callback) is not reported, and the endpoint health check reports the new one itself (Codex review). A healthy webhook is still never polled. User decision on #881.

## [1.10.12] - Unreleased

### Changed
- **Webhook failures can be explained afterwards (#881):** a failed report used to log only "Could not update register", so a two-hour failure episode on s20 after an update could not be traced (the request never reached the server; the cause stayed unknown). `KeepADBHttpTransport` now logs the exception class (`SocketTimeoutException`, `UnknownHostException`, ...) and hands the outcome (`http=<code>` or `error=<class>`) to `KeepADBRegisterClient.noteTransportOutcome`, so the adapter itself stays stateless (#700). Every failed primary POST or DELETE, and the success that ends a failure episode, writes a `register_report` diagnostics event (`method`, outcome, retry number) to the diagnostics buffer or debug journal; routine successes add nothing, so a successful report stays one preference write (#317). DELETE events carry the deregistration retry number, and a success of a superseded transaction is not recorded as the end of an episode (Codex review). Only the exception class is used, never its message, so no URL, host or endpoint is logged. Report behavior is unchanged.

## [1.10.11] - Unreleased

### Added
- **Optional shutdown on untrusted Wi-Fi (#864):** a new setting in the network section, off by default, turns Wireless Debugging off while Keep-Alive runs and the current Wi-Fi is not trusted, is blocked or cannot be identified, instead of only notifying (#460). `KeepADBUntrustedShutdown` uses the unified trust evaluation, so a running force mode (#763) suspends it. It runs on the network callbacks, the one-minute heartbeat and when the setting is switched on. A readable untrusted or blocked network switches off at once; an unreadable identity is checked again after 5 s and 10 s (as in #872). A session the user switched on manually stays on while the readable BSSID it was switched on with is unchanged; any other readable access point (trusted ones included), a lost Wi-Fi or Wireless Debugging going off ends that exemption for good, and an unreadable identity never counts as the same access point (Codex review). Only switching on in KeepADB counts as manual, not switching on in Android's own settings (decision on the Codex review); a restart of the Keep-Alive service ends an exemption recorded more than 10 s before it, since a session end in the gap went unobserved. A stopping service cancels a pending confirmation, and a manual enable on an unreadable identity starts the confirmation at once (Codex review). The OFF write goes through the new `KeepADB.applyPolicyOff`, which records no user intent (Keep-Alive stays armed and re-enables on a trusted network), skips while a toggle intent is pending, and re-checks every condition inside the toggle lock immediately before writing. A notification reports the shutdown, or the failure of the write, including an accepted write after which Wireless Debugging still reads as on or cannot be read (Codex review). An identity that turns unreadable between the decision and the guarded write aborts the write and gets the same 5 s/10 s confirmation instead of an immediate shutdown. `SECURITY.md` and `docs/trusted-networks.md` describe the behavior and its limits (best effort, no instantaneous guarantee).

## [1.10.10] - Unreleased

### Changed
- **VPN handling is product-neutral; no Tailscale-specific behavior or wording (#877):** KeepADB is meant to work with whatever VPN or overlay network runs in the background (Tailscale, NetBird, Headscale, plain WireGuard, ZeroTier, a corporate VPN, ...), and an address range does not identify a product: NetBird, for example, also assigns addresses from `100.64.0.0/10`. `KeepADBVpnTransport` now considers every usable IPv4 address (not wildcard, loopback or link-local) of any active VPN network instead of only `100.64.0.0/10`, and still lists one only after the real ADB socket probe on the known port succeeded; with several VPN addresses or networks each candidate is probed in turn until one answers (Codex review). The transport type is `VPN`, labeled "ADB via VPN"; the held-back register event method is `vpn-adb` (formerly `tailscale-adb`, never transmitted because the sender allowlist permits `wlan-adb` only). The VPN row stays debug-only (#548). The USB profile field "Tailnet hostname" is now "VPN/remote hostname"; its stored preference key is unchanged, so existing values are kept. The diagnostics snapshot reports `vpn=on|off` instead of `tailscale=...`. The security advice and the onboarding webhook text no longer name Tailscale.

### Removed
- **Tailscale status card and "Tailscale may be disconnected" hint (#877):** the debug-only status card (#537/#581, `KeepADBTailscaleStatus`) with its package-visibility query for `com.tailscale.ipn`, and the webhook-card hint (#561/#875, `KeepADBTailnetHeuristic`) that guessed a Tailscale outage from the URL. The webhook card now reports only whether the last report was delivered; it does not guess a network cause. The #868 failure alert is unchanged.

## [1.10.9] - Unreleased

### Fixed
- **No "Tailscale may be disconnected" hint while Tailscale is active (#875):** the webhook card showed the #561 hint for every failed report to a tailnet-looking URL, even while the same screen reported `Tailscale: active` (observed on s20 while the register server itself was stopped). `MainActivity.refreshWebhookStatus()` now also requires the read-only `KeepADBTailscaleStatus` to be anything other than `ACTIVE`; for inactive, unknown or not installed the hint shows as before. The Tailscale line and the hint are drawn from one status snapshot, also when only the register listener fires after a report (Codex review), so they cannot disagree.

### Documentation
- **Limits of network identity (#863):** `SECURITY.md` and `docs/trusted-networks.md` now state that SSID and BSSID can both be imitated and that a BSSID match recognizes but does not authenticate an access point; that a copied BSSID alone neither defeats WPA2/WPA3 nor grants an ADB shell (paired hosts, TLS); that network trust gates automatic enabling only and does not switch already enabled Wireless debugging off (#864); and that a security-type check (#860) could reveal some downgrades without proving identity. The in-app texts already make no stronger claim, so no new localized text was added.

## [1.10.8] - Unreleased

### Fixed
- **Webhook warning on time after deep sleep, and not lost without notification permission (#870):** the next check of the #868 failure episode (warning after 1 min, reminder after 1 h) was a main-thread timer on uptime, which stands still in deep sleep and Doze, so the reminder could arrive hours late or only at the next report outcome. It is now one inexact `AlarmManager.setAndAllowWhileIdle` alarm on elapsed realtime, delivered through `KeepADBReceiver` (`ACTION_WEBHOOK_ALERT_CHECK`); it also survives a process death and only re-reads the persisted episode. Inexact on purpose: no exact-alarm permission, and the text names no exact time. An alert now counts against the episode only once it was actually posted: without `POST_NOTIFICATIONS` nothing is counted, no immediate re-check loop is armed, and the alert that is due is shown at the next report outcome or when the app comes to the foreground (for example after the permission was granted). The #866 retry delays stay uptime-based by decision: the series is short and bounded, and the network event on wake-up (#867) starts a fresh report anyway.

### Changed
- **Saving the webhook URL reports again, also after the retries were given up (#869):** once a #866 retry series was exhausted, refreshes for the same URL and endpoint no longer sent anything, so after repairing the server the device stayed unreported until the next network event. Tapping **Save URL** in Settings, with the URL unchanged, now reports the current endpoint at once through `KeepADBRegisterClient.requestResyncNow`. It skips the #867 debounce and replaces a waiting debounced resync, but joins a POST that is running or a retry that is scheduled, so there is no parallel request and no postponed retry. Ordinary refreshes keep joining the exhausted series; there is no timer and no polling.

## [1.10.7] - Unreleased

### Fixed
- **No false "Current Wi-Fi is not readable" notification during access-point roaming (#872):** switching between access points of the same network drops the association for a few seconds while the network callback still reports Wi-Fi, so a single read could find the BSSID unreadable and post the identity-unavailable notification at once (seen on s20: a 3.4 s reassociation, about once a day because of the 24 h throttle). The first unreadable read now only starts a confirmation that checks again after 5 s and after a further 10 s; the notification is posted only if the identity is still unreadable on Wi-Fi at all three checks. A readable identity, lost Wi-Fi, Keep-Alive switched off, or a changed policy ends the confirmation silently without consuming the 24 h throttle, and further blocks during the about 15 s join it instead of restarting it. Automatic re-enable stays fail-closed throughout; only the notification waits.

## [1.10.6] - Unreleased

### Added
- **Bounded retries for failed webhook reports (#866):** a failed endpoint-report POST starts a retry series. The next attempt is scheduled only after the previous one completed, using the Fast (2, 5, 10, 20 s), Standard (5, 15, 30, 60 s, default) or Gentle (15, 30, 60, 120 s) profile and at most four retries; Settings can choose fewer. Repeated coordinator refreshes for the same report join the series instead of sending parallel POSTs or postponing the retry, and an exhausted series stays quiet until a new endpoint, URL or enable change or a network event. Every retry rechecks sync state, URL and the current endpoint and is dropped when obsolete; deregistration and unavailability cancel it. The success time is stored only after a successful POST. Failed DELETE cleanup keeps its own mechanism.
- **Webhook resynchronization on network changes (#867):** a Wi-Fi network becoming available or a change of the system default network (including a VPN coming up) requests a fresh report even when the endpoint is unchanged. Callback bursts are debounced into one attempt 2 s after the last callback; the attempt joins a running POST or a scheduled retry and otherwise starts a new series. No polling and no Tailscale-specific code; ADB and Keep-Alive behavior are unchanged.
- **Balanced webhook warnings (#868):** a continuous period without a successful report shows one warning after one minute and one reminder after an hour on a new "Webhook warnings" channel, reusing a single notification, then stays quiet until a report succeeds. A new freshness setting (default on) names the last successful report or that none was observed; the text always states that it describes KeepADB's reports, not whether the network or server is down. The episode follows report outcomes only; success, deregistration, disabled sync or a lost endpoint end it and remove the warning. After a process restart, the next report outcome re-evaluates the persisted episode.

### Changed
- **Coalesced webhook reports (#866):** a repeated report for the same URL and endpoint while one is queued, running or waiting for its retry no longer dispatches an additional POST.

## [1.10.5] - Unreleased

### Changed
- **Beta releases via GitHub prerelease tags:** `release.yml` now accepts tags of the form `vX.Y.Z-beta.N`. The `-beta.N` suffix is stripped before the tag is checked against `versionName`, `CHANGELOG.md` and the Fastlane changelog, and the GitHub release is created as a prerelease that is not marked as latest. Tags are matched strictly as `vX.Y.Z` or `vX.Y.Z-beta.N`; anything else fails the release check. Stable `vX.Y.Z` tags behave as before. A beta installs over the stable app (same package ID and signing key); a stable release must carry a higher `versionCode` than any beta of the same version so that beta users receive it as an update. The official F-Droid metadata ignores beta tags (fdroiddata MR !52391, `UpdateCheckMode: Tags ^v[0-9]+\.[0-9]+\.[0-9]+$`). No app behavior changes and no version bump.

### Documentation
- #858: English is the canonical language for maintained project documentation and code comments. The README and current technical guides are aligned with that rule; localized Android resources and store metadata remain localized. No app behavior changes.

## [1.10.4] - Unreleased

### Removed
- **Orphaned Settings language resources (#852):** Remove `settings_language_label` from all 19 resource variants and the unused `ic_translate` drawable left behind after the Settings entry moved to the native overflow menu. The current language selection entry and translated UI remain unchanged.

## [1.10.3] - Unreleased

### Fixed
- **Register-client test isolation (#855):** drain asynchronous test requests before clearing Preferences or replacing their fake transport. A timed-out reset preserves in-flight test state until a later drain succeeds, avoiding cross-test writes and accidental real HTTP requests under CI load.

## [1.10.2] - Unreleased

### Fixed
- **Accessible security-warning count (#850):** the warning button description uses the appropriate singular or plural form for the number of active reasons in all 19 supported languages. The visible button and its reason count are unchanged.

## [1.10.1] - Unreleased

### Changed
- **Settings language entry in native toolbar overflow (#840):** Language opens the existing selection dialog from the platform overflow menu. Back navigation and the shared privacy eye remain visible with their existing behavior. The wrapping title shares the remaining header width, and the menu retains the selected-language accessibility description.

## [1.10.0] - Unreleased

### Added
- **One-time upgrade notice in the setup intro (#828):** established installations entering their first assistant see the four-sentence #827/#848 audit notice once, with a persisted display marker. Fresh installations, completed assistants and standalone steps are excluded. It explains the irreversible removal of the old Wi-Fi observation history, preserved protection/trust, Keep-Alive and webhook settings, first-start warning cards, persisted dismissal for the same active reason and the security-warning overview. The notice changes no settings and is translated into all 19 supported languages.

### Fixed
- **Indonesian resource selection (#828 acceptance):** the translated resources use Android's legacy `values-in` qualifier while language selection keeps the public `id` tag. Indonesian now resolves the translated interface and upgrade notice instead of falling back to English. Runtime resource contracts and the 19-language intro test require actual translated resource resolution; the source-text injection workaround was removed.

## [1.9.52] - 2026-10-09 (unreleased)

### Changed
- **Readable assistant tasks on wide windows (#839):** Keep-Alive, notification-detail and normal protection options share comparison rows from 600 dp. Legacy, Force and customization remain separate tasks. Choice pages are centered and capped at 840 dp; explanation and form pages at 640 dp. Existing navigation and explicit-save behavior remain intact, including pending selections and webhook URL drafts through recreation.

## [1.9.51] - 2026-10-09 (unreleased)

### Added
- **Two-column task areas for wide displays (#838):** Main screen presents Wireless Debugging and Keep-Alive in two side-by-side task areas starting at 600 dp (tablets and landscape viewports). Warnings and security advice banners remain full-width above both columns. Content is capped with max-width and centered on wide viewports (840–1024 dp). Default single-column layout on narrow screens (< 600 dp) and all view IDs and bindings remain unchanged.

### Fixed
- **Button focus and pressed contrast states (#837):** Primary button background in `bg_btn_primary` switches to `@color/muted_red` in focused and pressed states and maintains a distinct 2dp `@color/bright_yellow` focus indicator stroke. This guarantees WCAG 2.1 AA relative luminance contrast (>= 4.5:1) for `title_yellow`, `night_text`, and white text across all primary button surfaces. Button actions, brand identity, and layout dimensions remain unchanged.

## [1.9.50] - 2026-10-09 (unreleased)

### Fixed
- **Warning/endpoint lock order (#826, #846):** Warning observation reads only the permission and guarded settings value it needs, so synchronous endpoint callbacks cannot deadlock with a concurrent warning snapshot. Warning conditions and actual ADB, protection and Force behavior are preserved.

## [1.9.49] - 2026-10-09 (unreleased)

### Fixed
- **Stale warning feedback (#826, #845):** A close or mute action from an older display cannot acknowledge a reason that disappeared and returned. Independent reason episodes preserve acknowledgments of unchanged reasons, and an old Undo cannot erase a newer dismissal. Rotation preserves the feedback's original episodes. Actual protection, Force and ADB state remain unchanged.

## [1.9.48] - 2026-10-08 (unreleased)

### Added
- **Dismissible warnings and security overview (#826):** Each home warning has an independent close button and persistent acknowledgment of its exact reason set. A header triangle continues to list active security reasons with direct review links, including after a card is closed. Individual noncritical reasons can be muted and restored in Settings → Miscellaneous; system permission and Force can never be muted. At most three cards appear in priority order. Fresh installations also see less secure settings.

### Security
- **Warning episode persistence (#826):** Successful Force activations atomically receive a separate display token; clock rebasing preserves it. Unknown legacy Force writes conservatively invalidate an old acknowledgment once on upgrade. Warning storage is additive and versioned, rejects critical mute IDs, preserves unknown or malformed stored schemas, and never changes ADB, protection, Force duration or the advice banner preference.

### Fixed
- **Integration regression coverage (#841):** Decode absent/null warning signatures conservatively, retain the operational warning explanation before concrete reasons, and align existing lifecycle and accessibility resource contracts with setter observation and independent close targets.

- **First-touch warning controls (#842):** Return keyboard/accessibility focus without making buttons consume the next touch solely for focus acquisition. Native Touch events, rather than only programmatic clicks, cover the triangle path.

- **Late review-row focus (#842):** Reapply the exact Settings review target once when window focus arrives, so an Android 11 window entering touch mode cannot discard the early request.

## [1.9.47] - 2026-10-08 (unreleased)

### Changed
- **Home advice banner position (#820):** Move the dismissible security & network advice banner to the top of the main screen content area (below optional warning cards and above the main toggle controls). When dismissed, it collapses with zero layout gap.

### Fixed
- **CI test flake & webhook register executor cleanup (#831):** Prevent spurious deregistration DELETE tasks during unit tests and activity lifecycles when no prior registration or an empty endpoint is present. In `MainActivityWebhookStatusTest`, isolate tests using `KeepADBFakeHttpTransport` so background activity lifecycle calls never reach real network sockets or exceed executor drain timeouts in CI.

## [1.9.46] - 2026-10-08 (unreleased)

### Changed
- **Persistent notification settings (#822):** Remove the redundant main-page switch. In Other settings, show the enforced notification while Keep-Alive is active, disable changes, retain the saved choice for afterwards, and explain notification purpose and privacy in every supported language.
- **Direct settings entries (#821):** Add one-shot Webhook and Other card entries, plus a network-heading entry for the menu while preserving the existing protection-row target. Share the language picker between home and settings, restore its lifecycle, and launch the full setup assistant directly from home.
- **Home settings dropdown menu (#823):** The settings button on the main view now opens a quick-link dropdown menu (Language, inline Privacy mode toggle with live checkbox, All settings, Setup assistant, Network, Webhook Sync, USB-ADB, Other) and the privacy eye is removed from the home header to keep the title bar to at most two buttons. Toggling privacy mode from the menu updates the app-wide setting immediately without dismissing the menu.

## [1.9.45] - Unreleased

Etappe E16 patch candidate (versionCode 217), packages #811, #812 and #817 (callers of `KeepADB.ToggleResult`), #813 and #815 (blocked access points, rename dialog text, way-back note), #818 (selected row vs. focus ring) and #810 (unused string) on top of 1.9.44; no release. The version 1.9.44 stays as it is. Date of the work: 2026-10-07.

### Changed
- **USB notification, manual "Enable Wifi-ADB" tap (#811):** the error text "Check permission" appears only when the tap failed because of the `WRITE_SECURE_SETTINGS` grant (permission missing or SecurityException). Any other failure (write rejected, a newer intent won) now shows a neutral text, "Could not enable Wireless Debugging." (new string `usb_notification_handover_error_generic`, translated in all 19 locales). `KeepADBUsbHandover.handleManualAction` keeps its boolean return value and records the cause in `lastManualActionResult()`; `KeepADBUsbNotification.reportManualActionResult` takes the `ToggleResult`.
- **Allowing a network in the decision view (#812):** `KeepADBReceiver.trustBssidAndAttemptConnect` returns a `TrustAttempt` (enabled, permissionFailure) and `NetworkDecisionView.trust()` uses the cause instead of reading the permission a second time. One corner differs: if no enable is attempted at all (Keep-Alive off, the guard refuses), the permission hint is no longer shown for a missing grant, because nothing needed it; a SecurityException with the grant still present now shows the hint.
- **Widget, tile and main switch (#817):** a refused secure-settings write (`SECURITY_EXCEPTION`) now points at the permission like the service, the disable action and the trust prompt do; before, these three showed the generic "toggle failed" text. Only visible when the grant reads present but the platform still refuses the write.
- **Rename dialog text (#815):** `network_ap_rename_message` says the own name changes neither the Wi-Fi name nor which access points are trusted *or blocked*, in all 19 languages, since the dialog is also used for blocked access points.
- **Selected row vs. focus ring (#818):** `bg_card_clickable.xml` told the deep-link mark (2dp `title_yellow`) and the keyboard/TalkBack focus ring (1.5dp `title_yellow`) apart only by 0.5dp, and because `focused` came first a row that was both lost its mark. The focus ring is now `bright_yellow` 2dp, the selected row gets the amber-tinted `advice_surface` fill besides its `title_yellow` frame, and a new `selected+focused` item (listed before `focused`) uses the amber fill with a 3dp `bright_yellow` ring. Existing color tokens only; the app has a single dark theme (no night variant). This is a visual change that was verified statically only; the check on the emulator is still open.

### Fixed
- **Networks list (#813):** trusting a blocked access point lifts its block first (the trust write refuses a blocked target, #760), so a write that stores nothing used to leave the access point unblocked and its stored names gone. `KeepADBNetworkListActions.trustBlockedAccessPoint` now puts the block back with its stored Wi-Fi name and own name in that case and reports `FAILED`; a successful trust behaves as before.

### Removed
- **Unused string (#810):** removal of unused string key `location_permission_panel_fallback_body` in all 19 locales.

### Documentation
- Javadoc of the background-location dialog in `KeepADBNetworkCard` re-wrapped (#817, point 3).
- `docs/trusted-networks.md` (#815): the way-back note for the stored names says that an older version blocking the same address again, without the name keys, can bring old name remnants of that address back in the list (display only).

### Testing
- #811: `KeepADBUsbHandoverUnlockGateTest` drives the real receiver tap per cause (grant missing, SecurityException, rejected write, cause does not stick), `KeepADBUsbNotificationTest` pins the text per `ToggleResult` in German.
- #812: `NetworkDecisionActivityTest` and `KeepADBToggleResultCallersTest` pin the hint per cause (attempted and failed, rejected, SecurityException, nothing attempted).
- #817: one test per surface for `SECURITY_EXCEPTION`; `SUPERSEDED` for disable action, widget, main switch, tile, trust answer and USB tap; `GUARD_ABORTED` and `SUPERSEDED` for both service callers (new test helper `KeepADBIntentRaceHook`); `KeepADBToggleSchedulingTest` pins that manual sources are never `MANUAL_INTENT_PENDING`.
- #813: `KeepADBStoredNamesTest.listTrustWhoseWriteFailsKeepsTheBlockWithItsNames` fails a trust write through the new `TrustWriter` seam and pins the block, both stored names and the rest of the preferences.
- `KeepADBCardSelectorContractTest` pins the selector structure (selected+focused resolves to a look different from focused-only and selected-only; focused and selected differ in fill or color, not only width).

## [1.9.44] - Unreleased

Etappe E15 patch candidate (versionCode 216), packages #795 (cause-carrying result of `KeepADB.setEnabled`), #797 (point 2, label of the background-location dialog) and #809 (release status sentence) on top of 1.9.43; no release. The version 1.9.43 stays as it is.

### Changed
- **`KeepADB.setEnabled` result (#795):** the method returns a `KeepADB.ToggleResult` instead of a boolean. Besides success it names why a request did not go through: permission missing, security exception, write rejected, guard abort, superseded, manual intent pending. `isSuccess()` replaces the old boolean; behavior, scheduling and bookkeeping of the call are unchanged. The Keep-Alive service and the notification and trust actions no longer show the "permission missing" hint for a rejected write, a guard abort or a skipped request; widget, tile and main switch take the cause from the result instead of a second permission read.
- **Background-location dialog (#797, point 2):** the neutral button is labeled "Choose protection level" instead of "Trust all Wi-Fi networks instead"; the string key is renamed to `location_permission_panel_protection_button` (19 locales). The tap behavior is unchanged (it still opens the protection step of the setup assistant, see #782). With this, all points of #797 are done.

### Fixed
- **Misleading permission hint (#795):** a keep-alive or notification action whose write was rejected, aborted by a guard or skipped no longer reads as a missing `WRITE_SECURE_SETTINGS` grant.

### Documentation
- **Release status (#809):** the sentence in "Release status" names the range of unreleased candidates (`1.9.1` through `1.9.44`) instead of listing every version; the version history below is unchanged.

### Testing
- #795: all existing call sites of `KeepADB.setEnabled` in the tests are adapted to `isSuccess()` without weakening an expectation; `KeepADBToggleSchedulingTest` pins every failure cause and the automatic callers, `KeepADBToggleResultCallersTest` pins the user-facing messages per cause, `KeepADBServiceLifecycleRobolectricTest` covers the service paths.
- #797, point 2: `SettingsBackgroundLocationDialogTest` pins the button label of the protection step.

## [1.9.43] - Unreleased

Etappe E14 patch candidate (versionCode 215), packages #796 and #802 (names stored with trusted entries and blocked access points, decision of 2026-10-07, option A) on top of 1.9.42; no release. The version 1.9.42 stays as it is.

### Added
- **Networks list (#802):** the dialog of a blocked access point offers "Rename". The own name is stored with the block (`blocked_bssid_name_<bssid>`), shown in the row above the address like the own name of a trusted access point, and sorts the row. Reset and cancel work as for trusted rows; a rename for a block lifted in the meantime stores nothing. New string `network_ap_rename_title_blocked` in all languages. Trusting a blocked access point from the list carries the name to the new entry, blocking a trusted one moves its own name to the block, "Lift block" drops it.

### Changed
- **Stored names (#796, #802):** a trusted entry remembers the Wi-Fi name it was trusted under (`trusted_network_<id>_ssid`), a block remembers the Wi-Fi name it was blocked under (`blocked_bssid_ssid_<bssid>`; best known name: the caller's, else the app's own record of the access point, else its trust entry). Both are optional and additive: entries and blocks stored before this version have no name, are never rewritten or completed, and an older app version ignores the keys. The trust label stays what the caller passed, so the derived comfort-switch names (`Entry.ssid()`) are unchanged; the stored name feeds only the list (`Entry.listSsid()`) and no trust or block decision (pinned by `KeepADBStoredNamesTest.everyDecisionIsTheSameWithAndWithoutTheStoredNames` and the contract test of the decision methods).
- **Trust from the list (#796):** `KeepADBReceiver.allowBssidOnly` takes an optional known name that is stored with the new entry as display data only; the refusal while a Wi-Fi name is blocked still reads just the name of the label or the current connection, never a stored name (it may be stale; pinned by `KeepADBStoredNamesTest.listTrustOfABlockedAccessPointIsRefusedByTheNameTheCallerPassesNeverByAStaleStoredName`).

### Fixed
- **Networks list (#796):** a trusted access point whose label is only its BSSID read "Trusted" although its Wi-Fi name was blocked (except for the current network). The list now files and evaluates a row under the stored name when neither the label nor the current connection supplies one, so such an entry reads "Blocked" (reason: name) from now on. Display only: the connection decision reads the live name and is unchanged. Entries stored before the field have no name and keep the documented limit: they read "Trusted" in the list until they are trusted again, while the block holds when they connect.

### Documentation
- `docs/trusted-networks.md`: new section "Gespeicherte Namen" (what is stored, where it is used, the limit for old entries, carry-over, privacy boundaries), the additive keys and the way back, rename of a blocked access point.

### Testing
- `KeepADBStoredNamesTest` (old state read without a single write, round trip, leftover keys, decisions identical with and without stored names, writers on their real paths, no name in the diagnostics export or the register sync), plus cases in `KeepADBNetworkListTest` and `NetworkListNetworksViewTest` (the #796 case with and without the name block, rename, reset, cancel, stale dialog, carry-over, privacy mode). The contract test of the decision methods now also bars the stored name.

## [1.9.42] - Unreleased

Etappe E13 patch candidate (versionCode 214), packages #803 (Enter in the webhook URL field, test cleanup), #806 (register reset rule hygiene) and #805 (points 1 and 2, screen reader focus and role) on top of 1.9.41; no release. The version 1.9.41 stays as it is.

### Changed
- **Accessibility (#805, point 2, #801):** the tappable Keep-Alive level line is exposed to TalkBack with the button role via an `AccessibilityDelegate`.

### Fixed
- **Webhook URL field (#803):** Enter on the keyboard closes it again. The field now uses the raw URI input type with the IME action Done instead of the multi-line flag; the wrapping and the line-break filter from #791 F6 are unchanged.
- **Accessibility (#805, point 1, #799):** the deep-linked network row receives screen reader focus after the scroll (`performAccessibilityAction(ACTION_ACCESSIBILITY_FOCUS)`); without touch exploration this has no effect.

### Not done (open)
- **#805, point 3:** look and scroll behaviour on an AVD or device are still open and not verified.

### Testing
- #803: removed unused imports and a dead helper in `OnboardingCopyCommandTest` and `OnboardingDisplayFindingsTest`.
- #806: removed duplicate manual `KeepADBRegisterClient` resets from `KeepADBNotificationWebhookStatusTest` and `KeepADBServiceLifecycleRobolectricTest` (the rule already applies them). `KeepADBRegisterClientResetRule` now fails with an `AssertionError` when the register executor does not drain in time instead of ignoring the timeout; the test seam `KeepADBRegisterClient.awaitIdleForTesting` now returns `boolean`. No user effect.

## [1.9.41] - Unreleased

Etappe E12 patch candidate (versionCode 213), packages #793 (register-state test hygiene), #799 and #798 (deep link to a Networks list row), #797 (points 1 and 3) and #801 (Keep-Alive line tap) on top of 1.9.40; no release. The version 1.9.40 stays as it is.

### Added
- **Networks list (#799):** `NetworkListActivity` accepts `EXTRA_FOCUS_BSSID`. On a fresh open it marks the row of that access point (selected state with a thicker frame), unfolds a "show more" group if the row is folded away and scrolls the row into view. Without the extra, or without a matching row, the list opens as before (when only the current-network card matches, it is marked only if it is tappable; the card sits at the top anyway). The status line of the home screen (#790) sets the extra for a decided network.

### Changed
- **Keep-Alive line (#801):** a tap on the line that names the protection level ("Protection level: ...") opens the settings with the network card expanded and its protection level row in view (UX concept 5.3, point 1). New `SettingsActivity.EXTRA_FOCUS_NETWORK`, handled like `EXTRA_FOCUS_FORCE`; it is a new extra with a sender, not the unused one removed in #786. While the force mode is on the line names no level and stays no tap target. The tappable line is at least 48 dp high, shows the chevron of the other rows that lead on and has press feedback; none of that applies in the force mode. No text changed.

### Fixed
- **Trust decision (#798):** tapping the "new Wi-Fi" notification for an already decided access point showed only a toast. It now also opens the Networks list on that access point's row; an open question still shows the dialog, an expired request still only the toast.
- **Location permission marker (#797, point 1):** "the location permission was asked before" was stored per activity (assistant, networks list and Settings card each in their own preferences file). After one screen had asked and the system had stopped asking, the button on another screen still sent one idle request before it led to the app settings. A small app-wide marker (`keepadb_permission_asks`, outside `keepadb_prefs`, so it does not count as a stored setting of an existing installation) is now written next to the old per-activity keys and read by all three screens; the old keys stay as they are.

### Documentation
- **Release notes 211 (#797, point 3):** the last sentence of `changelogs/211.txt` ("Leftover code ... is gone") was an implementation detail and is dropped; the text belongs to the still unpublished 1.9.39. The 1.9.39 entry of this file is a developer log and stays as it is.
- **#797, point 1, intro count:** checked and no longer applicable as a defect. Since #768 the assistant can change both the webhook over `http://` (webhook step) and an active force mode (protection step), so the intro of an existing installation counts them correctly; a test now pins that (`OnboardingActivityTest.existingIntroMarksAnHttpWebhookAndAnActiveForceEachOnItsOwn`).

### Not done (open)
- **#797, point 2:** the label "Trust all Wi-Fi networks instead" still leads into the protection step; a new label is a string in 19 locales and needs a product decision. Done in 1.9.44: the button reads "Choose protection level". With that, all points of #797 are done.

### Testing
- #793: `KeepADBWebhookFormTest`, `SettingsActivityTest`, `KeepADBNotificationWebhookStatusTest` and `KeepADBServiceLifecycleRobolectricTest` now apply `KeepADBRegisterClientResetRule`, so static `KeepADBRegisterClient` state (registration, op generation, transport, executor) no longer depends on earlier test classes. Each class has a `theRegisterClientResetRuleIsAppliedToThisClass` pin test. No product code changed.
- #797, point 3, second half: `MainActivityWarningsTest.aNameTrustedWhileTheLineWasShownOpensTheListOnThatAccessPoint` covers the `TRUSTED_NAME` branch of the status line (#790) on its own. #799: `NetworkListDeepLinkTest` also pins that a rotation and a later redraw do not mark the row again, that the privacy mode drops the wish, and the fallback to the current-network card.
- New tests `LocationAskedAcrossScreensTest` (assistant to Settings and Settings to assistant, plus the control without an earlier asking) and `MainActivityKeepAliveLineTapTest` (tap target, force-mode counter-check, Settings expands the card only when asked); the intro pin in `OnboardingActivityTest`. Mutations in a disposable copy, all red: old Settings card without the shared marker, shared marker not read, no click listener, listener also in force mode, Settings ignoring the extra.

## [1.9.40] - Unreleased

Etappe E11 patch candidate (versionCode 212), package #791 (display findings F2 to F9 of the AVD acceptance) on top of 1.9.39; no release. The version 1.9.39 stays as it is.

### Fixed
- **Networks list (F2, #791):** the tappable "Current network" card (trusted or blocked) lost its inner padding when the clickable background replaced the panel background, so the badge touched the frame; the 16 dp inset is restored.
- **Force dialog (F4, #791):** the title is now the first line of the scrolled content instead of a fixed title bar that half-covered the "How long?" heading while scrolling.
- **Setup assistant (F5, #791):** on narrow or large-font displays "Back" and "Skip" share one row below "Next", so the bottom bar takes two rows instead of three (about 32 % to 23 % of the screen at 320 dp and 200 %).
- **Webhook URL field (F6, #791):** the field accepts wrapped input (line breaks are filtered out of the URL), so the example hint is no longer cut off at 200 % font size.
- **Setup assistant intro (F8, #791):** the app mark stands above the title instead of below the body text.
- **Home screen (F9, #791):** without the system permission an endpoint found earlier is no longer shown; the line reads "Endpoint unavailable".

### Changed
- **Warning texts (F7, #791):** "Settings missing for reliable Keep-Alive: N" and "Settings marked less secure: N" are now sentences without a bare count, in all languages.
- **Keep-Alive line (F8, #791):** names the protection level ("Protection level: ...") except while the force mode is on.
- **Setup assistant, permissions step (F8, #791):** the missing system permission offers "Copy command" next to the adb command; two new strings in all languages.

### Not done (open in #791)
- **F3:** the dialog of a blocked access point has no "Rename". Blocking removes the trust entry, and names are only stored on trust entries; a name for a blocked access point needs a new data model and a product decision.
- **F8, tap target:** the Keep-Alive line does not yet lead to the network area of the settings (UX concept 5.3, point 1).

### Testing
- New tests `NetworkListNetworksViewTest` (card padding), `KeepADBForceDialogTest` (title in the scrolled content), `OnboardingDisplayFindingsTest`, `OnboardingCopyCommandTest` and `MainActivityDisplayFindingsTest`; each fails without its fix. Rendering was checked on the AVD (screenshots outside the repository).

## [1.9.39] - Unreleased

Etappe E10 patch candidate (versionCode 211), packages #788, #790 and #782 on top of 1.9.38; no release. The version 1.9.38 stays as it is.

### Removed
- #788: The dead readers of the BSSID history are removed. Since the one-time discard of #778 nothing wrote the history and the three readers only found empty data: `KeepADBNetworkActions.offerAdditionalMeshBssids` (the mesh offer of #686; `allowAccessPoint` lost its `offerMesh` parameter and no longer returns a dialog, so allowing an access point allows exactly that one), `KeepADBNetworkList.observedNames`, and `KeepADBAccessPointBand.readStored` with `displayBand` (the band shown is the live reading only). `KeepADBBssidHistory` keeps only `discardLegacyOnce` and its marker; `recordObservation`, the getters, `clearBands` and `clearHistory` are gone, as are `KeepADBPreferences.isWifiApsFeatureEnabled` and `setWifiApsFeatureEnabled` (the key constant stays as the name of the legacy value, and no key is deleted or rewritten). The four `settings_trusted_network_mesh_*` strings are removed from all 19 locales and the mesh dialog bookkeeping from `KeepADBNetworkCard`. Behavior of a new installation is unchanged; an updating installation behaves as after #778.
- #788: `docs/trusted-networks.md` and `docs/defaults.md` describe the state after the removal. Known limit: a trust entry whose label is only the BSSID and whose Wi-Fi name was never stored has no name in the list "Networks", so a name block on that network is not shown for it (the row reads "Trusted"); the decision on connecting uses the live name and still blocks. Entries with the name in their label show "Blocked" (pinned by `NetworkListNetworksViewTest.aTrustedAccessPointUnderABlockedNameShowsBlockedWithTheReasonAndNeverTrusted`).

### Fixed
- #790: The home status line of a network the user blocked (access point or name) no longer says "not trusted. Tap to decide" but "blocked. Tap to open the network list" (new strings `status_off_keep_alive_blocked_by_user` and `status_tap_to_open_list` in all 19 locales). Its tap reads the decision when it happens: blocked, or trusted in the meantime, opens the Networks list (its top card is the current network; the list has no per-row entry point, so no row is scrolled to) instead of the decision dialog that could only answer with the toast "You have already decided about this network."; an undecided network still opens the decision dialog. `NetworkDecisionActivity` and the decision component are unchanged.

### Changed
- #782: The neutral button "Trust all Wi-Fi networks instead" of the background-location dialog (`KeepADBNetworkCard`) no longer sets `MODE_ALL_WIFI` itself; it opens the protection step of the setup assistant (`OnboardingActivity.stepIntent`, `Step.PROTECTION`), where the level is explained and chosen. The label is unchanged.
- #782: A single assistant step opened from a notification no longer turns into the full assistant: `OnboardingActivity.leave` starts the home screen with `MainActivity.EXTRA_SKIP_ASSISTANT_ONCE`, and that start does not hand over. The assistant is still not marked closed, so the next plain start hands over once, as before; every way out of the full assistant closes it, so there is no loop. The existing/new decision is already stored by the single step.

### Documentation
- #782: The changelog of 1.9.32 (part a of #761) named three steps and the old `EXTRA_STEP` list; it now says that part a ships three steps and what the finished assistant has (six steps, `EXTRA_STEP` also `permissions`, `network` and `webhook`). Point 4 of the issue (intro counts of webhook/force before #768, location marker per activity) was not examined.

### Testing
- #788: `KeepADBBssidHistoryDiscardTest` seeds the old keys directly and pins that a leftover history names nothing in the list (mutation: a reader of the raw keys re-added in `KeepADBNetworkList`, red); tests that seeded the history through the removed writer now name the access point through the current connection or seed raw keys; `KeepADBDefaultsAuditTest` classifies `wifi_aps_feature_enabled` as a record key and drops the two removed key constants; the tests of the removed readers and the mesh dialog are deleted.
- #790: `MainActivityWarningsTest`: blocked access point and blocked name show the "blocked" line and open the Networks list; a network trusted after the line was drawn opens the list; the existing test for an undecided network still opens the decision dialog. Mutations (disposable copy, all red): tap always to the decision dialog, tap always to the list, old text kept for blocked networks, trusted-in-the-meantime not treated as decided.
- #782: `SettingsBackgroundLocationDialogTest` (the button leaves the mode unchanged and opens the protection step) and `OnboardingActivityTest.aNotificationTargetBeforeTheFirstCloseDoesNotHandOverAfterTheStepAndNoLoop` (no hand-over after the step, one hand-over on the next plain start, no loop). Mutations (disposable copy, all red): button also sets the mode, extra not set, skip closes the assistant for good.

## [1.9.38] - Unreleased

Etappe E9 patch candidate (versionCode 210), package #780 on top of 1.9.37; no release. The version 1.9.37 stays as it is.

### Fixed
- #780 (state reset): `KeepADB.applyNow` now drops the pending toggle state when its intent is discarded as `newer_intent` and the registered runnable is still its own (`pendingToggleBaselineToken == token`). A recovery pulse issues a newer token without touching the pending runnable, so until now `isTogglePending()` stayed true for good after a pulse had superseded a pending intent and the surfaces kept showing "switching...". The surfaces are refreshed when the state is cleared. A runnable registered by a newer `setEnabled()` carries that intent's token and is never cleared by a late stale one; the #776/#784 token comparisons (baseline inherited only for the current token) are untouched.
- #780 (manual intents are protected): while a manual intent is pending (in practice the re-enable tap inside the 100 ms `MANUAL_REENABLE_GAP_MS` window after a manual off), an automatic `setEnabled()` (any direction) is no longer planned. Before, it took the intent token, the tap was cancelled as `newer_intent`, and the automatic enable's own guard could abort as well, so nothing was written and the tap was lost. Now the automatic request returns `false`, takes no token, displaces nothing and logs `outcome=skipped reason=manual_intent_pending`; the manual intent is applied normally. Nothing is blocked afterwards: once the tap is applied, the next automatic request is planned as usual. Manual against manual is unchanged (the newer one wins), and a manual intent still supersedes a pending automatic one.

### Changed
- #780 (design decision, recovery pulses): the protection does not cover recovery pulses. A pulse only starts while the setting reads "on" and the last intent is "on"; with a pending manual re-enable that is only possible after an external switch-on inside the 100 ms gap, where the tap's goal ("on") is already reached and the pulse ends on "on" again. Refusing the pulse would only cost the recovery. A pending manual intent that a pulse superseded no longer counts as pending, so it does not block automatic requests; its runnable is cleaned up by the state reset above.
- #780: `KeepADB.isManualIntentPending()` is new (package-private). `KeepADBService.recheckAndEnable` and the content observer used `false` from `setEnabled` as "permission missing" and showed the permission notification; both now skip that notification when the refusal came from a pending manual intent, so the new `false` is not misreported as a permission failure.

### Testing
- #780: `KeepADBToggleSchedulingTest`: pulse-superseded pending state is cleared (and the surfaces refreshed) when the runnable fires; a stale runnable never clears a newer pending one (recording scheduler that ignores `removeCallbacks`); an automatic intent, both directions, does not displace a pending manual re-enable, is diagnosed, and the automatic path is open again afterwards; a pending manual re-enable still supersedes a pending automatic intent; manual against manual unchanged; a pulse is not blocked by a pending manual re-enable and reaches the same end state; a pulse-superseded manual intent no longer blocks automatic ones; an automatic intent planned after an applied tap is not mistaken for a manual one (the manual marker does not outlive its runnable). `KeepADBServiceLifecycleRobolectricTest`: neither automatic call site raises the permission notification for a refused request (recheck and content observer), the manual intent is still applied, and a really missing permission is still reported by both call sites.
- #780 mutations (disposable copy, all red): applyNow clear removed, clear without the token check, no refresh after the clear, protection removed, protection also against manual intents, protection by any pending intent, manual flag never set, current-intent check removed, only automatic enables refused, refusal returns true, refusal still schedules, service call sites unchanged, manual marker never reset, permission notification never raised for a refused request.

## [1.9.37] - Unreleased

Etappe E8 patch candidate (versionCode 209), packages #784, #785 and #786 on top of 1.9.36; no release. The version 1.9.36 stays as it is.

### Testing
- #784: `KeepADBToggleSchedulingTest.aGuardAbortOverAThreeLinkChainRestoresTheAppliedOffIntent` pins a chain of three pending automatic enables: the third link only inherits the applied baseline if the second one renewed the baseline token. Mutation "token not renewed on chain continuation" turns it red; the five two-link #776 tests stayed green under it.
- #784: `KeepADBToggleSchedulingTest.aPulseSupersededPredecessorBaselineIsNotInheritedByALaterGuardAbort` pins the token check after a recovery pulse superseded a pending enable: the stale baseline of the superseded predecessor is ignored and the persisted intent is the fallback. Mutation "token check omitted" turns it red. It documents today's behaviour and does not anticipate #780 (`applyNow` still leaves the pending runnable of a superseded intent in place).
- #785: `MainActivityWebhookStatusTest` (notably `webhookStatusRendersTheFailedReportText`) no longer depends on the static `KeepADBRegisterClient` state of earlier test classes. `MainActivity.onResume` reaches `markUnavailableAsync`; with leftover registration state from an earlier class an asynchronous DELETE flipped the persisted report status from `failed` to `deregistered` (seen once in a filtered partial run). New `KeepADBRegisterClientResetRule` drains the register executor and calls `KeepADBRegisterClient.resetForTesting()` before and after each test; the class applies it. A reflection test pins that the rule field is really applied to the class (the poison test calls the reset itself and would stay green if the `@Rule` were deleted). A new test poisons the state (registration plus a succeeding fake transport) and pins that the failed report text survives; with the reset removed it fails. Likely sources of the leftover state: `KeepADBWebhookFormTest` and `SettingsActivityTest`, which drive webhook saves but only reset the transport (not proven by bisect). No production code changed.
- #786: The two tests that only exercised the removed extras are deleted.

### Removed
- #786: The settings intent extras `SettingsActivity.EXTRA_FOCUS_WEBHOOK` and `EXTRA_FOCUS_NETWORK` are removed together with their handling, `focusWebhookPanel`, `focusNetworkPanel`, `KeepADBWebhookForm.requestUrlFocus` and two unused view fields. They had no sender since #764 removed the home screen cards (no code, manifest, widget, tile, notification or documented external caller). `EXTRA_FOCUS_USB` and `EXTRA_FOCUS_FORCE` are unchanged. No user-visible change.

## [1.9.36] - Unreleased

Etappe E7 patch candidate (versionCode 208), package #778 (UX concept #758) on top of 1.9.35; no release. The version 1.9.35 stays as it is.

### Removed
- #778: The old observation history of Wi-Fi access points (`KeepADBBssidHistory`: every `bssid_history_*` key, i.e. SSID ids, BSSIDs and stored bands) is discarded once on update (user decision 2026-10-06, option A). Nothing has written it since #769. `KeepADBBssidHistory.discardLegacyOnce` runs from the boot/update receiver and the home screen, deletes only keys with the `bssid_history_` prefix and writes the additive marker `observation_history_discarded` in the same commit, so it runs exactly once. No other key is touched (mode, name list, trust, blocks, own names, block history, `wifi_aps_feature_enabled`, `onboarding_*`). There is no way to delete the history in the UI and none is needed.
- #778: The marker is written on every installation, also a fresh one; `KeepADBOnboarding.isExistingInstall` ignores it, so a fresh installation is not taken for an existing one.

### Changed
- #778: The three readers of the history now find nothing and degrade without a crash: the mesh offer (#686, `offerAdditionalMeshBssids`) offers nothing, `KeepADBAccessPointBand.readStored` returns no bands, and `KeepADBNetworkList.observedNames` names no access point, so a blocked access point without a trust entry appears in the group "Wi-Fi name unknown". The readers themselves stay for now (removal: #788).
- #778: `docs/trusted-networks.md` (the contradiction between the cleanup paragraph and the band paragraph) and `docs/defaults.md` describe the discard and the degradation consistently.

### Testing
- #778: `KeepADBBssidHistoryDiscardTest`: history before and gone after with every other key equal value for value, exactly once, fresh versus existing installation (discard before and after the check), both triggers, the three readers after the discard and the named list without it.

## [1.9.35] - Unreleased

Etappe E6 patch candidate (versionCode 207), stacked packages #764, #770 and #773 (UX concept #758); no release. Later packages of the stage add to this entry. The version 1.9.34 stays as it is.

### Changed
- #764: The home screen shows the status and only real problems. The setup cards are removed with their views, handlers and strings: first-time setup with the `pm grant` commands (`setup_panel`), notification permission, battery optimization, trusted-network onboarding and background location (`*_panel`), plus the "Set up webhook" button; the webhook status panel stays while the webhook is on. The advice banner "Security & network" moves below the status card (order only).
- #764: Warning cards instead (`KeepADBHomeWarnings`, `view_home_warning.xml`, at most three at once, none dismissable, each there exactly as long as its cause): W1 system permission missing (above everything, silences W4 and W5) opens the assistant's permissions step at the command row; W2 force mode (existing card, #763); W3 "less secure than recommended" for an existing installation (not counting force) opens the step of the heaviest marked value; W4 Keep-Alive paused because the network cannot be read opens the same fix as the notification (`KeepADBNetworkTrustPrompt.identityUnavailableFixIntent`, now package-private); W5 Keep-Alive limited (missing notifications, background location outside force and the all-networks policy, battery exemption) opens the permissions step at the first missing row. W4 and W5 share one slot, W4 wins.
- #764: The status line "this Wi-Fi isn't trusted" is tappable ("Tap to decide") and opens the trust decision (`NetworkDecisionActivity`) for the access point the device is on.
- #764: The returning check after granting the system permission is the home screen's own redraw on resume; the "Check permission" button of the removed card is gone (the assistant's permissions step keeps its own).
- #770: Terms follow the UX concept glossary (section 6) in all 19 locales; wording only, with no layout or behavior change. Localized equivalents of "allowed" were standardized to "trusted" in each language (the old lists, cards, toasts, and access point action use the equivalent of "trust" instead of "allow"). The card status "Not allowed" now reads "Unknown," matching the badge; "network name" and "network identity unavailable" become "Wi-Fi name" and "unreadable"; "Background access" becomes "Background detection" in labels, buttons, and status. Body text uses Android's system name "Wireless Debugging" instead of "Wifi-ADB"; short forms remain in notification titles and actions. Localized terms for "Access Point," "AP," and "Endpoint" were standardized, as were equivalent terms in Polish, Dutch, Italian, French, Portuguese, Vietnamese, Indonesian, Hindi, Japanese, and Chinese. The translations were written by hand and not checked by native speakers; `bin/check-i18n` only proves that no value is an exact copy of the English one.

### Removed
- #764: The dismiss flags `notification_permission_panel_visible`, `battery_optimization_panel_visible`, `network_onboarding_panel_visible` and `background_location_panel_visible` are deleted from the preferences on the first start (`KeepADBPreferences.removeObsoleteHomeCardKeys`); the existing/new decision of the assistant is frozen before, so deleting them cannot turn an existing installation into a new one. Their accessors are removed.
- #764: The Settings switch "Show Battery Optimization Advice" (Sonstiges) goes with its card; its two strings and the strings only the removed cards used (`setup_single_device_label`, `battery_optimization_title`, `network_onboarding_*`, `background_location_setup_button`, `webhook_setup_button`, `action_dismiss`) are removed from all 19 locales.

### Fixed
- #773: The one-time notice of a force mode that ended early for safety (boot counter unreadable, or the wall clock before the time base after a restart) no longer claims "The selected time is up". `KeepADBForceMode` stores the reason in a third additive key `force_expired_reason` (`safety`) in the same commit that ends the mode and removes the state; the notice reads it once and removes it with the pending flag. A real expiry stores no reason and reads exactly as before; a pending flag without the key (written before this change) reads as a real expiry. The state format stays version 2 and the time rules are untouched (`endedForSafety` only classifies the same inputs). Downgrade as documented: older versions ignore the key and say "time is up" for every end. New string `force_expired_text_safety` in all 19 locales.

### Added
- #764: Eleven strings (`home_warning_*`, `status_tap_to_decide`) in all 19 locales.

### Testing
- #770: `KeepADBGlossaryContractTest` pins per locale that the retired terms stay out of every string, that "Wifi-ADB" only remains in the four short forms, that "unknown" is one word per locale and that the background-detection settings button names the same capability as the assistant step. `KeepADBResourceContractTest` additionally rejects the new English mode labels as quotes.
- #773: `KeepADBForceModeTest` pins both paths (real expiry says time is up, also after a restart; unreadable boot counter and wall clock before the base after a restart say safety), once-only delivery, the reason not leaking into a later expiry, start or user end, and a pending flag without the key.
- #764: `MainActivityWarningsTest` (W1 to W5 each with its counter-case, the cap of three, deep links, the status tap, the key cleanup, the removed view ids). The tests of the removed cards are removed (`MainActivityNotificationPermissionPanelTest`, `MainActivityNetworkOnboardingTest`); the permission request flow stays covered by the assistant's own tests, and the remaining background-location tests live in `BackgroundLocationGrantTest`.

## [1.9.34] - Unreleased

Etappe E5 patch candidate (versionCode 206), part c of the setup assistant of #761 (UX concept #758, sections 1.3 step 6 and 4), unified with the independent packages #776 and #779 of the same stage by the integrator; no release. The version 1.9.33 is not part of this entry.

### Added
- #768: Step "Webhook" (`OnboardingWebhookStep`, `EXTRA_STEP` `webhook`, sixth and last step, with "Skip"): the form of the Settings, inflated from the new shared `view_webhook_form.xml` and driven by `KeepADBWebhookForm` (new constructor over a root view), so the URL check (http/https with a host), the plaintext warning and the save, enable and clear paths are the code of the Settings, not a copy. No URL is preset (#64). Its buttons write at once; "Next" and "Skip" write nothing, a half-typed URL included. A "Less secure" mark shows only while the webhook is on and its URL starts with `http://`. The unsaved draft survives a rotation.
- #768: Third card in the protection step, "Maximum convenience (force)" with the mark "Not recommended" (`OnboardingChoiceCard.Badge.NOT_RECOMMENDED`). A tap does not select it: it opens the force dialog of #763 (`KeepADBForceDialog`, duration list, warnings, acknowledgment for no end time); only its confirmation starts the mode, and cancelling leaves the earlier card chosen. Once active, the card is selected, marked "Less secure" and shows "Active until ...". The card and the dialog say that Keep-Alive is switched on with the mode when it is off (F7, done by `KeepADBForceMode.activate`).
- #768: "Customize" in the protection step also holds the force row of the Settings (`view_force_panel.xml`, extracted, `KeepADBForceSection`: start, change duration, end). While the force card is chosen, the comfort switch is disabled with "Applies after force mode ends."
- #768: Six strings (`onboarding_webhook_question`, `onboarding_protection_force_*`, `onboarding_badge_not_recommended`) in all 19 locales.

### Changed
- #768: "Next" on the protection step with the force card still chosen writes nothing; choosing a level card after the mode was started ends it and then writes the level (the safe direction). The closing summary names the force preset while it runs. `OnboardingStep.onDestroy()` lets a step close a dialog of its own.
- #768: `activity_settings.xml` includes the extracted `view_webhook_form.xml` and `view_force_panel.xml`; view ids and behavior of the Settings are unchanged.

### Fixed
- #776: `KeepADB.setEnabled` captured the rollback value (`previousLastDesiredOn`) from the persisted last intent. While an earlier, still pending (debounced) intent existed, that value was the predecessor's never applied intent, so a guard abort (`preconditions_changed`, `network_changed`) or a rejected write (`write_rejected`, `SecurityException`) of the successor restored the pending state instead of the one actually in force: an applied off could turn into an "on" intent that no write ever carried, which the USB handover and Keep-Alive guards then read. `setEnabled` now inherits the baseline captured when the pending chain started (`pendingToggleBaselineLastDesiredOn`, tied to the newest chain token via `pendingToggleBaselineToken`); without a pending predecessor nothing changes. A newer intent of another path is still never overwritten (`applyNow` checks `isCurrentIntent` before any rollback).

### Testing
- #776: Five behavior tests in `KeepADBToggleSchedulingTest`: guard abort and network change over a pending predecessor restore the applied off, a rejected write over a pending predecessor restores the applied on, a newer manual intent is not rolled back by a superseded guarded enable, and the baseline of a resolved chain does not leak into a later abort.
- #779: Three gaps from the independent E3 mutation run are closed, each proven by a mutation that was green before and is red now. `KeepADBNetworkListTest`: the other side of the name block, a blocked access point whose Wi-Fi name is trusted (by the comfort switch or by the legacy name list) stays "Blocked" with the address as reason, in the rows and in the current network. `SettingsCleanupMigrationTest`: the legacy seed now also holds a blocked Wi-Fi name (`blocked_ssids`) and the own name of a saved access point (`trusted_network_<id>_name`), so deleting or rewriting either on opening Settings turns it red. `NetworkListNetworksViewTest`: the band is shown behind the address in the current card and in the saved rows, and nothing is shown for an access point whose band is unknown.

## [1.9.33] - Unreleased

Etappe patch candidate (versionCode 205), part a of the setup assistant of #761 (UX concept #758, section 1); no release. The permission and trusted-Wi-Fi steps (#767, part b, below) are added to this same version without another bump. The version 1.9.32 is not part of this entry.

### Added
- #761: New `OnboardingActivity` (not exported) with intro, steps, a closing summary and a step counter with progress segments. Steps are `OnboardingStep` subclasses (`OnboardingSteps`), so #767 and #768 only add a class and a line in `OnboardingActivity.buildSteps`. This package ships the steps Keep-Alive, protection level and lock screen (`notification_details_enabled`); #767 and #768 add permissions, trusted Wi-Fi and webhook, so the finished assistant has six steps.
- #761: One rule for "Next" without input: a step writes a value only when the choice differs from what it loaded (`KeepADBOnboarding.commit*`). On a new installation "Next" on every step therefore stores the same as "Later" on the intro; on an existing installation it never moves a stored setting, not even a marked one (decision F1). Keep-Alive is preselected "Off" on a new installation (F2).
- #761: The home screen hands over to the assistant while `onboarding_completed_version` is below `KeepADBOnboarding.CURRENT_VERSION`; Later, the close button, Back on the intro and Done all store it. New installation or existing one is decided once (`onboarding_existing_install`: the preferences held a setting before the assistant was first considered) and kept. Existing installations get the intro "New security settings" with the count of settings marked "Less secure".
- #761: "Less secure" marks exactly the four values of concept 1.5: the previous "in all Wi-Fi networks" level, an active force mode, details in notifications, a webhook over `http://` (`KeepADBOnboarding.lessSecure`). "Balanced" and the previous name list carry the neutral "Note".
- #761: The protection step is the way back from the previous settings (#769): a stored "in all Wi-Fi networks" level or name list is shown first, preselected and marked, and stays chosen until a preset is picked. Moving away keeps every stored list and entry (the name list is switched off, not emptied). "Customize" shows the comfort switch, which is the same fact as the "Balanced" card.
- #761: Single-step mode (`EXTRA_STEP`: `keep_alive`, `protection`, `details` in this part; #767 adds `permissions` and `network`, #768 adds `webhook`, see `KeepADBOnboarding.Step`): only that step with "Done"; Back leaves without taking the choice over; the assistant is not marked closed. Settings: a new first row "Setup assistant" (whole assistant, with the level and Keep-Alive as summary) and the protection level line, which opens the protection step on its own.
- #761: System Back goes one step back and on the intro acts as "Later". The bottom bar stacks (Next on top) below 360dp width or from font scale 1.3. Choice cards are one radio-button node each for TalkBack; pages announce "Step 2 of 3: ..." as pane title (three steps in this part; the count follows the step list and reads "of 6" in the finished assistant).
- #761: Strings `onboarding_*` and `settings_onboarding_title` in all 19 locales; `bin/check-i18n` allowlist entry for Dutch "Later".

### Changed
- #761: `MainActivity` hands over to the assistant before it builds its views (`handedOverToAssistant`); `KeepADBNetworkResetRule` (applied by every Robolectric test) switches the hand-over off so the home screen's own tests are unchanged.

### Part b: permissions and trusted Wi-Fi (#767)

#### Added
- #767: Step "Permissions" (`OnboardingActionSteps.Permissions`, `EXTRA_STEP` `permissions`): one row per permission with a status word (Done, Missing, Recommended, Optional) and, while open, its one action: the system permission (`WRITE_SECURE_SETTINGS`, the command for the computer, "Check permission", and the several-devices / offline / unauthorized help folded behind "Several devices or problems?"; the texts are the `setup_*` strings of the home screen card), notifications (API 33 and later only), location to read the Wi-Fi, "Allow all the time" for the background (waits for location, says so) and the battery exemption. With Keep-Alive off, the background and battery rows read "Optional / Only needed for Keep-Alive" and offer nothing; while the force mode is on the location and background rows say they are needed again afterwards.
- #767: Permission cases (`OnboardingPermissions`): not asked or denied once asks the system again; denied for good (asked before and no rationale left, the dialog would not appear) opens the notification settings or the app page instead of a dead button, and a result is never read from the callback's arrays but from the platform. Below API 33 there is no notification row and the permission is not counted. The location request is the networks list's, now shared (`OnboardingPermissions.requestLocation`, same preference key).
- #767: The permissions step calls `KeepADBService.sync()` whenever the assistant resumes on it (full or single-step), like `MainActivity.onResume` (#628, N2): only a foreground start re-promotes a Keep-Alive service that started in the background. No other page does. A row whose status word changed after a return from a system page is announced.
- #767: Step "Trusted Wi-Fi" (`OnboardingActionSteps.Network`, `network`): the current-network card of the Networks list (`NetworkListRenderer.renderCurrentForAssistant`) with the embedded `NetworkDecisionView` of #766 (no dialog and no decision logic of its own; "Decide later" is hidden). The name and address are shown while the privacy mode is on, with a note that says so (concept 1.3 step 4). A trusted network shows no tap-to-change; a blocked one offers "Change in the Networks list"; no Wi-Fi and not readable offer the fix (Wi-Fi settings, grant location, location settings, background grant) and "Check again". The "trusted Wi-Fi name" of the balanced level stays derived from the trusted access points (F5): no second list.
- #767: While the force mode is on, the Wi-Fi step says that trust and blocks apply again afterwards (`networks_force_note`).
- #767: "Skip" on the two action steps (`OnboardingStep.hasSkip`): goes on without writing anything and does not close the assistant. `EXTRA_FOCUS_ITEM` brings one row of a step into view and gives it the focus (permissions: `system`, `notifications`, `location`, `background_location`, `battery`). The summary shows "All set" or "Missing: N" and the trusted/blocked counts.
- #767: Keep-Alive step: with "On" chosen and the notification permission missing (API 33 and later), a hint names the step where Android asks for it ("... in step 3", the number comes from the step list); not shown in the single-step mode.
- #767: Deep links of #759 phase 2 point at the assistant: "Permission missing" opens `permissions` at the `system` row, and "Network not readable" with permission and location in order opens `permissions` at the `background_location` row (`OnboardingActivity.notificationIntent`: own request codes, leaving opens the home screen, the assistant is not marked closed).
- #767: Strings `onboarding_skip`, `onboarding_recheck`, `onboarding_badge_*`, `onboarding_permissions_*`, `onboarding_perm_*`, `onboarding_network_*` and `onboarding_keep_alive_notification_hint` in all 19 locales; `bin/check-i18n` allowlist entry for German "Optional".

#### Changed
- #767: The assistant has five steps (Keep-Alive, protection level, permissions, trusted Wi-Fi, lock screen); the intro counts them from the step list. `NetworkListRenderer` draws the current card without ellipsis and wraps its badge in the assistant (large fonts); the list itself is unchanged.
- #767: The `setup_panel` and the notification, battery and background-location cards of the home screen are not removed here; they go with the home screen cards (#764).

### Not part of this entry
- Webhook step and force preset (#768), home screen cards (#764) and wording (#770).

## [1.9.32] - Unreleased

Etappe patch candidate (versionCode 204), part a of the single network list of #762 (UX concept #758, 2.1 to 2.6); no release. Clearing out the old lists and settings (#769, below) is part of this same version without another bump. The version 1.9.31 is not part of this entry.

### Added
- #762: New view "Networks" in `NetworkListActivity` (`VIEW_NETWORKS`, opened from a new first row of the Settings network card that also shows "3 trusted · 1 blocked", or "Hidden" in the privacy mode). The current network is on top; the saved access points follow, grouped by Wi-Fi name (groups with trusted access points first, then mixed ones, then only blocked ones; a blocked name without a saved access point is a group of its own). Every network carries one status badge: Trusted, Blocked, Unknown, Not readable, and "Name trusted" (dashed outline) for the current network when only the comfort switch accepts it. Drawn by the new `NetworkListRenderer`; the derivation is the new pure `KeepADBNetworkList`, the answers are `KeepADBNetworkListActions`. The three older views stay unchanged until #769.
- #762: One rule, not two: every status comes from `KeepADBTrustedNetwork.evaluate` (#760). A trusted access point whose Wi-Fi name is blocked shows "Blocked" with the reason ("Blocked via the Wi-Fi name ... Trusted again once the name block is lifted."), never "Trusted"; the trusted entry stays stored under the block. Names of blocked addresses come from the trust label, the current connection or the last observation (history is read only to name an address and adds no row).
- #762: Tap dialogs with stacked 48dp buttons, offering only what changes the row: Block, Stop trusting, Rename, "Always block Wi-Fi name ..." on a trusted row; Trust (not while the name is blocked), Lift block, and "Lift name block..." (with a confirmation) on a blocked one; the group header opens the name dialog. "Stop trusting" and "Lift block" of an access point both end in Unknown, so lifting never turns a blocked network into a trusted one; a trust stored under a blocked address (old data) and the trust of an access point blocked from the list are dropped with it. Lifting a name block leaves everything stored as it is.
- #762: The undecided current network (also when it is accepted only by the comfort switch or the previous "In all Wi-Fi networks" setting) is asked through the embedded `NetworkDecisionView` of #766, no dialog of the list's own; `NetworkDecisionView.setDecideLaterVisible` lets an embedding host hide "Decide later".
- #762: One switch strict/convenience ("Also trust by Wi-Fi name", `trust_by_name`) with the protection level next to it; without effect (and said so) under the previous "In all Wi-Fi networks" setting. A note appears while the force mode is on.
- #762: States: empty list, no Wi-Fi (Wi-Fi settings), unreadable network (cause and fix reused from the settings card: grant location, location settings), privacy placeholder with "Show" (the same as the eye). Long groups fold to three rows with "Show N more" from six access points. Rows speak title, Wi-Fi name, address, status and reason as one line; badges are not focus targets.
- #762: Strings `networks_*` and `network_badge_blocked`, `network_cause_blocked` in all 19 locales; status badge drawables `bg_badge_*`.

### Changed
- #762: `NetworkListActivity` uses a 16dp side padding like the other screens (N7 of the concept).
- #769: The Settings network card is reduced to the state of concept 2.1, in this order: current network with its action, protection level (display only for now; changing it moves to the setup assistant, #761) with the comfort switch "Also trust by Wi-Fi name" (`trust_by_name`; OnClick, never written by drawing), force mode, the "Networks" entry with its counts, and the background access last. The comfort switch is written only by its own tap and records a diagnostics event.
- #769: `NetworkListActivity` is only the shell of the one Networks list (`NetworkListActivity.intent(context)`, no view extra any more); `activity_network_list.xml` keeps the header, intro and the list column.

### Removed
- #769: Mode choice (radio group "all networks" / "only allowed"), the observation option with its list entry and its "delete the history?" question, the advanced Wi-Fi-name section with its own name list, the "allowed access points" and "recently prevented re-enabling" entries and the inactive-list hint, together with the allowlist location rationale and its permission request code (`TRUSTED_NETWORK_LOCATION_PERMISSION_REQUEST`, bundle key `settings_allowlist_permission_showing`) that only the mode choice reached. In `NetworkListActivity`: the views `VIEW_ALLOWED`, `VIEW_PREVENTED`, `VIEW_OBSERVED`, `VIEW_NETWORKS` and `EXTRA_VIEW`, the show-more list, the rename pencil rows and the old row builders; `KeepADBAccessPointOverview` is deleted. `KeepADBNetworkCardText.inactiveListHint` and `nameMatchingEffect` are gone.
- #769: 49 strings (observation, name list, three older views, allowlist rationale, rename and remove descriptions) removed from all 19 locales; `bin/check-i18n` is green.
- #769: Where the card used to record the observation history on every refresh, it no longer records anything.

### Migration (#769, no key rewritten)
- #769: No preference key is deleted, renamed or rewritten, so an existing installation loses nothing and an older app version still reads the same data. `trusted_network_mode`, `trusted_network_ssid_matching` with the `trusted_ssid_*` list and the allowed entries stay in force as stored (the level reads "previous Wi-Fi name list" or "previous: all networks"); `wifi_aps_feature_enabled`, the observation history and the prevented history stay as they are because the Networks list (names, bands), the mesh offer (#686) and the decision flow (#766) still read them. Known consequence: the observation is not recorded any more and a stored name list or "all networks" policy can no longer be edited in Settings until the setup assistant (#761) makes the protection level changeable again.

### Fixed
- #762: `getProtectionLevel` reported `BALANCED` before `LEGACY_NAME_LIST`; with the comfort switch and the stored name list both on, the effective grant was shown too narrow. The legacy list is now asked first (E1 review).
- #762: A grant refused because of a block showed the generic "could not add" toast; it now says the network is blocked. The mesh offer no longer offers blocked access points (or anything under a blocked name) and its toast counts only what was stored (E1 review).
- #762: The Settings network card showed a blocked network as "Not allowed" with an "Allow this access point" action the policy refuses, and missed a name block behind a masked address. It now reads "Blocked", gives the reason and offers no action (E1 review).

### Documentation
- #769: `docs/trusted-networks.md` (what the settings network area shows now, what the cleanup kept and why), `docs/defaults.md` (observation option), `docs/README.md`.
- #762: `docs/trusted-networks.md`: the "Networks list" section, including the way back (Unknown versus stored trust), privacy mode, and the limit for unreadable networks under the previous setting; the outdated "known limit" about lifting blocks is replaced.

### Testing
- #769: `SettingsCleanupMigrationTest` (a stored legacy installation, wide policy and strict allowlist, is identical in the preferences and in the trust decision after Settings, its Wi-Fi reactions, a rotation and the list; the kept name list still grants while its switch is on and not when off; the card records no observation, while the recorder works). Mutation in a disposable copy (a lossy cleanup in `KeepADBNetworkCard.refresh`) turns all three red. Tests of the removed UI are removed or moved to the surviving surface: `NetworkListActivityTest` (old views) deleted, `SettingsActivityTest`, `SettingsNetworkCardTest`, `SettingsNetworkCardLifecycleTest`, `SettingsBackgroundLocationDialogTest` (now driven by the settings button), accessibility, resource and card contract tests adapted; the mesh decline case moved to `KeepADBNetworkActionsRefusalTest`.
- #762: `KeepADBNetworkListTest` (status from the real policy, order, counts, both ways back), `NetworkListNetworksViewTest` (blocked before trusted on rows and the current card, dialogs, embedded decision, privacy mode on and off, states, folding, comfort switch, force note), `NetworkListSettingsEntryTest`, `KeepADBNetworkActionsRefusalTest`, and additions to the card state and protection level tests. Each invariant is asserted with its control on the other side.
## [1.9.31] - Unreleased

User-authorized patch candidate (versionCode 203) for #771; no release.

### Fixed
- #771: A USB handover blocked by a changed trust or transport precondition no longer leaves a stale desired-on intent behind; the previous desired state is restored when the guarded write is cancelled.

### Testing
- #771: `KeepADBBlockedNetworkCallPathTest` pins the USB handover ingress trust gate with a trusted control; `KeepADBToggleSchedulingTest` verifies guarded cancellation (precondition and network-change aborts) restores the previous persisted and in-memory off intent.

## [1.9.30] - Unreleased

Etappe patch candidate (versionCode 202), integration of Etappe E2 of #758: force mode (#763), defaults audit (#765), and network trust dialog (#766); no release. All three changes share this version.

### Added
- #763: Optional force mode ("maximum comfort"): for a time the user picks, Keep-Alive switches Wireless Debugging back on in every Wi-Fi network, also in blocked, unknown and unreadable ones. It is the one exception to the block precedence of #760 and an overlay, not a mode of the trust model: `KeepADBTrustedNetwork.evaluateCurrent` answers the new decision `FORCE_MODE` before the Wi-Fi identity is read, so the service heartbeat and observer, the recovery pulse, the USB handover and the write-time guards all follow it. Nothing the model stores (trusted access points, blocks, the comfort switch, the legacy setting) is read or written by starting or ending it; "back to the previous protection level" is the overlay going away. It still needs Keep-Alive and a Wi-Fi connection, and a manual "Wireless Debugging off" is not overridden.
- #763: Mandatory time limit with the choices 1 hour (preselected), 24 hours, 7 days, 30 days or no end time. One confirmation dialog (Settings, Network, force mode row) is the only way to start it (a static test pins the single caller): the duration list, a warning block that grows with the duration (general warning for every duration, the several-days warning from 7 days, the no-end-time warning without one), the hint that Keep-Alive is switched on with it when it is off (F7), and, for "No end time", a confirm button that stays disabled until the acknowledgment box is ticked (the click handler and the model refuse it as well; leaving the choice takes the tick back). Changing the duration is a new full start through the same dialog; there is no silent extension. The row also ends the mode in one tap.
- #763: Permanent warning: a non-dismissable card on the home screen (title, end time or "No end time", "End force mode", "Settings") and, in the persistent notification in every state, a warning line (header line and first line of the long text) and "End force mode" as the first action. Private content only: the public (lock screen) version stays neutral (F4). A running mode is not hidden by the "hide notification" preference.
- #763: Expiry: when the time is up the stored previous protection level applies again and one notice says so, naming that level. It has its own notification channel "Security notices" (N5) and its own request-code block 20 to 23 (N6), offers no way back into the mode, and has a neutral public version. If Wireless Debugging is still on in a Wi-Fi the restored level does not trust, the notice says so and offers "Turn off now"; nothing is switched off by itself (F6).
- #763: Time rules that survive restart and time changes: the state is one preference value written with `commit()` (span, wall clock, monotonic clock and boot count at the start). The remaining time is the smaller of the wall clock measure (epoch based, so time zones and daylight saving time are irrelevant) and, within one boot, the monotonic measure, so a clock set can only end the mode early. After a reboot the first driver that runs rebinds what is left to the new boot (remaining budget plus wall clock, monotonic clock and boot count of that moment, stored), so a clock set backward cannot extend the mode in the new boot either, and every further reboot repeats this from the new base; a reboot alone neither ends the mode nor credits time. Until that rebinding the wall clock counts only forward from the base, and a clock before it (reset RTC) ends the mode (fail closed). A clock set backward by more than five seconds within a boot is written down by whichever driver sees it first (the clock-set broadcast at once, the minute heartbeat and the screens at the latest): what the monotonic clock says is left becomes the new base, so a restart that follows cannot credit the jump either; a clock set forward is never written, it only shortens, so a wrong clock that was seen and later put right costs the mode the size of the jump (earlier, never later). The stored value is version 2 (`2;span;budget;wall;elapsed;boot`); version 1 of the first candidate build is still read as "budget = whole span", a budget above its span reads as off. The read the gate uses is pure and false from the first instant after the deadline; the visible transition (state cleared, surfaces refreshed, one notice) is driven by the service heartbeat, an inexact alarm, the boot, app update and clock-set broadcasts and the screens, and is delivered exactly once, also across a restart.
- #766: New dialog "Trust this network?" (`NetworkDecisionActivity`, dialog theme `Theme.KeepADB.Dialog`, not exported, excluded from recents) for exactly the access point a "new Wi-Fi" prompt was raised for. It shows the Wi-Fi name and the access point (BSSID) and offers Trust, "Block only this access point", "Always block Wi-Fi name ..." (not offered for a hidden or unreadable name) and "Decide later". When the comfort switch "also trust by Wi-Fi name" is on, a note says that other access points of that name are accepted too.
- #766: The dialog is a reusable component, `NetworkDecisionView` with its own layout, plus `KeepADBNetworkDecision` for the logic (what a prompt still is: pending, already decided or expired; trust and both block answers). The network list (#762), the setup assistant (#761) and the home screen (#764) can embed it; it performs the answers itself and reports the outcome to its host.
- #766: Strings for the dialog and its messages (`network_decision_*`) in all 19 locales; one new `bin/check-i18n` allowlist entry for the Dutch loanword "Access point (BSSID)".

### Changed
- #763: `BootReceiver` additionally handles the system clock set (`TIME_SET`) and, on boot and app update, re-evaluates the force mode before anything else (alarms do not survive a reboot or an update). `KeepADBReceiver` has two new internal actions (end, expiry alarm). No exported component and no permission was added; the alarm is inexact on purpose.
- #763: The decision census test now expects four outcomes that allow an automatic enable (the three trusting ones and `FORCE_MODE`).
- #765: Defaults audit of a new installation. Every setting was checked against the code that reads it: all settings with a security meaning already start on the safest value, so **no default value changes**. The one deviation, the network policy (`all_wifi`, "all Wi-Fi networks"), was fixed by #760; the claim in #765 that the default is still `MODE_ALL_WIFI` described the state before #760. The two settings that do not start on the strict side, `usb_profile_notification_enabled` (on) and `last_desired_on` (on, runtime state), are kept and justified in `docs/defaults.md`: neither enables anything or shares data by itself, and changing a fallback in a getter would silently move every installation that never stored the key.
- #765: Existing installations are untouched: a stored value, looser or stricter than the default, stays exactly as stored, and reading a default never writes it back (the one-time network policy flag of #760 excepted).
- #765: Keep-Alive stays "off" on a new installation (decision F2 of #758); the setup assistant (#761) will preselect "off" as well.

Defaults of a new installation (full table with keys and reasons in `docs/defaults.md`):

| Setting | Default | Security meaning |
|---|---|---|
| Keep-Alive | off | no automatic re-enable, nothing started at boot or update |
| Network rule | trusted access points only (BSSID) | unreadable identity pauses, unknown network asks |
| Also trust by Wi-Fi name / legacy name list | off | a copied name is not trust |
| USB handover | off | nothing is enabled or offered on plugging in |
| Webhook | off, no URL | no outgoing traffic, no built-in target |
| Details in notifications | off | no network name, BSSID or USB profile on the lock screen |
| Wi-Fi and access point discovery | off | no observation list |
| Privacy mode | off | kept by decision (#758): optional, not part of onboarding |
| Hide notification, keep display on, USB notification | off | opt-in conveniences |
| Profile row in the USB notification | on | layout only; content stays behind "details in notifications" |
- #766 (N1): The prompt's "No, block" action now really blocks the access point it names (`KeepADBReceiver.ACTION_BLOCK_NETWORK`, `KeepADBNetworkDecision.blockAccessPoint`). Before, it only closed the notification while its label promised a block; the former action `ACTION_DISMISS_NETWORK_PROMPT` is gone. Only the access point is blocked, not its Wi-Fi name; the answered question disappears (prompt, "recently prevented" entry) and a blocked network is never asked about again (#760). Blocking is not gated on the lock state, because it only takes automatic actions away and the lock-screen version of the notification has no actions.
- #766 (F3 of #758): Without connection details (the default) the "new Wi-Fi" prompt has no action buttons at all (it used to carry the block button); a tap opens the dialog. With details it keeps "Yes, allow" (authentication required) and "No, block".
- #766: Tapping the prompt, with or without details, opens the decision dialog instead of the in-app confirmation inside `SettingsActivity` (#598/#759). That confirmation, its saved-state key and its `NetworkListActivity` fallback are removed; an answered or expired question shows a short message instead.
- #766 (N4): The prompt repeat interval is 24 hours instead of 6 (`PROMPT_REPEAT_INTERVAL_MS`). Swiping the notification away, "Decide later", Back, a tap outside the dialog and rotating change no status; the same access point is asked again only after the interval.
- #766 (N6): Own PendingIntent request codes: 15 for the decision dialog, 16 for the block action. 11, 12 and 13 are retired.
- #766: Trusting from the dialog that was opened before a block (or a name block) is refused with its own message ("This network is blocked, so it was not trusted.") instead of a generic one, and nothing is stored (#760).

### Security
- #763: The force mode lowers the network protection on purpose and is therefore never a default: nothing but its dialog starts it, no intent extra, notification action, receiver, migration or import. It is exact at the deadline without a timer, cannot be extended by a clock set, time zone or daylight saving change within a boot, and its remaining budget is rebound to the monotonic clock of the new boot after every reboot (found in the independent review of E2 and fixed before any release: without it a clock set backward in the boot after a reboot would have extended the mode by the size of the jump). Fail-safe rules: with an unreadable boot counter a limited mode ends at once with the existing one-time expiry notice and is not started at all, with a hint in the dialog that stays open (an unlimited mode does not need the counter); the trigger can disappear without a lasting block (the ended mode does not come back and can be started again from its dialog); a wall clock before the base cannot be measured and ends the mode. Residual risk, documented: a clock set backward after a reboot but before the first driver ran (a short window, the boot broadcast arrives after the unlock), a set within the five second tolerance, and one that a reboot follows before any driver could write it down are only visible to the wall clock and extend the mode by the size of the jump; each needs a backward correction landing in such a window. A user who lets Android show sensitive notification content on the lock screen sees the private version there, as for every private notification content. Not verified on a device: that `Settings.Global.boot_count` is readable on all OEMs (where it is not, a limited mode cannot be started).
- #763: Downgrade note: the two additive keys (`force_state`, `force_expired_notice_pending`) are ignored by older versions, which end the mode (the narrower state); no data is lost and nothing is widened.
- #766: The dialog never shows the Wi-Fi name or address on a locked display. The activity declares neither `showWhenLocked` nor `turnScreenOn`, so Android asks for the unlock before the notification can open it, and the activity checks the keyguard itself: while it is up nothing is bound, and the name is removed from the view hierarchy again when the activity stops. The lock-screen versions of the notification are unchanged (no name, address, action or intent).
- #766: Deliberate exception to the privacy mode, as decided in #758: the dialog shows the Wi-Fi name and the address even while the privacy mode is on, because the user has to see whom they trust. Lists, status lines and the toast after the answer stay masked.
- #766: The dialog is bound to the access point of the prompt, taken from the app's own record by BSSID, not from the intent label and not from the current connection; a roam in between changes nothing. The blocklist has exactly one writer (`KeepADBNetworkDecision`), pinned by a contract test.
- #766: Known limit of this stage: a block made from the notification or the dialog cannot be lifted in the app yet; the network list (#762) brings that. Trust that was stored before the block stays stored and applies again after an explicit unblock (#760).

### Documentation
- #763: `docs/trusted-networks.md` has a force mode section (overlay, start and end, expiry, time rules and their residual, lock screen, way back); `SECURITY.md` and `README.md` state the option and that only its dialog starts it. The earlier "not implemented yet" remarks were corrected.
- #765: New `docs/defaults.md` with the audit table (setting, key, default, effect, assessment), the rule for new versus existing installations, and how a default may be changed later (a persisted default as in #760, never a bare fallback swap). Linked from `docs/README.md`.
- #766: `docs/trusted-networks.md` describes the prompt, the dialog, what decides nothing, the lock-screen rules and the binding; `SECURITY.md` states that blocking is available from the prompt and that the dialog never shows a name on a locked display.

### Testing
- E2 integration: the defaults audit classifies the two additive force runtime keys; the PendingIntent collision test explicitly enables notification details to compare the new prompt actions as well as its content intent.
- #763: `KeepADBForceModeTest` (time rules from both sides, restart, update, clock set, time zone and daylight saving time, one notice, alarm, no silent extension, damaged state reads as off, notice content and the F6 offer with controls), `KeepADBForceModeCallPathTest` (the overlay on the heartbeat, observer, Wi-Fi callback, recovery pulse, USB handover and write-time guards, each with the same setup without it, after the deadline and after ending it; trust still cannot be added to a blocked network), `KeepADBForceNotificationTest`, `KeepADBForceDialogTest`, `MainActivityForceCardTest` and `KeepADBForceContractTest`. The rebinding after a reboot (review P1) is covered from both sides: a clock set backward after the first and after a second reboot never extends the budget (also across a process death and whichever driver runs first), and neither does one in a boot that a reboot follows (written down by the clock-set broadcast or any other driver, a series of small steps adds up, a set forward is never written and loses nothing when set right again, a restart the boot counter missed is still told by the monotonic clock going back), a clock set forward still shortens it, a reboot does not end the mode and does not rewrite the state within a boot, a wall clock before the rebound base ends it, an unreadable boot counter ends a limited mode at once with one notice (and refuses its start), an unlimited mode does not need the counter, a refused start of a limited mode shows a hint and leaves the dialog open (none for an unlimited one or a readable counter), and a stored budget above its span reads as off. Targeted isolated green-red-green mutations verify sensitivity of the clock-backward and reboot-deadline contracts and of the rebinding (rebinding off, pre-reboot budget credited, not persisted, budget ignored, unreadable counter tolerated, refusal at the start removed, budget above the span accepted); this is not a claim that every safety rule was mutated. The five formatted force strings are registered in `KeepADBResourceContractTest`; all 43 new strings exist in the 19 locale files. The Android-device proof (restart and clock behavior on the Galaxy S20 FE) was not run.
- #765: New `KeepADBDefaultsAuditTest` makes the table executable. Defaults: every setting reads its audited default on an empty store, reading writes nothing but the #760 network policy flag, and the acting paths behave on the defaults (unknown and unreadable networks never re-enable, same-named access point is not trusted, no service at boot or package replacement, no USB handover planned), each with a control that does act once the opt-in is stored. Existing installations: for every setting a stored value that differs from the default stays, in both directions (looser than a security default, stricter than a convenience default), individually and combined; an explicitly stored default stays; the stored side is written with literal key strings so a key rename fails. Completeness: a preference key constant in the sources that the audit does not classify, or an audited key that vanished from the sources, fails the build, and `docs/defaults.md` must name every setting key. Mutation checks (flipped defaults, a renamed key, a new unclassified key, a default written on read, a stored value ignored) each turn the suite red.
- #766: `NetworkDecisionActivityTest` drives the real posted prompt into the dialog and through its buttons (trust, both blocks, later, Back, outside tap, rotation, roam before and during the dialog, forged label, unrecorded and placeholder BSSID, answered meanwhile, block after the dialog opened, locked device at the click, privacy mode, keyguard, stop and restart), each with its control. `KeepADBNetworkDecisionTest` pins the precedence in every order (trust then block, block then trust, name block, placeholders, comfort switch, legacy all-networks mode). `NetworkDecisionContractTest` pins the single blocklist writer, the missing lock-screen flags and delete intent, the keyguard check and the reusable view. `KeepADBNetworkTrustPromptTest` covers the real block action, the action-free details-off prompt, the swipe and the 24 hours; `KeepADBNotificationTapTargetsTest` the new target and manifest entry. The tests of the removed `SettingsActivity` confirmation (`SettingsActivityTrustConfirmationTest`, `SettingsActivityDetailsOnPromptTapTest` and parts of `SettingsNetworkCardLifecycleTest`) moved into the new tests.

## [1.9.29] - Unreleased

Etappe patch candidate (versionCode 201), integration of Etappe E1 of #758: the network trust and block model (#760) and the notification deep links (#759); no release. Both changes ship under this one version.

### Added
- #760: Unified network trust model. One evaluation (`KeepADBTrustedNetwork.evaluate`) decides every automatic re-enable (service observer and heartbeat, recovery pulse, USB handover, Keep-Alive switch): a block on the BSSID, then a block on the Wi-Fi name (SSID), beats everything; then the legacy "all Wi-Fi networks" setting; then a trusted access point; then a trusted name; otherwise a readable network is unknown (KeepADB asks) and an unreadable one pauses. A block also beats the trust of the same BSSID, which stays stored and applies again once the block is lifted explicitly. Adding trust never lifts a block.
- #760: `KeepADBNetworkBlocklist` stores blocked access points (BSSID, ignoring case) and blocked Wi-Fi names (exact match). Placeholder values (masked/unset BSSID, empty or unknown name) cannot be stored. Two additive preference keys, `blocked_bssids` and `blocked_ssids`.
- #760: Comfort switch `trust_by_name` (default off): an access point carrying the name of a trusted access point is trusted as well. The names are derived from the trusted entries (decision F5 of #758), there is no second name list; a blocked access point does not lend its name.
- #760: `KeepADBTrustedNetwork.getProtectionLevel()` reads the stored settings in the vocabulary of the planned protection presets (`MAXIMUM_SECURITY`, `BALANCED`, `LEGACY_ALL_WIFI`, `LEGACY_NAME_LIST`) for the setup assistant and the network list (#761/#762). The two legacy levels are shown as such, never mapped onto a preset.

### Changed
- #760: A new installation starts on the secure network default, trusted access points only (BSSID). Until the first access point is trusted and precise location access is granted, Keep-Alive therefore does not re-enable on a fresh install, and KeepADB asks or points to the fix. Only the exact stored value `all_wifi` means the former default "all Wi-Fi networks"; a missing or damaged value reads as the allowlist.
- #760: Existing installations keep their behavior unchanged. A stored mode is kept verbatim, the pre-#760 name allowlist stays in force exactly as stored (so no name is silently dropped or added), and nothing stored is rewritten: the migration is idempotent and the only one-time write is the initialized flag of an installation that never had one. The legacy setting "all Wi-Fi networks" is presented as "current setting", not as Force and not as a preset; blocks apply to it, only the force mode (#763) will override a block.
- #760: A blocked network never raises the trust prompt (not even the re-post after a locked-device tap or the in-app confirmation of a stale prompt) and is not recorded as "recently prevented". A stale prompt tapped after the block stores nothing.
- #760: The Settings card's explanation (`KeepADBNetworkCardState`) takes blocks and derived names into account so it cannot show "allowed" for a network the policy denies. No Settings text or layout changed.
- #759 (Phase 1 of #758): Notification taps lead straight to the decision or problem. Tapping the "new Wi-Fi" prompt with connection details on now opens the in-app trust confirmation for exactly that access point (same dialog the details-off prompt already used) instead of the top of Settings. Tapping the USB-ADB notification while the profile notification is off opens Settings with the USB-ADB card expanded and scrolled into view (`SettingsActivity.EXTRA_FOCUS_USB`). All other targets are unchanged: the main notification states and the missing-permission notice open `MainActivity` (whose `onResume` calls `KeepADBService.sync()`, also for the "network not readable" fix path, #628), the identity-unavailable notification still opens the app permission page, the location toggle or `MainActivity`.
- #759: The retired request code 13 is no longer used; the details-on prompt reuses request code 12 with its own action, so its PendingIntent stays distinct from the USB notification's (#603). Lock-screen public versions are untouched (no name, BSSID, actions or intents), and no activity declares `showWhenLocked`/`turnScreenOn`.

### Security
- #760: Block precedence is enforced at the one place all automatic call sites already consult, plus at the trust write path and the prompt, so a block holds on every acting path (asserted end to end with controls). Known limit: under the legacy "all Wi-Fi networks" setting a network whose identity cannot be read stays trusted as before, because a block cannot recognize it; the allowlist pauses on it.
- #760: Downgrade note: the new keys are additive and ignored by older versions, which therefore read the same trusted entries, name list and mode, but do not know blocks.

### Documentation
- #760: `docs/trusted-networks.md` documents the model, the precedence, the migration table and the way back; `SECURITY.md` and `README.md` state the new default for new installations (the README still described "all Wi-Fi networks" as the default). The history "recently prevented" and the observation list never carried trust meaning; their stores are left untouched in this step because the existing UI and the in-app confirmation still read them (removal belongs to #762/#766).

### Testing
- #760: `KeepADBTrustPrecedenceTest` (precedence over policy, trust, name and block combinations with an independent oracle, both directions), `KeepADBTrustMigrationTest` (decision equal to 1.9.28 for every stored legacy state, no legacy key rewritten, idempotent, downgrade reader), `KeepADBNetworkBlocklistTest`, `KeepADBBlockedNetworkCallPathTest` (real service heartbeat, content observer, Wi-Fi callback, recovery pulse, USB and write-time guards, prompt, in-app confirmation, trust actions, each with a no-block control) and an extended `KeepADBNetworkCardStateTrustAgreementTest`. Tests that assumed "all Wi-Fi networks" as the fresh-install default now state the legacy mode explicitly or assert the new default.
- #759: New `KeepADBNotificationTapTargetsTest` pins the content-tap target (component, action, extras) of notification rows 1-4, 6, 7, 11 and 12, PendingIntent distinctness, neutral public versions and the manifest contract; `SettingsActivityTest` covers `EXTRA_FOCUS_USB`; `SettingsActivityDetailsOnPromptTapTest` drives the real details-on prompt tap into the confirmation dialog for exactly the prompted access point, also for a network blocked in the meantime (#759 with #760).

## [1.9.28] - Unreleased

User-authorized patch candidate (versionCode 200); no release.

### Changed
- #7 (roteson-de): The website link in Settings and the feedback page opened from the feedback flow now point to the new project site `keepadb.roteson.de` (feedback form at `/feedback`, same `issueType`, `appVersion` and `deviceInfo` prefill parameters) instead of hohnepeople.de. The old roteson.de/keepadb addresses also redirect there, so versions already installed keep working.

### Testing
- #7: URL contract tests (feedback URL, host and path of the generated link) updated to the new host.

## [1.9.27] - Unreleased

User-authorized patch candidate (versionCode 199) for the existing feedback flow; no release.

### Changed
- #751: Opening the feedback page first copies the current edited report to the clipboard, with an explicit paste instruction and Android’s sensitive-content flag to hide the clipboard preview. The URL carries only the selected report type, app version (at most 100 characters) and device/Android details (at most 200 characters). The dialog explains that the browser request transmits these metadata, while the report itself is submitted manually through the form. The draft remains editable after returning or if copying/browser opening fails.
- #751: A four-way type selector and a separate general-feedback entry provide suggestions and other feedback with a concise draft. The selection and edited draft survive activity recreation; redacted diagnostics remain opt-in. New and changed strings cover all 19 app locales. Website prerequisite hohnepeople-de#51 is merged; live website deployment and Android/TLS acceptance (#749) remain unverified.

### Testing
- #751: Behavior coverage for the actual clipboard content, opt-in in both directions, type selection, URL encoding/limits, rotation, Android 11 copy feedback and copy/browser failures; isolated production mutations exercise the new contracts.

## [1.9.26] - Unreleased

Documentation only (versionCode 198); no app behavior change.

### Documentation
- #748: The Fastlane changelog `139.txt` (618 characters) is shortened to the F-Droid limit of 500 characters, keeping its user-facing statements. It was the only file since the `v1.8.38` baseline over the limit (older files 83, 84, 85 and 106 stay untouched, see #740). New `198.txt` notes the correction.

## [1.9.25] - Unreleased

This single section covers the six integrated packages #737, #738, #740, #741, #744 and #745 (one candidate, versionCode 197). Internal cleanup and tests only; no behavior change.

### Removed
- #737: Unused `ApItem.meshCount`, `meshPosition` and `isMeshMember()` (and their computation in `KeepADBAccessPointOverview.buildItems`) removed; since #729 `KeepADBNetworkDisplay.repeatedNames` decides per displayed list. Only the Overview tests read them. No behavior change.

### Testing
- #738: `NetworkListActivityTest` guards the AP number rule at its edges per drawn list: an allowed current access point counts towards a repeated name (and gets no number with a different name), and the observed view numbers a stored entry next to an observed-only one of the same name but ignores a same-named entry that is not observed. `docs/trusted-networks.md` now states that the current row counts when it is allowed. No production change.
- #740: `KeepADBFastlaneChangelogContractTest` now also enforces the F-Droid limit of 500 characters (Unicode code points of the UTF-8 file, line breaks included) for the Fastlane changelog of the current versionCode only; historical files are not checked.
- #741: The "Yes" test for clearing the BSSID history (#731) now also sets an unrelated preference in the same preferences file before the dialog answer and asserts it survives, so a `clearHistory` that wipes all preferences instead of only the `bssid_history_` keys fails the test.
- #744: `KeepADBKeepAliveReceiverContractTest` guards the #734 Keep-Alive toggle: the manifest keeps `KeepADBReceiver` at `android:exported="false"` and owns `ACTION_TOGGLE_KEEP_ALIVE`, and the real PendingIntent of `KeepADBNotification.keepAliveAction` (Robolectric) stays an explicit, `FLAG_IMMUTABLE` broadcast to that receiver. No production change.
- #745: `KeepADBNotificationWebhookStatusTest` now covers the positive fallback of `getWebhookLastSuccessAt` for existing installs (no `register_webhook_last_success_at`, endpoint stored, status success): the legacy reported time is returned and shown in the notification.

## [1.9.24] - Unreleased

This single section covers the two integrated packages #734 and #742 (one candidate, versionCode 196).

### Added
- #734: The persistent notification now shows a short, localized status in the compact state (`%1$s: Wifi-ADB on` / `off`, replacing the long "Wireless Debugging ENABLED/DISABLED" titles in all 19 locales). The compact port/IP line is unchanged and stays behind the "Show connection details in notifications" setting. The expanded text adds a Keep-Alive status line and, only while webhook sync is on with a URL set, the webhook result: a success shows its time to the second (`DateFormat` MEDIUM/MEDIUM); a failed latest attempt is stated as "sync failed" and an older success appears only as "last successful sync <time>", never as the failed attempt; without any success "no successful sync yet" is shown and no success or time is claimed. The new Keep-Alive action ("Turn on/off Keep-Alive", `KeepADBReceiver.ACTION_TOGGLE_KEEP_ALIVE`) flips the real setting, syncs the service and widgets and redraws the card; it never writes Wireless Debugging itself, the service's normal guarded path decides. The existing "Turn off Wifi-ADB" action is unchanged.
- #734: Webhook results now refresh an existing endpoint card even while the app UI is not visible. `KeepADBRegisterClient` posts `KeepADBNotification.refreshIfActive` next to the `RegisterStateListener` call; it re-renders through the existing renderer with the same notification id, only when the endpoint card (marked by an extra) is currently posted, without a new service, without opening `MainActivity` and without POST_NOTIFICATIONS it does nothing. Placeholders (searching, waiting, permission missing) are never replaced and nothing is created from nothing.
- #734: `KeepADBPreferences.getWebhookLastSuccessAt` stores the time of the last accepted report in its own key (`register_webhook_last_success_at`, written only on success). `register_webhook_last_reported` also moves on deregistration and so cannot be shown as "last successful". Older installations fall back to it only while a reported endpoint is stored. No change to the webhook endpoint, payload or register server contract.

### Fixed
- #742: In right-to-left layouts (e.g. Arabic) the "USB-ADB" card title in Settings was left-aligned next to the "+" while the localized card titles were right-aligned next to their icons. Cause: "USB-ADB" is a never-translated Latin proper name; the title TextView had no explicit alignment, so its default alignment follows the first strong character of the text (Latin = left-to-right) instead of the layout direction. The title now carries `android:textAlignment="viewStart"` and follows the layout direction like the other titles; LTR is unchanged. Present since the card was introduced (#520), only made visible by the icons from #736. `KeepADBSettingsHeaderIconContractTest` guards the attribute.

### Privacy
- #734: The webhook and Keep-Alive lines contain no host, port, IP or URL, so they are not tied to the connection-details setting; the lock-screen copy (`publicVersion`) is unchanged and carries neither them nor actions.

### Testing
- #734: `KeepADBNotificationWebhookStatusTest` covers success time with seconds, failure after success, failure without success (also after only a deregistration), enabled without any attempt, webhook off, the callback refresh without a listener or Activity (and that it creates or replaces nothing), the details-off privacy case incl. `publicVersion`, and the Keep-Alive action flipping the real setting and the card. `KeepADBResourceContractTest` knows the two new format strings.

## [1.9.23] - Unreleased

This single section covers the four integrated packages #733, #731, #735 and #736 (one candidate, versionCode 195).

### Changed
- #733: "Save URL" in the webhook settings now also activates the webhook when the switch is off and the URL is valid and normalized: one shared enable path (`KeepADBWebhookForm.activateWebhook`, also used by the switch) persists the URL, sets `register_webhook_enabled`, shows the switch as on, calls `KeepADBEndpointCoordinator.refresh` and shows only the "Webhook sync enabled" toast. With the switch already on, saving behaves as before (save, refresh, "saved" toast). An invalid URL still shows the error and activates nothing; an empty field with the switch off still removes the URL without activating; an empty field with the switch on still shows the error. No new strings.
- #731: Turning off "Observe access points" in Settings now asks whether the observation history should be deleted as well (title, short explanation, "Yes, delete" / "No, keep"; localized in all 19 languages). Turning it off itself always applies at once: recording stops and the stored bands are deleted, as since #721. Only an explicit "Yes" deletes the BSSID history (`KeepADBBssidHistory.clearHistory`); "No", Cancel, back, touch outside, rotation and process death keep it (#654 behavior). The question lives in `KeepADBNetworkCard` (dismissed in `destroy()`, never restored); `KeepADBPreferences.setWifiApsFeatureEnabled` stays dialog-free. No question when turning the option on.
- #735: The "Network" card is now the first card on the settings page, before the webhook card and all others (only the conditional permission warning may still appear above it). This replaces the order from #470, which placed it after language and webhook. Contents, expand/collapse behaviour and the order inside the card are unchanged; the other cards keep their relative order. The layout move in `activity_settings.xml` also swaps the two top margins so the spacing stays the same; `KeepADBAccessibilityContractTest` guards the new order.
- #736: Settings cards now carry matching decorative header icons. New `ic_settings_sync` (exchange arrows) for "Webhook & Endpoint Sync" and `ic_settings_diagnostics` (pulse line) for "Diagnostics & Maintenance" fill the two headers that had no icon. The Network card uses the new node glyph `ic_settings_network` (the Wi-Fi glyph `ic_wifi` is untouched because the main screen still uses it); `ic_usb` (only used by the USB-ADB card) was redrawn as the trident USB symbol. Icons stay `importantForAccessibility="no"` without `contentDescription`; titles and card contents are unchanged. `KeepADBSettingsHeaderIconContractTest` guards the four headers.

### Testing
- #733: `KeepADBWebhookFormTest` covers save-while-disabled (switch on, preference set, one coordinator refresh, single toast), save-while-enabled, invalid URL while disabled, and the empty-save case asserting the switch stays off.

## [1.9.22] - Unreleased

### Fixed
- #729: The access point number behind a name (#722) is now decided per drawn list. It appears only when the same network name occurs at least twice in that list (the current access point counts when it is an allowed entry). Before, `meshCount` counted every known access point of the name, so a single allowed `Office` showed as `Office (3)` just because another `Office` was only observed or connected. The stable entry number (`entry.id`), trust and the privacy mode are unchanged; the decision lives in `KeepADBNetworkDisplay.repeatedNames` and `NetworkListActivity.accessPointRows`.

### Changed
- #730: The title of the access point rename dialog (`network_ap_rename_title`) shows the entry number in brackets after the wording, without a leading `#`, matching the access point list since #722 (`Name for access point (2)`; the German locale uses its localized equivalent). All 19 locales were reworded with number placement adapted to each language (e.g. Turkish, Korean, Japanese, Chinese, Hindi); format argument `%1$d` is unchanged. Renaming itself, the 40-character name limit, and trust behavior are unchanged.

### Testing
- #729: `NetworkListActivityTest` covers a name repeated only outside the list (no number) and a name repeated inside the list (numbers kept).
- #730: `KeepADBResourceContractTest.renameTitleShowsTheNumberInBracketsWithoutHashInEveryLocale` checks the compiled value of every locale bucket plus the default for no `#` and the `(%1$d)` form; `NetworkListActivityTest` asserts the dialog title has no `#`.

### Documentation
- #728: `docs/trusted-networks.md` describes the new display rule for access point entry numbers: format `Name (Nr.)`, number shown only when the same network name occurs at least twice in the currently displayed list, and privacy mode `Name hidden #n (Nr.)` (German `Name verborgen #n (Nr.)`) with one counter per entry. This section also covers the doc fix for #728 inside the merged `1.9.22` entry: #729, #730 and #728 ship as one candidate.

## [1.9.21] - Unreleased

### Added
- #721: While "Observe access points" is on, the last Wi-Fi band seen for a BSSID is stored with the observation history, so an access point that is out of the scan cache keeps showing where it was last seen, e.g. `AA:BB:CC:DD:EE:01 (5 GHz)`. Storage is an additive field of `KeepADBBssidHistory` in the same `keepadb_prefs` (`bssid_history_<id>_bands`, `BSSID=band` pairs): only the latest band per BSSID, overwritten by a newer reading, no band history and no timestamp. The bounds of the history carry over (8 BSSIDs per SSID, 50 SSIDs; an evicted BSSID or SSID takes its band along), and it disappears on uninstall like the rest. Data written by earlier versions has no such field and simply shows no stored band. The band is recorded from the connection's live reading together with the observation of the current access point (`KeepADBNetworkCard.refresh`); a reading without a usable frequency changes nothing. No new setting, receiver, permission or scan trigger.
- #721: Display priority in all three lists (allowed, observed, prevented): the live band (cached scan or current connection) wins, the stored band fills the gap, and with neither known nothing is shown (`KeepADBAccessPointBand.displayBand`).
- #725: The privacy-mode eye now sits in every red title bar, not only on the main view: Settings and the three network list views (allowed, prevented, observed access points). The button is one shared layout (`view_privacy_toggle.xml`, included by each bar) with one behavior class (`KeepADBPrivacyToggle`: flips the single `KeepADBPreferences` privacy setting, updates icon and content description, redraws the page, then refreshes the endpoint coordinator and the tile). Same icon, same effect, same state everywhere; there is no second setting. The page redraws at once on tap (main view as before, Settings through `refresh()`, lists through `render()`), and the icon is re-synced on resume so a change made on another page shows when returning.
- #725: Test `PrivacyToggleTitleBarsTest` (presence per page, a guard that every layout with a red `header_bar` includes the toggle, shared state between pages in both directions, immediate masking and unmasking in the list view and in Settings).

### Changed
- #722: Row text of the allowed, observed and prevented access point lists is the same in every language: line 1 is the network name, line 2 the BSSID with its band in brackets (unchanged). The stable entry number no longer leads the title as `#<id> · `; it follows the name in brackets (`Office (2)`) and only where the same network name is carried by several known access points (`meshCount > 1`, the same rule as the mesh label). A name carried by one access point has no number; rows that are no stored entry have none either. With the privacy mode on the title is `Name hidden #n` (n per network name, unchanged) with the entry number behind it (`Name hidden #1 (2)`), so a row has exactly one `#`. Origin of the old prefix: it was hard-coded in `NetworkListActivity.buildAccessPointRow` (`"#" + entry.id + " · " + title`, #714), not in `KeepADBNetworkDisplay`; the new bracket format is composed by `KeepADBNetworkDisplay.withApNumber`. #722 itself changed no string resources; the privacy mode, trust decisions and the BSSID/band line are untouched. The "Current" badge in front of the current row (`Current · title`) is unchanged.
- #721: With no known band the BSSID line now shows the bare address: no brackets and no placeholder text. The string `network_band_unknown` ("Band unknown") is removed from all 19 locales; `network_bssid_with_band` stays for the known-band case.
- #721: `network_observation_hint` (the explanation under "Observe access points") now mentions the band in all 19 locales.
- #725: Title of the allowed and observed access point lists shortened to make room for the eye: "Allowed APs" / "Observed APs" with a fitting abbreviation in every language (own string `network_view_allowed_title`; the Settings row `network_row_allowed` keeps its full wording). What the privacy mode hides is unchanged; no change to trust.
- `MainActivity` no longer carries its own copy of the toggle logic; it uses `KeepADBPrivacyToggle` and only adds its page-specific re-render.

### Removed
- #721: The `network_band_unknown` string in every locale and the "(Band unknown)" suffix.

### Security
- #721 (privacy): Turning "Observe access points" off deletes every stored band (`KeepADBPreferences.setWifiApsFeatureEnabled(false)` calls `KeepADBBssidHistory.clearBands`), including orphaned band fields of SSIDs that are no longer listed. Turning it on again does not bring them back, and while the option is off the stored bands are not read either, so only the live band shows. Note: the BSSID history itself is retained when the option is turned off (#654, pinned by `turningObservationOffStopsSettingsRefreshAndKeepsHistory`); only the bands are deleted. The band stays display only and never enters a trust decision; the privacy mode still masks the address only, not the band.

### Testing
- #722: `NetworkListActivityTest` gains two tests (normal and privacy mode, several access points of one name plus a single one: number behind the name, never in front, no ` · `, at most one `#`) and 17 existing assertions were adjusted to the new row text. Without the production change the two new tests are red.
- #721: `KeepADBBssidHistoryTest` (+9: store, overwrite, unknown keeps the earlier band, no band without SSID/BSSID, 8-per-SSID and 50-SSID eviction taking bands along, clearing incl. orphans while the history stays, data without a bands field, malformed stored values), `KeepADBAccessPointBandTest` (display priority, garbage values, stored bands read only with the option on, no `network_band_unknown` in any locale, contract list of band users extended by the history and the Network card), `KeepADBPreferencesTest` (+1: off deletes the bands and keeps the history, on deletes nothing), `SettingsNetworkCardTest` (+3: recorded and overwritten with the observation, nothing stored with the option off, switching off in Settings deletes), `NetworkListActivityTest` (+6, 10 assertions adjusted to the bare address: no brackets or placeholder, stored band shown, live beats stored, allowed and prevented view, privacy mask, off shows only live and the setter deletes), `KeepADBNetworkDisplayTest` (adjusted). Thirteen production mutations in a disposable copy (live/stored swapped, setter not clearing, clearing on enable instead of disable, card storing without the option, stored bands read with the option off, unknown band overwriting, no pruning on BSSID and on SSID eviction, empty brackets for an unknown band, a known BSSID ignoring a new band, clearing that misses orphans, clearing that also removes the history, stored bands only in one view) each turn at least one test red. Not checked on a device.

### Documentation
- #721: `docs/trusted-networks.md` describes the stored band, its limits, its deletion and that nothing is shown without a band.

## [1.9.20] - Unreleased

### Testing
- #720: `KeepADBTrustedNetworkNamingTest.theNameLimitIsFortyCharacters` pins the optional AP-name limit of 40 as a literal (the existing tests only measured with `MAX_CUSTOM_NAME_LENGTH`). Proof by mutation in a throwaway copy: `MAX_CUSTOM_NAME_LENGTH` 40 to 41 turns the test red, restored it is green. No change to rename behavior or trust logic.
- #724: `KeepADBRegisterCleanupLifecycleTest.aFailedReplacementPostDoesNotEvictFromAFullBacklogForAnUnqueuedCleanup` closes the remaining gap M3 of #718. With a full backlog of four foreign entries, a failed cleanup of the old URL (not queued) and a failed replacement POST, the pending order and all four spent retry records stay untouched. No callback fixture is needed: the state is the plain transaction state (old URL as local report, full backlog). Proof by mutation in a throwaway copy: `addPendingWebhookCleanupUrl(cleanupToRemember)` in the failure branch evicts the oldest entry and the test turns red (it was green for M3 before, in the #718 test). Test-only; no production change.

### Removed
- #720: Unused string resource `wifi_aps_mesh_label` removed from all `values*/strings.xml` and from the resource contract test. It was no longer referenced by any code or layout. No user-visible change.

## [1.9.19] - Unreleased

### Testing
- #718: `KeepADBRegisterCleanupLifecycleTest.aFailedReplacementPostLeavesTheQueuedCleanupAndItsSpentRetryRecordAlone` guards the POST-failure branch of the client commit path (follow-up to #711). When the replacement POST fails, an already queued cleanup keeps its FIFO position and its spent retry record (`attempts`, `nextAttemptAt`, `expiresAt`); nothing is removed, reset or queued again. The state is built with the same request-callback fixture as #711. Proof by mutation in a throwaway copy: removing the record of `cleanupToRemember` in the failure branch, and re-queueing plus removing it, turn the test red. Test-only; no production change, no change to FIFO, retry policy or persistence format.

## [1.9.18] - Unreleased

### Added
- #714: The list of allowed access points (Settings, Network card, "Allowed access points") tells several access points of one network apart. Each stored entry shows its stable entry number (`#1`, `#2`, ...), which is the existing entry id: it is handed out once, never reused and does not change when other entries are added or removed (a gap stays a gap). Entries that already exist keep the number they already have. Rows that are no stored entry (observed or prevented access points that are not allowed) have no number.
- #714: A small pencil directly next to the name opens a simple popup (text field, OK, Cancel, and Reset once a name exists) in which the user gives that entry a name of their own (up to 40 characters, one line). The name is stored locally under `trusted_network_<id>_name` in `keepadb_prefs`, replaces the network name as the row title, and the unchanged SSID stays visible in the line below. An empty field with OK resets like Reset; Cancel and dismissing change nothing; removing the entry removes its name. With the privacy mode on, the name is hidden like the network name and the pencil is not offered (the popup would otherwise show the name, and a blank field would read as a reset).
- #714: The BSSID line of every row in the three views ends with the Wi-Fi band in brackets, `(2.4 GHz)`, `(5 GHz)`, `(6 GHz)` or `(Band unknown)`. The band belongs to the BSSID: two BSSIDs of one network are never merged. It comes from data Android already holds and is read once per drawing: the frequency of the current connection and the system's cached scan results (`WifiManager.getScanResults()`). KeepADB never calls `startScan`, registers no scan receiver and schedules nothing; Android hands out scan results only with precise location access and location services on, and a refused or empty read simply shows "Band unknown" until a later drawing finds data. No permission was added, and the band is not stored.
- #714: Ten new strings (naming popup, band labels, `"%1$s (%2$s)"` pattern) in all 19 locales. `bin/check-i18n` allowlists the GHz labels and the pure format string per language where they are identical to the English reference by nature (the allowlist is per language, not key-wide).

### Changed
- #714: The row text of the allowed, observed and prevented views changed: a stored entry's title starts with `#<id> · `, and the BSSID is followed by its band. An unnamed entry without a readable network name now shows `BSSID (band)` as its title. Allow, remove and mesh actions, their descriptions, the privacy masking and every trust decision are unchanged: the BSSID stays the technical identity and the only trust key, number, name and band are display only (`KeepADBTrustedNetworkContractTest` pins that no deciding method reads the name and that only the display classes use the band).

### Testing
- #714: `KeepADBTrustedNetworkNamingTest` (new) covers the stable number (consecutive, no renumbering on removal, no reuse after removal or after removing the last entry, an already listed BSSID keeps number and name), the name (save, change, reset by null or blank, unknown entry, normalization, removal with the entry, surrogate-safe cut) and that a name never changes a trust decision in either direction. `KeepADBAccessPointBandTest` (new) covers the frequency-to-band mapping including its boundaries, one band per BSSID without grouping, the live connection winning over the cache, refused reads of either source, and, as a source contract, that no production code calls `startScan` or listens for scan results and that only the display classes reference the band class. `NetworkListActivityTest` (+21, 7 adjusted to the new row text) covers numbers staying put on removal and addition, the pencil next to the name (48 dp, no labelled button), the popup (OK, Cancel, Reset, empty field, dismissal, destruction), the SSID staying visible, privacy on both sides, and the band per BSSID in all three views including a later drawing picking up data. `KeepADBNetworkDisplayTest` (+3) pins the band suffix and the hidden own name, `KeepADBTrustedNetworkContractTest` (+1) that no deciding method reads the name, and `KeepADBResourceContractTest` gets format-argument witnesses for the new strings.
- #714: The new assertions were checked against ten targeted production mutations in a disposable copy (entry number derived from the list size, name left behind after removal, a band boundary moved, a name granting trust, a list position instead of the entry id, band lookup ignoring the BSSID, Cancel saving, a `startScan` call, the pencil offered in privacy mode, the own name not hidden in privacy mode); each turned red and the unmodified copy is green. Not checked on a device or emulator: the layout of the pencil row, the popup's look, keyboard behavior, TalkBack reading and what Android's scan cache really holds on a phone are covered only by Robolectric view-tree tests.

### Candidate history
- 1.9.18 / versionCode 190 follows 1.9.17 / 189 (#710/#711, merged as PR #717): this branch was merged with `master` after that merge, and the version and changelog entries were reconciled in that merge.

## [1.9.17] - Unreleased

### Fixed
- #710: `KeepADBRegisterClient.flushPendingCleanups` now skips a snapshot entry that is no longer in the current pending FIFO. When two spellings of the same legacy URL (e.g. different userinfo) were queued, the first successful DELETE already removed both entries, but the loop still processed the stale second one: a redundant DELETE and, if that failed, an orphan retry record until the next flush's orphan sweep. Retry keys, FIFO cap, retry policy, locks and the orphan sweep are unchanged.

### Testing
- #710: Two behavior tests in `KeepADBRegisterCleanupLifecycleTest`: the stale second spelling causes no second DELETE and leaves no retry record; later entries of other resources are still flushed (and a failing one keeps its entry and record).
- #711: A behavior test through the client commit path guards that queueing a pending cleanup again, without evicting a FIFO entry, keeps its spent retry record (`attempts`, `nextAttemptAt`, `expiresAt`). The commit block of `KeepADBRegisterClient` previously had this guarded only by a source-shape pin (review #707, O2). Test-only; no production change. The test builds its state through a request-callback fixture (the old URL becomes the live registration and is queued with a spent record during the flush), because an ordinary transaction cannot reach it: the flush in front of the commit block drops a pending entry whose URL is the live registration (`hasLiveRegistrationAtUrl`). The guard is therefore defensive, not observable product behavior.

### Candidate history
- #710 and #711 independently bumped separate branches from 1.9.16 / versionCode 188 to 1.9.17 / 189. Both bumps were merged into one candidate (Stage A integration), so the entries are consolidated here under a single 1.9.17 / versionCode 189 and one `189.txt`. No further bump was needed and no 1.9.17 was published.

## [1.9.16] - Unreleased

### Testing
- #706: The network-address determinism tests use handles that expose an unsorted map iteration and verify both callback delivery orders. The default-callback contract check strips comments before matching the executable registration call.

## [1.9.15] - Unreleased

### Documentation
- #703: Document the ownership and lifecycle delegation of the network-card and diagnostics controllers in the architecture index.

### Candidate history
- #702 and #704 independently bumped separate branches from 1.9.13 / versionCode 185 to 1.9.14 / 186. #702's bump reached master before #704 was integrated, so the duplicated bump was consolidated: the full #702 and #704 entries remain under the superseded candidate below, while the combined #702/#704/#703 candidate uses 1.9.15 / versionCode 187. No 1.9.14 release was published.

## [1.9.14] - Superseded, unreleased

### Testing
- #702: The background-location runtime-request contract scans every Java source under `app/src/main`, so a request added in a newly extracted source file is detected.

### Fixed
- #704: Repeated details-off trust prompts no longer stack a second confirmation. Mesh and issue dialogs clear their references on dismissal only while they are still the active dialog. Trust still requires the explicit allow action and preserves the existing locked-device gate.

### Testing
- #704: Regression coverage checks duplicate trust prompts, dismissed mesh references in both callers, and stale mesh/issue dismissals that must leave a newer reference intact.

## [1.9.13] - Unreleased

### Fixed
- #707: The persisted retry record of a pending register cleanup (`register_webhook_pending_cleanup_retry_state:<stored entry>`, #317/#701) no longer outlives its entry. A full four-entry backlog evicts its oldest entry for a newer one (#368) but left that entry's record behind, so the record leaked, and an entry queued again later inherited the old record (its used attempts and its original expiry) instead of starting with three attempts and a fresh 24 h expiry. Two parts, decided by the user on 2026-10-01 (A + C):
  - **A, at eviction:** `KeepADBPreferences.addPendingWebhookCleanupUrl` now returns the entry it evicted (`null` when nothing was evicted: blank url, entry already queued, free slot). `KeepADBRegisterClient` removes that entry's record with `PendingCleanupRetryRepository.remove` in the same commit block, right behind the write that evicted it and before the obsolete cleanups of the new URL are dropped and before the report snapshot moves on, inside the existing generation guard (a superseded update neither queues its cleanup nor evicts anything). The raw stored entry is the key, as before, so a legacy entry with credentials loses its record under its raw spelling.
  - **C, orphan sweep:** `PendingCleanupRetryRepository.removeOrphans` removes every stored record key (prefix `register_webhook_pending_cleanup_retry_state:`, colon included) whose entry is not in the current backlog, by exact string comparison and without judging the value, so records that earlier builds left behind (and a record left by a crash between removing an entry and its record) are cleaned up too. The records of entries that are still pending are never touched, a malformed one included, and neither are the stored entries, the FIFO keys or any other preference. The client calls it first in `flushPendingCleanups`, handing it the backlog read through `KeepADBPreferences` (which also migrates a legacy set without `_order`): on the register executor, outside the class monitor, without a request. It writes once and only when something is removed. A `null` entry list removes nothing.
  - Unchanged: the record key and format, the FIFO keys, the cap of four and its `_order` key, the legacy `StringSet` migration, the budget of three attempts, the 30 s to 5 min backoff, the 24 h expiry, the #562 `markUnavailableAsync` gate, the HTTP adapter and the generation guards. `PendingCleanupRetryRepository` still holds only constants and static methods (no queue, thread, timer, cache, lock or generation) and `KeepADBPreferences` still does not know the record key. Deriving the record key from the canonical resource or a hash (privacy, migration) is not part of this patch.
  - With the sweep in place the client path is covered twice: a record that an eviction left behind would also be removed by the flush of the transaction that queues the entry again. The removal at eviction closes the leak at once instead of at the next flush and does not depend on that flush.
  - Changed method bodies (comments and whitespace ignored, token comparison against `c4f6e7e5`): `addPendingWebhookCleanupUrl` and `addPendingCleanup` differ only by the `String` return (`return null` on the three early exits, `evicted` captured from `oldest.next()` and returned); `KeepADBRegisterClient` gained exactly the sweep statement in `flushPendingCleanups` and the evicted-record removal in the commit block; the existing members of `PendingCleanupRetryRepository` are token-identical, `removeOrphans` and its private helper `isActive` are the only additions.

### Testing
- #707: `PendingCleanupRetryRepositoryTest` (+9) pins the sweep with literal keys: dead records go and records of active entries stay (including their used attempts), only keys of the record are looked at (the FIFO keys, a key without the colon, a longer lookalike and a prefix in the middle stay), a dead entry's record goes whatever its value or type, the record of an active entry stays even when it is malformed, an entry is active only by exact string equality (case, trailing slash, default port, userinfo, blanks and token case are other entries), an entry containing the separator is matched exactly, an empty list means every record is dead, a `null` list or context removes nothing, and a second sweep removes nothing.
- #707: `KeepADBRegisterCleanupLifecycleTest` (+14, one assertion added to the legacy-migration test) drives the client: the evicted entry's record goes and only that one (and nothing else is sent), an evicted legacy entry with credentials loses its record under its raw key, an entry queued again right after its eviction starts with a fresh record, the same through a later transaction, the generation guard around the eviction, the flush sweep (dead records go, active ones stay, no request, no other preference changed, a legacy backlog without `_order` keeps its records, an empty backlog leaves no record), the sweep in both transactions, that only the register executor sweeps (the caller of a queued update has not swept), and that the sweep does not wait for the class monitor (the test holds it while the executor sweeps). `KeepADBRegisterClientTest` (+1) checks the commit-block guard: an update superseded during its secondary transports neither queues its cleanup nor evicts the oldest entry and its record. The existing single-apply tests also guard that a flush with nothing to sweep writes nothing.
- #707: `PendingCleanupRetryRepositoryContractTest` (+2, two extended) pins what a behavior test cannot see: the commit block removes the evicted entry's record right behind the eviction and before the obsolete cleanups, the in-memory state and the snapshot; the sweep has exactly one call site, first in the flush, no call inside a synchronized block or method, the flush is called only by the two transactions (before they take the monitor) and the transactions only inside register executor tasks; only the repository spells the record key and `KeepADBPreferences` knows neither the key nor the repository. The pin counting record removals in the client goes from two to three because of the removal at eviction; no assertion was removed or weakened and the four generation increments are unchanged.
- #707: Each new assertion was checked against 36 targeted production mutations in a disposable copy (eviction not reported, newest reported, record not removed, newest's or every record removed, removal under the canonical key, generation guard removed, removal moved behind the snapshot, `KeepADBPreferences` knowing the key or using the repository; sweep removed, handed an empty list, skipped for an empty backlog, fed from the `_order` key only, moved into the commit block, run on the caller thread (additionally and instead), wrapped in the monitor, sending a request, run after the loop; active always false or true, bare FIFO key or key without the colon as prefix, comparison ignoring case, trailing slashes or blanks, prefix matches in both directions, malformed records of active entries removed, well-formed dead records kept, `null` list read as empty, a static field in the repository, an unconditional write, stopping after the first record, a clock in the sweep). All 36 are caught. Four are caught only by structure pins, where the property is not observable in a unit test: the removal behind the snapshot, `KeepADBPreferences` knowing the key or the repository, and the sweep after the loop. The client path "queued again by a later transaction" stays green when only one of the removal at eviction and the sweep is missing (see above); each of them is pinned on its own by the tests around it.
- #707 (independent review): `PendingCleanupRetryRepositoryTest` (+1) pins that the sweep's log line names neither an entry nor a record key (the key of a legacy record holds its userinfo and token). A sweep log line that leaked the stored key was green before this test and is red with it.
- #707 (independent review): `KeepADBRegisterCleanupLifecycleTest` (+1) pins that the sweep also runs on a full backlog (four entries), which is where an eviction leaves its records. A sweep that was skipped on a full backlog was green before this test and is red with it.

No visible change in the app: a small bug fix in the register webhook sync. When the app gives up on an old webhook address that could not be reached, it no longer keeps that address's retry notes around, and notes that earlier versions left behind are cleaned up. If such an address is queued for cleanup again later, it starts with a fresh retry budget. When and how often the app retries, and your settings, stay exactly the same.

## [1.9.12] - Unreleased

### Changed
- #700: Internal refactor, no behavior change: the default HTTP adapter `DefaultHttpTransport`, a private nested class of `KeepADBRegisterClient`, is now the package-private `KeepADBHttpTransport` in its own file. It still implements the existing `KeepADBRegisterClient.HttpTransport` seam (`postJson`/`delete`), so `setHttpTransport`/`resetHttpTransport`, `KeepADBFakeHttpTransport` and the RegisterClient, payload and multi-transport wiring tests work unchanged. The method bodies are token-identical to the previous ones (comments and whitespace ignored; the only difference is that the two `sanitizeUrl` calls are qualified as `KeepADBRegisterClient.sanitizeUrl`). The adapter now bundles the HTTP configuration and the connection release in one place: only a 2xx response is success for POST and DELETE, redirects stay disabled, connect and read timeout stay 2000 ms (`TIMEOUT_MS` moved with it), the POST body stays UTF-8 with fixed-length streaming, and `disconnect()` stays in a `finally` block on every path. The log lines are unchanged and still use the redacted URL (`sanitizeUrl`) or the masked endpoint label, under the same `KeepADBRegisterClient` log tag. The adapter is stateless: no executor, queue, timer, retry, operation generation or preferences access. `KeepADBRegisterClient` stays the single owner of the executor, `currentOpGeneration`, the pending-cleanup queue and retry decision, the commit order, the report snapshot and the listener, and still decides what a transport result means. It no longer imports `java.io`/`java.net` HTTP types.
- Testing (#700): `KeepADBHttpTransportTest` exercises the real adapter against a loopback socket server (2xx-only success, no redirect for POST and DELETE even to a successful target, 2000 ms timeout, fixed-length UTF-8 body and headers, socket release, redacted and masked logs); `KeepADBHttpTransportContractTest` guards the adapter source (no state or scheduling, the HTTP configuration and `finally`-disconnect in both methods, every log statement redacted) and the client's lack of HTTP configuration of its own. The existing source contract `PendingCleanupRetryRepositoryContractTest` now expects the adapter, not the client, as the only class that opens an `HttpURLConnection`; the executor, generation and repository-ownership guards stay on the client.

No change to the app itself: this patch only moves the code that sends the register requests into its own file, so future work on it is easier to review. Which requests are sent, when, how long the app waits and what is logged stays exactly the same, and your settings stay as they are.

## [1.9.11] - Unreleased

### Changed
- #701: Internal refactor, no behavior change: the persisted retry record of the pending register cleanups (#317) now lives in the package-private `PendingCleanupRetryRepository` -- the record key `register_webhook_pending_cleanup_retry_state:<stored entry>` with its `attempts,nextAttemptAt,expiresAt` format, reading with the fresh-record fallback for a missing or malformed value, writing, removing, the backoff table (30 s doubling up to 5 min), the 24 h expiry and the budget of three attempts. The moved member bodies are token-identical to the previous ones (comments and whitespace ignored; only names changed and three methods lost `private`). The repository holds only constants and static methods -- no queue, thread, timer, registration cache, lock or operation generation -- and reads no clock: every time in a record is an absolute wall-clock millisecond value handed in by the client, so a persisted backoff or expiry stays meaningful after a reboot. The in-memory #562 retry gate of `markUnavailableAsync` stays a separate circle on the monotonic clock. `KeepADBRegisterClient` stays the single owner of the flush, the DELETE, the commit monitor, the executor and `currentOpGeneration`; it still decides when an entry is attempted, discarded or dropped (`shouldAttemptPendingCleanup` and `recordPendingCleanupFailure` keep their order and call the repository's `isExpired`/`isExhausted`/`isDue` and `recordFailure`), persists the cleanup to remember before the report snapshot moves on, drops the obsolete cleanups of a freshly registered resource, keeps HTTP outside the commit monitor and checks the generation after the primary POST before any secondary transport. The four-entry FIFO with its `_order` key and the legacy `StringSet` migration (`KeepADBPreferences`), the resource canonicalization and the exact removal of the raw stored entry are untouched. No preference key, persistence format or request changes, so users see no difference. The constants moved with the record: `MAX_PENDING_CLEANUP_ATTEMPTS`, `PENDING_CLEANUP_EXPIRY_MS`, `PENDING_CLEANUP_INITIAL_BACKOFF_MS` and `PENDING_CLEANUP_MAX_BACKOFF_MS` are now `MAX_ATTEMPTS`, `EXPIRY_MS`, `INITIAL_BACKOFF_MS` and `MAX_BACKOFF_MS` of the repository.

### Testing
- #701: New `PendingCleanupRetryRepositoryTest` (12 tests) pins, with literal numbers, the budget of three attempts, the 24 h expiry, the 30 s start and 5 min ceiling of the backoff table, the record key and its stored format after each failure, that the failure which uses up the budget stores nothing, that a record belongs to the raw stored entry and never to its canonical resource, that removing a record leaves the stored entries alone, the fresh-record fallback for missing and malformed values, the clamp of a negative count, saturation near `Long.MAX_VALUE` and the boundaries of expiry, exhaustion and due time.
- #701: New `PendingCleanupRetryRepositoryContractTest` (7 tests) pins what a behavior test cannot see: the repository declares only constants and static methods, imports nothing but the preferences store and the logger and contains no lock, thread, handler, timer, collection, generation, clock or HTTP; `KeepADBRegisterClient` is its only caller and the only owner of `currentOpGeneration` (declared once, advanced in exactly four places), the register executor and `HttpURLConnection`; the client holds no copy of the record and keeps the wall clock for the persisted record and the monotonic clock for the #562 gate; no synchronized block or method reaches the transport; and the update transaction checks its generation after the primary POST before any secondary transport and persists the cleanup to remember before the obsolete cleanups are dropped and before the report snapshot moves on.
- #701: `KeepADBRegisterCleanupLifecycleTest` gained 12 tests driven through the client with literal numbers (the older tests use the repository constants): three attempts with the 30 s and 60 s backoff and then the drop, the record and the budget surviving two process restarts, the expiry boundary measured from the first failure, absolute wall-clock times (no clock seam) that still gate after a restart, a spent stored budget dropped without a request, the FIFO of four entries on its `register_webhook_pending_cleanup` and `_order` keys, a legacy credential entry keeping its record across restarts and being dropped with it, a delivered retry removing the raw entry and its record, a new registration dropping every spelling of its own resource (case, default port, trailing slash) and only those, a flush never deleting a live resource, a successful DELETE dropping the obsolete cleanups of that resource, and the cleanup to remember being in the preferences file before the report snapshot is written (the fake sees each editor transaction just before it is applied).
- #701: `KeepADBRegisterClientTest` gained 11 tests: operations that were superseded while queued (an update, a disconnect and an unregister) send nothing at all, a superseded migration never posts to its own target after its old-URL DELETE, a superseded update does not commit during its secondary transports, a superseded failed update and a superseded failed or successful DELETE leave status, retry gate and the newer registration alone, no request of any kind runs while the class monitor is held (asserted inside the transport for the flush of every transaction, both DELETEs, both POSTs and a secondary transport), the drop of a legacy credential entry is logged without its credentials, and the #562 gate runs on the monotonic clock without a seam.
- #701: The constant references in `KeepADBRegisterCleanupLifecycleTest` now point at the repository; no assertion was removed or weakened, and the directory scans of the other contract tests pick up the new file.
- #701: Each new assertion was checked against 84 targeted production mutations in a disposable copy (record key and format, FIFO keys, cap and eviction, legacy migration, attempt budget, TTL, backoff table and boundaries, resource canonicalization, raw-entry and record removal, legacy credentials in requests and logs, the two clocks, write-ahead order, obsolete cleanups, every generation check and commit guard, HTTP inside the monitor and a lock, cache, thread, handler, second generation or second owner in or around the repository). 83 are caught; nine of them (the order of the in-memory move against the write-ahead and the shape of the repository) only by the structure pins, which is where those properties are observable. The one survivor keeps the case of the scheme in the resource key and is equivalent: `sanitizeWebhookUrl` already lowercases the scheme on both of its paths. Besides that equivalent one, ten mutations survived at first -- the generation checks at the start of the three executor tasks and between the old-URL DELETE and the POST, the generation guards of the four commit blocks, the DELETE confirmation guard of the delete transaction and the removal of obsolete cleanups after a successful DELETE -- and got their own tests; the monotonic clock of the #562 gate and the redacted drop log were first pinned only by structure or not at all and now have behavior tests.

## [1.9.10] - Unreleased

### Changed
- #699: Internal refactor, no behavior change: the stateless part of the active Wi-Fi endpoint binding now lives in the package-private `WifiAddressPolicy` -- the accept/reject decision `matchesActiveWifiAddress` with its `ScopeFallbackSink` (loopback, wildcard and multicast candidates, candidates of foreign bytes and byte-identical link-local candidates on a known different scope are rejected; a link-local match with an unresolved scope on either side stays accepted and is reported through the sink) and the byte-match comparison `resolveScopeInterfaceByByteMatch` with its `ScopeCandidate` snapshot. The policy holds no field, cache, lock or listener, performs no I/O and has no Android dependency; the moved method bodies are token-identical to the previous ones. `KeepADBNetwork` stays the single owner of the Wi-Fi, default-route and VPN callbacks and their maps, of the observed/registered flags and the synchronous fallback permission (`isWifiTrackingAuthoritative()`), of the `NetworkInterface` enumeration and lookup (`resolveScopeInterface`, `stampLinkLocalScope` and the private snapshot adapter `scopeCandidateOf`, formerly `ScopeCandidate.of`) and of the `scope_fallback` diagnostics sink it hands to the policy. No preference key, persistence format, diagnostics event or endpoint decision changes, so users see no difference.

### Testing
- #699: New `KeepADBWifiAddressPolicyWiringTest` (9 tests) drives the decision through the real entry point `KeepADBNetwork.isActiveWifiAddress` with a live tracker fed by shadowed callbacks: only tracked addresses are accepted and foreign bytes rejected, tracked loopback and wildcard addresses and a multicast or loopback address from the synchronous snapshot are rejected, an unknown, lost or different network never yields a positive decision, a known different link-local scope is rejected and the same scope accepted without an event, an unresolved scope on either side is accepted and reported exactly once as `scope_fallback` with both scopes, only a scope-blind link-local match is ever reported, and deciding adds no callback to the tracker's three.
- #699: New `WifiAddressPolicyContractTest` pins what a behavior test cannot see: the policy declares no field, only static methods and exactly the two moved nested types, imports nothing but the address and collection types it decides on, calls no method on a `NetworkInterface`, performs no I/O and knows no Android class; `KeepADBNetwork` is its only caller and holds no copy of the decision while it keeps the interface I/O. New `WifiAddressPolicyTest` (9 tests) covers multicast and the IPv6 wildcard in the active list, a disagreeing entry never hiding an agreeing or an unresolved one, at most one report per match, and the byte match for a non-matching and an ineligible-twin candidate. `KeepADBScopeFallbackVisibilityTest` gained two tests for the I/O adapter that stays in `KeepADBNetwork` (the loopback interface never stamps; a live interface is found by its own address).
- #699: `KeepADBEndpointAddressBindingTest` and `KeepADBScopeFallbackVisibilityTest` now call `WifiAddressPolicy` directly; the guards that read `KeepADBNetwork.java` (`KeepADBNetworkContractTest`) still find everything they pin in that file, and the directory scans pick up the new file. No assertion was removed or weakened.
- #699: Each new or moved assertion was checked against 73 targeted mutations in a disposable copy (loopback, wildcard or multicast accepted, foreign bytes, same-family or same-subnet addresses accepted, known different scope accepted, scope fallback unreported, reported twice or swapped, reported for resolved scopes, rejections or global IPv6, no sink or a silent sink on the live path, unknown network decided positive, byte match ignoring eligibility or bytes, state, cache, volatile flag, I/O, Android dependency, second listener or second caller in or around the policy, a copy of the decision in `KeepADBNetwork`, the fallback permission always or never granted, and the preserved neighbours). 72 are caught. The mutations of the interface scan that stays in `KeepADBNetwork` need a live interface: four are caught by environment-dependent tests (skipped on a machine without a loopback or an up, non-loopback interface), one only by the structure pin (a down interface counted as eligible). The one survivor is outside this refactor: removing the sort in `eligibleWifiEntriesInDeterministicOrder` does not fail `getWifiIpv4AddressIsDeterministicRegardlessOfDeliveryOrder`.

## [1.9.9] - Unreleased

### Changed
- #698: Internal refactor, no behavior change: the diagnostics export button and the feedback report dialog of `SettingsActivity` -- the two button bindings, the active dialog with its editable preview and the diagnostics opt-in checkbox, and their save/restore/destroy -- now live in the package-private `KeepADBDiagnosticsController`, following `KeepADBNetworkCard`, `KeepADBWebhookForm` and `KeepADBUsbProfileEditor`. `SettingsActivity` keeps the screen composition and the Android lifecycle and calls explicit `restore`/`saveState`/`destroy` hooks. `KeepADBIssueReporter` stays the body and section builder, `KeepADBDiagnostics.export` stays the redaction owner, and the reset-app dialog stays completely in the activity. The feedback page is still opened through the activity's own `openWebLink`, so a device without a browser keeps getting the toast. The Bundle keys (`settings_issue_report_showing`/`_draft`/`_diagnostics`), string resources and layout ids are unchanged, so users see no difference. As before, diagnostics enter the report only through the opt-in checkbox, and a restored dialog sets that checkbox before its listener is attached, so a restore neither rebuilds nor duplicates the diagnostics section.

### Testing
- #698: New `SettingsIssueReportDialogTest` (20 tests) drives the real dialog: nothing from the diagnostics store before the opt-in and exactly one section after it, withdrawal removes it and keeps the handwritten text, Share sends `text/plain` with the section only when checked and leaves dialog and draft standing, the feedback button dismisses and opens only the static page (also without a browser), a restore uses the saved draft verbatim and sets the box before the listener (no rebuilt or duplicated section, also for a stale section with an unchecked box), repeated rotations keep text, box and a single section, destroy closes the dialog, the Bundle keys and string resources are unchanged, and the export button shares `text/plain` and records its diagnostic event once per request. A diagnostics canary proves the "absent" assertions are not vacuous.
- #698: New `KeepADBDiagnosticsControllerContractTest` pins `KeepADBDiagnosticsController` as the single owner of the export and the dialog, the reset-app flow staying in the activity, and that no other main source reads diagnostics for sharing.
- #698: `KeepADBIssueReporterContractTest` and `KeepADBDiagnosticsTest` now read the controller for their wiring assertions, and the no-GitHub guards scan the activity and the controller, so the guards do not go blind by the code moving; the Bundle-key symbols in `SettingsActivityTest` moved with the code. No assertion was removed or weakened.
- #698: Each new assertion was checked against targeted production mutations in a disposable copy (45 mutations: diagnostics without opt-in, section kept after withdrawal, duplicate section, box set after the listener, lost draft or box state on rotation, dialog left open on destroy, Share/feedback behavior, export event/format, browser bypass, second owner or second diagnostics reader, Bundle key and resource changes). One survived at first (the listener's duplicate-section guard) and got its own test; all 45 are now caught.

## [1.9.8] - Unreleased

### Changed
- #697: Internal refactor, no behavior change: the Network card of `SettingsActivity` -- its views, the access point its action button was rendered for, the Wi-Fi status callback and the allowlist-permission, background-location, trust-confirmation and mesh dialogs -- now lives in the package-private `KeepADBNetworkCard`, following `KeepADBWebhookForm` and `KeepADBUsbProfileEditor`. `SettingsActivity` keeps the screen composition, the one-time intent consumption and the Android lifecycle and calls explicit `restore`/`start`/`refresh`/`stop`/`saveState`/`destroy`/`onRequestPermissionsResult` hooks. Preferences (including the Activity's `location_permission_requested` flag), Bundle keys, the request codes 3001/3002 and layout ids are unchanged, so users see no difference. The one theoretical difference: should several dialogs be restored at once after a rotation, the Network card's three are now re-shown together, before the reset-app, USB handover and language dialogs.

### Testing
- #697: New `SettingsNetworkCardLifecycleTest` pins the transitions that changed owner: stop removes only the card's own Wi-Fi callback and every restart registers exactly one, each of the three Wi-Fi callbacks (available, lost, capabilities changed) refreshes the card on its own, the action acts on the access point that was last rendered (neither a stale one nor the one the device roamed to), destroy closes the trust and background-location dialogs, a save before destroy keeps the trust binding and the restore ignores a roam, the mesh question is neither saved nor restored, a restored background rationale grants and requests nothing, rendering and restoring write no preference in 48 mode/grant/connection combinations, Wi-Fi-name matching stays off and the card reopens collapsed after a rotation, and the preference flag, Bundle keys and request codes stay unchanged.
- #697: `SettingsActivityTrustConfirmationTest` gained the restore cases (record gone, saved BSSID never recorded, dismissed dialog not saved); `SettingsBackgroundLocationDialogTest` gained approximate-only, interrupted and actual-permission-state cases and the check that no other request code enables the allowlist. New `KeepADBNetworkCardContractTest` pins `KeepADBNetworkCard` as the single owner of the card's state, dialogs and request codes and the main-looper handler of the Wi-Fi callback (the Robolectric shadow ignores the handler).
- #697: `KeepADBServiceManifestContractTest` now also scans `KeepADBNetworkCard.java` for a runtime `ACCESS_BACKGROUND_LOCATION` request (the `requestPermissions` calls moved there; the guard would otherwise have gone blind), the reflection call in `SettingsActivityTest` now opens the dialog through the card's button, and the request-code symbol moved with the code. No assertion was removed or weakened.
- #697: Each new assertion was checked against targeted production mutations in a disposable copy (35 mutations, all caught; one equivalent mutation, a same-value preference write, is unobservable by design).

## [1.9.7] - Unreleased

### Documentation
- #695: Consolidated setup, trusted-network, webhook, diagnostics, contributor and security guidance; moved detailed network measurements into a dated archive and marked external receiver claims as unverified.

## [1.9.6] - Unreleased

### Fixed
- #690: Debug builds mark the brand label with `(DBG)` in every locale, including the Quick Settings tile and the in-app title: `app_name`, `title_keepadb` and `tile_label` are now `translatable="false"` and defined only in `values/`, so the debug overlay is no longer shadowed by locale-specific copies. The release label stays `KeepADB`.
- #690: The same applies to notification titles, the widget permission text and the tile permission toast: their leading brand name is now a `%1$s` argument filled from `app_name`, so debug shows `(DBG) KeepADB:` there and release stays `KeepADB:`.

### Documentation
- #689: Keep-Alive click comment in `MainActivity` names the guard actually used since #680.

### Testing
- #693: Restored automatic full CI on pushes to `master` and pull requests. CI runs `bin/verify`, including both APK builds and their brand-label checks; standard GitHub-hosted runners are free for this public repository.
- #690: `KeepADBDebugBrandLabelTest` checks the `(DBG)` label in all 19 locales (debug variant); `bin/check-i18n` no longer needs allowlist entries for the three brand strings, and `KeepADBResourceContractTest` now requires those brand keys to exist in `values/` only.
- #690: Automatic debug/release label guard: `KeepADBVariantLabelContractTest` (the `(DBG)` marker may only come from `src/debug`) and `bin/check-variant-labels`, a new step 5/5 of `bin/verify` that inspects the built APKs (debug: `(DBG) KeepADB` in all locale buckets and the manifest; release: no `DBG` anywhere, plain `KeepADB`).

## [1.9.5] - Unreleased

### Fixed
- #680: Switching Keep-Alive on in the app enables wireless debugging immediately, even during an active automatic recovery backoff on a trusted network; untrusted networks still get the trust prompt.
- #686: The mesh access-point hint dialog shown after allowing an access point no longer leaks a window when Settings or the network list is destroyed or rotated.
- #685 (Privacy): The warning for foreign mDNS ADB services masks the address in logcat.

### Testing
- #687: Three unused imports removed from tests.
- #680, #685, #686: Regression tests for each of the fixes above.

## [1.9.4] - Unreleased

### Fixed
- #681 (Privacy): The logcat warning "Cached endpoint ... no longer reachable" masks the endpoint host (port stays visible; diagnostics event line unchanged).
- #682: The trusted-network location-permission rationale dialog in Settings survives rotation and no longer leaks a window (permission is only requested after the tap).

### Changed
- #683: Javadoc of `isEligibleWifiTransport` no longer refers to the removed `getAllNetworks()` logic; unused imports removed from three tests.

### Testing
- #681, #682: Regression tests for the masked stale-endpoint warning and the rotation-safe permission rationale dialog.

## [1.9.3] - Unreleased

### Fixed
- #670: An explicit Allow tap at the network trust prompt enables wireless debugging immediately, even during an active automatic recovery backoff (keep-alive, Wi-Fi and trust checks still apply).
- #671: Register: additional transports are only reported if the operation is still current after the primary POST.
- #674: (Privacy) logcat shows the WLAN endpoint and BSSID masked; diagnostics export and ring buffer are unchanged.
- #675: A SecurityException in applyNow rolls the last desired intent back; a locked handover tap no longer re-posts the USB notification after unplug.

### Testing
- #670, #671, #674, #675: Regression tests for each of the fixes above.

## [1.9.2] - Unreleased

### Changed
- VPN/Tailscale detection uses callback tracking in `KeepADBNetwork` instead of the deprecated `getAllNetworks()`; behavior is unchanged, and `inactiveEvent` is documented as a contract-v2 API reserve (#676).
- The proguard documentation list includes `NetworkListActivity`; `buildToolsVersion` is 35.0.0 (#677).

### Fixed
- Website and feedback links in Settings no longer crash on devices without a browser; a neutral toast is shown instead (#673).
- The reset-app, background-location, USB handover and language dialogs survive rotation; reset still needs the confirm tap (#672).
- The main Settings cards expose their expanded/collapsed state to TalkBack (#677).

### Testing
- Regression tests for the missing-browser link handling (#673), dialog rotation (#672) and VPN callback tracking (#676); test teardowns reset static seams (#677).

## [1.9.1] - Unreleased

### Testing
- #668: Correct the location-grant scope in service test comments and keep Wi-Fi connected in the scheduling regression test, so it detects removal of the trust check during cooldown. No application behavior changes.

## [1.9.0] - Unreleased

### Added
- Optional background-location setup with a second-step explanation and clear foreground/background access status, so network recovery can work after a background start (#616, #619, #644, #645).
- Separate management views for allowed, observed and recently prevented access points, with the current connection and its next action first in Network settings (#654, #655).

### Changed
- Connection details in notifications are opt-in; trust decisions move into the app when details are hidden (#592, #597, #598).
- Wi-Fi-name matching stays an advanced, off-by-default option. Allowing an access point afterwards grants only that allowance; the normal Keep-Alive path decides when to enable debugging (#654, #655).
- #650: Prepare version 1.9.0 / versionCode 172 for the next release. All unpublished development snapshots from 1.8.39 through 1.8.74 belong to this release candidate; their technical records and version codes below remain unchanged. The minor increment accounts for the new user-facing background-access flow (#644), without claiming publication.

### Fixed
- Network identity remains fail-closed when unreadable; Android 14+ background service starts fall back safely when the location service type is unavailable (#625, #628, #629, #630).
- Trust and enable actions require an unlocked device where specified; privacy mode hides network details in app confirmations and success messages (#578, #586, #588, #658).
- The observation switch stops recording, the open Network card follows Wi-Fi changes, and BSSID formatting is consistent without changing stored identities (#659, #661, #662).
- Network guidance is mode-neutral in all 19 languages (#660); earlier localization, UI, diagnostics and reliability fixes remain documented in the development snapshots below.

## [1.8.74] - Unreleased

### Fixed
- #662: When a Wi-Fi name is unreadable, trust notification actions retain the original BSSID fallback label for storage; uppercase conversion is applied only to displayed text. Independent review repair of the 1.8.73 candidate.

## [1.8.73] - Unreleased

### Fixed
- #658: The in-app trust confirmation and success toast mask the prompted network name and BSSID in privacy mode; the allow action keeps the raw network identity.
- #659: Disabling access-point observation also stops Settings from recording new observations; existing history is retained.
- #660: Background-access and unreadable-network guidance use mode-neutral explanations in all 19 languages.
- #661: The open Settings Network card refreshes on Wi-Fi availability, loss and capability changes and unregisters its callback when the activity stops.
- #662: BSSIDs display uppercase hex in network views, trust prompts, toasts and privacy masks; stored addresses and trust matching are unchanged.

## [1.8.72] - Unreleased

### Changed
- #654: The Network card in Settings is reordered top to bottom: the current connection first
  (network, allowed or not, the cause and the one fitting action), then the mode choice, the
  background-access facts, the access-point entries, the observation option and, last, the
  advanced Wi-Fi-name section. The active mode ("Automatic re-enable: ...") is readable in the
  closed card head and is read back from the stored settings. The former on/off switch for the
  restriction became a two-option choice ("In all Wi-Fi networks" / "Only allowed access points",
  or "Allowed access points and Wi-Fi names" while the name matching is on); the location permission
  and background-access steps behind it are unchanged, and tapping the already selected option
  never re-opens a dialog.
- #654: Connection, decision and permission are shown as separate facts. The status names the
  connection as allowed access point, allowed by Wi-Fi name, not allowed, not readable or no Wi-Fi,
  always in words with colour only as a reinforcement. The cause and action fit the situation:
  allow this access point, grant the location permission, open the location or Wi-Fi settings, or
  set up background access. In "all networks" mode the texts say that the allow lists do not count
  there and that nothing is paused: the status cause names only the active mode, and the hint next
  to the saved lists names the label the allowed option shows at that moment ("Only allowed access
  points", or "Allowed access points and Wi-Fi names" while the name matching is on), taken from the
  same resource as the option itself.
- #654: Background access and the current reading are two separate lines. The access status reads
  allowed, restricted or not required in the current mode (texts of
  `background_location_status_*` reworded; the setup button reads "Set up background access" while
  restricted); "Right now" states whether the network is readable this moment and explicitly does
  not claim that a background start could read it, while a missing grant does not claim a current
  failure.
- #654: Allowing an access point afterwards -- from the current-connection action, the allowed and
  observed lists, the recently-prevented history and the mesh offer -- now only writes the allowlist
  entry and clears the question it answers (`KeepADBReceiver#allowBssidOnly`). It no longer starts
  an enable action itself; the regular Keep-Alive path decides from the current connection, mode
  and settings (the service is only asked to look again). The allow action of the untrusted-network
  prompt notification and its in-app confirmation (#598) are unchanged and still attempt the
  connection at once.
- #654: The observation option ("Observe access points", former "Enable Wi-Fi & access point
  discovery") now controls only the observed-access-points list. Allowed and recently prevented
  access points, the state and the advanced section stay reachable with it off. The stored key is
  unchanged.
- #655: The Wi-Fi-name matching switch moved from the former Trusted Networks section into the
  advanced section "Allow by Wi-Fi name" at the very bottom of the Network card, together with its
  risk warning (unchanged: any access point broadcasting an allowed name is accepted), the current
  name action and the name list. The section is collapsed by default, but its closed header states
  the effect -- off, on, or saved without effect in the current mode -- and the number of names,
  never a name. The setting stays off by default, every stored value and name is kept as is, and the
  redesign never switches the matching or the mode by itself. No trust rule changed: a known
  identity is still required, then a listed BSSID or, only with the matching on, an exactly listed
  name. The effect line now says that only readable access points are accepted by name.
- #654: With the privacy mode on, network names and addresses are hidden on the whole card and in
  all list views, in descriptions and in toasts; a hint explains why. A hidden name reads "Name
  hidden #n" with one number per Wi-Fi name, counted separately in each list or view in the order
  the rows are shown: the same name always gets the same number (also on several access points of
  one mesh), different names never share one, and the current access point counts together with
  the list entries of its view. A single name outside a list stays "Name hidden". A hidden BSSID
  keeps its first and its last octet (`de:*:*:*:*:ad`), the four in between stay masked. The trust
  confirmation of the prompt notification (#598) keeps naming the network it asks about.

### Added
- #654: `NetworkListActivity` (not exported) with three management views opened from the card:
  allowed access points (current access point first, then every explicitly allowed one, with
  allow/remove actions and the "list does not count in all-networks mode" hint), recently prevented
  re-enabling (the automatic history, newest first, with reason and an allow action -- no block list,
  no manual entries) and observed access points. Long lists collapse behind "Show more" after 20
  rows.
- #654: `KeepADBNetworkCardState` (pure derivation of mode, name-matching effect, connection,
  cause, action and the two background facts), `KeepADBNetworkCardText`, `KeepADBNetworkDisplay`,
  `KeepADBNetworkActions` and `KeepADBAddressMask#maskBssid`. New strings in all 19 languages.

### Removed
- #654: The "show trusted access points only" filter, the inline access-point list, the "Security
  management" block and the "recently blocked" dialog (replaced by the views above), the Beta group
  texts and badge string of the former Wi-Fi & access points section, and the unused id
  `btn_wifi_aps_grant_location_permission`. 26 obsolete strings removed from all 19 languages.

### Fixed
- #655: At font scale 2.0 the Allow and Remove buttons of the Wi-Fi-name section had the label
  filling the button and touching both edges: the Material default button has no horizontal padding
  (Robolectric layout pass: 0, about 10dp vertical). Both now come from one helper that mirrors the
  row buttons of `NetworkListActivity` (16dp/8dp padding, 48dp minimum height, start edge below the
  name, 15sp condensed bold); in the same layout pass at font scale 2.0 the label keeps a 16dp inset
  on both sides and the buttons measure above the 48dp minimum. The 48dp minimum itself was already
  met and is unchanged.
- #654: The inactive-list hint and the status cause of the "all networks" mode quoted a truncated
  mode name ("Only allowed ...") that matched no visible label once the name matching renamed the
  second option. The hint is now a format string (`network_list_inactive_hint`, new argument) that
  names the visible label in the card, in the advanced section and in the allowed-access-points
  view; the cause no longer names an allowed mode. Both reworded in all 19 languages.

### Testing
- #654/#655: `KeepADBNetworkCardStateTest` and `KeepADBNetworkCardStateTrustAgreementTest` (the card
  shows "allowed" exactly when `KeepADBTrustedNetwork` trusts, over every identity, list and switch
  combination), `SettingsNetworkCardTest`, `NetworkListActivityTest`, `NetworkListActivityLocaleTest`,
  `KeepADBAllowOnlyTest` (with a control test proving the old path would have enabled in the same
  setup), `KeepADBNetworkDisplayTest` and `KeepADBNetworkCardTextTest`. The former
  `MainActivityAccessPointOverviewTest` and `MainActivityTrustedNetworkTest` were ported into these
  classes; their "allowing enables Wireless Debugging at once" assertions were inverted on purpose.
  Visual acceptance on a real rendering (dark theme, large font, small displays) is still pending;
  its first round (emulator, font scale 2.0) led to the fixes above, each with a regression test
  in `SettingsNetworkCardTest`, `NetworkListActivityTest` and `KeepADBResourceContractTest`
  (per-state label checks, an all-locale guard against truncated mode names, font-scale-2.0 button
  measurements). The later privacy-mode refinement (user decision of 2026-09-30: per-name
  numbering, first and last BSSID octet) is guarded in `KeepADBNetworkDisplayTest`,
  `KeepADBAddressMaskTest`, `NetworkListActivityTest` and `SettingsNetworkCardTest` from both
  sides: the same name gets one number and two names never share one, a name outside a list stays
  unnumbered, and a hidden address shows exactly the first and the last octet and no other.

## [1.8.71] - Unreleased

### Documentation
- #646: `docs/trusted-networks-measurement.md` gains "Nachtrag 6" with the end-to-end emulator
  matrix for API 30 to 36.1 on 1.8.70 (measured 2026-09-30): foreground control with a running
  Keep-Alive service, the two-step location grant driven through the real UI (rationale dialog,
  "Allow all the time" on the system page, three-state status line), reboot with and without the
  background grant, and the identity-unavailable notification and status texts. It closes the gaps
  listed in "Nachtrag 5". No app behavior changed.

### Fixed
- #646: The French background-location texts (`background_location_panel_body`,
  `background_location_status_granted`, `background_location_status_missing`) addressed the user
  informally while the rest of the French resources use the formal "vous". Unified to "vous".

## [1.8.70] - Unreleased

### Added
- #644: Settings now show a rationale dialog for the optional background location grant ("Allow
  all the time") in two situations, both only while the grant is missing: right after
  trusted-network mode has been switched on, and when the "Check background access" button is
  pressed. The dialog explains that the access is only used to recognize the trusted Wi-Fi and
  offers "Open settings", "Trust all Wi-Fi networks instead" and "Later". The trust-all action is
  omitted when all Wi-Fi networks are already trusted. With the grant present, the button still
  jumps straight to the app's system settings page. The grant itself is never requested through a
  runtime dialog. New string `background_location_dialog_later` in all 19 languages.

### Changed
- #645: The background access status line in Settings now shows three states in color as well as
  text: active (green), restricted (amber) and neutral. The new green keeps a contrast of at
  least 4.5:1 on the panel background (8.62:1).

## [1.8.69] - Unreleased

### Documentation
- #642: Javadocs in `KeepADBService` and `SettingsActivity` now mirror "Nachtrag 5" of
  `docs/trusted-networks-measurement.md` (foreground service type and location grant behavior).
  Comments only; no app behavior changed.

### Changed
- #643: The hints shown when the current network identity cannot be read now name "Allow all the
  time" as the lasting fix. Updated in all 19 languages; the tap target is unchanged.

## [1.8.68] - Unreleased

### Documentation
- #642: `docs/trusted-networks-measurement.md` gains "Nachtrag 5" with the emulator API matrix
  (API 30 to 36.1) measured on 2026-09-29. With the optional "Allow all the time" grant, a
  background-started keep-alive service reads the real Wi-Fi identity on every supported API, and
  on API 34+ keeps the `location` service type without triggering the #629 fallback. The note
  also lists the matrix's measurement gaps. No app behavior changed.

## [1.8.67] - Unreleased

### Documentation
- #640: README now links to KeepADB's official F-Droid catalog listing. GitHub Releases remain
  available as another download source. No app behavior changed.

## [1.8.66] - Unreleased

### Documentation
- #634: `fastlane/metadata/android/en-US/full_description.txt` described the background recovery
  pause (missing/approximate permission, location off, or a background-originated service start)
  without mentioning the #616 opt-in that covers the background-start case. Now names the optional
  "Allow all the time" location grant as the way to keep identity readable across a background
  start too, while keeping the no-location-determination/storage guarantee explicit. No code
  change.
- #635: the C2 binding-decision's point 2 ("no background-location grant needed") in
  `docs/trusted-networks-measurement.md` predates #616 and did not mark itself as describing the
  pre-#616 default-mode state. Added a note that #616 later introduced `ACCESS_BACKGROUND_LOCATION`
  as an optional opt-in for the background-start case found in #626/#629/#630, without changing
  the underlying default-mode decision. No code change.

## [1.8.65] - Unreleased

### Documentation
- #631: `KeepADBTrustedNetwork.isCurrentNetworkTrusted()`'s Javadoc said `MODE_ALLOWLIST` trust
  required identity known and a listed BSSID, omitting the #492 opt-in SSID match that `isTrusted()`
  (#625) already documented correctly. Now names both paths (BSSID match, or with SSID matching
  enabled, an exact SSID match), each gated on a known identity. No behavior change.
- #632: several comments and docs still claimed an unconditional background unmasking of Wi-Fi
  identity, or a `SecurityException`/service-death outcome for a background-originated FGS
  promotion with `ACCESS_FINE_LOCATION` granted, both superseded by the #629 fallback (retry with
  `connectedDevice` alone instead of ending the service) and the #630 finding (masking persists
  until a foreground-originated restart, worked around in practice by the #616 opt-in). Corrected
  `KeepADBService`'s class and `determineForegroundServiceType()` Javadoc, `SettingsActivity`'s
  opt-in switch Javadoc, `KeepADBNetworkTrustPrompt`'s class and method comments, `README.md`'s
  Trusted Networks section, `SECURITY.md`'s threat-model bullet, and
  `docs/trusted-networks-measurement.md`'s binding-decision point 4 to state the foreground-origin
  dependency and the actual #629 fallback behavior. No code/test behavior change.

## [1.8.64] - Unreleased

### Fixed
- #629: on API 34+, `KeepADBService.onStartCommand()` requesting FGS type `connectedDevice|
  location` from a background start (boot, `MY_PACKAGE_REPLACED`, or a background `sync()`) with
  `ACCESS_FINE_LOCATION` granted made `startForeground()` throw `SecurityException` every time --
  `failForegroundStart()` then tore the whole Keep-Alive service down with no retry. Measured
  (#626) to kill Keep-Alive after every reboot and every app update on Android 14+ once the user
  had granted location for the trusted-network allowlist. Bound decision (2026-09-28): on that
  exception, retry once with `connectedDevice` alone instead of stopping the service. The service
  now survives every background start on API 34/35; Wi-Fi identity resolution stays fail-closed/
  masked, as before, until a foreground-originated start (e.g. opening the app, #630/#628)
  promotes it with `location` again. Covered end to end by new Robolectric tests that exercise
  the real `onStartCommand()` retry control flow (the `SecurityException` catch, the fallback
  type computation, and the diagnostics) via a test-only `promoteToForeground()` seam, since no
  mocking framework is available and Robolectric's own shadow does not model this API 34
  restriction. Confirmed end to end in independent review on a freshly booted API 34 emulator
  (real `adb reboot` -> `BootReceiver` -> background `startForeground()`): the platform throws the
  same `SecurityException` as in Nachtrag 3, the service logs the `#629` retry and lands on
  `connectedDevice` alone, and `dumpsys activity services` shows the `ServiceRecord` alive and
  foregrounded afterwards instead of torn down. See `docs/trusted-networks-measurement.md`,
  Nachtrag 4.

### Documentation
- #630: investigated a fully automatic workaround for the API 33 background-`ServiceRecord`
  masking (`IDENTITY_UNAVAILABLE` until `MainActivity` is opened) before considering it a
  documented platform limit, per the 2026-09-28 decision on #630. A periodic self-trigger and a
  service-originated activity trampoline were both ruled out (the former never re-evaluates an
  existing `ServiceRecord`'s While-in-Use grant; the latter is blocked by Android 10+'s
  background-activity-start restrictions without user interaction). Measured instead, on the S20,
  that the already-shipped #616 opt-in (`ACCESS_BACKGROUND_LOCATION`) *does* lift the masking for
  a background-originated `ServiceRecord` end to end -- automatic Wireless-Debugging re-enable
  succeeded with zero app-foreground interaction -- even though the record's own
  `allowWhileInUsePermissionInFgs` flag stays `false`. A controlled revoke/grant A/B comparison on
  the same access point confirms the permission, not some other factor, causes the difference. No
  code change: #630 is resolved for users who complete the #616 setup card; for users who decline
  it, the masked-until-`MainActivity`-opens behavior (#628) remains the documented, deliberate
  tradeoff, since no clean automatic alternative exists. See `docs/trusted-networks-measurement.md`,
  Nachtrag 4, which also corrects the #616 changelog entry below from an untested assumption to a
  measured fact.

## [1.8.63] - Unreleased

### Added
- #616: Optional `ACCESS_BACKGROUND_LOCATION` ("Allow all the time") for trusted networks, so a
  Keep-Alive service started from the background can still read the Wi-Fi identity (#626/#630;
  originally an untested assumption, confirmed end to end by the #630 Nachtrag 4 S20 A/B
  measurement).
  The permission is now declared in the manifest but never requested through a runtime dialog.
  While trusted-network mode is on and the grant is missing, the main screen shows a dismissible
  setup card next to the other setup hints; "Set up now" opens KeepADB's system app-details page,
  where the user picks "Location > Allow all the time" himself. The card re-reads the grant on
  return, disappears once it is granted and reappears after a later revocation, even if it was
  dismissed before. Dismissing never changes the permission, the trusted-network mode or the
  allowlist. Settings → Network always shows the background-access status with a button to the
  same system page, independent of the card. New helper `KeepADBBackgroundLocation`.

### Changed
- #616: `KeepADBServiceManifestContractTest` now requires `ACCESS_BACKGROUND_LOCATION` to be
  declared and forbids runtime `requestPermissions` calls for it, reversing the former
  "never declared" contract from #606 per the reopened #616 decision. README and SECURITY.md
  describe the optional grant. Fail-closed behavior is unchanged: without the grant an
  unreadable or masked identity is never trusted.

## [1.8.62] - Unreleased

### Removed
- #625: Removed the in-process SSID trust continuity cache from `KeepADBTrustedNetwork`
  (`lastVerifiedTrustedSsid`, `verifiedTrustObserverActive`, `rememberVerifiedTrust()`,
  `forgetVerifiedTrust()`, `setVerifiedTrustObserverActive()`, `resetVerifiedTrustForTesting()`)
  and its invalidation/observer calls in `KeepADBService`'s Wi-Fi `NetworkCallback`. The cache
  (#270/#313/#353/#354/#355/#620) assumed Android masks only the BSSID in the background; AOSP
  masks SSID and BSSID together (audit #624), so it could only ever widen trust and carried a
  theoretical stale-read TOCTOU. Network generation (#310) and `availableWifiNetworks` are unchanged.

### Fixed
- #628: `KeepADBNetworkTrustPrompt#identityUnavailableFixIntent` now opens `MainActivity` instead
  of falling back to `SettingsActivity` when location permission is granted, location services
  are on, and the network identity is still unavailable. Measured for #626 (see
  `docs/trusted-networks-measurement.md`, "Nachtrag 3"): on API 33 that combination means the
  Keep-Alive service was started from the background (boot, a sticky restart, or a background
  `sync()`) and never received a While-in-Use location grant for its foreground-service record.
  `SettingsActivity` does not call `KeepADBService#sync` on resume and therefore cannot re-promote
  the service; `MainActivity#onResume()` does call it, promoting the service back to a foreground
  record and unmasking the identity. Updated `network_prompt_identity_unavailable_text`,
  `status_off_keep_alive_blocked_identity_unavailable`, and
  `settings_trusted_network_status_identity_unavailable` in all 19 languages to name this
  additional cause. No change to `isTrusted`/allowlist behavior; an unknown identity still fails
  closed. Out of scope: API 34+, where the same background-start combination throws
  `SecurityException` and stops the service outright instead of running masked -- tracked
  separately as #629.

### Security
- #625: `KeepADBTrustedNetwork.isTrusted()` is now a pure, stateless decision: a network is trusted
  only if its identity is known and its BSSID is listed or, with the SSID opt-in (#492), its SSID is
  listed exactly. A masked or unknown identity is always rejected, also directly after the same SSID
  was verified. The only behavior change is in the split-masking case that AOSP and the S20 FE never
  produce, and only toward stricter.

### Documentation
- #627: Corrected the "Android can mask network identifiers in the background" claim in
  `SECURITY.md`, `README.md`, and `fastlane/metadata/android/en-US/full_description.txt` to
  reflect the C2 measurement (#606, #626): identity stays readable in the background while the
  running Keep-Alive service was started with the app in the foreground (or the app has been opened
  since); the remaining masking cases are a missing/approximate location permission, location being
  off, or a service started from the background (boot, a process restart of such a service, or an
  app update) until the app is opened again (#630) -- which on Android 14+ can end the service
  outright (see #629).
- #627: Removed the stale "(Beta)" wording for the Network settings section from `README.md`
  and `fastlane/metadata/android/en-US/full_description.txt`; the settings UI itself already
  dropped Beta status in #618.
- #627: Marked conclusions 1-5 in `docs/trusted-networks-measurement.md` as superseded by the
  C2 decision (#606) and its follow-up measurement (#626), and corrected the "Nachtrag 2" table:
  the C2 rows, the C1 `wifi_reconnect`/`display_off` rows and the control `fg_act`/`bg_fg` rows
  were actually `untrusted` because the access point used in that run was not on the allowlist -- what was measured is `identity_known`,
  not a positive trust outcome. Clarified that the `bg_no_act` case's foreground service kept
  running throughout (the originally intended `bg_no_fgs` scenario could not be produced without
  root, since `am stopservice` does not stop an unexported FGS).
- #627: Corrected the `MODE_ALLOWLIST (default, #260)` Javadoc reference in
  `KeepADBTrustedNetwork.isCurrentNetworkTrusted` to reflect #492's default flip
  (`MODE_ALL_WIFI` is the default since #492; `MODE_ALLOWLIST` is the opt-in).
- #627: Documented `KeepADBNetworkIdentity#displaySsid()`'s `UNKNOWN_SSID` handling (#269) as a
  defensive measure for a split BSSID-known/SSID-unreadable state that no measurement has
  actually observed.
- #626: Added "Nachtrag 3" to `docs/trusted-networks-measurement.md` with the C2 measurement-gap
  results (boot, sticky restart, background `sync()`, runtime grant, API 34/35): identity
  readability depends on the origin of the service record, not on the requested FGS type; a
  background-originated record stays masked on API 33 (#630) and is terminated on API 34+ (#629).
  The throwaway measurement probe used for this run was not merged.

### Testing
- #625: Replaced the cache/observer tests with fail-closed and statelessness tests, a reflection
  guard against mutable static state in `KeepADBTrustedNetwork`, and a Robolectric test that drives
  the running service's callbacks; sensitivity shown by re-inserting an SSID cache (tests turn red).
- #627: Added `KeepADBServiceManifestContractTest`, a static contract test verifying
  `KeepADBService` declares `foregroundServiceType="connectedDevice|location"`,
  `FOREGROUND_SERVICE_LOCATION` is declared, and `ACCESS_BACKGROUND_LOCATION` is never declared.
- #628: Added a `KeepADBNetworkTrustPromptTest` case pinning that the identity-unavailable fix
  intent opens `MainActivity` when permission and location services are both fine.

## [1.8.61] - Unreleased

### Added
- #619: Added network onboarding banner on `MainActivity` for users with Keep-Alive enabled
  who have not yet restricted protection to trusted Wi-Fi networks (`all_wifi` mode).
  Includes direct setup action with `EXTRA_FOCUS_NETWORK` in `SettingsActivity` and dismiss persistence.

### Changed
- #620: Updated Javadoc and docstrings across `KeepADBTrustedNetwork`, `KeepADBNetworkIdentity`,
  `KeepADBNetworkTrustPrompt`, and `KeepADBService` to accurately reflect while-in-use FGS location
  privileges under Android 12+ (C2, #606); documented in-memory BSSID masking fallback as a defensive safeguard.

## [1.8.60] - Unreleased

### Changed
- #618: Consolidated network settings in `SettingsActivity`: flattened nested collapsible
  cards into visually structured direct sections under a single "Network" card, removed
  experimental BETA badges, and updated the trade-off warning across all 19 languages to reflect
  reliable background BSSID detection via `FOREGROUND_SERVICE_LOCATION`.
- #613: Updated developer comment for `NO_PROFILE_CONTENT_REQUEST_CODE` in
  `KeepADBUsbNotification.java` to list request code 14 (`REQUEST_CODE_IDENTITY_UNAVAILABLE`).

## [1.8.59] - Unreleased

### Added
- #606: Declared `FOREGROUND_SERVICE_LOCATION` permission in `AndroidManifest.xml` and configured
  `KeepADBService` with `android:foregroundServiceType="connectedDevice|location"`. Under Android
  platform rules, this classifies the running Keep-Alive foreground service as while-in-use for
  location, unmasking Wi-Fi SSID and BSSID during background keep-alive without requiring invasive
  background location grants (`ACCESS_BACKGROUND_LOCATION`).
- #606: Implemented dynamic foreground service type selection in `KeepADBService#onStartCommand`.
  `ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION` is included when `ACCESS_FINE_LOCATION` is granted,
  and omitted dynamically when running in default `all_wifi` mode without location permissions,
  preventing `SecurityException`s on Android 14+ (API 34+).
- #606: Added unit tests in `KeepADBServiceLifecycleRobolectricTest` verifying
  `determineForegroundServiceType` and dynamic `onStartCommand` service type binding for both granted
  and denied location states.
- #606: Updated `docs/trusted-networks-measurement.md` with the full C1, C2, and control measurement
  matrix from the Samsung Galaxy S20 FE, and documented the privacy rationale in `README.md`.

## [1.8.58] - Unreleased

### Fixed
- #604 (follow-up from #598): the details-off in-app trust confirmation dialog
  (`SettingsActivity`, `ACTION_CONFIRM_IN_APP`) now survives a configuration change (rotation).
  Previously the dialog's only state was the one-shot intent extra `KeepADBNetworkTrustPrompt
  .EXTRA_BSSID`, consumed by `onResume()`; a rotation recreated the activity with that extra
  already gone, so the dialog simply vanished and the user had to find the access point again
  under "Recently blocked". The BSSID the dialog is currently bound to is now also carried in
  `onSaveInstanceState`/`onCreate(savedInstanceState)` (new `STATE_TRUST_CONFIRMATION_BSSID`) and,
  after a recreate, re-resolved through the same `KeepADBNetworkTrustPrompt#pendingConfirmation`
  lookup against `KeepADBBlockedNetworkHistory` that a fresh notification tap uses -- the #598
  binding invariant is unchanged: no BSSID from the intent or the current connection is read on
  restore, and the click still confirms exactly the BSSID captured when the dialog first opened.
  The accepted #598 restriction (a real process death can still reopen the dialog, correctly
  naming the network) is unaffected and remains out of scope here.
- #603: `KeepADBUsbNotification`'s no-profile content intent and two `KeepADBNetworkTrustPrompt`
  content intents (`showIdentityUnavailable`, and the details-on branch of `show`) each opened
  `SettingsActivity` with an extras-free `PendingIntent.getActivity(context, 0, ...)`.
  `PendingIntent#filterEquals` ignores extras, so all three -- request code 0, same component,
  same action-less intent -- shared one `PendingIntent` identity; harmless today since none of
  them relies on extras, but a future extra added to any one of them would have had
  `FLAG_UPDATE_CURRENT` silently overwrite another's pending tap target. Gave each its own request
  code (`KeepADBUsbNotification.NO_PROFILE_CONTENT_REQUEST_CODE = 2`;
  `KeepADBNetworkTrustPrompt.REQUEST_CODE_DETAILS_ON_CONTENT = 13` and
  `REQUEST_CODE_IDENTITY_UNAVAILABLE = 14`, alongside the existing 10/11/12), none colliding with
  each other or with the existing `HANDOVER_ACTION_REQUEST_CODE = 1` and
  `REQUEST_CODE_CONFIRM_IN_APP = 12`. No behavior change. New
  `KeepADBUsbNotificationTest#noProfileContentIntentUsesARequestCodeDistinctFromNetworkTrustPromptOnes`
  reads the request code back via Robolectric's `ShadowPendingIntent#getRequestCode()` and asserts
  it avoids every `KeepADBNetworkTrustPrompt` request code.

## [1.8.57] - Unreleased

### Testing
- #601 (follow-up from #596): replaced `KeepADBAsyncSurfaceRefreshContractTest`'s two remaining
  static source-content contracts with real Robolectric behavior tests. New
  `MainActivityEndpointListenerGenerationTest#activityDropsQueuedEndpointCallbacksAfterPauseAndRecreation`
  drives a real `MainActivity` through `ActivityController` pause/resume/recreate and asserts that
  a callback delivered through a superseded endpoint-listener generation never moves the rendered
  `R.id.endpoint` text, while a current-generation callback does -- exercising the exact
  `endpointListenerGeneration`/`endpointSurfaceActive` guard `isEndpointSurfaceActive()` enforces,
  via reflective access to `KeepADBEndpointCoordinator`'s private `endpointListener` field rather
  than a new production seam (same pattern `KeepADBEndpointCoordinatorTest`'s `setStatic` already
  uses). New `KeepADBWidgetMainThreadRefreshTest#widgetStateRefreshRunsOnMainThreadWithoutStartingDiscovery`
  drives `KeepADBWidget.refreshAllState(Context)` from a genuine background `Thread` against a
  real `ShadowAppWidgetManager`-backed widget and asserts both that the rendered `RemoteViews`
  text only changes once the (Robolectric-paused) main looper runs the posted update, and that no
  discovery attempt is ever started (`KeepADBEndpointCoordinator#hasActiveDiscoveryAttemptForTesting()`).
  Both new tests were mutation-tested in an isolated worktree against representative production
  mutations (the generation guard forced to always-active and always-discard; the widget's
  main-thread post skipped) to confirm each goes red for the right reason. The class's
  remaining five static tests and their javadoc explanation are unchanged; the class went from
  seven tests to five.

## [1.8.56] - Unreleased

### Documentation
- Unified the wording for Android's ADB-over-Wi-Fi feature across all 19 UI languages plus
  README.md, SECURITY.md, and the Fastlane store texts: the product term is now consistently
  **"Wifi-ADB"** everywhere, replacing the previous mix of "WLAN-ADB", "WiFi-ADB", and
  "Wi-Fi-ADB" (#599, user-decided glossary). About 116 mixed-spelling occurrences from the
  original audit collapse onto one canonical spelling: 94 in `values*/strings.xml` (19 locales,
  5 strings each except `de`, which phrases one of the five without naming the term), 11 in
  README.md, 1 in SECURITY.md, and 2 in `fastlane/metadata/android/en-US/full_description.txt`.
  The existing `KeepADBUsbActionLabelBudgetTest` #593 8-character USB handover slot stays
  satisfied ("Wifi-ADB" is 8 Latin characters, same as "WLAN-ADB" before it).
- Left two things deliberately untouched: the term for the Wi-Fi network itself (unrelated to
  the ADB feature name) already follows each language's own convention -- German "WLAN", English
  "Wi-Fi", and the equivalent system term elsewhere -- and technical values (the `wlan-adb`
  register/webhook protocol method, Java identifiers, log tokens) that must not change. Dutch
  (`values-nl`) was the one language actually mixing "Wi-Fi-netwerk"/"Wi-Fi-verbinding" with the
  already-dominant lowercase "wifi-netwerk"/"wifi-verbinding" spelling; normalized 10 occurrences
  to the lowercase compound form used elsewhere in the same file and matching the Taalunie
  wordlist ("wifinetwerk"). Historical `CHANGELOG.md` sections and the numbered
  `fastlane/metadata/android/en-US/changelogs/*.txt` files that already shipped keep their
  original "WLAN-ADB" wording, per the user decision not to rewrite published release notes.
- `bin/check-i18n`'s `usb_notification_enable_wlan_handover` ALLOWLIST entry (#593) updated to
  describe the renamed "Wifi-ADB" term instead of "WLAN-ADB"; the exemption itself is unchanged
  (the label is still identical across all 19 locales by design).

## [1.8.55] - Unreleased

### Security
- Persistent main notification's port/IP endpoint moved behind the existing
  `notification_details_enabled` opt-in (#597, user decision option 2 on the #592 follow-up):
  with the setting off (the default), the main notification -- previously always showing
  `Port <port> @ <ip>` -- now shows only the status title with a neutral content text (new string
  `notification_text_active_hidden`, "Tap to see connection details in the app.", translated in
  all 18 locales) that opens the app on tap. With the setting on, the notification text is unchanged
  from before: `Port <port> @ <ip>` with the port in bold and `maskHostForDisplay`'s privacy-mode
  masking applied. The disable action, ongoing/no-when flags, and content intent are unaffected
  either way -- only `KeepADBNotification#buildNotification`'s content text changed (the title
  stays the status); the "searching"/"disabled, waiting"/permission-missing placeholders already carried no
  endpoint and stay as they were.
- `publicVersion` added to the main notification, reusing the same neutral
  `notification_text_active_hidden` text regardless of the details setting -- consistent with the
  #589/#592 USB and trust-prompt notifications: with details on, the private card shows the
  endpoint while `publicVersion` still does not, so a redacting lock screen configuration cannot
  leak it even after the opt-in. No content intent or actions on `publicVersion` (same rule as the
  other two notifications).
- `SettingsActivity`'s `notificationDetailsToggle` click listener now also calls
  `KeepADBEndpointCoordinator.refresh(this)` (alongside the existing `KeepADBUsbReceiver.refresh`
  call from #592) so a currently visible main notification re-renders immediately when the setting
  is flipped, without needing a service restart.

### Documentation
- README's "Persistent Notification" feature bullet and "Connection Details in Notifications"
  privacy section, and SECURITY.md's connection-details paragraph, updated to describe the main
  notification's port/IP as opt-in rather than always shown; `settings_notification_details_subtext`
  extended (all 18 locales) to name the persistent status notification alongside the USB profile
  and new-Wi-Fi-network details it already covered.
- Existing installs upgrading to this version see the neutral status text in the main
  notification, not the port and IP address, until they turn on Settings → Notification →
  "Show connection details in notifications" themselves; no migration reads or writes the
  preference, it simply defaults to off as it already did for the USB and trust-prompt
  notifications since #592.

### Testing
- `KeepADBNotificationRobolectricTest`: `notificationHidesPortAndIpByDefault` (fresh prefs, details
  off -- title unchanged, content text is the neutral fallback, neither port nor IP appear
  anywhere on the notification or its `publicVersion`), `notificationShowsPortAndIpWhenDetailsEnabled`
  (details on reproduces the previous `Port <port> @ <ip>` text exactly), and
  `publicVersionNeverMentionsPortOrIpRegardlessOfDetailsSetting` (the counter-proof: `publicVersion`
  stays neutral in both modes while the private card of the same "details on" notification does
  carry the endpoint, so a fix that fed `publicVersion` from the same content would fail here).
- `SettingsActivityTest#notificationDetailsToggleAlsoRerendersTheVisibleMainNotification`: seeds a
  cached endpoint, confirms the default-off notification hides it, toggling on re-renders the
  already-posted notification with the endpoint without a service restart, and toggling back off
  re-hides it -- same shape as the existing USB-card test from #592.
- Each new assertion was checked against a targeted production mutation (dropping the
  `isNotificationDetailsEnabled` check so the endpoint always shows; feeding `publicVersion` from
  the same content as the private card instead of the neutral fallback; dropping the new
  `KeepADBEndpointCoordinator.refresh` call from the toggle listener) and confirmed to go red
  under it before being reverted, uncommitted (#597).

## [1.8.54] - Unreleased

### Security
- Trust decision moved into the app while connection details are off (#598, user decision
  option 2 on the #592 follow-up): with `notification_details_enabled` off (the default), the
  untrusted-network prompt no longer carries a "Yes, allow" action -- the user could not see which
  network it would trust. Its text (and `publicVersion`) now reads "New Wi-Fi network detected —
  tap to confirm it in the app" (new string `network_prompt_confirm_in_app_text`, translated in
  all 18 locales); "No, block" stays. The tap opens `SettingsActivity` with a confirmation dialog
  naming the network and its BSSID, with allow/block. With details on, the prompt is unchanged
  (named network, allow action with the #578 unlock requirement, plain Settings content intent).
- Binding: the dialog binds to the access point the prompt was raised for, as recorded by the app
  in `KeepADBBlockedNetworkHistory` -- the content intent carries only the BSSID as a selector,
  and `KeepADBNetworkTrustPrompt#pendingConfirmation` resolves it against that record (label
  included). It is never bound to the current connection and never re-read at click time, so a
  roam between notification and tap, or between dialog and click, cannot make it trust a
  different BSSID; whether Wireless Debugging is then switched on stays
  `KeepADBService#isAutoEnableStillPermitted`'s decision. A BSSID without a pending record
  (already trusted, evicted, placeholder, never seen) opens no confirmation, only the
  recently-blocked list. `SettingsActivity` stays non-exported and the PendingIntent immutable.
- Allow goes through `KeepADBReceiver#handleTrustNetworkAction` -- the notification action's own
  path with its locked-device check and placeholder-BSSID rejection, ending in
  `trustBssidAndAttemptConnect`/`KeepADBTrustedNetwork#addBssid` -- and block through
  `handleDismissNetworkPromptAction`; no second way into the allowlist.

### Fixed
- The confirmation content intent uses its own action and request code: the USB notification also
  posts a `SettingsActivity` PendingIntent with request code 0 and `FLAG_UPDATE_CURRENT`, and
  PendingIntent matching ignores extras, so sharing that identity would let either notification
  overwrite the other's extras (#598).

### Testing
- New `SettingsActivityTrustConfirmationTest` drives the dialog with the intent saved in the real
  posted notification: allow trusts exactly the named BSSID, block trusts nothing, a roam before
  the tap or while the dialog is open still trusts only the prompted BSSID, an unrecorded or
  placeholder BSSID and a forged label extra cannot introduce a network or name, a BSSID extra
  without the confirm action opens nothing, the intent is consumed, and a click while the device
  reports locked trusts nothing. `KeepADBNetworkTrustPromptTest` pins both modes (no allow action
  and neutral text/publicVersion with details off; allow action and plain content intent with
  details on) and `pendingConfirmation`. Each new assertion was checked against a targeted
  production mutation (allow action in both modes, trusting the current BSSID at click time,
  resolving without the recorded entry, content intent without its action, SettingsActivity
  accepting the extra without the action) and goes red under it (#598).

## [1.8.53] - Unreleased

### Changed
- Internal refactor, no behavior change (codequality review CQ-02, #595): `SettingsActivity` used
  to hold the USB profile dialog family (switch/edit/delete) and the register-webhook form
  (input, toggle, save/clear, normalization) directly in its own `onCreate`/`onResume`/
  `onSaveInstanceState`/`onDestroy`. Extracted into two Activity-bound classes:
  `KeepADBUsbProfileEditor` owns the profile dialogs' state, Bundle round-trip and dismiss-time
  cleanup, and `KeepADBWebhookForm` owns the webhook views, its draft/Bundle round-trip and its
  three explicit actions. `SettingsActivity` stays the lifecycle owner, calling explicit
  `restore`/`saveState`/`destroy` (profile editor) and `restoreDraft`/`ensureDraftInitialized`/
  `saveState`/`refreshVisual` (webhook form) hooks at the matching lifecycle points. The webhook
  URL trim-and-sanitize step, previously duplicated between the enable and save actions, now
  lives once in `KeepADBWebhookForm#readAndNormalizeInput`. `SettingsActivity#resolveWebhookDraft`
  was left in place -- already a good, narrow, independently tested boundary. No layout, ID,
  notification-intent, or `notification_details_enabled` (#592) change.

### Testing
- New `KeepADBUsbProfileEditorTest` and `KeepADBWebhookFormTest` cover the new boundary's own
  draft/Bundle contract directly on a bare `Activity`, independent of `SettingsActivity`'s own
  lifecycle wiring (already covered end-to-end by the existing `SettingsActivityTest` recreation
  tests, left unchanged). `KeepADBNetworkSecurityContractTest`'s source-content check for the
  webhook cleartext warning now reads `KeepADBWebhookForm.java` instead of `SettingsActivity.java`,
  keeping the same invariant. Every new assertion was mutation-tested against a representative
  production mutation (draft not written to the Bundle; restore falling back to the saved URL
  instead of the draft) in an isolated worktree to confirm it actually goes red. (#595)
- Review repair (#595): the Bundle keys of the profile edit draft and the webhook draft moved
  from `SettingsActivity` into `KeepADBUsbProfileEditor`/`KeepADBWebhookForm` (key strings
  unchanged), so a new profile field no longer touches `SettingsActivity`. New tests pin the
  webhook form's different empty-input rules (empty save clears the URL while disabled, is
  rejected while enabled; enabling with an empty URL snaps the toggle back) and the USB
  notification's profile-action extra (SWITCH/CREATE open the matching dialog once, the extra is
  consumed); each goes red under its targeted mutation.

## [1.8.52] - Unreleased

### Changed
- Internal refactor, no behavior change (codequality review CQ-01, #594): endpoint state and its
  lifecycle moved out of `KeepADBNotification` into the new `KeepADBEndpointCoordinator`, which
  alone owns the cached WLAN-ADB endpoint (host/port/verification time), the discovery owner
  (global vs. short-lived Tile), discovery generation and verification token, the verification
  worker, the bounded retry and cancellation/stop, all under one monitor. `KeepADBNotification`
  only renders and owns no endpoint state; `KeepADBEndpoint` stays the low-level discovery.
  Tile, widget, `KeepADB.getState()`, transport overview, diagnostics and the foreground-service
  notification now read one immutable endpoint snapshot instead of separate host/port/time
  getters, so no surface can combine values of two different endpoints. The moved logic keeps
  its guards, order and lock scope unchanged.

### Testing
- New `KeepADBEndpointCoordinatorTest` covers snapshot consistency, stale verification workers,
  Tile owner cancellation versus the global owner and listener/snapshot agreement; each guard was
  mutation-tested in an isolated worktree. Source-content contracts that pinned the moved logic
  now read the coordinator source with unchanged invariants. (#594)

## [1.8.51] - Unreleased

### Testing
- Codequality review finding CQ-03 (#596): four source-content contract test suites grepped
  method bodies for snippet presence/order/occurrence counts instead of observing runtime
  behavior, so a semantically equivalent refactor could turn them red while a coincidental text
  match could turn them green without the guard actually working. Replaced with real behavior
  tests wherever a practical equivalent exists, keeping intentionally documented static checks
  only where no behavioral equivalent is reachable at this project's test layer (each explained
  in its class javadoc): `KeepADBWifiGatedDiscoveryBehaviorTest` gained three retry-chain tests
  and `KeepADBEndpointRecoveryPulseBehaviorTest` two entry-gate tests for the #296 Wi-Fi gate;
  `SettingsActivityTest` gained a real empty-draft activity-recreation test and strengthened the
  existing partial-draft one; new `KeepADBEndpointNetworkDelegationBehaviorTest` proves
  `KeepADBEndpoint`'s address queries actually delegate to a live `KeepADBNetwork` tracker;
  `KeepADBMultiStateContractTest` gained a Wi-Fi-priority test and `MainActivityWebhookStatusTest`
  gained three webhook-report-text tests for `KeepADBAsyncSurfaceRefreshContractTest`'s removed
  assertions. Every new/changed assertion was mutation-tested against a representative production
  mutation in an isolated worktree to confirm it actually goes red. (#596)
- Review repair (#596): `KeepADBWifiProbe`'s javadoc no longer claims that contract tests pin
  every `isWifiConnected` call site's source text.

## [1.8.50] - Unreleased

### Changed
- Shortened the three USB-ADB notification action labels ("Switch profile", "New profile",
  "Enable WLAN-ADB") plus "Create host profile" across all 19 supported locales so they no longer
  clip when three actions sit side by side on a 1080px device (e.g. the s20, One UI 5, which
  gives each action an equally wide slot of about 8 Latin characters). The WLAN-ADB handover
  action now comes first and is labeled just "WLAN-ADB" in every language (allowlisted in
  `bin/check-i18n`), followed by "Switch" and "New" (DE "WLAN-ADB | Wechseln | Neu"); every
  label fits one slot (at most 8 columns, CJK/Hangul counted double), pinned by
  `KeepADBUsbActionLabelBudgetTest`. Fixed
  `settings_usb_profile_notification_subtext`, which since #592 no longer matched behavior: it
  now says that this toggle shows host profile status and actions, while the profile name and
  endpoint details (IP, host) additionally need the separate "Show connection details in
  notifications" opt-in (#593).
- The "Switch host profile" dialog now shows each profile's name and endpoint details (IP · host
  · tailnet) as two separate lines instead of one long radio label, and moved the Edit/Delete
  buttons to their own row below the text instead of sharing the radio button's row. A profile
  with a long IP/hostname/tailnet combination used to force that row into a character-by-character
  wrap; the accessibility content description on the radio button still carries the full summary
  for screen readers (#593).

## [1.8.49] - Unreleased

### Security
- Connection details are no longer written into notifications by default. On a device that
  allows sensitive notification content on the lock screen (as the s20 does), Android ignores a
  notification's `publicVersion` and shows the private copy, so the USB-ADB notification revealed
  the host profile name, IP and hostname, and the new-network prompt the network name and BSSID,
  without unlocking. New setting Settings → Notification → "Show connection details in
  notifications", **off by default**: while off, the USB notification shows "Host profile
  selected — details in the app" and the network prompt its neutral lock-screen text; the details
  remain visible in the app. Turning it on restores the previous detailed text; the settings text
  warns that the details may then also appear on the lock screen. Toggling it re-renders a visible
  USB notification immediately; an already posted network prompt keeps its text until it is shown
  again. Actions, their unlock gates (#578/#586/#588) and the `publicVersion` are unchanged. Note
  for existing users: after updating, the USB notification no longer shows the profile summary
  until the setting is turned on (#592).

### Documentation
- `SECURITY.md` and the README's "Privacy & Security" section now describe the actual lock-screen
  behavior: `publicVersion` only applies while Android hides sensitive content (#592).

## [1.8.48] - Unreleased

### Security
- The USB-ADB notification's `contentText` can name the selected host profile plus its IP/hostname
  summary; on a lock screen configured to show private notification content (as the s20 tested
  against #578/#586/#588 was), that was readable without unlocking. `KeepADBUsbNotification#build`
  now sets a `publicVersion` -- title and text both reuse the already-neutral
  `usb_notification_title` string, the same fallback the private notification itself already uses
  when no profile applies, so no new translatable strings are needed -- on the single shared
  `Notification.Builder` before either contentText branch runs, so every state (with or without a
  profile notification, with or without the handover action, and the handover error text) carries
  it. The publicVersion has no actions and no content intent: a locked screen must not be able to
  trigger anything from it. The private notification is unchanged and still shows the profile
  summary once unlocked (#589, follow-up to #578/#586/#588).

## [1.8.47] - Unreleased

This candidate bundles two independently developed lock-screen authentication gates integrated
together: #586 (Quick Settings tile) and #588 (USB handover notification).

### Security
- The Quick Settings tile no longer switches Wireless Debugging **on** from the lock screen
  without authentication. Tiles stay reachable while the device is locked, and Android leaves the
  lock check to the tile itself; an already paired host could connect once Wireless Debugging was
  on. When `KeyguardManager#isDeviceLocked()` reports a secured device as locked -- the same
  criterion as the trust-action gate from #578 -- an enable tap now goes through
  `TileService#unlockAndRun`, so Android asks for the credential first. After a successful unlock
  the tile re-reads the current state and only enables if Wireless Debugging is still off, so a
  stale tap never turns into a disable or a second toggle. Switching Wireless Debugging **off**
  from the tile stays immediate on the lock screen (explicit user decision): it only reduces
  exposure. Devices without a secure lock and unlocked devices behave as before (#586).
- The USB notification's "Enable WLAN-ADB" action (USB-to-WLAN handover, MANUAL mode) no longer
  switches Wireless Debugging **on** from the lock screen without authentication; an already
  paired host could connect afterwards. The action now asks the platform to reauthenticate before
  it fires (API 31+), and `KeepADBUsbReceiver` refuses it while
  `KeyguardManager#isDeviceLocked()` reports a secured device as locked, on
  every supported Android version including API 30 -- the same criterion as the trust-action gate
  from #578. A refused tap is logged as a diagnostics event, is not reported as a permission
  error, and re-posts the notification so the action can be tapped again after unlocking. The
  AUTOMATIC handover (no tap, trusted network only) is unchanged. The receiver was already
  non-exported, so other apps could not send this action (#588).

## [1.8.46] - Unreleased

This candidate bundles two independently developed fixes integrated together on branch
`integration/e4-582-578`: #582 (single-read-API refactor for `isEnabled`) and #578 (trust-action
authentication gate).

### Fixed
- An OEM read restriction on `adb_wifi_enabled` (`SecurityException`, see #580) could still crash
  or misbehave at several call sites #580 deliberately left unguarded: the foreground service's
  `shouldRun`/`sync`/`recheckAndEnable` and its ContentObserver callback, the recovery pulse, USB
  handover, the quick settings tile, the endpoint notification, `MainActivity`, and the debug-only
  diagnostics snapshot -- most seriously, the cleanup path in a failed toggle write
  (`KeepADB.applyNow`'s `SecurityException` catch) could itself crash by calling
  `KeepADBService.sync()`, which read the same restricted setting unguarded. `KeepADB.isEnabledOrNull`
  (introduced in #580) is now the single sanctioned way to read this setting anywhere in the app;
  every call site has its own documented, context-appropriate fallback for an unconfirmed value --
  a display surface treats it as "off", an automatic path never turns it into a write, and a
  post-write readback treats it as "not confirmed" rather than a failure (#582).

### Security
- The untrusted-network prompt's "Yes, allow" action now requires the platform to reauthenticate
  the user before it fires (`Notification.Action.Builder#setAuthenticationRequired`, API 31+),
  since tapping it can re-enable Wireless Debugging. As defense in depth on every API level --
  this flag is enforced by the platform's own lock screen, not by this app, and does not exist
  below API 31 -- `KeepADBReceiver` now also refuses to trust a network if `ACTION_TRUST_NETWORK`
  still reaches it while `KeyguardManager#isDeviceLocked()` reports the device locked, and instead
  re-posts the same prompt so the decision remains available once the user unlocks. The "No,
  block" action is unchanged: declining never trusts anything, so gating it would only make an
  unwanted prompt harder to dismiss while locked. The prompt notification also now carries a
  `publicVersion` without the network's label or BSSID, so a device configured to show private
  notification content on the lock screen no longer shows which access point is asking to be
  trusted there (#578).

## [1.8.45] - Unreleased

This candidate bundles three independently developed fixes integrated together on branch
`integration/e3-576-581-579`: #576 (register bookkeeping), #581 (Tailscale `tun0` detection),
and #579 (webhook draft recreation test coverage).

### Fixed
- `KeepADBRegisterClient` bookkeeping around a URL migration's old-URL DELETE could leave
  `lastRegisteredUrl` pointing at a resource that had already been confirmed deleted: a migration
  whose old-URL DELETE succeeded but was then superseded by a second, overtaking migration never
  recorded that success (the write only happened on the non-superseded success path), so the next
  transaction saw the already-deleted URL as "still registered" and re-issued the exact same
  DELETE against it. A confirmed deletion is now booked immediately and unconditionally (guarded
  by re-checking the currently registered URL right before writing, so a different, already-newer
  registration is never cleared by a stale confirmation) (#576, NET-01).
- The in-memory `markUnavailableAsync` retry gate added for #562 read the wall clock
  (`System.currentTimeMillis()`); a backward wall-clock jump (NTP correction, manual time change)
  could stall it far longer than the real elapsed time justified. It now uses
  `SystemClock.elapsedRealtime()`, matching the existing `KeepADBEndpoint` cooldown rationale
  (#309). The persisted #317 pending-cleanup queue deliberately keeps the wall clock, since
  `elapsedRealtime()` resets on every reboot and would make a stored 24h expiry or backoff
  unreachable after one (#576, NET-02).
- A single WLAN-ADB disconnect could fire two (observed 13-14ms apart on-device) or three
  DELETEs to the register endpoint: the toggle path, the lifecycle observer, and `service_sync`
  all react to the same disconnect and each called `markUnavailableAsync` independently. Repeated
  calls now coalesce into the single DELETE already queued or running for the same registered
  state; a later call is not swallowed once a newer registration or disconnect has actually
  superseded the outstanding one, so a genuinely new disconnect after a fresh registration still
  gets its own DELETE (#576, part C).
- Tailscale status detection (#537) only ever matched an interface literally named
  `tailscale0`, the Linux/desktop client's interface name. On Android, the Tailscale app runs as
  a `VpnService` whose TUN device is named `tun0` (or `tun1`, ...), so the status always reported
  "not active" there even while Tailscale was verifiably active and reachable -- contradicting the
  independently derived Tailscale/VPN transport row that did find the tunnel. Detection now
  requires a tunnel-named interface (`tun*` or `tailscale*`, so a carrier's own CGNAT deployment
  on e.g. `rmnet_data0` can never match) that also carries a Tailscale-shaped address (its CGNAT
  IPv4 range `100.64.0.0/10`, or its ULA IPv6 prefix `fd7a:115c:a1e0::/48`). `tailscale0` keeps
  working unchanged. Still purely local, read-only display logic (#537/#548): KeepADB never
  starts, binds, or configures Tailscale. (#581)

### Testing
- `KeepADBTailscaleStatusTest` previously drove `detect()` through a seam that replaced the whole
  interface check (name filter included), so it never actually exercised the real name-and-address
  decision logic that shipped the #581 bug. The decision logic is now a pure function,
  `KeepADBTailscaleStatus.looksLikeTailscale`/`isTailscaleActive`, over a plain interface
  description (name, up, addresses); the test seam now only supplies interface snapshots, and new
  tests drive the decision function directly with a realistic `tun0` (with CGNAT and ULA
  addresses), a foreign VPN on `tun0` without a Tailscale-shaped address, and a carrier CGNAT
  interface (`rmnet_data0`) -- confirming neither is misreported as Tailscale. (#581)
- Added a real activity-recreation test for the unsaved register-webhook URL draft in Settings
  (`SettingsActivityTest.unsavedWebhookDraftSurvivesActivityRecreation`, #579 / review finding
  UI-02): it types an unsaved URL, recreates the activity via `saveInstanceState` and
  `setup(bundle)`, and fails if the draft is replaced by the saved preference. The second #579
  point (SEC-05, case-sensitive cleartext warning) turned out to be a false positive: the warning
  has normalized the scheme since #319 and `HTTP://` is already covered by an existing test; its
  sensitivity was re-confirmed by mutation. No app behavior change.

## [1.8.44] - Unreleased

This candidate bundles two independently developed fixes integrated together on branch
`integration/e2-573-574`: #573 (data extraction rules) and #574 (BSSID/SSID redaction).

### Security
- `android:allowBackup="false"` alone does not reliably disable Android 12+ device-to-device
  (D2D) transfer: per the Android 12 (API 31) behavior changes, some OEMs honor it for cloud
  backup but still transfer app data between devices regardless of that flag. Added
  `android:dataExtractionRules` (`res/xml/data_extraction_rules.xml`), which explicitly excludes
  every domain (`root`, `file`, `database`, `sharedpref`, `external`, and their `device_*`
  device-protected-storage counterparts) from both `<cloud-backup>` and `<device-transfer>`,
  closing the gap `allowBackup="false"` alone leaves open on OEMs that don't honor it for D2D.
  `allowBackup="false"` is kept for API < 31, which never reads `dataExtractionRules`.
  `KeepADBBackupPolicyContractTest` now asserts both the manifest attribute and the exclusion
  rules exist instead of asserting their absence (#573, follow-up to #252). OEM D2D behavior
  itself was not device-verified as part of this change.
- The diagnostics export (Settings > Diagnostics > Export diagnostics,
  `KeepADBDiagnostics.export`/`exportForIssueReport`) shortened a Wi-Fi access point's BSSID to
  its OUI (first three octets) plus a mask for the rest, and would mask an SSID in full the same
  way -- both were previously exported unredacted whenever the trust-prompt or trust-network-action
  diagnostics events fired. The feedback report draft's own redaction
  (`KeepADBIssueReporter.redactDiagnostics`) now masks both fully on top of that, matching the
  existing `host=`/`port=`/secret/URL rules (#574). Nothing about where diagnostic events are
  written, or the ring buffer/journal's own retention or format, changed; the redaction is applied
  only at the export/draft read path.

## [1.8.43] - Unreleased

This candidate bundles four independently developed fixes/changes integrated together on branch
`integration/e1-575-572-580-577`: #575 (CI dispatch-only), #572 (recovery pulse self-abort),
#580 (`isEnabledOrNull` `SecurityException` fallback), and #577 (Keep-Alive trust gate).

### Changed
- The `CI` GitHub Actions workflow (`.github/workflows/ci.yml`) no longer starts automatically on
  pushes to `master` or on pull requests; it runs only when started manually via
  `workflow_dispatch` (#575, closing the remaining #327 trigger point). Pull requests and
  development commits are accepted through the local `bin/verify` gate, as the project policy
  already required. The release workflow deliberately keeps JDK 21 to match the F-Droid build
  toolchain; this is now documented in `release.yml` instead of being aligned to JDK 17. No change
  to the app itself.
- The Keep-Alive toggle's immediate "turn Wireless Debugging on now" side effect now respects the
  same trusted-network guard the automatic Keep-Alive recheck already uses
  (`KeepADBService#isAutoEnableStillPermitted`), instead of writing `adb_wifi_enabled` immediately
  and unconditionally. On an untrusted Wi-Fi network (allowlist mode active, access point not
  listed), switching Keep-Alive on now falls through to the existing trust prompt instead of
  enabling right away -- "Keep-Alive ON" means "keep it alive wherever that's permitted", not
  "switch it on here regardless of trust". The main switch, the quick settings tile, and the home
  screen widget remain manual overrides and are unaffected by this gate (#245, #577).

### Fixed
- A recovery pulse (AUS -> pause -> AN, triggered when mDNS finds no adbd listener while enabled)
  could abort its own re-enable and leave Wireless Debugging stuck off: with Keep-Alive disabled
  and the app foregrounded, the pulse's own AUS write was observed by the ContentObserver, which
  tore the `KeepADBEndpoint` discovery session down (`KeepADBNotification.refresh()` ->
  `stop()` -> `endpoint.stop()`), invalidating the very discovery generation the pulse's EIN-stage
  guard checked -- confirmed on a real s20 (`stage=enable reason=preconditions_changed`, Wireless
  Debugging left off). The EIN-stage guard no longer depends on the endpoint's own discovery
  generation; a real network change, lost Wi-Fi, an untrusted network, or a manual toggle during
  the pause still cancel the pulse exactly as before (#347, #309 unaffected). Every pulse abort
  after the AUS write has already landed now also refreshes the surfaces (service/notification/
  widget), and a `SecurityException` during the pulse now shows the same permission-missing
  notification the other automatic re-enable paths already show (#572).
- `KeepADB.getState()`, the `observed` read at the top of `KeepADB.setEnabled()`, and
  `KeepADBEndpoint.maybeSendRecoveryPulse()` no longer crash when the settings gateway's read
  throws `SecurityException` -- an OEM read restriction on `adb_wifi_enabled` that
  `KeepADBAndroidSettingsGateway`'s own javadoc already anticipated, independent of whether
  `WRITE_SECURE_SETTINGS` is granted. All three now go through a new shared helper,
  `KeepADB.isEnabledOrNull(Context, String)`, which returns `null` on a failed read instead of
  propagating; `getState()` maps that to `PERMISSION_MISSING`, the other two treat it as "not
  enabled". Each fallback records one `read_failed` diagnostics event via the existing
  `KeepADBDiagnostics.event` API. `maybeSendRecoveryPulse()` runs as a delayed Handler callback on
  the main looper, so an uncaught exception there would have crashed the app outright (#580).
  `KeepADB.applyNow()`'s own post-write readback and `performRecoveryPulse()`'s three reads were
  explicitly out of scope for this fix; a wider, pre-existing exposure at several other unguarded
  `KeepADB.isEnabled()` call sites (`KeepADBService`, `KeepADBDiagnostics`, `KeepADBUsbHandover`,
  `MainActivity`, `KeepADBNotification`, `KeepADBUsbNotification`, `KeepADBTileService`) was found
  while writing this fix's regression tests and is tracked separately as #582.

## [1.8.42] - Unreleased

### Added
- When the register webhook keeps failing and the configured URL looks tailnet-bound (an IPv4
  literal in the Tailscale CGNAT range `100.64.0.0/10`, or a `.ts.net` MagicDNS hostname), the
  webhook status panel now shows an additional, clearly speculative hint: Tailscale might be
  disconnected or not auto-started after a reboot, and points at Android's "Always-on VPN"
  setting for Tailscale as the manual place to check. Any other target, or an unclassifiable
  failure, keeps the existing generic "failed" status unchanged. No webhook URL, host, or other
  sensitive value is added to the hint text or to logs. KeepADB still never inspects, starts,
  stops, or configures Tailscale/VPN state itself -- the scope boundary from #537/#548 is
  unchanged (#561).
- Four cards now carry a small leading icon next to their title, matching the existing
  security/network advice banner's warning icon: the home screen's Notifications
  permission card (bell) and the Settings screen's "USB-ADB" (USB plug), "Network
  (Beta)" (Wi-Fi arcs), and "Other" (three-dot) cards. Purely visual/structural: no
  string, permission, or default changed. Every new icon is a plain, self-drawn vector
  (no external icon library), decorative and marked
  `importantForAccessibility="no"` since the adjacent title text already names the
  section — the same pattern the app already used for `ic_warning` on the advice banner
  and `ic_keepadb` in the header bar, so no new `contentDescription` string (and no
  i18n follow-up) was needed. The advice banner's existing warning icon and yellow
  accent (border/text/background) are unchanged (#514).

### Changed
- `markUnavailableAsync()` (fired on every notification/service refresh and network callback once
  Wireless Debugging or the last verified transport drops) used to issue an immediate register
  DELETE on every single call, with no coordination between repeated calls. A P60 run logged 51
  failed DELETEs, mostly ~60s apart. Repeat calls are now throttled with the staffing agreed in
  #562: the first attempt is still immediate, then failures wait 5s, 10s, 15s, 30s, 1min, 3min,
  settling into a flat 5min ceiling afterwards -- with no age-based cutoff. The last confirmed
  register state is kept until a DELETE actually succeeds, and a confirmed new registration
  (`performUpdateTransaction` succeeding) resets the backoff outright, so a live reconnect is never
  blocked or undone by a stale retry. Only affects users who enabled the optional register webhook
  (#562).

## [1.8.41] - Unreleased

### Fixed
- Debug builds only: the diagnostics journal's hourly disk write (`AtomicFile`, at most once per
  hour) ran synchronously on the caller, including the 60s main-thread service heartbeat, which
  could block a UI frame while writing. The write now runs on a single background thread; the
  hourly budget decision and the entries snapshot still happen synchronously under the journal's
  lock, so persisted content and timing are unchanged. No user-visible behavior change; release
  builds never create this journal (#568).
- Debug builds only: `KeepADBDiagnosticJournal.prune()` budgeted `MAX_CHARS` (200,000) against
  each entry's raw `entry.text` only, not the rendered export line. `renderEntries()` appends a
  `" samples=N lastSampleAt=…"` suffix (~55 chars) for coalesced entries, and that suffix keeps
  growing on every `recordSample()` coalescing hit without ever calling `prune()` again (only a
  new, non-coalesced entry does). In the worst case the actual rendered export could end up
  roughly 50% over the documented `MAX_CHARS` bound (the comment on that constant references the
  Binder/share-intent size limit). `prune()` and `renderEntries()` now share one
  `renderedLine(Entry)` helper, so the budget is enforced against the size that is actually
  exported (#569).

## [1.8.40] - Unreleased

### Added
- Debug builds only: the diagnostics export now covers at least the last 48 hours (50-hour
  retention, bounded to 4000 entries / 200,000 characters so it still fits one share intent). A
  new `KeepADBDiagnosticJournal` keeps all diagnostics events plus a per-minute
  `state_snapshot` from the existing 60s service heartbeat: the default network's transport
  (`wifi`, `cellular`, `vpn`, …, or `none`/`unknown`), KeepADB's own Wi-Fi eligibility, the
  Tailscale status (`active`/`inactive`/`not_installed`/`unknown`), Wireless Debugging,
  Keep-Alive, the endpoint shown in the notification and, separately, whether that endpoint is
  currently `confirmed` reachable, `stale`, `unverified` or `none`. A changed snapshot names the
  changed fields (e.g. `changed=tailscale`), so Tailscale and mobile/Wi-Fi transitions are
  timestamped to the minute. Unchanged consecutive samples are counted into one entry
  (`samples=N lastSampleAt=…`); a sampling gap always starts a new entry. The snapshot only
  reads state and changes no Keep-Alive, recovery, endpoint or Tailscale setting (#566).

### Changed
- Debug builds only: diagnostics are persisted at most once per hour (atomic file in the app's
  private files directory, budget measured against the file's last write so process restarts do
  not reset it). Events recorded after the last write are lost if the process is killed — an
  accepted trade-off decided on #566. Repeated identical heartbeat events are now counted into
  one journal entry instead of one export line per tick; logcat still receives every tick. The
  feedback-report draft keeps a compact excerpt of the newest 128 entries. Release builds are
  unchanged: same `KeepADB diagnostics v1` ring buffer, no snapshots, no journal file (#566).

## [1.8.39] - Unreleased

### Documentation
- Clarify that Android's “Always allow on this network” choice is a system approval and is
  separate from KeepADB's optional trusted-network restriction.

## [1.8.38] - 2026-09-24

### Changed
- The Wireless Debugging notification title (`notification_title_active` /
  `notification_title_disabled`) previously used the abbreviated "Wifi-ADB" term, diverging from
  the "Wireless Debugging" / "Drahtloses Debugging" terminology used by the main toggle and the
  home screen widget. Both notification title strings now use the same localized long-form
  wording as `toggle_label` in all 19 language variants (e.g. "KeepADB: Wireless Debugging
  ENABLED" instead of "KeepADB: Wifi-ADB ENABLED"), keeping the compact notification format.
  Pure string-resource change, no logic change; verified with `bin/check-i18n` (#556).

### Documentation
- Refreshed the README, security policy, and Fastlane metadata for the 1.8.38 candidate: mDNS-only
  endpoint discovery, the optional trusted-network restriction and its fresh-install default,
  current WLAN-only webhook sending, Android approval/backoff behavior, and current setup and
  privacy controls. Added user-facing release notes for version code 135; older technical entries
  remain implementation history.

### Testing
- Set the GitHub release workflow to Temurin JDK 21, matching the JDK major version observed in
  the existing F-Droid build job. The v1.8.38 F-Droid build still needs its own pipeline result.

## [1.8.37] - Unreleased

### Added
- A short explanatory line ("Turns Wireless Debugging on or off for ADB over Wi-Fi.") now sits
  directly under the main "Wireless Debugging" switch on the home screen, above the dynamic
  status/endpoint lines, so first-time users see what the switch does without opening Android's
  own settings. New string resource `toggle_subtext`, translated in all 19 language variants and
  verified with `bin/check-i18n`. A new Robolectric test
  (`MainActivityToggleSubtextTest`) pins the string binding, visibility, and its position between
  the toggle and the status `TextView`. No change to `adb_wifi_enabled`, Keep-Alive,
  endpoint-discovery, or webhook behavior (#553).

### Documentation
- Reviewed the last 15 tracked issues (#522, #523, #526, #528, #529, #530, #536, #537, #538,
  #539, #543, #545, #548, #550, #552) for visible/accessibility text drift as required by #553.
  No missing translations or contradictory short descriptions found across the main toggle,
  status, widget, quick-settings tile, notification, and setup surfaces beyond what #553 itself
  addresses; the #530 debug-only Tailscale badge remains an intentional, non-localized technical
  exception. Details in the #553 pull request description / issue comment.

## [1.8.36] - Unreleased

### Fixed
- The register webhook could get stuck reporting a freshly discovered, still-correct WLAN-ADB
  endpoint as failed (HTTP 409 "stale") after a fresh install, until Wireless Debugging was
  toggled off and on again. Root cause: the shared `phone-register-server`'s `event_status()`
  ordered every incoming event purely by its `observed_at` timestamp, but that value comes from
  two independent clocks depending on the source -- the phone's own clock for a KeepADB webhook
  event, and the host machine's clock for a `phone-register record` call (e.g. from
  `android-target`'s resolver, which records the very same WLAN-ADB endpoint while resolving the
  install target). Whenever those two clocks disagreed even slightly, the app's own confirmation
  of the endpoint the host had *just* recorded could look older and get permanently rejected as
  stale, blocking every retry of that same, unchanged endpoint. Fixed server-side (outside this
  repository, in the shared `~/agent/bin/phone_register_common.py` tool -- see
  `~/agent/protocols/2026-09-22/065100-keepadb-552-register-stale-fix.yaml`): an incoming event
  that reports exactly the `active`/`endpoint` state already on record is now accepted as an
  idempotent confirmation regardless of clock ordering; a genuinely outdated report of a
  since-replaced endpoint, or a real endpoint change, are unaffected. No app code change was
  needed -- `KeepADBRegisterClient` already computes a fresh `observed_at` on every retry; a new
  Robolectric test (`testFailedRetryOfSameEndpointSendsFreshObservedAtEachTime`) locks in that
  precondition (#552).

## [1.8.35] - Unreleased

### Fixed
- Webhook URL display now shows the full, unredacted host whenever the privacy mode is off (open
  eye), instead of still applying the #350 default two-octet IPv4 mask. Turning privacy mode on
  (crossed-out eye) keeps the existing #483 stricter redaction (one visible IPv4 octet, IPv6 fully
  masked, hostnames readable) unchanged. Userinfo stripping, query masking and fragment removal
  are unaffected in both states -- only the host-octet rule depended on the toggle. The toggle's
  `OnClickListener` in `MainActivity` already re-rendered the webhook status line synchronously on
  every flip, so no separate refresh wiring was needed (#550).

## [1.8.34] - Unreleased

### Changed
- Tailscale remains a debug-only beta diagnostic: the #537 status card and the #538
  Tailscale/VPN transport row on the main screen are now hidden entirely on a release build,
  even when Tailscale detection reports itself active/verified. A debug build keeps showing
  both, unchanged. The underlying status-vs-transport detection disagreement itself is not
  addressed here and remains a separate follow-up (#548).

## [1.8.33] - Unreleased

### Fixed
- Diagnostics ring buffer (`MAX_EVENTS = 128`) no longer gets crowded out by the 60s
  heartbeat's per-tick `keep_alive_check` events on release builds; only an actual outcome
  change (waiting for network / retry deferred / recheck due / recovery result) is now stored,
  restoring the export's historical coverage well beyond roughly an hour (#545). Debug builds
  keep every tick unchanged, matching the existing debug/release diagnostics distinction; the
  Keep-Alive/recovery logic itself is unaffected, only diagnostic volume changed.

## [1.8.32] - Unreleased

This section is the combined integration of issue packages #536, #537, #538 and #539, which
were implemented on four independent branches. Each branch proposed the same bump (1.8.28 ->
1.8.29, versionCode 126); on merge they are collapsed into a single release that carries one
patch step per merged package (versionCode 125 + 4 = 129, 1.8.28 + 4 = 1.8.32). The codes 126,
127 and 128 are therefore intentionally never published.

### Added
- Optional, purely local Tailscale status in the network/endpoint view on MainActivity (#537).
  Detected from two platform-level, permission-free reads: whether the Tailscale app
  (`com.tailscale.ipn`) is installed (`PackageManager`, gated by a new `<queries>` manifest
  entry for API 30+ package visibility) and whether a `tailscale0` interface is up with an
  address in Tailscale's CGNAT range (100.64.0.0/10, plain JDK `NetworkInterface`). Four states:
  hidden when not installed, active, inactive (installed-but-unconfigured and
  configured-but-disconnected are deliberately not distinguished -- Android has no reliable,
  permission-free way to tell those apart), and unknown when a platform read itself fails.
  Display-only: never consulted by `KeepADB`, Keep-Alive, or endpoint/transport discovery, and an
  active Tailscale interface is never treated as an ADB endpoint by itself.
- Connection view now shows every currently *verified* ADB transport separately -- WLAN/LAN,
  Tailscale/VPN and USB -- instead of only the WLAN endpoint, with one clearly marked primary
  transport and privacy-mode masking applied consistently across all of them (#538).
- Tailscale/VPN detection (`KeepADBVpnTransport`) is deliberately independent and narrow: it
  identifies a VPN network by its Tailscale-range address (100.64.0.0/10, Tailscale's documented
  CGNAT allocation) and only then verifies real ADB reachability on it via the already-known
  WLAN/LAN port, reusing the existing socket-connect probe. An active VPN interface alone --
  wrong address range, or ADB simply not reachable there -- is never presented as an ADB
  endpoint, and produces no transport row at all: whether Tailscale is up is stated by the #537
  status card alone, so the app never shows two independently derived answers to that question.
  The verified row is labelled "ADB via Tailscale/VPN" to keep it distinguishable from that
  status (review repair during integration).
- USB-ADB is now shown as its own active transport (no fabricated network endpoint) whenever the
  system reports a genuine connected+configured+adb USB link, reusing the existing
  `KeepADBUsbReceiver` sticky-broadcast check.
- A transport that stops being verified (network change, VPN drop, cable pull) simply disappears
  from the next render -- the aggregation (`KeepADBTransportOverview`) holds no state of its own
  and is recomputed fresh on every refresh.
- `KeepADBRegisterPayload` builds one independent event per verified transport (WLAN/LAN,
  Tailscale/VPN, USB), so parallel transports occupy separate register slots and cannot clear one
  another. Only transports that were actually verified are reported; methods the deployed
  register does not accept yet are held back instead of being sent (#539).
- The live report path uses that multi-transport reporting: an endpoint change now reports every
  other currently verified transport as its own event as well, from the same trigger, to the same
  user-entered webhook URL and under the same `register_webhook_enabled` opt-in. Because the
  deployed `phone-register-server` still accepts only `wlan-adb`, the Tailscale and USB events are
  currently built and held back rather than sent, so this adds no requests until the server side
  (#543) lands; widening `SERVER_SUPPORTED_METHODS` is the single switch. WLAN/LAN itself keeps
  being reported from the transaction's own authoritative endpoint, and the additional transports
  stay outside that transaction's success accounting (review repair during integration).

### Changed
- The register webhook now speaks the versioned contract v2: every report carries
  `contract_version`, `observed_at` and a state-derived `event_id`, while `method` and `endpoint`
  keep their previous place so the register's legacy projection and all existing
  `GET /register/<alias>` consumers are unaffected (#539). Repeating an unchanged state is now
  idempotent, and a late-arriving older report can no longer overwrite a newer endpoint.

### Fixed
- Keep-Alive's automatic re-enable now reliably retries after a readback-mismatch backoff
  (#496/#500) instead of possibly sitting idle until some unrelated event happens to touch it:
  the 60s foreground-service heartbeat is now the real timer that re-triggers the check once the
  backoff window elapses, so a due retry always happens on its own, not just when the app is
  reopened or the network changes. The backoff itself now follows the two-stage cadence the repo
  owner specified: the first unconfirmed automatic attempt retries after roughly 2 minutes, and
  every attempt after that is capped at 5 minutes apart (previously a flat, purely reactive 15
  minutes). Diagnostics also now distinguish "waiting for network" from "retry deferred" (backoff
  active) from "recheck due" (the retry firing), so the three states are separately traceable
  (#536).

### Testing
- Added deterministic backoff-cadence unit tests (2-minute first retry, capped 5-minute
  interval) and a Robolectric test that drives the real heartbeat ticker with no manual recheck
  call, proving the retry fires on its own once the window elapses (#536).
- `KeepADBTransportOverviewTest` covers the four required transport scenarios (WLAN only; WLAN +
  Tailscale both verified; VPN active but ADB unreachable there; USB only) plus a generic
  non-Tailscale VPN, an unconfigured USB cable, the empty snapshot, and the synchronous-vs.
  background-thread dispatch behavior of `currentAsync`. `KeepADBVpnTransportTest` and
  `KeepADBTransportEndpointTest` add focused unit coverage for the CGNAT-range check and the
  value type itself (#538).
- `MainActivityTransportOverviewTest` pins that a merely active (Tailscale-range or generic) VPN
  renders no transport row, and that a verified one does, driving the activity's real render path
  (#537/#538).
- `KeepADBRegisterMultiTransportWiringTest` exercises the real `updateEndpointAsync` trigger: only
  the WLAN event reaches the current server, nothing is sent with the webhook opt-in off, and with
  the server-supported set widened the same trigger also emits the USB event -- the counter-test
  that fails if the production call into `postTransports` is removed (#539).
- Closed a pre-existing test-isolation race in the register cleanup lifecycle tests: a trailing
  background request of one test could be recorded against the next test's fake transport,
  because the transport is a static field. The tests now drain the register executor between
  cases instead of relying on timing (#539).
- Integration fix while merging #538 and #539: `KeepADBRegisterPayload.fromSnapshot` adapts a
  #538 `KeepADBTransportOverview.Snapshot` into the #539 payload input -- the single mapping the
  #539 package had deferred until #538 landed. Covered by tests for the full three-transport
  mapping (order and all three wire methods preserved) and for the two cases that must yield no
  events at all: an active-but-unverified VPN, and a missing snapshot.

### Documentation
- Added the multi-transport register contract in
  `docs/archive/issue-539-multi-transport-register-contract.md` (moved there in 1.16.8), including schema, versioning,
  stale/TTL behaviour, the primary/compatibility projection, the remaining server-side gap and
  the migration/rollback path. It documents how this design differs from the discarded #416
  approach (#539).
- Patch version bump (1.8.28 -> 1.8.32, versionCode 129): four merged patch-level packages, all
  either display-only or additive on the wire, with an unchanged legacy register projection and a
  revert-only rollback.

## [1.8.28] - Unreleased

### Fixed
- Final language/hardcode gate fixes: Turkish permission guidance no longer repeats its
  instruction, all localized permission guidance preserves its command-line break, and both
  Beta badges now use the shared nonlocalized string resource (#523).

### Testing
- Added the reproducible #523 pre-release language and hardcode audit plus a resource-contract
  regression test for the repaired Turkish guidance.

## [1.8.27] - Unreleased

### Changed
- Debug builds now show exactly `⚠ DEBUG BUILD` in Settings → Version. The badge remains
  intentionally English and nonlocalized, appears only in debug builds, and is absent from
  release builds (#530).
- Patch version bump (1.8.26 -> 1.8.27, versionCode 124): this shortens the existing debug-build
  warning without changing launcher/package/version text or release behavior.

## [1.8.26] - Unreleased

### Changed
- The Android 13+ notification-permission panel can now be dismissed without requesting the
  permission or opening system settings. The choice is stored locally and survives app restarts;
  permission requests, permanent-denial handling, and notification behavior stay unchanged
  (#528).
- Patch version bump (1.8.25 -> 1.8.26, versionCode 123): this refines the existing #501
  permission panel with a local visibility preference and does not add or change any Android
  permission or notification capability.
- USB-ADB settings now need only one expand step: opening the main USB-ADB card shows the
  notification controls and USB -> WLAN-ADB handover mode directly, without nested collapsible
  headers. Existing controls, preferences, defaults, notifications, and transport behavior are
  unchanged (#529).

## [1.8.25] - Unreleased

### Changed
- Debug builds now show `(DBG) KeepADB` as their launcher and tile label, making a debug
  installation visibly distinct during first-install testing (#526).

## [1.8.24] - Unreleased

Note: this and the following sections down to `1.8.21` (#518-#521) were developed on a branch
that originally started counting from `1.8.18`/115, in parallel with the `1.8.18`-`1.8.20`/
115-117 sequence below (#515-#517), which merged to `master` first. Renumbered on integration
so the version sequence stays linear and non-colliding; no functional content changed.

### Changed
- "Sonstiges" restructured into a single collapsible card: the former plain, permanently visible
  "Sonstiges" group heading (#510) is now itself an expand/collapse card like every other
  settings section. Unlike Network (Beta) (#519) and USB-ADB (#520), its four contained sections
  -- persistent notification, keep display on, security/network advice banner, and battery-
  optimization advice -- are not independently collapsible sub-cards; they appear directly, one
  below another, separated by horizontal divider lines, as soon as the outer card is expanded.
  Purely a UI/structure refactor -- no change to defaults, preferences, or the underlying
  notification/display/advice logic (#521).

## [1.8.23] - Unreleased

### Changed
- USB-ADB restructured into a collapsible outer card with two independently collapsible
  sub-cards: the previously separate, top-level "USB-ADB notification" and "USB → WLAN-ADB
  Handover" cards now nest inside a single "USB-ADB" card, collapsed by default, matching the
  same collapse pattern introduced for Network (Beta) (#519). Both sub-cards keep their own
  independent expand state and unchanged notification/handover logic. Purely a UI/structure
  refactor -- no change to defaults, preferences, or behavior (#520).

## [1.8.22] - Unreleased

### Changed
- Network (Beta) restructured into a collapsible outer card with two independently collapsible
  sub-cards: the former plain, permanently visible "Network (Beta)" group heading (#510) is now
  itself an expand/collapse card like every other settings section, and only shows its
  description once opened. Trusted Networks and Wi-Fi & access points move from being direct
  siblings under that heading to nested sub-cards inside its body, each keeping its own
  independent expand state, beta badge, and opt-in switch. Purely a UI/structure refactor --
  no change to defaults, preferences, or the underlying trusted-network/Wi-Fi detection logic
  (#519).

## [1.8.21] - Unreleased

### Changed
- Language selector moved to the Settings toolbar: replaced the large Language section in the
  Settings content column with a compact translate icon button in the top-right of the header.
  Tapping it opens the same language selection dialog as before (all supported languages, each
  shown in its own endonym, "System default" first); the underlying selection/storage logic in
  `KeepADBLocaleHelper`/`KeepADBPreferences` is unchanged. The icon is a newly drawn "A" +
  stylized CJK-character glyph (a self-authored AOSP vector drawable, `ic_translate.xml`),
  replacing the old `ic_globe` icon, which rendered as a near-blank ellipse at small size and
  was being reused unchanged from the previous large-card layout (#518).

## [1.8.20] - Unreleased

### Changed
- Security & network advice: now rendered as a card in the same style as the other
  first-time-setup cards (rounded panel, warning icon, title, body), instead of a full-bleed
  banner. The standalone "X" close icon is replaced by an explicit red "Dismiss notice" button
  with yellow text, matching the other primary card buttons. Notice text, gold accent
  (background/border), warning icon, and the existing dismiss persistence are unchanged --
  only the container and the dismiss control changed. Localized in all 19 supported languages
  (#517).

## [1.8.19] - Unreleased

### Changed
- Notification permission card: shorter, more natural copy. Title is now just
  "Notifications" instead of repeating the app name; the body explains the benefit (seeing
  whether the background service and Keep-Alive are running), the connection-drop alert, and
  that Wireless Debugging keeps working without the permission. Button labels rephrased
  ("Allow notifications" / "Open notification settings"). Permission and fallback logic
  unchanged, text only. Localized in all supported languages (#516).

## [1.8.18] - Unreleased

### Documentation
- First-time setup card: explains that with multiple connected ADB devices/emulators, the
  serial number must first be read from `adb devices` and passed explicitly via
  `adb -s <device-serial> shell pm grant ...`; the single-device case (plain `adb shell ...`)
  is kept as a shorter alternative. Also explains the `offline` and `unauthorized` device
  states directly on the card, with their respective next step. Text localized in all 19
  supported languages (#515).

## [1.8.17] - Unreleased

### Added
- Debug build indicator: the Version section in Settings now shows a visible warning badge
  when running a debug build (detected via the `.debug` applicationId suffix), so it is no
  longer necessary to inspect the package name via adb to tell debug and release builds apart
  on-device. Release builds are unaffected (#512).

## [1.8.16] - Unreleased

Two independent fixes land together in this release candidate: a privacy-default bugfix (#509)
and a settings-screen regrouping refactor (#510). Both were reviewed and merged as a single
integration batch since neither depends on the other.

### Fixed
- Privacy mode default: a fresh install now shows network addresses fully (open-eye icon)
  instead of starting in privacy mode. `KeepADBPreferences.isPrivacyModeEnabled()` fell back
  to `true` when no preference entry existed yet, masking addresses on every clean install.
  Privacy mode is now off by default and remains an opt-in toggle; existing masking behavior
  at all display surfaces (home screen endpoint, webhook display, last reported endpoint,
  notification, quick settings tile) is unchanged once the user enables it (#509).

### Changed
- Settings regrouping: bundled the four notice/display-preference cards (persistent
  notification, keep display on, security/network advice banner, battery-optimization advice)
  under a shared "Other" heading, and grouped "Trusted Networks" and "Wi-Fi & access points"
  under a shared "Network (Beta)" heading that explains their common trust logic and beta
  status. Both beta features now carry a consistent "BETA" badge (previously only Wi-Fi &
  access points had one), stay independently collapsible, and keep their existing default-off
  preference values -- only the visual layout changed (#510).

## [1.8.15] - Unreleased

### Changed
- Wi-Fi & Access Points moved to Settings: moved the access point overview card and its
  associated network controls (current connection row, trusted/all filter, SSID allowlist,
  mesh grouping, recently blocked networks dialog, and location permission prompt) from the
  home screen (`MainActivity`) into `SettingsActivity` (`settings_wifi_aps_panel`) between USB
  handover and trusted network settings (#507).
- Opt-in & Beta indicator: Wi-Fi access point discovery is now an experimental opt-in feature
  (`settings_wifi_aps_feature_toggle`, disabled by default). Gated content is only rendered
  and active when opted in, reducing home screen clutter and background scanning.

## [1.8.14] - Unreleased

### Added
- App Reset in Settings: added a "Reset App Completely" button to the "Diagnostics & Maintenance"
  card (`settings_reset_app`, styled with warning styling). Tapping it shows a confirmation dialog
  explaining that all saved networks, preferences, and permissions will be deleted and the app
  closed. On confirmation, revokes runtime permissions on kill (`POST_NOTIFICATIONS`,
  `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`) on Android 13+ and clears all application user
  data via `ActivityManager.clearApplicationUserData()` (#505).
- Location permission request for Wi-Fi discovery: decoupled `location_permission_panel` from
  `isAllowlistMode` so missing `ACCESS_FINE_LOCATION` permissions are highlighted and requestable
  on the home screen even in `MODE_ALL_WIFI`. Added in-context grant button directly on the
  "Wi-Fi & Access Points" card when current network identity is unreadable, with automatic fallback
  to app settings if permanently denied (#504).

### Changed
- Settings section title updated from "Diagnostics" to "Diagnostics & Maintenance" across all
  18 supported locale variants (#505).

## [1.8.13] - Unreleased

### Changed
- Notification permission onboarding: `MainActivity.onCreate()` no longer fires the
  `POST_NOTIFICATIONS` system prompt automatically on cold start. `notification_permission_panel`
  is now shown on the main screen whenever the permission isn't granted yet on Android 13+ (before
  the first request as much as after a denial), with a body text explaining that the permission
  lets KeepADB show whether its background service and Keep-Alive are running and notify
  immediately on a dropped connection -- Wireless Debugging itself keeps working regardless. The
  panel's single button is context-sensitive: before the first request (or while the system would
  still show its own rationale), it triggers `requestPermissions` directly; once the system has
  permanently denied further prompts, it instead opens the app's notification settings. New
  `MainActivityNotificationPermissionPanelTest` pins the no-auto-prompt behavior, the button's
  dual action, and the panel's grant/deny visibility transitions (#501).

### Added
- Battery-optimization advice panel on the main screen can now be dismissed via a close ("X")
  button, mirroring the existing security/network advice banner's own dismiss pattern
  (`btn_dismiss_advice_banner` / `ic_close`, 48x48dp touch target, reusing the existing
  `action_dismiss` content description). The dismiss state persists in `KeepADBPreferences`
  (`battery_optimization_panel_visible`, default on) and survives app restarts. `SettingsActivity`
  gained a new "Show Battery Optimization Advice" toggle card, using the same
  collapsible-card/switch pattern as the advice-banner toggle, to restore the panel's visibility.
  The panel's visibility in `MainActivity.refresh()` now combines this dismiss preference with the
  existing live `KeepADBBatteryOptimization.isExempt()` check -- a granted system exemption always
  wins and keeps the panel hidden regardless of dismiss state (#502).

## [1.8.12] - Unreleased

### Fixed
- Automatic Keep-Alive recovery: an enable write that `Settings.Global` accepted but whose
  readback stayed off (e.g. Android's own "always allow Wireless Debugging on this network"
  pairing dialog was never confirmed) no longer retries in an unbounded ~1.5s loop. A new
  framework-free `KeepADBRecoveryBackoff` allows exactly one controlled automatic attempt per
  "unchanged state" cycle, then pauses further automatic writes until an explicit trigger
  reopens the cycle (an observed successful readback, a Wi-Fi network change, a manual user
  action, or an app/service restart) or a 15-minute fallback interval elapses. `KeepADBService`'s
  `recheckAndEnable()` heartbeat and `ContentObserver` re-enable path both consult the new
  `KeepADB.isAutomaticEnableBackoffBlocked()` gate before writing; `KeepADB.applyNow()` records
  the mismatch/success outcome centrally so both call sites share one decision. The main screen's
  `OFF_KEEP_ALIVE_WAITING` status card gained a fourth `KeepAliveWaitingDetail` outcome
  (`BLOCKED_RECOVERY_BACKOFF`) so the paused state is explained rather than silent; the existing
  manual toggle/tile/widget override still writes immediately and reopens a blocked cycle, so no
  new UI control was needed. Reproduced on real hardware (Redmi Note 8T, Android 13, F-Droid
  review) as ~160 re-enable attempts/minute; the fastlane description now documents the Android
  pairing-dialog prerequisite for unattended recovery (#496).
- Repair within the same unreleased version: the backoff above was proven ineffective on the
  physical S20 (Android 13, fresh never-approved network) -- 186 `recovery_attempt` events in 72
  seconds, in the old ~1.5s cadence, without a single `state_mismatch` or
  `recovery_backoff_active` (#500). Cause: success was decided by the readback taken immediately
  after the write, and Android reports `adb_wifi_enabled` as 1 on that read even when the pairing
  dialog was never confirmed, reverting it to 0 only moments later. Every attempt therefore booked
  a success and reset the cycle; the `ContentObserver`'s own unconditional reset on any observed
  "on" reset it a second time, so the following revert always looked like a fresh, unblocked
  cycle. Success is now decided by survival, not by one read: an accepted automatic enable counts
  as an attempt and blocks immediately, and only a value that is still on after
  `KeepADBRecoveryBackoff.SUCCESS_CONFIRMATION_MS` (3s) releases the block -- logged as a
  `stage=confirmation` success/`state_mismatch` event. The `ContentObserver` now calls
  `KeepADB.noteObservedEnabled()`, which ignores an observed "on" while one of our own attempts is
  still awaiting its verdict and keeps reopening the cycle for a genuinely external enable. New
  `KeepADBRevertingSettingsGateway` test fake reproduces exactly this accepted-then-reverted
  sequence, which `KeepADBStuckOffSettingsGateway` structurally could not (#500).

## [1.8.11] - Unreleased

### Fixed
- First-setup card: the displayed `pm grant` command now uses the actually running
  application ID (`de.hohnepeople.keepadb.debug` in debug builds,
  `de.hohnepeople.keepadb` in release builds) instead of a hardcoded release package
  name, so a fresh debug installation no longer needs a manual command correction (#497).

## [1.8.10] - Unreleased

### Changed
- Home screen first card: the Wireless Debugging on/off switch now sits above the status line
  (on/off/connected/waiting) instead of below it, so it is the topmost interactive element (#493).
  Pure layout reorder -- toggle semantics, persistence, permissions, accessibility text and the
  endpoint/connection info below the status line are unchanged.

## [1.8.9] - Unreleased

### Changed
- Trusted networks reordered as a deliberate security decision (#492). The global "restrict
  Keep-Alive to trusted networks" switch moved back from the home screen into SettingsActivity's
  own collapsible card (collapsed on open, expand state not persisted, as for every other card),
  together with a red warning marker and an explanation that stays readable while the switch is
  off. Its status text remains on the home card, next to the list the policy acts on.
- The restriction is now opt-in and off by default for new or never-initialized installations,
  reversing #260's default. Reason: measurement on the registered S20 (Android 13) showed the
  platform masks SSID and BSSID *together* outside a visible activity -- a running
  `connectedDevice` foreground service does not lift that -- so a restricted installation cannot
  confirm a trusted network in the background at all and automatic re-enable largely stops
  working. The full matrix is in `docs/trusted-networks-measurement.md`.
- Existing installations are not silently widened: an installation that never wrote a mode but
  does hold allowlist entries was running restricted under the old default, so the migration
  persists allowlist mode for it. The decision is written once and never recomputed, so a later
  opt-out cannot be re-migrated by an entry added afterwards. Only the exact stored value
  `allowlist` now enables the restriction; an unrecognized value is not treated as an opt-in.
- Only the manual Wireless Debugging toggle is untouched by all of this, as before -- the policy
  applies to the automatic Keep-Alive re-enable only.

### Added
- Optional SSID allowlist as a second, separate opt-in, off by default (#492), with its own red
  warning about the weaker model at the switch. Matching is exact (no case folding, trimming or
  substring rule) and only ever evaluated for a reading whose BSSID the platform actually
  disclosed, so it never rescues a masked or unknown identity -- unreadable identities stay
  fail-closed. Its real and only benefit is that one entry covers several access points sharing
  that name, which on the test network is measurably the case; that wider allowance is the
  trade-off the warning names.
- SSID management on the home screen's Wi-Fi card, in the same visual logic as the BSSID rows:
  the current network name on top with an "Allow" action, allowed names listed below with
  "Remove". Only the currently connected, fully readable network can be added -- there is no free
  text field and no "add from history", so no entry can widen the allowance beyond the network
  the user is actually on.

### Removed
- The separate "Manage whitelist" entry point (#492), as a redundant second management surface.
  The Wi-Fi card now lists allowlisted access points as rows in their own right -- including one
  that was never observed and is not the current connection, which was the only thing the dialog
  could show that the card could not -- so removing it deduplicates rather than loses reach.
- Settings' "Add current network" / "Remove current network" button, which maintained the same
  BSSID allowlist as the home card's per-access-point rows. The mesh convenience prompt that hung
  off it moved to the card's trust action, still BSSID-by-BSSID and still only for the access
  point the device is actually connected to.
- "Recently blocked" was reviewed against the same redundancy test and deliberately kept: it
  reports denials rather than allowances and lets an access point be allowed after the fact
  without being connected to it, which no other surface does.

### Documentation
- `docs/trusted-networks-measurement.md`: the reproducible foreground/background identity matrix
  for SSID, BSSID, permission state, location services and service state on the S20, including the
  two explicit measurement gaps (no real AP/mesh switch could be forced remotely; single platform).

### Testing
- Unit/semantic coverage for the opt-in defaults, the upgrade migration in both directions and its
  idempotence, exact SSID matching including near-miss names, same-name access points, masked and
  unknown identities, BSSID and SSID management from the card, and the unchanged manual toggle.

## [1.8.8] - Unreleased

### Changed
- Privacy mode now masks the endpoint in the persistent notification and Quick Settings tile as
  well as the existing in-app surfaces. The home-screen widget remains unchanged because it only
  displays the port. New installations default to privacy mode enabled; the toggle still reveals
  the full address when explicitly disabled (issue #488).
- Changing privacy mode now refreshes an already-visible notification and Quick Settings tile
  immediately.
- Patch version bump (1.8.7 -> 1.8.8, versionCode 105): this extends the existing display-only
  privacy behavior without changing stored endpoints, transport, or Wireless Debugging state.

## [1.8.7] - Unreleased

### Changed
- Home screen security card (#484/#485): the "Wi-Fi & access points" card now also holds a
  "Trusted Networks" section (the trust-restriction toggle, its explanation and status text --
  moved here from Settings) and a closing "Security management" section ("Manage whitelist" and
  "Recently blocked", also moved from Settings, with a short explanation of why keeping this list
  accurate matters). The existing trusted-only filter and access point list stay exactly where and
  how they worked before. Settings no longer duplicates any of these three entry points; only
  "Add current network" (unaffected functionally) stays there. No trust/mesh semantics, stored
  data or blocking logic changed -- this is a pure UI relocation and addition (issues #484, #485).
- Patch version bump (1.8.6 -> 1.8.7, versionCode 104): purely additive UI relocation, no stored
  data, transport or blocking-logic changes, so a Patch bump applies.

### Testing
- `MainActivityTrustedNetworkTest` (new): covers the "manage whitelist" dialog's ScrollView
  wrapping and contextual accessibility, the "recently blocked" dialog's listing/allow/empty-state
  behavior (moved from `SettingsActivityTest`, adapted to `MainActivity`), and the trust-
  restriction toggle's permission-rationale flow. `SettingsActivityTest` and
  `KeepADBAccessibilityContractTest` were updated to drop the now-removed Settings ids and assert
  the same behavior no longer duplicated in Settings (issues #484, #485).

## [1.8.6] - Unreleased

### Added
- New `KeepADBAddressMask`: the single display-only rule for the #482 privacy mode. An IPv4 literal keeps its first octet and masks the remaining three (`192.168.1.100` -> `192.*.*.*`), an IPv6 literal keeps its first group and collapses the rest, zone id included (`fe80::1%wlan0` -> `fe80:***`), a registered name (DNS host) is never masked, and the port always stays visible -- per the user decision of 2026-09-18 recorded in issue #483 (issue #483).

### Changed
- The privacy toggle now drives three surfaces through one rule: the endpoint line on the main screen, the webhook address in the main screen's webhook status panel, and the last reported endpoint in that same panel. Toggling re-renders all three immediately instead of waiting for the next discovery tick (`MainActivity.renderEndpoint()` now renders from a cached, unmasked `lastEndpointHost`). There was no separate webhook-only masking switch to retire; the settings screen's webhook input field is deliberately left unmasked because it is the editing field for the stored value (issue #483).
- `KeepADBUrlRedaction` gained `forDisplay(url, privacyMode)`. Privacy mode narrows only the IPv4 host from two visible octets to one; the #350/#378 redaction of userinfo, query, fragment and IPv6 literals is unchanged and still applied first, so this masking is additive rather than a replacement. IPv6 literals inside a webhook URL stay fully masked (`[***]`) in both modes -- privacy mode must never reveal more than the default redaction does (issue #483).
- Patch version bump (1.8.5 -> 1.8.6, versionCode 103): #483 changes rendered text only. No stored value, transport URL or webhook behavior changes, so a Patch bump applies.

### Testing
- `KeepADBAddressMaskTest` (16 cases) covers IPv4 masking, IPv6 masking including zone ids and the leading-`::` case, port visibility for bracketed and unbracketed endpoints, hostname pass-through, and both toggle states on the webhook URL including the legacy IPv4 notation path. `KeepADBPreferencesTest` gained three cases asserting that privacy off leaves every display value byte-identical, that privacy on masks addresses while keeping ports and hostnames, and that a toggle round trip leaves the stored webhook URL and last reported endpoint untouched (issue #483).

## [1.8.5] - Unreleased

### Added
- Main screen header: a new privacy-mode toggle (eye / crossed-out eye icon) sits directly next to the settings button, with a 48dp touch target and a content description naming the action the next tap performs ("Enable privacy mode (hide network addresses)" / "Disable privacy mode (show network addresses)"). Persisted in `KeepADBPreferences` (`isPrivacyModeEnabled`/`setPrivacyModeEnabled`) as a display-only preference -- it never touches `adb_wifi_enabled`, any other persisted original value, or the real ADB transport. The actual masking of displayed network addresses (endpoint host, BSSIDs) reading this flag is left to a follow-up issue (#483) (issue #482).

### Changed
- The settings button's icon changed from the three-dot overflow glyph (`ic_overflow_menu`) to a gear icon (new `ic_settings_gear` vector drawable), so it reads unambiguously as "settings" rather than "more options" (issue #482).
- Patch version bump (1.8.4 -> 1.8.5, versionCode 102): #482 adds a new, purely additive display toggle and swaps one icon -- no breaking change, so a Patch bump applies.

## [1.8.4] - Unreleased

### Changed
- Settings: the first entry (language) and the last entry (version/app info) are now permanently visible and no longer collapsible -- no expand/collapse arrow, no click-to-toggle header -- and are rendered directly on the screen background instead of inside the framed panel card the other, still individually collapsible, settings cards use. The language entry is now marked with a locale-independent globe icon (new `ic_globe` vector drawable), including when "system default" is selected, so the setting stays clearly identifiable without relying on per-language flags in the main view (issue #478).
- `MainActivity`'s Wi-Fi & Access Points card AP rows now focus on SSID and BSSID only; the redundant "Trusted"/"Not trusted" status label and the mesh-count label ("AP X of Y") were removed from each row (`KeepADBAccessPointOverview` still computes the mesh position/count; only the row's display of it was dropped) (issue #479).
- The per-row trust action button now uses the app's primary/affirmative style (`bg_btn_primary`, `title_yellow` text) for "Trust" and keeps the existing red-bordered secondary/warn style (`bg_btn_secondary`, `text_yellow` text) for "Untrust", instead of both actions sharing one button background -- the same primary-vs-secondary distinction the app already draws elsewhere (e.g. Settings' Save/Clear pair). Touch target (48dp min height) and content descriptions are unchanged (issue #480).
- Patch version bump (1.8.3 -> 1.8.4, versionCode 101): #478, #479 and #480 are all UI-focus/layout/styling refinements on existing surfaces, no new capability or behavior change beyond layout/visibility, so a Patch bump applies. All three are integrated and released together as one build.

### Added
- A "Show trusted access points only" filter switch above the Wi-Fi & Access Points list. When enabled, both the current connection row and the "others" list are filtered down to `trusted == true` entries; disabled (the default) keeps the previous unfiltered behavior. In-memory only, like the existing "show more/less" expansion state -- not a persisted setting (issue #479, acceptance criterion 3, per the user decision recorded in the issue's comment).

## [1.8.3] - Unreleased

### Fixed
- `SettingsActivity`'s blocked-networks "Allow" dialog, the manual "add current network" button and the mesh-BSSID convenience prompt all trusted an access point through a bare `KeepADBTrustedNetwork.addBssid()`/`clearPromptState()` pair, so none of them attempted the connection the untrusted network had been blocking -- the user still had to wait for Keep-Alive's next pass or open the pushdown notification. All three now go through `KeepADBReceiver.trustBssidAndAttemptConnect()`, the same entry point `MainActivity`'s per-access-point trust button already uses (#470), so trusting a network from any of these three places in Settings immediately attempts the connection and cancels/clears any showing trust-prompt notification for that BSSID (issue #475).

## [1.8.2] - Unreleased

### Fixed
- `KeepADBNetworkTrustPrompt.clearPromptState()` cleared the entire BSSID prompt history instead of only the just-trusted access point's entry. Trusting a historical AP A from `MainActivity`'s Wi-Fi & Access Points card (or from `SettingsActivity`'s blocked-networks "Allow" dialog) while a different untrusted AP B had a pending trust-prompt notification silently cancelled B's notification and cleared its prompt state too, so B would never be re-prompted even though it had never actually been trusted. Introduced a BSSID-scoped `clearPromptState(Context, String)` and switched both call sites (`KeepADBReceiver.trustBssidAndAttemptConnect()` and `SettingsActivity`'s Allow button) to it; the untargeted `clearPromptState(Context)` has no remaining production caller. `SettingsActivity`'s Allow button still uses its existing manual (non-immediate) connect flow -- consolidating it onto `trustBssidAndAttemptConnect()` remains out of scope here and is tracked as issue #475 (issue #474).

### Changed
- The 18 non-English `values-*/strings.xml` locales were re-condensed to match the density #469 already applied to the eight shortened English onboarding/status strings (`setup_body`, `notification_permission_panel_body`, `battery_optimization_body`, `location_permission_panel_body`, `location_permission_panel_fallback_body`, `settings_hide_notification_subtext`, `settings_hide_notification_subtext_keepalive`, `advice_banner_text`). Each locale got an independent, language-native condensation rather than a literal translation of the new English text, and no safety- or action-relevant fact (VPN/Tailscale hint, unexpected-pairing warning, no-auto-reenable-without-location-permission, Keep-Alive's forced-notification behavior) was dropped in the process (issue #473).
- Patch version bump (1.8.1 -> 1.8.2, versionCode 99): both changes are bugfix/refinement work on existing surfaces, so a Patch bump applies. #473 and #474 were developed independently and are released together as one integrated build.

## [1.8.1] - Unreleased

### Changed
- The main screen's "Wi-Fi & Access Points" card no longer hard-caps the list at 6 entries (`KeepADBAccessPointOverview.MAX_ITEMS`). `buildItems` now returns the complete observation list; `MainActivity` shows at most 5 "other" access points by default and reveals the rest behind a "show N more"/"show less" toggle that only appears when there is actually something to hide, so short lists and the empty state stay interaction-free. The current connection keeps its own row above the collapsible list, so its connection/trust state never moves or disappears while expanding or collapsing (issue #468).
- Densified the main screen: `bg_panel` padding 20dp -> 16dp, inter-panel and internal margins 16dp/12dp -> 12dp/8-10dp across the advice banner, status, webhook and Wi-Fi & Access Points panels. The onboarding/status panel descriptions (setup, battery optimization, notification/location permission, advice banner, persistent-notification subtext) were trimmed to what the respective action needs. Status, error and action strings are unchanged (issue #469).
- Trusting an access point from `MainActivity`'s Wi-Fi & Access Points card now reuses `KeepADBReceiver.trustBssidAndAttemptConnect()` -- the same path the trust notification's "allow" action already takes -- so it immediately attempts the connection the untrusted network was blocking and cancels any showing prompt, instead of requiring the user to open the pushdown notification first. The Settings screen was reordered accordingly: the trusted-network allowlist panel now sits right after Language/Webhook and before the USB-ADB block, with the permanent-notification panel directly beneath it (issue #470).
- Every Settings card now starts collapsed behind a clickable +/- header and expands independently of the others. The expand state lives only in the live View tree (no `SharedPreferences`, no `onSaveInstanceState`), so reopening Settings always starts collapsed. The permission-warning banner stays excluded -- it is a conditional safety notice, not an option card (issue #471).
- Patch version bump (1.8.0 -> 1.8.1, versionCode 98): all four changes refine existing surfaces rather than introducing new ones, so a Patch bump applies. `versionCode` skips nothing; #468, #469, #470 and #471 were developed independently and are released together as one integrated build.

## [1.8.0] - Unreleased

### Fixed
- MainActivity's status card no longer shows the generic "Keep-Alive is waiting for the network" text while Wi-Fi is actually connected but Keep-Alive's automatic re-enable is blocked by the trusted-network allowlist or an unreadable network identity (missing Location permission) — it now shows two distinct messages for those cases instead of looking like KeepADB failed to notice a live connection. Added `MainActivity.resolveKeepAliveWaitingDetail(Context)` and the `MainActivity.KeepAliveWaitingDetail` enum, which reuse the existing `KeepADBService.isWifiConnected` and `KeepADBTrustedNetwork.getBlockReason` checks the automatic re-enable path already gates on, so the status text can never disagree with why Keep-Alive itself didn't re-enable (issue #458).

### Added
- MainActivity now surfaces a dedicated onboarding panel when the trusted-network allowlist (#260 default) is active but `ACCESS_FINE_LOCATION` is missing -- previously the permission was only ever requested from `SettingsActivity`'s manual toggle, so a fresh install/first run could get stuck in `identity_unavailable` forever with no way to notice or fix it from the main screen. The panel explains the requirement, lets the user grant the permission directly (system dialog via the existing `requestPermissions`/`onRequestPermissionsResult` pattern already used elsewhere in this activity and in `SettingsActivity`), and -- once a request has been made and the permission is still missing (denied, including "don't ask again") -- offers a one-tap fallback to switch to "trust all Wi-Fi networks" instead of leaving Keep-Alive stuck (issue #459).
- The untrusted-network prompt (#446, #450) now also fires while Wireless Debugging is already active: roaming onto a new, untrusted access point used to raise nothing until the connection eventually dropped and the silent auto re-enable block kicked in. `KeepADBService`'s network callback now checks trust on every Wi-Fi network-available/roam event regardless of the current on/off state, reusing the exact same throttled, BSSID-keyed prompt (issue #460).
- When the current network's identity can't be read at all (`KeepADBNetworkIdentity#isKnown()` false -- typically a missing/revoked `ACCESS_FINE_LOCATION` grant or disabled location service), the block is no longer swallowed silently (`outcome=skipped detail=identity_unavailable`). It now raises its own notification naming the problem, throttled the same way as the trust prompt under a fixed sentinel key, with a content intent that opens the app's permission page or the system location toggle directly depending on the likely cause (issue #460).
- Added a "Wi-Fi & Access Points" card to the main screen showing the currently connected access point (SSID, BSSID, trust status) highlighted on top, and recently observed access points from the existing `KeepADBBssidHistory` mesh observation log listed below. Access points sharing an SSID (e.g. FRITZ!Mesh repeaters) are labeled "AP x of y" so their distinct BSSIDs are visible instead of looking like duplicates. Each entry has a quick trust/untrust action wired directly to `KeepADBTrustedNetwork`, the same allowlist entry point Settings already uses -- no new source of truth was introduced, and `KeepADB` itself still never references the allowlist (#245 contract unaffected). Presentation logic (ordering, mesh grouping, trust matching, the fixed display cap) is factored into a new `KeepADBAccessPointOverview` class, unit-tested without Robolectric. `KeepADBBssidHistory` gained a read-only `getRecentObservations()` accessor for this; its stored data format is unchanged (issue #461).

### Changed
- Minor version bump (1.7.4 → 1.8.0, versionCode 97): new user-facing surfaces, not only bugfixes to existing behavior, so a Minor bump over Patch is warranted. `versionCode` skips 96 because four independently developed changes (#458, #459, #460, #461) are released together as one integrated build.

## [1.7.4] - Unreleased

### Changed
- Inverted the "Hide persistent notification" toggle's framing to "Persistent notification" (positive framing: switch ON = notification visible, switch OFF = hidden) in both the main screen and Settings. The previous negative "hide" framing read as broken/useless in the most common case (Keep-Alive active), where Android forces the foreground-service notification regardless of the setting. Only the UI binding and labels changed; the underlying preference key, its accessor names, and the Keep-Alive notification override are unchanged (issue #456).

## [1.7.3] - Unreleased

### Fixed
- Fixed a test (`KeepADBNotificationRobolectricTest.notificationShowsDisabledWaitingWhenWirelessDebuggingDropsMidDiscovery`) that claimed to cover the mid-discovery drop from #448 but never actually exercised that code path; it now drives a real discovery attempt (via the existing `KeepADBFakeNsdProbe`/`KeepADBFakeScheduler` seams plus a new `KeepADBNotification.setEndpointForTesting()` test hook) and flips Wireless Debugging off while it is still in flight. No production behavior changed (issue #453).

## [1.7.2] - Unreleased

### Fixed
- Fixed notification showing placeholder "searching" text instead of "disabled, waiting" when Wireless Debugging turns off mid-discovery while Keep-Alive is active (issue #448).

## [1.7.1] - Unreleased

### Fixed
- Fixed network trust prompt repeatedly re-firing when roaming or flapping between multiple untrusted Wi-Fi access points. The prompt suppression now maintains a bounded history of recently prompted networks across all untrusted access points rather than only remembering the single most recent one (issue #450).

## [1.7.0] - Unreleased

### Highlights
- Keep-Alive now explains why an untrusted Wi-Fi access point blocked automatic re-enabling and
  offers a one-tap way to trust it; recently blocked networks remain reviewable in Settings.

### Added
- Added a prompt notification when Keep-Alive is blocked from automatically re-enabling Wireless
  Debugging because the current Wi-Fi network or access point isn't on the trusted allowlist yet.
  The notification names the network and offers "Allow" (adds the access point to the allowlist
  and re-enables Wireless Debugging immediately, if still on that network) and "Block" (dismisses
  the prompt; nothing is trusted or blocklisted). The prompt is throttled per access point for 6
  hours to avoid repeat alerts on every heartbeat, in all 19 supported languages (issue #446).
- Added a "Recently blocked networks" view under Trusted Networks in Settings, listing access
  points that recently blocked automatic re-enable, newest first, with a per-entry "Allow" action
  to trust them retroactively (issue #446).

## [1.6.5] - 2026-09-14

### Fixed
- Fixed the endpoint notification freezing on its last "Wifi-ADB ENABLED" content when Wireless
  Debugging turns off on its own (roam, inactivity timeout, or AP loss) while Keep-Alive keeps the
  foreground service running and waiting for it to come back. Android silently ignores a cancel on
  an active foreground-service notification, so it now shows the true "Wifi-ADB DISABLED,
  Keep-Alive waiting" state instead, in all 19 supported languages. The same stale-content gap
  also affected the "Hide persistent notification" toggle and is fixed there too (issue #445).

## [1.6.4] - 2026-09-13

### Fixed
- Fixed notification freezing on placeholder "KeepADB: Endpoint searching..." when "Hide persistent notification" is active together with Keep-Alive. When Keep-Alive is active, Android enforces a foreground service notification; the notification now properly updates with the active endpoint once discovery finishes, rather than attempting a cancel that Android ignores. If Keep-Alive is inactive, the notification is cancelled and hidden as before (issue #443).

### Added
- Added "Hide persistent notification" toggle directly on MainActivity under the Keep-Alive section, making the connection between the background service and notification behavior immediately visible. Added dynamic subtext clarifying that Android enforces foreground service notifications during Keep-Alive and complete hiding is only possible via system channel settings across all 19 supported languages (issue #443).

## [1.6.3] - 2026-09-13

### Changed
- Cleaned up `settings_webhook_subtext` across all 19 localizations to remove the obsolete
  mention of USB endpoint reuse on DELETE requests, reflecting pure retry behavior on failure (issue #440).
- Cleaned up README and Fastlane descriptions to remove obsolete references to USB-ADB reachability
  reporting via webhook (issue #441).

## [1.6.2] - 2026-09-13

### Removed
- USB-ADB reachability reporting to `phone-register-server`. The app no longer reports
  USB connections/disconnections to the webhook endpoint, eliminating cross-protocol
  cleanup coordination and unused USB webhook preferences and status fields. The USB
  notification and USB->WLAN handover features remain fully intact (issue #438).

## [1.6.1] - 2026-09-13

### Changed
- The periodic re-verification of an already-cached WLAN-ADB endpoint in
  `KeepADBNotification` (#394) now uses the plain-connect
  `KeepADBEndpoint.isPortReachable()` instead of the TLS-sniff `probeAdbTlsPort()` -
  consistent with the #412 decision already applied to the mDNS discovery path. #404
  showed the TLS-sniff never actually matches genuine adbd on real devices, so it could
  never positively confirm a cached endpoint - only ever return "not reachable" and force
  a fresh rediscovery even when adbd was still there and reachable. Falling back to
  plain-connect restores the cache's actual purpose: a real, previously-working endpoint
  that answers on a periodic heartbeat tick is now confirmed and kept, avoiding an
  unnecessary mDNS rediscovery cycle. As with the mDNS path, this accepts any TCP
  responder on the cached host:port, not only genuine adbd - the same documented
  trade-off as #412/#424 (issue #435).

### Removed
- `KeepADBEndpoint.probeAdbTlsPort()`, `looksLikeAdbTlsResponse()`, and
  `PROBE_CLIENT_HELLO` - dead code once the cached-endpoint re-verification above (their
  last caller) stopped using them (issue #435).

## [1.6.0] - 2026-09-13

This is a minor release rather than a patch: the USB register-webhook contract with
`phone-register-server` changes in a way that makes a pre-1.6.0 app unable to speak correctly
with an already-updated server (see below), on top of a larger-than-usual batch of independent
fixes accumulated across 1.5.64/1.5.65.

### Fixed
- USB-ADB webhook reports carried no register-contract envelope, so `phone-register-server`
  rejected every endpoint-free USB registration and every USB deactivation with HTTP 426
  (`Endpoint-free USB events require register contract version 2`). The USB half of the
  hybrid register model was therefore inert against a contract-v2 register. `buildUsbPayload()`
  now declares `contract_version: 2` and supplies the ordering/idempotency envelope
  (`event_id`, `observed_at`) the register requires for the endpoint-free USB slot. The event id
  is derived from the reported state instead of being random, so a repeated identical report
  stays a duplicate the register can drop, while a real state change - including the transition
  from active to inactive - produces a new event the register accepts. The "nothing changed, do
  not resend" check now compares those state-derived event ids rather than whole payloads,
  because the payload additionally carries a volatile `observed_at` (issue #416).

### Removed
- The local loopback port-range "quick probe" (#314/#363/#366) that used to run alongside mDNS
  discovery as a best-effort shortcut. Three independent real-device measurements (#404) showed
  its TLS-sniff confirmation (`probeAdbTlsPort()`) never gets a matching reply from genuine
  adbd, so it never delivered an early confirmation -- only up to ~1.2s of worst-case added
  latency per connection attempt (two connect()/read() timeouts of up to 150ms each, times up to
  8 candidate ports). mDNS discovery is unaffected and is now the sole discovery path, as it
  already was in practice after the #412 repairs. `probeAdbTlsPort()` itself stays: it is still
  used by `KeepADBNotification`'s periodic re-verification of an already-cached endpoint (#394),
  which is unaffected by this removal (issue #424).

## [1.5.65] - 2026-09-13

### Fixed
- `KeepADBUsbHandover.isAutoHandoverStillPermitted()` re-checked only the trusted-network
  allowlist and the active Wi-Fi transport before the debounced automatic USB handover write --
  not the USB-WLAN handover mode itself. Switching the mode from AUTOMATIC to OFF while a
  delayed enable was still pending in the `TOGGLE_COOLDOWN_MS` window let that enable go through
  once on an otherwise still-trusted network. The guard now also re-reads the current mode at
  write time, matching the re-check the other automatic enable paths already apply to their own
  conditions (issue #383).
- `KeepADBNetwork.get(Context)`'s process-wide test singleton kept returning its first instance
  to every later caller for the rest of the JVM's lifetime, silently ignoring the `Context`
  argument. `KeepADBService.isWifiConnected()` and two `KeepADBEndpoint` methods call
  `KeepADBNetwork.get(context)` internally, so any Robolectric test exercising those methods
  instantiated the singleton incidentally, without the test author ever mentioning
  `KeepADBNetwork`. A later, unrelated test in the same JVM could then receive an instance bound
  to a foreign `Context`/`ConnectivityManager` shadow, causing intermittent, test-order-dependent
  failures (observed in ~2 of 3 full `./bin/verify` runs; issue #401). Added a shared
  `KeepADBNetworkResetRule` JUnit rule that all 20 Robolectric test classes now apply, resetting
  `KeepADBNetwork`'s singleton both before and after every test regardless of whether that test
  touches `KeepADBNetwork` directly, closing the gap structurally instead of relying on each test
  author to remember. No production code behavior changed.
- Corrected outdated security/behavior claims in `SECURITY.md`, `README.md`, and the webhook
  help text (all languages): the trusted-network allowlist has defaulted to `MODE_ALLOWLIST`
  since 1.5.5, so docs describing it as "opt-in"/"off by default" were stale — they now describe
  the allowlist as on by default with the old "all Wi-Fi networks" behavior as an explicit
  opt-out. The claim that automatic re-enable "never overrides an explicit manual OFF" is now
  phrased as a property of the current intent-tracking implementation (tested as of issue #309)
  rather than an unqualified absolute guarantee. The webhook help text no longer promises an
  unconditional `DELETE` on every shutoff — it now says the app attempts one, retrying later on
  failure, and skipping it while USB still uses the same endpoint. README's endpoint-discovery
  timing ("within 1-2 seconds") is now phrased as a typical, non-guaranteed figure rather than a
  fixed bound (issue #320).

### Removed
- Removed unused order-key constant definitions `KEY_WEBHOOK_PENDING_CLEANUP_ORDER` and
  `KEY_USB_WEBHOOK_PENDING_CLEANUP_ORDER` that were never read and risked silent drift if
  `orderKeyFor()` was refactored (issue #413).

### Added
- Added a source-based contract test pinning the statement order in
  `KeepADBTrustedNetwork.setVerifiedTrustObserverActive()` (deactivate, forget verified trust,
  then apply the requested state), following the same pattern already used elsewhere in
  `KeepADBTrustedNetworkContractTest`. The ordering is what keeps the method race-free per #354's
  own reasoning, but nothing previously pinned it, so a later reorder would have passed all unit
  tests while silently reintroducing the race (issue #375).

## [1.5.64] - 2026-09-13

### Fixed
- Clarified that the quick probe's per-candidate timeout constant is applied twice in
  `probeAdbTlsPort()` (connect and TLS-sniff read), so the actual worst-case budget per
  candidate is up to ~2x the configured value, not the value itself (issue #411).
- Investigated whether the mDNS-resolved candidate address check should adopt the same TLS-sniff
  verification issue #363 and #394 already use elsewhere, instead of only confirming that the
  host:port accepted a TCP connection. Real-device measurement for issue #404 showed the TLS
  sniff never gets a TLS-shaped response from genuine adbd, so switching the mDNS check to it
  would have removed the only working endpoint-discovery path without closing any real gap; the
  mDNS check therefore intentionally keeps its plain TCP-connect check for now (tracked as an
  open architecture question in issue #424). The three related timeout budgets for this class of
  reachability probe (quick probe, mDNS candidate verification, cached-endpoint re-verification)
  are documented together at their declaration and kept intentionally separate, since each guards
  a different call site with its own latency tolerance (issue #412).
- The byte-match fallback in `KeepADBNetwork.resolveScopeInterface()` (added for issue #403)
  handed back the first interface whose address list contained the searched-for link-local
  address, with no regard for whether that interface has anything to do with the tracked Wi-Fi
  network. A MAC-derived `fe80` link-local address can legitimately be bound to two interfaces
  at once, so "first wins" could stamp the wrong one and cause a legitimate candidate to be
  rejected. The scan is now restricted to interfaces that are up and not loopback, and an
  ambiguous match (more than one such interface claiming the identical address) is now treated
  as unresolvable instead of guessed (issue #410).
- `KeepADBNetwork.getWifiIpv4Address()` had no synchronous fallback at all, so a call made in the
  same process-startup window #390 identified (the Wi-Fi network callback is registered but its
  first delivery is still pending) always returned no address even on a connected Wi-Fi network.
  It now falls back to the same synchronous `WifiInfo` snapshot already used elsewhere, exactly
  while the tracker's callback view is not yet authoritative (issue #396).

### Added
- A test now covers the #368 FIFO backlog's migration path: legacy `StringSet` entries written by
  an app version predating #368, with the ordered shadow key absent, seeded directly into
  preferences. It proves reading them loses no entry and that a subsequent overflow still evicts
  the correct (reconstructed) oldest entry instead of growing past the bound or corrupting the
  backlog (issue #414).

### Changed
- No functional change: measured the #310 `EnableGuard` re-check (the `WifiManager`
  connection-info lookup now run inside the same `synchronized (KeepADB.class)` block as the
  `Settings.Global` write) on real hardware. Seven on-device samples of the guard call itself
  came back at 32-42 microseconds, negligible next to the existing multi-hundred-millisecond
  lock hold time of the recovery pulse it already shares the lock with. No caching or lock-scope
  reduction applied; see issue #341 for the full measurement writeup.
- Real-device measurement (Galaxy S20 FE, Android 13) of the quick probe's TLS sniff (#363)
  against genuine adbd on the actual `_adb-tls-connect` port found it never returns a TLS-shaped
  response to an unpaired client's ClientHello -- neither this app's own minimal hello nor a full
  standards-compliant one built by OpenSSL. adbd either holds the connection open until the probe
  times out or closes it with an empty reply, so the sniff currently never positively confirms a
  real endpoint; it still safely returns "no match" either way, so no incorrect endpoint has ever
  been accepted. The measured outcome (timeout / empty close / TLS-shaped match) is now logged per
  attempt so this can be observed live instead of only inferred (issue #404).

## [1.5.63] - 2026-09-13

### Fixed
- A link-local IPv6 scope mismatch could silently fall back to a scope-blind address comparison
  when the device's own network interface could not be resolved by name, quietly reopening the
  spoofing gap issue #364 had closed. The fallback is now visible as a diagnostics event, the
  device's own interface is now also resolved by scanning for the matching address when the name
  lookup fails, and the intentionally permanent scope-blind fallback on the candidate side is
  documented as such (issue #403).
- Stopping an active quick-probe scan could leave the scan thread running for up to roughly
  600ms per already-in-flight candidate before it noticed the stop request, because the previous
  connect and TLS-sniff timeouts were generous. Both are now tighter, so a stop request is
  honored noticeably sooner (issue #366).
- The pending webhook cleanup backlog evicted the newest entry on overflow instead of the oldest
  one, discarding the endpoint most likely to still be a live orphan registration while keeping
  the one most likely to be long gone. Eviction now removes the oldest entry, and pending
  cleanups are persisted in their original order so this survives an app restart (issue #368).
- The periodic re-verification of an already-registered wireless-debugging endpoint only checked
  whether the host:port still accepted a TCP connection, not whether the answering service still
  looked like adbd. A different service later taking over the same host:port would have kept
  being treated as the valid endpoint. Re-verification now uses the same TLS-sniff check already
  used when a new endpoint is first registered (issue #394).

## [1.5.62] - 2026-09-13

### Fixed
- Right after the app starts, the Wi-Fi connection check could report "no Wi-Fi" on a perfectly
  connected network: the network tracker's callback registers immediately, but the system delivers
  its first update a moment later, and that short window was already treated as a reliable "no".
  Since the check gates automatic re-enabling, the USB handover and the tile/notification state,
  the first check after a start could wrongly do nothing. The synchronous fallback is now used
  until the callback has actually reported once (review repair on issues #352/#390).
- A verification worker that could not be started at all (e.g. when the system refuses new
  threads) left endpoint verification permanently switched off for the rest of the app's run,
  because the "already running" marker was never cleared again (review repair on issue #351).

## [1.5.61] - 2026-09-13

### Fixed
- The synchronous best-effort Wi-Fi address fallback used right after app start (before the
  network callback has fired for the first time) or when the callback failed to register at all
  now also covers an IPv6-only Wi-Fi network. It used to only ever check for an IPv4 address
  (`WifiInfo` has never exposed IPv6), so a wireless-debugging endpoint on an IPv6-only network
  could be briefly rejected during that race window even though a valid address was reachable. A
  dual-stack network is unaffected -- IPv4 is still preferred exactly as before (issue #365).

## [1.5.60] - 2026-09-13

### Fixed
- The Wi-Fi endpoint address check now also compares the resolved network interface for a
  link-local (`fe80::/10`) IPv6 candidate, not just its numeric bytes. A device reachable on a
  different real interface (cellular, USB tethering, or an attacker-controlled VPN endpoint) that
  numerically collides with this device's own Wi-Fi link-local address is now rejected instead of
  being indistinguishable from the real endpoint. Our own link-local endpoint stays accepted
  whenever either side's resolved scope is unavailable, which is still routinely the case for
  addresses handed back by mDNS discovery (issue #364).

## [1.5.59] - 2026-09-13

### Fixed
- Repeated cached-endpoint re-verification triggers (the 60s heartbeat and a Wi-Fi roam callback
  can both land within a short window) no longer each start their own background worker thread
  and socket check. A verification already in flight now coalesces further triggers instead of
  running concurrently alongside it; the #315 verification token still guarantees a superseded
  check cannot mutate the cached endpoint after a newer event has already changed it (issue #351).

## [1.5.58] - 2026-09-13

### Fixed
- The endpoint address check no longer accepts a stale Wi-Fi address: once the network callback
  is registered and has actually reported the current state, a just-dropped address still handed
  out by the system's synchronous Wi-Fi snapshot is rejected as a wireless-debugging endpoint
  instead of being accepted additively. The snapshot keeps covering the two cases where the
  tracker genuinely knows nothing yet -- right after app start, before the first callback fires,
  and when callback registration failed altogether (issue #390).

## [1.5.57] - 2026-09-12

### Fixed
- The quick probe's Wi-Fi-address verification (#314) now also requires a TLS-shaped response
  before accepting a candidate port, closing a residual gap where a foreign, unrelated service
  bound to `0.0.0.0` (all interfaces) could answer on the Wi-Fi address too and be mistaken for
  adbd's listener; a plain successful TCP connect no longer suffices (issue #363).

## [1.5.56] - 2026-09-12

### Fixed
- `discover()` now releases the Wi-Fi multicast lock it holds during mDNS discovery if an
  exception is thrown after acquiring it but before the overall-timeout watchdog is armed
  (e.g. a failed background-probe thread start); previously such an exception left the lock
  held indefinitely, since the timeout that would otherwise release it never got scheduled
  (issue #359).

## [1.5.55] - 2026-09-12

### Fixed
- `setMode()` now invalidates the in-process verified-trust cache, matching what `remove()`
  already did: switching the trusted-network policy (e.g. `ALLOWLIST` -> `ALL_WIFI` ->
  `ALLOWLIST`) used to leave a stale "trusted" cache entry in place, which could let a
  masked-BSSID background reading fail open onto a rogue access point impersonating a
  previously trusted SSID instead of forcing a fresh BSSID verification (issue #353).

## [1.5.54] - 2026-09-12

### Fixed
- The Wi-Fi connectivity check no longer lets a stale, synchronous `WifiInfo` snapshot override
  the live network tracker's authoritative "not connected" answer; the snapshot is now only
  trusted as a fallback when the tracker's callback truly failed to register (issue #352).
- Resolving the currently active Wi-Fi address, when more than one eligible Wi-Fi network is
  tracked at once, is now deterministic instead of depending on unspecified map iteration order
  (issue #352).

## [1.5.53] - 2026-09-12

### Fixed
- Automatic re-enable (Keep-Alive service and USB WLAN handover) now requires an actually
  connected Wi-Fi transport in addition to the trusted-network policy; `MODE_ALL_WIFI` alone
  no longer auto-enables while Wi-Fi is disconnected in the background (issue #348).

## [1.5.52] - 2026-09-12

### Fixed
- Recovery pulses now abort on interrupted waits, rejected disable writes, or changed
  network/trust context before restoring wireless debugging, and diagnostics distinguish
  changed preconditions from newer user intent (issue #347).

## [1.5.51] - 2026-09-12

### Fixed
- USB webhook cleanup now loads the persisted WLAN registration snapshot before applying the
  cross-protocol guard after a process restart (issue #370).

## [1.5.50] - 2026-09-12

### Fixed
- Control-bearing legacy webhook URLs are rejected before they can reach the HTTP transport;
  redacted UI and log output continues to escape such input (issue #379).

## [1.5.49] - 2026-09-12

### Fixed
- Wi-Fi handover cleanup no longer treats a late loss of the old network as a loss of the still
  active new network (issue #349).
- Cross-protocol cleanup now fails closed for partially persisted peer snapshots, and successful
  registration removes equivalent legacy cleanup entries from both protocol queues (issues #369,
  #370, #377).
- Legacy pending URLs with an '@' in userinfo are sanitized completely before an outgoing retry
  (issue #377).

## [1.5.48] - 2026-09-12

### Fixed
- Pending webhook cleanup retry state is now persisted reliably, so backoff, expiry and the
  attempt limit prevent repeated network requests (issue #369).

## [1.5.47] - 2026-09-12

### Fixed
- Control characters in redacted webhook display and log output are now escaped (issue #379).

## [1.5.46] - 2026-09-12

### Fixed
- IPv4 webhook host masking now covers decimal, hexadecimal and trailing-dot notation while
  keeping DNS names visible (issue #378).

## [1.5.45] - 2026-09-12

### Fixed
- Legacy pending webhook cleanups no longer send stored URL userinfo when retried (issue #377).

## [1.5.44] - 2026-09-12

### Fixed
- USB-ADB webhook failures are now shown in the main-screen webhook status alongside the existing
  WLAN-ADB status (issue #371).

## [1.5.43] - 2026-09-12

### Fixed
- WLAN and USB webhook cleanups no longer clear a live registration from the other protocol when
  both use the same register URL (issue #370).

## [1.5.42] - 2026-09-12

### Fixed
- USB webhook deactivation with an empty URL now clears stale local and persisted registration
  state, records an explicit inactive status and notifies listeners; a genuine no-op remains a
  no-op (issue #372).

## [1.5.41] - 2026-09-12

### Fixed
- Pending register cleanups now expire, back off between attempts and stop after a bounded
  retry budget, so an unreachable old host cannot delay later register transactions indefinitely
  (issue #369).

## [1.5.40] - 2026-09-12

### Fixed
- Wi-Fi network loss now invalidates the local endpoint before queueing remote WLAN register
  cleanup; failed cleanup remains retryable and is surfaced to register-state listeners (issue #349).
## [1.5.39] - 2026-09-10

### Fixed
- Accessibility, multi-state and resource contract suites check Activity/Dialog views after
  lifecycle and layout, refresh/settings/profile action effects, widget PendingIntent clicks
  in all five states, and visible vector rendering through Robolectric (issue #325).
- Resource contracts validate compiled values and format arguments in all 18 locale buckets;
  an explicit guard covers Robolectric 4.13's Indonesian fallback and AAPT2 dump decoding.
  The local suite contains 421 tests (420 on the initial PR head, not 413). App behavior and
  version 1.5.39 / code 58 are unchanged by this test repair.

## [1.5.38] - 2026-09-10

### Fixed
- A rejected wireless-debugging setting write no longer leaves the app's remembered intent
  claiming that the requested state was applied (issue #333).
- Rapid manual OFF/ON toggles now receive only a short technical teardown gap, preserving the
  immediate manual behavior without restoring the former 1500 ms debounce (issue #335).

> `1.5.37` / version code `56` is retained as a documented gap: no matching release tag or
> Fastlane changelog is present in this repository. No release entry is inferred.

## [1.5.36] - 2026-09-09

### Fixed
- The in-flight wireless-debugging register test now waits for the actual disconnect request
  and terminal deregistration state instead of relying on request-list timing or order (issue #356).

## [1.5.35] - 2026-09-09

### Fixed
- Cached endpoint verification now releases the stopped endpoint and records the same
  Wi-Fi-disconnected discovery-skip diagnostic as the normal refresh path (issue #361).

## [1.5.34] - 2026-09-09

### Fixed
- Discovery callbacks now invalidate stale endpoint verification work at the point where an unavailable endpoint clears the cached endpoint, even if the caller already bumped the token (issue #360).

## [1.5.33] - 2026-09-09

### Changed
- Documented the Android permission boundary for reading and writing the wireless-debugging setting. The recovery-pulse exception handling remains defensive for provider-specific or future restrictions (issue #339).

## [1.5.32] - 2026-09-09

### Changed
- Simplified the successful toggle diagnostic path: after an accepted system-setting write, the outcome now depends directly on the reread state. Existing mismatch reporting is unchanged (issue #337).

## [1.5.31] - 2026-09-09

### Fixed
- App screen and settings screen now keep clear of the system bars. On Android 15 the system draws apps of this kind from edge to edge, which could put the title bar behind the clock and battery display and the lowest buttons behind the navigation bar. Title bar and content are now shifted by exactly the space the system bars occupy — including a display cutout at the side (issue #324).
- The settings screen now makes room for the on-screen keyboard: when a text field such as the webhook URL is tapped, the content moves up far enough that the field being edited stays visible instead of disappearing behind the keyboard (issue #324).

## [1.5.30] - 2026-09-09

### Fixed
- The main switch in the app now shows only whether wireless debugging is actually switched on in the Android system. Until now it stood on "ON" while the system setting was off and Keep-Alive was merely waiting to switch it back on — the app claimed a state the device did not have. The wait is now shown as a separate line of text below the switch instead (issue #318).
- Tile, home screen widget and the switch in the app now agree on what a tap means. Previously they disagreed most where it mattered: while wireless debugging was off and Keep-Alive was waiting, the tile switched it on while the widget switched it off. A tap now requests the opposite of the real system setting everywhere. The one deliberate exception stays: while wireless debugging is on but no endpoint has been found yet, a tap on the tile starts a new search instead of switching off (issue #318, keeps issue #267).
- A switch-over that was planned automatically and then dropped because the network changed in the meantime no longer leaves the "switching…" hint standing on the surfaces (issue #318).
- While a switch-over is still waiting out the internal delay of up to 1.5 seconds, all three surfaces now say so instead of continuing to show the old value (issue #318).
- A failed switch-over is now reported for what it is. So far every failure was reported as a missing permission, even when the permission was granted and only the write to the system setting was rejected (issue #318).

## [1.5.29] - 2026-09-09

### Fixed
- Webhook URLs shown in the app no longer reveal their query parameters. Only the fact that parameters exist is shown (`?***`), so a token or password passed as a parameter stays hidden even when someone is looking at the screen (issue #350).
- IPv6 addresses in a webhook URL are now hidden completely, in every notation — shortened, full, with or without an interface suffix, with or without a port. Previously only IPv4 addresses were partly masked and IPv6 hosts were shown in full (issue #350).
- Log entries now hide the same parts as the app screen. So far they showed IPv4 addresses unmasked, and an IPv6 address with an interface suffix made the redaction fail entirely (issue #350).
- A webhook URL saved by an older version of the app is cleaned up when it is read, not only when it is written. Such a stored value is also used as the target when deregistering from a previous URL, so a user name and password contained in it could previously be sent over the network. Existing installations are covered without any action by the user (issue #350).

## [1.5.28] - 2026-09-09

### Fixed
- Reconnecting to Wi-Fi now always requires a fresh verification of the access point: Android does not guarantee that the loss of the old network is reported before the new one becomes available, so automatic re-enable could briefly evaluate the new connection against the previous one's remembered trust. If the new connection's access point address was hidden from the app and its network name happened to match, wireless debugging could be switched on automatically on a network that was never checked (issue #354).
- Consequence of this fix, deliberately accepted: the convenience introduced in #270 — keeping trust while the access point address is hidden from the app in the background — no longer carries over a reconnect. After reconnecting, the network must be recognizable once (open the app or grant background location access) before automatic re-enable applies again.
- Remembered trust is no longer used at all while no Keep-Alive service is running to notice network changes. USB handover and the endpoint recovery pulse also read this state and are reachable without a running service, where a stale entry could otherwise survive any number of unnoticed network changes (issue #354).

## [1.5.27] - 2026-09-09

### Fixed
- A failed cleanup at the previous webhook URL no longer drops that registration: the app keeps a bounded retry backlog and flushes it at the next register activity, instead of persisting the new URL and leaving the old registration active on the server forever (issue #317).
- Switching the webhook URL now also deactivates the previous USB-ADB registration, which was reported to the old URL only for wireless debugging before (issue #317).
- A failed USB-ADB webhook report is recorded as a failed status and reported to the app, symmetric to the wireless-debugging path, instead of being dropped silently in the background (issue #317).
- The wireless-debugging webhook result (timestamp, URL, endpoint, status) is written in a single preferences transaction, so a crash can no longer leave a stored URL without its endpoint (issue #317).
- A queued cleanup is discarded as soon as a registration for that same URL succeeds. A cleanup for an already-absent record keeps failing (the server answers 404), so it could outlive a later successful registration at that URL and then delete or deactivate the live registration (issue #317).

## [1.5.26] - 2026-09-09

### Fixed
- Endpoint candidates are now bound to the active Wi-Fi interface: an mDNS service is only registered when its address is one currently held by this device's Wi-Fi network, instead of any loopback, link-local or otherwise "known local" address (issue #314).
- Without a determinable Wi-Fi address — for example with Wi-Fi disconnected — no endpoint is registered at all, rather than falling back to an unrelated local listener (issue #314).
- The quick port probe no longer stops at the first open loopback port: it checks the next candidates against the Wi-Fi address, so an unrelated local service can no longer shadow the real wireless-debugging listener (issue #314).

## [1.5.25] - 2026-09-09

### Fixed
- Discovery retries now use a bounded exponential backoff and stop after a finite retry budget when no endpoint can be found (issue #315).
- Cached endpoint verification now uses attempt tokens, so a stale verification thread cannot invalidate a newer discovery result for the same host and port (issue #315).
- Tile refreshes preserve an ongoing global verification; failed cache checks recheck Wi-Fi before rediscovery and stop when wireless debugging is disabled (issue #315).

## [1.5.24] - 2026-09-08

### Fixed
- The SSID fallback for automatically enabled wireless debugging now applies only to an exactly masked BSSID with previously verified trust; a missing or unknown identity discards the trust cache (issue #313).
- An unreadable or changed SSID alongside a masked BSSID also discards the cache, so returning to the earlier SSID alone no longer restores trust (issue #313).
- Losing the Wi-Fi network clears the trust cache even before foreground promotion has completed, so a masked reconnect requires fresh BSSID verification (issue #313).
- Unknown trusted-network mode values now fall back to the allowlist. Manual toggling and the explicitly selected "all Wi-Fi networks" mode are unchanged (issue #313).

## [1.5.23] - 2026-09-08

### Fixed
- Added live validation for the cleartext HTTP webhook warning in Settings so the warning appears immediately upon typing an unencrypted `http://` address before saving or toggling (issue #319).
- Stripped embedded credentials (`user:password@`) and fragments (`#...`) from webhook URLs before persisting or transmitting them, preventing accidental plaintext credential storage (issue #319).
- Masked IPv4 host octets in `MainActivity` when displaying the registered webhook URL and ensured embedded credentials are never displayed (issue #319).

## [1.5.22] - 2026-09-08

### Fixed
- Aborting an initial in-flight register POST when Wireless Debugging is turned OFF or USB is disconnected now reliably invalidates the pending operation and dispatches a cleanup transaction behind it, preventing the device from being retained as active on the register server (issue #316).
- Preserved USB profile parameters during in-flight registrations so a disconnect occurring before the initial registration finishes still delivers an inactive payload with the selected profile's metadata to the register server (issue #316).

## [1.5.21] - 2026-09-08

### Fixed
- Enabling Keep-Alive while disconnected from Wi-Fi now resets a previous manual-off intent, allowing `KeepADBService` to start in standby and automatically activate Wireless Debugging upon reconnecting to a trusted Wi-Fi network (issue #312).

## [1.5.20] - 2026-09-08

### Fixed
- Boot and package replacement recovery no longer starts `KeepADBService` when Keep-Alive is enabled but the user previously turned Wireless Debugging OFF (issue #311).
- `KeepADBService.onStartCommand` now evaluates `shouldRun` immediately after foreground promotion, cleanly stopping foreground mode and returning `START_NOT_STICKY` when the service should not run, rather than running indefinitely in the background (issue #311).

## [1.5.19] - 2026-09-08

### Fixed
- Automatic enable orders (Keep-Alive recheck, settings observer, USB handover) are now re-checked immediately before they write instead of only when they are planned, so an enable that was waiting out the 1.5 s toggle cooldown no longer switches wireless debugging on after the Wi-Fi changed, the network stopped being trusted, or Keep-Alive was switched off in the meantime (issue #310).
- Manual switching from the app, the quick-settings tile, the widget, the notification, and the USB notification's "Enable WLAN-ADB" action now takes effect immediately instead of being delayed by up to 1.5 seconds by the automatic-toggle cooldown (issue #310).
- The USB handover's automatic path and its manual notification action no longer share one internal source label, so diagnostics can tell an automatic handover apart from a user tap (issue #310).

## [1.5.18] - 2026-09-08

### Fixed
- Recovery pulse now re-checks the current toggle intent inside the same lock as each of its two writes, so a manual tap can no longer be overwritten by an already-superseded pulse (issue #309).
- A rejected `Settings.Global` write is no longer reported as a successful toggle and is no longer booked as an applied change (issue #309).
- The endpoint recovery-pulse cooldown now uses the monotonic clock instead of wall-clock time, so a clock or time-zone change can no longer suppress or retrigger recovery pulses (issue #309).

## [1.5.17] - 2026-09-08

### Fixed
- Bound `KeepADBUsbNotification` to the per-app locale via `KeepADBLocaleHelper.wrapContext` on Android < 33 (issue #323).
- Refreshed active USB notifications immediately when switching app language in Settings (issue #323).
- Replaced hardcoded colon concatenation in accessibility descriptions for language and USB handover mode with localized formatted strings across all 19 locales (issue #323).

## [1.5.16] - 2026-09-08

### Fixed
- Made trusted networks, profile selection, and profile edit dialogs scrollable to prevent clipping with many entries or large accessibility font scaling (issue #322).
- Added contextual TalkBack content descriptions to delete and edit action buttons in trusted network and host profile lists (issue #322).
- Preserved user drafts in the issue report and profile edit dialogs across screen orientation changes and activity recreations (issue #322).
- Prevented truncation of the issue report privacy notice by displaying full descriptive text (issue #322).

## [1.5.15] - 2026-09-08

### Fixed
- Added polite accessibility live regions to dynamic status and error texts so TalkBack announces state updates dynamically (issue #321).
- Improved color contrast for `link_red` (WCAG AA >= 4.5:1 text contrast) and `border_red` (WCAG 1.4.11 >= 3.0:1 non-text boundary contrast) against dark panels (issue #321).
- Expanded the touch target size of the HohnePeople website link in Settings to meet the 48x48 dp accessibility minimum (issue #321).

## [1.5.14] - 2026-09-08

### Changed
- Unified CI and release workflows: restricted documentation triggers, added `check-i18n` gate parity, unified release build to JDK 17, and added tag and changelog consistency checks (issue #327).

## [1.5.13] - 2026-09-08

### Added
- Added failure-injection support to `KeepADBFakeSettingsGateway` and introduced a package-private `HttpTransport` seam in `KeepADBRegisterClient` for deterministic test coverage of network errors and write failures (issue #326).

## [1.5.12] - 2026-09-08

### Fixed
- The webhook status now distinguishes never reported, successful, deregistered, and failed
  reports, with failed report results persisted for the main-screen status (issue #306).

## [1.5.11] - 2026-09-08

### Fixed
- The webhook URL draft now survives settings rotation and normal activity recreation without
  saving, enabling, disabling, or resetting the configured webhook state (issue #307).

## [1.5.10] - 2026-09-08

### Fixed
- The main-screen webhook status now observes reports before refreshing the cached endpoint,
  so a successful report updates the displayed endpoint and timestamp immediately.

## [1.5.9] - 2026-09-07

### Documentation
- Synchronized the release-signing and installation documentation with the current candidate
  version and the latest published release. No user-facing behavior change.

## [1.5.8] - 2026-09-07

### Changed
- Added an injectable `KeepADBWifiProbe` test-only seam to `KeepADBNetwork` (matching the existing
  `KeepADBNsdProbe`/`KeepADBScheduler` pattern) plus `KeepADBNotification.hasActiveDiscoveryAttemptForTesting()`/
  `resetForTesting()`, and migrated one example test (`KeepADBWifiGatedDiscoveryBehaviorTest`) from
  source-content contract checking to a real Robolectric-driven behavioral test of the #296 Wi-Fi
  discovery gate. Production code always falls through to the real transport-capability check;
  the existing `KeepADBWifiGatedDiscoveryContractTest`/`KeepADBNetworkContractTest` contract tests
  stay in place unmodified as a fast regression guard (issue #303, entry step; no other contract
  tests migrated yet, no production behavior change).

## [1.5.7] - 2026-09-07

### Fixed
- Discovery retry and the recovery pulse no longer keep hammering while Wi-Fi is disconnected.
  `KeepADBNotification.refreshInternal()` now checks the active Wi-Fi connection state
  (`KeepADBService.isWifiConnected()`) before starting discovery, `scheduleRetryLocked()` aborts
  its 2s/5s backoff retry chain once Wi-Fi drops instead of retrying unbounded, and
  `KeepADBEndpoint.maybeSendRecoveryPulse()` now also checks the actual Wi-Fi transport in
  addition to the existing trusted-network allowlist check. This also covers a service restart
  (process kill, reboot) while Wi-Fi is already off, which previously started a doomed discovery
  attempt right away. The event-driven reconnect (#22/#192) and mesh-roam re-verification
  (#276/#285) paths are unaffected (issue #296).

## [1.5.6] - 2026-09-07

### Changed
- Added `org.robolectric:robolectric:4.13` and `androidx.test:core:1.6.1` as `testImplementation`
  dependencies (test-scope only; runtime/release code stays dependency-free per issue #251) and
  migrated one contract test to drive `KeepADBNotification`/`KeepADBService` against real,
  Robolectric-shadowed `NotificationManager`/`ConnectivityManager` instances instead of parsing
  source as text. `android.useAndroidX=true` is required for `androidx.test:core` and is likewise
  test-scope only (issue #286, entry step; no other tests migrated yet).

## [1.5.5] - 2026-09-07

### Changed
- Trusted networks now default to allowlist-active on both new and existing installations
  (previously off, trusting every Wi-Fi network by default). Existing installations are not
  migrated specially -- the new default applies uniformly, so Wireless Debugging auto-enable
  may be blocked until at least one network is added to the allowlist (issue #260).

### Fixed
- The persistent notification no longer shows a stale/dead endpoint after a same-SSID mesh
  Wi-Fi roam (new BSSID, same Network object), which fires neither `onAvailable()` nor
  `onLost()` on the registered network callback; it now re-verifies the cached endpoint on
  `onCapabilitiesChanged()` (throttled to once per 5s), matching the Quick Settings Tile's
  behaviour instead of lagging behind it until the next 60s heartbeat (issue #276).
- Shortened the trusted-network management button label to "Manage whitelist" / "Whitelist
  verwalten" across all supported languages (issue #263).
- Resolved a test-only race in `KeepADBUsbRegisterClientTest` that could intermittently fail
  under CI load without any change to the tested production logic (issue #283).

## [1.5.4] - 2026-09-07

### Fixed
- `KeepADBNetworkIdentity` now treats the platform's `UNKNOWN_SSID` placeholder (BSSID known,
  SSID unreadable at query time) as no SSID instead of a real one, so it no longer files
  BSSID-history observations or mesh-add labels under the literal placeholder string
  (issue #269).

## [1.5.3] - 2026-09-07

### Fixed
- The Quick Settings Tile no longer shows the misleading "Disconnected" subtitle while
  Wireless Debugging is actually on (or Keep-Alive is still waiting to turn it back on) and a
  fresh endpoint is being searched for; it now shows a "Searching…" transitional state instead
  (issue #267, criterion 1).
- Tapping the tile while it is in that searching/`ENABLED_DISCONNECTED` state now retries
  discovery/reconnect instead of reading as "currently off" and switching Wireless Debugging
  off; this now also covers the case where Wireless Debugging is actually off and Keep-Alive is
  merely waiting, which previously stayed a no-op (issue #267, criterion 2).
- Briefly opening and closing the Quick Settings panel no longer aborts an in-flight endpoint
  discovery: `onStopListening()` now only schedules the discovery cancellation after a grace
  period, which `onStartListening()` cancels if the panel is reopened in time (issue #267,
  criterion 3).

## [1.5.2] - 2026-09-07

### Added
- Trusted networks now handle Wi-Fi mesh setups: the app keeps a local, size-bounded history of
  which BSSIDs have been seen broadcasting which SSID (capped at 8 BSSIDs per SSID, oldest
  evicted first), and after adding the current network offers to add any other already-seen
  BSSIDs of the same SSID in one step. BSSID stays the sole trust comparison key -- no SSID is
  ever trusted on its own -- and this history is never sent to the webhook/register-sync
  endpoint (issue #266).

## [1.5.1] - 2026-09-06

### Changed
- The trusted-network "Add current network" button now toggles to "Remove current network"
  when the currently connected Wi-Fi is already in the allowlist, instead of showing the same
  "Added" confirmation again (issue #262).
- The trusted-network management dialog now shows each entry's BSSID under its label, so it's
  visible which physical access point a listed entry actually matches (issue #264).

## [1.5.0] - 2026-09-06

Retrospective entry for a batch of 9 issues (#245–#253) merged in PR #254 without a version
bump or changelog entry at the time (see issue #257). Grouped here by theme rather than
individually, since they landed together.

### Added
- An opt-in trusted-network allowlist for Keep-Alive: automatic re-enable (service recheck,
  content-observer recovery, endpoint recovery pulse, and automatic USB→WLAN-ADB handover) can
  be gated on the current Wi-Fi network's identity (BSSID) matching a user-added entry; manual
  toggling is never gated. `ACCESS_FINE_LOCATION`/`ACCESS_COARSE_LOCATION` are requested only
  when the user turns the allowlist on, with an in-app rationale (issue #245).
- `CONTRIBUTING.md`, `SECURITY.md` (with private vulnerability reporting), and issue/PR
  templates (issue #253).

### Changed
- CI now runs on every push and pull request instead of only on manual dispatch, and includes a
  release-build (R8) step (issue #246).
- Cleartext-HTTP scope is documented and narrowed to the webhook use case; the app warns
  in-app when a configured webhook URL is `http://` (issue #247).
- Active-network detection no longer uses the deprecated
  `ConnectivityManager.getAllNetworks()`; a new `KeepADBNetwork` tracker uses two
  `NetworkCallback` registrations (Wi-Fi-scoped and default-route) instead, API 30-compatible
  (issue #250).
- Release builds now enable R8 minification and resource shrinking (issue #251).

### Security
- Android backup and device-to-device transfer are disabled entirely (`allowBackup="false"`)
  instead of maintaining a growing per-key exclusion list (issue #252).
- The trusted-network check now also treats the all-zero BSSID `00:00:00:00:00:00` (reported by
  some devices while not associated with any access point) as an unknown identity, so it can
  neither be stored as an allowlist entry nor match one later — closing a fail-open path in
  which every disconnected state would have counted as trusted.

### Testing
- Added deterministic tests for the toggle debounce/generation-token logic and endpoint
  discovery lifecycle, using hand-rolled fakes (issue #249).

## [1.4.6] - 2026-09-06

### Changed
- Internal refactor: extracted `KeepADB`'s toggle-state decision core (debounce, intent tokens,
  recovery pulses, user-disabled tracking) into a platform-independent `KeepADBToggleState`, and
  the notification/widget/service UI refresh fan-out into an explicit `KeepADBSurfaceRefresher`
  boundary, alongside the existing `Settings.Global`/scheduler boundaries. State transitions are
  now unit-testable without any Android framework dependency. No user-visible behavior change
  (issue #248).

## [1.4.5] - 2026-09-03

### Added
- Optional "Keep display on while KeepADB is in the foreground" setting (default off, issue #224).
  When enabled, the screen only stays on while the app is open; leaving the app or disabling the
  setting releases the screen-on flag again.
- The main screen shows a "Set up webhook" button instead of an empty panel when no webhook is
  configured or enabled; tapping it opens Settings scrolled and focused on the webhook section
  (issue #232).

### Changed
- The security advice banner on the main screen is readable again: dark amber surface with a drawn
  warning icon instead of white text and a yellow emoji on a yellow background (issue #228).
- The banner now carries the full security advice — it merges the former banner sentence and the
  separate "Security & Network Advice" section from Settings into one text, translated into all 19
  supported languages. It scrolls with the page instead of occupying the top of the screen
  permanently, and its dismiss button meets the 48 dp touch-target minimum.

### Removed
- The separate "Security & Network Advice" section in Settings; its content now lives in the
  main-screen banner. All other settings are unchanged, including the switch that shows or hides
  the banner.

### Documentation
- Renamed the canonical local project directory to `keepadb` and synchronized the local
  project registrations; the Android package and application identity remain unchanged.
- Backfilled the previously incomplete Fastlane "what's new" changelogs for all past versionCodes,
  and added a contract test requiring a changelog entry for the current versionCode (issue #229).
- `./bin/gradlew` now sets `JAVA_HOME` to JDK 17 before delegating to the real Gradle wrapper, so
  direct Gradle invocations no longer depend on the system default JDK (issue #230).
- `./bin/check-i18n` now allows an untranslated-looking value per language instead of per key. A
  loanword such as "Webhook" can stay verbatim in the 16 languages that keep it, while the same
  string copied into Hindi or Korean — which transliterate it — is still reported as a finding
  (issue #236).
- `./bin/check-i18n` now also parses `<plurals>` and `<string-array>` entries instead of only
  `<string>`, automatically skips `translatable="false"` reference keys, and reports orphaned
  `ALLOWLIST` entries that no longer suppress a finding (issue #237).
- Documented the detection limits of `./bin/check-i18n`: it proves the absence of an exact
  word-for-word copy, not that a translation is correct, complete, or in the right language. A
  partial translation with a leftover English fragment or text in the wrong target language both
  pass silently. A prototyped heuristic for wrong-language detection was evaluated and rejected as
  too noisy (issue #238).

### Fixed
- The advice banner toggle in Settings now updates MainActivity live; the banner's visibility is
  re-read on every resume instead of requiring an app restart (issue #226).
- The German Settings heading for the screen options section now reads "Bildschirm" instead of the
  untranslated English "Display" (issue #236).
- The security & network advice toggle panel in Settings is missing its panel background and now
  has a visible border like every other Settings panel (issue #240).

## [1.4.4] - 2026-09-02

### Changed
- The Settings feedback entry now opens the public `hohnepeople.de/keepadb/feedback` page instead
  of a prefilled GitHub issue; the app no longer links to `github.com/.../issues/new` from the
  normal user flow.
- Sharing or copying the editable, privacy-safe report draft remains available as a separate
  action so users without a GitHub account can still hand over a report.

### Fixed
- Keep-Alive now restarts after a KeepADB app update and can restore Wireless Debugging without
  requiring the user to open the app.

### Documentation
- Historical release note: release and signing documentation distinguished the published `v1.4.3`
  from the then-current `1.4.4` development snapshot; `v1.4.4` was subsequently published.

## [1.4.3] - 2026-08-30

### Added
- Optional GitHub issue reporting from Settings with a prefilled, editable issue template and placeholders for additional user notes.
- An explicit opt-in for including redacted diagnostic data; the complete draft is shown to the user before the external GitHub page is opened.
- Localized issue-reporting texts for all 19 supported languages without hardcoded visible literals.

### Changed
- The report dialog now keeps the editable draft in a compact, scrollable preview with visible actions and readable section breaks.
- Opening GitHub remains an explicit user action; no issue or diagnostic data is uploaded automatically by the app.

## [1.4.2] - Retrospective (not published)

### Added
- Resource contract coverage for locale key parity, format arguments, and visible UI literals.

## [1.4.1] - Retrospective (not published)

### Added
- Distinct app, widget, and Quick Settings states for off, missing permission, disconnected, and connected conditions.
- Fresh-process endpoint discovery from the normal Quick Settings Tile without Keep-Alive.
- Version and version code display in Settings, read from installed package metadata.

### Fixed
- Activity, widget, and Tile now refresh after asynchronous endpoint discovery.
- Tile-owned discovery is cancelled or invalidated at the end of the Tile lifecycle, preventing stale notification, register, and recovery side effects.
- Keep-Alive survives reboot, Wi-Fi AP changes, and temporary connection drops more reliably.

### Changed
- Settings sections now follow the product order from language and security through version information.

### Versioning note
- These entries preserve historical issue-version decisions. The intermediate bumps below were not
  published as separate tags or releases and must not be retroactively renumbered to normalize the
  old classification, because later version codes and metadata refer to this history.

## Retrospective issue version history

- `1.2.1` — #192: Keep-Alive remains active across reboot, Wi-Fi AP changes, and temporary connection drops.
- `1.3.0` — #193: App, widget, and Quick Settings Tile distinguish all operational states.
- `1.3.1` — #196: Fresh-process Tile discovery starts without Keep-Alive.
- `1.3.2` — #197: All UI surfaces refresh after asynchronous endpoint discovery.
- `1.3.3` — #198: Tile discovery uses the normal Tile lifecycle in fresh processes.
- `1.3.4` — #200: Tile-owned discovery cannot publish stale effects after lifecycle end.
- `1.4.0` — #203: Settings displays the installed app version and version code.
- `1.4.1` — #204: Settings sections follow the defined product order.
- `1.4.2` — #205: Localization resource and hard-coded literal audit contracts.
- `1.4.3` — #213: Optional, localized GitHub issue reporting with an editable preview and redacted opt-in diagnostics.

## [1.2.0] - 2026-08-29

### Added
- Optional USB-ADB notification with named, editable host profiles.
- Manual or automatic USB-to-WLAN-ADB handover, disabled by default.
- Structured, redacted recovery diagnostics that can be exported from Settings.
- Battery-optimization guidance when Android may restrict Keep-Alive.
- Direct notification action for turning off WLAN-ADB.

### Changed
- USB host-profile registration now works alongside WLAN-ADB registration and survives process restarts.
- USB notifications can be shown independently of host-profile details.
- USB-to-WLAN handover now preserves a deliberate manual OFF state and handles reconnect edge cases more safely.
- Webhook diagnostics now redact URL paths, credentials, and query parameters consistently.
- Webhook documentation now explains the optional USB device and profile data precisely.

## [1.1.0] - 2026-08-23

### Added
- Optional suppression of the persistent status notification.
- In-app and README security guidance for using Wireless Debugging safely.
- Upstream Fastlane metadata for F-Droid and other compatible catalog tools.

### Changed
- Notification titles now communicate the Wifi-ADB state more clearly without duplicating endpoint details.
- Release APKs now use a stable upstream signing identity and an unsigned Gradle build prepared for reproducibility verification.

## [1.0.0] - 2026-08-21

### Added
- **Triple Interface**:
  - Clean, dedicated Activity UI with real-time status and keep-alive toggle.
  - Quick Settings Tile (`KeepADBTileService`) for instant 1-tap toggling directly from the notification shade.
  - Home Screen Widget (`KeepADBWidget`) with live status feedback.
- **First-Time Setup Assistance**:
  - In-app guided setup instructions displaying the exact `adb shell pm grant` command required for `WRITE_SECURE_SETTINGS`.
- **Keep-Alive Foreground Service**:
  - Persistent background watchdog (`KeepADBService`) that automatically restores Wireless Debugging on network drops, Wi-Fi reconnects, AP roaming, and device boot (`BootReceiver`).
- **High-Speed Endpoint & Port Discovery**:
  - Batched non-blocking NIO loopback scanner resolving active `adbd` ports in under 200 milliseconds.
  - mDNS Network Service Discovery (`NsdManager`) fallback.
  - Ongoing notification with quick status display and connection string (`Port <port> @ <ip>`).
  - Full compatibility with local VPNs and overlay networks (e.g. Tailscale).
- **Central Settings Screen**:
  - Dedicated settings screen for language selection and optional custom webhook sync configuration.
- **Multi-Language Support (19 Languages)**:
  - Full localization for English (default), German, Spanish, French, Portuguese, Italian, Dutch, Polish, Ukrainian, Russian, Turkish, Arabic, Hindi, Simplified Chinese, Traditional Chinese, Japanese, Korean, Indonesian, and Vietnamese.
  - In-app language picker and native Android 13+ Per-App Language Preferences (`locales_config.xml`).
  - Native Right-to-Left (RTL) layout support.
- **Adaptive Icon & CI Design System**:
  - Native adaptive icon (Terminal Prompt + Wi-Fi Broadcast) with Android 13+ Material You monochrome support.
  - Cohesive Dark/Red/Yellow design system with native system typography and distinct touch-feedback states.
- **Open Source & Release Infrastructure**:
  - GNU Affero General Public License v3.0, or (at your option) any later version (`LICENSE`).
  - Automated GitHub Actions CI workflow for build validation and lint checks.
  - Automated GitHub Actions release workflow for publishing APK artifacts on version tags (`v*`).
- **Privacy & Security**:
  - 100% native AOSP framework, zero 3rd-party runtime dependencies, zero analytics or telemetry (< 350 KB APK).
  - Optional custom register/webhook sync endpoint (disabled by default).
