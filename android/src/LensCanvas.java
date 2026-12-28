package com.dog3c.field;
import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Native drawing at the same 540 x 220 logical size as the glasses. */
final class LensCanvas extends View {
  LensShot frame;
  private boolean home;
  private android.graphics.drawable.Drawable glasses;
  void standby(){
    if(glasses==null)glasses=getContext().getDrawable(R.drawable.glasses).mutate();
    home=true;frame=null;invalidate();
  }
  final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
  LensCanvas(Context c){super(c);setContentDescription("隨行送往鏡片的內容重播");setBackgroundColor(Color.BLACK);}
  void set(LensShot v){if(home||frame!=v){home=false;frame=v;invalidate();}}
  @Override protected void onMeasure(int width,int height){
    int w=MeasureSpec.getSize(width);setMeasuredDimension(w,Math.round(w*220f/540f));
  }
  @Override protected void onDraw(Canvas c){
    if(!home){drawShot(c,paint,frame,getWidth(),getHeight());return;}
    c.drawColor(Color.BLACK);
    int save=c.save();float scale=getWidth()/540f;c.scale(scale,scale);
    glasses.setBounds(238,21,302,85);glasses.setTint(Color.GREEN);glasses.draw(c);
    paint.setTextAlign(Paint.Align.CENTER);
    write(c,paint,"隨行  ·  Gemini",270,101,18,255,515);
    write(c,paint,"雙擊表冠開始，答完接著說",270,145,18,183,515);
    paint.setTextAlign(Paint.Align.LEFT);
    write(c,paint,android.text.format.DateFormat.format("HH:mm",System.currentTimeMillis()).toString(),14,50,18,165,120);
    c.restoreToCount(save);
  }
  private static void write(Canvas c,Paint p,String s,float x,float center,int size,int shade,float width){
    p.setStyle(Paint.Style.FILL);p.setTextSize(size);p.setTypeface(Typeface.DEFAULT);p.setTextScaleX(1);
    p.setColor(Color.rgb(0,shade,0));float span=p.measureText(s);
    if(span>width)p.setTextScaleX(width/span);
    c.drawText(s,x,center-(p.ascent()+p.descent())/2,p);
  }
  static void drawShot(Canvas c,Paint p,LensShot s,int width,int height){
    c.drawColor(Color.BLACK);int mark=c.save();
    float scale=Math.min(width/540f,height/220f);
    c.translate((width-540f*scale)/2,(height-220f*scale)/2);c.scale(scale,scale);
    if(s==null){
      write(c,p,"隨行",19,72,20,255,490);
      write(c,p,"等待鏡片訊息",19,113,18,179,491);c.restoreToCount(mark);return;
    }
    boolean live=s.kind=='n'||s.kind=='c'||s.kind=='b';
    if(s.kind=='n'&&s.page>0){
      NavStep.Move[] arrows=NavStep.Move.values();
      write(c,p,arrows[Math.min(s.page,arrows.length-1)].symbol,19,92,94,248,105);
    }
    int left=s.kind=='n'&&s.page>0?142:14;
    for(int i=0;i<5;i++){
      int shade=live?(i==0?185:i==4?165:255):255;
      write(c,p,s.lines[i],left,19.5f+i*33,18,shade,526-left);
    }
    if(!live){
      boolean question=s.page<s.aux;
      int pos=question?s.page:s.page-s.aux+1;
      int count=Math.max(1,question?s.aux-1:s.total-s.aux+1);
      write(c,p,s.pageHint(),14,182,14,187,160);
      String counter=pos+"/"+count;
      int leftEnd=451-counter.length()*8;
      p.setColor(Color.rgb(0,67,0));c.drawRect(leftEnd,181,leftEnd+60,183,p);
      p.setColor(Color.rgb(0,177,0));c.drawRect(leftEnd,181,leftEnd+Math.max(2f,60f*Math.min(1f,(float)pos/count)),183,p);
      for(int i=0;i<counter.length();i++)write(c,p,counter.substring(i,i+1),527-8*(counter.length()-i),182,13,170,8);
    }
    c.restoreToCount(mark);
  }
}
