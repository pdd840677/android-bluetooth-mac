package android.bluetooth;

import android.bluetooth.IBluetooth;
import android.bluetooth.IBluetoothManagerCallback;

// 只取前两个方法，事务码与 AOSP 6.0~8.1 一致（registerAdapter = 1, unregisterAdapter = 2）
interface IBluetoothManager {
    IBluetooth registerAdapter(in IBluetoothManagerCallback callback);   // 1
    void unregisterAdapter(in IBluetoothManagerCallback callback);       // 2
}