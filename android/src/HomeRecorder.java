package com.dog3c.field;

import android.app.*;
import android.content.Intent;
import android.view.*;
import android.widget.*;
import static com.dog3c.field.MainActivity.*;

/** Explicit, local start and stop. Never starts on resume, on a voice command or on reconnect. */
final class HomeRecorder {
  private static final String ACK="movie.alpha.albumNotice.v1";
  private final MainActivity host;
  private final LinearLayout bar;
  private final TextView button,detail;
  private final Runnable tick=this::refresh;
  private boolean wasLive;
  HomeRecorder(MainActivity h){
    host=h;bar=h.box(false);h.add(h.page,bar,9);
    LinearLayout controls=h.box(true);h.add(bar,controls,0);
    button=h.button("開始透明錄影",MINT,SEA,this::toggle);
    h.cell(controls,button,1.55f,49,0);
    TextView movies=h.button("我的影片",INK,PANEL,()->h.startActivity(new Intent(h,FilmActivity.class)));
    movies.setId(R.id.open_movies);
    h.cell(controls,movies,1,49,8);
    detail=h.label("",13,SUB,false);h.add(bar,detail,6);
  }
  static void ask(Activity host,LensFilm.Mode mode,boolean quick,Runnable refresh){
    String note=mode.label+" "+mode.format+(mode.album()?" 將存到相簿的 Movies/隨行，也保留 App 副本。相簿可能依手機設定自動備份。":" 存在隨行內，可自行匯出。");
    if(mode==LensFilm.Mode.ALPHA)note+=" 請用隨行預覽，剪輯時直接疊在實景上。部分相簿無法播放透明影片。";
    Runnable start=()->{
      if(host.isDestroyed()||host.isFinishing())return;
      String why=LensFilm.start(host,mode);
      if(!why.isEmpty())Toast.makeText(host,why,Toast.LENGTH_LONG).show();
      else if(quick)Assistant.prefs(host).edit().putBoolean(ACK,true).apply();
      refresh.run();
    };
    if(quick&&Assistant.prefs(host).getBoolean(ACK,false)){start.run();return;}
    new AlertDialog.Builder(host).setTitle("開始"+mode.label+"錄影？")
      .setMessage(note+"\n\n只重建隨行送出的文字和箭頭。問答、翻譯、路名、筆記和翻看過的內容可能入鏡，請先取得同意。沒有聲音或相機畫面。\n\n最多錄 20 分鐘或 3,600 次更新，影片從第一個畫面開始。鎖定時停止並儲存。"+(quick?"以後按首頁的錄影鍵就會立即開始。":""))
      .setNegativeButton("取消",null)
      .setPositiveButton("開始錄影",(d,w)->host.getWindow().getDecorView().postDelayed(start,240)).show();
  }
  private void toggle(){
    if(!host.resumed||LensFilm.busy)return;
    if(LensFilm.active()){LensFilm.stop();refresh();return;}
    if(!LinkService.running()){host.toast("請先啟動眼鏡連線，再開始錄影");host.change(4);return;}
    ask(host,LensFilm.Mode.ALPHA,true,this::refresh);
  }
  void pause(){button.removeCallbacks(tick);}
  void refresh(){
    pause();if(!host.resumed)return;
    boolean live=LensFilm.active(),busy=LensFilm.busy;
    bar.setVisibility(host.mode==3||live||busy?View.VISIBLE:View.GONE);
    if(wasLive!=live){
      wasLive=live;button.setBackground(host.bg(live?0xff5a2521:SEA,14));
      button.setTextColor(live?0xffffc5bd:MINT);
    }
    button.setText(live?"停止錄影   "+Notebook.clock(LensFilm.elapsed()):busy?"製作影片   "+LensFilm.progress+"%":"開始透明錄影");
    host.enable(button,!busy);
    String hint=live?(LensFilm.size()==0?"等待第一個鏡片畫面，請在眼鏡開啟「隨行」":"●  "+LensFilm.mode().label+"錄影中   ·   "+LensFilm.size()+" 次更新"):
      busy?"處理完成後可在「我的影片」查看":LensFilm.status;
    detail.setText(hint);detail.setVisibility(hint.isEmpty()?View.GONE:View.VISIBLE);
    if(live||busy)button.postDelayed(tick,500);
  }
}
