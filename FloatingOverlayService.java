package com.icefishing.predictor;

import android.app.Service;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

public class FloatingOverlayService extends Service {
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private View panel;
    private TextView last, state, signal, stats;
    private WindowManager.LayoutParams params;

    @Override public void onCreate() {
        super.onCreate();
        OverlayHolder.service=this;
        wm=(WindowManager)getSystemService(WINDOW_SERVICE);
        createPanel();
    }

    private void createPanel() {
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(16,12,16,12);
        box.setBackgroundColor(0xEE142330);
        TextView heading=text("ICE FISHING • LIVE",16,0xFFFFFFFF);
        box.addView(heading);
        last=text("LAST RESULT: —",14,0xFFFFFFFF); box.addView(last);
        state=text("STATUS: WAITING",13,0xFFFFD166); box.addView(state);
        signal=text("NEXT ROUND SIGNAL: COLLECTING DATA",12,0xFF8FE3CF); box.addView(signal);
        stats=text("0 results recorded",11,0xFFCCD6DD); box.addView(stats);
        TextView close=text("×  HIDE",12,0xFFFFFFFF);
        close.setGravity(Gravity.RIGHT);
        box.addView(close);
        close.setOnClickListener(v -> { if(panel!=null) wm.removeView(panel); stopSelf(); });
        int type=Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE;
        params=new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP|Gravity.LEFT;
        params.x=12; params.y=180;
        panel=box;
        box.setOnTouchListener(new View.OnTouchListener() {
            int sx,sy,ox,oy;
            public boolean onTouch(View v, MotionEvent e) {
                if(e.getAction()==MotionEvent.ACTION_DOWN){sx=(int)e.getRawX();sy=(int)e.getRawY();ox=params.x;oy=params.y;return true;}
                if(e.getAction()==MotionEvent.ACTION_MOVE){params.x=ox+(int)e.getRawX()-sx;params.y=oy+(int)e.getRawY()-sy;wm.updateViewLayout(panel,params);return true;}
                return e.getAction()==MotionEvent.ACTION_UP;
            }
        });
        wm.addView(panel,params);
    }

    private TextView text(String s,int size,int color) {
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,3,0,3);return t;
    }

    public void update(String result,String status,float confidence) {
        mainHandler.post(() -> {
            if(last==null || panel==null)return;
            last.setText("LAST RESULT: "+result);
            state.setText("STATUS: "+status);
            signal.setText("NEXT ROUND SIGNAL: "+ResultStore.signal(this));
            stats.setText(ResultStore.stats(this));
        });
    }

    @Override public int onStartCommand(Intent i,int f,int id){return START_STICKY;}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onDestroy(){if(panel!=null){try{wm.removeView(panel);}catch(Exception ignored){}panel=null;}OverlayHolder.service=null;super.onDestroy();}
}
