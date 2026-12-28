package com.dog3c.field;

import android.os.*;
import org.json.*;

/** Latest in-memory view for the private RayNeo app. No notification listener. */
final class MapLens {
  static final Handler main=new Handler(Looper.getMainLooper());
  static volatile int liveReads,demoCount,polls,demoReads;
  static volatile long lastPull;
  static volatile boolean onRoute;
  static boolean navigating(){return onRoute;}
  private static volatile Frame current;
  private static final class Frame {
    final NavStep step;
    final long until;
    final boolean demo;
    final int remaining,percent,segment,segments,accuracy;
    Frame(NavStep s,boolean example,long ms){
      step=s;demo=example;until=SystemClock.elapsedRealtime()+ms;
      WalkService walking=WalkService.active;
      WalkRoute.Tracker t=walking==null?null:walking.tracker;
      accuracy=example||walking==null?0:WalkService.errorMeters;
      if(example){
        int k=Math.max(0,Math.min(7,index-1));
        remaining=new int[]{450,420,365,330,130,75,50,0}[k];percent=100-remaining*100/450;
        segment=new int[]{1,1,1,2,3,3,4,4}[k];segments=4;
      }else if(t!=null){
        remaining=t.arrived?0:(int)Math.max(0,Math.round(t.route.total-t.progress));
        percent=t.percent();segment=t.current+1;segments=t.route.steps.size();
      }else{remaining=percent=segment=segments=0;}
    }
  }
  private static final Runnable expire=()->{if(frame()==null)clear();};
  private static final Runnable freshness=()->{if(!activeDisplay())LinkService.refreshUI();};
  private static final Runnable advance=MapLens::advanceExample;
  private static int index;
  private static Frame frame(){Frame f=current;return f!=null&&SystemClock.elapsedRealtime()<f.until?f:null;}
  static NavStep step(){Frame f=frame();return f==null?null:f.step;}
  static boolean demoActive(){Frame f=frame();return f!=null&&f.demo;}
  static boolean activeDisplay(){return lastPull>0&&SystemClock.elapsedRealtime()-lastPull<5700;}
  static JSONObject read()throws JSONException{return read(false);}
  static JSONObject read(boolean details)throws JSONException{
    polls++;long now=SystemClock.elapsedRealtime();
    boolean first=!activeDisplay();lastPull=now;
    main.removeCallbacks(freshness);main.postDelayed(freshness,5800);
    if(first)LinkService.refreshUI();
    Frame f=frame();
    if(f==null)return onRoute?new NavStep(NavStep.Move.NONE,"","","請看手機").fields(false,5):NavStep.idle();
    int left=(int)((f.until-now)/1000);
    if(left<=0)return NavStep.idle();
    if(f.demo)demoReads++;else liveReads++;
    JSONObject item=f.step.fields(f.demo,left);
    if(details&&f.segments>0)item.put("remaining",NavStep.meters(f.remaining)).put("percent",f.percent)
      .put("segment",f.segment).put("segments",f.segments);
    if(details&&f.accuracy>0)item.put("accuracy",f.accuracy);
    return item;
  }
  static void clear(){
    current=null;main.removeCallbacks(advance);main.removeCallbacks(expire);
    LinkService.refreshUI();
  }
  static void stop(){
    onRoute=false;lastPull=0;main.removeCallbacks(freshness);clear();
  }
  static boolean demo(){
    if(!LinkService.live()||navigating()||frame()!=null)return false;
    index=0;demoCount++;advanceExample();return true;
  }
  static void endDemo(){if(demoActive())clear();}
  private static void advanceExample(){
    if(navigating()||!LinkService.live()){endDemo();return;}
    NavStep next=NavStep.example(index++);
    if(next==null){endDemo();return;}
    // The on-screen example changes in place. No notification or map intent.
    put(next,true,9000);
    main.postDelayed(advance,5000);
  }
  private static void put(NavStep step,boolean example,long ms){
    main.removeCallbacks(expire);
    current=new Frame(step,example,ms);
    main.postDelayed(expire,ms+30);LinkService.refreshUI();
  }
  static void live(NavStep step,int lifetime){
    main.removeCallbacks(advance);onRoute=true;
    if(step==null)clear();else put(step,false,lifetime);
  }
  static void finish(){onRoute=false;clear();}
}
