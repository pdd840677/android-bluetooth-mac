// 自定义 AIDL：方法顺序必须与系统 android.bluetooth 接口一致，
// 否则事务码错位会调用到别的方法。以下顺序取自 AOSP 6.0 / 7.1 / 8.0 / 8.1 的 IBluetooth.aidl。
package android.bluetooth;

interface IBluetooth {
    boolean isEnabled();              // 1
    int getState();                   // 2
    boolean enable();                 // 3
    boolean enableNoAutoConnect();    // 4
    boolean disable();                // 5
    String getAddress();              // 6
}