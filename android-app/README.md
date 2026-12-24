# 米家 API Android

这是 `mijia-api` 的 Android 客户端工程，位于 `android-app/`，原 Python API 保持不变。

## 已移植到数据层

- Kotlin/Compose Android 工程
- 米家云端加密请求：nonce、signed nonce、RC4、signature
- 认证字段保存与清除
- 二维码登录准备、待扫码状态和扫码完成长轮询入口
- 家庭和房间列表
- 设备列表与在线状态
- MIoT 属性读取与写入 API
- MIoT 动作调用 API
- 手动场景列表与执行
- GitHub Actions Debug APK 构建

## 当前界面

第一版界面已经支持：

- 准备扫码登录
- 打开二维码登录链接
- 扫码完成后提交长轮询
- 同步家庭、房间、设备和场景
- 点击场景执行
- 清除本地认证

## 尚未完成

- 设备规格 `miot-spec.org` 的 Android 解析和动态属性控制面板
- 设备详情页中的开关、亮度、温度等快捷控件
- Token 失效后的自动刷新
- Release 签名 APK
- 真机端到端登录与设备控制验证

这些部分不能仅靠静态代码安全确认，必须在 GitHub Actions 编译并用真实米家账号、真实设备验证。不要把当前 Debug APK 当作完整生产版。

原项目使用 GPL-3.0-or-later。此 Android 子工程是基于原项目协议的改造，发布 APK 时应同时提供对应源码与许可证。
