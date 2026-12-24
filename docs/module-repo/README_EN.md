# HyperCopy

**An Android link-jump module: copy something, and it lands in the right app.**

English | [简体中文](README.md)

[![Release](https://img.shields.io/github/v/release/Xposed-Modules-Repo/io.github.hypercopy?style=flat-square&color=black)](https://github.com/Xposed-Modules-Repo/io.github.hypercopy/releases)
![Downloads](https://img.shields.io/github/downloads/Xposed-Modules-Repo/io.github.hypercopy/total?style=flat-square)
![Android](https://img.shields.io/badge/Android-13%2B-green?style=flat-square&logo=android)
![LSPosed](https://img.shields.io/badge/Framework-LSPosed-blueviolet?style=flat-square)
![Shizuku](https://img.shields.io/badge/No--Root-Shizuku-2196F3?style=flat-square)

Source and docs: [shinnaluo/HyperCopy](https://github.com/shinnaluo/HyperCopy)　Rules: [HyperCopy_Rules](https://github.com/shinnaluo/HyperCopy_Rules)

---

## What it is for

Copying a Taobao link, a tracking number, an address, a magnet link or a verification code usually means opening an app by hand, waiting for it to read the clipboard, or pasting into a search box.
HyperCopy watches the clipboard and hands the content straight to the right screen of the right app. When several rules match it lists them; when the guess is weak it asks first.

## Capabilities

| Area | Detail |
|---|---|
| **Copy & jump** | Opens the target app's deep link on a match; covers shopping, maps, parcel tracking, cloud drives, video and social apps |
| **Rules** | Four families — link / text / SMS / mail — with regex, capture groups, template variables, groups and priority ordering; import, export and whole-package backup |
| **Cloud rules** | A built-in page to browse, search and install rule packs, or swap in your own |
| **Candidates** | Multiple matches are listed; cloned apps get their own row; confirmation via notification, super-island or direct open |
| **Verification codes** | Codes from SMS, notifications and mail (image codes included) are written to the clipboard and cleared after two minutes; SMS blocking and a record log are optional |
| **No root required** | Shizuku works without root; with root or LSPosed it goes through the system service with less overhead |

## Install

1. Install the module.
2. **LSPosed**: enable it and scope it to **System Framework (system) only** — the hook lives in `system_server`'s clipboard service, so scoping individual apps does nothing.
3. Or grant **Shizuku** and keep the grant alive (no root).
4. Open the module and install rule packs from the Cloud rules page, or add your own rules.
5. Copy something. A match jumps; no match does nothing.

Requires **Android 13 or later**. The module itself has no network access and collects nothing; cloud rules are the only request, and only when you tap fetch.

For device and ROM differences see [compatibility notes](https://github.com/shinnaluo/HyperCopy/blob/main/docs/compatibility.md). Report issues with model, ROM version, monitor mode and a diagnostics log at the [main repo](https://github.com/shinnaluo/HyperCopy/issues).

## Credits

Original author **1812z**; maintained by **shinnaluo** (rule system, cloud rules, import/export, fallback chain, verification-code capabilities).
Code extraction was ported from [信驿 Relay](https://gitlab.com/magisk3171/xinyi-relay) (GPL-3.0).

Full documentation, changelog and license live in the [main repo](https://github.com/shinnaluo/HyperCopy).
