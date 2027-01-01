# Warning display state (#826)

The stable base IDs in `KeepADBWarningState.Reason` represent the existing warning
conditions; `reset_key_stored` (#1268) and `pairing_timeout_off` (#1120), both on the
"less secure" card (closable and mutable), are the newest. `KeepADBHomeWarnings.evaluate()` and
`reasons()` remain pure evaluations. The latter
also records operational causes while their display is suppressed by a system permission or a
paused card. Suppression therefore does not end an episode.

`warnings_v1_state` stores schema 1, canonical observed and acknowledged signatures per card,
and explicitly muted reasons. All display-state changes go through the same storage monitor.
Tapping "Hide" in the open details (the X up to 1.18.0) covers only the displayed snapshot, intersected with the causes that remain
active. When a cause goes away, its acknowledgement is removed without showing the other causes
again. A later return is unacknowledged. Mutes are independent and persist while inactive. Reset
removes only mutes and acknowledgements for those reasons. System and Force reasons are rejected at
both mute boundaries.

A missing grant, Force mode and a fixed port that failed to close can be neither muted nor
dismissed (#1466). Versions up to 1.18.0 could store a dismissal for the first two; `observe()`
clears it, and `force_dismissed_episode` is no longer read. Home shows every visible card;
`HomeWarningSelection` orders them, and "all Wi-Fi networks" lifts the "less secure" card to the
place behind Force mode.

For each reason, an additive `reason_episode_<id>` token records its observed display episode.
When it goes away and returns, the token changes. Hide, Undo, and mute feedback compare the displayed
token with the current one; matching reason IDs alone is not enough. Feedback retains its tokens
through rotation. The feedback bar goes away by itself after 10 seconds, or after the longer time
Android recommends for the user's accessibility settings (#889); the card stays closed. An update adds missing tokens without deleting valid saved acknowledgements or
mutes.

A second additive token, `reason_announced_<id>` (#1464), holds the last episode a screen reader
spoke: a copy of `reason_episode_<id>`, or of `warnings_force_episode` for Force mode. It is written
in the background and only when the announcement goes out, so what nobody could hear is still spoken
in a later process, and an unchanged warning stays silent after Android ended the app. There is one
token per reason at most. It never affects what is shown, acknowledged or muted, and it never
creates `warnings_v1_state`, so the first-start checks see no new key. While the stored state is
unusable, each reason is spoken once per process instead.

Two rows of Home are no reasons (#1466): the open fixed TCP port and the current network being
unknown or blocked (`KeepADBWarningState.Live`). `KeepADBHomeWarnings.live()` reads them at each
observation. They can be neither muted nor dismissed and do not count in the header triangle. The
network row needs a connected Wi-Fi and either Keep-Alive or Wifi-ADB switched on; a missing grant,
an unreadable network and Force mode have their own warnings and silence it. The only thing stored
is `live_announced_<id>`, set when a screen reader spoke the running episode and removed by the
first observation without the cause. Older versions ignore it. Its value is a fresh random salt and
the SHA-256 of that salt with the access point (or the Wi-Fi name, if only that is readable), or
with the open port and its boot. Another unknown network is therefore spoken even when nothing
observed the change, and the state never holds a network name or address in plain text.

The system-warning cause reads only the permission and the existing guarded Settings value. It
does not query an endpoint monitor while holding the display monitor; endpoint callbacks that run
synchronously on the UI thread may render warnings in turn.

Enabling Force mode atomically saves a new `warnings_force_episode` token with `force_state`.
`warnings_force_fingerprint` contains its SHA-256 fingerprint. Rebinding the state keeps the
episode; an unknown change by an older app conservatively creates a new episode once. An active
session without warning keys is also shown once. Time bases are never used as episode IDs. The
monitor serializes Force writes with display snapshots. Actual Force transitions still update
surfaces only after releasing the monitor; expiry checks and protection rules remain in effect.

Unknown schemas, corrupt stored values, and unknown reason IDs are preserved and treated as an
unacknowledged, unmuted display state. They cannot hide critical warnings. Failed commits do not
report a successful close. The new keys are in the existing preferences excluded from backup.
Older apps ignore them. Actual protection and Force parameters are not deleted.

Preference setters, service sync, heartbeat and network paths, Force transitions, Activity resume,
and permission results observe causes even while the home screen is closed. A completely
unobserved external off/on change while the app is stopped cannot be reconstructed from an
identical snapshot; no additional polling infrastructure is added.

Verification remains the integrator's responsibility. It includes `./bin/verify`, sensitivity
counter-checks for signature intersection, critical mute IDs, and Force tokens, plus the authorized
tablet/Fire 7 matrix. The matrix covers portrait and landscape, 100% and 200% font scale, long
translations, night mode, and real keyboard/TalkBack order, including cards with duplicate IDs.
New unit tests use real setters, preferences, and Force drivers. Activity tests exercise X, Undo,
triangle, Check, mute reversal, recreation, and Settings focus.

## Collapsed rows (#963)

Each home warning and the Force panel is one compact row; its info control opens the explanation.
A tap on the row does the same for touch, but only the info control is a button for TalkBack, a
keyboard or a remote (#1466).
Whether a warning is open is held in memory by `MainActivity` only: it is neither stored nor part
of the display state above, survives the periodic refresh and a rotation (saved instance state),
and is dropped when the warning is no longer shown, so one that closes, is muted or resolves and
later returns starts collapsed. Opening or closing a row never acknowledges anything.
