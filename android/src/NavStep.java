package com.dog3c.field;

import java.util.*;
import java.util.regex.*;
import org.json.*;

/** A single instruction from Maps. No location, history, ETA or predictions. */
final class NavStep {
  static final String MAPS="com.google.android.apps.maps";
  enum Move {
    NONE(0,"","請看手機"), STRAIGHT(1,"↑","直行"), LEFT(2,"←","左轉"), RIGHT(3,"→","右轉"),
    BEAR_LEFT(4,"↖","靠左"), BEAR_RIGHT(5,"↗","靠右"), UTURN(6,"↶","迴轉"),
    ROUND(7,"◎","圓環"), ARRIVE(8,"●","抵達"), SLIGHT_LEFT(9,"↖","稍向左轉"),
    SLIGHT_RIGHT(10,"↗","稍向右轉");
    final int id;final String symbol,label;
    Move(int n,String shape,String title){id=n;symbol=shape;label=title;}
  }
  final Move move;
  final String distance,road,action;
  NavStep(Move m,String d,String r,String a){move=m;distance=d;road=r;action=a;}
  static NavStep demo(){return new NavStep(Move.RIGHT,"120 公尺","示範路","右轉");}
  static NavStep status(String eyebrow,String large,String detail){
    return new NavStep(Move.NONE,Command.clip(eyebrow==null?"":eyebrow,14),
      Command.clip(detail==null?"":detail,12),Command.clip(large==null?"":large,7));
  }
  static NavStep example(int i){
    switch(i){
      case 0:return demo();
      case 1:return new NavStep(Move.RIGHT,"90 公尺","示範路","右轉");
      case 2:return new NavStep(Move.RIGHT,"35 公尺","示範路","右轉");
      case 3:return new NavStep(Move.STRAIGHT,"200 公尺","光明大道","直行");
      case 4:return new NavStep(Move.LEFT,"80 公尺","河岸街","左轉");
      case 5:return new NavStep(Move.LEFT,"25 公尺","河岸街","左轉");
      case 6:return new NavStep(Move.ROUND,"50 公尺","向陽圓環","第2出口");
      case 7:return new NavStep(Move.ARRIVE,"","","已抵達");
      default:return null;
    }
  }
  String title(){return (move.symbol+"  "+distance+"  "+action).trim();}
  String line(){return road.isEmpty()?"請以 Google 地圖為準":road;}
  String spoken(){
    if(move==Move.ARRIVE&&distance.isEmpty())return "已抵達，請確認所在位置。";
    String command=move==Move.ROUND&&action.startsWith("第")?"進入圓環，從"+action+"駛出":action;
    return (distance.isEmpty()?"":distance+"後")+command+(road.isEmpty()?"":"，"+road)+"。";
  }
  // A lens receives only the current maneuver and a short expiration time.
  JSONObject fields(boolean demo,int remaining)throws JSONException{
    return new JSONObject().put("dir",String.valueOf(move.id)).put("dist",distance)
      .put("road",Command.clip(road,16)).put("turn",action).put("mode",demo?"demo":"route")
      .put("ttl",String.valueOf(Math.max(0,Math.min(20,remaining))));
  }
  static JSONObject idle()throws JSONException{
    return new JSONObject().put("dir","0").put("dist","").put("road","").put("turn","")
      .put("mode","idle").put("ttl","0");
  }
  static String meters(double meters){
    if(meters>=1000)return String.format(Locale.ROOT,"%.1f 公里",meters/1000);
    int rounded=(int)(5*Math.round(meters/5));
    return Math.max(5,rounded)+" 公尺";
  }
  // Maneuver type is always the explicit Routes API enum, never a word in a street name.
  static Move move(String type){
    switch(type){
      case "TURN_LEFT":case "TURN_SHARP_LEFT":return Move.LEFT;
      case "TURN_RIGHT":case "TURN_SHARP_RIGHT":return Move.RIGHT;
      case "TURN_SLIGHT_LEFT":return Move.SLIGHT_LEFT;
      case "TURN_SLIGHT_RIGHT":return Move.SLIGHT_RIGHT;
      case "RAMP_LEFT":case "FORK_LEFT":return Move.BEAR_LEFT;
      case "RAMP_RIGHT":case "FORK_RIGHT":return Move.BEAR_RIGHT;
      case "UTURN_LEFT":case "UTURN_RIGHT":return Move.UTURN;
      case "ROUNDABOUT_LEFT":case "ROUNDABOUT_RIGHT":return Move.ROUND;
      case "STRAIGHT":return Move.STRAIGHT;
      case "DESTINATION":return Move.ARRIVE;
      default:return Move.NONE;
    }
  }
  static String instruction(String raw){
    String s=Command.clip(raw,320).replaceAll("<[^>]*>","").replaceAll("[\\p{Cf}\\p{Zs}\\s]+"," ").trim();
    s=s.replace("&amp;","&").replace("&lt;","﹤").replace("&gt;","﹥").replace("&#39;","’");
    return Taiwan.spoken(s);
  }
  private static final Pattern STREET=Pattern.compile("(?i)(?:進入|駛入|接上|轉入|走上|轉往|沿著?|朝向|前往|繼續走|上匝道往|\\bonto\\s+|\\bon\\s+)([^，。；,;·。\\n]+)");
  private static final Pattern EXIT=Pattern.compile("第\\s*([0-9一二三四五六七八九十]{1,2})\\s*個?出口");
  static NavStep forManeuver(String type,String raw,double remaining){
    Move m=move(type);
    String s=instruction(raw),label=m.label,road="";
    if(type.equals("TURN_SHARP_LEFT"))label="向左急轉";
    if(type.equals("TURN_SHARP_RIGHT"))label="向右急轉";
    if(m==Move.ARRIVE){
      label=remaining>0?"前往終點":"已抵達";
      road="請確認所在位置";
    }else if(m==Move.NONE){
      // Never guess a direction for stairs, crossings, ferries or an unknown action.
      return new NavStep(Move.NONE,"",Command.clip(s,18),"請看手機");
    }else{
      if(m==Move.ROUND){
        Matcher n=EXIT.matcher(s);if(n.find())label="第"+n.group(1)+"出口";
      }
      Matcher name=STREET.matcher(s);
      if(name.find()){
        road=name.group(1).replaceFirst("(?i)(?:直走|繼續前進|行駛|步行|前進|\\s+for\\b).*","").trim();
      }else if(!s.isEmpty()&&!s.matches("(?:向|往)?"+m.label+"[。.]?"))road=s;
    }
    if(road.matches("(?i).*(?:http|@|\\d{7,}).*"))road="";
    return new NavStep(m,remaining>0?meters(remaining):"",Command.clip(road,18),label);
  }
}
