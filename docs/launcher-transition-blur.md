# 文件夹与抽屉的模糊过渡

承接 [0343 与 1029 差异](launcher-1029-delta.md) 和 [P0](launcher-1029-p0.md)。
两个选项默认关闭。分档可能在慢拖时产生可见阶梯，不能保证提升帧率。
设备未安装对应桥时保持原逻辑。首次加载新原生库需要重启设备。

## 调用边界

参考 MiuiBackGestureHook 的动作限定与失配回退思路。KeiHome 复用自己的
ARM64 入口索引、独立租约和进程确认，不拦截输入，不持有手势或窗口状态。
在首次验证 libapp.so 后查找唯一的调用点和匹配的被调函数。文件夹进度回调在
setScreenContentAlpha 之后重新读取进度给 _setFolderClingBlur。抽屉只在
AnimatorPlaybackController._driveControllerListener 给
DrawerViewBlurController.updateProgress 的视图模糊分支处理。关闭时重放原始
浮点加载，开启时把模糊参数按八分之一截断。保留首尾值、屏幕透明度、位移、
列表物理、关闭收尾和系统外观重置路径。两项分别使用命令 15/16，能力位
17/18。运行时报告 v14 追加两个确认值，缺少确认时保留旧格式。

## 复测

在仓库根目录编译并运行样本检查。入口索引与全扫描结果需一致，0343 和 1029
还检查被改写的指令与重复候选。21 份样本中 19 份同时找到两个位置，7722 和
Pad 5490 均未匹配。离线匹配不代表设备验收。

```sh
clang++ -std=c++20 -O2 -Wall -Werror -Iapp/src/main/cpp \
  app/src/main/cpp/transition_blur_profile.cpp \
  app/src/test/cpp/transition_blur_profile_test.cpp -o /tmp/kei-transition-test
/tmp/kei-transition-test .artifacts/inputs/launchers/*/libapp.so
bash scripts/tests/test-monet-policy-server.sh
```

pandora OS4.0.10.0 / Home 1029 的 13 秒 Perfetto 窗口，按进程和线程统计
sched 正时长合计，单位 ms。原始 trace、SQL 和截图在
`.artifacts/folder1213/`。抽屉开合每组五轮，文件夹每组六轮且用返回键关闭。
确认前台仍是 Home。误入其他应用的 trace 作废。只比较同一模式内同一布局。

| 场景 | 关闭 UI | 开启 UI | 关闭 raster | 开启 raster |
| --- | ---: | ---: | ---: | ---: |
| 经典文件夹 | 292.7 | 285.5 | 921.0 | 935.4 |
| 抽屉模式文件夹 | 477.7 | 502.0 | 2047.5 | 1911.2 |
| 抽屉开合，关开开关均值 | 440.0 | 409.9 | 2492.7 | 2502.9 |

抽屉日志中进度从连续小数变为 0.125 的倍数，工作区进度仍连续。经典文件夹
两轮均有 404 次 QueuePresentKHR，抽屉模式文件夹分别 399/401 次。
这些是短窗口内的 CPU 时间，不能据此推算功耗、掉帧率或老机型收益。
发布前在旧机上复核快速反向、慢拖、搜索、分类切换、列表滚动和主题切换。
