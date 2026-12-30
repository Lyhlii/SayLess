# 随附组件

原版安装包及恢复工程保留各组件自己的版权和许可。下列清单用于说明来源及恢复路径。本仓库的公开可读性不构成对全部代码、模型、声音或训练材料的统一商用授权。

| 组件 | 用途 | 来源与说明 |
| --- | --- | --- |
| ZXing Core 3.5.3 | 扫码 | [上游](https://github.com/zxing/zxing) · [许可](../android/assets/licenses/ZXing-LICENSE.txt) · [来源](../android/assets/licenses/ZXing-source.txt) |
| OkHttp 4.12.0、Okio JVM 3.6.0、Kotlin stdlib 1.9.25 | 归航连接与运行时 | [OkHttp](https://github.com/square/okhttp) · [Okio](https://github.com/square/okio) · [Kotlin](https://github.com/JetBrains/kotlin) · [Apache 2.0](../android/assets/licenses/OkHttp-Okio-Kotlin-LICENSE.txt) |
| SheetJS CE 0.18.5 | 表格读取 | [上游](https://github.com/SheetJS/sheetjs/tree/v0.18.5) · [许可](licenses/SheetJS-LICENSE.txt) |
| sherpa-onnx | 本机语音识别和合成 | Java 接口使用 [v2.0.3](https://github.com/k2-fsa/sherpa-onnx/tree/v2.0.3)，原生库来自原包 · [许可](licenses/sherpa-onnx-LICENSE.txt) |
| ONNX Runtime | 模型推理 | [上游](https://github.com/microsoft/onnxruntime) · [MIT 许可](licenses/ONNX-Runtime-LICENSE.txt) |

## 语音资源

- 原包内的普通话合成模型为 `zh_CN-xiao_ya-medium.onnx`。上游[小雅模型卡](https://huggingface.co/datasets/rhasspy/piper-checkpoints/commit/52588227e5a29f8c2afc6c31280e42119760ac86)将训练数据标注为仅限非商业使用。此处保留原包用于个人体验和恢复，不作商用授权。
- 识别端使用 Paraformer，模型、词表、读音词典及文本规范化资源沿用 APK 内的版本。现有材料不足以逐项确定这些文件的原始训练来源及授权范围。使用或再分发前，请单独核实适用的模型、数据及音频许可。
- [资源恢复脚本](../restore_assets.py)会校验原安装包并按清单取出对应文件。模型及本机运行库没有作为独立下载项另行发布。
