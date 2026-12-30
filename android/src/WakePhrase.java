package com.dog3c.field;

import org.json.*;

/** Only an isolated, finalized "hello ray neo" phrase is accepted on Pixel.
 * "hey ray neo" stays in GRAMMAR as a negative distractor so Pixel never fires
 * a competing spare.say push that interrupts the glasses' native Hey RayNeo mic! */
final class WakePhrase {
  static final String GRAMMAR="[\"hello ray neo\",\"hello radio\",\"hello rainy\",\"hello rainbow\","+
    "\"hello how are you\",\"hello friend\",\"hello there\",\"hey ray neo\",\"hello rachel\","+
    "\"hello really\",\"hello world\",\"hello good morning\",\"[unk]\"]";
  static boolean matches(JSONObject event){
    String text=event.optString("text","");
    if(!text.equals("hello ray neo")&&!text.endsWith(" hello ray neo"))return false;
    JSONArray words=event.optJSONArray("result");
    if(words==null||words.length()<3)return false;
    int first=words.length()-3;
    if(first>0){
      JSONObject prior=words.optJSONObject(first-1),hello=words.optJSONObject(first);
      if(prior==null||hello==null)return false;
      double boundary=prior.optDouble("end",-1);
      if(!(boundary>=0&&hello.optDouble("start",-1)-boundary>=0.85))return false;
    }else if(!text.equals("hello ray neo"))return false;
    double start=0,previous=0;
    for(int i=0;i<3;i++){
      JSONObject token=words.optJSONObject(first+i);
      if(token==null||!(i==0?"hello":i==1?"ray":"neo").equals(token.optString("word")))return false;
      double confidence=token.optDouble("conf",0),at=token.optDouble("start",-1),end=token.optDouble("end",-1);
      if(!(confidence>=0.78&&confidence<=1&&at>=0&&end>at))return false;
      if(i==0)start=at;
      else if(at-previous>0.50||at+0.05<previous)return false;
      previous=end;
    }
    return previous-start>=0.42&&previous-start<=3.2;
  }
}
