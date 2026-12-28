package com.dog3c.field;

import java.util.*;
import org.json.*;

/** Five short fields, each at most 63 UTF-8 bytes. The phone decides the mode,
 * never a word from Gemini. App #16 and older continue to use their original reader. */
final class LiveFrame {
  private static String row(String text,int columns){
    if(text==null||text.isEmpty())return "";
    List<String> list=AgentServer.rows(text,columns,1);return list.isEmpty()?"":list.get(0);
  }
  static String packet(String type,int id,int value,int lifetime,int aux,String... lines)throws JSONException{
    JSONArray a=new JSONArray();
    // Interpreter lines are already pixel-wrapped. Applying the older 40 ASCII
    // column limit again here dropped the last few letters of narrow English lines.
    int columns="book".equals(type)&&(aux==1||aux==2)?32:20;
    for(int i=0;i<5;i++)a.put(row(i<lines.length?lines[i]:"",columns));
    return new JSONObject().put("mode",type).put("key",id).put("pg",value).put("end",lifetime)
      .put("ans",aux).put("rows",a).toString();
  }
  static String closed(String title,String hint)throws JSONException{
    return packet("zero",0,0,0,0,title,hint);
  }
  static String waiting(String title,String hint)throws JSONException{
    return packet("navigation",0,0,4,0,"Google Maps",title,hint,"請看 Pixel 確認","雙擊可提問");
  }
  static String planning(String title,String hint)throws JSONException{
    return position(title,hint,"");
  }
  static String position(String title,String hint,String detail)throws JSONException{
    return packet("navigation",0,0,4,0,"Google Maps",title,hint,detail,"雙擊可說話");
  }
  static String preview(String name,WalkRoute route,int radius)throws JSONException{
    String title=radius>WalkFix.GUIDE_METERS?"概略起點 · 誤差約 "+radius+" 公尺":"路線已備妥";
    return packet("navigation",0,0,4,0,"Google Maps  ·  步行",title,Taiwan.spoken(name),
        route.summary(),"雙擊說「開始步行」");
  }
  static String route(JSONObject step)throws JSONException{
    String mode=step.optString("mode");int d=step.optInt("dir",0),seconds=step.optInt("ttl",0);
    if(!mode.matches("demo|route")||d<1||d>10||seconds<1||step.optString("turn","").trim().isEmpty())return null;
    boolean demo=mode.equals("demo");
    String action=row(step.optString("turn"),12);
    String distance=row(step.optString("dist"),12);
    String road=row(step.optString("road"),16);
    if(road.isEmpty())road=d==8?"請確認所在位置":"請以手機地圖為準";
    if(step.has("remaining")){
      String progress="第 "+step.optInt("segment")+" / "+step.optInt("segments")+" 段  ·  "+step.optInt("percent")+"%";
      int radius=step.optInt("accuracy");
      if(!demo&&radius>0&&radius<=WalkFix.GUIDE_METERS)
        progress=step.optInt("segment")+"/"+step.optInt("segments")+" 段  "+step.optInt("percent")+"%  誤差約 "+radius+" m";
      return packet("navigation",0,d,Math.min(20,seconds),demo?1:0,demo?"示範  ·  進度":"Google Maps  ·  進度",
        row(action+"  "+distance,15),"全程剩餘 "+step.optString("remaining"),progress,"單擊看路名  ·  雙擊提問");
    }
    return packet("navigation",0,d,Math.min(20,seconds),demo?1:0,demo?"示範  ·  步行":"Google Maps  ·  步行",
      action,distance,road,"單擊看進度  ·  雙擊提問");
  }
  static String transcript(String mode,int key,int count,String top,String detail,String body,String hint)throws JSONException{
    List<String> rows=LensReader.wrap(body==null?"":body,true);
    int start=Math.max(0,rows.size()-2);
    return packet(mode,key,Math.min(9999,count),6,0,top,detail,
        start<rows.size()?rows.get(start):"",start+1<rows.size()?rows.get(start+1):"",hint);
  }
}
