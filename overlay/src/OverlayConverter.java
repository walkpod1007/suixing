package com.dog3c.lensalpha;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.media.*;
import android.net.Uri;
import android.os.SystemClock;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.ArrayList;

/** Offline H.264 to monochrome RGBA, limited to original Suixing recordings. */
final class OverlayConverter {
  static final int W=AlphaMovie.WIDTH, H=AlphaMovie.HEIGHT, PAD=4;
  private static final int MAX_MS=1201000, MAX_FRAMES=36500, MAX_CHANGES=3600;
  private static final int MAX_FILE=240*1024*1024, MAX_PNG=160*1024*1024;
  private static final String FORMAT="請選隨行原始黑底綠字或白字綠幕 MP4。";
  private static final String LIMIT="支援 20 分鐘、240 MB 內的原始錄影。";
  private static final String CODEC="這台裝置無法解碼此檔，請用電腦離線版轉換。";
  private static final String SPACE="空間不足，請先釋出手機儲存空間。";
  interface Feedback {void report(int percent);}
  static final class Problem extends IOException { Problem(String why){super(why);} }
  static final class Result {
    final File file;
    final boolean key;
    final int duration,changes;
    Result(File f,boolean k,int d,int n){file=f;key=k;duration=d;changes=n;}
  }
  private static void require(boolean condition,String why)throws Problem{
    if(!condition)throw new Problem(why);
  }
  private static void checkCancel()throws InterruptedIOException{
    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
  }
  private final Feedback feedback;
  private final ArrayList<Integer> points=new ArrayList<>(),sizes=new ArrayList<>();
  private final byte[] luma=new byte[(W+2*PAD)*(H+2*PAD)];
  private final byte[] chroma=new byte[luma.length/4];
  private byte[] rowBytes;
  private final int[] argb=new int[W*H];
  private final byte[] previous=new byte[W*H];
  private int duration,decoded,keptBytes,lastPercent=-1;
  private long first=-1,latestUs=-1;
  private boolean key,hasInk;
  private Bitmap image;
  private final ByteArrayOutputStream compressed=new ByteArrayOutputStream(64000);

  OverlayConverter(Feedback callback){feedback=callback;}
  private void progress(int p){if(p>lastPercent){lastPercent=p;feedback.report(p);}}

  Result convert(Context context,Uri uri)throws IOException{
    require(uri!=null&&"content".equals(uri.getScheme()),FORMAT);
    File root=context.getCacheDir();
    require(root.getUsableSpace()>24L*1024*1024,SPACE);
    File spool=File.createTempFile("layers-",".part",root);
    File result=null;
    boolean complete=false;
    try{
      checkCancel();
      try(AssetFileDescriptor source=context.getContentResolver().openAssetFileDescriptor(uri,"r");
          BufferedOutputStream stream=new BufferedOutputStream(new FileOutputStream(spool),65536)){
        require(source!=null,FORMAT);
        long length=source.getLength();
        if(length<=0)length=source.getParcelFileDescriptor().getStatSize();
        require(length>0,"請先把影片存到手機，再用「選擇 MP4」開啟。");
        require(length<=MAX_FILE,LIMIT);
        MediaExtractor extractor=new MediaExtractor();
        try{
          extractor.setDataSource(source.getFileDescriptor(),source.getStartOffset(),length);
          require(extractor.getTrackCount()==1,FORMAT);
          MediaFormat format=extractor.getTrackFormat(0);
          require("video/avc".equals(format.getString(MediaFormat.KEY_MIME))
              &&format.getInteger(MediaFormat.KEY_WIDTH)==W+2*PAD
              &&format.getInteger(MediaFormat.KEY_HEIGHT)==H+2*PAD
              &&format.containsKey(MediaFormat.KEY_DURATION),FORMAT);
          long us=format.getLong(MediaFormat.KEY_DURATION);
          require(us>0&&us<=MAX_MS*1000L,LIMIT);
          duration=(int)Math.max(1,(us+500)/1000);
          extractor.selectTrack(0);
          image=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
          decode(extractor,format,stream);
        }finally{extractor.release();}
      }
      require(!points.isEmpty()&&hasInk,"沒有讀到鏡片文字或箭頭。原檔沒有改動。");
      require(root.getUsableSpace()>spool.length()+12L*1024*1024,SPACE);
      int n=points.size();
      int[] holds=new int[n];
      for(int i=0;i<n;i++){
        holds[i]=(i+1<n?points.get(i+1):duration)-points.get(i);
        require(holds[i]>0,FORMAT);
      }
      checkCancel();
      result=File.createTempFile("overlay-",".mov",root);
      try(InputStream saved=new BufferedInputStream(new FileInputStream(spool),65536)){
        byte[] buffer=new byte[65536];
        AlphaMovie.write(result,holds,(index,out)->{
          checkCancel();
          for(int need=sizes.get(index);need>0;){
            int read=saved.read(buffer,0,Math.min(buffer.length,need));
            if(read<0)throw new EOFException();
            out.write(buffer,0,read);need-=read;
          }
          progress(93+6*(index+1)/n);
        });
        require(saved.read()<0,FORMAT);
      }
      try(RandomAccessFile check=new RandomAccessFile(result,"r")){
        AlphaMovie.Index table=new AlphaMovie.Index(check);
        require(table.duration==duration&&table.ends.length==n,FORMAT);
        table.frame(check,0);table.frame(check,n-1);
      }
      checkCancel();
      progress(100);
      complete=true;
      return new Result(result,key,duration,n);
    }finally{
      if(image!=null)image.recycle();
      spool.delete();
      if(!complete&&result!=null)result.delete();
    }
  }

  private MediaCodec openDecoder(MediaFormat format)throws IOException{
    format.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
    // Software codecs expose YUV planes consistently. Keep the platform
    // decoder as a fallback on devices that do not ship a software codec.
    for(int choice=0;choice<2;choice++){
      for(MediaCodecInfo info:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()){
        if(info.isEncoder()||info.isAlias()||(choice==0)!=info.isSoftwareOnly())continue;
        boolean match=false;
        for(String type:info.getSupportedTypes())if(type.equalsIgnoreCase("video/avc"))match=true;
        if(!match)continue;
        MediaCodec codec=null;
        try{
          codec=MediaCodec.createByCodecName(info.getName());
          codec.configure(format,null,null,0);codec.start();return codec;
        }catch(IOException|RuntimeException problem){
          if(codec!=null)codec.release();
        }
      }
    }
    throw new Problem(CODEC);
  }
  private void decode(MediaExtractor input,MediaFormat format,OutputStream out)throws IOException{
    MediaCodec decoder=openDecoder(format);
    MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
    boolean endIn=false,endOut=false;
    long lastActivity=SystemClock.elapsedRealtime();int inputs=0;
    try{
      while(!endOut){
        checkCancel();
        require(SystemClock.elapsedRealtime()-lastActivity<15000,CODEC);
        if(!endIn){
          int index=decoder.dequeueInputBuffer(3000);
          if(index>=0){
            ByteBuffer packet=decoder.getInputBuffer(index);
            require(packet!=null,CODEC);
            long size=input.getSampleSize();
            if(size<0){
              decoder.queueInputBuffer(index,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
              endIn=true;
            }else{
              require(++inputs<=MAX_FRAMES&&size>0&&size<=packet.capacity(),FORMAT);
              long pts=input.getSampleTime();
              require(pts>=0&&pts<=MAX_MS*1000L,FORMAT);
              int bytes=input.readSampleData(packet,0);
              require(bytes==size,FORMAT);
              decoder.queueInputBuffer(index,0,bytes,pts,0);
              input.advance();
            }
            lastActivity=SystemClock.elapsedRealtime();
          }
        }
        int index=decoder.dequeueOutputBuffer(info,endIn?8000:3000);
        if(index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
          MediaFormat actual=decoder.getOutputFormat();
          require(actual.getInteger(MediaFormat.KEY_WIDTH)==W+8&&actual.getInteger(MediaFormat.KEY_HEIGHT)==H+8,FORMAT);
        }else if(index>=0){
          try{
            if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
              try(Image frame=decoder.getOutputImage(index)){
                require(frame!=null&&frame.getFormat()==ImageFormat.YUV_420_888,CODEC);
                accept(frame,info.presentationTimeUs,out);
              }
            }
            endOut=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
          }finally{decoder.releaseOutputBuffer(index,false);}
          lastActivity=SystemClock.elapsedRealtime();
        }
      }
      require(inputs>0&&decoded==inputs,"影片未能完整解碼，請選擇未經剪輯的隨行原檔。");
    }finally{decoder.release();}
  }

  private void copyPlane(Image.Plane plane,Rect crop,int factor,byte[] dest)throws IOException{
    ByteBuffer src=plane.getBuffer().duplicate();
    int step=plane.getPixelStride(),stride=plane.getRowStride();
    int width=crop.width()/factor,height=crop.height()/factor;
    int length=(width-1)*step+1;
    require(step>=1&&step<=4&&stride>=length&&stride<=16384,CODEC);
    int start=src.position()+crop.top/factor*stride+crop.left/factor*step;
    require(start>=0&&start+(height-1L)*stride+length<=src.limit(),CODEC);
    if(step==1&&stride==width){src.position(start);src.get(dest,0,dest.length);return;}
    if(rowBytes==null||rowBytes.length<length)rowBytes=new byte[length];
    for(int row=0;row<height;row++){
      src.position(start+row*stride);
      if(step==1)src.get(dest,row*width,width);
      else{
        src.get(rowBytes,0,length);
        for(int i=0;i<width;i++)dest[row*width+i]=rowBytes[i*step];
      }
    }
  }
  private static int val(byte b){return b&255;}
  private static int alpha(int a){return a<15?0:a>=248?255:a;}
  private boolean nearWhite(int pos){
    for(int row=-1;row<=1;row++){
      int p=pos+row*(W+8);
      if(val(luma[p-1])>=205||val(luma[p])>=205||val(luma[p+1])>=205)return true;
    }
    return false;
  }
  private void accept(Image frame,long pts,OutputStream out)throws IOException{
    if(first<0)first=pts;
    int at=(int)((pts-first+500)/1000);
    require(pts>latestUs&&at>=0&&at<duration,FORMAT);
    latestUs=pts;decoded++;
    progress((int)(92L*at/duration));
    Rect crop=frame.getCropRect();
    require(crop.width()==W+8&&crop.height()==H+8,FORMAT);
    Image.Plane[] planes=frame.getPlanes();
    require(planes.length==3,CODEC);
    copyPlane(planes[0],crop,1,luma);
    if(decoded==1){
      int corners=0,white=0,dark=0;
      for(int row:new int[]{1,2,H+5,H+6}){
        for(int col=4;col<W;col+=8){
          int y=val(luma[row*(W+8)+col]);corners++;
          if(Math.abs(y-174)<19)white++;if(y<32)dark++;
        }
      }
      require(Math.max(white,dark)*10>corners*9,FORMAT);
      key=white>dark;
    }
    if(key)copyPlane(planes[2],crop,2,chroma);
    int diff=0,strong=0,pos=0,ink=0;
    for(int row=0;row<H;row++){
      if((row&63)==0)checkCancel();
      int y0=(row+4)*(W+8)+4;
      int v0=((row+4)>>1)*((W+8)>>1)+2;
      for(int col=0;col<W;col++,pos++){
        int y=val(luma[y0+col]),a;
        if(!key)a=alpha(((y-16)*255+64)/129);
        else{
          int v=val(chroma[v0+(col>>1)]);
          a=v>=104?alpha(((y-16)*255+109)/219):alpha(((y-180)*255+27)/55);
          if(a>0&&y<205&&!nearWhite(y0+col))a=0;
        }
        if(a!=0)ink++;
        int change=Math.abs(a-val(previous[pos]));
        if(change>70)diff++;
        if(change>145)strong++;
        argb[pos]=a==0?0:(a<<24)|0x00ff00;
      }
    }
    require(ink<W*H/2,FORMAT);
    if(!points.isEmpty()&&diff<(key?100:10)&&strong<6)return;
    require(points.size()<MAX_CHANGES,"畫面變動太多，請改用較短的隨行錄影。");
    if(ink>0)hasInk=true;
    for(int i=0;i<argb.length;i++)previous[i]=(byte)(argb[i]>>>24);
    image.setPixels(argb,0,W,0,0,W,H);compressed.reset();
    if(!image.compress(Bitmap.CompressFormat.PNG,100,compressed))throw new Problem(SPACE);
    keptBytes+=compressed.size();
    require(keptBytes<=MAX_PNG,SPACE);
    points.add(at);sizes.add(compressed.size());compressed.writeTo(out);
  }
}
