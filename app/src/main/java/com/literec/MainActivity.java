package com.literec;

import android.app.Activity;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.view.*;
import android.widget.*;

public class MainActivity extends Activity {
    private static final int RED = 0xFFFF3B4E, CARD = 0xFF26262F;
    private SharedPreferences p;
    private LinearLayout root;
    private Button main;
    private TextView time;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = getSharedPreferences("s", 0);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(36), dp(20), dp(24));
        text("LiteRec", 30, 0xFFFFFFFF);
        time = text("", 18, RED);
        options("Орієнтація", "mode", 0, new String[]{"Авто", "Вертик.", "Горизонт."}, new int[]{0, 1, 2});
        options("Якість", "size", 720, new String[]{"360p", "480p", "720p"}, new int[]{360, 480, 720});
        options("Кадрів за секунду", "fps", 30, new String[]{"20", "24", "30"}, new int[]{20, 24, 30});
        options("Звук", "audio", 1, new String[]{"Без", "Гра", "Мікрофон", "Обидва"}, new int[]{0, 1, 2, 3});
        options("Плаваюча кнопка", "float", 0, new String[]{"Ні", "Так"}, new int[]{0, 1});
        options("Відлік перед стартом", "count", 3, new String[]{"Без", "3 с", "5 с"}, new int[]{0, 3, 5});
        main = new Button(this);
        main.setTextSize(20);
        main.setTextColor(0xFFFFFFFF);
        main.setOnClickListener(v -> {
            if (RecService.startedAt > 0) stopService(new Intent(this, RecService.class));
            else if (p.getInt("float", 0) == 1 && !android.provider.Settings.canDrawOverlays(this))
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + getPackageName())));
            else if (p.getInt("audio", 1) > 0 && checkSelfPermission("android.permission.RECORD_AUDIO") != 0)
                requestPermissions(new String[]{"android.permission.RECORD_AUDIO"}, 3);
            else ask();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(64));
        lp.topMargin = dp(32);
        root.addView(main, lp);
        Button list = new Button(this);
        list.setText("Мої записи");
        list.setTextColor(0xFFFFFFFF);
        list.setBackground(bg(CARD));
        list.setOnClickListener(v -> startActivity(new Intent(this, RecordsActivity.class)));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-1, dp(50));
        lp2.topMargin = dp(10);
        root.addView(list, lp2);
        text("Жест «Назад»", 22, 0xFFFFFFFF);
        options("Ширина краю", "g_width", 16, new String[]{"Вузький", "Середній", "Широкий"}, new int[]{10, 16, 24});
        options("Працює в горизонтальних іграх", "g_land", 0, new String[]{"Ні", "Так"}, new int[]{0, 1});
        Button gesture = new Button(this);
        gesture.setText("Увімкнути / вимкнути жест");
        gesture.setTextColor(0xFFFFFFFF);
        gesture.setBackground(bg(CARD));
        gesture.setOnClickListener(v -> startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(-1, dp(50));
        lp3.topMargin = dp(10);
        root.addView(gesture, lp3);
        text("v1.4", 13, 0xFF777788).setGravity(Gravity.CENTER);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF16161C);
        scroll.addView(root);
        setContentView(scroll);
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setPadding(0, dp(14), 0, dp(6));
        root.addView(t);
        return t;
    }

    private GradientDrawable bg(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(14));
        return d;
    }

    private void options(String label, String key, int def, String[] names, int[] values) {
        text(label, 14, 0xFFAAAABB);
        LinearLayout row = new LinearLayout(this);
        Button[] all = new Button[names.length];
        Runnable paint = () -> {
            for (int i = 0; i < all.length; i++) all[i].setBackground(bg(p.getInt(key, def) == values[i] ? RED : CARD));
        };
        for (int i = 0; i < names.length; i++) {
            int value = values[i];
            Button x = all[i] = new Button(this);
            x.setText(names[i]);
            x.setTextSize(13);
            x.setTextColor(0xFFFFFFFF);
            x.setAllCaps(false);
            x.setPadding(0, 0, 0, 0);
            x.setOnClickListener(v -> { p.edit().putInt(key, value).apply(); paint.run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1);
            lp.setMargins(dp(3), 0, dp(3), 0);
            row.addView(x, lp);
        }
        paint.run();
        root.addView(row);
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            long start = RecService.startedAt;
            long s = start > 0 ? RecService.elapsed() / 1000 : 0;
            time.setText(start > 0 ? String.format("● %02d:%02d", s / 60, s % 60) : "");
            main.setText(start > 0 ? "Зупинити" : "Почати запис");
            main.setBackground(bg(start > 0 ? CARD : RED));
            handler.postDelayed(this, 500);
        }
    };

    @Override protected void onResume() { super.onResume(); tick.run(); }
    @Override protected void onPause() { super.onPause(); handler.removeCallbacks(tick); }

    private void ask() {
        startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(), 1);
    }

    @Override public void onRequestPermissionsResult(int req, String[] names, int[] results) {
        if (req == 3) ask();
    }

    @Override protected void onActivityResult(int req, int result, Intent data) {
        if (req != 1 || result != RESULT_OK) return;
        startForegroundService(new Intent(this, RecService.class).putExtra("data", data));
        moveTaskToBack(true);
    }
}
