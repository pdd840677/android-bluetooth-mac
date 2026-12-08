# 参与改进

这是个很小的工具，欢迎直接提 Issue 或 PR。

## 反馈问题时

请按 Issue 模板填写，重点是**六个通道的检测结果**——它能直接区分「系统限制」和「代码问题」。Android 9 以上未 root 读不到地址是系统行为，不算 bug。

## 改代码时

- 保持零依赖：不引入 AndroidX、Gradle、第三方库，编译只用 `build.ps1` 里的便携工具链。
- 不要引入联网、统计、权限滥用；本应用不需要 INTERNET 权限。
- 新增读取通道时，务必说明它适用的 Android 版本区间，并在代码里加版本闸门。
- 改 AIDL 时，方法顺序必须与目标系统版本的 AOSP `IBluetooth.aidl` 逐位一致，否则事务码会错位。

## 构建验证

```powershell
pwsh -File .\build.ps1
```

要求能一路跑到 `apksigner verify` 通过。注意 `aapt2` 和 `aidl` 不认中文路径，脚本会自动复制到 `C:\btmac2_build`。
