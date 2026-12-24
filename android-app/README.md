# 米家 API Android

这是 `mijia-api` 的 Android 客户端工程，位于 `android-app/`，原 Python API 保持不变。

## 已移植

- Kotlin/Compose Android 工程
- 米家云端加密请求：nonce、signed nonce、RC4、signature
- 加密认证字段本地保存
- 家庭和房间列表
- 设备列表与在线状态
- MIoT 属性读取与写入
- MIoT 动作调用
- 手动场景列表与执行
- GitHub Actions Debug APK 构建

## 登录说明

米家云登录使用小米账号二维码长轮询。Android 版本不能把账号密码硬编码进应用；下一步将接入 QR 图片展示、扫码长轮询和 Token 刷新。当前 `MijiaApi.saveAuth()` 接受登录流程返回的认证 JSON，并以 Android 私有 SharedPreferences 保存。

原项目使用 GPL-3.0-or-later。此 Android 子工程是基于原项目协议的改造，发布 APK 时应同时提供对应源码与许可证。
