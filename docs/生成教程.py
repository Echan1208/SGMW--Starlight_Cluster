# 生成四份安装教程：Markdown（给 GitHub 看）和 PDF（给车友转发、打印）。内容只在这里改，两边一起更新。
# 用法：python3 生成教程.py          生成 Markdown、升级页面示意图和 PDF
#       python3 生成教程.py md       只生成 Markdown
import os, re, sys, html, subprocess, shutil, tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(HERE)
URL = 'https://github.com/Echan1208/SGMW--Starlight_Cluster'
CHROME = '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'
THEME, BACK, TV, APPV = 'ic_V3.40', 'ic_V3.40', 'v14', 'v0.1.6'   # 固件版本号（所有包都用同一个）、主题版本、配套 App；每次发新版改这里，再改教程 4 的“需不需要升级”表
MD5 = {'stock': 'BEE28AFB5DA1692D53C1013C1AFA06BE', 'theme': '62E76FD5F8D17DB9DAE69B2F1917FC33', 'adas': '0DD47B7A82551464E1384E833864D79F'}
QQ = '318336447'
FILE = {1: '1-install-from-stock', 2: '2-install-over-third-party', 3: '3-restore-stock', 4: '4-upgrade'}
NAME = {1: '原厂仪表固件安装教程', 2: '覆盖第三方仪表固件安装教程', 3: '刷回原厂仪表固件教程', 4: '升级新版本仪表固件教程'}
SUB = {1: '仪表一直是原厂的，从未安装过小菱助手、Wuling Cluster 等别的仪表固件',
       2: '仪表刷过小菱助手、Wuling Cluster 等第三方固件，现在要换成本主题',
       3: '仪表现在用的是本主题，想换回原厂仪表',
       4: '仪表现在用的是本主题的旧版本，想更新到最新版'}


def zipname(tag, ver, car): return '%s-%s-%s.zip' % (car, ver[3:], tag)   # 要和 打发布包.py 里的名字一致


def short(ver, car, tag=''): return '%s-%s%s.zip' % (car[:-3], ver[3:], '-ADAS' if '辅助' in tag else '-STOCK' if '原厂' in tag else '')   # GitHub 不支持中文文件名，下载后变成这样


def note(ver, tag, more=''):
    return '> **从 GitHub 下载后，名字会变短，这是正常的。** GitHub 不支持中文文件名，会去掉汉字。例如 `%s`，下载后是 `%s`，是同一个文件%s。\n' % (zipname(tag, ver, NEW), short(ver, NEW, tag), more)


NEW, OLD = '2025款车机', '23-24款车机'
P_THEME, P_ADAS, P_BACK = '主题固件-普通版', '主题固件-辅助驾驶版', '刷回原厂包'


def guide(n): return '[教程 %d《%s》](%s.md)' % (n, NAME[n], FILE[n])


# ───────────── 各份教程共用的段落 ─────────────
WARN = '''> [!WARNING]
> **刷仪表固件有风险，请看完再决定。**
> - 这是个人作品，不是原厂功能，与上汽通用五菱汽车无关，可能影响质保。
> - 更换此固件并刷入有一定的风险，**刷入后出现任何问题，作者概不负责**。
> - 仪表如果刷到完全不亮，**U 盘升级可能无法救回，请前往 4S 店进行维修**。
> - 只适用于 2023 / 2024 款五菱星光的原车仪表。星光 S 暂不支持；2025 款五菱星光无法刷入，仪表暂未核对。
'''

CAR_OK = '''- [ ] 车是 **2023 或 2024 款五菱星光**，纯电、插电混动、带辅助驾驶的都可以。
- [ ] 仪表是**原车自带的 8.8 英寸液晶仪表**，没有换过。
'''

PICK_CAR = '''**看车机选开头。** 看现在装着的车机，不看车的年款。23/24 款的车后来换了 2025 款车机，就选「2025款车机」。

| 你的车机 | 文件名开头选 |
|---|---|
| 2025 款车机，安卓 13（LingOS） | `2025款车机` |
| 原装的 23/24 款车机，安卓 9 | `23-24款车机` |
'''

PICK_ADAS = '**看辅助驾驶选主题包。** 车上有车道保持、自适应巡航这类功能的，选名字里带「辅助驾驶版」的；没有的选「普通版」。纯电和混动用同一个包，仪表会自己识别。\n'

USB = '''**要求：文件系统必须是 FAT32。** exFAT 和 NTFS 不行。

> 格式化会清空 U 盘，请先把里面的文件备份出来。

### Windows

1. 插上 U 盘，打开「此电脑」。
2. 右键点 U 盘，选「格式化」。**看清盘符，不要选错盘。**
3. 「文件系统」选 **FAT32**，「分配单元大小」保持默认，勾选「快速格式化」。
4. 点「开始」，等到提示格式化完成。

**没有 FAT32 这一项？** U 盘大于 32 GB 时，Windows 的格式化窗口通常不提供 FAT32。最简单的办法是换一个 32 GB 以下的 U 盘。

### Mac

1. 插上 U 盘，打开「磁盘工具」。
2. 点左上角的「显示」，选「显示所有设备」。
3. 在左侧选中 U 盘**最上面那一级**，不是下面缩进的那一级。**看清名称和容量，不要选错盘。**
4. 点「抹掉」，然后设置：
   - 名称：随意，用英文，例如 `STAR`
   - 格式：**MS-DOS (FAT)**
   - 方案：**主引导记录**
5. 点「抹掉」，等到完成。

**检查是否成功：** Windows 右键 U 盘看「属性」，Mac 选中 U 盘按 `Command + I`，应该显示 FAT32 或 MS-DOS (FAT32)。
'''

TREE = '''```text
U 盘
└── update
    ├── instrument.zip            约 11 MB
    ├── instrument_versions.txt
    ├── md5.txt
    └── update_config.txt
```
'''

MISTAKES = '''**对照检查，最容易错的几处：**

| 错误 | 正确做法 |
|---|---|
| `update` 外面还套着一层以压缩包命名的文件夹 | `update` 必须直接在 U 盘最外层 |
| `update` 里面又有一个 `update` | 只能有一层 |
| 把里面的 `instrument.zip` 也解压了 | **`instrument.zip` 不要解压**，保持原样 |
| 文件夹变成了 `update (1)` 或 `update 2` | 名字必须正好是 `update`，全部小写 |
| U 盘里同时放了几个固件包 | 一次只放一个 |
| 改了文件名，或补了文件后缀 | 不要改任何文件。Windows 可能不显示 `.zip`、`.txt`，这是正常的 |
'''


def put(what):
    return '''1. 解压%s：
   - Windows：右键压缩包，选「全部解压缩」。
   - Mac：双击压缩包。
2. 解压后会看到一个 `update` 文件夹。把**整个 `update` 文件夹**复制到 U 盘最外层。压缩包叫什么名字都行，**`update` 不能改名**。

放好以后，U 盘里应该是这样：

''' % what + TREE + '\n' + MISTAKES


def verify(rows):
    return '''文件在下载或复制时损坏，是刷机失败的常见原因。花一分钟核对，直接核对 **U 盘上**的那一份。

**Windows**：打开 PowerShell，把 `E:` 换成 U 盘的盘符：

```powershell
Get-FileHash E:\\update\\instrument.zip -Algorithm MD5
```

**Mac**：打开「终端」，把 `STAR` 换成 U 盘的名称：

```bash
md5 /Volumes/STAR/update/instrument.zip
```

结果应该和下表一致，大小写不用管：

| 固件包 | `instrument.zip` 的 MD5 |
|---|---|
''' + ''.join('| %s | `%s` |\n' % r for r in rows) + '''
**对不上就不要刷**，请重新下载、重新复制。

核对好以后，**先弹出 U 盘再拔**：

- Windows：点任务栏右下角的 U 盘图标，选「弹出」。
- Mac：在访达里点 U 盘旁边的推出按钮。
'''


def prepare(app):
    return '''1. **找个能停久一点的地方**，中途不需要挪车，也不会有人来开车门。
2. **车停稳，挂 P 挡，保持通电**，整个过程不要熄火、不要锁车。
3. **电量保持在 30% 以上**，这是车机升级页面上的建议。正在充电的话，建议先停止充电再刷，边充边刷没有测试过。
4. **车机剩余空间大于 8 GB。** 不够的话先清理录像、音乐等文件。
5. **拔掉其他 U 盘和移动硬盘**，包括行车记录仪用的存储设备。车机只读取第一个外接存储。
6. ''' + app + '''
7. 退出 360 全景、本地视频等画面，回到车机桌面。
'''


def flash(ver, minutes, time_note, after):
    img = 'upgrade-%s.png' % ver[3:].lower()
    return '''**第 1 步：插上 U 盘。** 插到车机的 USB 接口，等车机自己弹出升级页面，一般不超过一分钟。没有反应就换另一个 USB 接口试试，有的接口只能充电。

**第 2 步：核对升级页面。** 下面是 2025 款车机页面的示意图。23/24 款车机的页面可能不一样，要核对的内容相同。

<img src="../images/%s" alt="升级页面示意图：仪表屏版本 %s，文件目录 /update，预计升级时间 6 分钟" width="300">

| 项目 | 应该是什么 |
|---|---|
| **仪表屏版本** | **`%s`** |
| 中控屏、车机 SOC、MCU 版本 | 空白。这个包只升级仪表，不动车机 |
| 文件目录 | `/update` |
| 文件大小 | 10 MB 左右 |
| 预计升级时间 | %s |

**版本号不对就不要点升级**，说明 U 盘里放错了包，请拔掉 U 盘重新准备。

> 主题固件和刷回原厂包的版本号相同，这个页面上分不出是哪一种。是哪一种，以你放进 U 盘的那个压缩包的名字和 MD5 为准。

**第 3 步：点「立即升级」。** **点了马上开始，不会再问一次。** 只点一下，不要连点。

**第 4 步：等。** **仪表升级过程中，请勿触碰任何按键以及踩下任何踏板。** 另外：

- ❌ 不要拔 U 盘
- ❌ 不要熄火、锁车、换挡
- ❌ 不要开关车门
- ❌ 不要操作车机，不要打开其他 App

%s

**第 5 步：看到升级成功的提示后**，%s

**第 6 步：拔下 U 盘。** %s
''' % ((img, ver, ver, minutes, time_note) + after)


CHECK_THEME = '''**先别急着开走，停在原地看一遍：**

- [ ] 仪表显示主页，中间是车速 `0` 和 `km/h`
- [ ] 踩住刹车换挡，P / R / N / D 显示正确
- [ ] 底栏左边的电量和续航正常，混动车底栏右边还有油量
- [ ] 打左右转向灯、开大灯，仪表上的指示灯会亮
- [ ] 开一下车门、解开安全带，仪表有提示
- [ ] 用方向盘按键能翻页
- [ ] 没有平时不亮的故障灯

然后在空旷的地方低速走一小段，确认车速会变。

**车速、挡位或警告灯不正常，就不要上路**，请按''' + guide(3) + '''换回原厂。

此时没有时间，音乐页显示「暂未播放」，地图页显示「暂未开启导航」，都是正常的，装好 App 就有了。
'''

APP = '''1. 从 [Releases 页面](''' + URL + '''/releases) 下载「仪表调试」的安装包（`.apk`）。
2. 用 U 盘拷到车机，在文件管理里点开安装。能用电脑连接车机的，也可以用 `adb install -r 安装包文件名`。
3. 打开「仪表调试」。标题旁边的状态会从「正在连接仪表中...」变成「**已连接仪表**」。一般几秒到二十秒，请耐心等，不要反复点断开和连接。
4. 点左侧的「**连接与数据**」，按需要打开下表里的项目。
5. 想调整元素，在左侧选中它，然后在右侧改位置、字号、颜色和透明度，仪表会立即变化。改乱了，点「方案与恢复」里的「恢复默认设置」。

<img src="../images/app-connect.png" alt="仪表调试的连接与数据页面" width="640">

| 项目 | 作用 |
|---|---|
| 开机自动连接 | 默认打开。仪表断电后不记得你的调整，每次开机都由 App 补发，建议保持打开 |
| 授权音乐识别 | 显示歌名和封面需要，重启车机后自动连接仪表也靠它。App 会自动完成，按钮消失就是好了。没能自动完成的车机会弹出提示，点「前往授权」，在系统页面里打开「仪表调试」 |
| 授权访问存储 | 显示道路限速需要，只读取原厂地图的路线文件 |
| 仪表屏剩余里程显示里程记录 App 中的预估续航 | 默认关闭，需要先安装 [里程记录](https://github.com/Echan1208/SGMW-Starlight_StarRange) |
| 按键循环切换页面 | 默认关闭。方向盘翻不到音乐页和地图页时再打开 |

> - **App 里显示 `ic_V2.71/F510M`，不是刷错了。** 这是仪表程序内部的编号，和升级包的版本号 `''' + THEME + '''` 不同。要看主题版本，点左侧的「**关于**」，应该是 `''' + TV + '''`。
> - 请使用「仪表调试」''' + APPV + ''' 或更高版本。更旧的 App 不认识新的底栏布局，预览画面会和仪表对不上。
> - 小菱助手等同类 App 会和它抢连接，请停用或卸载。
'''

Q_USB = '''### 插上 U 盘没有反应

按顺序检查：

1. 换一个 USB 接口。
2. 确认车是通电状态、P 挡、车速为 0，并且车机停在桌面。
3. 确认没有插其他 U 盘或移动硬盘。
4. 回电脑确认 U 盘是 FAT32，`update` 在最外层。
5. 确认车机剩余空间大于 8 GB。
6. 换一个 U 盘。

**和版本号大小没有关系。** 车机只看 U 盘里有没有 `update` 文件夹，刷相同或更低的版本号也会提示升级。

### 提示「安装包与当前车机不符」

车机的包选错了，把「2025款车机」和「23-24款车机」的包换一下。
'''

Q_STUCK = '''### 进度很久不动

%s

超过 30 分钟进度没有任何变化，并且仪表仍然正常显示，再按下面处理：

1. 拔下 U 盘，车机会提示升级失败并退出。
2. 确认连接仪表的 App 都已停止。
3. 重新插上 U 盘，再刷一次。
'''

Q_FAIL = '''### 提示升级失败

1. **先拍下提示和仪表画面**，不要马上反复重刷。
2. 仪表还能正常显示的话，说明旧程序还在，车可以照常用。
3. 回电脑重新核对 MD5，重新复制一遍文件，再试**一次**。
4. 还是失败，就停下来，带着照片到群里问。

### 刷完仪表黑屏

1. 先等 5 分钟，不要断电。
2. 仍然不亮，下车锁车，等车机和仪表完全休眠（约 10 分钟）再上车。
3. 还是不亮，**不要开车上路**，因为看不到车速和警告灯。U 盘升级要靠仪表自己的程序，这时可能已经无法救回，请前往 4S 店进行维修。
'''

Q_APP = '''### App 一直显示「正在连接仪表中...」

1. 停用小菱助手等同类 App，再重新打开「仪表调试」。
2. 保持 App 打开，等满 1 分钟。反复点「断开连接」和「连接仪表」只会让等待变长。
3. 还是不行，锁车，等仪表熄屏后重新上车。

### 重启车机后没有自动连接，或自己调的布局没有恢复

1. 先把「仪表调试」更新到 v0.1.6 或更高版本，打开一次。
2. 在「连接与数据」里确认「开机自动连接」已经打开。有「授权音乐识别」按钮的，点它完成授权，按钮消失就是好了。
3. 重启车机，等 1～2 分钟，**先不要打开 App**，看仪表有没有恢复。
4. 还是不行，打开 App，在「连接与数据」里点「**导航诊断**」，把最下面「本次开机后」那几行拍下来发到群里。2025 款车机没有这个按钮，直接到群里说明情况即可。

### 音乐页没有内容

在「连接与数据」里点「授权音乐识别」，然后重新播放。没有这个按钮，说明已经授权。原厂电台、蓝牙和 U 盘音乐不会显示。

### 地图页没有内容

- 2025 款车机：要用原厂地图开始导航，并把地图切到后台一次。
- 23/24 款车机：先把「仪表调试」更新到 v0.1.6 或更高版本，再用原厂地图或高德地图车机版开始导航。手机版的高德地图通常不对外提供导航信息，要用车机版。
- 用第三方高德地图的：开始导航后，把仪表翻到地图页，开一小段路。还是没有，就**在导航过程中**打开「连接与数据」，点「**导航诊断**」，把弹出的内容拍下来发到群里。

### App 界面被车机的侧栏、顶栏或空调栏挡住

只有 23/24 款车机会遇到。更新到「仪表调试」v0.1.3 或更高版本后会自动让开。还有遮挡或空得太多，在「关于」里调整「**界面边距**」。

### 时间不显示

时间由 App 发送。确认 App 显示「已连接仪表」，并且「开机自动连接」已经打开。
'''

HELP = '''
### 还是解决不了

到 QQ 群 **''' + QQ + '''** 问，请写明：纯电还是混动、车机是 2025 款还是 23/24 款、刷的是哪个文件，并附上车机提示和仪表画面的照片。

<!--pdf <p class="qr"><img src="../images/qq-group.jpg" alt="QQ 群二维码，群号 ''' + QQ + '''"></p> -->
'''

END_CHECK = '''- [ ] 其他 U 盘已拔掉
- [ ] 车停稳、P 挡、通电，电量 30% 以上
- [ ] 时间充足，中途不需要用车，升级时不碰任何按键和踏板
'''

THEME_TABLE = '''| | 2025 款车机 | 23/24 款车机 |
|---|---|---|
| **没有辅助驾驶** | `%s` | `%s` |
| **有辅助驾驶** | `%s` | `%s` |
''' % (zipname(P_THEME, THEME, NEW), zipname(P_THEME, THEME, OLD), zipname(P_ADAS, THEME, NEW), zipname(P_ADAS, THEME, OLD))

THEME_MD5 = [('主题 %s 普通版' % TV, MD5['theme']), ('主题 %s 辅助驾驶版' % TV, MD5['adas'])]
RELEASES = '从 [Releases 页面](' + URL + '/releases) 下载。'
FAST = '**从原厂程序开始刷，大约 3 分半钟。** 进度条会停顿，停在 99% 也是正常的，仪表正在写入。'
WRONG_ADAS = '> **普通版和辅助驾驶版选错了怎么办？** 重新下载对的那个，再刷一次就行，不用先刷回原厂。\n'

# ───────────── 四份教程。每节：(名字, 标题, 内容)；内容里的 {@名字} 会换成“第 N 节”的链接 ─────────────
G = {}
G[1] = [
    ('ok', '动手前先确认', '''**都符合再继续：**

- [ ] 仪表**一直是原厂的**，从来没有刷过小菱助手、Wuling Cluster 等别的仪表固件。
''' + CAR_OK + '''- [ ] 看过上面的风险提示，能够接受。

> 刷过别的仪表固件，请看''' + guide(2) + '''。已经在用本主题的旧版本，请看''' + guide(4) + '''。

**核对仪表版本。** 如果你的仪表能调出左上角的版本小窗，可以和作者这台对照一下。调不出来也没关系，符合上面几条就可以。

<img src="../images/cluster-version.jpg" alt="仪表版本信息：软件版本 V2.05，2024-03-12；硬件版本 V1.00，2023-04-07；8450555" width="260">

| 项目 | 作者的仪表 |
|---|---|
| 软件版本 | V2.05，2024-03-12 |
| 硬件版本 | V1.00，2023-04-07 |
| 供应商代码 | 8450555 |
| 仪表软件号 | `510C00600HA0520006` |

如果显示的内容和上面不一样，请先不要刷，拍照到 QQ 群 **''' + QQ + '''** 问一下。

**需要准备的东西：**

- 一个 U 盘，建议 8 GB 到 32 GB
- 一台电脑，Windows 或 Mac 都可以
- **30 分钟**不用车的时间。刷入本身只要几分钟，其余留给检查
'''),
    ('pack', '下载固件包', '只需要刷**一个包**：主题 ' + TV + '，版本号 `' + THEME + '`。\n\n' + PICK_CAR + '\n' + PICK_ADAS + '\n**对照下表找到你的文件，''' + RELEASES + '**\n\n' + THEME_TABLE + '\n' + note(THEME, P_THEME, '。辅助驾驶版后面会带 `ADAS`') + '\n' + WRONG_ADAS + '''
**建议同时下载「刷回原厂包」**，开头同样按车机选。先存在电脑里备用，**这次不要放进 U 盘**。
'''),
    ('usb', '准备 U 盘', USB),
    ('put', '把固件放进 U 盘', put('刚才下载的主题包')),
    ('md5', '核对文件', verify(THEME_MD5)),
    ('pre', '上车前的准备', prepare('**如果已经装了「仪表调试」，不用断开**，让它保持「正在连接仪表中...」，刷完会更快连上。没装也没关系，刷完再装。')),
    ('list', '刷入前最后核对', '''**全部打勾，再插 U 盘：**

- [ ] 仪表一直是原厂的，没有刷过别的固件
- [ ] 按**车机**选对了「2025款车机」或「23-24款车机」
- [ ] 按有没有辅助驾驶选对了主题包
- [ ] U 盘是 FAT32，最外层只有一个 `update` 文件夹
- [ ] `instrument.zip` 没有解压，MD5 核对一致
- [ ] 电脑里已经存好「刷回原厂包」，随时可以刷回原厂
''' + END_CHECK),
    ('flash', '刷入仪表', flash(THEME, '6 分钟，实际会更快。显示别的数字也不影响刷入', FAST, ('仪表会自己重启，几秒后显示新画面。', '回家后删掉里面的 `update` 文件夹，免得下次插上又弹出升级页面。'))),
    ('look', '刷完后检查', CHECK_THEME),
    ('app', '安装仪表调试 App', APP),
    ('help', '遇到问题怎么办', Q_USB + '\n' + Q_STUCK % '从原厂程序开始刷，正常三四分钟就完成。慢一些也先等，**不要拔 U 盘，不要断电**。' + '\n' + Q_FAIL + '\n' + Q_APP + HELP),
]

G[2] = [
    ('ok', '动手前先确认', '''**都符合再继续：**

- [ ] 仪表**刷过第三方固件**，例如小菱助手、Wuling Cluster。
''' + CAR_OK + '''- [ ] 看过上面的风险提示，能够接受。

> 仪表从来没有刷过别的固件，请看''' + guide(1) + '''，只用刷一次。

**这份教程要刷两次：**

| 次序 | 刷什么 | 版本号 | 大约用时 |
|:---:|---|:---:|---|
| 第一次 | 刷回原厂包，先回到原厂 | `''' + BACK + '''` | **可能要一小时左右** |
| 第二次 | 主题 ''' + TV + ''' | `''' + THEME + '''` | 约 3 分半钟 |

先回到原厂，是为了清掉第三方固件，也让第二次刷得更快。两次的版本号相同，这是正常的，车机不看版本号，第二次照样会提示升级。**已经用第三方作者自己的回滚包刷回原厂的，跳过第一次**，准备好 U 盘后从{@look1}开始。

**只想回到原厂、不装本主题的，做到{@look1}就可以停。**

**需要准备的东西：**

- 一个 U 盘，建议 8 GB 到 32 GB
- 一台电脑，Windows 或 Mac 都可以。两次刷入之间要用电脑换一次包，带笔记本上车会方便很多
- **2 小时**不用车的时间
'''),
    ('pack', '下载两个固件包', PICK_CAR + '\n''' + RELEASES + '''两个包都要下载，开头的车机要一致。

**第一个：刷回原厂包**，所有车都一样，不分有没有辅助驾驶。

| 2025 款车机 | 23/24 款车机 |
|---|---|
| `''' + zipname(P_BACK, BACK, NEW) + '` | `' + zipname(P_BACK, BACK, OLD) + '''` |

**第二个：主题 ''' + TV + '''。** ''' + PICK_ADAS.replace('**看辅助驾驶选主题包。** ', '') + '\n' + THEME_TABLE + '\n' + note(BACK, P_BACK, '。主题的普通版后面什么都不带，辅助驾驶版带 `ADAS`') + '\n' + WRONG_ADAS + '''>
> **有的第三方固件只认它自己的回滚包，不认这里的刷回原厂包。** 建议提前到原来下载那份固件的地方，把它配套的**回滚包**也下载好备用。用法见{@help}里的「第一次刷，刷不进去」。

**刷完以后，「刷回原厂包」请留在电脑里。** 以后不想用本主题了，还是用它刷回原厂。
'''),
    ('usb', '准备 U 盘', USB),
    ('put', '放入刷回原厂包', '**先放第一个包，名字里带「刷回原厂包」。不要两个包一起放。**\n\n' + put('刷回原厂包')),
    ('md5', '核对文件', verify([('刷回原厂包（第一次刷）', MD5['stock'])] + [(a + '（第二次刷）', b) for a, b in THEME_MD5])),
    ('pre', '上车前的准备', prepare('''**断开第三方仪表 App，这一步不能省。** 小菱助手、Wuling Cluster 等 App 会一直占用车机和仪表之间的通信，不断开就刷不进去：
   - 先打开这个 App，点「**断开连接**」，确认显示已断开。
   - 再到系统设置的应用列表里，把它**强行停止**。升级结束前不要再打开。
   - 装了几个就断开几个。''')),
    ('list', '刷入前最后核对', '''**全部打勾，再插 U 盘：**

- [ ] 按**车机**选对了「2025款车机」或「23-24款车机」，两个包开头一致
- [ ] 按有没有辅助驾驶选对了主题包
- [ ] U 盘是 FAT32，最外层只有一个 `update` 文件夹
- [ ] 第一次放的是「刷回原厂包」，`instrument.zip` 没有解压，MD5 核对一致
- [ ] 第三方仪表 App 已经点过「断开连接」，并且强行停止
''' + END_CHECK),
    ('flash1', '第一次刷入：回到原厂', flash(BACK, '6 分钟，**实际会久很多**，见第 4 步', '''**这一次可能要一小时左右，远超页面上写的 6 分钟，这不是失败。** 用时由仪表里正在运行的第三方程序决定。作者从小菱助手 `ic_V2.71` 刷出来用了约 1 小时，其中停在 99% 约 18 分钟。其他第三方固件没有测过，时间可能不同。''', ('仪表会自己重启，几秒后显示画面。', '先不要锁车离开，接着看下一节。'))),
    ('look1', '确认已经回到原厂', '''- [ ] 仪表显示**原厂画面**，不再是第三方主题
- [ ] 踩住刹车换挡，P / R / N / D 显示正确
- [ ] 电量和续航正常，混动车还有油量
- [ ] 没有平时不亮的故障灯

**四条都符合，再继续刷主题。** 有不正常的，先停下来，拍照到群里问。

> **只想回到原厂的，到这里就完成了。** 卸载第三方仪表 App，删掉 U 盘里的 `update` 文件夹即可。
'''),
    ('swap', '把 U 盘换成主题包', '''把 U 盘拿回电脑：

1. **删掉 U 盘里旧的 `update` 文件夹。**
2. 解压主题包，把新的 `update` 文件夹复制到 U 盘最外层。
3. 按{@md5}重新核对一次 MD5，这次要对上**主题 ''' + TV + '''** 那一行。
4. 先弹出 U 盘再拔。

> 两个包里的文件夹都叫 `update`。没有先删掉旧的，就可能混在一起，所以一定要先删再放。两个包的版本号也一样，升级页面上看不出有没有换对，所以第 3 步的 MD5 一定要核对。
'''),
    ('flash2', '第二次刷入：安装主题', '确认车还是停稳、P 挡、通电，第三方 App 没有重新打开，也没有重新连接仪表。\n\n' + flash(THEME, '6 分钟，实际会更快。显示别的数字也不影响刷入', FAST, ('仪表会自己重启，几秒后显示新画面。', '回家后删掉里面的 `update` 文件夹，免得下次插上又弹出升级页面。'))),
    ('look', '刷完后检查', CHECK_THEME),
    ('app', '安装仪表调试 App', '**先卸载小菱助手、Wuling Cluster 等第三方仪表 App。** 同一时间只能有一个 App 连接仪表，留着会互相抢连接。\n\n' + APP),
    ('help', '遇到问题怎么办', Q_USB + '''
### 第一次刷，刷不进去

包括提示升级失败、不弹出升级页面、点了升级没有反应。按顺序排查：

**原因一：第三方 App 还占着仪表的通信。** 这是最常见的原因。

1. 拔下 U 盘，打开小菱助手或 Wuling Cluster，点「**断开连接**」。
2. 在系统设置里把它强行停止，也可以直接卸载。
3. 锁车，等车机和仪表完全休眠（约 10 分钟）再上车。
4. 重新插上 U 盘，再刷一次。

**原因二：仪表里的第三方固件只认它自己的回滚包。** 已经断开连接，还是刷不进去，多半是这个原因。

1. 到原来下载那份固件的地方，找到**同一个作者、和你的车机对应的回滚包**。
2. 按那位作者的说明刷回原厂。刷的时候第三方 App 同样要先断开连接。
3. 按{@look1}检查，确认已经是原厂画面。
4. 接着从{@swap}继续，**不用再刷这里的刷回原厂包**。

找不到对应的回滚包，请到 QQ 群 **''' + QQ + '''** 问，说明原来刷的是哪个固件、版本号是多少。**不要用不同作者的包轮流硬试。**

### 第一次刷，进度很久不动

**先等，不要拔 U 盘，不要断电。** 从第三方固件刷出来，总共要一小时左右是正常的，停在 99% 也可能要十几分钟。

有一种情况例外：升级到一半，**仪表自己重启过一次，之后进度再也不动**。作者早期测试时遇到过，仪表仍然在用旧程序，没有损坏。处理办法：

1. 确认仪表显示正常，并且进度已经超过 30 分钟没有变化。
2. 拔下 U 盘，车机会提示升级失败并退出。
3. 确认第三方仪表 App 都已点过「断开连接」并强行停止。
4. 重新插上 U 盘，再刷一次。

''' + Q_FAIL + '\n' + Q_APP + HELP),
]

G[3] = [
    ('ok', '动手前先确认', '''**都符合再继续：**

- [ ] 仪表**现在用的是本主题**（Starlight Cluster）。
- [ ] 车是 **2023 或 2024 款五菱星光**，仪表是原车自带的。
- [ ] 看过上面的风险提示，能够接受。

> 仪表现在用的是小菱助手、Wuling Cluster 等第三方固件，想回到原厂，请看''' + guide(2) + '''，只做第一次刷入就可以。

**刷回去的是什么？** 未修改的原厂仪表程序。原厂的画面、页面和提示都会恢复。

**需要准备的东西：**

- 一个 U 盘，建议 8 GB 到 32 GB
- 一台电脑，Windows 或 Mac 都可以
- **30 分钟**不用车的时间。刷入本身只要几分钟，其余留给检查
'''),
    ('pack', '下载固件包', '只需要刷**一个包**：刷回原厂，版本号 `' + BACK + '`。纯电、混动、有没有辅助驾驶都用同一个。\n\n' + PICK_CAR + '\n''' + RELEASES + '''对照下表找到你的文件：

| 2025 款车机 | 23/24 款车机 |
|---|---|
| `''' + zipname(P_BACK, BACK, NEW) + '` | `' + zipname(P_BACK, BACK, OLD) + '''` |

''' + note(BACK, P_BACK)),
    ('usb', '准备 U 盘', '上次刷主题用的 U 盘可以直接用：删掉里面旧的 `update` 文件夹，跳到{@put}。换了新 U 盘的，按下面做。\n\n' + USB),
    ('put', '把固件放进 U 盘', put('刚才下载的刷回原厂包')),
    ('md5', '核对文件', verify([('刷回原厂', MD5['stock'])])),
    ('pre', '上车前的准备', prepare('**断开「仪表调试」。** 打开它，点右上角的「断开连接」。原厂仪表不能连接 App，刷回去以后就用不到它了。')),
    ('list', '刷入前最后核对', '''**全部打勾，再插 U 盘：**

- [ ] 仪表现在用的是本主题
- [ ] 按**车机**选对了「2025款车机」或「23-24款车机」，放的是「刷回原厂包」
- [ ] U 盘是 FAT32，最外层只有一个 `update` 文件夹
- [ ] `instrument.zip` 没有解压，MD5 核对一致
- [ ] 「仪表调试」已经断开连接
''' + END_CHECK),
    ('flash', '刷入仪表', flash(BACK, '6 分钟，实际会更快。显示别的数字也不影响刷入', '**从本主题刷回原厂，大约 3 分半钟。** 进度条会停顿，停在 99% 也是正常的，仪表正在写入。', ('仪表会自己重启，几秒后显示原厂画面。', '回家后删掉里面的 `update` 文件夹，免得下次插上又弹出升级页面。'))),
    ('look', '刷完后检查', '''- [ ] 仪表显示**原厂画面**
- [ ] 踩住刹车换挡，P / R / N / D 显示正确
- [ ] 电量和续航正常，混动车还有油量
- [ ] 打左右转向灯、开大灯，仪表上的指示灯会亮
- [ ] 没有平时不亮的故障灯

然后在空旷的地方低速走一小段，确认车速会变。**车速、挡位或警告灯不正常，就不要上路**，拍照到群里问。
'''),
    ('clean', '收尾', '''1. **卸载「仪表调试」。** 原厂仪表没有连接 App 的功能，留着它会一直显示「正在连接仪表中...」。
2. 「里程记录」可以继续用，不受影响。

**以后想再装主题：** 随时可以，按''' + guide(1) + '''再刷一次。
'''),
    ('help', '遇到问题怎么办', Q_USB + '\n' + Q_STUCK % '从本主题刷回原厂，正常三四分钟就完成。慢一些也先等，**不要拔 U 盘，不要断电**。' + '\n' + Q_FAIL + HELP),
]


G[4] = [
    ('ok', '动手前先确认', '''**不用先刷回滚包，也不用先刷回原厂。** 下载最新的主题固件包，放进 U 盘，直接覆盖安装就行，**只刷一次**。作者实测从 `ic_V3.11` 直接升到 `ic_V3.31`，不到 3 分半钟。

**都符合再继续：**

- [ ] 仪表**现在用的是本主题**（Starlight Cluster）的旧版本。
- [ ] 车是 **2023 或 2024 款五菱星光**，仪表是原车自带的。
- [ ] 看过上面的风险提示，能够接受。

| 仪表现在的情况 | 请看 |
|---|---|
| 小菱助手、Wuling Cluster 等第三方固件 | ''' + guide(2) + ''' |
| 原厂画面，包括从本主题刷回原厂的 | ''' + guide(1) + ''' |

**看看需不需要升级。** 打开「仪表调试」，点左侧的「**关于**」，看主题版本：

| 现在的版本 | 建议 |
|---|---|
| `v14` | 已经是最新版，不用升级 |
| `v13` 或更低 | **建议升级**，新内容见下面 |

**这一版更新了什么：**

- 电量移到底栏左边，挨着总里程；混动车的油量移到底栏右边，挨着驾驶模式。两边大小一致、左右对称，油量还多了百分比。
- **混动车**第三页加回了能量流图、综合能耗和「输出功率 %」。纯电车的第三页不变。
- 修正了电量变化后「%」会变得太亮的问题。

**需要准备的东西：**

- 一个 U 盘，上次刷机用的就可以
- 一台电脑，Windows 或 Mac 都可以
- **30 分钟**不用车的时间。刷入本身只要几分钟，其余留给检查
'''),
    ('pack', '下载最新的固件包', '只需要下载**一个包**：名字里带「**主题固件**」的，版本号 `' + THEME + '`。带「刷回原厂包」的，这次不用刷。\n\n' + PICK_CAR + '\n' + PICK_ADAS + '\n**对照下表找到你的文件，''' + RELEASES + '**\n\n' + THEME_TABLE + '\n' + note(THEME, P_THEME, '。辅助驾驶版后面会带 `ADAS`') + '''
> **以前选错了普通版或辅助驾驶版的，这次可以直接换成对的那个。**

**电脑里以前存的「刷回原厂包」或「原厂基础回滚包」不用重新下载。** 里面的原厂程序一直没有变，以后想刷回原厂还能用。**这次不要放进 U 盘。**
'''),
    ('usb', '准备 U 盘', '**上次刷机用的 U 盘可以直接用：** 删掉里面旧的 `update` 文件夹，跳到{@put}。换了新 U 盘的，按下面做。\n\n' + USB),
    ('put', '把固件放进 U 盘', '**先确认 U 盘里旧的 `update` 文件夹已经删掉。** 新旧两个包的文件夹都叫 `update`，不删就可能混在一起。\n\n' + put('刚才下载的主题包')),
    ('md5', '核对文件', verify(THEME_MD5)),
    ('pre', '上车前的准备', prepare('**「仪表调试」不用断开，也不用卸载。** 让它在后台保持连接，刷完会自己重新连上。升级时不要打开它操作。')),
    ('list', '刷入前最后核对', '''**全部打勾，再插 U 盘：**

- [ ] 仪表现在用的是本主题，不是第三方固件
- [ ] 按**车机**选对了「2025款车机」或「23-24款车机」
- [ ] 按有没有辅助驾驶选对了主题包
- [ ] U 盘是 FAT32，最外层只有一个 `update` 文件夹，是这次新放进去的
- [ ] `instrument.zip` 没有解压，MD5 核对一致
''' + END_CHECK),
    ('flash', '刷入仪表', flash(THEME, '6 分钟，实际会更快。显示别的数字也不影响刷入', '**从旧版主题直接升级，大约 3 分半钟。** 进度条会停顿，停在 99% 也是正常的，仪表正在写入。', ('仪表会自己重启，几秒后显示新画面。', '回家后删掉里面的 `update` 文件夹，免得下次插上又弹出升级页面。'))),
    ('look', '刷完后检查', CHECK_THEME[:CHECK_THEME.index('此时没有时间')] + '刚重启时没有时间、歌曲和导航是正常的，等「仪表调试」重新连上就会恢复。\n'),
    ('app', '更新仪表调试 App', '''**固件和 App 建议一起更新到最新版。**

1. 从 [Releases 页面](''' + URL + '''/releases) 下载最新的「仪表调试」安装包（`.apk`）。
2. 用 U 盘拷到车机，在文件管理里点开安装。能用电脑连接车机的，也可以用 `adb install -r 安装包文件名`。**直接覆盖安装，不用先卸载**，之前的调整会保留。卸载了再装，这些调整就没有了。
3. 打开「仪表调试」，等标题旁边的状态变成「**已连接仪表**」。之前的调整会自动补发到仪表。电量和油量换了地方，它们的位置和字号会用新版默认的，颜色保留。
4. 点左侧的「**关于**」，确认主题版本是 `''' + TV + '''`，应用版本是 ''' + APPV[1:] + ''' 或更高。

> - **App 标题旁显示 `ic_V2.71/F510M`，不是没升级成功。** 这是仪表程序内部的编号，和升级包的版本号不同，每一版都一样。
> - **先更新 App 还是先刷固件都可以。** 新版 App 也能连接旧版主题，会自动换成对应的布局。
'''),
    ('help', '遇到问题怎么办', Q_USB + '\n' + Q_STUCK % '从旧版主题直接升级，正常三四分钟就完成。慢一些也先等，**不要拔 U 盘，不要断电**。' + '''
### 升级后位置或颜色不对

之前的调整是按旧版画面做的，可能需要重新调一下。在「仪表调试」的「方案与恢复」里点「恢复默认设置」，就会回到新版的默认样子。

''' + Q_FAIL + '\n' + Q_APP + HELP),
]


def slug(h): return re.sub(r'[^\w\- ]', '', re.sub(r'[`*]', '', h.strip()).lower()).replace(' ', '-')


def build(n):
    S = G[n]; num = {k: i + 1 for i, (k, _, _) in enumerate(S)}; head = {k: '%d. %s' % (num[k], t) for k, t, _ in S}
    ref = lambda m: '[第 %d 节](#%s)' % (num[m[1]], slug(head[m[1]]))
    o = ['# 教程 %d：%s' % (n, NAME[n]), '', '**适合：** ' + SUB[n] + '。', '', '第一次刷，请从头读完一遍再动手。', '',
         '[← 回到首页](../README.md) ｜ [下载 PDF 版](pdf/%d-%s.pdf)' % (n, NAME[n]), '', WARN, '**目录**', '']
    o += ['%d. [%s](#%s)' % (num[k], t, slug(head[k])) for k, t, _ in S]
    for k, t, b in S: o += ['', '---', '', '## ' + head[k], '', re.sub(r'\{@(\w+)\}', ref, b).strip('\n')]
    o += ['', '[← 回到首页](../README.md)', '']
    return '\n'.join(o)


# ───────────── Markdown → 网页（只处理上面用到的写法）─────────────
def inline(s):
    keep = []
    s = re.sub(r'`([^`]+)`', lambda m: (keep.append('<code>' + re.sub(r'([_\-/])', r'\1<wbr>', html.escape(m[1])) + '</code>'), '\0%d\0' % (len(keep) - 1))[1], s)
    s = re.sub(r'\[([^\]]+)\]\(([^)]+)\)', lambda m: '<a href="%s">%s</a>' % (m[2], m[1]), s)
    s = re.sub(r'\*\*(.+?)\*\*', r'<b>\1</b>', s)
    return re.sub('\0(\\d+)\0', lambda m: keep[int(m[1])], s)


LI = re.compile(r'^(\d+\.|-) (.*)$')


def blocks(L):
    o = []; i = 0
    while i < len(L):
        l = L[i]
        if not l.strip(): i += 1; continue
        if l.startswith('```'):
            j = i + 1
            while not L[j].startswith('```'): j += 1
            o.append('<pre>' + html.escape('\n'.join(L[i + 1:j])) + '</pre>'); i = j + 1; continue
        if l.startswith('#'):
            k = len(l) - len(l.lstrip('#')); t = l[k:].strip(); m = re.match(r'(\d+)\. (.*)', t)
            o.append('<h%d id="%s">%s</h%d>' % (k, slug(t), '<span class="n">%s</span>%s' % (m[1], inline(m[2])) if m else inline(t), k)); i += 1; continue
        if l.strip() == '---': i += 1; continue
        if l.startswith('>'):
            b = []
            while i < len(L) and L[i].startswith('>'): b.append(re.sub(r'^> ?', '', L[i])); i += 1
            w = b[0].startswith('[!WARNING]'); o.append('<div class="%s">%s</div>' % ('warn' if w else 'note', blocks(b[1:] if w else b))); continue
        if l.startswith('|'):
            r = []
            while i < len(L) and L[i].startswith('|'): r.append([c.strip() for c in L[i].strip().strip('|').split('|')]); i += 1
            al = ['center' if re.match(r':-+:$', c) else 'left' for c in r[1]]
            row = lambda c, t: '<tr>' + ''.join('<%s class="%s">%s</%s>' % (t, a, inline(x), t) for x, a in zip(c, al)) + '</tr>'
            o.append('<table><thead>' + row(r[0], 'th') + '</thead><tbody>' + ''.join(row(c, 'td') for c in r[2:]) + '</tbody></table>'); continue
        m = LI.match(l)
        if m:
            num = m[1] != '-'; items = []
            while i < len(L):
                m = LI.match(L[i])
                if not m or (m[1] != '-') != num: break
                w = len(m[1]) + 1; b = [m[2]]; i += 1
                while i < len(L) and (L[i].startswith(' ' * w) and L[i].strip()): b.append(L[i][w:]); i += 1
                items.append(b)
            h = ''
            for b in items:
                c = ''; t = b[0]
                if t.startswith('[ ] '): c = ' class="box"'; t = t[4:]
                elif t.startswith('❌ '): c = ' class="no"'; t = t[2:]
                h += '<li%s><span>%s</span>%s</li>' % (c, inline(t), blocks(b[1:]) if len(b) > 1 else '')
            o.append('<%s>%s</%s>' % ('ol' if num else 'ul', h, 'ol' if num else 'ul')); continue
        if l.startswith('<img'): o.append('<p class="pic">' + l + '</p>'); i += 1; continue
        if l.startswith('<!--pdf'): o.append(l[8:-3].strip()); i += 1; continue
        b = []
        while i < len(L) and L[i].strip() and not re.match(r'(```|#|>|\||<img|<!--|---$)', L[i]) and not LI.match(L[i]): b.append(L[i]); i += 1
        o.append('<p>' + inline(''.join(b)) + '</p>')
    return '\n'.join(o)


CSS = '''
@page{size:A4;margin:17mm 16mm 18mm;@bottom-left{content:"Starlight Cluster · 教程 %(n)d";font:8pt "PingFang SC";color:#8a94a3}@bottom-right{content:"第 " counter(page) " 页，共 " counter(pages) " 页";font:8pt "PingFang SC";color:#8a94a3}}
*{box-sizing:border-box}
html{-webkit-print-color-adjust:exact;print-color-adjust:exact}
body{margin:0;font:9.9pt/1.66 "PingFang SC",sans-serif;color:#1d2530}
.cover{margin:0 0 6mm;padding:8mm 8mm 6mm;background:#0b1220;color:#fff;border-radius:3mm}
.cover .k{font-size:9.5pt;color:#8fb4ff;letter-spacing:.06em}
.cover h1{margin:2mm 0 2mm;font-size:23pt;line-height:1.3;font-weight:600}
.cover .s{font-size:10.5pt;color:#c6d0e0;margin:0}
.cover img{display:block;width:100%%;margin-top:6mm;border-radius:2.5mm}
.meta{display:flex;justify-content:space-between;font-size:8.6pt;color:#8391a8;margin-top:4mm}
h2{font-size:15.5pt;line-height:1.35;margin:10mm 0 3.5mm;padding-top:1mm;font-weight:600;break-after:avoid;break-inside:avoid;display:flex;align-items:center}
h2 .n{flex:none;width:8mm;height:8mm;margin-right:3mm;border-radius:50%%;background:#1f5eff;color:#fff;font-size:11pt;display:inline-flex;align-items:center;justify-content:center}
h3{font-size:11.8pt;margin:6mm 0 2mm;font-weight:600;break-after:avoid}
p{margin:0 0 2.6mm;orphans:3;widows:3}
p:not(.pic):has(+table),p:has(+ul),p:has(+ol),p:has(+pre),p:has(+.pic){break-after:avoid}
b{font-weight:600}
a{color:#1f5eff;text-decoration:none}
ul,ol{margin:0 0 3.2mm;padding-left:6.5mm}
li{margin:0 0 1.3mm;break-inside:avoid}
li ul{margin:1mm 0 1mm}
li.box,li.no{list-style:none;position:relative}
li.box::before{content:"";position:absolute;left:-6.2mm;top:.85mm;width:3.7mm;height:3.7mm;border:.35mm solid #5b6b82;border-radius:.7mm}
li.no::before{content:"✕";position:absolute;left:-5.6mm;color:#d92d20;font-weight:600}
table{break-inside:avoid;width:100%%;border-collapse:collapse;margin:1mm 0 4mm;font-size:9.3pt;line-height:1.55}
tr{break-inside:avoid}
thead{display:table-header-group}
th{background:#eef2f8;font-weight:600;text-align:left}
th,td{border:.25mm solid #d3dbe6;padding:1.7mm 2.6mm;vertical-align:top}
.center{text-align:center}
code{font:.9em "SF Mono",Menlo,"PingFang SC",monospace;background:#eef2f8;border-radius:.8mm;padding:.2mm 1mm}
pre{font:8.8pt/1.6 Menlo,"PingFang SC",monospace;background:#f3f5f9;border:.25mm solid #dde4ee;border-radius:1.5mm;padding:3mm 4mm;margin:1mm 0 4mm;break-inside:avoid;white-space:pre-wrap}
.warn,.note{break-inside:avoid;border-radius:1.5mm;padding:3.4mm 4.5mm 1.8mm;margin:1mm 0 4mm}
.warn{background:#fff1f0;border-left:1.2mm solid #d92d20}
.note{background:#f1f6ff;border-left:1.2mm solid #1f5eff}
.warn>p:first-child{color:#b42318;font-size:11pt}
.warn ul,.note ul{margin-bottom:1.6mm}
.pic{margin:1mm 0 4mm;break-inside:avoid}
.pic img{display:block;border-radius:1.5mm;border:.25mm solid #d3dbe6}
.toc{break-inside:avoid;background:#f6f8fb;border-radius:1.5mm;padding:4mm 5mm 3mm;margin:0 0 4mm}
.toc>p{font-weight:600;margin-bottom:1.6mm}
.toc ol{columns:2;column-gap:10mm;margin:0;padding-left:6.5mm}
.pair{display:flex;gap:5mm;align-items:flex-start;break-inside:avoid;margin:1mm 0 4mm}
.pair .pic{flex:none;margin:0}
.pair .pic img{width:52mm}
.pair table{margin:0}
.pic img[width='640']{width:132mm}
p:has(+.pair){break-after:avoid}
.qr{margin:0;break-before:avoid}
.qr img{width:36mm;display:block;object-view-box:inset(33%% 13%% 26%% 13%%)}
.start{break-before:page}
'''


def page(n, md):
    """正文网页：站内链接换成仓库地址，图片换成本机路径（只在排版时用，不会写进 PDF）"""
    t = md[md.index('> [!WARNING]'):md.rindex('[← 回到首页]')]
    b = blocks(t.split('\n'))
    b = b.replace('<p><b>目录</b></p>\n<ol>', '<div class="toc"><p>目录</p><ol>', 1); i = b.index('<div class="toc">'); j = b.index('</ol>', i) + 5; b = b[:j] + '</div>' + b[j:]
    b = re.sub(r'href="(\d-[\w-]+\.md)"', lambda m: 'href="%s/blob/main/docs/%s"' % (URL, m[1]), b)
    b = b.replace('src="../images/', 'src="file://%s/images/' % REPO)
    b = re.sub(r'(<p class="pic"><img [^>]*width="(?:260|300)"></p>)\s*(<table>.*?</table>)', r'<div class="pair">\1\2</div>', b, flags=re.S)   # 小图和它的表格并排
    pic = 'home-night.jpg'
    cover = '<div class="cover"><div class="k">五菱星光 · 仪表主题固件（Starlight Cluster）</div><h1>教程 %d　%s</h1><p class="s">适合：%s</p>%s<div class="meta"><span>主题固件 %s · 仪表调试 %s</span><span>QQ 群 %s</span></div></div>' % (
        n, NAME[n], SUB[n], '' if n == 3 else '<img src="file://%s/images/%s">' % (REPO, pic), TV, APPV, QQ)
    return '<!DOCTYPE html><html lang="zh-CN"><meta charset="utf-8"><title>%s</title><style>%s</style><body>%s%s</body></html>' % (NAME[n], CSS % {'n': n}, cover, b)


def upgrade_page(ver):
    r = lambda a, b='': '<div>%s：%s</div>' % (a, b)
    return '''<!DOCTYPE html><meta charset="utf-8"><style>*{box-sizing:border-box}body{margin:0;width:560px;height:750px;background:#eceff3;font:22px/1.62 "PingFang SC";color:#2b3440;padding:34px 40px;position:relative}
.t{font-size:26px;margin-bottom:34px}.h{font-size:46px;font-weight:500;margin-bottom:26px}.g{margin-bottom:26px}.v{background:#ffe9a8;border-radius:6px;padding:0 8px;font-weight:600;color:#1d2530}
.b{width:260px;height:62px;border-radius:31px;background:#1f7bff;color:#fff;font-size:24px;display:flex;align-items:center;justify-content:center}.s{position:absolute;right:22px;top:22px;font-size:16px;color:#7b8794;border:1px solid #b9c3cf;border-radius:6px;padding:2px 10px}</style>
<div class="s">示意图</div><div class="t">‹　USB升级</div><div class="h">版本信息</div><div class="g">%s</div><div class="g">%s</div><div class="g">注意事项：<br>建议保持车辆电量在30%%以上进行升级！</div><div class="b">立即升级</div>''' % (
        r('仪表屏版本', '<span class="v">%s</span>' % ver) + r('中控屏版本') + r('车机 SOC版本') + r('MCU版本'), r('文件目录', '/update') + r('文件大小', '10MB') + r('预计升级时间', '6分钟'))


def chrome(tmp, *a):
    subprocess.run([CHROME, '--headless=new', '--disable-gpu', '--no-first-run', '--user-data-dir=' + tmp + '/prof', *a], check=True, timeout=60, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


if __name__ == '__main__':
    D = os.path.join(REPO, 'docs'); MD = {n: build(n) for n in G}
    for n in G: open(os.path.join(D, FILE[n] + '.md'), 'w', encoding='utf-8').write(MD[n])
    print('Markdown 四份已生成')
    if sys.argv[1:] == ['md']: sys.exit()
    os.makedirs(D + '/pdf', exist_ok=True); tmp = tempfile.mkdtemp()
    for v in {THEME, BACK}:
        p = '%s/%s.html' % (tmp, v); open(p, 'w', encoding='utf-8').write(upgrade_page(v))
        chrome(tmp, '--window-size=560,750', '--screenshot=%s/images/upgrade-%s.png' % (REPO, v[3:].lower()), 'file://' + p)
    for n in G:
        p = '%s/%d.html' % (tmp, n); open(p, 'w', encoding='utf-8').write(page(n, MD[n])); out = '%s/%d.pdf' % (tmp, n)
        chrome(tmp, '--no-pdf-header-footer', '--print-to-pdf=' + out, 'file://' + p)
        shutil.move(out, '%s/pdf/%d-%s.pdf' % (D, n, NAME[n])); print('PDF', n, NAME[n])
