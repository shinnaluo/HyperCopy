# 翻译

## 文件在哪

| 路径 | 语言 | 角色 |
|---|---|---|
| `app/src/main/res/values/strings.xml` | 中文 | **源语言**，所有新词条先加这里 |
| `app/src/main/res/values-en/strings.xml` | 英文 | 译文，键名与中文一一对应 |

目前各 820 条。

## 三条规则

1. **键集合必须完全一致**。`StringsParityTest` 会比对两边的键，少一个就红。
2. **占位符必须一致**。中文写 `%1$s`，英文也得是 `%1$s`，顺序和个数都不能变，否则运行时会崩或显示成字面量。
3. **不要在代码里拼中文**。所有 UI 文案走 `stringResource(R.string.xxx)`，带参数用 `stringResource(id, a, b)`。

## 加一种新语言

1. 复制 `values-en/strings.xml` 到 `values-<语言码>/strings.xml`（如 `values-ja`、`values-zh-rTW`）；
2. 逐条翻译，**只改值、不改键、不改占位符**；
3. 跑 `gradle :app:testDebugUnitTest`，确认 `StringsParityTest` 通过；
4. 提交，附一句「哪些词条拿不准」。

注意：`values-zh-rTW` 这类地区变体也要参与键集合比对，别只翻译一半就提交。

## 关于 Weblate / Crowdin

现在**不接**平台化翻译，原因写在这里免得反复讨论：

- 只有两种语言、820 条，平台接入的维护成本（账号、同步脚本、PR 机器人）高于收益；
- 平台会自动改文件格式（排序、缩进、转义），容易触发 `StringsParityTest` 与 diff 噪音；
- 现有流程是「一个 PR 改一个语言」，review 成本很低。

等出现第三种语言、或者外部译者超过三人，再评估接入。到那时需要先做两件事：把 `strings.xml` 按功能拆成多个文件（`strings_rules.xml`、`strings_sms.xml`…），以及给平台加一条「不排序、保留占位符」的配置。
