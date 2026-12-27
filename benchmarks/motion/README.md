# 实时运动曲线基准

从概览硬件卡进入「实时运动传感器」，每次快照到达时，详情页更新两组读数和一组三轴曲线。旧版只绘制陀螺仪。为保持新旧负载一致，两项基准都使用默认的陀螺仪图和交错的双源输入。

## JVM 坐标准备

基线移植自 `e8a5277` 的 `SensorHistoryGraph`，保留按类型过滤、展开三轴、求峰值、拆轴和投影。新版直接调用生产代码 `forEachMotionPoint`。双方都写入预分配的三个浮点数组，排除 Android 路径、排版、GPU、采集和快照构造。每组有 16 个输入窗口，设置一个正满量程样本以消除旧算法负峰截断带来的差异。计时前逐点比较，允许误差小于 0.001 像素。负峰、零值、单点和混合来源另有单元测试。

在仓库根目录使用 JDK 21 和 Gradle Wrapper 已缓存的 Kotlin 编译器执行以下 PowerShell 命令。可以先用 `.\gradlew.bat --version` 准备发行包。若使用自定义 Gradle 缓存目录，请替换 `$homeDir`。

```powershell
$homeDir = Join-Path $env:USERPROFILE ".gradle"
$lib = (Get-Item "$homeDir\wrapper\dists\gradle-9.8.1-all\*\gradle-9.8.1\lib").FullName
$std = "$lib\kotlin-stdlib-2.4.10.jar"
$out = "build/motion-benchmark"
$main = "com.tide4.devinfo.feature.main.MotionChartBenchmarkKt"
$core = "core/src/main/java/com/tide4/devinfo/core/model"
$feature = "feature-main/src/main/java/com/tide4/devinfo/feature/main"
java -cp "$lib\*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 21 -classpath $std -d $out "$core/AppModels.kt" "$core/HardwareModels.kt" benchmarks/motion/MotionChartBenchmark.kt "$feature/MotionChart.kt"
if ($LASTEXITCODE -ne 0) { throw "Compilation failed" }
foreach ($n in 1000,1200) {
    foreach ($v in 'baseline','optimized','optimized','baseline','baseline','optimized') {
        java -Xms256m -Xmx256m -cp "$out;$std" $main $v $n
        if ($LASTEXITCODE -ne 0) { throw "Benchmark failed" }
    }
}
```

每种实现启动三个独立 JVM，每个进程预热 12 轮，测量 31 轮，每轮 512 次。下表为三次运行各自统计量的中位数。P50 和 P95 统计每轮单次平均耗时。分配量来自 `ThreadMXBean` 的当前线程字节差，按每轮次数取整，0 B 只描述该段计算。测试环境为 Windows、Microsoft OpenJDK 21.0.13.1、Kotlin 2.4.10，堆大小 256 MiB。

| 混合样本数 | 实现 | P50（µs） | P95（µs） | P50 分配（B/次） |
| ---: | --- | ---: | ---: | ---: |
| 1,000 | 旧版 | 37.873 | 44.099 | 99,336 |
| 1,000 | 新版 | 3.798 | 4.479 | 0 |
| 1,200 | 旧版 | 47.265 | 51.803 | 116,648 |
| 1,200 | 新版 | 4.546 | 5.256 | 0 |

单独开启 JFR 定位分配，避免把剖析开销计入上表。以下命令复用前面的变量。

```powershell
foreach ($v in 'baseline','optimized') {
    java -Xms256m -Xmx256m "-XX:StartFlightRecording=filename=build/motion-$v.jfr,settings=profile" -cp "$out;$std" $main $v 1200
    jfr view --width 130 allocation-by-site "build/motion-$v.jfr"
    jfr view --width 130 hot-methods "build/motion-$v.jfr"
}
```

首轮基线剖析中，`Float.valueOf` 占采样分配压力的 58.08%，对象数组扩容占 17.11%，`ArrayList(int)` 占 15.73%。新算法先统计选中来源的点数和三轴最大绝对值，再同步输出三条路径。新版剖析中没有观察到 `Paths.optimized` 的分配热点。JFR 也包含冷启动、构造输入和新旧坐标一致性检查，因此整份录制仍会出现旧实现的调用。

## Android 窗口帧

在专用测试模拟器上构建和安装两份 Debug APK。将 `$serial` 换成测试设备。只有显式提供 `motionFrames` 时才执行计时，常规测试不包含等待。

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$serial = "emulator-5554"
& $adb -s $serial install -r -t app/build/outputs/apk/debug/app-debug.apk
& $adb -s $serial install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
foreach ($i in 1..3) {
    & $adb -s $serial shell am instrument -w -e class 'com.tide4.devinfo.MotionSensorInstrumentedTest#liveCardDisplaysBothSensors' -e motionFrames 120 com.tide4.devinfo.test/androidx.test.runner.AndroidJUnitRunner
    & $adb -s $serial logcat -d -s MotionBench:I | Select-Object -Last 1
}
```

测试直接组合 Material 3 详情页，关闭玻璃效果。预先生成 40 个约 1,000 个混合样本的快照，每次前进 100 ms，交替的两路各约 50 Hz。预热 30 次后回放 120 次。每次等待 Compose 空闲，再补足 100 ms 周期。用 `FrameMetrics` 读取窗口绘制和整帧耗时，包含排版和渲染环境的影响。只有完整通过测试且新输出报告帧数时才采纳结果。

### 同一台 API 35 模拟器交替实测

为复现旧版，在独立目录解包 `git archive e8a5277` 导出的构建文件和五个模块。在其 `app/src/androidTest/java/com/tide4/devinfo/` 下加入本次的 `MotionSensorInstrumentedTest.kt`，只保留公共夹具、`showSensors` 和 `liveCardDisplaysBothSensors`。其他三个新增测试依赖新版界面。两版都使用仓库 Wrapper 构建，按下表顺序每轮重新安装对应应用和测试 APK，各回放一次。每轮均收到 120 帧，监听器报告丢失 0 次。

| 顺序 | 实现 | 绘制 P50 / P95（ms） | 整帧 P50 / P95（ms） |
| ---: | --- | ---: | ---: |
| 1 | 旧版 | 2.425 / 4.712 | 6.254 / 14.409 |
| 2 | 新版 | 1.929 / 2.589 | 5.141 / 7.435 |
| 3 | 新版 | 2.109 / 3.196 | 5.550 / 7.473 |
| 4 | 旧版 | 2.008 / 2.961 | 5.672 / 9.806 |
| 5 | 旧版 | 2.127 / 3.349 | 5.520 / 7.505 |
| 6 | 新版 | 2.282 / 4.558 | 6.730 / 16.504 |
| | 旧版三轮中位数 | 2.127 / 3.349 | 5.672 / 9.806 |
| | 新版三轮中位数 | 2.109 / 3.196 | 5.550 / 7.473 |

坐标准备的耗时下降约 90%，整帧 P50 的观测差值只有 0.122 ms。两版分布重叠，新版最后一轮 P95 高于旧版任一轮。样本量和宿主负载不足以证明真机帧率或尾延迟稳定改善。该基准也无法衡量功耗、传感器精度、硬件采集成本或其他页面。

### 环境波动记录

前期按版本连续运行时，模拟器曾掉线重连，以下各组仅作诊断。三组各有 3 轮，每轮 120 帧、0 次回调丢失。最初缺少 Compose 时钟同步的尝试没有收到帧回调，已修复测试并排除无效结果。

| 阶段 | 三轮整帧 P50（ms） | 三轮整帧 P95（ms） |
| --- | --- | --- |
| 原图表 | 6.333、6.033、5.993 | 8.515、8.340、8.341 |
| 初版优化 | 5.178、7.685、5.095 | 6.045、14.755、7.234 |
| 重连后新版 | 6.373、7.964、6.837 | 31.218、25.750、24.203 |
