package com.dog3c.field;

import java.io.*;
import java.text.Normalizer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** Runtime word-piece segmentation for the two packaged Marian models.
 * The Japanese dictionary is BPE; English uses a unigram lattice. */
final class WordPieces {
  static final int SIZE=65001,EOS=0,UNK=1;
  static final class Piece {
    final int id;final float score;
    Piece(int id,float score){this.id=id;this.score=score;}
  }
  final HashMap<String,Piece> lex=new HashMap<>(88000);
  final String[] byID=new String[SIZE];
  final boolean bpe;
  private float fallback=0;
  private int longest=0;
  private static final Pattern SPACE=Pattern.compile("[\\s\\p{Z}\\u200B\\uFEFF]+");
  WordPieces(InputStream input)throws IOException {
    try(DataInputStream in=new DataInputStream(new BufferedInputStream(input,65536))){
      if(in.readInt()!=0x464d5431)throw new IOException("vocabulary");
      bpe=in.readInt()==1;
      byte[] data=new byte[512];
      for(int i=0;i<SIZE;i++){
        int n=in.readUnsignedShort();float score=in.readFloat();
        if(n>data.length||n==0)throw new IOException("token");
        in.readFully(data,0,n);
        String s=new String(data,0,n,StandardCharsets.UTF_8);byID[i]=s;
        if(score>-1000000f){lex.put(s,new Piece(i,score));fallback=Math.min(fallback,score);longest=Math.max(longest,s.length());}
      }
    }
    fallback-=10;
    if(!"</s>".equals(byID[0])||!"<unk>".equals(byID[1])||!lex.containsKey("▁")||longest>100)throw new IOException("invalid");
  }
  int[] encode(String raw){
    String clean=SPACE.matcher(Normalizer.normalize(raw,Normalizer.Form.NFKC)).replaceAll(" ").trim();
    if(clean.length()>512||clean.isEmpty())return new int[0];
    String sentence="▁"+clean.replace(' ','▁');
    List<Integer> seq=bpe?merge(sentence):best(sentence);
    int[] ids=new int[seq.size()+1];int n=0;
    for(int i:seq)if(i!=UNK||n==0||ids[n-1]!=UNK)ids[n++]=i;
    ids[n++]=EOS;
    return Arrays.copyOf(ids,n);
  }
  private List<Integer> merge(String text){
    ArrayList<String> symbols=new ArrayList<>();
    for(int i=0;i<text.length();){
      int k=i+Character.charCount(text.codePointAt(i));symbols.add(text.substring(i,k));i=k;
    }
    for(;;){
      float high=-Float.MAX_VALUE;int index=-1;
      for(int i=0;i+1<symbols.size();i++){
        String l=symbols.get(i),r=symbols.get(i+1);
        if(l.length()+r.length()>longest)continue;
        Piece candidate=lex.get(l+r);
        if(candidate!=null&&candidate.score>high){index=i;high=candidate.score;}
      }
      if(index<0)break;
      symbols.set(index,symbols.get(index)+symbols.remove(index+1));
    }
    ArrayList<Integer> result=new ArrayList<>();
    for(String k:symbols){Piece p=lex.get(k);result.add(p==null?UNK:p.id);}
    return result;
  }
  private List<Integer> best(String s){
    int end=s.length();
    float[] scores=new float[end+1];Arrays.fill(scores,Float.NEGATIVE_INFINITY);scores[0]=0;
    int[] left=new int[end+1],piece=new int[end+1];
    for(int i=0;i<end;i++){
      if(scores[i]==Float.NEGATIVE_INFINITY)continue;
      int next=i+Character.charCount(s.codePointAt(i));
      for(int j=next;j<=Math.min(i+longest,end);j++){
        if(j<end&&Character.isLowSurrogate(s.charAt(j)))continue;
        Piece p=lex.get(s.substring(i,j));
        if(p==null&&j!=next)continue;
        float score=scores[i]+(p==null?fallback:p.score);
        if(score>scores[j]){scores[j]=score;left[j]=i;piece[j]=p==null?UNK:p.id;}
      }
    }
    LinkedList<Integer> result=new LinkedList<>();
    for(int j=end;j>0;j=left[j])result.addFirst(piece[j]);
    return result;
  }
  String decode(int[] ids){
    if(ids==null)return "";
    StringBuilder text=new StringBuilder();
    for(int id:ids){
      if(id<=0||id>=SIZE-1)break;
      text.append(id==UNK?"□":byID[id]);
    }
    return text.toString().replace('▁',' ').trim();
  }
}
