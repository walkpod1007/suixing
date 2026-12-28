package com.dog3c.field;

import android.content.Context;
import android.media.*;
import android.os.*;
import java.io.*;
import java.util.*;

/** Deterministic audio on the disposable AVD. Never opens any audio input. */
final class FixtureMic {
  static final int READ_BLOCKING=0,RECORDSTATE_RECORDING=3;
  private static volatile byte[] pcm;
  static volatile int starts;
  static volatile CaptureActivity visible;
  private static boolean tapStop()throws Exception{
    java.util.concurrent.FutureTask<Boolean> task=new java.util.concurrent.FutureTask<>(()->{
      CaptureActivity a=visible;
      return a!=null&&a.hasWindowFocus()&&a.visible&&a.clickStopFixture();
    });
    new Handler(Looper.getMainLooper()).post(task);
    return task.get(5,java.util.concurrent.TimeUnit.SECONDS);
  }
  static void install(Context c)throws IOException{
    if(!"ranchu".equals(Build.HARDWARE)||!c.getPackageName().endsWith("fielddemo"))throw new SecurityException();
    try(InputStream stream=c.getAssets().open("sample.pcm")){
      ByteArrayOutputStream out=new ByteArrayOutputStream();
      byte[] chunk=new byte[8192];
      for(int n;(n=stream.read(chunk))>0;)out.write(chunk,0,n);
      pcm=out.toByteArray();if(pcm.length<64000)throw new IOException();
    }
  }
  static int getMinBufferSize(int r,int f,int e){return 16000;}
  static final class Builder {
    Builder setAudioSource(int i){return this;}
    Builder setAudioFormat(AudioFormat f){return this;}
    Builder setBufferSizeInBytes(int i){return this;}
    FixtureMic build(){if(pcm==null)throw new IllegalStateException();return new FixtureMic();}
  }
  private volatile boolean on;private int pos;
  private byte[] keyword;
  static volatile int wakePosition,wakeLength;
  static FixtureMic wake(Context c)throws IOException{
    if(!"ranchu".equals(Build.HARDWARE)||!c.getPackageName().endsWith("fielddemo"))throw new SecurityException();
    FixtureMic input=new FixtureMic();
    try(InputStream in=c.getAssets().open("wake.pcm");ByteArrayOutputStream buf=new ByteArrayOutputStream()){
      byte[] b=new byte[4096];
      for(int n;(n=in.read(b))>0;)buf.write(b,0,n);
      input.keyword=buf.toByteArray();wakeLength=input.keyword.length;wakePosition=0;
    }
    return input;
  }
  boolean setPreferredDevice(AudioDeviceInfo d){return true;}
  AudioDeviceInfo getRoutedDevice(){return null;}
  void startRecording(){if(keyword==null)starts++;on=true;}
  void stop(){on=false;}
  void release(){on=false;}
  int getRecordingState(){return on?3:0;}
  int read(byte[] out,int offset,int len,int mode){
    if(!on)return -1;SystemClock.sleep(1000L*len/32000);
    if(!on)return -1;
    if(keyword!=null){
      for(int i=0;i<len;i++)out[offset+i]=pos+i<keyword.length?keyword[pos+i]:0;
      pos+=len;wakePosition=pos;return len;
    }
    for(int i=0;i<len;i++)out[offset+i]=pcm[(pos+i)%pcm.length];
    pos+=len;return len;
  }
  static String report(Context c,String method)throws Exception{
    Notebook db=Notebook.get(c);
    if(method.equals("capture_tap_stop"))return tapStop()?"clicked":"unavailable";
    if(method.equals("capture_init")){
      if(CaptureService.active()!=null||GlassPad.active())return "in_use";
      VoiceRecording.enable(c,false);
      db.getWritableDatabase().delete("take",null,null);
      install(c);starts=0;return "ready";
    }
    if(method.equals("capture_kind")){
      CaptureService s=CaptureService.active();
      return s==null?"idle":s.ongoing()?"continuous":"limited";
    }
    if(method.equals("capture_running"))return (CaptureService.active()!=null?"active":"idle")+starts;
    if(method.equals("capture_wake"))return wakeLength>0&&wakePosition>wakeLength-68000?"keyword":"negative";
    if(method.equals("capture_voice"))return VoiceRecording.enabled(c)?"enabled":"disabled";
    if(method.equals("capture_left"))return Long.toString(android.database.DatabaseUtils.queryNumEntries(db.getReadableDatabase(),"block"));
    List<Notebook.Book> all=db.list(0);
    if(all.isEmpty())return "empty";
    Notebook.Book b=all.get(0);
    if(method.equals("capture_erase"))return db.erase(b.id)?"deleted":"in_use";
    String lines=db.contents(b.id);
    if(b.kind==Notebook.LENS){
      return b.done&&b.n==2&&b.seconds==0&&lines.contains("台北車站")&&lines.contains("導航到公園")?"two_notes":"wrong";
    }
    if(b.kind==Notebook.PHONE)return b.done&&b.n>0&&b.seconds==0?"text_only":"pending";
    if(!b.done||b.n<1||b.seconds<2||pcm==null)return "pending";
    int n=0;
    for(int i=0;i<b.seconds;i++){
      byte[] sound=db.sound(b.id,i);
      if(sound==null||sound.length==0)return "missing_audio";
      for(byte x:sound)if(pcm[(n++)%pcm.length]!=x)return "different_audio";
    }
    if(n/32!=b.elapsed)return "wrong_duration";
    return lines.length()>9?"exact_audio":"no_text";
  }
}
