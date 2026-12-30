package com.dog3c.field;

import android.app.*;
import android.bluetooth.*;
import android.companion.*;
import android.content.*;
import android.content.pm.PackageInfo;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public final class MainActivity extends Activity {
  static final int BG=0xff000000,PANEL=0xff101a15,INK=0xffedf6f3,SUB=0xffa0b4a8,MINT=0xff78fa9e,SEA=0xff153522,LINE=0xff253b2e;
  static final String[] TITLES={"翻譯","語音筆記","導航","問 MiniMax","眼鏡","設定"};
  static final String[] HINTS={"想翻譯哪一句？","記下剛才的想法…","輸入地點或地址","想問什麼？"};
  static final String[] SUBMIT={"翻譯這句話","存到手機","開啟 Google 地圖","送出問題"};
  static final String[] NAMES={"繁中","英文","日文","韓文"},SPEECH={"zh-TW","en-US","ja-JP","ko-KR"};
  static final String[] TRAVEL={"步行","開車","大眾運輸","單車"};
  static final int[] PAUSE_SECONDS={4,6,9,12};
  static final String[] PAUSE_LABELS={
    "緊湊 4 秒　·　短句快問",
    "標準 6 秒　·　預設平衡",
    "寬鬆 9 秒　·　邊想邊說（鋪陳句自動續聽）",
    "長考 12 秒　·　長句口述（鋪陳句自動續聽）"
  };
  final ExecutorService worker=Executors.newSingleThreadExecutor();
  final String[] drafts={"","","",""},answers={"","","",""};
  final Runnable updates=this::refresh;
  SharedPreferences prefs;
  LinearLayout page,body,history,tools,testChoices;
  TextView quick,wakeButton,wakeHint,readinessSummary,voiceRecordToggle;
  long wakeGrantUntil;
  LensDeck deck;
  boolean displayOnly,voiceDirect;
  String displayDraft="",answeredQuestion="";
  long directTicket,replyTicket,phoneTurn,seenReset=LinkService.previewReset;
  String menuOrder;
  ScrollView scroll;
  Launcher menu;
  HomeRecorder recorder;
  TextView signal,status,go,output,linkAction,testLink,details,latest,marker,say,project,voiceButton,askOnGlasses;
  TextView arrowsState,arrowsDemo,walkStatus,geminiPrompt,geminiState,readerState,dayTitle;
  MapPreview arrows;
  EditText input;
  Assistant task;
  int mode=3,voiceMode=3,active=-1;
  boolean resumed,enteringNavigation;
  private static volatile long voiceEntryUntil;
  private static volatile String voiceTravel="";
  static String navigationMode(){return SystemClock.elapsedRealtime()<voiceEntryUntil?voiceTravel:"";}
  static void clearVoiceEntry(){voiceEntryUntil=0;}
  void updateVoiceEntry(){
    clearVoiceEntry();
    // A resume from Gemini, a dialog or the launcher is not a new request
    // to dictate a destination, even if Maps was our last visible tab.
    if(!resumed)return;
    boolean selected=enteringNavigation;enteringNavigation=false;
    if(selected&&mode==2&&WalkService.active==null){
      voiceTravel=Command.MODES[travel()];voiceEntryUntil=SystemClock.elapsedRealtime()+VoiceRoute.LIMIT_MS;
    }
  }
  TextToSpeech tts;
  String pendingTts;

  String appVersion(){
    try{
      PackageInfo info=getPackageManager().getPackageInfo(getPackageName(),0);
      long code=Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;
      return "v"+info.versionName+" ("+code+")";
    }catch(Exception ignored){return "v1.1.0-beta.8 (45)";}
  }

  // Optional ADB layout check for our own opt-in demo controls. No account names,
  // text content, model output, locations, or input events in the diagnostic.
  @Override public void dump(String prefix,java.io.FileDescriptor fd,java.io.PrintWriter out,String[] args){
    if(args==null||!java.util.Arrays.asList(args).contains("field-test-controls")){
      super.dump(prefix,fd,out,args);return;
    }
    if(resumed)dumpDemoControls(this,out,R.id.test_dialogue,R.id.test_fixed_text,R.id.test_local_weather,
        R.id.lens_preview,R.id.lens_expand,R.id.display_mode,R.id.question_mode,R.id.lens_submit,R.id.open_movies);
  }
  static void dumpDemoControls(android.app.Activity host,java.io.PrintWriter out,int... ids){
    if(!host.hasWindowFocus()||!LensAccess.unlocked(host))return;
    float density=host.getResources().getDisplayMetrics().density;
    for(int id:ids){
      View target=host.findViewById(id);Rect rect=new Rect();
      if(target==null||!target.isEnabled()||!target.isShown()||!target.getLocalVisibleRect(rect)
          ||rect.height()<Math.round(36*density)||rect.width()<Math.round(42*density))continue;
      int[] at=new int[2];target.getLocationOnScreen(at);
      out.println("FieldControl "+host.getResources().getResourceEntryName(id)+" "+(at[0]+rect.centerX())+" "+(at[1]+rect.centerY()));
    }
  }
  boolean nativeMode(){return Assistant.nativeMode(this);}
  void talks(){startActivity(new Intent(this,TalkActivity.class));}
  int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
  LinearLayout box(boolean row){
    LinearLayout l=new LinearLayout(this);
    l.setOrientation(row?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
    if(row)l.setGravity(Gravity.CENTER_VERTICAL);
    return l;
  }
  void add(LinearLayout parent,View child,int top){
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
    p.topMargin=dp(top);parent.addView(child,p);
  }
  void cell(LinearLayout l,View child,float weight,int h,int gap){
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(weight==0?-2:0,h==0?-2:dp(h),weight);
    p.leftMargin=dp(gap);l.addView(child,p);
  }
  GradientDrawable bg(int color,int radius){
    GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
  }
  TextView label(String s,int size,int color,boolean bold){
    TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
    if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);t.setIncludeFontPadding(false);return t;
  }
  TextView button(String s,int color,int fill,Runnable fn){
    TextView t=label(s,15,color,true);t.setPadding(dp(7),dp(10),dp(7),dp(10));
    t.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x3478fa9e),bg(fill,13),bg(Color.WHITE,13)));t.setGravity(Gravity.CENTER);t.setMinHeight(dp(48));
    t.setFocusable(true);t.setOnClickListener(v->fn.run());return t;
  }
  void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
  void alert(String s,String detail){new AlertDialog.Builder(this).setTitle(s).setMessage(detail).setPositiveButton("知道了",null).show();}
  LinearLayout panel(LinearLayout parent,int margin){
    LinearLayout card=box(false);card.setPadding(dp(16),dp(15),dp(16),dp(15));card.setBackground(bg(PANEL,20));
    add(parent,card,margin);return card;
  }
  TextView desc(String s){TextView t=label(s,15,SUB,false);t.setLineSpacing(dp(3),1);return t;}
  TextView primary(String s,Runnable action){TextView t=button(s,BG,MINT,action);t.setTextSize(17);t.setMinHeight(dp(54));return t;}
  void enable(TextView t,boolean on){t.setEnabled(on);t.setAlpha(on?1f:.45f);}
  String pauseSummary(){
    int s=Assistant.pauseSeconds(this);
    return (s==4?"緊湊 4 秒":s==9?"寬鬆 9 秒":s==12?"長考 12 秒":"標準 6 秒");
  }
  void choosePauseSeconds(){
    int current=Assistant.pauseSeconds(this),selected=1;
    for(int i=0;i<PAUSE_SECONDS.length;i++)if(PAUSE_SECONDS[i]==current)selected=i;
    new AlertDialog.Builder(this).setTitle("語音停頓與收音等待")
      .setSingleChoiceItems(PAUSE_LABELS,selected,(d,which)->{
        int sec=PAUSE_SECONDS[which];
        prefs.edit().putInt("pauseSeconds",sec).apply();
        d.dismiss();change(mode);
        toast("已設為 "+pauseSummary()+(sec>=9?"（鋪陳句將自動等候下一段）":""));
      }).setNegativeButton("取消",null).show();
  }
  private boolean pendingCopyLink;
  private void copyLinkWhenFocused(){
    if(!pendingCopyLink||isFinishing()||isDestroyed())return;
    if(!hasWindowFocus())return;
    pendingCopyLink=false;
    try{LinkService.copy(this);toast("已自動填入全部設定並複製 Spare 連線碼");}catch(Exception ignored){}
  }
  private boolean consumeProvisioningFile(){
    java.io.File dir=getExternalFilesDir(null);
    if(dir==null)return false;
    java.io.File f=new java.io.File(dir,"provision.json");
    if(!f.isFile())return false;
    byte[] raw=null;
    byte[] keyBytes=null;
    try{
      long len=f.length();
      if(len<=0||len>16384)return false;
      raw=new byte[(int)len];
      try(java.io.FileInputStream in=new java.io.FileInputStream(f)){
        int off=0;
        while(off<raw.length){int n=in.read(raw,off,raw.length-off);if(n<=0)break;off+=n;}
      }
      JSONObject cfg=new JSONObject(new String(raw,StandardCharsets.UTF_8));
      boolean wasRunning=LinkService.running();
      if(wasRunning)LinkService.pause(this);
      String rk=cfg.optString("routesKey","").trim();
      if(!rk.isEmpty()){
        keyBytes=rk.getBytes(StandardCharsets.US_ASCII);
        Vault.saveRoutes(this,keyBytes);
      }
      SharedPreferences.Editor ed=prefs.edit();
      String[] wKeys={"workshop.field","workshop.translate","workshop.record","workshop.turn","workshop.caption","workshop.talk"};
      String[] jKeys={"workshopField","workshopTranslate","workshopRecord","workshopTurn","workshopCaption","workshopTalk"};
      boolean hasWorkshop=false;
      String[] candidate=new String[wKeys.length];
      for(int i=0;i<wKeys.length;i++){
        candidate[i]=cfg.has(jKeys[i])?cfg.optString(jKeys[i],"").trim():prefs.getString(wKeys[i],"");
        if(cfg.has(jKeys[i]))hasWorkshop=true;
      }
      if(hasWorkshop){
        new WorkshopApps(candidate[0],candidate[4],candidate[3],candidate[5],candidate[1],candidate[2]);
        for(int i=0;i<wKeys.length;i++)ed.putString(wKeys[i],candidate[i]);
      }
      if(cfg.has("pauseSeconds"))ed.putInt("pauseSeconds",cfg.optInt("pauseSeconds",9));
      if(cfg.has("directNav"))ed.putBoolean("directNav",cfg.optBoolean("directNav",true));
      if(cfg.optBoolean("voiceRecord",false)){
        ed.putBoolean("capture.voice.enabled.v1",true);
      }
      boolean wantStart=cfg.optBoolean("startLink",wasRunning);
      if(wantStart)ed.putBoolean("enabled",true);
      ed.commit();
      if(cfg.optBoolean("copyLink",false)){
        pendingCopyLink=true;
        if(hasWindowFocus())copyLinkWhenFocused();
      }
      if(wantStart&&Actions.permission(this)){
        if(wasRunning){
          Context app=getApplicationContext();
          LinkService.main.postDelayed(()->{if(Actions.permission(app))LinkService.start(app);},320);
        }else{
          LinkService.start(this);
        }
      }
      return true;
    }catch(Exception ignored){
      return false;
    }finally{
      if(raw!=null)Arrays.fill(raw,(byte)0);
      if(keyBytes!=null)Arrays.fill(keyBytes,(byte)0);
      try{f.delete();}catch(Exception ignored){}
    }
  }
  @Override public void onCreate(Bundle b){
    super.onCreate(b);prefs=Assistant.prefs(this);
    consumeProvisioningFile();
    worker.execute(()->Assistant.prepare(getApplicationContext()));
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    scroll=new ScrollView(this);scroll.setBackgroundColor(BG);
    scroll.setOnApplyWindowInsetsListener((v,i)->{
      v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
    });
    scroll.setVerticalScrollBarEnabled(false);page=box(false);page.setPadding(dp(18),dp(8),dp(18),dp(32));scroll.addView(page);
    LinearLayout header=box(true);
    ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.glasses);mark.setContentDescription("隨行眼鏡連線");
    mark.setOnClickListener(v->change(4));header.addView(mark,new LinearLayout.LayoutParams(dp(52),dp(52)));
    LinearLayout title=box(false);add(title,label("隨行",23,INK,true),0);
    TextView brand=label("RayNeo iO  ·  "+appVersion(),13,MINT,true);brand.setLetterSpacing(.03f);add(title,brand,1);
    cell(header,title,1,0,10);
    signal=button("眼鏡連線",MINT,SEA,()->change(4));cell(header,signal,0,46,0);add(page,header,0);
    status=label("",13,SUB,false);status.setOnClickListener(v->change(4));add(page,status,4);
    menuOrder=prefs.getString(HomePanel.ORDER,"3201");
    menu=new Launcher(this,this::feature);add(page,menu,9);
    recorder=new HomeRecorder(this);
    tools=box(true);
    cell(tools,button("收看通知",MINT,PANEL,()->startActivity(new Intent(this,NoticeActivity.class))),1,44,0);
    cell(tools,button("自訂起始面板",MINT,PANEL,()->startActivity(new Intent(this,PanelActivity.class))),1,44,8);
    body=box(false);add(page,body,8);add(page,tools,12);setContentView(scroll);
    String launch=getIntent().getAction();
    int first=Intent.ACTION_MAIN.equals(launch)?HomePanel.initial(prefs.getInt(HomePanel.START,3)):3;
    change("glasses".equals(launch)?4:"navigation".equals(launch)?2:first==2?2:3);
    if(b==null){
      if("interpreter".equals(launch)||first==0)feature(0);
      else if(first==1)feature(1);
    }
  }
  @Override protected void onNewIntent(Intent i){
    super.onNewIntent(i);setIntent(i);if("glasses".equals(i.getAction()))change(4);
    else if("navigation".equals(i.getAction()))change(2);
    else if("interpreter".equals(i.getAction()))startActivity(new Intent(this,InterpretActivity.class));
  }
  @Override protected void onResume(){
    super.onResume();resumed=true;Actions.visible=true;LinkService.ui=updates;
    boolean provisioned=consumeProvisioningFile();
    updateVoiceEntry();
    String order=prefs.getString(HomePanel.ORDER,"3201");
    if(!order.equals(menuOrder)){
      int index=page.indexOfChild(menu);
      ViewGroup.LayoutParams old=menu.getLayoutParams();
      page.removeView(menu);menu=new Launcher(this,this::feature);page.addView(menu,index,old);menuOrder=order;
      if(mode==3)scroll.post(()->scroll.scrollTo(0,0));
    }
    if(provisioned){
      change(mode);
      if(pendingCopyLink)scroll.postDelayed(this::copyLinkWhenFocused,250);
      return;
    }
    menu.focus(mode);
    if(prefs.getBoolean("enabled",false)&&!LinkService.running()&&Actions.permission(this))LinkService.start(this);
    refresh();
    if(pendingCopyLink)scroll.postDelayed(this::copyLinkWhenFocused,250);
  }
  @Override protected void onPause(){
    wakeGrantUntil=0;
    recorder.pause();
    if(LinkService.ui==updates)LinkService.ui=null;
    clearVoiceEntry();Actions.visible=false;resumed=false;super.onPause();
  }
  @Override protected void onDestroy(){
    if(deck!=null)deck.destroy();
    if(task!=null)task.cancel();
    if(routeTest!=null)routeTest.cancel();
    worker.shutdownNow();if(tts!=null){tts.stop();tts.shutdown();}super.onDestroy();
  }
  @Override public void onBackPressed(){
    if(mode!=3){change(3);return;}super.onBackPressed();
  }
  void hideKeyboard(){
    if(input!=null)getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
  }
  void feature(int n){
    if(n==0){startActivity(new Intent(this,InterpretActivity.class));return;}
    if(n==1){startActivity(CaptureActivity.open(this,true,false));return;}
    change(n);
  }
  void change(int n){
    hideKeyboard();
    saveDraft();if(deck!=null)deck.destroy();deck=null;
    if(n!=3||!nativeMode())displayOnly=false;
    input=null;geminiPrompt=null;geminiState=null;readerState=null;dayTitle=null;
    readinessSummary=null;voiceRecordToggle=null;
    mode=n;menu.focus(n);body.removeAllViews();
    quick=wakeButton=wakeHint=null;menu.setVisibility(n<4?View.VISIBLE:View.GONE);tools.setVisibility(n==3?View.VISIBLE:View.GONE);
    if(n>=4)add(body,button(n==4?"‹    回到首頁":"‹    眼鏡與連線",MINT,PANEL,()->change(n==4?3:4)),0);
    if(n<4)editor();else if(n==4)glasses();else settings();
    enteringNavigation=n==2;
    updateVoiceEntry();
    refresh();scroll.post(()->scroll.scrollTo(0,0));
  }
  int target(){return Assistant.option(this,"target",1);}
  int travel(){return Assistant.option(this,"travel",0);}
  int listen(){return Assistant.option(this,"listen",0);}
  void conversationControls(){
    LinearLayout top=box(true);
    dayTitle=label("",17,INK,true);cell(top,dayTitle,1,0,0);
    TextView archive=button("7 天紀錄   ›",MINT,Color.TRANSPARENT,this::talks);
    archive.setTextSize(14);archive.setContentDescription("最近 7 天對話　·　交接 /new");
    cell(top,archive,0,48,0);add(body,top,0);
    deck=new LensDeck(this,body);
    if(displayOnly)return;
    quick=primary("用眼鏡問 Gemini",()->{
      if(!hasWindowFocus()||!resumed)return;
      if(!LinkService.live()){change(4);return;}
      if(!LensAccess.connected()){accessSettings();return;}
      toast(TalkTile.start(this));
    });
    add(body,quick,12);
    TextView hint=label("這個按鈕開啟小視窗。全螢幕請在眼鏡開「隨行」，雙擊表冠一次，答完自動續聽（24 小時內自動延續對話，可直接說「導航到…」「跳錄音」「字幕翻譯」）。",14,SUB,false);
    hint.setLineSpacing(dp(2),1);add(body,hint,9);
  }
  void switchEditor(boolean direct){
    if(active>=0||input==null||mode!=3||displayOnly==direct)return;
    saveDraft();hideKeyboard();displayOnly=direct;input=null;change(3);
    input.requestFocus();input.post(()->{
      if(input!=null&&resumed)scroll.smoothScrollTo(0,body.getTop()+((View)input.getParent()).getTop()-dp(16));
    });
  }
  void saveDraft(){
    if(input==null||mode>=4)return;
    if(displayOnly&&mode==3)displayDraft=input.getText().toString();
    else drafts[mode]=input.getText().toString();
  }
  boolean phoneFirst(){
    return phoneTurn>LinkService.lensTurn&&!answers[3].isEmpty();
  }
  void forgetAnswer(){
    answeredQuestion=answers[3]="";phoneTurn=replyTicket=0;
    if(deck!=null&&!displayOnly)deck.forgetAnswer();
  }
  void checkReaderReset(){
    long generation=LinkService.previewReset;
    if(seenReset==generation)return;
    seenReset=generation;directTicket=0;
    // Forget the submitted text too, but never delete a new, unsent draft.
    if(!answeredQuestion.isEmpty()){
      if(Command.clean(drafts[3]).equals(answeredQuestion))drafts[3]="";
      if(input!=null&&mode==3&&!displayOnly&&Command.clean(input.getText().toString()).equals(answeredQuestion))input.setText("");
    }
    forgetAnswer();
  }
  void composerTabs(LinearLayout row){
    for(int i=0;i<2;i++){
      final boolean direct=i==1,focus=displayOnly==direct;
      TextView t=button(direct?"只投文字":"問 Gemini",focus?MINT:SUB,focus?SEA:PANEL,()->switchEditor(direct));
      t.setId(direct?R.id.display_mode:R.id.question_mode);
      t.setSelected(focus);cell(row,t,1,46,i==0?0:5);
    }
  }
  void projectToLens(String question,String text,boolean automatic){
    if(text==null||text.trim().isEmpty()){toast("請先輸入文字");return;}
    String code=LinkService.project(question,text);
    if("queued".equals(code)){
      if(!automatic&&mode==3&&displayOnly)directTicket=LinkService.displayTicket();
      else if(!answers[3].isEmpty()&&text.equals(answers[3])){
        replyTicket=LinkService.displayTicket();phoneTurn=SystemClock.elapsedRealtimeNanos();
      }
      if(deck!=null&&(!automatic||!displayOnly))deck.projected(question,text);
      if(resumed&&!automatic)toast("已排入投放，請開啟眼鏡上的「隨行」");
      if(resumed&&deck!=null)scroll.smoothScrollTo(0,0);
    }else if(!automatic&&resumed){
      switch(code){
        case "unconfigured":toast("先在「眼鏡連線」設定全螢幕小程式 ID");break;
        case "wait":toast("上一頁剛送出，請稍等一秒");break;
        case "locked":toast("請先解鎖 Pixel");break;
        case "busy":toast("眼鏡正在使用其他功能，請稍後再投放");break;
        case "offline":toast("請先連接眼鏡");break;
        case "length":toast("內容太長，請分段投放");break;
        default:toast("無法投放這一頁");
      }
    }
    refresh();
  }
  void editor(){
    boolean chat=mode==3&&nativeMode();
    if(chat)conversationControls();
    if(mode==3)wakeControls();
    if(mode==0){
      add(body,primary("眼鏡即時翻譯    ›",()->startActivity(new Intent(this,InterpretActivity.class))),0);
      add(body,desc("要聽對方持續說話，開啟「連續字幕」並在 Spare 啟動眼鏡收音。對話中說「字幕翻譯」則使用逐段聽寫。"),8);
    }
    if(mode==1){
      TextView capture=primary("錄音與即時筆記    ›",()->startActivity(CaptureActivity.open(this,true,false)));
      add(body,capture,0);
      add(body,desc("啟用聲控後，對話時說「開始錄音」或「跳錄音」即可直接切換鏡片錄音畫面。只想留文字可說「開始即時筆記」。"),8);
    }
    LinearLayout card=panel(body,mode==3&&nativeMode()?12:0),row=box(true);
    if(chat)composerTabs(row);
    else {
    cell(row,label(mode==0?"單句翻譯":nativeMode()&&mode==3?"手機提問":TITLES[mode],18,INK,true),1,0,0);
    cell(row,label(mode==1?"只存本機":mode==2?"Google Maps":nativeMode()?(mode==0?"Gemini":"Pixel 9"):Vault.present(this)?Assistant.selected(this).label:"待設定",13,MINT,true),0,0,4);
    }
    add(card,row,0);
    if(mode==0||mode==2){
      LinearLayout chips=box(true);
      String[] choices=mode==0?NAMES:TRAVEL;
      if(mode==0)cell(chips,label("譯成",14,SUB,false),0,0,0);
      for(int j=0;j<4;j++){
        int i=j;boolean sel=i==(mode==0?target():travel());
        TextView chip=button(choices[i],sel?MINT:SUB,sel?SEA:PANEL,()->{
          prefs.edit().putInt(mode==0?"target":"travel",i).apply();change(mode);
        });
        chip.setTextSize(14);chip.setPadding(dp(2),0,dp(2),0);
        cell(chips,chip,mode==2&&i==2?1.55f:1,44,3);
      }
      add(card,chips,11);
    }
    input=new EditText(this);input.setTextColor(INK);input.setHintTextColor(SUB);input.setTextSize(21);
    input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(mode==2?180:2000)});
    input.setGravity(Gravity.TOP);input.setMinLines(mode==2||mode==3?2:3);input.setMaxLines(displayOnly?4:7);
    input.setBackgroundColor(Color.TRANSPARENT);input.setPadding(dp(2),dp(12),dp(2),dp(8));
    input.setText(displayOnly?displayDraft:drafts[mode]);input.setSelection(input.length());
    input.setHint(displayOnly?"貼上或輸入要顯示的文字":HINTS[mode]);input.setSaveEnabled(false);
    if(chat){
      input.setId(R.id.lens_composer);input.setTextSize(19);
      if(displayOnly)input.addTextChangedListener(new TextWatcher(){
        public void beforeTextChanged(CharSequence v,int a,int b,int c){}
        public void onTextChanged(CharSequence v,int a,int b,int c){}
        public void afterTextChanged(Editable v){if(deck!=null&&displayOnly){directTicket=0;deck.editing();}}
      });
    }
    add(card,input,7);
    LinearLayout controls=box(true);
    voiceButton=button(mode==3?"手機收音":mode==2?"說目的地":"語音輸入",MINT,SEA,this::speak);
    cell(controls,voiceButton,1,46,0);
    cell(controls,button(NAMES[listen()]+"  ▾",SUB,PANEL,this::chooseVoice),.74f,46,4);
    TextView clear=button("清除",SUB,PANEL,()->{
      input.setText("");
      if(!displayOnly){if(mode==3)forgetAnswer();else answers[mode]="";}
      refresh();
    });
    clear.setId(R.id.lens_clear);cell(controls,clear,0,46,4);
    add(card,controls,5);go=primary(SUBMIT[mode],this::submit);go.setId(R.id.lens_submit);add(body,go,12);
    String hint=mode==3?"戴上眼鏡，長按語音鍵後直接提問。也可以直接說「導航到台北車站」、「跳錄音」或「字幕翻譯」。":
      mode==0?"單句翻譯會交給"+Assistant.provider(this)+"。要聽對方連續說話，請選「眼鏡即時翻譯」中的「連續字幕」。":
      mode==1?"單則筆記可說「記筆記，明天帶兩顆電池」。這裡只存文字。":
      walkMode()?"在眼鏡「隨行」對話中直接說「導航到台北車站」或「跳導航」，鏡片會直接切換至導航畫面並自動開始步行指引。":"可以直接說「導航到台北車站」。將在手機開啟 Google 地圖，鏡片專屬導航畫面請在下方設定 Google 路線金鑰。";
    if(mode==3&&nativeMode()){
      hint=displayOnly?"直接分頁顯示，不送給 Gemini。請先在眼鏡開啟「隨行」。":"24 小時內跨午夜自動接續同一對話串。對話中直接說「導航到台北車站」、「跳錄音」或「字幕翻譯」即可切換畫面。";
    }
    add(body,desc(hint),11);
    if(nativeMode()&&!displayOnly&&(mode==3||mode==0)){
      geminiPrompt=button("",MINT,SEA,this::accessSettings);add(body,geminiPrompt,10);
    }
    output=label("",20,INK,false);output.setTextIsSelectable(true);output.setLineSpacing(dp(3),1);
    output.setBackground(bg(SEA,16));output.setPadding(dp(16),dp(15),dp(16),dp(15));add(body,output,15);
    LinearLayout extras=box(true);say=button("朗讀",MINT,PANEL,()->speakOut(answers[mode]));
    project=button("投到鏡片",MINT,PANEL,()->projectToLens(mode==3?answeredQuestion:"",answers[mode],false));
    cell(extras,say,1,46,0);cell(extras,project,1.4f,46,8);add(body,extras,8);
    history=box(false);add(body,history,10);
    if(mode==3&&!chat)latestView();
    if(chat&&!displayOnly&&phoneFirst())deck.result(answeredQuestion,answers[3]);
    if(mode==2)navigationPanel();
  }
  void navigationPanel(){
    walkStatus=button("查看目前步行路線",MINT,SEA,()->startActivity(WalkActivity.open(this,"")));
    add(body,walkStatus,0);
    LinearLayout card=panel(body,0);
    LinearLayout row=box(true);
    cell(row,label("隨行導航",19,INK,true),1,0,0);
    cell(row,label("RayNeo iO",13,MINT,true),0,0,6);add(card,row,0);
    arrows=new MapPreview(this);add(card,arrows,11);
    arrowsState=desc("");add(card,arrowsState,9);
    arrowsDemo=button("播放 40 秒示範",MINT,SEA,()->{
      if(MapLens.demoActive()){MapLens.endDemo();return;}
      if(!MapLens.demo())toast("請先連上眼鏡並結束目前行程。");
    });
    add(card,arrowsDemo,12);
    add(body,desc("在「隨行」對話中直接說「導航到台北車站」，鏡片會立即切入導航畫面並自動開始步行指引；中途可隨時說「改去…」或「結束導航」。"),9);
    add(body,desc("示範為虛構行程。請在靜止時測試，勿在駕駛時使用眼鏡導航。"),6);
    if(!WalkService.precise(this))add(body,button("設定步行定位權限",INK,PANEL,this::locationPermission),8);
    if(!Vault.routesPresent(this))add(body,button("設定 Google 路線金鑰",MINT,SEA,()->editKey(true)),8);
  }
  boolean walkMode(){return mode==2&&travel()==0&&Vault.routesPresent(this);}
  void locationPermission(){
    if(WalkService.precise(this)){toast("已允許使用精確位置");return;}
    requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION,android.Manifest.permission.ACCESS_FINE_LOCATION},47);
  }
  void refreshNavigation(){
    walkStatus.setVisibility(WalkService.active!=null?View.VISIBLE:View.GONE);
    NavStep step=MapLens.step();
    boolean demo=MapLens.demoActive(),open=MapLens.activeDisplay();
    arrows.update(step,demo);
    arrowsState.setText(!LinkService.live()?"請先接上眼鏡，讓 Spare 留在背景。":
        !open?"在眼鏡開啟「隨行」或「隨行導航」。":
        demo?"鏡片已連線，正在播放示範。":step==null?"鏡片已連線，等待路線。":"鏡片已連線，持續顯示下一步。");
    arrowsDemo.setText(demo?"停止示範":"播放 40 秒示範");
    enable(arrowsDemo,LinkService.live()&&!MapLens.navigating());
  }
  void latestView(){
    latest=desc("");latest.setTextIsSelectable(true);latest.setBackground(bg(PANEL,16));latest.setPadding(dp(15),dp(12),dp(15),dp(12));add(body,latest,12);
  }
  String buildReadinessText(){
    boolean chatOk=!nativeMode()||LensAccess.connected();
    boolean navKey=Vault.routesPresent(this),navGps=WalkService.precise(this);
    boolean recOk=VoiceRecording.enabled(this)&&CaptureService.permission(this);
    return (chatOk?"✓  24hr 連續對話：已就緒":"!  24hr 連續對話：請開啟下方「Gemini 文字顯示」無障礙權限")
      +"\n"+(navKey&&navGps?"✓  對話跳導航：已就緒（說「導航到…」直切鏡片導航）":
        !navKey?"!  對話跳導航：請設定 Google Routes API 金鑰":"!  對話跳導航：請允許精確位置權限")
      +"\n"+(recOk?"✓  對話跳錄音：已就緒（說「跳錄音 / 開始錄音」直切錄音頁）":"!  對話跳錄音：請點下方按鈕啟用眼鏡聲控錄音")
      +"\n眼鏡收音　·　選「連續字幕」聽對方說話。說「字幕翻譯」可逐段聽寫。";
  }
  void toggleVoiceRecordQuick(){
    if(!resumed||!hasWindowFocus()||!LensAccess.unlocked(this)||CaptureService.active()!=null)return;
    if(VoiceRecording.enabled(this)){
      VoiceRecording.enable(this,false);toast("已關閉眼鏡聲控錄音");refresh();return;
    }
    if(!VoiceRecording.notification(this)){
      toast("請先允許隨行通知權限，方便隨時從通知停止錄音。");return;
    }
    new AlertDialog.Builder(this).setTitle("允許眼鏡口令啟動手機錄音？")
      .setMessage("請先取得在場者同意。啟用後，在眼鏡對話中說「開始錄音」或「跳錄音」，Pixel 麥克風會立即收音並切換鏡片至錄音畫面。\n\n說「停止錄音」、單擊鏡片表冠或按手機通知即可停止。聲音和逐字稿加密保存在手機。")
      .setNegativeButton("取消",null)
      .setPositiveButton("啟用聲控錄音",(d,w)->{
        if(!CaptureService.permission(this)){
          requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},49);
        }else{
          toast(VoiceRecording.enable(this,true)?"已啟用！對話時可說「跳錄音」或「開始錄音」":"未啟用，請檢查通知與麥克風權限");
          refresh();
        }
      }).show();
  }
  void refresh(){
    if(signal==null||isFinishing()||isDestroyed())return;
    recorder.refresh();
    if(wakeButton!=null){
      boolean activeWake=WakeService.active();
      wakeButton.setText(activeWake?"關閉 Hello RayNeo 手機待命":"開啟 Hello RayNeo 手機待命");
      wakeButton.setTextColor(activeWake?0xffffc5bd:MINT);
      String wake=WakeService.status.isEmpty()?"眼鏡首頁請說「Hey RayNeo」（說完停半秒等提示再講話）；若開啟手機待命請說「Hello RayNeo」，兩者分工不搶麥。":WakeService.status;
      wakeHint.setText(wake+"\n語音停頓等待："+pauseSummary()+"（可在眼鏡連線或設定調整）。超長段落也可說「先聽我說」與「說完了」。");
    }
    if(readinessSummary!=null)readinessSummary.setText(buildReadinessText());
    if(voiceRecordToggle!=null){
      boolean on=VoiceRecording.enabled(this)&&CaptureService.permission(this);
      voiceRecordToggle.setText(on?"眼鏡聲控錄音　·　已啟用":"一鍵啟用「對話跳錄音」聲控權限");
    }
    checkReaderReset();
    boolean live=LinkService.live(),running=LinkService.running(),key=Vault.present(this);
    signal.setText(live?"●  通道已連線":running?"等候連線":"連接眼鏡");
    signal.setTextSize(14);signal.setTextColor(MINT);signal.setBackground(bg(live?0xff102c1c:SEA,26));
    status.setVisibility(live&&mode==3?View.GONE:View.VISIBLE);
    status.setText((nativeMode()?"Gemini · Pixel":key?"MiniMax 已設定":"MiniMax 待設定")+"   ·   "+LinkService.status());
    if(geminiPrompt!=null){
      geminiPrompt.setText("設定 Gemini 文字顯示");
      geminiPrompt.setVisibility(LensAccess.connected()?View.GONE:View.VISIBLE);
    }
    if(quick!=null){
      quick.setText(!live?"設定眼鏡連線":!LensAccess.connected()?"設定 Gemini 文字顯示":LinkService.busy?"等待回答…":"用眼鏡問 Gemini");
      enable(quick,active<0&&!LinkService.busy);
    }
    if(dayTitle!=null){
      String title=DayBook.currentTitle(this);
      dayTitle.setText(title.isEmpty()?"24 小時連續對話":title);
      deck.follow();
    }
    if(geminiState!=null)geminiState.setText(geminiStatus());
    if(mode==4)refreshGlasses();
    if(mode==2)refreshNavigation();
    if((mode==3&&deck==null)||mode==4){
      boolean has=!LinkService.lastQuestion.isEmpty();
      latest.setVisibility(has?View.VISIBLE:View.GONE);
      if(has)latest.setText("你說\n"+LinkService.lastQuestion+"\n\n隨行\n"+(LinkService.busy?"處理中…":LinkService.lastResult));
    }
    if(mode>=4)return;
    enable(go,active<0);enable(voiceButton,active<0);
    go.setText(active==mode?"處理中…":displayOnly?"投到鏡片":walkMode()?"規劃 Google 步行路線":SUBMIT[mode]);
    boolean has=!displayOnly&&!answers[mode].isEmpty();
    output.setText(answers[mode]);output.setVisibility(has?View.VISIBLE:View.GONE);
    ((View)say.getParent()).setVisibility(has&&mode!=1?View.VISIBLE:View.GONE);
    enable(project,live);say.setVisibility(nativeMode()?View.GONE:View.VISIBLE);
    if(mode==1)showNotes();
  }
  void chooseVoice(){
    new AlertDialog.Builder(this).setTitle("手機辨識語言").setSingleChoiceItems(NAMES,listen(),(d,n)->{
      prefs.edit().putInt("listen",n).apply();d.dismiss();change(mode);
    }).show();
  }
  void speak(){
    WakeService.pause(30000);
    voiceMode=mode;voiceDirect=displayOnly;
    Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
      .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      .putExtra(RecognizerIntent.EXTRA_LANGUAGE,SPEECH[listen()]).putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
      .putExtra(RecognizerIntent.EXTRA_PROMPT,mode==3&&!displayOnly?"說完會直接送出問題或執行口令":"說完後可編輯，再按下確認");
    try{startActivityForResult(i,7);}catch(ActivityNotFoundException e){alert("找不到辨識服務","請使用文字輸入，或在手機啟用語音服務。");}
  }
  @Override protected void onActivityResult(int code,int result,Intent data){
    super.onActivityResult(code,result,data);
    if(code==8){toast(result==RESULT_OK?"已完成配件授權":"維持原本的連線方式");change(4);return;}
    if(code!=7||result!=RESULT_OK||data==null)return;
    List<String> words=data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
    if(words==null||words.isEmpty())return;
    if(mode!=voiceMode)change(voiceMode);
    String transcript=listen()==0?Taiwan.spoken(words.get(0)):words.get(0);
    if(mode==3&&displayOnly!=voiceDirect)return;
    if(mode==3&&!displayOnly){input.setText(transcript);input.post(()->{if(resumed&&mode==3&&!displayOnly)submit();});}
    else if(mode==2){
      Command route=Assistant.parse(this,transcript);
      if(route.kind==Command.Kind.WALK_HOME){toast("請直接說地點或地址");return;}
      input.setText(route.kind==Command.Kind.ROUTE?route.value:VoiceRoute.barePlace(transcript));
      input.setSelection(input.length());
    }else input.append((input.length()==0?"":" ")+transcript);
  }
  void submit(){
    if(active>=0)return;
    if(mode==3&&displayOnly){hideKeyboard();projectToLens("",input.getText().toString(),false);return;}
    String s=Command.clean(input.getText().toString());
    if(s.isEmpty()){toast("請先輸入內容");return;}
    hideKeyboard();
    int m=mode;
    Command cmd=m==0?new Command(Command.Kind.TRANSLATE,s,Command.LANGS[target()]):
      m==1?new Command(Command.Kind.NOTE,s):m==2?new Command(Command.Kind.ROUTE,s,Command.MODES[travel()]):Assistant.parse(this,s);
    if(m==3&&cmd.kind==Command.Kind.WALK_HOME){
      change(2);toast("可在眼鏡直接說地點，或點「說目的地」");return;
    }
    if(cmd.kind==Command.Kind.ASK||cmd.kind==Command.Kind.TRANSLATE){
      if(nativeMode()&&!LensAccess.connected()){accessSettings();return;}
      if(!nativeMode()&&!Vault.present(this)){editKey();return;}
    }
    Assistant a=new Assistant();task=a;active=m;answers[m]="";refresh();
    worker.execute(()->{
      AgentServer.Reply result=a.run(getApplicationContext(),cmd,false);
      runOnUiThread(()->{
        if(isDestroyed())return;
        checkReaderReset();
        task=null;active=-1;answers[m]=result.text;
        if(m==3){
          answeredQuestion=s;replyTicket=0;phoneTurn=SystemClock.elapsedRealtimeNanos();
          if(deck!=null&&!displayOnly)deck.result(s,result.text);
        }
        if(cmd.kind==Command.Kind.NOTE&&"check".equals(result.icon)){
          drafts[m]="";if(m==mode&&input.getText().toString().trim().equals(s))input.setText("");
        }
        boolean model=cmd.kind==Command.Kind.TRANSLATE||cmd.kind==Command.Kind.ASK;
        if(model&&result.icon.isEmpty()&&(resumed||nativeMode())){
          if(!nativeMode()&&prefs.getBoolean("tts",false))speakOut(result.text);
          if(LinkService.live()&&prefs.getBoolean("mirror",true))projectToLens(prefs.getBoolean("captions",true)?s:"",result.text,true);
        }
        refresh();
        if(m==mode&&resumed&&deck!=null)scroll.smoothScrollTo(0,0);
        else if(m==mode&&resumed)output.post(()->scroll.smoothScrollTo(0,Math.max(0,body.getTop()+output.getBottom()-scroll.getHeight()+dp(100))));
      });
    });
  }
  void speakOut(String s){
    if(s.isEmpty())return;
    if(tts==null){
      pendingTts=s;tts=new TextToSpeech(this,code->runOnUiThread(()->{
        if(isDestroyed())return;
        if(code!=TextToSpeech.SUCCESS){toast("手機語音服務無法使用");return;}
        String pending=pendingTts;pendingTts=null;if(resumed&&pending!=null)speakOut(pending);
      }));return;
    }
    if(tts.isSpeaking()){tts.stop();return;}
    Locale locale=mode==0?new Locale[]{Locale.TAIWAN,Locale.US,Locale.JAPAN,Locale.KOREA}[target()]:Locale.TAIWAN;
    if(tts.setLanguage(locale)<0){toast("手機還沒有這個語言的聲音");return;}
    tts.speak(Command.clip(s,3900),TextToSpeech.QUEUE_FLUSH,null,"field");
  }

  void wakeControls(){
    wakeButton=button("",MINT,SEA,this::toggleWake);add(body,wakeButton,10);
    wakeHint=desc("");add(body,wakeHint,6);
  }
  void toggleWake(){
    if(WakeService.active()){wakeGrantUntil=0;WakeService.end();refresh();return;}
    if(!LinkService.live()){toast("請先接上眼鏡，確認 Spare 第三方 Agent 正在連線。");return;}
    if(!WakeService.notification(this)){toast("請先允許隨行的通知和本機喚醒停止按鈕。");return;}
    if(CaptureService.active()!=null||GlassPad.active()||Interpretation.active()){
      toast("請先結束目前的收音或翻譯。");return;
    }
    new AlertDialog.Builder(this).setTitle("用 Pixel 等待 Hello / Hey RayNeo？")
      .setMessage("手機麥克風將持續等候口令，包含螢幕關閉時。辨識只在本機進行，不儲存或上傳待命聲音。會增加耗電，也可能因相近發音誤喚醒。\n\n請保持手機解鎖。說完「Hello RayNeo」或「Hey RayNeo」停一下，等眼鏡顯示「請說」才說指令。後續聽寫由 Spare 處理。鎖定時不會送出喚醒。\n\n從常駐通知或此按鈕可隨時關閉。要保存錄音，請另啟用「眼鏡聲控錄音」。")
      .setNegativeButton("取消",null)
      .setPositiveButton("開始待命",(d,w)->{
        if(!CaptureService.permission(this)){
          requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},48);
        }else armWake();
      }).show();
  }
  private void armWake(){
    wakeGrantUntil=SystemClock.elapsedRealtime()+5000;
    scroll.postDelayed(this::beginWake,220);
  }
  private void beginWake(){
    if(wakeGrantUntil>SystemClock.elapsedRealtime()&&resumed&&hasWindowFocus()&&!isFinishing()&&!isDestroyed()){
      wakeGrantUntil=0;WakeService.begin(this);
    }
  }
  @Override public void onWindowFocusChanged(boolean focus){
    super.onWindowFocusChanged(focus);if(focus){beginWake();copyLinkWhenFocused();}
  }
  void glasses(){
    LinearLayout card=panel(body,0);
    LinearLayout row=box(true);
    ImageView glyph=new ImageView(this);glyph.setImageResource(R.drawable.glasses);glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    row.addView(glyph,new LinearLayout.LayoutParams(dp(54),dp(54)));
    LinearLayout names=box(false);marker=label("RayNeo iO",18,INK,true);add(names,marker,0);
    add(names,label((Build.MODEL.length()>18?"這支手機":Build.MODEL)+"   ·   "+Assistant.provider(this)+"   ·   "+appVersion(),13,MINT,true),3);cell(row,names,1,0,12);add(card,row,0);
    readerState=label("",16,MINT,true);add(card,readerState,12);
    details=desc("");add(card,details,7);
    LinearLayout checkCard=panel(body,10);
    add(checkCard,label("核心語音功能自檢",17,INK,true),0);
    readinessSummary=desc(buildReadinessText());add(checkCard,readinessSummary,8);
    if(!Vault.routesPresent(this))add(checkCard,button("設定 Google Routes 金鑰（啟用鏡片導航畫面）",MINT,SEA,()->editKey(true)),10);
    else if(!WalkService.precise(this))add(checkCard,button("允許精確位置權限（啟用鏡片導航畫面）",MINT,SEA,this::locationPermission),10);
    voiceRecordToggle=button("",MINT,SEA,this::toggleVoiceRecordQuick);
    add(checkCard,voiceRecordToggle,8);
    wakeControls();
    add(body,button("語音停頓等待    ·    "+pauseSummary(),MINT,SEA,this::choosePauseSeconds),10);
    add(body,button("鏡片錄影    ·    MOV 與 MP4",MINT,SEA,()->startActivity(new Intent(this,FilmActivity.class))),8);
    add(body,button("設定眼鏡小程式 ID",MINT,SEA,this::workshopSettings),8);
    add(body,button("進階設定",INK,PANEL,()->change(5)),8);
    add(body,button("加入「隨行對話」快速設定",MINT,SEA,()->TalkTile.request(this)),8);
    if(nativeMode())geminiControls(body);
    latestView();
    add(body,label("連線與原生語音框",16,SUB,true),20);
    linkAction=primary("啟動眼鏡連線",()->{if(LinkService.running()){LinkService.pause(this);return;}connect();});add(body,linkAction,10);
    askOnGlasses=button("喚起 Spare 原生語音框　·　小視窗",INK,PANEL,()->{
      String code=LinkService.requestGlassesMic();
      toast("queued".equals(code)?"看到鏡片提示後請說話":"請等 10 秒再試，或長按眼鏡語音鍵。");
    });add(body,askOnGlasses,10);
    testLink=button("送測試文字到鏡片",MINT,SEA,()->send(Build.MODEL+" 眼鏡連線測試 · "+appVersion()));add(body,testLink,10);
    if(!nativeMode()&&Vault.present(this))add(body,button("測試 Agent 與 MiniMax",MINT,SEA,this::checkModel),9);
    add(body,button("第一次設定  ·  複製連線資料",INK,PANEL,this::setup),13);
    add(body,button(Actions.associated(this)?"背景開啟地圖與 App  ·  已授權":"背景開啟地圖與 App",INK,PANEL,this::associate),9);
    add(body,desc(nativeMode()?"Spare 在背景負責收音和顯示。Gemini 需要在解鎖的 Pixel 上顯示對話頁。":"Spare 在背景負責收音和顯示。「隨行」直接連 MiniMax，出門使用手機網路即可。"),12);
  }
  void refreshGlasses(){
    boolean running=LinkService.running(),live=LinkService.live();
    try{
      BluetoothDevice d=Actions.glasses(this);
      marker.setText(d!=null?d.getName():"RayNeo iO");
    }catch(SecurityException ignored){marker.setText("RayNeo iO");}
    long contact=LinkService.lastReaderContact();
    boolean contacted=contact>0&&Talk.within24h(contact,System.currentTimeMillis());
    readerState.setText("隨行　·　"+(contacted?"上次連入 "+android.text.format.DateFormat.format("HH:mm",contact):"全螢幕"));
    String text=running?(live?(contacted?"雙擊開始。24 小時內自動續聊，對話中可直接說「導航到…」「跳錄音」「字幕翻譯」。":
      "在眼鏡應用列表選「隨行」，單擊打開。雙擊表冠，看見「請說」再開口。"):LinkService.handshakeAt>0?
      "Spare 已連到本機。等待眼鏡通道開啟，請確認眼鏡已連線，並允許 Agent 主動推送。":
      "正在等 Spare 接回手機。首次設定才需要複製下方連線資料。"):
      "請在下方啟動眼鏡連線。";
    if(!LinkService.issue.isEmpty())text=LinkService.issue;
    else if("read".equals(LinkService.displayState()))text="隨行已收到眼鏡小程式的回報。可轉動表冠翻頁。";
    else if("queued".equals(LinkService.displayState()))text="等待小程式讀取，請在鏡片開「隨行」。";
    else if(live&&"event_sent".equals(LinkService.event))text="已送到 Spare，請確認鏡片上的提示。";
    else if(LinkService.busy)text="已收到語音，處理中…";
    if(prefs.getString("workshop.field","").isEmpty()){
      readerState.setText("Spare 原生語音框");
      if(live&&LinkService.issue.isEmpty()&&!LinkService.busy&&!"event_sent".equals(LinkService.event))
        text="長按眼鏡語音鍵說「測試連線」。全螢幕功能請先安裝自己的工坊小程式，再設定 ID。";
    }
    details.setText(text);linkAction.setText(running?"暫停眼鏡連線":"啟動眼鏡連線");
    linkAction.setTextColor(running?SUB:BG);linkAction.setBackground(bg(running?PANEL:MINT,12));
    askOnGlasses.setVisibility(live?View.VISIBLE:View.GONE);enable(askOnGlasses,!LinkService.busy);
    enable(testLink,live);
  }
  void send(String text){
    String r=LinkService.send(text);
    if("queued".equals(r)){toast("已排入鏡片通道");return;}
    toast("wait".equals(r)?"請等 10 秒再試。":"尚未接上眼鏡通道，請到「眼鏡」檢查。");
  }
  void connect(){
    ArrayList<String> needs=new ArrayList<>();
    if(!Actions.permission(this))needs.add(android.Manifest.permission.BLUETOOTH_CONNECT);
    if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)needs.add(android.Manifest.permission.POST_NOTIFICATIONS);
    if(needs.isEmpty())LinkService.start(this);else requestPermissions(needs.toArray(new String[0]),5);
  }
  @Override public void onRequestPermissionsResult(int req,String[] permissions,int[] results){
    super.onRequestPermissionsResult(req,permissions,results);
    if(req==49){
      if(CaptureService.permission(this)){
        toast(VoiceRecording.enable(this,true)?"已啟用！對話時可說「跳錄音」或「開始錄音」":"請確認手機已解鎖並允許通知");
      }else toast("未授予麥克風權限，無法啟用聲控錄音。");
      refresh();return;
    }
    if(req==48){
      if(CaptureService.permission(this)){armWake();}
      else toast("沒有啟用喚醒。眼鏡仍可用原本的按鍵。");
      return;
    }
    if(req==47){change(mode);toast(WalkService.precise(this)?"已允許精確位置，尚未開始定位。":"未授予精確位置。");return;}
    if(req==5){
      if(Actions.permission(this))LinkService.start(this);
      else alert("尚未允許附近裝置","請到 Android 的「隨行 → 權限」允許附近裝置，再回來啟動。");
    }
  }
  void workshopSettings(){
    if(LinkService.running()){
      new AlertDialog.Builder(this).setTitle("先暫停眼鏡連線")
        .setMessage("更換小程式會結束目前的鏡片連線。請先結束對話、字幕與鏡片錄影。原有配對和連線資料會保留。")
        .setNegativeButton("取消",null)
        .setPositiveButton("暫停並設定",(d,n)->{
          if(LinkService.busy||LensFilm.active()){toast("請先結束問答或鏡片錄影");return;}
          LinkService.pause(this);showWorkshopSettings();
        }).show();
      return;
    }
    showWorkshopSettings();
  }
  private void showWorkshopSettings(){
    String[] keys={"workshop.field","workshop.translate","workshop.record","workshop.turn","workshop.caption","workshop.talk"};
    String[] labels={"隨行 · 全螢幕對話","隨行翻譯 · 點開即翻雙語字幕","隨行錄音 · 點開即錄持續收音","隨行導航 · 獨立步行版","隨行字幕 · 搭配原生字幕","隨行對話 · 舊版選用"};
    String[] slugs={"field","translate","record","turn","caption","talk"};
    EditText[] fields=new EditText[keys.length];
    ScrollView view=new ScrollView(this);
    LinearLayout form=box(false);form.setBackgroundColor(PANEL);form.setPadding(dp(20),dp(16),dp(20),dp(20));
    view.addView(form);
    add(form,desc("已填好任一個工坊 ID（例如 dev.你的代號.field）時，點下方按鈕即可免打字一鍵補齊「隨行翻譯」與「隨行錄音」ID。"),0);
    add(form,button("免打字  ·  一鍵帶入同代號「隨行翻譯／隨行錄音」ID",MINT,SEA,()->{
      String prefix="";
      for(EditText f:fields){
        if(f==null)continue;
        String v=f.getText().toString().trim();
        if(v.matches("dev\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")&&!v.startsWith("dev.fixture.")){
          prefix=v.substring(0,v.lastIndexOf('.')+1);break;
        }
      }
      if(prefix.isEmpty()){toast("請先填入至少一個你的工坊 ID（如 dev.代號.field）");return;}
      if(fields[1].getText().toString().trim().isEmpty())fields[1].setText(prefix+"translate");
      if(fields[2].getText().toString().trim().isEmpty())fields[2].setText(prefix+"record");
      toast("已自動帶入 "+prefix+"translate 與 "+prefix+"record");
    }),10);
    add(form,label("只填信任的小程式 ID。請勿貼上網址、連線資料或金鑰。",14,MINT,true),8);
    for(int i=0;i<keys.length;i++){
      add(form,label(labels[i],15,INK,true),16);
      EditText e=fields[i]=new EditText(this);
      e.setSingleLine(true);e.setTextColor(INK);e.setTextSize(16);e.setHintTextColor(SUB);
      e.setHint("貼上 "+slugs[i]+" 專案的 id");e.setContentDescription(labels[i]+" ID");
      e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
      e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
      e.setImeOptions((i==keys.length-1?EditorInfo.IME_ACTION_DONE:EditorInfo.IME_ACTION_NEXT)
        |EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
      e.setText(prefs.getString(keys[i],""));e.setBackground(bg(BG,10));
      e.setPadding(dp(12),dp(11),dp(12),dp(11));add(form,e,6);
    }
    TextView warning=label("",14,0xffffbfa3,true);
    warning.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);add(form,warning,10);
    AlertDialog dialog=new AlertDialog.Builder(this).setTitle("眼鏡小程式 ID").setView(view)
      .setPositiveButton("儲存",null).setNegativeButton("取消",null).create();
    dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
      if(LinkService.running()){toast("請先暫停眼鏡連線");return;}
      String[] ids=new String[keys.length];
      for(int i=0;i<keys.length;i++)ids[i]=fields[i].getText().toString().trim();
      try{
        for(String id:ids){
          if(!id.isEmpty()&&(!id.matches("dev\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")||id.startsWith("dev.fixture.")))
            throw new IllegalArgumentException();
        }
        new WorkshopApps(ids[0],ids[4],ids[3],ids[5],ids[1],ids[2]);
      }
      catch(IllegalArgumentException invalid){
        warning.setText("請核對 app.json 的 id，移除範例、網址、空格或重複 ID。");
        view.post(()->view.fullScroll(View.FOCUS_DOWN));return;
      }
      SharedPreferences.Editor save=prefs.edit();
      for(int i=0;i<keys.length;i++)save.putString(keys[i],ids[i]);
      save.apply();dialog.dismiss();change(4);
      toast("已儲存，請按「啟動眼鏡連線」");
    }));
    dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    dialog.show();
  }
  void setup(){
    new AlertDialog.Builder(this).setTitle("只需設定一次").setMessage(
      "1　開啟隨行的眼鏡連線，按下面的「複製」。\n\n2　在 Spare 的「我的 → 開發者 → 第三方 Agent」貼上整行，測試連線。\n\n3　開啟「由 Agent 直接回答」與「允許 Agent 主動推送」。回到隨行，按「送測試文字到鏡片」。\n\n"+AgentServer.BASE+"\n連線資料只限這支手機，請勿分享。")
      .setPositiveButton("複製",(d,n)->{try{LinkService.copy(this);toast("已複製手機內部連線資料");}catch(Exception e){toast("複製失敗");}})
      .setNegativeButton("取消",null).show();
  }
  @SuppressWarnings("deprecation")
  void associate(){
    if(Actions.associated(this)){alert("配件已授權","手機解鎖時會嘗試直接開啟地圖或指定的 App。若 Android 限制背景啟動，請點隨行通知。");return;}
    BluetoothDevice g=Actions.glasses(this);
    CompanionDeviceManager m=getSystemService(CompanionDeviceManager.class);
    if(g==null||m==null){alert("尚未找到 RayNeo iO","請先允許附近裝置，並確認手機已配對一副 RayNeo iO。仍可透過隨行通知開啟 App。");return;}
    new AlertDialog.Builder(this).setTitle("讓 Android 辨識這副配件")
      .setMessage("Android 會請你確認已配對的 RayNeo iO。授權後，手機解鎖時可嘗試從背景開啟地圖等 App。鎖屏時請點通知。")
      .setPositiveButton("繼續",(d,n)->{
        try{
          AssociationRequest req=new AssociationRequest.Builder().setSingleDevice(true)
            .addDeviceFilter(new BluetoothDeviceFilter.Builder().setAddress(g.getAddress()).build()).build();
          m.associate(req,new CompanionDeviceManager.Callback(){
            public void onDeviceFound(IntentSender sender){showPicker(sender);}
            public void onAssociationPending(IntentSender sender){showPicker(sender);}
            public void onFailure(CharSequence msg){toast("未完成配件授權，仍可使用通知");}
          },new Handler(Looper.getMainLooper()));
        }catch(RuntimeException e){toast("手機暫時無法設定，仍可使用通知");}
      }).setNegativeButton("取消",null).show();
  }
  void showPicker(IntentSender sender){
    if(!resumed||isDestroyed())return;
    try{startIntentSenderForResult(sender,8,null,0,0,0);}catch(Exception e){toast("無法開啟系統配件設定");}
  }
  String geminiStatus(){
    if(!LensAccess.connected())return "尚未開啟。請在 Android 無障礙設定選擇「隨行 · Gemini 文字顯示」。";
    if(Gemini.savingError)return "對話已連接，本機紀錄儲存異常。請查看最近 7 天對話。";
    if(Gemini.busy())return "Gemini 正在回應，請保持解鎖。";
    if(LensAccess.last.matches("today_missing|no_today|title_failed"))return LensAccess.problem(LensAccess.last);
    String title=DayBook.currentTitle(this);
    if(!title.isEmpty())return "24 小時內自動接續「"+title+"」。雙擊開始，停頓可補充，答完自動續聽。";
    if("same_chat_ok".equals(LensAccess.test)||"weather_ok".equals(LensAccess.test))return "已通過三輪測試，Gemini 在同一對話接著回答。";
    if("handoff_ok".equals(LensAccess.test))return "已通過兩輪測試，第二輪使用問答摘錄。";
    if(!"none".equals(LensAccess.test))return "測試未完成。請確認手機上的 Gemini 已可正常使用。";
    return "24 小時跨午夜自動延續同一對話串，第一題會自動建立。請保持 Pixel 解鎖。";
  }
  void accessSettings(){
    new AlertDialog.Builder(this).setTitle("將 Gemini 文字送到眼鏡")
      .setMessage("Android 無障礙權限可讀取畫面並代為操作。隨行只在你發問或要求找回對話且手機解鎖時，填入問題、傳送、讀取對應回答。它會替自己的對話加上日期標題，從 Gemini 側欄比對該名稱，並在 24 小時內自動接續上一輪。\n\n新對話可帶入最近的問答摘錄。問答和單句翻譯由 Google 帳戶處理，眼鏡即時翻譯由 Pixel 離線處理，隨行在手機加密保留 7 天問答，翻譯、筆記與導航不加入這份紀錄。可隨時回到 Android 無障礙設定停用。\n\n選取「隨行 · Gemini 文字顯示」並閱讀系統提示。")
      .setPositiveButton("開啟無障礙設定",(d,n)->{
        try{startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));}
        catch(ActivityNotFoundException e){toast("請從 Android 設定開啟無障礙功能");}
      }).setNegativeButton("取消",null).show();
  }
  void geminiControls(LinearLayout parent){
    LinearLayout card=panel(parent,14);
    add(card,label("Gemini 文字顯示",18,INK,true),0);
    geminiState=desc(geminiStatus());add(card,geminiState,9);
    if(!LensAccess.connected())add(card,button("設定 Gemini 文字顯示",MINT,SEA,this::accessSettings),11);
    TextView recover=button("找回 24 小時內對話",MINT,SEA,()->{
      if(!LensAccess.connected()){accessSettings();return;}
      if(Gemini.busy()||LinkService.busy||active>=0){toast("請等目前的回答完成");return;}
      worker.execute(()->Gemini.resume(getApplicationContext()));
    });
    recover.setId(R.id.recover_today);add(card,recover,10);
    add(card,button("最近 7 天對話　·　交接 /new",INK,PANEL,this::talks),4);
    if(LensAccess.connected())add(card,button("管理無障礙權限",SUB,PANEL,this::accessSettings),4);
    if(mode==4){
      TextView test=button("測試連續對話",MINT,SEA,this::testGemini);
      test.setId(R.id.test_dialogue);add(card,test,4);
      testChoices=box(false);
      add(testChoices,desc("在 Gemini 的「隨行 · 測試」對話連問三句，依 Google 帳戶設定處理。測試不讀取日常問答，也不加入七天紀錄。"),6);
      TextView text=button("文字測試",MINT,SEA,()->runProbe(false));
      text.setId(R.id.test_fixed_text);add(testChoices,text,8);
      add(testChoices,desc("先問「鏡片收到」，再問前兩字和後兩字。"),4);
      TextView weather=button("天氣測試",MINT,SEA,()->runProbe(true));
      weather.setId(R.id.test_local_weather);add(testChoices,weather,8);
      add(testChoices,desc("先問札幌雪況，再追問城市和島名。"),4);
      add(testChoices,button("收起測試",SUB,PANEL,()->testChoices.setVisibility(View.GONE)),4);
      testChoices.setVisibility(View.GONE);add(card,testChoices,2);
    }
  }
  void testGemini(){
    if(!LensAccess.connected()){accessSettings();return;}
    if(Gemini.busy()||LinkService.busy||active>=0){toast("請等目前的回答完成");return;}
    if(testChoices==null)return;
    boolean reveal=testChoices.getVisibility()!=View.VISIBLE;
    testChoices.setVisibility(reveal?View.VISIBLE:View.GONE);
    if(reveal)testChoices.post(()->{
      Rect area=new Rect(0,0,testChoices.getWidth(),testChoices.getHeight());
      testChoices.requestRectangleOnScreen(area,true);
    });
  }
  void runProbe(boolean weather){
    if(!hasWindowFocus()||!resumed||!LensAccess.unlocked(this)||mode!=4||
        testChoices==null||!testChoices.isShown())return;
    if(Gemini.busy()||LinkService.busy||active>=0){toast("請等目前的回答完成");return;}
    if(!LensAccess.connected()){accessSettings();return;}
    testChoices.setVisibility(View.GONE);
    worker.execute(()->Gemini.verify(getApplicationContext(),weather));
  }
  void pickProvider(){
    if(LinkService.busy||Gemini.busy()||active>=0){toast("請等這次回答完成");return;}
    boolean google=nativeMode();
    new AlertDialog.Builder(this).setTitle(google?"改用 MiniMax API？":"改用 Pixel Gemini？")
      .setMessage(google?"之後的問答與單句翻譯會使用手機上的 MiniMax 金鑰，可能產生費用。Gemini 對話紀錄不會轉送。":"問答與單句翻譯透過 Pixel 原生 Gemini，需解鎖手機並啟用文字顯示權限。不會自動切回 MiniMax。")
      .setPositiveButton("確認切換",(d,n)->{
        if(LinkService.busy||Gemini.busy()||active>=0)return;
        prefs.edit().putBoolean("apiMode",google).apply();LinkService.clearReader();change(5);
      }).setNegativeButton("取消",null).show();
  }
  void settings(){
    LinearLayout card=panel(body,12);
    add(card,button("單句翻譯",MINT,SEA,()->change(0)),0);
    add(card,button("單則文字筆記",MINT,SEA,()->change(1)),8);
    boolean key=Vault.present(this);
    if(nativeMode()){
      add(card,label("Pixel 的 Gemini",19,INK,true),12);
      add(card,desc("使用原生 Gemini 對話。24 小時內跨午夜自動接續，問答不需要 API 金鑰，不自動切換服務。"),7);
      geminiControls(body);
    }else{
    Model current=Assistant.selected(this);
    add(card,label("MiniMax 預設模型",19,INK,true),12);
    LinearLayout models=box(true);
    for(Model model:Model.values()){
      boolean selected=model==current;
      TextView choice=button((selected?"✓  ":"")+model.label,selected?BG:SUB,selected?MINT:SEA,()->{
        if(model==current)return;
        if(active!=-1||LinkService.busy){toast("請等這次回答完成再切換");return;}
        prefs.edit().putString("model",model.id).apply();
        change(5);toast("問答和單句翻譯已切換到 "+model.label);
      });
      choice.setSelected(selected);
      choice.setContentDescription("MiniMax "+model.label+(selected?"，已選取":""));
      cell(models,choice,model==Model.FLASH?1.5f:1,48,model==Model.FLASH?0:8);
    }
    add(card,models,12);
    add(card,desc(current.hint+"手機和眼鏡共用。"),10);
    add(card,desc(key?"金鑰已加密存在這支手機。":"設定金鑰後即可提問與單句翻譯。"),5);
    add(card,button(key?"更換 API 金鑰":"設定 API 金鑰",MINT,SEA,this::editKey),13);
    if(key)add(card,button("測試 MiniMax 連線",INK,PANEL,this::checkModel),4);
    }
    add(body,button("語音停頓等待    ·    "+pauseSummary(),MINT,SEA,this::choosePauseSeconds),12);
    add(body,desc("調整全螢幕「隨行」的句中停頓等待（4～12 秒）。選 9 秒或 12 秒時，Spare 原生小框遇到短句鋪陳也會自動續聽下一句。"),6);
    toggle("對話中說目的地直接切換導航畫面","directNav",true);
    add(body,desc("開啟時，對話中說「導航到台北車站」會立即切換鏡片至導航畫面並自動開始指引；關閉時需先口頭說「確認規劃」與「開始步行」。"),0);
    toggle("Spare 原生框顯示原句","captions",true);
    add(body,desc("全螢幕「隨行」會分頁保留原句。回答不會被原句擋住，轉動表冠就能回看。"),0);
    if(!nativeMode())toggle("手機自動朗讀回答","tts",false);
    toggle("手機問答同步到鏡片","mirror",true);
    LinearLayout routes=panel(body,15);
    boolean hasGoogle=Vault.routesPresent(this);
    add(routes,label("Google Maps",16,Color.WHITE,false),0);
    add(routes,desc(hasGoogle?"步行路線金鑰已加密。只在規劃、重算或手動測試時連線。":"加入只限 Routes API 和本 App 簽章的金鑰，即可規劃鏡片步行路線。"),7);
    add(routes,button(hasGoogle?"更換路線金鑰":"設定路線金鑰",MINT,SEA,()->editKey(true)),10);
    add(routes,button(WalkService.precise(this)?"精確位置  ·  使用期間已允許":"設定步行定位權限",INK,PANEL,this::locationPermission),6);
    if(hasGoogle)add(routes,button("測試 Google 步行路線",INK,PANEL,this::checkRoutes),4);
    if(hasGoogle)add(routes,button("移除路線金鑰",SUB,PANEL,()->new AlertDialog.Builder(this).setTitle("移除 Google 路線金鑰？")
      .setMessage("將停止步行導航。配對、問答和筆記會保留。").setPositiveButton("移除",(d,n)->{
        try{WalkService.end();Vault.removeRoutes(this);change(mode);}catch(Exception e){toast("無法移除金鑰");}
      }).setNegativeButton("取消",null).show()),4);
    add(body,desc("眼鏡語音由 Spare 辨識。筆記留在本機，步行規劃會把起點和目的地交給 Google Maps。"),10);
    add(body,button(nativeMode()?"切換至 MiniMax API":"切換至 Pixel Gemini",SUB,PANEL,this::pickProvider),12);
    add(body,button("語音口令與可用 App",INK,PANEL,()->alert("跟眼鏡說",Command.help()+"\n\n支援 Gemini、Google 地圖、相機、行事曆、時鐘、YouTube 和 LINE。只會開啟 App。")),14);
    add(body,button("關於隨行與授權",INK,PANEL,()->alert("隨行 "+appVersion()+" · 個人非商業使用","沿用 Spare io 開源啟動器與圖示，改為四個自訂入口，加入繁體中文、眼鏡圖案與 Android 快速設定。\n\n繁體轉換使用 OpenCC 1.4.2 字典。手機離線聽寫採 Vosk 0.3.75、中文模型 0.22 和英文喚醒模型 0.15（Apache 2.0）。日英翻譯採 OPUS-MT 與 ONNX Runtime。\n\nRequired Notice: Copyright (c) 2026 Technologie Spare inc. (https://spare.cool)\nPolyForm Noncommercial 1.0.0\nhttps://polyformproject.org/licenses/noncommercial/1.0.0/")),8);
    if(key&&!nativeMode())add(body,button("移除 MiniMax 金鑰",SUB,BG,()->new AlertDialog.Builder(this).setTitle("移除這支手機上的金鑰？")
      .setMessage("筆記與眼鏡配對會保留。").setPositiveButton("移除",(d,n)->{
        try{Vault.remove(this);change(5);}catch(Exception e){toast("移除失敗");}
      }).setNegativeButton("取消",null).show()),10);
  }
  void toggle(String text,String name,boolean initial){
    Switch toggle=new Switch(this);toggle.setText(text);toggle.setTextSize(16);toggle.setTextColor(INK);
    toggle.setMinHeight(dp(50));toggle.setChecked(prefs.getBoolean(name,initial));
    toggle.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean(name,on).apply());add(body,toggle,8);
  }
  GoogleRoutes routeTest;
  void checkRoutes(){
    if(active!=-1||WalkService.active!=null){toast("請先結束目前工作或步行行程");return;}
    new AlertDialog.Builder(this).setTitle("測試 Google 步行路線")
      .setMessage("台北 101 至台北世貿一館\n\n使用兩個公開地標，不讀取你的位置，也不會開始導航。測試會使用一次 Google Routes API。")
      .setPositiveButton("測試路線",(d,n)->{
        if(active!=-1||WalkService.active!=null||!resumed)return;
        active=5;toast("正在測試步行路線…");
        GoogleRoutes probe=new GoogleRoutes();routeTest=probe;
        worker.execute(()->{
          String outcome;
          try{
            WalkRoute route=probe.plan(getApplicationContext(),new WalkRoute.Point(25.03301,121.56448),"台北市信義區信義路五段5號");
            outcome="步行路線測試成功\n"+route.steps.size()+" 段路線   ·   "+route.turns()+" 段有方向指示\n"+route.summary()+
              "\n\n"+WalkActivity.WARNING+(route.warnings.isEmpty()?"":"\n"+route.warnings);
          }catch(GoogleRoutes.Problem e){outcome="未完成測試\n"+e.getMessage()+"\n"+e.code;}
          String message=outcome;
          runOnUiThread(()->{
            active=-1;routeTest=null;
            if(resumed&&!isDestroyed()){refresh();alert("Google Maps",message);}
          });
        });
      }).setNegativeButton("取消",null).show();
  }
  void checkModel(){
    if(nativeMode()){testGemini();return;}
    if(active!=-1){toast("請等上一個問題完成");return;}
    Model selected=Assistant.selected(this);
    active=5;toast("正在連線…");
    worker.execute(()->{
      long start=SystemClock.elapsedRealtime();
      long[] first={-1};
      ModelStream.Sink clock=part->{
        if(first[0]<0&&!part.trim().isEmpty())first[0]=SystemClock.elapsedRealtime()-start;
      };
      boolean agent=LinkService.running();
      AgentServer.Reply r=agent?LinkService.check(clock):new Assistant().run(getApplicationContext(),new Command(Command.Kind.ASK,AgentServer.CHECK_TEXT),false,clock);
      long total=SystemClock.elapsedRealtime()-start;
      String timing="alert".equals(r.icon)?"":"\n\n"+(first[0]<0?"":"首段文字 "+first[0]+" ms\n")+"完整回答 "+total+" ms";
      String path=agent?"本機 Agent ⇄ MiniMax":"Pixel ⇄ MiniMax";
      runOnUiThread(()->{active=-1;if(resumed&&!isDestroyed()){refresh();alert("MiniMax "+selected.label,r.text+timing+"\n"+path);}});
    });
  }
  void editKey(){editKey(false);}
  void editKey(boolean google){
    EditText key=new EditText(this);key.setSingleLine();key.setHint("貼上 API 金鑰");
    key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
    key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);key.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    AlertDialog dialog=new AlertDialog.Builder(this).setTitle(google?"Google Routes API 金鑰":"MiniMax API 金鑰")
      .setMessage(google?"請填入已啟用 Routes API 的金鑰（若設 Android 簽章限制，請確認包含目前 APK 簽章 SHA-1）。金鑰由 Android Keystore 加密保護，只連線至 routes.googleapis.com。":"由 Android Keystore 保護，連線至 api.minimax.io。").setView(key)
      .setPositiveButton("加密儲存",null).setNegativeButton("取消",null).create();
    dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);dialog.show();
    dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
      byte[] bytes=key.getText().toString().trim().getBytes(StandardCharsets.UTF_8);
      try{if(google)Vault.saveRoutes(this,bytes);else Vault.save(this,bytes);key.setText("");dialog.dismiss();change(mode);toast("已加密儲存");}
      catch(Exception e){key.setError("請確認金鑰格式");}finally{Arrays.fill(bytes,(byte)0);}
    });
  }
  void showNotes(){
    history.removeAllViews();
    try{
      JSONArray items=Assistant.notes(this);
      add(history,label(items.length()==0?"還沒有筆記":"手機筆記  ·  "+items.length()+" 則",16,SUB,true),0);
      SimpleDateFormat fmt=new SimpleDateFormat("MM/dd  HH:mm",Locale.TAIWAN);
      for(int i=0;i<Math.min(50,items.length());i++){
        JSONObject note=items.getJSONObject(i);LinearLayout card=panel(history,10),row=box(true);
        String name="glasses".equals(note.optString("origin"))?"眼鏡":"手機";
        cell(row,label(fmt.format(new Date(note.optLong("at")))+"   ·   "+name,14,SUB,false),1,0,0);
        cell(row,button("刪除",SUB,PANEL,()->new AlertDialog.Builder(this).setTitle("刪除這則筆記？")
          .setPositiveButton("刪除",(d,n)->{
            try{if(!Assistant.delete(this,note.optString("id")))toast("找不到這則筆記");showNotes();}
            catch(Exception e){toast("刪除失敗");}
          }).setNegativeButton("保留",null).show()),0,44,2);
        add(card,row,0);TextView t=label(Taiwan.spoken(note.optString("text")),18,INK,false);t.setTextIsSelectable(true);add(card,t,0);
        add(card,button("交給 Gemini 整理",MINT,SEA,()->NoteToGemini.review(this,note.optString("text"))),11);
      }
    }catch(Exception e){add(history,desc("筆記無法讀取。已保留原始資料。"),6);}
  }
}
