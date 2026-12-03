package com.myadblocker;

import android.app.Activity;
import android.content.*;
import android.net.VpnService;
import android.os.*;
import android.widget.*;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;

public class MainActivity extends Activity {
    private static final String[] LISTS = {
            "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt",
            "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"};
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView status, logView;
    private Button toggle, update;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);
        box.setFitsSystemWindows(true);

        status = new TextView(this);
        status.setTextSize(20);
        box.addView(status);

        toggle = button(box, "Turn ON", () -> {
            if (BlockerService.running) {
                startService(new Intent(this, BlockerService.class).setAction(BlockerService.STOP));
            } else {
                Intent ask = VpnService.prepare(this);
                if (ask != null) startActivityForResult(ask, 1);
                else startBlocker();
            }
        });
        update = button(box, "Update filters", this::download);

        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        CheckBox boot = new CheckBox(this);
        boot.setText("Start when phone starts");
        boot.setChecked(prefs.getBoolean("boot", false));
        boot.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean("boot", on).apply());
        box.addView(boot);

        EditText domain = new EditText(this);
        domain.setHint("example.com");
        domain.setSingleLine(true);
        box.addView(domain);
        button(box, "Block domain", () -> rule(domain, false));
        button(box, "Allow domain", () -> rule(domain, true));

        logView = new TextView(this);
        logView.setTextSize(12);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(logView);
        box.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(box);

        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
        new Thread(() -> Core.load(getFilesDir())).start();
    }

    private Button button(LinearLayout box, String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(v -> action.run());
        box.addView(b);
        return b;
    }

    private void startBlocker() {
        Intent service = new Intent(this, BlockerService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(service);
        else startService(service);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == 1 && result == RESULT_OK) startBlocker();
    }

    private void rule(EditText field, boolean allow) {
        try {
            if (Core.addRule(getFilesDir(), field.getText().toString(), allow)) {
                field.setText("");
                toast("Saved");
            } else toast("Enter a domain such as example.com");
        } catch (IOException e) {
            toast(e.getMessage());
        }
    }

    private void download() {
        update.setEnabled(false);
        update.setText("Downloading...");
        new Thread(() -> {
            String message;
            try {
                File tmp = new File(getFilesDir(), "blocklist.tmp");
                try (OutputStream out = new FileOutputStream(tmp)) {
                    for (String url : LISTS) {
                        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                        c.setConnectTimeout(30000);
                        c.setReadTimeout(30000);
                        try (InputStream in = c.getInputStream()) {
                            byte[] buffer = new byte[8192];
                            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                        }
                        out.write('\n');
                    }
                }
                if (!tmp.renameTo(new File(getFilesDir(), "blocklist.txt"))) throw new IOException("save failed");
                Core.load(getFilesDir());
                message = "Filters updated: " + Core.size() + " domains";
            } catch (Exception e) {
                message = "Update failed: " + e.getMessage();
            }
            String text = message;
            handler.post(() -> {
                update.setEnabled(true);
                update.setText("Update filters");
                toast(text);
            });
        }).start();
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            status.setText((BlockerService.running ? "ON" : "OFF") + "  |  Blocked: " + BlockerService.blocked.get());
            toggle.setText(BlockerService.running ? "Turn OFF" : "Turn ON");
            logView.setText(String.join("\n", BlockerService.log));
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onResume() { super.onResume(); handler.post(tick); }

    @Override
    protected void onPause() { super.onPause(); handler.removeCallbacks(tick); }
}
