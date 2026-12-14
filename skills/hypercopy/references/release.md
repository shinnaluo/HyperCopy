# 构建与发布

## 本地构建

- JDK 17 + Android SDK；`compileSdk 37`、`minSdk 33`、`targetSdk 36`。
- release：`isMinifyEnabled = true` + `isShrinkResources = true`；`abiFilters` 只留 `arm64-v8a`、`armeabi-v7a`（去掉 x86 后包体从 47.9MB 降到 24.7MB）。
- 单测：`gradle testDebugUnitTest`（`testOptions.unitTests.isReturnDefaultValues = true`，所以 `android.util.*` 在单测里返回默认值/ null）。

```bash
gradle testDebugUnitTest
gradle assembleRelease
```

## CI

`.github/workflows/android-build.yml`，**只能手动 dispatch**（没有 push 触发）：

1. `testDebugUnitTest`
2. 编译 Release
3. 上传产物 `hypercopy-release-apk`（zip 里是 `app-release.apk`）

dispatch 请求体必须是**无 BOM** 的 `{"ref":"main"}`：

```bash
printf '%s' '{"ref":"main"}' > body.json
curl -X POST -H "Authorization: Bearer $GITHUB_TOKEN" \
  -H "Accept: application/vnd.github+json" \
  -H "Content-Type: application/json" \
  --data-binary @body.json \
  https://api.github.com/repos/shinnaluo/HyperCopy/actions/workflows/android-build.yml/dispatches
```

成功返回 `204`；带 BOM 会 `400`。

## 发 Release

1. 改 `app/build.gradle.kts` 的 `versionCode` / `versionName`（两者一起改，`versionCode` 单调递增）。
2. 更新 `docs/CHANGELOG.md`（新段放最上面）和 `docs/ROADMAP.md` 头部版本号。
3. 推送 → dispatch CI → 等 `conclusion=success`。
4. 下载产物 zip，解出 `app-release.apk`。
5. 核验签名证书 SHA256 与仓库维护者本机 keystore 一致（指纹不要凭记忆抄，用 `keytool -list -v` 或解 APK 证书现算，再与上一次 Release 的指纹比对；不一致说明换了 keystore，装不上去）。
6. 建 Release，`prerelease: false`（发了 prerelease，HACS / 更新检查看不到）。
7. 上传资产：
   - 弱网下 `uploads.github.com` 常报 `UND_ERR_SOCKET` / `Connection was aborted`，**优先用 curl**：
     ```bash
     curl --http1.1 -H "Expect:" \
       -H "Authorization: Bearer $GITHUB_TOKEN" \
       -H "Content-Type: application/vnd.android.package-archive" \
       -X POST --data-binary @HyperCopy-vX.Y.Z-release.apk \
       "https://uploads.github.com/repos/shinnaluo/HyperCopy/releases/<id>/assets?name=HyperCopy-vX.Y.Z-release.apk"
     ```
     失败就重试，通常第 2–4 次成功；`--retry 2` 也可加。
8. 核验：对比资产 `digest` 与本地 `sha256`；解 APK 里的 `AndroidManifest.xml`，按 **UTF-16** 搜版本串。

## 脚本化通道（可选）

本机长期用一套 `%TEMP%` 下的 node 脚本推 main（仓库本地没有 `.git`）：

- `hc_push_app.mjs`：比对本地与远端树，生成 spec；环境变量 `LOCAL_ROOT` / `SPEC_OUT` / `COMMIT_MESSAGE` / `REPO`。
- `hc_push_spec.mjs`：按 spec 提交；环境变量 `SPEC`。
- `hc_getart.mjs`：下载产物；`GH_TOKEN` / `ART_ID` / `OUT`（产物无扩展名，先复制成 `.zip` 再解）。
- `hc_mkrel179.mjs`：建 Release；`GITHUB_TOKEN` / `REPO` / `TAG` / `REL_NAME` / `BODY`（**文件路径**，不是正文）/ `APK`。

注意：

- 中文**不要**经 PowerShell 环境变量传给 node（会乱码坏 JSON）。要写中文提交信息，先生成 spec，再用 PowerShell 以 UTF-8 无 BOM 改写 `message` 字段，最后跑 `hc_push_spec.mjs`。
- 远端仓库若已有 `.git`，直接用 git 更省事；上面只是本机当前的做法。

## 发布口径

- 只发**正式版**，不发 prerelease。
- 每次发布同步更新 CHANGELOG；ROADMAP 的完成项标注版本号，删掉或划掉对应条目。
- 包体、sha256、Release/asset id 记在发布回复里，方便回查。