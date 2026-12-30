package com.dog3c.field;

import android.content.Context;
import android.os.SystemClock;
import java.util.*;
import org.json.*;

/** Reuses #21's gated, continuous wearable dictation. No Android AudioRecord,
 * action dispatch, output to a model service or notebook write on this path. */
final class Interpretation {
  static final class Pair {
    final String lang,spoken,result,issue;
    final int number;
    Pair(String lang,int number,String raw,PocketTranslator.Output translated){
      this.lang=lang;this.number=number;spoken=raw;result=translated.value;issue=translated.issue;
    }
    String[] screen(){
      String line=issue.isEmpty()?result:InterpretText.hint(issue,lang);
      List<String> to=LensReader.subtitles(line);
      List<String> from=LensReader.subtitles(spoken);
      // Fixed lanes. The glasses can replace the source while the previous
      // translation remains legible, even if its source took two rows.
      String[] rows=new String[]{"","","","","● "+InterpretText.name(lang)+" → 繁中　·　單擊結束"};
      fit(rows,0,2,from);
      fit(rows,2,2,to);
      return rows;
    }
    private static void fit(String[] rows,int first,int limit,List<String> list){
      int n=Math.min(list.size(),limit);
      for(int i=0;i<n;i++)rows[first+i]=list.get(i);
      if(n>0&&list.size()>n){
        int at=first+n-1;
        String last=rows[at];
        while(!last.isEmpty()&&LensReader.subtitles(last+"…").size()>1)
          last=last.substring(0,last.offsetByCodePoints(last.length(),-1));
        rows[at]=last+"…";
      }
    }
  }
  // #21 reserves 99999. Nothing sent to its dictation endpoint can impersonate a subtitle.
  // Positive tickets are reserved for the lens apps. Zero is never a valid
  // dictation ticket and belongs only to the native, authenticated Agent.
  private static final int CAPTIONS=99999, NATIVE=0;
  static final long IDLE_LIMIT_MS=300000L;
  private static final class Run {
    int key,order;
    volatile String lang;
    String detected="";
    String recent="",frame="";
    String client="";long checkedAt;
    final CaptionWire wire=new CaptionWire();
    final long start=SystemClock.elapsedRealtime();
    long last=start;
    Run(int key,String lang){this.key=key;this.lang=lang;}
    String frame(String... rows)throws JSONException{
      return frame=LiveFrame.packet("book",key,order,6,"en".equals(lang.equals("auto")?detected:lang)?2:1,rows);
    }
    String waiting()throws JSONException{
      return frame(InterpretText.name(lang)+" → 繁中","請讓對方說話","","","● 眼鏡收音　·　單擊結束");
    }
  }
  private static final Deque<Pair> pairs=new ArrayDeque<>();
  private static volatile Run current;
  // A phone selection only reserves the next authenticated #21 draft. It
  // never starts a microphone or changes the system assistant's settings.
  private static String preparedLang="";
  private static long generation,preparedAt;
  static volatile int directStarts,subtitlePackets,subtitleRejects;
  private static int finishedKey;
  private static long eraseAt;
  static volatile int updates,successes,missed;
  static volatile String lastIssue="none";
  static boolean captions(){Run p=current;return p!=null&&p.key==CAPTIONS;}
  static synchronized boolean linked(){return captions()&&!current.client.isEmpty()&&SystemClock.elapsedRealtime()-current.checkedAt<16000;}
  static synchronized int signal(){
    long now=SystemClock.elapsedRealtime();
    if(prepared())return now-preparedAt>=12500?-1:0;
    Run p=current;
    if(p==null||p.key!=CAPTIONS)return 0;
    if(!linked())return now-p.start>=12500?-2:0;
    if(p.wire.count()>0)return p.wire.count();
    if(p.order==0&&now-p.start>=12500)return -3;
    return 0;
  }
  static synchronized String ready(String tag,boolean unlocked){
    tick(unlocked);
    if(!captions()||!tag.matches("[1-9][0-9]{0,4}"))return "";
    Run p=current;
    if(!tag.equals(p.client)){p.wire.clear();p.client=tag;}
    p.checkedAt=SystemClock.elapsedRealtime();return p.lang;
  }
  static boolean active(){return current!=null;}
  static boolean nativeActive(){Run p=current;return p!=null&&p.key==NATIVE;}
  private static boolean valid(String lang){return "ja".equals(lang)||"en".equals(lang)||"auto".equals(lang);}
  private static void warm(Context c,String lang){
    if("auto".equals(lang)){PocketTranslator.warm(c,"ja");PocketTranslator.warm(c,"en");}
    else PocketTranslator.warm(c,lang);
  }
  static synchronized boolean prepared(){return !preparedLang.isEmpty();}
  static synchronized long selection(){return prepared()?generation:0;}
  static synchronized String choice(){return preparedLang;}
  static synchronized boolean prepare(Context c,String lang){
    if(!LinkService.running()||!LensAccess.unlocked(c)||active()||GlassPad.active()||LinkService.busy||
        CaptureService.active()!=null||MapLens.navigating()||!valid(lang))return false;
    generation++;preparedLang=lang;preparedAt=SystemClock.elapsedRealtime();clear();lastIssue="none";
    warm(c,lang);LinkService.refreshUI();return true;
  }
  static synchronized void cancelPrepared(){
    if(!prepared())return;
    preparedLang="";updates++;LinkService.refreshUI();
  }
  static synchronized void reopen(boolean unlocked){
    // Opening #21 always discards an old recording session. A fresh phone
    // selection survives this open, but never a lock or service shutdown.
    stop();if(!pairs.isEmpty())clear();if(!unlocked)cancelPrepared();
  }
  static String preferred(Context c){String lang=Assistant.prefs(c).getString("interpret","auto");return valid(lang)?lang:"auto";}
  static String language(){Run s=current;return s==null?"":s.lang;}
  static synchronized List<Pair> recent(){return new ArrayList<>(pairs);}
  static synchronized void clear(){pairs.clear();updates++;}
  static synchronized void stop(){
    Run s=current;
    if(s!=null){
      s.wire.clear();finishedKey=s.key;current=null;
      eraseAt=SystemClock.elapsedRealtime()+90000L;updates++;LinkService.refreshUI();
    }
  }
  static synchronized void tick(boolean unlocked){
    if(!unlocked)cancelPrepared();
    long now=SystemClock.elapsedRealtime();
    Run p=current;
    if(p!=null){
      boolean captions=p.key==CAPTIONS;
      if(!unlocked||now-p.last>=(captions?120000L:IDLE_LIMIT_MS)||now-p.start>=(captions?1800000L:7200000L))stop();
    }
    if(!pairs.isEmpty()&&(!unlocked||current==null&&now>=eraseAt))clear();
  }
  static synchronized String begin(Context c,int key,String choice)throws JSONException{
    boolean unlocked=LensAccess.unlocked(c);tick(unlocked);
    if(!unlocked)return LiveFrame.closed("請先解鎖 Pixel","雙擊再試一次");
    cancelPrepared();
    if(current!=null&&current.key==key)return current.frame;
    if(GlassPad.active()||CaptureService.active()!=null||MapLens.navigating())return LiveFrame.closed("請先結束目前工作","結束後再啟動翻譯");
    if(key!=NATIVE&&key==finishedKey)return LiveFrame.closed("這一輪已結束","雙擊重新開始");
    if(captions())return LiveFrame.closed("字幕串接中","請先到手機結束翻譯");
    if(current!=null)stop();
    String lang=valid(choice)?choice:preferred(c);
    clear();current=new Run(key,lang);
    lastIssue="none";warm(c,lang);LinkService.refreshUI();
    return current.waiting();
  }
  static String first(Context c,long chosen,int key,String raw)throws Exception{
    String source=Command.clean(raw);
    synchronized(Interpretation.class){
      tick(LensAccess.unlocked(c));
      if(chosen==0||chosen!=selection())return LiveFrame.closed("這一句已取消","雙擊後重新開始");
      String lang=preparedLang;cancelPrepared();
      if(source.isEmpty()||InterpretText.end(source))return LiveFrame.closed("已取消直譯","雙擊可繼續提問");
      // If the user still says the usual trigger, start normally and do
      // not present an erroneous translation of the trigger itself.
      Command cmd=Command.parse(source,"繁體中文","walking");
      if(cmd.kind==Command.Kind.END)return LiveFrame.closed("已取消直譯","雙擊可繼續提問");
      if(cmd.kind==Command.Kind.INTERPRET)return begin(c,key,"default".equals(cmd.option)?lang:cmd.option);
      String start=begin(c,key,lang);
      if(current==null||current.key!=key)return start;
      directStarts++;
      // The reply to commit must be frame 0 for #21, even though it now
      // contains a real translation. The next spoken segment uses frame 1.
      current.order=-1;
    }
    return input(c,"pad",key,0,source);
  }
  static synchronized boolean allowCaptions(Context c,String lang){
    if(!LinkService.running()||!LensAccess.unlocked(c)||active()||prepared()||GlassPad.active()||LinkService.busy||
        CaptureService.active()!=null||MapLens.navigating()||!("ja".equals(lang)||"en".equals(lang)))return false;
    clear();current=new Run(CAPTIONS,lang);lastIssue="none";PocketTranslator.warm(c,lang);
    LinkService.refreshUI();return true;
  }
  static String caption(Context c,boolean close,String value)throws Exception{
    int order;
    synchronized(Interpretation.class){
      tick(LensAccess.unlocked(c));
      if(!captions())return LiveFrame.closed("字幕串接未開啟","請先在 Pixel 確認");
      if(close){stop();return LiveFrame.closed("已結束字幕串接","Spare 字幕請另行關閉");}
      if(!linked())return LiveFrame.closed("請重新串接字幕","在眼鏡雙擊再試");
      current.checkedAt=SystemClock.elapsedRealtime();
      try{value=current.wire.receive(value,current.lang,current.checkedAt);}
      catch(IllegalArgumentException outOfOrder){
        subtitleRejects++;return LiveFrame.closed("字幕傳輸不完整","雙擊重新串接");
      }
      subtitlePackets++;current.last=current.checkedAt;
      if(value.isEmpty())return LiveFrame.packet("segment",CAPTIONS,current.wire.count(),0,0,"");
      order=current.order+1;
    }
    return input(c,"pad",CAPTIONS,order,value);
  }
  static synchronized boolean accepts(int key){return key>0&&(current!=null&&current.key==key||finishedKey==key&&!GlassPad.active());}
  /** Only start/stop and language changes are commands here. Translation
   * content must never reach Gemini, launch Maps or start a recording. */
  static AgentServer.Reply nativeTurn(Context c,Command cmd,String source){
    try{
      final int order;
      synchronized(Interpretation.class){
        tick(LensAccess.unlocked(c));
        if(!LensAccess.unlocked(c))return AgentServer.Reply.failure("請先解鎖手機，再開始翻譯。");
        if(!nativeActive()){
          if(cmd.kind!=Command.Kind.INTERPRET)return AgentServer.Reply.failure("翻譯已停止，請重新開始。");
          if(active())return AgentServer.Reply.failure("請先結束眼鏡或字幕的翻譯。");
          begin(c,NATIVE,cmd.option);
          if(!nativeActive())return AgentServer.Reply.failure("請先結束其他工作，再開始翻譯。");
          return AgentServer.Reply.listen(InterpretText.name(current.lang)+" → 繁中\n請說。說「停止翻譯」結束。");
        }
        if(cmd.kind==Command.Kind.INTERPRET_STOP||cmd.kind==Command.Kind.END){
          stop();return new AgentServer.Reply("已結束翻譯。","check","隨行",true);
        }
        if(cmd.kind==Command.Kind.INTERPRET){
          current.lang=valid(cmd.option)?cmd.option:preferred(c);current.detected="";
          current.last=SystemClock.elapsedRealtime();warm(c,current.lang);updates++;
          return AgentServer.Reply.listen(InterpretText.name(current.lang)+" → 繁中，請說。");
        }
        order=current.order+1;
      }
      input(c,"pad",NATIVE,order,source);
      synchronized(Interpretation.class){
        if(!nativeActive()||current.order!=order)return AgentServer.Reply.failure("翻譯已停止。");
        Pair pair=pairs.peekFirst();
        if(pair==null||pair.number!=order)return AgentServer.Reply.listen(InterpretText.name(current.lang)+" → 繁中，請說。");
        return AgentServer.Reply.listen(pair.issue.isEmpty()?pair.spoken+"\n"+pair.result:InterpretText.hint(pair.issue,pair.lang));
      }
    }catch(Exception e){return AgentServer.Reply.failure("沒有完成翻譯，請再試一次。");}
  }
  static String input(Context c,String action,int key,int order,String raw)throws Exception{
    String source=Command.clean(raw);
    final Run p;final String lang;
    synchronized(Interpretation.class){
      tick(LensAccess.unlocked(c));
      p=current;
      if(p==null||p.key!=key)return LiveFrame.closed("翻譯已停止","雙擊繼續提問");
      if("seal".equals(action)||key!=CAPTIONS&&InterpretText.end(source)){
        stop();return LiveFrame.closed("已結束即時翻譯","雙擊繼續提問");
      }
      if(!"pad".equals(action))return LiveFrame.closed("請重新開始翻譯","雙擊繼續提問");
      if(order>0&&order==p.order&&source.equals(p.recent))return p.frame;
      if(order!=p.order+1||p.order>=1800||source.isEmpty()){
        stop();return LiveFrame.closed("聽寫已中斷","雙擊重新開始");
      }
      String change=key==CAPTIONS?"":InterpretText.switchTo(source);
      if(!change.isEmpty()){
        p.lang=change;p.order++;p.recent=source;p.last=SystemClock.elapsedRealtime();
        p.detected="";warm(c,change);updates++;return p.waiting();
      }
      lang=p.lang;p.last=SystemClock.elapsedRealtime();
    }
    String actual="auto".equals(lang)?InterpretText.detect(source):lang;
    PocketTranslator.Output output=PocketTranslator.translate(c,actual.isEmpty()?lang:actual,source);
    synchronized(Interpretation.class){
      tick(LensAccess.unlocked(c));
      if(p!=current||p.order+1!=order||!lang.equals(p.lang))return LiveFrame.closed("翻譯已結束","雙擊繼續提問");
      p.detected=actual;
      Pair value=new Pair(actual.isEmpty()?lang:actual,order,source,output);
      if(pairs.size()>=16)pairs.removeLast();
      pairs.addFirst(value);
      p.recent=source;p.last=SystemClock.elapsedRealtime();p.order=order;
      updates++;if(output.ok())successes++;else missed++;
      lastIssue=output.ok()?"none":output.issue;
      String[] screen=value.screen();
      if(key==CAPTIONS)screen[4]=source.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>=60?
        "可能僅有句尾　·　單擊結束":"● "+InterpretText.name(lang)+" → 繁中　·　單擊結束";
      return p.frame(screen);
    }
  }
}
