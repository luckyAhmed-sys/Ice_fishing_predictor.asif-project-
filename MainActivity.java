package com.icefishing.predictor;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int REQUEST_CAPTURE = 4102;
    private MediaProjectionManager projectionManager;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        projectionManager = (MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
        buildScreen();
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(28, 36, 28, 24);
        root.setBackgroundColor(0xFF101820);
        TextView title = new TextView(this);
        title.setText("ICE FISHING PREDICTOR");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(24);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 10, 0, 24);
        root.addView(title);

        TextView info = new TextView(this);
        info.setText("Automatic screen reading • Final wheel result • Floating panel\n\nSignal is statistical only and does not guarantee the next result.");
        info.setTextColor(0xFFDCE6EE);
        info.setTextSize(16);
        info.setPadding(4, 8, 4, 24);
        root.addView(info);

        Button start = button("START AUTO DETECTION");
        start.setOnClickListener(v -> startDetection());
        root.addView(start);

        Button stop = button("STOP DETECTION");
        stop.setOnClickListener(v -> {
            stopService(new Intent(this, ScreenCaptureService.class));
            stopService(new Intent(this, FloatingOverlayService.class));
            Toast.makeText(this, "Detection stopped", Toast.LENGTH_SHORT).show();
        });
        root.addView(stop);

        Button overlay = button("OPEN OVERLAY PERMISSION");
        overlay.setOnClickListener(v -> openOverlaySettings());
        root.addView(overlay);

        TextView note = new TextView(this);
        note.setText("\nKeep the game visible while capture is active. Android will show a screen-sharing notification. Allow display-over-other-apps permission for the floating panel.");
        note.setTextColor(0xFFB7C6D2);
        note.setTextSize(13);
        root.addView(note);
        setContentView(root);
    }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, 10, 0, 10);
        b.setLayoutParams(p);
        return b;
    }

    private void startDetection() {
        if (!Settings.canDrawOverlays(this)) {
            openOverlaySettings();
            Toast.makeText(this, "Allow display over other apps, then press Start again", Toast.LENGTH_LONG).show();
            return;
        }
        startService(new Intent(this, FloatingOverlayService.class));
        startActivityForResult(projectionManager.createScreenCaptureIntent(), REQUEST_CAPTURE);
    }

    private void openOverlaySettings() {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CAPTURE) {
            if (resultCode == RESULT_OK && data != null) {
                Intent service = new Intent(this, ScreenCaptureService.class);
                service.putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode);
                service.putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data);
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(service);
                else startService(service);
                Toast.makeText(this, "Screen detection started", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Screen capture permission was not granted", Toast.LENGTH_LONG).show();
            }
        }
    }
}
