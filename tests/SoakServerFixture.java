package com.dog3c.field;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.json.*;

/**
 * Full-stack headless JVM harness for 1.1.0-beta.5 multi-hour / 28-hour timeline soak testing.
 * Runs the real AgentServer HTTP/SSE protocol, VoiceRoute (direct=true), NativeSpeech,
 * Talk.Plan (24h rolling continuity + 200k rollover), LensReader, LiveFrame, NavStep,
 * InterpretText, TravelTerms, and WakePhrase against real SpareScript glasses/field/main.ss over TCP.
 */
public final class SoakServerFixture {
  public static void main(String[] args)throws Exception{
    Taiwan.load(new FileInputStream(args[0]));
    String token=args[1];
    WorkshopApps apps=new WorkshopApps("dev.fixture.field","dev.fixture.caption","test.nav","dev.fixture.talk","dev.fixture.translate","dev.fixture.record");

    final AtomicLong virtualNowMs=new AtomicLong(1798466400000L); // 2026-12-28 22:00:00 +08:00
    final AtomicLong monotonicMs=new AtomicLong(10000L);
    final List<Talk.Pair> history=Collections.synchronizedList(new ArrayList<>());
    final AtomicLong currentThreadTokens=new AtomicLong(0);
    final AtomicInteger activeThreadId=new AtomicInteger(0);
    final AtomicInteger threadRollovers24h=new AtomicInteger(0);
    final AtomicInteger threadRolloversToken=new AtomicInteger(0);
    final AtomicInteger sameThreadContinuations=new AtomicInteger(0);
    final AtomicInteger midnightCrossedSameThread=new AtomicInteger(0);

    // Simulated phone navigation & recording & interpreter state
    final AtomicReference<String> navDest=new AtomicReference<>("");
    final AtomicInteger navPhase=new AtomicInteger(0); // 0=IDLE, 1=LOCATING, 2=GUIDING_COARSE, 3=GUIDING_PRECISE
    final AtomicInteger navManeuver=new AtomicInteger(1);
    final AtomicBoolean recActive=new AtomicBoolean(false);
    final AtomicInteger recPanelKey=new AtomicInteger(4201);
    final AtomicInteger recSegments=new AtomicInteger(0);
    final AtomicInteger interpKey=new AtomicInteger(0);
    final AtomicInteger interpOrder=new AtomicInteger(0);
    final AtomicReference<String> interpLang=new AtomicReference<>("auto");
    final AtomicReference<String> interpLastFrame=new AtomicReference<>("");

    final VoiceRoute destinations=new VoiceRoute();
    final NativeSpeech phrases=new NativeSpeech();

    AgentServer.Handler handler=new AgentServer.Handler(){
      public Model selectedModel(){return Model.FLASH;}
      public String modelId(){return "Gemini-Pixel";}
      public boolean captions(){return true;}
      public String lensApp(){return "test.nav";}
      public boolean readerUnlocked(){return true;}
      public int pauseSeconds(){return 9;}
      public long clockMillis(){return virtualNowMs.get();}
      public boolean interpreting(){return interpKey.get()==-1;}
      public Talk.Pair lastGlassesReply(){
        long now=virtualNowMs.get();
        synchronized(history){
          for(int i=history.size()-1;i>=0;i--){
            Talk.Pair p=history.get(i);
            if(!Talk.within24h(p.at,now))break;
            if(p.glasses)return p;
          }
        }
        return null;
      }
      public NativeSpeech.Result nativeSpeech(String text,String session,int order,String prior){
        return phrases.accept(text,session,order,prior,monotonicMs.get(),true,
          s->Command.parse(s,"繁體中文","walking").kind);
      }
      public JSONObject navigation()throws JSONException{
        int p=navPhase.get();
        if(p==3){
          int idx=Math.floorMod(navManeuver.getAndIncrement(),8);
          return NavStep.example(idx).fields(false,12).put("segment",idx+1).put("segments",8)
            .put("percent",(idx+1)*12).put("remaining",NavStep.meters((8-idx)*85)).put("accuracy",11);
        }
        return NavStep.idle();
      }
      public void state(String action){}
      public String panel(String preferred)throws Exception{
        boolean progress="progress".equals(preferred);
        if(!"n".equals(preferred)&&!progress&&recActive.get()){
          int segs=recSegments.incrementAndGet();
          return LiveFrame.transcript("capture",recPanelKey.get(),segs,
            "●  錄音中   "+String.format(Locale.US,"%02d:%02d",segs*3/60,(segs*3)%60),"Pixel 麥克風  ·  "+segs+" 段",
            "逐字稿第 "+segs+" 段會議紀錄","說「停止錄音」或單擊");
        }
        int p=navPhase.get();
        String d=navDest.get();
        if(p==1){
          navPhase.set(2);
          return LiveFrame.position("前往 "+d,"正在等候手機定位","正在定位 · 已等 1 秒");
        }
        if(p==2){
          navPhase.set(3);
          return LiveFrame.position(d+" · 1.1 公里 · 約 14 分","定位誤差約 36 公尺","位置穩定後自動顯示箭頭");
        }
        if(p==3){
          int idx=Math.floorMod(navManeuver.getAndIncrement(),8);
          NavStep step=NavStep.example(idx);
          JSONObject fields=step.fields(false,12);
          if(progress)fields.put("segment",idx+1).put("segments",8).put("percent",(idx+1)*12)
            .put("remaining",NavStep.meters((8-idx)*85)).put("accuracy",12);
          return LiveFrame.route(fields);
        }
        return null;
      }
      public String pad(String action,int key,int order,String text)throws Exception{
        if("startrec".equals(action)){
          if(!recActive.get()){recActive.set(true);recPanelKey.incrementAndGet();recSegments.set(0);}
          int segs=recSegments.incrementAndGet();
          return LiveFrame.transcript("capture",recPanelKey.get(),segs,
            "●  錄音中   "+String.format(Locale.US,"%02d:%02d",segs*3/60,(segs*3)%60),"Pixel 麥克風  ·  "+segs+" 段",
            "逐字稿第 "+segs+" 段會議紀錄","單擊停止存檔  ·  長按退出");
        }
        if("endrec".equals(action)){
          boolean stopped=recActive.get()&&recPanelKey.get()==key;
          if(stopped)recActive.set(false);
          return LiveFrame.closed(stopped?"已要求停止收音":"請在 Pixel 確認狀態","請到隨行的筆記頁查看");
        }
        if("interpret".equals(action)){
          String lang=("ja".equals(text)||"en".equals(text)||"auto".equals(text))?text:"auto";
          interpKey.set(key);interpOrder.set(0);interpLang.set(lang);
          String frame=LiveFrame.packet("book",key,0,6,"en".equals(lang)?2:1,
            InterpretText.name(lang)+" → 繁中","請讓對方說話","每段結束後顯示翻譯","原音不存到隨行","● 請說　·　單擊結束");
          interpLastFrame.set(frame);
          return frame;
        }
        if("seal".equals(action)||InterpretText.end(text)){
          interpKey.set(0);
          return LiveFrame.closed("已結束即時翻譯","雙擊繼續提問");
        }
        if("pad".equals(action)&&interpKey.get()==key){
          if(order!=interpOrder.get()+1)return LiveFrame.closed("聽寫已中斷","雙擊重新開始");
          String sw=InterpretText.switchTo(text);
          if(!sw.isEmpty()){
            interpLang.set(sw);interpOrder.set(order);
            return LiveFrame.packet("book",key,order,6,"en".equals(sw)?2:1,
              InterpretText.name(sw)+" → 繁中","請讓對方說話","每段結束後顯示翻譯","原音不存到隨行","● 請說　·　單擊結束");
          }
          String lang=interpLang.get();
          String actual="auto".equals(lang)?InterpretText.detect(text):lang;
          String check=actual.isEmpty()?"wrong":InterpretText.check(actual,text);
          interpOrder.set(order);
          String out;
          if(!check.isEmpty()){
            out=InterpretText.hint(check,lang);
          }else{
            String quick=TravelTerms.match(actual,text);
            if(quick.isEmpty())quick=InterpretText.greeting(actual,text);
            out=quick.isEmpty()?("繁中字幕："+text):quick;
          }
          String frame=LiveFrame.packet("book",key,order,6,"en".equals(actual)?2:1,
            Command.clip(text,26),Command.clip(out,18),"","","● 請說　·　單擊結束");
          interpLastFrame.set(frame);
          return frame;
        }
        return LiveFrame.closed("已結束","雙擊繼續提問");
      }
      public AgentServer.Reply turn(String utterance,ModelStream.Sink sink,boolean check)throws Exception{
        return dispatchTurn("spare",utterance,sink);
      }
      public AgentServer.Reply readerTurn(String app,String words,ModelStream.Sink sink)throws Exception{
        return dispatchTurn(app,words,sink);
      }
      private AgentServer.Reply dispatchTurn(String source,String utterance,ModelStream.Sink sink)throws Exception{
        // Advance virtual clock hook if encoded as "@ADVANCE_MS:<delta>|<question>"
        String actual=utterance;
        if(actual.startsWith("@ADV:")){
          int bar=actual.indexOf('|');
          long delta=Long.parseLong(actual.substring(5,bar));
          virtualNowMs.addAndGet(delta);
          monotonicMs.addAndGet(Math.min(delta,60000L));
          actual=actual.substring(bar+1);
        }else{
          virtualNowMs.addAndGet(12000L);
          monotonicMs.addAndGet(12000L);
        }
        boolean lensHud=!"spare".equals(source);
        Command parsed=Command.parse(actual,"繁體中文","walking");
        Command intent=destinations.resolve(source,actual,parsed,"",true,
          navPhase.get()>0,true,monotonicMs.get(),true);

        switch(intent.kind){
          case CONVERSATION:
            return AgentServer.Reply.listen("請說，會接續 24 小時內的 Gemini 對話。\n說「暫停」可停止接話。");
          case NAV_PROMPT:
            return AgentServer.Reply.prompt(intent.value);
          case NAV_CANCEL:
            return new AgentServer.Reply(intent.value,"nav","隨行導航",true);
          case WALK_PLAN:
            navDest.set(Taiwan.spoken(intent.value));
            navPhase.set(1);
            return lensHud?AgentServer.Reply.navPanel("隨行導航："+navDest.get()):
              new AgentServer.Reply("已規劃步行前往"+navDest.get(),"nav","隨行導航",true);
          case WALK_START:
            if(navPhase.get()>0)return lensHud?AgentServer.Reply.navPanel("已切回隨行導航畫面。"):
              new AgentServer.Reply("正在導航前往"+navDest.get(),"nav","隨行導航",true);
            return new AgentServer.Reply("請先說導航目的地。","info","隨行導航",true);
          case WALK_STOP:
            navPhase.set(0);navDest.set("");
            return new AgentServer.Reply("已停止步行導航。","check","隨行導航",true);
          case RECORD:
            if(!recActive.get()){
              recActive.set(true);recPanelKey.incrementAndGet();recSegments.set(0);
            }
            return AgentServer.Reply.recPanel("Pixel 已開始錄音，說「停止錄音」或單擊停止。");
          case CAPTURE_STOP:
            recActive.set(false);
            return new AgentServer.Reply("正在停止收音，請稍後到筆記頁查看。","check","隨行",true);
          case END:
            return new AgentServer.Reply("好。","","",true);
          default:
            break;
        }
        // Simulated Gemini 24-hour continuous conversation turn
        long now=virtualNowMs.get();
        List<Talk.Pair> snap;
        synchronized(history){snap=new ArrayList<>(history);}
        Talk.Plan plan=new Talk.Plan(snap,currentThreadTokens.get(),actual,false,now);
        String prevDay=plan.last()==null?"":Talk.day(plan.last().at);
        boolean fresh=plan.fresh();
        if(fresh){
          activeThreadId.incrementAndGet();
          currentThreadTokens.set(0);
          if(plan.newDay)threadRollovers24h.incrementAndGet();
          if(plan.rollover)threadRolloversToken.incrementAndGet();
        }else{
          sameThreadContinuations.incrementAndGet();
          if(!prevDay.isEmpty()&&!prevDay.equals(Talk.day(now)))midnightCrossedSameThread.incrementAndGet();
        }
        String sent=plan.prompt(actual,!fresh);
        String reply="串#"+activeThreadId.get()+"（"+Talk.day(now).substring(5)+"）回覆："+Command.clip(Taiwan.spoken(actual),22)+"。";
        if(actual.contains("長文"))reply=reply+"補充說明第一段內容。補充說明第二段內容。補充說明第三段內容。".repeat(4);
        if(sink!=null){
          int mid=reply.length()/2;
          sink.delta(reply.substring(0,mid));
          sink.delta(reply.substring(mid));
        }
        long cost=Talk.estimate(sent)+Talk.estimate(reply);
        if(actual.contains("大流量"))cost+=45000;
        currentThreadTokens.addAndGet(cost);
        history.add(new Talk.Pair(now,Taiwan.spoken(actual),reply,true));
        return new AgentServer.Reply(reply);
      }
    };

    try(AgentServer server=new AgentServer(token,handler,apps)){
      server.start();
      System.out.println("READY "+AgentServer.PORT);
      System.out.flush();
      BufferedReader in=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8));
      String cmd;
      while((cmd=in.readLine())!=null){
        if("STATS".equals(cmd)){
          JSONObject stats=new JSONObject()
            .put("historyCount",history.size())
            .put("activeThreadId",activeThreadId.get())
            .put("sameThreadContinuations",sameThreadContinuations.get())
            .put("midnightCrossedSameThread",midnightCrossedSameThread.get())
            .put("threadRollovers24h",threadRollovers24h.get())
            .put("threadRolloversToken",threadRolloversToken.get())
            .put("virtualDay",Talk.day(virtualNowMs.get()));
          System.out.println("STATS "+stats);
          System.out.flush();
        }else if("QUIT".equals(cmd)){
          break;
        }
      }
    }
  }
}
