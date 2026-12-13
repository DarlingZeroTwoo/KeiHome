# 桌面静置与抽屉关闭后的重绘

## 触发条件与发布

Home 1029 的当前测试包有 2045 个条目，217 个 manifest 的根 frameRate
都是 0。20 个分层程序仍在 init、present 和 back_home_cancel 时先请求
60 或 120 fps，再让唯一的 Lottie 播放器执行 goToAndStop(999)。
停帧后不能依赖 complete 事件降频。持久实例在桌面静止时仍可驱动
Ticker._tick → MamlViewState.invalidate → paint。临时计数构建在经典页
观察到约 60 次/秒 _RustMamlPainter.paint，在抽屉模式首页约 540 次/秒。
这是跨实例的调用次数，不等同于显示帧率。

[LayerProgramIdleRate](../app/src/main/kotlin/os/kei/hyper/home/iconpack/LayerProgramIdleRate.kt)
的第 4 版只为这种单播放器、无自动播放和循环、生命周期与命令完全匹配的
程序把停帧触发器的请求改为 0。保留返回起始、播放、完成以及原始资源。
同一包名和 Activity 别名可各有一份，20 份不代表 20 个应用。
仍由「动态图标静止降帧」控制，默认关闭。开启后重新生成或重新导入到主题壁纸
并应用。已导入 KeiHome 的原始包无需删除。旧的生成结果不会被后台直接改写。

## 抽屉生命周期

初次创建时日志可见 drawer_0 实例在 detectorVisible=false、
businessVisible=true 时执行 initialResume。第一次打开并关闭后系统的
visibilityDetector 会重新调整状态。修复作用于资源初始化与取消路径，
不以 detectorVisible=false 单独阻断 resume，也不拦截全局 Ticker。
这样保留过渡实例、日历、时钟、天气和小部件的更新权。

换用实验包把 77 份日夜程序的 none 改为 DarkMode，或为未声明 updater 的
程序添加 none，都没有消除抽屉首次打开前的每秒约 77 次对齐刷新。
两种改动均未保留。77 次调用可合并到少量帧，不能等同于 77 fps。
冷启动后首次开抽屉前的低频工作仍待处理。经典页冷启动还有独立的
MAML 定时请求，滑到第二页再回来后才停，未确认具体组件归属。

## 测量方法

使用 [Perfetto 配置](../scripts/perfetto/launcher-folder.pbtxt)，将 duration_ms
替换为 21000。开始约 0.5 秒后，经典模式左滑再回首页，抽屉模式上滑打开
再返回。等待 16 秒重复相同操作。查询只统计第 4 至 17 秒。
前后窗口都需要有 QueuePresentKHR，防止把丢失采样或桌面未响应视为成功。
保持屏幕亮起并检查同一桌面进程和实际画面。

```sh
sed 's/duration_ms: 13000/duration_ms: 21000/' scripts/perfetto/launcher-folder.pbtxt |
  adb -s "$SERIAL" shell perfetto --txt -c - -o /data/misc/perfetto-traces/kei-idle.trace
adb -s "$SERIAL" pull /data/misc/perfetto-traces/kei-idle.trace "$OUT"
trace_processor "$OUT" -q scripts/perfetto/launcher-idle.sql
```

pandora OS4.0.10.0 / Home 1029，同一临时 b1236 原生计数构建。
原包与真实归一化器输出在本机临时替换后重启桌面，未走完整主题商店界面。
按 UTF-8 比较所有条目名及解压内容，只有 20 个 manifest 改变。
记录在本机 `.artifacts/idle/`。CPU 时间为线程被调度运行的总时长，
不表示 GPU 耗时、电量或老机型的实际收益。

| 记录 | 初始条件 | 前 / 后提交 | 中间提交 | UI ms | Raster ms |
| --- | --- | ---: | ---: | ---: | ---: |
| Cbase | 原包，经典翻页返回 | 434 / 442 | 850 | 602.9 | 2101.9 |
| Cfix | 修复包，切回经典后首次翻页 | 431 / 168 | 393 | 161.6 | 1057.8 |
| Csteady | 修复包，相机返回后再次翻页 | 169 / 171 | 13 | 34.9 | 83.7 |
| Dbase | 原包，打开抽屉再关闭 | 410 / 424 | 856 | 1449.6 | 5268.6 |
| Dfix | 修复包，打开抽屉再关闭 | 111 / 115 | 1 | 10.4 | 7.1 |

这些是单次观察。经典首次翻页与稳态结果分开，不能把两者的差值归因于图标修复。
另一次仅观察冷启动后的首页，修复包在抽屉模式首次打开抽屉前仍有 15 次提交，
经典模式仍有 782 次提交。关闭抽屉后重新打开、滚动和返回均可操作。
相机返回 Dock 的录屏中可见镜头动画与落位。未逐一启动所有目标应用。

本次实验包由 LayerProgramIdleRateTest.normalizesTheExplicitLocalArchive 输出。
测试命令使用 KEIHOME_LOCAL_ICON_ARCHIVE 指定真实 ZIP，KEIHOME_IDLE_RATE_OUTPUT
指定新文件，运行 `:app:testDebugUnitTest --tests '*LayerProgramIdleRateTest'`。
正常安装包不包含计数线程、临时原生入口或直接写主题目录的测试步骤。

## 1029 冷启动复核与按需唤醒抽屉图标

经典首页的 8 ms、33 ms 更新来自小爱建议的天气预报、应用建议两个实例。
该测试布局中卡片实际在第 11 页。只省略预构建时的 executeResume 可以阻止
应用建议立即启动，但天气仍经 fromZipPostFrame → locallyVisible 恢复。
同一图标包冷启动两组各约 13 秒，原逻辑提交 782 次，实验提交 781 次。
没有保留跳过轮播回调的改动。后续应同时校验父卡片是否在当前页、
轮播索引和离屏转入可见时的恢复，不能仅根据子卡片的局部可见性判断。

抽屉冷启动观测到 46 个 drawer_ 键均记录 initialResume，另有 77 个归档
MAML 实例最后一次报告的间隔为 1000 ms。两者没有一一映射证据。
Rust 端在 pending_full_resume 且当前帧率为零时会请求 1 fps 启动刷新。
临时为 95 份日夜脚本添加短时唤醒再降频仍留下 77 个请求，未采用。

临时全域延后实验在抽屉首次打开前、展开和关闭后，最后报告恢复的键分别
为 0/46、4/46 和 0/46。该实验还会触及普通图标和文件夹，不能作为正式验收。
正式开关默认关闭，只在初始恢复调用处检查非空的单字节 drawer_ 标签。
普通图标、后续可见性回调、滚动、暂停与卸载流程保持系统逻辑。
启用命令 17，能力位 19，运行时报告 v15。仅在初始化回调之前收到有效租约
时生效，晚到的命令不会强制暂停已经挂载的图标。关闭后重启桌面可验证原逻辑。

### 复测与日志

每个阶段分别保存同一桌面 PID 的日志，在冷启动、首次展开、滚动、返回、
重新展开的画面中检查图标、日夜切换、角标和动画。分别检查普通桌面与文件夹。
保留 PID 和日志起点，避免把缓冲区内丢失的早期事件当作从未恢复。

```sh
adb -s "$SERIAL" logcat -v threadtime -d --pid="$PID" -s flutter rust_maml_sdk > "$LOG"
python3 scripts/perfetto/maml-idle.py "$LOG"
```

脚本只输出每个实例最后报告的刷新间隔分布、抽屉键状态和轮播恢复原因。
不能代替实际帧数、CPU 计时或屏幕验证。不同 PID 的日志必须分开。

### 1029 的分类与推荐行复核

可选缓存键在真机上通常为空。初始化与构建时必须读取同一个 widget 的
tag，且只匹配 `drawer_<1 到 10 位十进制数>_mamlIcon_<非空标识>`
或 `recommend_mamlIcon_<非空标识>`。缓存键即使形似抽屉标签也不生效。
标签读取点不唯一、布局不符或不是单字节字符串均走原路径。

Pandora OS4.0.10.0、Home 801031029、b1281，使用停帧优化后的图标资源。
同一 PID 25850 的分类与推荐行合计，冷启动、首次打开、滚动、退出时
最后报告恢复的键分别为 0/32、6/34、4/35、0/35。普通桌面 25 个与文件夹
18 个初始恢复未被拦截。关抽屉后取 21 秒 Perfetto，前后有 183、186 次
提交，中间 13 秒为 0。仅代表该主题与布局的样本。原报告工具只统计
分类行，复算时需使用包含推荐行的版本。

在 Android NDK 的 LLVM 工具目录加入 PATH 后，编译对应的 arm64
对象再运行 `uv run --with unicorn python scripts/tests/test-drawer-idle-arm64.py`。

## 轮播与工作区可见性

1029 的 `_ScrollAwareMamlWidgetState.isLocallyVisible` 针对服务卡片直接
返回轮播置顶状态。子卡片所属的页面可能在十页之外。关闭预构建的
`executeResume` 只能去掉一条恢复路径，另一路可通过 `fromZipPostFrame`
自行恢复。轮播顺序与整分钟天气更新都能改变一次冷启动的结果。

「暂停离屏轮播卡片」默认关闭，独立于图标包的静止降帧和抽屉开关。
命令 18、能力位 20、报告 v16 单独确认，不以模块已加载作为生效证据。
仅在整个调用链唯一匹配时安装。匹配要求包含服务卡片模型、宿主页读取、
预构建闭包、局部可见性和拖动分支。原有普通组件和桌面时钟不经过此路径。

- 只在 UI 线程登记正整数子卡片 ID 与宿主的正数页码，不持有 Dart 引用，
  不改写桌面模型。64 项直接映射，冲突时旧 ID 走系统路径。
- 命中且租约生效时，跳过无条件的预构建恢复。非置顶卡片仍按系统判断。
  置顶时把宿主页交给桌面已有的当前页和折叠双页判断，沿用系统可见性信号。
- 组件开始拖动时使记录失效。桌面重建前保留系统行为。未登记、失配、
  禁用或过期时保留原路径。关闭开关不会主动唤醒已暂停的组件。
- 测试 `scripts/tests/test-carousel-idle-arm64.py` 需要最新 NDK 编译对象、
  LLVM 和 Unicorn。候选识别回归位于 `app/src/test/cpp/carousel_idle_profile_test.cpp`，
  用 `carousel_idle_profile.cpp` 一起编译并传入各版本的 libapp.so。

### 真机复测

使用同一图标资源和布局。在 Home 进程冷启动前开始采集，前 9 秒留给
初始化，9 至 22 秒不触碰屏幕，22 秒后划页、返回。将 launcher-folder.pbtxt
改为 28 秒、192 MiB，使用 [launcher-cold-idle.sql](../scripts/perfetto/launcher-cold-idle.sql)
检查两端都有提交、同一进程、两个线程、调度覆盖与丢包。缺少进程时间戳时
按实际出现提交的进程筛选。旧 PID 在开始阶段仍有提交时丢弃该样本。

Pandora、OS4.0.10.0、801031029、b1284，停帧优化资源。独立 13 秒样本中
关闭时 782 次提交、Raster CPU 4152.5 ms，开启后 1 次、4.3 ms。另一次
完整 28 秒开启样本前后 288、171 次提交，中间 0 次。小爱建议位于第 11 页，
在该页应用建议恢复，切换轮播后应用建议暂停、天气恢复，回首页天气暂停。
96 MiB 的反向对照仅保留 25.9 秒，已拒绝。折叠双页与实体拖动尚未实测。

按上述 192 MiB 配置重采，b1288 同包、同主题、同布局，额外快照保持关闭。
关闭轮播优化时 27.967 秒，前后各 633、618 次提交，中间 13 秒 784 次、
UI 612.0 ms、Raster 4118.8 ms。开启后 27.975 秒，前后各 308、168 次提交，
中间 0 次、UI 6.2 ms、Raster 0.2 ms。两份均无记录丢失。再次翻到第 11 页，
依次记录应用建议恢复、应用建议暂停、天气恢复、回首页天气暂停。
原主题没有重新生成时仍可能有其他刷新源，以上不能外推到所有图标包。
