package com.dog3c.field;

import java.util.*;
import org.json.*;

/** One in-memory walking route. Coordinates and full instructions stay on this phone. */
final class WalkRoute {
  static final double R=6371008.8;
  static final class Point {
    final double lat,lng;
    Point(double y,double x){
      if(!Double.isFinite(y)||!Double.isFinite(x)||Math.abs(y)>90||Math.abs(x)>180)throw new IllegalArgumentException("coordinate");
      lat=y;lng=x;
    }
    double east(Point p){
      double diff=p.lng-lng;
      if(diff>180)diff-=360;if(diff< -180)diff+=360;
      return R*Math.toRadians(diff)*Math.cos(Math.toRadians((lat+p.lat)*.5));
    }
    double north(Point p){return R*Math.toRadians(p.lat-lat);}
    double meters(Point p){return Math.hypot(east(p),north(p));}
    JSONObject waypoint()throws JSONException{
      return new JSONObject().put("location",new JSONObject().put("latLng",
        new JSONObject().put("latitude",lat).put("longitude",lng)));
    }
  }
  static JSONObject query(Point origin,String destination)throws JSONException{
    String name=Command.clean(destination);
    if(name.length()<1||name.length()>180)throw new IllegalArgumentException("destination");
    JSONObject q=new JSONObject().put("origin",origin.waypoint()).put("destination",new JSONObject().put("address",name))
      .put("travelMode","WALK").put("languageCode","zh-TW").put("units","METRIC")
      .put("computeAlternativeRoutes",false).put("polylineEncoding","ENCODED_POLYLINE");
    if(origin.lat>=21.5&&origin.lat<=26.6&&origin.lng>=118&&origin.lng<=122.3)q.put("regionCode","TW");
    return q;
  }
  private static int delta(String code,int[] index){
    int n=0;
    for(int shift=0;shift<30;shift+=5){
      if(index[0]>=code.length())throw new IllegalArgumentException("truncated");
      int v=code.charAt(index[0]++)-63;
      if(v<0||v>63)throw new IllegalArgumentException("polyline");
      n|=(v&31)<<shift;
      if(v<32)return (n>>>1)^-(n&1);
    }
    throw new IllegalArgumentException("overflow");
  }
  static List<Point> decode(String code){
    if(code.length()>125000)throw new IllegalArgumentException("polyline length");
    List<Point> pts=new ArrayList<>();int[] i={0};int y=0,x=0;
    while(i[0]<code.length()){
      y=Math.addExact(y,delta(code,i));x=Math.addExact(x,delta(code,i));
      if(pts.size()>=24000)throw new IllegalArgumentException("geometry");
      pts.add(new Point(y/100000d,x/100000d));
    }
    return pts;
  }
  static final class Step {
    final String type,words;
    final Point[] shape;
    final double meters,shapeLength;
    double start,end;
    Step(String kind,String sentence,double distance,List<Point> line){
      type=kind;words=NavStep.instruction(sentence);shape=line.toArray(new Point[0]);
      double m=0;
      for(int i=1;i<shape.length;i++)m+=shape[i-1].meters(shape[i]);
      if(m<.1||!Double.isFinite(distance)||distance<0)throw new IllegalArgumentException("empty step");
      shapeLength=m;meters=distance>0?distance:m;
    }
  }
  static final class Segment {
    final Point a,b;
    final double pos,span,x,y,squared;
    Segment(Point start,Point end,double at,double length){
      a=start;b=end;pos=at;span=length;
      x=a.east(b);y=a.north(b);squared=x*x+y*y;
    }
  }
  final List<Step> steps;
  final List<Segment> segments=new ArrayList<>();
  final double total;
  final int seconds;
  final String warnings;
  final Point first,last;
  WalkRoute(List<Step> input,int duration,String alert){
    if(input.isEmpty()||input.size()>1600)throw new IllegalArgumentException("step count");
    steps=Collections.unmodifiableList(new ArrayList<>(input));seconds=duration;warnings=alert;
    first=steps.get(0).shape[0];Point prev=first;double pos=0;
    for(Step step:steps){
      if(prev.meters(step.shape[0])>60)throw new IllegalArgumentException("discontinuous route");
      step.start=pos;
      for(int i=1;i<step.shape.length;i++){
        Point a=step.shape[i-1],b=step.shape[i];double span=a.meters(b)*step.meters/step.shapeLength;
        if(span<=.001)continue;
        if(segments.size()>=32000)throw new IllegalArgumentException("too many segments");
        segments.add(new Segment(a,b,pos,span));pos+=span;
      }
      prev=step.shape[step.shape.length-1];step.end=pos;
    }
    if(pos<1||pos>200000||segments.isEmpty())throw new IllegalArgumentException("length");
    total=pos;last=prev;
  }
  static WalkRoute parse(JSONObject response)throws JSONException{
    JSONArray routes=response.optJSONArray("routes");
    if(routes==null||routes.length()<1)throw new IllegalArgumentException("no route");
    JSONObject route=routes.getJSONObject(0);
    JSONArray legs=route.getJSONArray("legs");
    if(legs.length()!=1)throw new IllegalArgumentException("unexpected legs");
    JSONArray items=legs.getJSONObject(0).getJSONArray("steps");
    if(items.length()>1600)throw new IllegalArgumentException("too many steps");
    List<Step> steps=new ArrayList<>();
    for(int i=0;i<items.length();i++){
      JSONObject s=items.getJSONObject(i);
      JSONObject nav=s.optJSONObject("navigationInstruction");
      String kind=nav==null?"MANEUVER_UNSPECIFIED":nav.optString("maneuver","MANEUVER_UNSPECIFIED");
      String sentence=nav==null?"":nav.optString("instructions","");
      double distance=s.optDouble("distanceMeters",0);
      JSONObject line=s.optJSONObject("polyline");
      List<Point> pts=decode(line==null?"":line.optString("encodedPolyline",""));
      if(pts.size()<2||pts.size()==2&&pts.get(0).meters(pts.get(1))<.1){
        if(distance>2)throw new IllegalArgumentException("incomplete geometry");
        continue;
      }
      steps.add(new Step(kind,sentence,distance,pts));
    }
    String duration=route.optString("duration","0s");
    int seconds=duration.matches("[0-9]{1,8}(\\.[0-9]+)?s")?(int)Double.parseDouble(duration.substring(0,duration.length()-1)):0;
    StringBuilder warning=new StringBuilder();
    JSONArray list=route.optJSONArray("warnings");
    if(list!=null)for(int i=0;i<Math.min(4,list.length());i++)warning.append(NavStep.instruction(list.optString(i,""))).append("\n");
    return new WalkRoute(steps,seconds,warning.toString().trim());
  }
  String summary(){return NavStep.meters(total)+(seconds>0?"  ·  約 "+Math.max(1,(seconds+30)/60)+" 分鐘":"");}
  int turns(){int n=0;for(Step s:steps)if(NavStep.move(s.type)!=NavStep.Move.NONE)n++;return n;}
  static final class Match {
    final double at,error;
    Match(double p,double d){at=p;error=d;}
  }
  Match locate(Point point,double low,double high,double prior){
    double best=Double.MAX_VALUE,at=-1,err=Double.MAX_VALUE;
    for(Segment s:segments){
      if(s.pos>high)break;
      if(s.pos+s.span<low)continue;
      double x=s.a.east(point),y=s.a.north(point);
      double fraction=Math.max(0,Math.min(1,(x*s.x+y*s.y)/s.squared));
      double along=s.pos+s.span*fraction;
      if(along<low||along>high)continue;
      double error=Math.hypot(x-s.x*fraction,y-s.y*fraction);
      double score=error+Math.abs(along-prior)*.035;
      if(score<best){best=score;at=along;err=error;}
    }
    return new Match(at,err);
  }
  static final class Tracker {
    final WalkRoute route;
    int current,misses,arrivals;
    long lastFix=-1,goodAt=-1,nearSince=-1;
    double progress;
    boolean arrived,offRoute,poor;
    String status="請先確認起步方向";
    NavStep view;
    Tracker(WalkRoute plan){route=plan;}
    void uncertain(String reason){poor=true;status=reason;arrivals=0;nearSince=-1;view=null;}
    void fix(Point point,double accuracy,long elapsed){
      if(arrived||elapsed<=lastFix)return;
      lastFix=elapsed;
      if(!Double.isFinite(accuracy)||accuracy<=0||accuracy>WalkFix.GUIDE_METERS){
        misses=0;uncertain("定位精度不足，請到空曠處");return;
      }
      double search=goodAt<0?85:Math.min(200,Math.max(32,4*(elapsed-goodAt)/1000d+14));
      Match m=route.locate(point,Math.max(0,progress-35),progress+search,progress);
      if(m.at<0||m.error>Math.max(22,accuracy*1.6)||m.at<progress-23){
        misses++;if(misses>=3)offRoute=true;
        uncertain(offRoute?"可能已偏離路線，請確認後重算":"正在核對位置，請看手機");return;
      }
      if(goodAt>=0&&m.at>progress+Math.min(100,4*(elapsed-goodAt)/1000d+Math.max(12,accuracy))){
        uncertain("等待穩定定位");return;
      }
      poor=false;offRoute=false;misses=0;goodAt=elapsed;
      // A few metres of GPS drift at an intersection must not skip a maneuver.
      progress=Math.max(progress,m.at);
      while(current+1<route.steps.size()){
        Step next=route.steps.get(current+1);
        double confirmation=Math.min(next.meters*.42,Math.max(4,Math.min(10,accuracy*.65)));
        if(progress<next.start+confirmation)break;
        current++;
      }
      double left=route.total-progress;
      boolean near=left<=13&&accuracy<=16&&point.meters(route.last)<=Math.max(10,accuracy);
      // GPS and fused can deliver the same arrival less than a second apart.
      if(!near){arrivals=0;nearSince=-1;}
      else if(nearSince<0||elapsed-nearSince>=WalkFix.FRESH_MS){arrivals=1;nearSince=elapsed;}
      else if(elapsed-nearSince>=1000)arrivals++;
      if(arrivals>=2){
        arrived=true;status="已抵達附近，請確認所在位置";view=NavStep.forManeuver("DESTINATION","",0);return;
      }
      if(near){
        view=null;status="接近終點，正在確認位置";return;
      }
      int i=current+1;
      while(i<route.steps.size()&&route.steps.get(i).type.equals("NAME_CHANGE"))i++;
      if(i>=route.steps.size()){
        status="沿目前路段前往終點";view=NavStep.forManeuver("DESTINATION","",Math.max(1,left));return;
      }
      Step next=route.steps.get(i);
      status=next.words.isEmpty()?"請查看手機地圖":next.words;
      view=NavStep.forManeuver(next.type,next.words,Math.max(0,next.start-progress));
    }
    boolean expired(long now){return goodAt<0||now-goodAt>=WalkFix.FRESH_MS;}
    int percent(){return arrived?100:(int)Math.min(99,100*progress/route.total);}
  }
}
