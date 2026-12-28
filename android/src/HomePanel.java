package com.dog3c.field;

/** Stored values are modes, never intents or commands. A cold start cannot record or transmit. */
final class HomePanel {
  static final int[] DEFAULT={3,2,0,1};
  static final String ORDER="panelSlots",START="panelStart";
  static int[] order(String value){
    if(value==null||!value.matches("[0-3]{4}"))return DEFAULT.clone();
    int seen=0;
    int[] modes=new int[4];
    for(int i=0;i<4;i++){
      int n=value.charAt(i)-'0';
      if((seen&(1<<n))!=0)return DEFAULT.clone();
      seen|=1<<n;modes[i]=n;
    }
    return modes;
  }
  static String move(String value,int index,int delta){
    int[] a=order(value);
    if(index>=0&&index<4&&(delta==-1||delta==1)){
      int j=Math.max(0,Math.min(3,index+delta));
      int m=a[j];a[j]=a[index];a[index]=m;
    }
    return ""+a[0]+a[1]+a[2]+a[3];
  }
  static int initial(int saved){return saved>=0&&saved<=3?saved:3;}
  static int source(int mode){
    for(int i=0;i<4;i++)if(mode==DEFAULT[i])return i;
    return 0;
  }
}
