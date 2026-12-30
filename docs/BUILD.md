# 从源码恢复 SayLess 0.4.0

本仓库保存的是 Android 客户端的**恢复版源码**。原签名 APK 见 [v0.4.0](https://github.com/Lyhlii/SayLess/releases/tag/v0.4.0)。只想安装的用户请下载 APK。

## 恢复范围

- 以保留的开发记录和发布 APK 为依据，恢复了页面、Java 客户端、资源、打包和检查脚本。部分旧版原生功能从同一应用的编译产物还原，并重新整理了权限回调、文件处理、后台通知和屏幕翻译逻辑。
- 语音模型、示例音频及 ARM64 原生运行库通过原版 APK 提取。`restore_assets.py` 只接受指定大小及 SHA-256 完全相符的原包，仅解出白名单内的 11 个资源文件。它不会提取 `classes.dex` 用作编译结果。
- 发布前在 Windows 对照原签名包检查了重建结果。排除签名后共 50 个文件，49 个内容逐字节相同，差异是重新编译的 `classes.dex`。资源表相同，ZIP 对齐通过。重建源码不保证与原始编辑文件、程序字节码或所有运行行为完全相同。
- 不含原发布私钥、个人配置、对话、配对记录及 Windows 配套工程。用新签名构建的版本不能直接覆盖原签名应用。

## 目录

- `web/index.html` 包含「我」和新用户设置页的两个入口。普通网页预览没有原生连接功能。
- `web/app.css`、`web/ui.js` 负责界面、配色和消息显示。`web/voice.js` 和 `web/spoken.js` 管理播放、试听和朗读用的文字转换。
- `android/src/app/homebound/` 里的 `LocalReader`、`SystemReader`、`ReaderFocus` 负责本机和系统语音，`AsrLocal`、`RecBridge`、`SpeechBridge` 处理语音输入。
- `android/src/app/homebound/MainActivity.java` 处理本地页点击、拍照权限和原有页面生命周期。
- `android/src/com/yu/pocket/` 包含归航的配对、扫码、桌面、手势、会话和授权保存。复用 PocketDesk 的原协议。
- `android/libs/` 与 `android/assets/licenses/` 包含归航的运行依赖和授权说明。保留原 SayLess 的语音模型和本地库。
- `third_party/` 记录[第三方组件、许可及模型说明](../third_party/README.md)。

## 在 Windows 构建

安装 Python 3.10+、JDK 17、Android SDK Platform 34 和 Build Tools 34.0.0。将 `JAVA_HOME` 和 `ANDROID_HOME` 分别设到 JDK 与 SDK 的根目录。在源码根目录用 PowerShell 执行以下命令。

```powershell
python -B -X utf8 .\restore_assets.py
python -B -X utf8 .\build.py
```

第一条命令从 GitHub 发布页下载约 112.3 MiB 的原签名安装包。如果已经下载，直接指定文件，省去重复下载。

```powershell
python -B -X utf8 .\restore_assets.py --apk "$HOME\Downloads\SayLess-0.4.0.apk"
python -B -X utf8 .\build.py
```

默认输出 `build/SayLess-0.4.0-unsigned.apk` 及测试用的 `build/classes.jar`。未签名包不能直接安装。需要自行签名时，仅在本地进程设置 `SAYLESS_KEYSTORE`、`SAYLESS_STORE_PASS`。如果私钥密码不同，再设 `SAYLESS_KEY_PASS`。构建脚本会额外生成 `build/SayLess-0.4.0.apk`。可设置 `SAYLESS_REFERENCE_APK` 指向同一签名者以前发布的安装包，证书不符时脚本会拒绝生成更新包。不要提交任何密钥、密码、备份或令牌。

## 验证

- `checks/web.cjs` 需要 Node.js、Playwright 及 Chrome 或 Edge。运行 `node checks/web.cjs`，使用临时数据在本机检查首次设置、个人页、明暗主题、窄屏和横屏。测试不连接模型。
- 使用同一环境运行 `node checks/layout.cjs` 验证配色和字号、导航、长文本和键盘布局，运行 `node checks/voice.cjs` 验证朗读和录音交互。浏览器测试使用模拟服务、临时对话、合成音频，不需要密钥或麦克风。
- `checks/EntryTest.java`、`checks/VoiceTest.java`、`checks/RecoveryTest.java` 和 `checks/PocketDeskTest.java` 通过 JUnit 4.13.2、Robolectric 4.14.1 运行，模拟 Android 14。归航测试使用原生图像解码。桌面联调用原 PocketDesk 的 `SyntheticBridge.dll` 合成测试画面，限制在本机回环地址。没有测试电脑端时可跳过这三项。
- 本次核验了原包签名及兼容资源，并完成了构建、页面测试、Android 模拟测试和电脑端合成画面联调。实体手机上的麦克风、耳机、语音引擎、摄像头、密钥库、跨设备 Wi-Fi 与外出流量，以及真实在线语音服务，仍需在自己的设备和配置上验证。

完成构建后，可运行以下两条命令。第一条从 Maven Central 和 Google Maven 下载约 500 MB 的测试依赖，仅供本地测试使用。第二条默认运行 27 项客户端测试。

```powershell
python -B -X utf8 .\checks\test_deps.py
python -B -X utf8 .\checks\android_tests.py
```

完整联调需另外准备原归航工程内的合成测试服务。运行第二条命令时附加 `--dotnet <dotnet.exe 的路径> --fixture <SyntheticBridge.dll 的路径>`，共执行 30 项测试。

默认客户端检查包含入口、语音、文件名、位置授权回调、翻译分句、推送来源、存储隔离和归航客户端逻辑。附加的三个本地回环测试使用合成桌面验证授权与连接，未连接个人电脑桌面。
