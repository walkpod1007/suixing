package com.dog3c.field;

import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.provider.Settings;
import android.widget.*;
import java.util.*;

/** Select launchable apps locally. Android access and the in-app switch are separate. */
public final class NoticeActivity extends FieldPage {
  private SharedPreferences prefs;
  private final LinkedHashMap<String,String> apps=new LinkedHashMap<>();
  private Set<String> chosen;
  private TextView state,enable,preview,summary;
  private boolean access;
  @Override protected void onCreate(Bundle saved){
    super.onCreate(saved);prefs=Assistant.prefs(this);
  }
  @Override protected void onResume(){
    super.onResume();
    access=LensNotices.allowed(this);
    if(!access)off();
    chosen=new HashSet<>(prefs.getStringSet(NoticePolicy.SOURCES,Collections.emptySet()));
    PackageManager pm=getPackageManager();
    Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
    List<ResolveInfo> activities=pm.queryIntentActivities(launcher,0);
    activities.sort(new ResolveInfo.DisplayNameComparator(pm));
    apps.clear();
    for(ResolveInfo a:activities){
      if(a.activityInfo==null)continue;
      String name=a.activityInfo.packageName;
      if(name==null||name.equals(getPackageName())||"com.android.settings".equals(name))continue;
      String label=NoticePolicy.plain(String.valueOf(a.activityInfo.applicationInfo.loadLabel(pm)),32);
      apps.put(name,label.isEmpty()?name:label);
    }
    if(chosen.retainAll(apps.keySet()))save();
    draw();
  }
  private void off(){
    prefs.edit().remove(NoticePolicy.ENABLED).remove(NoticePolicy.PREVIEW).apply();
  }
  private void save(){
    if(chosen.isEmpty())off();
    prefs.edit().putStringSet(NoticePolicy.SOURCES,new HashSet<>(chosen)).apply();
  }
  private void settings(){
    if(Build.VERSION.SDK_INT>=30){
      try{
        startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
          .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,new ComponentName(this,LensNotices.class).flattenToString()));
        return;
      }catch(RuntimeException unavailable){/* Use the list of notification listeners. */}
    }
    try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
    catch(RuntimeException unavailable){explain("請在系統設定尋找「通知存取權」");}
  }
  private boolean enabled(){return access&&!chosen.isEmpty()&&prefs.getBoolean(NoticePolicy.ENABLED,false);}
  private void update(){
    boolean on=enabled();
    boolean detail=on&&prefs.getBoolean(NoticePolicy.PREVIEW,false);
    state.setText(on?"收看中  ·  "+chosen.size()+" 個 App":"未開啟");
    enable.setText(on?"停止收看":chosen.isEmpty()?"請先在下方選擇 App":!access?"前往 Android 授權":"開始收看所選通知");
    enable.setEnabled(on||!chosen.isEmpty());enable.setAlpha(enable.isEnabled()?1f:.6f);
    preview.setText(detail?"公開通知  ·  顯示摘要":"只顯示 App 名稱");
    preview.setEnabled(on);preview.setAlpha(on?1f:.65f);
    summary.setText("選擇來源    ·    已選 "+chosen.size());
  }
  private void draw(){
    page.removeAllViews();title("收看通知");
    LinearLayout first=card(page,10);
    state=line(first,"",24,WHITE,true,0);
    line(first,"解鎖時，所選 App 的新通知會經由 Spare 顯示在眼鏡上。錄音、翻譯、導航或回答中會略過，稍後不補送。",14,DIM,false,8);
    line(first,"Android 授權涵蓋所有通知。隨行只處理你選的來源，不存下內容，不交給 Gemini，也不放進鏡片錄影。",14,DIM,false,8);
    enable=action(first,"",GREEN,BASE,()->{
      if(enabled())off();
      else if(!chosen.isEmpty()){
        if(!LensNotices.allowed(this)){settings();return;}
        prefs.edit().putBoolean(NoticePolicy.ENABLED,true).remove(NoticePolicy.PREVIEW).apply();
      }
      update();
    });
    preview=action(first,"",BUTTON,GREEN,()->{
      if(!enabled())return;
      if(prefs.getBoolean(NoticePolicy.PREVIEW,false)){
        prefs.edit().remove(NoticePolicy.PREVIEW).apply();update();return;
      }
      new android.app.AlertDialog.Builder(this).setTitle("在鏡片上預覽內容？")
        .setMessage("僅顯示來源 App 標成公開的通知。常見驗證碼會隱藏，但無法辨識所有敏感文字。")
        .setNegativeButton("取消",null).setPositiveButton("顯示摘要",(d,w)->{
          if(visible&&enabled())prefs.edit().putBoolean(NoticePolicy.PREVIEW,true).apply();
          update();
        }).show();
    });
    if(access)action(first,"管理 Android 通知存取權",TILE,DIM,this::settings);
    summary=line(page,"",18,WHITE,true,20);
    line(page,"選好後回到頁首開啟。系統授權和收看開關分開控制。",14,DIM,false,6);
    ArrayList<String> order=new ArrayList<>(apps.keySet());
    order.sort(Comparator.comparingInt(n->chosen.contains(n)?0:1));
    for(String id:order){
      CheckBox cb=new CheckBox(this);cb.setText(apps.get(id));cb.setTextSize(16);cb.setTextColor(WHITE);cb.setMinHeight(dp(48));
      cb.setChecked(chosen.contains(id));
      cb.setOnCheckedChangeListener((view,on)->{
        if(!visible)return;
        if(on)chosen.add(id);else chosen.remove(id);
        save();update();
      });
      add(page,cb,3,0);
    }
    action(page,"回頁首",BUTTON,GREEN,()->scroller.smoothScrollTo(0,0));
    update();
  }
}
