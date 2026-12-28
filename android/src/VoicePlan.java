package com.dog3c.field;

import android.content.*;
import android.os.SystemClock;
import java.util.concurrent.CompletableFuture;
import static com.dog3c.field.AgentServer.Reply;

/** A one-shot hand-off from a confirmed voice turn to our visible, non-exported
 * walking screen. A notification, an old intent or a rebuilt Activity cannot
 * start location. The preview finishes the same turn without holding the Agent. */
final class VoicePlan {
  static final String EXTRA="voice-plan";
  private static VoicePlan pending;
  private final long ticket=SystemClock.elapsedRealtimeNanos();
  private final long deadline=SystemClock.elapsedRealtime()+7500;
  private final String destination;
  private final CompletableFuture<Reply> answer=new CompletableFuture<>();
  private VoicePlan(String name){destination=name;}

  static synchronized boolean inFlight(){return pending!=null;}
  static synchronized Reply open(Context context,Intent launch,String name){
    if(pending!=null||WalkService.active!=null)return Reply.failure("請先結束目前的步行行程。");
    if(!LensAccess.unlocked(context)||!WalkService.precise(context)||!Vault.routesPresent(context))
      return Reply.failure("請確認手機已解鎖，並允許隨行使用精確位置。");
    VoicePlan plan=new VoicePlan(name);pending=plan;
    try{
      context.startActivity(launch.putExtra(EXTRA,plan.ticket));
      WalkService.main.postDelayed(()->failLaunch(plan.ticket,"手機未開啟規劃。請在前景打開隨行再試。"),7500);
      return Reply.locating(plan.answer);
    }catch(RuntimeException e){
      pending=null;return Reply.failure("請先在手機打開隨行，再說一次目的地。");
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
  void failed(String text){answer.complete(Reply.failure(text));}
  void ready(WalkRoute route,int radius){
    String step=route.steps.get(0).words;
    String start=radius>WalkFix.GUIDE_METERS?"起點誤差約 "+radius+" 公尺，待定位穩定":step.isEmpty()?"請核對現場路況":"起步　"+step;
    answer.complete(Reply.prompt("Google Maps　·　步行\n"+Taiwan.spoken(destination)+"\n"+route.summary()+
        "\n"+start+"\n說「開始步行」或「取消導航」"));
  }
}
