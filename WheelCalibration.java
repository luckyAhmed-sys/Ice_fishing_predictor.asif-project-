package com.icefishing.predictor;

/** Finds the circular wheel in a normalized 180x400 portrait RGB frame. */
public final class WheelCalibration {
    public static final int WIDTH = 180, HEIGHT = 400;
    public static final class Geometry {
        public final float cx, cy, radius, score;
        Geometry(float x, float y, float r, float s) { cx=x; cy=y; radius=r; score=s; }
    }
    private static float luminance(byte[] d,int x,int y) {
        int i=(y*WIDTH+x)*3;
        float r=d[i]&255, g=d[i+1]&255, b=d[i+2]&255;
        return .2126f*r+.7152f*g+.0722f*b;
    }
    private static float sample(byte[] d,float x,float y) {
        int ix=Math.round(x), iy=Math.round(y);
        if(ix<1||iy<1||ix>=WIDTH-1||iy>=HEIGHT-1)return -1;
        return luminance(d,ix,iy);
    }
    public Geometry locate(byte[] rgb) {
        if(rgb==null||rgb.length!=WIDTH*HEIGHT*3)return null;
        Geometry best=null;
        for(int cy=58;cy<=150;cy+=2) for(int cx=62;cx<=118;cx+=2) for(int radius=48;radius<=95;radius+=2) {
            float score=0; int samples=0;
            for(int k=0;k<48;k++) {
                double a=2.0*Math.PI*k/48.0;
                float dx=(float)Math.cos(a),dy=(float)Math.sin(a);
                float in=sample(rgb,cx+(radius-3)*dx,cy+(radius-3)*dy);
                float out=sample(rgb,cx+(radius+3)*dx,cy+(radius+3)*dy);
                if(in>=0&&out>=0){score+=Math.abs(in-out);samples++;}
            }
            if(samples<40)continue;
            score/=samples;
            if(best==null||score>best.score)best=new Geometry(cx,cy,radius,score);
        }
        return best!=null&&best.score>=9f?best:null;
    }
}
