package com.literec;

import android.accessibilityservice.AccessibilityService;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import java.util.ArrayList;

public class GestureService extends AccessibilityService {
    private final ArrayList<View> strips = new ArrayList<>();
    private SharedPreferences p;
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (s, key) -> {
        if (key != null && key.startsWith("g_")) rebuild();
    };

    @Override protected void onServiceConnected() {
        p = getSharedPreferences("s", 0);
        p.registerOnSharedPreferenceChangeListener(listener);
        rebuild();
    }

    private void clear() {
        for (View v : strips) getSystemService(WindowManager.class).removeView(v);
        strips.clear();
    }

    private void rebuild() {
        clear();
        boolean land = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (land && p.getInt("g_land", 0) == 0) return;
        add(Gravity.LEFT, 1);
        add(Gravity.RIGHT, -1);
    }

    private void add(int side, int direction) {
        float dp = getResources().getDisplayMetrics().density;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                (int) (p.getInt("g_width", 16) * dp),
                (int) (getResources().getDisplayMetrics().heightPixels * 0.6f),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        lp.gravity = side | Gravity.BOTTOM;
        lp.y = (int) (60 * dp);
        View v = new View(this);
        v.setOnTouchListener(new View.OnTouchListener() {
            float x, y;
            public boolean onTouch(View view, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    x = e.getRawX();
                    y = e.getRawY();
                } else if (e.getAction() == MotionEvent.ACTION_UP) {
                    float dx = (e.getRawX() - x) * direction;
                    if (dx > 30 * dp && dx > Math.abs(e.getRawY() - y)) {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        performGlobalAction(GLOBAL_ACTION_BACK);
                    }
                }
                return true;
            }
        });
        getSystemService(WindowManager.class).addView(v, lp);
        strips.add(v);
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (p != null) rebuild();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}

    @Override public void onDestroy() {
        if (p != null) p.unregisterOnSharedPreferenceChangeListener(listener);
        clear();
        super.onDestroy();
    }
}
