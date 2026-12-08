# 蓝牙 MAC 读取器（车机版）

[![Release](https://img.shields.io/github/v/release/pdd840677/android-bluetooth-mac?sort=semver)](https://github.com/pdd840677/android-bluetooth-mac/releases)
[![License](https://img.shields.io/github/license/pdd840677/android-bluetooth-mac)](LICENSE)
[![Android](https://img.shields.io/badge/Android-4.4%2B-brightgreen)](https://developer.android.com)
[![APK](https://img.shields.io/badge/APK-29%20KB-blue)](蓝牙MAC.apk)

一个极简的安卓应用：显示本机蓝牙适配器的 MAC 地址，专门针对**车机大屏**做了横屏双栏布局和常亮处理。

- 包名：`com.mingyang.btmac2`
- 版本：1.0（versionCode 1）
- 兼容：Android 4.4 ~ 13+（minSdk 19 / targetSdk 33）
- 体积：约 29 KB
- 已签名 APK：[蓝牙MAC.apk](蓝牙MAC.apk)｜[Releases 页面](https://github.com/pdd840677/android-bluetooth-mac/releases)（推荐从 Release 下载，带版本记录）

## 为什么需要多通道读取

Android 6.0（Marshmallow）起，谷歌加了 `LOCAL_MAC_ADDRESS` 保护，普通应用调用 `BluetoothAdapter.getAddress()` 只会拿到固定的伪装值：

```
02:00:00:00:00:00
```

所以这个应用按系统版本依次尝试 6 条通道，并逐条显示结果，方便判断到底哪条在本机可用。

| 通道 | 方式 | 适用版本 | 是否需要 root |
| --- | --- | --- | --- |
| ① | `BluetoothAdapter.getAddress()` | 4.4 ~ 5.x 直接返回真实地址；6.0+ 返回伪装值 | 否 |
| ② | `Settings.Secure["bluetooth_address"]` | 部分定制 ROM 写入过该字段 | 否 |
| ③ | 蓝牙服务 AIDL：`ServiceManager` → `bluetooth_manager` → `registerAdapter()` → `IBluetooth.getAddress()` | 6.0 ~ 8.1 | 否 |
| ④ | sysfs 节点 `/sys/class/bluetooth/hci0/address` | 全版本 | **是** |
| ⑤ | 蓝牙网卡（`bt-pan` / `pan` 等）硬件地址 | 全版本 | 否 |
| ⑥ | `su -c` 执行 ④ + ② | 全版本 | **是** |

### 通道 ③ 的关键点

AIDL 是按**方法声明顺序**生成事务码（transaction code）的，自定义的 `.aidl` 必须与系统里 `android.bluetooth.IBluetooth` 的方法顺序**逐位对齐**，否则会调到别的方法上（轻则报错，重则让蓝牙服务异常）。

本项目 `aidl/android/bluetooth/IBluetooth.aidl` 的顺序取自 AOSP：

```aidl
interface IBluetooth {
    boolean isEnabled();              // 1
    int getState();                   // 2
    boolean enable();                 // 3
    boolean enableNoAutoConnect();    // 4
    boolean disable();                // 5
    String getAddress();              // 6  ← 要的就是这个
}
```

`isEnabled / getState / enable / enableNoAutoConnect / disable / getAddress` 这个前六位顺序在 AOSP **6.0、7.1、8.0、8.1** 上完全一致，所以代码里限定只在这些版本走通道 ③：

```java
if (Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT <= 27) {
    // 走 AIDL
}
```

Android 9 以后 AIDL 布局变动，重写容易错位，故直接跳过，改由 ④ / ⑥ 兜底。

## 车机适配

- `res/layout-land/main.xml`：横屏双栏，左侧 36sp 大字读数，右侧检测详情，底部 56dp 大按钮，适合 1024×600 / 1280×720 车机屏远距离点按。
- `res/layout/main.xml`：竖屏单栏版式。
- `FLAG_KEEP_SCREEN_ON`：界面常亮，方便抄写地址。
- 详情区显示机型、系统版本、屏幕分辨率与 dpi，便于反馈问题。

## 安装

1. 把 `蓝牙MAC.apk` 拷到 U 盘，插到车机。
2. 用车的文件管理器（或 ES 文件浏览器、小白文件管理器）打开安装。
3. 若提示禁止安装，在设置里打开「允许未知来源」。
4. v1 + v2 双签，Android 4.4 老系统走 v1 校验，不会出现「解析包出错」。

## 从源码构建

无需 Gradle / Android Studio，只用便携工具链（build-tools 34 + android-33 平台包 + ecj + JRE 17）：

```powershell
pwsh -File .\build.ps1
```

脚本做六件事：`aapt2 compile` → `aapt2 link`（带 `--java` 生成 R.java）→ `aidl` 生成接口 → `ecj` 编译 → `d8` 转 dex → `zipalign` + `apksigner` 签名。

注意两点：`aapt2` 与 `aidl` **不认中文路径**，脚本会先把工程复制到 `C:\btmac2_build` 再编译；签名需要 `release.keystore`（本仓库未附带，请自行用 `keytool` 生成并把 `build.ps1` 中的密码改成自己的）。

```powershell
keytool -genkeypair -v -keystore release.keystore -alias btmac `
  -keyalg RSA -keysize 2048 -validity 10000 `
  -storepass 你的密码 -keypass 你的密码 `
  -dname "CN=YourName, O=YourOrg, C=CN"
```

## 已知限制

- Android 9 及以上、且未 root 的设备，大概率读不到真实地址，这是系统层面的限制，不是应用 bug。
- 这类设备可查看「设置 → 关于手机 → 状态信息 → 蓝牙地址」，或用 root 读取 sysfs。
- 本应用不做任何上传、联网行为，不申请网络权限。

## 致谢

通道 ③ 的思路来自 GitHub 上的 [scofieldhsu/AndroidGetBluetoothMacAddress](https://github.com/scofieldhsu/AndroidGetBluetoothMacAddress)；本项目在其基础上补充了版本边界判断、多通道兜底、车机横屏布局与 root 读取。

## 许可

MIT
