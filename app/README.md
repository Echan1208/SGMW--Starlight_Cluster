# 仪表调试（源码）

装在车机上的 App。它等仪表连进来，把时间、音乐和导航送到仪表，并调整仪表上各个元素。只配合本仓库的主题固件使用。

安装包请到 [Releases 页面](https://github.com/Echan1208/SGMW--Starlight_Cluster/releases) 下载，用法见 [安装教程](../README.md#安装教程)。

## 编译

不用 Gradle，几秒钟就能完成：

```bash
bash build.sh
```

需要 JDK 17、Android SDK Build-Tools `34.0.0`、Android SDK Platform `33`。产物是 `dist/StarCluster.apk`。

第一次编译会在 `~/.android/StarCluster/` 生成你自己的签名，所以自己编译的版本不能直接覆盖 Releases 里的版本，要先卸载。

## 代码在哪里

都在 `src/com/sgmwstarlight/starcluster/`：

| 文件 | 作用 |
|---|---|
| `ClusterService`、`Boot`、`Watch`、`Hub` | 后台服务，开机自动连接，被清理后自己恢复 |
| `Link`、`Proto` | 和仪表通信。仪表主动连车机的 10004 或 10005 端口 |
| `Tuner`、`Layout` | 元素的位置、大小、颜色，哪些内容要发、什么时候重发 |
| `MusicFeed`、`MusicApps`、`SongName` | 识别正在播放的歌曲，取歌名、歌手和封面 |
| `NavFeed`、`NavCast`、`NavAsk`、`NavTrack`、`Route` | 导航信息和道路限速 |
| `RangeFeed` | 读取里程记录 App 的预估续航 |
| `LocalAdb` | 通过车机自己的调试服务，给自己开启“通知使用权” |
| `MainActivity`、`PreviewView`、`Ui` | 界面和预览 |

`assets/` 里的布局和图片由 `firmware/` 里的 `导出*.py` 从主题固件导出。`assets/old/` 是 V3.31 及更早主题的布局，App 连上仪表后按固件版本自动选用。

## 几条容易踩的坑

- 仪表每收到一条“显示/隐藏”都要整屏重画，所以音乐和地图的内容有变化才发。
- 仪表断电后不记得任何调整，每次连上都要全部补发。
- 仪表超过 12 秒收不到消息，会自己收起时间、音乐和导航。
- 时间借用了仪表里停用的文字框 `ODO_text`，因为原来的时间框每次刷新都会被仪表程序藏起来。
- 不要打开歌词总开关，仪表会不停整页重画，处理器占满。

## 测试

`tests/` 里的测试在电脑上运行。多数测试会启动仪表模拟器 `firmware/工具/sim.cpp`，让 App 的代码和真正的仪表程序对话。每个测试需要的参数写在文件开头。
