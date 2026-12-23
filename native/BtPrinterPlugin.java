package com.albakali.shop;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.os.Build;
import android.util.Base64;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import java.io.OutputStream;
import java.util.UUID;

// طباعة على طابعات البلوتوث الحرارية (SPP) بإرسال بايتات ESC/POS كما هي
@CapacitorPlugin(name = "BtPrinter", permissions = { @Permission(alias = "bt", strings = { Manifest.permission.BLUETOOTH_CONNECT }) })
public class BtPrinterPlugin extends Plugin {
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    private boolean needPerm() {
        return Build.VERSION.SDK_INT >= 31 && getPermissionState("bt") != PermissionState.GRANTED;
    }

    @PluginMethod
    public void list(PluginCall call) {
        if (needPerm()) { requestPermissionForAlias("bt", call, "permCb"); return; }
        doList(call);
    }

    @PluginMethod
    public void print(PluginCall call) {
        if (needPerm()) { requestPermissionForAlias("bt", call, "permCb"); return; }
        doPrint(call);
    }

    @PermissionCallback
    private void permCb(PluginCall call) {
        if (getPermissionState("bt") != PermissionState.GRANTED) { call.reject("permission denied"); return; }
        if ("list".equals(call.getMethodName())) doList(call); else doPrint(call);
    }

    @SuppressLint("MissingPermission")
    private void doList(PluginCall call) {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null) { call.reject("no bluetooth"); return; }
        if (!a.isEnabled()) { call.reject("bluetooth off"); return; }
        JSArray arr = new JSArray();
        for (BluetoothDevice d : a.getBondedDevices()) {
            JSObject o = new JSObject();
            o.put("name", d.getName());
            o.put("address", d.getAddress());
            arr.put(o);
        }
        JSObject r = new JSObject();
        r.put("devices", arr);
        call.resolve(r);
    }

    @SuppressLint("MissingPermission")
    private void doPrint(final PluginCall call) {
        final String addr = call.getString("address");
        final String b64 = call.getString("data");
        if (addr == null || b64 == null) { call.reject("missing address or data"); return; }
        final byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
        new Thread(() -> {
            BluetoothSocket s = null;
            try {
                BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
                if (a == null || !a.isEnabled()) { call.reject("bluetooth off"); return; }
                a.cancelDiscovery();
                BluetoothDevice d = a.getRemoteDevice(addr);
                try {
                    s = d.createRfcommSocketToServiceRecord(SPP);
                    s.connect();
                } catch (Exception first) {
                    try { if (s != null) s.close(); } catch (Exception ignored) {}
                    s = (BluetoothSocket) d.getClass().getMethod("createRfcommSocket", int.class).invoke(d, 1);
                    s.connect();
                }
                OutputStream os = s.getOutputStream();
                int off = 0;
                while (off < bytes.length) {
                    int n = Math.min(1024, bytes.length - off);
                    os.write(bytes, off, n);
                    os.flush();
                    off += n;
                    Thread.sleep(15);
                }
                Thread.sleep(500);
                s.close();
                call.resolve();
            } catch (Exception e) {
                try { if (s != null) s.close(); } catch (Exception ignored) {}
                call.reject("print failed: " + e.getMessage());
            }
        }).start();
    }
}
