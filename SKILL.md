---
name: android-bluetooth-mac
description: 在安卓设备（手机、车机大屏）上读取本机蓝牙适配器 MAC 地址，并给出可直接安装的 APK 与可复现的无 Gradle 构建流程。用户要做「读蓝牙地址 / 蓝牙 MAC / BD_ADDR」的工具或排障时使用。
---

# Android 蓝牙 MAC 读取

## 何时用

- 需要一个能显示本机蓝牙 MAC 的小工具（尤其装到车机上）。
- 已有工具读不到地址，需要判断是系统限制还是代码问题。
- 需要在没有 Android Studio 的机器上，用便携工具链打出签名 APK。

## 核心事实

1. Android 6.0 起有 `LOCAL_MAC_ADDRESS` 保护，普通应用调 `BluetoothAdapter.getAddress()` 只会得到 `02:00:00:00:00:00`。
2. 4.4 ~ 5.x 上 `getAddress()` 仍返回真实地址，是最省事的一档。
3. 6.0 ~ 8.1 可走蓝牙服务：`ServiceManager.getService("bluetooth_manager")` → `IBluetoothManager.registerAdapter()` → `IBluetooth.getAddress()`。
4. 9.0 起 AIDL 布局变动，自定义接口极易错位，别硬写；改用 sysfs（需 root）或设置页查询。
5. sysfs 路径：`/sys/class/bluetooth/hci0/address`，无 root 读不到。
6. `Settings.Secure["bluetooth_address"]` 在少数定制 ROM 里有值，可作为一条兜底。

## 关键坑：AIDL 事务码

AIDL 生成的事务码等于**方法声明顺序**。自定义 `IBluetooth.aidl` 必须与系统接口逐位对齐，否则会调到别的方法。AOSP 6.0 / 7.1 / 8.0 / 8.1 的前六位一致：

```aidl
interface IBluetooth {
    boolean isEnabled();              // 1
    int getState();                   // 2
    boolean enable();                 // 3
    boolean enableNoAutoConnect();    // 4
    boolean disable();                // 5
    String getAddress();              // 6
}
```

因此代码里要加版本闸门：

```java
if (Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT <= 27) {
    // 才走 AIDL
}
```

## 构建（无 Gradle）

顺序：`aapt2 compile` → `aapt2 link --java`（生成 R.java）→ `aidl` → `ecj` → `d8` → `zipalign` → `apksigner`。

两个必须记住的点：

- `aapt2` 和 `aidl` **不认中文路径**，工程要先复制到纯英文目录（如 `C:\btmac2_build`）再编译。
- `aapt2 link` 必须带 `--java <dir>`，否则 R 无法解析。
- `aidl` 一次只喂一个输入文件，多文件要循环调用；参数写 `--lang=java -I<jar> -I<aidl根> -o<out>`。

## 车机适配要点

- 提供 `layout-land`：左侧大字读数、右侧详情、底部 56dp 大按钮，适配 1024×600 / 1280×720。
- `FLAG_KEEP_SCREEN_ON` 常亮，方便抄地址。
- 详情里打印机型、API、屏幕分辨率与 dpi，便于远程判断。
- v1 + v2 双签，兼容 4.4 老系统的校验方式。

## 产物

本仓库即成品：`蓝牙MAC.apk`（约 29 KB，`com.mingyang.btmac2`），源码在 `src/`、`aidl/`、`res/`，构建脚本 `build.ps1`。
