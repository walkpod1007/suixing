package com.dog3c.field;

import android.content.Context;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import android.os.SystemClock;

/** No cloud fallback. Load at most one language pair. Drop its weights after idle. */
final class PocketTranslator {
  private static native long openModel(String encoder,String decoder);
  private static native int[] runModel(long handle,int[] ids);
  private static native void closeModel(long handle);
  private static final ExecutorService lane=Executors.newSingleThreadExecutor(r->new Thread(r,"field-marian"));
  private static final ScheduledExecutorService clock=Executors.newSingleThreadScheduledExecutor(r->new Thread(r,"field-marian-idle"));
  private static ScheduledFuture<?> cleanup;
  private static long handle;
  private static WordPieces pieces;
  private static String language="";
  private static final AtomicLong sequence=new AtomicLong();
  static volatile long lastCost;
  static volatile String health="idle";
  private static void release(){
    if(handle!=0)closeModel(handle);handle=0;pieces=null;language="";
  }
  private static void expire(){
    final long tag=sequence.incrementAndGet();
    if(cleanup!=null)cleanup.cancel(false);
    cleanup=clock.schedule(()->lane.execute(()->{if(sequence.get()==tag)release();}),90,TimeUnit.SECONDS);
  }
  static void clear(){lane.execute(()->{sequence.incrementAndGet();release();});}
  private static String load(Context c,String lang)throws IOException{
    if(!("ja".equals(lang)||"en".equals(lang)))throw new IOException("language");
    if(language.equals(lang)&&handle!=0)return "";
    release();
    System.loadLibrary("onnxruntime");System.loadLibrary("fieldmt");
    Assistant.prepare(c);
    if(!Taiwan.ready())throw new IOException("conversion");
    File dir=new File(c.getNoBackupFilesDir(),"marian-1-"+lang);
    if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("disk");
    String base="interpreter/"+lang+"/";
    File e=new File(dir,"encoder.onnx"),d=new File(dir,"decoder.onnx");
    long el="ja".equals(lang)?52721400L:52899742L,dl="ja".equals(lang)?92841154L:59842102L;
    if(dir.getUsableSpace()<((e.length()==el?0:el)+(d.length()==dl?0:dl)+8000000L))return "space";
    copy(c,dir,base,e,el);copy(c,dir,base,d,dl);
    WordPieces lex=new WordPieces(c.getAssets().open(base+"vocab.bin"));
    if(lex.bpe!="ja".equals(lang))throw new IOException("vocab");
    handle=openModel(e.getAbsolutePath(),d.getAbsolutePath());
    if(handle==0)return "model";
    language=lang;pieces=lex;return "";
  }
  private static void copy(Context c,File dir,String base,File dst,long expected)throws IOException{
    if(dst.isFile()&&dst.length()==expected)return;
    File tmp=File.createTempFile("graph",".part",dir);
    try{
      try(InputStream in=c.getAssets().open(base+dst.getName());FileOutputStream out=new FileOutputStream(tmp)){
        byte[] buf=new byte[128*1024];int n;
        while((n=in.read(buf))!=-1)out.write(buf,0,n);
        out.getFD().sync();
      }
      if(tmp.length()!=expected||!tmp.renameTo(dst))throw new IOException("copy");
    }finally{if(tmp.exists())tmp.delete();}
  }
  static Future<String> warm(Context context,String lang){
    Context c=context.getApplicationContext();
    return lane.submit(()->{
      try{String issue=load(c,lang);health=issue.isEmpty()?"ready":issue;return issue;}
      catch(Exception|LinkageError bad){release();health="model";return "model";}
      finally{expire();}
    });
  }
  static final class Output{
    final String value,issue;
    Output(String value,String issue){this.value=value;this.issue=issue;}
    boolean ok(){return issue.isEmpty()&&!value.isEmpty();}
  }
  static Output translate(Context context,String lang,String text){
    if("auto".equals(lang)){
      String detected=InterpretText.detect(text);
      if(detected.isEmpty())return new Output("",text!=null&&text.length()>560?"long":"wrong");
      return translate(context,detected,text);
    }
    Context c=context.getApplicationContext();
    String reject=InterpretText.check(lang,text);
    if(!reject.isEmpty())return new Output("",reject);
    Future<Output> result=lane.submit(()->{
      long started=SystemClock.elapsedRealtime();
      try{
        Assistant.prepare(c);
        ArrayList<String> answers=new ArrayList<>();
        for(String s:InterpretText.clauses(text,lang)){
          if(Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()-started>8500L)return new Output("","long");
          String out=TravelTerms.match(lang,s);
          if(out.isEmpty())out=InterpretText.greeting(lang,s);
          if(out.isEmpty()){
            String problem=load(c,lang);
            if(!problem.isEmpty())return new Output("",problem);
            int[] ids=pieces.encode(s);
            if(ids.length<2||ids.length>128)return new Output("","long");
            out=InterpretText.polish(pieces.decode(runModel(handle,ids)));
          }
          if(out.isEmpty()||!InterpretText.hasHan(out))return new Output("","uncertain");
          answers.add(out);
        }
        StringBuilder b=new StringBuilder();
        for(String answer:answers){
          if(b.length()>0&&"，、：。！？…".indexOf(b.charAt(b.length()-1))<0)b.append("，");
          b.append(answer);
        }
        return b.length()==0?new Output("","empty"):new Output(Taiwan.answer(b.toString()),"");
      }catch(Exception|LinkageError bad){release();return new Output("","model");}
      finally{lastCost=SystemClock.elapsedRealtime()-started;expire();}
    });
    try{
      Output answer=result.get(11,TimeUnit.SECONDS);
      health=answer.ok()?"ok":answer.issue;return answer;
    }catch(Exception ex){result.cancel(true);health="timeout";return new Output("","timeout");}
  }
}
