package com.dog3c.field;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;

/** Small, shared Android shell for the interpreting and replay tools. */
abstract class FieldPage extends Activity {
  static final int BASE=0xff070d0a,WHITE=0xfff1f9f2,DIM=0xffa9bdb0,GREEN=0xff82f5ad,
    TILE=0xff111f18,BUTTON=0xff19392a,DANGER=0xffffada7,STRAW=0xfff3d491;
  final Handler handler=new Handler(Looper.getMainLooper());
  LinearLayout page;
  ScrollView scroller;
  boolean visible;
  int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
  GradientDrawable shape(int color,int radius){
    GradientDrawable s=new GradientDrawable();s.setColor(color);s.setCornerRadius(dp(radius));return s;
  }
  LinearLayout column(){
    LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);return col;
  }
  LinearLayout row(LinearLayout parent,int gap){
    LinearLayout h=new LinearLayout(this);h.setGravity(Gravity.CENTER_VERTICAL);return add(parent,h,gap,0);
  }
  <T extends View>T add(LinearLayout parent,T v,int gap,int height){
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,height<=0?-2:dp(height));
    lp.topMargin=dp(gap);parent.addView(v,lp);return v;
  }
  <T extends View>T weight(LinearLayout row,T v,float weight,int gap){
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,weight);p.leftMargin=dp(gap);row.addView(v,p);return v;
  }
  LinearLayout card(LinearLayout root,int gap){
    LinearLayout c=column();c.setBackground(shape(TILE,20));c.setPadding(dp(17),dp(15),dp(17),dp(17));
    return add(root,c,gap,0);
  }
  TextView text(String s,int size,int color,boolean bold){
    TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);
    if(bold)v.setTypeface(Typeface.DEFAULT_BOLD);
    v.setIncludeFontPadding(false);v.setLineSpacing(dp(2),1.03f);return v;
  }
  TextView line(LinearLayout parent,String s,int size,int color,boolean bold,int gap){
    return add(parent,text(s,size,color,bold),gap,0);
  }
  TextView button(String s,int bg,int fg,Runnable action){
    TextView v=text(s,16,fg,true);v.setBackground(shape(bg,14));v.setGravity(Gravity.CENTER);
    v.setMinHeight(dp(49));v.setPadding(dp(9),dp(10),dp(9),dp(10));v.setFocusable(true);
    v.setOnClickListener(x->{if(visible)action.run();});return v;
  }
  TextView action(LinearLayout parent,String s,int bg,int fg,Runnable fn){
    return add(parent,button(s,bg,fg,fn),11,0);
  }
  void explain(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
  void title(String name){
    TextView back=line(page,"‹   隨行    /    "+name,16,GREEN,true,0);
    back.setMinHeight(dp(44));back.setGravity(Gravity.CENTER_VERTICAL);
    back.setFocusable(true);back.setOnClickListener(v->finish());back.setContentDescription("回到隨行");
  }
  @Override protected void onCreate(Bundle b){
    super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    scroller=new ScrollView(this);scroller.setBackgroundColor(BASE);scroller.setFillViewport(true);
    scroller.setOnApplyWindowInsetsListener((v,i)->{
      v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
    });
    page=column();page.setPadding(dp(20),dp(11),dp(20),dp(38));scroller.addView(page);setContentView(scroller);
  }
  @Override protected void onResume(){super.onResume();visible=true;Actions.visible=true;}
  @Override protected void onPause(){visible=false;Actions.visible=false;handler.removeCallbacksAndMessages(null);super.onPause();}
}
