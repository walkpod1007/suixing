package com.dog3c.field;

import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import org.json.JSONObject;

/** Runs on the recording worker. No Intent, network or second microphone. */
final class OfflineVoice implements AutoCloseable {
  private static final String MODEL="vosk-model-small-cn-0.22",WAKE_MODEL="vosk-model-small-en-us-0.15";
  private static native long openNative(String path,String grammar);
  private static native byte[] decodeNative(long handle,byte[] data,int length);
  private static native void closeNative(long handle);
  private long handle;
  private final boolean wake;
  private static synchronized File unpack(Context c,boolean wake)throws IOException{
    String model=wake?WAKE_MODEL:MODEL;
    File dir=new File(c.getNoBackupFilesDir(),model);
    File ready=new File(dir,"ready1");
    if(ready.isFile()&&new File(dir,"am/final.mdl").length()>1000000L&&new File(dir,"graph/HCLr.fst").length()>1000000L)return dir;
    if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("storage");
    if(ready.isFile()&&!ready.delete())throw new IOException("storage");
    byte[] buffer=new byte[32768];String base=dir.getCanonicalPath()+File.separator;
    int count=0;long total=0;
    // Only the pinned model asset in the signed APK is unpacked.
    try(ZipInputStream in=new ZipInputStream(new BufferedInputStream(c.getAssets().open(wake?"speech/english.zip":"speech/mandarin.zip")))){
      for(ZipEntry e;(e=in.getNextEntry())!=null;){
        if(e.isDirectory())continue;
        String name=e.getName();
        if(!name.startsWith(model+"/")||++count>64)throw new IOException("model");
        File out=new File(dir,name.substring(model.length()+1));
        if(!out.getCanonicalPath().startsWith(base))throw new IOException("model");
        File parent=out.getParentFile();
        if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("storage");
        try(OutputStream to=new BufferedOutputStream(new FileOutputStream(out))){
          for(int n;(n=in.read(buffer))!=-1;){
            total+=n;if(total>128*1024*1024L)throw new IOException("model");
            to.write(buffer,0,n);
          }
        }
        in.closeEntry();
      }
    }
    if(count<10||total<30000000L||!ready.createNewFile())throw new IOException("model");
    return dir;
  }
  OfflineVoice(Context c)throws IOException{
    this(c,false);
  }
  OfflineVoice(Context c,boolean wake)throws IOException{
    this.wake=wake;
    System.loadLibrary("vosk");System.loadLibrary("fieldvoice");
    File dir=unpack(c,wake);handle=openNative(dir.getAbsolutePath(),wake?WakePhrase.GRAMMAR:null);
    if(handle==0)throw new IOException("recognizer");
  }
  static final class Result {
    final String text;final boolean complete;
    Result(String text,boolean complete){this.text=text;this.complete=complete;}
  }
  Result accept(byte[] pcm,int count)throws Exception{
    if(wake)throw new IllegalStateException("keyword recognizer");
    if(handle==0)throw new IllegalStateException("closed");
    byte[] data=decodeNative(handle,pcm,count);
    if(data==null)throw new IOException("speech");
    JSONObject r=new JSONObject(new String(data,StandardCharsets.UTF_8));
    boolean complete=r.has("text");
    String text=Command.clean(r.optString(complete?"text":"partial",""));
    text=text.replaceAll("(?<=[\\p{IsHan}])\\s+(?=[\\p{IsHan}])","").replaceAll(" +"," ");
    return new Result(Taiwan.spoken(text),complete);
  }
  boolean triggered(byte[] pcm,int count)throws Exception{
    if(!wake||handle==0||pcm==null)throw new IllegalStateException("keyword recognizer");
    byte[] data=decodeNative(handle,pcm,count);
    if(data==null)throw new IOException("wake");
    try{return WakePhrase.matches(new JSONObject(new String(data,StandardCharsets.UTF_8)));}
    finally{java.util.Arrays.fill(data,(byte)0);}
  }
  public void close(){if(handle!=0){closeNative(handle);handle=0;}}
}
