package com.dog3c.field;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Closed constructions that lose their counter or payment term with short
 * utterances. Only whole clauses can match. The general translator handles
 * all other sentences including those with modifiers or ambiguous negation.
 */
final class TravelTerms {
  private static final String NUMBER="([1-9][0-9]{0,2}|[一二三四五六七八九]?十[一二三四五六七八九]?|[一二三四五六七八九])";
  private static final String REQUEST="(?:お願い(?:し|致し)ます|おねがいします|ください|下さい)";
  private static final Pattern COUNT=Pattern.compile(
      "^(これ|それ|あれ|切符|チケット|お水|水|ビール|コーヒー|珈琲|紅茶|お茶|荷物|大人|子供|子ども|こども)?(?:を|は|が)?"+
      NUMBER+"(人分|人前|名様|名さま|名|人|枚|個|つ|本|杯|泊|部屋|台|席|点)(?:を)?("+REQUEST+"|です|になります)?$");
  private static final Pattern PRICE=Pattern.compile(
      "^(これ|それ|あれ|お会計|料金|運賃|切符|チケット|全部|合計)?(?:は|で|の料金は)?お?いくら(?:ですか|になりますか|かかりますか|でしょうか)?$");
  private static final Pattern PAY_JP=Pattern.compile(
      "^(?:ここで|ここでは|こちらで|お支払いは)?(クレジットカード|デビットカード|カード|現金|電子マネー|交通系ICカード)(?:で|は|が|を|でも|も)?"+
      "(使えます|利用できます|使うことができます|払えます|支払えます|お支払いできます|大丈夫です|いいです|使えません|利用できません|払えません|支払えません)(か)?$");
  private static final String BY="(?:by|with|using) (?:a |my |our |this )?(credit card|debit card|card|cash)";
  private static final Pattern ASK_EN=Pattern.compile("^(?:can|may|could) (?:i|we) pay "+BY+"(?: here| please)?$");
  private static final Pattern CARD_EN=Pattern.compile(
      "^((?:do|can|will) you|you|we|we do not|we don't|we cannot|we can't|you don't|you do not) (?:take|accept) (credit cards?|debit cards?|cards?|cash)(?: here)?$");
  private static String item(String key){
    if(key==null)return "";
    switch(key){
      case "これ":return "這個";
      case "それ":case "あれ":return "那個";
      case "お水":case "水":return "水";
      case "切符":return "車票";
      case "チケット":return "票";
      case "ビール":return "啤酒";
      case "コーヒー":case "珈琲":return "咖啡";
      case "紅茶":return "紅茶";
      case "お茶":return "茶";
      case "荷物":return "行李";
      case "大人":return "成人";
      case "子供":case "子ども":case "こども":return "兒童";
      case "お会計":case "合計":case "全部":return "總共";
      case "料金":return "費用";
      case "運賃":return "車資";
      default:return "";
    }
  }
  private static String amount(String unit){
    switch(unit){
      case "人前":case "人分":return "人份";
      case "名":case "名様":case "名さま":case "人":return "位";
      case "枚":return "張";
      case "個":case "つ":return "個";
      case "杯":return "杯";
      case "本":return "瓶";
      case "泊":return "晚";
      case "部屋":return "間房";
      case "台":return "台";
      case "席":return "個座位";
      default:return "件";
    }
  }
  private static String payment(String type){
    switch(type){
      case "クレジットカード":case "credit card":case "credit cards":return "刷信用卡";
      case "カード":case "card":case "cards":return "刷卡";
      case "デビットカード":case "debit card":case "debit cards":return "刷簽帳金融卡";
      case "電子マネー":return "用電子支付";
      case "交通系ICカード":return "用交通 IC 卡";
      default:return "付現";
    }
  }
  static String match(String lang,String input){
    String s=Normalizer.normalize(input,Normalizer.Form.NFKC).replace('’','\'').trim();
    boolean question=s.matches(".*\\?[ !?。]*$");
    s=s.replaceFirst("[ .!?。]+$","").trim();
    if(lang.equals("ja")){
      s=s.replaceAll("[ ,、]","");
      s=s.replaceFirst("^ふたり(?:ぶん|分)","二人分").replaceFirst("^ひとり(?:ぶん|分)","一人分")
         .replaceFirst("^ひとつ","一つ").replaceFirst("^ふたつ","二つ").replaceFirst("^みっつ","三つ");
      Matcher m=COUNT.matcher(s);
      if(m.matches()){
        String object=item(m.group(1)),counter=m.group(3),verb=m.group(4);
        if(counter.equals("個")&&object.matches("車票|票"))counter="枚";
        if(counter.equals("本")&&!object.matches("水|啤酒|茶"))return "";
        if(counter.equals("つ")&&m.group(2).length()>1)return "";
        if(object.equals("行李")&&counter.equals("個"))counter="点";
        String count=m.group(2).equals("二")?"兩":m.group(2);
        String qty=count+amount(counter);
        boolean request=verb!=null&&verb.matches(REQUEST);
        if(object.endsWith("個"))return object+(request?"，請給我":"，")+qty+(question?"？":"。");
        String what=qty+object;
        if(request&&!amount(counter).equals("位"))return "請給我"+what+(question?"？":"。");
        if(request)return what+"，麻煩了。";
        return what+(question?"？":"。");
      }
      m=PAY_JP.matcher(s);
      if(m.matches()){
        boolean denied=m.group(2).endsWith("ません");
        return (denied?"不能":"可以")+payment(m.group(1))+(question||m.group(3)!=null?"嗎？":"。");
      }
      m=PRICE.matcher(s);if(m.matches())return item(m.group(1))+"多少錢？";
      if(s.matches("(?:お会計|お勘定)(?:を)?"+REQUEST))return "麻煩結帳。";
      if(s.matches("(?:もう少し|もっと)?ゆっくり(?:と)?話して(?:ください|下さい|いただけますか|もらえますか)"))return "麻煩說慢一點。";
    }else if(lang.equals("en")){
      s=s.toLowerCase(Locale.ROOT).replaceAll(",?\\s+"," ");
      Matcher m=ASK_EN.matcher(s);
      if(m.matches())return "可以"+payment(m.group(1))+"嗎？";
      m=CARD_EN.matcher(s);
      if(m.matches()){
        boolean deny=m.group(1).endsWith("not")||m.group(1).endsWith("n't");
        return (deny?"不能":"可以")+payment(m.group(2))+(question||m.group(1).contains(" you")?"嗎？":"。");
      }
    }
    return "";
  }
}
