package com.dog3c.field;

import android.content.Context;
import android.os.SystemClock;
import org.json.*;

/** Private speech notebook. Text dictation is data, never a model request or Android action. */
final class GlassPad {
  private static volatile GlassPad current;
  private static int previous;
  final String id;final int key;
  final long born;
  private long last;
  private int count;
  private String tail="",recent="";
  private final Notebook db;
  private GlassPad(Notebook db,int key)throws Exception{
    this.db=db;this.key=key;id=db.begin(Notebook.LENS);last=born=SystemClock.elapsedRealtime();
  }
  static boolean owns(String id){GlassPad s=current;return s!=null&&s.id.equals(id);}
  static boolean active(){return current!=null;}
  static synchronized String status(){
    GlassPad p=current;if(p==null)return "";
    return "眼鏡聽寫中  ·  "+p.count+" 段\n"+(p.tail.isEmpty()?"等待第一句…":p.tail);
  }
  static synchronized void stop(){
    GlassPad p=current;if(p==null)return;
    previous=p.key;current=null;
    try{p.db.complete(p.id,SystemClock.elapsedRealtime()-p.born);}catch(Exception ignored){}
    LinkService.refreshUI();
  }
  static synchronized void expire(boolean unlocked){
    GlassPad p=current;long now=SystemClock.elapsedRealtime();
    if(p!=null&&(!unlocked||now-p.last>46000||now-p.born>=1800000L))stop();
  }
  private String view()throws JSONException{
    String status=count==0?"開始說話，逐段儲存":"第 "+count+" 段已存到 Pixel";
    return LiveFrame.transcript("book",key,count,"●  即時筆記    "+Notebook.clock(last-born),status,tail,"單擊結束  ·  只存文字");
  }
  static synchronized String accept(Context c,String action,int key,int order,String text)throws Exception{
    boolean unlocked=LensAccess.unlocked(c);expire(unlocked);
    if(!unlocked)return LiveFrame.closed("聽寫已停止","請解鎖 Pixel 再開始");
    GlassPad p=current;
    if("begin".equals(action)){
      if(p!=null&&p.key==key)return p.view();
      if(p!=null||CaptureService.active()!=null||MapLens.navigating())return LiveFrame.closed("請先結束目前工作","導航或錄音結束後再試");
      if(previous==key)return LiveFrame.closed("上一則已結束","請雙擊重新開始");
      current=p=new GlassPad(Notebook.get(c),key);
      LinkService.refreshUI();return p.view();
    }
    if(p==null||p.key!=key)return LiveFrame.closed("已停止聽寫","請到隨行的筆記頁查看");
    if("seal".equals(action)||Command.endNote(text)){
      stop();return LiveFrame.closed(p.count==0?"沒有新增內容":"已存 "+p.count+" 段筆記","雙擊繼續提問");
    }
    String value=Taiwan.spoken(Command.clean(text));
    if(order==p.count&&order>0&&value.equals(p.recent))return p.view();
    if(order!=p.count+1||value.isEmpty()||value.length()>2000||p.count>=1800){
      stop();return LiveFrame.closed("這段未儲存","已保留先前的內容");
    }
    long now=SystemClock.elapsedRealtime();
    try{p.db.line(p.id,p.count,now-p.born,value);}
    catch(Exception bad){stop();return LiveFrame.closed("儲存中斷","請確認 Pixel 儲存空間");}
    p.recent=value;p.last=now;p.count++;
    String all=p.tail.isEmpty()?value:p.tail+"\n"+value;
    p.tail=all.substring(Math.max(0,all.length()-500));
    LinkService.refreshUI();return p.view();
  }
}
