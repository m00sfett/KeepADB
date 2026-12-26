# Contributing to KeepADB

Thank you for your interest. Before changing permissions, network behavior, notifications, or
Keep-Alive, also read the [security policy](SECURITY.md).

## Where to put Java code

The root package (`de.hohnepeople.keepadb`) connects Android entry points to
the state they share. Keep manifest component names stable. Shortcuts, widgets,
tiles, Tasker hosts and pending intents can refer to them across upgrades.

- Route Wifi-ADB changes through `KeepADB`. Keep timer, force mode, profiles,
  service callbacks and network checks close to the same write guard. Moving
  them separately could expose intermediate state or change the order of checks.
- Keep trust decisions with network identity and storage. Preferences, migrations
  and backup code share persisted keys. Export can discard orphaned fields while
  import must report inconsistent input.
- Keep webhook transport, retry and pending cleanup details package-private.
  They share transaction state. Route diagnostics through the debug gate.
- Keep screen navigation, permission results and widget updates with their
  Android callers. Share narrow UI operations such as `ReviewTargetFocus`
  while each screen chooses its target and scroll order.
- Keep the pairing protocol in `selfpair`. Android service lifecycle, fixed-port
  controls and permission handling stay in the root package.

A new package should hide implementation details behind a small API. Check
which callers would need public access and whether the package would depend
back on its callers. Keep the existing boundary if moving code would expose
mutable internals or introduce a cycle. The two examples below show how to
separate adapters and pure formatting from their callers.

For a move, compare dependencies and public declarations before and after.
Move implementation tests with the code and keep integration tests with their
callers. Check source paths, reflection, resources and build scripts as well
as imports. Keep behavior changes separate. Run `./bin/verify`, exercise the
affected Android paths and check upgrades if stored or external names change.

## Endpoint discovery boundary

Only `KeepADBEndpoint` uses `endpoint.discovery` in production. It owns callbacks,
timeouts, cancellation and lock lifetime. The package wraps Android NSD and multicast
locks behind two interfaces and creates them through `DiscoveryAdapters`. Keep concrete
adapters package-private and dependencies one-way. The shared scheduler and port
fallback stay outside this package. Keep coordinator fakes beside their root-package tests.

## Privacy formatting boundary

The `privacy` package formats text only. Keep it independent of app state, Android
components and transport code. Use `KeepADBAddressMask` for hosts, endpoints and
BSSIDs. Pass the current privacy mode to `KeepADBUrlRedaction.forDisplay` for UI
text and use `forWebhookLog` for webhook logs, which must omit paths and queries.
Keep parsers, masking primitives and legacy overloads inside this package. Test
these rules there and test preference and UI integration alongside their callers.

## Development environment

The standard local verification requires:

- JDK 17
- Android SDK Platform 35
- Android SDK Build Tools 35.0.0
- Android 11 or newer as the minimum target (minSdk 30)

The app is built with Java 17, compileSdk 35, and targetSdk 35. Use `./bin/gradlew` for Gradle
commands; the wrapper selects JDK 17 unless `JAVA_HOME` has already been explicitly set.

## Local verification

Run the full project gate before opening a pull request:

~~~sh
./bin/verify
~~~

The script runs `git diff --check`, translation checks with `bin/check-i18n`, unit tests, lint,
debug and release builds, and debug/release markers in the generated APKs.

Individual steps can be run with the wrapper:

~~~sh
./bin/gradlew testDebugUnitTest
./bin/gradlew lintDebug
./bin/gradlew assembleDebug
python3 bin/check-i18n
~~~

## Device tests

Before you toggle `adb_wifi_enabled` from a shell to measure adbd behavior, turn **Keep-Alive
off in the app** and stop any running timer or force mode. `am force-stop` is not enough: while the
KeepADB Quick Settings tile is added, SystemUI binds the tile service again, the process restarts,
and with Keep-Alive still on the service starts and switches “Wireless debugging” back on. This is
intended. Every service start goes through `KeepADBService.shouldRun()`, which requires Keep-Alive
or an active timer (or a fixed TCP port that may still be open, #1069), so with Keep-Alive off
the tile binding cannot start it (#1073).
One exception: if the process dies during **Restart Wifi-ADB**, the next process start finishes
that restart's "on" within one minute (`KeepADBRestart.RESUME_WINDOW_MS`). Wait a minute after a
restart before you start measuring.

The `keystoretest/` module is a separate spike APK (#1075) that checks Android Keystore signing for
the fixed-port key planned in #1069 on a real device. It is never part of the regular build, CI, a
release or F-Droid; Gradle includes it only on request:
`./bin/gradlew -PkeystoreTest :keystoretest:assembleDebug`. Uninstall it after the test, because it
leaves test keys in the device's Keystore.

## Runtime and test dependencies

**The shipped app has no third-party runtime dependencies.** The only third-party libraries in
`app/build.gradle` are under `testImplementation`: JUnit, Robolectric, and `androidx.test:core`.
They are used for tests and are not included in the release app.

Tests in `app/src/test/java` include both Android-free unit tests and Robolectric tests with
Android resources. Contract tests protect invariants in the manifest, resources, and call paths.
Change a check deliberately when its contract really changes; do not remove an assertion merely
because an implementation no longer satisfies it.

## Code conventions

- Add runtime dependencies to the app code only when there is a justified need; use the existing
  JUnit and Robolectric support for tests.
- Add or update checks under `app/src/test/java/de/hohnepeople/keepadb`. Contract tests protect
  manifest, resource, and call-path rules; remove an assertion only when the checked contract has
  deliberately changed.
- `KeepADB.java` contains shared state, generation tokens, and locks. Changes to these paths
  should explain the required ordering and synchronization next to the code.

## Translations and visible text

KeepADB has 29 language variants. Add new text to `app/src/main/res/values/strings.xml` first,
then translate it in every existing `values-*/strings.xml` file.
`KeepADBResourceContractTest` checks key sets; `bin/check-i18n` reports strings copied
word-for-word from the English reference value. Identical brand or technical terms are allowed
only with a justified exception in the script's allowlist.

## CI and release toolchain

`.github/workflows/ci.yml` runs automatically for changes to `master`, for pull requests, and
manually through `workflow_dispatch`. The workflow uses JDK 17, Android Platform 35, Build Tools
35.0.0, and runs `./bin/verify`.

Merge through a PR with the full GitHub Actions check on an up-to-date branch. Avoid
CI skip directives. Tag a reviewed commit on protected master. Check the exact tag, commit
and workflow revision before approving the `release` environment. A separate runner signs
the unsigned build after approval. Keep signing secrets scoped to that environment when
provisioning credentials. An approval gate alone cannot protect repository-level secrets
from other workflows. Only the publication job receives write access. It checks the APK
and checksum digests by release ID before and after publishing. Only the release job
may edit its draft during publication. Require full commit pins in repository Actions
settings to block legacy jobs using floating action tags.

Before creating a tag, the authorized maintainer must verify the reviewed master commit,
release metadata and increasing version code. An invalid version tag blocks publication.
Keep the tag. Establish whether any build was distributed using release records and both
distribution channels. If none was, a reviewed PR may explicitly exclude that exact tag
and object ID with evidence and a regression test. Preserve the highest distributed
version code in every case. Never skip malformed tags automatically.

Approve within 30 days or the unsigned artifact may expire. For an expired artifact,
failed job or timeout, first check releases and drafts by tag and ID. If published,
compare both digests and stop. If a partial draft exists, preserve the evidence and
obtain explicit approval to remove only that draft, keeping its tag. Once no release
or draft exists, rerun the entire current workflow with fresh approval. Never move a
tag, replace published assets or rerun a legacy workflow.

The separate release workflow is triggered by tags prefixed with `v`. Its build and signing path
uses JDK 21; signing invokes `apksigner` from Android Build Tools 34.0.0. That apksigner version
is part of the signing path and does not replace the app project's Build Tools 35.0.0 setting.
Before upload, `bin/check-variant-labels --release` checks package, label and debuggable state of
the signed APK that gets published. `bin/check-release-apk <tag>` verifies the signature with
Build Tools 34.0.0 and requires the single GitHub signing certificate pinned from v1.17.5 and
v1.17.6. Review any key rotation separately. The APK version name must match the full tag
without `v`, and its version code must match the tagged build file and exceed the codes of
all other stable, beta and RC tags in the full checkout. Only runs using this workflow share
the publication queue and block republishing an older tag after a newer build. Before rollout,
confirm that no earlier release runs are pending or running. Do not rerun workflows from
before these checks were introduced, even to retry a failed upload. The workflow
refreshes tags before checking the APK and confirms the release tag still points to the
checkout. Protect release tags against deletion and modification. A tag deleted before
checkout cannot contribute to the version comparison. These checks cover GitHub APKs only.

A successful local build or CI run alone does not prove that two independently signed store artifacts
are byte-identical. A tag prefixed with `v` can trigger the real release workflow; create or push
one only after explicit release approval. A release publishes artifacts and starts the planned
F-Droid path.

The GitHub release notes come from `CHANGELOG.md`: `bin/release-notes <tag>` collects every
section newer than the previous release tag (for a beta the previous beta, RC, or stable tag;
for `-rc.1` and a stable release the previous stable tag; for `-rc.N` with `N > 1` the previous
RC of the same base version) and the workflow publishes that text. Notes above
GitHub's size limit shorten the oldest sections to the first sentence of each entry. Run it
locally before tagging to preview the notes.

## Documentation check before a stable release

Store metadata and documentation ship with the release tag, so fix drift before tagging, not after.
Check each point against the code of the release commit. For steps 1 and 2, start with
`en-US` and update every locale in `fastlane/metadata/android/` before tagging. Match the app
languages (Android `in` maps to `id`, `tl` maps to `fil`, and `zh-rCN` and `zh-rTW` map to `zh-CN` and `zh-TW`).
Check each short description (80 characters), full description (4,000) and new release note
(500) against its limit; `KeepADBFastlaneChangelogContractTest` and the release workflow fail when
any locale lacks the new release note, has an empty one or exceeds 500 characters (#1260). Keep the
same version code and safety information across translations.

1. `fastlane/metadata/android/en-US/full_description.txt` and `short_description.txt` describe the
   current features and the security defaults recorded in `docs/defaults.md` (network rule,
   Keep-Alive, webhook, notification details). Remove features that no longer exist.
2. `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` summarizes the user-visible
   changes since the last stable release, not only those of the last candidate. Do the
   documentation check in a release-preparation commit with its own `versionCode` bump, so the
   store note of the released `versionCode` is the summary. Lead with what matters most to users,
   including removed features and changed privacy or security defaults, then add details as far
   as the F-Droid limit of 500 characters allows.
3. `CHANGELOG.md`: the release-status paragraph and the section heading describe the version being
   released, and no released version is still called a candidate.
4. Every Settings path or label quoted in `README.md`, `SECURITY.md`, and `docs/` matches
   `app/src/main/res/values/strings.xml`.
5. `docs/README.md` links every Markdown document under `docs/`, archived ones included. Media assets
   are exempt: `banner.png` and `architecture.svg` are linked from `README.md`, and an archived
   screenshot folder is linked once as a directory.
6. Statements about external state (F-Droid metadata, merge requests, website links in
   `docs/package-id.md`) are current.
7. No text names a version that was never released as stable as if it were public. Search
   `README.md`, `SECURITY.md`, `docs/`, the Fastlane metadata, code comments and the website
   texts of keepadb.roteson.de (all locales) for "since", "from" or "before" followed by a
   candidate or beta version, and name the stable release instead, for example "since 1.16.0
   (beta-tested as 1.15.x)". This happened with 1.13.0 (#990) and 1.15.0.

Run the release readiness check and a local fdroidserver build on the final merge commit before
tagging. Keep the documentation check, the version bump and the changelog rotation in one pull
request, and have it reviewed independently before the merge.

## Pull requests

- Keep each change focused on one clear purpose.
- Link the issue being addressed, if there is one.
- Run `./bin/verify` before opening the pull request.
- Describe security and privacy effects when permissions, network traffic, backups, or recovery are
  affected.
