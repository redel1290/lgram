package com.literec;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;

public class QuickActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b == null) startActivityForResult(
                getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(), 1);
    }

    @Override protected void onActivityResult(int req, int result, Intent data) {
        if (result == RESULT_OK) startForegroundService(new Intent(this, RecService.class).putExtra("data", data));
        finish();
    }
}
