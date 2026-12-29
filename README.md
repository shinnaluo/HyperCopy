<div align="center">

<img src="https://github.com/user-attachments/assets/3eb5e54f-0dee-4368-86fe-16bd94615f07" width="120" height="120" style="border-radius: 24px;" alt="HyperIsland Icon"/>

# HyperCopy

**复制内容后直达目标 App 的 Android LSPosed 模块，外加短信 / QQ 邮箱验证码提取。**

[English](README_EN.md) · 简体中文

</div>

---

## 是什么

自用维护的 Android 模块（包名 `io.github.hypercopy`，Android 13 及以上），hook 注入 `system_server`，无常驻进程。三条主链路：

- **复制直达**：监听剪贴板，命中规则后直接跳到目标 App，省掉手动打开、搜索、粘贴；命中规则时可替换系统复制气泡的目标。
- **短信验证码**：自动抽出短信里的验证码写入剪贴板或填入当前输入框；填不进时留在剪贴板，诊断页记下每一步的原因。
- **邮箱验证码**：QQ 邮箱通知直取，取不到再走 IMAP 兜底（只读 `INBOX`、不置已读）；码在图片里时用内置离线 OCR 识别。

另有：点链接拦截（只接管交给系统的网页链接，命中规则就直达对应 App）、规则分组与优先级、多候选临时换目标、跳转后清剪贴板、短信拦截与脱敏、活动记录与统计、规则诊断、整机备份与规则包导出导入。

## 使用条件

- Android 13（API 33）及以上；复制直达需要在 LSPosed 里启用本模块并把目标应用加进作用域。
- 分身枚举、解冻被冻结应用、超级岛绕限制这三项额外需要 root（`su`）；不给 root 时这几项自动降级，其余功能不受影响。
- 未启用 LSPosed 时，App 仍可作为规则编辑、云规则下载与规则诊断工具使用。

## 使用

1. 安装后在 LSPosed 启用本模块，把要处理的应用加进作用域。
2. 在云规则页下载常用规则，或在规则页手动添加；也可以从「设置 → 导入」直接丢规则包或备份，程序自动识别类型。
3. 复制链接、地址、快递单号或指定文本；命中后按设置直接跳转或弹确认通知，多条命中时可在候选页临时换目标。

## 规则

规则保存在应用私有目录的 `rules.json`，字段、正则、模板变量与示例见 [规则编写指南](docs/rules-writing-guide.md)；从剪贴板到跳转的完整链路见 [规则架构](docs/rules-architecture.md)。

## 构建

需要 JDK 17 和 Android SDK（`compileSdk 37` / `minSdk 33` / `targetSdk 36`）：

```bash
gradle testDebugUnitTest   # JVM 单测
gradle assembleRelease     # release 走 minify + shrinkResources，仅 arm64-v8a
```

## 文档

- [更新记录](docs/CHANGELOG.md) · [路线图](docs/ROADMAP.md) · [兼容性](docs/compatibility.md)
- [规则编写指南](docs/rules-writing-guide.md) · [规则架构](docs/rules-architecture.md)
- [截图](docs/screenshots.md) · [翻译约定](docs/translations.md)

## 出处与许可证

本项目 fork 自 [1812z/HyperCopy](https://github.com/1812z/HyperCopy)，独立维护；验证码与短信拦截能力移植自 [xinyi-relay](https://gitlab.com/magisk3171/xinyi-relay)（信驿 Relay，GPL-3.0）。规则文件由 [HyperCopy_Rules](https://github.com/shinnaluo/HyperCopy_Rules) 提供。

整体按 [GPL-3.0](LICENSE) 发布：分发二进制或修改版时需要一并提供源码。
