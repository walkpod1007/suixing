package com.dog3c.field;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.*;

/** Customise launch targets separately from the order in Spare's Android launcher. */
public final class PanelActivity extends FieldPage {
  private SharedPreferences settings;
  private String label(int i){
    switch(i){
      case 0:return "即時翻譯";
      case 1:return "持續錄音";
      case 2:return "地圖導航";
      default:return Assistant.nativeMode(this)?"Gemini":"問答";
    }
  }
  @Override public void onCreate(Bundle b){
    super.onCreate(b);settings=Assistant.prefs(this);draw();
  }
  private void draw(){
    page.removeAllViews();title("自訂起始面板");
    String current=settings.getString(HomePanel.ORDER,"3201");
    int first=HomePanel.initial(settings.getInt(HomePanel.START,3));
    LinearLayout place=card(page,10);
    line(place,"開啟隨行時",21,WHITE,true,0);
    line(place,"點名稱選起始頁，按左右鍵調整首頁順序。",14,DIM,false,6);
    int[] a=HomePanel.order(current);
    for(int i=0;i<a.length;i++){
      int n=a[i],at=i;boolean chosen=n==first;
      LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
      add(place,row,12,0);
      TextView pick=button((chosen?"✓   ":"")+label(n),chosen?GREEN:BUTTON,chosen?BASE:GREEN,
          ()->{settings.edit().putInt(HomePanel.START,n).apply();draw();});
      pick.setSelected(chosen);pick.setContentDescription(label(n)+(chosen?"，目前起始頁":"，設為起始頁"));
      row.addView(pick,new LinearLayout.LayoutParams(0,-2,1f));
      for(int d:new int[]{-1,1}){
        TextView move=button(d<0?"←":"→",BUTTON,WHITE,()->{
          settings.edit().putString(HomePanel.ORDER,HomePanel.move(current,at,d)).apply();draw();
        });
        move.setContentDescription(label(n)+(d<0?"往前移":"往後移"));
        boolean can=i+d>=0&&i+d<a.length;move.setEnabled(can);move.setAlpha(can?1f:.24f);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(48),-2);lp.leftMargin=dp(7);row.addView(move,lp);
      }
    }
    line(place,"只調整 Pixel 首頁。開啟不會開始錄音、接收字幕或定位。",14,DIM,false,14);
    action(page,"恢復預設順序與起始頁",TILE,GREEN,()->{
      settings.edit().remove(HomePanel.START).remove(HomePanel.ORDER).apply();draw();
    });
    LinearLayout quick=card(page,16);
    line(quick,"從 Pixel 快速設定提問",18,WHITE,true,0);
    line(quick,"解鎖後下拉快速設定，點「隨行對話」。眼鏡會開啟原生對話並收音。一般回答後可直接續問。",14,DIM,false,7);
    action(quick,"加入「隨行對話」快速設定",BUTTON,GREEN,()->TalkTile.request(this));
    action(page,"完成",GREEN,BASE,this::finish);
  }
}
