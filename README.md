# 映栖台

<img src="docs/images/yingqi-14.svg" width="88" alt="映栖台图标">

[![版本](https://img.shields.io/github/v/release/formqi/yingqi-tv?label=Release)](https://github.com/formqi/yingqi-tv/releases/latest)
[![下载](https://img.shields.io/github/downloads/formqi/yingqi-tv/total?label=Release%20assets)](https://github.com/formqi/yingqi-tv/releases)
[![Star](https://img.shields.io/github/stars/formqi/yingqi-tv?style=flat)](https://github.com/formqi/yingqi-tv/stargazers)

映栖台用来看足球、篮球和电竞直播，支持安卓电视、盒子和手机。关注球队后，打开首页就能先看到它的比赛。也可以看电视直播、导入 M3U 频道列表，或在「影视」里搜片、追剧。

[项目首页](https://formqi.github.io/yingqi-tv/) · [遥控器分步演示](https://formqi.github.io/yingqi-tv/demo.html) · [反馈问题](https://github.com/formqi/yingqi-tv/issues/new/choose)

## 首页

![映栖台 1.4 安卓电视首页](docs/images/home-14.jpg)

## 下载 1.6

安装文件也可以从 [GitHub Releases](https://github.com/formqi/yingqi-tv/releases/latest) 下载。

| 设备 | 文件 | 怎么用 |
| --- | --- | --- |
| 安卓电视、电视盒子 | [电视版 APK](https://github.com/formqi/yingqi-tv/releases/download/release-1.6/yingqi-android-tv-1.6.apk) | 安装后用遥控器浏览。播放时按 ↓ 呼出底部菜单 |
| 安卓手机 | [手机版 APK](https://github.com/formqi/yingqi-tv/releases/download/release-1.6/yingqi-android-mobile-1.6.apk) | 支持触屏和横竖屏，点画面呼出控制菜单 |

安卓两个版本均要求 Android 5.0 或更新版本。[文件校验值](https://github.com/formqi/yingqi-tv/releases/download/release-1.6/SHA256SUMS)

下载徽章统计所有 Release 附件，包括校验文件和重复下载。旧版本可在 Releases 中找到。

## 1.6 新功能

**构建号 56** 修复了「影视 → 搜索影片 → 手机输入」二维码显示不全的问题，并过滤搜索中混入的无关节目。已装早期 1.6 的用户请下载对应 APK 覆盖安装。

- 长按赛事卡片查看比分和近期赛程。「我的主队」汇总关注球队的直播，点开赛提醒可直接查找对阵。
- 直播中长按确认键调整画面比例，按 ↓ 进入「信息」查看解码器、首帧耗时和丢帧。支持低延迟模式、备用线路预检和多档码率自适应。
- 弹幕可避开顶部比分区，支持自定义屏蔽词。切到后台时暂停弹幕请求。
- 手机扫码后可直接选比赛让电视播放。追剧时，按返回键可取消本次自动连播。

[影视操作说明](docs/vod.md) · [本次更新](docs/release-notes.md)

## 电视实机画面

| 选中比赛 | 预览与主题设置 |
| --- | --- |
| ![赛事焦点](docs/images/focus-14.jpg) | ![设置](docs/images/settings-14.jpg) |

**直播底栏**　按 ↓ 呼出，左右移动焦点，按确认键操作。

![直播操作栏](docs/images/player-14.jpg)

**影视发现**　用「换一部」浏览推荐，也可以直接搜索片名。

![影视推荐](docs/images/cinema-14.jpg)

## 使用提示

- 「球队关注」支持从赛程选队或输入名称。提醒默认关闭，打开后会根据已获取的赛程提前 5 分钟提醒。后台通知可能因系统限制延迟。
- 「最近观看」只记录已播出画面的房间和频道，最多 30 条。
- 「设置」中可以切换暮紫、深海和纯黑主题。扫码遥控有效期 30 分钟，离开应用后断开。扫码备份链接有效期 5 分钟，恢复前在设备上确认。
- 仅在可信局域网扫码。备份文件包含收藏链接、球队、主题、弹幕及提醒偏好，还包含最近 30 条直播和频道记录及弹幕屏蔽词。请勿公开文件或二维码。
- 启动时每天最多自动检查一次 GitHub 新版本。确认下载后会校验文件、包名、版本和签名，安装需系统确认。

## 可以看什么

- **安卓**目前有足球、篮球和电竞。可以按赛事或信号源筛选，打开直播后可以切换线路、收藏房间。支持的房间会显示弹幕，可以统一设置开关、颜色和范围。
- **电视直播**自带默认频道列表。观看时按确认键呼出频道列表，可按央视、卫视、地方台和国际频道筛选，左右键在所选分类里换台。打开栏目时，距上次成功同步满 6 小时会在后台检查更新，也可以点「刷新」。同步失败时保留已有列表。同一频道的多条线路会合并并优先播放响应较快的线路。自动播放时，内置线路失效会触发切换，所有线路都失败后会刷新目录，查找同一频道的新地址。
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

映栖台整理第三方公开提供的直播和点播入口，节目由对应平台或权利人提供。本项目不提供直播节目托管、转播授权或付费内容访问权限。请只播放你有权观看的内容，并遵守相关法律和来源平台的规则。

节目内容、广告、准确性和服务可用性由来源决定。直播里出现的广告、收款码或投注信息与本项目无关。如你是权利人，并认为项目展示的入口涉及你的权利，可通过 Issues 联系，附上具体链接和权利说明，以便核查处理。

## 赞赏

如果映栖台帮你省了点找直播的时间，可以自愿请我喝杯咖啡。

<img src="docs/images/support-wechat.jpg" width="208" alt="微信赞赏收款码">
