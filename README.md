<p align="center">
  <img src="docs/penny.png" width="108" alt="白眼睛的 Penny">
</p>
<h1 align="center">Penny Ride</h1>
<p align="center">把想法记在小屋里，让 Penny 陪你用手机。</p>
<p align="center">中文 Android 应用 · ChatGPT 实时语音 · 智谱 AutoGLM · 通义千问</p>

<p align="center">
  <a href="https://github.com/Vannifaye/penny-ride/releases/download/v0.1.28-penny.14/Penny-Ride-0.1.28-penny.14.apk"><img src="docs/download.svg" width="340" alt="下载 Android APK · penny.14"></a>
</p>
<p align="center">Android 13+ · ARM 手机 · 约 23 MB · <a href="https://github.com/Vannifaye/penny-ride/releases/tag/v0.1.28-penny.14">版本说明</a> · <a href="#校验安装包">校验安装包</a></p>

Penny Ride 是基于 [Joyride](https://github.com/fundotinc/joyride) 的独立修改版。感谢 **Thomas Dimson 和所有 Joyride 贡献者** 开放源码，让这个项目有了起点。[原始版本与许可](UPSTREAM.md)

![Penny 小屋与通义千问设置示意图](docs/guide.png)

*左边是小屋首页，右边是自定义 AI 设置。图片按界面设计绘制，使用示例数据，非真机截图。*

## 第一次打开

想记一件事，可以直接点右上角的 **＋**，写下「明天下午三点开项目会」。核对日期和时间，选好提前多久提醒，再保存。也可以把网页从浏览器分享到小屋，稍后通过收藏的链接回到原文。

| 你想做什么 | 从哪里开始 | 需要什么 |
| --- | --- | --- |
| 记事、存灵感、设置日常提醒、和 Penny 互动 | 小屋首页的记事、灵感、日常 | 本地可用，无需 AI 账号。提醒需要通知权限 |
| 边说边用手机 | 选择 ChatGPT，点「开始语音」 | 支持相关服务的 ChatGPT 账号、网络、麦克风与按需授权 |
| 让模型帮忙找下一步 | 选择智谱或千问，点「开始任务」 | Android 14 或更新版本、无障碍控制、可用的视觉模型与 API 密钥 |

## 选择自己的 AI

从小屋左上角 **••• → AI 模式** 进入。切换模式会保留 ChatGPT 登录信息。两组 API 配置独立保存，点开已有配置并选择「保存并切换」即可重新使用。修改地址后，请为新地址重新输入密钥。

| 配置 | 默认 API 地址 | 默认模型 | 服务商资料 |
| --- | --- | --- | --- |
| 智谱 AutoGLM | `https://open.bigmodel.cn/api/paas/v4` | `autoglm-phone` | [智谱开放平台](https://bigmodel.cn/) · [Open-AutoGLM](https://github.com/zai-org/Open-AutoGLM) |
| 通义千问 | `https://dashscope.aliyuncs.com/compatible-mode/v1` | `qwen3-vl-plus` | [阿里云百炼](https://bailian.console.aliyun.com/) · [视觉理解文档](https://help.aliyun.com/zh/model-studio/vision) |

支持接受图片与文字的 OpenAI 兼容接口。可以填 HTTPS 基础地址或完整的 `/chat/completions` 地址。请按你的服务地区、账号权限和模型供应情况调整预设。API 费用由服务商收取。项目不提供公共密钥。

### 试一次窗口分析

1. 在「开始任务」里写下「在哪里修改字体大小？」。确认接收方地址，打开悬浮助手。
2. 切到一个没有私人信息的应用，例如阅读器的外观页。收起键盘，点 **分析当前窗口**。这一步会把任务文字和一张当前应用窗口的截图发给所选服务。
3. 阅读模型建议。只有符合指定格式、坐标有效且窗口尺寸匹配的单次点击才会出现 **确认点按**。确认后，应用在本机重新比对画面，画面有变化就放弃本次点按。其余建议需手动完成。
4. 要看下一步，再点分析。点 **结束** 可关闭悬浮助手。已发出的请求无法撤回。助手也会在锁屏或约三分钟后关闭。

自定义模式目前逐步分析，不提供 ChatGPT 的实时语音会话。模型可能看错位置，请勿用它处理支付、账号授权、验证码或删除操作。

### 使用 ChatGPT

切回 ChatGPT，点「开始语音」。如果浏览器提示会话失效，可在登录页选择设备码登录。只使用自己刚在应用内发起的代码，在 [OpenAI 设备授权页](https://auth.openai.com/codex/device) 核对授权对象后输入。第三方授权可能显示 Codex。若信息与预期不符，请停止。登录成功也需要账号具备相应的服务权限。

## 隐私与边界

- 模型配置由 Android Keystore 保护的 AES-GCM 密钥加密保存在本机，可在配置页清除。不要把密钥放进 URL、截图、Issue 或源码。仅使用你信任的服务地址，接口会收到你的密钥。
- 自定义模式不会自动上传小屋记录。窗口里可见的文字和图片也会出现在截图中。敏感输入、受保护窗口及系统界面可能无法分析。关闭助手不会撤销系统无障碍授权。
- ChatGPT 会话沿用上游的语音与控制机制，涉及麦克风、屏幕和应用操作。请按需授权并在使用完毕后停止。系统可能延迟本地提醒。
- 当前版本为实验版。自定义接口的请求构造与返回解析使用模拟数据测试，未完成两家真实账号与真机端到端验证。

## 校验安装包

penny.14 的 SHA-256 为 `ebf7afe3b97dc4114191a53e4e471e1543bf7ebb823bc092d29e3450c500393c`。

## 从源码运行

Android 13+，ARM64 / ARMv7。应用标识为 `app.pennyride.android`。开发环境使用 JDK 21、Android SDK Platform 37、Build Tools 37.0.0、Gradle 9.6.1 和 Node.js 24。配置好 `JAVA_HOME` 与 `ANDROID_HOME`，确保本地回调测试端口 1455 空闲。

```sh
git clone https://github.com/Vannifaye/penny-ride.git
cd penny-ride
sh gradlew :app:testDebugUnitTest :app:assembleDebug
node --test tests/*.test.mjs
```

调试包在 `app/build/outputs/apk/debug/`，使用独立的应用标识。运行 `sh gradlew :app:assembleRelease` 可生成发布包，默认未签名。覆盖安装需要相同的签名，仓库不包含发布密钥。

## 致谢与许可

- [Joyride · fundotinc](https://github.com/fundotinc/joyride) · [上游源码快照](https://github.com/fundotinc/joyride/tree/791ba435add225aaad7c7bdd28a746b313388b17) · Copyright (c) 2026 Thomas Dimson and contributors · [MIT](LICENSE)
- [nOS setup artwork 许可与修改说明](app/src/main/assets/licenses/nos-setup.txt) · Apache License 2.0
- 感谢 [Open-AutoGLM](https://github.com/zai-org/Open-AutoGLM) 和 [通义千问](https://qwen.ai/) 提供的模型与接口资料。

Penny Ride 是独立项目，与上述项目及服务商没有官方隶属关系。Penny 图形与品牌素材未另行授予商标使用权。
