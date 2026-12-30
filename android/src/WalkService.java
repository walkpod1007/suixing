package com.dog3c.field;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.*;
import android.os.*;
import java.util.concurrent.*;

/** Foreground only, started by a visible confirmation screen or explicit unlocked voice route. Never restart a trip on boot. */
public final class WalkService extends Service implements LocationListener {
  static final String DEST="destination",AUTO_GUIDE="auto-guide";
  private static final String STOP="com.dog3c.field.END_WALK",CHANNEL="field.walk";
  private static final int ID=90;
  enum Phase { IDLE, LOCATING, PLANNING, READY, GUIDING, ARRIVED, FAILED }
  static volatile WalkService active;
  static volatile int calls;
  static volatile String result="idle",lastMessage="";
  static volatile Runnable ui;
  static final Handler main=new Handler(Looper.getMainLooper());
  private final ExecutorService worker=Executors.newSingleThreadExecutor();
  private final Handler timer=new Handler(Looper.getMainLooper());
  private LocationManager gps;
  private GoogleRoutes request;
  private VoicePlan voice;
  private WalkFix fixes;
  private long started,lastUseful;
  private boolean autoGuide;
  volatile int startAccuracy,waitSeconds;
  volatile String positionHint="";
  static volatile int measurements,discarded,errorMeters,sources;
  static volatile boolean fused;
  private int reroutes;
  volatile Phase state=Phase.IDLE;
  volatile boolean tracking;
  String destination="";
  volatile String status="";
  WalkRoute plan;
  WalkRoute.Tracker tracker;
  static Phase phase(){WalkService s=active;return s==null?Phase.IDLE:s.state;}
  static boolean precise(Context c){return c.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
  static void begin(Context c,String dest,long id){
    begin(c,dest,id,false);
  }
  static void begin(Context c,String dest,long id,boolean auto){
    if(dest.isEmpty()||dest.length()>180||!precise(c))throw new IllegalStateException();
    if(active!=null&&!auto)throw new IllegalStateException();
    c.startForegroundService(new Intent(c,WalkService.class).putExtra(DEST,dest).putExtra(VoicePlan.EXTRA,id).putExtra(AUTO_GUIDE,auto));
  }
  static void end(){
    WalkService s=active;
    if(s!=null)main.post(()->{if(active==s)s.finishWalk("已停止步行導航。","ended");});
  }
  static boolean confirm(){
    WalkService s=active;
    if(s==null)return false;
    if(s.state==Phase.GUIDING||s.state==Phase.LOCATING||s.state==Phase.PLANNING)return true;
    if(s.state!=Phase.READY||s.plan==null)return false;
    main.post(()->{if(active==s&&s.state==Phase.READY)s.guide();});
    return true;
  }
  void refresh(){
    Runnable r=ui;if(r!=null)r.run();
    LinkService.refreshUI();
  }
  private Notification foreground(){
    Intent view=WalkActivity.open(this,"").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
    PendingIntent open=PendingIntent.getActivity(this,ID,view,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    PendingIntent stop=PendingIntent.getService(this,ID,new Intent(this,WalkService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE);
    String line=state==Phase.ARRIVED?"已停止定位":state==Phase.GUIDING?"正在使用精確位置":state==Phase.READY?"請確認步行路線":"正在準備路線";
    return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.glasses).setContentTitle("隨行  ·  步行導航")
      .setContentText(line).setOnlyAlertOnce(true).setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE)
      .setContentIntent(open).addAction(new Notification.Action.Builder(null,"停止",stop).build()).build();
  }
  private void updateForeground(){
    try{getSystemService(NotificationManager.class).notify(ID,foreground());}catch(RuntimeException ignored){}
  }
  @Override public int onStartCommand(Intent intent,int flags,int startId){
    if(intent==null||STOP.equals(intent.getAction())){finishWalk("已停止步行導航。","ended");return START_NOT_STICKY;}
    String name=intent.getStringExtra(DEST);
    long id=intent.getLongExtra(VoicePlan.EXTRA,0);
    boolean auto=intent.getBooleanExtra(AUTO_GUIDE,false);
    if(active!=null&&active!=this)return START_NOT_STICKY;
    if(active==this){
      if(!auto||id==0)return START_NOT_STICKY;
      cleanup();
    }
    if(id!=0){
      voice=VoicePlan.take(id,name);
      if(voice==null||!LensAccess.unlocked(this)){
        if(voice!=null)voice.failed("已取消定位。請解鎖再試。");
        if(active==null)stopSelf();return START_NOT_STICKY;
      }
    }
    if(name==null||name.isEmpty()||name.length()>180||!precise(this)||!Vault.routesPresent(this)){
      if(voice!=null)voice.failed("未啟動定位，請確認精確位置權限與路線設定。");
      if(active==null)stopSelf();return START_NOT_STICKY;
    }
    autoGuide=auto||(voice!=null&&voice.autoGuide);
    lastMessage="";destination=name;active=this;started=SystemClock.elapsedRealtime();reroutes=0;
    getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,"步行定位",NotificationManager.IMPORTANCE_LOW));
    try{
      if(Build.VERSION.SDK_INT>=29)startForeground(ID,foreground(),ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
      else startForeground(ID,foreground());
    }catch(RuntimeException e){finishWalk("無法啟動定位，請在手機打開隨行後重試。","foreground");return START_NOT_STICKY;}
    gps=getSystemService(LocationManager.class);
    MapLens.finish();startFix();
    if(voice!=null)voice.onLocatingStarted();
    return START_NOT_STICKY;
  }
  private void startFix(){
    state=Phase.LOCATING;result="locating";startAccuracy=0;waitSeconds=0;
    fixes=new WalkFix(SystemClock.elapsedRealtime());
    status=positionHint="正在等候手機定位";
    MapLens.live(null,0);refresh();
    if(!listen()){finishWalk("請打開手機定位並允許精確位置。","no_location");return;}
    timer.postDelayed(locating,1000);
  }
  private final Runnable locating=new Runnable(){
    public void run(){
      if(active!=WalkService.this||state!=Phase.LOCATING)return;
      if(!precise(WalkService.this)){finishWalk("精確位置權限已關閉。","permission");return;}
      long now=SystemClock.elapsedRealtime(),seconds=(now-fixes.start)/1000;
      WalkFix.Sample option=fixes.approximate(now);
      if(option!=null){compute(option);return;}
      positionHint=fixes.hint(now,true);errorMeters=fixes.accuracy(now);
      if(seconds>=45){
        String cause=errorMeters>0?"定位尚未穩定，誤差約 "+errorMeters+" 公尺":fixes.samples==0?"手機尚未回傳位置":"沒有新的可用位置";
        finishWalk(cause+"。已等 45 秒，請移到開闊處再定位。","no_fix");return;
      }
      waitSeconds=(int)seconds;status=positionHint+"　·　已等 "+seconds+" 秒";
      refresh();timer.postDelayed(this,1000);
    }
  };
  private boolean listen(){
    sources=measurements=discarded=errorMeters=0;fused=false;
    if(!precise(this)||gps==null)return false;
    if(Build.VERSION.SDK_INT>=31)subscribe(LocationManager.FUSED_PROVIDER);
    subscribe(LocationManager.GPS_PROVIDER);subscribe(LocationManager.NETWORK_PROVIDER);
    return tracking;
  }
  private void subscribe(String provider){
    try{
      if(!gps.isProviderEnabled(provider))return;
      if(Build.VERSION.SDK_INT>=31){
        LocationRequest request=new LocationRequest.Builder(1200L)
          .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).setMinUpdateIntervalMillis(700L)
          .setMaxUpdateDelayMillis(0).build();
        gps.requestLocationUpdates(provider,request,getMainExecutor(),this);
        if(provider.equals(LocationManager.FUSED_PROVIDER))fused=true;
      }else gps.requestLocationUpdates(provider,1200L,0,this,Looper.getMainLooper());
      tracking=true;sources++;
    }catch(RuntimeException unavailable){
      // Some vendor providers do not support the newer request overload.
      if(Build.VERSION.SDK_INT>=31&&!provider.equals(LocationManager.FUSED_PROVIDER))try{
        if(gps.isProviderEnabled(provider)){
          gps.requestLocationUpdates(provider,1200L,0,this,Looper.getMainLooper());
          tracking=true;sources++;
        }
      }catch(RuntimeException ignored){}
    }
  }
  private void unlisten(){
    if(tracking&&gps!=null)try{gps.removeUpdates(this);}catch(RuntimeException ignored){}
    tracking=false;
  }
  void reroute(){
    if(active!=this||state!=Phase.GUIDING)return;
    if(reroutes>=3){status="本趟已重算三次，請結束後重新確認目的地。";refresh();return;}
    reroutes++;timer.removeCallbacksAndMessages(null);unlisten();
    tracker=null;plan=null;startFix();
  }
  boolean approximate(){return startAccuracy>WalkFix.GUIDE_METERS;}
  private void compute(WalkFix.Sample sample){
    WalkRoute.Point from=sample.point;startAccuracy=errorMeters=sample.meters();
    positionHint=(approximate()?"概略起點，誤差約 ":"起點誤差約 ")+startAccuracy+" 公尺";
    fixes.clear();
    state=Phase.PLANNING;result="planning";status=positionHint+"。Google Maps 正在規劃步行路線…";
    unlisten();timer.removeCallbacksAndMessages(null);
    request=new GoogleRoutes();GoogleRoutes job=request;
    String target=destination;calls++;refresh();
    worker.execute(()->{
      try{
        WalkRoute route=job.plan(getApplicationContext(),from,target);
        main.post(()->{
          if(active!=this||state!=Phase.PLANNING||request!=job)return;
          request=null;plan=route;
          if(autoGuide){
            if(voice!=null){voice.started(route,startAccuracy);voice=null;}
            guide();
            return;
          }
          state=Phase.READY;result="ready";status=positionHint+"。"+(approximate()?"請確認起點，定位穩定後才會顯示方向。":"請確認目的地和起步方向。");
          if(voice!=null){voice.ready(route,startAccuracy);voice=null;}
          updateForeground();refresh();
          timer.postDelayed(()->{if(active==this&&state==Phase.READY)finishWalk("預覽已結束，沒有繼續定位。","preview_expired");},120000);
        });
      }catch(GoogleRoutes.Problem e){
        main.post(()->{if(active==this&&request==job)finishWalk(e.getMessage(),e.code);});
      }
    });
  }
  private void guide(){
    timer.removeCallbacksAndMessages(null);state=Phase.GUIDING;result="guiding";
    lastUseful=SystemClock.elapsedRealtime();fixes=new WalkFix(lastUseful);
    tracker=new WalkRoute.Tracker(plan);
    status=positionHint=approximate()?"定位誤差約 "+startAccuracy+" 公尺":"正在確認起步位置。";
    MapLens.live(null,0);
    if(!listen()){finishWalk("無法取得位置，請檢查定位權限。","no_location");return;}
    updateForeground();refresh();timer.postDelayed(stale,2000);
  }
  private final Runnable stale=new Runnable(){
    public void run(){
      if(active!=WalkService.this||state!=Phase.GUIDING)return;
      if(!precise(WalkService.this)){finishWalk("已停止，精確位置權限已關閉。","permission");return;}
      long now=SystemClock.elapsedRealtime();
      if(now-started>14400000L){finishWalk("步行導航已達四小時，請重新確認。","expired");return;}
      if(tracker.expired(now)&&now-lastUseful>=WalkFix.FRESH_MS){
        if(fixes.accuracy(now)==0){
          errorMeters=0;positionHint="等待新的位置，暫停顯示方向";status=positionHint;
          fixes.lost();tracker.uncertain(status);
        }
        MapLens.live(null,0);
        refresh();
        if(now-lastUseful>180000L){finishWalk("定位中斷超過三分鐘，已停止。","no_fix");return;}
      }
      timer.postDelayed(this,2000);
    }
  };
  @Override public void onLocationChanged(Location fix){
    if(active!=this||!tracking||fix==null||!fix.hasAccuracy()||!precise(this))return;
    long when=fix.getElapsedRealtimeNanos()/1000000L,now=SystemClock.elapsedRealtime(),age=now-when;
    WalkRoute.Point point;
    try{point=new WalkRoute.Point(fix.getLatitude(),fix.getLongitude());}catch(IllegalArgumentException bad){return;}
    WalkFix.Sample sample=new WalkFix.Sample(point,fix.getAccuracy(),when,fix.getProvider());
    measurements++;
    if(!sample.valid(now)){discarded++;fixes.observe(sample,now);return;}
    if(state==Phase.LOCATING){
      WalkFix.Sample origin=fixes.plan(sample,now);
      if(origin!=null){compute(origin);return;}
      errorMeters=fixes.accuracy(now);positionHint=fixes.hint(now,true);
      return;
    }
    if(state!=Phase.GUIDING||tracker==null||when<=tracker.lastFix)return;
    if(fix.hasSpeed()&&fix.getSpeed()>5f){
      fixes.lost();tracker.lastFix=when;tracker.uncertain("移動速度過快，請勿在駕駛時使用。");
      status=positionHint=tracker.status;MapLens.live(null,0);refresh();return;
    }
    if(fixes.ignoreWeaker(sample,now)){discarded++;return;}
    fixes.observe(sample,now);errorMeters=sample.meters();
    tracker.fix(point,sample.radius,when);
    if(!tracker.poor){lastUseful=when;fixes.trusted(sample);}
    else fixes.lost();
    if(sample.coarse()){
      positionHint="定位誤差約 "+errorMeters+" 公尺";
      status=positionHint+"，暫停顯示方向。定位改善後自動恢復。";
    }else{
      positionHint=tracker.poor||tracker.view==null?tracker.status:tracker.view.move==NavStep.Move.NONE?"請確認手機地圖":"正在確認下一個轉向";
      status=tracker.status+"　·　誤差約 "+errorMeters+" 公尺";
    }
    if(tracker.arrived){
      unlisten();state=Phase.ARRIVED;result="arrived";updateForeground();MapLens.live(tracker.view,12000);
      timer.removeCallbacksAndMessages(null);
      timer.postDelayed(()->{if(active==this)finishWalk("已抵達附近，請確認所在位置。","arrived");},12000);
    }else{
      int fresh=(int)Math.max(0,WalkFix.FRESH_MS-age);
      MapLens.live(tracker.view,fresh);
    }
    refresh();
  }
  @Override public void onProviderDisabled(String provider){
    if(active==this&&tracking&&(Build.VERSION.SDK_INT<28||!gps.isLocationEnabled())){
      status=positionHint="請檢查手機定位。";MapLens.live(null,0);refresh();
    }
  }
  @Override public void onProviderEnabled(String provider){}
  @Override public void onStatusChanged(String provider,int status,Bundle extras){}
  private void cleanup(){
    if(voice!=null){voice.failed("步行規劃已結束。");voice=null;}
    timer.removeCallbacksAndMessages(null);unlisten();
    GoogleRoutes job=request;request=null;if(job!=null)job.cancel();
    if(active==this){active=null;MapLens.finish();}
    if(fixes!=null)fixes.clear();
    plan=null;tracker=null;destination="";state=Phase.IDLE;
  }
  private void finishWalk(String message,String code){
    if(voice!=null){voice.failed(message);voice=null;}
    result=code;lastMessage=message;cleanup();
    stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();refresh();
  }
  @Override public void onDestroy(){
    cleanup();worker.shutdownNow();super.onDestroy();refresh();
  }
  @Override public IBinder onBind(Intent intent){return null;}
}
