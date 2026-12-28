package com.dog3c.field;
import android.app.*;
import android.content.*;
import android.os.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/** Explicit time-bounded recording of app-owned render data only.
 * A session creates no files until stopped. No partial file appears in the library. */
final class LensFilm {
  static final String STOP_ACTION="com.dog3c.field.FINISH_MOVIE";
  private static final Handler main=new Handler(Looper.getMainLooper());
  private static final ExecutorService encoder=Executors.newSingleThreadExecutor(r->new Thread(r,"lens-export"));
  private static final class Session{
    final Context c;
    final long start=SystemClock.elapsedRealtime();
    final LensShot.Track rail=new LensShot.Track();
    Session(Context c){this.c=c.getApplicationContext();}
  }
  private static volatile Session session;
  static volatile String status="";
  static volatile boolean busy;
  static volatile int progress,revision;
  private static File folder(Context c){return new File(c.getNoBackupFilesDir(),"lens-replays");}
  static List<File> history(Context c){
    File[] files=folder(c).listFiles((dir,n)->n.matches("(sample|lens)_[0-9]{13}_[a-f0-9]{8}\\.mp4"));
    ArrayList<File> all=new ArrayList<>();
    if(files!=null)for(File f:files)if(f.isFile()&&f.length()>0)all.add(f);
    Collections.sort(all,(a,b)->Long.compare(b.lastModified(),a.lastModified()));return all;
  }
  static boolean active(){return session!=null;}
  static long elapsed(){Session s=session;return s==null?0:SystemClock.elapsedRealtime()-s.start;}
  static synchronized int size(){return session==null?0:session.rail.frames.size();}
  static synchronized LensShot last(){return session==null?null:session.rail.last();}
  static String suggested(File f){
    return "隨行-鏡片重播-"+new SimpleDateFormat("yyyyMMdd-HHmmss",Locale.ROOT).format(new Date(f.lastModified()))+".mp4";
  }
  static boolean remove(Context c,File item){
    if(item==null||!LensAccess.unlocked(c)||!history(c).contains(item))return false;
    boolean ok=item.delete();if(ok)revision++;return ok;
  }
  static synchronized String start(FilmActivity a){
    if(session!=null||busy)return "請等上一段完成";
    if(!a.visible||!a.hasWindowFocus()||!LensAccess.unlocked(a))return "請先解鎖回到錄影頁";
    if(!LinkService.running())return "請先在隨行啟動眼鏡連線";
    NotificationManager manager=a.getSystemService(NotificationManager.class);
    NotificationChannel ch=manager.getNotificationChannel(LinkService.CHANNEL);
    if(!manager.areNotificationsEnabled()||ch==null||ch.getImportance()==NotificationManager.IMPORTANCE_NONE)
      return "請開啟隨行的眼鏡連線通知，方便在背景停止錄影";
    if(a.getFilesDir().getUsableSpace()<120000000L)return "手機空間不足";
    session=new Session(a);
    status="";revision++;LinkService.filmChanged();main.removeCallbacks(check);main.postDelayed(check,400);
    return "";
  }
  static synchronized void sent(Context c,String flat){
    Session s=session;
    if(s==null)return;
    if(!LensAccess.unlocked(c)||elapsed()>=LensShot.Track.LIMIT){stop();return;}
    try{
      LensShot frame=LensShot.read(elapsed(),flat);
      if(frame!=null&&s.rail.add(frame))revision++;
      if(s.rail.frames.size()>=LensShot.Track.MAX)stop();
    }catch(Exception ignored){} // Invalid display data must not interfere with the wearable.
  }
  private static final Runnable check=new Runnable(){
    public void run(){
      Session s=session;if(s==null)return;
      if(!LensAccess.unlocked(s.c)||elapsed()>=LensShot.Track.LIMIT||!LinkService.running())stop();
      else main.postDelayed(this,400);
    }
  };
  static synchronized void stop(){
    Session s=session;if(s==null)return;
    session=null;revision++;main.removeCallbacks(check);LinkService.filmChanged();
    if(s.rail.frames.isEmpty()){
      status="沒有收到隨行畫面，未產生影片。";return;
    }
    submit(s.c,s.rail,SystemClock.elapsedRealtime()-s.start,false);
  }
  static synchronized void example(FilmActivity a){
    if(busy||active()||!a.visible||!LensAccess.unlocked(a))return;
    LensShot.Track rail=new LensShot.Track();
    rail.add(new LensShot(0,'w',1,1,2,"用一句話介紹札幌。"));
    rail.add(new LensShot(1700,'d',2,2,2,"札幌是北海道的行政中心，","冬天可以欣賞雪景。"));
    rail.add(new LensShot(4400,'b',1,6,1,"東京駅はどこですか？","東京車站在哪裡？","","","● 請說　·　單擊結束"));
    rail.add(new LensShot(7200,'b',2,6,2,"What time is the next train?","下一班火車幾點出發？","","","● 請說　·　單擊結束"));
    submit(a.getApplicationContext(),rail,10000L,true);
  }
  private static void submit(Context c,LensShot.Track rail,long end,boolean sample){
    busy=true;status="正在製作影片";progress=0;revision++;
    encoder.execute(()->{
      File tmp=null;
      try{
        File root=folder(c);if(!root.isDirectory()&&!root.mkdirs())throw new IOException();
        File[] old=root.listFiles((dir,file)->file.matches("movie[0-9]+\\.partial"));
        if(old!=null)for(File stale:old)if(stale.isFile())stale.delete();
        tmp=File.createTempFile("movie",".partial",root);
        LensMovie.write(tmp,rail.frames,end,v->progress=v);
        if(tmp.length()<700)throw new IOException("empty");
        File out=new File(root,(sample?"sample_":"lens_")+System.currentTimeMillis()+"_"+UUID.randomUUID().toString().substring(0,8)+".mp4");
        if(!tmp.renameTo(out))throw new IOException("move");
        tmp=null;progress=100;
        status=sample?"示範影片已完成":"已儲存 "+rail.frames.size()+" 次畫面更新";
      }catch(Exception|LinkageError ex){
        status="無法製作影片，請檢查手機空間及 H.264 支援。";
      }finally{
        if(tmp!=null&&tmp.isFile())tmp.delete();
        rail.frames.clear();busy=false;revision++;LinkService.filmChanged();
      }
    });
  }
}
