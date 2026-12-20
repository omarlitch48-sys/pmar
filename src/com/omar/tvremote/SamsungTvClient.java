package com.omar.tvremote;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

public class SamsungTvClient {

    public enum Status {
        DISCONNECTED,
        CONNECTING,
        WAITING_ALLOW,
        CONNECTED,
        ERROR
    }

    public interface Listener {
        void onStatusChanged(Status status, String message);
    }

    private static final String PREFS_NAME = "tv_remote_prefs";
    private static final String KEY_IP = "tv_ip";
    private static final String KEY_TOKEN_PREFIX = "tv_token_";
    private static final int TV_PORT_WSS = 8002;
    private static final String REMOTE_NAME = "AndroidRemote";

    private final SharedPreferences prefs;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService sendExecutor = Executors.newSingleThreadExecutor();
    private final SecureRandom random = new SecureRandom();
    private final AtomicInteger connGen = new AtomicInteger(0);
    private final Object writeLock = new Object();

    private volatile Socket socket;
    private volatile OutputStream out;
    private volatile boolean connected;
    private volatile String currentIp = "192.168.1.21";

    public SamsungTvClient(Context context, Listener listener) {
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.listener = listener;
        this.currentIp = prefs.getString(KEY_IP, "192.168.1.21");
    }

    public String getSavedIp() {
        return prefs.getString(KEY_IP, "192.168.1.21");
    }

    public boolean isConnected() {
        return connected && socket != null && !socket.isClosed();
    }

    private String getSavedToken(String ip) {
        return prefs.getString(KEY_TOKEN_PREFIX + ip, "");
    }

    private void saveToken(String ip, String token) {
        if (token != null && !token.trim().isEmpty()) {
            prefs.edit().putString(KEY_TOKEN_PREFIX + ip, token.trim()).apply();
        }
    }

    public void connect(String ipInput) {
        final String ip = (ipInput == null ? "" : ipInput.trim());
        if (ip.isEmpty()) {
            notifyStatus(Status.ERROR, "اكتب IP الشاشة الأول");
            return;
        }

        currentIp = ip;
        prefs.edit().putString(KEY_IP, ip).apply();

        final int myGen = connGen.incrementAndGet();
        closeSocketQuietly();
        notifyStatus(Status.CONNECTING, "جاري الاتصال بـ " + ip + "...");

        Thread t = new Thread(() -> runConnection(ip, myGen), "SamsungWS-" + myGen);
        t.start();
    }

    public void disconnect() {
        connGen.incrementAndGet();
        closeSocketQuietly();
        notifyStatus(Status.DISCONNECTED, "غير متصل");
    }

    public void shutdown() {
        disconnect();
        sendExecutor.shutdownNow();
    }

    public void sendKey(String keyCode) {
        if (keyCode == null || keyCode.isEmpty()) return;
        try {
            JSONObject params = new JSONObject();
            params.put("Cmd", "Click");
            params.put("DataOfCmd", keyCode);
            params.put("Option", "false");
            params.put("TypeOfRemote", "SendRemoteKey");

            JSONObject msg = new JSONObject();
            msg.put("method", "ms.remote.control");
            msg.put("params", params);
            sendJsonAsync(msg.toString());
        } catch (Exception e) {
            notifyStatus(Status.ERROR, "خطأ في إرسال الأمر");
        }
    }

    public void sendText(String text) {
        if (text == null || text.isEmpty()) return;
        try {
            String b64 = Base64.encodeToString(text.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
            JSONObject params = new JSONObject();
            params.put("Cmd", b64);
            params.put("DataOfCmd", "base64");
            params.put("TypeOfRemote", "SendInputString");

            JSONObject msg = new JSONObject();
            msg.put("method", "ms.remote.control");
            msg.put("params", params);
            final String inputMsg = msg.toString();

            JSONObject endParams = new JSONObject();
            endParams.put("TypeOfRemote", "SendInputEnd");

            JSONObject endMsg = new JSONObject();
            endMsg.put("method", "ms.remote.control");
            endMsg.put("params", endParams);
            final String endJson = endMsg.toString();

            if (!isConnected()) {
                connect(currentIp);
                return;
            }
            sendExecutor.execute(() -> {
                try {
                    writeFrame(0x1, inputMsg.getBytes(StandardCharsets.UTF_8));
                    Thread.sleep(150);
                    writeFrame(0x1, endJson.getBytes(StandardCharsets.UTF_8));
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                } catch (IOException e) {
                    connected = false;
                    closeSocketQuietly();
                    notifyStatus(Status.DISCONNECTED, "انقطع الاتصال — اضغط اتصال");
                }
            });
        } catch (Exception e) {
            notifyStatus(Status.ERROR, "خطأ في إرسال النص");
        }
    }

    public void launchApp(String appId) {
        if (appId == null || appId.isEmpty()) return;
        try {
            String actionType = "org.tizen.browser".equals(appId) ? "NATIVE_LAUNCH" : "DEEP_LINK";
            JSONObject data = new JSONObject();
            data.put("appId", appId);
            data.put("action_type", actionType);

            JSONObject params = new JSONObject();
            params.put("event", "ed.apps.launch");
            params.put("to", "host");
            params.put("data", data);

            JSONObject msg = new JSONObject();
            msg.put("method", "ms.channel.emit");
            msg.put("params", params);
            sendJsonAsync(msg.toString());
        } catch (Exception e) {
            notifyStatus(Status.ERROR, "خطأ في فتح التطبيق");
        }
    }

    private void sendJsonAsync(final String json) {
        if (!isConnected()) {
            connect(currentIp);
            return;
        }
        sendExecutor.execute(() -> {
            try {
                writeFrame(0x1, json.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                connected = false;
                closeSocketQuietly();
                notifyStatus(Status.DISCONNECTED, "انقطع الاتصال — اضغط اتصال");
            }
        });
    }

    private void runConnection(String ip, int myGen) {
        SSLSocket sslSocket = null;
        try {
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, new TrustManager[]{new TrustAllManager()}, random);
            SSLSocketFactory factory = sslContext.getSocketFactory();

            sslSocket = (SSLSocket) factory.createSocket();
            sslSocket.setTcpNoDelay(true);
            sslSocket.connect(new InetSocketAddress(ip, TV_PORT_WSS), 6000);
            sslSocket.setSoTimeout(0);
            sslSocket.startHandshake();

            if (connGen.get() != myGen) {
                try { sslSocket.close(); } catch (IOException ignored) {}
                return;
            }

            String encodedName = URLEncoder.encode(
                    Base64.encodeToString(REMOTE_NAME.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP),
                    "UTF-8"
            );
            String token = getSavedToken(ip);
            String path = "/api/v2/channels/samsung.remote.control?name=" + encodedName;
            if (!token.isEmpty()) {
                path += "&token=" + URLEncoder.encode(token, "UTF-8");
            } else {
                notifyStatus(Status.WAITING_ALLOW, "اضغط (سماح / Allow) على الشاشة...");
            }

            byte[] keyBytes = new byte[16];
            random.nextBytes(keyBytes);
            String wsKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP);

            OutputStream output = sslSocket.getOutputStream();
            InputStream input = sslSocket.getInputStream();

            String handshake = "GET " + path + " HTTP/1.1\r\n"
                    + "Host: " + ip + ":" + TV_PORT_WSS + "\r\n"
                    + "Upgrade: websocket\r\n"
                    + "Connection: Upgrade\r\n"
                    + "Sec-WebSocket-Key: " + wsKey + "\r\n"
                    + "Sec-WebSocket-Version: 13\r\n"
                    + "\r\n";
            output.write(handshake.getBytes(StandardCharsets.US_ASCII));
            output.flush();

            String responseHeaders = readHttpHeaders(input);
            if (!responseHeaders.startsWith("HTTP/1.1 101") && !responseHeaders.startsWith("HTTP/1.0 101")) {
                throw new IOException("Handshake rejected");
            }

            socket = sslSocket;
            out = output;
            connected = true;

            readLoop(input, ip, myGen);
        } catch (Exception e) {
            if (connGen.get() == myGen) {
                connected = false;
                closeSocketQuietly();
                String msg = e.getMessage();
                if (msg != null && msg.toLowerCase().contains("timeout")) {
                    notifyStatus(Status.ERROR, "الشاشة مش بترد — اتأكد إنها شغالة وعلى نفس الواي فاي");
                } else {
                    notifyStatus(Status.ERROR, "فشل الاتصال بـ " + ip + " (اتأكد من الواي فاي)");
                }
            }
        } finally {
            if (connGen.get() == myGen) {
                connected = false;
            }
            if (sslSocket != null && sslSocket == socket) {
                closeSocketQuietly();
            }
        }
    }

    private String readHttpHeaders(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int match = 0;
        while (buf.size() < 16384) {
            int b = in.read();
            if (b == -1) throw new EOFException("Connection closed during handshake");
            buf.write(b);
            if ((match == 0 && b == '\r')
                    || (match == 1 && b == '\n')
                    || (match == 2 && b == '\r')
                    || (match == 3 && b == '\n')) {
                match++;
                if (match == 4) {
                    return buf.toString("US-ASCII");
                }
            } else {
                match = (b == '\r') ? 1 : 0;
            }
        }
        throw new IOException("HTTP headers too large");
    }

    private void readLoop(InputStream in, String ip, int myGen) throws IOException {
        ByteArrayOutputStream messageBuffer = null;
        int fragmentedOpcode = -1;

        while (connGen.get() == myGen) {
            int b1 = in.read();
            if (b1 == -1) break;
            int b2 = in.read();
            if (b2 == -1) break;

            boolean fin = (b1 & 0x80) != 0;
            int opcode = b1 & 0x0F;
            boolean masked = (b2 & 0x80) != 0;
            long len = b2 & 0x7F;

            if (len == 126) {
                byte[] ext = readFully(in, 2);
                len = ((ext[0] & 0xFFL) << 8) | (ext[1] & 0xFFL);
            } else if (len == 127) {
                byte[] ext = readFully(in, 8);
                len = 0;
                for (int i = 0; i < 8; i++) {
                    len = (len << 8) | (ext[i] & 0xFFL);
                }
            }

            if (len > 4 * 1024 * 1024) {
                throw new IOException("WebSocket frame too large");
            }

            byte[] maskKey = masked ? readFully(in, 4) : null;
            byte[] payload = readFully(in, (int) len);
            if (masked && maskKey != null) {
                for (int i = 0; i < payload.length; i++) {
                    payload[i] ^= maskKey[i & 3];
                }
            }

            if (opcode == 0x8) {
                // Close frame
                break;
            } else if (opcode == 0x9) {
                // Ping -> Pong
                try { writeFrame(0xA, payload); } catch (IOException ignored) {}
            } else if (opcode == 0xA) {
                // Pong
            } else if (opcode == 0x1 || opcode == 0x0) {
                int effectiveOp = (opcode == 0x0) ? fragmentedOpcode : opcode;
                if (fin) {
                    byte[] complete;
                    if (messageBuffer != null) {
                        messageBuffer.write(payload);
                        complete = messageBuffer.toByteArray();
                        messageBuffer = null;
                        fragmentedOpcode = -1;
                    } else {
                        complete = payload;
                    }
                    if (effectiveOp == 0x1) {
                        handleServerMessage(new String(complete, StandardCharsets.UTF_8), ip);
                    }
                } else {
                    if (messageBuffer == null) {
                        messageBuffer = new ByteArrayOutputStream();
                        fragmentedOpcode = opcode;
                    }
                    messageBuffer.write(payload);
                }
            }
        }

        if (connGen.get() == myGen) {
            connected = false;
            notifyStatus(Status.DISCONNECTED, "انقطع الاتصال بالشاشة");
        }
    }

    private void handleServerMessage(String jsonStr, String ip) {
        try {
            JSONObject obj = new JSONObject(jsonStr);
            String event = obj.optString("event", "");
            if ("ms.channel.connect".equals(event)) {
                JSONObject data = obj.optJSONObject("data");
                if (data != null) {
                    String token = data.optString("token", "");
                    if (!token.isEmpty()) {
                        saveToken(ip, token);
                    }
                }
                notifyStatus(Status.CONNECTED, "متصل بالشاشة (" + ip + ")");
            } else if ("ms.channel.unauthorized".equals(event)) {
                notifyStatus(Status.ERROR, "الشاشة رفضت الاقتران — اضغط اتصال واضغط Allow");
            } else if ("ms.channel.timeOut".equals(event)) {
                notifyStatus(Status.ERROR, "انتهى وقت السماح على الشاشة — جرب تاني");
            }
        } catch (Exception ignored) {
        }
    }

    private void writeFrame(int opcode, byte[] payload) throws IOException {
        synchronized (writeLock) {
            OutputStream output = out;
            if (output == null) throw new IOException("Not connected");

            ByteArrayOutputStream frame = new ByteArrayOutputStream(payload.length + 14);
            frame.write(0x80 | (opcode & 0x0F));

            int len = payload.length;
            if (len < 126) {
                frame.write(0x80 | len);
            } else if (len <= 65535) {
                frame.write(0x80 | 126);
                frame.write((len >> 8) & 0xFF);
                frame.write(len & 0xFF);
            } else {
                frame.write(0x80 | 127);
                for (int i = 7; i >= 0; i--) {
                    frame.write((len >> (i * 8)) & 0xFF);
                }
            }

            byte[] mask = new byte[4];
            random.nextBytes(mask);
            frame.write(mask);

            for (int i = 0; i < len; i++) {
                frame.write(payload[i] ^ mask[i & 3]);
            }

            output.write(frame.toByteArray());
            output.flush();
        }
    }

    private byte[] readFully(InputStream in, int length) throws IOException {
        byte[] data = new byte[length];
        int offset = 0;
        while (offset < length) {
            int r = in.read(data, offset, length - offset);
            if (r == -1) throw new EOFException("Unexpected EOF");
            offset += r;
        }
        return data;
    }

    private void closeSocketQuietly() {
        connected = false;
        Socket s = socket;
        socket = null;
        out = null;
        if (s != null) {
            try { s.close(); } catch (IOException ignored) {}
        }
    }

    private void notifyStatus(final Status status, final String message) {
        mainHandler.post(() -> {
            if (listener != null) {
                listener.onStatusChanged(status, message);
            }
        });
    }

    private static class TrustAllManager implements X509TrustManager {
        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) {}

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) {}

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }
}
