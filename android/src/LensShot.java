package com.dog3c.field;
import java.util.*;
import org.json.*;

/** An immutable copy of fields on an authenticated, written response, not a display capture. */
final class LensShot {
  final char kind;
  final int page,total,aux;
  final String[] lines;
  final long ms;
  LensShot(long ms,char kind,int page,int total,int aux,String... text){
    this.ms=ms;this.kind=kind;this.page=page;this.total=total;this.aux=aux;
    lines=new String[5];
    for(int i=0;i<5;i++)lines[i]=i<text.length&&text[i]!=null?Command.clip(text[i],100).trim():"";
  }
  static LensShot read(long ms,String json)throws JSONException{
    JSONObject p=new JSONObject(json);
    String info=p.optString("info","");
    if(!info.matches("[0-9]{17}[wdlebcnisz]"))return null;
    char k=info.charAt(17);
    if(k=='i'||k=='s'||k=='z')return null;
    int page=Integer.parseInt(info.substring(5,9)),total=Integer.parseInt(info.substring(9,13));
    int aux=Integer.parseInt(info.substring(13,17));
    String[] t=new String[5];boolean any=false;
    for(int i=0;i<t.length;i++){
      t[i]=p.optString("r"+i,"").trim();any|=!t[i].isEmpty();
    }
    if(!any)return null;
    return new LensShot(ms,k,page,total,aux,t);
  }
  boolean same(LensShot other){
    return other!=null&&other.kind==kind&&other.page==page&&(kind=='n'||other.total==total)&&other.aux==aux&&Arrays.equals(lines,other.lines);
  }
  String label(){
    if(kind=='b')return aux==1?"日文 → 繁中":aux==2?"英文 → 繁中":"即時筆記";
    if(kind=='c')return "即時逐字稿";
    if(kind=='n')return "隨行導航";
    if(kind=='e')return "請確認手機";
    if(page<aux)return "你的原句";
    if(kind=='l')return "回答中";
    if(kind=='d'&&aux==1)return "鏡片文字";
    return "隨行對話";
  }
  // The wearer can be listening, paused or away on the very same page.
  // Only the running glasses program knows and renders its microphone state.
  String pageHint(){
    if(kind=='e')return "請確認手機";
    if(page<aux)return kind=='w'?"等待回覆":"你說";
    if(page<total)return "自動翻頁";
    if(kind=='l')return "回答中";
    return aux==1?"文字末頁":"回答完成";
  }
  /** The same five-row layout and answer-first order as the foreground reader. */
  static final class Pages {
    final String q,a;
    private final List<String> before,after;
    final int first,count;
    Pages(String question,String answer){
      q=Taiwan.spoken(question==null?"":question.trim());a=answer==null?"":answer.trim();
      before=LensReader.wrap(q,true);after=LensReader.wrap(a,true);
      first=1+pages(before);count=first-1+pages(after);
    }
    private static int pages(List<String> lines){return (lines.size()+4)/5;}
    int start(){return count<first?Math.min(1,count):first;}
    LensShot get(int at){
      if(count==0)return null;
      int p=Math.max(1,Math.min(count,at));
      List<String> lines=p<first?before:after;
      int from=5*(p-(p<first?1:first));
      return new LensShot(0,a.isEmpty()?'w':'d',p,count,first,
        lines.subList(from,Math.min(from+5,lines.size())).toArray(new String[0]));
    }
  }
  static final class Track {
    static final int MAX=3600;
    static final long LIMIT=20*60*1000L;
    final ArrayList<LensShot> frames=new ArrayList<>();
    long lastSeen;
    boolean add(LensShot frame){
      if(frame==null||frame.ms<lastSeen||frame.ms>LIMIT||frames.size()>=MAX)return false;
      lastSeen=frame.ms;
      if(!frames.isEmpty()){
        LensShot prev=frames.get(frames.size()-1);
        if(frame.same(prev))return false;
        // Two replies may arrive in the same display frame. Keep the later one.
        if(frame.ms-prev.ms<40)frames.remove(frames.size()-1);
      }
      frames.add(frame);return true;
    }
    LensShot last(){return frames.isEmpty()?null:frames.get(frames.size()-1);}
  }
}
