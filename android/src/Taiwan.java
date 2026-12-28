package com.dog3c.field;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** The same OpenCC tables are used on the phone and on the lens. Conversion is local. */
final class Taiwan {
  private static volatile Tables active;
  private static final class Table {
    final Map<String,String> words;
    final byte[] lengths=new byte[65536];
    Table(int count){words=new HashMap<>(count);}
    void add(String from,String to){
      words.put(from,to);int c=from.charAt(0);lengths[c]=(byte)Math.max(lengths[c],from.length());
    }
    String convert(String text,Table phrases){
      StringBuilder out=new StringBuilder(text.length());
      for(int i=0;i<text.length();){
        char first=text.charAt(i);
        int max=Math.max(lengths[first],phrases==null?0:phrases.lengths[first]);
        int end=Math.min(i+max,text.length());
        String value=null;
        for(;end>i;end--){
          String key=text.substring(i,end);
          if(phrases!=null)value=phrases.words.get(key);
          if(value==null)value=words.get(key);
          if(value!=null)break;
        }
        if(value!=null){out.append(value);i=end;}
        else{int cp=text.codePointAt(i);out.appendCodePoint(cp);i+=Character.charCount(cp);}
      }
      return out.toString();
    }
  }
  private static final class Tables {
    final Table[] tables={new Table(1536),new Table(76000),new Table(90),new Table(1300)};
    Tables(InputStream in)throws IOException{
      try(BufferedReader reader=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8),65536)){
        String line;
        while((line=reader.readLine())!=null){
          int split=line.indexOf('\t',2);
          if(split<3||line.charAt(0)<'0'||line.charAt(0)>'3')throw new IOException("dictionary");
          tables[line.charAt(0)-'0'].add(line.substring(2,split),line.substring(split+1));
        }
      }
      if(tables[1].words.size()!=53804||tables[3].words.size()!=818)throw new IOException("dictionary length");
    }
    String convert(String text,boolean localTerms){
      String traditional=tables[1].convert(tables[0].convert(text,null),null);
      return tables[2].convert(traditional,localTerms?tables[3]:null).replace('臺','台');
    }
  }
  static boolean ready(){return active!=null;}
  static synchronized void load(InputStream stream)throws IOException{
    if(ready()){stream.close();return;}
    active=new Tables(stream);
  }
  static String spoken(String s){return convert(s,false);}
  static String answer(String s){return convert(s,true);}
  private static String convert(String s,boolean terms){
    Tables t=active;
    if(t==null||s==null||s.isEmpty())return s;
    return t.convert(s,terms);
  }
  static boolean chinese(String target){return target.isEmpty()||target.equals("繁體中文");}
  // A phrase may straddle token boundaries. Release Chinese text one clause at a time.
  static final class Stream implements ModelStream.Sink {
    private final ModelStream.Sink downstream;
    private final StringBuilder pending=new StringBuilder(),delivered=new StringBuilder();
    Stream(ModelStream.Sink sink){downstream=sink;}
    public void delta(String part)throws IOException{
      pending.append(part);
      int end=0;
      for(int i=0;i<pending.length();i++){
        if("！？，。；、：\n!?;,".indexOf(pending.charAt(i))>=0)end=i+1;
      }
      if(end==0&&pending.length()>90)end=Command.clip(pending.toString(),72).length();
      if(end>0)flush(end);
    }
    private void flush(int n)throws IOException{
      String converted=answer(pending.substring(0,n));
      pending.delete(0,n);
      downstream.delta(converted);delivered.append(converted);
    }
    String finish(String complete)throws IOException{
      if(delivered.length()==0&&pending.length()==0)return answer(complete);
      if(pending.length()>0)flush(pending.length());
      return delivered.toString().trim();
    }
  }
}
