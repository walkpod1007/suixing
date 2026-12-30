package com.dog3c.field;

import android.content.*;
import java.util.*;
import org.json.*;
import static com.dog3c.field.AgentServer.Reply;

/** Entry point shared by the on-phone UI and authenticated glasses turns. */
final class Assistant {
  static void prepare(Context c){
    if(Taiwan.ready())return;
    try{Taiwan.load(c.getAssets().open("opencc/tw.tsv"));}
    catch(java.io.IOException e){LinkService.issue="繁體字典無法載入，請更新隨行。";}
  }
  static SharedPreferences prefs(Context c){return c.getSharedPreferences("field",Context.MODE_PRIVATE);}
  static boolean nativeMode(Context c){return !prefs(c).getBoolean("apiMode",false);}
  static boolean directNav(Context c){return prefs(c).getBoolean("directNav",true);}
  static String provider(Context c){return nativeMode(c)?"Gemini · Pixel":selected(c).label;}
  static Model selected(Context c){return Model.resolve(prefs(c).getString("model",null));}
  static int option(Context c,String name,int fallback){
    int v=prefs(c).getInt(name,fallback);return v>=0&&v<4?v:fallback;
  }
  static int pauseSeconds(Context c){
    int s=prefs(c).getInt("pauseSeconds",6);
    return s==4||s==6||s==9||s==12?s:6;
  }
  static Command parse(Context c,String text){
    return Command.parse(text,Command.LANGS[option(c,"target",1)],Command.MODES[option(c,"travel",0)]);
  }
  static synchronized JSONArray notes(Context c)throws Exception{
    return new JSONArray(prefs(c).getString("notes","[]"));
  }
  private static synchronized boolean save(Context c,String text,boolean glasses)throws Exception{
    JSONArray old=notes(c),all=new JSONArray();
    all.put(new JSONObject().put("id",UUID.randomUUID().toString()).put("at",System.currentTimeMillis())
      .put("origin",glasses?"glasses":"phone").put("text",text));
    for(int i=0;i<old.length();i++)all.put(old.get(i));
    return prefs(c).edit().putString("notes",all.toString()).commit();
  }
  static synchronized boolean delete(Context c,String id)throws Exception{
    if(id.isEmpty())return false;
    JSONArray all=notes(c);
    for(int i=0;i<all.length();i++)if(id.equals(all.getJSONObject(i).optString("id"))){
      all.remove(i);return prefs(c).edit().putString("notes",all.toString()).commit();
    }
    return false;
  }
  static int today(Context c)throws Exception{
    Calendar cal=Calendar.getInstance();
    cal.set(Calendar.HOUR_OF_DAY,0);cal.set(Calendar.MINUTE,0);cal.set(Calendar.SECOND,0);cal.set(Calendar.MILLISECOND,0);
    int n=0;JSONArray all=notes(c);
    for(int i=0;i<all.length();i++)if(all.getJSONObject(i).optLong("at",0)>=cal.getTimeInMillis())n++;
    return n;
  }
  private volatile MiniMax model;
  private volatile Gemini nativeChat;
  private volatile boolean cancelled;
  String outcome="local";
  void cancel(){cancelled=true;MiniMax m=model;if(m!=null)m.cancel();Gemini g=nativeChat;if(g!=null)g.cancel();}
  Reply run(Context c,Command cmd,boolean glasses){
    return run(c,cmd,glasses,null,false);
  }
  Reply run(Context c,Command cmd,boolean glasses,ModelStream.Sink sink){
    return run(c,cmd,glasses,sink,false);
  }
  Reply run(Context c,Command cmd,boolean glasses,ModelStream.Sink sink,boolean lensHud){
    if(cancelled)return Reply.failure("已取消。");
    try{
      switch(cmd.kind){
        case HELP:return new Reply(Command.help());
        case CONVERSATION:
          if(glasses&&!LensAccess.unlocked(c))return Reply.failure("請先解鎖手機，再開始對話。");
          return Reply.listen(nativeMode(c)?"請說，會接續 24 小時內的 Gemini 對話。\n說「暫停」可停止接話。":"請說，說「暫停」可停止接話。");
        case NEW_CHAT:case CLEAN_CHAT:
          if(!nativeMode(c))return new Reply("這個功能適用於 Pixel 上的 Gemini 對話。");
          Reply started=Gemini.fresh(c,cmd.kind==Command.Kind.NEW_CHAT);
          if(!glasses&&started.icon.isEmpty())LinkService.clearReader();
          return started;
        case MODEL:if(nativeMode(c))return new Reply("目前使用 Pixel 的 Gemini 應用程式。");
          return new Reply("目前使用 MiniMax "+selected(c).label+"。","info","隨行模型",true);
        case TEST:return new Reply("隨行已接上眼鏡。","check","隨行",true);
        case INTERPRET:
          return new Reply("請在眼鏡開啟「隨行」，雙擊說「開始"+InterpretText.name("default".equals(cmd.option)?Interpretation.preferred(c):cmd.option)+"翻譯」。","info","即時翻譯",true);
        case INTERPRET_STOP:
          if(Interpretation.active()){Interpretation.stop();return new Reply("已結束即時翻譯。","check","隨行",true);}
          return new Reply("目前沒有進行中的即時翻譯。","info","隨行",true);
        case LIVE_NOTE:case RECORD:return Actions.capture(c,cmd,glasses);
        case CAPTURE_STOP:
          if(VoiceRecording.cancel()){CaptureService.end();return new Reply("已取消啟動錄音。","check","隨行",true);}
          if(CaptureService.active()!=null){CaptureService.end();return new Reply("正在停止收音，請稍後到筆記頁查看。","check","隨行",true);}
          if(GlassPad.active()){GlassPad.stop();return new Reply("已結束眼鏡筆記。","check","隨行",true);}
          return new Reply("目前沒有進行中的隨行錄音或筆記。","info","隨行",true);
        case NAV_PROMPT:return Reply.prompt(cmd.value);
        case NAV_CANCEL:return new Reply(cmd.value,"nav","隨行導航",true);
        case WALK_PLAN:
          if(!glasses||cmd.value.isEmpty())return Reply.failure("請先說「導航到」加地點，再核對目的地。");
          return Actions.open(c,cmd,true,lensHud);
        case WALK_STOP:
          if(VoicePlan.cancelLaunch())return new Reply("已取消規劃。","check","隨行導航",true);
          if(MapLens.demoActive()){MapLens.main.post(MapLens::endDemo);return new Reply("已結束導航示範。","check","隨行導航",true);}
          if(WalkService.active==null)return new Reply("隨行沒有進行中的步行導航。","info","隨行導航",true);
          WalkService.end();return new Reply("已停止步行導航。","check","隨行導航",true);
        case WALK_START:
          if("resume".equals(cmd.option)&&WalkService.active!=null)
            return lensHud?Reply.navPanel("已切回隨行導航畫面。"):new Reply("正在步行導航前往"+Taiwan.spoken(WalkService.active.destination)+"。","nav","隨行導航",true);
          if(WalkService.confirm())
            return lensHud?Reply.navPanel("已開始步行。請看「隨行」或「隨行導航」。"):new Reply("已開始步行。請看「隨行」或「隨行導航」。","nav","隨行導航",true);
          return new Reply("請先說「導航到」加地點，啟動步行導航。","info","隨行導航",true);
        case TURN_DEMO:
          if(MapLens.navigating())return lensHud?Reply.navPanel("正在接收地圖指示，已略過示範。"):new Reply("正在接收地圖指示，已略過示範。","nav","導航中",true);
          MapLens.main.post(MapLens::demo);
          return lensHud?Reply.navPanel("四十秒示範可在「隨行」或「隨行導航」查看。"):new Reply("四十秒示範可在「隨行」或「隨行導航」查看。","nav","示範路線",true);
        case TURN:
          NavStep step=MapLens.step();
          if(step==null){
            WalkService walking=WalkService.active;
            if(walking!=null&&walking.state==WalkService.Phase.GUIDING)
              return lensHud?Reply.navPanel("暫停顯示方向。"+walking.positionHint):new Reply("暫停顯示方向。"+walking.positionHint+"。請先確認現場路況。","nav","確認位置",true);
            return new Reply("目前沒有明確的轉向指示，請以手機地圖為準。","info","等待導航",true);
          }
          return lensHud?Reply.navPanel((MapLens.demoActive()?"這是示範。":"")+step.spoken()):
            new Reply((MapLens.demoActive()?"這是示範。":"")+step.spoken(),"nav",step.move.symbol+"  "+step.action,true);
        case END:return new Reply("好。","","",true);
        case NOTE:
          if(cmd.value.isEmpty())return new Reply("請在「記筆記」後面說出內容。");
          if(!save(c,glasses?Taiwan.spoken(cmd.value):cmd.value,glasses))return Reply.failure("筆記沒有存好，請再試一次。");
          return new Reply("已存到手機。","check","筆記已儲存",true);
        case COUNT:
          int books=Notebook.get(c).today();
          return new Reply("今天有 "+today(c)+" 則單句筆記"+(books>0?"，另有 "+books+" 份即時紀錄":"")+"。","info","手機筆記",true);
        case WALK_HOME:case UNKNOWN:case OPEN:case ROUTE:return Actions.open(c,cmd,glasses,lensHud);
        case TRANSLATE:case ASK:
          if(cmd.value.isEmpty())return new Reply(cmd.kind==Command.Kind.ASK?"請說出問題。":"請說出要翻譯的句子。");
          if(nativeMode(c)){
            nativeChat=new Gemini();
            if(cancelled)return Reply.failure("已取消。");
            Reply nr=nativeChat.ask(c,cmd,glasses,sink);outcome=nativeChat.outcome;return nr;
          }
          model=new MiniMax(selected(c));
          if(cancelled)return Reply.failure("已取消。");
          String target=cmd.kind==Command.Kind.TRANSLATE?cmd.option:"";
          Taiwan.Stream converted=sink!=null&&Taiwan.chinese(target)?new Taiwan.Stream(sink):null;
          String answer=model.ask(c,cmd.value,target,converted==null?sink:converted);
          if(converted!=null)answer=converted.finish(answer);
          else if(Taiwan.chinese(target))answer=Taiwan.answer(answer);
          outcome=model.status;return new Reply(answer);
        default:return Reply.failure("請再說一次。");
      }
    }catch(MiniMax.Failure e){outcome=e.code;return Reply.failure(e.getMessage());}
    catch(java.io.IOException e){outcome="spare_closed";return Reply.failure("鏡片連線已中斷，請再試一次。");}
    catch(Exception e){outcome="internal";return Reply.failure("這次沒完成，請再試一次。");}finally{model=null;nativeChat=null;}
  }
}
