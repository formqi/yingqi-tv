# 映栖台

<img src="docs/images/yingqi.png" width="88" alt="映栖台图标">

映栖台是个直播播放器。平时可以从频道里找比赛，也可以把常用的直播链接存到收藏里。

## 首页

![映栖台首页](docs/images/home.jpg)

## 下载 1.0

安装文件也可以从 [GitHub Releases](https://github.com/formqi/yingqi-tv/releases/latest) 下载。

| 设备 | 文件 | 怎么用 |
| --- | --- | --- |
| 安卓电视、电视盒子 | [电视版 APK](downloads/yingqi-android-tv-1.0.apk) | 安装后用遥控器浏览。播放时按 ↓ 呼出底部菜单 |
| 安卓手机 | [手机版 APK](downloads/yingqi-android-mobile-1.0.apk) | 支持触屏和横竖屏，点画面呼出控制菜单 |
| Windows x64 | [Windows EXE](downloads/yingqi-windows-x64-1.0.exe) | 双击 EXE，打开映栖台的独立窗口 |

安卓两个版本均要求 Android 5.0 或更新版本。[文件校验值](downloads/SHA256SUMS)

## 可以看什么

- **安卓**目前有足球、篮球和电竞。可以按赛事或信号源筛选，打开直播后切线路。支持的房间会显示弹幕，可以统一设置开关、颜色和范围。
- **Windows**首版支持海星公开房间、HTTPS 的 M3U8 和 MP4 直链，以及本机收藏。
- 电视上选「添加直播链接」会显示二维码。手机和电视连同一个局域网，用手机扫码填链接和收藏名称。手机版直接粘贴链接。

列表和播放取决于来源当时的状态。某条线路失效时，可以重新检查房间或切换信号。

## 构建

安卓使用 JDK 17 和 Android SDK 34。Windows 下用 `gradlew.bat`。

```sh
./gradlew :app:testTvDebugUnitTest :app:testMobileDebugUnitTest
./gradlew :app:assembleTvRelease :app:assembleMobileRelease
```

安装自己构建的 Release APK 前需要签名。覆盖安装时，包名和签名须与已安装版本一致。

Windows 启动程序的源码在 `desktop/`，使用 Go 1.22 或更新版本。

```sh
cd desktop
go test ./...
CGO_ENABLED=0 GOOS=windows GOARCH=amd64 go build -trimpath -ldflags="-s -w -H windowsgui" -o ../downloads/yingqi-windows-x64-1.0.exe .
```

第三方组件各自适用原有许可。[安卓组件许可](app/src/main/assets/licenses) · [hls.js 许可](desktop/web/hls.LICENSE) · [Windows 组件许可](desktop/third-party)

## 反馈

Windows 启动时如果提示缺少 WebView2，请安装 [WebView2 Runtime](https://developer.microsoft.com/microsoft-edge/webview2/) 后重新打开。

遇到安装或播放问题，可以在 [Issues](https://github.com/formqi/yingqi-tv/issues) 留下设备型号、应用版本、来源和问题发生的时间。

## 免责声明

映栖台整理第三方公开提供的直播入口，节目由对应平台或权利人提供。本项目不提供直播节目托管、转播授权或付费内容访问权限。请只使用你有权访问的直播链接，并遵守相关法律和来源平台的规则。

节目内容、广告、准确性和服务可用性由来源决定。直播里出现的广告、收款码或投注信息与本项目无关。如你是权利人，并认为项目展示的入口涉及你的权利，可通过 Issues 联系，附上具体链接和权利说明，以便核查处理。

## 赞赏

如果映栖台帮你省了点找直播的时间，可以自愿请我喝杯咖啡。

<img src="docs/images/support-wechat.jpg" width="208" alt="微信赞赏收款码">
