package com.dog3c.fieldtest;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

/** Offline receiver in the emulator only, with no network or storage permissions. */
public final class ComposeFixture extends Activity {
  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    Intent data=getIntent();
    String text=data.getStringExtra(Intent.EXTRA_TEXT);
    boolean ok=Intent.ACTION_SEND.equals(data.getAction())&&"text/plain".equals(data.getType())&&
      !data.hasExtra(Intent.EXTRA_STREAM)&&data.getData()==null&&data.getSelector()==null&&
      text!=null&&text.contains("繁體中文整理")&&text.contains("逐字稿\n")&&
      !text.endsWith("逐字稿\n")&&!text.contains("在台北車站集合")&&!text.contains("導航到公園");
    if(data.getClipData()!=null)for(int i=0;i<data.getClipData().getItemCount();i++)
      ok&=data.getClipData().getItemAt(i).getUri()==null&&data.getClipData().getItemAt(i).getIntent()==null;
    TextView result=new TextView(this);result.setText(ok?"Fixture received one text draft":"Unexpected attachment or text");
    setContentView(result);
  }
}
