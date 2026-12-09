<div align="center">

<img src="https://github.com/user-attachments/assets/3eb5e54f-0dee-4368-86fe-16bd94615f07" width="120" height="120" style="border-radius: 24px;" alt="HyperIsland Icon"/>

# HyperCopy

**An Android link-jump enhancement module that opens the target app right after copying**

[![GitHub Release](https://img.shields.io/github/v/release/shinnaluo/HyperCopy?style=flat-square&logo=github&color=black)](https://github.com/shinnaluo/HyperCopy/releases)
![Downloads](https://img.shields.io/github/downloads/shinnaluo/HyperCopy/total?style=flat-square)
[![Platform](https://img.shields.io/badge/Platform-Android-green?style=flat-square&logo=android)](https://android.com)
[![LSPosed](https://img.shields.io/badge/Framework-LSPosed-blueviolet?style=flat-square)](https://github.com/LSPosed/LSPosed)
[![Shizuku](https://img.shields.io/badge/Support-Shizuku-2196F3?style=flat-square)](https://shizuku.rikka.app/)
[![Build](https://img.shields.io/badge/Build-Kotlin%20%2B%20Compose-7F52FF?style=flat-square&logo=kotlin)](https://kotlinlang.org)

**English** | **[简体中文](README.md)**

</div>

---

## Features

<table>
<tr>
<td width="50%">

### Copy To Open
Listens to copied content and quickly jumps to the target app when a rule matches, saving the time spent manually opening, searching, and pasting.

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

### LSPosed / Shizuku Support
Supports a rootless Shizuku setup as well as Root / LSPosed clipboard change monitoring.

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
</tr>

<tr>
<td width="50%">

### Low Overhead
Nothing runs when you are not copying. The LSPosed mode adds no resident process, and copies that match no rule are dropped inside the system process.

</td>
<td width="50%">

### Rule Groups & Priority
Rules for the same app are grouped together, ordered by a priority chain, with same-tier candidates sorted by how often they actually hit.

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
2. Choose a monitoring method based on your environment: `LSPosed` or `Shizuku`.
3. Download common app rules from the Cloud Rules page, or manually add rules on the Rules page.
4. Copy a link, address, tracking number, or specified text.
5. When a rule matches, HyperCopy will either jump directly or show a confirmation notification based on your settings.

---

## Monitoring Modes & Overhead

Both modes are event-driven: no polling, no timers, and nothing happens while you are not copying.

**LSPosed (recommended)** hooks `ClipboardService` inside `system_server`, so no extra resident process is started. Every copy is first screened against the trigger regexes inside the system process; a non-match is dropped immediately and the HyperCopy process is never woken. The trigger index is synced with a fingerprint, so unchanged rules are not recompiled, and copies taken while the screen is off are skipped — no notification or target app would be visible anyway.

**Shizuku (no root)** listens through a foreground service plus a `logcat` child process, so it keeps one low-priority foreground service alive (paused while the screen is off, resumed on screen on). Each change starts a transparent activity via a single shell call to read the clipboard (Android 10+ restricts background clipboard access); resolving the foreground package and starting the activity are merged into the same command, and the package name is briefly reused to avoid repeated window dumps.

| | LSPosed | Shizuku |
| --- | --- | --- |
| Extra resident process | none | one foreground service |
| Copy that matches nothing | one regex match in the system process | one transparent activity launch |
| Screen off | not processed | monitoring paused |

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
  "target": {
    "type": "url",
    "template": "",
    "packageName": "tv.danmaku.bili"
  }
}
```

Supported template variables:

- `${p1}`, `${p2}`: Capture groups extracted by `parameterRegex` in order.
- `${r1}`, `${r1_1}`: Capture groups extracted by `extractionRegexes`.
- `${input}`: The full copied content.
- `${url:input}`: The first URL extracted from the full copied content.
- `${urlenc:variableName}`: Extracts the first URL then URL-encodes it, for nesting a link inside another link's query parameter.
- `${redirectUrl}`: The redirected URL resolved after jumping.
- `${raw:variableName}`: Inserts the parameter as-is without URL encoding.
- `${code}`: Auto-detected sharing code (`code: ab12`, `?pwd=ab12`, or the 4 chars after `#` in a 115 link).

---

## Requirements & Notes

- Android 13 (API 33) or above.
- **Copy To Open** needs clipboard monitoring: `LSPosed` (root / kernel-level injection) or `Shizuku` (no root). Without either, clipboard changes are not captured, but the app still works as a rule editor, cloud-rule browser, and **rule diagnostics** tool.
- Hook code is injected per process: after installing an update, apps that are already running keep the old code, so force-stop the target app after hook changes (changes inside `system_server` require a reboot). Rule and template edits need no reload.
- "Strip tracking parameters" only removes analytics keys such as `utm_*`, `spm`, and `share_token`; business parameters like `pwd` and `shareKey` are never touched.
- The "check for updates" setting reads this repository's Releases on launch and only shows a prompt; it never downloads automatically.

---

## Build

Make sure Android Studio, JDK 17, and Android SDK are installed, then run:

```bash
gradle assembleRelease
```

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
- Current maintainer: **shinnaluo** (rule set, rule import/export, "cloud fetch → official app → browser" fallback chain, background overhead optimizations)

Upstream has been inactive for a long time, so this repository is maintained independently. Rules are published from [HyperCopy_Rules](https://github.com/shinnaluo/HyperCopy_Rules), and releases are published in this repository.

---

## Changelog

- **v1.33**: Power optimizations split by monitoring mode — trigger-index fingerprint skips recompilation, no wake-ups while the screen is off, batched usage-count persistence, rule reads with a short TTL, cached ordering result; Shizuku path merges foreground-package lookup and activity launch into one shell call and waits with a blocking timeout.
- **v1.32**: Wider horizontal padding inside rule cards.
- **v1.31**: One card per group on the rules page, groups with priority chains first.
- **v1.30**: Single-app groups collapse to one row without a duplicated group header.
- **v1.29**: Wider indent step, JSON rule export.
- **v1.28**: Rule diagnostics page; `schemaVersion` 2 rule packs; same-tier candidates sorted by hit count; optional tracking-parameter stripping.

---

## License

The license file is not available yet. Issues and PRs are welcome.

<div align="center">

Made with ❤️ for Android users

[![Star History](https://img.shields.io/github/stars/shinnaluo/HyperCopy?style=social)](https://github.com/shinnaluo/HyperCopy)

</div>
