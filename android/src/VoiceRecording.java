package com.dog3c.field;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.concurrent.*;
import static com.dog3c.field.AgentServer.Reply;

/** Hand off an explicit voice request to a visible activity or unlocked
 * AccessibilityService context when Gemini is in the foreground.
 * Permission alone never opts in. */
final class VoiceRecording {
  static final String EXTRA="capture.voice.request";
  private static final String PREF="capture.voice.enabled.v1";
  private static VoiceRecording pending;
  private final long id=SystemClock.elapsedRealtimeNanos();
  private final long expires=SystemClock.elapsedRealtime()+7500;
  private final boolean continuous;
  private final CompletableFuture<Reply> response=new CompletableFuture<>();
  private boolean launched;
  private VoiceRecording(boolean continuous){this.continuous=continuous;}

  static boolean enabled(Context c){return Assistant.prefs(c).getBoolean(PREF,false);}
  static boolean notification(Context c){
    NotificationManager nm=c.getSystemService(NotificationManager.class);
    NotificationChannel channel=nm.getNotificationChannel(CaptureService.CHANNEL);
    return nm.areNotificationsEnabled()&&(channel==null||channel.getImportance()!=NotificationManager.IMPORTANCE_NONE);
  }
  static boolean available(Context c){
    return enabled(c)&&CaptureService.permission(c)&&notification(c)&&LensAccess.unlocked(c)
      &&LinkService.running()&&!Interpretation.active()&&!GlassPad.active();
  }
  static synchronized boolean enable(Context c,boolean on){
    if(on&&(!LensAccess.unlocked(c)||!CaptureService.permission(c)||!notification(c)))return false;
    if(!on)cancel();
    return Assistant.prefs(c).edit().putBoolean(PREF,on).commit();
  }
  static synchronized boolean isPending(){return pending!=null&&SystemClock.elapsedRealtime()<pending.expires;}
  static synchronized boolean cancel(){
    if(pending==null)return false;
    fail(pending.id,"已取消啟動錄音。");return true;
  }
  static Reply open(Context c,Intent intent,boolean continuous){
    final VoiceRecording request;
    synchronized(VoiceRecording.class){
      if(pending!=null||CaptureService.active()!=null)return Reply.recPanel("已在錄音中，說「停止錄音」或單擊結束。");
      if(!available(c))return Reply.failure("請在手機檢查聲控錄音和權限。");
      request=new VoiceRecording(continuous);pending=request;
    }
    try{
      Context app=c.getApplicationContext();
      LensAccess.startFromGlasses(c,intent.putExtra(EXTRA,request.id));
      // If Gemini holds window focus on Android 15 while switching from conversation to recording,
      // start CaptureService directly via the active unlocked AccessibilityService after 550 ms.
      WalkService.main.postDelayed(()->fallbackStart(app,request.id),550);
      // Only a glasses dispatcher waits here. Do not acknowledge recording
      // until the microphone has actually entered RECORDSTATE_RECORDING.
      return request.response.get(16,TimeUnit.SECONDS);
    }catch(Exception unavailable){
      fail(request.id,"未啟動錄音。請讓手機保持解鎖並開啟隨行。");
      return request.response.getNow(Reply.failure("錄音未啟動。"));
    }
  }
  private static synchronized void fallbackStart(Context app,long id){
    VoiceRecording request=pending;
    if(request==null||request.id!=id||request.launched)return;
    if(SystemClock.elapsedRealtime()>=request.expires||!available(app)||CaptureService.active()!=null)return;
    request.launched=true;
    try{CaptureService.startFromVoice(LensAccess.launchContext(app),request.continuous,id);}
    catch(RuntimeException problem){request.launched=false;}
  }
  static synchronized void accept(CaptureActivity activity,long id){
    VoiceRecording request=pending;
    if(request==null||request.id!=id||request.launched)return;
    if(!activity.visible||!activity.hasWindowFocus()||activity.isFinishing()||activity.isDestroyed()
        ||SystemClock.elapsedRealtime()>=request.expires||!available(activity)){
      fail(id,"未啟動錄音，請解鎖手機後重新說一次。");return;
    }
    request.launched=true;
    try{CaptureService.start(activity,true,request.continuous,id);}
    catch(RuntimeException problem){fail(id,"請回到錄音頁檢查麥克風和通知權限。");}
  }
  static synchronized boolean valid(Context c,long id){
    return id!=0&&pending!=null&&pending.id==id&&pending.launched
        &&SystemClock.elapsedRealtime()<pending.expires&&available(c);
  }
  static synchronized boolean started(Context c,long id){
    if(!valid(c,id))return false;
    String limit=pending.continuous?"將持續至手動停止。":"最長 30 分鐘。";
    pending.response.complete(Reply.recPanel("Pixel 已開始錄音，"+limit+"說「停止錄音」或按手機通知停止。"));
    pending=null;return true;
  }
  static synchronized void fail(long id,String message){
    if(id==0||pending==null||pending.id!=id)return;
    pending.response.complete(Reply.failure(message));pending=null;
  }
}
