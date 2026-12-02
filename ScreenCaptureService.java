package com.icefishing.autodetection;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

/**
 * Captures the game display and detects one final wheel result per spin.
 *
 * Round detection is driven by measured wheel motion and settling.
 * OCR/game-label recognition is not a prerequisite because those
 * labels can be missed or arrive after the wheel has already started moving.
 */
public class ScreenCaptureService extends Service {

    private static final String TAG = "IceFishingCapture";
    private static final String CHANNEL = "ice_fishing_capture";
    private static final int NOTIFICATION_ID = 1001;

    private static final int MOVING_FRAMES_TO_START = 3;
    private static final int STABLE_FRAMES_TO_CLASSIFY = 12;
    private static final int SAME_RESULT_FRAMES = 4;

    private static final long MIN_SPIN_DURATION_MS = 1200L;
    private static final long NEW_ROUND_COOLDOWN_MS = 2500L;

    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;

    private final Handler handler =
            new Handler(Looper.getMainLooper());

    private final FrameProcessor processor =
            new FrameProcessor();

    private final ResultClassifier classifier =
            new ResultClassifier();

    private byte[] previous;

    private int stableFrames;
    private int movingFrames;
    private int sameCandidateFrames;

    private boolean roundMoving;
    private boolean resultSent;

    private String candidate;

    private long lastChangeBroadcast;
    private long roundStartedAt;
    private long lastResultAt;

    @Override
    public void onCreate() {
        super.onCreate();

        if (Build.VERSION.SDK_INT >= 26) {

            NotificationChannel channel =
                    new NotificationChannel(
                            CHANNEL,
                            "Ice Fishing screen detection",
                            NotificationManager.IMPORTANCE_LOW
                    );

            getSystemService(NotificationManager.class)
                    .createNotificationChannel(channel);
        }
    }

    @Override
    public int onStartCommand(
            Intent intent,
            int flags,
            int startId
    ) {

        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        try {

            Notification.Builder builder =
                    Build.VERSION.SDK_INT >= 26
                            ? new Notification.Builder(this, CHANNEL)
                            : new Notification.Builder(this);

            Notification notification =
                    builder
                            .setContentTitle("Ice Fishing Predictor")
                            .setContentText(
                                    "Screen monitoring active; waiting for wheel movement"
                            )
                            .setSmallIcon(android.R.drawable.ic_menu_view)
                            .setOngoing(true)
                            .build();

            if (Build.VERSION.SDK_INT >= 29) {

                startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                );

            } else {

                startForeground(
                        NOTIFICATION_ID,
                        notification
                );
            }

            int code =
                    intent.getIntExtra("resultCode", 0);

            Intent data =
                    Build.VERSION.SDK_INT >= 33
                            ? intent.getParcelableExtra(
                                    "resultData",
                                    Intent.class
                            )
                            : intent.getParcelableExtra("resultData");

            int width =
                    intent.getIntExtra("width", 0);

            int height =
                    intent.getIntExtra("height", 0);

            int density =
                    intent.getIntExtra("density", 0);

            if (data == null
                    || width <= 0
                    || height <= 0
                    || density <= 0) {

                throw new IllegalArgumentException(
                        "Missing screen capture permission or screen dimensions"
                );
            }

            stopCapture();
            resetRoundState();

            MediaProjectionManager manager =
                    (MediaProjectionManager)
                            getSystemService(MEDIA_PROJECTION_SERVICE);

            if (manager == null) {
                throw new IllegalStateException(
                        "MediaProjection service unavailable"
                );
            }

            projection =
                    manager.getMediaProjection(code, data);

            if (projection == null) {
                throw new IllegalStateException(
                        "MediaProjection unavailable"
                );
            }

            projection.registerCallback(
                    new MediaProjection.Callback() {

                        @Override
                        public void onStop() {
                            stopCapture();
                            stopSelf();
                        }

                    },
                    handler
            );

            reader =
                    ImageReader.newInstance(
                            width,
                            height,
                            android.graphics.PixelFormat.RGBA_8888,
                            3
                    );

            reader.setOnImageAvailableListener(
                    this::processLatestFrame,
                    handler
            );

            display =
                    projection.createVirtualDisplay(
                            "IceFishingScreen",
                            width,
                            height,
                            density,
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                            reader.getSurface(),
                            null,
                            handler
                    );

            if (display == null) {
                throw new IllegalStateException(
                        "Virtual display creation failed"
                );
            }

            Log.i(
                    TAG,
                    "Screen capture started: "
                            + width
                            + "x"
                            + height
            );

        } catch (Exception e) {

            Log.e(
                    TAG,
                    "Capture startup failed",
                    e
            );

            stopCapture();
            stopForeground(true);
            stopSelf();
        }

        return START_NOT_STICKY;
    }

    private void resetRoundState() {

        previous = null;

        stableFrames = 0;
        movingFrames = 0;
        sameCandidateFrames = 0;

        roundMoving = false;
        resultSent = false;

        candidate = null;

        lastChangeBroadcast = 0L;
        roundStartedAt = 0L;
        lastResultAt = 0L;
    }

    private void processLatestFrame(ImageReader source) {

        Image image = null;

        try {

            image = source.acquireLatestImage();

            if (image == null) {
                return;
            }

            byte[] current =
                    processor.extractRgbGrid(image);

            if (current == null) {
                return;
            }

            long now =
                    System.currentTimeMillis();

            if (previous != null) {

                float difference =
                        processor.calculateFrameDifference(
                                previous,
                                current
                        );

                boolean changed =
                        difference >= 5.0f;

                boolean stable =
                        difference <= 2.2f;

                if (changed) {

                    movingFrames++;

                    stableFrames = 0;
                    sameCandidateFrames = 0;
                    candidate = null;

                    if (now - lastChangeBroadcast >= 700L) {

                        lastChangeBroadcast = now;

                        broadcastScreenChange(
                                now,
                                difference
                        );
                    }

                    if (movingFrames >= MOVING_FRAMES_TO_START
                            && !roundMoving
                            && now - lastResultAt >= NEW_ROUND_COOLDOWN_MS) {

                        roundMoving = true;
                        resultSent = false;

                        roundStartedAt = now;

                        stableFrames = 0;
                        sameCandidateFrames = 0;
                        candidate = null;

                        Log.i(
                                TAG,
                                "Wheel motion detected; new round armed"
                        );
                    }

                } else {

                    movingFrames = 0;

                    if (stable) {

                        stableFrames++;

                    } else {

                        stableFrames = 0;
                        sameCandidateFrames = 0;
                        candidate = null;
                    }
                }

                boolean readyToReadResult =
                        roundMoving
                                && !resultSent
                                && stableFrames >= STABLE_FRAMES_TO_CLASSIFY
                                && now - roundStartedAt >= MIN_SPIN_DURATION_MS
                                && now - lastResultAt >= NEW_ROUND_COOLDOWN_MS;

                if (readyToReadResult) {

                    ResultClassifier.Detection detection =
                            classifier.classify(current);

                    if (detection != null
                            && detection.confidence >= 0.58f) {

                        if (detection.category.equals(candidate)) {

                            sameCandidateFrames++;

                        } else {

                            candidate = detection.category;
                            sameCandidateFrames = 1;
                        }

                        if (sameCandidateFrames >= SAME_RESULT_FRAMES) {

                            sendFinalResult(
                                    detection,
                                    now
                            );
                        }

                    } else {

                        candidate = null;
                        sameCandidateFrames = 0;
                    }
                }
            }

            previous = current;

        } catch (Exception e) {

            Log.e(
                    TAG,
                    "Frame processing failed",
                    e
            );

        } finally {

            if (image != null) {
                image.close();
            }
        }
    }

    private void broadcastScreenChange(
            long timestamp,
            float difference
    ) {

        Intent event =
                new Intent(
                        IceFishingAutoDetectionPlugin.ACTION_SCREEN_CHANGE
                );

        event.setPackage(getPackageName());

        event.putExtra(
                "timestamp",
                timestamp
        );

        event.putExtra(
                "difference",
                difference
        );

        sendBroadcast(event);
    }

    private void sendFinalResult(
            ResultClassifier.Detection detection,
            long timestamp
    ) {

        Intent event =
                new Intent(
                        IceFishingAutoDetectionPlugin.ACTION_DETECTION_RESULT
                );

        event.setPackage(getPackageName());

        event.putExtra(
                "category",
                detection.category
        );

        event.putExtra(
                "confidence",
                detection.confidence
        );

        event.putExtra(
                "timestamp",
                timestamp
        );

        event.putExtra(
                "centerX",
                detection.centerX
        );

        event.putExtra(
                "centerY",
                detection.centerY
        );

        event.putExtra(
                "radius",
                detection.radius
        );

        sendBroadcast(event);

        resultSent = true;
        roundMoving = false;

        lastResultAt = timestamp;

        movingFrames = 0;
        stableFrames = 0;
        sameCandidateFrames = 0;

        candidate = null;

        Log.i(
                TAG,
                "Final result: "
                        + detection.category
                        + " confidence="
                        + detection.confidence
                        + " wheel="
                        + detection.centerX
                        + ","
                        + detection.centerY
                        + " r="
                        + detection.radius
        );
    }

    private void stopCapture() {

        if (display != null) {

            display.release();
            display = null;
        }

        if (reader != null) {

            reader.setOnImageAvailableListener(
                    null,
                    null
            );

            reader.close();
            reader = null;
        }

        if (projection != null) {

            MediaProjection oldProjection =
                    projection;

            projection = null;

            try {

                oldProjection.stop();

            } catch (Exception ignored) {

                // Projection may already have been stopped by Android.
            }
        }
    }

    @Override
    public void onDestroy() {

        stopCapture();

        stopForeground(true);

        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {

        return null;
    }
    }
