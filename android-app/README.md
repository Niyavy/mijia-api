# 米家 API Android

这是 `mijia-api` 的 Android 客户端工程，位于 `android-app/`，原 Python API 保持不变。

## 构建

在 GitHub Actions 中打开 **Android APK → Run workflow**。构建成功后下载 `mijia-api-debug-apk` Artifact。

## 当前已移植

- Kotlin/Compose Android 工程
- 米家云端加密请求：nonce、signed nonce、RC4、signature
- 认证字段保存与清除
- 二维码登录准备、二维码链接、待扫码状态和扫码完成长轮询入口
- 家庭和房间列表
- 设备列表与在线状态
- 官方 `miot-spec.org` 动态设备规格解析
- MIoT 属性读取与写入 API
- 常见开关和亮度快捷控制
- MIoT 动作调用 API
- 手动场景列表与执行

## 尚未完成

- Token 失效后的自动刷新
- 所有属性的通用输入控件（目前只对开关、亮度提供快捷控件）
- Release 签名 APK
- 真机端到端登录与设备控制验证

这些部分必须在 GitHub Actions 编译并使用真实米家账号、真实设备验证，不能仅凭静态代码宣称已完成。

原项目使用 GPL-3.0-or-later。此 Android 子工程是基于原项目协议的改造，发布 APK 时应同时提供对应源码与许可证。
