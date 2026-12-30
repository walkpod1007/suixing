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
  enum Mode {
    ALPHA("透明綠字","MOV","video/quicktime"), BLACK("黑底綠字","MP4","video/mp4"), GREEN("白字綠幕","MP4","video/mp4");
    final String label,format,mime,suffix;
    Mode(String label,String format,String mime){
      this.label=label;this.format=format;this.mime=mime;suffix="."+format.toLowerCase(Locale.ROOT);
    }
    boolean album(){return this!=BLACK&&MovieAlbum.supported();}
  }
  static final String STOP_ACTION="com.dog3c.field.FINISH_MOVIE";
  private static final Handler main=new Handler(Looper.getMainLooper());
  private static final ExecutorService encoder=Executors.newSingleThreadExecutor(r->new Thread(r,"lens-export"));
  private static final class Session{
    final Context c;
    final Mode mode;
    final StringBuilder stream=new StringBuilder();
    final long start=SystemClock.elapsedRealtime();
    final LensShot.Track rail=new LensShot.Track();
    Session(Context c,Mode mode){this.c=c.getApplicationContext();this.mode=mode;}
  }
  private static volatile Session session;
  static volatile String status="";
  static volatile boolean busy;
  static volatile int progress,revision;
  private static File folder(Context c){return new File(c.getNoBackupFilesDir(),"lens-replays");}
  static List<File> history(Context c){
    File[] files=folder(c).listFiles((dir,n)->n.matches(
        "(sample|lens|green|sample_green)_[0-9]{13}_[a-f0-9]{8}\\.mp4|(?:sample_)?alpha_[0-9]{13}_[a-f0-9]{8}\\.mov"));
    ArrayList<File> all=new ArrayList<>();
    if(files!=null)for(File f:files)if(f.isFile()&&f.length()>0)all.add(f);
    Collections.sort(all,(a,b)->Long.compare(b.lastModified(),a.lastModified()));return all;
  }
  static boolean active(){return session!=null;}
  static Mode mode(){Session s=session;return s==null?Mode.ALPHA:s.mode;}
  static Mode mode(File f){
    return f.getName().endsWith(".mov")?Mode.ALPHA:f.getName().contains("green_")?Mode.GREEN:Mode.BLACK;
  }
  static long elapsed(){Session s=session;return s==null?0:SystemClock.elapsedRealtime()-s.start;}
  static synchronized int size(){return session==null?0:session.rail.frames.size();}
  static synchronized LensShot last(){return session==null?null:session.rail.last();}
  static String suggested(File f){
    Mode m=mode(f);
    return "隨行-"+m.label+"-"+new SimpleDateFormat("yyyyMMdd-HHmmss",Locale.ROOT).format(new Date(f.lastModified()))+m.suffix;
  }
  static boolean remove(Context c,File item){
    if(item==null||!LensAccess.unlocked(c)||!history(c).contains(item))return false;
    boolean ok=item.delete();if(ok){MovieAlbum.forget(c,item);revision++;}return ok;
  }
  static synchronized String start(Activity a,Mode mode){
    if(session!=null||busy)return "請等上一段完成";
    if(a.isFinishing()||a.isDestroyed()||!a.hasWindowFocus()||!LensAccess.unlocked(a))return "請回到隨行再開始錄影";
    if(!LinkService.running())return "請先在隨行啟動眼鏡連線";
    NotificationManager manager=a.getSystemService(NotificationManager.class);
    NotificationChannel ch=manager.getNotificationChannel(LinkService.CHANNEL);
    if(!manager.areNotificationsEnabled()||ch==null||ch.getImportance()==NotificationManager.IMPORTANCE_NONE)
      return "請開啟隨行的眼鏡連線通知，方便在背景停止錄影";
    if(a.getFilesDir().getUsableSpace()<120000000L)return "手機空間不足";
    session=new Session(a,mode);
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
  // The native Spare window has no five-row ticket. Reconstruct only the text
  // actually written there, with the newest five lines of a streamed answer.
  static synchronized void spoken(Context c,String part,boolean question,boolean append){
    Session s=session;
    if(s==null||part==null||part.isEmpty())return;
    if(!LensAccess.unlocked(c)||elapsed()>=LensShot.Track.LIMIT){stop();return;}
    if(!append)s.stream.setLength(0);
    s.stream.append(part);
    if(s.stream.length()>900)s.stream.delete(0,s.stream.length()-700);
    List<String> lines=LensReader.wrap(s.stream.toString(),true);
    if(lines.isEmpty())return;
    String[] rows=lines.subList(Math.max(0,lines.size()-5),lines.size()).toArray(new String[0]);
    if(s.rail.add(new LensShot(elapsed(),question?'w':'d',question?1:2,question?1:2,2,rows)))revision++;
    if(s.rail.frames.size()>=LensShot.Track.MAX)stop();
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
      status="未收到畫面。請在錄影後用眼鏡開啟「隨行」並提問。";return;
    }
    submit(s.c,s.rail,Math.min(LensShot.Track.LIMIT,SystemClock.elapsedRealtime()-s.start),false,s.mode);
  }
  static synchronized void example(FilmActivity a,Mode mode){
    if(busy||active()||!a.visible||!LensAccess.unlocked(a))return;
    LensShot.Track rail=new LensShot.Track();
    rail.add(new LensShot(0,'w',1,1,2,"用一句話介紹札幌。"));
    rail.add(new LensShot(1700,'d',2,2,2,"札幌是北海道的行政中心，","冬天可以欣賞雪景。"));
    rail.add(new LensShot(4400,'b',1,6,1,"東京駅はどこですか？","","東京車站在哪裡？","","● 日文 → 繁中　·　單擊結束"));
    rail.add(new LensShot(6600,'b',2,6,2,"What time is the next train?","","下一班火車幾點出發？","","● 英文 → 繁中　·　單擊結束"));
    rail.add(new LensShot(8650,'n',3,4,1,"示範  ·  步行","右轉","120 公尺","示範路","單擊看進度  ·  雙擊提問"));
    submit(a.getApplicationContext(),rail,10000L,true,mode);
  }
  private static void submit(Context c,LensShot.Track rail,long end,boolean sample,Mode mode){
    busy=true;status="正在製作影片";progress=0;revision++;
    encoder.execute(()->{
      File tmp=null;
      try{
        File root=folder(c);if(!root.isDirectory()&&!root.mkdirs())throw new IOException();
        File[] old=root.listFiles((dir,file)->file.matches("movie[0-9]+\\.partial"));
        if(old!=null)for(File stale:old)if(stale.isFile())stale.delete();
        tmp=File.createTempFile("movie",".partial",root);
        if(mode==Mode.ALPHA)LensMovie.transparent(tmp,rail.frames,end,v->progress=v);
        else LensMovie.write(tmp,rail.frames,end,mode==Mode.GREEN,v->progress=v);
        if(tmp.length()<700)throw new IOException("empty");
        String prefix=(sample?"sample_":"")+(mode==Mode.ALPHA?"alpha_":mode==Mode.GREEN?"green_":sample?"":"lens_");
        File out=new File(root,prefix+System.currentTimeMillis()+"_"+UUID.randomUUID().toString().substring(0,8)+mode.suffix);
        if(!tmp.renameTo(out))throw new IOException("move");
        tmp=null;progress=100;
        if(sample)status="示範影片已完成，請在下方預覽。";
        else if(mode==Mode.BLACK)status="已儲存在我的影片。";
        else if(!MovieAlbum.supported())status="已儲存在我的影片，請按「匯出」存到手機。";
        else status=MovieAlbum.publish(c,out)!=null?"已存到手機相簿  ·  "+MovieAlbum.PATH:
          "相簿寫入失敗。影片已保留，可在「我的影片」重試。";
      }catch(Exception|LinkageError ex){
        status=mode==Mode.ALPHA?"無法製作透明影片，請檢查手機空間。":"無法製作影片，請檢查手機空間及 H.264 支援。";
      }finally{
        if(tmp!=null&&tmp.isFile())tmp.delete();
        rail.frames.clear();busy=false;revision++;LinkService.filmChanged();LinkService.refreshUI();
      }
    });
  }
}
