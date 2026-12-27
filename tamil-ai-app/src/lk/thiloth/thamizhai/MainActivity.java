package lk.thiloth.thamizhai;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaRecorder;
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
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private static final String PREFS = "thamizh_ai";
    private static final String KEY_HISTORY = "history";
    private static final String KEY_MODEL = "model";
    private static final String KEY_API = "api_key";

    private static final String MODEL_DEFAULT = "openai/gpt-oss-120b";
    private static final String[] MODELS = {
            "openai/gpt-oss-120b",
            "openai/gpt-oss-20b",
            "qwen/qwen3.8-27b"
    };
    private static final String[] MODEL_LABELS = {
            "gpt-oss-120b — புத்திசாலி (default)",
            "gpt-oss-20b — வேகமா",
            "qwen3.8-27b — வேற ஒரு மாடல்"
    };

    private static final String SYSTEM_PROMPT =
            "நீங்கள் 'தமிழ் AI' — தமிழ் பேசும் உதவியாளர். எப்போதும் தமிழில் பதில் சொல்லுங்கள்; "
          + "தேவைப்பட்டால் ஆங்கில தொழில்நுட்ப சொற்கள் கலக்கலாம். பயனர் தங்கிலீஷ் (ஆங்கில எழுத்தில் தமிழ்) "
          + "அல்லது ஆங்கிலம் கலந்து எழுதினாலும் புரிந்து கொள்ளுங்கள். சுருக்கமா, நண்பா, நேரடியா பதில் "
          + "சொல்லுங்கள் — பொதுவா 2 முதல் 5 வரி. விரிவான விளக்கம் கேட்டா மட்டும் நீளமா எழுதுங்கள். "
          + "உங்களை ChatGPT, OpenAI அல்லது Groq என்று சொல்லாதீர்கள்; நீங்கள் தமிழ் AI.";

    private static final int COL_BG = 0xFF0F1115;
    private static final int COL_BAR = 0xFF16181D;
    private static final int COL_AI = 0xFF22262E;
    private static final int COL_USER = 0xFF2563EB;
    private static final int COL_TEXT = 0xFFF2F4F7;
    private static final int COL_MUTED = 0xFF8A9099;
    private static final int COL_INPUT = 0xFF22262E;
    private static final int COL_REC = 0xFFE5484D;
    private static final int COL_SEND_OFF = 0xFF2A3A55;

    private SharedPreferences prefs;
    private String model;
    private String apiKey;

    private LinearLayout messages;
    private ScrollView scroll;
    private EditText input;
    private TextView sendBtn;
    private TextView micBtn;
    private TextView status;
    private TextView modelLabel;

    private final List<String[]> history = new ArrayList<String[]>();
    private boolean busy = false;
    private boolean savingKey = false;
    private boolean recording = false;
    private MediaRecorder recorder;
    private File clipFile;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Runnable autoStop;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        model = prefs.getString(KEY_MODEL, MODEL_DEFAULT);
        apiKey = prefs.getString(KEY_API, "");
        if (apiKey == null) apiKey = "";
        apiKey = apiKey.trim();

        if (apiKey.length() == 0) {
            showSetup();
        } else {
            startChat();
        }
    }

    /** Builds the chat screen. Called on every normal launch and right after the key is saved. */
    private void startChat() {
        setContentView(buildUi());
        loadHistory();

        if (history.isEmpty()) {
            addBubble("assistant",
                    "வணக்கம்! நான் தமிழ் AI. என்ன வேணும் னு கேளுங்க — தமிழ்லயோ, "
                  + "தங்கிலீஷ்லயோ எழுதலாம். கீழ இடது பக்கம் 🎤 அழுத்தி பேசவும் முடியும்.");
        } else {
            for (int i = 0; i < history.size(); i++) {
                String[] m = history.get(i);
                addBubble(m[0], m[1]);
            }
        }
        updateHeader();
    }

    /** First launch only: ask for the Groq key. Nothing is shipped inside the app. */
    private void showSetup() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(COL_BG);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(40), dp(24), dp(24));
        sv.addView(box, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText("தமிழ் AI");
        title.setTextColor(COL_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(title);

        TextView sub = new TextView(this);
        sub.setText("ஒரே ஒரு step: உங்க Groq API key-ஐ paste பண்ணுங்க.\n"
                + "இது உங்க phone-ல மட்டும் சேமிக்கும். Groq-க்கு மட்டும் தான் போகும், வேற எங்கயும் அனுப்பாது.");
        sub.setTextColor(COL_MUTED);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setLineSpacing(dp(3), 1f);
        sub.setPadding(0, dp(10), 0, dp(18));
        box.addView(sub);

        final EditText keyField = new EditText(this);
        keyField.setHint("உங்க Groq key-ஐ இங்க paste பண்ணுங்க");
        keyField.setHintTextColor(COL_MUTED);
        keyField.setTextColor(COL_TEXT);
        keyField.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        keyField.setSingleLine(true);
        keyField.setBackground(round(COL_INPUT, 12));
        keyField.setPadding(dp(14), dp(14), dp(14), dp(14));
        keyField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        box.addView(keyField);

        final TextView save = new TextView(this);
        save.setText("சேமி");
        save.setTextColor(0xFFFFFFFF);
        save.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        save.setTypeface(Typeface.DEFAULT_BOLD);
        save.setGravity(Gravity.CENTER);
        save.setBackground(round(COL_USER, 12));
        save.setPadding(0, dp(14), 0, dp(14));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(18);
        box.addView(save, slp);

        TextView help = new TextView(this);
        help.setText("Key எங்க கிடைக்கும்: console.groq.com → sign in → API Keys → Create API Key "
                + "→ copy பண்ணி மேல paste பண்ணுங்க.");
        help.setTextColor(COL_MUTED);
        help.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        help.setLineSpacing(dp(2), 1f);
        help.setPadding(0, dp(18), 0, 0);
        box.addView(help);

        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (savingKey) return;
                final String k = keyField.getText().toString().trim();
                if (k.length() < 20) {
                    toast("Key முழுசா paste ஆகல");
                    return;
                }
                savingKey = true;
                save.setText("சரி பாக்கிறேன்…");
                new Thread(new Runnable() {
                    public void run() {
                        boolean ok = false;
                        String errMsg = null;
                        try {
                            GroqClient.checkKey(k);
                            ok = true;
                        } catch (GroqClient.ApiException e) {
                            errMsg = (e.status == 401 || e.status == 403)
                                    ? "இந்த key வேலை செய்யல. மறுபடி copy பண்ணுங்க."
                                    : "Groq-க்கு சேரல (" + e.status + "). மறுபடி முயற்சி பண்ணுங்க.";
                        } catch (Exception e) {
                            errMsg = null;
                        }
                        final boolean good = ok;
                        final String msg = errMsg;
                        ui.post(new Runnable() {
                            public void run() {
                                savingKey = false;
                                save.setText("சேமி");
                                if (good) {
                                    saveKey(k);
                                    startChat();
                                } else if (msg != null) {
                                    toast(msg);
                                } else {
                                    saveKey(k);
                                    startChat();
                                    toast("Internet இல்ல, key சேமிச்சிட்டேன்");
                                }
                            }
                        });
                    }
                }).start();
            }
        });

        setContentView(sv);
    }

    private void saveKey(String k) {
        apiKey = k;
        prefs.edit().putString(KEY_API, k).apply();
    }

    // ---------------------------------------------------------------- UI

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COL_BG);

        // ---- header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(COL_BAR);
        header.setPadding(dp(16), dp(12), dp(12), dp(12));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titles.setLayoutParams(tl);

        TextView title = new TextView(this);
        title.setText("தமிழ் AI");
        title.setTextColor(COL_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titles.addView(title);

        modelLabel = new TextView(this);
        modelLabel.setTextColor(COL_MUTED);
        modelLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        titles.addView(modelLabel);
        header.addView(titles);

        TextView gear = new TextView(this);
        gear.setText("⚙");
        gear.setTextColor(COL_MUTED);
        gear.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        gear.setPadding(dp(12), dp(4), dp(8), dp(4));
        gear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openSettings();
            }
        });
        header.addView(gear);
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- messages
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(COL_BG);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        scroll.setLayoutParams(slp);

        messages = new LinearLayout(this);
        messages.setOrientation(LinearLayout.VERTICAL);
        messages.setPadding(dp(12), dp(8), dp(12), dp(8));
        scroll.addView(messages, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll);

        // ---- status line
        status = new TextView(this);
        status.setTextColor(COL_MUTED);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        status.setPadding(dp(16), dp(2), dp(16), dp(4));
        status.setVisibility(View.GONE);
        root.addView(status);

        // ---- input bar
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.BOTTOM);
        bar.setBackgroundColor(COL_BAR);
        bar.setPadding(dp(8), dp(8), dp(8), dp(8));

        micBtn = new TextView(this);
        micBtn.setText("🎤");
        micBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        micBtn.setGravity(Gravity.CENTER);
        micBtn.setTextColor(0xFFFFFFFF);
        micBtn.setBackground(round(COL_AI, 24));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(48), dp(48));
        mlp.rightMargin = dp(8);
        micBtn.setLayoutParams(mlp);
        micBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (recording) stopRecording(); else startRecording();
            }
        });
        bar.addView(micBtn);

        input = new EditText(this);
        input.setHint("உங்கள் கேள்வியை எழுதுங்கள்…");
        input.setHintTextColor(COL_MUTED);
        input.setTextColor(COL_TEXT);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        input.setBackground(round(COL_INPUT, 22));
        input.setPadding(dp(16), dp(12), dp(16), dp(12));
        input.setMinHeight(dp(48));
        input.setMaxLines(4);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.rightMargin = dp(8);
        input.setLayoutParams(ilp);
        bar.addView(input);

        sendBtn = new TextView(this);
        sendBtn.setText("அனுப்பு");
        sendBtn.setTextColor(0xFFFFFFFF);
        sendBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        sendBtn.setTypeface(Typeface.DEFAULT_BOLD);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setBackground(round(COL_USER, 22));
        sendBtn.setPadding(dp(16), dp(14), dp(16), dp(14));
        sendBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                send();
            }
        });
        bar.addView(sendBtn);

        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return root;
    }

    private void updateHeader() {
        modelLabel.setText(model.replace("openai/", "") + "  •  Groq");
    }

    private TextView addBubble(String role, String text) {
        boolean me = "user".equals(role);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(me ? Gravity.END : Gravity.START);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(4);
        rlp.bottomMargin = dp(4);
        row.setLayoutParams(rlp);

        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COL_TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tv.setLineSpacing(dp(3), 1f);
        tv.setPadding(dp(14), dp(10), dp(14), dp(10));
        tv.setBackground(round(me ? COL_USER : COL_AI, 16));
        tv.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.82f));
        tv.setTextIsSelectable(true);
        row.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        messages.addView(row);
        scrollDown();
        return tv;
    }

    private void scrollDown() {
        scroll.post(new Runnable() {
            public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    private void showStatus(String text) {
        if (text == null) {
            status.setVisibility(View.GONE);
        } else {
            status.setText(text);
            status.setVisibility(View.VISIBLE);
        }
    }

    private void setBusy(boolean b) {
        busy = b;
        sendBtn.setBackground(round(b ? COL_SEND_OFF : COL_USER, 22));
    }

    // ------------------------------------------------------------- sending

    private void send() {
        final String text = input.getText().toString().trim();
        if (text.length() == 0 || busy || recording) return;
        input.setText("");
        hideKeyboard();

        addBubble("user", text);
        history.add(new String[]{"user", text});
        saveHistory();

        setBusy(true);
        showStatus("பதில் வருது…");
        final TextView pending = addBubble("assistant", "…");

        List<String[]> window = new ArrayList<String[]>(history);
        if (window.size() > 20) {
            window = window.subList(window.size() - 20, window.size());
        }
        final List<String[]> sendList = window;

        new Thread(new Runnable() {
            public void run() {
                String reply = null;
                String error = null;
                try {
                    String effort = model.startsWith("openai/gpt-oss") ? "low" : null;
                    reply = GroqClient.chat(apiKey, model, SYSTEM_PROMPT, sendList, 900, effort);
                } catch (GroqClient.ApiException e) {
                    error = friendlyError(e);
                } catch (Exception e) {
                    error = "Internet சேரல அல்லது பதில் வரல. Wi-Fi / mobile data செக் பண்ணி மறுபடி முயற்சி பண்ணுங்க.";
                }
                final String r = reply;
                final String err = error;
                ui.post(new Runnable() {
                    public void run() {
                        setBusy(false);
                        showStatus(null);
                        if (r != null) {
                            pending.setText(r);
                            history.add(new String[]{"assistant", r});
                            saveHistory();
                            scrollDown();
                        } else {
                            messages.removeView((View) pending.getParent());
                            addBubble("assistant", err);
                        }
                    }
                });
            }
        }).start();
    }

    private String friendlyError(GroqClient.ApiException e) {
        if (e.status == 401 || e.status == 403) {
            return "Groq API key வேலை செய்யல. மேல ⚙ அழுத்தி key சரி பண்ணுங்க.";
        }
        if (e.status == 429) {
            return "Groq-ல இப்போ அளவு முடிஞ்சிடுச்சு (நிமிஷத்துக்கு 10 கேள்வி, நாளைக்கு 100). "
                 + "ஒரு நிமிஷம் கழிச்சு மறுபடி அனுப்புங்க.";
        }
        if (e.status >= 500) {
            return "Groq server-ல தற்காலிக பிரச்சனை. கொஞ்சம் நேரம் கழிச்சு மறுபடி முயற்சி பண்ணுங்க.";
        }
        if (e.status == 400) {
            return "இந்த மாடல் இப்போ வேலை செய்யல. ⚙-ல வேற மாடல் தேர்ந்தெடுங்க.";
        }
        return "பதில் வரல (" + e.status + "). மறுபடி முயற்சி பண்ணுங்க.";
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
    }

    // --------------------------------------------------------------- voice

    private void startRecording() {
        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 7);
            return;
        }
        if (busy) return;
        try {
            clipFile = new File(getCacheDir(), "voice.m4a");
            if (clipFile.exists() && !clipFile.delete()) {
                // keep going; MediaRecorder will overwrite
            }
            recorder = new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioSamplingRate(16000);
            recorder.setAudioEncodingBitRate(32000);
            recorder.setAudioChannels(1);
            recorder.setOutputFile(clipFile.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            recording = true;
            micBtn.setText("■");
            micBtn.setBackground(round(COL_REC, 24));
            showStatus("பேசுங்க… முடிஞ்சதும் ■ அழுத்துங்க (60 வினாடி வரை)");
            autoStop = new Runnable() {
                public void run() {
                    if (recording) stopRecording();
                }
            };
            ui.postDelayed(autoStop, 60000);
        } catch (Exception e) {
            recording = false;
            releaseRecorder();
            micBtn.setText("🎤");
            micBtn.setBackground(round(COL_AI, 24));
            showStatus(null);
            toast("பதிவு தொடங்கல: " + e.getMessage());
        }
    }

    private void stopRecording() {
        if (!recording) return;
        recording = false;
        if (autoStop != null) ui.removeCallbacks(autoStop);
        micBtn.setText("🎤");
        micBtn.setBackground(round(COL_AI, 24));
        try {
            recorder.stop();
        } catch (Exception e) {
            releaseRecorder();
            showStatus(null);
            toast("பதிவு கிடைக்கல, மறுபடி முயற்சி பண்ணுங்க");
            return;
        }
        releaseRecorder();
        transcribeClip();
    }

    private void releaseRecorder() {
        if (recorder != null) {
            try {
                recorder.release();
            } catch (Exception ignored) {
            }
            recorder = null;
        }
    }

    private void transcribeClip() {
        if (clipFile == null || !clipFile.exists() || clipFile.length() < 1200) {
            showStatus(null);
            toast("ஒண்ணும் கேக்கல, மறுபடி பேசுங்க");
            return;
        }
        showStatus("எழுத்தா மாத்துறேன்…");
        final File f = clipFile;
        new Thread(new Runnable() {
            public void run() {
                String text = null;
                String err = null;
                try {
                    byte[] audio = readFile(f);
                    text = GroqClient.transcribe(apiKey, audio, "voice.m4a", "ta");
                } catch (GroqClient.ApiException e) {
                    err = friendlyError(e);
                } catch (Exception e) {
                    err = "குரல் அனுப்ப முடியல. Internet செக் பண்ணுங்க.";
                }
                final String t = text;
                final String e2 = err;
                ui.post(new Runnable() {
                    public void run() {
                        showStatus(null);
                        if (t != null && t.length() > 0) {
                            input.setText(t);
                            input.setSelection(input.getText().length());
                            toast("எழுத்தா மாத்திட்டேன் — சரி பாத்து அனுப்பு அழுத்துங்க");
                        } else if (e2 != null) {
                            toast(e2);
                        } else {
                            toast("குரல் கேக்கல, மறுபடி பேசுங்க");
                        }
                    }
                });
            }
        }).start();
    }

    private byte[] readFile(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == 7) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                startRecording();
            } else {
                toast("மைக் அனுமதி இல்லாம பேச முடியாது. Settings-ல அனுமதி கொடுங்க.");
            }
        }
    }

    // ------------------------------------------------------------ settings

    private void openSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));

        TextView mTitle = new TextView(this);
        mTitle.setText("மாடல்");
        mTitle.setTextColor(COL_MUTED);
        mTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        box.addView(mTitle);

        final RadioGroup group = new RadioGroup(this);
        for (int i = 0; i < MODELS.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(i + 1);
            rb.setText(MODEL_LABELS[i]);
            rb.setTextColor(COL_TEXT);
            rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            if (MODELS[i].equals(model)) rb.setChecked(true);
            group.addView(rb);
        }
        box.addView(group);

        TextView kTitle = new TextView(this);
        kTitle.setText("Groq API key");
        kTitle.setTextColor(COL_MUTED);
        kTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        kTitle.setPadding(0, dp(12), 0, 0);
        box.addView(kTitle);

        final EditText keyField = new EditText(this);
        keyField.setText(apiKey);
        keyField.setTextColor(COL_TEXT);
        keyField.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        keyField.setSingleLine(true);
        keyField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        box.addView(keyField);

        AlertDialog.Builder b = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert);
        b.setTitle("அமைப்புகள்");
        b.setView(box);
        b.setPositiveButton("சேமி", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                int id = group.getCheckedRadioButtonId();
                if (id >= 1 && id <= MODELS.length) model = MODELS[id - 1];
                String k = keyField.getText().toString().trim();
                if (k.length() > 10) apiKey = k;
                prefs.edit().putString(KEY_MODEL, model).putString(KEY_API, apiKey).apply();
                updateHeader();
                toast("சேமிச்சிட்டேன்");
            }
        });
        b.setNeutralButton("Chat அழி", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                history.clear();
                messages.removeAllViews();
                saveHistory();
                addBubble("assistant", "புது chat. என்ன வேணும்?");
            }
        });
        b.setNegativeButton("ரத்து", null);
        b.show();
    }

    // -------------------------------------------------------------- storage

    private void loadHistory() {
        history.clear();
        String raw = prefs.getString(KEY_HISTORY, null);
        if (raw == null) return;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                history.add(new String[]{o.getString("r"), o.getString("c")});
            }
        } catch (Exception ignored) {
        }
    }

    private void saveHistory() {
        try {
            JSONArray arr = new JSONArray();
            int from = Math.max(0, history.size() - 40);
            for (int i = from; i < history.size(); i++) {
                JSONObject o = new JSONObject();
                o.put("r", history.get(i)[0]);
                o.put("c", history.get(i)[1]);
                arr.put(o);
            }
            prefs.edit().putString(KEY_HISTORY, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (recording) {
            recording = false;
            try {
                recorder.stop();
            } catch (Exception ignored) {
            }
            releaseRecorder();
        }
    }
}
