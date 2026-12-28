package com.dog3c.field;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.AudioRecord;
import android.os.*;
import java.io.IOException;
import java.util.Arrays;

/** Optional on-device keyword listener. Only a boolean crosses the recognizer
 * boundary. No transcription, storage, network, or Android action routing. */
public final class WakeService extends Service {
  private static final String CHANNEL="field.wake",START="wake.start",STOP="wake.stop";
  private static final int ID=147;
  private static volatile WakeService current;
  private static volatile long quietUntil,startingUntil;
  private static volatile boolean ownsMic;
  private static final Object inputLock=new Object();
  static volatile int triggers,queued;
  static volatile String status="";
  private volatile boolean closing;
  private volatile AudioRecord mic;
  private Thread worker;

  static boolean active(){return current!=null||startingUntil>SystemClock.elapsedRealtime();}
  static boolean listening(){return ownsMic;}
  static boolean notification(Context c){
    NotificationManager n=c.getSystemService(NotificationManager.class);
    NotificationChannel channel=n.getNotificationChannel(CHANNEL);
    return n.areNotificationsEnabled()&&(channel==null||channel.getImportance()!=NotificationManager.IMPORTANCE_NONE);
  }
  static void begin(MainActivity a){
    if(active())return;
    if(!a.resumed||!a.hasWindowFocus()||!LensAccess.unlocked(a)||!CaptureService.permission(a)
       ||!notification(a)||!LinkService.live()){
      a.toast("請先讓手機解鎖、接上眼鏡，並允許麥克風和通知。");return;
    }
    status="正在準備本機喚醒";startingUntil=SystemClock.elapsedRealtime()+5000;
    try{a.startForegroundService(new Intent(a,WakeService.class).setAction(START));}
    catch(RuntimeException problem){startingUntil=0;status="請在隨行前景重新開始。";}
    LinkService.refreshUI();
  }
  static void end(){
    startingUntil=0;
    WakeService s=current;
    if(s!=null)s.finish("已關閉本機喚醒");
  }
  private void finish(String reason){
    if(closing)return;
    closing=true;status=reason;
    AudioRecord input=mic;
    if(input!=null)try{input.stop();}catch(RuntimeException ignored){}
    stopSelf();LinkService.refreshUI();
  }
  static void pause(long ms){
    if(active())quietUntil=Math.max(quietUntil,SystemClock.elapsedRealtime()+ms);
  }
  // The capture worker calls this after publishing CaptureService.active().
  // The listener yields its audio input first, including while loading a model.
  static boolean releaseForCapture()throws InterruptedException{
    long until=SystemClock.elapsedRealtime()+3000;
    synchronized(inputLock){
      while(ownsMic&&SystemClock.elapsedRealtime()<until)inputLock.wait(160);
      return !ownsMic;
    }
  }
  private Notification notice(String text){
    PendingIntent open=PendingIntent.getActivity(this,ID,new Intent(this,MainActivity.class)
      .setAction("glasses").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    PendingIntent stop=PendingIntent.getService(this,ID,new Intent(this,WakeService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.glasses)
      .setContentTitle("隨行  ·  Hello RayNeo 本機喚醒").setContentText(text)
      .setOnlyAlertOnce(true).setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE)
      .setContentIntent(open).addAction(new Notification.Action.Builder(null,"關閉喚醒",stop).build()).build();
  }
  private void update(String message){
    if(closing||current!=this||message.equals(status))return;
    status=message;
    getSystemService(NotificationManager.class).notify(ID,notice(message));LinkService.refreshUI();
  }
  @Override public int onStartCommand(Intent intent,int flags,int startId){
    if(intent==null||!START.equals(intent.getAction())){finish("已關閉本機喚醒");return START_NOT_STICKY;}
    if(current!=null)return START_NOT_STICKY;
    if(SystemClock.elapsedRealtime()>=startingUntil||!LensAccess.unlocked(this)||!LinkService.live()
        ||!CaptureService.permission(this)||!notification(this)){
      startingUntil=0;finish("請回到隨行重新開啟喚醒。");return START_NOT_STICKY;
    }
    try{
      getSystemService(NotificationManager.class).createNotificationChannel(
        new NotificationChannel(CHANNEL,"本機喚醒與停止按鈕",NotificationManager.IMPORTANCE_LOW));
      if(Build.VERSION.SDK_INT>=30)startForeground(ID,notice(status),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
      else startForeground(ID,notice(status));
    }catch(RuntimeException denied){
      startingUntil=0;finish("請在手機前景開啟喚醒，並允許麥克風與通知。");return START_NOT_STICKY;
    }
    current=this;startingUntil=0;quietUntil=0;
    worker=new Thread(this::loop,"suixing-keyword");worker.start();LinkService.refreshUI();
    return START_NOT_STICKY;
  }
  private String suspended(){
    if(!LinkService.live())return "眼鏡已離線，暫停收音";
    if(CaptureService.active()!=null)return "錄音使用麥克風，暫停喚醒";
    if(Interpretation.active()||GlassPad.active())return "眼鏡正在聽寫，暫停喚醒";
    if(LinkService.busy||LensAccess.inUse())return "正在回答，暫停喚醒";
    if(SystemClock.elapsedRealtime()<quietUntil)return "已暫停待命，稍後自動恢復";
    return "";
  }
  private void loop(){
    try{
      long lost=0;
      while(current==this&&!closing){
        if(!CaptureService.permission(this)||!notification(this)||!LinkService.running()){
          finish("連線或權限變更，已關閉本機喚醒。");return;
        }
        if(!LinkService.live()){
          if(lost==0)lost=SystemClock.elapsedRealtime();
          if(SystemClock.elapsedRealtime()-lost>60000){finish("眼鏡離線超過一分鐘，已關閉本機喚醒。");return;}
        }else lost=0;
        String reason=suspended();
        if(!reason.isEmpty()){update(reason);SystemClock.sleep(350);continue;}
        if(!listen())continue;
        // Release the phone microphone before asking Spare for a new turn.
        if(closing||current!=this||!suspended().isEmpty())continue;
        triggers++;pause(12000);
        if(!LensAccess.unlocked(this)){
          update("聽到喚醒詞，請先解鎖手機再說。");
        }else if("queued".equals(LinkService.requestGlassesMic())){
          queued++;update("已請眼鏡收音，看到「請說」再開口");
        }else update("眼鏡忙碌，稍後再說一次");
        for(int i=0;i<12&&!closing;i++)SystemClock.sleep(250);
      }
    }catch(Exception|LinkageError problem){
      if(!closing)finish("無法使用本機喚醒，請確認麥克風、空間和連線。");
    }
  }
  private boolean listen()throws Exception{
    byte[] pcm=new byte[3200];
    try(OfflineVoice engine=new OfflineVoice(this,true)){
      synchronized(inputLock){
        if(closing||current!=this||!suspended().isEmpty()||ownsMic)return false;
        ownsMic=true;
      }
      try{
        mic=CaptureService.microphone(this);
        if(closing||!suspended().isEmpty())return false;
        mic.startRecording();
        if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("microphone");
        update("Pixel 麥克風待命中  ·  離線辨識，不存音檔");
        int misses=0,round=0;
        while(!closing&&suspended().isEmpty()){
          if((++round%20)==0&&(!CaptureService.permission(this)||!notification(this)))return false;
          int size=mic.read(pcm,0,pcm.length,AudioRecord.READ_BLOCKING);
          if(size<0||size==0&&++misses>10)throw new IOException("input");
          if(size==0)continue;
          misses=0;
          boolean heard=engine.triggered(pcm,size);Arrays.fill(pcm,(byte)0);
          if(heard)return true;
        }
        return false;
      }finally{
        AudioRecord input=mic;mic=null;
        if(input!=null){
          try{input.stop();}catch(RuntimeException ignored){}
          try{input.release();}catch(RuntimeException ignored){}
        }
        synchronized(inputLock){ownsMic=false;inputLock.notifyAll();}
      }
    }finally{Arrays.fill(pcm,(byte)0);}
  }
  @Override public void onDestroy(){
    closing=true;
    if(current==this)current=null;
    AudioRecord input=mic;
    if(input!=null)try{input.stop();}catch(RuntimeException ignored){}
    stopForeground(STOP_FOREGROUND_REMOVE);LinkService.refreshUI();super.onDestroy();
  }
  @Override public IBinder onBind(Intent intent){return null;}
}
