package com.mingyang.btmac2;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.IBluetooth;
import android.bluetooth.IBluetoothManager;
import android.bluetooth.IBluetoothManagerCallback;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.RemoteException;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    private static final String FAKE = "02:00:00:00:00:00";
    private static final int REQ_PERM = 100;
    private static final Pattern MAC = Pattern.compile("([0-9A-Fa-f]{2}(:[0-9A-Fa-f]{2}){5})");

    private TextView tvMac, tvSource, tvDetail, btnRoot;
    private String mac = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main);

        // 车机常亮，方便查看/抄写地址
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        tvMac = (TextView) findViewById(R.id.tvMac);
        tvSource = (TextView) findViewById(R.id.tvSource);
        tvDetail = (TextView) findViewById(R.id.tvDetail);
        btnRoot = (TextView) findViewById(R.id.btnRoot);

        findViewById(R.id.btnRefresh).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { readAsync(); }
        });

        findViewById(R.id.btnCopy).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { copyMac(); }
        });

        btnRoot.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { readByRoot(); }
        });

        if (!hasPermission()) {
            if (Build.VERSION.SDK_INT >= 31) {
                requestPermissions(new String[]{
                        Manifest.permission.BLUETOOTH_CONNECT,
                        Manifest.permission.BLUETOOTH_SCAN}, REQ_PERM);
            }
        } else {
            readAsync();
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        readAsync();
    }

    private boolean hasPermission() {
        return Build.VERSION.SDK_INT < 31
                || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    // ---------------- 读取 ----------------

    private void readAsync() {
        tvMac.setText("读取中…");
        tvSource.setText("—");
        btnRoot.setVisibility(View.GONE);
        new Thread(new Runnable() {
            @Override public void run() {
                final StringBuilder detail = new StringBuilder();
                final String[] found = new String[2]; // [地址, 来源]

                BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                if (adapter == null) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            tvMac.setText("本机无蓝牙");
                            tvSource.setText("BluetoothAdapter.getDefaultAdapter() 返回 null");
                        }
                    });
                    return;
                }

                // ① 官方 API
                String v1 = null;
                try {
                    v1 = adapter.getAddress();
                    detail.append("① 官方接口：").append(v1).append("\n");
                    take(found, v1, "官方接口 getAddress()");
                } catch (Throwable t) {
                    detail.append("① 官方接口：失败（").append(t.getClass().getSimpleName()).append("）\n");
                }

                // ② 系统设置
                try {
                    String v2 = Settings.Secure.getString(getContentResolver(), "bluetooth_address");
                    detail.append("② 系统设置：").append(empty(v2, "无此字段")).append("\n");
                    take(found, v2, "系统设置 Settings.Secure");
                } catch (Throwable t) {
                    detail.append("② 系统设置：被拒绝\n");
                }

                // ③ 蓝牙服务接口（GitHub 方案，仅 Android 6~8.1 事务码可靠）
                if (Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT <= 27) {
                    try {
                        String v3 = readViaService();
                        detail.append("③ 蓝牙服务：").append(empty(v3, "返回空")).append("\n");
                        take(found, v3, "蓝牙服务 IBluetooth");
                    } catch (Throwable t) {
                        detail.append("③ 蓝牙服务：失败（").append(t.getClass().getSimpleName()).append("）\n");
                    }
                } else {
                    detail.append("③ 蓝牙服务：本版本跳过（仅 6.0~8.1 有效）\n");
                }

                // ④ 系统节点
                String v4 = null;
                for (String p : new String[]{"/sys/class/bluetooth/hci0/address",
                        "/sys/devices/virtual/bluetooth/hci0/address"}) {
                    v4 = readFile(p);
                    if (v4 != null && v4.length() > 0) break;
                }
                detail.append("④ 系统节点：").append(empty(v4, "无权限（需 root）")).append("\n");
                take(found, v4, "系统节点 sysfs");

                // ⑤ 网卡
                String v5 = null;
                try {
                    for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                        String n = nif.getName().toLowerCase();
                        if (n.contains("bt") || n.contains("pan")) {
                            byte[] hw = nif.getHardwareAddress();
                            if (hw != null && hw.length == 6) {
                                v5 = format(hw);
                                break;
                            }
                        }
                    }
                } catch (Throwable ignore) {
                }
                detail.append("⑤ 蓝牙网卡：").append(empty(v5, "未找到")).append("\n");
                take(found, v5, "网卡硬件地址");

                final String state = adapter.isEnabled() ? "蓝牙已开启" : "蓝牙未开启";
                final String model = Build.MANUFACTURER + " " + Build.MODEL
                        + "\nAndroid " + Build.VERSION.RELEASE
                        + "（API " + Build.VERSION.SDK_INT + "）"
                        + "\n屏幕 " + getResources().getDisplayMetrics().widthPixels
                        + "×" + getResources().getDisplayMetrics().heightPixels
                        + " · " + getResources().getDisplayMetrics().densityDpi + "dpi";

                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (found[0] != null) {
                            mac = found[0];
                            tvMac.setText(mac);
                            tvSource.setText("来源：" + found[1]);
                            btnRoot.setVisibility(View.GONE);
                        } else {
                            mac = "";
                            tvMac.setText("未读取到");
                            tvSource.setText(state + " · 系统已限制 MAC 读取");
                            btnRoot.setVisibility(View.VISIBLE);
                        }
                        tvDetail.setText(detail.toString().trim() + "\n\n" + model);
                    }
                });
            }
        }).start();
    }

    /** 记录第一个非伪装值 */
    private void take(String[] found, String value, String source) {
        if (found[0] != null || value == null) return;
        Matcher m = MAC.matcher(value);
        if (m.find()) {
            String v = m.group(1).toUpperCase();
            if (!FAKE.equals(v)) {
                found[0] = v;
                found[1] = source;
            }
        }
    }

    private String readViaService() throws Exception {
        Class<?> sm = Class.forName("android.os.ServiceManager");
        Method getService = sm.getDeclaredMethod("getService", String.class);
        getService.setAccessible(true);
        IBinder binder = (IBinder) getService.invoke(null, "bluetooth_manager");
        if (binder == null) throw new IllegalStateException("无 bluetooth_manager 服务");

        IBluetoothManager manager = IBluetoothManager.Stub.asInterface(binder);
        IBluetoothManagerCallback callback = new IBluetoothManagerCallback.Stub() {
            @Override public void onBluetoothServiceUp(IBluetooth service) throws RemoteException { }
            @Override public void onBluetoothServiceDown() throws RemoteException { }
            @Override public void onBrEdrDown() throws RemoteException { }
        };
        IBluetooth service = manager.registerAdapter(callback);
        if (service == null) throw new IllegalStateException("registerAdapter 返回空");
        try {
            return service.getAddress();
        } finally {
            try { manager.unregisterAdapter(callback); } catch (Throwable ignore) { }
        }
    }

    // ---------------- Root ----------------

    private void readByRoot() {
        btnRoot.setEnabled(false);
        btnRoot.setText("正在请求 root…");
        new Thread(new Runnable() {
            @Override public void run() {
                String result = null;
                try {
                    Process p = Runtime.getRuntime().exec(new String[]{"su", "-c",
                            "cat /sys/class/bluetooth/hci0/address 2>/dev/null; " +
                                    "settings get secure bluetooth_address 2>/dev/null"});
                    BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()));
                    String line;
                    StringBuilder sb = new StringBuilder();
                    while ((line = br.readLine()) != null) sb.append(line).append("\n");
                    br.close();
                    p.waitFor();
                    Matcher m = MAC.matcher(sb.toString());
                    while (m.find()) {
                        String v = m.group(1).toUpperCase();
                        if (!FAKE.equals(v)) { result = v; break; }
                    }
                } catch (Throwable ignore) {
                }
                final String r = result;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        btnRoot.setEnabled(true);
                        btnRoot.setText("都读不到？用 Root 读取");
                        if (r != null) {
                            mac = r;
                            tvMac.setText(r);
                            tvSource.setText("来源：Root 读取 sysfs");
                            btnRoot.setVisibility(View.GONE);
                        } else {
                            Toast.makeText(MainActivity.this, "Root 也没读到（可能未授权 root）",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        }).start();
    }

    private void copyMac() {
        if (mac == null || mac.length() == 0) {
            Toast.makeText(this, "还没有地址", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("蓝牙MAC", mac));
        Toast.makeText(this, "已复制：" + mac, Toast.LENGTH_SHORT).show();
    }

    // ---------------- 工具 ----------------

    private String readFile(String path) {
        File f = new File(path);
        if (!f.exists()) return null;
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader(f));
            String s = br.readLine();
            return s == null ? null : s.trim();
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (br != null) br.close(); } catch (Throwable ignore) { }
        }
    }

    private String format(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < b.length; i++) {
            if (i > 0) sb.append(':');
            sb.append(String.format("%02X", b[i]));
        }
        return sb.toString();
    }

    private static String empty(String s, String def) {
        return (s == null || s.trim().length() == 0) ? def : s;
    }
}