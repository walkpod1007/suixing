package com.dog3c.field;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.service.notification.*;
import java.util.*;

/** New notices only. No backlog, reply actions, storage, analytics or recording. */
public final class LensNotices extends NotificationListenerService {
  private long connectedAt;
  private final ArrayDeque<String> recent=new ArrayDeque<>();
  static boolean allowed(Context c){
    ComponentName service=new ComponentName(c,LensNotices.class);
    if(Build.VERSION.SDK_INT>=27)return c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(service);
    String raw=android.provider.Settings.Secure.getString(c.getContentResolver(),"enabled_notification_listeners");
    if(raw!=null)for(String value:raw.split(":"))if(service.equals(ComponentName.unflattenFromString(value)))return true;
    return false;
  }
  @Override public void onListenerConnected(){connectedAt=System.currentTimeMillis();recent.clear();}
  @Override public void onListenerDisconnected(){connectedAt=0;recent.clear();}
  @Override public void onNotificationPosted(StatusBarNotification sbn,RankingMap ranking){
    if(sbn==null||connectedAt==0||sbn.getPostTime()<connectedAt)return;
    SharedPreferences prefs=Assistant.prefs(this);
    boolean enabled=prefs.getBoolean(NoticePolicy.ENABLED,false);
    if(!enabled||!LinkService.live()||!LensAccess.unlocked(this))return;
    if(!ProcessUser.same(sbn)||getPackageName().equals(sbn.getPackageName()))return;
    Set<String> chosen=prefs.getStringSet(NoticePolicy.SOURCES,Collections.emptySet());
    String origin=sbn.getPackageName();
    if(!chosen.contains(origin))return;
    try{
      Notification n=sbn.getNotification();
      if(n==null||sbn.isOngoing()||!sbn.isClearable()||ranking==null)return;
      Ranking r=new Ranking();
      if(!ranking.getRanking(sbn.getKey(),r)||!r.matchesInterruptionFilter()||r.getImportance()<NotificationManager.IMPORTANCE_DEFAULT)return;
      int mask=Notification.FLAG_FOREGROUND_SERVICE|Notification.FLAG_GROUP_SUMMARY|Notification.FLAG_LOCAL_ONLY;
      boolean filtered=(n.flags&mask)!=0||n.visibility==Notification.VISIBILITY_SECRET||
        Notification.CATEGORY_CALL.equals(n.category)||Notification.CATEGORY_SERVICE.equals(n.category)||
        Notification.CATEGORY_ALARM.equals(n.category)||Notification.CATEGORY_TRANSPORT.equals(n.category);
      boolean busy=LinkService.busy||Gemini.busy()||Interpretation.active()||GlassPad.active()||
          CaptureService.active()!=null||MapLens.navigating()||LensFilm.active()||Interpretation.prepared();
      if(!NoticePolicy.eligible(enabled,chosen,origin,LensAccess.unlocked(this),LinkService.live(),filtered,busy))return;
      if(recent.contains(sbn.getKey()))return;
      PackageManager pm=getPackageManager();
      String source=NoticePolicy.plain(pm.getApplicationLabel(pm.getApplicationInfo(origin,0)).toString(),16);
      boolean preview=prefs.getBoolean(NoticePolicy.PREVIEW,false)&&n.visibility==Notification.VISIBILITY_PUBLIC&&n.extras!=null;
      String label=preview?String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TITLE,"")):"";
      String snippet=preview?String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TEXT,"")):"";
      String message=NoticePolicy.message(preview,label,snippet);
      if(!LensAccess.unlocked(this)||!prefs.getBoolean(NoticePolicy.ENABLED,false))return;
      if("queued".equals(LinkService.sendNotice(source,message))){
        recent.addLast(sbn.getKey());if(recent.size()>64)recent.removeFirst();
      }
    }catch(PackageManager.NameNotFoundException|RuntimeException ignored){/* Skip a removed or unsupported source. */}
  }
  @Override public void onNotificationRemoved(StatusBarNotification sbn){if(sbn!=null)recent.remove(sbn.getKey());}
  private static final class ProcessUser {
    static boolean same(StatusBarNotification n){return android.os.Process.myUserHandle().equals(n.getUser());}
  }
}
