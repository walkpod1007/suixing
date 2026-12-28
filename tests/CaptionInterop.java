package com.dog3c.field;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Receives a synthetic corpus from wire-interop.mjs on stdin. No device or model. */
public final class CaptionInterop {
  private static String read(String raw) {
    return new String(Base64.getDecoder().decode(raw),StandardCharsets.UTF_8);
  }
  public static void main(String[] args)throws IOException {
    CaptionWire decoder=new CaptionWire();
    BufferedReader input=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.US_ASCII));
    String row;
    int n=0,packets=0,worst=0;
    while((row=input.readLine())!=null){
      String[] tokens=row.split(" ");
      String lang=tokens[0],original=read(tokens[1]);
      if(original.trim().isEmpty()||CaptionWire.bytes(original)>63||tokens.length<3)
        throw new AssertionError("Bad corpus sample "+n);
      for(int i=2;i<tokens.length;i++){
        String packet=read(tokens[i]);
        if(CaptionWire.bytes(packet)>10)throw new AssertionError("Oversized packet "+n);
        String result=decoder.receive(packet,lang,1200L*packets++);
        String expected=i==tokens.length-1?original:"";
        if(!result.equals(expected))throw new AssertionError("Lost or changed text at sample "+n+" index "+i);
      }
      if(decoder.count()!=0)throw new AssertionError("Incomplete final "+n);
      worst=Math.max(worst,tokens.length-2);
      n++;
    }
    if(n<1000)throw new AssertionError("Corpus not complete");
    System.out.println("PASS SpareScript to Android Java: "+n+" full lines, "+packets+" packets, max "+worst+" parts");
  }
}
