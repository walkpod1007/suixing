package com.dog3c.field;
import java.util.*;

/** Translation inputs remain literal data. Only explicit, whole utterances change mode. */
final class InterpretText {
  static String name(String language){return "auto".equals(language)?"日英自動":"en".equals(language)?"英文":"日文";}
  // We receive text, never the glasses' audio. Require positive evidence
  // instead of translating Mandarin misrecognition as Japanese.
  static String detect(String text){
    if(text==null||text.trim().isEmpty())return "";
    if("".equals(check("ja",text)))return "ja";
    if(!hasHan(text)&&"".equals(check("en",text)))return "en";
    return "";
  }
  static boolean hasHan(String text){
    for(int i=0;i<text.length();i++)if(Character.UnicodeScript.of(text.charAt(i))==Character.UnicodeScript.HAN)return true;
    return false;
  }
  static String start(String raw){
    String t=raw.toLowerCase(Locale.ROOT);
    if(t.matches("(?:我想要?|我要)?(?:開啟|開始|打開|啟動|進入)?(?:即時|連續)?(?:日英|英日)?自動(?:即時|連續|語音)?(?:翻譯|口譯|字幕)(?:模式)?|(?:我想要?|我要)?(?:開啟|開始|打開|啟動|進入)(?:翻譯|口譯)(?:模式)?|(?:start|begin)(?:auto|automatic)(?:translation|interpreter)"))return "auto";
    if(t.matches("(?:start|begin)(?:live)?(?:english|japanese)(?:translation|interpreter|captions)"))return t.contains("english")?"en":"ja";
    if(t.matches("(?:日文|日本語)(?:翻訳|通訳)(?:を)?開始"))return "ja";
    if(t.matches("(?:我要|我想)?(?:啟動|開啟|打開|開始|進入)?(?:收音|隨行|眼鏡)?(?:即時|實時|同步|連續|隨行)(?:收音|語音)?(?:翻譯|口譯|字幕)(?:模式)?"))return "default";
    if(t.matches("(?:我要|我想)?(?:跳(?:到)?|切(?:換)?(?:到)?|進入|啟動|開啟|打開|開始|聽取?)?(?:眼鏡|收音|隨行)?(?:即時|實時|連續|同步|雙語)?(?:日文|日語|日本語|英文|英語)(?:即時|實時|連續|同步|語音|雙語)?(?:翻譯|口譯|字幕|字幕翻譯|翻譯字幕|聽譯|翻中文|翻成中文|翻成繁中)(?:模式|畫面)?")||
      t.matches("(?:開始|開啟|打開|啟動)?(?:即時|連續|收音)(?:語音)?(?:翻譯|口譯)(?:日文|日語|日本語|英文|英語)")||
      t.matches("(?:聽|聽取)(?:日文|日語|日本語|英文|英語)(?:字幕)?")||
      t.matches("(?:開始|開啟|打開|跳(?:到)?|切(?:換)?(?:到)?)?[日英]翻中"))return t.contains("英")?"en":"ja";
    if(t.matches("(?:我要|我想)?(?:跳(?:到)?|切(?:換)?(?:到)?|進入)(?:即時|雙語|自動|字幕)?(?:翻譯|口譯|字幕)(?:模式|畫面)?|(?:我要|我想)?(?:開啟|開始|打開|啟動|進入)?(?:即時|連續|雙語|同步)?(?:字幕翻譯|翻譯字幕|雙語字幕|即時字幕|聽取翻譯|聽取字幕|聽取字幕翻譯|聽譯|同步口譯|同步翻譯)(?:模式|畫面)?|(?:翻譯|口譯|字幕翻譯|雙語字幕)(?:模式|畫面)"))return "auto";
    return "";
  }
  static boolean end(String raw){
    String t=Taiwan.spoken(raw).toLowerCase(Locale.ROOT).replaceAll("[\\s　。.!！?？,，、]","");
    return t.matches("(?:隨行)?(?:結束|退出|關閉|停止)(?:自動|日英自動|即時|雙語|英文|日文|同步|連續|語音|字幕)?(?:翻譯|口譯|字幕|聽譯)(?:模式)?|(?:stop|end)(?:live|auto)?(?:translation|interpreting)|(?:翻訳|通訳)(?:を)?(?:終了|停止)");
  }
  static String switchTo(String raw){
    String s=Taiwan.spoken(raw).toLowerCase(Locale.ROOT).replaceAll("[\\s　。.!！?？,，、]","");
    if(s.matches("(?:隨行)?(?:切換到|切換成|切換|改成|換成)(?:日英)?自動(?:翻譯|字幕)?|switchtoauto"))return "auto";
    if(s.matches("(?:隨行)?(?:切換到|切換成|切換|改成|換成)(?:英文|英語)(?:翻譯|字幕)?|switchtoenglish"))return "en";
    if(s.matches("(?:隨行)?(?:切換到|切換成|切換|改成|換成)(?:日文|日語)(?:翻譯|字幕)?|switchtojapanese"))return "ja";
    return "";
  }
  private static final String JA_KANJI="^(?:大丈夫|本当|東京駅|新宿駅|京都駅|大阪駅|札幌駅|渋谷駅|池袋駅|上野駅|品川駅|名古屋駅|博多駅|横浜駅|新幹線|成田空港|羽田空港|関西空港|空港|地下鉄|会議|会計|料金|切符|改札|改札口|乗換|番線|出発|到着|電車|禁煙|営業中|準備中|満席|空席|予約|無料|有料|税込|税抜|半額|割引|化粧室)[？！?！。! ]*$";
  static String check(String lang,String raw){
    if(!"ja".equals(lang)&&!"en".equals(lang))return "language";
    if(raw==null||raw.trim().isEmpty())return "empty";
    if(raw.length()>("ja".equals(lang)?230:560))return "long";
    int latin=0,kana=0,han=0;
    for(int i=0;i<raw.length();i++){
      char x=raw.charAt(i);
      if((x>='a'&&x<='z')||(x>='A'&&x<='Z'))latin++;
      else if((x>=0x3041&&x<=0x30fa)||(x>=0xff66&&x<=0xff9d))kana++;
      else if(Character.UnicodeScript.of(x)==Character.UnicodeScript.HAN)han++;
    }
    if("en".equals(lang)){
      if(latin<1||han>2||kana>0)return "wrong";
    }else if(kana==0&&TravelTerms.match(lang,raw).isEmpty()&&!raw.matches(JA_KANJI))return "wrong";
    return "";
  }
  static String hint(String issue,String lang){
    if("long".equals(issue))return "這段較長，請分句說";
    if("wrong".equals(issue))return "auto".equals(lang)?"未辨認出日文或英文，請檢查聽寫":"未辨認出"+name(lang)+"，請檢查聽寫";
    if("space".equals(issue))return "Pixel 空間不足";
    if("model".equals(issue))return "翻譯模型無法載入";
    if("timeout".equals(issue))return "翻譯逾時，請分句說";
    return "這句不確定，請再說一次";
  }
  static List<String> clauses(String raw,String lang){
    String in=Command.clean(raw).replaceAll("\\s+"," ");
    int width=lang.equals("ja")?50:145;
    List<String> result=new ArrayList<>();
    while(!in.isEmpty()){
      int n=in.length();
      if(n>width){
        int natural=-1,weak=-1;
        for(int i=0;i<width;i++){
          char cp=in.charAt(i);
          if("。！？?!".indexOf(cp)>=0||cp=='.'&&in.charAt(i+1)==' ')natural=i+1;
          else if("、，, ".indexOf(cp)>=0)weak=i+1;
        }
        n=natural>0?natural:weak>width/3?weak:width;
        if(Character.isHighSurrogate(in.charAt(n-1)))n--;
      }
      String p=in.substring(0,n).trim();
      if(!p.isEmpty())result.add(p);
      in=in.substring(n).trim();
    }
    return result;
  }
  // Short greetings easily become the wrong target language in OPUS. Local equivalents
  // are only used for standalone formulae, never as general sentence replacements.
  static String greeting(String lang,String text){
    String s=text.toLowerCase(Locale.ROOT).replaceFirst("[ !！.。？?]+$","").trim();
    if(lang.equals("ja")){
      if(s.equals("こんにちは"))return "你好";
      if(s.matches("おはよう(?:ございます)?"))return "早安";
      if(s.equals("こんばんは"))return "晚安";
      if(s.matches("(?:どうも)?ありがとう(?:ございました|ございます)?"))return "謝謝你";
      if(s.equals("すみません"))return "不好意思";
      if(s.equals("はい"))return "好的";
      if(s.equals("いいえ"))return "不是";
    }else{
      if(s.equals("hi")||s.equals("hello"))return "你好";
      if(s.equals("thanks")||s.equals("thank you"))return "謝謝你";
    }
    return "";
  }
  static String polish(String raw){
    String s=raw.replaceAll("(?<=[\\p{IsHan}])\\s+(?=[\\p{IsHan}])","")
      .replaceAll("\\s*([!?,:。！？，])\\s*","$1")
      .replaceAll("(?<![0-9]),|,(?![0-9])","，").replaceAll("(?<![0-9]):|:(?![0-9])","：")
      .replace('?', '？').replace('!', '！').replaceFirst("\\.$","。");
    return s.trim();
  }
}
