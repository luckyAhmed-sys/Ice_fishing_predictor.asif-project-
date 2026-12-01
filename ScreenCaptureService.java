package com.icefishing.predictor;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.Log;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import androidx.core.app.NotificationCompat;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.nio.ByteBuffer;

public class ScreenCaptureService extends Service {
    public static final String EXTRA_RESULT_CODE="resultCode";
    public static final String EXTRA_RESULT_DATA="resultData";
    private static final String CHANNEL="ice_capture";
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private HandlerThread thread;
    private Handler handler;
    private WheelAnalyzer analyzer;
    private TextRecognizer recognizer;
    private long lastOcr=0;
    private volatile String gameState="GAME SCREEN";
    private int screenW,screenH,density;
    private long lastAnalyzedAt=0;

    @Override public void onCreate() {
        super.onCreate();
        analyzer=new WheelAnalyzer();
        recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        thread=new HandlerThread("IceFrameReader");thread.start();handler=new Handler(thread.getLooper());
        createChannel();
    }

    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        startForeground(77,notification());
        if(intent==null)return START_NOT_STICKY;
        int code=intent.getIntExtra(EXTRA_RESULT_CODE,0);
        Intent data=android.os.Build.VERSION.SDK_INT>=33
                ? intent.getParcelableExtra(EXTRA_RESULT_DATA,Intent.class)
                : intent.getParcelableExtra(EXTRA_RESULT_DATA);
        if(data==null){stopSelf();return START_NOT_STICKY;}
        try {
            MediaProjectionManager m=(MediaProjectionManager)getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            projection=m.getMediaProjection(code,data);
            projection.registerCallback(new MediaProjection.Callback() {
                @Override public void onStop() { stopSelf(); }
            }, handler);
            DisplayMetrics dm=new DisplayMetrics();
            WindowManager w=(WindowManager)getSystemService(WINDOW_SERVICE);
            w.getDefaultDisplay().getRealMetrics(dm);
            screenW=dm.widthPixels;screenH=dm.heightPixels;density=dm.densityDpi;
            reader=ImageReader.newInstance(screenW,screenH,PixelFormat.RGBA_8888,2);
            display=projection.createVirtualDisplay("IceFishingCapture",screenW,screenH,density,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,handler);
            reader.setOnImageAvailableListener(r -> processFrame(r),handler);
        } catch(Exception e) { stopSelf(); }
        return START_STICKY;
    }

    private void processFrame(ImageReader r) {
        Image image=null;
        try {
            image=r.acquireLatestImage();
            if(image==null)return;
            Image.Plane plane=image.getPlanes()[0];
            ByteBuffer buffer=plane.getBuffer();
            int pixelStride=plane.getPixelStride(), rowStride=plane.getRowStride();
            int rowPadding=rowStride-pixelStride*screenW;
            Bitmap padded=Bitmap.createBitmap(screenW+rowPadding/pixelStride,screenH,Bitmap.Config.ARGB_8888);
            padded.copyPixelsFromBuffer(buffer);
            Bitmap frame=Bitmap.createBitmap(padded,0,0,screenW,screenH);
            padded.recycle();
            long now=System.currentTimeMillis();
            if(now-lastAnalyzedAt>=350) {
                lastAnalyzedAt=now;
                WheelAnalyzer.Outcome o=analyzer.analyze(frame);
                if(o.newResult)ResultStore.add(this,o.category,o.confidence);
                FloatingOverlayService overlay=OverlayHolder.service;
                if(overlay!=null)overlay.update(ResultStore.last(this),o.state,o.confidence);
            }
            if(now-lastOcr>1800){lastOcr=now;runOcr(frame);}
            frame.recycle();
        } catch(Exception e) {
            Log.e("IceFishingCapture", "Frame processing failed", e);
        } finally { if(image!=null)image.close(); }
    }

    private void runOcr(Bitmap bitmap) {
        Bitmap ocrCopy=null;
        try {
            // ML Kit runs asynchronously; give it a private bitmap that remains alive
            // after the ImageReader frame is closed and recycled.
            ocrCopy=bitmap.copy(Bitmap.Config.ARGB_8888, false);
            InputImage input=InputImage.fromBitmap(ocrCopy,0);
            Bitmap ownedCopy=ocrCopy;
            recognizer.process(input)
                .addOnSuccessListener(result -> {
                    String t=result.getText().toUpperCase();
                    if(t.contains("PLACE YOUR BETS"))gameState="BETTING";
                    else if(t.contains("NEXT GAME SOON"))gameState="NEXT GAME";
                })
                .addOnCompleteListener(task -> ownedCopy.recycle());
        } catch(Exception e) {
            if(ocrCopy!=null && !ocrCopy.isRecycled())ocrCopy.recycle();
            Log.w("IceFishingCapture", "OCR skipped", e);
        }
    }

    private Notification notification() {
        return new NotificationCompat.Builder(this,CHANNEL)
                .setContentTitle("Ice Fishing Predictor")
                .setContentText("Reading game screen")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setOngoing(true).build();
    }
    private void createChannel() {
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel c=new NotificationChannel(CHANNEL,"Screen detection",NotificationManager.IMPORTANCE_LOW);
            ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(c);
        }
    }
    @Override public void onDestroy() {
        try{if(display!=null)display.release();}catch(Exception ignored){}
        try{if(reader!=null)reader.close();}catch(Exception ignored){}
        try{if(projection!=null)projection.stop();}catch(Exception ignored){}
        if(recognizer!=null)recognizer.close();
        if(thread!=null)thread.quitSafely();
        OverlayHolder.service=null;
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent i){return null;}
}
