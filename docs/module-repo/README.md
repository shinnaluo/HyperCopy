# HyperCopy

**复制内容后，按规则直达目标 App 的 Android 链接跳转增强模块。**

[English](README_EN.md) | 简体中文

[![Release](https://img.shields.io/github/v/release/Xposed-Modules-Repo/io.github.hypercopy?style=flat-square&color=black)](https://github.com/Xposed-Modules-Repo/io.github.hypercopy/releases)
![Downloads](https://img.shields.io/github/downloads/Xposed-Modules-Repo/io.github.hypercopy/total?style=flat-square)
![Android](https://img.shields.io/badge/Android-13%2B-green?style=flat-square&logo=android)
![LSPosed](https://img.shields.io/badge/Framework-LSPosed-blueviolet?style=flat-square)
![Shizuku](https://img.shields.io/badge/No--Root-Shizuku-2196F3?style=flat-square)

源码与文档：[shinnaluo/HyperCopy](https://github.com/shinnaluo/HyperCopy)　规则仓库：[HyperCopy_Rules](https://github.com/shinnaluo/HyperCopy_Rules)

---

## 它解决什么

复制一段淘宝链接、快递单号、地址、磁力链或者验证码，通常要手动打开 App、等它自己读剪贴板、或者干脆粘贴进搜索框。
HyperCopy 监听剪贴板，命中规则就把内容带进目标 App 的对应页面；命中多条时列出来让你选，拿不准时先弹一条通知问一句。

## 核心能力

| 能力 | 说明 |
|---|---|
| **复制直达** | 命中规则后直接打开目标 App 的深链页面，覆盖商城、地图、快递、网盘、视频、社交等常见分类 |
| **规则体系** | 按「链接 / 文本 / 短信 / 邮箱」四档分类，支持正则与捕获组、模板变量、分组、优先级排序；可导入导出、可整包备份 |
| **云规则** | 内置云规则页，按类型检索、搜索、一键安装，也可自建规则替换 |
| **多候选与确认** | 命中多条时列候选，分身应用分行显示；确认方式可选通知、超级岛或直接打开 |
| **验证码** | 从短信、通知、邮箱（含图片验证码）取码，写入剪贴板并在 2 分钟后自动清理；可选做短信拦截与拦截记录 |
| **免 Root** | 支持 Shizuku 方案；有 Root / LSPosed 时走系统服务通道，开销更低 |

## 安装

1. 安装本模块；
2. **LSPosed**：启用模块后，作用域**只勾「系统框架（system）」**——hook 落在 `system_server` 的剪贴板服务里，勾单个 App 没有意义；
3. 或者授予 **Shizuku** 权限并保持授权常驻（免 Root）；
4. 打开模块，在「云规则」页下载需要的应用规则，或在「规则」页自己加；
5. 复制内容，命中即跳转，不命中就什么都不做。

要求 **Android 13 及以上**。模块自身不联网、不采集数据；云规则是唯一的网络请求，且只在你点「获取」时发生。

遇到机型与系统差异，先看[兼容性说明](https://github.com/shinnaluo/HyperCopy/blob/main/docs/compatibility.md)；要回报问题请到[主仓库 Issues](https://github.com/shinnaluo/HyperCopy/issues)，附机型、系统版本、监听方式与诊断日志。

## 致谢

原始作者 **1812z**；当前由 **shinnaluo** 维护（规则体系、云规则、导入导出、兜底链路与验证码相关能力）。
验证码能力移植自[信驿 Relay](https://gitlab.com/magisk3171/xinyi-relay)（GPL-3.0）。

完整说明、变更记录与许可证见[主仓库](https://github.com/shinnaluo/HyperCopy)。
