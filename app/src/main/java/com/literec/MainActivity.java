package com.literec;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.*;

public class MainActivity extends Activity {
    private Spinner size, fps;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 96, 48, 48);
        size = spinner(root, "Якість (p)", "360", "480", "720");
        size.setSelection(1);
        fps = spinner(root, "FPS запису", "20", "24", "30");
        button(root, "Почати запис").setOnClickListener(v -> startActivityForResult(
                getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(), 1));
        button(root, "Зупинити").setOnClickListener(v -> stopService(new Intent(this, RecService.class)));
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
    }

    private Spinner spinner(LinearLayout root, String label, String... items) {
        TextView t = new TextView(this);
        t.setText(label);
        root.addView(t);
        Spinner s = new Spinner(this);
        s.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        root.addView(s);
        return s;
    }

    private Button button(LinearLayout root, String text) {
        Button x = new Button(this);
        x.setText(text);
        root.addView(x);
        return x;
    }

    @Override protected void onActivityResult(int req, int result, Intent data) {
        if (req != 1 || result != RESULT_OK) return;
        startForegroundService(new Intent(this, RecService.class)
                .putExtra("data", data)
                .putExtra("size", Integer.parseInt((String) size.getSelectedItem()))
                .putExtra("fps", Integer.parseInt((String) fps.getSelectedItem())));
        moveTaskToBack(true);
    }
}
