package com.icefishing.predictor;

import android.graphics.Bitmap;
import android.graphics.Color;

/**
 * Round-aware wheel analyzer.
 * A result is accepted only after:
 * 1) OCR has seen PLACE YOUR BETS for the current round,
 * 2) the wheel has visibly moved,
 * 3) OCR has transitioned to NEXT GAME SOON,
 * 4) the wheel image has remained stable and the same sector wins repeated votes.
 */
public final class WheelAnalyzer {
    public static final class Outcome {
        public final String category, state;
        public final float confidence;
        public final boolean newResult;
        Outcome(String c, String s, float f, boolean n) {
            category = c; state = s; confidence = f; newResult = n;
        }
    }

    private final WheelCalibration calibration = new WheelCalibration();
    private final ResultClassifier classifier = new ResultClassifier();

    private int stableFrames, movingFrames, candidateFrames;
    private int[] previousSignature;
    private String candidate = "", lastCategory = "—";
    private boolean roundArmed, movementSeen, resultRecordedThisRound;
    private WheelCalibration.Geometry geometry;
    private long lastGeometrySearch;
    private int sourceWidth = -1, sourceHeight = -1;

    public synchronized Outcome analyze(Bitmap bitmap, String gameState) {
        if (bitmap == null || bitmap.isRecycled())
            return out(lastCategory, "WAITING FOR GAME SCREEN", 0, false);

        String gs = gameState == null ? "UNKNOWN" : gameState;
        boolean betting = "BETTING".equals(gs);
        boolean nextGame = "NEXT GAME".equals(gs);

        // A fresh BETTING screen arms the next round. Do not re-arm repeatedly
        // while the same BETTING screen remains visible after a result.
        if (betting && resultRecordedThisRound) {
            resetForNewRound();
        }
        if (betting && !resultRecordedThisRound) roundArmed = true;

        int w = bitmap.getWidth(), h = bitmap.getHeight();
        if (w != sourceWidth || h != sourceHeight) {
            sourceWidth = w; sourceHeight = h;
            geometry = null; previousSignature = null;
            stableFrames = movingFrames = candidateFrames = 0;
            candidate = ""; movementSeen = false;
        }

        byte[] grid = toGrid(bitmap);
        long now = System.currentTimeMillis();
        if ((geometry == null && now - lastGeometrySearch >= 2000)
                || now - lastGeometrySearch >= 10000) {
            geometry = calibration.locate(grid);
            lastGeometrySearch = now;
            previousSignature = null;
            stableFrames = movingFrames = 0;
        }
        if (geometry == null)
            return out(lastCategory, "SEARCHING FOR WHEEL", 0, false);

        int[] signature = signature(grid, geometry);
        float diff = difference(previousSignature, signature);
        previousSignature = signature;

        // Ignore initial frame / calibration changes; require consecutive
        // visual movement before treating this as a spin.
        if (diff >= 6f) {
            movingFrames++;
            stableFrames = 0;
            candidateFrames = 0;
            candidate = "";
            if (movingFrames >= 3 && roundArmed && !resultRecordedThisRound)
                movementSeen = true;
        } else {
            movingFrames = 0;
            if (diff <= 3.5f) stableFrames++;
            else {
                stableFrames = 0;
                candidateFrames = 0;
                candidate = "";
            }
        }

        if (!roundArmed)
            return out(lastCategory, "WAITING FOR PLACE YOUR BETS", 0, false);
        if (resultRecordedThisRound)
            return out(lastCategory, "RESULT RECORDED — WAITING FOR NEXT ROUND", 0, false);
        if (!movementSeen)
            return out(lastCategory, "WAITING FOR WHEEL SPIN", 0, false);
        if (movingFrames >= 3)
            return out(lastCategory, "WHEEL MOVING", 0, false);

        // OCR must confirm the post-spin NEXT GAME SOON state before recording.
        if (!nextGame)
            return out(lastCategory, "WHEEL STOPPED — WAITING FOR NEXT GAME", 0, false);
        if (stableFrames < 10)
            return out(lastCategory, "VERIFYING FINAL WHEEL POSITION", 0, false);

        ResultClassifier.Detection d = classifier.classify(grid, geometry);
        if (d == null) {
            candidateFrames = 0; candidate = "";
            return out(lastCategory, "RESULT UNCLEAR — CHECKING AGAIN", 0, false);
        }

        if (d.category.equals(candidate)) candidateFrames++;
        else { candidate = d.category; candidateFrames = 1; }

        if (candidateFrames >= 3) {
            lastCategory = d.category;
            resultRecordedThisRound = true;
            roundArmed = false;
            movementSeen = false;
            stableFrames = 0;
            return out(lastCategory, "FINAL RESULT DETECTED", d.confidence, true);
        }
        return out(lastCategory, "CONFIRMING RESULT", d.confidence, false);
    }

    private void resetForNewRound() {
        roundArmed = false;
        movementSeen = false;
        resultRecordedThisRound = false;
        stableFrames = movingFrames = candidateFrames = 0;
        candidate = "";
        previousSignature = null;
    }

    private Outcome out(String c, String s, float f, boolean n) {
        return new Outcome(c, s, f, n);
    }

    private byte[] toGrid(Bitmap b) {
        byte[] out = new byte[WheelCalibration.WIDTH * WheelCalibration.HEIGHT * 3];
        for (int y = 0; y < WheelCalibration.HEIGHT; y++) {
            int sy = Math.min(b.getHeight() - 1,
                    (int)((y + .5) * b.getHeight() / WheelCalibration.HEIGHT));
            for (int x = 0; x < WheelCalibration.WIDTH; x++) {
                int sx = Math.min(b.getWidth() - 1,
                        (int)((x + .5) * b.getWidth() / WheelCalibration.WIDTH));
                int c = b.getPixel(sx, sy), i = (y * WheelCalibration.WIDTH + x) * 3;
                out[i] = (byte)Color.red(c);
                out[i + 1] = (byte)Color.green(c);
                out[i + 2] = (byte)Color.blue(c);
            }
        }
        return out;
    }

    private int[] signature(byte[] f, WheelCalibration.Geometry g) {
        int[] a = new int[24];
        for (int i = 0; i < a.length; i++) {
            double angle = 2 * Math.PI * i / a.length;
            int x = Math.round(g.cx + (float)Math.cos(angle) * g.radius * .72f);
            int y = Math.round(g.cy + (float)Math.sin(angle) * g.radius * .72f);
            int k = (y * WheelCalibration.WIDTH + x) * 3;
            a[i] = ((f[k] & 255) << 16) | ((f[k + 1] & 255) << 8) | (f[k + 2] & 255);
        }
        return a;
    }

    private float difference(int[] a, int[] b) {
        if (a == null || b == null || a.length != b.length) return 0f;
        float sum = 0;
        for (int i = 0; i < a.length; i++) {
            sum += (Math.abs(((a[i] >> 16) & 255) - ((b[i] >> 16) & 255))
                    + Math.abs(((a[i] >> 8) & 255) - ((b[i] >> 8) & 255))
                    + Math.abs((a[i] & 255) - (b[i] & 255))) / 3f;
        }
        return sum / a.length;
    }
            }
            
