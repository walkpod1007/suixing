package com.dog3c.field;

import android.graphics.*;
import android.media.*;
import android.os.SystemClock;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;

/** Edit-ready constant-rate chroma footage, or compact stills on black. No screen/mic access. */
final class LensMovie {
  static final int W=1088,H=448;
  static final String MIME="video/avc";
  static final int YUV=MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible;
  interface Meter{void update(int percent);}
  static final int FPS=30;
  static void transparent(File file,List<LensShot> scene,long stop,Meter meter)throws IOException{
    int n=scene.size();
    if(n==0)throw new IOException("empty");
    int[] holds=new int[n];
    for(int i=0;i<n;i++){
      long t=scene.get(i).ms;
      holds[i]=(int)((i+1<n?scene.get(i+1).ms:Math.max(stop,t+40))-t);
    }
    Bitmap image=Bitmap.createBitmap(AlphaMovie.WIDTH,AlphaMovie.HEIGHT,Bitmap.Config.ARGB_8888);
    try{
      Canvas canvas=new Canvas(image);
      Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
      AlphaMovie.write(file,holds,(i,out)->{
        // Fully replace the previous frame, including the edges of glyphs.
        image.eraseColor(Color.TRANSPARENT);
        LensCanvas.drawLayer(canvas,pen,scene.get(i),image.getWidth(),image.getHeight(),false);
        if(!image.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG");
        meter.update((i+1)*98/n);
      });
    }finally{image.recycle();}
  }
  static void write(File file,List<LensShot> scene,long stop,boolean key,Meter meter)throws IOException{
    if(scene.isEmpty())throw new IOException("empty");
    MediaFormat format=MediaFormat.createVideoFormat(MIME,W,H);
    format.setInteger(MediaFormat.KEY_COLOR_FORMAT,YUV);
    format.setInteger(MediaFormat.KEY_BIT_RATE,key?4500000:2100000);
    format.setInteger(MediaFormat.KEY_FRAME_RATE,key?FPS:12);
    if(key){
      format.setInteger(MediaFormat.KEY_COLOR_STANDARD,MediaFormat.COLOR_STANDARD_BT709);
      format.setInteger(MediaFormat.KEY_COLOR_RANGE,MediaFormat.COLOR_RANGE_LIMITED);
      format.setInteger(MediaFormat.KEY_COLOR_TRANSFER,MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
    }
    format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
    if(android.os.Build.VERSION.SDK_INT>=29)format.setInteger(MediaFormat.KEY_MAX_B_FRAMES,0);
    Exception last=null;
    for(MediaCodecInfo info:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()){
      if(!info.isEncoder()||!Arrays.asList(info.getSupportedTypes()).contains(MIME))continue;
      boolean flexible=false;
      try{
        for(int color:info.getCapabilitiesForType(MIME).colorFormats)if(color==YUV)flexible=true;
        if(!flexible)continue;
        try(Encoder encoder=new Encoder()){
          encoder.open(info.getName(),format,file);
          encoder.render(scene,stop,key,meter);
        }
        return;
      }catch(IOException|RuntimeException bad){
        last=bad;
        if(file.exists()&&!file.delete())throw new IOException("cleanup");
        if(Thread.currentThread().isInterrupted())break;
      }
    }
    throw new IOException("video encoder",last);
  }
  static final class Encoder implements AutoCloseable{
    MediaCodec codec;
    MediaMuxer mux;
    boolean started,writing,ended;
    int track=-1,written;
    final MediaCodec.BufferInfo meta=new MediaCodec.BufferInfo();
    Bitmap image;
    final int[] rgb=new int[W*H];
    final byte[] y=new byte[W*H],u=new byte[W*H/4],v=new byte[W*H/4];
    void open(String name,MediaFormat format,File path)throws IOException{
      codec=MediaCodec.createByCodecName(name);
      codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
      codec.start();started=true;
      mux=new MediaMuxer(path.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
      image=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
    }
    void drain(long wait)throws IOException{
      for(;;){
        int n=codec.dequeueOutputBuffer(meta,wait);wait=0;
        if(n==MediaCodec.INFO_TRY_AGAIN_LATER)return;
        if(n==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
          if(writing)throw new IOException("changed");
          track=mux.addTrack(codec.getOutputFormat());mux.start();writing=true;
        }else if(n>=0){
          try{
            if((meta.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0&&meta.size>0){
              ByteBuffer data=codec.getOutputBuffer(n);if(!writing||data==null)throw new IOException("mux");
              data.position(meta.offset);data.limit(meta.offset+meta.size);
              mux.writeSampleData(track,data,meta);written++;
            }
            if((meta.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0){ended=true;return;}
          }finally{codec.releaseOutputBuffer(n,false);}
        }
      }
    }
    void frame(long us,boolean eos)throws IOException{
      long limit=SystemClock.elapsedRealtime()+9000L;
      for(;;){
        if(Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>limit)throw new IOException("slow encoder");
        drain(0);
        int index=codec.dequeueInputBuffer(15000);
        if(index<0)continue;
        if(eos){codec.queueInputBuffer(index,0,0,us,MediaCodec.BUFFER_FLAG_END_OF_STREAM);return;}
        Image slice=codec.getInputImage(index);
        if(slice==null)throw new IOException("image missing");
        Image.Plane[] planes=slice.getPlanes();
        if(planes.length!=3)throw new IOException("YUV planes");
        copy(planes[0],y,W,H);copy(planes[1],u,W/2,H/2);copy(planes[2],v,W/2,H/2);
        codec.queueInputBuffer(index,0,W*H*3/2,us,0);return;
      }
    }
    static void copy(Image.Plane plane,byte[] pixels,int w,int h){
      ByteBuffer target=plane.getBuffer();
      int dx=plane.getPixelStride(),stride=plane.getRowStride(),start=target.position();
      if(dx==1&&stride==w){target.put(pixels);return;}
      for(int row=0;row<h;row++){
        int at=start+stride*row;
        if(dx==1){target.position(at);target.put(pixels,w*row,w);}
        else for(int x=0;x<w;x++)target.put(at+x*dx,pixels[row*w+x]);
      }
    }
    static int green(int p){return (p>>8)&255;}
    void draw(Canvas c,Paint paint,LensShot shot,boolean key){
      LensCanvas.drawShot(c,paint,shot,W,H,key);
      image.getPixels(rgb,0,W,0,0,W,H);
      if(key){
        // Limited-range BT.709. R == B throughout the green/black/white palette.
        // Average chroma over 2x2 pixels so fine strokes survive the 4:2:0 conversion.
        int uv=0;
        for(int row=0;row<H;row+=2)for(int col=0;col<W;col+=2){
          int i=row*W+col,delta=0;
          for(int dy=0;dy<=W;dy+=W)for(int dx=0;dx<2;dx++){
            int n=i+dy+dx,p=rgb[n],r=p&255,g=green(p);
            y[n]=(byte)(r==0&&g==255?174:16+((16030*r+40254*g+32768)>>16));delta+=r-g;
          }
          // Keep solid key blocks saturated after limited-range integer decoding.
          u[uv]=(byte)(delta==-1020?41:128+((22200*delta+131072)>>18));
          v[uv]=(byte)(delta==-1020?25:128+((26145*delta+131072)>>18));uv++;
        }
        return;
      }
      int uv=0;
      for(int row=0;row<H;row+=2)for(int col=0;col<W;col+=2){
        int i=row*W+col;
        int a=green(rgb[i]),b=green(rgb[i+1]),d=green(rgb[i+W]),e=green(rgb[i+W+1]);
        y[i]=(byte)(16+((129*a+128)>>8));y[i+1]=(byte)(16+((129*b+128)>>8));
        y[i+W]=(byte)(16+((129*d+128)>>8));y[i+W+1]=(byte)(16+((129*e+128)>>8));
        int g=(a+b+d+e+2)>>2;
        u[uv]=(byte)(128-((74*g+128)>>8));v[uv]=(byte)(128-((94*g+128)>>8));uv++;
      }
    }
    void render(List<LensShot> scene,long stop,boolean key,Meter meter)throws IOException{
      Canvas canvas=new Canvas(image);
      Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
      long start=scene.get(0).ms;
      long duration=Math.max(scene.get(scene.size()-1).ms+900,stop)-start;
      if(key){
        int count=(int)((duration*FPS+999)/1000),index=-1;
        for(int n=0;n<count;n++){
          long at=n*1000000L/FPS;
          int before=index;
          while(index+1<scene.size()&&(scene.get(index+1).ms-start)*1000L<=at)index++;
          if(index!=before)draw(canvas,pen,scene.get(index),true);
          frame(at,false);meter.update((n+1)*98/count);
        }
        long end=count*1000000L/FPS;
        frame(end,true);finish(end);return;
      }
      for(int i=0;i<scene.size();i++){
        LensShot current=scene.get(i);
        long at=current.ms-start;
        long until=(i+1<scene.size()?scene.get(i+1).ms:Math.max(current.ms+900,stop))-start;
        draw(canvas,pen,current,false);
        frame(at*1000L,false);
        // Repeat a still at a low rate so seeking and duration work on ordinary players.
        for(long t=at+1500;t<until-150;t+=1500)frame(t*1000L,false);
        if(i+1==scene.size()){
          frame((until-85)*1000L,false);
          frame(until*1000L,true);
        }
        meter.update((i+1)*98/scene.size());
      }
      finish(duration*1000L);
    }
    void finish(long durationUs)throws IOException{
      long limit=SystemClock.elapsedRealtime()+10000L;
      while(!ended&&SystemClock.elapsedRealtime()<limit)drain(30000);
      if(!ended||written<2||!writing)throw new IOException("incomplete");
      // MediaMuxer otherwise infers the last hold from the previous (variable) interval.
      MediaCodec.BufferInfo end=new MediaCodec.BufferInfo();
      end.set(0,0,durationUs,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
      mux.writeSampleData(track,ByteBuffer.allocateDirect(1),end);
      mux.stop();writing=false;
    }
    public void close(){
      if(codec!=null){try{if(started)codec.stop();}catch(RuntimeException ignored){}try{codec.release();}catch(RuntimeException ignored){}}
      if(mux!=null){try{if(writing)mux.stop();}catch(RuntimeException ignored){}try{mux.release();}catch(RuntimeException ignored){}}
      if(image!=null)image.recycle();
    }
  }
}
