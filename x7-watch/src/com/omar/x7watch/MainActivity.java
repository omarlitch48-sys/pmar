package com.omar.x7watch;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements X7BleClient.Listener {

    private static final int REQ_BLE_PERMS = 42;

    private static final int BG_DARK = Color.parseColor("#0B0F17");
    private static final int CARD_BG = Color.parseColor("#131B2A");
    private static final int CARD_STROKE = Color.parseColor("#24324A");
    private static final int BTN_BG = Color.parseColor("#1E293B");
    private static final int BTN_STROKE = Color.parseColor("#334155");
    private static final int ACCENT = Color.parseColor("#38BDF8");
    private static final int ACCENT_DARK = Color.parseColor("#0284C7");
    private static final int SUCCESS = Color.parseColor("#22C55E");
    private static final int WARN = Color.parseColor("#F59E0B");
    private static final int DANGER = Color.parseColor("#DC2626");
    private static final int TEXT_PRIMARY = Color.parseColor("#F1F5F9");
    private static final int TEXT_MUTED = Color.parseColor("#94A3B8");
    private static final int RIPPLE_COLOR = Color.parseColor("#4438BDF8");

    // Notification type IDs (Wearfit protocol common mapping)
    private static final int TYPE_SMS = 0x03;
    private static final int TYPE_WHATSAPP = 0x0A;
    private static final int TYPE_ALERT = 0x01;

    private X7BleClient bleClient;
    private Vibrator vibrator;

    private TextView statusDot;
    private TextView statusText;
    private EditText macInput;
    private EditText msgInput;
    private TextView logView;
    private ScrollView logScroll;

    private Button chipSms;
    private Button chipWa;
    private Button chipAlert;
    private int selectedType = TYPE_SMS;

    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm:ss", Locale.US);
    private final StringBuilder logBuffer = new StringBuilder();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        } catch (Throwable ignored) {}

        bleClient = new X7BleClient(this, this);
        buildUi();
        requestBlePermissionsIfNeeded(false);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (bleClient != null) {
            bleClient.disconnect();
        }
    }

    @Override
    public void onStateChanged(X7BleClient.State state, String message) {
        if (statusText == null || statusDot == null) return;
        statusText.setText(message);
        int color;
        switch (state) {
            case READY:
                color = SUCCESS;
                break;
            case CONNECTING:
                color = WARN;
                break;
            case ERROR:
                color = DANGER;
                break;
            default:
                color = TEXT_MUTED;
                break;
        }
        statusDot.setBackground(makeCircle(color));
    }

    @Override
    public void onLog(String line) {
        if (logView == null) return;
        String entry = "[" + timeFmt.format(new Date()) + "] " + line + "\n";
        logBuffer.append(entry);
        if (logBuffer.length() > 6000) {
            logBuffer.delete(0, logBuffer.length() - 4500);
        }
        logView.setText(logBuffer.toString());
        if (logScroll != null) {
            logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
        }
    }

    private boolean requestBlePermissionsIfNeeded(boolean connectAfter) {
        List<String> needed = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_CONNECT);
            }
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_SCAN);
            }
        } else {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
            }
        }
        if (!needed.isEmpty()) {
            requestPermissions(needed.toArray(new String[0]), connectAfter ? REQ_BLE_PERMS : REQ_BLE_PERMS + 1);
            return false;
        }
        return true;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean allGranted = true;
        for (int res : grantResults) {
            if (res != PackageManager.PERMISSION_GRANTED) {
                allGranted = false;
                break;
            }
        }
        if (allGranted && requestCode == REQ_BLE_PERMS) {
            bleClient.connectByMacOrScan(macInput.getText().toString());
        } else if (!allGranted) {
            Toast.makeText(this, "لازم تسمح بصلاحية البلوتوث عشان التطبيق يتصل بالساعة", Toast.LENGTH_LONG).show();
        }
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG_DARK);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(14), dp(14), dp(24));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(buildHeaderCard());
        root.addView(buildMessageCard());
        root.addView(buildActionsCard());
        root.addView(buildLogCard());

        setContentView(scroll);
    }

    private View buildHeaderCard() {
        LinearLayout card = makeCard();

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("تحكم ساعة X7 Plus");
        title.setTextColor(TEXT_PRIMARY);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(null, Typeface.BOLD);
        titleRow.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        statusDot = new TextView(this);
        statusDot.setBackground(makeCircle(TEXT_MUTED));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(11), dp(11));
        dotLp.setMarginStart(dp(8));
        titleRow.addView(statusDot, dotLp);
        card.addView(titleRow);

        statusText = new TextView(this);
        statusText.setText("غير متصل — اقفل Wearfit Pro مؤقتاً واضغط اتصال");
        statusText.setTextColor(TEXT_MUTED);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        statusText.setPadding(0, dp(4), 0, dp(10));
        card.addView(statusText);

        macInput = new EditText(this);
        macInput.setText(X7BleClient.DEFAULT_MAC);
        macInput.setTextColor(TEXT_PRIMARY);
        macInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        macInput.setSingleLine(true);
        macInput.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        macInput.setGravity(Gravity.CENTER);
        macInput.setPadding(dp(10), dp(8), dp(10), dp(8));
        macInput.setBackground(makeRoundedRect(BG_DARK, 10, BTN_STROKE, 1));
        LinearLayout.LayoutParams macLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        macLp.setMargins(0, 0, 0, dp(8));
        card.addView(macInput, macLp);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));

        Button connectBtn = makeButton("اتصال", ACCENT_DARK, ACCENT, 14, 10);
        connectBtn.setTypeface(null, Typeface.BOLD);
        connectBtn.setOnClickListener(v -> {
            haptic();
            if (requestBlePermissionsIfNeeded(true)) {
                bleClient.connectByMacOrScan(macInput.getText().toString());
            }
        });

        Button scanBtn = makeButton("بحث BLE", BTN_BG, BTN_STROKE, 13.5f, 10);
        scanBtn.setOnClickListener(v -> {
            haptic();
            if (requestBlePermissionsIfNeeded(true)) {
                bleClient.startScanForX7();
            }
        });

        Button discBtn = makeButton("فصل", BTN_BG, DANGER, 13.5f, 10);
        discBtn.setOnClickListener(v -> {
            haptic();
            bleClient.disconnect();
        });

        btnRow.addView(connectBtn, weightedLp(1.2f, 0, 4));
        btnRow.addView(scanBtn, weightedLp(1f, 4, 4));
        btnRow.addView(discBtn, weightedLp(0.8f, 4, 0));
        card.addView(btnRow, brLp);

        return card;
    }

    private View buildMessageCard() {
        LinearLayout card = makeCard();
        card.addView(makeSectionLabel("إرسال رسالة على شاشة الساعة"));

        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        chLp.setMargins(0, 0, 0, dp(8));

        chipSms = makeButton("SMS", ACCENT_DARK, ACCENT, 12.5f, 10);
        chipWa = makeButton("واتساب", BTN_BG, BTN_STROKE, 12.5f, 10);
        chipAlert = makeButton("تنبيه", BTN_BG, BTN_STROKE, 12.5f, 10);

        chipSms.setOnClickListener(v -> selectType(TYPE_SMS));
        chipWa.setOnClickListener(v -> selectType(TYPE_WHATSAPP));
        chipAlert.setOnClickListener(v -> selectType(TYPE_ALERT));

        chips.addView(chipSms, weightedLp(1f, 0, 4));
        chips.addView(chipWa, weightedLp(1f, 4, 4));
        chips.addView(chipAlert, weightedLp(1f, 4, 0));
        card.addView(chips, chLp);

        msgInput = new EditText(this);
        msgInput.setHint("اكتب الرسالة هنا...");
        msgInput.setText("Hello Omar");
        msgInput.setHintTextColor(TEXT_MUTED);
        msgInput.setTextColor(TEXT_PRIMARY);
        msgInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        msgInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        msgInput.setBackground(makeRoundedRect(BG_DARK, 10, BTN_STROKE, 1));
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        mLp.setMargins(0, 0, 0, dp(8));
        card.addView(msgInput, mLp);

        Button sendBtn = makeButton("إرسال للساعة الآن", ACCENT_DARK, ACCENT, 14.5f, 10);
        sendBtn.setTypeface(null, Typeface.BOLD);
        sendBtn.setOnClickListener(v -> {
            haptic();
            bleClient.sendNotification(selectedType, msgInput.getText().toString());
        });
        card.addView(sendBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        return card;
    }

    private void selectType(int type) {
        haptic();
        selectedType = type;
        chipSms.setBackground(makeRippleRounded(type == TYPE_SMS ? ACCENT_DARK : BTN_BG,
                type == TYPE_SMS ? ACCENT : BTN_STROKE, 10));
        chipWa.setBackground(makeRippleRounded(type == TYPE_WHATSAPP ? ACCENT_DARK : BTN_BG,
                type == TYPE_WHATSAPP ? ACCENT : BTN_STROKE, 10));
        chipAlert.setBackground(makeRippleRounded(type == TYPE_ALERT ? ACCENT_DARK : BTN_BG,
                type == TYPE_ALERT ? ACCENT : BTN_STROKE, 10));
    }

    private View buildActionsCard() {
        LinearLayout card = makeCard();
        card.addView(makeSectionLabel("أوامر سريعة"));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));

        Button findBtn = makeButton("اهتزاز الساعة", BTN_BG, WARN, 13, 12);
        findBtn.setOnClickListener(v -> {
            haptic();
            bleClient.sendFindWatch();
        });

        Button timeBtn = makeButton("ظبط الوقت", BTN_BG, BTN_STROKE, 13, 12);
        timeBtn.setOnClickListener(v -> {
            haptic();
            bleClient.syncTime();
        });

        Button batBtn = makeButton("البطارية", BTN_BG, SUCCESS, 13, 12);
        batBtn.setOnClickListener(v -> {
            haptic();
            bleClient.requestBattery();
        });

        row.addView(findBtn, weightedLp(1f, 0, 4));
        row.addView(timeBtn, weightedLp(1f, 4, 4));
        row.addView(batBtn, weightedLp(1f, 4, 0));
        card.addView(row, rLp);

        return card;
    }

    private View buildLogCard() {
        LinearLayout card = makeCard();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.setMargins(0, 0, 0, dp(6));

        TextView lbl = new TextView(this);
        lbl.setText("سجل BLE مباشر");
        lbl.setTextColor(TEXT_MUTED);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        head.addView(lbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button clearBtn = makeButton("مسح", BG_DARK, BTN_STROKE, 11.5f, 8);
        clearBtn.setOnClickListener(v -> {
            logBuffer.setLength(0);
            logView.setText("");
        });
        head.addView(clearBtn, new LinearLayout.LayoutParams(dp(64), dp(30)));
        card.addView(head, hLp);

        logScroll = new ScrollView(this);
        logScroll.setBackground(makeRoundedRect(BG_DARK, 10, BTN_STROKE, 1));
        logScroll.setPadding(dp(8), dp(8), dp(8), dp(8));

        logView = new TextView(this);
        logView.setTextColor(Color.parseColor("#7DD3FC"));
        logView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        logView.setText("Ready. Target: " + X7BleClient.DEFAULT_MAC + "\n");
        logScroll.addView(logView);

        card.addView(logScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(190)));

        return card;
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.setBackground(makeRoundedRect(CARD_BG, 16, CARD_STROKE, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(10));
        card.setLayoutParams(lp);
        return card;
    }

    private TextView makeSectionLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(TEXT_MUTED);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setPadding(0, 0, 0, dp(8));
        return tv;
    }

    private Button makeButton(String label, int bg, int stroke, float sp, int radiusDp) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setTextColor(TEXT_PRIMARY);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        btn.setAllCaps(false);
        btn.setMinimumHeight(0);
        btn.setMinimumWidth(0);
        btn.setStateListAnimator(null);
        btn.setBackground(makeRippleRounded(bg, stroke, radiusDp));
        btn.setPadding(dp(6), dp(4), dp(6), dp(4));
        return btn;
    }

    private RippleDrawable makeRippleRounded(int bg, int stroke, int radiusDp) {
        GradientDrawable content = makeRoundedRect(bg, radiusDp, stroke, 1);
        GradientDrawable mask = makeRoundedRect(Color.WHITE, radiusDp, Color.WHITE, 0);
        return new RippleDrawable(ColorStateList.valueOf(RIPPLE_COLOR), content, mask);
    }

    private GradientDrawable makeRoundedRect(int bg, int radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(bg);
        d.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) d.setStroke(dp(strokeDp), strokeColor);
        return d;
    }

    private GradientDrawable makeCircle(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    private LinearLayout.LayoutParams weightedLp(float weight, int startDp, int endDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, weight);
        lp.setMarginStart(dp(startDp));
        lp.setMarginEnd(dp(endDp));
        return lp;
    }

    private void haptic() {
        try {
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    vibrator.vibrate(18);
                }
            }
        } catch (Throwable ignored) {}
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}
