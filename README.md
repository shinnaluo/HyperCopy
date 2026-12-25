<div align="center">

<img src="https://github.com/user-attachments/assets/3eb5e54f-0dee-4368-86fe-16bd94615f07" width="120" height="120" style="border-radius: 24px;" alt="HyperIsland Icon"/>

<!-- 界面截图待补：见 docs/screenshots.md（rules / cloud-rules / jump / codes 四张） -->

# HyperCopy

**复制后直达目标 App 的 Android 链接跳转增强模块**

[![GitHub Release](https://img.shields.io/github/v/release/shinnaluo/HyperCopy?style=flat-square&logo=github&color=black)](https://github.com/shinnaluo/HyperCopy/releases)
![Downloads](https://img.shields.io/github/downloads/shinnaluo/HyperCopy/total?style=flat-square)
[![Platform](https://img.shields.io/badge/Platform-Android-green?style=flat-square&logo=android)](https://android.com)
[![LSPosed](https://img.shields.io/badge/Framework-LSPosed-blueviolet?style=flat-square)](https://github.com/LSPosed/LSPosed)
![Root](https://img.shields.io/badge/Privilege-Root-orange?style=flat-square)
[![Build](https://img.shields.io/badge/Build-Kotlin%20%2B%20Compose-7F52FF?style=flat-square&logo=kotlin)](https://kotlinlang.org)

**[English](README_EN.md)** | **简体中文**

</div>

---

## ✨ 功能介绍

<table>
<tr>
<td width="50%">

### 📋 复制直达
监听复制内容，命中规则后快速跳转到目标 App，节省手动打开、搜索、粘贴的时间。开着 LSPosed 的机器上，还能把系统「复制」气泡的目标直接换成规则命中的 App。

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

### 🔐 LSPosed + Root
剪贴板监听注入在 `system_server` 里，特权操作（枚举分身、冻结应用解冻）走 `su`；启动零常驻服务。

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
<td width="50%">

### 🔗 点链接拦截
在选定应用里点网页链接时先交给规则：微信这类把网页装在自己容器里打开的，只要命中的规则指向具体 App（GitHub、淘宝），就直接跳过去，不再留在内置浏览器。

</td>
</tr>

<tr>
<td width="50%">

### ⚡ 低开销
没有复制时不占 CPU：LSPosed 方案无常驻进程，未命中的复制在系统进程里就被丢掉。

</td>
<td width="50%">

### 🧩 规则分组与优先级
同一 App 的多条规则合成一条优先级链：云取 → 官方 App → 浏览器兜底，每层序号从 1 重新起算，同层按实际命中次数排序。

</td>
</tr>

<tr>
<td width="50%">

### 🗂 多候选与「其他」
一条链接有多条规则可命中时，岛上除主按钮外还有次级候选入口，也可以在候选页按「规则名 · 包名」挑，不用改规则也能临时换目标。

</td>
<td width="50%">

### 💾 备份与迁移
导出中心统一出三种文件：整机备份、规则包、诊断日志；导入只有一个入口，程序自己认出是备份还是规则包，规则包只做增量合并。

</td>
</tr>

<tr>
<td width="50%">

### 🧹 跳转后清空剪贴板
可按规则单独开关：跳成功后把剪贴板清掉，避免链接留在剪贴板里被别的 App 读到或被重复触发。

</td>
<td width="50%">

### ⏱ 提示岛分阶段
命中后先给 8 秒可操作的大岛，没人动就收成小岛再留 5 秒，小岛还能点开恢复，不挡视线也不丢入口。

</td>
</tr>

<tr>
<td width="50%">

### 🔢 验证码提取
短信里的验证码自动抽出来写进剪贴板；没开剪贴板时用超级岛提醒、右侧按钮复制，也能直接填进当前输入框。
填入前先问系统「现在焦点在哪」：明确不是输入框就不动键盘，是输入框才敲字，可开「填完自动提交」与逐位间隔；
每次填没填进去、为什么没填，诊断页都留一行。记录会注明是哪个卡槽收的码。支持空格拆开的码、9–24 位长 token；宁可给不出也不给错（日期、订单号、会员号、运单号、促销折扣一律跳过）。
填不进输入框时码不会丢，会留在剪贴板里等你自己粘。

</td>
<td width="50%">

### 📧 邮箱验证码
QQ 邮箱的通知里带码就直接取，通知取不到才走 IMAP 兜底：只读 `INBOX`、不置已读，白天 15 分钟起、夜里按小时，连续几轮没邮件再自动退避；授权码只存本机。码在图片里时用内置离线 OCR 识别，先提升对比度再放大重试。通知通道内置 11 个常见邮件 App 包名。

</td>
</tr>

<tr>
<td width="50%">

### 🛡 短信拦截与脱敏
黑名单号码整号拦截，关键词白名单优先放行、黑名单命中即拦；拦下的短信不弹岛、可按设置脱敏后再记。可选「取到验证码后删掉这条短信」和「拦截时连短信通知一起静音」。

</td>
<td width="50%">

### 🗃 记录与统计
验证码、短信、通知、通话、拦截五类记录收在同一页，按天统计命中与拦截条数，可按「未识别」筛出没取到码的那些。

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
2. 在 LSPosed 里启用本模块，并把要处理的应用加进作用域（复制直达注入 `system_server`，不需要另装监听服务）。
3. 在“云规则”页下载常用应用规则，或在“规则”页手动添加规则；也可以把自己攒的规则包直接从“设置 → 导入”丢进去（不用先选类型）。
4. 复制链接、地址、快递单号或指定文本。
5. 命中规则后，HyperCopy 会按设置直接跳转或弹出确认通知；有多条规则能命中时，可以点“其他”换目标。

---

## 监听方式与开销

只有一条路：**LSPosed**。hook 注入 `system_server` 的 `ClipboardService`，不额外启动常驻进程。每次复制先在系统进程里做一次触发正则粗筛，没命中就直接丢弃，连 HyperCopy 本体的进程都不会被唤醒。触发索引同步到系统进程时带指纹，规则没改动就不会重复编译正则；屏幕熄灭时的复制也直接跳过——那时既看不到通知，也打不开目标 App。

少数动作 hook 做不了，交给 root（`su -c`）：枚举分身用户（`pm list users`）、解冻被冻结的目标应用（`pm enable`）、绕过超级岛发送限制时临时断网。没给 root 时这些功能自动降级——分身不列、解冻提示改成「去应用详情页手动开」，其余不受影响。

1.3.0 起不再包含 Shizuku 支持：以前那套「前台服务 + `logcat` 监听 + 透明 Activity 读剪贴板」的方案已整体移除，少了常驻服务、少了免 root 的授权流程，行为只剩一条链路，好排查也好省电。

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

`category` 取 `link` / `text` / `address` / `express`；`actionMode` 取 `parse_and_open` / `direct_open` / `webview_resolve_and_open`。

| 字段 | 作用 |
| --- | --- |
| `priority` | 层号，越小越靠前；留 `0` 表示按 `groupKey` 自动推层（网盘链：云取 1 → 官方 2 → 浏览器 3）。 |
| `groupKey` | 归到哪条优先级链。留空则按规则名和包名自动归组。 |
| `clearClipboardAfterJump` | 跳转成功后清空剪贴板。 |
| `updatedAt` | 规则包合并时判新旧用；同 `id` 取更新的那条。 |
| `target.component` | 直达具体界面，`包名/类名`；只写包名时由目标 App 决定落点。 |

### 分组与优先级

同一组内的规则按「层号 → 命中次数 → 现有顺序」排，规则页展示的就是实际判定顺序，序号在每一层从 1 重新起算。网盘类默认是一条链：聚合解析（如云取）= 第一层，官方网盘 = 第二层，浏览器 = 第三层；B 站、抖音这类有固定偏好的组按包名顺序表分层。层号不用手填，导入或重装后会按 `groupKey` 重新推出来。

磁力、电驴是网盘类下的另一条独立链（`tool.magnet`），层号写在规则包里：115 = 1、云取 = 2、迅雷 = 3，和「网盘：云取 → 官方」互不干扰。

### 模板变量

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

## 诊断与测试

设置页 →「诊断与测试」，一个入口三件事：

- **规则诊断**：粘贴一条链接，按运行时的真实顺序逐条判定，把每条规则的结果摊开——命中、触发正则不匹配、提取不到参数、目标 App 未安装、已停用，以及最终拼出的地址；同层备选被更靠前的规则抢先时也会标出来。
- **通用测试**：直接跑一次链接规则与文本规则，看命中的是哪条、目标 App 是否受理这个 Intent，不跳出去也能判断“卡在哪一环”。
- **验证码测试**：给一段示例短信，看关键词与正则能不能提出码。

同一个入口里还有「导出」：整机备份、规则包、诊断日志。诊断日志会带上最近的运行记录；如果进程闪退过，还会附一段 `# crash`，里面是完整堆栈——报问题时导这个文件最快。

---

## 运行环境

- 支持 Android 13（API 33）及以上。
- **复制直达**依赖 LSPosed：需要 root，模块要装在 LSPosed 里并在作用域内启用。没启用时复制事件不会被捕获，
  App 仍可作为规则编辑、云规则下载与**规则诊断**工具使用。
- 分身枚举、冻结解冻、超级岛绕限制这三处额外需要 root 授权（`su`）；不授权只是这几项降级，不影响复制直达与验证码。
- 模块代码按进程注入：装新版本后，已经运行的目标 App 仍是旧代码，改过 hook 需要强停目标 App（钩在
  `system_server` 上的部分要重启手机）；只改规则、模板这类数据则无需重载。
- 「去除链接跟踪参数」只裁 `utm_*`、`spm`、`share_token` 这类统计键，`pwd`、`shareKey` 等业务参数一律不动。
- 设置项里的「自动检查更新」会在启动时读本仓库的 Releases，只做提示、不自动下载。
- 兼容性、已验证机型与回报模板见 [docs/compatibility.md](docs/compatibility.md)。没有实测记录的组合不标注为「支持」。

---

## 常见问题

**复制了但没反应？** 先看设置页顶部的监听状态：确认模块已在 LSPosed 作用域内启用，且装完/改过 hook 后重启过设备（钩在 `system_server` 上的部分要重启手机才生效）。

**同一个链接跳错了 App？** 规则页里同一分组内的顺序就是判定顺序，把更精确的规则排到前面即可；也可以改用「规则诊断」看是哪条抢先生效。

**想临时关掉某条规则？** 规则页直接关开关，不用删除；关掉后它不参与匹配，也不计入排序。

**明明收到了却提示「错过」？** 到「活动记录」切到「未识别」：`未识别` 是码在正文里但没提取出来，`图片码未识别` 是码在图片里，`过期 N 封` 是轮询被系统掐掉后恢复时那批码已过新鲜期（30 分钟）——三种成因不同，处理方向也不同。\n\n**某个页面闪退了？** 到「设置 → 导出 → 诊断日志」导出，文件里如果有 `# crash` 段，就是这次的堆栈，贴到 Issue 里即可定位。

**用 Foxmail 或系统自带邮件，验证码不弹？** 通知通道内置 11 个常见邮件 App 包名（QQ 邮箱、网易邮箱、Gmail、Outlook、Foxmail、各家系统邮件等），设置里还能自填包名；不在名单里时靠 IMAP 轮询兜底（目前只接了 QQ，只读 `INBOX`）。

**验证码在图片里？** v1.86 起支持：正文无码且邮件带图时会用内置离线 OCR（ML Kit 中文识别器）识别，只采信纯数字；认不出会记一条「图片码未识别」，并在首页「错过 N 条」里体现。识别前会先做灰度 + 对比度拉伸，仍不行再放大重试。

---

## 构建

需要 JDK 17 和 Android SDK（`compileSdk 37` / `minSdk 33` / `targetSdk 36`）：

```bash
gradle testDebugUnitTest   # 1086 条 JVM 单测
gradle assembleRelease     # release 走 minify + shrinkResources，只留 arm64-v8a / armeabi-v7a
```

CI 在 `.github/workflows/android-build.yml`，只能手动 dispatch（先 `testDebugUnitTest` 再编译 Release），产物为 `hypercopy-release-apk`。

---

## 给 Agent 的上手包（Skill）

仓库里带了一份可直接给 AI Agent 用的 skill：`skills/hypercopy/`。

- `SKILL.md`：三条主链路、稳定约定、已知坑、构建与发布摘要。
- `references/code-map.md`：功能 → 文件对照。
- `references/verification.md`：验证码提取的关键词、正则阈值、判定顺序、什么时候故意不给码。
- `references/release.md`：CI dispatch、签名核验、Release 与资产上传的正确姿势。

用法：把 `skills/hypercopy` 整个目录放进你 Agent 的 skills 目录（例如 `~/.agents/skills/`），或在会话里让 Agent 直接读 `skills/hypercopy/SKILL.md`。它写的是「约定与坑」，不是 API 文档——改代码前读一遍能少踩几个已知的雷。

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
- 当前维护：**shinnaluo**（规则体系、规则导入导出、云取三级退让、后台开销优化；验证码/拦截/记录三条线的能力移植与验收）
- 能力移植来源：[xinyi-relay](https://gitlab.com/magisk3171/xinyi-relay)（信驿 Relay，GPL-3.0）及其规则子模块 `magisk-smscode-rules`。验证码规则库、短信拦截与脱敏、取码后删短信、通知记录与统计这几块，结构取自该项目并按本项目的设置项与界面重写；规则数据另对齐了它的 `cn.general.default`、工行、中国移动等预设。

上游长期未更新，本仓库独立维护：规则文件由 [HyperCopy_Rules](https://github.com/shinnaluo/HyperCopy_Rules) 提供，版本发布在本仓库 Releases。

---

## 文档

- [更新记录](docs/CHANGELOG.md)：逐版说明。
- [路线图](docs/ROADMAP.md)：验证码提取这条线的完成项与剩余项，含方案取舍与验收标准。
- [规则编写指南](docs/rules-writing-guide.md)：字段、正则、模板变量、示例。
- [规则架构](docs/rules-architecture.md)：从剪贴板到跳转的完整链路。
- [文档首页](docs/README.md)：按「想干什么」索引全部文档。
- [兼容性](docs/compatibility.md)：运行条件、已知的系统差异、机型登记方式。
- [贡献指南](docs/contributing.md)：构建、验收、四条硬约束。
- [翻译](docs/translations.md)：源语言是中文，键集合与占位符规则。
- [界面截图](docs/screenshots.md)：需要哪几张、怎么截、放哪里。
- [Agent Skill](skills/hypercopy/SKILL.md)：给 AI 的上手包（代码地图、验证码规则、发布流程）。

---

## 更新记录

近期版本（完整记录见 [docs/CHANGELOG.md](docs/CHANGELOG.md)）：

- **1.4.0**：应用自己开的网页容器也能接管了——微信点聊天里的链接不再只能留在微信内置浏览器里，只要命中的规则指向具体 App 就直接跳过去（只命中浏览器兜底的照旧留在应用内，否则每个网页都会被弹出去）；首页状态卡与规则卡改成一左一右等宽，水印跟着卡宽收；拦截名单里已启用的应用自动置顶。单测 1086 条。
- **1.3.1**：清掉删 Shizuku 时留下的四处残留（退役事件类型、配置里的退役键、三条死文案、一条空测试）。
- **1.3.0**：去掉整套 Shizuku 支持，只留 LSPosed 一条监听路；填入验证码失败时把码留在剪贴板；伪码（订单号、会员号这类）统一挡掉。
- **1.382 ~ 1.373**：规则页从「只有跳转规则」长成四档并排——复制跳转 / 验证码提取 / 短信拦截 / 邮箱提取；顶部的分类与状态从两排横向胶囊收成两个圆角选择器，点开就地展开一张小卡片、选完自动收起，云规则里同样只留一个「类型」选择器加两个直达按钮，首屏不再被一排排按钮吃掉。邮箱标题判据搬到云端词表，页内可逐条删改、整份覆盖。
- **1.372 ~ 1.368**：整包备份补成真正的全量（拦截配置、五类记录、跳转历史、邮箱词表、删过的云规则名册、已加入的短信包）；「取到验证码后删掉这条短信」「拦截时连短信通知一起静音」从占位变成真生效；验证码规则库补上四道闸——规则启停有回落记录、拦截不再被验证码总开关牵着走；邮件判定分三档（主题判意图、发件人不再放水、弱信号限流），夜间不再单独一档，版本号去掉 `v` 前缀。
- **1.367 ~ 1.360**：通知记录把「应用推了什么」记进记录页；拦截规则设置页的黑名单、关键词白/黑名单、开关都能点能存；验证码规则库按机构认码并写进记录；记录页分类型带统计，可按「未识别」筛出没取到码的那些。
- **1.359 ~ 1.343**：二十来轮一轮一修的收口——记录页复制只留一条路、云端规则解析不再把空壳当成功、数捕获组的两份实现收成一份、短信包关键词账移出主线程、邮件到了却一声不响的两个根因、页面内边距的手写四元组收成两个函数。
- **1.342 ~ 1.322**：原生「复制直达」——把系统复制气泡的目标换成规则命中的 App（1.321 才在真机上通：图标给 `null` 会让整条数据被系统丢掉）；十一条权限逐条对回调用点并钉成单测；候选页首帧不再等一个 shell 进程；Shizuku 那条路不再把整段规则匹配压在主线程。
- **1.321 ~ 1.296**：把「模块到底进没进目标进程」变成诊断页上看得见的一件事；系统链接缓存改用单调时钟，系统时间被回拨也不再永不过期；总开关关着时 QQ 邮箱卡头不再说「已接入」；取码进度卡的结论时间、规则页组间距、底部留白这些小账一次对齐。
- **v1.295 / v1.294**：二级页底部统一让开导航栏——`SecondaryPageScaffold` 把 `navigationBarsPadding()` 收进自己交给页面的修饰符，九个二级页一次生效，三键导航时最后一行不再压在导航条后面；邮箱页「其他邮箱」三行按通知使用权改口，没授权时明说这三家现在一条也收不到。
- **v1.293 ~ v1.277**：连续十七轮夜间自审，落到手上能感觉到的几条——邮箱验证码页补出「总开关」与「图片验证码识别」两张卡（后者原先夹在 QQ 邮箱卡的最后一行）；详情页关掉总开关后设置列表不再停在「已开启」；后台随手任务统一装了异常处理器，抛异常只记一行日志、不再把界面带走；日志级别开关的跨进程写挪出主线程，拨一下不再顿；匹配失败判定先跑正则再问 `PackageManager`，一条谁都不认的链接不再挨个查包；顺手清掉几个死形参、一个永不成立的按分组换包名分支等死代码。
- **v1.276**：邮箱页三处说法对齐——「其他邮箱」不再写「待开发」（网易 / Gmail / Outlook 本来就在内置名单里，通知监听一开就能取码）；「立即检查」行有自己的副标题，不再借页脚那段长说明；进度卡只把结论说一次，第二行只交代结论时间。
- **v1.275 / v1.274**：「立即检查」不再点了没反应——没开跑时在那一行说明原因（总开关关着 / 地址或授权码没填齐），撞上正在跑的那一轮就等它收工再读数；「未配置」和「换了账号」都不再留下上一个账号的结论时间。
- **v1.272 / v1.269**：邮箱取码一套口径——通知回调先判总开关再判包名，全机每条通知不再白做一次包名匹配；正文取码的关键词与自定义正则统一走同一份规则，改过词表后不再「正文有码却去跑 OCR」。
- **v1.267**：规则编辑页与主题设置页的页头大标题能跟着滚了（滚动修饰符原先被丢弃）；其余六个二级页本来就正常。
- **v1.261**：分组卡标题的「首选 X」按启用状态算——首选规则停用后不再点名它。
- **v1.259**：优先级弹窗的三级缩进从 82dp 收到 52dp，窄屏不再把规则名挤成两行。
- **v1.103**：候选去噪——浏览器兜底不再和专属 App 并列（淘宝短链只给淘宝，一条专属规则都没命中才轮到通用浏览器）；静态体检去掉「被前面规则抢先」这类假问题，只报正则写错、捕获组不存在、目标应用没装。
- **v1.102**：修掉复制后「处理异常 / 没反应」——排序与洗跟踪参数从含 `Regex` 静态实例的诊断文件里拆出来（零静态状态），占位符正则改 `lazy` + 兜底，排序和洗参数都改成失败即退回原状；异常摘要带上 cause 链与前 3 层栈帧，接收器失败升到基础级日志；诊断页「剪贴板链路」多一行「规则链路」自检；「交给系统」在未配分身时不再拼 `--user -1`，失败显示 `am` 真实原因。
- **v1.101**：先让「为什么没反应」能被看见——诊断页新增「剪贴板链路」（最近一次收到文本的时间/来源/字数），导出日志级别不足时自动切调试并提示复现，`ClipboardTextHandler` 两处静默 return 补记活动记录；「验证码测试」并入通用测试卡，一次判四档；超级岛探测卡片改为满宽。
- **v1.100**：冲突清单清零——规则优先于系统链接（只命中浏览器兜底时才交系统链接）、同一封验证码邮件只派发一次、分身歧义时点候选页能同时选用户和目标、清空剪贴板前比对内容、跳转岛与验证码岛不再互相顶掉。
- **v1.99**：修掉自家写入的剪贴板回流——跳转历史、诊断报告、规则占位符复制后不再被当成新复制二次弹岛；自家标签统一成 `hypercopy:` 前缀。
- **v1.98**：修好「淘宝分享复制不弹岛」——剪贴板 item 带 Intent / Uri 时不再被当成非文本丢掉，改为逐条 item 取纯文本 / HTML / 网页链接，并补上放弃时的日志。
- **v1.97**：后台功耗收口——轮询按白天/夜间与空查连击自适应退避（15 分钟 → 1 小时），亮屏补查冷却 2–15 分钟，邮件通知先过意图词门再决定 OCR 和即时收信，图片识别按邮箱 App 加 60 秒冷却。
- **v1.96**：过期被跳过的邮件不再静默，记一条「过期 N 封（最早 X 前）」，进「未识别」筛选。
- **v1.95**：活动记录页加「全部 / 未识别」筛选，判据与首页计数共用 `isCodeMiss`。
- **v1.94**：图片码第二次尝试改为灰度 + 对比度拉伸，放大降为兜底。
- **v1.93**：首页活动记录行显示「错过 N 条（图 M）」。
- **v1.92**：图片码放大重试一次（有字没数字时触发，限 4 秒，仅第一张图）。
- **v1.91 / v1.90 / v1.89**：图码未识别记录带发件人；识别失败不再静默；旧邮件按 `Date` 判新鲜度、首次运行只记账、短信与邮件同码 60 秒去重、通知附图直接 OCR。
- **v1.88 / v1.87**：长 token 兜底、空格拆码拼接、`off` 词边界、全角数字归一、9 位以上看订单/电话语境。
- **v1.86**：超长 token、通知通道扩到 11 个包名、促销语境误报抑制、内置离线图片 OCR（包体 47.9MB → 24.7MB）。
- **v1.83**：导入入口自动认文件；诊断与测试全量兜底，闪退堆栈落盘后可随诊断日志导出。
- **v1.82**：命中次数改数活动记录并与开关齐平；分层序号每层从 1 起；云规则按「包名 + 名字主干」判已装；同 App 跨层合并一行。
- **v1.81**：提示岛分阶段——大岛 8 秒 → 小岛 5 秒 → 消失，点小岛可再展开。

---

## 许可证

[GPL-3.0](LICENSE)。因为上述验证码与拦截能力移植自信驿 Relay（GPL-3.0），本仓库整体按 GPL-3.0 发布：分发二进制或修改版时需要一并提供源码。欢迎 Issue 与 PR。

<div align="center">

Made with ❤️ for Android users

[![Star History](https://img.shields.io/github/stars/shinnaluo/HyperCopy?style=social)](https://github.com/shinnaluo/HyperCopy)

</div>
