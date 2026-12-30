package com.dog3c.field;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import static com.dog3c.field.MainActivity.*;

/** Explicit confirmation of each walking destination. Not exported to other apps. */
public final class WalkActivity extends Activity {
  static final String WARNING="Google Maps 步行路線仍在測試中，可能缺少人行道或步道。請遵守號誌、確認路況，勿在駕駛時使用眼鏡。";
  String dest="";
  ScrollView scroll;LinearLayout content;
  TextView primary,secondary,info,summary,status,instruction,detail,screen,steps;
  MapPreview preview;ProgressBar bar;
  EditText address;
  static volatile boolean emptyTarget;
  boolean visible,waiting;
  private long incoming;
  private boolean incomingAuto;
  private static volatile long shownUntil;
  static boolean choosing(){return shownUntil>android.os.SystemClock.elapsedRealtime();}
  static void armChoosing(boolean empty){
    emptyTarget=empty;
    shownUntil=android.os.SystemClock.elapsedRealtime()+120000L;
  }
  WalkRoute previous;
  final Runnable update=this::draw;
  static Intent open(Context c,String target){
    return new Intent(c,WalkActivity.class).putExtra(WalkService.DEST,target).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
  }
  int dp(int v){return Math.round(getResources().getDisplayMetrics().density*v);}
  TextView add(String value,int size,int color,boolean bold,int gap){
    TextView t=new TextView(this);t.setTextSize(size);t.setTextColor(color);
    if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setLineSpacing(dp(3),1);t.setText(value);
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(gap);content.addView(t,p);
    return t;
  }
  TextView button(String label,boolean main,Runnable action){
    TextView t=add(label,16,main?BG:MINT,true,12);
    GradientDrawable b=new GradientDrawable();b.setCornerRadius(dp(14));b.setColor(main?MINT:SEA);
    t.setBackground(b);t.setMinHeight(dp(52));t.setGravity(Gravity.CENTER);t.setFocusable(true);t.setOnClickListener(v->action.run());
    return t;
  }
  void receive(Intent i){
    String target=i.getStringExtra(WalkService.DEST);
    incoming=i.getLongExtra(VoicePlan.EXTRA,0);
    incomingAuto=i.getBooleanExtra(WalkService.AUTO_GUIDE,false);
    i.removeExtra(VoicePlan.EXTRA);
    i.removeExtra(WalkService.AUTO_GUIDE);
    WalkService s=WalkService.active;
    dest=(s!=null&&incoming==0)?s.destination:target==null?"":Command.clip(Command.clean(target),180);
    if(s==null||incoming!=0)WalkService.lastMessage="";
    if(address!=null)address.setText("");
    previous=null;
  }
  @Override public void onCreate(Bundle b){
    super.onCreate(b);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    receive(getIntent());
    scroll=new ScrollView(this);scroll.setBackgroundColor(BG);
    scroll.setOnApplyWindowInsetsListener((v,i)->{
      v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
    });
    content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
    content.setPadding(dp(22),dp(12),dp(22),dp(40));scroll.addView(content);setContentView(scroll);
    TextView back=add("‹   隨行      /      步行導航",16,MINT,true,0);back.setMinHeight(dp(44));
    back.setGravity(Gravity.CENTER_VERTICAL);back.setOnClickListener(v->finish());
    add("Google Maps",14,Color.WHITE,false,10);
    summary=add("",26,INK,true,3);summary.setMaxLines(3);
    address=new EditText(this);address.setSingleLine(true);address.setHint("輸入步行目的地");
    address.setTextColor(INK);address.setHintTextColor(SUB);address.setTextSize(18);
    address.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    address.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
    address.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(180)});
    content.addView(address,new LinearLayout.LayoutParams(-1,dp(56)));
    info=add("",15,SUB,false,5);
    preview=new MapPreview(this);
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
    p.topMargin=dp(18);content.addView(preview,p);
    bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);
    bar.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
    content.addView(bar,new LinearLayout.LayoutParams(-1,dp(12)));
    status=add("",18,INK,true,12);
    instruction=add("",16,SUB,false,7);
    screen=add("",14,MINT,false,7);
    primary=button("使用所在位置規劃",true,this::go);
    secondary=button("停止步行導航",false,()->{if(WalkService.active!=null)WalkService.end();else finish();});
    detail=add("",14,SUB,false,16);
    add(WARNING,14,SUB,false,9);
    TextView policy=add("使用條款與隱私說明",14,MINT,false,8);policy.setMinHeight(dp(40));
    policy.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("步行路線與精確位置")
      .setMessage("按下規劃或用語音啟動導航後才會取得精確位置。起點、目的地或重算位置會交給 Google Maps Platform。路線和位置只留在當次行程記憶體。每次規劃會計入 Google Routes API 用量。開始後，手機會持續定位至停止、到達或逾時。\n\n眼鏡經 Spare 取得當下轉向、距離與簡短路名。關閉小程式只會關閉畫面，結束行程請按「停止步行導航」或對眼鏡說「結束導航」。如曾使用語音，Spare 的辨識服務也會處理語音。\n\nGoogle Maps 服務條款\nhttps://maps.google.com/help/terms_maps/\nGoogle 隱私權政策\nhttps://policies.google.com/privacy")
      .setPositiveButton("知道了",null).show());
    steps=add("",15,INK,false,13);steps.setLineSpacing(dp(5),1);
  }
  @Override public void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);receive(i);draw();maybePlan();}
  @Override public void onResume(){
    super.onResume();visible=true;Actions.visible=true;WalkService.ui=update;LinkService.ui=update;draw();
    if(WalkService.active==null)shownUntil=android.os.SystemClock.elapsedRealtime()+120000L;
    maybePlan();
  }
  @Override public void onWindowFocusChanged(boolean focused){
    super.onWindowFocusChanged(focused);if(focused)maybePlan();
  }
  private void maybePlan(){
    if(incoming==0||!visible||!hasWindowFocus())return;
    long id=incoming;boolean auto=incomingAuto;incoming=0;incomingAuto=false;
    if(!VoicePlan.matches(id,dest))return;
    if(!LensAccess.unlocked(this)||!WalkService.precise(this)||waiting||(WalkService.active!=null&&!auto)){
      VoicePlan.failLaunch(id,"沒有開始定位，請解鎖手機並確認定位權限。");return;
    }
    launch(id,auto);
  }
  @Override public void onPause(){
    shownUntil=0;
    if(WalkService.ui==update)WalkService.ui=null;
    if(LinkService.ui==update)LinkService.ui=null;
    visible=false;Actions.visible=false;super.onPause();
  }
  void draw(){
    if(!visible||isDestroyed())return;
    WalkService s=WalkService.active;
    if(s!=null&&incoming==0){waiting=false;dest=s.destination;}
    boolean guiding=s!=null&&(s.state==WalkService.Phase.GUIDING||s.state==WalkService.Phase.ARRIVED);
    WalkRoute route=s==null?null:s.plan;
    WalkRoute.Tracker tracker=s==null?null:s.tracker;
    summary.setText(dest.isEmpty()?"步行導航":Taiwan.spoken(dest));
    emptyTarget=dest.isEmpty();address.setVisibility(emptyTarget?View.VISIBLE:View.GONE);
    info.setText(route==null?"從目前位置出發":route.summary());
    NavStep now=guiding?MapLens.step():null;
    boolean retryFix=s==null&&!waiting&&!emptyTarget&&!WalkService.lastMessage.isEmpty()&&"no_fix".equals(WalkService.result);
    preview.update(now,false,retryFix);
    bar.setVisibility(tracker==null?View.GONE:View.VISIBLE);if(tracker!=null)bar.setProgress(tracker.percent());
    status.setText(s==null?waiting?"正在啟動定位…":WalkService.lastMessage.isEmpty()?emptyTarget?"也可在鏡片雙擊說「導航到台北車站」。":"請確認上方的目的地。":WalkService.lastMessage:s.status);
    if(s!=null&&s.state==WalkService.Phase.LOCATING)
      status.setText(WalkService.errorMeters>0?"正在等候更穩定的位置。":s.positionHint);
    if(s!=null&&s.state==WalkService.Phase.READY&&s.approximate())
      status.setText("請先核對起點和目的地。");
    if(retryFix)instruction.setText("目的地已保留。按「再定位一次」即可重新規劃。");
    else if(tracker!=null&&tracker.arrived)instruction.setText("已停止定位。");
    else if(tracker!=null)instruction.setText("剩餘約 "+NavStep.meters(Math.max(0,route.total-tracker.progress))+"   ·   "+(tracker.current+1)+" / "+route.steps.size()+" 段");
    else if(route!=null)instruction.setText(s.approximate()?"概略路線。開始步行後，誤差在 "+WalkFix.GUIDE_METERS+" 公尺內且符合路線才顯示箭頭。":"起步　"+route.steps.get(0).words);
    else if(s!=null)instruction.setText(s.state==WalkService.Phase.LOCATING?"優先等候精確位置。訊號較弱時，只顯示概略路線。":"規劃中，定位已暫停。");
    else instruction.setText("在眼鏡對話可直接說「導航到台北車站」，鏡片會直接切換導航畫面並自動開始步行指引。");
    if(s!=null)shownUntil=0;
    screen.setText(MapLens.activeDisplay()?"●  鏡片頁已接上":"在眼鏡開啟「隨行」或「隨行導航」。");
    boolean ready=s!=null&&s.state==WalkService.Phase.READY;
    boolean restart=guiding&&tracker!=null&&tracker.offRoute&&!tracker.arrived;
    primary.setVisibility((ready||restart||s==null)?View.VISIBLE:View.GONE);
    primary.setText(ready?"確認路線，開始步行":restart?"以目前位置重新規劃":retryFix?"再定位一次":"使用所在位置規劃");
    primary.setEnabled(!waiting);primary.setAlpha(waiting?.5f:1f);
    secondary.setText(s==null?"返回":guiding?"停止步行導航":"取消行程");
    detail.setText((route!=null&&!route.warnings.isEmpty()?route.warnings+"\n":"")+
      (tracker!=null&&tracker.arrived?"請自行確認目的地入口。":guiding?"關閉畫面仍會繼續定位。說「結束導航」或按上方按鈕即可停止。":
        ready?"也可以對眼鏡說「開始步行」。兩分鐘未確認會自動取消。":
        "步行時由手機計算距離。每次規劃與重算各使用一次 Google 路線服務。"));
    if(route!=previous){
      previous=route;StringBuilder full=new StringBuilder();
      if(route!=null){
        full.append("Google Maps\n");
        for(int n=0;n<Math.min(100,route.steps.size());n++){
          WalkRoute.Step step=route.steps.get(n);
          full.append("\n").append(n+1).append("　").append(step.words.isEmpty()?"請依道路標誌行走":step.words).append("　").append(NavStep.meters(step.meters)).append("\n");
        }
      }
      steps.setText(full.toString());
    }
  }
  private void go(){
    WalkService s=WalkService.active;
    if(s!=null){
      if(s.state==WalkService.Phase.READY)WalkService.confirm();
      else if(s.tracker!=null&&s.tracker.offRoute)s.reroute();
      return;
    }
    if(dest.isEmpty()){
      String typed=Command.clean(address.getText().toString());
      if(typed.isEmpty()){address.setError("請輸入目的地");address.requestFocus();return;}
      dest=typed;draw();
    }
    if(!WalkService.precise(this)){
      requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION},40);return;
    }
    launch(0,false);
  }
  private void launch(long id,boolean auto){
    if(waiting||!visible||(WalkService.active!=null&&!auto))return;
    try{
      waiting=true;WalkService.lastMessage="";draw();WalkService.begin(this,dest,id,auto);
      primary.postDelayed(()->{if(waiting){waiting=false;draw();}},3500);
    }catch(RuntimeException e){waiting=false;WalkService.lastMessage="無法啟動定位，請檢查權限與目的地。";VoicePlan.failLaunch(id,WalkService.lastMessage);draw();}
  }
  @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] result){
    super.onRequestPermissionsResult(request,permissions,result);
    if(request==40){
      if(WalkService.precise(this))primary.post(()->launch(0,false));
      else{WalkService.lastMessage="未取得精確位置，沒有開始導航。";draw();}
    }
  }
}
