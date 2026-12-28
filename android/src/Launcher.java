package com.dog3c.field;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.util.function.IntConsumer;

/** fp_display Android back end. fe_apps_build() defines every menu element. */
final class Launcher extends FrameLayout {
  static {System.loadLibrary("field");}
  private static native int frame(int from,int to,int elapsed,int[] data);
  private static native int select(int active,int x,int y);
  private static native byte[] icon(int slot);
  private static native String title(int slot);
  // Slots preserve the four phone modes without exposing setup as a daily action.
  private final int[] modes;
  private static final int COUNT=4;
  final int[] data=new int[9+COUNT*13];
  final Bitmap[] images=new Bitmap[COUNT];
  final String[] names=new String[COUNT];
  final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
  int prev,current;
  long started;
  final IntConsumer open;
  Launcher(Context ctx,IntConsumer open){
    super(ctx);this.open=open;
    setWillNotDraw(false);setBackgroundColor(Color.BLACK);
    modes=HomePanel.order(Assistant.prefs(ctx).getString(HomePanel.ORDER,"3201"));
    frame(0,0,0,data);
    for(int i=0;i<COUNT;i++){
      final int index=i,base=9+i*13;
      int src=HomePanel.source(modes[i]);
      names[i]=modes[i]==3&&!Assistant.nativeMode(ctx)?"問答":title(src);
      byte[] alpha=icon(src);
      int[] pixels=new int[alpha.length];
      for(int j=0;j<alpha.length;j++)pixels[j]=((alpha[j]&255)<<24)|0x55ff85;
      images[i]=Bitmap.createBitmap(pixels,data[base+2],data[base+3],Bitmap.Config.ARGB_8888);
      // Transparent hit areas give the original launcher TalkBack and keyboard support.
      TextView region=new TextView(ctx);
      region.setContentDescription(names[i]);region.setSelected(i==0);region.setFocusable(true);
      region.setOnClickListener(v->{
        int x=data[base]+data[base+2]/2,y=data[base+1]+data[base+3]/2;
        int event=select(current,x,y);
        if(event==index){selectSlot(event);open.accept(modes[event]);}
      });
      region.setOnFocusChangeListener((v,has)->{if(has)selectSlot(index);});
      addView(region);
    }
  }
  void focus(int n){
    for(int i=0;i<COUNT;i++)if(modes[i]==3){
      names[i]=Assistant.nativeMode(getContext())?"Gemini":"問答";
      getChildAt(i).setContentDescription(names[i]);
    }
    for(int i=0;i<COUNT;i++)if(modes[i]==n){selectSlot(i);return;}
  }
  private void selectSlot(int n){
    if(n==current){invalidate();return;}
    prev=current;current=n;started=SystemClock.uptimeMillis();
    for(int i=0;i<COUNT;i++)getChildAt(i).setSelected(i==n);
    invalidate();
  }
  @Override protected void onMeasure(int w,int h){
    int width=MeasureSpec.getSize(w),height=Math.round(width*118f/540);
    setMeasuredDimension(width,height);
    for(int i=0;i<COUNT;i++)getChildAt(i).measure(MeasureSpec.makeMeasureSpec(width/COUNT,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(height,MeasureSpec.EXACTLY));
  }
  @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
    int w=getWidth(),h=getHeight();
    for(int i=0;i<COUNT;i++){
      getChildAt(i).layout(w*i/COUNT,0,w*(i+1)/COUNT,h);
    }
  }
  int green(int level){return Color.rgb(level*85/255,level,level*133/255);}
  @Override protected void onDraw(Canvas c){
    int elapsed=(int)Math.min(2000,SystemClock.uptimeMillis()-started);
    int duration=frame(prev,current,elapsed,data);
    c.save();c.scale(getWidth()/540f,getHeight()/118f);
    RectF box=new RectF(data[0],data[1],data[0]+data[2],data[1]+data[3]);
    brush.setStyle(Paint.Style.FILL);brush.setColor(green(data[5]));brush.setAlpha(data[6]);
    c.drawRoundRect(box,data[4],data[4],brush);
    brush.setStyle(Paint.Style.STROKE);brush.setStrokeWidth(data[7]);brush.setColor(green(data[8]));
    c.drawRoundRect(box,data[4],data[4],brush);brush.setStyle(Paint.Style.FILL);
    for(int i=0;i<COUNT;i++){
      int k=9+i*13,x=data[k],y=data[k+1],w=data[k+2],h=data[k+3];
      c.save();float s=data[k+5]/256f;c.scale(s,s,x+w/2f,y+h/2f);
      brush.setAlpha(data[k+4]);c.drawBitmap(images[i],null,new Rect(x,y,x+w,y+h),brush);
      c.restore();
      brush.setColor(green(data[k+10]));brush.setTypeface(Typeface.DEFAULT_BOLD);
      brush.setTextAlign(Paint.Align.CENTER);brush.setTextSize(data[k+11]+2);
      c.drawText(names[i],data[k+6]+data[k+8]/2f,data[k+7]+data[k+9]/2f-(brush.ascent()+brush.descent())/2,brush);
    }
    c.restore();if(elapsed<duration)postInvalidateOnAnimation();
  }
}
