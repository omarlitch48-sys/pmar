package com.omar.tvremote;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity implements SamsungTvClient.Listener {

    private static final int BG_DARK = Color.parseColor("#0B0F17");
    private static final int CARD_BG = Color.parseColor("#131B2A");
    private static final int CARD_STROKE = Color.parseColor("#24324A");
    private static final int BTN_BG = Color.parseColor("#1E293B");
    private static final int BTN_STROKE = Color.parseColor("#334155");
    private static final int ACCENT = Color.parseColor("#38BDF8");
    private static final int ACCENT_DARK = Color.parseColor("#0284C7");
    private static final int DANGER = Color.parseColor("#DC2626");
    private static final int SUCCESS = Color.parseColor("#22C55E");
    private static final int WARN = Color.parseColor("#F59E0B");
    private static final int TEXT_PRIMARY = Color.parseColor("#F1F5F9");
    private static final int TEXT_MUTED = Color.parseColor("#94A3B8");
    private static final int RIPPLE_COLOR = Color.parseColor("#4438BDF8");

    private SamsungTvClient tvClient;
    private HumaxIrController irController;
    private Vibrator vibrator;

    private TextView statusDot;
    private TextView statusText;
    private EditText ipInput;
    private EditText keyboardInput;
    private LinearLayout samsungPanel;
    private LinearLayout humaxPanel;
    private LinearLayout numpadContainer;
    private Button tabSamsung;
    private Button tabHumax;
    private Button humaxCodeBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        } catch (Throwable ignored) {}

        tvClient = new SamsungTvClient(this, this);
        irController = new HumaxIrController(this);

        buildUi();
        tvClient.connect(tvClient.getSavedIp());
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (tvClient != null) {
            tvClient.shutdown();
        }
    }

    @Override
    public void onStatusChanged(SamsungTvClient.Status status, String message) {
        if (statusText == null || statusDot == null) return;
        statusText.setText(message);

        int dotColor;
        switch (status) {
            case CONNECTED:
                dotColor = SUCCESS;
                break;
            case CONNECTING:
            case WAITING_ALLOW:
                dotColor = WARN;
                break;
            case ERROR:
                dotColor = DANGER;
                break;
            default:
                dotColor = TEXT_MUTED;
                break;
        }
        statusDot.setBackground(makeCircle(dotColor, 0, Color.TRANSPARENT));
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

        // Header + Status + IP bar
        root.addView(buildHeaderCard());

        // Mode tabs (only shown when phone has IR emitter)
        if (irController.hasIr()) {
            root.addView(buildTabsRow());
        }

        // Samsung TV panel
        samsungPanel = new LinearLayout(this);
        samsungPanel.setOrientation(LinearLayout.VERTICAL);
        samsungPanel.addView(buildTopActionsCard());
        samsungPanel.addView(buildDpadCard());
        samsungPanel.addView(buildVolMediaChCard());
        samsungPanel.addView(buildKeyboardCard());
        samsungPanel.addView(buildQuickAppsCard());
        samsungPanel.addView(buildNumpadCard());
        root.addView(samsungPanel);

        // Humax IR panel (auto-enabled only if phone has IR blaster)
        if (irController.hasIr()) {
            humaxPanel = buildHumaxPanel();
            humaxPanel.setVisibility(View.GONE);
            root.addView(humaxPanel);
        }

        setContentView(scroll);
    }

    private View buildHeaderCard() {
        LinearLayout card = makeCard();

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("ريموت سامسونج");
        title.setTextColor(TEXT_PRIMARY);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleRow.addView(title, titleLp);

        statusDot = new TextView(this);
        statusDot.setBackground(makeCircle(TEXT_MUTED, 0, Color.TRANSPARENT));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(11), dp(11));
        dotLp.setMarginStart(dp(8));
        titleRow.addView(statusDot, dotLp);

        card.addView(titleRow);

        statusText = new TextView(this);
        statusText.setText("غير متصل");
        statusText.setTextColor(TEXT_MUTED);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        statusText.setPadding(0, dp(4), 0, dp(10));
        card.addView(statusText);

        LinearLayout ipRow = new LinearLayout(this);
        ipRow.setOrientation(LinearLayout.HORIZONTAL);
        ipRow.setGravity(Gravity.CENTER_VERTICAL);

        ipInput = new EditText(this);
        ipInput.setText(tvClient.getSavedIp());
        ipInput.setHint("IP الشاشة (مثال: 192.168.1.21)");
        ipInput.setHintTextColor(TEXT_MUTED);
        ipInput.setTextColor(TEXT_PRIMARY);
        ipInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        ipInput.setSingleLine(true);
        ipInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ipInput.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        ipInput.setGravity(Gravity.CENTER);
        ipInput.setPadding(dp(10), dp(8), dp(10), dp(8));
        ipInput.setBackground(makeRoundedRect(BG_DARK, 10, BTN_STROKE, 1));
        LinearLayout.LayoutParams ipLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        ipLp.setMarginEnd(dp(8));
        ipRow.addView(ipInput, ipLp);

        Button connectBtn = makeButton("اتصال", ACCENT_DARK, ACCENT, 13.5f, 10);
        connectBtn.setTextColor(Color.WHITE);
        connectBtn.setTypeface(null, Typeface.BOLD);
        connectBtn.setOnClickListener(v -> {
            haptic();
            tvClient.connect(ipInput.getText().toString());
        });
        ipRow.addView(connectBtn, new LinearLayout.LayoutParams(dp(92), dp(42)));

        card.addView(ipRow);
        return card;
    }

    private View buildTabsRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        rowLp.setMargins(0, 0, 0, dp(10));
        row.setLayoutParams(rowLp);

        tabSamsung = makeButton("شاشة سامسونج", ACCENT_DARK, ACCENT, 14, 12);
        tabSamsung.setTypeface(null, Typeface.BOLD);
        tabHumax = makeButton("ريسيفر Humax (IR)", CARD_BG, CARD_STROKE, 14, 12);

        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp1.setMarginEnd(dp(6));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp2.setMarginStart(dp(6));

        tabSamsung.setOnClickListener(v -> {
            haptic();
            samsungPanel.setVisibility(View.VISIBLE);
            humaxPanel.setVisibility(View.GONE);
            tabSamsung.setBackground(makeRippleRounded(ACCENT_DARK, ACCENT, 12));
            tabHumax.setBackground(makeRippleRounded(CARD_BG, CARD_STROKE, 12));
        });

        tabHumax.setOnClickListener(v -> {
            haptic();
            samsungPanel.setVisibility(View.GONE);
            humaxPanel.setVisibility(View.VISIBLE);
            tabHumax.setBackground(makeRippleRounded(ACCENT_DARK, ACCENT, 12));
            tabSamsung.setBackground(makeRippleRounded(CARD_BG, CARD_STROKE, 12));
        });

        row.addView(tabSamsung, lp1);
        row.addView(tabHumax, lp2);
        return row;
    }

    private View buildTopActionsCard() {
        LinearLayout card = makeCard();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));

        row.addView(makeKeyBtn("⏻ باور", "KEY_POWER", DANGER, Color.parseColor("#EF4444"), 13.5f),
                weightedLp(1f, 0, 4));
        row.addView(makeKeyBtn("المصدر", "KEY_SOURCE", BTN_BG, BTN_STROKE, 13.5f),
                weightedLp(1f, 4, 4));
        row.addView(makeKeyBtn("الإعدادات", "KEY_MENU", BTN_BG, BTN_STROKE, 13.5f),
                weightedLp(1f, 4, 4));
        row.addView(makeKeyBtn("🔇 كتم", "KEY_MUTE", BTN_BG, BTN_STROKE, 13.5f),
                weightedLp(1f, 4, 0));

        card.addView(row, rowLp);
        return card;
    }

    private View buildDpadCard() {
        LinearLayout card = makeCard();
        card.setGravity(Gravity.CENTER_HORIZONTAL);

        // Top nav row: Return / Up / Home
        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.setGravity(Gravity.CENTER);
        r1.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        r1.addView(makeKeyBtn("↩ رجوع", "KEY_RETURN", BTN_BG, BTN_STROKE, 13), fixedSquareLp(96, 56, 6));
        r1.addView(makeKeyBtn("▲", "KEY_UP", BTN_BG, ACCENT, 20), fixedSquareLp(86, 56, 6));
        r1.addView(makeKeyBtn("⌂ هوم", "KEY_HOME", BTN_BG, BTN_STROKE, 13), fixedSquareLp(96, 56, 6));
        card.addView(r1);

        // Middle row: Left / OK / Right
        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        r2.setGravity(Gravity.CENTER);
        r2.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2Lp.setMargins(0, dp(8), 0, dp(8));
        r2.addView(makeKeyBtn("◄", "KEY_LEFT", BTN_BG, ACCENT, 20), fixedSquareLp(96, 66, 6));
        Button okBtn = makeKeyBtn("OK", "KEY_ENTER", ACCENT_DARK, ACCENT, 18);
        okBtn.setTypeface(null, Typeface.BOLD);
        okBtn.setBackground(new RippleDrawable(
                ColorStateList.valueOf(RIPPLE_COLOR),
                makeCircle(ACCENT_DARK, 2, ACCENT),
                makeCircle(Color.WHITE, 0, Color.WHITE)
        ));
        r2.addView(okBtn, fixedSquareLp(86, 76, 6));
        r2.addView(makeKeyBtn("►", "KEY_RIGHT", BTN_BG, ACCENT, 20), fixedSquareLp(96, 66, 6));
        card.addView(r2, r2Lp);

        // Bottom nav row: Exit / Down / Info
        LinearLayout r3 = new LinearLayout(this);
        r3.setOrientation(LinearLayout.HORIZONTAL);
        r3.setGravity(Gravity.CENTER);
        r3.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        r3.addView(makeKeyBtn("خروج", "KEY_EXIT", BTN_BG, BTN_STROKE, 13), fixedSquareLp(96, 56, 6));
        r3.addView(makeKeyBtn("▼", "KEY_DOWN", BTN_BG, ACCENT, 20), fixedSquareLp(86, 56, 6));
        r3.addView(makeKeyBtn("أدوات", "KEY_MORE", BTN_BG, BTN_STROKE, 13), fixedSquareLp(96, 56, 6));
        card.addView(r3);

        return card;
    }

    private View buildVolMediaChCard() {
        LinearLayout card = makeCard();

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        // Volume slider column (iPhone Control Center style)
        LinearLayout volCol = new LinearLayout(this);
        volCol.setOrientation(LinearLayout.VERTICAL);
        volCol.setGravity(Gravity.CENTER_HORIZONTAL);

        VerticalVolumeSlider volSlider = new VerticalVolumeSlider(this);
        volSlider.setOnVolumeStepListener(delta -> {
            haptic();
            tvClient.sendKey(delta > 0 ? "KEY_VOLUP" : "KEY_VOLDOWN");
        });
        volCol.addView(volSlider, new LinearLayout.LayoutParams(dp(76), dp(185)));

        TextView volHint = new TextView(this);
        volHint.setText("اسحب للصوت");
        volHint.setTextColor(TEXT_MUTED);
        volHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        volHint.setGravity(Gravity.CENTER);
        volHint.setPadding(0, dp(6), 0, 0);
        volCol.addView(volHint);

        LinearLayout.LayoutParams volColLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        volColLp.setMarginEnd(dp(10));
        row.addView(volCol, volColLp);

        // Center Media controls
        LinearLayout mediaCol = new LinearLayout(this);
        mediaCol.setOrientation(LinearLayout.VERTICAL);
        mediaCol.setGravity(Gravity.CENTER);

        TextView mediaLabel = makeSectionLabel("التحكم في الفيديو");
        mediaLabel.setGravity(Gravity.CENTER);
        mediaCol.addView(mediaLabel);

        LinearLayout mRow1 = new LinearLayout(this);
        mRow1.setOrientation(LinearLayout.HORIZONTAL);
        mRow1.addView(makeKeyBtn("▶", "KEY_PLAY", BTN_BG, BTN_STROKE, 18), weightedLp(1f, 0, 4));
        mRow1.addView(makeKeyBtn("❚❚", "KEY_PAUSE", BTN_BG, BTN_STROKE, 14), weightedLp(1f, 4, 0));
        mediaCol.addView(mRow1, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        LinearLayout mRow2 = new LinearLayout(this);
        mRow2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams m2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        m2Lp.setMargins(0, dp(8), 0, 0);
        mRow2.addView(makeKeyBtn("⏮", "KEY_REWIND", BTN_BG, BTN_STROKE, 16), weightedLp(1f, 0, 4));
        mRow2.addView(makeKeyBtn("⏭", "KEY_FF", BTN_BG, BTN_STROKE, 16), weightedLp(1f, 4, 0));
        mediaCol.addView(mRow2, m2Lp);

        row.addView(mediaCol, weightedLp(1.4f, 4, 4));

        // Channel column
        LinearLayout chCol = makeRockerColumn("القناة", "▲", "KEY_CHUP", "▼", "KEY_CHDOWN");
        row.addView(chCol, weightedLp(1f, 8, 0));

        card.addView(row);
        return card;
    }

    private LinearLayout makeRockerColumn(String label, String upTxt, String upKey, String dnTxt, String dnKey) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(4), dp(8), dp(4), dp(8));
        col.setBackground(makeRoundedRect(BG_DARK, 16, CARD_STROKE, 1));

        Button up = makeKeyBtn(upTxt, upKey, BTN_BG, BTN_STROKE, 20);
        up.setTypeface(null, Typeface.BOLD);
        col.addView(up, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextColor(TEXT_MUTED);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        lbl.setGravity(Gravity.CENTER);
        lbl.setPadding(0, dp(6), 0, dp(6));
        col.addView(lbl);

        Button dn = makeKeyBtn(dnTxt, dnKey, BTN_BG, BTN_STROKE, 20);
        dn.setTypeface(null, Typeface.BOLD);
        col.addView(dn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        return col;
    }

    private View buildKeyboardCard() {
        LinearLayout card = makeCard();
        card.addView(makeSectionLabel("كيبورد سريع للشاشة"));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        keyboardInput = new EditText(this);
        keyboardInput.setHint("اكتب اللي عايز تبعته للشاشة...");
        keyboardInput.setHintTextColor(TEXT_MUTED);
        keyboardInput.setTextColor(TEXT_PRIMARY);
        keyboardInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        keyboardInput.setSingleLine(true);
        keyboardInput.setImeOptions(EditorInfo.IME_ACTION_SEND);
        keyboardInput.setPadding(dp(12), dp(8), dp(12), dp(8));
        keyboardInput.setBackground(makeRoundedRect(BG_DARK, 10, BTN_STROKE, 1));
        keyboardInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendTypedText();
                return true;
            }
            return false;
        });

        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        inputLp.setMarginEnd(dp(8));
        row.addView(keyboardInput, inputLp);

        Button sendBtn = makeButton("إرسال", ACCENT_DARK, ACCENT, 13.5f, 10);
        sendBtn.setTypeface(null, Typeface.BOLD);
        sendBtn.setOnClickListener(v -> sendTypedText());
        row.addView(sendBtn, new LinearLayout.LayoutParams(dp(78), dp(44)));

        card.addView(row);

        TextView kbHint = new TextView(this);
        kbHint.setText("افتح مربع البحث على الشاشة الأول (يشتغل مع كيبورد سامسونج الأصلي)");
        kbHint.setTextColor(TEXT_MUTED);
        kbHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        kbHint.setPadding(0, dp(7), 0, 0);
        card.addView(kbHint);
        return card;
    }

    private void sendTypedText() {
        String text = keyboardInput.getText().toString();
        if (text.isEmpty()) return;
        haptic();
        tvClient.sendText(text);
        keyboardInput.setText("");
    }

    private View buildQuickAppsCard() {
        LinearLayout card = makeCard();
        card.addView(makeSectionLabel("تطبيقاتك السريعة"));

        String[][] apps = new String[][]{
                {"صلاة", "APLMusalla.Home"},
                {"OmegaTube", "org.omegatube.app"},
                {"YouTube Dummy", "RLG7q8qF4a.dummy"},
                {"Kick", "KickLive01.Kick"},
                {"YouTube الرسمي", "111299001912"},
                {"المتصفح", "org.tizen.browser"}
        };

        for (int i = 0; i < apps.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
            rLp.setMargins(0, 0, 0, (i + 2 < apps.length) ? dp(8) : 0);

            row.addView(makeAppBtn(apps[i][0], apps[i][1]), weightedLp(1f, 0, 4));
            if (i + 1 < apps.length) {
                row.addView(makeAppBtn(apps[i + 1][0], apps[i + 1][1]), weightedLp(1f, 4, 0));
            }
            card.addView(row, rLp);
        }

        return card;
    }

    private View buildNumpadCard() {
        LinearLayout card = makeCard();

        Button toggleBtn = makeButton("لوحة الأرقام (0–9)  ▾", BG_DARK, CARD_STROKE, 13.5f, 10);
        toggleBtn.setOnClickListener(v -> {
            haptic();
            boolean show = numpadContainer.getVisibility() != View.VISIBLE;
            numpadContainer.setVisibility(show ? View.VISIBLE : View.GONE);
            toggleBtn.setText(show ? "لوحة الأرقام (0–9)  ▴" : "لوحة الأرقام (0–9)  ▾");
        });
        card.addView(toggleBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        numpadContainer = new LinearLayout(this);
        numpadContainer.setOrientation(LinearLayout.VERTICAL);
        numpadContainer.setVisibility(View.GONE);
        numpadContainer.setPadding(0, dp(10), 0, 0);
        numpadContainer.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        String[][] rows = new String[][]{
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"-", "0", "⌫"}
        };
        String[][] keys = new String[][]{
                {"KEY_1", "KEY_2", "KEY_3"},
                {"KEY_4", "KEY_5", "KEY_6"},
                {"KEY_7", "KEY_8", "KEY_9"},
                {"KEY_MINUS", "KEY_0", "KEY_RETURN"}
        };

        for (int r = 0; r < rows.length; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
            rLp.setMargins(0, 0, 0, (r < rows.length - 1) ? dp(6) : 0);
            for (int c = 0; c < 3; c++) {
                row.addView(makeKeyBtn(rows[r][c], keys[r][c], BTN_BG, BTN_STROKE, 15),
                        weightedLp(1f, c == 0 ? 0 : 4, c == 2 ? 0 : 4));
            }
            numpadContainer.addView(row, rLp);
        }

        card.addView(numpadContainer);
        return card;
    }

    private LinearLayout buildHumaxPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);

        LinearLayout headerCard = makeCard();
        headerCard.addView(makeSectionLabel("ريسيفر Humax HD-MINI (IR مباشر)"));

        humaxCodeBtn = makeButton(irController.getCurrentAddressLabel() + " (اضغط للتبديل)",
                BG_DARK, ACCENT, 13, 10);
        humaxCodeBtn.setOnClickListener(v -> {
            haptic();
            int next = (irController.getAddressIndex() + 1) % HumaxIrController.ADDRESSES.length;
            irController.setAddressIndex(next);
            humaxCodeBtn.setText(irController.getCurrentAddressLabel() + " (اضغط للتبديل)");
            Toast.makeText(this, "تم التبديل إلى " + irController.getCurrentAddressLabel(), Toast.LENGTH_SHORT).show();
        });
        headerCard.addView(humaxCodeBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        panel.addView(headerCard);

        LinearLayout topCard = makeCard();
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.addView(makeIrBtn("⏻ باور", HumaxIrController.CMD_POWER, DANGER, Color.parseColor("#EF4444")),
                weightedLp(1f, 0, 4));
        topRow.addView(makeIrBtn("القائمة", HumaxIrController.CMD_MENU, BTN_BG, BTN_STROKE),
                weightedLp(1f, 4, 4));
        topRow.addView(makeIrBtn("الدليل", HumaxIrController.CMD_GUIDE, BTN_BG, BTN_STROKE),
                weightedLp(1f, 4, 4));
        topRow.addView(makeIrBtn("🔇 كتم", HumaxIrController.CMD_MUTE, BTN_BG, BTN_STROKE),
                weightedLp(1f, 4, 0));
        topCard.addView(topRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        panel.addView(topCard);

        LinearLayout navCard = makeCard();
        navCard.setGravity(Gravity.CENTER_HORIZONTAL);

        LinearLayout r1 = new LinearLayout(this);
        r1.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        r1.addView(makeIrBtn("▲", HumaxIrController.CMD_UP, BTN_BG, ACCENT), fixedSquareLp(90, 56, 6));
        navCard.addView(r1);

        LinearLayout r2 = new LinearLayout(this);
        r2.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2Lp.setMargins(0, dp(8), 0, dp(8));
        r2.addView(makeIrBtn("◄", HumaxIrController.CMD_LEFT, BTN_BG, ACCENT), fixedSquareLp(90, 62, 6));
        Button ok = makeIrBtn("OK", HumaxIrController.CMD_OK, ACCENT_DARK, ACCENT);
        ok.setTypeface(null, Typeface.BOLD);
        r2.addView(ok, fixedSquareLp(90, 62, 6));
        r2.addView(makeIrBtn("►", HumaxIrController.CMD_RIGHT, BTN_BG, ACCENT), fixedSquareLp(90, 62, 6));
        navCard.addView(r2, r2Lp);

        LinearLayout r3 = new LinearLayout(this);
        r3.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        r3.addView(makeIrBtn("خروج", HumaxIrController.CMD_EXIT, BTN_BG, BTN_STROKE), fixedSquareLp(90, 56, 6));
        r3.addView(makeIrBtn("▼", HumaxIrController.CMD_DOWN, BTN_BG, ACCENT), fixedSquareLp(90, 56, 6));
        navCard.addView(r3);
        panel.addView(navCard);

        LinearLayout rockCard = makeCard();
        LinearLayout rockRow = new LinearLayout(this);
        rockRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        rockRow.addView(makeIrBtn("VOL +", HumaxIrController.CMD_VOL_UP, BTN_BG, BTN_STROKE), weightedLp(1f, 0, 4));
        rockRow.addView(makeIrBtn("VOL −", HumaxIrController.CMD_VOL_DOWN, BTN_BG, BTN_STROKE), weightedLp(1f, 4, 8));
        rockRow.addView(makeIrBtn("CH +", HumaxIrController.CMD_CH_UP, BTN_BG, BTN_STROKE), weightedLp(1f, 8, 4));
        rockRow.addView(makeIrBtn("CH −", HumaxIrController.CMD_CH_DOWN, BTN_BG, BTN_STROKE), weightedLp(1f, 4, 0));
        rockCard.addView(rockRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));
        panel.addView(rockCard);

        return panel;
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

    private Button makeKeyBtn(String label, String keyCode, int bg, int stroke, float sp) {
        Button btn = makeButton(label, bg, stroke, sp, 12);
        btn.setOnClickListener(v -> {
            haptic();
            tvClient.sendKey(keyCode);
        });
        return btn;
    }

    private Button makeAppBtn(String label, String appId) {
        Button btn = makeButton(label, BTN_BG, BTN_STROKE, 13.5f, 12);
        btn.setOnClickListener(v -> {
            haptic();
            tvClient.launchApp(appId);
        });
        return btn;
    }

    private Button makeIrBtn(String label, int cmd, int bg, int stroke) {
        Button btn = makeButton(label, bg, stroke, 13.5f, 12);
        btn.setOnClickListener(v -> {
            haptic();
            if (!irController.send(cmd)) {
                Toast.makeText(this, "الموبايل مش قادر يرسل إشارة IR", Toast.LENGTH_SHORT).show();
            }
        });
        return btn;
    }

    private Button makeButton(String label, int bg, int stroke, float textSp, int radiusDp) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setTextColor(TEXT_PRIMARY);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
        btn.setAllCaps(false);
        btn.setMinimumHeight(0);
        btn.setMinimumWidth(0);
        btn.setStateListAnimator(null);
        btn.setBackground(makeRippleRounded(bg, stroke, radiusDp));
        btn.setPadding(dp(4), dp(4), dp(4), dp(4));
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
        if (strokeDp > 0) {
            d.setStroke(dp(strokeDp), strokeColor);
        }
        return d;
    }

    private GradientDrawable makeCircle(int bg, int strokeDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(bg);
        if (strokeDp > 0) {
            d.setStroke(dp(strokeDp), strokeColor);
        }
        return d;
    }

    private LinearLayout.LayoutParams weightedLp(float weight, int startDp, int endDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, weight);
        lp.setMarginStart(dp(startDp));
        lp.setMarginEnd(dp(endDp));
        return lp;
    }

    private LinearLayout.LayoutParams fixedSquareLp(int widthDp, int heightDp, int marginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(widthDp), dp(heightDp));
        lp.setMargins(dp(marginDp), 0, dp(marginDp), 0);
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
