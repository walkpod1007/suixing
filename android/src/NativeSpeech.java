package com.dog3c.field;

import java.util.function.Function;
import java.util.regex.*;
import static com.dog3c.field.Command.Kind.*;

/**
 * Spare has already finished dictating when its native Agent receives a turn.
 * Close a partial reply quickly to let the glasses listen again. Only the
 * joined question can reach chat, storage or the phone's recording overlay.
 */
final class NativeSpeech {
  static final int LISTEN_SECONDS=45;
  private static final long IDLE_MS=60000,MAX_MS=240000;
  private static final int MAX_CHARS=2000,MAX_PARTS=24;
  private static final Pattern BEGIN=Pattern.compile(
    "^(?:請|请)?(?:先[聽听]我[說说講讲]|等我[說说講讲]完|我[還还][沒没][說说講讲]完|[長长]句模式)[\\s　，,。：:！？!?、.]*");
  private static final Pattern FINISH=Pattern.compile(
    "[\\s　，,。：:、]*((?:我(?:已[經经])?)?[說说講讲]完了|可以送出了)[\\s　，,。！!、.]*$");
  private static final Pattern OPENER=Pattern.compile(
    "(?:(?:嗯+|那個|那個就是|呃+|我想|我要|我需要|我想要|我想要你|我想請你|我想知道|我現在想知道|我有個問題|我有一個問題|我想問個問題|我想問一個問題|我剛剛想說|你知道|麻煩你|可不可以|能不能|就是說|譬如說|舉例來說)"
    +"|(?:我(?:現在)?(?:想|要|想要)?|請|請你|能不能|可不可以|可以|你可以|你能不能|麻煩你?)?(?:請你|你)?(?:幫我|替我|跟我|告訴我)?(?:問|請問|查|查詢|查查|看|解釋|說|了解|確認|告訴我|幫我|幫忙|分析|比較|想想|整理)(?:你|一下|一下你|看看|一件事|一個問題)?)");
  private static final Pattern TAIL=Pattern.compile(
    "(?:就是|我是說|我說的是|我要說的是|我問的是|我想問的是|想知道|想問一下|幫我查一下|幫我看看|然後|然後呢就是|還有|以及|因為|所以|但是|可是|假如|如果|比如說|像是|關於|尤其是|到底是|能不能幫我|可以幫我|請幫我|先幫我|幫我把|再幫我|我想要|我想請你|的話我想)$");
  static final class Result {
    final String text,notice;
    final boolean listen;
    private Result(String text,String notice,boolean listen){this.text=text;this.notice=notice;this.listen=listen;}
  }
  static Result direct(String text){return new Result(text,"",false);}
  private static Result stop(String text){return new Result("",text,false);}
  private String session="",last="",draft="";
  private int ordinal,parts;
  private boolean manual;
  private long since,until;
  volatile int holds,commits,expired,cancelled;
  synchronized boolean pending(){return until!=0;}
  synchronized void clear(){
    session=last=draft="";parts=ordinal=0;manual=false;since=until=0;
  }
  synchronized void expire(long now){
    if(pending()&&(now>=until||now<since)){expired++;clear();}
  }
  private static String bare(String s){
    return Taiwan.spoken(s).replaceAll("[\\s　,，、。:：;；！!？?…．.]","");
  }
  static boolean incomplete(String words){
    String s=bare(words);
    if(s.isEmpty()||s.matches(".*(?:嗎|呢|吧|怎麼辦|為什麼|什麼|哪裡|對不對|幾點|怎麼樣|多少)$"))return false;
    if(s.matches("^(?:如果|假如|因為|請問|我想問|想知道|我想知道|你知道|請幫我|幫我|那你|那我|那個).*(?:有沒有|是不是|會不會|可不可以|能不能|到時候|剛剛|接下來|最近|可能會|準備要)$"))return true;
    if(s.matches("^(?:那|如果|假如)(?!是|就|好|時候|裡|個是).{1,12}(?:的|在|會|要|有沒有)$")&&!s.endsWith("現在"))return true;
    if(OPENER.matcher(s).matches()||TAIL.matcher(s).find())return true;
    if(s.matches("^(?:如果|假如|因為|比如|假設)(?:我|你|明天|後天|今天|現在|我明天|我今天|接下來|等一下|下週|這個|我想|我要|我想要)?$"))return true;
    if(s.matches("^(?:請問|請幫我|幫我|我想問|想問|我想知道|我想要|我想|如果|我現在|那個|關於).*(?:的|把|跟|和|去|到|在|用|對|從|要|想|第|一個)$"))return true;
    return s.matches("(?i)(?:iwantto(?:ask|know)?|couldyou(?:please)?|canyou(?:please)?|pleasehelpme|iwaswonderingif)");
  }
  private static String append(String a,String b,boolean verbatim){
    if(a.isEmpty()||b.isEmpty())return a+b;
    String left=a.replaceFirst("[\\s　，,。．…]+$","");
    if(left.isEmpty())return b;
    // "我想問一下" followed by the complete restarted question is common
    // after a premature pause. Only collapse an entire unfinished opener.
    if(!verbatim&&left.codePointCount(0,left.length())>=4&&b.length()>left.length()&&
        b.startsWith(left)&&incomplete(left))return b;
    int end=left.codePointBefore(left.length()),first=b.codePointAt(0);
    boolean space=end<128&&first<128&&Character.isLetterOrDigit(end)&&Character.isLetterOrDigit(first);
    return left+(space?" ":"")+b;
  }
  private Result hold(String raw,String key,int turn,long now){
    if(!pending())since=now;
    last=raw;session=key;ordinal=turn;parts++;holds++;
    until=Math.min(since+MAX_MS,now+IDLE_MS);
    return new Result("",manual?"接著說，說完請說「說完了」。":"接著說。",true);
  }
  synchronized Result accept(String raw,String key,int turn,String prior,long now,Function<String,Command.Kind> kind){
    expire(now);
    // Older clients may omit session IDs. Then only an exact echo of this
    // client's previous user turn in the supplied history can prove continuity.
    if(pending()&&(!session.equals(key)||key.isEmpty()&&!last.equals(prior)||
        turn>0&&ordinal>0&&(turn<ordinal||turn==ordinal&&!last.equals(raw))))clear();
    if(pending()&&turn>0&&turn==ordinal&&last.equals(raw))
      return new Result("",manual?"接著說，說完請說「說完了」。":"接著說。",true);
    String body=Command.speechBody(raw);
    String shorthand=bare(body);
    Command.Kind command=kind.apply(raw);
    if(pending()&&(command==END||shorthand.matches("算了|取消|取消這句|不用了|先不要|暫停|不要送出"))){
      clear();cancelled++;return stop("已取消，這句沒有送出。");
    }
    if(command==WALK_STOP||command==CAPTURE_STOP||command==INTERPRET_STOP){
      clear();return direct(raw);
    }
    boolean done=shorthand.matches("說完了|講完了|我說完了|我講完了|送出|可以送出了|現在送出|請送出");
    if(!pending()&&done)return stop("沒有待送的句子。");
    Matcher begin=BEGIN.matcher(body);
    boolean opening=begin.find();
    if(!pending()&&!opening){
      if(command!=ASK||!incomplete(body))return direct(raw);
      draft=body;return hold(raw,key,turn,now);
    }
    String part=done?"":opening?body.substring(begin.end()).trim():manual?raw:body;
    if(opening)manual=true;
    Matcher finish=FINISH.matcher(part);
    if(finish.find()&&!part.substring(0,finish.start()).matches(".*(?:沒|没|不|還沒|还没)$")){
      done=true;part=part.substring(0,finish.start()).trim();
    }
    if(!part.isEmpty()&&kind.apply(part)!=ASK){
      clear();cancelled++;return stop("這句沒有送出。指令請單獨再說一次。");
    }
    String joined=append(draft,part,manual);
    if(joined.length()>MAX_CHARS||parts>=MAX_PARTS&&!done){
      clear();cancelled++;return stop("這句太長，沒有送出。請分成兩個問題。");
    }
    if(!done&&(manual||incomplete(part)||incomplete(joined))){
      draft=joined;return hold(raw,key,turn,now);
    }
    clear();
    if(joined.isEmpty())return stop("沒有待送的句子。");
    if(kind.apply(joined)!=ASK){
      cancelled++;return stop("這句沒有送出。指令請單獨再說一次。");
    }
    commits++;return direct(joined);
  }
}
