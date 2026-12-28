package com.dog3c.field;

import java.util.*;
import java.util.regex.*;

/** Only an explicit utterance can become an Android action. No model output is parsed here. */
final class Command {
  enum Kind { ASK, TRANSLATE, NOTE, COUNT, ROUTE, TURN, TURN_DEMO, WALK_HOME, WALK_START, WALK_STOP, OPEN, HELP, UNKNOWN, TEST, MODEL, END, NEW_CHAT, CLEAN_CHAT, LIVE_NOTE, RECORD, CAPTURE_STOP, INTERPRET, INTERPRET_STOP }
  final Kind kind;
  final String value, option;
  Command(Kind kind,String value,String option){this.kind=kind;this.value=value;this.option=option;}
  Command(Kind kind,String value){this(kind,value,"");}
  static final String[] MODES={"walking","driving","transit","bicycling"};
  static final String[] LANGS={"繁體中文","英文","日文","韓文"};
  private static final String SEP="[\\s　,，。:：、！!？?]*";
  private static final Pattern PREFIX=Pattern.compile("^(?:(?:哈囉|你好|嗨|hey|hi)"+SEP+")?(?:隨行|随行|mini[ -]?max|米尼麥克斯|米尼麦克斯)"+SEP,Pattern.CASE_INSENSITIVE);
  private static final Pattern POLITE=Pattern.compile("^(?:(?:麻煩|麻烦|你可以|能不能|可以|請|请)"+SEP+")?(?:(?:幫我|帮我|替我|給我|给我)"+SEP+")?");
  private static final Pattern NOTE=Pattern.compile("^(?:記(?:個|一個|一下|一則|一筆)?筆記|记(?:个|一个|一下|一则|一笔)?笔记|新增(?:一則|一条|一筆)?(?:筆記|笔记)|寫筆記|写笔记|記一下|记一下|記下來|记下来|語音筆記|语音笔记|幫我記住|帮我记住|做筆記|做笔记|筆記|笔记|take a note\\b|note\\b)"+SEP,Pattern.CASE_INSENSITIVE);
  private static final Pattern ROUTE=Pattern.compile("^(?:我要|我想|我需要)?(?:(?:用|打開|打开|開啟|开启|叫出)?\\s*(?:Google\\s*(?:Maps?|地[圖图])|谷歌地[圖图]|[谷穀]歌|地[圖图]))?"+SEP+
    "(?:(?:用|我要|我想|搭乘)?(步行|走路|走[過过]去|[開开][車车]|[駕驾][車车]|搭[車车]|大[眾众][運运][輸输]|公[車车]|捷[運运]|[騎骑]自行[車车]|[騎骑][腳脚]踏[車车]))?"+SEP+
    "(?:(?:[啟启][動动]|[開开][啟启]|[開开]始|打[開开]|叫出)?[導导]航(?:去|到|至|前往)?|[帶带]我(?:去|到|前往)|navigate to\\b|directions to\\b)"+SEP,Pattern.CASE_INSENSITIVE);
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
  static Command parse(String input,String defaultLang,String defaultMode){
    String original=clean(input);
    String line=PREFIX.matcher(original).replaceFirst("");
    // A vocative is optional. Keep questions about the name Gemini intact.
    if(line.matches("(?i)^(?:hey[ ]+)?gemini[\\s　,，。:：！!、]*.+")){
      String rest=line.replaceFirst("(?i)^(?:hey[ ]+)?gemini"+SEP,"");
      if(rest.matches("^(?:請|请|幫我|帮我|麻煩|麻烦|我要|打開|打开|開啟|开启|叫出|導航|导航|步行|走路|開車|开车|帶我|带我|記|记|翻|開始|开始|即時|即时|錄音|录音|結束|结束|停止|測試|测试|示範|示范).+"))line=rest;
    }
    String s=POLITE.matcher(line).replaceFirst("").trim();
    String shortForm=s.replaceFirst("[\\s。.!！?？]+$","");
    String intent=Taiwan.spoken(shortForm).replaceAll("[\\s　，,、。！？!?：:.]","");
    String language=InterpretText.start(intent);
    if(!language.isEmpty())return new Command(Kind.INTERPRET,"",language);
    if(InterpretText.end(intent))return new Command(Kind.INTERPRET_STOP,"");
    if(intent.matches("(?:我要|我想)?(?:請)?(?:開始|打開|開啟|啟動|來一段)?(?:即時|實時|連續)(?:語音)?(?:筆記|聽寫|記錄)|開始(?:做)?(?:語音)?筆記"))
      return new Command(Kind.LIVE_NOTE,"");
    if(intent.matches("(?:我要|我想)?(?:開始|開啟|打開|啟動|來一段)?(?:即時|實時|手機)?錄音(?:和即時筆記|加即時筆記|並做筆記|做筆記)?"))
      return new Command(Kind.RECORD,"");
    if(intent.matches("(?:停止|結束)(?:即時|實時|手機)?錄音")||endNote(intent))return new Command(Kind.CAPTURE_STOP,"");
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
    if(step.matches("(?:我要|我想|開始|開啟|打開|進入)?(?:步行|隨行|眼鏡)?導航"))return new Command(Kind.WALK_HOME,"","walking");
    if(step.matches("(?:結束|停止|退出|取消)(?:眼鏡|隨行|步行)?導航"))return new Command(Kind.WALK_STOP,"");
    if(step.matches("開始步行|確認步行|確認開始步行|開始這條路線"))return new Command(Kind.WALK_START,"");
    if(step.matches("(?:測試|示範|預覽)(?:一下)?(?:鏡片|導航|轉彎|轉向|導航轉彎)?箭頭|測試導航提示"))
      return new Command(Kind.TURN_DEMO,"");
    if((step.matches("(?:請問|問|顯示|告訴我|查看|再說一次|再看一次)?(?:下一?個?(?:轉彎|路口)|下個彎|下一步)(?:怎麼走|往哪走|往哪邊|怎麼轉|往哪轉|往哪邊轉|在哪裡|還有多遠|有多遠|是什麼方向|的方向)?")
        && !step.equals("下一步")) || step.matches("(?:顯示|重播|查看|再說一次)?(?:目前的?|現在的?)?(?:轉彎提示|導航提示|導航箭頭|轉向提示)|還有多遠要轉彎|前面怎麼轉"))
      return new Command(Kind.TURN,"");
    // Keep questions about navigation as questions. Never treat an arbitrary
    // model answer, a quoted example, or an app's summary job as an intent.
    if(s.matches("^[導导]航(?:是|怎|有什|可以|要怎|原理|功能|軟體|软件|不能|好用|[為为]什).*"))return new Command(Kind.ASK,line);
    m=ROUTE.matcher(s);
    if(m.find()){
      String mode=defaultMode;
      String t=m.group(1);
      if(t!=null)mode=t.matches(".*[開开駕驾].*")?"driving":t.matches(".*[騎骑].*")?"bicycling":t.matches(".*[步走].*")?"walking":"transit";
      String destination=s.substring(m.end()).replaceFirst("(?:好[嗎吗]|[嗎吗])?[。.!！?？]*$","").trim();
      if(destination.isEmpty()&&s.matches(".*[導导]航[。.!！?？]*"))return new Command(Kind.OPEN,"Google 地圖");
      return new Command(Kind.ROUTE,destination,mode);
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
  static String help(){return "說「導航到台北車站」看步行指引，或說「測試導航箭頭」。在「隨行」可說「開始即時筆記」，說「結束筆記」儲存。說「開始錄音」要在 Pixel 按開始。也可以翻譯、記筆記、開新對話或打開相機。";}
}
