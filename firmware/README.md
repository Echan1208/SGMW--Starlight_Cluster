# 仪表主题固件（源码）

在小菱助手作者的 `ic_V2.71` 基础上，换掉界面布局和图片，并加入一小段自己写的程序（`工具/ext.c`），负责滚动刻度、功率条、五个页面和水波纹动画。

**只想刷机的话不用看这里**，请直接下载 [Releases](https://github.com/Echan1208/SGMW--Starlight_Cluster/releases) 里的固件包，按 [安装教程](../README.md#安装教程) 操作。

> [!WARNING]
> 自己改过的固件有可能让仪表无法启动，U 盘升级不一定能救回来。刷入前请先用下面的模拟器把每一页画出来检查。

## 编译

需要 macOS、Xcode 命令行工具、Python 3 和 Google Chrome（用来把图形画成图片）。

先准备好小菱助手作者发布的两个固件包，本仓库不提供：

- `wuling-xingguang-2023-ic_V2.71.zip`
- `wuling-xingguang-2023-rollback-ic_V2.72.zip`

```bash
# 普通版
python3 准备.py V2.71包.zip V2.72回滚包.zip ../work
python3 生成主题.py ../work
python3 打固件.py ../work
python3 打包.py ../work v14 2025

# 辅助驾驶版
python3 准备.py V2.71包.zip V2.72回滚包.zip ../work-adas
python3 生成主题.py ../work-adas 辅助驾驶
python3 打固件.py ../work-adas 辅助驾驶
python3 打包.py ../work-adas v14 2025 辅助驾驶

# 做成 6 个发布包，放在 build/发布包/
python3 打发布包.py
```

用这份源码不加改动地编译，`instrument.zip` 的 MD5 应该和 [安装教程](../docs/1-install-from-stock.md) 里写的一致。`打发布包.py` 会核对它，改过主题以后要把里面的 MD5 换成你自己的。

## 文件说明

| 文件 | 作用 |
|---|---|
| `准备.py` | 从原始固件包里取出编译需要的部分 |
| `生成主题.py` | 界面布局、图片、颜色。想改外观，主要改这里 |
| `打固件.py` | 编译 `工具/ext.c`，连同少量程序改动写进固件 |
| `打包.py`、`打发布包.py` | 做成车机能识别的升级包，并逐项核对 |
| `导出*.py` | 把布局和图片导出给仪表调试 App 做预览 |
| `工具/App画面/` | 在电脑上跑仪表程序，导出 App 预览用的各页画面 |
| `工具/sim.cpp` | 仪表模拟器，在电脑上运行仪表程序，也能和 App 连起来测 |
| `工具/绘制模拟器/` | 把仪表画面真的画出来，并统计绘制负担，用法见里面的 `说明.txt` |
| `工具/回执解读.py` | 解读仪表发回的状态：第几页、刷新间隔、命令有没有失败 |

检查画面：

```bash
cd 工具/绘制模拟器
c++ -O2 -std=c++17 -o paint paint.cpp
python3 各页截图.py ../../../work ../../../work/screens
```

## 版权

`工具/绘制模拟器/data.bin` 是原厂程序里的一小段初始数据，模拟器启动时要用，版权归原厂所有，不在 MIT 授权范围内。
