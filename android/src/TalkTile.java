package com.dog3c.field;

import android.app.*;
import android.content.*;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.*;
import android.widget.Toast;

/** System Quick Settings entry. A tap is required for every new conversation.
 * Android never starts the phone microphone here. Spare owns the native session. */
public final class TalkTile extends TileService {
  static String problem(Context c){
    if(!LensAccess.unlocked(c))return "請解鎖 Pixel 再點一次";
    if(!Assistant.nativeMode(c))return "請先在隨行切回 Pixel 的 Gemini";
    if(!LinkService.live())return "請先在隨行連接眼鏡";
    if(!LensAccess.connected())return "請先設定 Gemini 文字顯示";
    if(Gemini.busy()||LinkService.busy)return "請等目前的回答完成";
    if(GlassPad.active()||CaptureService.active()!=null||Interpretation.active()||Interpretation.prepared())
      return "請先結束錄音、筆記或翻譯";
    return "";
  }
  static String start(Context c){
    String reason=problem(c);
    if(!reason.isEmpty())return reason;
    String status=LinkService.requestGlassesMic();
    return "queued".equals(status)?"看到眼鏡提示後請說話":"wait".equals(status)?"請稍候 10 秒再試":"請重新連接眼鏡";
  }
  static void request(Activity a){
    if(Build.VERSION.SDK_INT>=33){
      try{
        a.getSystemService(StatusBarManager.class).requestAddTileService(
          new ComponentName(a,TalkTile.class),"隨行對話",Icon.createWithResource(a,R.drawable.glasses),
          a.getMainExecutor(),r->{
            if(a.isDestroyed())return;
            boolean set=r==StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED||r==StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED;
            Toast.makeText(a,set?"已加入快速設定，下拉點「隨行對話」即可":"可在快速設定的編輯頁加入「隨行對話」",Toast.LENGTH_LONG).show();
          });
        return;
      }catch(RuntimeException unavailable){/* Manual setup is supported on older Android builds. */}
    }
    Toast.makeText(a,"下拉快速設定，按編輯，加入「隨行對話」",Toast.LENGTH_LONG).show();
  }
  @Override public void onStartListening(){
    super.onStartListening();
    Tile tile=getQsTile();if(tile==null)return;
    tile.setState(Tile.STATE_INACTIVE);
    tile.setLabel("隨行對話");tile.setContentDescription("隨行對話，點一下使用眼鏡收音");
    if(Build.VERSION.SDK_INT>=29)tile.setSubtitle(LinkService.live()?"眼鏡收音":"尚未連線");
    tile.updateTile();
  }
  @Override public void onClick(){
    super.onClick();
    if(isLocked()){Toast.makeText(this,"請解鎖 Pixel 再點一次",Toast.LENGTH_SHORT).show();return;}
    Toast.makeText(this,start(this),Toast.LENGTH_SHORT).show();
  }
}
