package com.dog3c.field;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.media.*;
import android.os.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONException;

/** A recording starts only from CaptureActivity's visible confirmation button
 * or an explicitly opted-in, unlocked voice command.
 * The service owns a single microphone, never starts on boot and cannot be exported. */
public final class CaptureService extends Service {
  static final String CHANNEL="field.recording";
  private long voiceTicket;
  private static final String END="field.capture.stop",BEGIN="field.capture.confirmed";
  private static final int ID=141;
  private static volatile CaptureService current;
  private static volatile long armed;
  static volatile String last="";
  private volatile String session;
  private final int panelKey=ThreadLocalRandom.current().nextInt(1,99999);
  private volatile boolean stop,ready,audio,continuous;
  private volatile long ms;
  private volatile int count,peak;
  private volatile String finalText="",fragment="",error="";
  private volatile AudioRecord mic;
  private final ExecutorService worker=Executors.newSingleThreadExecutor();
  private final Handler main=new Handler(Looper.getMainLooper());
  private final BlockingQueue<byte[]> pcm=new ArrayBlockingQueue<>(60);
  private volatile boolean inputDone;
  static CaptureService active(){return current;}
  static boolean owns(String id){CaptureService s=current;return s!=null&&id.equals(s.session);}
  static boolean permission(Context c){return c.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;}
  static void start(CaptureActivity a,boolean save,boolean keepGoing){
    start(a,save,keepGoing,0);
  }
  static void start(CaptureActivity a,boolean save,boolean keepGoing,long ticket){
    if(!a.visible||!a.hasWindowFocus()||!permission(a)||!LensAccess.unlocked(a)||current!=null||GlassPad.active()||Interpretation.active())
      throw new IllegalStateException("not foreground");
    last="正在啟動…";
    a.startForegroundService(new Intent(a,CaptureService.class).setAction(BEGIN).putExtra("audio",save)
      .putExtra("continuous",save&&keepGoing).putExtra(VoiceRecording.EXTRA,ticket));
  }
  static void startFromVoice(Context c,boolean keepGoing,long ticket){
    if(ticket==0||!VoiceRecording.valid(c,ticket)||!permission(c)||!LensAccess.unlocked(c)||current!=null||GlassPad.active()||Interpretation.active())
      throw new IllegalStateException("voice not authorized");
    last="正在啟動…";
    c.startForegroundService(new Intent(c,CaptureService.class).setAction(BEGIN).putExtra("audio",true)
      .putExtra("continuous",keepGoing).putExtra(VoiceRecording.EXTRA,ticket));
  }
  static void end(){CaptureService s=current;if(s!=null)s.requestStop();}
  static boolean end(int key){
    CaptureService s=current;
    if(s==null||s.panelKey!=key)return false;
    s.requestStop();return true;
  }
  private void requestStop(){
    stop=true;
    AudioRecord a=mic;
    if(a!=null)try{a.stop();}catch(Exception ignored){}
  }
  static void invite(){armed=SystemClock.elapsedRealtime()+90000L;}
  static void dismiss(){armed=0;}
  static String view(boolean unlocked)throws JSONException{
    CaptureService s=current;
    if(s!=null){
      if(!unlocked)return LiveFrame.transcript("capture",0,0,s.head(),"手機已鎖定","", "請在 Pixel 停止");
      return LiveFrame.transcript("capture",s.panelKey,s.count,s.head(),s.mid(),s.brief(),s.voiceControlled()?"說「停止錄音」或單擊":"單擊結束  ·  Pixel 收音");
    }
    if(unlocked&&armed>SystemClock.elapsedRealtime())
      return LiveFrame.transcript("capture",0,0,"錄音與即時筆記","尚未收音","手機可啟用眼鏡聲控錄音","單擊返回");
    return null;
  }
  boolean saves(){return audio;}
  boolean ongoing(){return continuous;}
  boolean voiceControlled(){return voiceTicket!=0;}
  int level(){return stop?0:peak;}
  String head(){return stop?"正在儲存":!ready?"準備離線辨識":audio?"●  錄音中   "+Notebook.clock(ms):"●  即時筆記   "+Notebook.clock(ms);}
  String mid(){return !ready?"尚未開始收音":"Pixel 麥克風  ·  "+count+" 段";}
  String brief(){String body=finalText;String p=fragment;return body+(p.isEmpty()?"":body.isEmpty()?p:"\n"+p);}
  String finalLines(){return finalText;}
  String partial(){return fragment;}
  private Notification notice(){
    PendingIntent open=PendingIntent.getActivity(this,ID,CaptureActivity.open(this,audio,false),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    PendingIntent finish=PendingIntent.getService(this,ID,new Intent(this,CaptureService.class).setAction(END),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.glasses)
        .setContentTitle(continuous?"隨行  ·  持續錄音中":audio?"隨行  ·  錄音與即時筆記":"隨行  ·  即時筆記")
        .setContentText("Pixel 麥克風  ·  點此查看").setOngoing(true).setOnlyAlertOnce(true)
        .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open)
        .addAction(new Notification.Action.Builder(null,"停止並儲存",finish).build()).build();
  }
  @Override public int onStartCommand(Intent it,int flags,int startId){
    if(it==null||!BEGIN.equals(it.getAction())){
      if(it!=null&&END.equals(it.getAction()))requestStop();
      if(current==null)stopSelf();return START_NOT_STICKY;
    }
    if(current!=null){VoiceRecording.fail(it.getLongExtra(VoiceRecording.EXTRA,0),"已有錄音進行中。");return START_NOT_STICKY;}
    voiceTicket=it.getLongExtra(VoiceRecording.EXTRA,0);
    if(!permission(this)||!LensAccess.unlocked(this)||GlassPad.active()||Interpretation.active()
        ||(voiceControlled()&&!VoiceRecording.valid(this,voiceTicket))){
      VoiceRecording.fail(voiceTicket,"請解鎖手機並確認錄音權限。");
      last="未開始，請解鎖手機並確認麥克風權限。";stopSelf();return START_NOT_STICKY;
    }
    audio=it.getBooleanExtra("audio",false);
    continuous=audio&&it.getBooleanExtra("continuous",false);
    try{
      getSystemService(NotificationManager.class).createNotificationChannel(
          new NotificationChannel(CHANNEL,"錄音中的停止按鈕",NotificationManager.IMPORTANCE_LOW));
      if(Build.VERSION.SDK_INT>=30)startForeground(ID,notice(),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
      else startForeground(ID,notice());
    }catch(RuntimeException ex){
      last="請在手機前景按開始，並允許麥克風。";VoiceRecording.fail(voiceTicket,last);stopSelf();return START_NOT_STICKY;
    }
    current=this;armed=0;last="";
    worker.execute(this::run);return START_NOT_STICKY;
  }
  static AudioRecord microphone(Context context){
    int minimum=AudioRecord.getMinBufferSize(AudioPipe.RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
    if(minimum<=0)throw new IllegalStateException("sampling");
    AudioRecord r=new AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.MIC)
      .setAudioFormat(new AudioFormat.Builder().setSampleRate(AudioPipe.RATE)
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
      .setBufferSizeInBytes(Math.max(64000,minimum*4)).build();
    try{
      for(AudioDeviceInfo dev:context.getSystemService(AudioManager.class).getDevices(AudioManager.GET_DEVICES_INPUTS)){
        if(dev.getType()==AudioDeviceInfo.TYPE_BUILTIN_MIC){r.setPreferredDevice(dev);break;}
      }
      return r;
    }catch(RuntimeException ex){r.release();throw ex;}
  }
  private void capture(){
    final long begin=SystemClock.elapsedRealtime();
    try{
      android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
      long bytes=0,nextCheck=0;int zeros=0;
      final long limit=AudioPipe.capacity(continuous);
      while(!stop&&bytes<limit&&(continuous||SystemClock.elapsedRealtime()-begin<1800000L)){
        if(continuous&&bytes>=nextCheck){
          if(AudioPipe.diskLow(getFilesDir().getUsableSpace())){error="手機空間不足，已停止收音。請查看已存的錄音。";break;}
          nextCheck=bytes+5L*AudioPipe.PER_SECOND;
        }
        byte[] b=new byte[6400];
        int n=mic.read(b,0,(int)Math.min(b.length,limit-bytes),AudioRecord.READ_BLOCKING);
        if(n<0){if(!stop)error="麥克風已中斷";break;}
        if(n==0){if(++zeros>10)break;continue;}
        zeros=0;if((n&1)!=0){error="錄音格式中斷";break;}
        if(bytes==0){
          AudioDeviceInfo src=mic.getRoutedDevice();
          if(src!=null&&src.getType()!=AudioDeviceInfo.TYPE_BUILTIN_MIC){error="請切回手機麥克風";break;}
        }
        if(!pcm.offer(n==b.length?b:Arrays.copyOf(b,n))){error="裝置過忙，已停止收音";break;}
        bytes+=n;peak=AudioPipe.level(b,n);
      }
    }catch(Exception e){if(!stop)error="未能讀取 Pixel 麥克風";}
    finally{requestStop();inputDone=true;}
  }
  private void accept(Notebook db,OfflineVoice.Result r,long at)throws Exception{
    if(!r.complete){fragment=r.text;return;}
    fragment="";
    if(r.text.isEmpty())return;
    // No command dispatch from recorded content. An isolated final stop
    // phrase can only terminate a voice-initiated run.
    if(voiceControlled()&&Command.endRecording(r.text)){requestStop();return;}
    db.line(session,count,at,r.text);
    String text=finalText;
    String all=text.isEmpty()?r.text:text+"\n"+r.text;
    finalText=all.substring(Math.max(0,all.length()-4000));count++;
  }
  private void run(){
    Notebook db=Notebook.get(this);AudioPipe pipe=null;Thread input=null;
    try{
      boolean fresh=!new File(getNoBackupFilesDir(),"vosk-model-small-cn-0.22/ready1").exists();
      if(getFilesDir().getUsableSpace()<(fresh?110000000L:0)+(audio?90000000L:10000000L)){
        error="手機剩餘空間不足";return;
      }
      Assistant.prepare(this);
      try(OfflineVoice engine=new OfflineVoice(this)){
        if(stop||!permission(this)||!LensAccess.unlocked(this)||Interpretation.active())return;
        session=db.begin(audio?Notebook.AUDIO:Notebook.PHONE);
        pipe=new AudioPipe(audio?(seq,after,data)->db.put(session,Notebook.VOICE,seq,after,data):null,continuous);
        if(!WakeService.releaseForCapture())throw new IOException("wake microphone busy");
        mic=microphone(this);
        if(stop||!LensAccess.unlocked(this)||(voiceControlled()&&!VoiceRecording.valid(this,voiceTicket)))return;
        mic.startRecording();
        if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("unavailable");
        if(voiceControlled()&&!VoiceRecording.started(this,voiceTicket))return;
        ready=true;
        input=new Thread(this::capture,"field-microphone");input.start();
        while(!inputDone||!pcm.isEmpty()){
          byte[] b=pcm.poll(350,TimeUnit.MILLISECONDS);
          if(b==null)continue;
          pipe.feed(b,b.length);ms=pipe.elapsed();
          accept(db,engine.accept(b,b.length),ms);
          Arrays.fill(b,(byte)0);
        }
        pipe.end();
        accept(db,engine.accept(null,0),ms);
      }
    }catch(LinkageError e){error="本機辨識模組無法載入";}
    catch(Exception e){error=ready?"收音或儲存中斷":"啟動失敗，請確認麥克風與可用空間";}
    finally{
      requestStop();
      if(input!=null)try{input.join(1500);}catch(InterruptedException ignored){Thread.currentThread().interrupt();}
      AudioRecord r=mic;mic=null;if(r!=null)try{r.release();}catch(Exception ignored){}
      pcm.clear();
      try{if(pipe!=null)pipe.end();db.complete(session,ms);}
      catch(Exception e){error="請在紀錄中確認已儲存的部分";}
      last=!error.isEmpty()?error:!ready||ms==0?"已取消，沒有開始收音。":
        (audio?"已存 "+Notebook.clock(ms)+" 錄音":"收音結束")+
        (count==0?"，沒有辨識到文字。":"，共 "+count+" 段筆記。");
      VoiceRecording.fail(voiceTicket,last);
      fragment="";finalText="";ready=false;
      main.post(()->{
        if(current==this)current=null;
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();LinkService.refreshUI();
      });
    }
  }
  @Override public void onDestroy(){
    requestStop();if(current==this)current=null;worker.shutdown();super.onDestroy();
  }
  @Override public IBinder onBind(Intent i){return null;}
}
