# 正式发布构建

`Release` 工作流（`.github/workflows/main.yml`）支持以下触发方式：

- 推送以 `v` 开头的标签。
- 手动运行工作流，选择构建分支或标签，并提供 `tag_name`；构建完成后会创建该标签并发布 Release。

这两种操作都会正式发布。只需测试安装包时使用 **Beta Build**，不要启动 Release 工作流。

## 下载文件

发布页直接提供三个独立 APK 附件：

- `Mei_<标签>_arm64-v8a.apk`
- `Mei_<标签>_armeabi-v7a.apk`（32 位设备、电视盒子）
- `Mei_<标签>_x86_64.apk`

每个 APK 只包含对应 ABI 的原生库，不额外生成通用 APK，也不把安装包装成 ZIP 上传。32 位 ARM 原生库由 Rust USB 模块的 `armv7-linux-androideabi` 目标和 CMake 的 `armeabi-v7a` 分支产出。GitHub 自动提供的源码压缩包不属于应用安装包。

工作流沿用现有签名 Secrets；在上传前，公共脚本 `tools/ci/prepare-apks.py` 校验三个 APK 的签名及原生库架构。手动填写的发布说明优先于 `.github/release_notes.md`；保留预发布标签判断和已有 Release 跳过行为。

构建使用项目 Gradle Wrapper，并开启 `-PmeiAbiSplits=true`。普通本地构建默认仍沿用原有通用 APK 输出。

## 本 fork 的包名

`applicationId` 为 `mei.mei.xiaoming.ljyh223`，与上游正式包 `com.ljyh.mei` 是两个独立应用：
可以并存安装，数据库、偏好和登录态各自维护，也不能用本 fork 的包覆盖升级上游版本。

代码包名（`namespace`、`com.ljyh.mei` 下的 Kotlin 源码与 import）保持不变，只改安装身份。

## 免签名的构建

只想装到设备上试用时，用 **Build APK** 工作流（`.github/workflows/apk.yml`）。它不读取任何签名 Secrets，
产出同样按 `armeabi-v7a` / `arm64-v8a` / `x86_64` 拆分的 APK，默认构建 **release**：

- release 加 `-PmeiDebugSigning=true`，让 release 变体套用默认 debug keystore 签名：
  保留 R8 混淆与资源压缩，性能与正式包一致，下载后可以直接安装；
- 手动运行可以切到 `debug` 变体，便于看日志，但不要用它评估流畅度；
- 推送 `main` 或手动运行都会触发，产物在 Actions 的 artifact 里保留 14 天。

不要用 debug 包判断性能：debug 没有 R8 和资源压缩，Compose 在 debug 下也更慢。
在 64 位手机上安装 `armeabi-v7a` 包会退到 32 位进程，内存上限更低，也不能代表电视上的表现。
