package com.dog3c.field;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.*;
import android.os.*;
import android.graphics.Rect;
import android.view.accessibility.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/** Assistive text display for an explicit Field request. No accessibility event text,
 * screenshots, notifications, overlays, clipboard, global gestures or idle screen inspection. */
public final class LensAccess extends AccessibilityService {
  static final String GEMINI="com.google.android.apps.bard";
  static final String HOST="com.google.android.googlequicksearchbox";
  static final String ID=HOST+":id/";
  static final String EDIT="assistant_robin_input_collapsed_text_half_sheet";
  static final String SEND="assistant_robin_input_send_button_compose";
  static final String ASK="assistant_robin_user_message_text";
  static final String TEXT="assistant_robin_text";
  static final String LIST="assistant_robin_chat_history_list";
  static volatile int submitted,answered,continued,launched;
  static volatile long textMs,completeMs;
  static volatile int liveSent;
  static volatile int named,restored;
  static volatile String daily="idle",surface="state=idle";
  static volatile String phase="idle",last="none",test="none";
  private static volatile LensAccess active;
  private static final AtomicReference<Job> current=new AtomicReference<>();
  private final Handler main=new Handler(Looper.getMainLooper());
  private final Runnable inspect=this::check;
  static boolean connected(){return active!=null;}
  static boolean inUse(){return current.get()!=null;}
  static boolean unlocked(Context c){
    return c.getSystemService(PowerManager.class).isInteractive()&&!c.getSystemService(KeyguardManager.class).isDeviceLocked();
  }
  static Context launchContext(Context fallback){
    LensAccess service=active;
    return service!=null&&unlocked(service)?service:fallback;
  }
  static void startFromGlasses(Context c,Intent launch){
    LensAccess service=active;
    if(service!=null&&unlocked(service))service.startActivity(launch);
    else c.startActivity(launch);
  }
  @Override protected void onServiceConnected(){
    super.onServiceConnected();
    // Only query live nodes on demand. Old RecyclerView and card nodes can remain
    // cached while Gemini is already rendering a reply or redrawing a weather tile.
    if(Build.VERSION.SDK_INT>=33)setCacheEnabled(false);
    active=this;LinkService.refreshUI();
  }
  @Override public void onAccessibilityEvent(AccessibilityEvent ignored){/* No event text is consumed. */}
  @Override public void onInterrupt(){abort("interrupted");}
  @Override public boolean onUnbind(Intent i){release();return super.onUnbind(i);}
  @Override public void onDestroy(){release();super.onDestroy();}
  private void release(){
    if(active==this){active=null;abort("disabled");LinkService.refreshUI();}
    main.removeCallbacks(inspect);
  }
  static final class Job {
    final Talk.Plan memory;
    final DayBook book;
    AnswerTiming timing;
    final String question;
    final CountDownLatch done=new CountDownLatch(1);
    final long start=SystemClock.elapsedRealtime();
    String sent="",candidate="",result="",code="pending";
    volatile String preview="";
    int window=-1;
    Answer before;
    long stable,clickAt,cardAt,sendReadyAt;
    boolean opened,clicked,submitted,anchored,fieldTouched,launchedApp,newTapped;
    boolean visualOnly,sawText;
    long awayAt;String waitReason="not_sent";
    String stage="",finishedText="";long stageAt,tryAgain;
    int pages;boolean picked,naming,titleVerified;
    Job(Talk.Plan plan,String question,DayBook book){this.memory=plan;this.question=question;this.book=book;}
  }
  static Job ask(Context c,Talk.Plan plan,String question){
    return ask(c,plan,question,null);
  }
  static Job ask(Context c,Talk.Plan plan,String question,Talk.Stream stream){
    return ask(c,plan,question,stream,null);
  }
  static Job ask(Context c,Talk.Plan plan,String question,Talk.Stream stream,DayBook book){
    Job j=new Job(plan,question,book);
    if(stream!=null)j.timing=AnswerTiming.of(stream.sink);
    LensAccess service=active;
    if(service==null){j.code="disabled";return j;}
    if(!unlocked(c)){j.code="locked";return j;}
    if(!current.compareAndSet(null,j)){j.code="busy";return j;}
    surface="state=starting";textMs=completeMs=0;phase="starting";service.main.post(service.inspect);
    try{
      while(!j.done.await(180,TimeUnit.MILLISECONDS)){
        long now=SystemClock.elapsedRealtime();
        if(now-j.start>Talk.REPLY_MS+3000){end(j,"timeout","");break;}
        if(stream!=null&&current.get()==j&&!j.preview.isEmpty()&&unlocked(c)){
          String old=stream.emitted;
          stream.observe(j.preview,now);
          if(!stream.emitted.equals(old))liveSent++;
        }
      }
    }catch(InterruptedException e){end(j,"cancelled","");Thread.currentThread().interrupt();}
    return j;
  }
  static void abort(String code){Job j=current.get();if(j!=null)end(j,code,"");}
  private static synchronized void end(Job j,String code,String result){
    if(current.get()!=j)return;
    if(j.visualOnly&&"ok".equals(code))code="visual_only";
    LensAccess s=active;
    if(s!=null)s.main.removeCallbacks(s.inspect);
    j.code=code;j.result=result;j.preview="";completeMs=SystemClock.elapsedRealtime()-j.start;
    if("ok".equals(code)&&(j.book==null||!j.book.sync))answered++;
    last=code;phase="idle";current.compareAndSet(j,null);j.done.countDown();
  }
  static String problem(String code){
    switch(code){
      case "disabled":return "請在隨行的「眼鏡」開啟 Gemini 文字顯示。";
      case "locked":return "請先解鎖 Pixel 並保持亮屏，再問一次。";
      case "busy":return "Gemini 還在回答上一句。";
      case "generating":return "Gemini 還在生成上一輪回應，這句未送出。請在 Pixel 查看。";
      case "draft":return "Gemini 有未傳送的內容，請先在手機處理。";
      case "open_failed":return "Pixel 沒有開到 Gemini 對話頁。請在手機開啟 Gemini 再試。";
      case "editor":return "Gemini 輸入框尚未就緒。請在 Pixel 確認對話頁再試。";
      case "not_sent":return "Gemini 未送出這句。請在 Pixel 查看輸入框。";
      case "missing":return "Pixel 無法開啟 Gemini，請檢查手機上的 Gemini。";
      case "left":return "已離開 Gemini。請回到手機查看本次回答。";
      case "timeout":return "還沒取得完整文字，請查看 Pixel 上的 Gemini 對話。";
      case "confirm":return "Gemini 正等你在手機確認，請先查看提示。";
      case "no_new_chat":return "請先在 Gemini 開啟一個新對話再發問。";
      case "no_today":return "24 小時內還沒有隨行對話。直接問第一句就會建立。";
      case "today_missing":return "請在 Pixel 打開最近的隨行對話。我沒有另開新對話。";
      case "title_failed":return "請在 Gemini 查看隨行對話，還沒完成命名。";
      case "changed":return "Gemini 的對話已切換，已停止讀取。";
      case "before_send":return "送出前對話已切換，這句沒有送出。請在 Pixel 確認輸入框。";
      case "visual_only":return "Gemini 只回了圖卡，請在 Pixel 查看。";
      case "cancelled":return "這次提問已取消。";
      default:return "請在 Pixel 確認 Gemini 畫面。隨行沒有重送問題。";
    }
  }
  // Query only documented AccessibilityNodeInfo attributes inside this exact Gemini surface.
  private static List<AccessibilityNodeInfo> nodes(AccessibilityNodeInfo root,String id){
    if(root==null)return Collections.emptyList();
    List<AccessibilityNodeInfo> found=root.findAccessibilityNodeInfosByViewId(ID+id);
    if(found==null||found.isEmpty())return Collections.emptyList();
    // The Pixel Gemini pager retains the previous full-size page above
    // the viewport. Its IDs include a second input, toolbar and empty page.
    // Do not choose by tree order or read a prompt from a background page.
    boolean page="assistant_robin_conversation_container".equals(id);
    if(!page&&!EDIT.equals(id)&&!LIST.equals(id)&&!SEND.equals(id)&&
       !"assistant_robin_side_nav_host_drawer_container".equals(id)&&
       !"assistant_robin_chat_input_container".equals(id)&&
       !"assistant_robin_chat_compose_toolbar".equals(id)&&
       !id.startsWith("assistant_robin_zero_state_")&&
       !id.endsWith("_button_compose"))return found;
    Rect viewport=new Rect(),box=new Rect();
    root.getBoundsInScreen(viewport);
    if(viewport.isEmpty())return Collections.emptyList();
    List<AccessibilityNodeInfo> visible=new ArrayList<>();
    for(AccessibilityNodeInfo item:found){
      if(item==null||!item.isVisibleToUser())continue;
      item.getBoundsInScreen(box);
      if(box.isEmpty()||!Rect.intersects(viewport,box))continue;
      visible.add(item);
    }
    return visible;
  }
  private static AccessibilityNodeInfo one(AccessibilityNodeInfo root,String id){
    List<AccessibilityNodeInfo> a=nodes(root,id);
    return a.size()==1?a.get(0):null;
  }
  private static boolean usable(AccessibilityNodeInfo n){
    return n!=null&&n.isVisibleToUser()&&n.isEnabled()&&!n.isPassword()&&n.isEditable()&&
      n.getPackageName()!=null&&HOST.contentEquals(n.getPackageName());
  }
  // Some releases wrap the editable node in a non-editable view. Search
  // only inside the verified composer, never any other text field.
  private static void findEditor(AccessibilityNodeInfo item,int depth,List<AccessibilityNodeInfo> found){
    if(item==null||depth>7||found.size()>1||item.isPassword()||!item.isVisibleToUser())return;
    if(usable(item)){found.add(item);return;}
    for(int i=0;i<Math.min(16,item.getChildCount());i++)findEditor(item.getChild(i),depth+1,found);
  }
  private static AccessibilityNodeInfo editor(AccessibilityNodeInfo root){
    List<AccessibilityNodeInfo> direct=nodes(root,EDIT);
    if(direct.size()>1)return null;
    if(direct.size()==1&&usable(direct.get(0)))return direct.get(0);
    List<AccessibilityNodeInfo> found=new ArrayList<>();
    findEditor(one(root,"assistant_robin_chat_input_container"),0,found);
    return found.size()==1?found.get(0):null;
  }
  private static String value(AccessibilityNodeInfo n){
    if(n==null||n.isPassword()||n.getText()==null)return "";
    return n.getText().toString();
  }
  static String normal(String s){return Command.clean(s).replaceAll("[\\s　\\p{Cf}]+"," ").trim();}
  private static boolean empty(AccessibilityNodeInfo edit){
    return edit.isShowingHintText()||value(edit).isEmpty()||
       (edit.getHintText()!=null&&value(edit).contentEquals(edit.getHintText()));
  }
  private static boolean valid(AccessibilityNodeInfo root){
    return root!=null&&HOST.contentEquals(root.getPackageName()==null?"":root.getPackageName())
      &&one(root,"assistant_robin_main_activity")!=null&&one(root,"assistant_robin_conversation_container")!=null;
  }
  private static boolean hasLabel(AccessibilityNodeInfo n,int depth,String pattern){
    if(n==null||depth>6)return false;
    CharSequence label=n.getContentDescription();
    if(label!=null&&label.toString().matches(pattern))return true;
    for(int i=0;i<Math.min(12,n.getChildCount());i++)if(hasLabel(n.getChild(i),depth+1,pattern))return true;
    return false;
  }
  private static AccessibilityNodeInfo button(AccessibilityNodeInfo n,int depth,String pattern){
    if(n==null||depth>10||!n.isVisibleToUser()||!n.isEnabled())return null;
    if(n.isClickable()&&hasLabel(n,0,pattern))return n;
    for(int i=0;i<Math.min(12,n.getChildCount());i++){
      AccessibilityNodeInfo child=button(n.getChild(i),depth+1,pattern);if(child!=null)return child;
    }
    return null;
  }
  private static boolean interactive(AccessibilityNodeInfo node,AccessibilityNodeInfo stop){
    for(AccessibilityNodeInfo cur=node;cur!=null;cur=cur.getParent()){
      if(cur.isClickable()||cur.isEditable())return true;
      if(cur.equals(stop))break;
    }
    return false;
  }
  private static void composeProse(AccessibilityNodeInfo n,StringBuilder body,int depth){
    if(n==null||depth>9||!n.isVisibleToUser()||n.isPassword()||n.isClickable()||n.isEditable())return;
    String id=n.getViewIdResourceName();
    if(id!=null&&(id.contains("card_container")||id.contains("actions_")||id.contains("thinking_indicator")||
        id.contains("toolbar")||id.contains("button")||id.contains("chip")||id.contains("source")||id.contains("disclaimer")))return;
    int children=n.getChildCount();
    if(children==0){
      String part=value(n).trim();
      if(!part.isEmpty()){
        if(body.length()>0)body.append("\n");
        body.append(part);
      }
      return;
    }
    for(int i=0;i<Math.min(24,children);i++)composeProse(n.getChild(i),body,depth+1);
  }
  private static final class Answer {
    String text="";
    boolean ready,rich,mounted,thinking,hasText;
    int matches,position=-1,row=-1;
    AccessibilityNodeInfo anchor;
    boolean different;
  }
  // Only read a reply that follows the exact utterance in the same foreground conversation.
  // Never use a generic "last text on screen" fallback.
  private static Answer following(AccessibilityNodeInfo root,String expected,boolean previous){
    Answer out=new Answer();AccessibilityNodeInfo list=one(root,LIST);
    if(list==null||expected.isEmpty())return out;
    int index=-1;
    // A long-lived chat may have more than 70 mounted rows. Only examine the most recent window.
    int tail=list.getChildCount();
    for(int i=tail-1,low=Math.max(0,tail-70);i>=low;i--){
      AccessibilityNodeInfo child=list.getChild(i);
      if(child==null||!(ID+"assistant_robin_user_message_container").equals(child.getViewIdResourceName()))continue;
      String prompt=normal(value(one(child,ASK)));
      boolean same=prompt.equals(expected)||(previous&&prompt.endsWith("這次的問題是 "+expected));
      if(same){
        index=i;out.matches++;out.different=false;out.position=i;out.anchor=child;
        AccessibilityNodeInfo.CollectionItemInfo slot=child.getCollectionItemInfo();
        if(slot!=null)out.row=slot.getRowIndex();
      }
      else{index=-1;out.different=true;}
      break; // No reading unrelated older messages.
    }
    if(index<0)return out;
    StringBuilder body=new StringBuilder();
    for(int i=index+1;i<tail;i++){
      AccessibilityNodeInfo row=list.getChild(i);
      if(row==null)continue;
      if((ID+"assistant_robin_user_message_container").equals(row.getViewIdResourceName()))break;
      // On Pixel the final actions can be in the next RecyclerView item. Only
      // trust them after content from this prompt and before the next user's row.
      if(!(ID+"assistant_robin_content_message_container").equals(row.getViewIdResourceName())){
        if((body.length()>0||out.rich||out.mounted)&&finished(row)){out.ready=true;break;}
        continue;
      }
      AccessibilityNodeInfo message=one(row,"assistant_robin_message_content");
      if(message==null)continue;
      if(!nodes(row,"assistant_robin_lr26_thinking_indicator").isEmpty()||
         !nodes(row,"assistant_robin_thinking_indicator").isEmpty())out.thinking=true;
      if(!nodes(message,"assistant_eml_card_container").isEmpty())out.rich=true;
      if(out.rich||message.getChildCount()>0)out.mounted=true;
      List<AccessibilityNodeInfo> proseNodes=nodes(message,TEXT);
      for(AccessibilityNodeInfo text:proseNodes){
        if(out.rich&&interactive(text,message))continue;
        String part=value(text).trim();
        if(part.isEmpty())continue;
        if(body.length()>0)body.append("\n");
        body.append(part);
      }
      if(proseNodes.isEmpty()&&!out.rich&&!out.thinking)composeProse(message,body,0);
      if(finished(row))out.ready=true;
    }
    out.hasText=body.length()>0;
    if(out.hasText&&body.length()<=24000)out.text=body.toString();
    return out;
  }
  private static boolean finished(AccessibilityNodeInfo item){
    return one(item,"assistant_robin_message_content_actions_options_copy_content")!=null||
           one(item,"assistant_robin_message_content_actions_section")!=null;
  }
  private static AccessibilityNodeInfo toolbar(AccessibilityNodeInfo root){
    return one(root,"assistant_robin_chat_compose_toolbar");
  }
  private static boolean exact(AccessibilityNodeInfo container,String title){
    return !title.isEmpty()&&hasText(container,title,0);
  }
  // Compose text nodes are virtual. Framework findByText is not supported on
  // all Pixel builds. Only walk the matched toolbar, thread item or menu.
  private static boolean hasText(AccessibilityNodeInfo n,String expected,int depth){
    if(n==null||depth>9||n.isPassword()||n.isEditable())return false;
    if(n.isVisibleToUser()&&expected.equals(value(n).trim()))return true;
    for(int i=0;i<Math.min(20,n.getChildCount());i++){
      if(hasText(n.getChild(i),expected,depth+1))return true;
    }
    return false;
  }
  private static AccessibilityNodeInfo menuItem(AccessibilityNodeInfo root,String... labels){
    return menuAt(root,0,labels);
  }
  private static AccessibilityNodeInfo menuAt(AccessibilityNodeInfo n,int depth,String[] labels){
    if(n==null||depth>9||n.isPassword()||n.isEditable())return null;
    if(n.isClickable()&&n.isEnabled()&&n.isVisibleToUser()&&n.getChildCount()<=4){
      for(String label:labels)if(exact(n,label))return n;
    }
    for(int i=0;i<Math.min(18,n.getChildCount());i++){
      AccessibilityNodeInfo row=menuAt(n.getChild(i),depth+1,labels);
      if(row!=null)return row;
    }
    return null;
  }
  private static final class Threads {
    AccessibilityNodeInfo match;
    int count,seen,visited;
    boolean incomplete;
    void visit(AccessibilityNodeInfo row,String title,int depth){
      if(row==null||!row.isVisibleToUser()||count>1||incomplete)return;
      if(++visited>360||depth>14){incomplete=true;return;}
      String id=row.getViewIdResourceName();
      if("thread_item".equals(id)||(ID+"thread_item").equals(id)){
        seen++;
        if(exact(row,title)){count++;match=row;}
        return;
      }
      int size=row.getChildCount();
      if(size>70){incomplete=true;return;}
      for(int i=0;i<size;i++)visit(row.getChild(i),title,depth+1);
    }
  }
  private static Threads matchingThreads(AccessibilityNodeInfo drawer,String title){
    Threads rows=new Threads();rows.visit(drawer,title,0);
    surface="state=drawer visible="+rows.seen+" matches="+rows.count+" incomplete="+rows.incomplete;
    return rows;
  }
  private static AccessibilityNodeInfo scrollList(AccessibilityNodeInfo node,int depth){
    if(node==null||depth>7||!node.isVisibleToUser())return null;
    if(node.isScrollable())return node;
    for(int i=0;i<Math.min(10,node.getChildCount());i++){
      AccessibilityNodeInfo s=scrollList(node.getChild(i),depth+1);if(s!=null)return s;
    }
    return null;
  }
  private static boolean hasReceipt(Job j,AccessibilityNodeInfo root){
    if(j.book==null||j.book.previous.isEmpty())return false;
    List<AccessibilityNodeInfo> all=nodes(one(root,LIST),ASK);
    return !all.isEmpty()&&j.book.matches(value(all.get(all.size()-1)));
  }
  private void step(Job j,String key){
    j.stage=key;j.stageAt=SystemClock.elapsedRealtime();phase=key;daily=key;
  }
  private boolean click(Job j,AccessibilityNodeInfo node){
    return node!=null&&current.get()==j&&active==this&&unlocked(this)&&node.isVisibleToUser()&&node.isEnabled()
      &&HOST.contentEquals(node.getPackageName())&&node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
  }
  private void finishNaming(Job j,boolean success){
    if(success){j.book.named=true;named++;daily="named";}
    else daily="failed_"+j.stage;
    end(j,success||!j.book.sync?"ok":"title_failed",j.finishedText);
  }
  private void completed(Job j,AccessibilityNodeInfo root,String answer){
    if(j.book==null){end(j,"ok",answer);return;}
    j.finishedText=answer;
    if(j.book.named||exact(toolbar(root),j.book.title)){
      j.book.named=true;daily="same_day";end(j,"ok",answer);return;
    }
    // Never retitle another conversation or override an existing user draft.
    if(j.book.sync&&!sameThread(j,root)){
      end(j,j.book.sync?"today_missing":"ok",answer);return;
    }
    AccessibilityNodeInfo edit=editor(root);
    AccessibilityNodeInfo more=button(toolbar(root),0,"(?i)更多選項|更多选项|More options");
    if(edit==null||!empty(edit)||!click(j,more)){
      daily="no_menu";end(j,j.book.sync?"title_failed":"ok",answer);return;
    }
    j.naming=true;step(j,"menu");
  }
  private void navigate(Job j,AccessibilityNodeInfo root,long now){
    if(now-j.stageAt>5500){
      if(j.naming)finishNaming(j,j.titleVerified);
      else{daily="not_found";end(j,"today_missing","");}
      return;
    }
    if(root==null)return;
    if(!HOST.contentEquals(root.getPackageName()==null?"":root.getPackageName())){
      end(j,"left","");return;
    }
    if(now<j.tryAgain)return;
    if("closing_title".equals(j.stage)){
      // Gemini keeps the drawer mounted briefly after the close action. An
      // immediate follow-up must not treat that animation as another restore.
      if(now-j.stageAt<350||one(root,"assistant_robin_side_nav_host_drawer_container")!=null||!valid(root))return;
      finishNaming(j,j.titleVerified);return;
    }
    if("drawer".equals(j.stage)||"confirm_drawer".equals(j.stage)){
      AccessibilityNodeInfo drawer=one(root,"assistant_robin_side_nav_host_drawer_container");
      if(drawer==null){
        surface="state=waiting_sidebar";
        if(!j.naming&&!j.book.sync&&now-j.stageAt>=420&&valid(root)&&
            sameThread(j,root)){
          // The prompt is still in the original thread. No click and no resend.
          j.stage="";daily="same_day";surface="state=verified_after_close";phase="continuing";
        }
        return;
      }
      Threads rows=matchingThreads(drawer,j.book.title);
      AccessibilityNodeInfo row=!rows.incomplete&&rows.count==1&&rows.match.isEnabled()&&rows.match.isClickable()?rows.match:null;
      if(j.naming){
        if(row==null&&now-j.stageAt<2350)return;
        boolean shut=click(j,button(drawer,0,"(?i)關閉側欄|关闭侧栏|Close sidebar"));
        if(shut){j.titleVerified=row!=null;step(j,"closing_title");}
        return;
      }
      if(row!=null&&click(j,row)){j.picked=true;surface="state=chosen";step(j,"returning");return;}
      if(rows.count>1||rows.incomplete){
        if(now-j.stageAt<850)return;
        click(j,button(drawer,0,"(?i)關閉側欄|关闭侧栏|Close sidebar"));
        daily="ambiguous";end(j,"today_missing","");return;
      }
      if(now-j.stageAt<950)return;
      AccessibilityNodeInfo list=scrollList(drawer,0);
      if(list!=null&&j.pages++<3&&list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)){
        j.tryAgain=now+520;return;
      }
      click(j,button(drawer,0,"(?i)關閉側欄|关闭侧栏|Close sidebar"));
      daily="not_found";end(j,"today_missing","");return;
    }
    if("returning".equals(j.stage)){
      if(!valid(root)){
        surface="state=loading_chat visible="+nodes(root,"assistant_robin_conversation_container").size();return;
      }
      if(one(root,"assistant_robin_side_nav_host_drawer_container")!=null){surface="state=closing_sidebar";return;}
      if(nodes(one(root,LIST),ASK).isEmpty()){surface="state=waiting_for_turn list="+(one(root,LIST)!=null);return;}
      if(!sameThread(j,root)){surface="state=receipt_mismatch";return;}
      surface="state=verified";
      j.book.named=true;
      restored++;j.stage="";daily="restored";phase="continuing";j.waitReason="today_missing";return;
    }
    if("menu".equals(j.stage)){
      if(valid(root))return;
      AccessibilityNodeInfo rename=menuItem(root,"重新命名","重新命名對話","重命名","Rename");
      if(click(j,rename))step(j,"title");return;
    }
    if("title".equals(j.stage)||"save".equals(j.stage)){
      AccessibilityNodeInfo edit=one(root,"assistant_robin_threads_rename_dialog_edit_text");
      if(edit==null||!edit.isEnabled()||!edit.isVisibleToUser()||!edit.isEditable()||edit.isPassword())return;
      List<AccessibilityNodeInfo> ok=root.findAccessibilityNodeInfosByViewId("android:id/button1");
      if(ok.size()!=1||!value(ok.get(0)).matches("(?i)重新命名|重命名|Rename|儲存|Save"))return;
      if("title".equals(j.stage)){
        if(j.book.title.equals(value(edit))){
          List<AccessibilityNodeInfo> cancel=root.findAccessibilityNodeInfosByViewId("android:id/button2");
          if(cancel.size()==1&&value(cancel.get(0)).matches("(?i)取消|Cancel")&&click(j,cancel.get(0)))finishNaming(j,true);
          return;
        }
        Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,j.book.title);
        if(current.get()==j&&unlocked(this)&&edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b))step(j,"save");
      }else if(j.book.title.equals(value(edit))&&click(j,ok.get(0)))step(j,"verify_title");
      return;
    }
    if("verify_title".equals(j.stage)&&valid(root)){
      if(exact(toolbar(root),j.book.title)){finishNaming(j,true);return;}
      if(now-j.stageAt>420&&click(j,button(toolbar(root),0,"(?i)開啟側欄|打开侧栏|Open sidebar|Open navigation drawer")))step(j,"confirm_drawer");
    }
  }
  private boolean sameThread(Job j,AccessibilityNodeInfo root){
    boolean receipt=hasReceipt(j,root);
    if(j.book!=null&&j.book.receiptOnly)return receipt;
    Talk.Pair last=j.memory.last();
    if(last==null||j.memory.fresh())return receipt;
    Answer a=following(root,normal(last.question),true);
    if(a.matches==0||a.different||a.text.isEmpty())return receipt;
    // A recent short prompt can be identical in two different chats. Compare
    // a completed plain answer too. Live cards can legitimately change.
    if(a.thinking)return false;
    if((a.rich||a.mounted)&&receipt)return true;
    if(!a.ready&&!inputIdle(root))return receipt;
    return normal(Talk.prose(a.text,true)).equals(normal(Talk.prose(last.answer,true)));
  }
  // On recent Pixels the input can be editable, even with a full answer on
  // screen, while the send button is still the Stop action. Never tap Stop.
  private static boolean generating(AccessibilityNodeInfo root){
    return !nodes(root,"assistant_robin_stop_icon_button_compose").isEmpty()||
      !nodes(root,"assistant_robin_input_stop_button_compose").isEmpty()||
      !nodes(root,"assistant_robin_input_cancel_button_compose").isEmpty();
  }
  private static boolean inputIdle(AccessibilityNodeInfo root){
    AccessibilityNodeInfo edit=editor(root);
    return edit!=null&&edit.isEnabled()&&edit.isEditable()&&edit.isVisibleToUser()&&empty(edit)&&
      nodes(root,SEND).isEmpty()&&!generating(root);
  }
  private boolean sendSurface(Job j,AccessibilityNodeInfo root){
    if(!nodes(root,"assistant_robin_side_nav_host_drawer_container").isEmpty())return false;
    return j.opened?nodes(one(root,LIST),ASK).isEmpty():sameThread(j,root);
  }
  private static AccessibilityNodeInfo sendButton(AccessibilityNodeInfo root){
    return button(one(root,SEND),0,"(?i)傳送|傳送訊息|傳送提示|送出|发送|Send( message| prompt)?");
  }
  private void openGemini(Job j){
    if(current.get()!=j||j.launchedApp)return;
    j.launchedApp=true;
    try{
      Intent i=getPackageManager().getLaunchIntentForPackage(GEMINI);
      if(i==null||i.getComponent()==null||!GEMINI.equals(i.getComponent().getPackageName())){end(j,"missing","");return;}
      startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));phase="opening";
    }catch(RuntimeException ignored){end(j,"missing","");}
  }
  private void compose(Job j,AccessibilityNodeInfo root,AccessibilityNodeInfo edit){
    if(edit==null||!edit.isVisibleToUser()||!edit.isEnabled()||!edit.isEditable()||edit.isPassword()){
      j.waitReason="editor";return;
    }
    if(!empty(edit)){end(j,"draft","");return;}
    boolean blank=(one(root,"assistant_robin_zero_state_content_sheet")!=null||
                    one(root,"assistant_robin_zero_state_input_frame_layout")!=null)&&nodes(one(root,LIST),ASK).isEmpty();
    boolean same=!blank&&!j.newTapped&&sameThread(j,root);
    if(j.book!=null){
      if(j.book.resume){
        // A verified, foreground thread may not have acquired a name yet
        // (e.g. the first reply was interrupted). Repair that thread in place.
        if(!same||j.book.sync&&j.book.named&&!j.picked){
          j.waitReason="today_missing";
          if(j.picked||SystemClock.elapsedRealtime()-j.start<1300)return;
          if(!j.book.named&&!j.book.sync&&j.memory.last()==null){daily="no_title";end(j,"today_missing","");return;}
          AccessibilityNodeInfo sidebar=button(toolbar(root),0,"(?i)開啟側欄|打开侧栏|Open sidebar|Open navigation drawer");
          if(click(j,sidebar))step(j,"drawer");
          return;
        }
        if(j.book.sync){completed(j,root,"");return;}
        daily=j.picked?"reopened":"same_day";
      }else{
        if(j.book.sync){end(j,"no_today","");return;}
        same=false;daily="new_day";
      }
    }
    if(!same&&!blank){
      j.waitReason="no_new_chat";
      if(j.newTapped)return;
      // Use only the dedicated New chat button to start a different part.
      AccessibilityNodeInfo fresh=button(one(root,"assistant_robin_chat_compose_toolbar"),0,
         "(?i)新對話|新增對話|開啟新對話|新对话|New chat");
      if(fresh==null)return;
      if(!edit.refresh()||!empty(edit)||!unlocked(this)||current.get()!=j)return;
      j.newTapped=true;phase="new_chat";
      if(!fresh.performAction(AccessibilityNodeInfo.ACTION_CLICK))end(j,"no_new_chat","");
      return;
    }
    if(current.get()!=j||!unlocked(this)||!edit.refresh()||!empty(edit))return;
    j.opened=!same;j.sent=same?j.question:j.memory.prompt(j.question,false);
    j.window=root.getWindowId();
    Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,j.sent);
    if(!edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b)){end(j,"editor","");return;}
    j.fieldTouched=true;phase="composing";j.waitReason="not_sent";
    if(same)continued++;else launched++;
  }
  private void advance(Job j){
    long now=SystemClock.elapsedRealtime(),age=now-j.start;
    if(active!=this||current.get()!=j)return;
    if("confirm".equals(phase)&&age>51000){end(j,"confirm","");return;}
    if(age>Talk.REPLY_MS){
      boolean partial=j.anchored&&unlocked(this)&&!j.preview.isEmpty()&&j.preview.equals(j.candidate)&&now-j.stable>=3000;
      end(j,partial?"partial":"timeout",partial?j.preview:"");return;
    }
    if(!unlocked(this)){end(j,"locked","");return;}
    AccessibilityNodeInfo root=getRootInActiveWindow();
    if(!j.stage.isEmpty()){navigate(j,root,now);return;}
    boolean isHost=root!=null&&root.getPackageName()!=null&&HOST.contentEquals(root.getPackageName());
    if(!j.fieldTouched&&!j.newTapped&&j.book!=null&&j.book.resume&&!j.picked&&isHost&&
        (j.book.named||j.book.sync||j.memory.last()!=null)&&one(root,"assistant_robin_main_activity")!=null){
      AccessibilityNodeInfo drawer=one(root,"assistant_robin_side_nav_host_drawer_container");
      if(drawer!=null&&drawer.isVisibleToUser()&&(!valid(root)||scrollList(drawer,0)!=null)){
        step(j,"drawer");return;
      }
    }
    if(!valid(root)){
      surface="state="+(root==null?"waiting_window":isHost?"waiting_chat visible="+nodes(root,"assistant_robin_conversation_container").size():"waiting_google");
      j.preview="";j.cardAt=0;
      if(j.fieldTouched&&!j.clicked){end(j,"before_send","");return;}
      if(!j.launchedApp&&!j.fieldTouched&&!j.newTapped){openGemini(j);return;}
      boolean google=root!=null&&root.getPackageName()!=null&&HOST.contentEquals(root.getPackageName());
      if(google&&j.clicked){
        // Display-only pause for a Gemini confirmation. Never inspect or approve a dialog.
        phase="confirm";return;
      }
      if(j.fieldTouched||j.newTapped){
        if(j.awayAt==0)j.awayAt=now;
        if(root!=null&&!google||now-j.awayAt>1800)end(j,j.clicked?"left":"before_send","");
      }else if(age>9500)end(j,"open_failed","");
      return;
    }
    j.awayAt=0;
    AccessibilityNodeInfo edit=editor(root);
    if(j.sent.isEmpty()){
      surface="state=chat editor="+(edit!=null)+" named="+(j.book!=null&&j.book.named)+" picked="+j.picked+
        " history="+(one(root,LIST)!=null)+" prompt="+(!nodes(one(root,LIST),ASK).isEmpty());
      if(age>16000){end(j,j.waitReason,"");return;}
      if(generating(root)){j.waitReason="generating";phase="waiting_for_input";return;}
      if(edit==null&&j.book!=null&&j.book.sync&&j.book.named&&j.book.resume&&
          sameThread(j,root)){
        // A read-only recovery requires a verified receipt, not a writable editor.
        surface="state=read_only_verified";completed(j,root,"");return;
      }
      compose(j,root,edit);return;
    }
    if(j.window!=-1&&root.getWindowId()!=j.window){end(j,j.clicked?"changed":"before_send","");return;}
    if(!j.clicked){
      if(age>17500){end(j,"not_sent","");return;}
      // Android can expose the outgoing activity and its enabled Send button
      // for a few frames after the user switches apps. Require consecutive
      // observations of the same editable draft and conversation before tapping.
      long since=j.sendReadyAt;
      j.sendReadyAt=0;
      if(!usable(edit))return;
      if(!value(edit).equals(j.sent)){
        if(since!=0||!empty(edit)&&age>2500)end(j,"draft","");
        return;
      }
      // Re-check the conversation, not just the activity. A drawer selection
      // can reuse the same window and keep the text already in the composer.
      if(generating(root))return;
      if(!sendSurface(j,root)){end(j,"before_send","");return;}
      if(sendButton(root)==null)return;
      if(since==0||now-since<320){
        j.sendReadyAt=since==0?SystemClock.elapsedRealtime():since;
        return;
      }
      AccessibilityNodeInfo activeRoot=getRootInActiveWindow();
      if(!valid(activeRoot)||activeRoot.getWindowId()!=j.window||!sendSurface(j,activeRoot)){
        end(j,"before_send","");return;
      }
      j.before=following(activeRoot,normal(j.sent),false);
      AccessibilityNodeInfo send=sendButton(activeRoot),draft=editor(activeRoot);
      if(send==null||generating(activeRoot)||!usable(draft)||!draft.refresh()||!usable(draft)||!value(draft).equals(j.sent))return;
      j.clicked=true;j.clickAt=SystemClock.elapsedRealtime();phase="sending";
      if(!click(j,send)){end(j,"not_sent","");return;}
      j.submitted=true;submitted++;
      if(j.timing!=null)j.timing.submitted();
      return;
    }
    if(edit!=null&&!empty(edit)&&!value(edit).equals(j.sent)){end(j,"changed","");return;}
    Answer a=following(root,normal(j.sent),false);
    if(!j.anchored){
      if(a.different||a.matches==0)return;
      Answer old=j.before;
      if(old!=null&&old.matches>0){
        // The same spoken sentence can recur. A cached result (with or without
        // a Copy toolbar) must not count as the next turn. Allow fast replies
        // when a new prompt row was appended between inspections.
        boolean appended=old.row>=0&&a.row>old.row||a.position>old.position;
        boolean replaced=a.anchor!=null&&!a.anchor.equals(old.anchor);
        boolean started=!a.ready&&(a.thinking||a.text.isEmpty()||!a.text.equals(old.text));
        if(!started&&!(appended&&replaced))return;
      }
      j.before=null;j.anchored=true;phase="reading";
    }
    if(a.different){end(j,"changed","");return;}
    // The verified reply may contain only a graphic or Compose card. Require the
    // final action row and a quiet composer. Never mine arbitrary card buttons.
    if(a.matches>0&&(a.rich||a.mounted)&&a.ready&&!a.thinking&&!a.hasText&&!j.sawText&&inputIdle(root)){
      if(j.cardAt==0)j.cardAt=now;
      if(now-j.cardAt>=4000){
        j.visualOnly=true;completed(j,root,"");return;
      }
    }else j.cardAt=0;
    if(a.matches==0||a.thinking||a.text.isEmpty()){
      j.preview="";j.candidate="";j.stable=0;
      phase=a.thinking?"thinking":a.rich?"card":"reading";
      return;
    }
    j.sawText=true;phase=a.rich?"rich_text":"reading";
    if(textMs==0)textMs=now-j.start;
    if(j.timing!=null)j.timing.sourceText();
    j.preview=a.text;
    if(!a.text.equals(j.candidate)){j.candidate=a.text;j.stable=now;return;}
    long stable=now-j.stable;
    if(generating(root)){phase="finishing";return;}
    // A rich result can finish without the Copy toolbar ever becoming visible.
    // Preserve the exact question match and require an idle composer + complete text.
    if((a.ready&&stable>=430&&now-j.clickAt>=650)||
       (stable>=2100&&(a.rich||Talk.completeLine(j.candidate)||stable>=4500)&&inputIdle(root)))completed(j,root,j.candidate);
  }
  private void check(){
    Job j=current.get();
    if(j==null||active!=this)return;
    try{advance(j);}catch(RuntimeException ignored){end(j,"surface","");}
    if(current.get()==j)main.postDelayed(inspect,"thinking".equals(phase)?450:j.clicked?250:180);
  }
}
