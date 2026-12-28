package com.dog3c.field;

import android.view.View;
import java.io.PrintWriter;

/** Test-only entry points in the emulator package, never the release application. */
final class DeckFixture {
  private static final String DRAFT="明天早上九點，在札幌車站北口碰面。記得帶上雨傘和暖暖包。抵達後沿著地下通道往大通公園走，再找間安靜的小店吃早餐。";
  private static final String Q="日本有下雪嗎？";
  private static final String CANCEL="請取消這一則畫面。";
  private static String sample(){return DRAFT+DRAFT+DRAFT+DRAFT+DRAFT;}
  static boolean run(MainActivity a,String name){
    if(name==null||!name.startsWith("fixture."))return false;
    if(name.startsWith("fixture.ui.")){
      int id=a.getResources().getIdentifier(name.substring(11),"id",a.getPackageName());
      View v=a.findViewById(id);
      if(v!=null&&v.isShown()&&v.isEnabled())v.post(()->v.performClick());
      return true;
    }
    if(a.mode!=3||a.input==null)return false;
    if("fixture.decktext".equals(name)&&a.displayOnly)a.input.setText(sample());
    else if("fixture.intro".equals(name)&&a.displayOnly)a.input.setText("隨行　／　札幌的第一場雪\n四輪連續問答\n測試用文字與天氣資料");
    else if("fixture.unsend".equals(name)&&a.displayOnly)a.input.setText(CANCEL);
    else if("fixture.question".equals(name)&&!a.displayOnly)a.input.setText(Q);
    else if("fixture.draft".equals(name)&&!a.displayOnly)a.input.setText("新的草稿");
    else return false;
    return true;
  }
  // Print only fixed tags describing the fixture. No raw prompt or device details.
  static void describe(MainActivity a,PrintWriter out){
    if(a.deck==null||a.input==null){out.println("Deck inactive");return;}
    LensDeck deck=a.deck;
    String text=a.input.getText().toString();
    String current=String.valueOf(deck.canvas.getContentDescription());
    String tag=String.valueOf(deck.source.getText());
    String stage="小程式已讀取".equals(tag)?"read":"已排入投放".equals(tag)?"queued":
      "等待鏡片回報".equals(tag)?"fetched":"文字預覽".equals(tag)?"draft":
      "眼鏡對話".equals(tag)?"glasses":"手機回答".equals(tag)?"phone":"other";
    String body=current.contains("日本有些地區冬季")?"winter":current.contains("問的是日本目前")?"follow":
        current.contains("札幌車站北口")?"sample":current.contains("請取消這一則")?"cancel":"other";
    out.println("Deck stage="+stage+" scene="+body+
      " cancel="+deck.withdraw.isShown()+" text="+(text.isEmpty()?"empty":text.equals(sample())?"sample":
      text.equals(Q)?"question":text.equals(CANCEL)?"cancel":text.equals("新的草稿")?"new":"other")+
      " storedAnswer="+!a.answers[3].isEmpty());
  }
}
