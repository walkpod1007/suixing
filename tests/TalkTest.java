package com.dog3c.field;

import java.util.*;
import static com.dog3c.field.PhoneTest.check;

final class TalkTest {
  private static void timing()throws Exception{
    java.util.concurrent.atomic.AtomicLong tick=new java.util.concurrent.atomic.AtomicLong(10_000_000_000L);
    AnswerTiming t=new AnswerTiming(tick::get);
    t.lastPart(tick.get()-9_400_000_000L);
    tick.addAndGet(19_000_000);t.begin();
    tick.addAndGet(405_000_000);t.submitted();
    tick.addAndGet(80_000_000);t.sourceText();
    tick.addAndGet(10_000_000);t.sourceText();t.submitted();
    StringBuilder pixels=new StringBuilder();
    ModelStream.Sink output=t.observe(pixels::append);
    check(AnswerTiming.of(output)==t&&AnswerTiming.of(null)==null,"only a timed reader provides timestamps");
    LensReader.Turn turn=new LensReader.Turn("27","合成測試原句",true);
    String wait=AgentServer.flat(turn.view(0,true).toString(),"279999",true);
    t.flushed("27",wait);
    output.delta("測試第一句。");
    turn.delta("測試第一句。");
    String live=AgentServer.flat(turn.view(0,true).toString(),"270001",true);
    t.flushed("28",live);
    t.flushed("27",AgentServer.flat(turn.view(1,true).toString(),"270002",true));
    t.flushed("27","invalid");
    t.flushed("27",new org.json.JSONObject().put("info","00027000200020002n").toString());
    check(t.report().contains("spareWriteMs=-1"),"no timing for wrong turn, question page, invalid frame or navigation");
    tick.addAndGet(717_000_000);t.flushed("27",live);
    tick.addAndGet(98_000_000);t.flushed("27",live);
    output.delta("下一句。");
    t.complete(false);
    check(t.report().equals("lastPartToCommitMs=9400 workMs=19 submitMs=424 sourceTextMs=504 previewMs=514 spareWriteMs=1231 finishMs=1329 failed=false"),"first write and in-app timings are independent and contain no content");
    check(pixels.toString().equals("測試第一句。下一句。"),"timing leaves unduplicated text alone");
    AnswerTiming local=new AnswerTiming(tick::get);
    tick.addAndGet(7_000_000);local.complete(false);
    tick.addAndGet(10_000_000);turn.complete("完成。",false);
    local.flushed("27",AgentServer.flat(turn.view(0,true).toString(),"270004",true));
    check(local.report().contains("submitMs=-1 sourceTextMs=-1 previewMs=7 spareWriteMs=17 finishMs=7"),"local single reply has no Gemini submission");
    AnswerTiming denied=new AnswerTiming(tick::get);
    denied.complete(true);denied.flushed("27",live);
    check(denied.report().contains("previewMs=-1 spareWriteMs=-1 finishMs=0 failed=true"),"no invented timings on failure");
  }
  static void run()throws Exception{
    timing();
    long now=1800000000000L;
    Talk.Pair first=new Talk.Pair(now-60000,"日本有下雪嗎？","日本冬天部分地區會下雪。",true);
    String correction="不是啦，我是說現在。";
    Talk.Pair loaded=Talk.Pair.unpack(first.at,first.pack());
    check(loaded.at==first.at&&first.question.equals(loaded.question)&&first.answer.equals(loaded.answer)&&loaded.glasses,"lossless storage");
    Talk.Plan before=new Talk.Plan(List.of(first),1200,correction,false,now);
    check(!before.fresh()&&before.prompt(correction,true).equals(correction),"same Gemini conversation, submit only correction");
    Calendar clock=Calendar.getInstance();
    clock.clear();clock.set(2026,11,26,0,0,0);long midnight=clock.getTimeInMillis();
    Talk.Pair lateNight=new Talk.Pair(midnight-15*60*1000L,"睡前問明天高雄天氣","明天高雄晴朗，氣溫約 24 度。",true);
    Talk.Plan afterMidnight=new Talk.Plan(List.of(lateNight),123,correction,false,midnight+2*60*60*1000L);
    check(!afterMidnight.fresh()&&!afterMidnight.newDay&&afterMidnight.prompt(correction,true).equals(correction),"24-hour continuity keeps the same Gemini conversation across midnight");
    Talk.Plan nextAfternoon=new Talk.Plan(List.of(lateNight),456,correction,false,lateNight.at+Talk.CONTINUITY_MS-1000L);
    check(!nextAfternoon.fresh()&&!nextAfternoon.newDay&&nextAfternoon.prompt(correction,true).equals(correction),"exact <24h boundary still continues the same conversation");
    Talk.Plan after24h=new Talk.Plan(List.of(lateNight),456,correction,false,lateNight.at+Talk.CONTINUITY_MS);
    check(after24h.fresh()&&after24h.newDay&&after24h.prompt(correction,true).contains(lateNight.answer),"turn at >=24h opens a new daily thread with handover summary");
    Talk.Pair morning=new Talk.Pair(midnight+100,"今天的第一句","今天的第一次回答",true);
    Talk.Plan evening=new Talk.Plan(List.of(lateNight,morning),1234,correction,false,midnight+20*60*60*1000L);
    check(!evening.newDay&&!evening.fresh()&&evening.prompt(correction,true).equals(correction),"same day after a long sleep reuses the original conversation");
    check(Talk.day(midnight-1).equals("2026-12-25")&&Talk.day(midnight).equals("2026-12-26"),"local date key");
    check(Talk.title(after24h.day,1).equals("隨行 12/26")&&Talk.title(after24h.day,2).equals("隨行 12/26 · 2"),"one daily name with an explicit continuation suffix");
    LensReader.Turn inProgress=new LensReader.Turn("92","剛剛的雪況呢？");
    long within24=inProgress.createdAt+10*60*60*1000L;
    long tomorrow=inProgress.createdAt+36*60*60*1000L;
    check(inProgress.available("0",within24),"opening within 24 hours across midnight keeps the active answer accessible");
    check(!inProgress.available("0",tomorrow),"opening after 24 hours must not show a stale question");
    check(inProgress.available("92",tomorrow),"a live request ticket still completes cleanly");
    // Change only this test JVM's date. Monotonic time and 24-hour continuity stay intact.
    TimeZone originalZone=TimeZone.getDefault();
    try{
      TimeZone.setDefault(TimeZone.getTimeZone("GMT-12:00"));
      LensReader.Turn active=new LensReader.Turn("83","那裡冬天會下雪嗎？",true);
      LensReader.Turn saved=new LensReader.Turn("99999","上次的問題");
      TimeZone.setDefault(TimeZone.getTimeZone("GMT+14:00"));
      long nextDate=System.currentTimeMillis();
      check(!Talk.day(nextDate).equals(active.day),"test crosses a calendar date");
      check(active.available("0",nextDate),"crossing midnight within 24 hours keeps the active reply readable on reopen");
      check(!active.available("0",active.createdAt+Talk.CONTINUITY_MS),"after 24 hours reopen withholds the old reply");
      check(!active.allowNext("83"),"a pending answer cannot start listening");
      active.complete("冬天常下雪。",false);
      check(!active.allowNext("83"),"the final page must be read before the next question");
      active.view(0,true);
      check(!active.allowNext("0")&&!active.allowNext("82"),"neither a reopen nor a different question can resume listening");
      check(active.allowNext("83")&&!active.allowNext("83"),"an active answer spanning midnight grants exactly one follow-up");
      saved.complete("先前的回答",false);saved.view(0,true);
      check(!saved.allowNext("99999"),"replaying a saved reply never starts listening");
    }finally{
      TimeZone.setDefault(originalZone);
    }
    for(String input:List.of("一二三四五六七八九十一二三四終", "0123456789".repeat(24),
        "ABCDEFGHIJKLMNOPQRSTUVWXYZ".repeat(5),"b".repeat(119),"H".repeat(52),"m".repeat(45),
        "我想從台北車站到 Songshan Airport，約幾分鐘？","明天的天氣會不會下雪呢？".repeat(7),
        "Here is the forecast for Sapporo, Hokkaido, Japan. 1.5 °C", "日本🇯🇵台灣🇹🇼".repeat(12))){
      List<String> dense=LensReader.wrap(input,true);
      check(String.join("",dense).equals(input),"all glyphs survive dense page wrapping");
      for(String line:dense)check(line.codePoints().map(n->LensReader.width(n,true)).sum()<=LensReader.LINE_PX
          &&line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=63,"dense width and bytes");
      List<String> wrapped=LensReader.wrap(input);
      check(String.join("",wrapped).equals(input),"no dropped letters at mixed-script boundaries");
      for(String line:wrapped){
        int pixels=line.codePoints().map(LensReader::width).sum();
        check(pixels<=LensReader.LINE_PX&&!line.isEmpty()&&line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=63,
          "Spare font width and byte budget");
      }
    }
    check(LensReader.wrap("一二三四五六七八九十一二三四終").size()==1,"15 Han glyphs fit");
    check(LensReader.wrap("一二三四五六七八九十一二三四終。").get(1).equals("終。"),"Chinese punctuation stays with previous glyph");
    check(LensReader.wrap("札幌車站周邊有賣熱飲的 Sapporo").get(1).equals("Sapporo"),"avoid splitting an English word");
    check(LensReader.wrap("字".repeat(100),true).size()==5,"100 CJK glyphs on five rows");
    for(String q:List.of("開始步行","導航到台北車站","打開 Google 地圖","結束對話","記筆記 牛奶")){
      LensReader.Turn quiet=new LensReader.Turn("7",q,true);quiet.complete("好",false);quiet.view(0,true);
      check(!quiet.allowNext("7"),"no auto-listening after an explicit action");
    }
    String rebuilt=before.prompt(correction,false);
    check(rebuilt.indexOf("日本有下雪嗎")>=0&&rebuilt.endsWith(correction),"restored Japanese snowfall context");
    check(!rebuilt.contains("MiniMax")&&!rebuilt.contains("Google Maps"),"no unrelated categories");
    check(Talk.prose("**回覆**\n1. 苹果\n2. 天气",true).equals("回覆\n蘋果\n天氣"),"remove list formatting, localize");
    check(Talk.prose("東京駅",false).equals("東京駅"),"preserve translation");
    List<String> output=new ArrayList<>();
    Talk.Stream live=new Talk.Stream(output::add,true);
    live.observe("尚在產生的內容",1);
    live.observe("正在思考…",801);
    live.observe("這句還在改。",1700);
    live.observe("今天有雪。",1820);
    live.observe("今天有雪。气温约 3.5",2120);
    check(output.isEmpty(),"no spinner, draft or unstable text on the lens");
    live.observe("今天有雪。气温约 3.5 度。",2450);
    check(output.equals(List.of("今天有雪。")),"stable first sentence even before rich result actions");
    live.observe("今天有雪。气温约 3.5 度。",3250);
    live.finish("今天有雪。氣溫約 3.5 度。");
    check(output.equals(List.of("今天有雪。","氣溫約 3.5 度。")),"no replay or premature decimal split");
    live.finish("更新後的答案。");
    check(output.get(2).equals("\n更正　更新後的答案。"),"replace a revised answer explicitly");
    output.clear();
    Talk.Stream clause=new Talk.Stream(output::add,true);
    String fact="札幌位於日本北海道，";
    clause.observe(fact+"這一段話",100);
    clause.observe(fact+"這一段話還沒",619);
    check(output.isEmpty(),"a comma cannot bypass the native redraw guard");
    clause.observe(fact+"這一段話還沒講完",620);
    check(output.equals(List.of(fact)),"a stable first clause reaches the reader before the full stop");
    clause.finish(fact+"這一段話還沒講完。");
    check(output.equals(List.of(fact,"這一段話還沒講完。")),"finishing appends only the rest of the clause");
    for(String unsafe:List.of("如果你要從臺北出發，請先告訴我","今日票價是一千二百，三十四元","正在整理札幌的資料，請稍候一下","某網站 https://example.test，請點選這裡","札幌，北海道首府","札幌位於日本北海道，短")){
      output.clear();
      Talk.Stream guarded=new Talk.Stream(output::add,true);
      guarded.observe(unsafe,0);guarded.observe(unsafe,800);
      check(output.isEmpty(),"no early split of a heading, conditional, loading message, link or short fragment");
    }
    output.clear();
    Talk.Stream volatileLead=new Talk.Stream(output::add,true);
    volatileLead.observe(fact+"這一段話",0);volatileLead.observe(fact,550);
    volatileLead.observe("札幌位於另一個位置，這段已更新",610);
    check(output.isEmpty(),"a disappearing tail or rewritten lead cancels the provisional clause");
    output.clear();
    Talk.Stream label=new Talk.Stream(output::add,true);
    label.observe("正在載入…",0);label.observe("正在載入…",3000);
    label.observe("動物園",4000);label.observe("動物園",6390);
    check(output.isEmpty(),"skip waiting and unstable media title");
    label.observe("動物園",6700);
    check(output.equals(List.of("動物園")),"stable title appears before player finishes");
    label.finish("動物園的動物");
    check(output.equals(List.of("動物園","的動物")),"media preview appends only the new tail");
    output.clear();
    Talk.Stream translated=new Talk.Stream(output::add,false);
    translated.observe("東京駅に",1);translated.finish("東京駅に着きました。");
    check(output.equals(List.of("東京駅に着きました。")),"non-Chinese output stays intact");
    Talk.Pair expired=new Talk.Pair(now-Talk.KEEP_MS,"outdated","ancient",false);
    Talk.Pair future=new Talk.Pair(now+1,"future","forthcoming",false);
    Talk.Pair within=new Talk.Pair(now-Talk.KEEP_MS+1,"保留","七天內",true);
    Talk.Plan window=new Talk.Plan(Arrays.asList(expired,within,first,future),100,correction,false,now);
    check(window.recent.size()==2&&window.handoff().contains("保留")&&!window.handoff().contains("outdated")&&!window.handoff().contains("future"),"exact seven-day rolling boundary");
    Talk.Plan limit=new Talk.Plan(List.of(first),Talk.LIMIT-Talk.RESERVE-Talk.estimate(correction),correction,false,now);
    check(limit.fresh()&&limit.rollover&&limit.prompt(correction,true).contains(first.question),"automatic handover");
    Talk.Plan under=new Talk.Plan(List.of(first),Talk.LIMIT-Talk.RESERVE-Talk.estimate(correction)-1,correction,false,now);
    check(!under.fresh()&&!under.rollover,"handover threshold");
    Talk.Plan manual=new Talk.Plan(List.of(first),12,correction,true,now);
    check(manual.fresh()&&!manual.rollover&&manual.prompt(correction,true).contains(first.answer),"manual handover");
    Talk.Plan empty=new Talk.Plan(List.of(),0,correction,false,now);
    check(empty.fresh()&&!empty.prompt(correction,true).contains(first.answer),"fresh start");
    List<Talk.Pair> many=new ArrayList<>();int units=0;
    for(int i=0;i<130;i++){
      Talk.Pair p=new Talk.Pair(now-20000+i,"問第"+i+"次"+"😀".repeat(300),"答覆第"+i+"次"+"完整中文".repeat(400),true);
      many.add(p);units+=Talk.estimate(p.question)+Talk.estimate(p.answer);
    }
    Talk.Plan big=new Talk.Plan(many,units,correction,false,now);
    String carry=big.handoff();
    check(units>200000&&big.rollover&&carry.length()<=Talk.MEMORY&&carry.contains("問第129次")&&!carry.contains("問第0次"),"long simulated chat, bounded latest handoff");
    check(java.nio.charset.StandardCharsets.UTF_8.newEncoder().canEncode(carry),"no split surrogates");
  }
}
