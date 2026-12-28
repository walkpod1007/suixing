package com.dog3c.field;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import static com.dog3c.field.MainActivity.*;

/** Phone preview of the five-line reader. It never requests audio or reads another app. */
final class LensDeck {
  final MainActivity host;
  final LensCanvas canvas;
  final TextView previous,next,caption,source,withdraw;
  final LinearLayout card;
  private LensShot.Pages pages;
  private LensShot incoming,drawn;
  private String from="";
  private int page;
  private long issued,observedTurn,pending;
  private boolean held;
  private String lastQ="",lastA="",memo="";
  private Dialog expanded;
  private final Runnable delayed=this::previewDraft;
  private void previewDraft(){
    if(host.deck==this&&host.displayOnly&&host.input!=null)draft(host.input.getText().toString());
  }
  LensDeck(MainActivity h,LinearLayout parent){
    host=h;
    card=h.box(false);
    GradientDrawable shell=h.bg(0xff0b1510,22);shell.setStroke(h.dp(1),0xff243c30);
    card.setBackground(shell);card.setPadding(h.dp(12),h.dp(1),h.dp(12),h.dp(1));h.add(parent,card,0);
    LinearLayout top=h.box(true);
    source=h.label("",14,INK,true);source.setId(R.id.lens_status);
    source.setPadding(h.dp(5),0,0,0);h.cell(top,source,1,0,0);
    withdraw=h.button("取消待送",MINT,Color.TRANSPARENT,this::withdrawQueued);
    withdraw.setId(R.id.lens_withdraw);withdraw.setVisibility(View.GONE);withdraw.setTextSize(13);
    withdraw.setContentDescription("取消上一則尚未被眼鏡取走的投放");
    h.cell(top,withdraw,0,46,0);
    TextView expand=h.button("放大閱讀",MINT,Color.TRANSPARENT,this::expand);
    expand.setId(R.id.lens_expand);expand.setTextSize(13);expand.setContentDescription("放大閱讀");
    h.cell(top,expand,0,46,0);h.add(card,top,0);
    canvas=new LensCanvas(h);canvas.setId(R.id.lens_preview);canvas.setSaveEnabled(false);
    canvas.setBackground(h.bg(Color.BLACK,13));canvas.setClipToOutline(true);
    canvas.setOnClickListener(v->expand());canvas.setFocusable(true);
    h.add(card,canvas,0);
    LinearLayout bottom=h.box(true);
    previous=arrow("‹","上一頁",-1,R.id.lens_previous);
    next=arrow("›","下一頁",1,R.id.lens_advance);
    caption=h.button("",SUB,Color.TRANSPARENT,this::toggle);
    caption.setTextSize(13);caption.setPadding(0,h.dp(4),0,h.dp(4));
    bottom.addView(previous,new LinearLayout.LayoutParams(h.dp(48),h.dp(48)));
    h.cell(bottom,caption,1,0,0);
    bottom.addView(next,new LinearLayout.LayoutParams(h.dp(48),h.dp(48)));
    h.add(card,bottom,0);
    render();
  }
  private TextView arrow(String sign,String description,int delta,int id){
    TextView t=host.button(sign,MINT,Color.TRANSPARENT,()->move(delta));t.setTextSize(28);
    t.setContentDescription(description);t.setId(id);t.setPadding(0,0,0,host.dp(3));return t;
  }
  void destroy(){
    card.removeCallbacks(delayed);
    if(expanded!=null)expanded.dismiss();
    pages=null;incoming=drawn=null;lastQ=lastA=memo="";
  }
  void editing(){
    card.removeCallbacks(delayed);card.postDelayed(delayed,140);
  }
  private void withdrawQueued(){
    if(pending==0||!host.resumed||host.deck!=this)return;
    boolean ok=LinkService.withdrawProjection(pending);
    if(ok){
      if(host.directTicket==pending)host.directTicket=0;
      if(host.replyTicket==pending)host.replyTicket=0;
      issued=0;
    }
    host.toast(ok?"已取消待送，文字仍在手機":"這一則已取走或已失效");
    render();
  }
  void forgetAnswer(){
    if(expanded!=null)expanded.dismiss();
    pages=null;incoming=drawn=null;issued=observedTurn=0;held=false;
    from=lastQ=lastA="";
  }
  private void draft(String s){
    if(!host.displayOnly)return;
    if(!memo.equals(s)||!from.equals("文字預覽")){
      memo=s;load("文字預覽","",s);issued=host.directTicket;render();
    }
  }
  void projected(String q,String a){
    if(host.displayOnly){memo=a;load("文字預覽","",a);}else load("手機回答",q,a);
    issued=LinkService.displayTicket();render();
  }
  void result(String q,String a){
    load("手機回答",q,a);issued=host.replyTicket;render();
  }
  private void load(String label,String q,String a){
    issued=0;from=label;pages=new LensShot.Pages(q,a);
    if(pages.count==0)pages=null;
    page=pages==null?0:pages.start();held=false;
  }
  void follow(){
    if(host.displayOnly){
      if(!"文字預覽".equals(from))draft(host.input==null?"":host.input.getText().toString());
      render();return;
    }
    String q=LinkService.lastQuestion,a=LinkService.lastResult;
    LensShot frame=LinkService.latest();
    long turn=LinkService.lensTurn;
    if(turn!=observedTurn||!q.equals(lastQ)||!a.equals(lastA)){
      lastQ=q;lastA=a;observedTurn=turn;
      if(!host.phoneFirst())load("眼鏡對話",q,a);
    }
    if(frame!=incoming){
      boolean changed=frame!=null&&!frame.same(incoming);
      incoming=frame;
      if(changed&&!held&&pages!=null&&!"手機回答".equals(from)){
        LensShot expected=pages.get(frame.page);
        if(frame.same(expected))page=frame.page;
      }
      if(changed&&frame!=null&&"眼鏡對話".equals(from)&&!held&&
          (frame.kind=='n'||frame.kind=='b'||frame.kind=='c'))pages=null;
    }
    render();
  }
  private void move(int delta){
    if(pages==null)return;
    page=Math.max(1,Math.min(pages.count,page+delta));held=true;render();
  }
  private void toggle(){
    if(pages==null||pages.first<=1||pages.start()<pages.first){expand();return;}
    page=page<pages.first?pages.first:1;held=page<pages.first;render();
  }
  private void render(){
    boolean direct=host.displayOnly;
    boolean stream=!direct&&incoming!=null&&incoming.kind=='l'&&LinkService.busy;
    boolean local=pages!=null&&!stream;
    drawn=local?pages.get(page):direct?null:incoming;
    String status=LinkService.displayState();
    pending="queued".equals(status)?LinkService.displayTicket():0;
    withdraw.setVisibility(pending!=0?View.VISIBLE:View.GONE);
    String title=direct?"文字預覽":local?from:drawn==null?"鏡片預覽":"送往鏡片";
    if(!direct&&LinkService.busy)title=stream?"正在回答":"你說";
    if(issued!=0&&issued==LinkService.displayTicket()&&!"none".equals(status)&&!LinkService.busy){
      if("read".equals(status))title="小程式已讀取";
      else if("fetched".equals(status))title="等待鏡片回報";
      else title="已排入投放";
    }
    source.setText(title);
    String detail;
    if(drawn==null){
      canvas.standby();detail=direct?"輸入文字後在此預覽":"全螢幕  ·  雙擊表冠開始";
      canvas.setContentDescription("隨行眼鏡待機預覽，點一下放大");
    }else{
      canvas.set(drawn);
      boolean q=drawn.page<drawn.aux;
      boolean chat="wdle".indexOf(drawn.kind)>=0;
      if(chat){
        boolean both=local&&pages.first>1&&pages.first<=pages.count;
        detail=direct?"文字":q?"原句":"回答";
        if(local){
          int part=q?page:page-pages.first+1;
          int number=q?pages.first-1:pages.count-pages.first+1;
          if(number>1)detail+="   "+part+" / "+number;
        }
        if(both)detail+=q?"     看回答":"     看原句";
        if(!local)detail=drawn.label()+"  ·  送出畫面";
      }else detail=drawn.label()+"  ·  送出畫面";
      canvas.setContentDescription(title+"，"+String.join("",drawn.lines)+"，點一下放大");
    }
    caption.setText(detail);
    host.enable(previous,local&&page>1);host.enable(next,local&&page<pages.count);
  }
  private void expand(){
    if(!host.resumed||host.isFinishing()||!LensAccess.unlocked(host))return;
    Dialog d=new Dialog(host,android.R.style.Theme_Material_NoActionBar);
    d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    d.getWindow().setBackgroundDrawable(new ColorDrawable(BG));
    LinearLayout frame=host.box(false);
    frame.setOnApplyWindowInsetsListener((v,i)->{
      v.setPadding(i.getSystemWindowInsetLeft()+host.dp(20),i.getSystemWindowInsetTop()+host.dp(10),
        i.getSystemWindowInsetRight()+host.dp(20),i.getSystemWindowInsetBottom()+host.dp(15));return i;
    });
    LinearLayout head=host.box(true);
    host.cell(head,host.label(source.getText().toString(),19,INK,true),1,0,0);
    host.cell(head,host.button("完成",MINT,SEA,d::dismiss),0,48,8);host.add(frame,head,0);
    ScrollView reader=new ScrollView(host);
    LinearLayout body=host.box(false);reader.addView(body);frame.addView(reader,new LinearLayout.LayoutParams(-1,0,1));
    LensCanvas top=new LensCanvas(host);if(drawn==null)top.standby();else top.set(drawn);
    top.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);host.add(body,top,16);
    if(pages!=null&&drawn!=null&&drawn.ms==0){
      if(!pages.q.isEmpty())section(body,"你說",pages.q);
      if(!pages.a.isEmpty())section(body,host.displayOnly?"投放內容":"回答",pages.a);
    }else if(drawn!=null){
      section(body,"這一頁",String.join("\n",drawn.lines).trim());
    }else{
      section(body,"開始對話","在眼鏡開啟「隨行」，雙擊表冠。看見「請說」再開口。");
      section(body,"接著問","回答到最後一頁會自動續聽。單擊暫停，轉表冠回看原句，長按三秒退出。");
    }
    host.add(body,host.desc("預覽會重現送出的文字和分頁，眼鏡的電量與收音提示以鏡片為準。"),24);
    d.setContentView(frame);expanded=d;d.setOnDismissListener(x->expanded=null);d.show();
  }
  private void section(LinearLayout body,String heading,String text){
    host.add(body,host.label(heading,14,MINT,true),22);
    TextView t=host.label(text,21,INK,false);t.setLineSpacing(host.dp(6),1);t.setTextIsSelectable(true);
    host.add(body,t,8);
  }
}
