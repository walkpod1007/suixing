package com.dog3c.field;
import android.content.Context;

/* Offline test double. The real provider is tested separately by the owner on Pixel. */
final class MiniMax {
  private final Model model;
  MiniMax(Model model){this.model=model;}
  String status="ok";
  static final class Failure extends Exception {final String code="fixture";Failure(){super("fixture");}}
  void cancel(){}
  String ask(Context c,String text,String target,ModelStream.Sink sink)throws Failure{
    String s=text.equals("台湾的首都是哪里？")?"台北市。":text.equals("日本的首都是哪里？")?"東京。":
      text.equals("測試選用模型")?model.id:text.equals("請問車站在哪裡？")&&target.equals("日文")?"駅はどこですか？":"測試問答已送達。";
    try{if(sink!=null){sink.delta(s.substring(0,3));sink.delta(s.substring(3));}}
    catch(java.io.IOException e){throw new Failure();}
    return s;
  }
}
