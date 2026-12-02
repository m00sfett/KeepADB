> Dated review report for the scope of issue #523. The pass finding applies to the candidate state
> named there and does not replace a current review.

---

# Issue #523 – final language and hardcode gate

> Archived on 2026-12-02: historical record, not current instructions. Translated from the German original; see git history for the original wording.

Date: 2026-09-20
Working state: branch codex/issue-523-release-gate in the isolated worktree
Audit baseline: 769ef1c54a50ee4e2cefb4ac6c764e1b8b63fb5b (origin/master at the start)
Decision: **PASS**

The full issue text of #523, the project instructions, the orchestration rules and
release-common.md were read before the change. This report is the reproducible acceptance for the
scope of #523. The concrete final commit is delivered by the Git handoff; it can be reproduced with
git rev-parse HEAD from this worktree.

## 1. Scope and limits

The following were checked:

- the ten relevant release-wave diffs up to the candidate,
- visible literals in layouts and the affected Java surfaces,
- the English reference, German and all 18 further supported language variants,
- resource keys, usages, format arguments, line breaks, markup and plural/array inventories,
- version, technical changelog and Fastlane changelog for the visible change that was actually
  repaired.

As instructed, the following were not performed: full manual UI review, device test, manually
triggered CI, F-Droid preparation/submission, release publication and work on #514.

## 2. Review of the ten release-cycle diffs

The issue series #515–#521 lies in the integration PRs #524 and #525. The follow-up changes
#528/#529 lie in #531/#532 and their integration PR #533; #530 lies in #534. In addition, the
immediately preceding UI surfaces #508, #511, #513 and #527 were checked, because they introduce or
change the settings/debug surfaces visible in the candidate.

The statistics are the first-parent merge diff, reproducible with
git diff --shortstat <merge>^1 <merge>:

| PR | Merge commit | Content / covered issues | Diff size | Audit result |
| --- | --- | --- | --- | --- |
| #508 | c94700c3b8984575872f1cd84069d722cfe56c32 | Wi-Fi & access points, opt-in and beta marking (#507) | 33 files, +1058/-1216 | Resources complete; one visible BETA literal repaired as a finding |
| #511 | 93bf00ef2f990b8c089b7ad9f95e4b4c109a2010 | Privacy default and settings regrouping (#509/#510) | 28 files, +551/-242 | Keys, texts and grouping labels unremarkable |
| #513 | 4b3862d434637a914f28bcaae99ae76909e2dd82 | Debug build warning notice (#512) | 25 files, +77/-2 | DEBUG BUILD is intentionally English and translatable=false |
| #524 | 61be2a6da7e556b2036d8a1fdbaae9d481843664 | Initial setup, notification, security notice (#515–#517) | 30 files, +442/-156 | Setup commands, placeholders and new panel texts checked |
| #525 | 9c0f155feb8037475cdcc878ff3149e169f27754 | Language, network beta, USB-ADB, miscellaneous (#518–#521) | 33 files, +479/-474 | Second BETA literal and resource inventory checked; no missing keys |
| #527 | 5223d241718ab8ebec490237d223c8e4af3f189e | Make debug installs visibly distinguishable (#526) | 4 files, +14/-2 | Launcher/tile label checked as intentional debug mark |
| #531 | bdc08b1e7b4fb106ab71f9c9537b0a84d3dfa341 | Make notification permission panel dismissible (#528) | 9 files, +127/-12 | New notification texts fully in resources |
| #532 | 8097f72d25c2d5d0a7bbaf91247cc436104e0be5 | Show USB-ADB subsections directly (#529) | 6 files, +177/-125 | No new natural UI literals; USB-ADB remains a technical term |
| #533 | 11a3ae37051cfde8924f09851b6ae6c18f3118a3 | Integration of the #528/#529 follow-up changes | 12 files, +304/-137 | Integration diff without additional resource loss |
| #534 | 769ef1c54a50ee4e2cefb4ac6c764e1b8b63fb5b | Shorten debug badge (#530) | 25 files, +50/-33 | ⚠ DEBUG BUILD deliberately remains unlocalized |

## 3. Hardcode scan

The relevant XML scan was:

    rg -n 'android:(text|hint|contentDescription|summary|title|label|textOn|textOff)="[^@"]' app/src/main/res --glob '*.xml'

Before the repair, seven settings-card expanders with `+` and one `▼` selector were found as pure
interaction glyphs, plus two natural visible BETA literals. The two
BETA occurrences in
app/src/main/res/layout/activity_settings.xml (trusted network and Wi-Fi/AP) were replaced by
@string/settings_beta_badge. The resource is present in all 19 resource bundles
and explicitly translatable="false", because the product badge deliberately reads exactly BETA in
this release cycle.

After the repair, the XML scan reports only:

- seven `+` expanders on the settings cards,
- one `▼` glyph on the USB handover selector.

The corresponding Java literals +/− in
SettingsActivity.CARD_COLLAPSED_SYMBOL/CARD_EXPANDED_SYMBOL are interaction glyphs. The existing
comment in SettingsActivity.java documents this exception. The · characters
in the SSID/USB profile summaries are typographic data-field separators, not
language-dependent sentences. They were therefore not artificially modeled as translations.

A supplementary search for visible text paths (getString(R.string...), setText, toasts
and notifications) found no further newly introduced natural UI literals. Logs,
URLs, permission constants, shell commands and data-field formatting were treated as
non-translatable technical content.

## 4. Resource and translation review

The inventory comprises 19 strings.xml files: default plus
ar,de,es,fr,hi,id,it,ja,ko,nl,pl,pt,ru,tr,uk,vi,zh-rCN,zh-rTW.

The automated comparison check after the repair yielded for each of the 18 target bundles:

    keys=277 missing=0 extra=0 duplicates=0 blank=0 placeholders=0 escaped_linebreaks=0 PASS

Overall:

    files=19 default_keys=277 physical_newline_permission_values=0 plural_or_array_files=0 overall=PASS

In addition, the resource usage graph was checked:

    declared=277 referenced=264 missing=[] reflection_exclusion=R.string.class

R.string.class is the intentional reflection site in the contract test and not a resource
reference. For all real @string/R.string usages there is a declared key.

### English and German

The English reference and German were read with highest priority for all 22 surviving keys
changed since the release-wave baseline commit, and semantically cross-checked:

    notification_permission_panel_body
    notification_permission_panel_title
    notification_permission_request_button
    notification_permission_settings_button
    security_notice_dismiss
    settings_network_beta_group_subtext
    settings_section_misc
    settings_section_network_beta
    settings_section_usb_adb
    settings_section_wifi_aps
    settings_version_debug_badge
    settings_wifi_aps_beta_description
    settings_wifi_aps_feature_toggle
    setup_body
    setup_command_multi
    setup_multi_device_hint
    setup_multi_device_label
    setup_single_device_label
    setup_state_offline_body
    setup_state_offline_title
    setup_state_unauthorized_body
    setup_state_unauthorized_title

The translations for notification permission, security notice, network beta,
USB-ADB, setup states (offline/unauthorized/device) and the target selection are complete in
content. %1$s, shell commands and technical status words are preserved in the right places.
The new shared badge key is intentionally identical in English and German.

The two language-selector keys settings_language_subtext and settings_section_language, which
were removed since the baseline and are no longer used, were checked as a removal
and not counted as a missing translation.

### Further languages

./bin/check-i18n reports:

    check-i18n: keine unübersetzten (kopierten) Strings gefunden.

The existing check only detects word-identical copies of the English values; it was therefore
supplemented by the compiled resource contract tests, the placeholder/line-break comparison and
a targeted technical visual check of the setup/ADB texts. The resource contract tests
check all 18 language tags for key presence, runtime/compiled-table provenance, format arguments
and real argument witnesses.

The first focused test run uncovered a real technical finding: in 17
translation files the line break was written physically in the XML. AAPT2 compiles this
physically indented line break as whitespace, while the reference contains an escaped \n.
All 17 values were switched to an explicit \n; German and default were
already correct. The final contract test now confirms a compiled line break in
all 18 target languages and the default resource.

The current resource inventory has no <plurals> or <string-array> files;
the plural check is therefore complete and vacuously clean.

## 5. Concrete findings and repairs

| Finding | Repair | Verification |
| --- | --- | --- |
| Two visible BETA literals in activity_settings.xml | Shared key settings_beta_badge, with translatable="false" in all 19 language bundles; both layouts reference it | Existing settings tests, key contract and lint |
| Turkish: PCden ... çalıştırın:den bir kez çalıştırın: | One-time, correctly formed wording PC’den bir kez çalıştırın:\nadb shell ... | Exact Turkish contract test on the compiled value |
| 17 translated permission_error_toast values had physical XML line breaks | All switched to explicit Android \n | Contract test permissionGuidancePreservesCompiledLineBreaksInEveryLocale |

No unrelated or unnecessary changes were made.

## 6. Version, changelog and Fastlane

The visible corrections are a product/UI change in patch scope:

- versionName: 1.8.27 → 1.8.28
- versionCode: 124 → 125
- CHANGELOG.md: new Unreleased Fixed/Testing section for #523
- fastlane/metadata/android/en-US/changelogs/125.txt: user-facing short note

No release was triggered, no tag was created, nothing was pushed, and no F-Droid or
CI action was started.

## 7. Reproducible checks

From the code root of this worktree:

    ./bin/check-i18n
    rg -n 'android:(text|hint|contentDescription|summary|title|label|textOn|textOff)="[^@"]' app/src/main/res --glob '*.xml'
    ANDROID_HOME=/home/tobias/Android/Sdk ANDROID_SDK_ROOT=/home/tobias/Android/Sdk ./bin/gradlew testDebugUnitTest --tests de.hohnepeople.keepadb.KeepADBResourceContractTest --no-daemon --max-workers=2
    ANDROID_HOME=/home/tobias/Android/Sdk ANDROID_SDK_ROOT=/home/tobias/Android/Sdk ./bin/verify

Results at the final working state:

- git diff --check: PASS
- ./bin/check-i18n: PASS
- focused KeepADBResourceContractTest: 24 tests, 0 failures, PASS
- ./bin/verify: PASS; Git diff check, i18n, full unit tests, lintDebug,
  assembleDebug and assembleRelease successful
- Resource/usage/hardcode audit: PASS

## 8. Remaining findings, exceptions and decision

Justified remaining findings are exclusively technical or visual exceptions:

- +, − and ▼ are operating glyphs without natural language.
- USB-ADB, ADB, WRITE_SECURE_SETTINGS, adb devices, offline, unauthorized and device are
  protocol, permission, shell or technical status terms.
- KeepADB, Keep-Alive, Webhook and the ⚠ DEBUG BUILD badge are brand/debug conventions;
  the badge deliberately remains English and non-localizable.
- check-i18n does not prove the idiomatic correctness of every language. For this gate scope,
  this was supplemented by the complete key/format/compiled-table check and a targeted technical
  review; a full manual foreign-language UI review was expressly not part of the assignment.

No open in-scope findings and no blockers remain for issue #523. The acceptance is
**PASS** for the language/hardcode gate scope. This is no approval for publication,
F-Droid submission, device test or any other release execution.
