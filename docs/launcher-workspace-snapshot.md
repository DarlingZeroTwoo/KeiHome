# 文件夹工作区快照与 Raster 对照

## 结论

保留 Home 1029 的选择策略。经典页强制选 Dock 时两轮 Raster 单次提交成本
一平一降，抽屉页两轮都上升。两页的 UI 线程时间都下降，单看 UI 会误判。
本次没有增加用户开关，也没有改变[模糊分档与去重](launcher-transition-blur.md)。

## 系统路径

对照 pandora 上的 Home 1029 APK 与本地样本，SHA-256 一致。
以下为该样本的符号与调用关系，不能作为跨版本固定偏移。

1. FolderAnimController.startAnim 进入 _setWorkspaceSnapshot。开启分支先取消
   旧定时器，再调用 FolderHelper.needWorkspaceSnapShot。后者读取当前页索引、
   检查列表边界并取页面中一组条目的长度，成功路径以大于 4 为判定条件。
   目前没有证据将该数字等同于动态图标数。异常与无效索引有独立回退。
2. 结果为真选择 Workspace 的控制器，否则选择 HotseatLayer 的控制器。
   _setWorkspaceSnapshot 写入允许快照的状态，通知监听器并安排定时回调。
   选择控制器不等于已成功生成一张图片。
3. _RenderSnapshotWidget.paint 根据尺寸和允许状态决定是否走快照。
   _paintAndDetachToImage 通过 OffsetLayer.toImageSync 生成图像。
   失效和 dispose 会释放资源。未对共享渲染类、像素比或全局缓存做修改。
4. onGridAnimEnd、cancelOpenCloseAnim、handleFolderClingClose 和 onClose
   涉及停止或清理路径。跨次复用须额外处理快速重开、主题和布局变化、
   图标更新、组件刷新与纹理释放。WorkspaceGetxController.createHomePageSnapshot
   的调用方包含桌面预览修正，不能直接替代这条动画路径。

21 份 debug.elf 中只有 1029 同时提供上述选择助手和调用方。
0343 的对应分支直接读取控制器。符号缺失不能证明其他版本没有快照。

## 受控实验

pandora OS4.0.10.0.XBLCNXM，Home RELEASE-8.01.03.1029-261123-12081903-R。
临时 b1234 只在成功取到长度后的布尔选择处对照，不改变计时、清理或输入。
同一桌面进程，原策略 A、强制 Dock B，顺序 ABBA。两页默认都选工作区，
经典计数 5，抽屉计数 11。每组在对应首页的系统工具文件夹点开并返回六次，
每个动作后等待约 740 ms，每个窗口观测到 12 次选择。录屏与计时分开。
现场记录位于本地 `.artifacts/folder1213/snap/`，c/d 表示经典/抽屉，
0/2 表示 A/B，后缀 b 表示第二次。排除旧 32 MiB 缓冲区截断的 classic* 样本。

| 页面 | 顺序 | 提交数 | UI CPU ms | Raster CPU ms | Raster ms/提交 | 提交间隔 P95 ms |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| 经典 | A | 1467 | 1158.9 | 3305.3 | 2.253 | 15.95 |
| 经典 | B | 1480 | 1043.5 | 3338.8 | 2.256 | 15.37 |
| 经典 | B | 1492 | 994.6 | 3218.2 | 2.157 | 13.02 |
| 经典 | A | 1488 | 1163.0 | 3392.4 | 2.280 | 14.24 |
| 抽屉 | A | 1468 | 2431.9 | 7333.8 | 4.996 | 16.21 |
| 抽屉 | B | 1468 | 2222.6 | 7790.0 | 5.307 | 15.96 |
| 抽屉 | B | 1471 | 2342.1 | 7767.1 | 5.280 | 15.78 |
| 抽屉 | A | 1460 | 2504.7 | 7404.3 | 5.071 | 16.29 |
| 经典静置 | A | 782 | 649.1 | 2277.3 | 2.912 | 19.48 |
| 抽屉静置 | A | 782 | 1545.8 | 4677.7 | 5.982 | 19.45 |

按各窗口单次提交成本取均值，B 相对 A 在经典页下降约 2.6%，抽屉页上升约
5.2%。抽屉页 Raster 线程的 Canvas::saveLayer 从每次提交约 56 次增加到
约 59 次。静置时两页分别约 28 和 62 次，说明开合以外也存在持续绘制。
两种模式首页内容不同，不能把差异都归因于抽屉。静置与动画提交频率也不同，
不可直接相减推算单次开合成本。提交间隔不代表实际显示帧率或 GPU 耗时。

下一步在同一页做可见内容不变的对照，分别追踪帧请求来源、动态资源可见性、
组件和图层合成。先验证静置更新是否必要，再考虑减少重绘。老设备尚未验证。

## 复测

用已确认的设备序列号和本地 Perfetto trace_processor。在第一个终端运行下列采集命令，
从采集开始约一秒后在设备上执行动作。静置对照保持屏幕亮起且不触碰。

```sh
adb -s "$SERIAL" shell perfetto --txt -c - -o /data/misc/perfetto-traces/kei-folder.trace \
  < scripts/perfetto/launcher-folder.pbtxt
adb -s "$SERIAL" pull /data/misc/perfetto-traces/kei-folder.trace "$OUT"
trace_processor "$OUT" -q scripts/perfetto/launcher-folder.sql
```

同时检查 trace_bounds、sched 覆盖、数据丢失、进程数和提交数。
只有 window_status 为 ok 且人工确认同一交互完成时才纳入对照。
实际十份窗口均覆盖至少 12.96 秒。旧版截断样本通过此查询会被拒绝。
探针已移除，正常构建仅能复测系统策略。恢复后的 b1235 与 b1233 的
libkeihome_hyos_lsp.so 哈希一致，经典和抽屉布局数据库、主题图标文件哈希未变。
