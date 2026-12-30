package com.dog3c.field;

import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Private reader. No notification, web service, or additional microphone. */
final class LensReader {
  static final int ROWS=4, COMPACT_ROWS=5;
  static final long LIFE=TimeUnit.MINUTES.toNanos(12);
  static final class Turn {
    final String id,prompt,day;
    final AnswerTiming timing=new AnswerTiming();
    final long born=System.nanoTime();
    final long createdAt;
    final String spoken;
    private List<String> question;
    private String text="";
    private boolean dense,eligible,lastPage;
    private boolean transientPrompt;
    private long promptedAt;
    private String tool="";
    private List<String> answer=Collections.emptyList();
    private String state="wait";
    private StringBuilder live=new StringBuilder();
    Turn(String id,String raw){this(id,raw,false,System.currentTimeMillis());}
    Turn(String id,String raw,boolean conversation){this(id,raw,conversation,System.currentTimeMillis());}
    Turn(String id,String raw,boolean conversation,long nowMs){
      createdAt=nowMs;this.id=id;prompt=raw;day=Talk.day(createdAt);
      spoken=Taiwan.spoken(raw);dense=conversation;question=wrap(spoken,dense);
      if(conversation){
        Command.Kind k=Command.parse(raw,"繁體中文","walking").kind;
        switch(k){
          case ROUTE:case TURN:case TURN_DEMO:case WALK_HOME:case WALK_PLAN:case WALK_START:tool="n";break;
          case RECORD:tool="c";break;
          default:break;
        }
        eligible=k==Command.Kind.ASK||k==Command.Kind.TRANSLATE||k==Command.Kind.MODEL||k==Command.Kind.HELP||k==Command.Kind.TEST;
      }
    }
    synchronized void delta(String part){
      if(!state.equals("wait")&&!state.equals("live"))return;
      live.append(part);
      if(live.length()>26000)return;
      text=live.toString();answer=wrap(text,dense);if(!answer.isEmpty())state="live";
    }
    synchronized void complete(String text,boolean error){
      this.text=text;answer=wrap(text,dense);
      if(answer.isEmpty()){error=true;this.text="請在 Pixel 查看本次回答。";answer=Collections.singletonList(this.text);}
      live=null;state=error?"error":"done";timing.complete(error);
    }
    synchronized boolean transientPrompt(){return transientPrompt;}
    // A prompt or live panel is explicitly marked by the local router. A
    // generated model answer can never select a navigation or recording screen.
    synchronized void complete(AgentServer.Reply reply){
      if(reply.preview!=null){
        transientPrompt=true;eligible=false;tool="";
        delta(reply.text);
        reply.preview.whenComplete((result,error)->complete(error==null&&result!=null?result:
          AgentServer.Reply.failure("規劃未完成，請重新說目的地。")));
        return;
      }
      if("alert".equals(reply.icon)){
        tool="";eligible=false;
      }else if(reply.listenNext){
        transientPrompt=true;tool="";eligible=dense;promptedAt=System.nanoTime();
      }else if(!reply.panel.isEmpty()){
        if(dense)tool=reply.panel;
        eligible=false;
      }else if(reply.end&&"nav".equals(reply.icon)){
        eligible=false;
      }else if("info".equals(reply.icon)){
        tool="";eligible=false;
      }
      complete(reply.text,"alert".equals(reply.icon));
    }
    // A locating ticket stays on the same live reader page while the
    // pending route future runs. Never replace a completed answer or chat.
    synchronized void routeProgress(String hint){
      if(!transientPrompt||!"live".equals(state)||hint.isEmpty())return;
      text="Google Maps　·　步行\n"+(hint.contains("規劃")?"正在規劃路線":"正在定位")+
        "\n"+hint.replace("　·　","\n")+"\n備妥後再說「開始步行」。";
      answer=wrap(text,dense);
    }
    synchronized String panel(String requested){
      return id.equals(requested)&&"done".equals(state)&&System.nanoTime()-born<TimeUnit.MINUTES.toNanos(2)?tool:"";
    }
    synchronized boolean expired(){
      long now=System.nanoTime();
      return now-born>LIFE||(promptedAt!=0&&now-promptedAt>=TimeUnit.MILLISECONDS.toNanos(VoiceRoute.LIMIT_MS));
    }
    synchronized boolean failed(){return "error".equals(state);}
    // A turn remains viewable across midnight within the 24-hour continuity window.
    // Opening fresh after 24 hours must not replay stale history.
    boolean available(String requested,long now){
      return !expired()&&(!"0".equals(requested)||Talk.within24h(createdAt,now));
    }
    synchronized boolean allowNext(String expected){
      // The final page belongs to the active ticket, even if the date changed
      // while Gemini was answering. A newly opened reader still uses key zero.
      if(!id.equals(expected)||"0".equals(expected)||!eligible||!lastPage||!"done".equals(state)
          ||!available(expected,System.currentTimeMillis()))return false;
      eligible=false;return true;
    }
    JSONObject view(int requested)throws JSONException{return view(requested,false);}
    synchronized JSONObject view(int requested,boolean compact)throws JSONException{
      if(dense!=compact){
        dense=compact;question=wrap(spoken,dense);answer=wrap(text,dense);
      }
      int n=dense?COMPACT_ROWS:ROWS;
      int qp=pages(question,n),ap=pages(answer,n);
      int first=qp+1,total=Math.max(1,qp+ap);
      int page=requested==0?(ap==0?1:first):Math.min(total,Math.max(1,requested));
      boolean a=page>=first;
      int start=(a?page-first:page-1)*n;
      if(dense&&page==total&&a&&"done".equals(state))lastPage=true;
      return frame(state,id,page,total,first,a?answer:question,start,n);
    }
  }
  private static int pages(List<String> lines,int n){return (lines.size()+n-1)/n;}
  // Conservative advances at the 32px Spare type size. The UI does not clip
  // its text to the declared box. Reserve a right margin even for long IDs.
  static final int LINE_PX=496;
  static int width(int cp){
    if(Character.getType(cp)==Character.NON_SPACING_MARK||cp==0xfe0f||cp==0x200d)return 0;
    if(cp>=128)return 32;
    if(cp>='0'&&cp<='9')return 18;
    if("MWmw@%&#".indexOf(cp)>=0)return 32;
    if(" ilI.,:;!|'".indexOf(cp)>=0)return 12;
    if("fjrt()[]".indexOf(cp)>=0)return 16;
    if(cp>='a'&&cp<='z')return 21;
    return 26;
  }
  private static boolean word(int cp){
    return cp<128&&(Character.isLetterOrDigit(cp)||cp=='\''||cp=='_');
  }
  // Keep the old 32px/4-row client working beside the new 24px/5-row reader. Keep words together when possible and avoid a line
  // beginning with a Chinese closing mark. A slot holds at most 63 UTF-8 bytes.
  static int width(int cp,boolean compact){int w=width(cp);return compact?(w*3+3)/4:w;}
  static List<String> wrap(String value){return wrap(value,false);}
  static List<String> wrap(String value,boolean compact){return wrap(value,compact,false);}
  // Caption screens are only used by the fixed 18px reader. Allow a few more
  // Latin letters per row while retaining the 63-byte limit for every field.
  static List<String> subtitles(String value){return wrap(value,true,true);}
  private static List<String> wrap(String value,boolean compact,boolean caption){
    ArrayList<String> lines=new ArrayList<>();
    String s=value.replace("\r","").replace('\t',' ');
    int start=0;
    while(start<s.length()){
      if(s.charAt(start)=='\n'){start++;continue;}
      int i=start,pixels=0,bytes=0,wordAt=-1;
      while(i<s.length()){
        int cp=s.codePointAt(i);
        if(cp=='\n')break;
        if(!word(cp))wordAt=-1;else if(wordAt<0)wordAt=i;
        int b=cp<=127?1:cp<=2047?2:cp<=65535?3:4;
        int advance=caption?(width(cp)*19+31)/32:width(cp,compact);
        if(pixels+advance>LINE_PX||bytes+b>63){
          if(wordAt>start&&wordAt<i&&!s.substring(start,wordAt).trim().isEmpty()){
            i=wordAt;
          }else if("，。！？、：；）」』】》〉".indexOf(cp)>=0){
            int prev=s.codePointBefore(i);
            if(prev>=0x2e80&&prev<=0x9fff&&i>start+1)i--;
          }
          break;
        }
        pixels+=advance;bytes+=b;i+=Character.charCount(cp);
      }
      lines.add(s.substring(start,i));start=i;
    }
    return lines;
  }
  static JSONObject partial(String id,String text,int pieces)throws JSONException{
    return partial(id,text,pieces,6);
  }
  static JSONObject partial(String id,String text,int pieces,int pauseSeconds)throws JSONException{
    List<String> rows=wrap(Taiwan.spoken(text),true);
    int ans=pauseSeconds==1?1001:(pauseSeconds>=3&&pauseSeconds<=15&&pauseSeconds!=6?1000+pauseSeconds:pieces+1);
    return frame("part",id,pieces,pieces,ans,rows,Math.max(0,rows.size()-COMPACT_ROWS),COMPACT_ROWS);
  }
  static JSONObject notice(String s,String text)throws JSONException{
    return frame(s,"0",1,1,1,wrap(text),0,ROWS);
  }
  private static JSONObject frame(String state,String id,int page,int count,int first,List<String> rows,int start,int n)throws JSONException{
    JSONArray lines=new JSONArray();
    for(int i=0;i<n;i++)lines.put(start+i<rows.size()?rows.get(start+i):"");
    return new JSONObject().put("mode",state).put("key",id).put("pg",String.valueOf(page))
      .put("end",String.valueOf(count)).put("ans",String.valueOf(first)).put("rows",lines);
  }
}
