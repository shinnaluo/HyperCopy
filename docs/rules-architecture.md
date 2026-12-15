# 规则架构

规则存在应用私有目录的 `rules.json`。UI、剪贴板处理和 Xposed Hook 共用同一套规则模型，避免「界面里看到的顺序」和「实际判定的顺序」变成两套逻辑。

## JSON 格式

```json
{
  "version": 1,
  "rules": [
    {
      "id": "uuid",
      "name": "bilibili 跳转",
      "category": "link",
      "enabled": true,
      "actionMode": "parse_and_open",
      "matchRegex": ".*BV1xx.*",
      "parameterRegex": ".*(BV1xx).*",
      "priority": 0,
      "groupKey": "media.bilibili",
      "clearClipboardAfterJump": false,
      "target": {
        "type": "url",
        "template": "bilibili://video/${p1}",
        "packageName": "tv.danmaku.bili",
        "action": "android.intent.action.VIEW",
        "component": ""
      },
      "createdAt": 1710000000000,
      "updatedAt": 1796500000000
    }
  ]
}
```

`rules.json` 是运行数据，不是发布物：发布、备份、互相交换用的都是规则包（见「规则包」一节）。

## 从剪贴板到跳转

1. 监听层拿到剪贴板文本（LSPosed hook / Shizuku 前台服务，见下节）。
2. `ClipboardTextHandler.handle(context, text, source)` 是唯一入口，做最终过滤：空文本、超长、重复、来源 App 在忽略列表里、目标是当前前台 App 等，都在这一步丢掉，并写一条 `Skipped` 活动记录。
3. `RuleRepository.readRules()` 读规则（带 TTL 缓存，规则改动后失效）。
4. 先看有没有「系统链接」配置命中：命中的话直接交给系统链接服务，写 `Matched`，不再走规则。
5. `resolveRuleCandidates(input, rules, packageManager, MAX_JUMP_CHOICES, isGenericBrowser)` 拿到候选列表，第一条是首选；没有候选则写 `NoMatch` 结束。
6. 按 `actionMode` 生成 Intent：
   - `parse_and_open`：`parameterRegex` 提取捕获组 → 替换 `target.template`；
   - `direct_open`：不解析，复制内容直接进模板（常用 `${input}`、`${url:input}`）；
   - `webview_resolve_and_open`：隐藏 WebView 加载短链，拦到 `bilibili://`、`snssdk1128://`、`intent://` 这类跳转后再启动。
7. `PendingJumpCoordinator.submit(context, jump, clearClipboardAfterJump, alternatives)` 统一负责「提示 / 直接跳」两种收敛方式，并处理跳转后是否清空剪贴板。
8. 结果写活动记录：`Matched` 带 `ruleId`，规则页的命中次数就是从这些事件数出来的。

## 监听层

监听层只产出「普通文本剪贴板事件」，规则匹配、去重、跳转都在 App 进程里做。原因是 Hook 跑在 `system_server`，把正则、WebView、启动第三方 App 塞进去只会拖累系统进程。

### LSPosed（Root）

- Hook `com.android.server.clipboard.ClipboardService` 的写入路径，作用域选「Android 系统」。
- 只接受 `MIMETYPE_TEXT_PLAIN` / `MIMETYPE_TEXT_HTML` 或可 `coerceToText()` 的单条文本；URI、Intent、图片、文件一律忽略。
- 先在系统进程里用触发正则做一次粗筛，没命中直接丢，连 App 进程都不会被唤醒。
- 触发索引同步时带指纹，规则没改动就不重复编译正则；屏幕熄灭时的复制直接跳过。
- 通过显式 Intent / 广播把文本交给 `ClipboardTextReceiver`。

### Shizuku（免 Root）

- 一个前台服务 + `logcat` 子进程检测剪贴板变化，息屏自动暂停、亮屏恢复。
- 每次变化用一条 shell 拉起透明 `ClipboardFloatingActivity` 读剪贴板（Android 10+ 后台读剪贴板受限），取前台包名与拉起 Activity 合并在同一次命令里。
- 读到的文本同样交给 `ClipboardTextHandler`，行为与 LSPosed 路径一致。

## 优先级链与候选

- 规则先按 `groupKey` 归组。`DefaultRuleGroups` 给了一套内置组与关键词/包名映射，网盘类统一挂在 `netdisk` 链上。
- 组内层号由 `priority` 决定；`priority == 0` 时按 `groupKey` + 包名推导（`inferTier`）：
  - 有固定 App 顺序的组（B 站、抖音）按顺序表；
  - 网盘链：聚合解析（云取）= 1 → 官方网盘 = 2 → 浏览器 = 3。
- 推导而不是存储，是为了让规则包在别的机器、重装之后仍然保持同样的优先级，不会带上对方的历史值。
- 同层再按实际命中次数排，命中次数来自活动记录的 `Matched` 事件（`EventLogRepository.matchedCounts`）。
- 规则页展示的顺序就是判定顺序；每层序号从 1 重新起算，同一 App 跨层级合并成一行（层号取最小值）。
- 候选里**不含浏览器兜底**：只要有一条专属规则命中，通用浏览器（能打开任意网址的那几个包）就不进候选——它是兜底，不是选项。一条专属规则都没命中时才轮到它。

## 提示与候选交互

- `PendingJumpCoordinator` 收口所有「要不要跳、怎么问」的逻辑，避免通知、超级岛、直接跳三条路径各写一遍。
- 大岛：主按钮 + 次级候选（「其他」）按钮，展示 8 秒。
- 8 秒内没人操作 → 收成小岛，再留 5 秒；点小岛通过 `Config.ACTION_EXPAND_JUMP` 广播重新展开。
- 小岛 5 秒无操作 → 消失。
- 候选页 `JumpChoicePage` 列出全部候选，副标题「规则名 · 包名」，首选带标记。
- 跳转成功后按规则的 `clearClipboardAfterJump` 决定是否清空剪贴板。

## 规则包

- 规则包 = `{ "schemaVersion": 2, "rules": [...] }`，也可以是不带外层对象的裸 JSON 数组。
- 导入按 `id` 合并：同 `id` 取 `updatedAt` 更新的那条；新增 / 覆盖 / 不变三个计数会在确认框里先摆出来。
- 导出规则包是全量；导入是增量，两者不对称是有意的——备份文件才做「全量覆盖」。
- 备份包（整机）与规则包共用一个导入入口，由 `FullBackup.detect` 先判类型：我方备份 → 全量快照恢复；只含 `rules` → 增量合并；都不是 → 直接拒绝。

## 云规则

- 规则索引来自 `HyperCopy_Rules` 仓库的 `index.json`，每条带 hash，用于判「本地这份是不是旧的」。
- 已装判断按「包名 + 去掉括号备注的名字主干」匹配，处理的是「同一份规则被改过名字」的情况；回到前台时刷新一次，下载完立刻变成已装。

## 诊断与测试

- `diagnoseRules` 按运行时顺序逐条判定，产出 `RuleDiagnosis`：命中、触发正则不匹配、提取失败、目标未安装、已停用，以及最终地址。
- `auditRules` 是静态体检，不需要输入文本，只看规则本身：触发正则编译失败、模板引用的捕获组不存在、目标未安装。**不查「被前面的规则抢先」**——分层退让本来就会让同一条链接正则在多层重复出现，报出来全是假问题。
- 「谁是通用浏览器」由 `SystemLinkHandler.isGenericWebPackage` 统一回答（查能处理 `example.com` 的包），候选过滤和「规则 vs 系统链接」共用这一份口径。
- 两者都只读规则与包管理器，不触发跳转，所以可以在诊断页随便跑。
- 崩溃栈由 `HyperLog.recordCrash` 落盘，`HyperLog.dump()` 在导出日志时追加 `# crash` 段。