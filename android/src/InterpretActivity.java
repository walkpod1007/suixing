package com.dog3c.field;

import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

/** Monitor wearable captions and try the exact same interpreter locally, without a mic. */
public final class InterpretActivity extends FieldPage {
  final ExecutorService worker=Executors.newSingleThreadExecutor();
  String lang;
  int last=-1,token,signal;
  boolean running,connected,subtitleLink;
  TextView alternate,prepare;
  LinearLayout entry;
  LinearLayout feed;
  TextView title,status,model,auto,jp,en,original,translation,mode,stop,example;
  EditText typed;
  private final Runnable pulse=new Runnable(){
    public void run(){if(visible){refresh();handler.postDelayed(this,550);}}
  };
  @Override protected void onCreate(Bundle b){
    super.onCreate(b);title("即時翻譯");
    lang=Interpretation.active()?Interpretation.language():Interpretation.preferred(this);
    LinearLayout group=card(page,10);
    status=line(group,"眼鏡收音　·　逐段翻譯",14,GREEN,true,0);
    title=line(group,"日文 → 繁中",26,WHITE,true,8);
    LinearLayout choices=row(group,13);
    jp=weight(choices,button("日文",BUTTON,GREEN,()->choose("ja")),1,0);
    en=weight(choices,button("英文",BUTTON,GREEN,()->choose("en")),1,10);
    auto=weight(choices,button("日英自動",BUTTON,GREEN,()->choose("auto")),1,10);
    jp.setId(R.id.language_ja);en.setId(R.id.language_en);
    mode=line(group,"",15,WHITE,false,13);
    model=line(group,"",14,DIM,false,9);
    alternate=action(group,"連續字幕　·　眼鏡收音",GREEN,BASE,this::captionPrompt);
    alternate.setId(R.id.caption_start);
    prepare=action(group,"下一句直接翻譯",BUTTON,GREEN,this::prepareNext);
    prepare.setId(R.id.direct_next);
    stop=action(group,"結束即時翻譯",0xff4b2725,DANGER,()->{
      boolean subscribed=Interpretation.captions();
      Interpretation.stop();refresh();
      explain(subscribed?"已停止接收。Spare 的原生字幕要另行關閉。":"已停止接收，若眼鏡仍在聽寫請單擊表冠。");
    });
    stop.setId(R.id.caption_stop);
    LinearLayout answer=card(page,14);
    line(answer,"原文",13,DIM,true,0);original=line(answer,"等待眼鏡送來文字",17,WHITE,false,5);
    line(answer,"繁體中文",13,GREEN,true,15);translation=line(answer,"譯文會留到下一句",21,GREEN,true,5);
    original.setTextIsSelectable(true);translation.setTextIsSelectable(true);
    example=action(page,"試譯日文例句　›",BUTTON,GREEN,this::sample);
    line(page,"本頁不開麥克風。即時字幕由 Spare 開始與結束。",13,DIM,false,7);
    entry=card(page,14);
    line(entry,"自己試一句",16,WHITE,true,0);
    typed=new EditText(this);typed.setTextColor(WHITE);typed.setHintTextColor(DIM);typed.setTextSize(17);
    typed.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    typed.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    typed.setFilters(new InputFilter[]{new InputFilter.LengthFilter(560)});
    typed.setMaxLines(6);typed.setHint("貼上或輸入原文");typed.setBackgroundColor(BASE);
    typed.setPadding(dp(10),dp(10),dp(10),dp(10));add(entry,typed,10,0);
    action(entry,"在手機離線試譯",BUTTON,GREEN,()->{
      String v=typed.getText().toString().trim();if(v.isEmpty()){explain("請先輸入一句原文。");return;}
      getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(typed.getWindowToken(),0);test(v);
    });
    feed=column();add(page,feed,10,0);
    line(page,"「隨行字幕」接收每句定稿的原文。若用「隨行」聽寫，請選「下一句直接翻譯」，等鏡片出現「請說」再開口。兩種方式都需要 Spare 能辨識原文。",14,DIM,false,16);
    line(page,"請先取得對方同意。隨行不接收原音，最多暫留最近 16 段在記憶體。結束後約 90 秒或鎖定時清除。錄影則依你的操作另存。",14,DIM,false,9);
    select();warm();
  }
  private void prepareNext(){
    if(Interpretation.active())return;
    if(Interpretation.prepared()){
      Interpretation.cancelPrepared();refresh();return;
    }
    if(!Interpretation.prepare(this,lang)){
      explain(LinkService.running()?"請先結束其他工作，再設定翻譯。":"請到「眼鏡」啟動連線。");return;
    }
    token++;typed.setText("");last=-1;refresh();
    scroller.post(()->scroller.smoothScrollTo(0,0));
  }
  private void captionPrompt(){
    if(Interpretation.active())return;
    if(lang.equals("auto")){
      new android.app.AlertDialog.Builder(this).setTitle("對方說哪一種語言？")
        .setItems(new CharSequence[]{"日文 → 繁中","英文 → 繁中"},(d,i)->captionConsent(i==0?"ja":"en"))
        .setNegativeButton("取消",null).show();
      return;
    }
    captionConsent(lang);
  }
  private void captionConsent(String source){
    if(!visible||Interpretation.active())return;
    new android.app.AlertDialog.Builder(this).setTitle("連續字幕　·　"+InterpretText.name(source)+" → 繁中")
      .setMessage("請先取得說話者同意。隨行只接收文字，不開手機麥克風。\n\n1．按「同意接收」，保持 Pixel 解鎖。\n2．在 Spare 的「即時字幕」選「字幕」、"+InterpretText.name(source)+"及「本機識別」，按「開始」。\n3．在眼鏡開啟「隨行字幕」。看到雙擊提示時再雙擊一次。\n\n眼鏡收音。原文定稿後先顯示，繁中譯文會持續接上。每句最多收到最後 63 位元組，長句可能延遲或截短。最長 30 分鐘，兩分鐘無字幕或鎖定就停止接收。Spare 收音須另行停止。")
      .setNegativeButton("取消",null).setPositiveButton("同意接收",(d,w)->{
        if(!visible)return;
        if(Interpretation.prepared())Interpretation.cancelPrepared();
        if(!Interpretation.allowCaptions(this,source)){explain("請啟動眼鏡連線，並先結束其他工作。");return;}
        token++;typed.setText("");refresh();scroller.post(()->scroller.smoothScrollTo(0,0));
      }).show();
  }
  private void choose(String next){
    if(Interpretation.prepared()){explain("要改語言，請先取消下一句直譯。");return;}
    if(Interpretation.captions()){explain("請先結束字幕串接再換語言。");return;}
    if(Interpretation.active()){explain("聽寫中可以說「切換到"+InterpretText.name(next)+"」。");return;}
    Assistant.prefs(this).edit().putString("interpret",next).apply();
    if(next.equals(lang))return;
    lang=next;token++;
    original.setText("等待眼鏡送來文字");translation.setText("譯文會留到下一句");
    typed.setText("");select();warm();
  }
  private void select(){
    String label=InterpretText.name(lang);
    title.setText(label+" → 繁中");example.setText("試譯"+label+"例句　›");
    boolean next=Interpretation.prepared(),live=Interpretation.active();
    prepare.setVisibility(live?View.GONE:View.VISIBLE);
    prepare.setText(next?"取消下一句直譯":"下一句直接翻譯");
    prepare.setTextColor(GREEN);prepare.setBackground(shape(BUTTON,14));
    mode.setText(next?"打開眼鏡「隨行」，雙擊等「請說」再說"+label+"，免說啟動口令。鎖屏會取消。":Interpretation.captions()?(Interpretation.linked()?"已接上「隨行字幕」。上方是原文，下方是繁中。請保持 Pixel 解鎖。結束後也請在 Spare 停止收音。":"在 Spare 開始"+label+"本機字幕，再到眼鏡打開「隨行字幕」。"):Interpretation.active()?"單擊表冠結束。要換語言，說「切換到"+(lang.equals("ja")?"英文":"日文")+"」。":
      "聽對方說話請選「連續字幕」。眼鏡持續收音，先顯示"+label+"原文，再顯示繁中譯文。");
    if(lang.equals("auto")&&!next)mode.setText(live?"依聽寫原文逐句辨識日文或英文。說「停止翻譯」結束。":
        "聽對方說話請選「連續字幕」，再指定日文或英文。日英自動適用於「隨行」的逐段聽寫。");
    if(Interpretation.nativeActive()&&!lang.equals("auto"))mode.setText("原生助手翻譯中。說「切換成自動翻譯」或「停止翻譯」。");
    if(signal==-1)mode.setText("尚未收到聽寫原文。若鏡片一直在聽，請停止聽寫，改在 Spare 即時字幕檢查原語言。");
    if(signal==-2)mode.setText("還沒收到眼鏡確認。請開啟「隨行字幕」，若提示重試就雙擊。若只有「隨行」，請先安裝字幕小程式。");
    if(signal==-3)mode.setText("還沒收到第一句原文。請看 Spare 的即時字幕是否已開始，原語言是否為"+label+"。");
    if(signal>0)mode.setText("這一句已收到 "+signal+" 段，收齊再翻譯。");
    TextView selected=lang.equals("ja")?jp:lang.equals("en")?en:auto;
    for(TextView item:new TextView[]{jp,en,auto}){
      item.setBackground(shape(item==selected?GREEN:BUTTON,14));item.setTextColor(item==selected?BASE:GREEN);item.setSelected(item==selected);
    }
    stop.setVisibility(Interpretation.active()?View.VISIBLE:View.GONE);
    alternate.setVisibility(live||next?View.GONE:View.VISIBLE);
    stop.setText(Interpretation.captions()?"停止接收字幕":"結束即時翻譯");
    entry.setVisibility(live||next?View.GONE:View.VISIBLE);
    example.setVisibility(live||next?View.GONE:View.VISIBLE);
  }
  private void warm(){
    if(lang.equals("auto")){model.setText("依每段原文使用手機上的翻譯模型");return;}
    String at=lang;model.setText("正在準備離線模型…");
    worker.execute(()->{
      String problem;
      try{problem=PocketTranslator.warm(this,at).get(25,TimeUnit.SECONDS);}
      catch(Exception e){problem="model";}
      String issue=problem;
      runOnUiThread(()->{if(!isDestroyed()&&at.equals(lang))
        model.setText(issue.isEmpty()?"離線翻譯已就緒":InterpretText.hint(issue,at));});
    });
  }
  private void sample(){test(lang.equals("ja")?"すみません、東京駅はどこですか？":"Excuse me, where is the nearest train station?");}
  private void test(String words){
    if(Interpretation.active()){explain("請先結束眼鏡聽寫。");return;}
    String from=lang;int id=++token;
    original.setText(words);translation.setText("翻譯中…");status.setText("手機試譯　·　沒有收音");
    scroller.post(()->scroller.smoothScrollTo(0,0));
    worker.execute(()->{
      PocketTranslator.Output result=PocketTranslator.translate(this,from,words);
      runOnUiThread(()->{
        if(isDestroyed()||id!=token||Interpretation.active()||!LensAccess.unlocked(this))return;
        translation.setText(result.ok()?result.value:InterpretText.hint(result.issue,from));
      });
    });
  }
  private String standby(boolean linked){
    if(Interpretation.prepared())return linked?"已選直譯　·　等待眼鏡收音":"已選直譯　·　等候 Spare 連線";
    return linked?"已接上 Spare　·　等待開始":"等待 Spare　·　可離線試譯";
  }
  private void refresh(){
    int version=Interpretation.updates;
    boolean now=Interpretation.active();
    boolean linked=LinkService.live();
    boolean checked=Interpretation.linked();
    int pulseState=Interpretation.signal();
    if(last==version&&now==running&&subtitleLink==checked){
      if(signal!=pulseState){signal=pulseState;select();}
      if(!now&&connected!=linked&&!status.getText().toString().contains("手機試譯")){
        status.setText(standby(linked));
      }
      connected=linked;return;
    }
    connected=linked;
    last=version;running=now;subtitleLink=checked;signal=pulseState;
    if(now||Interpretation.prepared()){
      token++;String use=now?Interpretation.language():Interpretation.choice();
      if(!use.isEmpty()&&!lang.equals(use)){lang=use;warm();}
    }
    select();
    status.setText(Interpretation.captions()?(checked?"●　字幕通道已連線":"等待眼鏡串接字幕"):now?"●　眼鏡聽寫中":standby(linked));
    List<Interpretation.Pair> lines=Interpretation.recent();
    feed.removeAllViews();
    if(lines.isEmpty()){
      original.setText(now?"正在等第一句":Interpretation.prepared()?"雙擊後直接說"+InterpretText.name(lang):"等待眼鏡送來文字");translation.setText("譯文會留到下一句");
    }else{
      Interpretation.Pair first=lines.get(0);original.setText(first.spoken);
      translation.setText(first.issue.isEmpty()?first.result:InterpretText.hint(first.issue,first.lang));
      action(feed,"清空暫存文字",BUTTON,GREEN,()->{Interpretation.clear();refresh();});
      if(lines.size()>1)line(feed,"前面的句子　·　僅暫留",16,WHITE,true,13);
      for(int i=1;i<lines.size();i++){
        Interpretation.Pair item=lines.get(i);
        LinearLayout c=card(feed,10);
        line(c,item.spoken,15,DIM,false,0);
        line(c,item.issue.isEmpty()?item.result:InterpretText.hint(item.issue,item.lang),17,WHITE,true,7);
      }
    }
  }
  @Override protected void onResume(){super.onResume();pulse.run();}
  @Override protected void onStop(){
    if(!LensAccess.unlocked(this)){token++;typed.setText("");Interpretation.tick(false);last=-1;original.setText("");translation.setText("");feed.removeAllViews();}
    super.onStop();
  }
  @Override protected void onDestroy(){token++;worker.shutdownNow();super.onDestroy();}
}
