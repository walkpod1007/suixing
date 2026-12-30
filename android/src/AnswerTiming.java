package com.dog3c.field;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import org.json.JSONObject;

/** Monotonic, per-reader measurements. No transcript, identifier, or wall time. */
final class AnswerTiming {
  private final LongSupplier clock;
  private final long zero;
  private long gap=-1,work=-1,submit=-1,source=-1,preview=-1,write=-1,finish=-1;
  private boolean failed;

  AnswerTiming(){this(System::nanoTime);}
  AnswerTiming(LongSupplier clock){this.clock=clock;zero=clock.getAsLong();}
  private long ms(){return TimeUnit.NANOSECONDS.toMillis(clock.getAsLong()-zero);}
  synchronized void lastPart(long stamp){
    if(gap<0&&zero-stamp>=0)gap=TimeUnit.NANOSECONDS.toMillis(zero-stamp);
  }
  synchronized void begin(){if(work<0&&finish<0)work=ms();}
  synchronized void submitted(){if(submit<0&&finish<0)submit=ms();}
  synchronized void sourceText(){if(source<0&&finish<0)source=ms();}
  private synchronized void published(){if(preview<0&&finish<0)preview=ms();}
  synchronized void complete(boolean error){
    if(finish>=0)return;
    failed=error;
    finish=ms();
    if(!error&&preview<0)preview=finish;
  }
  // Called only AFTER the matching GET response has been flushed to Spare.
  // This cannot measure the BLE hop or the moment the wearer sees the pixels.
  synchronized void flushed(String expectedId,String response){
    if(write>=0||preview<0||failed)return;
    try{
      JSONObject data=new JSONObject(response);
      String info=data.optString("info","");
      if(info.length()!=18||"ld".indexOf(info.charAt(17))<0)return;
      int id=Integer.parseInt(info.substring(0,5));
      int page=Integer.parseInt(info.substring(5,9));
      int pages=Integer.parseInt(info.substring(9,13));
      int first=Integer.parseInt(info.substring(13,17));
      if(!Integer.toString(id).equals(expectedId)||page<first||page>pages||first<=1)return;
      write=ms();
    }catch(Exception ignored){ /* Never fail a valid answer for instrumentation. */ }
  }
  synchronized String report(){
    return "lastPartToCommitMs="+gap+" workMs="+work+" submitMs="+submit+
      " sourceTextMs="+source+" previewMs="+preview+" spareWriteMs="+write+
      " finishMs="+finish+" failed="+failed;
  }
  // Only the short-lived callback retains the reader. The measurements never do.
  private static final class Observed implements ModelStream.Sink {
    final AnswerTiming timing;
    final ModelStream.Sink next;
    Observed(AnswerTiming timing, ModelStream.Sink next){this.timing=timing;this.next=next;}
    public void delta(String value)throws IOException{
      next.delta(value);
      if(value!=null&&!value.trim().isEmpty())timing.published();
    }
  }
  ModelStream.Sink observe(ModelStream.Sink next){return new Observed(this,next);}
  static AnswerTiming of(ModelStream.Sink sink){
    return sink instanceof Observed?((Observed)sink).timing:null;
  }
}
