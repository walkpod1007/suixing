package com.dog3c.field;

import android.app.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import java.util.*;
import java.util.concurrent.*;
import java.text.SimpleDateFormat;
import static com.dog3c.field.MainActivity.*;

/** Local, non-exported reader. All database and Keystore work stays off the UI thread. */
public final class TalkActivity extends Activity {
  private final ExecutorService io=Executors.newSingleThreadExecutor();
  private final Deque<Long> back=new ArrayDeque<>();
  private ScrollView scroll;
  private LinearLayout content;
  private int request;
  private long cursor=Long.MAX_VALUE;
  private boolean visible;
  int dp(int d){return Math.round(getResources().getDisplayMetrics().density*d);}
  TextView item(LinearLayout parent,String s,int size,int color,boolean strong,int margin){
    TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setLineSpacing(dp(3),1f);
    if(strong)v.setTypeface(Typeface.DEFAULT_BOLD);
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(margin);parent.addView(v,p);return v;
  }
  TextView button(String s,Runnable action){
    TextView v=item(content,s,15,MINT,true,9);v.setMinHeight(dp(48));v.setGravity(Gravity.CENTER);v.setFocusable(true);
    GradientDrawable d=new GradientDrawable();d.setColor(SEA);d.setCornerRadius(dp(12));v.setBackground(d);
    v.setOnClickListener(x->action.run());return v;
  }
  @Override protected void onCreate(Bundle b){
    super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    scroll=new ScrollView(this);scroll.setBackgroundColor(BG);scroll.setOnApplyWindowInsetsListener((v,i)->{
      v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
    });
    content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(21),dp(12),dp(21),dp(36));
    scroll.addView(content);setContentView(scroll);
  }
  @Override protected void onResume(){
    super.onResume();visible=true;Actions.visible=true;load();
  }
  @Override protected void onPause(){visible=false;request++;Actions.visible=false;super.onPause();}
  @Override protected void onDestroy(){io.shutdownNow();super.onDestroy();}
  void load(){
    int turn=++request;long before=cursor;
    content.removeAllViews();
    TextView top=item(content,"‹   隨行     /     對話紀錄",16,MINT,true,0);
    top.setGravity(Gravity.CENTER_VERTICAL);top.setMinHeight(dp(46));top.setOnClickListener(v->finish());
    item(content,"最近 7 天",27,INK,true,9);
    TextView status=item(content,"讀取加密紀錄…",15,SUB,false,5);
    scroll.scrollTo(0,0);
    io.execute(()->{
      try{
        TalkStore.Page page=TalkStore.get(this).page(before,System.currentTimeMillis());
        runOnUiThread(()->{if(visible&&request==turn&&!isDestroyed())render(page,status);});
      }catch(Exception e){runOnUiThread(()->{if(visible&&request==turn){status.setText("無法解密。原始資料已保留。");eraseButton();}});}
    });
  }
  void render(TalkStore.Page page,TextView status){
    status.setText(String.format(Locale.TAIWAN,"%d 輪問答　·　目前約 %,d / 200,000 tokens",page.count,page.units));
    item(content,page.pending?"已準備交接。下一次發問會另開 Gemini 對話。":
        "每天一串，熄屏後接著問。跨日或估計接近 20 萬 tokens 時，下次提問會自動開新對話，帶入最近問答摘錄。",14,SUB,false,9);
    button("交接到新對話　/new",()->renew(true));
    button("從空白對話開始",()->renew(false));
    item(content,"原本的問答會保留到各自滿 7 天。Google 帳戶裡的 Gemini 活動由你在 Google 管理。",14,SUB,false,11);
    if(!back.isEmpty())button("較新的問答",()->{cursor=back.pop();load();});
    if(page.rows.isEmpty())item(content,"還沒有本機對話紀錄",17,INK,true,20);
    SimpleDateFormat when=new SimpleDateFormat("M 月 d 日　HH:mm",Locale.TAIWAN);
    for(Talk.Pair row:page.rows){
      LinearLayout p=new LinearLayout(this);p.setOrientation(LinearLayout.VERTICAL);p.setPadding(dp(16),dp(15),dp(16),dp(16));
      GradientDrawable d=new GradientDrawable();d.setColor(PANEL);d.setCornerRadius(dp(17));p.setBackground(d);
      LinearLayout.LayoutParams a=new LinearLayout.LayoutParams(-1,-2);a.topMargin=dp(15);content.addView(p,a);
      item(p,when.format(new Date(row.at))+"   ·   "+(row.glasses?"眼鏡":"手機"),13,SUB,false,0);
      item(p,row.question,18,MINT,true,9).setTextIsSelectable(true);
      item(p,row.answer,17,INK,false,12).setTextIsSelectable(true);
    }
    if(page.nextId>0)button("較早的問答",()->{back.push(cursor);cursor=page.nextId;load();});
    if(page.count>0)eraseButton();
  }
  void renew(boolean carry){
    if(Gemini.busy()){toast("請等這次問答完成");return;}
    io.execute(()->{
      AgentServer.Reply reply=Gemini.fresh(getApplicationContext(),carry);
      if(reply.icon.isEmpty())LinkService.clearReader();
      runOnUiThread(()->{if(visible){toast(reply.text);back.clear();cursor=Long.MAX_VALUE;load();}});
    });
  }
  void eraseButton(){
    button("清除手機上的對話紀錄",()->new AlertDialog.Builder(this).setTitle("刪除隨行的所有問答？")
      .setMessage("會清除這支手機上的隨行問答、交接內容和加密金鑰。這個動作無法復原。Google 帳戶、筆記、地圖與連線設定維持原狀。")
      .setNegativeButton("取消",null).setPositiveButton("確認刪除",(d,n)->clearArchive()).show()).setTextColor(0xffffc1b5);
  }
  void clearArchive(){
    if(Gemini.busy()){toast("請等這次問答完成");return;}
    io.execute(()->{
      try{
        TalkStore.get(this).clear();DayBook.forget(this);LinkService.clearReader();Gemini.savingError=false;
        runOnUiThread(()->{if(visible){back.clear();cursor=Long.MAX_VALUE;load();}});
      }catch(Exception e){runOnUiThread(()->{if(visible)toast("無法完成清除，請稍後重試");});}
    });
  }
  void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
}
