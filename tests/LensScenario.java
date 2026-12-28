package com.dog3c.field;

import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Optional local renderer check. Only these constants can be written to the scenario. */
public final class LensScenario {
  public static void main(String[] args)throws Exception{
    if(args.length!=1)throw new IllegalArgumentException("Destination file required");
    String example=String.join("\n",
      "一二三四五六七八九十一二三四五六七八九終",
      "01234567890123456789012345678!",
      "ABCDEFGHIJKLMNOPQRSTUVXYZ1234!",
      "xxxxxxxxxxxxxxxxxxxxxxxxxxxxx!",
      "00000000000000000000000000000!",
      "HHHHHHHHHHHHHHHHHHHHHHHHHHHHH!",
      "WWWWWWWWWWWWWW!",
      "我想請問明天札幌有下雪的機會嗎",
      "漢字一二三四五六七八九十甲乙丙",
      "bbbbbbbbbbbbbbbbbbbbbbbbbbbbb!",
      "現在從東京搭火車到札幌要幾小時",
      "請只用台灣的繁體中文簡短地回答",
      "經過中山北路然後向右轉進入民權東路二段",
      "我剛才說的那個地方今天還會繼續下雪嗎？",
      "腳踏車停放在這裡的時候要先記得上鎖。",
      "11111111111111111111111111111111111!",
      "MMWMWMWMWMWMWMWMWMWM!",
      "01234567890123456789012345678901234!");
    LensReader.Turn t=new LensReader.Turn("92","測試各種文字");
    t.complete(example,false);
    int start=t.view(0,true).getInt("ans"),last=t.view(0,true).getInt("end");
    StringBuilder seen=new StringBuilder();
    StringBuilder sc=new StringBuilder("connect 1\nopen\ntick 120\n");
    for(int n=start;n<=last;n++){
      JSONObject data=t.view(n,true);
      if(n!=start)sc.append("crown 1\ntick 1400\n");
      int ticket=n==start?1:((n-start)%2)*1000000000+920000+n+1;
      JSONObject packet=new JSONObject(AgentServer.flat(data.toString(),Integer.toString(ticket),true));
      sc.append("reply tag=").append(packet.getString("tag"))
        .append(" info=").append(packet.getString("info"));
      for(int i=0;i<5;i++){
        String line=packet.getString("r"+i).trim();
        sc.append(" r").append(i).append("=").append(line);seen.append(line);
      }
      sc.append("\ntick 220\nshot page").append(n).append("\n");
    }
    if(!seen.toString().equals(example.replace("\n","")))throw new AssertionError("Missing text");
    sc.append("close\n");Files.write(Paths.get(args[0]),sc.toString().getBytes(StandardCharsets.UTF_8));
    System.out.println("Verified "+(last-start+1)+" frames before simulator");
  }
}
