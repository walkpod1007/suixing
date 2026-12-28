package com.dog3c.field;

import java.util.*;

/** Forward 16 kHz PCM to a local recognizer. Save one second per audio block only
 * when explicitly requested, retaining the last short block without zero padding. */
final class AudioPipe {
  static final int RATE=16000,PER_SECOND=32000;
  static final long LIMIT=PER_SECOND*1800L;
  static long capacity(boolean continuous){return continuous?PER_SECOND*(long)(Integer.MAX_VALUE-1):LIMIT;}
  static boolean diskLow(long free){return free<64L*1024*1024;}
  private final long limit;
  interface Sink {
    void write(int seq,long afterMs,byte[] bytes)throws Exception;
  }
  final Sink sink;
  private final byte[] pending=new byte[PER_SECOND];
  private int fill,seq;
  private long total;
  private boolean closed;
  AudioPipe(Sink s){this(s,false);}
  AudioPipe(Sink s,boolean continuous){sink=s;limit=capacity(continuous);}
  long elapsed(){return total*1000/PER_SECOND;}
  boolean full(){return total>=limit;}
  void feed(byte[] data,int length)throws Exception{
    if(closed||data==null||length>data.length||length<=0||(length&1)!=0)throw new IllegalArgumentException();
    int n=(int)Math.min(limit-total,length);
    if(sink==null){total+=n;return;}
    for(int i=0;i<n;){
      int part=Math.min(n-i,pending.length-fill);
      System.arraycopy(data,i,pending,fill,part);
      fill+=part;i+=part;total+=part;
      if(fill==pending.length)flush();
    }
  }
  private void flush()throws Exception{
    if(sink!=null&&fill>0){
      byte[] data=Arrays.copyOf(pending,fill);
      sink.write(seq,elapsed(),data);
      seq++;Arrays.fill(pending,(byte)0);fill=0;
    }
  }
  void end()throws Exception{if(!closed){closed=true;flush();}}
  static int level(byte[] x,int len){
    int peak=0;
    for(int i=0;i+1<len;i+=2)peak=Math.max(peak,Math.abs((short)((x[i]&255)|(x[i+1]<<8))));
    return peak==0?0:(int)Math.min(100,100*Math.sqrt(peak/32768.0));
  }
}
