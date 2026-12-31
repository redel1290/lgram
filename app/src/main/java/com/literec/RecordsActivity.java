package com.literec;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.widget.*;
import java.util.ArrayList;

public class RecordsActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        show();
    }

    private void show() {
        ArrayList<String> names = new ArrayList<>();
        ArrayList<Uri> uris = new ArrayList<>();
        Uri base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        try (Cursor c = getContentResolver().query(base, new String[]{"_id", "_display_name", "_size"},
                "relative_path LIKE ?", new String[]{"Movies/LiteRec%"}, "date_added DESC")) {
            while (c.moveToNext()) {
                uris.add(ContentUris.withAppendedId(base, c.getLong(0)));
                names.add(c.getString(1) + "\n" + c.getLong(2) / 1048576 + " МБ");
            }
        }
        if (names.isEmpty()) names.add("Записів ще немає");
        ListView list = new ListView(this);
        list.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, names));
        list.setFitsSystemWindows(true);
        list.setOnItemClickListener((a, v, n, id) -> {
            if (n >= uris.size()) return;
            Uri u = uris.get(n);
            new AlertDialog.Builder(this).setItems(new String[]{"Дивитись", "Поділитися", "Видалити"}, (d, what) -> {
                if (what == 0) startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, "video/mp4")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                else if (what == 1) startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND)
                        .setType("video/mp4").putExtra(Intent.EXTRA_STREAM, u)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Поділитися"));
                else new AlertDialog.Builder(this).setMessage("Видалити запис?")
                        .setNegativeButton("Ні", null)
                        .setPositiveButton("Так", (x, y) -> {
                            try { getContentResolver().delete(u, null, null); }
                            catch (SecurityException e) { Toast.makeText(this, "Видали через галерею", Toast.LENGTH_SHORT).show(); }
                            show();
                        }).show();
            }).show();
        });
        setContentView(list);
    }
}
