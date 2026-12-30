package com.dog3c.field;

import java.io.*;
import java.util.Arrays;

/**
 * A QuickTime video track of lossless RGBA PNG samples. One independently
 * decodable sample per HUD change, held for its actual time in milliseconds.
 * No black matte, chroma subsampling, audio track or device metadata.
 */
final class AlphaMovie {
  static final int WIDTH=1080,HEIGHT=440;
  private static final int MAX=3600,MAX_MS=1201000,MAX_BYTES=WIDTH*HEIGHT*5;
  private static final long PNG=0x89504e470d0a1a0aL;
  interface Source { void render(int index,OutputStream png)throws IOException; }
  private static void check(boolean ok)throws IOException{
    if(!ok)throw new IOException("Invalid lens movie");
  }
  private final RandomAccessFile file;
  private AlphaMovie(RandomAccessFile f){file=f;}
  private long begin(String type)throws IOException{
    long pos=file.getFilePointer();file.writeInt(0);file.writeBytes(type);return pos;
  }
  private void end(long pos)throws IOException{
    long stop=file.getFilePointer();check(stop<=Integer.MAX_VALUE);
    file.seek(pos);file.writeInt((int)(stop-pos));file.seek(stop);
  }
  private void ints(int... values)throws IOException{for(int v:values)file.writeInt(v);}
  private void matrix()throws IOException{ints(65536,0,0,0,65536,0,0,0,0x40000000);}
  static void write(File target,int[] holds,Source source)throws IOException{
    try(RandomAccessFile out=new RandomAccessFile(target,"rw")){
      new AlphaMovie(out).encode(holds,source);
    }
  }
  private void encode(int[] holds,Source source)throws IOException{
    int n=holds.length;
    check(n>0&&n<=MAX);
    int duration=0;
    for(int hold:holds){check(hold>0&&hold<=MAX_MS-duration);duration+=hold;}
    int[] sizes=new int[n],offsets=new int[n];
    file.setLength(0);
    long ft=begin("ftyp");file.writeBytes("qt  ");ints(512);file.writeBytes("qt  ");end(ft);
    long data=begin("mdat");
    ByteArrayOutputStream bytes=new ByteArrayOutputStream(32768);
    for(int i=0;i<n;i++){
      if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
      bytes.reset();source.render(i,bytes);
      sizes[i]=bytes.size();
      check(sizes[i]>=33&&sizes[i]<=MAX_BYTES&&file.getFilePointer()+sizes[i]<Integer.MAX_VALUE);
      offsets[i]=(int)file.getFilePointer();
      bytes.writeTo(new OutputStream(){
        public void write(int b)throws IOException{file.write(b);}
        public void write(byte[] b,int start,int len)throws IOException{file.write(b,start,len);}
      });
    }
    end(data);
    long movie=begin("moov"),header=begin("mvhd");
    ints(0,0,0,1000,duration,65536,0x01000000,0,0);matrix();ints(0,0,0,0,0,0,2);end(header);
    long track=begin("trak"),tk=begin("tkhd");
    ints(7,0,0,1,0,duration,0,0,0,0);matrix();ints(WIDTH<<16,HEIGHT<<16);end(tk);
    long media=begin("mdia"),md=begin("mdhd");
    ints(0,0,0,1000,duration,0);end(md);
    long handler=begin("hdlr");ints(0);file.writeBytes("mhlrvide");ints(0,0,0);
    file.writeByte(5);file.writeBytes("Video");end(handler);
    long minf=begin("minf"),vm=begin("vmhd");
    ints(1,0,0);end(vm);
    long dinf=begin("dinf"),dref=begin("dref");ints(0,1);
    long url=begin("url ");ints(1);end(url);end(dref);end(dinf);
    long tables=begin("stbl"),sd=begin("stsd");ints(0,1);
    long png=begin("png ");
    ints(0,1,0,0,0,0);file.writeShort(WIDTH);file.writeShort(HEIGHT);
    ints(72<<16,72<<16,0);file.writeShort(1);
    file.writeByte(3);file.writeBytes("PNG");file.write(new byte[28]);
    file.writeShort(32);file.writeShort(-1);end(png);end(sd);
    long times=begin("stts");ints(0,n);for(int hold:holds)ints(1,hold);end(times);
    long chunks=begin("stsc");ints(0,1,1,1,1);end(chunks);
    long sz=begin("stsz");ints(0,0,n);ints(sizes);end(sz);
    long co=begin("stco");ints(0,n);ints(offsets);end(co);
    end(tables);end(minf);end(media);end(track);end(movie);
  }

  // Read only the tables we wrote, and only for private app recordings.
  // Android VideoView cannot reliably play a QuickTime alpha track.
  static final class Index {
    final int[] ends,offsets,sizes;
    final int duration;
    private static long atom(RandomAccessFile f,long parent,String name)throws IOException{
      long at=parent<0?0:parent+8,limit=f.length();
      if(parent>=0){f.seek(parent);limit=parent+f.readInt();check(limit<=f.length());}
      while(at+8<=limit){
        f.seek(at);int size=f.readInt();check(size>=8&&size<=limit-at);
        int type=f.readInt();
        if(type==((name.charAt(0)<<24)|(name.charAt(1)<<16)|(name.charAt(2)<<8)|name.charAt(3)))return at;
        at+=size;
      }
      throw new IOException("Missing movie table");
    }
    Index(RandomAccessFile f)throws IOException{
      long tables=-1;
      for(String part:new String[]{"moov","trak","mdia","minf","stbl"})tables=atom(f,tables,part);
      long times=atom(f,tables,"stts");
      f.seek(times+12);int n=f.readInt();check(n>=1&&n<=MAX);
      ends=new int[n];offsets=new int[n];sizes=new int[n];int ms=0;
      for(int i=0;i<n;i++){
        check(f.readInt()==1);int delta=f.readInt();check(delta>0&&delta<=MAX_MS-ms);
        ends[i]=ms+=delta;
      }
      duration=ms;
      f.seek(atom(f,tables,"stsz")+12);check(f.readInt()==0&&f.readInt()==n);
      for(int i=0;i<n;i++){int size=f.readInt();check(size>=33&&size<=MAX_BYTES);sizes[i]=size;}
      long data=atom(f,-1,"mdat");f.seek(data);long end=data+f.readInt(),next=data+8;
      f.seek(atom(f,tables,"stco")+12);check(f.readInt()==n);
      for(int i=0;i<n;i++){
        offsets[i]=f.readInt();check(offsets[i]==next&&sizes[i]<=end-next);next+=sizes[i];
      }
      check(next==end);
    }
    int at(int ms){
      int i=Arrays.binarySearch(ends,ms);
      return Math.min(ends.length-1,i<0?-1-i:i+1);
    }
    byte[] frame(RandomAccessFile f,int i)throws IOException{
      check(i>=0&&i<ends.length);
      f.seek(offsets[i]);check(f.readLong()==PNG&&f.readInt()==13&&f.readInt()==0x49484452);
      check(f.readInt()==WIDTH&&f.readInt()==HEIGHT&&f.readUnsignedShort()==0x0806);
      byte[] data=new byte[sizes[i]];f.seek(offsets[i]);f.readFully(data);return data;
    }
  }
}
