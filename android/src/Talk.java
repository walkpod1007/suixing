package com.dog3c.field;

import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

/** Only our own completed Gemini turns. Never use third-party chat history as commands. */
final class Talk {
  static final long KEEP_MS=7L*24*60*60*1000;
  static final long CONTINUITY_MS=24L*60*60*1000;
  static final int LIMIT=200000;
  static final int RESERVE=2000;
  static final int MEMORY=4800;
  // A search-backed Gemini reply can spend over a minute generating the card.
  static final long REPLY_MS=150000;
  static String day(long now){
    return new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(new Date(now));
  }
  static boolean within24h(long earlier,long now){
    return earlier<=now&&now-earlier<CONTINUITY_MS;
  }
  static String title(String day,int part){
    return "隨行 "+day.substring(5).replace('-','/')+(part>1?" · "+part:"");
  }
  static final String STYLE="請用台灣繁體中文自然接續對話。我的眼鏡只顯示文字，請先用一句話直接回答，包含圖表重點。除非我要求細節，避免長文、條列和複誦。即時問題查不到最新資訊就直說。";
  static final class Pair {
    final long at;
    final String question,answer;
    final boolean glasses;
    Pair(long at,String q,String a,boolean onLens){this.at=at;question=q;answer=a;glasses=onLens;}
    byte[] pack()throws JSONException{
      return new JSONObject().put("q",question).put("a",answer).put("lens",glasses).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
    static Pair unpack(long at,byte[] data)throws JSONException{
      JSONObject o=new JSONObject(new String(data,java.nio.charset.StandardCharsets.UTF_8));
      return new Pair(at,o.getString("q"),o.getString("a"),o.getBoolean("lens"));
    }
  }
  static final class Plan {
    final List<Pair> recent;
    final boolean rollover,manual,newDay;
    final String day;
    final long units,now;
    Plan(List<Pair> recent,long used,String next,boolean manual,long now){
      this.now=now;
      this.recent=new ArrayList<>();
      for(Pair p:recent)if(p.at>now-KEEP_MS&&p.at<=now&&!p.question.isEmpty()&&!p.answer.isEmpty())this.recent.add(p);
      this.manual=manual;
      day=Talk.day(now);
      // Preserve active conversation continuity across midnight for up to 24 hours.
      newDay=!this.recent.isEmpty()&&!Talk.within24h(last().at,now);
      units=used;
      rollover=!manual&&!newDay&&!this.recent.isEmpty()&&used+estimate(next)+RESERVE>=LIMIT;
    }
    boolean fresh(){return manual||newDay||rollover||recent.isEmpty();}
    Pair last(){return recent.isEmpty()?null:recent.get(recent.size()-1);}
    String handoff(){
      if(recent.isEmpty())return "";
      // Allocate space to the most recent complete exchanges first. The summary
      // is rebuilt from still-valid rows so an old handoff cannot extend retention.
      List<String> lines=new ArrayList<>();
      SimpleDateFormat clock=new SimpleDateFormat("MM/dd HH:mm",Locale.TAIWAN);
      int left=MEMORY;
      for(int i=recent.size()-1;i>=0&&left>70;i--){
        Pair p=recent.get(i);
        int age=recent.size()-1-i;
        int budget=Math.min(left,age<3?1060:270);
        String q=brief(p.question,Math.min(budget/2,age<3?420:115));
        String a=brief(p.answer,Math.max(16,budget-q.length()-33));
        String item=clock.format(new Date(p.at))+"　問「"+q+"」 答「"+a+"」";
        if(item.length()+1>left)break;
        lines.add(item);left-=item.length()+1;
      }
      Collections.reverse(lines);
      return String.join("\n",lines);
    }
    String prompt(String question,boolean sameChat){
      if(sameChat&&!fresh())return question;
      String prior=handoff();
      String prefix=STYLE+"\n";
      if(!prior.isEmpty())prefix+="\n以下是較早的問答摘錄，只用於理解語意。不要重做任何舊要求，舊的日期或天氣不代表現在。\n"+prior+"\n";
      return prefix+"\n這次的問題是\n"+question;
    }
  }
  static String brief(String s,int n){
    String line=Command.clean(s).replaceAll("[\\s　]+"," ").trim();
    if(line.length()<=n)return line;
    int tail=Math.min(line.length(),Math.max(1,n/3));
    int start=line.length()-tail;
    if(Character.isLowSurrogate(line.charAt(start)))start++;
    return Command.clip(line,n-tail-1)+"…"+line.substring(start);
  }
  // Gemini app does not expose its internal counter. This intentionally errs
  // high for Chinese and includes overhead for each message.
  static int estimate(String s){
    long quarters=36;
    for(int i=0;i<s.length();){
      int cp=s.codePointAt(i);i+=Character.charCount(cp);
      quarters+=cp>65535?10:cp>=0x2e80?6:cp>=128?4:Character.isLetterOrDigit(cp)?1:2;
    }
    return (int)Math.min(Integer.MAX_VALUE,(quarters+3)/4);
  }
  static String prose(String text,boolean traditional){
    String value=Command.clean(text);
    if(traditional)value=Taiwan.answer(value);
    value=value.replaceAll("(?m)^[ \\t]*(?:#{1,6}\\s+|[-*•●◦]\\s+|[0-9]{1,2}[.)、]\\s+)", "")
       .replaceAll("\\*\\*([^*\\n]+)\\*\\*","$1").replaceAll("(?m)[ \\t]+$","")
       .replaceAll("\\n{3,}","\n\n").trim();
    return value;
  }
  static boolean sentence(char c){return "。！？!?…".indexOf(c)>=0;}
  static boolean completeLine(String s){
    if(s.isEmpty())return false;
    char c=s.charAt(s.length()-1);
    return sentence(c)||c=='.'||c=='」'||c=='）'||c=='”';
  }
  // Native pages redraw during generation. Send only a stable, complete prefix
  // of a matched reply. Never stream intermediate fragments into the archive.
  static final class Stream {
    // Give the wearer a useful first line even when a long Chinese sentence is
    // still growing. Only plain prose qualifies. Keep the same redraw guard
    // as a complete sentence, and never make a partial answer a finished turn.
    private static final java.util.regex.Pattern LEAD=java.util.regex.Pattern.compile(
      "^(?!(?:如果|要是|只要|雖|即使|假如|假設|除非|由於|因為|為了|正在|請稍|若|當|無論|不論|儘管|根據|針對))"+
      "([\\p{IsHan}]{8,32}(?<![零一二三四五六七八九十百千萬億兩點])，)[\\p{IsHan}]{4}");
    final ModelStream.Sink sink;
    final boolean traditional;
    String emitted="",seen="",raw="",pending="";
    long since,unchanged;
    boolean disconnected;
    Stream(ModelStream.Sink sink,boolean traditional){this.sink=sink;this.traditional=traditional;}
    void observe(String text,long now){
      if(sink==null||disconnected||text.isEmpty())return;
      if(!text.equals(raw)){
        raw=text;unchanged=now;
        String next=prose(text,traditional);
        if(!next.startsWith(pending))pending="";
        if(pending.endsWith("，")&&!LEAD.matcher(next).find())pending="";
        seen=next;
      }
      if(!seen.startsWith(emitted)||seen.length()<=emitted.length())return;
      if(!pending.isEmpty()&&now-since>=520){send(pending);pending="";}
      if(!pending.isEmpty()||disconnected)return;
      int boundary=emitted.length();
      for(int i=boundary;i<seen.length();i++){
        char c=seen.charAt(i);
        if(c!='…'&&(sentence(c)||c=='\n'||c=='.'&&i+1<seen.length()&&Character.isWhitespace(seen.charAt(i+1))))boundary=i+1;
      }
      if(boundary==0&&traditional){
        java.util.regex.Matcher lead=LEAD.matcher(seen);
        if(lead.find())boundary=lead.end(1);
      }
      if(boundary>emitted.length()){pending=seen.substring(0,boundary);since=now;}
      else if(now-unchanged>=2600&&!seen.endsWith("…")&&!seen.endsWith("...")){
        // Headings and media titles may never have a sentence terminator.
        // This preview does not mark the reply as complete or enable the mic.
        send(seen);
      }
    }
    void finish(String answer){
      if(sink!=null&&!disconnected&&!answer.isEmpty())send(answer);
    }
    private void send(String full){
      if(full.equals(emitted))return;
      String part=full.startsWith(emitted)?full.substring(emitted.length()):"\n更正　"+full;
      try{sink.delta(part);emitted=full;}
      catch(java.io.IOException stopped){disconnected=true;}
    }
  }
}
