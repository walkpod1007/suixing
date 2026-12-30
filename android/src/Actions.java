package com.dog3c.field;

import android.app.*;
import android.bluetooth.*;
import android.companion.CompanionDeviceManager;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import java.util.*;
import static com.dog3c.field.AgentServer.Reply;

final class Actions {
  static final String MAPS=NavStep.MAPS;
  static final int ACTION_ID=89;
  static final String ACTIONS="field.actions";
  static volatile boolean visible;
  static final Map<String,String> APPS;
  static{
    Map<String,String> a=new LinkedHashMap<>();
    a.put("Gemini","com.google.android.apps.bard");a.put("Google 地圖",MAPS);a.put("相機","com.google.android.GoogleCamera");
    a.put("行事曆","com.google.android.calendar");a.put("時鐘","com.google.android.deskclock");
    a.put("YouTube","com.google.android.youtube");a.put("LINE","jp.naver.line.android");
    APPS=Collections.unmodifiableMap(a);
  }
  static boolean permission(Context c){return Build.VERSION.SDK_INT<31||c.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)==0;}
  static BluetoothDevice glasses(Context c){
    try{
      if(!permission(c))return null;
      BluetoothManager bm=c.getSystemService(BluetoothManager.class);
      BluetoothAdapter adapter=bm==null?null:bm.getAdapter();
      if(adapter==null||!adapter.isEnabled())return null;
      BluetoothDevice only=null;
      for(BluetoothDevice device:adapter.getBondedDevices()){
        String name=device.getName();
        if(name==null||!name.matches("(?i)^RayNeo[ -]?iO(?:[- ]?[0-9a-f]{4})?$"))continue;
        if(only!=null)return null;only=device;
      }
      return only;
    }catch(RuntimeException e){return null;}
  }
  @SuppressWarnings("deprecation")
  static boolean associated(Context c){
    try{
      CompanionDeviceManager m=c.getSystemService(CompanionDeviceManager.class);
      BluetoothDevice g=glasses(c);
      return m!=null&&g!=null&&m.getAssociations().contains(g.getAddress());
    }catch(RuntimeException e){return false;}
  }
  static Intent route(String dest,String mode){
    if(!Arrays.asList(Command.MODES).contains(mode))throw new IllegalArgumentException();
    Uri url=Uri.parse("https://www.google.com/maps/dir/").buildUpon().appendQueryParameter("api","1")
      .appendQueryParameter("destination",dest).appendQueryParameter("travelmode",mode)
      .appendQueryParameter("dir_action","navigate").build();
    return new Intent(Intent.ACTION_VIEW,url).setPackage(MAPS);
  }
  static Reply capture(Context c,Command command,boolean glasses){
    boolean sound=command.kind==Command.Kind.RECORD;
    if(!LensAccess.unlocked(c))return Reply.failure("請解鎖 Pixel，在隨行的筆記頁開啟。");
    if(GlassPad.active())return Reply.failure("請先結束眼鏡筆記。");
    if(Interpretation.active())return Reply.failure("請先結束翻譯。");
    if(CaptureService.active()!=null)return Reply.recPanel("已在收音，說「停止錄音」或單擊結束。");
    if(!visible&&(!glasses||(!associated(c)&&!LensAccess.connected())))return Reply.failure("請在隨行的筆記頁開啟錄音與即時筆記。");
    try{
      Intent page=CaptureActivity.open(c,sound,glasses).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      if(glasses&&sound&&!"manual".equals(command.option)&&VoiceRecording.available(c))
        return VoiceRecording.open(c,page,"continuous".equals(command.option));
      CaptureService.invite();
      LensAccess.startFromGlasses(c,page);
      if(glasses&&sound&&!VoiceRecording.enabled(c))
        return new Reply("尚未錄音。請在手機按「啟用眼鏡聲控錄音」，之後再說「開始錄音」。","info","隨行",true);
      return new Reply("請在 Pixel 按開始，才會使用手機麥克風。","info","隨行",true);
    }catch(RuntimeException e){return Reply.failure("請在手機的隨行筆記頁按開始。");}
  }
  static Reply open(Context c,Command cmd,boolean fromGlasses){
    return open(c,cmd,fromGlasses,false);
  }
  static Reply open(Context c,Command cmd,boolean fromGlasses,boolean lensHud){
    boolean home=cmd.kind==Command.Kind.WALK_HOME;
    boolean plan=cmd.kind==Command.Kind.WALK_PLAN;
    boolean direct=plan&&"direct".equals(cmd.option);
    boolean navigation=home||plan||cmd.kind==Command.Kind.ROUTE;
    String title=navigation?"Google 地圖":cmd.value;
    if(navigation&&!home&&(cmd.value.isEmpty()||cmd.value.length()>180))return Reply.failure("請說出目的地，例如「導航到台北車站」。");
    if(!APPS.containsKey(title))return Reply.failure("支援 Gemini、地圖、相機、行事曆、時鐘、YouTube 和 LINE。");
    String icon=navigation?"nav":"info";
    try{
      boolean walkMode=direct||"walking".equals(cmd.option);
      boolean hasRoutesKey=Vault.routesPresent(c);
      boolean walk=navigation&&walkMode&&hasRoutesKey;
      if(plan&&(!walk||!fromGlasses))return Reply.failure("步行設定已變更，請重新確認目的地。");
      if(home&&!walk){
        if(lensHud&&walkMode&&!hasRoutesKey){
          LensAccess.startFromGlasses(c,new Intent(c,MainActivity.class).setAction("navigation").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
          return new Reply("尚未設定 Google Routes 金鑰。\n已在手機開啟「隨行 → 導航」，填入路線金鑰後即可直接切換鏡片導航畫面。","info","隨行導航",true);
        }
        return open(c,Command.parse("打開 Google 地圖","繁體中文","walking"),fromGlasses,lensHud);
      }
      if(walk&&(GlassPad.active()||CaptureService.active()!=null))return Reply.failure("先結束即時筆記或錄音，再開始步行。");
      if(walk&&MapLens.demoActive())MapLens.main.post(MapLens::endDemo);
      Intent launch=walk?WalkActivity.open(c,cmd.value):navigation?route(cmd.value,walkMode?"walking":cmd.option):
        c.getPackageManager().getLaunchIntentForPackage(APPS.get(title));
      if(launch==null||launch.resolveActivity(c.getPackageManager())==null)return Reply.failure("手機找不到"+title+"，請確認已安裝。");
      launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      NotificationManager nm=c.getSystemService(NotificationManager.class);
      boolean unlocked=!c.getSystemService(KeyguardManager.class).isDeviceLocked();
      boolean foreground=visible&&unlocked;
      boolean canStart=foreground||(fromGlasses&&unlocked&&(associated(c)||LensAccess.connected()));
      String destination=navigation?Command.clip(Taiwan.spoken(cmd.value),45):"";
      String target=home?"開啟步行導航":navigation?"前往"+destination:"開啟"+title;
      if(!canStart){
        NotificationChannel channel=new NotificationChannel(ACTIONS,"開啟手機 App",NotificationManager.IMPORTANCE_HIGH);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        nm.createNotificationChannel(channel);
        if(nm.areNotificationsEnabled()&&nm.getNotificationChannel(ACTIONS).getImportance()!=NotificationManager.IMPORTANCE_NONE){
          PendingIntent click=PendingIntent.getActivity(c,ACTION_ID,launch,PendingIntent.FLAG_CANCEL_CURRENT|PendingIntent.FLAG_IMMUTABLE);
          nm.notify(ACTION_ID,new Notification.Builder(c,ACTIONS).setSmallIcon(R.drawable.glasses)
            .setContentTitle(navigation?"確認導航目的地":target).setContentText(navigation?"輕觸以查看 Google 路線":"輕觸以繼續")
            .setVisibility(Notification.VISIBILITY_PRIVATE).setTimeoutAfter(180000).setContentIntent(click)
            .setAutoCancel(true).setOnlyAlertOnce(true).build());
        }else if(!canStart)return Reply.failure("請先打開隨行，或開啟通知再試。");
      }
      if(canStart){
        if(plan&&WalkService.precise(c)){
          nm.cancel(ACTION_ID);
          return VoicePlan.open(c,launch,cmd.value,direct,lensHud);
        }
        if(walk&&home)WalkActivity.armChoosing(true);
        LensAccess.startFromGlasses(c,launch);
        nm.cancel(ACTION_ID);
        if(plan)return Reply.failure("已開啟"+destination+"。請先在手機允許「精確位置」權限，再說一次「導航到"+destination+"」即可直接切換導航畫面。");
        if(walk&&home)return lensHud?Reply.navPanel("已開啟隨行導航。雙擊直接說地點。"):
          new Reply("已開啟隨行導航。可以說「導航到台北車站」，或在手機輸入目的地。","nav","隨行導航",true);
        if(walk)return new Reply(WalkService.active!=null?"請先結束進行中的步行行程。":
          "已開啟 Google 步行規劃，請在手機確認"+destination+"。","nav","隨行導航",true);
        if(navigation&&walkMode&&!hasRoutesKey&&lensHud)
          return new Reply("已在手機開啟 Google 地圖前往"+destination+"。\n（鏡片導航畫面請到手機「隨行 → 導航」填入 Google Routes 金鑰）","info","隨行導航",true);
        return new Reply(navigation?"已請 Google 地圖帶你到"+destination+"。":"已請手機開啟"+title+"。",icon,title,true);
      }
      return new Reply(target+"，請"+(unlocked?"":"解鎖後")+"點手機上的隨行通知。",icon,"點手機通知",true);
    }catch(RuntimeException e){return Reply.failure("無法開啟"+title+"，請在手機上再試。");}
  }
}
