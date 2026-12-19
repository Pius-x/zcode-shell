# zcode-shell

ZCode Web 远控（`https://zcode.z.ai/remote/v4?...`）的 Android 全屏壳。

浏览器里打开 ZCode 远控做不到全屏（地址栏、工具栏占位），手感别扭；本 App 用纯 WebView 加载链接，做到：

- **全屏**：没有地址栏/工具栏，只有一个 WebView
- **状态栏保留但不割裂**：内容区从状态栏下沿开始；状态栏、导航条区域的颜色自动跟随页面背景（读 `theme-color` / `body` 背景色），系统栏图标明暗同步切换
- **链接可配置**：首次打开进入配置页，粘贴链接点「打开」即可，自动记住

## 使用

1. 安装 APK，桌面出现「ZCode」图标
2. 首次打开进入「全屏链接」页，粘贴链接 → 点「打开」
3. 之后直接全屏加载上次链接
4. 改链接：桌面长按 App 图标 → 应用信息 → 存储 → 清除数据，再打开 App 即为空配置页

## 构建

环境：JDK 17、Android SDK 35、Gradle 8.11+。

```bash
# local.properties 里写 sdk.dir=...（或设置 ANDROID_HOME）
./gradlew assembleRelease
```

产物：`app/build/outputs/apk/release/app-release.apk`（当前用 debug 签名，自用可直接安装）。

## 说明

- 纯平台 API，零第三方依赖
- 返回键走网页历史；返回到底弹出配置页
- 文件上传、下载（Android 10+ 走 DownloadManager）、站外链接跳系统浏览器
- 站外链接交给系统浏览器是有意为之（Google 等登录方式会拒绝 WebView）
