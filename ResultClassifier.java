package com.icefishing.predictor;

import java.util.HashMap;
import java.util.Map;

/** Reads the sector beneath the fixed 12-o'clock pointer using multi-point colour voting. */
public final class ResultClassifier {
    public static final class Detection {
        public final String category;
        public final float confidence;
        Detection(String c,float f){category=c;confidence=f;}
    }
    private static String colorClass(int r,int g,int b) {
        int max=Math.max(r,Math.max(g,b)), min=Math.min(r,Math.min(g,b));
        float sat=max==0?0:(max-min)/(float)max, bright=max/255f;
        if(sat<.20f){
            if(bright>.78f)return "WHITE LEAF";
            if(bright>.28f&&bright<.72f)return "GRAY LEAF";
            return null;
        }
        float hue;
        if(max==r)hue=60f*(((g-b)/(float)(max-min))%6);
        else if(max==g)hue=60f*(((b-r)/(float)(max-min))+2);
        else hue=60f*(((r-g)/(float)(max-min))+4);
        if(hue<0)hue+=360;
        if(hue>=185&&hue<=255&&sat>.25f)return "LIL BLUES";
        if(hue>=15&&hue<48&&sat>.32f)return "BIG ORANGES";
        if((hue<15||hue>=345)&&sat>.32f)return "HUGE REDS";
        return null;
    }
    private static String sample(byte[] f,int x,int y) {
        if(x<0||y<0||x>=WheelCalibration.WIDTH||y>=WheelCalibration.HEIGHT)return null;
        int i=(y*WheelCalibration.WIDTH+x)*3;
        return colorClass(f[i]&255,f[i+1]&255,f[i+2]&255);
    }
    public Detection classify(byte[] frame,WheelCalibration.Geometry g) {
        if(frame==null||g==null)return null;
        Map<String,Integer> votes=new HashMap<>(); int total=0;
        int[] angles={-10,-6,-3,3,6,10}; float[] fractions={.64f,.72f};
        for(float fraction:fractions){
            float radius=g.radius*fraction;
            for(int degrees:angles){
                double a=Math.toRadians(-90+degrees);
                int x=Math.round(g.cx+(float)Math.cos(a)*radius);
                int y=Math.round(g.cy+(float)Math.sin(a)*radius);
                String c=sample(frame,x,y);
                if(c!=null){votes.put(c,votes.getOrDefault(c,0)+1);total++;}
            }
        }
        String winner=null;int count=0;
        for(Map.Entry<String,Integer> e:votes.entrySet())if(e.getValue()>count){winner=e.getKey();count=e.getValue();}
        if(winner==null||count<7||total<8)return null;
        return new Detection(winner,Math.min(.95f,count/12f));
    }
}
