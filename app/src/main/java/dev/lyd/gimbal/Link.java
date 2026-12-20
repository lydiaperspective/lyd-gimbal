package dev.lyd.gimbal;

import android.app.AlertDialog;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.os.Handler;
import android.widget.ArrayAdapter;
import java.util.*;

final class Link extends BluetoothGattCallback {
    private final Main screen;
    private final Handler ui;
    private BluetoothLeScanner scanner;
    private ScanCallback scan;
    private AlertDialog picker;
    private BluetoothGatt current;
    private BluetoothGattCharacteristic output;
    private int sequence, writeType;
    private boolean busy;
    private final Runnable timeout = () -> close("Bluetooth timed out");

    Link(Main screen, Handler ui) {
        this.screen = screen;
        this.ui = ui;
    }

    private static UUID uuid(String code) {
        return UUID.fromString("0000" + code + "-0000-1000-8000-00805f9b34fb");
    }

    boolean active() { return current != null || scan != null; }
    boolean ready() { return output != null; }

    void search() {
        BluetoothAdapter adapter = screen.getSystemService(BluetoothManager.class).getAdapter();
        if (adapter == null || (scanner = adapter.getBluetoothLeScanner()) == null) {
            close("Turn on Bluetooth first");
            return;
        }
        List<BluetoothDevice> devices = new ArrayList<>();
        ArrayAdapter<String> names = new ArrayAdapter<>(screen, android.R.layout.simple_list_item_1);
        picker = new AlertDialog.Builder(screen).setTitle("Select your Osmo")
            .setAdapter(names, (dialog, i) -> connect(devices.get(i)))
            .setNegativeButton("Cancel", (dialog, i) -> close("Disconnected"))
            .setOnCancelListener(dialog -> close("Disconnected")).show();
        scan = new ScanCallback() {
            public void onScanFailed(int code) {
                if (scan == this) close("Scan failed (" + code + ")");
            }
            public void onScanResult(int type, ScanResult result) {
                if (scan != this || !result.isConnectable()) return;
                BluetoothDevice d = result.getDevice();
                String name = result.getScanRecord() == null ? null : result.getScanRecord().getDeviceName();
                if (name == null) name = d.getName();
                if (devices.contains(d) || name == null ||
                    !name.toLowerCase(Locale.ROOT).matches(".*(osmo|dji|om[ -]?3).*")) return;
                devices.add(d);
                names.add(name + "  ·  " + d.getAddress().substring(12));
            }
        };
        screen.status("Looking for Osmo…");
        ui.postDelayed(timeout, 20000);
        scanner.startScan(scan);
    }

    private void stopScan() {
        if (scan != null) {
            try { scanner.stopScan(scan); } catch (IllegalStateException | SecurityException ignored) {}
            scan = null;
            picker.dismiss();
        }
        ui.removeCallbacks(timeout);
    }

    private void connect(BluetoothDevice device) {
        stopScan();
        current = device.connectGatt(screen, false, this, BluetoothDevice.TRANSPORT_LE);
        if (current == null) { close("Connection failed"); return; }
        screen.status("Connecting…");
        ui.postDelayed(timeout, 15000);
    }

    public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
        ui.post(() -> {
            if (g != current) return;
            if (status != 0 || state != BluetoothProfile.STATE_CONNECTED || !g.discoverServices())
                close("Disconnected (" + status + ")");
        });
    }

    public void onServicesDiscovered(BluetoothGatt g, int status) {
        ui.post(() -> {
            if (g != current) return;
            BluetoothGattService service = g.getService(uuid("fff0"));
            BluetoothGattCharacteristic c = service == null ? null : service.getCharacteristic(uuid("fff5"));
            if (status != 0 || c == null || (c.getProperties() & 12) == 0) {
                close("No writable Osmo channel");
                return;
            }
            // A complete step requires 21 payload bytes plus the ATT header.
            if (!g.requestMtu(64)) close("Cannot negotiate Bluetooth packet size");
        });
    }

    public void onMtuChanged(BluetoothGatt g, int mtu, int status) {
        ui.post(() -> {
            if (g != current) return;
            if (status != 0 || mtu < 24 || g.getService(uuid("fff0")) == null) {
                close("Osmo requires a larger Bluetooth packet");
                return;
            }
            output = g.getService(uuid("fff0")).getCharacteristic(uuid("fff5"));
            if (output == null) { close("Missing Osmo channel"); return; }
            writeType = (output.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
            ui.removeCallbacks(timeout);
            screen.status("Connected · Check arrow directions");
        });
    }

    void move(int yaw, int pitch) {
        if (!ready() || busy || (yaw == 0 && pitch == 0)) return;
        busy = true;
        ui.postDelayed(timeout, 2000);
        if (current.writeCharacteristic(output, Motion.step(++sequence, yaw, pitch), writeType) != 0)
            close("Bluetooth write rejected");
    }

    public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
        ui.post(() -> {
            if (g != current) return;
            busy = false;
            ui.removeCallbacks(timeout);
            if (status != 0) close("Write failed (" + status + ")");
        });
    }

    void close(String reason) {
        stopScan();
        output = null;
        busy = false;
        if (current != null) {
            current.close();
            current = null;
        }
        screen.status(reason);
    }
}
