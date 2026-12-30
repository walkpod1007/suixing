package com.dog3c.field;

import java.util.ArrayDeque;
import java.util.Iterator;

/** Decisions about noisy samples. Only the active trip holds the short, in-memory candidate list. */
final class WalkFix {
  static final int GUIDE_METERS=25,PREVIEW_METERS=60;
  static final long FRESH_MS=8000,STABLE_MS=2000,PREVIEW_WAIT_MS=9000,GRACE_MS=4000;
  static final class Sample {
    final WalkRoute.Point point;
    final double radius;
    final long stamp;
    final String provider;
    Sample(WalkRoute.Point position,double accuracy,long time,String source){
      point=position;radius=accuracy;stamp=time;provider=source==null?"":source;
    }
    boolean valid(long now){
      return point!=null&&stamp>=0&&stamp<=now&&now-stamp<FRESH_MS
          &&Double.isFinite(radius)&&radius>0;
    }
    boolean coarse(){return radius>GUIDE_METERS;}
    int meters(){return (int)Math.ceil(radius);}
  }
  final long start;
  int samples,stale;
  private final ArrayDeque<Sample> candidates=new ArrayDeque<>();
  private Sample displayed,reliable;
  WalkFix(long now){start=now;}
  void clear(){candidates.clear();displayed=reliable=null;}
  boolean observe(Sample fix,long now){
    samples++;
    if(!fix.valid(now)){stale++;return false;}
    if(displayed==null||!displayed.valid(now)||fix.radius<displayed.radius||
        fix.stamp>=displayed.stamp+GRACE_MS||fix.stamp>=displayed.stamp&&fix.provider.equals(displayed.provider))displayed=fix;
    return true;
  }
  Sample plan(Sample fix,long now){
    if(!observe(fix,now))return null;
    if(!fix.coarse())return fix;
    if(fix.stamp<start)return null;
    if(fix.radius>PREVIEW_METERS){
      candidates.removeIf(s->s.provider.equals(fix.provider)&&s.stamp<=fix.stamp);
      return null;
    }
    // Network and fused may repeat a single measurement. Repeats cannot establish stability.
    for(Iterator<Sample> i=candidates.iterator();i.hasNext();){
      Sample other=i.next();
      if(!other.valid(now)||other.stamp==fix.stamp&&other.radius>=fix.radius)i.remove();
      else if(other.stamp==fix.stamp)return approximate(now);
    }
    candidates.addLast(fix);
    while(candidates.size()>32)candidates.removeFirst();
    return approximate(now);
  }
  Sample approximate(long now){
    if(now-start<PREVIEW_WAIT_MS)return null;
    Sample newest=null;
    for(Sample s:candidates)if(s.valid(now)&&(newest==null||s.stamp>newest.stamp))newest=s;
    if(newest==null||now-newest.stamp>GRACE_MS)return null;
    boolean stable=false;
    for(Sample prior:candidates){
      if(!prior.valid(now)||prior==newest)continue;
      double maxDrift=Math.max(15,Math.min(30,Math.min(prior.radius,newest.radius)*.60));
      if(prior.point.meters(newest.point)>maxDrift)return null;
      if(newest.stamp-prior.stamp>=STABLE_MS)stable=true;
    }
    return stable?newest:null;
  }
  // Do not let a coarse network callback erase each new GPS fix. Ignored
  // callbacks never extend the last arrow's lifetime or advance the route.
  boolean ignoreWeaker(Sample s,long now){
    if(reliable==null||now-reliable.stamp>=GRACE_MS)return false;
    if(s.stamp<=reliable.stamp)return true;
    if(s.provider.equals(reliable.provider))return false;
    return s.coarse()||s.stamp-reliable.stamp<900&&s.radius>=reliable.radius;
  }
  void trusted(Sample s){reliable=s;displayed=s;}
  void lost(){reliable=null;}
  int accuracy(long now){return displayed!=null&&displayed.valid(now)?displayed.meters():0;}
  String hint(long now,boolean planning){
    int r=accuracy(now);
    if(r==0)return samples==0?"正在等候手機定位":"正在等候新的位置";
    if(r<=GUIDE_METERS)return "定位誤差約 "+r+" 公尺";
    if(r<=PREVIEW_METERS&&planning)return "誤差約 "+r+" 公尺，正在核對起點";
    return "誤差約 "+r+" 公尺，請到開闊處";
  }
  static NavStep turnStatus(String phase,int waitSeconds,int accuracy,boolean approximate,String hint){
    if("LOCATING".equals(phase)){
      int s=Math.max(0,waitSeconds);
      if(accuracy>0){
        String big=accuracy>999?"誤差過大":"約 "+accuracy+" 公尺";
        String detail=accuracy>PREVIEW_METERS?"請到開闊處等候訊號":"正在核對起點";
        return NavStep.status("定位誤差 · "+s+" 秒",big,detail);
      }
      String detail=hint!=null&&hint.contains("新的位置")?"正在等候新的位置":"正在等候手機定位";
      return NavStep.status("手機定位 · "+s+" 秒","正在定位",detail);
    }
    if("PLANNING".equals(phase)){
      String top=accuracy>0?"起點誤差約 "+accuracy+" m":"隨行導航";
      return NavStep.status(top,"規劃路線","正在查詢步行路線");
    }
    if("READY".equals(phase)){
      String top=approximate&&accuracy>0?"誤差約 "+accuracy+" 公尺":"路線已備妥";
      return NavStep.status(top,approximate?"概略路線":"等待確認","請確認後開始步行");
    }
    if("GUIDING".equals(phase)){
      if(hint!=null&&hint.contains("速度過快"))
        return NavStep.status("暫停顯示方向","速度過快","請勿在駕駛時使用");
      if(hint!=null&&hint.contains("偏離路線"))
        return NavStep.status("暫停顯示方向","偏離路線","請先確認現場路況");
      String top=accuracy>GUIDE_METERS?"誤差約 "+accuracy+" 公尺":"定位暫停";
      String detail=accuracy>GUIDE_METERS?"定位改善後自動恢復":"請先確認現場路況";
      return NavStep.status(top,"核對位置",detail);
    }
    return null;
  }
}
