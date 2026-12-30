package com.dog3c.field;

import java.util.regex.*;
import static com.dog3c.field.Command.Kind.*;

/** One short navigation exchange. Only actual dictation enters this class.
 * Plan confirmation is bound to the source and place shown to that user.
 * No saved state, model prompts, location access or map launches here. */
final class VoiceRoute {
  static final long LIMIT_MS=90000;
  private static final Pattern CHANGE=Pattern.compile("^(?:(?:不對|不是|說錯了)[，,。 ]*)?(?:改去|改到|改成|換成|換到|更改為|改為|換去|不是[，,。 ]*(?:是|我要去)|我是說)[，,。 ]*");
  private String owner="",mode="",target="";
  private boolean walking;
  private long until;

  synchronized void clear(){owner=mode=target="";until=0;walking=false;}
  synchronized void expire(long now){if(until!=0&&now>=until)clear();}
  synchronized boolean pending(){return until!=0;}
  private static Command finish(String message){return new Command(NAV_CANCEL,message);}
  private Command prompt(String source,String travel,String name,boolean routes,long now){
    owner=source;mode=travel;target=name;walking=routes&&mode.equals("walking");
    until=now+LIMIT_MS;
    if(name.isEmpty())return new Command(NAV_PROMPT,"隨行導航\n要去哪裡？直接說地點或地址。\n例如「台北車站」\n不去了就說「取消」。");
    String how=mode.equals("driving")?"開車":mode.equals("transit")?"大眾運輸":mode.equals("bicycling")?"自行車":"步行";
    String notice=walking?"位置與目的地將交給 Google":"由 Google 地圖開啟路線";
    return new Command(NAV_PROMPT,how+"到　"+name+"\n"+notice+"\n說「確認規劃」或「改去…」\n不去了就說「取消」。");
  }
  static String barePlace(String input){
    String s=Taiwan.spoken(Command.clean(input)).replaceFirst("[。.!！?？\\s　]+$","").trim();
    // Do not trim a leading 至 in a proper name such as 至善路.
    s=s.replaceFirst("^(?:目的地(?:是|為|改成)?|(?:我?(?:想要|想|要))?(?:前往|去|到))[，,。:： ]*","").trim();
    return s;
  }
  private static boolean question(String s){
    return Command.asksAboutRoute(s)||s.matches("^(?:為什麼|什麼|怎麼|哪裡|幾點|請問|你好|問一下|告訴我|你能|你會|可以幫我|解釋|我想問).*")
      ||s.matches("^(?:(?:不是(?:啦|啊)?|不對)[，,。 ]*)?(?:(?:我(?:是說|問的是)|那|所以)[，,。 ]*)?(?:現在|目前|剛才|今天|明天|後天|那邊|那裡)(?:的呢|呢)?$")
      ||s.matches(".*(?:嗎|呢|天氣如何|會下雨|有下雪|在哪裡|多少|怎麼樣|是誰|好不好|在哪|好嗎)$");
  }
  synchronized Command resolve(String source,String words,Command cmd,String visibleMode,boolean routes,
                               boolean active,boolean unlocked,long now){
    return resolve(source,words,cmd,visibleMode,routes,active,unlocked,now,false);
  }
  synchronized Command resolve(String source,String words,Command cmd,String visibleMode,boolean routes,
                               boolean active,boolean unlocked,long now,boolean direct){
    expire(now);
    if(!unlocked||!owner.equals(source)||active)clear();
    boolean naming=pending();
    String raw=Taiwan.spoken(Command.clean(words)).replaceFirst("[。.!！?？\\s　]+$","").trim();
    if(naming&&(cmd.kind==WALK_STOP||cmd.kind==END||raw.matches("算了|不用了|先不要|取消(?:規劃|路線|行程)|不去了|不要導航"))){
      clear();return finish("已取消導航，沒有送出地點。");
    }
    if(cmd.kind==WALK_PLAN){
      if(!naming||target.isEmpty())return finish("還沒有待確認的地點。請說「導航到」加地點。");
      Command next=new Command(walking?WALK_PLAN:ROUTE,target,direct&&walking?"direct":mode);
      boolean changed=mode.equals("walking")&&walking!=routes;
      clear();
      return changed?finish("路線設定已變更，請重新說目的地。"):next;
    }
    if(active){
      if(direct&&unlocked){
        if(cmd.kind==WALK_HOME)return new Command(WALK_START,"","resume");
        if(cmd.kind==ROUTE){
          if(cmd.value.length()>180)return finish("地點太長，請改說較短的地址。");
          if(routes&&"walking".equals(cmd.option)){clear();return new Command(WALK_PLAN,Taiwan.spoken(cmd.value),"direct");}
        }
        if(cmd.kind==ASK&&routes){
          Matcher midChange=CHANGE.matcher(raw);
          if(midChange.find()){
            String nextPlace=barePlace(raw.substring(midChange.end()));
            if(!nextPlace.isEmpty()&&nextPlace.length()<=180&&!nextPlace.contains("\n")&&!question(raw)&&!words.trim().matches(".*[？?]$")){
              clear();return new Command(WALK_PLAN,nextPlace,"direct");
            }
          }
        }
      }
      if(cmd.kind==WALK_HOME||cmd.kind==ROUTE)return finish("已有步行行程。請先說「結束導航」，再換目的地。");
      return cmd;
    }
    if(cmd.kind==WALK_HOME||cmd.kind==ROUTE){
      if(!unlocked)return finish("請先解鎖手機，再說一次目的地。");
      if(cmd.value.length()>180)return finish("地點太長，請改說較短的地址。");
      if(direct&&cmd.kind==ROUTE&&routes&&"walking".equals(cmd.option)){
        clear();return new Command(WALK_PLAN,Taiwan.spoken(cmd.value),"direct");
      }
      // A direct, named Maps request keeps the existing launch behavior.
      // A bare place given in reply always needs a separate confirmation unless direct mode is active.
      if(!naming&&cmd.kind==ROUTE&&(!routes||!"walking".equals(cmd.option)))return cmd;
      return prompt(source,cmd.option,Taiwan.spoken(cmd.value),routes,now);
    }
    if(naming&&cmd.kind==WALK_START)return prompt(source,mode,target,routes,now);
    if(cmd.kind!=ASK||!unlocked||(!naming&&visibleMode.isEmpty())){
      clear();return cmd;
    }
    Matcher change=CHANGE.matcher(raw);
    boolean correction=change.find();
    String place=barePlace(correction?raw.substring(change.end()):raw);
    String travel=naming?mode:visibleMode;
    if(naming&&raw.matches("重選|改地點|換地點|換個地方|更改目的地|換目的地|說錯了|不是|不對"))
      return prompt(source,travel,"",routes,now);
    if(raw.equals("好")||raw.equals("好的")||raw.equals("確認")||raw.equals("確定")||raw.equals("開始")||raw.equals("對")){
      return naming?prompt(source,travel,target,routes,now):cmd;
    }
    if(question(raw)||words.trim().matches(".*[？?]$")||place.length()>180||place.contains("\n")){
      if(!naming)return cmd;
      clear();return finish("已離開導航。這句話沒有送出，請再問一次。");
    }
    if(place.isEmpty()||raw.matches(".*(?:記筆記|翻譯成|開啟錄音).*"))return prompt(source,travel,"",routes,now);
    if(direct&&routes&&"walking".equals(travel)){
      clear();return new Command(WALK_PLAN,place,"direct");
    }
    return prompt(source,travel,place,routes,now);
  }
}
