package com.dog3c.field;

import android.content.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Single active Gemini conversation across a 24-hour rolling window. No Google account, chat URL or title list. */
final class DayBook {
  static final String PREF="field.daily";
  private static final String TEST_PREF="field.test.daily";
  final String day,title,previous,scope;
  final int part;
  final long timestamp;
  final boolean resume;
  final boolean known;
  final boolean receiptOnly;
  final boolean sync;
  boolean named;
  DayBook(Context c,Talk.Plan plan,boolean sync){this(c,plan,sync,false);}
  static DayBook diagnostic(Context c,Talk.Plan plan){return new DayBook(c,plan,false,true);}
  private DayBook(Context c,Talk.Plan plan,boolean sync,boolean diagnostic){
    scope=diagnostic?TEST_PREF:PREF;
    this.sync=sync;
    timestamp=plan.now;
    SharedPreferences p=c.getSharedPreferences(scope,Context.MODE_PRIVATE);
    String savedDay=p.getString("day","");
    long savedAt=p.getLong("at",0);
    long lastAt=plan.last()!=null?plan.last().at:savedAt;
    boolean activeWindow=!savedDay.isEmpty()&&(savedDay.equals(plan.day)||(lastAt>0&&Talk.within24h(lastAt,plan.now)));
    boolean reset=plan.manual||plan.rollover||plan.newDay||p.getBoolean("reset",false);
    resume=!reset&&(activeWindow||!plan.fresh());
    day=resume&&!savedDay.isEmpty()?savedDay:(!plan.fresh()&&plan.last()!=null?Talk.day(plan.last().at):plan.day);
    int old=savedDay.equals(day)?p.getInt("part",0):0;
    part=Math.max(1,old+(resume?0:1));
    title=Talk.title(day,part)+(diagnostic?" · 測試":"");
    known=resume&&savedDay.equals(day)&&title.equals(p.getString("title",""));
    previous=known?p.getString("last",""):"";
    receiptOnly=known&&p.getBoolean("receiptOnly",false);
    named=known&&p.getBoolean("named",false);
  }
  static String fingerprint(String s){
    if(s==null||s.isEmpty())return "";
    try{
      byte[] b=MessageDigest.getInstance("SHA-256").digest(LensAccess.normal(s).getBytes(StandardCharsets.UTF_8));
      return android.util.Base64.encodeToString(b,android.util.Base64.NO_WRAP);
    }catch(Exception ignored){return "";}
  }
  boolean matches(String text){return !previous.isEmpty()&&previous.equals(fingerprint(text));}
  static String currentTitle(Context c){
    return currentTitle(c,System.currentTimeMillis());
  }
  static String currentTitle(Context c,long now){
    SharedPreferences p=c.getSharedPreferences(PREF,Context.MODE_PRIVATE);
    String savedDay=p.getString("day","");
    long savedAt=p.getLong("at",0);
    boolean activeWindow=!savedDay.isEmpty()&&(savedDay.equals(Talk.day(now))||(savedAt>0&&Talk.within24h(savedAt,now)));
    if(!activeWindow||!p.getBoolean("named",false)||p.getBoolean("reset",false))return "";
    String expected=Talk.title(savedDay,Math.max(1,p.getInt("part",1)));
    return expected.equals(p.getString("title",""))?expected:"";
  }
  void remember(Context c,String sent){
    remember(c,sent,false);
  }
  // A submit may be accepted just before the foreground window disappears.
  // Preserve only the existing single prompt fingerprint, never a retry queue.
  void remember(Context c,String sent,boolean requireReceipt){
    c.getSharedPreferences(scope,Context.MODE_PRIVATE).edit().clear().putString("day",day)
      .putString("title",title).putInt("part",part).putBoolean("named",named)
      .putLong("at",timestamp>0?timestamp:System.currentTimeMillis())
      .putBoolean("receiptOnly",requireReceipt||sent.isEmpty()&&receiptOnly)
      .putString("last",sent.isEmpty()?previous:fingerprint(sent)).commit();
  }
  static void separate(Context c){
    c.getSharedPreferences(PREF,Context.MODE_PRIVATE).edit().remove("last").putBoolean("reset",true).commit();
  }
  static void forget(Context c){
    for(String name:new String[]{PREF,TEST_PREF})c.getSharedPreferences(name,Context.MODE_PRIVATE).edit().clear().commit();
  }
  static void prune(Context c,long now){
    for(String name:new String[]{PREF,TEST_PREF}){
      SharedPreferences p=c.getSharedPreferences(name,Context.MODE_PRIVATE);
      String savedDay=p.getString("day","");
      long savedAt=p.getLong("at",0);
      boolean expired=savedAt>0?!Talk.within24h(savedAt,now):(!savedDay.isEmpty()&&!savedDay.equals(Talk.day(now)));
      if(expired)p.edit().clear().commit();
    }
  }
}
