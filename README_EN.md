<div align="center">

<img src="https://github.com/user-attachments/assets/3eb5e54f-0dee-4368-86fe-16bd94615f07" width="120" height="120" style="border-radius: 24px;" alt="HyperIsland Icon"/>

# HyperCopy

**An Android link-jump enhancement module that opens the target app right after copying**

[![GitHub Release](https://img.shields.io/github/v/release/shinnaluo/HyperCopy?style=flat-square&logo=github&color=black)](https://github.com/shinnaluo/HyperCopy/releases)
![Downloads](https://img.shields.io/github/downloads/shinnaluo/HyperCopy/total?style=flat-square)
[![Platform](https://img.shields.io/badge/Platform-Android-green?style=flat-square&logo=android)](https://android.com)
[![LSPosed](https://img.shields.io/badge/Framework-LSPosed-blueviolet?style=flat-square)](https://github.com/LSPosed/LSPosed)
![Root](https://img.shields.io/badge/Privilege-Root-orange?style=flat-square)
[![Build](https://img.shields.io/badge/Build-Kotlin%20%2B%20Compose-7F52FF?style=flat-square&logo=kotlin)](https://kotlinlang.org)

**English** | **[简体中文](README.md)**

</div>

---

## Features

<table>
<tr>
<td width="50%">

### Copy To Open
Listens to copied content and quickly jumps to the target app when a rule matches, saving the time spent manually opening, searching, and pasting. With LSPosed, the system copy bubble can also be retargeted at the app your rule picked.

</td>
<td width="50%">

### Cloud Rules
Includes a cloud rules page for fetching rules online, with search, download, and one-tap configuration support.

</td>
</tr>

<tr>
<td width="50%">

### Real-Time Notifications
After copied content matches a rule, Android real-time notifications can be used to confirm the jump. Xiaomi Hyper Island-style prompts are also supported.

</td>
<td width="50%">

### LSPosed + Root
Clipboard monitoring is injected into `system_server`, and privileged work (enumerating app clones, unfreezing apps) goes through `su`. No resident service at startup.

</td>
</tr>

<tr>
<td width="50%">

### Cloned Apps
When cloned app instances are detected, HyperCopy can show a dialog and let you choose which app instance to open.

</td>
<td width="50%">

### System Services
Adapts to the system link invocation service and supports quick configuration of the default link handling method.

</td>
<td width="50%">

### Link Interception
Tapping a web link inside a selected app goes through your rules first. Apps that open pages in their own web view (WeChat, for one) are taken over as soon as a rule points at a concrete app such as GitHub or Taobao, so the page no longer stays inside the built-in browser.

</td>
</tr>

<tr>
<td width="50%">

### Low Overhead
Nothing runs when you are not copying. The LSPosed mode adds no resident process, and copies that match no rule are dropped inside the system process.

</td>
<td width="50%">

### Rule Groups & Priority
Rules for the same app form one priority chain: aggregator → official app → browser fallback. Numbering restarts at 1 in every tier, and same-tier candidates are sorted by how often they actually hit.

</td>
</tr>

<tr>
<td width="50%">

### Multiple Candidates
When one copy matches several rules, the island offers a secondary candidate entry, and a candidate page lists them as "rule name · package", so you can switch targets without editing rules.

</td>
<td width="50%">

### Backup & Migration
The export center produces three kinds of files: full backup, rule pack, and diagnostics log. Import has a single entry that detects which one you picked; a rule pack is merged incrementally.

</td>
</tr>

<tr>
<td width="50%">

### Clear Clipboard After Jump
A per-rule switch: once the jump succeeds, the clipboard is cleared so the link is not left behind for other apps or a repeated trigger.

</td>
<td width="50%">

### Staged Island
An actionable large island for 8 seconds, then a small one for 5 more, which can be tapped to expand again — no blocked view, no lost entry point.

</td>
</tr>

<tr>
<td width="50%">

### SMS Codes
A code is pulled out of the SMS, written to the clipboard, or — with the clipboard off — shown as a focus notification with a copy button; it can also be typed into the current input field. Order numbers, membership numbers and tracking numbers are filtered out before a code is accepted, and if filling the field fails the code is kept on the clipboard instead of being lost.

</td>
<td width="50%">

### Mail Codes
Take the code straight from a QQ Mail notification; only when that is missing does the IMAP fallback run. It reads `INBOX` only, never marks mail as read, starts at 15 minutes by day and an hour at night, backs off further after empty rounds, and keeps the auth code on-device.

</td>
</tr>

<tr>
<td colspan="2">

### Rule Diagnostics
Paste a link and every rule is evaluated in real runtime order, showing matches, regex misses, failed extraction, and uninstalled targets.

</td>
</tr>
</table>

---

## Usage

1. Install HyperCopy.
2. Enable this module in LSPosed and add the apps you want handled to its scope (copy-direct hooks `system_server`, so no separate monitoring service is needed).
3. Download common app rules from the Cloud Rules page, or manually add rules on the Rules page; your own rule packs can also be dropped into Settings → Import (no type selection needed).
4. Copy a link, address, tracking number, or specified text.
5. When a rule matches, HyperCopy jumps directly or shows a confirmation notification depending on your settings; if several rules match, tap "other" to pick another target.

---

## Monitoring & Overhead

Monitoring is event-driven: no polling, no timers, and nothing happens while you are not copying.

**LSPosed** hooks `ClipboardService` inside `system_server`, so no extra resident process is started. Every copy is first screened against the trigger regexes inside the system process; a non-match is dropped immediately and the HyperCopy process is never woken. The trigger index is synced with a fingerprint, so unchanged rules are not recompiled, and copies taken while the screen is off are skipped — no notification or target app would be visible anyway.

A few actions cannot be done from the hook and are handed to root (`su -c`): enumerating clone users (`pm list users`), unfreezing a frozen target app (`pm enable`), and briefly cutting the network when bypassing Super Island send restrictions. Without root these degrade gracefully — clones are not listed and the unfreeze prompt falls back to opening the app details page.

Since 1.3.0 Shizuku is no longer supported: the old "foreground service + `logcat` watcher + transparent activity" path is gone, which leaves a single code path with no resident service to keep alive.

---

## Rule Capabilities

Rules are stored in `rules.json` under the app's private directory. Core fields include:

```json
{
  "name": "bilibili",
  "category": "link",
  "enabled": true,
  "actionMode": "direct_open",
  "matchRegex": ".*bilibili\\.com.*|.*b23\\.tv.*",
  "priority": 0,
  "groupKey": "media.bilibili",
  "clearClipboardAfterJump": false,
  "target": {
    "type": "url",
    "template": "",
    "packageName": "tv.danmaku.bili"
  }
}
```

`category` is one of `link` / `text` / `address` / `express`; `actionMode` is one of `parse_and_open` / `direct_open` / `webview_resolve_and_open`.

| Field | Purpose |
| --- | --- |
| `priority` | Tier number, lower comes first. `0` means derive the tier from `groupKey` (netdisk chain: aggregator 1 → official 2 → browser 3). |
| `groupKey` | Which priority chain the rule belongs to; empty means infer from name and package. |
| `clearClipboardAfterJump` | Clear the clipboard once the jump succeeds. |
| `updatedAt` | Used when merging rule packs; the newer of two rules with the same `id` wins. |
| `target.component` | Pin a specific screen as `package/class`; package only lets the target app decide. |

### Groups & Priority

Within a group, rules are ordered by tier, then hit count, then existing order — exactly the order shown on the rules page, with numbering restarting at 1 in each tier. Netdisk rules form one chain by default: aggregator (e.g. YunGet) first, official app second, browser third; groups with a fixed preference such as Bilibili and Douyin follow a package order table. You never fill the tier by hand: it is re-derived from `groupKey` after import or reinstall.

### Template Variables

Supported template variables:

- `${p1}`, `${p2}`: Capture groups extracted by `parameterRegex` in order.
- `${r1}`, `${r1_1}`: Capture groups extracted by `extractionRegexes`.
- `${input}`: The full copied content.
- `${url:input}`: The first URL extracted from the full copied content.
- `${urlenc:variableName}`: Extracts the first URL then URL-encodes it, for nesting a link inside another link's query parameter.
- `${redirectUrl}`: The redirected URL resolved after jumping.
- `${raw:variableName}`: Inserts the parameter as-is without URL encoding.
- `${code}`: Auto-detected sharing code (`code: ab12`, `?pwd=ab12`, or the 4 chars after `#` in a 115 link).

### Rule Pack Format

A rule pack carries `schemaVersion` (currently 2) at the top level and `updatedAt` on each rule, which is what incremental merging and single-rule rollback rely on. Older packs (only `version`, no `updatedAt`) still import fine.

```json
{
  "schemaVersion": 2,
  "rules": [
    {
      "id": "yunget_share",
      "name": "YunGet",
      "matchRegex": ".*yunget\\.com.*",
      "updatedAt": 1796500000000
    }
  ]
}
```

---

## Diagnostics & Testing

Settings → "Diagnostics & testing" is one entry for three jobs:

- **Rule diagnostics**: paste a link and every rule is evaluated in real runtime order — match, regex miss, failed extraction, uninstalled target, disabled, plus the final URL; a same-tier candidate that lost to an earlier rule is flagged too.
- **Generic test**: runs the link and text rules once, showing which rule matched and whether the target app accepts the Intent, without leaving the page.
- **SMS test**: feed a sample SMS and see whether the keywords and pattern extract a code.

The same entry holds "Export": full backup, rule pack, and diagnostics log. The log carries recent runtime records, and if the process ever crashed it appends a `# crash` section with the full stack — that is the file to attach when reporting a problem.

---

## Requirements & Notes

- Android 13 (API 33) or above.
- **Copy To Open** needs LSPosed: root is required, and the module must be enabled in LSPosed scope. Without it, clipboard changes are not captured, but the app still works as a rule editor, cloud-rule browser, and **rule diagnostics** tool.
- Clone enumeration, unfreezing, and the Super Island bypass additionally need root (`su`); without it only those degrade.
- Hook code is injected per process: after installing an update, apps that are already running keep the old code, so force-stop the target app after hook changes (changes inside `system_server` require a reboot). Rule and template edits need no reload.
- "Strip tracking parameters" only removes analytics keys such as `utm_*`, `spm`, and `share_token`; business parameters like `pwd` and `shareKey` are never touched.
- The "check for updates" setting reads this repository's Releases on launch and only shows a prompt; it never downloads automatically.

---

## Build

Requires JDK 17 and the Android SDK (`compileSdk 37` / `minSdk 33` / `targetSdk 36`):

```bash
gradle testDebugUnitTest   # 93 JVM unit tests
gradle assembleRelease     # minify + shrinkResources, arm64-v8a / armeabi-v7a only
```

CI lives in `.github/workflows/android-build.yml` and is manual-dispatch only (unit tests first, then the release build); the artifact is `hypercopy-release-apk`.

---

## Skill for agents

The repo ships a ready-to-use skill at `skills/hypercopy/`:

- `SKILL.md`: the three core pipelines, stable conventions, known pitfalls, build/release summary.
- `references/code-map.md`: feature → file map.
- `references/verification.md`: keywords, regex thresholds, decision order, and when the extractor deliberately refuses to return a code.
- `references/release.md`: CI dispatch, signature verification, and the right way to publish a Release and upload assets.

To use it, drop the whole `skills/hypercopy` directory into your agent's skills folder (e.g. `~/.agents/skills/`), or just have the agent read `skills/hypercopy/SKILL.md`. It documents conventions and traps rather than APIs — reading it before touching the code saves a few known mistakes.

---

## Star History

<a href="https://www.star-history.com/?repos=1812z%2FHyperCopy%2Cshinnaluo%2FHyperCopy&type=date&legend=top-left">
 <picture>
   <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/image?repos=1812z/HyperCopy,shinnaluo/HyperCopy&type=date&theme=dark&legend=top-left" />
   <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/image?repos=1812z/HyperCopy,shinnaluo/HyperCopy&type=date&legend=top-left" />
   <img alt="Star History Chart" src="https://api.star-history.com/image?repos=1812z/HyperCopy,shinnaluo/HyperCopy&type=date&legend=top-left" />
 </picture>
</a>

---

## Origin & Credits

This project is a fork of [1812z/HyperCopy](https://github.com/1812z/HyperCopy).

- Original author: **1812z** (original design and implementation)
- Current maintainer: **shinnaluo** (rule set, rule import/export, "cloud fetch → official app → browser" fallback chain, background overhead optimizations; porting and acceptance of the SMS code / interception / records capabilities)
- Where ported capabilities come from: [xinyi-relay](https://gitlab.com/magisk3171/xinyi-relay) (信驿 Relay, GPL-3.0) and its rule submodule `magisk-smscode-rules`. The SMS code rule set, SMS interception and masking, delete-after-extract and notification records/statistics were rebuilt from that project onto this project's settings and UI; rule data also borrowed from its `cn.general.default`, ICBC and China Mobile presets.

Upstream has been inactive for a long time, so this repository is maintained independently. Rules are published from [HyperCopy_Rules](https://github.com/shinnaluo/HyperCopy_Rules), and releases are published in this repository.

---

## Docs

- [Changelog](docs/CHANGELOG.md): release-by-release notes.
- [Roadmap](docs/ROADMAP.md): what is done and what is left on the code-extraction line, with trade-offs and acceptance criteria.
- [Rule writing guide](docs/rules-writing-guide.md): fields, regexes, template variables, examples.
- [Rule architecture](docs/rules-architecture.md): the full chain from clipboard to launch.
- [Docs index](docs/README.md): all documents, grouped by what you are trying to do.
- [Compatibility](docs/compatibility.md): requirements, known OS differences, how to report a device.
- [Contributing](docs/contributing.md): build, acceptance, and the four hard rules.
- [Translations](docs/translations.md): Chinese is the source language; key-set and placeholder rules.
- [Screenshots](docs/screenshots.md): which shots are needed, how to take them, where to put them.
- [Agent skill](skills/hypercopy/SKILL.md): entry point for the bundled skill.

---

## Changelog

Recent releases (full history in [docs/CHANGELOG.md](docs/CHANGELOG.md)):

- **1.4.0**: Pages an app opens inside its own web view can be taken over — tapping a link in a WeChat chat no longer has to stay in WeChat's built-in browser, as long as the matched rule points at a concrete app (browser-fallback-only matches still stay in-app, otherwise every page would be thrown out); the home status card and rule-count card sit side by side at equal width, with the watermark scaled to the card; selected apps float to the top of the interception list. 1086 unit tests.
- **1.3.1**: Clears the four leftovers of the Shizuku removal (retired event types, the stale config key, three dead strings, an empty test).
- **1.3.0**: The whole Shizuku path is gone, leaving LSPosed as the only listener; a code that fails to fill is kept on the clipboard; pseudo-codes (order number, member number and the like) are blocked in one place.
- **1.382 ~ 1.373**: The rules page grows from "jump rules only" into four tabs — Copy & jump / Code extraction / SMS blocking / Mail extraction. Category and status stop being two rows of chips: each collapses into a rounded selector that opens a small card in place and closes once you pick, and the cloud page keeps a single "Type" selector plus two direct buttons, so the first screen is no longer eaten by rows of pills. Mail title hints move to a cloud word list you can trim word by word or replace wholesale from the page.
- **1.372 ~ 1.368**: Full backup becomes truly full (blocking config, five record types, jump history, mail hints, the deleted-cloud-rule roster, joined SMS packs); "delete the SMS after a code is taken" and "mute the SMS notification while blocking" go from placeholders to actually working; the code-rule library gains four gates — enable/disable leaves a recoverable record, and blocking is no longer tied to the code master switch; mail intent splits into three tiers (the subject decides, the sender no longer vouches, weak signals are rate-limited), night is no longer a separate tier, and version numbers drop the `v` prefix.
- **1.367 ~ 1.360**: Notification records show what apps pushed; the blocking page's blacklist, keyword white/blacklists and switches actually read and write; the code-rule library recognizes codes by institution and records the hit; the records page splits by type with counts and an "unrecognized" filter.
- **1.359 ~ 1.343**: Around twenty rounds of one-real-fix-a-day — copying from the records page keeps a single path, cloud rule parsing no longer treats an empty shell as success, the two capture-group counters become one, the SMS-pack keyword ledger leaves the main thread, the two root causes behind "a mail arrived but nothing happened", and hand-written padding quadruples become two functions.
- **1.342 ~ 1.322**: Native copy-direct — the system copy bubble's target becomes the app your rule picked (it only worked on a real device at 1.321: a `null` icon makes the system drop the whole item); eleven permissions are traced back to their call sites and pinned by a test; the candidate page's first frame no longer waits for a shell process; the Shizuku path no longer runs whole rule matching on the main thread.
- **1.321 ~ 1.296**: "Did the module get into the target process at all" becomes something the diagnostics page shows; the system-link caches switch to a monotonic clock, so a wall-clock rollback no longer keeps them fresh forever; the QQ Mail card header stops claiming "connected" while the master switch is off; the code card's conclusion time, rules-page group spacing and bottom insets line up.
- **v1.295 / v1.294**: Secondary pages now leave room for the navigation bar — `SecondaryPageScaffold` adds `navigationBarsPadding()` to the modifier it hands to each page, so all nine pages stop putting their last row underneath a three-button navigation bar; the Other mailboxes rows now say so when notification access is missing instead of promising codes that cannot arrive.
- **v1.293 ~ v1.277**: seventeen nightly self-review rounds; the ones you can feel — the mail-code page gains a master switch and an image-code switch (the latter used to hide in the last row of the QQ Mail card), the settings list stops saying On after the master switch is turned off in the detail page, background fire-and-forget work gets an exception handler so a failure is a log line rather than a crash, the log-level cross-process write leaves the main thread, and missing-target checks run the regex before asking `PackageManager` so one unrecognized link no longer probes every rule.
- **v1.103**: Fewer noisy candidates — the generic-browser fallback no longer sits beside a specific app (a Taobao short link only offers Taobao; the browser shows up only when no specific rule matched). The rule audit drops "shadowed by an earlier rule", which is just the intended tiered fallback, and keeps only real problems: invalid trigger patterns, missing capture groups, and uninstalled target apps.
- **v1.102**: Fix "copying does nothing / handle failed" — usage ordering and tracking-param stripping move out of the diagnostics file that owns static `Regex` instances (both new files carry no static state), the placeholder regex becomes `lazy` with a fallback, and both steps fail open instead of killing the copy; exception summaries now include the cause chain plus the first three frames, and receiver failures are logged at basic level; the clipboard-chain card gains a "rule chain" self-check; "hand to system" no longer builds `--user -1` when no clone user is configured and shows the real `am` failure instead of `no url found`.
- **v1.101**: Make "nothing happened" observable — the diagnostics page gains a clipboard-chain card (monitor mode plus the time, source package and length of the last text the system delivered); exporting the log at a lower level first switches to debug and asks you to reproduce, instead of handing out an empty file; two silent returns in `ClipboardTextHandler` now leave an activity record; the SMS-code test is folded into the general test card and judged as a fourth track; the island probe card spans full width.
- **v1.100**: Conflict sweep — rules now win over system link handling unless they only land on a generic browser; a mail code is dispatched once per 15 minutes; clone ambiguity no longer hides jump alternatives (the choice page lists main user and clone rows); the clipboard is only cleared while it still holds the triggering text; the jump island and code island stop evicting each other.
- **v1.98**: Share-style clipboard copies now reach the pipeline — a clip item carrying an Intent or Uri is no longer treated as "no text"; text, HTML and http(s) links are picked item by item, with a log line when nothing usable is found.
- **v1.97**: Background power work — polling backs off adaptively (15 min by day, hourly at night, doubling after empty rounds), screen-on checks cool down from 2 to 15 minutes, mail notifications pass an intent gate before OCR or an instant fetch, and image OCR is rate-limited per mail app.
- **v1.96**: Stale skipped mail is no longer silent — recorded as "N stale (oldest X ago)" and surfaced under the Unrecognized filter.
- **v1.95**: All / Unrecognized filter on the activity page, sharing the `isCodeMiss` predicate with the home counter.
- **v1.94**: Second attempt at image codes switches to grayscale + contrast stretch, with upscaling as fallback.
- **v1.93**: The activity row shows "missed N (images M)".
- **v1.92**: Upscale retry for image codes (only when text exists but no digits, 4s cap, first image only).
- **v1.91 / v1.90 / v1.89**: Sender on image-miss records, failures no longer silent, mail freshness by `Date`, first run only advances the cursor, SMS/mail duplicate suppression, OCR of notification images.
- **v1.88 / v1.87**: Long-token fallback, split-code joining, `off` word boundary, full-width digit folding, order/phone context check for 9+ digit runs.
- **v1.86**: Very long tokens, 11 built-in mail packages for the notification channel, promo false-positive suppression, bundled offline image OCR (APK 47.9MB → 24.7MB).
- **v1.83**: One import entry that auto-detects the file (full backup restores the snapshot, a rule pack merges incrementally); diagnostics and tests are fully guarded, and a crash stack is persisted so it ships with the diagnostics log.
- **v1.82**: Hit counts now come from the activity log and sit level with the switch; tier numbering restarts at 1 per tier; cloud rules detect installation by "package + name stem" and refresh on resume; rules of one app across tiers collapse to one row; the candidate page shows "rule name · package".
- **v1.81**: Staged island — large for 8s → small for 5s → gone, and the small one expands again on tap.
- **v1.33**: Power optimizations split by monitoring mode — trigger-index fingerprint skips recompilation, no wake-ups while the screen is off, batched usage-count persistence, rule reads with a short TTL, cached ordering result.
- **v1.28**: Rule diagnostics page; `schemaVersion` 2 rule packs; same-tier candidates sorted by hit count; optional tracking-parameter stripping.

---

## License

[GPL-3.0](LICENSE). Because the SMS code and interception capabilities above are ported from xinyi-relay (GPL-3.0), this repository as a whole is released under GPL-3.0: distributing binaries or modified versions requires making the source available. Issues and PRs are welcome.

<div align="center">

Made with ❤️ for Android users

[![Star History](https://img.shields.io/github/stars/shinnaluo/HyperCopy?style=social)](https://github.com/shinnaluo/HyperCopy)

</div>
