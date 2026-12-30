package com.dog3c.field;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;

/** Only ever compiled into disposable emulator builds. No path to MiniMax key export. */
public final class TestEndpoint extends ContentProvider {
  public boolean onCreate(){return true;}
  @Override public ParcelFileDescriptor openFile(Uri u,String mode)throws java.io.FileNotFoundException{
    if(Binder.getCallingUid()!=2000||!"ranchu".equals(Build.HARDWARE)||!"/movie".equals(u.getPath())||!"r".equals(mode))
      throw new SecurityException();
    java.util.List<java.io.File> files=LensFilm.history(getContext());
    if(files.isEmpty())throw new java.io.FileNotFoundException();
    return ParcelFileDescriptor.open(files.get(0),ParcelFileDescriptor.MODE_READ_ONLY);
  }
  @Override public Bundle call(String method,String arg,Bundle extras){
    if(Binder.getCallingUid()!=2000||!"ranchu".equals(Build.HARDWARE))throw new SecurityException();
    Bundle b=new Bundle();
    if(method.equals("panel_reset")){
      if(!("com.dog3c."+"fielddemo").equals(getContext().getPackageName()))throw new SecurityException();
      Assistant.prefs(getContext()).edit().remove(HomePanel.ORDER).remove(HomePanel.START)
        .remove(NoticePolicy.SOURCES).remove(NoticePolicy.PREVIEW).remove(NoticePolicy.ENABLED).commit();
      b.putString("value","cleared");return b;
    }
    if(method.equals("movie_finish")){
      if(!("com.dog3c."+"fielddemo").equals(getContext().getPackageName())||!LensFilm.active())throw new SecurityException();
      LensFilm.stop();
      b.putString("value","saving");return b;
    }
    if(method.equals("movie_receipt")){
      if(!("com.dog3c."+"fielddemo").equals(getContext().getPackageName()))throw new SecurityException();
      java.io.File f=LensFilm.history(getContext()).get(0);
      android.net.Uri saved=MovieAlbum.receipt(getContext(),f);
      b.putString("value",saved!=null&&MovieAlbum.matches(getContext(),saved,f)
        &&saved.equals(MovieAlbum.publish(getContext(),f))?"same":"changed");
      return b;
    }
    if(method.equals("movie_reset")||method.equals("movie_status")){
      if(method.equals("movie_reset")){
        if(!("com.dog3c."+"fielddemo").equals(getContext().getPackageName()))throw new SecurityException();
        for(java.io.File f:LensFilm.history(getContext()))LensFilm.remove(getContext(),f);
        Assistant.prefs(getContext()).edit().remove("movie.green.albumNotice.v1").remove("movie.alpha.albumNotice.v1").commit();
      }
      b.putString("value",LensFilm.busy?"busy":LensFilm.active()?"record_"+LensFilm.size():"idle_"+LensFilm.history(getContext()).size());return b;
    }
    if(method.equals("route_entry")){
      b.putString("value",MainActivity.navigationMode().isEmpty()?"off":"active");return b;
    }
    if(method.startsWith("capture_")){
      long identity=Binder.clearCallingIdentity();
      try{b.putString("value",FixtureMic.report(getContext(),method));}
      catch(Exception ex){b.putString("value","error_"+ex.getClass().getSimpleName());}
      finally{Binder.restoreCallingIdentity(identity);}
      return b;
    }
    if(method.equals("restart_fixture")){
      // Model OS process loss, not the user's Force stop (which disables services).
      int pid=android.os.Process.myPid();
      if(!("com.dog3c."+"fielddemo").equals(getContext().getPackageName()))throw new SecurityException();
      new Handler(Looper.getMainLooper()).postDelayed(()->android.os.Process.killProcess(pid),200);
      b.putString("value","restarting");
    }
    if(method.equals("empty_demo_notes"))Assistant.prefs(getContext()).edit().remove("notes").commit();
    if(method.equals("check_demo_note")){
      try{
        org.json.JSONArray notes=Assistant.notes(getContext());
        org.json.JSONObject record=notes.getJSONObject(0);
        int today=0;
        String day=Talk.day(System.currentTimeMillis());
        for(int i=0;i<notes.length();i++)if(day.equals(Talk.day(notes.getJSONObject(i).getLong("at"))))today++;
        boolean exact="明天帶相機電池".equals(record.getString("text"))&&"glasses".equals(record.getString("origin"));
        b.putString("value",exact?record.getString("id")+"_"+notes.length()+"_"+today:"wrong");
      }catch(Exception e){b.putString("value","failed");}
    }
    if(method.equals("stopdemo"))MapLens.main.post(MapLens::endDemo);
    if(method.matches("fixture_fix_(old|speed)")){
      if(!("com.dog3c."+"fielddemo").equals(getContext().getPackageName()))throw new SecurityException();
      // Feed fixed synthetic observations only to our already active emulator trip.
      final WalkService s=WalkService.active;
      if(s==null||!s.tracking)throw new IllegalStateException();
      new Handler(Looper.getMainLooper()).post(()->{
        android.location.Location sample=new android.location.Location("gps");
        sample.setLatitude(1);sample.setLongitude(1);
        sample.setAccuracy(6);
        sample.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos()-(method.endsWith("old")?12000000000L:0L));
        if(method.endsWith("speed"))sample.setSpeed(12f);
        s.onLocationChanged(sample);
      });
      b.putString("value","queued");return b;
    }
    if(method.equals("routes_on")||method.equals("routes_off")){
      long id=Binder.clearCallingIdentity();
      try{
        if(method.equals("routes_on")){
          String mock="AIza"+new String(new char[35]).replace('\0','0');
          Vault.saveRoutes(getContext(),mock.getBytes("US-ASCII"));
          if(!mock.equals(Vault.routes(getContext())))throw new IllegalStateException();
        }else Vault.removeRoutes(getContext());
        b.putString("value",Vault.routesPresent(getContext())?"ready":"off");
      }catch(Exception e){b.putString("value","failed");}finally{Binder.restoreCallingIdentity(id);}
    }
    if(method.startsWith("history_")){
      long id=Binder.clearCallingIdentity();
      try{
        TalkStore store=TalkStore.get(getContext());
        long t=System.currentTimeMillis();String value="fail";
        if(method.equals("history_window"))value=verifyRollingWeek(store,t);
        if(method.equals("history_wipe")){store.clear();DayBook.forget(getContext());LinkService.clearReader();value="empty";}
        if(method.equals("history_previous_day")){
          store.clear();DayBook.forget(getContext());LinkService.clearReader();
          java.util.Calendar yesterday=java.util.Calendar.getInstance();
          yesterday.add(java.util.Calendar.DATE,-1);
          yesterday.set(java.util.Calendar.HOUR_OF_DAY,18);
          long old=yesterday.getTimeInMillis();
          TalkStore.Snapshot start=store.begin("日本有下雪嗎？",old);
          DayBook d=new DayBook(getContext(),start.plan,false);
          d.named=true;d.remember(getContext(),"日本有下雪嗎？");
          if(!store.save(start,new Talk.Pair(old,"日本有下雪嗎？","日本有些地區冬季會下雪。",true),"日本有下雪嗎？",true))throw new IllegalStateException();
          DayBook next=new DayBook(getContext(),store.begin("我是說現在。",t).plan,false);
          value=(!next.resume&&next.part==1&&!d.title.equals(next.title))?"ready":"wrong";
        }
        if(method.equals("history_name_pending")){
          getContext().getSharedPreferences(DayBook.PREF,Context.MODE_PRIVATE).edit().putBoolean("named",false).commit();
          value="pending";
        }
        if(method.equals("history_find")){
          Gemini.resume(getContext());
          value=LensAccess.last;
        }
        if(method.equals("history_day")){
          android.content.SharedPreferences pref=getContext().getSharedPreferences(DayBook.PREF,Context.MODE_PRIVATE);
          int part=pref.getInt("part",0);
          boolean known=pref.getBoolean("named",false)&&Talk.day(t).equals(pref.getString("day",""))&&
              Talk.title(Talk.day(t),part).equals(pref.getString("title",""));
          value=known&&DayBook.currentTitle(getContext()).equals(Talk.title(Talk.day(t),part))?"named_"+part:"unnamed";
        }
        if(method.equals("history_limit")){
          TalkStore.Snapshot start=store.begin("概念測試",t);
          String large=new String(new char[135000]).replace('\0','雪');
          if(!store.save(start,new Talk.Pair(t,"長紀錄","日本下雪",true),large,false))throw new IllegalStateException();
          TalkStore.Snapshot next=store.begin("我是說現在。",t+100);
          value=next.plan.rollover&&next.plan.handoff().contains("日本下雪")?"ready":"wrong";
        }
        if(method.equals("history_seed")){
          store.clear();
          TalkStore.Snapshot one=store.begin("問題甲",t-5000);
          store.save(one,new Talk.Pair(t-5000,"問題甲","回答甲",true),"問題甲",true);
          TalkStore.Snapshot two=store.begin("問題乙",t);
          store.save(two,new Talk.Pair(t,"問題乙","回答乙",false),"問題乙",false);
          value=store.page(Long.MAX_VALUE,t+1000).count==2?"saved":"wrong";
        }
        if(method.equals("history_verify")){
          TalkStore.Page page=store.page(Long.MAX_VALUE,t+1000);
          boolean good=page.rows.size()==2&&page.rows.get(0).question.equals("問題乙")&&page.rows.get(1).answer.equals("回答甲");
          if(good){
            Talk.Pair recent=store.lastGlasses(t+1000);
            good=recent!=null&&recent.glasses&&recent.question.equals("問題甲");
            store.prune(page.rows.get(1).at+Talk.KEEP_MS);
            good=good&&store.page(Long.MAX_VALUE,t+1000).count==1&&store.lastGlasses(t+1000)==null;
            store.separate(true,t+1000);
            TalkStore.Snapshot current=store.begin("繼續",t+1100);
            good=good&&current.plan.manual&&current.plan.handoff().contains("問題乙")&&!current.plan.handoff().contains("問題甲");
            store.separate(false,t+1200);
            good=good&&store.begin("新的",t+1300).plan.recent.isEmpty();
            store.clear();
            good=good&&!store.save(current,new Talk.Pair(t,"問題丙","回答丙",false),"問題丙",false);
            good=good&&store.page(Long.MAX_VALUE,t+1500).count==0;
          }
          value=good?"verified":"wrong";
        }
        if(method.equals("history_last_day")){
          // Expose only the date of a synthetic turn, not its question or answer.
          // lastGlasses() deliberately excludes yesterday after midnight.
          TalkStore.Page page=store.page(Long.MAX_VALUE,t+5);
          value=page.rows.isEmpty()?"empty":Talk.day(page.rows.get(0).at);
        }
        if(method.equals("history_count"))value=Integer.toString(store.page(Long.MAX_VALUE,t+5).count);
        b.putString("value",value);
      }catch(Exception ex){b.putString("value","failed_"+ex.getClass().getSimpleName());}finally{Binder.restoreCallingIdentity(id);}
    }
    if(method.equals("token"))b.putString("value",LinkService.token(getContext()));
    if(method.equals("enable"))Assistant.prefs(getContext()).edit().putBoolean("enabled",true).commit();
    if(method.equals("api_fixture"))Assistant.prefs(getContext()).edit().putBoolean("apiMode",true).commit();
    if(method.equals("native_fixture"))Assistant.prefs(getContext()).edit().remove("apiMode").commit();
    if(method.equals("default"))Assistant.prefs(getContext()).edit().remove("model").commit();
    if(method.equals("m4"))Assistant.prefs(getContext()).edit().putString("model",Model.M4.id).commit();
    if(method.equals("fixture")){
      try{
        if(!Vault.present(getContext()))Vault.save(getContext(),"offline-example-value-only".getBytes("UTF-8"));
        if(!"offline-example-value-only".equals(Vault.api(getContext())))throw new SecurityException();
        b.putString("value","ok");
      }catch(Exception e){b.putString("value","failed");}
    }
    return b;
  }
  // Keep real clocks and account history untouched. Exercise the Android
  // store using one deterministic timeline in the disposable test package.
  private String verifyRollingWeek(TalkStore store,long now)throws Exception{
    if(!("com.dog3c."+"fielddemo").equals(getContext().getPackageName()))throw new SecurityException();
    final long day=24L*60*60*1000;
    if(Talk.KEEP_MS!=7*day)return "duration";
    java.util.Calendar noon=java.util.Calendar.getInstance();
    noon.setTimeInMillis(now);
    noon.set(java.util.Calendar.HOUR_OF_DAY,12);
    final long start=noon.getTimeInMillis()-6*day;
    store.clear();
    try{
      long at=start;
      for(int i=0;i<27;i++){
        int date=i/3,slot=i%3;
        at=start+date*day+slot*1000L;
        if(slot==0&&store.lastGlasses(at-1)!=null)return "prior_day_lens";
        // At exactly 168 hours the matching old row is no longer eligible.
        if(i>=21&&store.page(Long.MAX_VALUE,at-1).count!=21)return "expired_early";
        String question="問["+i+"]",reply="答["+i+"]";
        TalkStore.Snapshot s=store.begin(question,at);
        boolean nextDay=date>0&&slot==0;
        if(s.plan.newDay!=nextDay||s.plan.fresh()!=(i==0||nextDay))return "date_boundary";
        String prompt=s.plan.prompt(question,true);
        if(nextDay&&!prompt.contains("答["+(i-1)+"]"))return "lost_topic";
        if(slot!=0&&!question.equals(prompt))return "unexpected_handoff";
        if(i>=21&&store.page(Long.MAX_VALUE,at).count!=20)return "expired_late";
        if(!store.save(s,new Talk.Pair(at,question,reply,slot!=2),prompt,s.plan.fresh()))return "save";
        if(slot==2){
          Talk.Pair projected=store.lastGlasses(at);
          if(projected==null||!projected.answer.equals("答["+(i-1)+"]"))return "phone_only";
        }
      }
      TalkStore.Page newest=store.page(Long.MAX_VALUE,at);
      TalkStore.Page older=store.page(newest.nextId,at);
      if(newest.count!=21||newest.rows.size()!=15||older.rows.size()!=6||older.nextId!=0)return "page_count";
      int n=26;
      for(TalkStore.Page page:new TalkStore.Page[]{newest,older}){
        for(Talk.Pair p:page.rows)if(!p.question.equals("問["+(n--)+"]"))return "page_order";
      }
      // Keep the ninth day's final phone question in the handoff, but never on the
      // lens at startup. Then verify that an empty thread excludes all rows.
      store.separate(true,at+1);
      Talk.Plan carry=store.begin("繼續",at+2).plan;
      String summary=carry.handoff();
      if(!carry.manual||!summary.contains("答[26]")||store.lastGlasses(at+2)!=null)return "carry";
      for(int i=0;i<6;i++)if(summary.contains("答["+i+"]"))return "old_answer";
      store.separate(false,at+3);
      TalkStore.Snapshot blank=store.begin("新的",at+4);
      if(!blank.plan.handoff().isEmpty())return "fresh";
      // An isolated answer must age out of the summary even when the
      // most-recent-16 cap cannot be the reason that it disappeared.
      if(!store.save(blank,new Talk.Pair(at+4,"新的","新回答",true),"新的",true))return "fresh_save";
      long expires=at+4+Talk.KEEP_MS;
      Talk.Plan last=store.begin("追問",expires-1).plan;
      if(last.recent.size()!=1||!last.handoff().contains("新回答"))return "final_millisecond";
      Talk.Plan empty=store.begin("追問",expires).plan;
      if(!empty.handoff().isEmpty()||store.page(Long.MAX_VALUE,expires).count!=0)return "expired_handoff";
      return "window_verified";
    }finally{store.clear();}
  }
  public Cursor query(Uri u,String[] p,String s,String[] a,String o){throw new SecurityException();}
  public Uri insert(Uri u,ContentValues v){throw new SecurityException();}
  public int delete(Uri u,String w,String[] a){throw new SecurityException();}
  public int update(Uri u,ContentValues v,String w,String[] a){throw new SecurityException();}
  public String getType(Uri u){return null;}
}
