package com.dog3c.field;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.json.*;
import static com.dog3c.field.Command.Kind.*;

public final class PhoneTest {
  // The Android fixture separately decodes real screenshots with PyAV.
  // Exercise the writer and the app's index reader at every timing boundary.
  static void alphaTimeline()throws IOException{
    File movie=File.createTempFile("lens-test-",".mov");
    try{
      java.awt.image.BufferedImage screen=new java.awt.image.BufferedImage(
          AlphaMovie.WIDTH,AlphaMovie.HEIGHT,java.awt.image.BufferedImage.TYPE_INT_ARGB);
      screen.setRGB(53,24,0x7f00ff00);
      ByteArrayOutputStream buf=new ByteArrayOutputStream();
      javax.imageio.ImageIO.write(screen,"png",buf);
      byte[] png=buf.toByteArray();
      AlphaMovie.write(movie,new int[]{1700,2700,2200,2050,1350},(i,out)->out.write(png));
      try(RandomAccessFile f=new RandomAccessFile(movie,"rw")){
        AlphaMovie.Index idx=new AlphaMovie.Index(f);
        check(idx.duration==10000&&idx.at(0)==0&&idx.at(1699)==0&&idx.at(1700)==1&&
            idx.at(4399)==1&&idx.at(4400)==2&&idx.at(8650)==4&&idx.at(20000)==4,"MOV frame timing");
        check(Arrays.equals(png,idx.frame(f,4))&&Arrays.equals(png,idx.frame(f,0)),"MOV random seek");
        f.seek(idx.offsets[0]+24);f.writeShort(0x0802);
        try{idx.frame(f,0);check(false,"refuse RGB sample");}catch(IOException expected){}
        f.setLength(f.length()-1);
        try{new AlphaMovie.Index(f);check(false,"reject truncated index");}catch(IOException expected){}
      }
      for(int[] bad:new int[][]{{},{0},{1,-1},{Integer.MAX_VALUE},{1200000,2000},new int[3601]}){
        try{AlphaMovie.write(movie,bad,(i,out)->out.write(png));check(false,"reject bad duration");}
        catch(IOException expected){}
      }
      int[] full=new int[LensShot.Track.MAX];Arrays.fill(full,333);
      AlphaMovie.write(movie,full,(i,out)->out.write(png));
      try(RandomAccessFile f=new RandomAccessFile(movie,"r")){
        AlphaMovie.Index ix=new AlphaMovie.Index(f);
        check(ix.duration==1198800&&ix.at(ix.duration-1)==3599&&Arrays.equals(png,ix.frame(f,3599)),
            "maximum session in the preview player");
      }
    }finally{if(!movie.delete())movie.deleteOnExit();}
  }
  static final WorkshopApps SAMPLE=new WorkshopApps("dev.fixture.field","dev.fixture.caption","test.nav","dev.fixture.talk","dev.fixture.translate","dev.fixture.record");
  static final String LEGACY="dev.fixture.ask";
  static int checks;
  static void check(boolean ok,String what){
    checks++;if(!ok)throw new AssertionError(what);
  }
  private static void captionWire(){
    CaptionWire wire=new CaptionWire();
    check(CaptionWire.valid("A東京駅")&&!CaptionWire.valid("A東京駅。"),"wire is bounded in bytes");
    check(!CaptionWire.valid("a")&&!CaptionWire.valid("@bad")&&!CaptionWire.valid("A\n")&&!CaptionWire.valid("a\uD800"),"wire rejects malformed characters");
    check(wire.receive("awhen does","en",10).isEmpty()&&wire.count()==1,"unfinished packet held");
    check(wire.receive("B it go?","en",20).equals("when does it go?")&&wire.count()==0,"spaced caption collected");
    check(wire.receive("As[QGU","ja",30).equals("こんにちは"),"single request Japanese greeting");
    check(wire.receive("A~A~1~~猫","ja",31).equals("A1~猫"),"escaped literals remain literal");
    check(wire.receive("a東京駅","ja",32).isEmpty()&&wire.receive("A~A","ja",33).equals("A"),"fresh start discards a partial");
    for(String bad:new String[]{"A~","A~駅","AĀ~","Zafter","Btail","A~ "}){
      boolean failed=false;try{wire.receive(bad,"ja",10);}catch(IllegalArgumentException expected){failed=true;}
      check(failed&&wire.count()==0,"invalid frame leaves no buffered words");
    }
    for(int reason=0;reason<5;reason++){
      boolean invalid=false;wire.receive("afirst","en",20);
      try{
        if(reason==0)wire.receive("Blast","en",12200);
        if(reason==1)wire.receive("Blast","ja",21);
        if(reason==2)wire.receive("Clast","en",21);
        if(reason==3){wire.clear();wire.receive("Blast","en",21);}
        if(reason==4){for(int i=1;i<9;i++)wire.receive((char)('a'+i)+"123456789","en",21+i);}
      }catch(IllegalArgumentException expected){invalid=true;}
      check(invalid&&wire.count()==0,"caption release condition "+reason);
    }
    for(int i=0;i<CaptionWire.WORDS.length;i++){
      String word=CaptionWire.WORDS[i];
      int w=CaptionWire.SYMBOLS.length(),off=i-CaptionWire.SHORT.length();
      String start=off<0?String.valueOf(CaptionWire.SHORT.charAt(i)):""+("@#".charAt(off/w))+CaptionWire.SYMBOLS.charAt(off%w);
      String end=""+("^$|".charAt(i/w))+CaptionWire.SYMBOLS.charAt(i%w);
      check(wire.receive("A"+start+"1","en",2).equals(word+" 1"),"English token with separator");
      check(wire.receive("A"+end+"?","en",2).equals(word+"?"),"English token without separator");
    }
    check(wire.receive("A~I~@~~~#","en",2).equals("I@~#"),"English literals are lossless");
    for(String malformed:new String[]{"A@","A^","A#","A$","A|","A~","A~日","A|{"}){
      boolean failed=false;try{wire.receive(malformed,"en",1);}catch(IllegalArgumentException expected){failed=true;}
      check(failed,"truncated English token");
    }
    for(int i=0;i<CaptionWire.KANA.length();i++){
      char original=CaptionWire.KANA.charAt(i);char code=CaptionWire.SYMBOLS.charAt(i);
      check(wire.receive("A"+code,"ja",1).equals(String.valueOf(original)),"kana round trip");
    }
    for(int j=0;j<6;j++)wire.receive((char)('a'+j)+"123456789","en",j);
    check(wire.receive("G123456789","en",6).length()==63&&wire.count()==0,"max raw line round trip");
  }
  static void cmd(String input,Command.Kind kind,String value,String option){
    Command c=Command.parse(input,"英文","walking");
    check(c.kind==kind&&value.equals(c.value)&&option.equals(c.option),input+" -> "+c.kind+" ("+c.value+", "+c.option+")");
  }
  static Command voice(VoiceRoute state,String text,long tick){
    return state.resolve("field",text,Command.parse(text,"英文","walking"),"",true,false,true,tick);
  }
  static void spokenPlaces()throws Exception{
    VoiceRoute state=new VoiceRoute();
    cmd("確認規劃",WALK_PLAN,"","walking");
    cmd("确认规划。",WALK_PLAN,"","walking");
    check(voice(state,"我要導航",100).kind==NAV_PROMPT,"explicit voice prompt");
    check(voice(state,"台北车站。",300).value.contains("台北車站"),"place as second utterance, normalized");
    check(voice(state,"開始步行",400).kind==NAV_PROMPT,"starting is not permission to plan");
    Command correction=voice(state,"不對，改去台北 101",600);
    check(correction.kind==NAV_PROMPT&&correction.value.contains("台北 101")&&!correction.value.contains("不對"),"correction without filler");
    check(voice(state,"改去至善路一段",700).value.contains("至善路一段"),"proper names preserve initial character");
    check(voice(state,"好的",750).kind==NAV_PROMPT,"filler cannot approve");
    Command result=voice(state,"確認規劃",800);
    check(result.kind==WALK_PLAN&&result.value.equals("至善路一段"),"exact correction tied to confirmation");
    check(voice(state,"確認規劃",805).kind==NAV_CANCEL,"no duplicate launches");
    check(voice(state,"導航到示範公園",900).kind==NAV_PROMPT,"one-shot prompt");
    check(voice(state,"取消",1000).kind==NAV_CANCEL&&!state.pending(),"cancel before GPS");
    check(voice(state,"日本有下雪嗎？",1100).kind==ASK,"return to conversation");
    for(String reason:List.of("取消導航","記筆記，導航到公司","翻成日文，導航到公園","全新話題","開始即時筆記","說明","結束對話")){
      voice(state,"我想導航",1200);
      check(voice(state,reason,1300).kind!=ROUTE&&!state.pending(),"navigation interrupted by "+reason);
    }
    voice(state,"帶我去公園",1600);
    check(voice(state,"確認規劃",1600+VoiceRoute.LIMIT_MS).kind==NAV_CANCEL,"expired confirmation");
    voice(state,"導航到示範公園",100000);
    Command yes=Command.parse("確認規劃","英文","walking");
    check(state.resolve("spare","確認規劃",yes,"",true,false,true,100300).kind==NAV_CANCEL,"another voice channel cannot plan");
    voice(state,"導航到示範公園",100500);
    check(state.resolve("field","確認規劃",yes,"",true,false,false,100600).kind==NAV_CANCEL,"lock cancels");
    voice(state,"導航到示範公園",100700);
    check(state.resolve("field","確認規劃",yes,"",false,false,true,100800).kind==NAV_CANCEL,"no silent provider switch");
    Command name=Command.parse("示範公園","英文","walking");
    for(String follow:List.of("我是說現在。","不是啦，我是說現在","我問的是今天","那明天呢？","那裡呢")){
      Command parsed=Command.parse(follow,"英文","walking");
      check(state.resolve("field",follow,parsed,"walking",true,false,true,100900).kind==ASK&&!state.pending(),"chat follow-up is not a destination "+follow);
    }
    check(state.resolve("field","示範公園",name,"walking",true,false,true,101000).kind==NAV_PROMPT,"visible destination entry accepts a bare place");
    check(voice(state,"確認規劃",101300).value.equals("示範公園"),"destination on screen");
    check(state.resolve("field","示範公園",name,"",true,false,true,101600).kind==ASK,"ordinary place is still a question");
    state.resolve("field","我要導航",Command.parse("我要導航","英文","walking"),"",false,false,true,102000);
    check(state.resolve("field","示範公園",name,"",false,false,true,102100).kind==NAV_PROMPT,"Maps still confirms bare place");
    check(state.resolve("field","確認規劃",yes,"",false,false,true,102200).kind==ROUTE,"no key uses Maps");
    LensReader.Turn q=new LensReader.Turn("321","我要導航",true);
    q.complete(AgentServer.Reply.prompt("要去哪裡？"));
    check(q.panel("321").isEmpty()&&!q.allowNext("321"),"no early destination microphone");
    q.view(0,true);
    check(q.allowNext("321")&&!q.allowNext("321"),"one place response, no extra press");
    LensReader.Turn p=new LensReader.Turn("322","確認規劃",true);
    java.util.concurrent.CompletableFuture<AgentServer.Reply> future=new java.util.concurrent.CompletableFuture<>();
    p.complete(AgentServer.Reply.locating(future));
    check(p.view(0,true).optString("mode").equals("live")&&!p.allowNext("322"),"no microphone while GPS pending");
    p.routeProgress("誤差約 35 公尺，正在核對起點　·　已等 7 秒");
    JSONObject locating=p.view(0,true);
    check(locating.getJSONArray("rows").getString(2).contains("35 公尺")&&locating.getJSONArray("rows").getString(3).equals("已等 7 秒"),"live position without leaving the current page");
    future.complete(AgentServer.Reply.prompt("路線已備妥，請說開始步行"));
    p.routeProgress("已經過期");
    check(!p.view(0,true).toString().contains("已經過期"),"finished preview cannot be overwritten");
    check(p.view(0,true).optString("mode").equals("done")&&p.allowNext("322")&&!p.allowNext("322"),"same preview ticket gets one start prompt");
    // 1.1.0-beta.5: Direct conversation -> Navigation Screen jump (direct=true default)
    VoiceRoute directState=new VoiceRoute();
    Command directNamed=directState.resolve("field","導航到台北車站",Command.parse("導航到台北車站","英文","walking"),"",true,false,true,200000,true);
    check(directNamed.kind==WALK_PLAN&&"台北車站".equals(directNamed.value)&&"direct".equals(directNamed.option)&&!directState.pending(),"direct spoken route launches walking HUD immediately");
    Command jumpNamed=directState.resolve("field","跳導航到高雄車站",Command.parse("跳導航到高雄車站","英文","walking"),"",true,false,true,200100,true);
    check(jumpNamed.kind==WALK_PLAN&&"高雄車站".equals(jumpNamed.value)&&"direct".equals(jumpNamed.option),"jump-to-nav with place launches walking HUD immediately");
    Command askDest=directState.resolve("field","跳導航",Command.parse("跳導航","英文","walking"),"",true,false,true,200200,true);
    check(askDest.kind==NAV_PROMPT&&directState.pending(),"bare jump-to-nav prompts for destination");
    Command bareReply=directState.resolve("field","美麗島站",Command.parse("美麗島站","英文","walking"),"",true,false,true,200500,true);
    check(bareReply.kind==WALK_PLAN&&"美麗島站".equals(bareReply.value)&&"direct".equals(bareReply.option)&&!directState.pending(),"bare reply after prompt launches walking HUD immediately in direct mode");
    Command midResume=directState.resolve("field","跳導航",Command.parse("跳導航","英文","walking"),"",true,true,true,201000,true);
    check(midResume.kind==WALK_START&&"resume".equals(midResume.option),"jump-to-nav during active walk returns to live navigation screen");
    Command midChange=directState.resolve("field","改去中央公園",Command.parse("改去中央公園","英文","walking"),"",true,true,true,201200,true);
    check(midChange.kind==WALK_PLAN&&"中央公園".equals(midChange.value)&&"direct".equals(midChange.option),"mid-walk spoken correction reroutes directly");
    Command midRoute=directState.resolve("field","導航到台北 101",Command.parse("導航到台北 101","英文","walking"),"",true,true,true,201400,true);
    check(midRoute.kind==WALK_PLAN&&"台北 101".equals(midRoute.value)&&"direct".equals(midRoute.option),"mid-walk new destination replaces route directly");
    LensReader.Turn bareTurn=new LensReader.Turn("501","美麗島站",true);
    bareTurn.complete(AgentServer.Reply.navPanel("隨行導航：美麗島站"));
    check("n".equals(bareTurn.panel("501"))&&!bareTurn.allowNext("501"),"bare place resolved to navPanel switches full-screen lens to navigation HUD");
    LensReader.Turn recTurn=new LensReader.Turn("502","跳錄音",true);
    recTurn.complete(AgentServer.Reply.recPanel("Pixel 已開始錄音"));
    check("c".equals(recTurn.panel("502"))&&!recTurn.allowNext("502"),"recPanel switches full-screen lens to recording HUD");
    LensReader.Turn noKeyTurn=new LensReader.Turn("503","導航到台北車站",true);
    noKeyTurn.complete(new AgentServer.Reply("尚未設定 Google Routes 金鑰","info","隨行導航",true));
    check(noKeyTurn.panel("503").isEmpty(),"missing key diagnostic stays readable as 5-line notice instead of empty panel");
  }
  static void media()throws Exception{
    cmd("開始日文翻譯。",INTERPRET,"","ja");
    cmd("开始英语翻译",INTERPRET,"","en");
    cmd("開啟即時翻譯",INTERPRET,"","default");
    cmd("開始自動翻譯。",INTERPRET,"","auto");
    cmd("开始自动翻译",INTERPRET,"","auto");
    cmd("聲控 自動翻譯",INTERPRET,"","auto");
    cmd("開始翻譯",INTERPRET,"","auto");
    cmd("跳翻譯",INTERPRET,"","auto");
    cmd("切到翻譯",INTERPRET,"","auto");
    cmd("字幕翻譯",INTERPRET,"","auto");
    cmd("開啟字幕翻譯",INTERPRET,"","auto");
    cmd("翻譯字幕",INTERPRET,"","auto");
    cmd("即時字幕",INTERPRET,"","default");
    cmd("雙語字幕",INTERPRET,"","auto");
    cmd("聽取翻譯",INTERPRET,"","auto");
    cmd("聽取字幕翻譯",INTERPRET,"","auto");
    cmd("幫我聽英文",INTERPRET,"","en");
    cmd("聽英文翻譯",INTERPRET,"","en");
    cmd("英文字幕翻譯",INTERPRET,"","en");
    cmd("幫我聽日文",INTERPRET,"","ja");
    cmd("聽日文翻譯",INTERPRET,"","ja");
    cmd("日文字幕",INTERPRET,"","ja");
    check(InterpretText.detect("新宿駅").equals("ja")&&InterpretText.detect("満席").equals("ja")&&InterpretText.detect("税込").equals("ja"),"common Japanese station and restaurant kanji");
    cmd("停止自動翻譯",INTERPRET_STOP,"","");
    cmd("開始自動翻譯會怎樣？",ASK,"開始自動翻譯會怎樣？","");
    check(InterpretText.detect("明日は JR で行きます。").equals("ja"),"mixed Japanese sentence");
    check(InterpretText.detect("Where is the ticket office?").equals("en"),"automatic English");
    check(InterpretText.detect("東京駅").equals("ja")&&InterpretText.detect("請問車站在哪裡").isEmpty(),"known kanji or reject ambiguity");
    check(InterpretText.detect("請問ABC").isEmpty()&&InterpretText.detect("239").isEmpty(),"do not guess");
    check(InterpretText.switchTo("切換成自動翻譯").equals("auto"),"back to automatic");
    cmd("開啟英文口譯",INTERPRET,"","en");
    cmd("開始日翻中",INTERPRET,"","ja");
    cmd("Start English translation",INTERPRET,"","en");
    cmd("結束翻譯",INTERPRET_STOP,"","");
    check(!InterpretText.end("Please stop translating this instruction into Spanish."),"literal translation");
    check(!InterpretText.end("我想知道怎麼結束翻譯。"),"not a stop command");
    check(InterpretText.end("Stop translation!")&&InterpretText.end("翻訳を終了"),"stop in recognized language");
    check(InterpretText.switchTo("切换到日文").equals("ja")&&InterpretText.switchTo("Switch to English.").equals("en"),"change language");
    check(InterpretText.check("ja","ありがとうございます。").isEmpty(),"Japanese");
    check(InterpretText.check("ja","台北車站開門了").equals("wrong"),"do not invent Japanese");
    check(InterpretText.check("en","My name is Ray.").isEmpty()&&InterpretText.check("en","測試").equals("wrong"),"English validation");
    check(InterpretText.check("ja","あ".repeat(231)).equals("long")&&InterpretText.check("en","a".repeat(561)).equals("long"),"bounded interpretation");
    check(InterpretText.greeting("ja","ありがとうございます").equals("謝謝你"),"Japanese thanks");
    check(InterpretText.greeting("en","Thank you for helping me").isEmpty(),"greetings are whole phrases only");
    check(InterpretText.polish("時 間 12:30, 一 共 10,000 元.").equals("時間 12:30，一共 10,000 元。"),"decimal and time punctuation");
    String words="あ".repeat(49)+"🌐、こんにちは。".repeat(5);
    check(String.join("",InterpretText.clauses(words,"ja")).equals(words),"clause boundaries preserve Unicode");
    String[][] travel={
      {"ja","二人分お願いします。","請給我兩人份。"},{"ja","ふたりぶんお願い致します","請給我兩人份。"},
      {"ja","三人前をください","請給我三人份。"},{"ja","切符を２枚お願いします。","請給我2張車票。"},
      {"ja","コーヒーを四杯ください","請給我四杯咖啡。"},{"ja","お水二本ください","請給我兩瓶水。"},
      {"ja","大人二名です","兩位成人。"},{"ja","運賃はいくらですか？","車資多少錢？"},
      {"ja","お会計お願いします。","麻煩結帳。"},{"ja","カードで支払えますか？","可以刷卡嗎？"},
      {"ja","クレジットカードは使えません。","不能刷信用卡。"},{"ja","現金でもいいですか","可以付現嗎？"},
      {"ja","カードを落としました。",""},{"ja","二分待ってください",""},{"ja","三本のペンです",""},
      {"en","Can I pay with my credit card?","可以刷信用卡嗎？"},
      {"en","May we pay by card?","可以刷卡嗎？"},{"en","We don’t take credit cards.","不能刷信用卡。"},
      {"en","Do you accept cash?","可以付現嗎？"},{"en","We cannot accept cash","不能付現。"},
      {"en","Can I pay by card next month?",""},{"en","Not sure if we accept cards.",""}
    };
    for(String[] item:travel)check(TravelTerms.match(item[0],item[1]).equals(item[2]),"counter or payment "+item[1]);
    check(InterpretText.check("ja","二人分").isEmpty(),"valid Japanese counter without kana");
    String subtitle="Could you please speak more slowly?";
    check(LensReader.subtitles(subtitle).size()==1,"short English sentence fits one 18px line");
    String many="今度は駅からどちらへ向かったらいいでしょうか。Thanks for your help. ".repeat(16);
    List<String> subtitleLines=LensReader.subtitles(many);
    check(String.join("",subtitleLines).equals(many)&&subtitleLines.stream().allMatch(row->b(row).length<=63),"lossless source subtitle boundaries");
    String thin="il".repeat(29);
    String json=AgentServer.flat(LiveFrame.packet("book",22,8,6,2,thin,"試譯","","","請說"),"400800022",true);
    LensShot first=LensShot.read(500,json);
    check(first.kind=='b'&&first.label().equals("英文 → 繁中")&&first.lines[0].equals(thin),"thin English not sliced a second time");
    for(String kind:new String[]{"idle","part","stop","zero","lock"}){
      check(LensShot.read(400,AgentServer.flat(LiveFrame.packet(kind,1,1,1,1,"私密草稿"),"1",true))==null,"no stale "+kind);
    }
    check(LensShot.read(50,"{}")==null,"no invalid frame");
    check(LensShot.read(50,AgentServer.flat(LiveFrame.packet("done",1,1,1,1,""),"1",true))==null,"no empty frame");
    check(new LensShot.Pages("","").get(1)==null,"no synthetic page when preview empty");
    check(new LensShot.Pages("","備忘").get(1).pageHint().equals("文字末頁"),"no microphone instruction on a projection");
    check(new LensShot.Pages("在哪裡","札幌").get(2).pageHint().equals("回答完成"),"a final page does not imply another press");
    check(new LensShot(0,'d',2,3,2,"敘述").pageHint().equals("自動翻頁"),"long response still advances");
    check(new LensShot(0,'w',1,1,2,"問題").pageHint().equals("等待回覆"),"wait for an actual answer");
    check(new LensShot(0,'l',2,2,2,"答").pageHint().equals("回答中"),"interim response is not final");
    for(String prompt:new String[]{"","我剛才問了什麼？","請再說一次。".repeat(33)}){
      for(String reply:new String[]{"","札幌在北海道。","出站後向前走，過馬路就到。".repeat(147),"Hello 你好 🙂\n明天見！".repeat(32)}){
        if(prompt.isEmpty()&&reply.isEmpty())continue;
        LensShot.Pages preview=new LensShot.Pages(prompt,reply);
        LensReader.Turn glass=new LensReader.Turn("98543",prompt);
        if(!reply.isEmpty())glass.complete(reply,false);
        JSONObject firstPage=glass.view(0,true);
        check(preview.start()==firstPage.getInt("pg")&&preview.count==firstPage.getInt("end"),"answer-first parity");
        for(int index=1;index<=preview.count;index++){
          LensShot trueFrame=LensShot.read(100,AgentServer.flat(glass.view(index,true).toString(),"1",true));
          check(preview.get(index).same(trueFrame),"identical phone and lens segmentation on page "+index);
        }
      }
    }
    LensShot.Track t=new LensShot.Track();
    check(t.add(first)&&!t.add(LensShot.read(550,json)),"one frame for retries");
    check(!t.add(new LensShot(490,'d',1,2,1,"較早")),"late presentation time");
    LensShot question=new LensShot(650,'w',1,2,2,"原句");
    check(t.add(question)&&question.label().equals("你的原句"),"question recorded");
    check(t.add(new LensShot(660,'d',2,2,2,"答案"))&&t.frames.size()==2&&t.last().lines[0].equals("答案"),"last frame per display refresh");
    check(!t.add(new LensShot(LensShot.Track.LIMIT+1,'d',2,2,2,"到期")),"time limit");
    for(int i=2;i<LensShot.Track.MAX;i++)if(!t.add(new LensShot(1000+50*i,'d',i,9999,2,"行")))throw new AssertionError("early cap");
    check(!t.add(new LensShot(400000,'d',2,2,2,"超量"))&&t.frames.size()==3600,"frame limit");
  }
  static void commands(){
    cmd("導航",WALK_HOME,"","walking");
    cmd("要導航",WALK_HOME,"","walking");
    cmd("我要開導航",WALK_HOME,"","walking");
    cmd("隨行，幫我開個導航。",WALK_HOME,"","walking");
    cmd("我想要導航",WALK_HOME,"","walking");
    cmd("請問可以幫我導航嗎？",WALK_HOME,"","walking");
    cmd("可以幫我導航一下嗎？",WALK_HOME,"","walking");
    cmd("幫我導航到",WALK_HOME,"","walking");
    cmd("我想請你幫我導航，到台北車站。",ROUTE,"台北車站","walking");
    cmd("我要導航。我要去台北車站。",ROUTE,"台北車站","walking");
    cmd("我想要導航去台北 101。",ROUTE,"台北 101","walking");
    cmd("開導航到台中車站",ROUTE,"台中車站","walking");
    cmd("可以幫我導航到台中車站嗎？",ROUTE,"台中車站","walking");
    cmd("我現在要導航到台北車站",ROUTE,"台北車站","walking");
    cmd("用 Google 地圖幫我導航到台北車站",ROUTE,"台北車站","walking");
    cmd("請幫我規劃步行路線到台北車站",ROUTE,"台北車站","walking");
    cmd("幫我導航到台北車站要多久？",ASK,"幫我導航到台北車站要多久？","");
    cmd("導航功能怎麼開？",ASK,"導航功能怎麼開？","");
    cmd("請幫我打開導航",WALK_HOME,"","walking");
    cmd("Gemini，幫我步行導航到示範公園",ROUTE,"示範公園","walking");
    cmd("Gemini 是什麼？",ASK,"Gemini 是什麼？","");
    cmd("Hey RayNeo",CONVERSATION,"","");
    cmd("開始連續對話",CONVERSATION,"","");
    cmd("隨行，繼續今天的對話。",CONVERSATION,"","");
    cmd("聲控連續對話",CONVERSATION,"","");
    cmd("接回今天的對話",CONVERSATION,"","");
    cmd("繼續剛才的話題。",CONVERSATION,"","");
    cmd("Hello RayNeo，接續上一段聊天",CONVERSATION,"","");
    cmd("接續剛剛跟 Gemini 的對話",CONVERSATION,"","");
    cmd("接續上一個話題，札幌在哪裡？",ASK,"接續上一個話題，札幌在哪裡？","");
    cmd("如何繼續剛才的對話？",ASK,"如何繼續剛才的對話？","");
    cmd("Hey Ray Neo，開始連續對話！",CONVERSATION,"","");
    cmd("結束連續對話。",END,"","");
    cmd("Hello RayNeo 帶我去臺北車站",ROUTE,"臺北車站","walking");
    cmd("Hey RayNeo，聲控導航",WALK_HOME,"","walking");
    cmd("聲控導航怎麼用？",ASK,"聲控導航怎麼用？","");
    cmd("隨行，開始連續對話是什麼？",ASK,"開始連續對話是什麼？","");
    cmd("記筆記 Hello RayNeo 開始錄音",NOTE,"Hello RayNeo 開始錄音","");
    cmd("Gemini，開始錄音。",RECORD,"","");
    cmd("開始即時錄音",RECORD,"","");
    cmd("開始持續錄音",RECORD,"","continuous");
    cmd("开始连续录音",RECORD,"","continuous");
    cmd("聲控開始錄音",RECORD,"","");
    cmd("錄音",RECORD,"","manual");
    cmd("打開錄音",RECORD,"","manual");
    cmd("跳錄音",RECORD,"","");
    cmd("跳到錄音",RECORD,"","");
    cmd("切到錄音",RECORD,"","");
    cmd("錄音模式",RECORD,"","");
    cmd("幫我錄音",RECORD,"","");
    cmd("回錄音",RECORD,"","");
    cmd("錄音畫面",RECORD,"","");
    cmd("跳持續錄音",RECORD,"","continuous");
    cmd("跳筆記",LIVE_NOTE,"","");
    cmd("跳導航",WALK_HOME,"","walking");
    cmd("切到導航",WALK_HOME,"","walking");
    cmd("回到導航",WALK_HOME,"","walking");
    cmd("導航畫面",WALK_HOME,"","walking");
    cmd("跳導航到台北車站",ROUTE,"台北車站","walking");
    cmd("切到導航去高雄車站",ROUTE,"高雄車站","walking");
    cmd("接回 24 小時內的對話",CONVERSATION,"","");
    cmd("繼續昨晚的對話",CONVERSATION,"","");
    check(Command.fastAction("導航到台北車站")&&Command.fastAction("跳導航")&&Command.fastAction("跳錄音")&&Command.fastAction("字幕翻譯"),"complete action commands commit without 6-12s wait");
    check(!Command.fastAction("我想問明天去京都")&&!Command.fastAction("我要導航")&&!Command.fastAction("導航到台北的"),"conversational questions and unfinished destinations keep full pause window");
    cmd("停止持續錄音",CAPTURE_STOP,"","");
    check(Command.endRecording("隨行，停止錄音。")&&Command.endRecording("结束录音"),"explicit stop phrase");
    check(!Command.endRecording("他說要停止錄音")&&!Command.endRecording("錄音的時候不要停止錄音"),"not an isolated stop");
    cmd("如何開始持續錄音？",ASK,"如何開始持續錄音？","");
    cmd("請幫我開始即時筆記",LIVE_NOTE,"","");
    cmd("开始即时笔记",LIVE_NOTE,"","");
    cmd("隨行，結束筆記",CAPTURE_STOP,"","");
    cmd("停止錄音。",CAPTURE_STOP,"","");
    cmd("錄音功能怎麼用",ASK,"錄音功能怎麼用","");
    cmd("導航是什麼意思？",ASK,"導航是什麼意思？","");
    cmd("記筆記，開始錄音",NOTE,"開始錄音","");
    cmd("翻成英文，導航到公園",TRANSLATE,"導航到公園","英文");
    check(Command.endNote("隨行，結束即時筆記。")&&!Command.endNote("他說結束筆記之後要走路"),"explicit end only");
    cmd("MiniMax，明天星期幾？",ASK,"明天星期幾？","");
    cmd("幫我解釋一下導航到台北車站是什麼意思",ASK,"幫我解釋一下導航到台北車站是什麼意思","");
    cmd("導航到台北車站。",ROUTE,"台北車站","walking");
    cmd("隨行，幫我開車導航到桃園機場",ROUTE,"桃園機場","driving");
    cmd("用 Google Maps 導航去台北 101",ROUTE,"台北 101","walking");
    cmd("帮我打开地图导航到台北车站。",ROUTE,"台北车站","walking");
    cmd("搭車導航到機場",ROUTE,"機場","transit");
    cmd("請帶我去台中車站",ROUTE,"台中車站","walking");
    cmd("語音筆記，幫我導航到台北車站",NOTE,"幫我導航到台北車站","");
    cmd("記筆記，明天下午三點記得開會。",NOTE,"明天下午三點記得開會。","");
    cmd("记一下，带电池",NOTE,"带电池","");
    cmd("今天的筆記",COUNT,"","");
    cmd("翻成日文，附近有車站嗎？",TRANSLATE,"附近有車站嗎？","日文");
    cmd("翻譯成英文：叫出地圖導航",TRANSLATE,"叫出地圖導航","英文");
    cmd("翻译成中文 hello",TRANSLATE,"hello","繁體中文");
    cmd("把早安翻成韓文",TRANSLATE,"早安","韓文");
    cmd("打開 Google Maps",OPEN,"Google 地圖","");
    cmd("打開 Google 地圖",OPEN,"Google 地圖","");
    cmd("打开谷歌地图。",OPEN,"Google 地圖","");
    cmd("你現在用的是什麼模型？",MODEL,"","");
    cmd("目前用什麼模型？",MODEL,"","");
    cmd("现在使用的模型是什么？",MODEL,"","");
    cmd("目前的模型",MODEL,"","");
    cmd("隨行，查詢模型",MODEL,"","");
    cmd("翻成日文，你現在用的是什麼模型？",TRANSLATE,"你現在用的是什麼模型？","日文");
    cmd("記筆記，目前用什麼模型",NOTE,"目前用什麼模型","");
    cmd("你目前用什麼模型做翻譯比較好？",ASK,"你目前用什麼模型做翻譯比較好？","");
    cmd("叫出地圖",OPEN,"Google 地圖","");
    cmd("叫出地圖導航",WALK_HOME,"","walking");
    cmd("我要導航去台南火車站",ROUTE,"台南火車站","walking");
    cmd("你可以幫我開啟手機上的相機嗎？",OPEN,"相機","");
    cmd("导航是什么",ASK,"导航是什么","");
    cmd("Google 地圖導航到士林夜市",ROUTE,"士林夜市","walking");
    cmd("請幫我導航到台中車站好嗎？",ROUTE,"台中車站","walking");
    cmd("幫我打開相機。",OPEN,"相機","");
    cmd("打开日历",OPEN,"行事曆","");
    cmd("啟動時鐘",OPEN,"時鐘","");
    cmd("/new",NEW_CHAT,"","");
    cmd("開新對話",NEW_CHAT,"","");
    cmd("全新話題",CLEAN_CHAT,"","");
    cmd("打開 Gemini",OPEN,"Gemini","");
    cmd("記筆記，開新對話",NOTE,"開新對話","");
    cmd("翻成日文，開新對話",TRANSLATE,"開新對話","日文");
    cmd("呃，隨行，幫我設定導航到台北車站。",ROUTE,"台北車站","walking");
    cmd("那個，雷鳥，帶我走去大安森林公園",ROUTE,"大安森林公園","walking");
    cmd("嗯，Hello RayNeo，導航到高雄車站",ROUTE,"高雄車站","walking");
    cmd("我要去台北車站，幫我導航。",ROUTE,"台北車站","walking");
    cmd("我想走路去松山文創園區，請幫我開啟導航",ROUTE,"松山文創園區","walking");
    cmd("好，確認規劃。",WALK_PLAN,"","walking");
    cmd("好的，開始步行",WALK_START,"","");
    cmd("好，結束導航",WALK_STOP,"","");
    cmd("那個是什麼？",ASK,"那個是什麼？","");
    cmd("不好意思，請問札幌會下雪嗎？",ASK,"不好意思，請問札幌會下雪嗎？","");
    cmd("打開 LINE",OPEN,"LINE","");
    cmd("開啟 YouTube",OPEN,"YouTube","");
    cmd("打開 https://example.org",UNKNOWN,"","");
    cmd("打開 LINE 傳訊息給媽媽",UNKNOWN,"","");
    cmd("隨行說明",HELP,"","");
    cmd("測試連線",TEST,"","");
    cmd("下一個轉彎",TURN,"","");
    cmd("請問下個路口怎麼走？",TURN,"","");
    cmd("下一個轉彎還有多遠？",TURN,"","");
    cmd("下一個路口怎麼走翻成英文",TRANSLATE,"下一個路口怎麼走","英文");
    cmd("測試導航箭頭",TURN_DEMO,"","");
    cmd("测试导航箭头",TURN_DEMO,"","");
    cmd("記筆記，下一個轉彎",NOTE,"下一個轉彎","");
    cmd("下一步",ASK,"下一步","");
    cmd("結束對話",END,"","");
    cmd("翻成英文，記筆記，今天回家",TRANSLATE,"記筆記，今天回家","英文");
    check(Command.clip("A😀B",2).equals("A"),"Unicode");
  }
  static void panelTests(){
    for(String wrong:new String[]{null,"","ffff","1231","103","3501","0302","-123","32010"}){
      check(Arrays.equals(HomePanel.order(wrong),new int[]{3,2,0,1}),"invalid order falls back to daily tools");
    }
    for(int i=-2;i<=7;i++)check(HomePanel.initial(i)==(i<0||i>3?3:i),"invalid panel cannot open an extra screen");
    for(int i=0;i<4;i++)check(HomePanel.source(HomePanel.order("3201")[i])==i,"correct native menu index");
    check("3021".equals(HomePanel.move("3201",2,-1))&&"3201".equals(HomePanel.move("3021",1,1)),"reversible reorder");
    check("3201".equals(HomePanel.move("3201",0,-1))&&"3201".equals(HomePanel.move("3201",3,1)),"bounds on reorder");
    Set<String> sources=Collections.singleton("a");
    for(int i=0;i<64;i++){
      boolean show=NoticePolicy.eligible((i&1)!=0,sources,(i&2)!=0?"a":"b",(i&4)!=0,(i&8)!=0,(i&16)==0,(i&32)==0);
      check(show==(i==63),"notifications require every gate");
    }
    check(NoticePolicy.message(false,"姓名","私人訊息").equals(NoticePolicy.GENERIC),"name-only setting never exposes text");
    for(String secret:new String[]{"OTP 1234","安全碼","new passWord","verification","１ ２ ３ ４","1122","6-1-3-5","登入授權","https://example.test","驗證碼","PIN 312","2FA",
        "Sensitive notification content hidden","Content hidden","Hidden content","[redacted]",
        "已隱藏敏感通知內容","隐藏通知内容","通知の内容を非表示","認証","確認コード","パスワード"}){
      check(NoticePolicy.message(true,"通知",secret).equals(NoticePolicy.GENERIC),"sensitive notification reduced");
      check(NoticePolicy.message(true,secret,"通知").equals(NoticePolicy.GENERIC),"sensitive title reduced");
    }
    check(NoticePolicy.message(true,"當日行程","下午碰面").equals("當日行程　下午碰面"),"short public preview");
    check(NoticePolicy.plain("A😀B😀中",4).equals("A😀B…"),"preview truncation by code point");
    check(NoticePolicy.plain("A\n\r\u202eB",10).equals("A B"),"notification control characters");
  }
  static void audioTests()throws Exception{
    List<byte[]> parts=new ArrayList<>();
    AudioPipe pipe=new AudioPipe((index,after,pcm)->{
      check(index==parts.size()&&after==Math.min(2475,(index+1)*1000),"timestamped chunks");
      parts.add(pcm);
    });
    byte[] source=new byte[79200];new Random(111).nextBytes(source);
    for(int i=0;i<source.length;i+=7282){
      byte[] frame=Arrays.copyOfRange(source,i,Math.min(i+7282,source.length));
      pipe.feed(frame,frame.length);
    }
    pipe.end();pipe.end();
    check(pipe.elapsed()==2475&&parts.size()==3&&parts.get(2).length==15200,"no padding, idempotent finish");
    ByteArrayOutputStream all=new ByteArrayOutputStream();
    for(byte[] part:parts)all.write(part);
    check(Arrays.equals(all.toByteArray(),source),"sample-perfect PCM");
    boolean rejected=false;
    try{pipe.feed(source,10);}catch(IllegalArgumentException ok){rejected=true;}
    check(rejected,"closed recorder");
    AudioPipe only=new AudioPipe(null);
    for(int i=0;i<800;i++)only.feed(source,source.length);
    check(only.full()&&only.elapsed()==1800000,"30 min limit");
    final int[] seq={0};
    AudioPipe ongoing=new AudioPipe((index,after,pcm)->{
      if(index!=seq[0]++||after!=Math.min(3601100L,(index+1)*1000L))throw new AssertionError("continuous timestamps");
    },true);
    byte[] silence=new byte[AudioPipe.PER_SECOND];
    for(int i=0;i<3601;i++)ongoing.feed(silence,silence.length);
    ongoing.feed(silence,3200);ongoing.end();
    check(ongoing.elapsed()==3601100L&&!ongoing.full()&&seq[0]==3602,"continuous recording exceeds one hour and keeps partial second");
    check(AudioPipe.diskLow(64*1024*1024-1)&&!AudioPipe.diskLow(64*1024*1024),"stop for low disk");
    check(AudioPipe.level(new byte[32],32)==0&&AudioPipe.level(new byte[]{0,-128},2)==100,"meter quiet and full");
    for(int i=0;i<8;i++){
      String raw=LiveFrame.route(NavStep.example(i).fields(true,11));
      JSONObject frame=new JSONObject(AgentServer.flat(raw,"177",true));
      check(frame.length()==7&&frame.getString("info").matches("[0-9]{17}n")&&frame.getString("tag").equals("177"),"7-field navigation page");
      check(frame.getString("r0").contains("示範"),"never confuse synthetic navigation and real directions");
    }
    JSONObject progress=NavStep.demo().fields(false,10).put("segment",128).put("segments",276).put("percent",48).put("remaining","610 公尺").put("accuracy",24);
    String row=new JSONObject(LiveFrame.route(progress)).getJSONArray("rows").getString(3);
    check(row.contains("48%")&&row.contains("誤差約 24 m"),"progress has measured uncertainty");
    check(!LiveFrame.route(progress.put("accuracy",50)).contains("誤差"),"do not decorate an invalid guidance fix");
    check(LiveFrame.route(NavStep.idle())==null&&LiveFrame.route(NavStep.demo().fields(false,0))==null,"no stale directions");
    JSONObject p=new JSONObject(AgentServer.flat(LiveFrame.transcript("book",182,32,"即時筆記","32 段","新資料🦒".repeat(180)+"最後一句","單擊停止"),"44",true));
    for(int i=0;i<5;i++)check(b(p.getString("r"+i)).length<=63,"UTF-8 limit in each row");
    check((p.getString("r2")+p.getString("r3")).contains("最後一句"),"latest text in view");
    LensReader.Turn natural=new LensReader.Turn("122","介紹台北車站",true);
    natural.complete("導航到台北車站",false);
    check(natural.panel("122").isEmpty(),"a model answer is never an instruction");
    LensReader.Turn walk=new LensReader.Turn("123","導航到台北車站",true);
    check(walk.panel("123").isEmpty(),"no navigation before success");
    walk.complete("確認",false);
    check(walk.panel("123").equals("n")&&walk.panel("124").isEmpty(),"only matching action selects screen");
  }
  static void navigation()throws Exception{
    cmd("開始步行",WALK_START,"","");
    cmd("結束導航",WALK_STOP,"","");
    cmd("停止步行導航",WALK_STOP,"","");
    cmd("取消导航",WALK_STOP,"","");
    cmd("記筆記，結束導航",NOTE,"結束導航","");
    String[] types={"UNKNOWN","STRAIGHT","TURN_LEFT","TURN_RIGHT","FORK_LEFT","RAMP_RIGHT",
      "UTURN_RIGHT","ROUNDABOUT_LEFT","DESTINATION","TURN_SLIGHT_LEFT","TURN_SLIGHT_RIGHT"};
    for(int i=0;i<types.length;i++){
      NavStep step=NavStep.forManeuver(types[i],"右轉路口前往左轉巷",120);
      check(step.move.id==i&&step.fields(false,55).getString("dir").equals(String.valueOf(i)),types[i]);
      check(step.fields(false,55).getInt("ttl")==20,"clamp expiration");
    }
    NavStep right=NavStep.forManeuver("TURN_RIGHT","向右转进入信义路",120);
    check(right.move==NavStep.Move.RIGHT&&right.road.equals("信義路")&&right.distance.equals("120 公尺"),"traditional road");
    check(NavStep.forManeuver("TURN_LEFT","Turn left onto Pine Rd",248).road.equals("Pine Rd"),"English road");
    check(NavStep.forManeuver("ROUNDABOUT_LEFT","請走第 2 個出口",86).action.equals("第2出口"),"exit");
    check(NavStep.forManeuver("FERRY","右轉進入碼頭",100).move==NavStep.Move.NONE,"no guessing from text");
    check(NavStep.forManeuver("TURN_SHARP_LEFT","",35).action.equals("向左急轉"),"sharp");
    check(NavStep.forManeuver("DESTINATION","",28).action.equals("前往終點"),"not yet arrived");
    check(NavStep.forManeuver("DESTINATION","",0).action.equals("已抵達"),"confirmed arrival");
    check(NavStep.forManeuver("STRAIGHT","沿著 <b>林森路</b> 前進",106).road.equals("林森路"),"remove markup");
    check(NavStep.meters(1200).equals("1.2 公里")&&NavStep.meters(2).equals("5 公尺"),"metric");
    for(int n=0;n<8;n++)check(NavStep.example(n).fields(true,18).getString("mode").equals("demo"),"sample labeled");
    check(NavStep.example(8)==null,"demo ends");
    check(NavStep.idle().getString("dir").equals("0")&&NavStep.idle().getString("road").isEmpty(),"clear route data");
  }
  static String speech(String body)throws Exception{
    StringBuilder words=new StringBuilder();
    for(String line:body.split("\n")){
      if(!line.startsWith("data: {"))continue;
      JSONObject data=new JSONObject(line.substring(6));
      if(data.has("choices"))words.append(data.getJSONArray("choices").getJSONObject(0).getJSONObject("delta").optString("content",""));
    }
    return words.toString();
  }
  static final String KEY=UUID.randomUUID().toString().replace("-","");
  static final String AUTH="Authorization: Bearer "+KEY+"\r\n";
  static final String HOST="Host: 127.0.0.1:"+AgentServer.PORT+"\r\n";
  static final String CHAT="/v1/chat/completions";
  static String chat(String t){
    return "{\"model\":\"spare-agent\",\"stream\":true,\"messages\":[{\"role\":\"user\",\"content\":\"PRIVATE HISTORY\"},{\"role\":\"assistant\",\"content\":\"導航到北投\"},{\"role\":\"user\",\"content\":"+JSONObject.quote(t)+"}]}";
  }
  static byte[] b(String s){return s.getBytes(StandardCharsets.UTF_8);}
  static Socket connect()throws Exception{
    Socket s=new Socket("127.0.0.1",AgentServer.PORT);s.setSoTimeout(9800);return s;
  }
  static String raw(String request)throws Exception{
    try(Socket s=connect()){
      s.getOutputStream().write(b(request));s.getOutputStream().flush();
      return new String(s.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
    }
  }
  static String post(String path,String body,String headers)throws Exception{
    return raw("POST "+path+" HTTP/1.1\r\n"+HOST+AUTH+"Content-Type: application/json\r\n"+headers+"Content-Length: "+b(body).length+"\r\n\r\n"+body);
  }
  static JSONObject lensPage(String key)throws Exception{
    String r=raw("GET /v1/spare/app/talk/"+key+" HTTP/1.1\r\n"+HOST+AUTH+"X-Spare-App: "+SAMPLE.talk+"\r\n\r\n");
    if(!r.contains("200 OK"))throw new AssertionError("No page");
    return new JSONObject(r.substring(r.indexOf("\r\n\r\n")+4));
  }
  static void runServer()throws Exception{
    AtomicInteger calls=new AtomicInteger();
    AtomicReference<Model> selected=new AtomicReference<>(Model.DEFAULT);
    AtomicReference<String> last=new AtomicReference<>("");
    CountDownLatch live=new CountDownLatch(1);
    CountDownLatch firstEntered=new CountDownLatch(1),secondQueued=new CountDownLatch(1),resumeFirst=new CountDownLatch(1);
    CountDownLatch cancelled=new CountDownLatch(1);
    AtomicBoolean isNative=new AtomicBoolean(false);
    List<String> ordered=Collections.synchronizedList(new ArrayList<>());
    AtomicBoolean echo=new AtomicBoolean(true);
    AtomicBoolean unlocked=new AtomicBoolean(true);
    AtomicReference<String> navClient=new AtomicReference<>("test.nav");
    AtomicLong prepared=new AtomicLong();
    AtomicReference<String> translated=new AtomicReference<>("");
    AtomicInteger pausePref=new AtomicInteger(6);
    AtomicBoolean interpMode=new AtomicBoolean(false);
    NativeSpeech fragments=new NativeSpeech();
    AgentServer.Handler handler=new AgentServer.Handler(){
      public int pauseSeconds(){return pausePref.get();}
      public boolean interpreting(){return interpMode.get();}
      public NativeSpeech.Result nativeSpeech(String text,String session,int turn,String prior){
        return fragments.accept(text,session,turn,prior,System.nanoTime()/1000000L,s->Command.parse(s,"英文","walking").kind);
      }
      public long preparedTranslation(){return prepared.get();}
      public String captionReady(String tag,boolean clear){return clear&&tag.equals("781")?"ja":"";}
      public String firstTranslation(long selection,int key,String phrase)throws Exception{
        if(!prepared.compareAndSet(selection,0))return LiveFrame.closed("取消直譯","請再試");
        translated.set(phrase);
        return LiveFrame.packet("book",key,0,6,1,phrase,"測試譯文");
      }
      public Model selectedModel(){return selected.get();}
      public String modelId(){return isNative.get()?"Gemini-Pixel":selectedModel().id;}
      public boolean captions(){return echo.get();}
      public boolean readerUnlocked(){return unlocked.get();}
      public Talk.Pair lastGlassesReply(){return new Talk.Pair(System.currentTimeMillis(),"今天的問題","今天的回答",true);}
      public String legacyApp(){return LEGACY;}
      public String lensApp(){return navClient.get();}
      public JSONObject navigation(){return NavStep.demo().fields(true,10);}
      public String routeProgress(){return "誤差約 38 公尺，正在核對起點";}
      public void state(String v){
        if(v.equals("live"))live.countDown();
        if(v.equals("waiting"))secondQueued.countDown();
        if(v.equals("queue_cancelled"))cancelled.countDown();
      }
      public AgentServer.Reply turn(String text,ModelStream.Sink sink,boolean probe)throws IOException{
        if(text.startsWith("turn-")){
          ordered.add(text);
          if(text.equals("turn-1")){
            firstEntered.countDown();
            try{if(!resumeFirst.await(12,TimeUnit.SECONDS))throw new IOException("fixture stalled");}
            catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException();}
          }
          return new AgentServer.Reply("收到"+text);
        }
        if(probe){sink.delta("連線");sink.delta("成功");return new AgentServer.Reply("連線成功");}
        if(text.equals("慢速路線測試")){
          CompletableFuture<AgentServer.Reply> plan=new CompletableFuture<>();
          CompletableFuture.delayedExecutor(4300,TimeUnit.MILLISECONDS).execute(()->plan.complete(AgentServer.Reply.prompt("路線已備妥")));
          return AgentServer.Reply.locating(plan);
        }
        if(text.equals("那日本呢？")){sink.delta("東京。");return new AgentServer.Reply("東京。");}
        if(text.equals("台湾的首都是哪里？")){sink.delta("台北。");return new AgentServer.Reply("台北。");}
        if(text.startsWith("我想問的是現在日本"))return new AgentServer.Reply("回答分很多行。".repeat(19));
        if(text.equals("stream")){sink.delta("台");sink.delta("北");return new AgentServer.Reply("台北");}
        if(text.equals("interp-fast"))return AgentServer.Reply.listen("東京駅\n東京車站");
        last.set(text);calls.incrementAndGet();return new AgentServer.Reply("收到「"+text+"」","check","隨行",true);
      }
    };
    WorkshopApps empty=new WorkshopApps("","","","");
    check(!empty.reader("")&&!empty.reader(null)&&!empty.subtitles(""),"empty configuration denies all app IDs");
    check(SAMPLE.main(SAMPLE.field)&&!SAMPLE.main(SAMPLE.talk)&&!SAMPLE.subtitles(SAMPLE.field)&&SAMPLE.translator(SAMPLE.translate)&&!SAMPLE.recorder(SAMPLE.translate)&&SAMPLE.recorder(SAMPLE.record)&&!SAMPLE.translator(SAMPLE.record),"separate workshop roles including dedicated translate & record apps");
    for(String bad:new String[]{"https://example.com/","x x.foo","dev.example.field","dev..field","*","a.b\nc.d","dev.fixture.caption"}){
      try{new WorkshopApps(bad,SAMPLE.caption,"","");throw new AssertionError("accepted invalid or duplicate ID");}
      catch(IllegalArgumentException expected){}
    }
    try(AgentServer blank=new AgentServer(KEY,handler,empty)){
      blank.start();
      check(raw("GET /v1/spare/agent HTTP/1.1\r\n"+HOST+AUTH+"\r\n").contains("200"),"regular Agent works with no workshop");
      check(blank.project("a","b").equals("unconfigured"),"no blind projection on fresh install");
      check(raw("GET /v1/spare/app/front/1 HTTP/1.1\r\n"+HOST+AUTH+"X-Spare-App: "+SAMPLE.field+"\r\n\r\n").contains("403"),"no implicit registration");
    }
    try(AgentServer server=new AgentServer(KEY,handler,SAMPLE)){
      server.start();
      String g="GET /v1/spare/agent HTTP/1.1\r\n";
      check(raw(g+HOST+AUTH+"\r\n").endsWith(AgentServer.hello(Model.FLASH)),"Flash handshake");
      selected.set(Model.M4);
      check(raw(g+HOST+AUTH+"\r\n").endsWith(AgentServer.hello(Model.M4)),"updated M4 handshake");
      selected.set(Model.FLASH);
      check(raw(g+HOST+AUTH+"\r\n").endsWith(AgentServer.hello(Model.FLASH)),"back to Flash without reconnect");
      check(raw(g+HOST+"\r\n").contains("401"),"No anonymous");
      check(raw(g+HOST+AUTH+"Origin: http://example.org\r\n\r\n").contains("403"),"No browser");
      check(raw(g+HOST+AUTH+AUTH+"\r\n").contains("400"),"No duplicate");
      check(raw(g+"Host: localhost\r\n"+AUTH+"\r\n").contains("403"),"Host");
      check(post(CHAT,chat("do not dispatch"),"X-Spare-Purpose: summary\r\n").contains("403"),"No memo summary");
      check(post(CHAT,"{\"spare\":{\"purpose\":\"summary\"}}","").contains("403"),"No summary body");
      check(post(CHAT,"{\"messages\":[{\"role\":\"assistant\",\"content\":\"打開 LINE\"}]}","").contains("400"),"No assistant action");
      check(post(CHAT,chat("do not dispatch"),"Transfer-Encoding: chunked\r\n").contains("400"),"Invalid framing");
      check(post("/v1/spare/todos","{}","").contains("404"),"No todos");
      check(calls.get()==0,"negative tests did not execute");
      String path="GET /v1/spare/app/turn/52 HTTP/1.1\r\n"+HOST+AUTH;
      check(raw(path+"\r\n").contains("403"),"no map to an unidentified app");
      check(raw(path+"X-Spare-App: test.other\r\n\r\n").contains("403"),"no map to other apps");
      check(raw(path+"X-Spare-App: test.nav\r\n\r\n").contains("\"tag\":\"52\""),"authorized glasses request tag");
      navClient.set("");
      check(raw(path+"X-Spare-App: test.nav\r\n\r\n").contains("403"),"unassigned app blocks all navigation reads");
      navClient.set("test.nav");
      List<String> probe=new ArrayList<>();
      check(server.check(probe::add).text.equals("連線成功")&&probe.equals(Arrays.asList("連線","成功")),"live Agent self-check");
      check(calls.get()==0,"self-check is not a wearer turn");
      String out=post(CHAT,chat("翻成日文，早安"),"X-Spare-Protocol: 1\r\n");
      check(speech(out).startsWith(AgentServer.transcript("翻成日文，早安")),"scrolling transcript before answer");
      check(out.contains("200 OK")&&out.contains("event: spare.action")&&!out.contains("show_card")&&out.contains("end_conversation"),"SSE");
      check(out.contains("收到「翻成日文，早安」")&&out.endsWith("data: [DONE]\n\n"),"final content");
      check(last.get().equals("翻成日文，早安")&&!out.contains("PRIVATE"),"Only the current utterance");
      String liveReply=post(CHAT,chat("stream"),"");
      check(speech(liveReply).equals("你說　stream\n\n台北"),"streamed answer only once");
      String first=post(CHAT,"{\"spare\":{\"turn\":1},\"messages\":[{\"role\":\"user\",\"content\":\"台湾的首都是哪里？\"}]}","");
      String follow=post(CHAT,new JSONObject(chat("那日本呢？")).put("spare",new JSONObject().put("turn",2)).toString(),"");
      check(speech(first).equals("你說　台灣的首都是哪裡？\n\n台北。"),"full first transcript");
      check(speech(follow).equals("你說　那日本呢？\n\n東京。"),"only this follow-up plus answer on the lens");
      for(String r:Arrays.asList(first,follow,liveReply)){
        check(!r.contains("show_card")&&!r.contains("progress")&&!r.contains("notify"),"no overlay");
        check(!r.contains("PRIVATE"),"private conversation text not echoed");
      }
      String longPrompt="我想問的是現在日本那邊有沒有正在下雪，請說明不同地區的情況。".repeat(4);
      String veryLong=post(CHAT,new JSONObject(chat(longPrompt)).put("spare",new JSONObject("{\"display\":{\"lines\":3,\"chars_per_line\":10}}")).toString(),"");
      check(speech(veryLong).equals(AgentServer.transcript(longPrompt)+"回答分很多行。".repeat(19)),"no clipping on small display");
      String payload=chat("測試連線");
      String chunked=raw("POST "+CHAT+" HTTP/1.1\r\n"+HOST+AUTH+"Content-Type: application/json\r\nTransfer-Encoding: chunked\r\n\r\n"
        +Integer.toHexString(b(payload).length)+"\r\n"+payload+"\r\n0\r\n\r\n");
      check(chunked.contains("200 OK")&&chunked.contains("測試連線"),"Chunked");
      String app="{\"app\":\""+LEGACY+"\",\"arg\":\"17.1\",\"text\":\"眼鏡問題\"}";
      String appAuth="X-Spare-App: "+LEGACY+"\r\n";
      check(post("/v1/spare/app/ask",app,"").contains("403"),"unknown glasses app");
      check(post("/v1/spare/app/ask",app.replace(LEGACY,"unrelated.app.ask"),appAuth).contains("403"),"wrong app in body");
      check(post(CHAT,chat("unauthorized"),appAuth).contains("403"),"private app cannot impersonate speech");
      check(post("/v1/spare/app/ask",app,appAuth).contains("眼鏡問題"),"Glasses page");
      for(int i=0;i<50&&calls.get()!=3;i++)Thread.sleep(20);
      post("/v1/spare/app/ask",app,appAuth);
      check(calls.get()==3,"deduplicate app polling");
      String sessionHeader="X-Spare-Session: native-small-window\r\n";
      String head=post(CHAT,chat("我想問一下。"),sessionHeader);
      check(head.contains("keep_listening")&&head.contains("\"seconds\":45")&&!head.contains("end_conversation")
          &&speech(head).contains("接著說")&&!speech(head).contains("你說")&&head.endsWith("data: [DONE]\n\n")&&calls.get()==3,"prompt without model or duplicate echo delay");
      String together=post(CHAT,chat("京都有哪些景點？"),sessionHeader);
      check(last.get().equals("我想問一下京都有哪些景點？")&&calls.get()==4&&
          speech(together).startsWith(AgentServer.transcript(last.get())),"native ASR fragments committed together");
      String startManual=post(CHAT,chat("先聽我說"),sessionHeader);
      String nextManual=post(CHAT,chat("日本有下雪嗎？"),sessionHeader);
      check(startManual.contains("keep_listening")&&nextManual.contains("keep_listening")&&calls.get()==4,"manual waits after a complete phrase");
      String cancelManual=post(CHAT,chat("取消"),sessionHeader);
      check(cancelManual.contains("end_conversation")&&calls.get()==4&&!fragments.pending(),"cancel manual without sending");
      String aMeta=new JSONObject(chat("請幫我查一下")).put("spare",new JSONObject().put("session","sg-test").put("turn",1)).toString();
      String bMeta=new JSONObject(chat("札幌")).put("spare",new JSONObject().put("session","sg-test").put("turn",2)).toString();
      post(CHAT,aMeta,"");post(CHAT,bMeta,"");
      check(calls.get()==5&&last.get().equals("請幫我查一下札幌"),"session metadata when no HTTP header");
      String delayedPlan=post(CHAT,chat("慢速路線測試"),sessionHeader);
      int beforePlan=delayedPlan.indexOf("正在定位"),meterAt=delayedPlan.indexOf("誤差約 38 公尺"),routeAt=delayedPlan.indexOf("路線已備妥");
      check(beforePlan>0&&meterAt>beforePlan&&routeAt>meterAt&&delayedPlan.contains("\"type\":\"progress\""),"native progress precedes route");
      check(!speech(delayedPlan).contains("誤差約")&&delayedPlan.contains("keep_listening")&&!delayedPlan.contains("end_conversation")&&delayedPlan.endsWith("data: [DONE]\n\n"),"silent status arms hands-free follow-up without closing the next turn");
      interpMode.set(true);
      long tInterp0=System.nanoTime();
      String fastSub=post(CHAT,chat("interp-fast"),sessionHeader);
      long interpElapsedMs=(System.nanoTime()-tInterp0)/1000000L;
      interpMode.set(false);
      check(!speech(fastSub).contains("你說")&&speech(fastSub).contains("東京駅\n東京車站")&&fastSub.contains("keep_listening")&&interpElapsedMs<500,"native interpreter skips caption delay and outputs bilingual lines");
      check(post("/v1/spare/app/ask","{\"app\":\""+LEGACY+"\",\"arg\":\"16.1\"}",appAuth).contains("404"),"no mismatched result");
      String voicePath="/v1/spare/app/talk",voiceHeader="X-Spare-App: "+SAMPLE.talk+"\r\n";
      String capUrl="/v1/spare/app/caption/part",capHeader="X-Spare-App: "+SAMPLE.caption+"\r\n";
      String preflight="GET /v1/spare/app/caption/ready/781 HTTP/1.1\r\n"+HOST+AUTH;
      check(raw(preflight+voiceHeader+"\r\n").contains("403"),"only the caption client can check availability");
      check(raw(preflight+capHeader+"\r\n").contains("\"allow\":\"781\""),"local readiness echoes the selected wearable tag");
      check(raw(preflight.replace("/781 ","/782 ")+capHeader+"\r\n").contains("\"allow\":\"0\""),"unarmed state does not confirm another client");
      check(raw(preflight.replace("/781 ","/0781 ")+capHeader+"\r\n").contains("404"),"caption readiness rejects invalid nonces");
      unlocked.set(false);
      check(raw(preflight+capHeader+"\r\n").contains("\"allow\":\"0\""),"locked state denies the session");
      unlocked.set(true);
      JSONObject cap=new JSONObject().put("app",SAMPLE.caption).put("arg","A東京駅");
      check(post("/v1/spare/app/caption/line",cap.toString(),capHeader).contains("403"),"legacy oversized caption endpoint removed");
      check(post(capUrl,new JSONObject(cap.toString()).put("arg","A1234567890").toString(),capHeader).contains("400"),"argument byte 11 rejected");
      check(post(capUrl,new JSONObject(cap.toString()).put("arg","Aこんにちは").toString(),capHeader).contains("400"),"wide Japanese cannot use a single argument");
      check(post(capUrl,cap.toString(),voiceHeader).contains("403"),"caption app identity");
      check(post(capUrl,cap.toString(),capHeader).contains("字幕串接未開啟"),"no caption processing before opt in");
      check(post(capUrl,new JSONObject(cap.toString()).put("text","intent").toString(),capHeader).contains("400"),"no voice argument");
      check(post(capUrl,new JSONObject(cap.toString()).put("arg","月".repeat(22)).toString(),capHeader).contains("400"),"caption byte limit");
      check(post(capUrl,new JSONObject(cap.toString()).put("arg","A\nB").toString(),capHeader).contains("400"),"caption control character");
      check(post("/v1/spare/app/caption/end",cap.toString(),capHeader).contains("400"),"caption stop must be explicit");
      check(post("/v1/spare/app/pad",cap.toString(),capHeader).contains("403"),"captions cannot access notebook");
      String utterance="我想問的是現在日本"+"原句不應少掉任何一個字".repeat(18)+"。";
      String voiceReq=new JSONObject().put("app",SAMPLE.talk).put("text",utterance).put("arg","812").toString();
      check(post(voicePath,voiceReq,"").contains("403"),"reader rejects missing sender");
      check(post(voicePath,voiceReq.replace(SAMPLE.talk,"test.voice"),voiceHeader).contains("403"),"reader rejects spoofed sender");
      check(raw("GET "+voicePath+"/0.0 HTTP/1.1\r\n"+HOST+AUTH+"X-Spare-App: test.nav\r\n\r\n").contains("403"),"navigation cannot read dialogue");
      check(lensPage("0.0").toString().contains("今天的回答"),"wake displays today without a new question");
      check(lensPage("0%2E0").toString().contains("今天的回答"),"escaped decimal cursor");
      check(lensPage("1").toString().contains("今天的回答"),"numeric open code");
      String keyHeader=" HTTP/1.1\r\n"+HOST+AUTH+voiceHeader+"\r\n";
      String firstFlat=raw("GET /v1/spare/app/read/1"+keyHeader);
      JSONObject packet=new JSONObject(firstFlat.substring(firstFlat.indexOf("\r\n\r\n")+4));
      check(packet.length()==7&&packet.getString("tag").equals("1")&&packet.getString("r0").equals("今天的回答")&&packet.getString("info").equals("99999000200020002"),"seven flat fields at wake");
      check(raw("GET /v1/spare/app/read/1000000001"+keyHeader).contains("\"tag\":\"1000000001\""),"alternating tag");
      check(raw("GET /v1/spare/app/seen/2"+keyHeader).contains("200 OK")&&server.readerView.equals("reply"),"lens receipt is a status, not a copy of the answer");
      check(raw("GET /v1/spare/app/seen/2 HTTP/1.1\r\n"+HOST+AUTH+"\r\n").contains("403"),"check receipt sender");
      check(Command.parse("测试连线。","英文","walking").kind==Command.Kind.TEST&&Command.parse("測試，連接","英文","walking").kind==Command.Kind.TEST,"recognizer variants stay local");
      check("83.1".equals(AgentServer.cursor("830002"))&&"83.1".equals(AgentServer.cursor("83%2e1")),"two cursor formats agree");
      for(String invalid:new String[]{"../","%2e%2e","0%2f0","%2e","-1","1.0?","0000000000","9999999999","1+1","0.0.0"}){
        check(AgentServer.cursor(invalid)==null,"reject malformed reader request");
      }
      unlocked.set(false);
      check(lensPage("0.0").getString("mode").equals("lock")&&post(voicePath,voiceReq,voiceHeader).contains("\"lock\""),"locked display withholds text and actions");
      unlocked.set(true);
      String ack=post(voicePath,voiceReq,voiceHeader);
      check(ack.contains("\"wait\"")&&ack.contains("我想問的是")&&!ack.contains("今天的回答"),"immediate full screen acknowledgement");
      JSONObject frame=lensPage("812.0");
      for(int i=0;i<30&&!frame.getString("mode").equals("done");i++){Thread.sleep(15);frame=lensPage("812.0");}
      int firstAnswer=frame.getInt("ans");
      check(firstAnswer>2&&frame.getInt("pg")==firstAnswer&&!frame.toString().contains("我想問的是"),"automatic switch to full answer page");
      StringBuilder original=new StringBuilder(),response=new StringBuilder();
      for(int p=1;p<=frame.getInt("end");p++){
        JSONObject next=lensPage("812."+p);
        check(next.getInt("pg")==p,"correct page");
        for(int i=0;i<4;i++){
          String line=next.getJSONArray("rows").getString(i);
          check(b(line).length<=63,"Spare text fits one slot");
          (p<firstAnswer?original:response).append(line);
        }
      }
      check(original.toString().equals(utterance)&&response.toString().equals("回答分很多行。".repeat(19)),"lossless crown paging");
      check(lensPage("999.1").getString("mode").equals("idle"),"no unrelated cached answer");
      check(lensPage("0.0").getInt("pg")==firstAnswer,"open returns to latest answer");
      check(post(voicePath,voiceReq,voiceHeader).contains("\"done\""),"duplicate delivery does not resend");
      check(post("/v1/spare/app/speak",voiceReq,voiceHeader).contains("\"tag\":\"812\""),"flat voice response echoes its ticket");
      check(raw("GET /v1/spare/app/read/1008120002"+keyHeader).contains("我想問的是"),"numbered read selects the original");
      String denseVoice="/v1/spare/app/say5",denseRead="GET /v1/spare/app/lines/",permitPath="GET /v1/spare/app/ready/";
      check(post(denseVoice,voiceReq,"").contains("403"),"dense voice checks application");
      check(raw(denseRead+"1 HTTP/1.1\r\n"+HOST+AUTH+"\r\n").contains("403"),"dense read checks application");
      check(raw(permitPath+"812 HTTP/1.1\r\n"+HOST+AUTH+"\r\n").contains("403"),"automatic follow-up checks application");
      check(raw(permitPath+"812"+keyHeader).contains("\"allow\":\"0\""),"old reader never permits automatic recording");
      String denseBody=new JSONObject(voiceReq).put("arg","973").toString();
      String pending=post(denseVoice,denseBody,voiceHeader);
      check(pending.contains("我想問的是")&&pending.contains("\"r4\""),"five-line acknowledgement");
      JSONObject full=null;
      for(int i=0;i<70;i++){
        String message=raw(denseRead+"9730001"+keyHeader);
        full=new JSONObject(message.substring(message.indexOf("\r\n\r\n")+4));
        if(full.getString("info").endsWith("d"))break;
        Thread.sleep(15);
      }
      String info=full.getString("info");
      int stopAt=Integer.parseInt(info.substring(9,13)),bodyStart=Integer.parseInt(info.substring(13,17));
      check(full.length()==7&&info.endsWith("d")&&info.length()==18&&info.startsWith("00973")&&stopAt>bodyStart&&bodyStart>=3,"five-row frame packs the state in the header");
      check(raw(permitPath+"973"+keyHeader).contains("\"allow\":\"0\""),"no listening until the last page");
      StringBuilder quoted=new StringBuilder(),returned=new StringBuilder();
      for(int p=1;p<=stopAt;p++){
        String message=raw(denseRead+(9730001+p)+keyHeader);
        full=new JSONObject(message.substring(message.indexOf("\r\n\r\n")+4));
        check(full.getString("tag").equals(Integer.toString(9730001+p)),"compact tag matches the read");
        for(int n=0;n<5;n++){
          String line=full.getString("r"+n);
          if(!line.equals(" "))(p<bodyStart?quoted:returned).append(line);
        }
      }
      check(quoted.toString().equals(utterance)&&returned.toString().equals(response.toString()),"compact framing preserves both sides");
      unlocked.set(false);
      check(raw(permitPath+"973"+keyHeader).contains("\"allow\":\"0\""),"no follow-up while locked");
      check(!raw(denseRead+"1"+keyHeader).contains("回答分很多行"),"lock blocks compact replay");
      unlocked.set(true);
      check(raw(permitPath+"972"+keyHeader).contains("\"allow\":\"0\""),"unrelated answer cannot start a follow-up");
      check(raw(permitPath+"973"+keyHeader).contains("\"allow\":\"973\""),"one follow-up allowed");
      check(raw(permitPath+"973"+keyHeader).contains("\"allow\":\"0\""),"permit is single-use");
      int beforeStop=calls.get();
      for(String stop:Arrays.asList("結束對話。","停止聆聽","暂停收音","停止续问","暫停","再見")){
        String end=new JSONObject(voiceReq).put("arg","974").put("text",stop).toString();
        check(post(denseVoice,end,voiceHeader).contains("已暫停聆聽"),"stop locally without calling Gemini");
      }
      check(raw(denseRead+"1"+keyHeader).contains("回答分很多行")&&beforeStop==calls.get(),"local stop preserves the answer");
      // Simulate several separate Spare voice POSTs with a long pause between them.
      String voicePart="/v1/spare/app/part",finishPath="/v1/spare/app/finish",drop="/v1/spare/app/discard";
      java.util.function.BiFunction<Integer,String,String> speech=(key,body)->new JSONObject()
        .put("app",SAMPLE.talk).put("arg",String.valueOf(key)).put("text",body).toString();
      int baseline=calls.get();
      check(post(voicePart,speech.apply(243,"札幌"),"").contains("403"),"draft checks lens identity");
      check(post(voicePart,speech.apply(0,"札幌"),voiceHeader).contains("400"),"draft validates key");
      check(post(finishPath,speech.apply(100243,"注入"),voiceHeader).contains("400"),"finish cannot introduce a new prompt");
      check(post(voicePart,speech.apply(243,"札幌"),voiceHeader).contains("00243000100010002p"),"first piece is a local preview");
      Thread.sleep(2150);
      check(calls.get()==baseline,"pausing longer than 1.5 seconds does not send a fragment");
      check(post(voicePart,speech.apply(243,"札幌"),voiceHeader).contains("00243000100010002p"),"duplicate segment is idempotent");
      check(post(voicePart,speech.apply(100243,"冬天"),voiceHeader).contains("札幌冬天"),"second piece joins the same phrase");
      check(post(voicePart,speech.apply(300243,"無效"),voiceHeader).contains("不完整"),"reject out-of-order piece");
      check(post(finishPath,speech.apply(100243,null),voiceHeader).contains("00243000200020003p"),"stale finish reopens the newer draft");
      check(post(voicePart,speech.apply(200243,"會下雪嗎？"),voiceHeader).contains("札幌冬天會下雪嗎？"),"three pieces stacked");
      check(server.partCount==3&&calls.get()==baseline,"no external action until commit");
      check(post(finishPath,speech.apply(300243,null),voiceHeader).contains("00243000100010002w"),"full text delivered for processing");
      for(int i=0;i<100&&calls.get()==baseline;i++)Thread.sleep(15);
      check(calls.get()==baseline+1&&"札幌冬天會下雪嗎？".equals(last.get())&&server.joinedCount==1,"exactly one complete question");
      check(post(finishPath,speech.apply(300243,null),voiceHeader).contains("00243"),"duplicate finish can retrieve the previous turn");
      check(post(voicePart,speech.apply(244,"台北"),voiceHeader).contains("台北"),"second conversation draft");
      check(post(drop,speech.apply(244,null),voiceHeader).contains("已取消"),"cancel clears the local draft");
      check(post(finishPath,speech.apply(100244,null),voiceHeader).contains("已取消"),"late finish rejected after cancel");
      post(voicePart,speech.apply(245,"上一句"),voiceHeader);
      check(post(voicePart,speech.apply(100245,"結束對話"),voiceHeader).contains("已暫停聆聽"),"spoken cancel during joining");
      check(post(finishPath,speech.apply(100245,null),voiceHeader).contains("已取消"),"spoken cancel invalidates old commit");
      post(voicePart,speech.apply(246,"第一段"),voiceHeader);
      unlocked.set(false);check(post(finishPath,speech.apply(100246,null),voiceHeader).contains("解鎖"),"lock withholds unsent draft");
      unlocked.set(true);check(post(finishPath,speech.apply(100246,null),voiceHeader).contains("已取消"),"unlock cannot revive draft");
      post(voicePart,speech.apply(247,"只有前半句"),voiceHeader);
      raw(denseRead+"1"+keyHeader);check(post(finishPath,speech.apply(100247,null),voiceHeader).contains("已取消"),"opening the lens abandons unsubmitted pieces");
      check(Command.parse("測試。連線！","英文","walking").kind==Command.Kind.TEST,"punctuated local test is local");
      check(calls.get()==baseline+1,"none of the cancelled drafts escaped");
      final String u="/v1/spare/app/";
      check(post(voicePart,speech.apply(8121,"前半"),voiceHeader).contains("前半"),"prep");
      check(post(voicePart,speech.apply(108121," "),voiceHeader).contains("沒有聽清楚"),"empty second segment rejected cleanly");
      check(post(u+"discard",speech.apply(8121,null),voiceHeader).contains("取消"),"drop draft");
      pausePref.set(9);
      String customPause=post(voicePart,speech.apply(8122,"我想問明天去京都"),voiceHeader);
      check(customPause.contains("08122000100011009p"),"configurable 9s pause encoded in partial frame");
      String dedupDraft=post(voicePart,speech.apply(108122,"去京都會下雪嗎？"),voiceHeader);
      check(dedupDraft.contains("我想問明天去京都會下雪嗎？")&&!dedupDraft.contains("去京都去京都"),"full-screen draft deduplicates overlapping dictation");
      check(post(u+"discard",speech.apply(8122,null),voiceHeader).contains("取消"),"drop custom pause draft");
      pausePref.set(6);
      String fastNav=post(voicePart,speech.apply(8123,"導航到台北車站"),voiceHeader);
      check(fastNav.contains("08123000100011001p"),"action command encodes 1001 fast-commit in partial frame");
      check(post(u+"discard",speech.apply(8123,null),voiceHeader).contains("取消"),"drop fast-commit test draft");
      int safe=calls.get();
      for(String path0:new String[]{"front/1","hud/9"}){
        check(raw("GET "+u+path0+" HTTP/1.1\r\n"+HOST+AUTH+"X-Spare-App: test.nav\r\n\r\n").contains("403"),"panel app allowlist");
      }
      for(String endpoint:new String[]{"pad","endrec","seal","commit"}){
        check(post(u+endpoint,speech.apply(100612,"語音"),"").contains("403"),"write checks app identity");
        check(post(u+endpoint,speech.apply(612,"意外內容"),voiceHeader).contains("400"),"no prompt or wrong ordinal");
      }
      check(post(u+"pad",speech.apply(580100612,"太多"),voiceHeader).contains("400"),"cap segments");
      check(post(u+"pad",speech.apply(400100612," "),voiceHeader).contains("400"),"ignore empty note");
      post(voicePart,speech.apply(613,"開始即時筆記"),voiceHeader);
      check(post(u+"commit",speech.apply(100613,null),voiceHeader).contains("請更新隨行"),"new voice mode intercepted at commit");
      check(post(u+"pad",speech.apply(400100613,"導航到台北車站"),voiceHeader).contains("請更新隨行"),"speech notebook isolated even without handler");
      unlocked.set(false);
      check(post(u+"pad",speech.apply(400100613,"不能顯示"),voiceHeader).contains("解鎖"),"locked recorder blocked");
      unlocked.set(true);
      check(calls.get()==safe,"no model calls by live notes or HUD");
      prepared.set(7);
      check(post(voicePart,speech.apply(634,"すみません、"),voiceHeader).contains("006340001"),"first direct speech fragment");
      post(voicePart,speech.apply(100634,"東京駅はどこですか？"),voiceHeader);
      check(post(u+"commit",speech.apply(200634,null),voiceHeader).contains("00634000000060001b"),"direct first reply uses frame zero");
      check(translated.get().equals("すみません、東京駅はどこですか？")&&prepared.get()==0,"first Japanese translation consumes phone selection");
      translated.set("");
      post(u+"commit",speech.apply(200634,null),voiceHeader);
      check(translated.get().isEmpty(),"repeated submit never retranslates");
      prepared.set(8);post(voicePart,speech.apply(635,"導航到車站"),voiceHeader);prepared.set(0);
      check(post(u+"commit",speech.apply(100635,null),voiceHeader).contains("取消直譯"),"cancel only affects the selected input");
      post(voicePart,speech.apply(636,"打開地圖"),voiceHeader);prepared.set(9);
      check(post(u+"commit",speech.apply(100636,null),voiceHeader).contains("已切換模式"),"switch before commit drops the old command");
      post(voicePart,speech.apply(637,"我要記一件事"),voiceHeader);prepared.set(10);
      check(post(u+"commit",speech.apply(100637,null),voiceHeader).contains("取消直譯"),"stale selection cannot accept another language");
      check(prepared.get()==10&&translated.get().isEmpty(),"new selection is preserved");
      post(voicePart,speech.apply(638,"開啟錄音"),voiceHeader);
      check(post(finishPath,speech.apply(100638,null),voiceHeader).contains("已切換模式"),"legacy finish cannot redirect a prepared draft");
      post(voicePart,speech.apply(639,"打開地圖"),voiceHeader);
      check(post(u+"commit",speech.apply(100639,null),voiceHeader).contains("測試譯文")&&translated.get().equals("打開地圖"),"prepared words never execute as actions");
      check(calls.get()==safe&&prepared.get()==0,"reserved first speech never went to chat");
      server.clearReading();
      check(!lensPage("812.0").toString().contains("回答分很多行"),"cleared reader");
      for(String line:LensReader.wrap("英語🙂示範Ｗ１２３".repeat(60)))check(b(line).length<=63&&StandardCharsets.UTF_8.newEncoder().canEncode(line),"UTF-8 safe wrapping");
      check(server.project("","Hello").equals("offline")&&server.showAnswer("Hello").equals("offline"),"no fake delivery");
      check(server.sendNotice("測試","有新通知").equals("offline")&&server.listenOnGlasses().equals("offline"),"offline controls");
      try(Socket s=connect()){
        s.getOutputStream().write(b("GET /v1/spare/events HTTP/1.1\r\n"+HOST+AUTH+"\r\n"));
        check(live.await(3,TimeUnit.SECONDS),"live");
        check(server.showAnswer("鏡片連線").equals("queued"),"queued");
        check(server.showAnswer("限流").equals("wait"),"rate limit");
        BufferedReader r=new BufferedReader(new InputStreamReader(s.getInputStream(),StandardCharsets.UTF_8));
        boolean event=false,seen=false;
        for(int i=0;i<20;i++){String line=r.readLine();if(line==null)break;
          if(line.equals("event: spare.say"))event=true;
          if(line.startsWith("data: ")&&line.contains("鏡片連線")){seen=true;break;}}
        check(event&&seen,"delivery");
        String fieldHeader="X-Spare-App: "+SAMPLE.field+"\r\n";
        String fieldGet=" HTTP/1.1\r\n"+HOST+AUTH+fieldHeader+"\r\n";
        check(post(u+"part",speech.apply(640,"測試連線"),fieldHeader).contains("403"),"legacy body must match the field header");
        check(post(u+"part",speech.apply(640,"測試連線").replace(SAMPLE.talk,SAMPLE.field),voiceHeader).contains("403"),"field body must match legacy header");
        unlocked.set(false);check(server.project("","無法投放").equals("locked"),"no projection while locked");
        unlocked.set(true);
        check(server.project(""," ").equals("length")&&server.project("","頁".repeat(48001)).equals("length"),"empty and oversized text refused");
        int priorCalls=calls.get();
        String messageBody="這一段是手機直接投到鏡片的文字。".repeat(34)+"最後一個字完";
        check(server.project("投放測試",messageBody).equals("queued"),"queue messageBody-screen text");
        check(server.project("","第二則").equals("wait"),"rate limit on field updates");
        String signal="",channelName="";
        for(int i=0;i<16;i++){String line=r.readLine();if(line==null)break;
          if(line.startsWith("event: "))channelName=line;
          if(line.startsWith("data: ")){signal=line.substring(6);break;}}
        JSONObject ref=new JSONObject(signal);
        String rid=ref.getJSONObject("values").getString("relay");
        check(channelName.equals("event: spare.data")&&ref.length()==2&&ref.getString("app").equals(SAMPLE.field)
            &&rid.matches("9[89][0-9]{3}")&&!rid.equals("99999")&&ref.getJSONObject("values").length()==1
            &&!signal.contains("投放")&&!signal.contains("文字")&&!signal.contains("listen"),"push contains a reference only");
        check(raw("GET "+u+"seen/"+rid+fieldGet).contains("\"ack\":\"0\""),"cannot mark unread projection as seen");
        check(raw("GET "+u+"seen/"+rid+keyHeader).contains("403"),"legacy cannot acknowledge projection");
        check(!raw("GET "+u+"front/1"+keyHeader).contains("這一段"),"legacy never receives projected pages");
        String projected=raw("GET "+u+"front/1"+fieldGet);
        JSONObject shot=new JSONObject(projected.substring(projected.indexOf("\r\n\r\n")+4));
        String status=shot.getString("info");
        int pages=Integer.parseInt(status.substring(9,13));
        check(status.startsWith(rid+"0002")&&pages>4&&status.endsWith("0002d")&&server.projectionStatus.equals("fetched"),"answer first, all pages");
        StringBuilder restore=new StringBuilder();
        for(int page=1;page<=pages;page++){
          int arg=Integer.parseInt(rid)*10000+page+1;
          String rawPage=raw("GET "+u+"front/"+arg+fieldGet);
          JSONObject part=new JSONObject(rawPage.substring(rawPage.indexOf("\r\n\r\n")+4));
          if(page==1){check(part.getString("r0").equals("投放測試"),"question still available");continue;}
          for(int k=0;k<5;k++){String row=part.getString("r"+k);check(b(row).length<=63,"projection bytes");restore.append(row.trim());}
        }
        check(messageBody.equals(restore.toString())&&calls.get()==priorCalls,"phone direct text never invokes an AI and is not clipped at 180");
        check(raw("GET "+u+"ready/"+rid+fieldGet).contains("\"allow\":\"0\""),"projection may never request a microphone");
        check(raw("GET "+u+"seen/"+rid+fieldGet).contains("\"ack\":\"1\"")&&server.projectionStatus.equals("read"),"matched application receipt");
        check(!server.withdrawProjection(server.displayTicket())&&server.projectionStatus.equals("read"),"a fetched page cannot be unsent");
        unlocked.set(false);check(!raw("GET "+u+"front/1"+fieldGet).contains("這一段")&&server.projectionStatus.equals("none"),"locked projection cleared");
        unlocked.set(true);check(!raw("GET "+u+"front/1"+fieldGet).contains("這一段"),"unlock is not a user request to resend");
        server.clearReading();
        check(server.sendNotice("測試","有新通知").equals("wait"),"notifications share the Spare push limit");
        Thread.sleep(10080);
        check(server.listenOnGlasses().equals("queued"),"quick tile sent a listen request");
        String type="";
        for(int i=0;i<18;i++){
          String line=r.readLine();if(line==null)break;
          if(line.startsWith("event: "))type=line;
          if(line.startsWith("data: ")){
            check("event: spare.say".equals(type)&&new JSONObject(line.substring(6)).getBoolean("listen"),"tap opens native voice");break;
          }
        }
        Thread.sleep(10080);
        check(server.sendNotice("測試","有新通知").equals("queued"),"notification delivered");
        boolean got=false;
        for(int i=0;i<18;i++){
          String line=r.readLine();if(line==null)break;
          if(line.startsWith("event: "))type=line;
          if(line.startsWith("data: ")){
            JSONObject msg=new JSONObject(line.substring(6));
            got="event: spare.notify".equals(type)&&msg.length()==2&&"有新通知".equals(msg.getString("body"))&&"測試".equals(msg.getString("title"));break;
          }
        }
        check(got,"native notification is a title and body without a microphone event");
        long oldTicket=server.displayTicket();
        check(server.project("","取消前不可先顯示").equals("queued"),"queue a cancellable text");
        long freshTicket=server.displayTicket();
        check(!server.withdrawProjection(oldTicket)&&!server.withdrawProjection(0)&&server.projectionStatus.equals("queued"),"a stale cancel never touches a new projection");
        check(server.withdrawProjection(freshTicket)&&server.projectionStatus.equals("none"),"cancel before first page");
        check(!server.withdrawProjection(freshTicket)&&!raw("GET "+u+"front/1"+fieldGet).contains("取消前不可先顯示"),"cancel is final without sending text");
      }
      for(int i=0;i<60&&server.live();i++)Thread.sleep(60);
      check(!server.live(),"event stream closed");
      // Hold one turn open. A second one queues and a third gets an ordinary spoken reply.
      // Reading a turn must not wait for a slow MiniMax response.
      echo.set(false);
      ExecutorService overlapping=Executors.newFixedThreadPool(2);
      try{
        isNative.set(true);
        Future<String> one=overlapping.submit(()->post(CHAT,chat("turn-1"),""));
        check(firstEntered.await(2,TimeUnit.SECONDS),"first turn active");
        try(Socket dropped=connect()){
          String stale=chat("turn-cancelled");
          dropped.getOutputStream().write(b("POST "+CHAT+" HTTP/1.1\r\n"+HOST+AUTH+"Content-Type: application/json\r\nContent-Length: "+b(stale).length+"\r\n\r\n"+stale));
          dropped.getOutputStream().flush();
          check(secondQueued.await(2,TimeUnit.SECONDS),"cancellable waiting speech");
        }
        check(cancelled.await(2,TimeUnit.SECONDS),"closed queue never executes a phone command");
        Future<String> two=overlapping.submit(()->post(CHAT,chat("turn-2"),""));
        Thread.sleep(5300);
        check(!two.isDone(),"follow-up waits for long native answer");
        String three=post(CHAT,chat("turn-3"),"");
        check(three.contains("200 OK")&&three.contains("上一句還在處理")&&three.endsWith("data: [DONE]\n\n"),"busy response is valid SSE");
        check(raw(path+"X-Spare-App: test.nav\r\n\r\n").contains("示範路"),"navigation works during speech");
        resumeFirst.countDown();
        String a=one.get(4,TimeUnit.SECONDS),c=two.get(4,TimeUnit.SECONDS);
        check(c.contains(": waiting"),"no silent connection timeout while waiting");
        check(!a.contains("你說")&&!c.contains("你說"),"captions off");
        check(a.contains("收到turn-1")&&c.contains("收到turn-2"),"answers delivered to the correct wearer turns");
        check(ordered.equals(Arrays.asList("turn-1","turn-2")),"overlapping actions never executed twice");
      }finally{resumeFirst.countDown();overlapping.shutdownNow();}
      for(String row:AgentServer.rows("這是一個中文句子，📱 RayNeo iO 眼鏡和 Pixel 9".repeat(8),17,396))check(b(row).length<=63,"row budget");
      check(!AgentServer.hello(Model.DEFAULT).contains(KEY),"No secrets in response");
    }
    try(AgentServer next=new AgentServer(KEY,handler,SAMPLE)){next.start();check(!next.live(),"clean reconnect");}
  }
  static void keyword()throws Exception{
    JSONObject e=new JSONObject().put("text","hello ray neo");
    JSONArray words=new JSONArray();
    for(String word:new String[]{"hello","ray","neo"}){
      int n=words.length();
      words.put(new JSONObject().put("word",word).put("start",0.3*n).put("end",0.3*(n+1)).put("conf",0.96));
    }
    check(!WakePhrase.matches(e),"no partial or missing word metadata");
    e.put("result",words);
    check(WakePhrase.matches(e),"final keyword");
    JSONArray heyWords=new JSONArray();
    for(String word:new String[]{"hey","ray","neo"}){
      int n=heyWords.length();
      heyWords.put(new JSONObject().put("word",word).put("start",0.28*n).put("end",0.28*(n+1)).put("conf",0.94));
    }
    check(!WakePhrase.matches(new JSONObject().put("text","hey ray neo").put("result",heyWords)),"hey ray neo stays negative distractor on Pixel to avoid colliding with glasses Hey RayNeo");
    JSONArray heyAfter=new JSONArray().put(new JSONObject().put("word","[unk]").put("start",0.0).put("end",0.7));
    for(int j=0;j<3;j++)heyAfter.put(new JSONObject(heyWords.getJSONObject(j).toString()).put("start",1.8+0.28*j).put("end",1.8+0.28*(j+1)));
    check(!WakePhrase.matches(new JSONObject().put("text","[unk] hey ray neo").put("result",heyAfter)),"hey ray neo distractor rejected after ambient silence");
    JSONArray after=new JSONArray().put(new JSONObject().put("word","[unk]").put("start",0.0).put("end",0.8));
    for(int j=0;j<3;j++)after.put(new JSONObject(words.getJSONObject(j).toString()).put("start",2+0.3*j).put("end",2+0.3*(j+1)));
    JSONObject ambient=new JSONObject().put("result",after).put("text","[unk] hello ray neo");
    check(WakePhrase.matches(ambient),"isolated keyword after ambient noise");
    after.getJSONObject(0).put("end",1.9);
    check(!WakePhrase.matches(ambient),"no silence after unrelated speech");
    check(!WakePhrase.matches(new JSONObject().put("partial","hello ray neo").put("result",words)),"provisional phrase ignored");
    check(!WakePhrase.matches(new JSONObject().put("text","hello ray neo start recording").put("result",words)),"no combined commands");
    words.getJSONObject(2).put("conf",0.4);
    check(!WakePhrase.matches(e),"uncertain keyword");
    words.getJSONObject(2).put("conf",1.0).put("start",1.6).put("end",2.0);
    check(!WakePhrase.matches(e),"long gap does not join two unrelated speakers");
  }
  public static void main(String[] args)throws Exception{
    keyword();
    captionWire();
    alphaTimeline();
    Taiwan.load(new FileInputStream(args[0]));
    check(Taiwan.ready(),"dictionary loaded");
    check(Taiwan.spoken("台湾的首都是哪里？").equals("台灣的首都是哪裡？"),"spoken traditional");
    check(Taiwan.spoken("帮我导航到台北车站。").equals("幫我導航到台北車站。"),"destination");
    check(Taiwan.spoken("翻成日文，请问车站在哪里？").equals("翻成日文，請問車站在哪裡？"),"caption");
    check(Taiwan.answer("软件设置里的视频").equals("軟體設定裡的影片"),"Taiwan phrases");
    check(Taiwan.spoken("台风和头发，明天出发").equals("颱風和頭髮，明天出發"),"word meanings");
    check(Taiwan.spoken("Pixel 9，台北 101 🏁").equals("Pixel 9，台北 101 🏁"),"mixed content");
    check(!Taiwan.chinese("日文")&&!Taiwan.chinese("韓文")&&!Taiwan.chinese("英文")&&Taiwan.chinese("繁體中文"),"keep requested language");
    List<String> sentences=new ArrayList<>();
    Taiwan.Stream output=new Taiwan.Stream(sentences::add);
    for(String s:new String[]{"头","发","很","长。","台","风","天"})output.delta(s);
    check(output.finish("头发很长。台风天").equals("頭髮很長。颱風天")&&sentences.equals(Arrays.asList("頭髮很長。","颱風天")),"split simplified stream");
    check(AgentServer.transcript("请问车站在哪里？").equals("你說　請問車站在哪裡？\n\n"),"complete transcript");
    check(!AgentServer.transcript("幫我解釋".repeat(50)).contains("…"),"no ellipsis");
    check(Model.resolve(null)==Model.FLASH&&"MiniMax-M3.1-Flash".equals(Model.DEFAULT.id),"new and upgraded phones use Flash");
    check(Model.resolve("Pro")==Model.FLASH&&Model.resolve("MiniMax-M3-Flash")==Model.FLASH,"unsupported ID ignored");
    check(Model.resolve("MiniMax-M4")==Model.M4,"M4 opt-in");
    for(Model model:Model.values()){
      check(Model.resolve(model.id)==model,"saved preference");
      check(new JSONObject(AgentServer.hello(model)).getString("model").equals(model.id),"handshake model");
      JSONObject ask=model.request("一加一？","",true);
      check(ask.getString("model").equals(model.id)&&ask.getBoolean("stream"),"glasses model");
      check(ask.getJSONObject("output_config").getString("effort").equals("low"),"short answer effort");
      check(ask.getJSONArray("messages").length()==1&&ask.getJSONArray("messages").getJSONObject(0).getString("content").equals("一加一？"),"one utterance");
      JSONObject translate=model.request("請問車站在哪裡？","日文",false);
      check(translate.getString("model").equals(model.id)&&!translate.getBoolean("stream")&&translate.getString("system").contains("翻成日文"),"phone translation model");
    }
    String frames="event: message_start\ndata: {\"type\":\"message_start\"}\n\n"
      +"data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"ignored\"}}\n\n"
      +"data: {\"type\":\"content_block_start\",\"content_block\":{\"type\":\"text\",\"text\":\"\"}}\n\n"
      +"data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"回答\"}}\n\n"
      +"data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"成功。\"}}\n\n";
    List<String> chunks=new ArrayList<>();
    String text=ModelStream.read(new ByteArrayInputStream(b(frames+"data: {\"type\":\"message_stop\"}\n\n")),chunks::add);
    check(text.equals("回答成功。")&&chunks.equals(Arrays.asList("回答","成功。")),"model stream");
    try{ModelStream.read(new ByteArrayInputStream(b(frames)),part->{});throw new AssertionError("truncated");}catch(EOFException ok){checks++;}
    try{ModelStream.read(new ByteArrayInputStream(b("data: {\"type\":\"error\"}\n\n")),part->{});throw new AssertionError("refusal");}catch(IOException ok){checks++;}
    media();commands();spokenPlaces();panelTests();audioTests();navigation();WalkRouteTest.run();NativeSpeechTest.run();TalkTest.run();QuickReplyTest.run();runServer();System.out.println(checks+" checks passed");
  }
}
