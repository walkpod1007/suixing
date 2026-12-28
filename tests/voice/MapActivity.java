package com.dog3c.fieldtest;
import android.app.Activity;
import android.os.Bundle;
import android.net.Uri;
import android.widget.TextView;

/* Emulator only. Verifies the structured handoff without sending a real location. */
public final class MapActivity extends Activity {
  @Override public void onCreate(Bundle b){
    super.onCreate(b);
    if(!"ranchu".equals(android.os.Build.HARDWARE)){finish();return;}
    int demo=getIntent().getIntExtra("demo_notice",0);
    if(demo==9||(demo>=1&&demo<=6)){
      android.app.NotificationManager nm=getSystemService(android.app.NotificationManager.class);
      if(demo==9)nm.cancelAll();
      else{
        nm.createNotificationChannel(new android.app.NotificationChannel("synthetic","Synthetic fixture",android.app.NotificationManager.IMPORTANCE_DEFAULT));
        android.app.Notification n=new android.app.Notification.Builder(this,"synthetic")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("範例行程").setContentText(demo==4?"驗證碼 123456":"下午碰面")
            .setVisibility(demo==5?android.app.Notification.VISIBILITY_PRIVATE:android.app.Notification.VISIBILITY_PUBLIC)
            .setOngoing(demo==6).build();
        nm.notify(100+demo,n);
      }
      finish();return;
    }
    Uri u=getIntent().getData();
    boolean good=u!=null&&"https".equals(u.getScheme())&&"www.google.com".equals(u.getHost())&&"/maps/dir/".equals(u.getPath())
      &&"1".equals(u.getQueryParameter("api"))&&"navigate".equals(u.getQueryParameter("dir_action"))
      &&"walking".equals(u.getQueryParameter("travelmode"))&&"台北車站".equals(u.getQueryParameter("destination"));
    TextView text=new TextView(this);text.setText(good?"PASS walking navigation":"FAIL route");
    text.setTextSize(24);text.setGravity(17);setContentView(text);
    android.util.Log.i("FieldFixture",good?"PASS walking navigation":"FAIL route");
  }
}
