package com.dog3c.field;
import java.io.*;
import java.util.*;
import java.util.zip.ZipFile;
import java.nio.charset.StandardCharsets;
public final class TextModelTest {
  public static void main(String[] arg)throws Exception{
    try(ZipFile apk=new ZipFile(arg[0])){
      for(String language:new String[]{"ja","en"}){
        try(InputStream lex=apk.getInputStream(apk.getEntry("assets/interpreter/"+language+"/vocab.bin"));
            BufferedReader ref=new BufferedReader(new InputStreamReader(new FileInputStream(new File(arg[1],language+".tsv")),StandardCharsets.UTF_8))){
          check(new WordPieces(lex),ref,language);
        }
      }
    }
  }
  static void check(WordPieces x,BufferedReader r,String language)throws IOException{
      String line;int n=0;
      while((line=r.readLine())!=null){
        String[] a=line.split("\t");
        String got=Arrays.toString(x.encode(a[0]));
        if(!got.equals(a[1]))throw new AssertionError(a[0]+" "+got+" vs "+a[1]);
        n++;
      }
      if(n!=15)throw new AssertionError(language+" reference count");
      System.out.println(language+" "+n+" SentencePiece reference tokenizations passed");
  }
}
