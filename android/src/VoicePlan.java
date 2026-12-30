package com.dog3c.field;

import android.content.*;
import android.os.SystemClock;
import java.util.concurrent.*;
import static com.dog3c.field.AgentServer.Reply;

/** A one-shot hand-off from a voice turn to our non-exported walking service.
 * When launched from the full-screen lens in direct mode, switches immediately
 * to the live Navigation Screen as soon as locating starts. */
final class VoicePlan {
  static final String EXTRA="voice-plan";
  private static VoicePlan pending;
  private final long ticket=SystemClock.elapsedRealtimeNanos();
  private final long deadline=SystemClock.elapsedRealtime()+7500;
  private final String destination;
  final boolean autoGuide;
  private final CompletableFuture<Boolean> locatingStarted=new CompletableFuture<>();
  private final CompletableFuture<Reply> answer=new CompletableFuture<>();
  private VoicePlan(String name,boolean autoGuide){destination=name;this.autoGuide=autoGuide;}

  static synchronized boolean inFlight(){return pending!=null;}
  static Reply open(Context context,Intent launch,String name){
    return open(context,launch,name,false,false);
  }
  static Reply open(Context context,Intent launch,String name,boolean autoGuide,boolean lensHud){
    final VoicePlan plan;
    synchronized(VoicePlan.class){
      if(!autoGuide&&(pending!=null||WalkService.active!=null))return Reply.failure("請先結束目前的步行行程。");
      if(autoGuide&&pending!=null)failLaunch(pending.ticket,"已改往新目的地。");
      if(!LensAccess.unlocked(context)||!WalkService.precise(context)||!Vault.routesPresent(context))
        return Reply.failure("請確認手機已解鎖，並允許隨行使用精確位置。");
      plan=new VoicePlan(name,autoGuide);pending=plan;
    }
    try{
      Context app=context.getApplicationContext();
      LensAccess.startFromGlasses(context,launch.putExtra(EXTRA,plan.ticket).putExtra(WalkService.AUTO_GUIDE,autoGuide));
      // If Gemini or another foreground transition delays WalkActivity focus on Android 15,
      // start WalkService directly via the active unlocked AccessibilityService after 450 ms.
      WalkService.main.postDelayed(()->{
        if(!matches(plan.ticket,name))return;
        if(!LensAccess.unlocked(app)||!WalkService.precise(app)||!Vault.routesPresent(app))return;
        try{WalkService.begin(LensAccess.launchContext(app),name,plan.ticket,autoGuide);}
        catch(RuntimeException ignored){}
      },450);
      WalkService.main.postDelayed(()->failLaunch(plan.ticket,"手機未開啟規劃。請在前景打開隨行再試。"),7500);
      if(lensHud&&autoGuide){
        try{
          if(Boolean.TRUE.equals(plan.locatingStarted.get(2200,TimeUnit.MILLISECONDS)))
            return Reply.navPanel("隨行導航："+Taiwan.spoken(name));
        }catch(Exception ignored){}
        if(WalkService.active!=null)return Reply.navPanel("隨行導航："+Taiwan.spoken(name));
      }
      return Reply.locating(plan.answer);
    }catch(RuntimeException e){
      synchronized(VoicePlan.class){if(pending==plan)pending=null;}
      return Reply.failure("請先在手機打開隨行，再說一次目的地。");
    }
  }
  static synchronized boolean matches(long id,String target){
    return pending!=null&&id==pending.ticket&&pending.destination.equals(target)
      &&SystemClock.elapsedRealtime()<pending.deadline;
  }
  static synchronized VoicePlan take(long id,String target){
    if(!matches(id,target))return null;
    VoicePlan result=pending;pending=null;return result;
  }
  static synchronized boolean cancelLaunch(){
    if(pending==null)return false;
    failLaunch(pending.ticket,"已取消步行規劃。");return true;
  }
  static synchronized void failLaunch(long id,String message){
    if(pending==null||pending.ticket!=id)return;
    VoicePlan plan=pending;pending=null;plan.failed(message);
  }
  void onLocatingStarted(){locatingStarted.complete(true);}
  void failed(String text){locatingStarted.complete(false);answer.complete(Reply.failure(text));}
  void started(WalkRoute route,int radius){
    String step=route.steps.get(0).words;
    String start=radius>WalkFix.GUIDE_METERS?"定位誤差約 "+radius+" 公尺，走出室內穩定後自動顯示方向":step.isEmpty()?"請核對現場路況":"起步　"+step;
    answer.complete(Reply.navPanel("Google Maps　·　步行\n"+Taiwan.spoken(destination)+"\n"+route.summary()+"\n"+start));
  }
  void ready(WalkRoute route,int radius){
    String step=route.steps.get(0).words;
    String start=radius>WalkFix.GUIDE_METERS?"起點誤差約 "+radius+" 公尺，待定位穩定":step.isEmpty()?"請核對現場路況":"起步　"+step;
    answer.complete(Reply.prompt("Google Maps　·　步行\n"+Taiwan.spoken(destination)+"\n"+route.summary()+
        "\n"+start+"\n說「開始步行」或「取消導航」"));
  }
}
