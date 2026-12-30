# SayLess · 安卓 AI 对话与语音

[![SayLess · 和 AI 聊聊，也听听它的声音](docs/images/cover.png)](https://github.com/Lyhlii/SayLess/releases/tag/v0.4.0)

**[下载 SayLess 0.4.0 原签名 APK（112.3 MiB）](https://github.com/Lyhlii/SayLess/releases/download/v0.4.0/SayLess-0.4.0.apk)**　·　[全部发布文件](https://github.com/Lyhlii/SayLess/releases/tag/v0.4.0)　·　[使用手册](docs/GUIDE.md)　·　[源码恢复与构建](docs/BUILD.md)

SayLess 把文字聊天、语音输入和中文朗读放在同一段对话里。按住说话，把旅行计划问出来。点一下回复下方的「朗读」，就能听小雅念给你听。出门前搜一下「海边」，又能翻到那份行李清单。

<p align="center">
  <img src="docs/images/conversations.png" width="23%" alt="对话列表与搜索">
  <img src="docs/images/listening.png" width="23%" alt="朗读回复并高亮文字">
  <img src="docs/images/voice.png" width="23%" alt="夜间模式下的语音设置">
  <img src="docs/images/pocketdesk.png" width="23%" alt="归航连接电脑">
</p>

## 第一次打开

1. **安装。** 在 Android 7.0 或更高版本的 arm64-v8a 手机上打开上方 APK。已安装同签名的 0.2.0 或 0.3.0 时，可先备份重要记录再覆盖安装。遇到签名冲突时请保留旧版并核对安装来源。
2. **接入模型。** 填写自己信任的兼容 OpenAI 的接口地址和 API 密钥。通常可自动选择模型，也可以在「更多选项」中填写模型 ID。聊天、附件与在线语音会按配置交给相应服务处理，可能产生费用。安装包不含密钥或免费额度。
3. **试试语音。** 点麦克风，按住说话。想先修改识别结果，打开「我 → 语音输入 → 先检查文字」。想听回复，点单条消息的「朗读」。自动朗读默认关闭。

> **只想连电脑？** 在首次设置页选择「用归航连接电脑」，或打开「我 → 归航」。需 Android 8.0 以上（含 8.0）及另行安装的 Windows 版 PocketDesk。电脑生成配对码，手机扫码，核对六位数字后在电脑端确认。本仓库只提供 Android 客户端。归航无需配置聊天模型。

## 这版能做什么

| 功能 | 用法 |
| --- | --- |
| 对话与搜索 | 搜标题和消息，左滑置顶。切换对话时，当前运行期间各自保留输入草稿。 |
| 语音输入 | 上滑取消录音，可选直接发送或先检查文字。支持仅用内置离线识别。 |
| 中文朗读 | 内置普通话女声小雅，支持舒缓、自然、轻快三种风格和 0.75 至 1.5 倍速。也可切换系统、云端和自建服务。离线朗读不需要联网，聊天仍依赖模型服务。 |
| 外观 | 12 套配色、4 档聊天字号。自动模式按手机时间在 6 点与 18 点切换明暗。 |
| 待办与工具 | 管理待办与备忘，按需开启到点推送。屏幕翻译需要支持图片输入的模型和截图授权。 |
| 归航 | 电脑端按需授权仅观看或键鼠控制。离开归航即断开当前连接，电脑端可撤销授权。 |

了解[录音、模型服务和权限如何使用](docs/GUIDE.md#数据权限和可选功能)，或查看[扫码配对与重新连接](docs/GUIDE.md#安装和配对)。

## 开发者与文件校验

这是 **0.4.0 的恢复版源码**。页面及大部分资源可直接查看，部分原生逻辑根据保留的开发记录和 APK 恢复。仓库提供 [Windows 构建和测试说明](docs/BUILD.md)、[第三方组件与模型说明](third_party/README.md) 和 [源码压缩包](https://github.com/Lyhlii/SayLess/releases/download/v0.4.0/SayLess-0.4.0-source.zip)。构建脚本复用校验过的原包内语音资源及原生库。原签名私钥不在仓库中，自行签名的版本无法覆盖原签名包。

| 0.4.0 原包 | 值 |
| --- | --- |
| 包名与版本号 | `app.homebound` · `14` |
| APK SHA-256 | `20dbe8cb3da38de533b1a479d45c0894f8624179cce32b26445ca6c8e4b3b78e` |
| 签名证书 SHA-256 | `5ec84a1cabf332b8fae2e4ea72287273e634d2809f87bfc691d921e8465cf33f` |
