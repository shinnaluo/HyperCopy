<div align="center">

<img src="https://github.com/user-attachments/assets/3eb5e54f-0dee-4368-86fe-16bd94615f07" width="120" height="120" style="border-radius: 24px;" alt="HyperIsland Icon"/>

# HyperCopy

**An Android LSPosed module that opens the target app right after copying, plus SMS / QQ Mail code extraction.**

English · [简体中文](README.md)

</div>

---

## What it is

A self-maintained Android module (package `io.github.hypercopy`, Android 13+) that hooks into `system_server` with no resident process. Three main paths:

- **Copy to open**: listens to the clipboard and jumps straight to the target app on a rule match, saving you from opening, searching and pasting manually; the matched rule can also replace the target of the system copy bubble.
- **SMS codes**: automatically pulls the verification code out of SMS messages into the clipboard or fills the focused input; if it cannot fill in, the code stays on the clipboard, and the diagnostics page records why at each step.
- **Mail codes**: reads QQ Mail notifications directly, falling back to IMAP when notifications are unavailable (read-only `INBOX`, marks nothing read); codes in images are recognized with the built-in offline OCR.

Also included: link interception (only takes over web links handed to the system, opening the matched app directly), rule groups and priority, multiple candidates for a temporary switch, clipboard clearing after jump, SMS blocking and masking, activity records and statistics, rule diagnostics, and full backup / rule-pack export and import.

## Requirements

- Android 13 (API 33) and above; copy-to-open requires enabling this module in LSPosed and adding the target apps to its scope.
- Cloned-app enumeration, thawing frozen apps, and the island limit workaround need root (`su`); without root these degrade automatically and the rest keeps working.
- Without LSPosed enabled, the app still works as a rule editor, cloud-rules downloader and rule diagnostics tool.

## Usage

1. After installing, enable this module in LSPosed and add the apps you want handled to its scope.
2. Download common rules from the cloud rules page, or add rules manually in the rules page; you can also drop a rule pack or backup via *Settings → Import*, and the file type is recognized automatically.
3. Copy a link, address, tracking number or specified text; it jumps directly or shows a confirmation notification per your settings, and among multiple matches you can switch the target on the candidates page.

## Rules

Rules are stored in the private `rules.json`. See the [rule writing guide](docs/rules-writing-guide.md) for fields, regexes and template variables, and the [rule architecture](docs/rules-architecture.md) for the full clipboard-to-jump path.

## Build

Requires JDK 17 and the Android SDK (`compileSdk 37` / `minSdk 33` / `targetSdk 36`):

```bash
gradle testDebugUnitTest   # JVM unit tests
gradle assembleRelease     # release with minify + shrinkResources, arm64-v8a only
```

## Docs

- [Changelog](docs/CHANGELOG.md) · [Roadmap](docs/ROADMAP.md) · [Compatibility](docs/compatibility.md)
- [Rule writing guide](docs/rules-writing-guide.md) · [Rule architecture](docs/rules-architecture.md)
- [Screenshots](docs/screenshots.md) · [Translation notes](docs/translations.md)

## Origin and License

This project is a fork of [1812z/HyperCopy](https://github.com/1812z/HyperCopy), maintained independently. The SMS code and interception capabilities are ported from [xinyi-relay](https://gitlab.com/magisk3171/xinyi-relay) (信驿 Relay, GPL-3.0). Rules are published from [HyperCopy_Rules](https://github.com/shinnaluo/HyperCopy_Rules).

Released under [GPL-3.0](LICENSE): distributing binaries or modified versions requires providing the source code.
