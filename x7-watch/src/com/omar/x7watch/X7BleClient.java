package com.omar.x7watch;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Calendar;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;

public class X7BleClient {

    public static final String DEFAULT_MAC = "CF:E1:0A:5F:17:B9";

    public static final UUID NUS_SERVICE_UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e");
    public static final UUID NUS_RX_UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e");
    public static final UUID NUS_TX_UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e");
    public static final UUID CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    public static final UUID BATTERY_SERVICE_UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb");
    public static final UUID BATTERY_LEVEL_UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb");

    public enum State {
        DISCONNECTED,
        CONNECTING,
        READY,
        ERROR
    }

    public interface Listener {
        void onStateChanged(State state, String message);
        void onLog(String line);
    }

    private final Context context;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Queue<byte[]> writeQueue = new ArrayDeque<>();

    private BluetoothAdapter adapter;
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic rxChar;
    private BluetoothGattCharacteristic txChar;
    private BluetoothGattCharacteristic batteryChar;
    private boolean writing = false;
    private boolean scanning = false;
    private int currentMtu = 23;

    private final Runnable stopScanRunnable = this::stopScan;
    private final Runnable fallbackAdvanceRunnable = () -> {
        writing = false;
        processWriteQueue();
    };

    public X7BleClient(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        try {
            BluetoothManager mgr = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
            if (mgr != null) {
                this.adapter = mgr.getAdapter();
            }
        } catch (Throwable ignored) {}
    }

    public boolean isBluetoothEnabled() {
        return adapter != null && adapter.isEnabled();
    }

    public boolean isReady() {
        return gatt != null && rxChar != null;
    }

    public void connectByMacOrScan(String macInput) {
        if (adapter == null) {
            setState(State.ERROR, "الجهاز لا يدعم البلوتوث");
            return;
        }
        if (!adapter.isEnabled()) {
            setState(State.ERROR, "افتح البلوتوث الأول");
            return;
        }

        disconnect();

        String mac = macInput == null ? "" : macInput.trim().toUpperCase();
        // 1. Try bonded device named X7 first if user didn't change MAC or exact MAC matches
        try {
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded != null) {
                for (BluetoothDevice d : bonded) {
                    String name = safeName(d);
                    if ((!mac.isEmpty() && mac.equalsIgnoreCase(d.getAddress()))
                            || name.toUpperCase().contains("X7")) {
                        log("Found bonded watch: " + name + " (" + d.getAddress() + ")");
                        connectDevice(d);
                        return;
                    }
                }
            }
        } catch (SecurityException se) {
            setState(State.ERROR, "اسمح بصلاحية البلوتوث الأول");
            return;
        }

        // 2. Try direct MAC connect
        if (!mac.isEmpty() && BluetoothAdapter.checkBluetoothAddress(mac)) {
            try {
                BluetoothDevice device = adapter.getRemoteDevice(mac);
                log("Direct BLE connect to " + mac);
                connectDevice(device);
                return;
            } catch (Exception e) {
                log("Direct MAC error: " + e.getMessage());
            }
        }

        // 3. Fallback: BLE scan for X7
        startScanForX7();
    }

    public void startScanForX7() {
        if (adapter == null || !adapter.isEnabled()) {
            setState(State.ERROR, "افتح البلوتوث الأول");
            return;
        }
        stopScan();
        disconnect();
        try {
            scanner = adapter.getBluetoothLeScanner();
            if (scanner == null) {
                setState(State.ERROR, "BLE Scanner غير متاح");
                return;
            }
            scanning = true;
            setState(State.CONNECTING, "بيدوّر على ساعة X7 Plus...");
            log("Starting BLE scan for X7...");
            scanner.startScan(scanCallback);
            mainHandler.postDelayed(stopScanRunnable, 12000L);
        } catch (SecurityException se) {
            setState(State.ERROR, "صلاحية البحث عن بلوتوث مرفوضة");
        } catch (Throwable t) {
            setState(State.ERROR, "خطأ في البحث: " + t.getMessage());
        }
    }

    private void stopScan() {
        mainHandler.removeCallbacks(stopScanRunnable);
        if (scanning && scanner != null) {
            try {
                scanner.stopScan(scanCallback);
            } catch (Throwable ignored) {}
        }
        scanning = false;
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            BluetoothDevice dev = result.getDevice();
            if (dev == null) return;
            String name = safeName(dev);
            String addr = dev.getAddress();
            if (name.toUpperCase().contains("X7") || DEFAULT_MAC.equalsIgnoreCase(addr)) {
                log("Scan matched: " + name + " (" + addr + ") RSSI=" + result.getRssi());
                stopScan();
                connectDevice(dev);
            }
        }

        @Override
        public void onScanFailed(int errorCode) {
            scanning = false;
            setState(State.ERROR, "فشل البحث عن الساعة (كود " + errorCode + ")");
        }
    };

    private void connectDevice(BluetoothDevice device) {
        stopScan();
        setState(State.CONNECTING, "جاري الاتصال بـ " + safeName(device) + "...");
        try {
            gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
        } catch (SecurityException se) {
            setState(State.ERROR, "صلاحية الاتصال بالبلوتوث مرفوضة");
        } catch (Throwable t) {
            setState(State.ERROR, "خطأ اتصال: " + t.getMessage());
        }
    }

    public void disconnect() {
        stopScan();
        mainHandler.removeCallbacks(fallbackAdvanceRunnable);
        writeQueue.clear();
        writing = false;
        rxChar = null;
        txChar = null;
        batteryChar = null;
        BluetoothGatt g = gatt;
        gatt = null;
        if (g != null) {
            try { g.disconnect(); } catch (Throwable ignored) {}
            try { g.close(); } catch (Throwable ignored) {}
        }
        setState(State.DISCONNECTED, "غير متصل");
    }

    public void sendFindWatch() {
        byte[] pkt = new byte[]{(byte) 0xAB, 0x00, 0x03, (byte) 0xFF, 0x71, (byte) 0x80};
        log("TX Find Watch -> " + toHex(pkt));
        enqueueRaw(pkt);
    }

    public void sendNotification(int appType, String text) {
        if (text == null || text.trim().isEmpty()) {
            log("Empty message ignored");
            return;
        }
        byte[] msgBytes = text.trim().getBytes(StandardCharsets.UTF_8);
        if (msgBytes.length > 120) {
            byte[] trimmed = new byte[120];
            System.arraycopy(msgBytes, 0, trimmed, 0, 120);
            msgBytes = trimmed;
        }
        int lenField = 5 + msgBytes.length;
        byte[] full = new byte[3 + lenField];
        full[0] = (byte) 0xAB;
        full[1] = (byte) ((lenField >> 8) & 0xFF);
        full[2] = (byte) (lenField & 0xFF);
        full[3] = (byte) 0xFF;
        full[4] = 0x72;
        full[5] = (byte) 0x80;
        full[6] = (byte) (appType & 0xFF);
        full[7] = 0x02;
        System.arraycopy(msgBytes, 0, full, 8, msgBytes.length);

        log("TX Notif (type=" + appType + ", " + full.length + "B) -> " + toHex(full));
        enqueueChunked(full);
    }

    public void syncTime() {
        Calendar c = Calendar.getInstance();
        int year = c.get(Calendar.YEAR);
        int month = c.get(Calendar.MONTH) + 1;
        int day = c.get(Calendar.DAY_OF_MONTH);
        int hour = c.get(Calendar.HOUR_OF_DAY);
        int min = c.get(Calendar.MINUTE);
        int sec = c.get(Calendar.SECOND);

        byte[] pkt = new byte[]{
                (byte) 0xAB, 0x00, 0x0B, (byte) 0xFF, (byte) 0x93, (byte) 0x80, 0x00,
                (byte) ((year >> 8) & 0xFF), (byte) (year & 0xFF),
                (byte) month, (byte) day, (byte) hour, (byte) min, (byte) sec
        };
        log("TX Sync Time -> " + toHex(pkt));
        enqueueRaw(pkt);
    }

    public void requestBattery() {
        byte[] pkt = new byte[]{(byte) 0xAB, 0x00, 0x03, (byte) 0xFF, (byte) 0x91, (byte) 0x80};
        log("TX Battery Req -> " + toHex(pkt));
        enqueueRaw(pkt);

        if (gatt != null && batteryChar != null) {
            try {
                gatt.readCharacteristic(batteryChar);
                log("Reading standard battery 0x2A19...");
            } catch (SecurityException se) {
                log("Battery read denied: " + se.getMessage());
            }
        }
    }

    private void enqueueChunked(byte[] full) {
        int maxPayload = Math.max(20, currentMtu - 3);
        if (full.length <= maxPayload) {
            enqueueRaw(full);
            return;
        }
        int offset = 0;
        byte[] first = new byte[20];
        System.arraycopy(full, 0, first, 0, 20);
        writeQueue.add(first);
        offset = 20;

        int seq = 0;
        while (offset < full.length) {
            int rem = full.length - offset;
            int take = Math.min(19, rem);
            byte[] chunk = new byte[1 + take];
            chunk[0] = (byte) (seq & 0xFF);
            System.arraycopy(full, offset, chunk, 1, take);
            writeQueue.add(chunk);
            offset += take;
            seq++;
        }
        processWriteQueue();
    }

    private void enqueueRaw(byte[] data) {
        if (!isReady()) {
            setState(State.ERROR, "الساعة مش متصلة — اضغط اتصال الأول");
            return;
        }
        writeQueue.add(data);
        processWriteQueue();
    }

    private synchronized void processWriteQueue() {
        if (writing || writeQueue.isEmpty()) return;
        BluetoothGatt g = gatt;
        BluetoothGattCharacteristic ch = rxChar;
        if (g == null || ch == null) {
            writeQueue.clear();
            return;
        }
        byte[] next = writeQueue.poll();
        if (next == null) return;

        writing = true;
        int props = ch.getProperties();
        int writeType = ((props & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0)
                ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;

        boolean started = false;
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                int code = g.writeCharacteristic(ch, next, writeType);
                started = (code == 0);
            } else {
                ch.setWriteType(writeType);
                ch.setValue(next);
                started = g.writeCharacteristic(ch);
            }
            log("Write (" + next.length + "B, type=" + writeType + ") started=" + started);
        } catch (SecurityException se) {
            log("Write denied: " + se.getMessage());
        } catch (Throwable t) {
            log("Write error: " + t.getMessage());
        }

        mainHandler.removeCallbacks(fallbackAdvanceRunnable);
        mainHandler.postDelayed(fallbackAdvanceRunnable, started ? 220L : 80L);
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            log("ConnState status=" + status + " newState=" + newState);
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                setState(State.CONNECTING, "اتصلت — جاري قراءة خدمات الساعة...");
                try {
                    g.requestMtu(247);
                } catch (Throwable ignored) {}
                mainHandler.postDelayed(() -> {
                    try {
                        if (gatt != null) gatt.discoverServices();
                    } catch (SecurityException se) {
                        setState(State.ERROR, "صلاحية البلوتوث مرفوضة");
                    }
                }, 400L);
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                rxChar = null;
                txChar = null;
                batteryChar = null;
                setState(State.DISCONNECTED, "انفصلت الساعة (status=" + status + ")");
            }
        }

        @Override
        public void onMtuChanged(BluetoothGatt g, int mtu, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                currentMtu = mtu;
            }
            log("MTU changed: " + mtu + " status=" + status);
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            log("Services discovered status=" + status);
            if (status != BluetoothGatt.GATT_SUCCESS) {
                setState(State.ERROR, "فشل قراءة خدمات الساعة (" + status + ")");
                return;
            }

            for (BluetoothGattService svc : g.getServices()) {
                log("SVC: " + svc.getUuid());
                for (BluetoothGattCharacteristic ch : svc.getCharacteristics()) {
                    log("  CHR: " + ch.getUuid() + " props=" + ch.getProperties());
                }
            }

            BluetoothGattService nus = g.getService(NUS_SERVICE_UUID);
            if (nus != null) {
                rxChar = nus.getCharacteristic(NUS_RX_UUID);
                txChar = nus.getCharacteristic(NUS_TX_UUID);
            }
            BluetoothGattService batSvc = g.getService(BATTERY_SERVICE_UUID);
            if (batSvc != null) {
                batteryChar = batSvc.getCharacteristic(BATTERY_LEVEL_UUID);
            }

            if (txChar != null) {
                enableNotify(g, txChar);
            }

            if (rxChar != null) {
                setState(State.READY, "متصل وجاهز بـ X7 Plus");
            } else {
                setState(State.ERROR, "لم يتم العثور على RX (6E400002)");
            }
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic ch, int status) {
            mainHandler.removeCallbacks(fallbackAdvanceRunnable);
            log("Write done status=" + status);
            writing = false;
            processWriteQueue();
        }

        @Override
        public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic ch, byte[] value, int status) {
            handleCharRead(ch.getUuid(), value, status);
        }

        @Override
        @SuppressWarnings("deprecation")
        public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic ch, int status) {
            if (Build.VERSION.SDK_INT < 33) {
                handleCharRead(ch.getUuid(), ch.getValue(), status);
            }
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic ch, byte[] value) {
            handleTxNotify(value);
        }

        @Override
        @SuppressWarnings("deprecation")
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic ch) {
            if (Build.VERSION.SDK_INT < 33) {
                handleTxNotify(ch.getValue());
            }
        }
    };

    private void enableNotify(BluetoothGatt g, BluetoothGattCharacteristic ch) {
        try {
            boolean ok = g.setCharacteristicNotification(ch, true);
            BluetoothGattDescriptor cccd = ch.getDescriptor(CCCD_UUID);
            if (cccd != null) {
                if (Build.VERSION.SDK_INT >= 33) {
                    int r = g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    log("TX Notify enabled=" + ok + " CCCD code=" + r);
                } else {
                    cccd.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    boolean wr = g.writeDescriptor(cccd);
                    log("TX Notify enabled=" + ok + " CCCD=" + wr);
                }
            } else {
                log("TX Notify enabled=" + ok + " (no CCCD)");
            }
        } catch (SecurityException se) {
            log("Notify error: " + se.getMessage());
        }
    }

    private void handleCharRead(UUID uuid, byte[] value, int status) {
        if (value == null) return;
        if (BATTERY_LEVEL_UUID.equals(uuid) && value.length > 0 && status == BluetoothGatt.GATT_SUCCESS) {
            int pct = value[0] & 0xFF;
            log("Battery Level (0x2A19): " + pct + "%");
        } else {
            log("RX Read " + uuid + " status=" + status + ": " + toHex(value));
        }
    }

    private void handleTxNotify(byte[] value) {
        if (value == null || value.length == 0) return;
        log("RX NOTIFY (" + value.length + "B): " + toHex(value));
    }

    private String safeName(BluetoothDevice dev) {
        try {
            String n = dev.getName();
            return (n != null && !n.isEmpty()) ? n : dev.getAddress();
        } catch (SecurityException se) {
            return dev.getAddress();
        }
    }

    private void setState(State state, String message) {
        log("STATE: " + message);
        mainHandler.post(() -> {
            if (listener != null) listener.onStateChanged(state, message);
        });
    }

    private void log(String msg) {
        mainHandler.post(() -> {
            if (listener != null) listener.onLog(msg);
        });
    }

    private static String toHex(byte[] data) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < data.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(String.format("%02X", data[i] & 0xFF));
        }
        return sb.toString();
    }
}
