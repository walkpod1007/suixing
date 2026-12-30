package com.dog3c.lensalpha;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.io.*;
import java.util.concurrent.Executor;

/** Only the currently displayed PNG is decoded. The background never enters the export. */
final class OverlayPlayer extends View {
  interface Clock {void update(int at,int duration,boolean running);void failed();}
  private final Executor io;
  private final Clock clock;
  private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
  private final Rect target=new Rect();
  private Bitmap image;
  private File file;
  private AlphaMovie.Index table;
  private long start;
  private volatile int generation;
  private int requested=-1,position,backdrop;
  private boolean playing;
  private final Runnable tick=this::advance;

  OverlayPlayer(Context context,Executor work,Clock callback){
    super(context);io=work;clock=callback;
    setContentDescription("透明綠字預覽");
    setOnClickListener(v->toggle());
  }
  @Override protected void onMeasure(int w,int h){
    int width=MeasureSpec.getSize(w);
    setMeasuredDimension(width,Math.round(width*440f/1080));
  }
  @Override protected void onDraw(Canvas c){
    int w=getWidth(),h=getHeight();
    if(backdrop==0){
      c.drawColor(0xff202925);pen.setColor(0xff303a34);
      int step=Math.max(10,w/22);
      for(int y=0;y<h;y+=step)for(int x=y/step%2*step;x<w;x+=2*step)c.drawRect(x,y,x+step,y+step,pen);
    }else c.drawColor(backdrop==1?0xff090e0c:0xffeae7df);
    if(image!=null){target.set(0,0,w,h);c.drawBitmap(image,null,target,pen);}
  }
  void setBackdrop(int i){backdrop=i;invalidate();}
  void load(File source,AlphaMovie.Index index){
    clear();file=source;table=index;seek(0);
  }
  void clear(){
    pause();generation++;requested=-1;position=0;image=null;file=null;table=null;invalidate();
  }
  void pause(){
    removeCallbacks(tick);
    if(playing){
      position=(int)Math.min(table.duration,SystemClock.uptimeMillis()-start);
      playing=false;clock.update(position,table.duration,false);
    }
  }
  void toggle(){
    if(playing){pause();return;}
    if(table==null)return;
    if(position>=table.duration)position=0;
    start=SystemClock.uptimeMillis()-position;playing=true;advance();
  }
  void seek(int at){
    if(table==null)return;
    position=Math.max(0,Math.min(at,table.duration));
    if(playing)start=SystemClock.uptimeMillis()-position;
    show();
  }
  private void advance(){
    if(!playing)return;
    position=(int)Math.min(table.duration,SystemClock.uptimeMillis()-start);
    if(position>=table.duration)playing=false;
    show();
    if(playing)postDelayed(tick,Math.max(1,Math.min(100,table.ends[table.at(position)]-position)));
  }
  private void show(){
    clock.update(position,table.duration,playing);
    int index=table.at(position);
    if(index==requested)return;
    requested=index;
    final File source=file;
    final AlphaMovie.Index t=table;
    final int ticket=++generation;
    io.execute(()->{
      if(ticket!=generation)return;
      try(RandomAccessFile input=new RandomAccessFile(source,"r")){
        byte[] png=t.frame(input,index);
        Bitmap next=BitmapFactory.decodeByteArray(png,0,png.length);
        if(next==null)throw new IOException();
        post(()->{
          if(ticket!=generation){next.recycle();return;}
          image=next;invalidate();
        });
      }catch(IOException|RuntimeException invalid){
        post(()->{if(ticket==generation){pause();clock.failed();}});
      }
    });
  }
}
