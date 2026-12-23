package com.samuel.xapk;

import android.app.*;
import android.content.*;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.*;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.util.zip.*;

public class MainActivity extends Activity {
    private static final String ACTION = "com.samuel.xapk.STATUS";
    private TextView info;
    private Button button;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(48, 48, 48, 48);
        info = new TextView(this);
        info.setGravity(Gravity.CENTER);
        info.setText("Choisissez un fichier .xapk ou .apks.\nN'installez que des fichiers de confiance.");
        button = new Button(this);
        button.setText("Choisir le fichier");
        button.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, 1);
        });
        box.addView(info);
        box.addView(button);
        setContentView(box);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req != 1 || res != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        button.setEnabled(false);
        info.setText("Préparation...");
        new Thread(() -> install(uri)).start();
    }

    private void install(Uri uri) {
        PackageInstaller installer = getPackageManager().getPackageInstaller();
        int id = -1;
        try {
            id = installer.createSession(new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL));
            try (PackageInstaller.Session session = installer.openSession(id);
                 ZipInputStream zip = new ZipInputStream(getContentResolver().openInputStream(uri))) {
                ZipEntry e;
                int count = 0;
                byte[] buf = new byte[65536];
                while ((e = zip.getNextEntry()) != null) {
                    if (e.isDirectory() || !e.getName().endsWith(".apk")) continue;
                    try (OutputStream out = session.openWrite("part" + count++ + ".apk", 0, -1)) {
                        int n;
                        while ((n = zip.read(buf)) > 0) out.write(buf, 0, n);
                        session.fsync(out);
                    }
                }
                if (count == 0) throw new IOException("Aucun APK trouvé dans ce fichier.");
                Intent i = new Intent(this, MainActivity.class).setAction(ACTION);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT
                        | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                session.commit(PendingIntent.getActivity(this, id, i, flags).getIntentSender());
            }
        } catch (Exception ex) {
            if (id != -1) try { installer.abandonSession(id); } catch (Exception ignored) { }
            show("Erreur : " + ex.getMessage());
        }
    }

    private void show(String text) {
        runOnUiThread(() -> { info.setText(text); button.setEnabled(true); });
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (!ACTION.equals(i.getAction())) return;
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            startActivity((Intent) i.getParcelableExtra(Intent.EXTRA_INTENT));
            show("Confirmez l'installation.");
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            show("Application installée.");
        } else {
            show("Échec : " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        }
    }
}
