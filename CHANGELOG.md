# 更新记录

## v1.0.0 — 2026-12-08

首个公开版本。

**功能**

- 显示本机蓝牙适配器 MAC 地址，六条通道逐条检测并标记来源：
  1. `BluetoothAdapter.getAddress()`
  2. `Settings.Secure["bluetooth_address"]`
  3. 蓝牙服务 AIDL（`ServiceManager` → `bluetooth_manager` → `registerAdapter` → `getAddress`）
  4. sysfs 节点 `/sys/class/bluetooth/hci0/address`
  5. 蓝牙网卡硬件地址
  6. Root（`su -c`）
- 自动识别 `02:00:00:00:00:00` 伪装值，不把它当真实地址。
- 一键复制、长按选中地址。

**车机适配**

- 横屏双栏版式（`layout-land`），36sp 大字读数、56dp 大按钮。
- 竖屏单栏版式。
- 界面常亮，方便抄写地址。
- 详情区显示机型、API、屏幕分辨率与 dpi。

**兼容性**

- Android 4.4 ~ 13+（minSdk 19 / targetSdk 33）。
- v1 + v2 双签名，4.4 老系统不会「解析包出错」。

**已知限制**

- Android 9 及以上未 root 设备通常读不到真实地址，属系统限制。
- AIDL 通道只在 Android 6.0 ~ 8.1 启用，9.0 起 AIDL 布局变动，强行适配易错位。
