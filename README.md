# 对白

<img src="app/src/main/res/drawable-xxxhdpi/banner.png" width="420" alt="对白">

给当贝 D5X Pro 投影仪（安卓 9）写的视频播放器：放 U 盘里的电影和剧集，自动找英文字幕，只用遥控器操作。

当前版本 **1.0.1**：[下载安装包](https://github.com/txk46/duibai-video-player/releases/latest)。怎么安装、按哪个键，见 [使用说明.pdf](使用说明.pdf)。

个人作品，和当贝公司无关。只在这款投影仪和两台安卓模拟器（安卓 9、Android TV 14）上测过，别的设备不保证能用。

## 能做什么

- **找片子**：插上 U 盘就列出文件夹和视频，没看完的排在最上面，从上次的位置接着放
- **放片子**：MKV、MP4、TS、MOV、WebM；H.264、H.265（含 4K HDR）、VP9；AAC、杜比、DTS、TrueHD
- **英文字幕**：依次用片子自带的、同文件夹的、下载过的，都没有就上网找
- **对时间**：每次 0.1 秒微调；或者听到哪句就选哪句，自动算好
- **重听**：按上键重听这一句台词，再按回到上一句
- **传字幕**：网上没有时，用手机扫码传 srt、ass、vtt 或 zip

## 字幕怎么找

1. 从文件名和文件夹名认出片名、年份、第几季第几集。
2. 用 IMDb 的片名联想接口查到这部片子，查不到再用 Cinemeta。
3. 到 Stremio 的公开字幕接口找，数据来自 OpenSubtitles。带上文件指纹，优先选和文件同一个版本的。

这些接口没有承诺长期可用，将来可能失效，那时仍然可以用手机传字幕。

## 不支持的

RMVB、WMV 等老格式，蓝光原盘菜单，网盘，投屏，双语字幕，查单词。放不了的文件会说明原因，可以交给别的播放器打开。

## 测试情况

- 认片名：170 个中英文文件名，全部认对。
- 两台模拟器各随机按键 8000 次，没有崩溃。
- 投影仪实测（2026-12-22）：4K HDR 1.5 秒打开，快进后约 0.1 秒出画面，放了约 4 分钟没有掉帧；上网找到的字幕 6.4 秒显示出来。这些数字是用 1.0 的试装版测的，1.0 装机后使用正常。
- 1.0.1 改了三处，在安卓 9 模拟器上测过（投影仪上只试了能正常打开）：打开应用时，不再在 U 盘上留下空文件夹；快按确定键打开片名输入框，不会再卡住，连开 100 次都正常；播放和返回连着快按，首页不会再闪退。
- 没有逐项测过：4K 长时间连放的掉帧，图形字幕，杜比音轨。

## 隐私

只在找字幕时联网，发出去的只有片名、年份、集数和文件指纹。名字里没有年份、集数或清晰度的视频，不会自动上网找。传字幕页只在打开时运行，只接受局域网里的连接。没有广告和统计上报。

## 编译

需要 JDK 17 以上和 Android SDK 36。

```bash
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties
./gradlew :core:test :app:assembleDebug
```

- 编译结果：macOS 在 `~/Library/Caches/duibai-build/app/outputs/apk/`，其他系统在 `app/build/outputs/apk/`。
- 正式包用 `./gradlew :app:assembleRelease`。签名密钥不在仓库里，缺了它，编出来的正式包没有签名，装不上。
- 调试包和正式版签名不同，不能互相覆盖，要先卸载正式版，观看记录会一起删掉。

| 目录 | 内容 |
| --- | --- |
| `core/` | 认片名、给字幕打分、解析字幕，纯 Kotlin，可以在电脑上测试 |
| `app/` | 安卓部分：浏览 U 盘、播放、找字幕、传字幕 |
| `tools/` | 图标、横幅和说明书的源文件 |

## 许可

对白用 NextLib 解码 DTS、杜比和内嵌字幕，所以整个项目按 [GPL-3.0](LICENSE) 开源：可以自由使用、修改和分发；把安装包或改过的版本给别人时，要按同一许可提供源码。用到的组件：

| 组件 | 许可 |
| --- | --- |
| Media3 1.11.1（播放引擎） | Apache-2.0 |
| NextLib 1.11.1-0.19.0（内含 FFmpeg、libass 等，[源码](https://github.com/anilbeesetti/nextlib/tree/v1.11.1-0.19.0)） | GPL-3.0 |
| 思源黑体 | SIL OFL 1.1 |
| ZXing 3.5.4（二维码） | Apache-2.0 |

组件的许可全文在 `app/src/main/assets/licenses/`；libass、FreeType 等的许可在安装包的 `assets/native-dependencies/` 里。

同一台投影仪上的另外四个应用：[灯下](https://github.com/txk46/dengxia-epub-reader)（EPUB）、[展卷](https://github.com/txk46/zhanjuan-pdf-reader)（PDF）、[余音](https://github.com/txk46/yuyin-music-player)（音乐）、[抽屉](https://github.com/txk46/chouti-file-manager)（文件管理）。
