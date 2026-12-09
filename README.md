<div align="center">

<img src="https://github.com/user-attachments/assets/3eb5e54f-0dee-4368-86fe-16bd94615f07" width="120" height="120" style="border-radius: 24px;" alt="HyperIsland Icon"/>

# HyperCopy

**复制后直达目标 App 的 Android 链接跳转增强模块**

[![GitHub Release](https://img.shields.io/github/v/release/shinnaluo/HyperCopy?style=flat-square&logo=github&color=black)](https://github.com/shinnaluo/HyperCopy/releases)
![Downloads](https://img.shields.io/github/downloads/shinnaluo/HyperCopy/total?style=flat-square)
[![Platform](https://img.shields.io/badge/Platform-Android-green?style=flat-square&logo=android)](https://android.com)
[![LSPosed](https://img.shields.io/badge/Framework-LSPosed-blueviolet?style=flat-square)](https://github.com/LSPosed/LSPosed)
[![Shizuku](https://img.shields.io/badge/Support-Shizuku-2196F3?style=flat-square)](https://shizuku.rikka.app/)
[![Build](https://img.shields.io/badge/Build-Kotlin%20%2B%20Compose-7F52FF?style=flat-square&logo=kotlin)](https://kotlinlang.org)

**[English](README_EN.md)** | **简体中文**

</div>

---

## ✨ 功能介绍

<table>
<tr>
<td width="50%">

### 📋 复制直达
监听复制内容，命中规则后快速跳转到目标 App，节省手动打开、搜索、粘贴的时间。

</td>
<td width="50%">

### ☁️ 云规则
内置云规则页，可在线获取规则，支持搜索、下载与一键配置。

</td>
</tr>

<tr>
<td width="50%">

### 🔔 实时通知
复制命中规则后可通过安卓实时通知确认跳转，也可选择小米超级岛样式提示。

</td>
<td width="50%">

### 🔐 LSPosed / Shizuku 支持
支持免 Root 的 Shizuku 方案，也支持 Root / LSPosed 监听剪贴板变化。

</td>
</tr>

<tr>
<td width="50%">

### 📱 分身应用
检测到应用存在分身时，支持弹窗询问并选择需要打开的应用实例。

</td>
<td width="50%">

### ⚙️ 系统服务
适配系统链接调用服务，支持快速配置默认链接调用方式。

</td>
</tr>

<tr>
<td width="50%">

### ⚡ 低开销
没有复制时不占 CPU：LSPosed 方案无常驻进程，未命中的复制在系统进程里就被丢掉。

</td>
<td width="50%">

### 🧩 规则分组与优先级
同一 App 的多条规则合成一个分组，按优先级链排列，同层候选按实际命中次数排序。

</td>
</tr>

<tr>
<td colspan="2">

### 🔍 规则诊断
粘一条链接就能看到每条规则的判定结果：命中、正则不匹配、提取失败、目标未安装，一目了然。

</td>
</tr>
</table>

---

## 使用说明

1. 安装 HyperCopy。
2. 按使用环境选择监听方案：`LSPosed` 或 `Shizuku`。
3. 在“云规则”页下载常用应用规则，或在“规则”页手动添加规则。
4. 复制链接、地址、快递单号或指定文本。
5. 命中规则后，HyperCopy 会按设置直接跳转或弹出确认通知。

---

## 监听方案与开销

两种方案都是「事件驱动」，没有轮询和定时器：没有复制发生时不做任何事。

**LSPosed（推荐）** 钩子注入 `system_server` 的 `ClipboardService`，不额外启动常驻进程。每次复制先在系统进程里做一次触发正则粗筛，没命中就直接丢弃，连 HyperCopy 本体的进程都不会被唤醒。触发索引同步到系统进程时带指纹，规则没改动就不会重复编译正则；屏幕熄灭时的复制也直接跳过——那时既看不到通知，也打不开目标 App。

**Shizuku（免 Root）** 依赖前台服务 + `logcat` 子进程监听剪贴板变化，需要一个常驻的前台服务（通知可最小化）：息屏自动暂停、亮屏恢复。每次变化会用一条 shell 拉起透明 Activity 读取剪贴板（Android 10 起后台读剪贴板受限），取前台包名和拉起 Activity 合并在同一次命令里，前台包名会短暂复用，避免重复 dump 窗口状态。

| | LSPosed | Shizuku |
| --- | --- | --- |
| 额外常驻进程 | 无 | 1 个前台服务 |
| 复制未命中时 | 系统进程内一次正则匹配 | 需要拉起一次透明 Activity |
| 息屏时 | 不处理 | 自动暂停监听 |

---

## 规则能力

规则保存在应用私有目录的 `rules.json` 中，核心字段包括：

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

支持的模板变量：

- `${p1}`、`${p2}`：`parameterRegex` 按顺序提取的捕获组。
- `${r1}`、`${r1_1}`：`extractionRegexes` 提取到的捕获组。
- `${input}`：完整复制内容。
- `${url:input}`：从完整复制内容中提取第一个 URL。
- `${urlenc:变量名}`：先提取第一个 URL 再做 URL 编码，用于把链接塞进别的链接的 query 参数。
- `${redirectUrl}`：跳转后解析得到的重定向 URL。
- `${raw:变量名}`：原样插入参数，不做 URL 编码。
- `${code}`：自动识别的分享提取码（`提取码：ab12`、`?pwd=ab12`、115 链接 `#` 后四位）。

### 规则包格式

规则包顶层带 `schemaVersion`（当前 2）与每条规则的 `updatedAt`，方便以后做增量更新和单条回滚；
老格式的包（只有 `version`、没有 `updatedAt`）仍能直接导入。

```json
{
  "schemaVersion": 2,
  "rules": [
    {
      "id": "yunget_share",
      "name": "云取",
      "matchRegex": ".*yunget\\.com.*",
      "updatedAt": 1796500000000
    }
  ]
}
```

---

## 规则诊断

设置页 →「规则诊断」：粘贴一条链接，它会按运行时的真实顺序逐条判定，把每条规则的结果摊开——
命中、触发正则不匹配、提取不到参数、目标 App 未安装、已停用，以及最终拼出的地址。
同层备选被更靠前的规则抢先时也会标出来，调规则不用再靠猜。

---

## 运行环境

- 支持 Android 13（API 33）及以上。
- **复制直达**依赖剪贴板监听：`LSPosed`（Root / 内核级注入）或 `Shizuku`（免 Root）。没装其中任一时，
  复制事件不会被捕获，App 仍可作为规则编辑、云规则下载与**规则诊断**工具使用。
- 模块代码按进程注入：装新版本后，已经运行的目标 App 仍是旧代码，改过 hook 需要强停目标 App（钩在
  `system_server` 上的部分要重启手机）；只改规则、模板这类数据则无需重载。
- 「去除链接跟踪参数」只裁 `utm_*`、`spm`、`share_token` 这类统计键，`pwd`、`shareKey` 等业务参数一律不动。
- 设置项里的「自动检查更新」会在启动时读本仓库的 Releases，只做提示、不自动下载。

---

## 常见问题

**复制了但没反应？** 先看设置页顶部的监听状态；LSPosed 方案确认模块已在作用域内启用并重启过设备，Shizuku 方案确认授权仍有效且未处于息屏暂停。

**同一个链接跳错了 App？** 规则页里同一分组内的顺序就是判定顺序，把更精确的规则排到前面即可；也可以改用「规则诊断」看是哪条抢先生效。

**想临时关掉某条规则？** 规则页直接关开关，不用删除；关掉后它不参与匹配，也不计入排序。

---

## 构建

确保已安装 Android Studio、JDK 17 和 Android SDK，然后运行：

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

## 来源与致谢

本项目 fork 自 [1812z/HyperCopy](https://github.com/1812z/HyperCopy)。

- 原作者：**1812z**（原始设计与实现）
- 当前维护：**shinnaluo**（规则体系、规则导入导出、云取三级退让、后台开销优化）

上游长期未更新，本仓库独立维护：规则文件由 [HyperCopy_Rules](https://github.com/shinnaluo/HyperCopy_Rules) 提供，版本发布在本仓库 Releases。

---

## 更新记录

- **v1.33**：按监听模式拆分的功耗优化——触发索引指纹跳过重编译、息屏不唤醒、命中计数批量落盘、规则读取加 TTL、排序结果缓存；Shizuku 侧把取前台包与拉起 Activity 合并成一次 shell 调用并改用阻塞等待。
- **v1.32**：规则卡片左右留白加宽。
- **v1.31**：规则页改为每个分组一张卡片，带优先级链的分组排在前面。
- **v1.30**：单 App 分组只保留一行，去掉重复的组标题。
- **v1.29**：缩进步进加宽，支持导出规则 JSON。
- **v1.28**：新增规则诊断页；规则包带 `schemaVersion` 2；同层候选按实际命中次数排序；可选去除链接跟踪参数。

---

## 许可证

许可证文件待补充。欢迎 Issue 与 PR。

<div align="center">

Made with ❤️ for Android users

[![Star History](https://img.shields.io/github/stars/shinnaluo/HyperCopy?style=social)](https://github.com/shinnaluo/HyperCopy)

</div>
