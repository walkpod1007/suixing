package com.dog3c.field;
import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Native drawing at the same 540 x 220 logical size as the glasses. */
final class LensCanvas extends View {
  LensShot frame;
  private boolean home;
  private boolean chroma;
  private boolean alpha;
  void transparent(boolean enabled){if(alpha!=enabled){alpha=enabled;invalidate();}}
  void greenScreen(boolean enabled){if(chroma!=enabled){chroma=enabled;invalidate();}}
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
    if(!home&&alpha){
      AlphaPreview.checker(c,paint,getWidth(),getHeight());
      drawLayer(c,paint,frame,getWidth(),getHeight(),false);return;
    }
    if(!home){drawShot(c,paint,frame,getWidth(),getHeight(),chroma);return;}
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
    write(c,p,s,x,center,size,shade,width,false);
  }
  private static void write(Canvas c,Paint p,String s,float x,float center,int size,int shade,float width,boolean key){
    if(s.isEmpty())return;
    p.setStyle(Paint.Style.FILL);p.setTextSize(size);p.setTypeface(key?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);p.setTextScaleX(1);
    float span=p.measureText(s);
    if(span>width)p.setTextScaleX(width/span);
    float baseline=center-(p.ascent()+p.descent())/2;
    if(key){
      p.setColor(Color.BLACK);p.setStyle(Paint.Style.STROKE);p.setStrokeJoin(Paint.Join.ROUND);
      p.setStrokeWidth(size>=16?2.1f:1.7f);c.drawText(s,x,baseline,p);p.setStyle(Paint.Style.FILL);
    }
    // Vary opacity, not RGB. Black and transparent targets now have the
    // same apparent brightness without baking a dark matte into soft edges.
    p.setColor(key?Color.WHITE:Color.argb(shade,0,255,0));c.drawText(s,x,baseline,p);
  }
  /** Keep the broad arrow shapes independent of Android's emoji and font fallbacks. */
  private static void arrow(Canvas c,Paint p,int dir,boolean key){
    Path path=new Path();int saved=c.save();
    if(dir==2||dir==4||dir==9)c.scale(-1,1,87,90);
    switch(dir){
      case 1:path.moveTo(87,148);path.lineTo(87,56);path.moveTo(50,81);path.lineTo(87,43);path.lineTo(124,81);break;
      case 2:case 3:
        path.moveTo(57,148);path.lineTo(57,73);path.lineTo(122,73);
        path.moveTo(99,38);path.lineTo(134,73);path.lineTo(99,108);break;
      case 4:case 5:case 9:case 10:
        path.moveTo(48,144);path.lineTo(119,58);path.moveTo(77,48);path.lineTo(127,48);path.lineTo(127,99);break;
      case 6:path.moveTo(125,148);path.lineTo(125,77);path.cubicTo(125,25,50,25,50,77);
        path.lineTo(50,124);path.moveTo(23,108);path.lineTo(50,135);path.lineTo(77,108);break;
      case 7:case 8:path.addCircle(87,91,43,Path.Direction.CW);
        if(dir==8)path.addCircle(87,91,8,Path.Direction.CW);
        else{path.moveTo(87,134);path.lineTo(87,158);}break;
      default:c.restoreToCount(saved);return;
    }
    p.setStyle(Paint.Style.STROKE);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.SQUARE);
    if(key){p.setStrokeWidth(22);p.setColor(Color.BLACK);c.drawPath(path,p);}
    p.setStrokeWidth(17);p.setColor(key?Color.WHITE:Color.GREEN);c.drawPath(path,p);
    p.setStyle(Paint.Style.FILL);c.restoreToCount(saved);
  }
  static void drawShot(Canvas c,Paint p,LensShot s,int width,int height){
    drawShot(c,p,s,width,height,false);
  }
  static void drawShot(Canvas c,Paint p,LensShot s,int width,int height,boolean key){
    c.drawColor(key?Color.GREEN:Color.BLACK);
    drawLayer(c,p,s,width,height,key);
  }
  static void drawLayer(Canvas c,Paint p,LensShot s,int width,int height,boolean key){
    int mark=c.save();
    p.setTextAlign(Paint.Align.LEFT);
    float scale=Math.min(width/540f,height/220f);
    c.translate((width-540f*scale)/2,(height-220f*scale)/2);c.scale(scale,scale);
    if(s==null){
      write(c,p,"隨行",19,72,20,255,490,key);
      write(c,p,"等待鏡片訊息",19,113,18,179,491,key);c.restoreToCount(mark);return;
    }
    boolean live=s.kind=='n'||s.kind=='c'||s.kind=='b';
    if(s.kind=='n'&&s.page>0){
      arrow(c,p,s.page,key);
    }
    int left=s.kind=='n'&&s.page>0?184:14;
    for(int i=0;i<5;i++){
      int shade=live?(i==0?185:i==4?165:255):255;
      write(c,p,s.lines[i],left,19.5f+i*33,18,shade,526-left,key);
    }
    if(!live){
      boolean question=s.page<s.aux;
      int pos=question?s.page:s.page-s.aux+1;
      int count=Math.max(1,question?s.aux-1:s.total-s.aux+1);
      write(c,p,s.pageHint(),14,182,14,187,185,key);
      String counter=pos+"/"+count;
      int leftEnd=451-counter.length()*8;
      p.setStyle(Paint.Style.FILL);p.setColor(key?Color.BLACK:Color.argb(67,0,255,0));
      c.drawRect(leftEnd,180,leftEnd+60,184,p);
      p.setColor(key?Color.WHITE:Color.argb(149,0,255,0));c.drawRect(leftEnd,181,leftEnd+Math.max(2f,60f*Math.min(1f,(float)pos/count)),183,p);
      for(int i=0;i<counter.length();i++)write(c,p,counter.substring(i,i+1),527-8*(counter.length()-i),182,13,170,8,key);
    }
    c.restoreToCount(mark);
  }
}
