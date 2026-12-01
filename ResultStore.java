package com.icefishing.predictor;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class ResultStore {
    private static final String PREF = "results";
    private static final String KEY = "history";
    private ResultStore() {}

    public static synchronized void add(Context c, String category, float confidence) {
        JSONArray a = read(c);
        JSONObject item = new JSONObject();
        try {
            item.put("category", category);
            item.put("confidence", Math.round(confidence * 100));
            item.put("time", System.currentTimeMillis());
            a.put(item);
        } catch (JSONException ignored) {}
        while (a.length() > 100) a.remove(0);
        c.getSharedPreferences(PREF, 0).edit().putString(KEY, a.toString()).apply();
    }

    public static synchronized JSONArray read(Context c) {
        try { return new JSONArray(c.getSharedPreferences(PREF, 0).getString(KEY, "[]")); }
        catch (JSONException e) { return new JSONArray(); }
    }

    public static synchronized String last(Context c) {
        JSONArray a = read(c);
        if (a.length() == 0) return "—";
        JSONObject o = a.optJSONObject(a.length()-1);
        return o == null ? "—" : o.optString("category", "—");
    }

    public static synchronized String signal(Context c) {
        JSONArray a = read(c);
        if (a.length() < 8) return "COLLECTING DATA";
        int[] counts = new int[5];
        String[] cats = {"WHITE LEAF","GRAY LEAF","LIL BLUES","BIG ORANGES","HUGE REDS"};
        for (int i=Math.max(0,a.length()-30); i<a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            String cat = o.optString("category","");
            for (int j=0;j<cats.length;j++) if (cats[j].equals(cat)) counts[j]++;
        }
        int best=0, total=0;
        for(int i=0;i<counts.length;i++){ total+=counts[i]; if(counts[i]>counts[best]) best=i; }
        if(total==0) return "COLLECTING DATA";
        int pct = Math.round(100f*counts[best]/total);
        return "HISTORICAL LEADER: " + cats[best] + " (" + pct + "%)";
    }


    public static synchronized String stats(Context c) {
        JSONArray a=read(c);
        int checked=0, correct=0;
        String[] cats={"WHITE LEAF","GRAY LEAF","LIL BLUES","BIG ORANGES","HUGE REDS"};
        // Rolling historical backtest: predict each result using only earlier recorded results.
        for(int i=12;i<a.length();i++) {
            int[] counts=new int[cats.length];
            int start=Math.max(0,i-30);
            for(int j=start;j<i;j++) {
                JSONObject o=a.optJSONObject(j);
                if(o==null)continue;
                String cat=o.optString("category","");
                for(int k=0;k<cats.length;k++)if(cats[k].equals(cat))counts[k]++;
            }
            int best=0;
            for(int k=1;k<counts.length;k++)if(counts[k]>counts[best])best=k;
            JSONObject actual=a.optJSONObject(i);
            if(actual!=null){checked++;if(cats[best].equals(actual.optString("category","")))correct++;}
        }
        if(checked==0)return a.length()+" results | backtest: not enough data";
        int pct=Math.round(100f*correct/checked);
        return a.length()+" results | historical backtest: "+pct+"% ("+correct+"/"+checked+")";
    }

}
