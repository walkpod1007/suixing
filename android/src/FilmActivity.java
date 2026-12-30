package com.dog3c.field;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.text.*;
import java.util.*;
import java.util.concurrent.*;
import com.dog3c.field.LensFilm.Mode;

/** Transparent by default. Keep previous MP4 formats and their library entries. */
public final class FilmActivity extends FieldPage {
  private static final int SAVE=732;
  private final ExecutorService io=Executors.newSingleThreadExecutor();
  private LinearLayout list;
  private TextView state,help,record,demo,amount;
  private final Map<Mode,TextView> choices=new EnumMap<>(Mode.class);
  private Mode mode=Mode.ALPHA;
  private LensCanvas preview;
  private AlphaPreview alphaPlayer;
  private VideoView player;
  private File pending,showing;
  private boolean exporting;
  private int built=-1;
  private String previous="";
  private LensShot previousShot;
  private final Runnable watch=new Runnable(){public void run(){
    if(!visible)return;
    update();handler.postDelayed(this,320);
  }};
  @Override protected void onCreate(Bundle b){
    super.onCreate(b);title("鏡片錄影");
    if(b!=null){
      for(Mode m:Mode.values())if(m.name().equals(b.getString("mode","")))mode=m;
      String id=b.getString("pending","");
      for(File file:LensFilm.history(this))if(file.getName().equals(id))pending=file;
    }
    if(LensFilm.active())mode=LensFilm.mode();
    LinearLayout style=row(page,5);
    for(Mode m:Mode.values()){
      TextView tab=button(m.label,BUTTON,GREEN,()->style(m));tab.setTextSize(15);
      tab.setPadding(dp(3),dp(8),dp(3),dp(8));
      choices.put(m,weight(style,tab,1,m==Mode.ALPHA?0:6));
    }
    LinearLayout head=card(page,10);
    state=line(head,"準備錄影",23,WHITE,true,0);
    amount=line(head,"",14,GREEN,true,6);
    preview=add(head,new LensCanvas(this),14,0);
    help=line(head,"",14,DIM,false,12);
    record=action(page,"開始鏡片錄影",GREEN,BASE,this::record);
    demo=action(page,"製作 10 秒示範影片",BUTTON,GREEN,()->{
      if(!exporting&&!LensFilm.active()&&!LensFilm.busy){LensFilm.example(this,mode);update();}
    });
    demo.setId(R.id.make_movie_sample);
    line(page,"影片依照隨行送往鏡片的文字和時間重建，不含眼前實景、聲音或其他 App。鏡片實際字形、表冠提示和接收時間可能不同。",14,DIM,false,15);
    line(page,"我的影片",18,WHITE,true,21);
    list=add(page,column(),5,0);
    line(page,MovieAlbum.supported()?"透明與綠幕錄影自動另存相簿。示範與黑底影片只留在隨行，除非另行儲存。刪除此處的影片不會移除相簿副本。":"影片保存在隨行。請按「匯出」選擇手機的影片資料夾。",14,DIM,false,12);
  }
  private void style(Mode m){if(!LensFilm.active()&&!LensFilm.busy&&!exporting){mode=m;previous="";update();}}
  @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("mode",mode.name());if(pending!=null)b.putString("pending",pending.getName());}
  private void record(){
    if(exporting||LensFilm.busy)return;
    if(LensFilm.active()){LensFilm.stop();update();return;}
    if(!LinkService.running()){explain("請先到「隨行 → 眼鏡」啟動眼鏡連線。");return;}
    HomeRecorder.ask(this,mode,false,this::update);
  }
  private void update(){
    boolean live=LensFilm.active(),busy=LensFilm.busy;
    int changed=LensFilm.revision;
    LensShot current=LensFilm.last();
    String display=live+"/"+busy+"/"+changed+"/"+exporting+"/"+LinkService.live()+"/"+
      (live?LensFilm.elapsed()/1000+"/"+LensFilm.size():busy?LensFilm.progress:LensFilm.status);
    if(previous.equals(display)&&current==previousShot)return;
    previous=display;previousShot=current;
    if(live)mode=LensFilm.mode();
    for(Mode m:Mode.values()){
      TextView item=choices.get(m);
      boolean selected=mode==m;
      item.setSelected(selected);item.setEnabled(!live&&!busy&&!exporting);
      item.setTextColor(selected?BASE:GREEN);item.setBackground(shape(selected?GREEN:BUTTON,14));
    }
    preview.greenScreen(mode==Mode.GREEN);preview.transparent(mode==Mode.ALPHA);
    state.setText(live?"●  錄影中    "+Notebook.clock(LensFilm.elapsed()):busy?"製作影片   "+LensFilm.progress+"%":exporting?"正在匯出…":"鏡片重播");
    state.setTextColor(live?DANGER:WHITE);
    preview.set(current);
    amount.setText(live?mode.label+"   ·   "+LensFilm.size()+" 次更新   ·   無聲":
      mode==Mode.ALPHA?"透明綠字   ·   MOV   ·   1080 × 440":mode==Mode.GREEN?"白字綠幕   ·   30 fps   ·   MP4":"黑底綠字   ·   私人重播   ·   MP4");
    String hint=live?"在眼鏡開啟「隨行」。鎖定或滿 20 分鐘會自動停止。":
      busy?"請稍候，完成後可在下方預覽及匯出。":
        LensFilm.status.isEmpty()?(mode==Mode.ALPHA?"格紋代表透明。剪輯時把 MOV 疊在實景上，就能保留綠字和箭頭。可在隨行預覽。":
        mode==Mode.GREEN?"剪輯時用色度鍵取樣綠色。白字和箭頭會留下。":"開始後再從眼鏡提問或翻譯。"):LensFilm.status;
    help.setText(hint);
    record.setText(live?"停止並儲存影片":"開始鏡片錄影");record.setTextColor(live?DANGER:BASE);
    record.setBackground(shape(live?0xff502523:GREEN,14));
    record.setEnabled(!busy&&!exporting);record.setAlpha(record.isEnabled()?1f:.45f);
    demo.setVisibility(live||busy||exporting?View.GONE:View.VISIBLE);
    if(changed!=built&&!live&&!busy){built=changed;library();}
  }
  private void library(){
    list.removeAllViews();
    List<File> all=LensFilm.history(this);
    if(all.isEmpty()){line(list,"還沒有影片。可先用示範檢查播放和匯出。",15,DIM,false,10);return;}
    SimpleDateFormat date=new SimpleDateFormat("M/d  HH:mm:ss",Locale.TAIWAN);
    for(File file:all){
      LinearLayout box=card(list,10);
      Mode kind=LensFilm.mode(file);
      String label=(file.getName().startsWith("sample_")?"示範 · ":"")+kind.label+"　"+date.format(new Date(file.lastModified()));
      line(box,label,16,WHITE,true,0);
      line(box,String.format(Locale.ROOT,"%s   ·   %s   ·   %.2f MB",kind.format,kind==Mode.ALPHA?"1080 × 440":"1088 × 448",file.length()/1000000d),13,DIM,false,4);
      LinearLayout controls=row(box,11);
      weight(controls,button("預覽",BUTTON,GREEN,()->play(file,label)),1,0);
      weight(controls,button("匯出",BUTTON,GREEN,()->save(file)),1,7);
      weight(controls,button("刪除",0xff332220,DANGER,()->erase(file)),1,7);
      if(MovieAlbum.supported()){
        LinearLayout album=row(box,7);
        Uri uri=MovieAlbum.receipt(this,file);
        if(uri==null){
          TextView save=weight(album,button("存到手機相簿",BUTTON,GREEN,()->publish(file)),1,0);
          if(file.equals(all.get(0))&&file.getName().startsWith("sample_green_"))save.setId(R.id.save_green_sample);
        }
        else{
          weight(album,button("開啟相簿影片",BUTTON,GREEN,()->openCopy(file,uri,false)),1,0);
          weight(album,button("分享影片",BUTTON,GREEN,()->openCopy(file,uri,true)),1,7);
        }
      }
    }
  }
  private void publish(File file){
    if(exporting||pending!=null||!LensAccess.unlocked(this))return;
    exporting=true;update();
    io.execute(()->{
      Uri uri=MovieAlbum.publish(getApplicationContext(),file);
      runOnUiThread(()->{exporting=false;if(isDestroyed())return;
        explain(uri==null?"相簿寫入失敗，請改用「匯出」":"已存到相簿的 "+MovieAlbum.PATH);library();update();});
    });
  }
  private void openCopy(File file,Uri uri,boolean share){
    if(exporting||pending!=null||!LensAccess.unlocked(this))return;
    exporting=true;
    io.execute(()->{
      boolean found=MovieAlbum.matches(this,uri,file);
      if(!found)MovieAlbum.forget(this,file);
      runOnUiThread(()->{
        exporting=false;
        if(isDestroyed()||isFinishing()||!visible||!LensAccess.unlocked(this))return;
        if(found)external(uri,share,LensFilm.mode(file).mime);
        else{library();explain("找不到相簿副本，可按「存到手機相簿」重新儲存。");}
      });
    });
  }
  private void external(Uri uri,boolean share,String mime){
    if(!LensAccess.unlocked(this))return;
    Intent view=share?new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,uri):
      new Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime);
    view.setClipData(ClipData.newRawUri("隨行影片",uri));
    view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    try{startActivity(share?Intent.createChooser(view,"分享這支影片"):view);}
    catch(ActivityNotFoundException|SecurityException e){explain("無法開啟相簿影片，請先在隨行預覽或匯出。");}
  }
  private void halt(){
    if(alphaPlayer!=null){alphaPlayer.close();alphaPlayer=null;}
    if(player!=null){player.stopPlayback();player=null;}showing=null;
  }
  private void play(File file,String label){
    if(!LensAccess.unlocked(this)||!file.isFile())return;
    halt();
    if(LensFilm.mode(file)==Mode.ALPHA){playAlpha(file,label);return;}
    FrameLayout group=new FrameLayout(this);group.setBackgroundColor(0xff000000);
    VideoView view=new VideoView(this);player=view;showing=file;
    int height=Math.max(dp(120),Math.min(dp(310),Math.round(getResources().getDisplayMetrics().widthPixels*.405f)));
    group.addView(view,new FrameLayout.LayoutParams(-1,height,Gravity.CENTER));
    AlertDialog dialog=new AlertDialog.Builder(this).setTitle(label).setView(group)
       .setNeutralButton("重播",null).setPositiveButton("完成",null).create();
    dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    dialog.setOnDismissListener(d->{if(player==view)halt();});
    dialog.setOnShowListener(d->{
      dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v->{view.seekTo(0);view.start();});
      view.setOnErrorListener((p,a,b)->{explain("無法播放這支影片。");dialog.dismiss();return true;});
      view.setVideoPath(file.getAbsolutePath());view.setOnPreparedListener(mp->{if(visible&&player==view)view.start();});
      view.setOnTouchListener((v,e)->{
        if(e.getAction()==MotionEvent.ACTION_UP){if(view.isPlaying())view.pause();else view.start();}
        return true;
      });
    });
    dialog.show();
  }
  private void playAlpha(File file,String label){
    AlertDialog dialog=new AlertDialog.Builder(this).setTitle(label)
        .setNegativeButton("切換底色",null).setNeutralButton("重播",null).setPositiveButton("完成",null).create();
    AlphaPreview view=new AlphaPreview(this,file,io,()->{explain("無法預覽這支透明影片。");dialog.dismiss();});
    alphaPlayer=view;showing=file;
    LinearLayout group=column();
    int height=Math.max(dp(112),Math.min(dp(310),Math.round(getResources().getDisplayMetrics().widthPixels*.37f)));
    group.addView(view,new LinearLayout.LayoutParams(-1,height));
    TextView note=line(group,"輕觸播放或暫停。預覽底色不會匯出。",13,DIM,false,8);
    group.setBackgroundColor(BASE);note.setGravity(Gravity.CENTER);note.setPadding(dp(8),0,dp(8),dp(9));
    dialog.setView(group);dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    dialog.setOnDismissListener(d->{if(alphaPlayer==view)halt();});
    dialog.setOnShowListener(d->{
      dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v->view.restart());
      dialog.getButton(DialogInterface.BUTTON_NEGATIVE).setOnClickListener(v->view.change());
      view.restart();
    });
    dialog.show();
  }
  private void save(File file){
    if(exporting||pending!=null||!LensAccess.unlocked(this))return;
    pending=file;
    try{
      startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
        .setType(LensFilm.mode(file).mime).putExtra(Intent.EXTRA_TITLE,LensFilm.suggested(file)),SAVE);
    }catch(ActivityNotFoundException|SecurityException ex){pending=null;explain("沒有可用的檔案選擇器。");}
  }
  @Override protected void onActivityResult(int req,int result,Intent data){
    super.onActivityResult(req,result,data);
    if(req!=SAVE)return;File source=pending;pending=null;
    if(result!=RESULT_OK||data==null||source==null)return;
    Uri target=data.getData();
    if(target==null||!"content".equals(target.getScheme())||!LensFilm.history(this).contains(source)){explain("未匯出。");return;}
    exporting=true;
    io.execute(()->{
      boolean success=false;
      try{MovieAlbum.copy(this,source,target);success=true;}catch(Exception ignored){success=false;}
      final boolean saved=success;
      runOnUiThread(()->{exporting=false;if(!isDestroyed()){explain(saved?"已匯出 "+LensFilm.mode(source).format:"匯出未完成，隨行內的影片仍保留。");update();}});
    });
  }
  private void erase(File file){
    if(exporting||pending!=null)return;
    new AlertDialog.Builder(this).setTitle("刪除隨行內的影片？").setMessage("手機已匯出的副本會保留。")
      .setNegativeButton("保留",null).setPositiveButton("刪除",(d,w)->{
        if(!LensFilm.remove(this,file))explain("無法刪除。");else{LensFilm.status="";library();}
      }).show();
  }
  @Override public void dump(String prefix,java.io.FileDescriptor fd,java.io.PrintWriter out,String[] args){
    if(args==null||!java.util.Arrays.asList(args).contains("field-test-controls")){
      super.dump(prefix,fd,out,args);return;
    }
    if(visible&&!exporting&&!LensFilm.active()&&!LensFilm.busy&&mode==Mode.GREEN)
      MainActivity.dumpDemoControls(this,out,R.id.make_movie_sample,R.id.save_green_sample);
  }
  @Override protected void onResume(){super.onResume();watch.run();}
  @Override protected void onPause(){if(player!=null)player.pause();if(alphaPlayer!=null)alphaPlayer.pause();super.onPause();}
  @Override protected void onDestroy(){halt();io.shutdown();super.onDestroy();}
}
