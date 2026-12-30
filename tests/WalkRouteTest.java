package com.dog3c.field;

import java.util.*;
import org.json.*;
import static com.dog3c.field.PhoneTest.check;
import static com.dog3c.field.WalkRoute.*;

/** No maps, keys, device location or network. Synthetic metre grid near 0,0. */
final class WalkRouteTest {
  static Point p(double x,double y){return new Point(Math.toDegrees(y/R),Math.toDegrees(x/R));}
  static Step step(String type,String words,Point a,Point b){
    return new Step(type,words,a.meters(b),Arrays.asList(a,b));
  }
  static void reject(Runnable fn,String reason){
    boolean rejected=false;
    try{fn.run();}catch(IllegalArgumentException expected){rejected=true;}
    check(rejected,reason);
  }
  static String encode(int v){
    int m=v<0?~(v<<1):v<<1;
    StringBuilder out=new StringBuilder();
    while(m>=0x20){out.append((char)((0x20|(m&31))+63));m>>>=5;}
    return out.append((char)(m+63)).toString();
  }
  static String line(Point... points){
    int y=0,x=0;
    StringBuilder out=new StringBuilder();
    for(Point p:points){
      int lat=(int)Math.round(p.lat*1e5),lng=(int)Math.round(p.lng*1e5);
      out.append(encode(lat-y)).append(encode(lng-x));y=lat;x=lng;
    }
    return out.toString();
  }
  static JSONObject leg(String type,String words,int distance,Point... pts)throws JSONException{
    return new JSONObject().put("distanceMeters",distance)
      .put("navigationInstruction",new JSONObject().put("maneuver",type).put("instructions",words))
      .put("polyline",new JSONObject().put("encodedPolyline",line(pts)));
  }
  static WalkRoute grid()throws Exception{
    JSONArray steps=new JSONArray()
      .put(leg("DEPART","往北出發",120,p(0,0),p(0,40),p(0,80),p(0,120)))
      .put(leg("TURN_RIGHT","向右转进入示范路",100,p(0,120),p(60,120),p(100,120)))
      .put(leg("TURN_LEFT","左轉進入河岸街",50,p(100,120),p(100,170)))
      .put(leg("DESTINATION","",0,p(100,170),p(100,170)));
    JSONObject route=new JSONObject().put("duration","198.5s").put("warnings",new JSONArray().put("注意行人"))
      .put("legs",new JSONArray().put(new JSONObject().put("steps",steps)));
    return parse(new JSONObject().put("routes",new JSONArray().put(route)));
  }
  private static WalkFix.Sample sample(int x,double radius,long stamp,String provider){
    return new WalkFix.Sample(p(x,0),radius,stamp,provider);
  }
  private static void fixes()throws Exception{
    WalkFix s=new WalkFix(1000);
    check(s.hint(1000,true).contains("等候手機"),"distinguish no fix");
    for(double error:new double[]{0,-2,Double.NaN,Double.POSITIVE_INFINITY})
      check(s.plan(sample(0,error,1000,"gps"),1001)==null,"invalid radius");
    check(s.plan(sample(0,5,1001,"gps"),1000)==null&&s.plan(sample(0,3,1000,"gps"),9001)==null,"future and expired fix");
    check(s.hint(9001,true).contains("新的位置"),"explain expired fix");
    WalkFix.Sample precise=sample(0,25,9100,"gps");
    check(s.plan(precise,9100)==precise&&s.accuracy(9100)==25,"precise fix immediately usable");
    s.trusted(precise);
    check(s.ignoreWeaker(sample(30,75,9500,"network"),9500),"network cannot clear fresh gps");
    check(!s.ignoreWeaker(sample(30,75,9500,"gps"),9500),"same provider reports accuracy loss");
    check(!s.ignoreWeaker(sample(30,75,13100,"network"),13100),"ignored samples do not refresh gps");
    check(!s.ignoreWeaker(sample(0,4,9500,"fused"),9500),"better measurement not hidden");
    s.clear();
    check(s.accuracy(9800)==0&&!s.ignoreWeaker(sample(40,60,9900,"network"),9900),"clears measurements");
    WalkFix t=new WalkFix(0);
    check(t.plan(sample(0,31.2,5000,"network"),5000)==null&&t.hint(5000,true).contains("32 公尺"),"display rounded-up accuracy");
    check(t.plan(sample(0,31.2,5000,"fused"),9200)==null,"same measurement twice");
    WalkFix.Sample next=sample(4,33,7200,"fused");
    t=new WalkFix(0);
    t.plan(sample(0,31.2,5000,"network"),5000);
    check(t.plan(next,7200)==null&&t.approximate(8999)==null,"wait before approximate route");
    check(t.approximate(9000)==next&&t.approximate(12000)==null,"stable approximate preview expires");
    t=new WalkFix(0);
    t.plan(sample(0,37,5000,"network"),5000);
    t.plan(sample(150,28,7000,"network"),7000);
    check(t.plan(sample(0,34,9200,"fused"),9200)==null,"never preview unstable jumping fix");
    t=new WalkFix(0);
    t.plan(sample(0,63,5000,"network"),5000);
    check(t.plan(sample(1,61,9001,"network"),9001)==null&&t.approximate(9400)==null,"large errors do not plan");
    t.plan(sample(1,35,10000,"network"),10000);
    check(t.plan(sample(3,35,11400,"network"),11400)==null,"closely spaced samples do not suffice");
    check(t.plan(sample(1,35,12300,"network"),12300)!=null,"stable pair permits preview");
    JSONObject card=new JSONObject(LiveFrame.preview("示範公園",grid(),35));
    check(card.getJSONArray("rows").getString(1).contains("35 公尺")&&card.getInt("pg")==0,"coarse precision visible without arrow");
    check(new JSONObject(LiveFrame.preview("示範公園",grid(),5)).getJSONArray("rows").getString(1).equals("路線已備妥"),"precise preview");
    // Standalone turn micro-app receives accuracy/uncertainty explanations without fabricating an arrow (dir == "0").
    NavStep locWait=WalkFix.turnStatus("LOCATING",7,0,false,"正在等候手機定位");
    check(locWait!=null&&locWait.fields(false,5).getString("dir").equals("0")&&locWait.action.equals("正在定位")&&locWait.distance.contains("7 秒"),"locating status has zero direction");
    NavStep locCoarse=WalkFix.turnStatus("LOCATING",9,38,false,"誤差約 38 公尺");
    check(locCoarse.action.contains("38 公尺")&&locCoarse.distance.contains("9 秒")&&locCoarse.road.contains("核對起點"),"coarse locating reports meters and wait");
    NavStep readyApprox=WalkFix.turnStatus("READY",0,36,true,"概略起點");
    check(readyApprox.action.equals("概略路線")&&readyApprox.distance.contains("36 公尺"),"approximate ready status");
    NavStep guideWeak=WalkFix.turnStatus("GUIDING",0,42,false,"定位誤差約 42 公尺");
    check(guideWeak.fields(false,5).getString("dir").equals("0")&&guideWeak.distance.contains("42 公尺")&&guideWeak.action.equals("核對位置"),"guiding accuracy drop hides arrow and explains meters");
    NavStep guideFast=WalkFix.turnStatus("GUIDING",0,12,false,"移動速度過快");
    check(guideFast.action.equals("速度過快")&&guideFast.road.contains("駕駛"),"guiding speed guard status");
    NavStep guideOff=WalkFix.turnStatus("GUIDING",0,10,false,"位置偏離路線");
    check(guideOff.action.equals("偏離路線")&&guideOff.road.contains("路況"),"guiding off-route status");
    check(WalkFix.turnStatus("IDLE",0,0,false,"")==null,"idle returns null");
    Tracker fresh=new Tracker(grid());
    fresh.fix(p(0,0),25.1,100);
    check(fresh.view==null&&fresh.poor&&fresh.percent()==0,"preview accuracy never supports walking");
    fresh.fix(p(0,0),24,1300);
    check(fresh.view!=null&&!fresh.poor,"accurate fix automatically resumes");
  }
  static void run()throws Exception{
    fixes();
    reject(()->new Point(100,0),"invalid latitude");
    reject(()->new Point(30,Double.NaN),"NaN rejected");
    reject(()->new Point(30,-181),"longitude bounds");
    check(new Point(0,179.9999).meters(new Point(0,-179.9999))<23,"dateline wrap");
    reject(()->decode("!"),"bad encoding");
    reject(()->decode("~"),"truncated encoding");
    reject(()->decode("~~~~~~??"),"unbounded delta");
    reject(()->decode("?".repeat(125001)),"bounded response");
    Point[] matrix={p(1,1),p(-63,-17),p(800,1000),p(-5,101)};
    List<Point> back=decode(line(matrix));
    for(int i=0;i<matrix.length;i++)check(matrix[i].meters(back.get(i))<1,"encoded precision "+i);
    JSONObject q=query(new Point(25.03301,121.56448),"  範例步道　 ");
    check(q.getString("travelMode").equals("WALK")&&q.getString("languageCode").equals("zh-TW"),"Taiwan walking");
    check(q.getString("regionCode").equals("TW")&&q.getString("units").equals("METRIC"),"Taiwan region");
    check(!q.getBoolean("computeAlternativeRoutes")&&!q.has("departureTime")&&!q.has("key"),"no alternative or credential fields");
    check(q.getJSONObject("origin").getJSONObject("location").getJSONObject("latLng").length()==2,"only coordinates");
    check(!query(new Point(-28,115),"示範路").has("regionCode"),"avoid TW region outside Taiwan");
    check(!q.toString().contains("MiniMax")&&!q.toString().contains("spare"),"no speech credentials");
    boolean invalid=false;
    try{parse(new JSONObject());}catch(IllegalArgumentException e){invalid=true;}
    check(invalid,"no routes");
    reject(()->new WalkRoute(Collections.emptyList(),1,""),"reject empty path");
    reject(()->step("DEPART","",p(1,1),p(1,1)),"no zero-length geometry");
    reject(()->new WalkRoute(Arrays.asList(step("DEPART","",p(0,0),p(0,50)),step("TURN_LEFT","",p(0,150),p(0,180))),10,""),"reject disconnected geometry");
    WalkRoute r=grid();
    check(r.steps.size()==3&&r.segments.size()==6&&Math.abs(r.total-270)<.01,"three step geometry");
    check(r.seconds==198&&r.summary().contains("3 分鐘")&&r.warnings.equals("注意行人"),"duration and warning");
    check(r.turns()==2&&r.steps.get(1).words.contains("示範路"),"turn and localization");
    Tracker t=new Tracker(r);
    check(t.expired(0)&&t.view==null,"no stale direction before first fix");
    t.fix(p(0,0),6,1000);
    check(t.current==0&&t.view.move==NavStep.Move.RIGHT&&t.view.distance.equals("120 公尺"),"next turn not departure");
    check(t.view.road.equals("示範路"),"road extraction");
    JSONObject frame=t.view.fields(false,15);
    check(frame.length()==6&&!frame.has("origin")&&!frame.has("destination")&&!frame.has("lat")&&!frame.has("route"),"lens contains one maneuver");
    check(!t.expired(8999)&&t.expired(9000),"8s freshness relative to fix, including sensor delay");
    t.fix(p(0,30),6,21000);
    check(t.view.distance.equals("90 公尺")&&t.percent()==11,"GPS progress");
    t.fix(p(0,14),6,20000);
    check(t.view.distance.equals("90 公尺"),"ignore unordered fix");
    t.fix(p(0,85),6,60000);
    check(t.view.distance.equals("35 公尺"),"same next maneuver, less remaining");
    t.fix(p(0,119),5,85000);
    t.fix(p(2,120),5,87500);
    check(t.current==0&&t.view.action.equals("右轉")&&t.view.distance.isEmpty(),"no premature change at intersection");
    t.fix(p(7,120),5,91000);
    check(t.current==1&&t.view.action.equals("左轉")&&t.view.road.equals("河岸街"),"switch after passing turn");
    t.fix(p(65,120),5,131000);
    check(t.view.distance.equals("35 公尺"),"left turn distance");
    t.fix(p(100,126),5,165000);
    check(t.current==2&&t.view.action.equals("前往終點")&&!t.arrived,"final leg is not arrival");
    t.fix(p(100,165),5,197000);
    check(t.view==null&&!t.arrived&&t.percent()<100,"one near fix insufficient");
    t.fix(p(100,165),5,197050);
    check(t.view==null&&!t.arrived,"fused repeat does not count twice for arrival");
    t.fix(p(100,169),5,199000);
    check(t.arrived&&t.view.action.equals("已抵達")&&t.percent()==100,"arrival confirmed");
    t.fix(p(0,0),6,210000);check(t.arrived,"arrival is terminal");
    Tracker u=new Tracker(r);
    u.fix(p(0,0),7,100);u.fix(p(0,30),6,200);
    check(u.view==null&&u.poor&&u.progress<1,"impossible walking jump is suppressed");
    u.fix(p(0,10),35,12000);check(u.poor&&u.view==null,"imprecise location");
    u.fix(p(0,18),6,15000);check(!u.poor&&u.view!=null,"fresh after bad fix");
    for(int i=1;i<=3;i++){
      u.fix(p(47,20),4,15000+i*2000);check(u.view==null,"off path hides arrow");
      check(u.offRoute==(i==3),"confirm deviation "+i);
    }
    u.fix(p(0,24),5,25000);check(!u.offRoute&&!u.poor&&u.view!=null,"returns without new request");
    Tracker change=new Tracker(new WalkRoute(Arrays.asList(
      step("DEPART","",p(0,0),p(0,15)),step("NAME_CHANGE","",p(0,15),p(0,45)),
      step("TURN_LEFT","",p(0,45),p(-60,45))),80,""));
    change.fix(p(0,0),4,500);check(change.view.action.equals("左轉")&&change.view.distance.equals("45 公尺"),"skip street rename");
    Tracker unknown=new Tracker(new WalkRoute(Arrays.asList(
      step("DEPART","",p(0,0),p(0,15)),step("STAIRS","右轉路上行",p(0,15),p(0,25))),20,""));
    unknown.fix(p(0,0),4,500);check(unknown.view.move==NavStep.Move.NONE,"no fabricated direction");
  }
}
