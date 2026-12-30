package com.dog3c.field;

import java.util.*;
import java.util.regex.*;

/** Only an explicit utterance can become an Android action. No model output is parsed here. */
final class Command {
  enum Kind { ASK, CONVERSATION, TRANSLATE, NOTE, COUNT, ROUTE, TURN, TURN_DEMO, WALK_HOME, WALK_PLAN, WALK_START, WALK_STOP, NAV_PROMPT, NAV_CANCEL, OPEN, HELP, UNKNOWN, TEST, MODEL, END, NEW_CHAT, CLEAN_CHAT, LIVE_NOTE, RECORD, CAPTURE_STOP, INTERPRET, INTERPRET_STOP }
  final Kind kind;
  final String value, option;
  Command(Kind kind,String value,String option){this.kind=kind;this.value=value;this.option=option;}
  Command(Kind kind,String value){this(kind,value,"");}
  static final String[] MODES={"walking","driving","transit","bicycling"};
  static final String[] LANGS={"繁體中文","英文","日文","韓文"};
  private static final String SEP="[\\s　,，。:：、！!？?]*";
  // A vocative sometimes survives dictation. This never arms a microphone.
  private static final Pattern VOCATIVE=Pattern.compile("^(?:(?:hey|hello|ok|嘿|嗨|哈囉|哈啰|哈嘍|哈喽)"+SEP+"ray[\\s-]*neo|(?:hey|嘿)"+SEP+"nova)(?![a-z])"+SEP,Pattern.CASE_INSENSITIVE);
  private static final Pattern PREFIX=Pattern.compile("^(?:(?:哈囉|你好|嗨|hey|hi)"+SEP+")?(?:隨行|随行|mini[ -]?max|米尼麥克斯|米尼麦克斯)"+SEP,Pattern.CASE_INSENSITIVE);
  private static final Pattern HESITATION=Pattern.compile("^(?:(?:嗯+|呃+|欸+|那個|那个|不好意思|對不起|对不起)"+SEP+")+");
  private static final Pattern POLITE=Pattern.compile("^(?:(?:麻煩|麻烦|你可以|能不能|可以|[請请](?![問问]))"+SEP+")?(?:(?:幫我|帮我|替我|給我|给我)"+SEP+")?");
  private static final Pattern NOTE=Pattern.compile("^(?:記(?:個|一個|一下|一則|一筆)?筆記|记(?:个|一个|一下|一则|一笔)?笔记|新增(?:一則|一条|一筆)?(?:筆記|笔记)|寫筆記|写笔记|記一下|记一下|記下來|记下来|語音筆記|语音笔记|幫我記住|帮我记住|做筆記|做笔记|筆記|笔记|take a note\\b|note\\b)"+SEP,Pattern.CASE_INSENSITIVE);
  // Match just the request, preserving the spelling, spaces and numbers of a place.
  private static final String GAP=SEP+"+";
  private static final Pattern ROUTE=Pattern.compile(
    "^(?:[請请][問问](?:一下)?)?(?:我?(?:[現现]在)?(?:想要|想|需要|要))?(?:[請请]你|可以|能不能)?"+GAP+
    "(?:[幫帮]我|替我)?(?:(?:使用|用|打[開开]|[開开][啟启]|叫出)?\\s*(?:Google\\s*(?:Maps?|地[圖图])|谷歌地[圖图]|[谷穀]歌|地[圖图]))?"+GAP+
    "(?:[幫帮]我)?(?:[規规][劃划])?(?:(?:用|我要|我想|搭乘)?(步行|走路|走[過过]去|[開开][車车]|[駕驾][車车]|搭[車车]|大[眾众][運运][輸输]|公[車车]|捷[運运]|[騎骑]自行[車车]|[騎骑][腳脚]踏[車车]))?"+GAP+
    "(?:(?:跳(?:到)?|切(?:[換换])?(?:到)?|[啟启][動动]|[開开][啟启]|[開开]始|打[開开]|叫出|進入|[設设][定置]?|[開开](?:一?[個个]|一下)?)(?:[隨随]行|眼[鏡镜])?[導导]航(?:一下|功能|畫面|模式)?|[隨随]行[導导]航|[導导]航(?:一下|功能)?|[帶带]我(走(?:路)?)?(?=去|到|前往)|navigate to\\b|directions to\\b)"+SEP,Pattern.CASE_INSENSITIVE);
  private static final Pattern PLAN_ROUTE=Pattern.compile("^(?:[幫帮]我)?[規规][劃划](步行|走路)?路[線线]"+SEP+"(?=去|到|前往|至)");
  private static final Pattern DEST_FIRST_ROUTE=Pattern.compile(
    "^(?:我?(?:[現现]在)?(?:想要|想|需要|要))?(?:(步行|走路)"+SEP+")?(?:前往|去|到)"+SEP+"(.{2,80}?)[\\s　,，。、]+(?:[請请]|[麻麻][煩烦])?(?:[幫帮]我|替我)?(?:跳(?:到)?|切(?:[換换])?(?:到)?|[開开][啟启]|打[開开]|[啟启][動动]|[開开]始|[設设][定置]?)?(?:(步行|走路)"+SEP+")?[導导]航(?:一下)?[。.!！?？\\s　]*$");
  private static final Pattern TO_PLACE=Pattern.compile("^(?:(?:目的地(?:是|[為为]|改成)?|(?:我?(?:想要|想|要))?(?:前往|去|到|至))"+SEP+")?");
  static String place(String words){
    return TO_PLACE.matcher(clean(words)).replaceFirst("").replaceFirst("(?:好[嗎吗]|好不好|可以[嗎吗]|[嗎吗])?[。.!！?？\\s　]*$","").trim();
  }
  static boolean asksAboutRoute(String text){
    String s=Taiwan.spoken(text);
    return s.matches("^(?:是什|是怎|怎|有什|可以|要怎|原理|功能怎|軟體|不能|好用|為什|是什么|为什么).*")
      ||s.matches(".*(?:要多久|多久會到|怎麼走|怎麼用|有多遠|多少錢|是什麼意思|怎麼開|好不好用|為什麼|怎麼回事)[。.!！?？]*$");
  }
  private static final Pattern OPEN=Pattern.compile("^(?:打[開开]|[開开][啟启]|叫出|[啟启][動动]|[開开]一下|open\\s+|launch\\s+)"+SEP+"(.+?)"+SEP+"$",Pattern.CASE_INSENSITIVE);
  private static final Pattern TRANSLATE=Pattern.compile("^(?:把這句話|把这句话)?(?:翻[譯译](?:成|[為为]|一下|到)?|翻成|[譯译]成|translate(?: to)?)"+SEP+
    "(繁[體体]中文|繁中|中文|[國国][語语]|日[文語语]|英[文語语]|[韓韩][文語语]|english|chinese|japanese|korean)?"+SEP,Pattern.CASE_INSENSITIVE);
  private static final Pattern TO=Pattern.compile("^(.{1,1500}?)(?:翻[譯译]成|翻成)(繁[體体]中文|中文|日文|英文|[韓韩]文)"+SEP+"$");
  static String clean(String v){return v.replaceAll("[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f\\x7f]","").trim();}
  static String clip(String s,int max){
    if(s.length()<=max)return s;
    if(max>0&&Character.isHighSurrogate(s.charAt(max-1)))max--;
    return s.substring(0,max);
  }
  private static String lang(String v,String fallback){
    if(v==null)return fallback;
    if(v.matches("(?i)英.|english"))return LANGS[1];
    if(v.matches("(?i)日.|japanese"))return LANGS[2];
    if(v.matches("(?i)[韓韩].|korean"))return LANGS[3];
    return LANGS[0];
  }
  static boolean endNote(String text){
    String s=Taiwan.spoken(clean(text)).replaceAll("[\\s　，,。.!！?？、]","");
    return s.matches("(?:隨行)?(?:停止|結束)(?:即時|實時|語音)?(?:筆記|聽寫|記錄)");
  }
  static boolean endRecording(String text){
    String s=Taiwan.spoken(clean(text)).replaceAll("[\\s　，,。.!！?？、]","");
    return s.matches("(?:隨行)?(?:停止|結束|關閉)(?:即時|實時|手機|持續|連續)?錄音(?:並儲存)?");
  }
  // Spare can include the spoken wake phrase in a single transcription.
  // Use the same anchored prefixes for draft controls and the final command.
  static String speechBody(String input){
    return PREFIX.matcher(VOCATIVE.matcher(input).replaceFirst("")).replaceFirst("");
  }
  static Command parse(String input,String defaultLang,String defaultMode){
    String original=clean(input);
    String line=speechBody(original);
    if(line.equals(original)){
      String withoutHesitation=HESITATION.matcher(original).replaceFirst("");
      if(!withoutHesitation.equals(original)){
        String afterVocative=speechBody(withoutHesitation);
        if(!afterVocative.equals(withoutHesitation))line=afterVocative;
      }
    }
    if(line.isEmpty()&&VOCATIVE.matcher(HESITATION.matcher(original).replaceFirst("")).matches())
      return new Command(Kind.CONVERSATION,"");
    // A vocative is optional. Keep questions about the name Gemini or RayNeo intact.
    String vocativeSource=HESITATION.matcher(line).replaceFirst("");
    if(vocativeSource.matches("(?i)^(?:(?:hey|hello|哈囉|嗨|嘿)[\\s　,，]*)?(?:gemini|雷鳥|雷鸟)[\\s　,，。:：！!、]*.+")){
      String rest=vocativeSource.replaceFirst("(?i)^(?:(?:hey|hello|哈囉|嗨|嘿)[\\s　,，]*)?(?:gemini|雷鳥|雷鸟)"+SEP,"");
      rest=HESITATION.matcher(rest).replaceFirst("");
      if(rest.matches("^(?:請|请|幫我|帮我|麻煩|麻烦|不好意思|那個|我要|我想|要導航|要导航|跳|切|回|聽|听|字幕|打開|打开|開啟|开启|叫出|設定|设定|導航|导航|步行|走路|開車|开车|帶我|带我|記|记|翻|開始|开始|即時|即时|錄音|录音|結束|结束|停止|測試|测试|示範|示范).*"))line=rest;
    }
    String trimmedLead=HESITATION.matcher(line).replaceFirst("");
    String baseLead=trimmedLead.isEmpty()?line:trimmedLead;
    String s=POLITE.matcher(baseLead).replaceFirst("").trim();
    boolean politeRequest=!s.equals(baseLead.trim());
    s=s.replaceFirst("^[聲声]控"+SEP+"(?=(?:[開开]始|[導导]航|自[動动]翻[譯译]|[連连][續续][對对][話话]|跳|切|字幕))","");
    String shortForm=s.replaceFirst("[\\s。.!！?？]+$","");
    String intent=Taiwan.spoken(shortForm).replaceAll("[\\s　，,、。！？!?：:.]","");
    if(intent.matches("(?i)(?:我要|我想)?(?:啟動|開啟|開始|打開|進入|恢復|繼續|跳到|切到|回到)(?:今天的?|24小時內?的?|二十四小時內?的?|隨行|gemini)?(?:連續|持續|語音|自由)?(?:對話|聊天|接話)(?:模式)?|(?:隨行|gemini)?(?:連續|持續)(?:對話|聊天|接話)(?:模式)?|(?:start|resume)(?:continuous)?(?:conversation|chat)"))
      return new Command(Kind.CONVERSATION,"");
    // A stand-alone request to resume arms the existing listener. The next
    // question verifies the 24-hour thread; the command itself is never a prompt.
    if(intent.matches("(?i)(?:我要|我想|我們)?(?:接回|接續|繼續|恢復|回到)(?:今天|昨晚|昨天|24小時內?|二十四小時內?|剛才|剛剛|上一(?:個|段|次)|之前)?(?:跟|和)?(?:gemini)?的?(?:連續|語音)?(?:對話|聊天|話題)"))
      return new Command(Kind.CONVERSATION,"");
    if(intent.matches("(?:關閉|結束|停止|暫停|退出)(?:連續|持續|語音|自由)(?:對話|聊天|接話)(?:模式)?"))return new Command(Kind.END,"");
    String language=InterpretText.start(intent);
    if(!language.isEmpty())return new Command(Kind.INTERPRET,"",language);
    if(InterpretText.end(intent))return new Command(Kind.INTERPRET_STOP,"");
    if(intent.matches("(?:我要|我想)?(?:請)?(?:跳(?:到)?|切(?:換)?(?:到)?|進入|開始|打開|開啟|啟動|來一段)?(?:即時|實時|連續)(?:語音)?(?:筆記|聽寫|記錄)(?:模式|畫面)?|開始(?:做)?(?:語音)?筆記|(?:跳(?:到)?|切(?:換)?(?:到)?)筆記"))
      return new Command(Kind.LIVE_NOTE,"");
    if(intent.matches("(?:我要|我想要?)?(?:跳(?:到)?|切(?:換)?(?:到)?|進入|直接|馬上|開始|開啟|打開|啟動)(?:持續|連續|長時間)錄音(?:模式|畫面|至手動停止)?|(?:持續|連續|長時間)錄音(?:模式|畫面)"))
      return new Command(Kind.RECORD,"","continuous");
    if(intent.matches("(?:我要|我想要?)?(?:跳(?:到|回)?|切(?:換|回)?(?:到)?|回(?:到)?|看|顯示|進入|直接|馬上)(?:即時|實時|手機|隨行)?錄音(?:畫面|模式|頁|和即時筆記|加即時筆記|並做筆記|做筆記)?|(?:即時|實時|手機|隨行)?錄音(?:模式|畫面)"))
      return new Command(Kind.RECORD,"","");
    if(intent.matches("(?:我要|我想要?)?(?:開始|開啟|打開|啟動|來一段)?(?:即時|實時|手機|持續|連續)?錄音(?:和即時筆記|加即時筆記|並做筆記|做筆記)?")){
      boolean auto=politeRequest||intent.matches("(?:我要|我想要?)?(?:開始|開啟|啟動)(?:即時|實時|手機)?錄音(?:和即時筆記|加即時筆記|並做筆記|做筆記)?");
      return new Command(Kind.RECORD,"",auto?"":"manual");
    }
    if(endRecording(intent)||endNote(intent))return new Command(Kind.CAPTURE_STOP,"");
    if(shortForm.matches("(?i)/new|／new|(?:請)?(?:交接後)?(?:開啟|開|換|开始|開始)(?:一個|個|一段)?新(?:對話|对话|聊天)|交接新對話"))return new Command(Kind.NEW_CHAT,"");
    if(shortForm.matches("(?i)/fresh|／fresh|全新話題|全新话题|另開空白對話|不要帶入上文"))return new Command(Kind.CLEAN_CHAT,"");
    if(shortForm.matches("(今天的?|今日)(有幾(筆|則)?|有几(笔|条)?)?(筆記|笔记)(有幾(筆|則)|有几(笔|条))?"))return new Command(Kind.COUNT,"");
    if(shortForm.matches("(?:使用)?[說说]明|指令|你能做什[麼么]|[幫帮]助"))return new Command(Kind.HELP,"");
    if(shortForm.replaceAll("[\\s　，,、。！？!?：:.]","").matches("(?:測試|测试)(?:連線|连线|連接|连接|鏈接|链接|眼鏡|眼镜)|(?:連線|连线|連接|连接|鏡片|镜片)(?:測試|测试)"))return new Command(Kind.TEST,"");
    if(shortForm.matches("(?:查[詢询]|查看|確認|确认)(?:目前的?)?模型|(?:目前|[現现]在|[預预][設设])的?模型")||
        shortForm.matches("(?:你|我)?(?:目前|[現现]在)?(?:正在)?(?:(?:使用|用)(?:的)?|是)(?:是)?(?:什[麼么]|哪一?[種种個个款])大?模型")||
        shortForm.matches("(?:你|我)?(?:目前|[現现]在|[預预][設设])?(?:使用|用)?的?大?模型是(?:什[麼么]|哪一?[個个款])"))return new Command(Kind.MODEL,"");
    if(shortForm.matches("再[見见]|[結结]束(?:[對对][話话])?|停[止下]|先停(?:一下)?|(?:暫停|暂停)(?:收音|[聆听聽]{1,2}|[對对][話话])?|(?:停止|結束|结束)(?:收音|[聆听聽]{1,2}|[對对][話话]|[續续][問问])|沒事了|没事了|取消"))return new Command(Kind.END,"");
    Matcher m=NOTE.matcher(s);
    if(m.find()&&!s.matches("^(?:筆記|笔记)(?:本|型|是|怎|有|的|軟|软).*"))return new Command(Kind.NOTE,s.substring(m.end()).trim());
    if(s.matches("^記住.+|^记住.+")&&!line.equals(s))return new Command(Kind.NOTE,s.substring(2).trim());
    m=TRANSLATE.matcher(s);
    if(m.find())return new Command(Kind.TRANSLATE,s.substring(m.end()).trim(),lang(m.group(1),defaultLang));
    m=TO.matcher(s);
    if(m.matches())return new Command(Kind.TRANSLATE,m.group(1).replaceFirst("^把",""),lang(m.group(2),defaultLang));
    String step=Taiwan.spoken(shortForm).replaceAll("[\\s　,，]","");
    if(step.matches("(?:好|好的|可以|對)?(?:確認|確定|開始)(?:步行)?規劃(?:路線)?|(?:確認|確定)(?:導航|目的地)|就這個地點|規劃路線"))return new Command(Kind.WALK_PLAN,"","walking");
    if(step.matches("(?:好|好的)?(?:結束|停止|退出|取消)(?:眼鏡|隨行|步行)?導航"))return new Command(Kind.WALK_STOP,"");
    if(step.matches("(?:好|好的|可以)?(?:開始步行|確認步行|確認開始步行|開始這條路線)"))return new Command(Kind.WALK_START,"");
    if(step.matches("(?:測試|示範|預覽)(?:一下)?(?:鏡片|導航|轉彎|轉向|導航轉彎)?箭頭|測試導航提示"))
      return new Command(Kind.TURN_DEMO,"");
    if((step.matches("(?:請問|問|顯示|告訴我|查看|再說一次|再看一次)?(?:下一?個?(?:轉彎|路口)|下個彎|下一步)(?:怎麼走|往哪走|往哪邊|怎麼轉|往哪轉|往哪邊轉|在哪裡|還有多遠|有多遠|是什麼方向|的方向)?")
        && !step.equals("下一步")) || step.matches("(?:顯示|重播|查看|再說一次)?(?:目前的?|現在的?)?(?:轉彎提示|導航提示|導航箭頭|轉向提示)|還有多遠要轉彎|前面怎麼轉"))
      return new Command(Kind.TURN,"");
    if(step.matches("(?:我要|我想)?(?:跳(?:到|回)?|切(?:換|回)?(?:到)?|回(?:到)?|看|顯示|進入|繼續)(?:隨行|眼鏡|步行)?導航(?:畫面|模式|頁)?|(?:隨行|眼鏡|步行)?導航(?:畫面|模式)"))
      return new Command(Kind.WALK_HOME,"",defaultMode);
    // Keep questions about navigation as questions. Never treat an arbitrary
    // model answer, a quoted example, or an app's summary job as an intent.
    m=PLAN_ROUTE.matcher(s);
    boolean planMatch=m.lookingAt();
    if(planMatch||(m=ROUTE.matcher(s)).lookingAt()){
      String mode=defaultMode;
      String t=m.group(1);
      if(!planMatch&&t==null&&m.groupCount()>=2&&m.group(2)!=null)t=m.group(2);
      if(t!=null)mode=t.matches(".*[開开駕驾].*")?"driving":t.matches(".*[騎骑].*")?"bicycling":t.matches(".*[步走].*")?"walking":"transit";
      String tail=s.substring(m.end());
      if(asksAboutRoute(tail))return new Command(Kind.ASK,line);
      String destination=place(tail);
      if(destination.isEmpty())return new Command(Kind.WALK_HOME,"",mode);
      return new Command(Kind.ROUTE,destination,mode);
    }
    m=DEST_FIRST_ROUTE.matcher(s);
    if(m.matches()&&!asksAboutRoute(s)){
      String mode=(m.group(1)!=null||m.group(3)!=null)?"walking":defaultMode;
      String destination=place(m.group(2));
      if(!destination.isEmpty()&&!asksAboutRoute(destination))return new Command(Kind.ROUTE,destination,mode);
    }
    m=OPEN.matcher(s);
    if(m.matches()){
      String v=m.group(1).replaceAll("[\\s　]","").toLowerCase(Locale.ROOT).replaceFirst("^手機(?:上)?的?|^手机(?:上)?的?","")
        .replaceFirst("(?:好[嗎吗]|[嗎吗])$","").replaceFirst("(?:應用程式|应用程序|app)$","");
      if(v.matches("(google|谷歌|[穀谷]歌)?(地[圖图]|maps?)"))return new Command(Kind.OPEN,"Google 地圖");
      if(v.matches("gemini|雙子星|双子星|谷歌gemini|googlegemini"))return new Command(Kind.OPEN,"Gemini");
      if(v.matches("相[機机]|照相[機机]|camera|[鏡镜][頭头]"))return new Command(Kind.OPEN,"相機");
      if(v.matches("(google)?(行事[曆历]|日[曆历]|calendar)"))return new Command(Kind.OPEN,"行事曆");
      if(v.matches("youtube|油管|優兔|优兔"))return new Command(Kind.OPEN,"YouTube");
      if(v.matches("line|賴|赖"))return new Command(Kind.OPEN,"LINE");
      if(v.matches("[鬧闹時时][鐘钟]|clock"))return new Command(Kind.OPEN,"時鐘");
      return new Command(Kind.UNKNOWN,"");
    }
    if(shortForm.matches("(?i)(google\\s*)?(地[圖图]|maps?)"))return new Command(Kind.OPEN,"Google 地圖");
    return new Command(Kind.ASK,line.isEmpty()?original:line);
  }
  static boolean fastAction(String phrase){
    String cleaned=clean(phrase);
    if(cleaned.isEmpty()||cleaned.matches(".*[,，、：:…]$"))return false;
    Command cmd=parse(cleaned,"繁體中文","walking");
    switch(cmd.kind){
      case INTERPRET:case INTERPRET_STOP:
      case RECORD:case LIVE_NOTE:case CAPTURE_STOP:
      case WALK_PLAN:case WALK_START:case WALK_STOP:case TURN:case TURN_DEMO:
      case NEW_CHAT:case CLEAN_CHAT:case TEST:
        return true;
      case ROUTE:
        return !cmd.value.isEmpty()&&!cmd.value.matches(".*(?:的|之)$")&&!NativeSpeech.incomplete(cleaned);
      case WALK_HOME:
        String compact=Taiwan.spoken(cleaned).replaceAll("[\\s　，,、。！？!?：:.]","");
        return compact.matches(".*(?:跳|切|回|畫面|模式|繼續).*");
      default:
        return Taiwan.spoken(cleaned).matches("^(?:(?:不對|不是|說錯了)[\\s　，,。]*)?(?:改去|改到|改成|換成|換到|更改為|改為|換去)[^？?嗎呢]{2,80}$");
    }
  }
  static String help(){return "24 小時內自動接續對話，說「暫停」就停。說「字幕翻譯」或「開始自動翻譯」即時顯示日英雙語字幕。對話時直接說「導航到台北車站」或「跳導航」切入導航畫面；說「開始錄音」或「跳錄音」切入錄音畫面（首次聲控錄音請先在手機啟用）。";}
}
