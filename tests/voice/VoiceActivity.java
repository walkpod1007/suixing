package com.dog3c.fieldtest;
import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.speech.RecognizerIntent;
import java.util.ArrayList;
public class VoiceActivity extends Activity {
  public void onCreate(Bundle b){
    super.onCreate(b);
    ArrayList<String> text=new ArrayList<>();
    if(!"ranchu".equals(android.os.Build.HARDWARE)){finish();return;}
    text.add("明天下午兩點，帶腳架去車站。");
    setResult(RESULT_OK,new Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS,text));
    finish();
  }
}
