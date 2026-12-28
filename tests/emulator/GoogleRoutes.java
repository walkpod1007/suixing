package com.dog3c.field;

import android.content.Context;
import java.util.Arrays;

/** Only installed on a disposable ranchu AVD. Contains no transport code. */
final class GoogleRoutes {
  static final class Problem extends Exception{
    final String code;
    Problem(String code){super(code);this.code=code;}
  }
  void cancel(){}
  WalkRoute plan(Context context,WalkRoute.Point start,String destination)throws Problem{
    if(!"ranchu".equals(android.os.Build.HARDWARE)||!"示範公園".equals(destination))throw new Problem("fixture_destination");
    WalkRoute.Point a=new WalkRoute.Point(1,1),b=new WalkRoute.Point(1.00108,1);
    WalkRoute.Point c=new WalkRoute.Point(1.00108,1.0009),d=new WalkRoute.Point(1.00153,1.0009);
    if(start.meters(a)>10)throw new Problem("fixture_start");
    return new WalkRoute(Arrays.asList(
       new WalkRoute.Step("DEPART","沿著示範步道向北出發",120,Arrays.asList(a,b)),
       new WalkRoute.Step("TURN_RIGHT","向右轉進入示範路",100,Arrays.asList(b,c)),
       new WalkRoute.Step("TURN_LEFT","向左轉進入河岸街",50,Arrays.asList(c,d))
    ),195,"請留意行人穿越道。");
  }
}
