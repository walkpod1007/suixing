package com.dog3c.fieldtest;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;

/** Synthetic accessibility controls, local only. No Internet permission. */
public final class GeminiFixture extends Activity {
  LinearLayout history,root;EditText field;Button send;TextView welcome;
  String topic="";
  int follows;
  boolean stressRows,showedCard,refuseSend;
  boolean swapOnInput,swapReply,lateSwap,leaveOnInput,leaveAfterSend;
  String beforeSwap;
  String name="";boolean hideTitle,duplicateTitle;
  LinearLayout panel,background;boolean nested;
  Button control(LinearLayout parent,String title,View.OnClickListener click){
    Button button=new Button(this);
    button.setText(title);button.setContentDescription(title);
    button.setOnClickListener(click);parent.addView(button);return button;
  }
  void popup(){
    Dialog menu=new Dialog(this);
    LinearLayout layout=box(null,View.NO_ID);
    control(layout,"取消",v->menu.dismiss());
    control(layout,"重新命名",v->{
      menu.dismiss();
      EditText title=new EditText(this);
      title.setId(R.id.assistant_robin_threads_rename_dialog_edit_text);title.setText(name);
      title.setSingleLine(true);
      new AlertDialog.Builder(this).setTitle("重新命名").setView(title)
        .setNegativeButton("取消",null)
        .setPositiveButton("重新命名",(d,w)->name=title.getText().toString()).show();
    });
    menu.setContentView(layout);menu.show();
  }
  void drawer(){
    panel.setVisibility(View.GONE);
    LinearLayout drawer=box(root,R.id.assistant_robin_side_nav_host_drawer_container);
    control(drawer,"關閉側欄",v->{
      // Keep a closing drawer briefly mounted, then unmount it between checks.
      v.setEnabled(false);
      drawer.postDelayed(()->{root.removeView(drawer);panel.setVisibility(View.VISIBLE);},290);
    });
    LinearLayout list=new LinearLayout(this){
      @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo n){
        super.onInitializeAccessibilityNodeInfo(n);n.setScrollable(true);
      }
    };
    list.setOrientation(LinearLayout.VERTICAL);
    list.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);drawer.addView(list);
    control(list,"別的對話",v->finish()).setId(R.id.thread_item);
    if(hideTitle)return;
    if(nested)list=box(list,View.NO_ID);
    if(duplicateTitle)control(list,name,v->finish()).setId(R.id.thread_item);
    control(list,name,v->{
      root.removeView(drawer);panel.setVisibility(View.VISIBLE);
      history.setVisibility(View.VISIBLE);welcome.setVisibility(View.GONE);
    }).setId(R.id.thread_item);
  }
  LinearLayout box(LinearLayout parent,int id){
    LinearLayout v=new LinearLayout(this);v.setId(id);v.setOrientation(LinearLayout.VERTICAL);
    v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
    if(parent!=null)parent.addView(v,new LinearLayout.LayoutParams(-1,-2));return v;
  }
  TextView label(LinearLayout parent,int id,String text){
    TextView v=new TextView(this);v.setId(id);v.setText(text);v.setTextSize(15);parent.addView(v);return v;
  }
  @Override public void onCreate(Bundle b){
    super.onCreate(b);setup(getIntent());
  }
  @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);setup(i);}
  void setup(Intent i){
    if(!"ranchu".equals(Build.HARDWARE)||!Intent.ACTION_MAIN.equals(i.getAction())){finish();return;}
    if(root!=null){
      if(i.getBooleanExtra("pager",false)&&background==null){
        // Gemini may keep a second full input just above the viewport.
        background=box(null,R.id.assistant_robin_conversation_container);
        background.setTranslationY(-getResources().getDisplayMetrics().heightPixels);
        label(background,R.id.assistant_robin_zero_state_content_sheet,"不可見頁面");
        EditText old=new EditText(this);old.setText("上一頁的草稿");
        old.setId(R.id.assistant_robin_input_collapsed_text_half_sheet);background.addView(old);
        root.addView(background,0,new LinearLayout.LayoutParams(-1,180));
        field.setId(View.NO_ID);
      }
      if(i.getBooleanExtra("old_drawer",false)){nested=true;drawer();}
      if(i.getBooleanExtra("reset_pager",false)&&background!=null){
        root.removeView(background);background=null;nested=false;
        field.setId(R.id.assistant_robin_input_collapsed_text_half_sheet);
      }
      if(i.getBooleanExtra("hide_title",false))hideTitle=true;
      if(i.getBooleanExtra("untitled",false))name="暫時未命名";
      if(i.getBooleanExtra("duplicate_title",false)){hideTitle=false;duplicateTitle=true;}
      if(i.getBooleanExtra("stress_rows",false))stressRows=true;
      if(i.getBooleanExtra("swap_on_input",false))swapOnInput=true;
      if(i.getBooleanExtra("swap_after_input",false)){swapOnInput=true;lateSwap=true;}
      if(i.getBooleanExtra("swap_reply",false)){swapOnInput=true;swapReply=true;}
      if(i.getBooleanExtra("leave_after_send",false))leaveAfterSend=true;
      if(i.getBooleanExtra("leave_on_input",false))leaveOnInput=true;
      if(i.getBooleanExtra("refuse_send",false))refuseSend=true;
      if(i.getBooleanExtra("restore_window",false)){
        history.setVisibility(View.VISIBLE);welcome.setVisibility(View.GONE);
        if(beforeSwap!=null){
          TextView last=history.findViewById(swapReply?R.id.assistant_robin_text:R.id.assistant_robin_user_message_text);
          last.setText(beforeSwap);beforeSwap=null;swapReply=false;
          field.setText("");
        }
      }
      if(i.getBooleanExtra("restore_title",false)){hideTitle=false;duplicateTitle=false;}
      if(i.getBooleanExtra("blank_window",false)){history.setVisibility(View.GONE);welcome.setVisibility(View.VISIBLE);}
      if(i.getBooleanExtra("compose_draft",false))field.setText("尚未送出的模擬草稿");
      if(i.getBooleanExtra("drop_draft",false))field.setText("");
      return;
    }
    root=box(null,R.id.assistant_robin_main_activity);
    root.setPadding(20,90,20,80);
    panel=box(root,R.id.assistant_robin_conversation_container);
    LinearLayout buttons=box(panel,R.id.assistant_robin_chat_compose_toolbar);
    buttons.setOrientation(LinearLayout.HORIZONTAL);
    control(buttons,"開啟側欄",v->drawer());
    control(buttons,"更多選項",v->popup());
    Button fresh=new Button(this);fresh.setText("新對話");fresh.setContentDescription("新對話");
    fresh.setOnClickListener(v->{
      topic="";name="";showedCard=false;history.removeAllViews();field.setText("");welcome.setVisibility(View.VISIBLE);
    });
    buttons.addView(fresh);
    welcome=label(panel,R.id.assistant_robin_zero_state_content_sheet,"離線服務測試");
    history=box(panel,R.id.assistant_robin_chat_history_list);
    field=new EditText(this);field.setHint("問問 Gemini");field.setMaxLines(4);
    field.setId(R.id.assistant_robin_input_collapsed_text_half_sheet);box(panel,R.id.assistant_robin_chat_input_container).addView(field);
    LinearLayout bar=box(panel,R.id.assistant_robin_input_send_button_compose);
    send=new Button(this){
      @Override public boolean performAccessibilityAction(int action,Bundle args){
        if(refuseSend&&action==android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK){
          refuseSend=false;
          return false;
        }
        return super.performAccessibilityAction(action,args);
      }
    };
    send.setText("傳送");send.setContentDescription("傳送");
    send.setOnClickListener(v->submit());bar.addView(send);
    field.addTextChangedListener(new android.text.TextWatcher(){
      public void beforeTextChanged(CharSequence s,int i,int n,int m){}
      public void onTextChanged(CharSequence s,int i,int n,int m){}
      public void afterTextChanged(android.text.Editable s){
        if(s.length()==0)return;
        bar.setVisibility(View.VISIBLE);
        if(leaveOnInput){leaveOnInput=false;moveTaskToBack(true);return;}
        // A different thread appears in the same window between composing and clicking.
        if(swapOnInput){
          swapOnInput=false;
          TextView last=history.findViewById(swapReply?R.id.assistant_robin_text:R.id.assistant_robin_user_message_text);
          beforeSwap=last.getText().toString();
          if(lateSwap){
            lateSwap=false;
            last.postDelayed(()->last.setText("動畫結束後換了對話"),255);
          }else last.setText(swapReply?"另一個對話的回答":"另一個對話的問題");
        }
      }
    });
    setContentView(root);
  }
  void submit(){
    String q=field.getText().toString();
    if(q.isEmpty())return;
    field.setText("");welcome.setVisibility(View.GONE);history.setVisibility(View.VISIBLE);
    // In endurance mode, sometimes append an identical immediate reply between
    // polls, and sometimes put the newest user row beyond the first 70 rows.
    boolean followsUp=stressRows&&q.endsWith("我是說現在。");
    if(followsUp)follows++;
    boolean immediate=followsUp&&follows%5==0&&history.getChildCount()==2;
    if(!immediate)history.removeAllViews();
    if(followsUp&&!immediate&&follows%9==0){
      for(int k=0;k<76;k++){
        View prior=new View(this);prior.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        prior.setContentDescription("舊列");history.addView(prior,new LinearLayout.LayoutParams(-1,1));
      }
    }
    LinearLayout group=box(history,R.id.assistant_robin_user_message_container);
    TextView prompt=label(group,R.id.assistant_robin_user_message_text,q);prompt.setMaxLines(3);
    LinearLayout row=box(history,R.id.assistant_robin_content_message_container);
    LinearLayout content=box(row,R.id.assistant_robin_message_content);
    TextView answer=label(content,R.id.assistant_robin_text,"這是還未完成的暫時內容");
    // A first response on the new day may be a card or video title. The
    // following question must still be able to refer to the prior topic.
    if(q.contains("日本")&&q.contains("下雪"))topic="日本下雪";
    if(leaveAfterSend){
      // The submit action succeeded, but the screen was left before the next poll.
      leaveAfterSend=false;
      history.setVisibility(View.GONE);
      moveTaskToBack(true);
    }
    if(q.endsWith("只回天氣圖卡。")||q.endsWith("圖卡文字晚到。")||q.endsWith("圖卡有操作按鈕。")){
      showedCard=true;content.removeView(answer);
      LinearLayout card=box(content,R.id.assistant_eml_card_container);
      label(card,View.NO_ID,"卡片上的按鈕，不是回答");
      if(q.endsWith("圖卡有操作按鈕。")){
        TextView action=label(card,R.id.assistant_robin_text,"開啟模擬地圖");
        action.setOnClickListener(v->finish());
      }
      ((View)send.getParent()).setVisibility(View.GONE);
      if(q.endsWith("圖卡文字晚到。")){
        TextView busy=label(panel,R.id.assistant_robin_stop_icon_button_compose,"生成中");
        card.postDelayed(()->{
          label(content,R.id.assistant_robin_text,"晚到的答案，札幌正在下雪。");
          panel.removeView(busy);
        },6000);
      }
      LinearLayout footer=box(history,R.id.assistant_robin_message_content_actions_section);
      label(footer,R.id.assistant_robin_message_content_actions_options_copy_content,"複製");
      return;
    }
    if(q.endsWith("測試長句預覽。")){
      ((View)send.getParent()).setVisibility(View.GONE);
      TextView busy=label(panel,R.id.assistant_robin_stop_icon_button_compose,"停止生成回應");
      String first="札幌位於日本北海道，";
      answer.setText(first+"可以搭乘列車");
      answer.postDelayed(()->answer.setText(first+"可以搭乘列車前往"),900);
      answer.postDelayed(()->answer.setText(first+"可以搭乘列車前往附近"),1800);
      answer.postDelayed(()->{
        answer.setText(first+"可以搭乘列車前往附近車站。");
        panel.removeView(busy);
        label(content,R.id.assistant_robin_message_content_actions_options_copy_content,"複製");
      },3600);
      return;
    }
    if(q.endsWith("測試影片標題。")){
      View holder=(View)send.getParent();holder.setVisibility(View.GONE);
      TextView busy=label(panel,R.id.assistant_robin_stop_icon_button_compose,"停止生成回應");
      answer.setText("動物園的一天");
      answer.postDelayed(()->answer.setText("動物園的一天，示範頻道"),5600);
      answer.postDelayed(()->panel.removeView(busy),7100);
      return;
    }
    if(q.endsWith("想去看雪，推薦哪一座城市？")&&"日本下雪".equals(topic)){
      topic="札幌";
      answer.postDelayed(()->{
        answer.setText("可以看看北海道的札幌。從車站走到大通公園，沿途就能欣賞雪景。");
        label(content,R.id.assistant_robin_message_content_actions_options_copy_content,"複製");
      },490);
      return;
    }
    if(q.endsWith("測試札幌的天氣圖。")||q.endsWith("模擬慢速天氣查詢。")||
        (q.endsWith("那裡現在幾度？")&&"札幌".equals(topic))){
      int wait=q.endsWith("模擬慢速天氣查詢。")?56000:380;
      TextView status=label(row,R.id.assistant_robin_lr26_thinking_indicator,"產生中");
      answer.setText("不應顯示這句暫時內容。");
      answer.postDelayed(()->{
        row.removeView(status);
        label(content,R.id.assistant_eml_card_container,"圖卡上的按鈕不屬於回答");
        answer.setText("札幌目前有雪。");
      },wait);
      answer.postDelayed(()->answer.setText("札幌目前有雪。氣溫為攝氏 1.5 度。"),wait+1170);
      // Keep the renderer busy after all the text is visible. No Copy action.
      answer.postDelayed(()->((View)send.getParent()).setVisibility(View.GONE),wait+2850);
      return;
    }
    if(q.endsWith("把那裡的雪寫成一個小故事。")&&"札幌".equals(topic)){
      String story;
      try(java.util.Scanner reader=new java.util.Scanner(getResources().openRawResource(R.raw.snow_story),"UTF-8")){
        story=reader.nextLine().trim();
      }
      answer.postDelayed(()->{
        answer.setText(story);answer.setMaxLines(5);
        label(content,R.id.assistant_robin_message_content_actions_options_copy_content,"複製");
      },530);
      return;
    }
    if(q.endsWith("測試長回答。")){
      StringBuilder b=new StringBuilder();
      for(int i=0;i<12;i++)b.append("第").append(i+1).append("段，這是要在鏡片上分頁顯示的測試內容。");
      b.append("回答結束。");
      answer.postDelayed(()->{
        answer.setText(b.toString());answer.setMaxLines(5);
        label(content,R.id.assistant_robin_message_content_actions_options_copy_content,"複製");
      },530);
      return;
    }
    // Previous questions in the handoff may establish a topic, but they are
    // not the request we are answering now.
    String divider="\n這次的問題是\n";
    int cut=q.lastIndexOf(divider);
    String current=cut<0?q:q.substring(cut+divider.length());
    String context=cut<0?"":q.substring(0,cut);
    boolean restored=context.contains("以下是較早的問答摘錄")&&context.contains("日本")&&context.contains("下雪");
    String s=showedCard&&current.equals("請用文字說明。")?"剛才的圖卡顯示札幌有雪。":
        current.contains("那四個字最後兩個字")?"收到":current.contains("我說現在")||current.contains("我是說現在")?
        (topic.isEmpty()?"失去上文":restored?"交接後仍記得日本下雪。":"同一個對話，問的是日本目前有沒有下雪。"):
        current.contains("請只回答這四個字")?"鏡片收到":current.contains("前兩個字")?"鏡片":
        current.contains("日本")?"日本有些地區冬季會下雪。":"測試回答。";
    Runnable finish=()->{
      answer.setText(s);
      // Mirror the standalone actions row used by Pixel and the older inline variant.
      LinearLayout target=current.contains("我是說現在")?content:box(history,R.id.assistant_robin_message_content_actions_section);
      label(target,R.id.assistant_robin_message_content_actions_options_copy_content,"複製");
    };
    if(immediate)finish.run();else answer.postDelayed(finish,420);
  }
}
