package com.dog3c.field;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** User-controlled offline recording, text-only notes and private playback. */
public final class CaptureActivity extends Activity {
  private static final int BG=0xff070d0a,IN=0xfff3faf6,DIM=0xffafc8ba,ACC=0xff79f7a2,
      TILE=0xff111e18,BTN=0xff193829,WARN=0xffffad9f,RED=0xff502523;
  private final ExecutorService jobs=Executors.newSingleThreadExecutor();
  private final ExecutorService player=Executors.newSingleThreadExecutor();
  private final AtomicInteger playId=new AtomicInteger();
  private int generation,offset;
  private final Handler main=new Handler(Looper.getMainLooper());
  private ScrollView scroll;
  private LinearLayout page,items;
  private TextView state,info,body,partial,notice,record,unlimited,textButton,stop,bar,play,voice;
  private long voiceTicket;
  private Level wave;
  private boolean selected,detail,hadSession,fromVoice,requestInFlight;
  private String playing="";
  boolean visible;
  private long requested;
  static Intent open(Context c,boolean sound,boolean fromVoice){
    return new Intent(c,CaptureActivity.class).putExtra("sound",sound).putExtra("voice",fromVoice)
      .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
  }
  int dp(int d){return Math.round(getResources().getDisplayMetrics().density*d);}
  GradientDrawable fill(int color,int radius){GradientDrawable b=new GradientDrawable();b.setColor(color);b.setCornerRadius(dp(radius));return b;}
  LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
  <T extends View>T add(LinearLayout parent,T v,int gap,int h){
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,h==0?-2:dp(h));p.topMargin=dp(gap);parent.addView(v,p);return v;
  }
  LinearLayout box(LinearLayout parent,int gap){
    LinearLayout l=column();l.setPadding(dp(16),dp(14),dp(16),dp(16));l.setBackground(fill(TILE,20));return add(parent,l,gap,0);
  }
  TextView line(LinearLayout parent,String s,int size,int color,boolean bold,int gap){
    TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);
    if(bold)v.setTypeface(Typeface.DEFAULT_BOLD);
    v.setLineSpacing(dp(2),1);v.setIncludeFontPadding(false);return add(parent,v,gap,0);
  }
  TextView button(LinearLayout l,String label,int bg,int fg,Runnable fn){
    TextView b=line(l,label,16,fg,true,10);
    b.setBackground(fill(bg,14));b.setPadding(dp(10),dp(10),dp(10),dp(10));
    b.setMinHeight(dp(49));b.setGravity(Gravity.CENTER);b.setFocusable(true);b.setOnClickListener(v->fn.run());return b;
  }
  private final class Level extends View {
    private final int[] values=new int[50];
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    Level(){super(CaptureActivity.this);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    void push(int n){System.arraycopy(values,1,values,0,values.length-1);values[values.length-1]=n;invalidate();}
    void reset(){Arrays.fill(values,0);invalidate();}
    @Override protected void onDraw(Canvas c){
      float w=(float)getWidth()/values.length,y=getHeight()/2f;
      for(int i=0;i<values.length;i++){
        float h=Math.max(dp(1),values[i]*y/100f);paint.setColor(values[i]==0?0xff416251:ACC);
        c.drawRoundRect(w*i+w*.17f,y-h,w*i+w*.74f,y+h,dp(2),dp(2),paint);
      }
    }
  }
  @Override protected void onCreate(Bundle b){
    super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    scroll=new ScrollView(this);scroll.setBackgroundColor(BG);
    scroll.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
    page=column();page.setPadding(dp(20),dp(12),dp(20),dp(34));scroll.addView(page);setContentView(scroll);
    receive(getIntent());home();
  }
  @Override public void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);detail=false;receive(i);home();}
  private void receive(Intent i){
    voiceTicket=i.getLongExtra(VoiceRecording.EXTRA,0);i.removeExtra(VoiceRecording.EXTRA);
    selected=i.getBooleanExtra("sound",true);fromVoice=i.getBooleanExtra("voice",false);
    if(fromVoice&&CaptureService.active()==null)CaptureService.invite();
    if(voiceTicket!=0){detail=false;main.post(this::acceptVoice);}
  }
  private void acceptVoice(){
    if(voiceTicket==0||!visible||!hasWindowFocus()||detail||requestInFlight)return;
    long once=voiceTicket;voiceTicket=0;
    VoiceRecording.accept(this,once);
  }
  @Override public void onWindowFocusChanged(boolean focused){
    super.onWindowFocusChanged(focused);if(focused)acceptVoice();
  }
  private void title(String t){
    TextView v=line(page,"‹   隨行     /     "+t,16,ACC,true,0);
    v.setMinHeight(dp(44));v.setGravity(Gravity.CENTER_VERTICAL);v.setOnClickListener(x->back());v.setFocusable(true);
  }
  private void home(){
    halt();detail=false;page.removeAllViews();title("錄音與即時筆記");
    LinearLayout card=box(page,12);
    info=line(card,"Pixel 麥克風     ·     中文離線辨識",14,ACC,true,0);
    state=line(card,"準備收音",26,IN,true,9);
    wave=add(card,new Level(),12,40);
    body=line(card,"",17,IN,false,12);partial=line(card,"",16,DIM,false,3);
    notice=line(page,"",14,DIM,false,12);
    if(selected){
      record=button(page,"開始錄音＋即時筆記",ACC,BG,()->start(true));
      textButton=button(page,"只做即時筆記，不存錄音",BTN,ACC,()->start(false));
    }else{
      textButton=button(page,"開始即時筆記，不存錄音",ACC,BG,()->start(false));
      record=button(page,"改用錄音＋即時筆記",BTN,ACC,()->start(true));
    }
    unlimited=button(page,"持續錄音至手動停止",BTN,ACC,()->start(true,true));
    voice=button(page,"啟用眼鏡聲控錄音",BTN,ACC,this::toggleVoice);
    stop=button(page,"停止並儲存",RED,WARN,()->{if(GlassPad.active())GlassPad.stop();else CaptureService.end();});
    bar=line(page,"我的紀錄",19,IN,true,24);items=add(page,column(),0,0);
    offset=0;list();scroll.post(()->scroll.scrollTo(0,0));refresh();
  }
  private void toggleVoice(){
    if(!visible||!hasWindowFocus()||requestInFlight||!LensAccess.unlocked(this)||CaptureService.active()!=null)return;
    if(VoiceRecording.enabled(this)){
      VoiceRecording.enable(this,false);CaptureService.last="已關閉聲控錄音。";refresh();return;
    }
    if(!VoiceRecording.notification(this)){
      Toast.makeText(this,"請先開啟隨行通知和錄音停止按鈕，方便隨時停止。",Toast.LENGTH_LONG).show();return;
    }
    new AlertDialog.Builder(this).setTitle("允許眼鏡口令啟動手機錄音？")
      .setMessage("請先取得在場者同意。眼鏡聽到「開始錄音」後，手機解鎖且隨行錄音頁能開啟時，Pixel 麥克風才會啟動。沒有聲紋驗證，其他人的口令也可能被辨認。\n\n「開始錄音」最長 30 分鐘。「開始持續錄音」會錄到你停止或空間不足，鎖屏後也會繼續。聲音和逐字稿加密存在手機。\n\n說「停止錄音」或按通知停止。啟用本身不會開始錄音。")
      .setNegativeButton("取消",null)
      .setPositiveButton("僅啟用聲控",(d,w)->{
        if(!CaptureService.permission(this)){
          requestInFlight=true;requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},43);
        }else enableVoice();
      }).show();
  }
  private void enableVoice(){
    CaptureService.last=VoiceRecording.enable(this,true)?"已啟用，尚未錄音。請對眼鏡說「開始錄音」。":"未啟用，請檢查手機解鎖、通知和麥克風權限。";
    refresh();
  }
  private void start(boolean audio){start(audio,false);}
  private void start(boolean audio,boolean continuous){
    if(Interpretation.active()){Toast.makeText(this,"請先結束眼鏡翻譯。",Toast.LENGTH_SHORT).show();return;}
    if(!visible||!hasWindowFocus()||requestInFlight||CaptureService.active()!=null||GlassPad.active())return;
    halt();selected=audio;
    if(!CaptureService.permission(this)){
      requestInFlight=true;
      requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},42);return;
    }
    try{
      CaptureService.start(this,audio,continuous);
      requested=SystemClock.elapsedRealtime();refresh();
      scroll.smoothScrollTo(0,0);
    }catch(RuntimeException e){CaptureService.last="請在解鎖後回到此頁重試。";requested=0;}
  }
  @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants){
    super.onRequestPermissionsResult(code,permissions,grants);
    if(code!=42&&code!=43)return;
    requestInFlight=false;
    if(code==43&&grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED){enableVoice();return;}
    CaptureService.last=grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED?
        "麥克風已授權。請再按一次開始。":"未授權麥克風，仍可使用眼鏡文字筆記。";
    if(!detail)refresh();
  }
  private static void write(TextView v,String s){if(!v.getText().toString().equals(s))v.setText(s);}
  private static String recent(String s){
    int first=Math.max(0,s.length()-124);
    if(first>0&&Character.isLowSurrogate(s.charAt(first)))first++;
    return first==0?s:"…"+s.substring(first);
  }
  private final Runnable tick=new Runnable(){public void run(){
    if(!visible)return;
    if(!detail)refresh();main.postDelayed(this,250);
  }};
  private void refresh(){
    if(detail||state==null)return;
    CaptureService s=CaptureService.active();
    String pad=GlassPad.status();
    boolean pending=s==null&&requested>0&&SystemClock.elapsedRealtime()-requested<1700;
    boolean active=s!=null||!pad.isEmpty();
    if(s!=null)requested=0;
    if(active!=hadSession){if(!active){offset=0;list();wave.reset();}hadSession=active;}
    record.setVisibility(active||pending?View.GONE:View.VISIBLE);
    unlimited.setVisibility(record.getVisibility());
    voice.setVisibility(record.getVisibility());
    write(voice,VoiceRecording.enabled(this)?"關閉眼鏡聲控錄音":"啟用眼鏡聲控錄音");
    textButton.setVisibility(active||pending?View.GONE:View.VISIBLE);
    stop.setVisibility(active?View.VISIBLE:View.GONE);
    items.setVisibility(active?View.GONE:View.VISIBLE);bar.setVisibility(items.getVisibility());
    wave.setVisibility(pad.isEmpty()?View.VISIBLE:View.GONE);
    write(info,pad.isEmpty()?"Pixel 麥克風     ·     中文離線辨識":"RayNeo iO     ·     Spare 聽寫");
    write(state,s!=null?s.head():!pad.isEmpty()?"即時筆記":pending?"正在啟動…":"尚未收音");
    write(body,s!=null?recent(s.finalLines()):!pad.isEmpty()?recent(pad):pending?"辨識模型正在準備。":
      CaptureService.last.isEmpty()?"說話時顯示逐字稿。停頓後分段儲存，回來可以再聽。":CaptureService.last);
    write(partial,s==null?"":recent(s.partial()));partial.setVisibility(partial.length()==0?View.GONE:View.VISIBLE);
    write(notice,!pad.isEmpty()?"眼鏡逐段聽寫，只留文字。說「結束筆記」或單擊表冠即可停止。":
       s!=null&&s.voiceControlled()?"說「停止錄音」或按通知停止。"+(s.ongoing()?"持續錄音至手動停止或空間不足。":"最長 30 分鐘。")+"鎖屏後仍會收音，內容加密留在手機。":
       s!=null?(s.ongoing()?"持續錄音，空間不足會自動停止。":s.saves()?"錄音與逐字稿，最長 30 分鐘。":"只有逐字稿，最長 30 分鐘。")+"加密保存在這支 Pixel，鎖屏後仍會收音，可從系統通知停止。":
       "請先取得在場者同意。預設 30 分鐘，選「持續錄音」可跨過 30 分鐘，鎖屏後繼續，每小時約 115 MB。紀錄只在手機加密保存。");
    if(s!=null){
      wave.push(s.level());
    }
  }
  private String date(Notebook.Book b){return new SimpleDateFormat("MM/dd  HH:mm",Locale.TAIWAN).format(new Date(b.at));}
  private void list(){
    int version=++generation;int index=offset;
    jobs.execute(()->{
      try{
        List<Notebook.Book> all=Notebook.get(this).list(index);
        runOnUiThread(()->{
          if(detail||isDestroyed()||version!=generation)return;
          items.removeAllViews();
          if(all.isEmpty()&&index==0)line(items,"錄音、手機逐字稿與眼鏡即時筆記會出現在這裡。",15,DIM,false,12);
          if(index>0)button(items,"上一頁",TILE,ACC,()->{offset-=12;list();});
          for(Notebook.Book b:all){
            LinearLayout row=box(items,10);
            line(row,date(b)+"    ·    "+b.source()+"    "+Notebook.clock(b.elapsed),14,ACC,true,0);
            line(row,b.snippet.isEmpty()?"尚無逐字稿":b.snippet,16,IN,false,8).setMaxLines(2);
            line(row,(b.done?"":"未正常結束  ·  ")+b.n+" 段文字"+(b.seconds>0?"  ·  可播放":"")+"     ›",14,DIM,false,8);
            row.setFocusable(true);row.setOnClickListener(v->{if(CaptureService.active()==null&&!GlassPad.active())show(b);});
          }
          if(all.size()==12)button(items,"下一頁",TILE,ACC,()->{offset+=12;list();});
        });
      }catch(Exception e){runOnUiThread(()->{if(!detail&&version==generation)write(bar,"無法讀取加密紀錄");});}
    });
  }
  private void show(Notebook.Book b){
    detail=true;int version=++generation;page.removeAllViews();title("我的紀錄");
    line(page,b.source(),24,IN,true,10);line(page,date(b)+"    ·    "+Notebook.clock(b.elapsed)+"    ·    "+b.n+" 段",15,DIM,false,8);
    if(b.seconds>0)play=button(page,"播放錄音",ACC,BG,()->{if(playing.equals(b.id))halt();else play(b);});
    TextView share=button(page,"交給 Gemini 整理",BTN,ACC,()->{});
    share.setVisibility(View.GONE);
    button(page,"刪除這則紀錄",RED,WARN,()->erase(b));
    line(page,"逐字稿",19,IN,true,19);
    TextView transcript=line(page,"正在讀取…",17,IN,false,12);transcript.setTextIsSelectable(true);
    transcript.setLineSpacing(dp(7),1);scroll.post(()->scroll.scrollTo(0,0));
    jobs.execute(()->{
      String value;
      try{value=Notebook.get(this).contents(b.id);}catch(Exception e){value="無法讀取這則紀錄。";}
      String result=value.isEmpty()?"沒有辨識到文字。":value;
      boolean ok=!value.trim().isEmpty()&&!"無法讀取這則紀錄。".equals(value);
      runOnUiThread(()->{
        if(!detail||version!=generation||isDestroyed())return;
        transcript.setText(result);
        if(ok){
          share.setVisibility(View.VISIBLE);
          share.setOnClickListener(v->{halt();NoteToGemini.review(this,result);});
        }
      });
    });
  }
  private void erase(Notebook.Book b){
    halt();
    new AlertDialog.Builder(this).setTitle("刪除這則紀錄？")
      .setMessage("將移除 "+date(b)+" 的逐字稿"+(b.seconds>0?"及錄音":"")+"，無法復原。")
      .setNegativeButton("保留",null).setPositiveButton("刪除", (d,w)->jobs.execute(()->{
        boolean removed;
        try{removed=Notebook.get(this).erase(b.id);}catch(Exception e){removed=false;}
        boolean ok=removed;
        runOnUiThread(()->{if(isDestroyed())return;if(ok)home();else Toast.makeText(this,"無法刪除，請確認已停止錄音",Toast.LENGTH_SHORT).show();});
      })).show();
  }
  private void halt(){
    playId.incrementAndGet();playing="";if(play!=null)play.setText("播放錄音");
  }
  private void play(Notebook.Book b){
    if(!visible||CaptureService.active()!=null||GlassPad.active())return;
    int id=playId.incrementAndGet();playing=b.id;play.setText("停止播放");
    player.execute(()->{
      AudioTrack t=null;boolean failed=false;
      try{
        int min=AudioTrack.getMinBufferSize(AudioPipe.RATE,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
        t=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
           .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setAudioFormat(new AudioFormat.Builder().setSampleRate(AudioPipe.RATE)
           .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
           .setBufferSizeInBytes(Math.max(min,8192)).setTransferMode(AudioTrack.MODE_STREAM).build();
        if(id!=playId.get())return;
        t.play();long frames=0;
        for(int i=0;i<b.seconds&&id==playId.get();i++){
          byte[] pcm=Notebook.get(this).sound(b.id,i);if(pcm==null)throw new IllegalStateException();
          final int seconds=i;
          runOnUiThread(()->{if(id==playId.get())play.setText("停止播放   "+Notebook.clock(seconds*1000L)+" / "+Notebook.clock(b.elapsed));});
          for(int pos=0;pos<pcm.length&&id==playId.get();){
            int n=t.write(pcm,pos,Math.min(3200,pcm.length-pos),AudioTrack.WRITE_BLOCKING);
            if(n<=0)throw new IllegalStateException();pos+=n;frames+=n/2;
          }
          Arrays.fill(pcm,(byte)0);
        }
        long until=SystemClock.elapsedRealtime()+2000;
        while(playId.get()==id&&Integer.compareUnsigned(t.getPlaybackHeadPosition(),(int)frames)<0&&SystemClock.elapsedRealtime()<until)SystemClock.sleep(30);
      }catch(Exception e){failed=true;}
      finally{
        if(t!=null){try{t.pause();t.flush();}catch(RuntimeException ignored){}t.release();}
        boolean bad=failed;
        runOnUiThread(()->{if(id==playId.get()){halt();if(bad)play.setText("播放中斷，點此重試");}});
      }
    });
  }
  private void back(){if(detail)home();else finish();}
  @Override public void onBackPressed(){back();}
  @Override public void onResume(){super.onResume();visible=true;Actions.visible=true;tick.run();acceptVoice();}
  @Override public void onPause(){
    if(voiceTicket!=0&&CaptureService.active()==null){VoiceRecording.fail(voiceTicket,"手機已離開錄音頁，沒有開始。");voiceTicket=0;}
    visible=false;Actions.visible=false;main.removeCallbacks(tick);halt();super.onPause();
  }
  @Override public void onDestroy(){if(fromVoice)CaptureService.dismiss();generation++;jobs.shutdown();player.shutdown();super.onDestroy();}
}
