# 贡献指南

改动这个仓库前，先读这一页。它只写「必须知道」的部分，细节看代码里的注释——这个项目的注释密度是刻意的，**为什么这么写**比**写了什么**更重要。

## 环境

```bash
# JDK 17+（CI 用 21）
gradle :app:compileReleaseKotlin :app:testDebugUnitTest
```

没有 Gradle 包装器，用本机 `gradle`（9.x 已验证）。构建产物在 `app/build/outputs/apk/`。

## 提交前必须过的三道关

1. **编译零错误**：输出里出现 `e:` 行就是编译失败，别拿警告当通过。
2. **单测全绿**：`testDebugUnitTest` 必须 `failures=0 errors=0`，并且**报出实际条数**。
3. **只改一类事**：一个提交只做一件事。混着改，出问题时没法回滚。

## 会被测试直接拦住的改动

仓库里有一批「守规矩」的测试，改错方向会红：

| 测试 | 拦什么 |
|---|---|
| `UnusedImportTest` | 删了函数却留着 import |
| `DeadCodeGuardTest` | 新增了没人调用的代码 |
| `StringsParityTest` | 中英文键集合不一致、占位符不匹配 |
| `ManifestPermissionAuditTest` | 悄悄加了权限 |
| `DialogListHeightTest` | 弹窗里的列表没设高度上限 |
| `CloudPackWriteOffMainThreadTest` 等 | 落盘跑在主线程 |

新增纯函数请一并补单测（`app/src/test`）。**读源码做断言的测试**要把函数写成语句体——表达式体会让花括号配平截断。

## 四条硬约束

1. **不改验证码判定口径**。`SmsCodeExtractor` 的取舍是被大量真实短信磨出来的（长 token、日期误报、被空格拆开的码），改之前先跑 `docs/rules-writing-guide.md` 里的样例。
2. **不动跳转优先级**。规则/系统链接的先后、`queryIntentActivities` 的顺序、规则排序（使用次数 → 分组层级 → 云取/官方/浏览器兜底）都是用户可感知的行为。要改先开 Issue 说清「改成什么、为什么更好」，别夹在别的提交里。
3. **不新增敏感权限**，尤其不引入联网上报。默认离线，是这里的产品前提。
4. **不写死包名去抢系统行为**。例如「强制用某个浏览器打开」——兜底必须问系统（`queryIntentActivities`），不能 `setPackage` 硬指定。

## 代码风格

- 注释写「为什么」，不写「做了什么」。凡是有反直觉的取舍，必须留一段说明当初踩了什么坑。
- 文案一律走 `strings.xml`，中英两份同步；禁止在 Kotlin 里硬编码中文 UI 字符串。
- 主线程不碰 IO：落盘、网络、正则大批量编译都进 `AppIoScope` / 后台线程。
- 新增依赖要先问：这个能不能用现有代码写完？

## 提交信息

```
<type>(<scope>): <一句话说清改了什么>

为什么改（问题现象 / 触发条件）
怎么改（关键取舍）
影响面（单测条数变化、需要真机验证的点）
```

`type` 用 `feat` / `fix` / `perf` / `refactor` / `docs` / `chore`。

## 发布

出包走 GitHub Actions 的 `android-build.yml`（手动 dispatch），产物是 `app-release.apk`。版本号改 `app/build.gradle.kts` 的 `versionCode` / `versionName`，同时在 `docs/CHANGELOG.md` 顶部加一段。发版后别忘了同步 LSPosed 模块仓库的条目，否则新用户装到的还是旧版。
