package com.icefishing.predictor;

import android.graphics.Bitmap;
import android.graphics.Color;

/** Motion/settle gate: requires real wheel movement, then one stable classification per round. */
public final class WheelAnalyzer {
    public static final class Outcome {
        public final String category,state;
        public final float confidence;
        public final boolean newResult;
        Outcome(String c,String s,float f,boolean n){category=c;state=s;confidence=f;newResult=n;}
    }
    private final WheelCalibration calibration=new WheelCalibration();
    private final ResultClassifier classifier=new ResultClassifier();
    private int stableFrames,movingFrames,candidateFrames;
    private int[] previousSignature;
    private String candidate="",lastCategory="—";
    private boolean movementSeen,resultRecordedThisRound;
    private WheelCalibration.Geometry geometry;
    private long lastGeometrySearch;
    private int sourceWidth=-1,sourceHeight=-1;

    public synchronized Outcome analyze(Bitmap bitmap) {
        if(bitmap==null||bitmap.isRecycled())return out("—","WAITING FOR SCREEN",0,false);
        int w=bitmap.getWidth(),h=bitmap.getHeight();
        if(w!=sourceWidth||h!=sourceHeight){sourceWidth=w;sourceHeight=h;geometry=null;previousSignature=null;stableFrames=0;movingFrames=0;candidateFrames=0;movementSeen=false;resultRecordedThisRound=false;}
        byte[] grid=toGrid(bitmap);
        long now=System.currentTimeMillis();
        if((geometry==null&&now-lastGeometrySearch>=2000)||now-lastGeometrySearch>=10000){geometry=calibration.locate(grid);lastGeometrySearch=now;}
        if(geometry==null)return out("—","SEARCHING FOR WHEEL",0,false);
        int[] signature=signature(grid,geometry);
        float diff=difference(previousSignature,signature);previousSignature=signature;
        if(diff>=6f){
            movingFrames++;stableFrames=0;candidateFrames=0;candidate="";
            if(movingFrames>=3){movementSeen=true;resultRecordedThisRound=false;}
        }else{
            movingFrames=0;
            if(diff<=3.5f)stableFrames++;
            else{stableFrames=0;candidateFrames=0;candidate="";}
        }
        if(movingFrames>=3)return out(lastCategory,"WHEEL MOVING",0,false);
        if(resultRecordedThisRound)return out(lastCategory,"RESULT ALREADY RECORDED",0,false);
        if(!movementSeen)return out(lastCategory,"WAITING FOR ROUND SPIN",0,false);
        if(stableFrames<10)return out(lastCategory,"WAITING TO SETTLE",0,false);
        ResultClassifier.Detection d=classifier.classify(grid,geometry);
        if(d==null){candidateFrames=0;candidate="";return out(lastCategory,"RESULT UNCLEAR",0,false);}
        if(d.category.equals(candidate))candidateFrames++;else{candidate=d.category;candidateFrames=1;}
        if(candidateFrames>=3){lastCategory=d.category;resultRecordedThisRound=true;movementSeen=false;stableFrames=0;return out(lastCategory,"RESULT DETECTED",d.confidence,true);}
        return out(lastCategory,"VERIFYING RESULT",d.confidence,false);
    }
    private Outcome out(String c,String s,float f,boolean n){return new Outcome(c,s,f,n);}
    private byte[] toGrid(Bitmap b){
        byte[] out=new byte[WheelCalibration.WIDTH*WheelCalibration.HEIGHT*3];
        for(int y=0;y<WheelCalibration.HEIGHT;y++){
            int sy=Math.min(b.getHeight()-1,(int)((y+.5)*b.getHeight()/WheelCalibration.HEIGHT));
            for(int x=0;x<WheelCalibration.WIDTH;x++){
                int sx=Math.min(b.getWidth()-1,(int)((x+.5)*b.getWidth()/WheelCalibration.WIDTH));
                int c=b.getPixel(sx,sy),i=(y*WheelCalibration.WIDTH+x)*3;
                out[i]=(byte)Color.red(c);out[i+1]=(byte)Color.green(c);out[i+2]=(byte)Color.blue(c);
            }
        }
        return out;
    }
    private int[] signature(byte[] f,WheelCalibration.Geometry g){
        int[] a=new int[24];
        for(int i=0;i<a.length;i++){
            double angle=2*Math.PI*i/a.length;
            int x=Math.round(g.cx+(float)Math.cos(angle)*g.radius*.72f);
            int y=Math.round(g.cy+(float)Math.sin(angle)*g.radius*.72f);
            int k=(y*WheelCalibration.WIDTH+x)*3;
            a[i]=((f[k]&255)<<16)|((f[k+1]&255)<<8)|(f[k+2]&255);
        }
        return a;
    }
    private float difference(int[] a,int[] b){
        if(a==null||b==null||a.length!=b.length)return 100f;
        float sum=0;
        for(int i=0;i<a.length;i++)sum+=(Math.abs(((a[i]>>16)&255)-((b[i]>>16)&255))+Math.abs(((a[i]>>8)&255)-((b[i]>>8)&255))+Math.abs((a[i]&255)-(b[i]&255)))/3f;
        return sum/a.length;
    }
}
