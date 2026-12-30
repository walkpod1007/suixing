package com.dog3c.lensalpha;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** A share target, not an accessibility service. No device or media permissions. */
public final class ExportActivity extends Activity implements OverlayPlayer.Clock {
  private static final int BG=0xff0b100e,PANEL=0xff161e19,BUTTON=0xff27332d,ACC=0xff8af7ad,
      LIGHT=0xfff2faf4,DIM=0xffb1c2b6,INK=0xff052312;
  private static final int PICK=10,SAVE=11;
  private static final String MOV="video/quicktime";
  private static final AtomicBoolean cleaned=new AtomicBoolean();
  private final ExecutorService work=Executors.newSingleThreadExecutor();
  private final Handler main=new Handler(Looper.getMainLooper());
  private volatile boolean destroyed,cancelling;
  private volatile Thread conversionThread;
  private Uri input,album;
  private OverlayConverter.Result result;
  private boolean converting,saving,picking;
  private TextView label,detail,primary,secondary,export,alert,time,play,help;
  private TextView[] backdrops;
  private OverlayPlayer player;
  private SeekBar timeline;
  private ProgressBar progress;
  private LinearLayout film,actions;

  @Override protected void onCreate(Bundle state){
    super.onCreate(state);
    if(Build.VERSION.SDK_INT>=33)setRecentsScreenshotEnabled(false);
    getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
    // Only clean our own interrupted private exports, once per process.
    if(cleaned.compareAndSet(false,true)){
      File root=getCacheDir();
      work.execute(()->{
        File[] files=root.listFiles((f,n)->n.matches("(layers|overlay)-[0-9]+\\.(part|mov)"));
        if(files!=null)for(File f:files)if(f.isFile())f.delete();
      });
    }
    layout();
    if(Intent.ACTION_SEND.equals(getIntent().getAction())){
      Uri uri=null;
      try{
        Object item=getIntent().getParcelableExtra(Intent.EXTRA_STREAM);
        if(item instanceof Uri)uri=(Uri)item;
        if(uri==null&&getIntent().getClipData()!=null&&getIntent().getClipData().getItemCount()==1)
          uri=getIntent().getClipData().getItemAt(0).getUri();
      }catch(RuntimeException ignored){}
      select(uri);
    }else refresh();
  }
  private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
  private LinearLayout stack(boolean horizontal){
    LinearLayout box=new LinearLayout(this);
    box.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
    if(horizontal)box.setGravity(Gravity.CENTER_VERTICAL);
    return box;
  }
  private GradientDrawable shape(int color,int radius){
    GradientDrawable bg=new GradientDrawable();bg.setColor(color);bg.setCornerRadius(dp(radius));return bg;
  }
  private TextView text(String s,int size,int color,boolean bold){
    TextView view=new TextView(this);view.setText(s);view.setTextSize(size);view.setTextColor(color);
    view.setLineSpacing(dp(2),1);view.setIncludeFontPadding(false);
    if(bold)view.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
    return view;
  }
  private TextView button(String name,Runnable action){
    TextView b=text(name,15,LIGHT,true);b.setGravity(Gravity.CENTER);b.setFocusable(true);
    b.setMinHeight(dp(48));b.setPadding(dp(7),dp(8),dp(7),dp(8));b.setBackground(shape(BUTTON,13));
    b.setOnClickListener(v->{if(b.isEnabled())action.run();});
    b.setAccessibilityDelegate(new View.AccessibilityDelegate(){
      @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){
        super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName(Button.class.getName());
      }
    });
    return b;
  }
  private void add(LinearLayout box,View view,int top){
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(top);box.addView(view,p);
  }
  private void cell(LinearLayout box,View view,float width,int margin){
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(width==0?-2:0,-2,width);p.leftMargin=dp(margin);box.addView(view,p);
  }
  private void layout(){
    ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(BG);scroll.setFillViewport(true);
    scroll.setOnApplyWindowInsetsListener((v,i)->{
      v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
      return i;
    });
    LinearLayout content=stack(false);content.setPadding(dp(19),dp(14),dp(19),dp(30));scroll.addView(content);
    LinearLayout top=stack(true);add(content,top,0);
    ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.glasses);
    top.addView(logo,new LinearLayout.LayoutParams(dp(46),dp(48)));
    cell(top,text("隨行",22,LIGHT,true),1,10);
    TextView local=text("本機處理",12,ACC,true);local.setPadding(dp(12),dp(6),dp(12),dp(6));
    local.setBackground(shape(0xff183426,20));cell(top,local,0,4);
    add(content,text("透明綠字",31,LIGHT,true),17);
    add(content,text("保留鏡片文字和箭頭，去掉黑底或綠幕。",15,DIM,false),5);
    LinearLayout card=stack(false);card.setBackground(shape(PANEL,18));card.setPadding(dp(15),dp(16),dp(15),dp(15));
    add(content,card,22);
    label=text("",18,LIGHT,true);detail=text("",14,DIM,false);add(card,label,0);add(card,detail,7);
    film=stack(false);add(card,film,16);
    player=new OverlayPlayer(this,work,this);add(film,player,0);
    LinearLayout bar=stack(true);add(film,bar,9);
    play=button("播放",player::toggle);play.setTextSize(13);play.setMinWidth(dp(54));cell(bar,play,0,0);
    timeline=new SeekBar(this);timeline.setProgressTintList(ColorStateList.valueOf(ACC));timeline.setThumbTintList(ColorStateList.valueOf(ACC));
    timeline.setContentDescription("時間軸");timeline.setMinimumHeight(dp(46));cell(bar,timeline,1,4);
    time=text("00:00",13,LIGHT,false);cell(bar,time,0,4);
    timeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
      @Override public void onStartTrackingTouch(SeekBar b){player.pause();}
      @Override public void onProgressChanged(SeekBar b,int v,boolean user){if(user)player.seek(v);}
      @Override public void onStopTrackingTouch(SeekBar b){}
    });
    LinearLayout swatches=stack(true);add(film,swatches,10);
    backdrops=new TextView[3];
    String[] labels={"格紋","深色","淺色"};
    for(int i=0;i<3;i++){
      int chosen=i;
      backdrops[i]=button(labels[i],()->background(chosen));backdrops[i].setTextSize(14);
      cell(swatches,backdrops[i],1,i==0?0:7);
    }
    background(0);
    add(film,text("格紋代表透明。預覽底色不會存進影片。",13,DIM,false),10);
    progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);
    progress.setProgressTintList(ColorStateList.valueOf(ACC));add(card,progress,13);
    alert=text("",14,ACC,false);alert.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);add(card,alert,12);
    primary=button("",this::primaryAction);add(card,primary,16);
    actions=stack(true);add(card,actions,9);
    secondary=button("另選 MP4",this::choose);cell(actions,secondary,1,0);
    export=button("另存檔案",this::exportFile);cell(actions,export,1,8);
    help=text("",14,DIM,false);add(content,help,18);
    TextView privacy=text("只讀取你選擇的檔案。原檔不會改動，轉檔不會連網。相簿可能依手機設定自動備份。",13,DIM,false);
    add(content,privacy,15);
    setContentView(scroll);
  }
  private void background(int n){
    player.setBackdrop(n);
    for(int i=0;i<3;i++){
      TextView b=backdrops[i];b.setSelected(i==n);
      b.setBackground(shape(i==n?0xff1d422c:BUTTON,11));b.setTextColor(i==n?ACC:LIGHT);
    }
  }
  private void message(String s,boolean error){
    alert.setVisibility(s.isEmpty()?View.GONE:View.VISIBLE);
    alert.setTextColor(error?0xffffb8ae:ACC);alert.setText(s);
  }
  private void refresh(){
    boolean done=result!=null,busy=converting||saving||picking;
    film.setVisibility(done?View.VISIBLE:View.GONE);
    actions.setVisibility(!busy&&input!=null?View.VISIBLE:View.GONE);
    export.setVisibility(done?View.VISIBLE:View.GONE);
    progress.setVisibility(converting?View.VISIBLE:View.GONE);
    primary.setTextColor(converting?0xffffc5bd:INK);
    primary.setBackground(shape(converting?0xff572c24:ACC,13));
    primary.setEnabled(!saving&&!picking&&!cancelling);
    primary.setAlpha(primary.isEnabled()?1f:0.6f);
    if(converting){
      label.setText(cancelling?"正在取消":"正在還原透明度");
      detail.setText("原始錄影留在手機上，請等轉換完成。");
      primary.setText(cancelling?"即將停止":"取消轉檔");
    }else if(done){
      label.setText(album==null?"透明影片已就緒":"已存到手機相簿");
      detail.setText((result.key?"白字綠幕":"黑底綠字")+"  →  透明 MOV\n1080 × 440　·　"+clock(result.duration)+"　·　"+result.changes+" 個畫面");
      primary.setText(saving?"正在儲存…":album==null?"存到手機相簿":"分享透明影片");
    }else{
      label.setText(input==null?"選一段鏡片錄影":"已選擇一支影片");
      detail.setText("支援隨行匯出的黑底或綠幕 MP4。\n最長 20 分鐘，最大 240 MB。");
      primary.setText(input==null?"選擇 MP4":"轉成透明綠字");
    }
    help.setText(done?(album==null?"預覽確認後，存到相簿或用「另存檔案」保留 MOV。退出本頁會清除未儲存的預覽。":
      "影片已存到 Movies/隨行。若相簿無法播放透明影片，可在這裡預覽或分享給支援 PNG MOV 的剪輯工具。"):
      "從隨行 beta.7 開啟\n我的影片 → 存到手機相簿 → 分享影片 → 隨行透明綠字。已在相簿的影片可以直接分享。");
  }
  private static String clock(int ms){return String.format(Locale.ROOT,"%02d:%02d",ms/60000,(ms/1000)%60);}
  public void update(int at,int length,boolean running){
    if(timeline.getMax()!=length)timeline.setMax(length);
    timeline.setProgress(at);time.setText(clock(at));play.setText(running?"暫停":at==length?"重播":"播放");
  }
  public void failed(){message("預覽失敗，請重新選取原始錄影。",true);}
  private static boolean contentUri(Uri uri){
    return uri!=null&&"content".equals(uri.getScheme())&&uri.getAuthority()!=null&&!uri.getAuthority().isEmpty();
  }
  private void select(Uri uri){
    if(!contentUri(uri)){
      message("請使用「選擇 MP4」或由隨行分享一段原始影片。",true);refresh();return;
    }
    clearPreview();input=uri;message("",false);refresh();
  }
  private void primaryAction(){
    if(saving||picking)return;
    if(converting){cancel();return;}
    if(input==null){choose();return;}
    if(result==null){convert();return;}
    if(album==null)save(null);else share();
  }
  private void launch(Intent intent,int code){
    if(converting||saving||picking)return;
    picking=true;player.pause();refresh();
    try{startActivityForResult(intent,code);}
    catch(ActivityNotFoundException|SecurityException failure){
      picking=false;refresh();message("找不到手機的檔案選擇器。",true);
    }
  }
  private void choose(){
    launch(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("video/mp4")
        .putExtra(Intent.EXTRA_LOCAL_ONLY,true).addCategory(Intent.CATEGORY_OPENABLE),PICK);
  }
  private static String suggested(){
    return "Suixing-alpha-"+new SimpleDateFormat("yyyyMMdd-HHmmss-SSS",Locale.ROOT).format(new Date())+".mov";
  }
  private void exportFile(){
    if(result!=null)launch(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
        .setType(MOV).putExtra(Intent.EXTRA_TITLE,suggested()),SAVE);
  }
  @Override protected void onActivityResult(int code,int status,Intent data){
    super.onActivityResult(code,status,data);
    picking=false;refresh();
    if(status!=RESULT_OK||data==null)return;
    Uri uri=data.getData();
    if(code==PICK)select(uri);
    else if(code==SAVE&&contentUri(uri)&&!uri.equals(input))save(uri);
    else message("請選新的檔案位置。",true);
  }
  private void clearPreview(){
    player.clear();
    if(result!=null){
      File old=result.file;
      work.execute(()->old.delete());
    }
    result=null;album=null;background(0);
  }
  private void cancel(){
    cancelling=true;Thread thread=conversionThread;
    if(thread!=null)thread.interrupt();
    refresh();
  }
  private void convert(){
    if(converting||saving||input==null)return;
    final Uri selected=input;
    converting=true;cancelling=false;progress.setProgress(0);message("",false);refresh();
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    work.execute(()->{
      conversionThread=Thread.currentThread();
      OverlayConverter.Result built=null;AlphaMovie.Index index=null;
      String error="";
      try{
        if(destroyed||cancelling)throw new InterruptedIOException();
        built=new OverlayConverter(p->main.post(()->{
          if(!destroyed&&converting&&!cancelling){
            progress.setProgress(p);label.setText("正在還原透明度　"+p+"%");
          }
        })).convert(getApplicationContext(),selected);
        try(RandomAccessFile f=new RandomAccessFile(built.file,"r")){index=new AlphaMovie.Index(f);}
      }catch(OverlayConverter.Problem problem){error=problem.getMessage();}
      catch(SecurityException denied){error="無法讀取這支影片。請按「另選 MP4」從手機重新選取。";}
      catch(InterruptedIOException cancelled){error="已取消轉檔，原檔未變動。";}
      catch(IOException|RuntimeException problem){error="無法完成轉檔。請檢查手機空間，並選擇隨行原始 MP4。";}
      finally{conversionThread=null;Thread.interrupted();}
      OverlayConverter.Result movie=built;
      AlphaMovie.Index table=index;
      String failure=error;
      main.post(()->{
        boolean aborted=cancelling;
        if(movie!=null&&(destroyed||aborted||table==null))movie.file.delete();
        if(destroyed)return;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        converting=cancelling=false;
        if(aborted){message("已取消轉檔，原檔未變動。",false);}
        else if(table==null||movie==null){message(failure,true);}
        else{result=movie;player.load(movie.file,table);message("",false);}
        refresh();
      });
    });
  }
  private void save(Uri requested){
    if(result==null||converting||saving)return;
    saving=true;player.pause();message("",false);refresh();
    final File source=result.file;
    work.execute(()->{
      ContentResolver resolver=getContentResolver();
      Uri target=requested;boolean ok=false;
      try{
        if(target==null){
          ContentValues v=new ContentValues();
          v.put(MediaStore.Video.Media.DISPLAY_NAME,suggested());
          v.put(MediaStore.Video.Media.MIME_TYPE,MOV);
          v.put(MediaStore.Video.Media.RELATIVE_PATH,Environment.DIRECTORY_MOVIES+"/隨行");
          v.put(MediaStore.Video.Media.IS_PENDING,1);
          target=resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),v);
        }
        if(target==null)throw new IOException();
        try(FileInputStream in=new FileInputStream(source);
            OutputStream out=resolver.openOutputStream(target,"wt")){
          if(out==null)throw new IOException();
          byte[] bytes=new byte[65536];
          long written=0;
          for(int n;(n=in.read(bytes))!=-1;){out.write(bytes,0,n);written+=n;}
          if(written==0||written!=source.length())throw new IOException();
        }
        if(requested==null){
          ContentValues v=new ContentValues();v.put(MediaStore.Video.Media.IS_PENDING,0);
          if(resolver.update(target,v,null,null)!=1)throw new IOException();
        }
        ok=true;
      }catch(IOException|RuntimeException failed){
        if(requested==null&&target!=null){
          try{resolver.delete(target,null,null);}catch(RuntimeException ignored){}
        }
      }
      Uri saved=ok?target:null;
      main.post(()->{
        if(destroyed)return;
        saving=false;
        if(saved==null)message("儲存未完成，請換一個位置或檢查剩餘空間。",true);
        else if(requested==null){album=saved;message("已存到 Movies/隨行",false);}
        else message("已另存透明 MOV。",false);
        refresh();
      });
    });
  }
  private void share(){
    if(album==null||saving)return;
    player.pause();
    Intent send=new Intent(Intent.ACTION_SEND).setType(MOV).putExtra(Intent.EXTRA_STREAM,album);
    send.setClipData(ClipData.newRawUri("透明綠字 MOV",album));send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    try{startActivity(Intent.createChooser(send,"分享透明影片"));}
    catch(ActivityNotFoundException|SecurityException failed){message("無法分享，請改用「另存檔案」。",true);}
  }
  @Override protected void onPause(){if(player!=null)player.pause();super.onPause();}
  @Override protected void onDestroy(){
    destroyed=true;
    if(converting)cancel();
    if(player!=null)clearPreview();
    work.shutdown();
    super.onDestroy();
  }
}
