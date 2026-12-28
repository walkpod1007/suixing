/* Android display port for Spare io frontend-v1. Compact single-row phone page.
 * Layout, typography, focus, animation and the click action come from the C
 * launcher. Only the drawing surface and touch translation are Android-specific.
 * Required Notice: Copyright (c) 2026 Technologie Spare inc. (https://spare.cool)
 * https://polyformproject.org/licenses/noncommercial/1.0.0/
 */
#include <jni.h>
#include <stdint.h>
#include <string.h>
#include "fe_pages.h"
#include "fe_state.h"
#include "fe_strings.h"
#include "host_icons.h"

#ifdef FIELD_COMPACT
static const FEGridEntry entries[] = {
  {"Gemini",host_icon_bulb}, {"地圖導航",host_icon_nav},
  {"即時翻譯",host_icon_translate}, {"持續錄音",host_icon_mic}
};
#else
static const FEGridEntry entries[] = FE_S_FIELD_GRID;
#endif
enum { N = sizeof(entries)/sizeof(entries[0]) };
_Static_assert(N==FE_GRID_PER_PAGE && HOST_ICON_BOX==FE_ICON_BOX, "launcher version mismatch");
typedef struct {
  int x,y,w,h,r,gray,alpha,border,stroke,scale,font;
  const char *label;
  const uint8_t *pixels;
} Node;
typedef struct {
  Node nodes[32];
  int count;
  void *target;
  void (*tick)(void *,int32_t);
  uint32_t duration;
} Surface;
static _Thread_local Surface *drawing;

static fp_obj object(fp_obj parent) {
  (void)parent;
  if (drawing->count>=32) return NULL;
  Node *o=&drawing->nodes[drawing->count++];
  o->scale=256;
  return o;
}
static fp_obj label(fp_obj p, unsigned px, fp_weight w) {
  (void)w; Node *o=object(p); if(o)o->font=(int)px;return o;
}
static void rect(fp_obj p,int x,int y,int w,int h){
  Node *o=p;o->x=x;o->y=y;o->w=w;o->h=h;
}
static void radius(fp_obj p,int r){((Node*)p)->r=r;}
static void bg(fp_obj p,uint8_t g,uint8_t a){Node *o=p;o->gray=g;o->alpha=a;}
static void border(fp_obj p,int w,uint8_t g){Node *o=p;o->border=w;o->stroke=g;}
static void gray(fp_obj p,uint8_t g){((Node*)p)->gray=g;}
static void text(fp_obj p,const char *s){((Node*)p)->label=s;}
static void pixels(fp_obj p,const uint8_t *l8,unsigned w,unsigned h){
  if(w==FE_ICON_BOX&&h==FE_ICON_BOX)((Node*)p)->pixels=l8;
}
static void opacity(fp_obj p,uint8_t a){((Node*)p)->alpha=a;}
static void visible(fp_obj p,bool on){if(!on)((Node*)p)->alpha=0;}
static void scale(fp_obj p,int q){((Node*)p)->scale=q;}
static void animate(void *v,void (*exec)(void *,int32_t),uint32_t ms){
  drawing->target=v;drawing->tick=exec;drawing->duration=ms;
}
static void destroy(fp_obj p){(void)p;} // frame-local arena
static const fp_display port={.obj=object,.label=label,.canvas=object,.pos_size=rect,
  .radius=radius,.bg=bg,.border=border,.text_gray=gray,.text=text,.canvas_buf=pixels,
  .opa=opacity,.visible=visible,.scale=scale,.anim=animate,.destroy=destroy};

#define J(name) Java_com_dog3c_field_Launcher_##name
JNIEXPORT jint JNICALL J(frame)(JNIEnv *env,jclass clazz,jint from,jint to,jint ms,jintArray values){
  (void)clazz;
  if(from<0||from>=N||to<0||to>=N||(*env)->GetArrayLength(env,values)<9+N*13)return 0;
  Surface surface={0};
  FEAppsView view={0};
  drawing=&surface;
  if(!fe_apps_build(&port,NULL,&view,entries,N,from)){drawing=NULL;return 0;}
  fe_apps_focus(&view,to);
  if(surface.tick)surface.tick(surface.target,ms);
  Node *b=view.bubble.obj;
  jint data[9+N*13]={b->x,b->y,b->w,b->h,b->r,b->gray,b->alpha,b->border,b->stroke};
  for(int i=0;i<N;i++){
    Node *ic=view.pane[view.cur].icon[i], *tx=view.pane[view.cur].label[i];
    jint slot[]={ic->x,ic->y,ic->w,ic->h,ic->alpha,ic->scale,
                 tx->x,tx->y,tx->w,tx->h,tx->gray,tx->font,ic->pixels!=NULL};
    memcpy(&data[9+13*i],slot,sizeof(slot));
  }
  (*env)->SetIntArrayRegion(env,values,0,9+N*13,data);
  fe_apps_free(&view);drawing=NULL;return (jint)surface.duration;
}
JNIEXPORT jstring JNICALL J(title)(JNIEnv *env,jclass cls,jint i){
  (void)cls;return (*env)->NewStringUTF(env,i<0||i>=N?"":entries[i].label);
}
JNIEXPORT jbyteArray JNICALL J(icon)(JNIEnv *env,jclass cls,jint i){
  (void)cls;if(i<0||i>=N)return NULL;
  const int size=FE_ICON_BOX*FE_ICON_BOX;
  jbyteArray a=(*env)->NewByteArray(env,size);
  if(a)(*env)->SetByteArrayRegion(env,a,0,size,(const jbyte*)entries[i].icon_l8);
  return a;
}
JNIEXPORT jint JNICALL J(select)(JNIEnv *env,jclass cls,jint initial,jint x,jint y){
  (void)env;(void)cls;
  int slot=0,distance=INT32_MAX;
  if(x<0||y<0||x>=FE_SCR_W||y>=FE_SCR_H)return -1;
  for(int i=0;i<N;i++){
    FERect r=fe_grid_cell_rect(i);int d=(x-r.x)*(x-r.x)+(y-r.y)*(y-r.y);
    if(d<distance){slot=i;distance=d;}
  }
  FEState state={0};FEFxList changes={0};
  fe_init(&state,FE_CC_N,FE_CC_SLIDER_MASK,N);
  fe_step(&state,FE_EV_ROTATE_CW,&changes);
  if(initial>=0&&initial<N)state.apps_focus=initial;
  for(int i=0;i<N&&state.apps_focus!=slot;i++)
    fe_step(&state,state.apps_focus<slot?FE_EV_ROTATE_CW:FE_EV_ROTATE_CCW,&changes);
  fe_step(&state,FE_EV_CLICK,&changes);
  for(unsigned i=0;i<changes.n;i++)if(changes.fx[i].kind==FE_FX_LAUNCH_APP)return changes.fx[i].arg;
  return -1;
}
