package com.dog3c.field;

import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.util.Base64;
import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.security.SecureRandom;
import java.util.*;

/** User-controlled phone Agent. Navigation is independent of phone notification content. */
public final class LinkService extends Service implements AgentServer.Handler {
  static final String CHANNEL="field.connection",STOP="com.dog3c.field.PAUSE";
  static final int ID=88;
  static volatile LinkService active;
  static volatile String issue="",lastResult="",lastQuestion="",event="";
  static volatile long answeredAt,handshakeAt,changedAt;
  // Elapsed time never jumps backwards on a wall clock change.
  static volatile long lensTurn,previewReset;
  static volatile boolean busy;
  static volatile Runnable ui;
  static final Handler main=new Handler(Looper.getMainLooper());
  private volatile AgentServer server;
  private volatile Assistant current;
  private final VoiceRoute destinations=new VoiceRoute();
  private final NativeSpeech phrases=new NativeSpeech();
  private final Runnable dropPhrase=()->phrases.expire(SystemClock.elapsedRealtime());
  private volatile int turns,modelReplies,androidRequests,refused,sentEvents;
  private volatile String resultCode="none",delivery="none",lastFault="none",requestModel="none";
  private volatile String lastCheck="none";
  private volatile int written,dropped,denied,captionsShown,followUps,queued,overlap;
  private volatile int readerAsks,readerPages,readerResults;
  private volatile long elapsed;
  private final Runnable update=this::refresh;
  private final Runnable expireHistory=new Runnable(){
    public void run(){
      if(active!=LinkService.this)return;
      new Thread(()->{try{long now=System.currentTimeMillis();TalkStore.get(getApplicationContext()).prune(now);DayBook.prune(getApplicationContext(),now);}
        catch(RuntimeException ignored){Gemini.savingError=true;}},"field-history-prune").start();
      main.postDelayed(this,3600000);
    }
  };
  static void refreshUI(){
    main.post(()->{Runnable r=ui;if(r!=null)r.run();});
  }
  static boolean running(){LinkService self=active;return self!=null&&self.server!=null;}
  static boolean live(){LinkService self=active;AgentServer s=self==null?null:self.server;return s!=null&&s.live();}
  private volatile long readerAt;
  static long lastReaderContact(){LinkService self=active;return self==null?0:self.readerAt;}
  private volatile LensShot latestFrame;
  private final BroadcastReceiver screenOff=new BroadcastReceiver(){
    @Override public void onReceive(Context c,Intent i){
      cancelDestination();VoicePlan.cancelLaunch();VoiceRecording.cancel();clearDisplay();refreshUI();
    }
  };
  private boolean screenReceiver;
  static LensShot latest(){
    LinkService self=active;
    if(self==null||!self.readerUnlocked())return null;
    LensShot now=self.latestFrame;
    if(now!=null&&SystemClock.elapsedRealtime()-now.ms<180000)return now;
    return null;
  }
  static void clearDisplay(){
    LinkService self=active;if(self==null)return;
    self.latestFrame=null;
    AgentServer s=self.server;if(s!=null)s.resetProjection();
  }
  static long displayTicket(){
    LinkService self=active;AgentServer s=self==null?null:self.server;
    return s==null?0:s.displayTicket();
  }
  static String displayState(){
    LinkService self=active;AgentServer s=self==null?null:self.server;
    return s==null?"none":s.projectionStatus;
  }
  static boolean withdrawProjection(long ticket){
    LinkService self=active;AgentServer s=self==null?null:self.server;
    return s!=null&&self.readerUnlocked()&&s.withdrawProjection(ticket);
  }
  static String project(String q,String answer){
    LinkService self=active;AgentServer s=self==null?null:self.server;
    if(s==null)return "offline";
    if(busy||LensAccess.inUse()||Interpretation.active()||GlassPad.active())return "busy";
    return s.project(q,answer);
  }
  static void clearReader(){
    LinkService self=active;AgentServer s=self==null?null:self.server;
    if(self!=null)self.latestFrame=null;
    if(s!=null)s.clearReading();
    lastQuestion=lastResult="";
    previewReset=SystemClock.elapsedRealtimeNanos();
    refreshUI();
  }
  static AgentServer.Reply check(ModelStream.Sink sink){
    LinkService self=active;AgentServer s=self==null?null:self.server;
    return s==null?AgentServer.Reply.failure("請先啟動眼鏡連線。"):s.check(sink);
  }
  static String send(String body){
    LinkService self=active;AgentServer s=self==null?null:self.server;
    return s==null?"offline":s.showAnswer(body);
  }
  static String sendNotice(String source,String text){
    LinkService self=active;AgentServer s=self==null?null:self.server;
    return s==null||busy||!LensAccess.unlocked(self)?"offline":s.sendNotice(source,text);
  }
  static String requestGlassesMic(){
    LinkService self=active;AgentServer s=self==null?null:self.server;
    return s==null?"offline":busy?"wait":s.listenOnGlasses();
  }
  static synchronized String token(Context c){
    SharedPreferences p=c.getSharedPreferences("agent",MODE_PRIVATE);
    String t=p.getString("bearer","");
    if(t.isEmpty()){
      byte[] b=new byte[32];new SecureRandom().nextBytes(b);
      t=Base64.encodeToString(b,Base64.NO_WRAP|Base64.NO_PADDING|Base64.URL_SAFE);
      if(!p.edit().putString("bearer",t).commit())throw new IllegalStateException("storage");
    }
    return t;
  }
  static void copy(Context c){
    ClipData data=ClipData.newPlainText("隨行 · 手機內部連線",AgentServer.BASE+" "+token(c));
    PersistableBundle b=new PersistableBundle();b.putBoolean("android.content.extra.IS_SENSITIVE",true);
    data.getDescription().setExtras(b);
    c.getSystemService(ClipboardManager.class).setPrimaryClip(data);
  }
  static WorkshopApps readWorkshop(SharedPreferences prefs){
    return new WorkshopApps(prefs.getString("workshop.field",""),prefs.getString("workshop.caption",""),
      prefs.getString("workshop.turn",""),prefs.getString("workshop.talk",""),
      prefs.getString("workshop.translate",""),prefs.getString("workshop.record",""));
  }
  static void start(Context c){
    try{c.startForegroundService(new Intent(c,LinkService.class));}
    catch(RuntimeException e){issue="請開啟隨行後再按一次連線。";refreshUI();}
  }
  static void pause(Context c){
    Assistant.prefs(c).edit().putBoolean("enabled",false).apply();c.stopService(new Intent(c,LinkService.class));
  }
  static String status(){
    if(!running())return issue.isEmpty()?"尚未啟動":"連線中斷";
    if(busy)return "處理語音中";
    if(live())return "眼鏡通道已接上";
    if(handshakeAt>0)return "已接到 Spare，等眼鏡連線";
    return "等候 Spare 連線";
  }
  static void filmChanged(){
    main.post(()->{LinkService service=active;if(service!=null)service.refresh();});
  }
  public void movieText(String text,boolean question,boolean append){
    if(LensFilm.active())LensFilm.spoken(this,text,question,append);
  }
  public void lensWritten(String page){
    if(LensFilm.active())LensFilm.sent(this,page);
    if(!readerUnlocked()){latestFrame=null;return;}
    try{
      LensShot frame=LensShot.read(SystemClock.elapsedRealtime(),page);
      if(frame==null){if(latestFrame!=null){latestFrame=null;refreshUI();}return;}
      boolean changed=!frame.same(latestFrame);
      latestFrame=readerUnlocked()?frame:null;
      if(changed)refreshUI();
    }catch(org.json.JSONException ignored){}
  }
  private Notification notification(){
    PendingIntent open=PendingIntent.getActivity(this,ID,new Intent(this,MainActivity.class)
      .setAction("glasses").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    PendingIntent stop=PendingIntent.getService(this,ID,new Intent(this,LinkService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE);
    if(LensFilm.active()){
      PendingIntent end=PendingIntent.getService(this,ID+1,new Intent(this,LinkService.class).setAction(LensFilm.STOP_ACTION),PendingIntent.FLAG_IMMUTABLE);
      PendingIntent clip=PendingIntent.getActivity(this,ID+1,new Intent(this,FilmActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
      return new Notification.Builder(this,CHANNEL).setOngoing(true).setSmallIcon(R.drawable.glasses)
        .setContentTitle("隨行  ·  "+LensFilm.mode().label+"錄影中")
        .setContentText(LensFilm.mode().album()?"無聲，鎖定停止並儲存到相簿。":"只重播隨行顯示內容，沒有聲音。鎖定時停止。")
        .setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(true).setContentIntent(clip)
        .addAction(new Notification.Action.Builder(null,"停止並儲存",end).build()).build();
    }
    return new Notification.Builder(this,CHANNEL).setOngoing(true).setSmallIcon(R.drawable.glasses)
      .setContentTitle("隨行  ·  RayNeo iO").setContentText(status())
      .setVisibility(Notification.VISIBILITY_PUBLIC).setOnlyAlertOnce(true).setContentIntent(open)
      .addAction(new Notification.Action.Builder(null,"暫停",stop).build()).build();
  }
  private void refresh(){
    if(active!=this)return;
    try{getSystemService(NotificationManager.class).notify(ID,notification());}catch(RuntimeException ignored){}
    refreshUI();
  }
  @Override public int onStartCommand(Intent i,int flags,int id){
    if(i!=null&&LensFilm.STOP_ACTION.equals(i.getAction())){
      LensFilm.stop();if(server==null)stopSelf();return server==null?START_NOT_STICKY:START_STICKY;
    }
    if(i!=null&&STOP.equals(i.getAction())){pause(this);stopSelf();return START_NOT_STICKY;}
    if(!Actions.permission(this)){issue="請允許附近裝置權限。";stopSelf();return START_NOT_STICKY;}
    if(server!=null){refresh();return START_STICKY;}
    try{
      getSystemService(NotificationManager.class).createNotificationChannel(
        new NotificationChannel(CHANNEL,"眼鏡連線",NotificationManager.IMPORTANCE_LOW));
      issue="";handshakeAt=0;event="";active=this;
      if(Build.VERSION.SDK_INT>=29)startForeground(ID,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
      else startForeground(ID,notification());
      registerReceiver(screenOff,new IntentFilter(Intent.ACTION_SCREEN_OFF));screenReceiver=true;
      Assistant.prepare(this);main.post(expireHistory);
      workshop=readWorkshop(Assistant.prefs(this));
      server=new AgentServer(token(this),this,workshop);server.start();
      Assistant.prefs(this).edit().putBoolean("enabled",true).apply();
      refresh();return START_STICKY;
    }catch(Exception e){
      issue="手機內部通道無法啟動，請稍後重試。";
      stopSelf();return START_NOT_STICKY;
    }
  }
  @Override public void onDestroy(){
    if(active==this){active=null;busy=false;handshakeAt=0;}
    cancelDestination();VoicePlan.cancelLaunch();VoiceRecording.cancel();WakeService.end();
    latestFrame=null;
    if(screenReceiver){unregisterReceiver(screenOff);screenReceiver=false;}
    main.removeCallbacks(update);main.removeCallbacks(expireHistory);main.removeCallbacks(dropPhrase);
    AgentServer s=server;server=null;if(s!=null)s.close();
    Assistant a=current;if(a!=null)a.cancel();
    LensFilm.stop();Interpretation.tick(false);PocketTranslator.clear();GlassPad.stop();WalkService.end();MapLens.stop();
    stopForeground(STOP_FOREGROUND_REMOVE);refreshUI();super.onDestroy();
  }
  @Override public IBinder onBind(Intent i){return null;}
  @Override protected void dump(FileDescriptor fd,PrintWriter out,String[] args){
    // Standard service diagnostics: model ID, booleans and counters only. Never emit device
    // identifiers, user speech, replies, destinations, API keys or local credentials.
    out.println("Field projection state="+displayState()+" preview="+(latest()!=null));
    out.println("Field replay active="+LensFilm.active()+" rendering="+LensFilm.busy+" updates="+LensFilm.size());
    out.println("Field interpreter active="+Interpretation.active()+" language="+Interpretation.language()+" translated="+Interpretation.successes+
      " skipped="+Interpretation.missed+" issue="+Interpretation.lastIssue+" model="+PocketTranslator.health+" costMs="+PocketTranslator.lastCost+
      " prepared="+Interpretation.prepared()+" direct="+Interpretation.directStarts);
    out.println("Field subtitles enabled="+Interpretation.captions()+" linked="+Interpretation.linked()+
      " packets="+Interpretation.subtitlePackets+" invalid="+Interpretation.subtitleRejects);
    out.println("Field link running="+running()+" live="+live()+" handshake="+(handshakeAt>0)+
      " keySet="+Vault.present(this)+" associated="+Actions.associated(this)+" model="+modelId());
    out.println("Field usage turns="+turns+" modelOK="+modelReplies+" android="+androidRequests+
      " failed="+refused+" deliveredToSpare="+sentEvents+" busy="+busy);
    out.println("Field keyword active="+WakeService.active()+" input="+WakeService.listening()+
      " triggers="+WakeService.triggers+" requested="+WakeService.queued+" voiceOptIn="+VoiceRecording.enabled(this));
    out.println("Field path result="+resultCode+" model="+requestModel+" durationMs="+elapsed+" output="+delivery+
      " written="+written+" dropped="+dropped+" rejected="+denied+" fault="+lastFault+" check="+lastCheck);
    out.println("Field lens captions="+captions()+" captionsSent="+captionsShown+" followUps="+followUps+" display=scroll"+" queued="+queued+" busyResponses="+overlap+
        " dictionary="+Taiwan.ready());
    out.println("Field maps listener=false navigating="+MapLens.navigating()+" frames="+MapLens.liveReads+" demos="+MapLens.demoCount+
      " reads="+MapLens.polls+" demoFrames="+MapLens.demoReads+" appOpen="+MapLens.activeDisplay()+" step="+(MapLens.step()!=null));
    out.println("Field gemini enabled="+LensAccess.connected()+" phase="+LensAccess.phase+" result="+LensAccess.last+" test="+LensAccess.test+
      " opens="+LensAccess.launched+" submitted="+LensAccess.submitted+" returned="+LensAccess.answered+" continued="+LensAccess.continued+
      " saved="+Gemini.saved+" rollovers="+Gemini.handoffs+" storageError="+Gemini.savingError);
    out.println("Field native firstTextMs="+LensAccess.textMs+" totalMs="+LensAccess.completeMs+" earlyChunks="+LensAccess.liveSent+
      " probeTextMs="+Gemini.probeTextMs+" probeFinishMs="+Gemini.probeFinishMs);
    out.println("Field probe checked="+Gemini.probeTurns+" named="+Gemini.probeNamed+" restored="+Gemini.probeRestored);
    out.println("Field daily status="+LensAccess.daily+" named="+LensAccess.named+" restored="+LensAccess.restored);
    out.println("Field restore "+LensAccess.surface);
    AgentServer reader=server;
    out.println("Field timing "+(reader==null?"available=false":reader.timingReport()));
    out.println("Field reader asks="+readerAsks+" pages="+readerPages+" results="+readerResults+" route="+(reader==null?"off":reader.readerRoute)+" view="+(reader==null?"off":reader.readerView)+" ready="+(reader==null?0:reader.readyCount)+" parts="+(reader==null?0:reader.partCount)+" joined="+(reader==null?0:reader.joinedCount));
    WalkService walk=WalkService.active;
    out.println("Field walk keySet="+Vault.routesPresent(this)+" precise="+WalkService.precise(this)+" state="+WalkService.phase()+
      " status="+WalkService.result+" apiCalls="+WalkService.calls+" gps="+(walk!=null&&walk.tracking));
    out.println("Field phrases pending="+phrases.pending()+" held="+phrases.holds+" joined="+phrases.commits+
      " expired="+phrases.expired+" cancelled="+phrases.cancelled+" pauseSec="+pauseSeconds());
    out.println("Field fixes sources="+WalkService.sources+" fused="+WalkService.fused+
      " received="+WalkService.measurements+" discarded="+WalkService.discarded+" meters="+WalkService.errorMeters);
    WorkshopApps w=workshop!=null?workshop:readWorkshop(Assistant.prefs(this));
    out.println("Field workshop fieldSet="+(!w.field.isEmpty())+" translateSet="+(!w.translate.isEmpty())+
      " recordSet="+(!w.record.isEmpty())+" captionSet="+(!w.caption.isEmpty()));
  }
  public String routeProgress(){
    WalkService w=WalkService.active;
    if(w==null||!readerUnlocked())return "";
    if(w.state==WalkService.Phase.LOCATING)return w.status;
    return w.state==WalkService.Phase.PLANNING?"Google Maps 正在規劃步行路線":"";
  }
  public String modelId(){return Assistant.nativeMode(this)?"Gemini-Pixel":selectedModel().id;}
  public Model selectedModel(){return Assistant.selected(this);}
  public boolean captions(){return Assistant.prefs(this).getBoolean("captions",true);}
  public int pauseSeconds(){return Assistant.pauseSeconds(this);}
  public boolean interpreting(){return Interpretation.nativeActive();}
  private WorkshopApps workshop;
  public String lensApp(){return workshop==null?"":workshop.turn;}
  public boolean readerUnlocked(){return active==this&&LensAccess.unlocked(this);}
  public Talk.Pair lastGlassesReply(){
    if(!readerUnlocked()||!Assistant.nativeMode(this))return null;
    try{
      return TalkStore.get(this).lastGlasses(System.currentTimeMillis());
    }catch(Exception ignored){return null;}
  }
  public org.json.JSONObject navigation()throws org.json.JSONException{
    org.json.JSONObject item=MapLens.read();
    if(!"0".equals(item.optString("dir","0")))return item;
    WalkService w=WalkService.active;
    if(w==null)return item;
    boolean guiding=w.state==WalkService.Phase.GUIDING;
    if(!guiding&&!readerUnlocked())return NavStep.idle();
    int meters=w.state==WalkService.Phase.READY?w.startAccuracy:WalkService.errorMeters;
    NavStep step=WalkFix.turnStatus(w.state.name(),w.waitSeconds,meters,w.approximate(),w.positionHint);
    return step==null?item:step.fields(false,5);
  }
  public String caption(boolean close,String text)throws Exception{return Interpretation.caption(this,close,text);}
  public String captionReady(String tag,boolean unlocked){return Interpretation.ready(tag,unlocked);}
  public void expirePad(boolean unlocked){
    if(!unlocked){cancelDestination();VoiceRecording.cancel();}else destinations.expire(SystemClock.elapsedRealtime());
    LensShot frame=latestFrame;
    if(frame!=null&&(!unlocked||SystemClock.elapsedRealtime()-frame.ms>=180000)&&latestFrame==frame){
      latestFrame=null;refreshUI();
    }
    GlassPad.expire(unlocked);Interpretation.tick(unlocked);
  }
  public void cancelDestination(){destinations.clear();phrases.clear();}
  public NativeSpeech.Result nativeSpeech(String text,String session,int order,String prior){
    long now=SystemClock.elapsedRealtime();
    destinations.expire(now);
    if(!readerUnlocked()||Interpretation.active()||Interpretation.prepared()||GlassPad.active()||
       CaptureService.active()!=null||destinations.pending()||!MainActivity.navigationMode().isEmpty()||
       WalkActivity.choosing()&&WalkActivity.emptyTarget||VoicePlan.inFlight()){
      phrases.clear();return NativeSpeech.direct(text);
    }
    NativeSpeech.Result result=phrases.accept(text,session,order,prior,now,pauseSeconds()>=9,s->Assistant.parse(this,s).kind);
    if(result.listen){
      WakeService.pause(3200);
      main.removeCallbacks(dropPhrase);main.postDelayed(dropPhrase,60050);
    }
    return result;
  }
  public void openReader(){cancelDestination();GlassPad.expire(false);Interpretation.reopen(readerUnlocked());}
  public long preparedTranslation(){return Interpretation.selection();}
  public String firstTranslation(long selection,int key,String phrase)throws Exception{
    return Interpretation.first(this,selection,key,phrase);
  }
  public String pad(String action,int key,int order,String text)throws Exception{
    if("startrec".equals(action)){
      if(!readerUnlocked())return LiveFrame.closed("請先解鎖 Pixel","解鎖後單擊即可開始錄音");
      String activeView=CaptureService.view(true);
      if(activeView!=null&&CaptureService.active()!=null)return activeView;
      if(!VoiceRecording.enabled(this))return LiveFrame.closed("請先啟用聲控錄音","在手機隨行點一次啟用即可點開即錄");
      if(!CaptureService.permission(this)||!VoiceRecording.notification(this))
        return LiveFrame.closed("請允許麥克風與通知","在手機隨行確認錄音權限");
      if(Interpretation.active()||GlassPad.active())
        return LiveFrame.closed("請先結束翻譯或筆記","結束後再點開隨行錄音");
      if(!VoiceRecording.isPending()){
        new Thread(()->VoiceRecording.open(LinkService.this,CaptureActivity.open(LinkService.this,true,true),true),"suixing-startrec").start();
      }
      for(int i=0;i<20;i++){
        SystemClock.sleep(35);
        if(CaptureService.active()!=null){
          String v=CaptureService.view(true);
          if(v!=null)return v;
        }
      }
      return LiveFrame.transcript("capture",99998,0,"●  準備錄音   00:00","Pixel 麥克風啟動中","正在載入離線聽寫模型","單擊停止存檔  ·  長按退出");
    }
    if("endrec".equals(action)){
      boolean stopped=readerUnlocked()&&(CaptureService.end(key)||(key==99998&&VoiceRecording.cancel()));
      return LiveFrame.closed(stopped?"已停止錄音並加密存檔":"請在 Pixel 確認狀態","請到隨行的筆記頁查看");
    }
    if("interpret".equals(action))return Interpretation.begin(this,key,text);
    if("begin".equals(action)&&Interpretation.active())return LiveFrame.closed("請先結束即時翻譯","單擊結束");
    if(!"begin".equals(action)&&Interpretation.accepts(key))return Interpretation.input(this,action,key,order,text);
    return GlassPad.accept(this,action,key,order,text);
  }
  public String panel(String preferred)throws Exception{
    boolean unlocked=readerUnlocked();
    boolean progress="progress".equals(preferred);
    if(!"n".equals(preferred)&&!progress){
      String packet=CaptureService.view(unlocked);
      if(packet==null&&"c".equals(preferred)&&unlocked&&VoiceRecording.isPending()){
        return LiveFrame.transcript("capture",99998,0,"●  準備錄音   00:00","Pixel 麥克風啟動中","正在載入離線聽寫模型","單擊停止存檔  ·  長按退出");
      }
      if(packet!=null||"c".equals(preferred))return packet;
    }
    WalkService walking=WalkService.active;
    WalkService.Phase phase=walking==null?WalkService.Phase.IDLE:walking.state;
    if(MapLens.demoActive()||(MapLens.navigating()&&(phase==WalkService.Phase.GUIDING||phase==WalkService.Phase.ARRIVED))){
      String route=LiveFrame.route(MapLens.read(progress));
      if(route!=null)return route;
      if(walking!=null&&phase==WalkService.Phase.GUIDING){
        String summary=walking.plan!=null?Taiwan.spoken(walking.destination)+" · "+walking.plan.summary():"";
        String title=summary.isEmpty()?"暫停顯示方向":summary;
        String detail=walking.positionHint.isEmpty()?"正在確認起步位置":walking.positionHint;
        String hint=walking.positionHint.startsWith("定位誤差")?"位置穩定後自動顯示箭頭":"請先確認現場路況";
        return LiveFrame.position(title,detail,hint);
      }
      return LiveFrame.waiting("等待有效轉向","請先看手機地圖");
    }
    if(!unlocked)return null;
    switch(phase){
      case LOCATING:
        String destTitle=walking.destination.isEmpty()?"正在定位":"前往 "+Taiwan.spoken(walking.destination);
        return LiveFrame.position(destTitle,walking.positionHint,"正在定位 · 已等 "+walking.waitSeconds+" 秒");
      case PLANNING:
        return LiveFrame.position("前往 "+Taiwan.spoken(walking.destination),"規劃步行路線",walking.positionHint);
      case READY:
        WalkService s=WalkService.active;
        WalkRoute route=s==null?null:s.plan;
        if(route==null)return null;
        return LiveFrame.preview(s.destination,route,s.startAccuracy);
      case GUIDING:
        return LiveFrame.position("前往 "+Taiwan.spoken(walking.destination),"正在確認起步方向","位置穩定後自動顯示箭頭");
      case ARRIVED:return LiveFrame.closed("已抵達","請確認所在位置");
      case FAILED:return LiveFrame.closed("步行規劃未完成","請在 Pixel 查看原因");
      default:break;
    }
    if(WalkActivity.choosing())return WalkActivity.emptyTarget?
      LiveFrame.planning("隨行導航","雙擊，直接說地點"):LiveFrame.waiting("確認目的地","也可雙擊說「導航到…」");
    if(!MainActivity.navigationMode().isEmpty()&&preferred.isEmpty()&&!Interpretation.prepared())
      return LiveFrame.planning("隨行導航","雙擊，直接說地點");
    if(preferred.isEmpty()&&Interpretation.prepared()){
      String label=InterpretText.name(Interpretation.choice());
      return LiveFrame.closed(label+" → 繁中","雙擊後，直接說"+label);
    }
    return null;
  }
  public void state(String action){
    if(active!=this)return;
    if("handshake".equals(action)||"live".equals(action))handshakeAt=System.currentTimeMillis();
    if("offline".equals(action)||"peer_closed".equals(action))phrases.clear();
    if("listen_error".equals(action)){issue="連線中斷，請再啟動。";stopSelf();}
    if("event_sent".equals(action))sentEvents++;
    if("reader_page".equals(action)){
      readerPages++;long previous=readerAt;readerAt=System.currentTimeMillis();
      if(previous/60000!=readerAt/60000)refreshUI();
      return;
    }
    if("reader_ask".equals(action)){readerAsks++;readerAt=System.currentTimeMillis();}
    if("reader_answer".equals(action)){readerResults++;delivery="reader";}
    if("caption".equals(action)||"caption_next".equals(action))captionsShown++;
    if("caption_next".equals(action))followUps++;
    if("waiting".equals(action))queued++;
    if("overlap".equals(action))overlap++;
    if("answered".equals(action)){written++;delivery="written";}
    if("peer_closed".equals(action)){dropped++;lastFault=delivery="peer_closed";}
    if(action.startsWith("reject_")){denied++;lastFault=action;}
    event=action;changedAt=System.currentTimeMillis();
    main.removeCallbacks(update);main.post(update);
  }
  public AgentServer.Reply turn(String utterance,ModelStream.Sink sink,boolean check){
    return dispatch("spare",utterance,sink,check);
  }
  public AgentServer.Reply readerTurn(String app,String utterance,ModelStream.Sink sink){
    phrases.clear();return dispatch(app,utterance,sink,false);
  }
  private AgentServer.Reply dispatch(String source,String utterance,ModelStream.Sink sink,boolean check){
    Assistant a=new Assistant();current=a;
    if(active!=this)return AgentServer.Reply.failure("語音已暫停。");
    if(check){
      if(Assistant.nativeMode(this)){current=null;return AgentServer.Reply.failure("請在手機測試 Gemini。");}
      try{
        AgentServer.Reply r=a.run(this,Assistant.parse(this,AgentServer.CHECK_TEXT),true,sink,false);
        lastCheck=a.outcome;return r;
      }finally{current=null;}
    }
    long started=SystemClock.elapsedRealtime();
    boolean lensHud=!"spare".equals(source);
    resultCode="running";delivery=sink==null?"page":"pending";requestModel="none";
    WakeService.pause(3200);
    busy=true;turns++;lastQuestion=Taiwan.spoken(utterance);lastResult="";
    lensTurn=SystemClock.elapsedRealtimeNanos();state("received");
    try{
      Command parsed=Assistant.parse(this,utterance);
      if("spare".equals(source)&&(Interpretation.nativeActive()||parsed.kind==Command.Kind.INTERPRET)){
        cancelDestination();
        MainActivity.clearVoiceEntry();
        // Do not copy translated speech to the chat preview or its history.
        lastQuestion="";lastResult="";resultCode="interpret";
        return Interpretation.nativeTurn(this,parsed,utterance);
      }
      String visibleMode=WalkActivity.choosing()&&WalkActivity.emptyTarget?"walking":MainActivity.navigationMode();
      Command intent=destinations.resolve(source,utterance,parsed,visibleMode,Vault.routesPresent(this),
        WalkService.active!=null||VoicePlan.inFlight(),readerUnlocked(),SystemClock.elapsedRealtime(),
        Assistant.directNav(this));
      if(!visibleMode.isEmpty()||intent.kind==Command.Kind.NAV_PROMPT||intent.kind==Command.Kind.NAV_CANCEL||intent.kind==Command.Kind.WALK_PLAN)
        MainActivity.clearVoiceEntry();
      if(intent.kind==Command.Kind.ASK||intent.kind==Command.Kind.TRANSLATE)requestModel=modelId();
      AgentServer.Reply result=a.run(this,intent,true,sink,lensHud);
      resultCode=a.outcome;
      if(result.icon.equals("alert")){refused++;lastFault=resultCode;}
      else if(intent.kind==Command.Kind.ROUTE||intent.kind==Command.Kind.WALK_PLAN||intent.kind==Command.Kind.WALK_HOME||intent.kind==Command.Kind.OPEN||intent.kind==Command.Kind.RECORD||intent.kind==Command.Kind.LIVE_NOTE)androidRequests++;
      else if(!intent.value.isEmpty()&&(intent.kind==Command.Kind.ASK||intent.kind==Command.Kind.TRANSLATE))modelReplies++;
      if(active==this){
        lastResult=result.text;answeredAt=System.currentTimeMillis();
        long at=answeredAt;main.postDelayed(()->{
          if(heartbeat(at)){lastQuestion="";lastResult="";refreshUI();}
        },180000);
      }
      return result;
    }finally{elapsed=SystemClock.elapsedRealtime()-started;if(active==this){busy=false;current=null;state("finished");}}
  }
  private static boolean heartbeat(long at){return at==answeredAt&&!busy;}
}
