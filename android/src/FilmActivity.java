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

/** Local silent replays. External storage is touched only via a user-selected document. */
public final class FilmActivity extends FieldPage {
  private static final int SAVE=732;
  private final ExecutorService io=Executors.newSingleThreadExecutor();
  private LinearLayout list;
  private TextView state,help,record,demo,amount;
  private LensCanvas preview;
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
      String id=b.getString("pending","");
      for(File file:LensFilm.history(this))if(file.getName().equals(id))pending=file;
    }
    LinearLayout head=card(page,10);
    state=line(head,"準備錄影",23,WHITE,true,0);
    amount=line(head,"",14,GREEN,true,6);
    preview=add(head,new LensCanvas(this),14,0);
    help=line(head,"",14,DIM,false,12);
    record=action(page,"開始鏡片錄影",GREEN,BASE,this::record);
    demo=action(page,"製作 10 秒示範影片",BUTTON,GREEN,()->{
      if(!exporting&&!LensFilm.active()&&!LensFilm.busy){LensFilm.example(this);update();}
    });
    line(page,"影片依照隨行送往鏡片的文字和時間重建，不含眼前實景、聲音或其他 App。鏡片實際字形、表冠提示和接收時間可能不同。",14,DIM,false,15);
    line(page,"我的影片",18,WHITE,true,21);
    list=add(page,column(),5,0);
    line(page,"無聲 MP4 留在隨行的私人空間，直到你刪除。匯出的副本由你管理。",14,DIM,false,12);
  }
  @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);if(pending!=null)b.putString("pending",pending.getName());}
  private void record(){
    if(exporting||LensFilm.busy)return;
    if(LensFilm.active()){LensFilm.stop();update();return;}
    if(!LinkService.running()){explain("請先到「隨行 → 眼鏡」啟動眼鏡連線。");return;}
    AlertDialog dialog=new AlertDialog.Builder(this).setTitle("開始鏡片錄影？")
        .setMessage("收到的問答、翻譯和逐字稿等可能包含私人資訊。請先取得同意。開始後重開對話、翻看舊回答也會入鏡。第一個畫面才開始計時。錄影最多 20 分鐘或 3,600 次更新，鎖定會停止並儲存。")
        .setNegativeButton("取消",null).setPositiveButton("開始錄影",(d,w)->{
          handler.postDelayed(()->{
            if(!visible)return;
            String why=LensFilm.start(this);if(!why.isEmpty())explain(why);update();
          },240);
        }).create();
    dialog.show();
  }
  private void update(){
    boolean live=LensFilm.active(),busy=LensFilm.busy;
    int changed=LensFilm.revision;
    LensShot current=LensFilm.last();
    String display=live+"/"+busy+"/"+changed+"/"+exporting+"/"+LinkService.live()+"/"+
      (live?LensFilm.elapsed()/1000+"/"+LensFilm.size():busy?LensFilm.progress:LensFilm.status);
    if(previous.equals(display)&&current==previousShot)return;
    previous=display;previousShot=current;
    state.setText(live?"●  錄影中    "+Notebook.clock(LensFilm.elapsed()):busy?"製作影片   "+LensFilm.progress+"%":exporting?"正在匯出…":"鏡片重播");
    state.setTextColor(live?DANGER:WHITE);
    preview.set(current);
    amount.setText(live?LensFilm.size()+" 次更新    ·    無聲":(LinkService.live()?"眼鏡已連線":"等待眼鏡連線")+"    ·    MP4");
    String hint=live?"在眼鏡開啟「隨行」。鎖定或滿 20 分鐘會自動停止。":
      busy?"請稍候，完成後可在下方預覽及匯出。":
        LensFilm.status.isEmpty()?"開始後再從眼鏡提問或翻譯，這裡會同步顯示隨行送出的文字。":LensFilm.status;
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
      String label=(file.getName().startsWith("sample_")?"示範":"鏡片重播")+"　"+date.format(new Date(file.lastModified()));
      line(box,label,16,WHITE,true,0);
      line(box,String.format(Locale.ROOT,"MP4   ·   1088 × 448   ·   %.2f MB",file.length()/1000000d),13,DIM,false,4);
      LinearLayout controls=row(box,11);
      weight(controls,button("預覽",BUTTON,GREEN,()->play(file,label)),1,0);
      weight(controls,button("匯出",BUTTON,GREEN,()->save(file)),1,7);
      weight(controls,button("刪除",0xff332220,DANGER,()->erase(file)),1,7);
    }
  }
  private void halt(){
    if(player!=null){player.stopPlayback();player=null;}showing=null;
  }
  private void play(File file,String label){
    if(!LensAccess.unlocked(this)||!file.isFile())return;
    halt();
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
  private void save(File file){
    if(exporting||pending!=null||!LensAccess.unlocked(this))return;
    pending=file;
    try{
      startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
        .setType("video/mp4").putExtra(Intent.EXTRA_TITLE,LensFilm.suggested(file)),SAVE);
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
      try(InputStream in=new BufferedInputStream(new FileInputStream(source));OutputStream out=getContentResolver().openOutputStream(target,"w")){
        if(out==null)throw new IOException();
        byte[] bytes=new byte[65536];int n;long count=0;
        while((n=in.read(bytes))!=-1){out.write(bytes,0,n);count+=n;}out.flush();
        success=count==source.length();
      }catch(Exception ignored){success=false;}
      final boolean saved=success;
      runOnUiThread(()->{exporting=false;if(!isDestroyed()){explain(saved?"已匯出 MP4":"匯出未完成，隨行內的影片仍保留。");update();}});
    });
  }
  private void erase(File file){
    if(exporting||pending!=null)return;
    new AlertDialog.Builder(this).setTitle("刪除隨行內的影片？").setMessage("手機已匯出的副本會保留。")
      .setNegativeButton("保留",null).setPositiveButton("刪除",(d,w)->{
        if(!LensFilm.remove(this,file))explain("無法刪除。");else{LensFilm.status="";library();}
      }).show();
  }
  @Override protected void onResume(){super.onResume();watch.run();}
  @Override protected void onPause(){if(player!=null)player.pause();super.onPause();}
  @Override protected void onDestroy(){halt();io.shutdown();super.onDestroy();}
}
