package lk.thiloth.javis;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** One screen: the mic, what it heard, and the answer. No settings. */
public class MainActivity extends Activity implements Ui.Listener {

    private static final int COL_BG = 0xFF0F1115;
    private static final int COL_AI = 0xFF22262E;
    private static final int COL_USER = 0xFF2563EB;
    private static final int COL_TEXT = 0xFFF2F4F7;
    private static final int COL_MUTED = 0xFF8A9099;
    private static final int COL_GREEN = 0xFF17A34A;
    private static final int COL_RED = 0xFFE5484D;

    private TextView heard;
    private TextView answer;
    private TextView status;
    private TextView errorLine;
    private final Handler tick = new Handler(Looper.getMainLooper());
    private TextView mic;
    private TextView title;
    private EditText input;
    private Speech speech;
    private boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        installCrashCatcher();
        try {
            speech = new Speech();
            speech.init(this, null);
            setContentView(buildUi());
            askPermissions();
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    && Store.micOn(this)) {
                ListenService.start(this);
            }
            String crash = Store.prefs(this).getString("last_crash", "");
            if (crash != null && crash.length() > 0) {
                showError("Last crash: " + crash);
                Store.prefs(this).edit().remove("last_crash").apply();
            }
            startTicker();
        } catch (Throwable t) {
            TextView tv = new TextView(this);
            tv.setText("buddy could not start: " + t.getClass().getSimpleName() + " " + t.getMessage()
                    + "\n\nPlease tell Thiloth this message.");
            tv.setTextColor(0xFFFFFFFF);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            tv.setPadding(dp(24), dp(48), dp(24), dp(24));
            setContentView(tv);
        }
    }

    /** Keeps the last crash on disk so the next open can show what happened. */
    private void installCrashCatcher() {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, Throwable e) {
                try {
                    String m = e.getClass().getSimpleName() + ": " + e.getMessage();
                    Store.prefs(MainActivity.this).edit().putString("last_crash", m).commit();
                } catch (Throwable ignored) {
                }
                if (previous != null) previous.uncaughtException(t, e);
            }
        });
    }

    private void startTicker() {
        tick.postDelayed(new Runnable() {
            public void run() {
                if (isFinishing()) return;
                String err = ListenService.lastError;
                if (err != null) {
                    showError(err);
                } else if (errorLine != null) {
                    errorLine.setVisibility(View.GONE);
                }
                if (mic != null) {
                    mic.setBackground(circle(Store.micOn(MainActivity.this) ? COL_GREEN : COL_MUTED));
                }
                if (status != null && !busy) {
                    status.setText(micState());
                }
                tick.postDelayed(this, 2000);
            }
        }, 1500);
    }

    private void showError(String text) {
        if (errorLine == null) return;
        errorLine.setText(text);
        errorLine.setVisibility(View.VISIBLE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.setListener(this);
        refresh();
    }

    @Override
    protected void onPause() {
        Ui.setListener(null);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (speech != null) speech.shutdown();
        super.onDestroy();
    }

    private void askPermissions() {
        List<String> want = new ArrayList<String>();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            want.add(Manifest.permission.RECORD_AUDIO);
        }
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            want.add(Manifest.permission.READ_CONTACTS);
        }
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            want.add(Manifest.permission.CALL_PHONE);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            want.add("android.permission.POST_NOTIFICATIONS");
        }
        if (!want.isEmpty()) requestPermissions(want.toArray(new String[0]), 11);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            if (Store.micOn(this)) ListenService.start(this);
            refresh();
        } else {
            if (status != null) status.setText("Microphone permission needed");
        }
    }

    // -------------------------------------------------------------- screen

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private GradientDrawable circle(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COL_BG);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(36), dp(24), dp(24));

        title = new TextView(this);
        title.setText("buddy");
        title.setTextColor(COL_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView hint = new TextView(this);
        hint.setText("Say “buddy”");
        hint.setTextColor(COL_MUTED);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(6), 0, dp(20));
        root.addView(hint);

        heard = new TextView(this);
        heard.setTextColor(COL_MUTED);
        heard.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        heard.setGravity(Gravity.CENTER);
        heard.setPadding(0, 0, 0, dp(10));
        heard.setMinLines(1);
        root.addView(heard);

        answer = new TextView(this);
        answer.setTextColor(COL_TEXT);
        answer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        answer.setGravity(Gravity.CENTER);
        answer.setLineSpacing(dp(4), 1f);
        answer.setPadding(dp(8), 0, dp(8), dp(16));
        answer.setMinLines(2);
        root.addView(answer);

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(spacer);

        mic = new TextView(this);
        mic.setText("🎤");
        mic.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
        mic.setGravity(Gravity.CENTER);
        mic.setTextColor(0xFFFFFFFF);
        mic.setBackground(circle(COL_USER));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(120), dp(120));
        mlp.bottomMargin = dp(14);
        mic.setLayoutParams(mlp);
        mic.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                toggleMic();
            }
        });
        root.addView(mic);

        status = new TextView(this);
        status.setTextColor(COL_MUTED);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 0, 0, dp(18));
        status.setText("Listening");
        root.addView(status);

        errorLine = new TextView(this);
        errorLine.setTextColor(COL_RED);
        errorLine.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        errorLine.setGravity(Gravity.CENTER);
        errorLine.setPadding(dp(4), 0, dp(4), dp(14));
        errorLine.setVisibility(View.GONE);
        root.addView(errorLine);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        input = new EditText(this);
        input.setHint("Type here if you prefer");
        input.setHintTextColor(COL_MUTED);
        input.setTextColor(COL_TEXT);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        input.setBackground(circle(COL_AI));
        input.setBackground(rounded(COL_AI, 22));
        input.setPadding(dp(16), dp(10), dp(16), dp(10));
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(input);

        TextView send = new TextView(this);
        send.setText("Send");
        send.setTextColor(0xFFFFFFFF);
        send.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        send.setTypeface(Typeface.DEFAULT_BOLD);
        send.setGravity(Gravity.CENTER);
        send.setBackground(rounded(COL_USER, 20));
        send.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.leftMargin = dp(8);
        send.setLayoutParams(slp);
        send.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String text = input.getText().toString().trim();
                if (text.length() == 0 || busy) return;
                input.setText("");
                hideKeyboard();
                typed(text);
            }
        });
        bar.addView(send);
        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return root;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private void refresh() {
        if (status != null) status.setText(micState());
        if (mic != null) {
            mic.setBackground(circle(Store.micOn(this) ? COL_GREEN : COL_MUTED));
        }
    }

    private String micState() {
        if (!Store.micOn(this)) return "Not listening - tap the mic to start";
        return ListenService.isRunning() ? "Listening" : "Starting\u2026";
    }

    /** One tap off, one tap on. Off really stops the service and releases the microphone. */
    private void toggleMic() {
        if (Store.micOn(this)) {
            Store.setMicOn(this, false);
            ListenService.stop(this);
            if (speech != null) speech.stop();
            heard.setText("");
            answer.setText("Microphone off. Tap the mic to start listening again.");
            refresh();
        } else {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                askPermissions();
                return;
            }
            Store.setMicOn(this, true);
            ListenService.start(this);
            answer.setText("");
            refresh();
        }
    }

    // --------------------------------------------------------------- typing

    private void typed(final String text) {
        heard.setText("You: " + text);
        answer.setText("…");
        busy = true;
        new Thread(new Runnable() {
            public void run() {
                String said;
                JSONObject action = LocalActions.parse(text);
                if (action != null) {
                    said = Actions.run(MainActivity.this, action);
                    if (said == null) said = "சரி.";
                } else {
                    try {
                        said = Engine.reply(MainActivity.this, text);
                    } catch (Exception e) {
                        said = Engine.offlineLine();
                    }
                }
                final String s = said;
                runOnUiThread(new Runnable() {
                    public void run() {
                        busy = false;
                        answer.setText(s);
                        if (speech != null) speech.speak(s);
                    }
                });
            }
        }).start();
    }

    // ------------------------------------------------------------------ ui

    @Override
    public void onLine(String role, String text) {
        if (heard == null || answer == null) return;
        if ("heard".equals(role)) {
            heard.setText("Heard: " + text);
        } else if ("user".equals(role)) {
            heard.setText("You: " + text);
            answer.setText("…");
        } else {
            answer.setText(text);
        }
    }

    @Override
    public void onStatus(String s) {
        if (status == null) return;
        status.setText(s == null ? (ListenService.isRunning() ? "Listening" : "") : s);
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null && input != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        } catch (Exception ignored) {
        }
    }
}
