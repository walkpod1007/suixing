package com.dog3c.field;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import java.util.concurrent.*;

/** Foreground only, started by a visible confirmation screen. Never restart a trip on boot. */
public final class WalkService extends Service implements LocationListener {
  static final String DEST="destination";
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
  private WalkRoute.Point origin;
  private long originTime,started,lastUseful;
  private int reroutes;
  volatile Phase state=Phase.IDLE;
  volatile boolean tracking;
  String destination="",status="";
  WalkRoute plan;
  WalkRoute.Tracker tracker;
  static Phase phase(){WalkService s=active;return s==null?Phase.IDLE:s.state;}
  static boolean precise(Context c){return c.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
  static void begin(Context c,String dest,long id){
    if(active!=null||dest.isEmpty()||dest.length()>180||!precise(c))throw new IllegalStateException();
    c.startForegroundService(new Intent(c,WalkService.class).putExtra(DEST,dest).putExtra(VoicePlan.EXTRA,id));
  }
  static void end(){
    WalkService s=active;
    if(s!=null)main.post(()->{if(active==s)s.finishWalk("已停止步行導航。","ended");});
  }
  static boolean confirm(){
    WalkService s=active;
    if(s==null||s.state!=Phase.READY||s.plan==null)return false;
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
    if(active!=null)return START_NOT_STICKY;
    String name=intent.getStringExtra(DEST);
    long id=intent.getLongExtra(VoicePlan.EXTRA,0);
    if(id!=0){
      voice=VoicePlan.take(id,name);
      if(voice==null||!LensAccess.unlocked(this)){
        if(voice!=null)voice.failed("已取消定位。請解鎖再試。");
        stopSelf();return START_NOT_STICKY;
      }
    }
    if(name==null||name.isEmpty()||name.length()>180||!precise(this)||!Vault.routesPresent(this)){
      if(voice!=null)voice.failed("未啟動定位，請確認精確位置權限與路線設定。");
      stopSelf();return START_NOT_STICKY;
    }
    lastMessage="";destination=name;active=this;started=SystemClock.elapsedRealtime();
    getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,"步行定位",NotificationManager.IMPORTANCE_LOW));
    try{startForeground(ID,foreground());}
    catch(RuntimeException e){finishWalk("無法啟動定位，請在手機打開隨行後重試。","foreground");return START_NOT_STICKY;}
    gps=getSystemService(LocationManager.class);
    MapLens.finish();startFix();
    return START_NOT_STICKY;
  }
  private void startFix(){
    state=Phase.LOCATING;result="locating";status="正在取得精確位置…";
    MapLens.live(null,0);refresh();
    if(!listen()){finishWalk("請打開手機定位並允許精確位置。","no_location");return;}
    timer.postDelayed(()->{if(active==this&&state==Phase.LOCATING)finishWalk("45 秒內未取得可靠定位，已停止。請到空曠處再說一次導航地點。","no_fix");},45000);
  }
  private boolean listen(){
    if(!precise(this)||gps==null)return false;
    for(String provider:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER}){
      try{if(gps.isProviderEnabled(provider)){
        gps.requestLocationUpdates(provider,1500,0,this,Looper.getMainLooper());tracking=true;
      }}catch(RuntimeException ignored){}
    }
    return tracking;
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
  private void compute(WalkRoute.Point from){
    state=Phase.PLANNING;result="planning";status="Google Maps 正在規劃步行路線…";
    unlisten();timer.removeCallbacksAndMessages(null);
    request=new GoogleRoutes();GoogleRoutes job=request;
    String target=destination;calls++;refresh();
    worker.execute(()->{
      try{
        WalkRoute route=job.plan(getApplicationContext(),from,target);
        main.post(()->{
          if(active!=this||state!=Phase.PLANNING||request!=job)return;
          request=null;plan=route;state=Phase.READY;result="ready";status="請確認目的地和起步方向。";
          if(voice!=null){voice.ready(route);voice=null;}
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
    lastUseful=SystemClock.elapsedRealtime();
    tracker=new WalkRoute.Tracker(plan);status="正在確認起步位置。";MapLens.live(null,0);
    if(!listen()){finishWalk("無法取得位置，請檢查定位權限。","no_location");return;}
    updateForeground();refresh();timer.postDelayed(stale,2000);
  }
  private final Runnable stale=new Runnable(){
    public void run(){
      if(active!=WalkService.this||state!=Phase.GUIDING)return;
      if(!precise(WalkService.this)){finishWalk("已停止，精確位置權限已關閉。","permission");return;}
      long now=SystemClock.elapsedRealtime();
      if(now-started>14400000L){finishWalk("步行導航已達四小時，請重新確認。","expired");return;}
      if(tracker.expired(now)&&now-lastUseful>=15000){
        MapLens.live(null,0);
        if(!tracker.offRoute&&!tracker.poor)status="定位中斷，暫停顯示方向。";
        refresh();
        if(now-lastUseful>180000L){finishWalk("定位中斷超過三分鐘，已停止。","no_fix");return;}
      }
      timer.postDelayed(this,2000);
    }
  };
  @Override public void onLocationChanged(Location fix){
    if(active!=this||!tracking||fix==null||!fix.hasAccuracy()||!precise(this))return;
    long when=fix.getElapsedRealtimeNanos()/1000000L,age=SystemClock.elapsedRealtime()-when;
    if(age<0||age>8000||when<=originTime)return;
    double accuracy=fix.getAccuracy();
    if(!Double.isFinite(accuracy)||accuracy<=0)return;
    WalkRoute.Point point;
    try{point=new WalkRoute.Point(fix.getLatitude(),fix.getLongitude());}catch(IllegalArgumentException bad){return;}
    if(state==Phase.LOCATING){
      if(accuracy>25){status="精度不足，請到空曠處稍候。";refresh();return;}
      origin=point;originTime=when;compute(origin);return;
    }
    if(state!=Phase.GUIDING||tracker==null)return;
    if(accuracy<=25)originTime=when;
    if(fix.hasSpeed()&&fix.getSpeed()>5f){
      tracker.uncertain("移動速度過快，請勿在駕駛時使用。");
      MapLens.live(null,0);status=tracker.status;refresh();return;
    }
    if(when<=tracker.lastFix)return;
    tracker.fix(point,accuracy,when);
    if(!tracker.poor)lastUseful=when;
    status=tracker.status;
    if(tracker.arrived){
      unlisten();state=Phase.ARRIVED;result="arrived";updateForeground();MapLens.live(tracker.view,12000);
      timer.removeCallbacksAndMessages(null);
      timer.postDelayed(()->{if(active==this)finishWalk("已抵達附近，請確認所在位置。","arrived");},12000);
    }else{
      int fresh=(int)Math.max(0,15000-age);
      MapLens.live(tracker.view,fresh);
    }
    refresh();
  }
  @Override public void onProviderDisabled(String provider){
    if(active==this&&tracking){status="請檢查手機定位。";MapLens.live(null,0);refresh();}
  }
  @Override public void onProviderEnabled(String provider){}
  @Override public void onStatusChanged(String provider,int status,Bundle extras){}
  private void cleanup(){
    if(voice!=null){voice.failed("步行規劃已結束。");voice=null;}
    timer.removeCallbacksAndMessages(null);unlisten();
    GoogleRoutes job=request;request=null;if(job!=null)job.cancel();
    if(active==this){active=null;MapLens.finish();}
    origin=null;plan=null;tracker=null;destination="";state=Phase.IDLE;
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
