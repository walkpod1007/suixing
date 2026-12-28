package com.dog3c.field;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.*;
import android.view.View;

/** The mobile preview uses the same arrow assets and 540 × 220 geometry as the lens. */
final class MapPreview extends View {
  private final TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
  private final Drawable[] icons=new Drawable[9];
  private NavStep step;
  private boolean demo;
  private String phase="",hint="",label="隨行導航";
  MapPreview(Context c){
    super(c);
    int[] ids={R.drawable.hud_pause,R.drawable.hud_straight,R.drawable.hud_left,R.drawable.hud_right,
      R.drawable.hud_stayleft,R.drawable.hud_stayright,R.drawable.hud_uturn,R.drawable.hud_circle,R.drawable.hud_pin};
    for(int i=0;i<ids.length;i++){
      icons[i]=c.getDrawable(ids[i]).mutate();
      icons[i].setColorFilter(0xff74ff98,PorterDuff.Mode.MULTIPLY);
      icons[i].setBounds(25,34,153,162);
    }
  }
  void update(NavStep s,boolean example){
    update(s,example,false);
  }
  void update(NavStep s,boolean example,boolean retry){
    step=s;demo=example;phase="";hint="";label="隨行導航";
    WalkService walk=WalkService.active;
    if(s==null&&walk!=null){
      hint=walk.positionHint;
      switch(walk.state){
        case LOCATING:
          label="手機定位  ·  "+walk.waitSeconds+" 秒";
          phase="正在定位";
          int radius=WalkService.errorMeters;
          if(radius>0){
            phase="約 "+radius+" 公尺";
            label="定位誤差  ·  "+walk.waitSeconds+" 秒";
            hint=radius>WalkFix.PREVIEW_METERS?"請到開闊處等候訊號":"正在核對起點";
          }
          break;
        case PLANNING:phase="規劃路線";break;
        case READY:phase=walk.approximate()?"概略路線":"等待確認";break;
        case GUIDING:phase="核對位置";break;
        default:break;
      }
    }else if(s==null&&retry){
      label="手機定位已停止";phase="未取得起點";hint="移至開闊處再試";
    }
    invalidate();
    setContentDescription(s==null?phase.isEmpty()?"等待步行導航轉向指示":phase+"　"+hint:(example?"測試 ":"")+s.title()+" "+s.road);
  }
  @Override protected void onMeasure(int w,int h){
    int width=MeasureSpec.getSize(w);setMeasuredDimension(width,Math.round(width*220f/540));
  }
  private void line(Canvas c,String s,int y,int height,int color,boolean strong){
    paint.setTypeface(strong?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);
    paint.setTextSize(height);paint.setColor(color);
    CharSequence shown=TextUtils.ellipsize(s,paint,322,TextUtils.TruncateAt.END);
    c.drawText(shown.toString(),194,y-(paint.ascent()+paint.descent())/2,paint);
  }
  @Override protected void onDraw(Canvas c){
    c.save();c.scale(getWidth()/540f,getHeight()/220f);
    paint.setColor(0xff020806);c.drawRoundRect(0,0,540,220,16,16,paint);
    paint.setColor(0xff264d35);c.drawRect(170,24,172,172,paint);
    int i=step==null?0:step.move.id;
    if(i==9)i=4;else if(i==10)i=5;
    icons[i].draw(c);
    String eyebrow=step==null?label:(demo?"示範  ·  ":"")+step.action;
    String large=step==null?phase.isEmpty()?"等待導航":phase:step.distance.isEmpty()?step.action:step.distance;
    String road=step==null?hint.isEmpty()?"請在隨行確認步行路線":hint:step.road.isEmpty()?"請以手機地圖為準":step.road;
    line(c,eyebrow,36,25,0xff84c99a,true);
    paint.setTypeface(Typeface.DEFAULT_BOLD);paint.setTextSize(58);
    line(c,large,97,Math.min(58,(int)(58*318/Math.max(1f,paint.measureText(large)))),0xff87ffa5,true);
    line(c,road,160,step==null&&!hint.isEmpty()?Math.min(26,313/Math.max(1,hint.length())):26,0xffc4efd2,false);
    c.restore();
  }
}
