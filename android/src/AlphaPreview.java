package com.dog3c.field;

import android.graphics.*;
import android.os.SystemClock;
import android.widget.ImageView;
import java.io.*;
import java.util.concurrent.Executor;

/** Decode the private MOV one change at a time, never a whole session in RAM. */
final class AlphaPreview extends ImageView {
  private final FilmActivity host;
  private final File file;
  private final Executor io;
  private final Runnable failure;
  private final Paint tiles=new Paint();
  private AlphaMovie.Index index;
  private int generation,position,backdrop;
  private boolean running;
  private long zero;
  private final Runnable next=this::frame;

  AlphaPreview(FilmActivity host,File file,Executor io,Runnable failure){
    super(host);this.host=host;this.file=file;this.io=io;this.failure=failure;
    setScaleType(ScaleType.FIT_CENTER);
    setOnClickListener(v->{if(running)pause();else resume();});
    describe();
  }
  private void describe(){
    setContentDescription("透明綠字影片，"+new String[]{"格紋","深色","淺色"}[backdrop]+
        "預覽，輕觸"+(running?"暫停":"播放"));
  }
  static void checker(Canvas c,Paint paint,int width,int height){
    int tile=Math.max(8,width/28);
    c.drawColor(0xff252a2b);
    paint.setStyle(Paint.Style.FILL);paint.setColor(0xff363d3e);
    for(int y=0;y<height;y+=tile)
      for(int x=(y/tile%2)*tile;x<width;x+=2*tile)c.drawRect(x,y,x+tile,y+tile,paint);
  }
  @Override protected void onDraw(Canvas canvas){
    if(backdrop==0)checker(canvas,tiles,getWidth(),getHeight());
    else canvas.drawColor(backdrop==1?0xff111719:0xffe9e7e1);
    super.onDraw(canvas);
  }
  void change(){backdrop=(backdrop+1)%3;describe();invalidate();}
  void restart(){pause();position=0;resume();}
  private void resume(){
    if(running||!host.visible||!LensAccess.unlocked(host))return;
    if(index!=null&&position>=index.duration)position=0;
    zero=SystemClock.uptimeMillis()-position;running=true;describe();frame();
  }
  void pause(){
    if(running)position=elapsed();
    running=false;generation++;removeCallbacks(next);describe();
  }
  void close(){pause();setImageDrawable(null);}
  private int elapsed(){return (int)Math.min(1300000,SystemClock.uptimeMillis()-zero);}
  private void frame(){
    if(!running||!host.visible||!LensAccess.unlocked(host)){pause();return;}
    int at=elapsed(),ticket=generation;
    AlphaMovie.Index cached=index;
    io.execute(()->{
      try(RandomAccessFile reader=new RandomAccessFile(file,"r")){
        AlphaMovie.Index table=cached==null?new AlphaMovie.Index(reader):cached;
        int i=table.at(at);
        byte[] data=table.frame(reader,i);
        Bitmap image=BitmapFactory.decodeByteArray(data,0,data.length);
        if(image==null)throw new IOException("PNG");
        host.runOnUiThread(()->{
          if(ticket!=generation||!running||!host.visible||!LensAccess.unlocked(host)){image.recycle();return;}
          index=table;setImageBitmap(image);
          if(i+1<index.ends.length)postDelayed(next,Math.max(1,table.ends[i]-elapsed()));
          else postDelayed(()->{if(ticket==generation)pause();},Math.max(1,index.duration-elapsed()));
        });
      }catch(IOException|RuntimeException bad){
        host.runOnUiThread(()->{if(ticket==generation&&host.visible){pause();failure.run();}});
      }
    });
  }
}
