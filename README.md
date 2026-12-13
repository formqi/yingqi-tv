# 映栖台

<img src="docs/images/yingqi.png" width="88" alt="映栖台图标">

映栖台是个直播播放器。平时可以从频道里找比赛，也可以把常用的直播链接存到收藏里。

## 首页

![映栖台 1.1 安卓电视首页](docs/images/home.jpg)

## 下载 1.1

安装文件也可以从 [GitHub Releases](https://github.com/formqi/yingqi-tv/releases/latest) 下载。

| 设备 | 文件 | 怎么用 |
| --- | --- | --- |
| 安卓电视、电视盒子 | [电视版 APK](downloads/yingqi-android-tv-1.1.apk) | 安装后用遥控器浏览。播放时按 ↓ 呼出底部菜单 |
| 安卓手机 | [手机版 APK](downloads/yingqi-android-mobile-1.1.apk) | 支持触屏和横竖屏，点画面呼出控制菜单 |

安卓两个版本均要求 Android 5.0 或更新版本。[文件校验值](downloads/SHA256SUMS)

## 可以看什么

- **安卓**目前有足球、篮球和电竞。可以按赛事或信号源筛选，打开直播后可以切换线路、收藏房间。支持的房间会显示弹幕，可以统一设置开关、颜色和范围。
- **电视直播**自带默认频道列表。观看时按确认键呼出频道列表，可按央视、卫视、地方台和国际频道筛选，左右键在所选分类里换台。打开栏目时，距上次成功同步满 6 小时会在后台检查更新，也可以点「刷新」。同步失败时保留已有列表。同一频道的多条线路会合并并优先播放响应较快的线路。自动播放时，内置线路失效会触发切换，所有线路都失败后会刷新目录，查找同一频道的新地址。[IPTV-org](https://github.com/iptv-org/iptv) · [vbskycn/iptv](https://github.com/vbskycn/iptv) · [akiralereal/iptv](https://github.com/akiralereal/iptv)
- **央视**使用中国移动 IPTV 的直播线路，在映栖内播放。线路可用性随网络和运营商变化。
- **导入频道**支持 UTF-8 M3U 文件或 HTTPS 频道列表。
- 电视上选「添加直播链接」会显示二维码。手机和电视连同一个局域网，用手机扫码填链接和收藏名称，提交前可以预览识别出的房间地址。手机版直接粘贴链接。

列表和播放取决于来源当时的状态。某条线路失效时，可以重新检查房间或切换信号。

## 构建

安卓使用 JDK 17 和 Android SDK 34。

```sh
./gradlew :app:testTvDebugUnitTest :app:testMobileDebugUnitTest
./gradlew :app:assembleTvRelease :app:assembleMobileRelease
```

安装自己构建的 Release APK 前需要签名。覆盖安装时，包名和签名须与已安装版本一致。

第三方组件各自适用原有许可。[安卓组件许可](app/src/main/assets/licenses)

## 反馈

遇到安装或播放问题，可以在 [Issues](https://github.com/formqi/yingqi-tv/issues) 留下设备型号、应用版本、来源和问题发生的时间。

## 免责声明

映栖台整理第三方公开提供的直播入口，节目由对应平台或权利人提供。本项目不提供直播节目托管、转播授权或付费内容访问权限。请只使用你有权访问的直播链接，并遵守相关法律和来源平台的规则。

节目内容、广告、准确性和服务可用性由来源决定。直播里出现的广告、收款码或投注信息与本项目无关。如你是权利人，并认为项目展示的入口涉及你的权利，可通过 Issues 联系，附上具体链接和权利说明，以便核查处理。

## 赞赏

如果映栖台帮你省了点找直播的时间，可以自愿请我喝杯咖啡。

<img src="docs/images/support-wechat.jpg" width="208" alt="微信赞赏收款码">
