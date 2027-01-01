/* 仪表端附加代码：接在 V2.71 程序尾部（0x20297000；数据在 0x20295800 和 0x20296600）。
 * 平时只多做一次“有没有新命令”的比较；收到车机 App 的 0x4D 类型消息才会工作。
 * 1) rx_stub   网络线程：把命令放进环形队列
 * 2) ui_entry  界面线程：先走 V2.71 原来的流程，再执行队列里的命令
 * 3) gate_stub 图片刷新间隔改成可调（默认 10，原来写死 50）
 * 5) stat_entry 收到过调试命令后，状态消息后面多回一条执行情况
 * 6) page_update 接管切页：方向盘按键在纯电车上是 3 档循环、混动车上是 4 到 6 档，这里只数“向前/向后”，换成 5 页循环
 * 15) 第 11 版：混动车也用同一套画面。是不是混动由车告诉仪表（hy）；电能页换成混动的四项，左上角多一行油量，驾驶模式的光晕用混动那张
 * 8) pic_timer 图片框的定时重画：V2.71 里 5 个隐藏的图片框每 16 毫秒强制重画一次，占满处理器；改成真正看得见才重画
 * 9) 音乐封面：cover_stub 不开歌词开关也显示封面；conv_stub/pic_mark/tex_update 让封面只在内容变化时上传一次，并用图片自己的颜色格式
 * 7) mi_tick   行车电脑每来一条消息算一遍（约 30 毫秒）：功率条、模式名、日夜配色，记下“该到哪儿”
 * 10) pre_paint / paint_gate / fb_wait（第 7 版）界面主循环每转一圈先按真实时间把动画往前推（刻度、竖线、水波纹），再画；
 *     按量出来的一帧耗时自动决定画多快：画得动就 60 帧，画不动就自己降下来，不会把仪表拖死
 * 11) 第 9 版：水波纹期间每帧只画三层：清屏（白天是背景图）、光环、一张整屏的“板子”。板子后面的文字、图标、车模、刻度、功率条全都拦下来（img_draw /
 *     text_ok / glyph_rec / fill_rec），由处理器拼进板子这张图（bake），只有内容变了的那一小块才重拼。遇到不会拼的画法就先把拼好的画出去，这一帧剩下的照原样画（live）
 * 14) 第 10 版：水波纹期间先把“清屏、光环、上一帧拼好的整屏图”交给显卡（walk），趁显卡在画的十来毫秒，处理器只重新排一半的文字和图标（child 决定这一帧轮到谁，
 *     没轮到的照抄上一帧），等显卡画完再把变了的小块拼进整屏图（merge），下一帧就显示出来。每帧做的事一样多，画面间隔就均匀；刻度每帧都更新
 * 12) 第 8 版：刻度和数字不再是 72 个小元素，compose 每帧自己拼成左右两张小图，显卡只画两次（原来一张小图提交一次，光提交就占了三分之一的时间）
 * 13) gpu_wait/read_px 只是量时间：等显卡、搬画面各花多少毫秒，随回执发给车机
 * 画面流畅的关键：显卡每遇到一个“透明度和上一个不同”的元素，就要把整屏遮罩填一遍、再套一遍（两次 1280x480）。
 *    所以会动的东西一律不用透明度属性：刻度和数字的淡出在拼图时算好；水波纹左右同透明度的排在一起
 * 16) 第 14 版：电量、油量搬到底栏左右两边，油量多一个百分比；混动车的电能页加回能量流图（flow）、综合能耗、输出功率
 * 4) speed_stub 小菱助手里的“车速字号 150”对应本主题的 183，发默认值时车速不变形 */
typedef unsigned u32; typedef unsigned char u8; typedef signed short i16;
/* 辅助驾驶版：车速放高 22 像素，给前车和路面让位置；单位跟车速字号走的比例也不同。回执里带一位标记，App 靠它用对车速位置 */
#ifndef ADAS
#define ADAS 0
#endif
#if ADAS
#define UNIT "219"
#else
#define UNIT "231"
#endif
#define N 16u
#define CAP 196u
struct ent{ u32 len; u8 d[CAP]; };
struct shared{ u32 magic,gate,head,tail,done,bad,drop,pad; struct ent e[N]; u8 out[128]; };
#define R ((volatile struct shared*)0x20295800)
#define F(a) ((int(*)())(a))
#define lookup(w,n)      ((void*(*)(void*,const char*,int))0x201504a4)(w,n,1)
#define set_rect(w,x,y,a,b) ((int(*)(void*,int,int,int,int,int))0x2014e33c)(w,x,y,a,b,0)   /* 第 6 个参数是“同时改排版参数”，漏传会读到栈上的随机值 */
#define set_style(w,k,v) ((int(*)(void*,const char*,const char*))0x20159328)(w,k,v)
#define set_image(w,v)   ((int(*)(void*,const char*))0x201af150)(w,v)
#define set_text(w,v)    ((int(*)(void*,const char*))0x2014e980)(w,v)
#define set_visible(w,v) ((int(*)(void*,int))0x201506e0)(w,v)
#define set_opacity(w,v) ((int(*)(void*,int))0x2014f9f0)(w,v)
#define restack(w,v)     ((int(*)(void*,u32))0x201500d4)(w,v)
#define redraw(w)        ((int(*)(void*,void*))0x201569ac)(w,0)
#define move(w,x,y)      ((int(*)(void*,int,int))0x2014e17c)(w,x,y)
#define USED __attribute__((used,noinline)) static

/* ---------------- 主题动画和页面 ---------------- */
#define XM 424
#define CY 250
#define TOP 110
#define BOT (-25)
struct wk;
struct mi{
  void*win,*chk,*st[2],*arc[2],*line[2],*pow[2][2],*boost,*ring[3],*dots,*page[5],*mt,*ml,*out,*reg,*drv,*ptx,*pda,*mon,*moff,*pon,*poff,*clk;
  int px,f,b,pct,ow,rw,demo,dspd,dkw; u32 last,avg,rxs,idle;
  u8 pg,raw,seen,theme,mode,fk,gold,live,force,wheel,fl,dmode,gear; short speed,kw; u32 pict,pnew,gap; int sub;
  /* 第 7 版：动画自己的时钟、匀速滚动、水波纹、画面节奏 */
  u32 at,pt,t0,wait,frames,seen_fr,tc,ht[12],cost[2],pret; float p,u,V; int hv[12],hn,hd,sv,sm,rs[3],nxt; u8 dirty,act,due,rip,rev,iv,cmax,pre,r1[3],turn;
  /* 第 8 版：分段耗时。gw 等显卡、cw 搬画面（这一帧，毫秒），av 是平均值 x16：[平时/水波纹][等显卡/搬画面] */
  u32 gw,cw,av[2][2];
  /* 第 9 版：水波纹拼图。bgp 背景图、dotp 板子原图、flat 拼好的整屏图、wk 工作区；sw 这一帧正在拦；tr 拼图之前花的时间、cp 拼图花的时间，bv 是它们的平均值 x16 */
  u32 bgp,dotp,*flat; struct wk*wk; u32*vg,sp[2],sver,cver,tr,cp,bv[2]; int ni; u8 sw,nfull,nlive,why,ses,owe; float oc[4];
  /* 第 10 版：先画后排。sw：0 不拦 1 拦下来这一帧就拼（第 9 版的画法） 2 只记下来，下一帧才显示 3 还没排到板子，先都不要 4 遇到不会拼的，这一帧不记了。
   * slow 这一轮水波纹改用第 9 版的画法，odd 上一帧板子下面还画了别的（下一帧也先用第 9 版的画法），half 这一帧不排哪一半，show 正在画光环和整屏图，fast 上一帧有没排的元素；rt 排版花的时间，rv 它的平均值 x16 */
  u32 rt,rv,top,bst; int nu,un,gs[2],bfm; u8 slow,odd,half,show,fast,nfast,nskip;
  /* 第 11 版：hy 是不是混动，nt 这台车没有胎压页；kept 开机后翻过页（没翻过就还停在首页，车机 App 看到后会翻回上次那页）；seen 按键位的规格，变了就重新认；drh 混动的模式光晕，hpg 混动电能页的左右两半，fuel 左上角的油量 */
  u8 hy,nt,kept; void*drh,*hpg[2],*fuel;
  /* 第 14 版：fpc 油量百分比那个数字，fpv 现在写着多少；flw 能量流图上次是按哪种情况画的（看不看得见、日夜） */
  void*fpc,*un2[2][2],*fbx; u8 fpv,flw;
};
#define Z ((struct mi*)0x20296600)
typedef const char*S;
static void vis(void*w,int v){ if(w) set_visible(w,v); }
static void alpha(void*w,int v){ if(w) set_opacity(w,v); }
static void img(void*w,S v){ if(w) set_image(w,v); }
static void sty(void*w,S k,S v){ if(w) set_style(w,k,v); }
static void txt(void*w,S v){ if(w) set_text(w,v); }
/* 左对齐的数字后面的单位跟着数字走：按字体里每个数字的宽度（千分之几个字高）算出数字右边在哪儿。元素：+0/+4 位置，+0x38 字数，+0x40 文字（每个字 4 字节） */
static void follow(u32*a,u32*b,int k,int gap){      /* k 是真实字高占框高的千分之几；车主在 App 里改了字号，框会按比例变高，这里跟着算 */
  static const short W[10]={699,404,596,552,622,589,627,586,637,627}; int s=0; u32 i,c;
  if(!a||!b||a[14]>6||!a[16]) return;
  for(i=0;i<a[14];i++){ c=((const u32*)a[16])[i]; s+=c-'0'<10?W[c-'0']:372; }
  s=(int)a[0]+(s*(int)a[3]*k+500000)/1000000+gap; if((int)b[0]!=s) move(b,s,(int)b[1]);
}
static void val(void*w,int v){ if(!w) return; register void*r0 __asm__("r0")=w; register int r1 __asm__("r1")=v; register u32 r2 __asm__("r2")=0x2014e4f4;
  __asm__ volatile("vmov s0,r1\n vcvt.f32.s32 s0,s0\n blx r2":"+r"(r0),"+r"(r1),"+r"(r2)::"r3","r12","lr","cc","memory","s0","s1","s2","s3","s4","s5","s6","s7","d4","d5","d6","d7"); }
/* 名字 = 前缀 + 最多三个字符 */
USED S nm(char*d,S p,int a,int b,int c){ u32 i=0; while((d[i]=p[i])) i++; d[i++]=a; d[i]=b; if(b) i++; d[i]=c; if(c) d[++i]=0; return d; }
static const S FG[]={"MusicT1","MusicT2","MapRoad","MapDist","MapNext","MiFuelPct"};
static const S DM[]={"MusicArtist","MusicIdle","MapLimitT","MapDistU","MapRemain","MapEta","MapIdleL","MapIdleR"};
static const S PG[]={"subpage1","subpage2","subpage3EV","MusicPage","MapPage"};
USED void bind(void*win){
  char b[24]; int i,k; struct mi*z=Z; z->win=win; z->chk=lookup(win,"MiTabs");
  for(i=0;i<2;i++){ int q=i?'R':'L';
    z->st[i]=lookup(win,nm(b,"MiStrip",q,0,0));
    z->arc[i]=lookup(win,nm(b,"MiArc",q,0,0)); z->line[i]=lookup(win,nm(b,"MiLine",q,0,0));
    z->pow[0][i]=lookup(win,nm(b,"MiPowP",q,0,0)); z->pow[1][i]=lookup(win,nm(b,"MiPowN",q,0,0)); }
  for(i=0;i<5;i++) z->page[i]=lookup(win,PG[i]);
  for(k=0;k<3;k++) z->ring[k]=lookup(win,nm(b,"MiRing",'0'+k,0,0)); z->dots=lookup(win,"MiDots");
  z->boost=lookup(win,"MiBoost"); z->mt=lookup(win,"ModeText"); z->ml=lookup(win,"ModeLine"); z->out=lookup(win,"PowBarOut"); z->reg=lookup(win,"PowBarReg");
  z->drv=lookup(win,"DriveMode_EV"); z->drh=lookup(win,"DriveMode_PHEV"); z->hpg[0]=lookup(win,"subpage3PHEV"); z->hpg[1]=lookup(win,"subpage5PHEV"); z->fuel=lookup(win,"MiFuel"); z->fpc=lookup(win,"MiFuelPct"); z->fbx=lookup(win,"MiFlow"); z->un2[0][0]=lookup(win,"BatSoc_dat"); z->un2[0][1]=lookup(win,"BatSoc_unit"); z->un2[1][0]=lookup(win,"FuelOilRange_dat"); z->un2[1][1]=lookup(win,"FuelOilRange_unit"); z->ptx=lookup(win,"Power_text"); z->pda=lookup(win,"Power_data");
  z->mon=lookup(win,"MusicOn"); z->moff=lookup(win,"MusicOff"); z->pon=lookup(win,"MapOn"); z->poff=lookup(win,"MapOff"); z->clk=lookup(win,"ODO_text");
}
/* 定时器结构：第 10 个字是元素。元素：+0x24 第 2 位可见，+0x44 上级（第 10 版以前误用 +0x54，上级藏着时照样重画），+0xa0/+0xa4 原程序自己的“要不要重画”。返回 8 = 继续定时 */
USED int pic_timer(u32*t){
  u32*w=(u32*)t[10],*p; if(!w) return 8;
  for(p=w;p;p=(u32*)p[17]) if(!(p[9]&4)) return 8;
  if(w[41]&&!((int(*)(u32))w[41])(w[40])) return 8;
  if(w[39]==0x2028f450){ u32 now=*(volatile u32*)0x2207e8d0; if(now-Z->pict<1000) return 8; Z->pict=now; }   /* 封面不会动；换歌时作者的显示程序会马上重画，这里只是每秒兜底一次 */
  redraw(w); return 8;
}
/* 图片框重画时，原程序每次都标“内容已变”（+0xc 第 3 位），显卡驱动就把整张图重新上传一遍。
 * 封面改成：作者的换算程序真的写过新内容（conv_stub 记下）才标；还没有贴图时不用标，新建贴图本来就会上传。别的图片框照旧 */
USED void conv_done(u32 bmp){ Z->pnew=bmp; Z->cver++; }
USED void pic_mark(u32*w){
  u32 bmp=w[45]; volatile unsigned short*f=(volatile unsigned short*)(bmp+12);
  if(w[39]!=0x2028f450){ *f|=8; return; }
  if(Z->pnew==bmp){ if(*f&4) *f|=8; Z->pnew=0; }
}
/* 更新贴图：原程序把颜色格式写死成 193（红绿蓝），封面是 65（蓝绿红），结果又慢（逐点换算）又红蓝对调。改成和新建时一样 */
USED void tex_update(const u32*bmp,u32 img,const void*data,u32 stride){
  u32 k=((const volatile unsigned short*)bmp)[7];
  ((void(*)(u32,const void*,u32,u32,int,int,u32,u32))0x2009fd20)(img,data,stride,k==3?65:k==1?193:3,0,0,bmp[0],bmp[1]);
}
/* 页面表里的按键位：第 1–4 位是当前页，第 6–13 位是总页数。原程序的页号不连续：混动车共 6 页（0–5），配置少的只有 5 页（没有 3）或 4 页（没有 1 和 3）；
 * 纯电车共 3 页（0–2），配置少的只有 2 页（没有 1）。这里先换算成第几档，再看是向前还是向后 */
static int slot(int hy,int n,int r){ if(!hy) return n==2?r>>1:r; return n==4?(r>3?r-2:r>1):n==5&&r>3?r-1:r; }
USED int page_update(u32*prev,u32*cur,void*win){
  struct mi*z=Z; int hy=(cur[0]>>8&255)!=0; u32 a=cur[16],p=prev[16]; int r=a>>1&15,n=a>>6&255,s;
  if((a^p)&0x3fde){ z->force|=1; prev[16]=(p&~0x3fdeu)|(a&0x3fde); }
  u8 k=n<2||n>8?0:n|hy<<4; if(!k) n=hy?6:3; s=slot(hy,n,r); z->nt=n==(hy?4:2);
  if(!k||k!=z->seen) z->seen=k;                                                                        /* 开机总停在首页：车身控制芯片记着原厂的档位，头一次收到（或刚认出车型）时只记下来，不算按键 */
  else if(s!=z->raw){ int d=s-z->raw,up; z->kept=1; if(d<0) d+=n; up=2*d<=n||z->wheel;
    do z->pg=up?(z->pg>3?0:z->pg+1):(z->pg?z->pg-1:4); while(z->pg==1&&z->nt);                          /* 没有胎压的车跳过轮胎页 */
    z->force|=1; }
  z->raw=s; return 0;
}
/* 行车页被关掉再打开：元素都是新的，下一次刷新全部重新认一遍 */
USED int reopen(u32*prev,u32*cur){ Z->chk=0; return ((int(*)(void*,void*))0x2019106c)(prev,cur); }
USED int page_init(void*win){ Z->chk=0; return ((int(*)(void*))0x20189278)(win); }
static void color(void*w,int dim,int night){ sty(w,"text_color",dim?(night?"#8D939C":"#5E666F"):(night?"#FFFFFF":"#0B0D10")); }
USED void apply_theme(void*win,int th){
  char b[24]; int i,night=th=='1'; struct mi*z=Z;
  for(i=0;i<2;i++){ int q=i?'R':'L';                                                                   /* 刻度和数字的颜色由 compose 管 */
    img(z->arc[i],nm(b,"MiArc",q,th,0)); img(z->line[i],nm(b,"MiLine",th,0,0)); }
  img(z->dots,nm(b,"MiDots",th,0,0));
  { static const char*const U[21]={"Trip_text","Speed_unit","BatSoc_unit","BatRange_unit","FuelOilRange_unit","Power_unit","Trip_unit","ODO_unit","PowerPct_unit","Voltage_unit","Current_unit","MotorSpeed_unit",
      "PowerPct_text","Voltage_text","Current_text","MotorSpeed_text","TirePressure_LFunit","TirePressure_LRunit","TirePressure_RFunit","TirePressure_RRunit","MiFuelPctU"};
    for(i=0;i<21;i++){ void*w=lookup(win,U[i]); if(w){ alpha(w,255); sty(w,"text_color",th=='1'?"#9FA1A3":"#6E7072"); } } }   /* 直接用调好的灰色，不用半透明 */
  img(lookup(win,"MiHevT"),nm(b,"MiHevT",th,0,0)); img(lookup(win,"MusicNone"),nm(b,"MusicNone",th,0,0)); img(lookup(win,"MusicFrame"),nm(b,"MusicFrame",th,0,0));
  for(i=0;i<6;i++) color(lookup(win,FG[i]),0,night);
  for(i=0;i<8;i++) color(lookup(win,DM[i]),1,night);
}
/* 刻度：每 5 像素 1 km/h，大格 50 像素 = 10 km/h。刻度有头有尾：前进到 220 km/h（第 110 格），倒车到 50 km/h（第 -25 格）；中间的大数字仍是真实车速。
 * 左右各一张 96x288 的空白图（MiStripL/R，屏幕上 x=424 和 760，y=106），每次滚动时把刻度和数字直接写进图的内存，显卡整张画一次。
 * 素材在 MiAtlas1/2（112x184）：上面 14 行是刻度的 14 档淡出 x 4 种高低（每行先 4 个粗的，再 4 个细的），下面是 0–220 的数字，右下角是数字的颜色 */
#define SW 96
#define SH 288
#define SY 106
#define AW 112
#define AH 184
#define MARK 0x00b5c3a7u                                                                                /* 写在左上角，完全透明，看不见：图片被系统清掉重新解开后就没有它了 */
static u32* pixels(void*w,S name,u32 wd,u32 ht){                                                        /* 图片内容在内存里的位置；大小不对或取不到就返回 0 */
  u32 bm[40]; int i; for(i=0;i<40;i++) ((volatile u32*)bm)[i]=0;
  if(!w||((int(*)(void*,const char*,void*))0x20157c60)(w,name,bm)||bm[0]!=wd||bm[1]!=ht||!bm[5]) return 0;
  return (u32*)((u32(*)(void*))0x200a4174)(bm);
}
static S strip(int i){ return i?"MiStripR":"MiStripL"; }
static int clamp_n(int a){ int q=a/10; if(a<0&&q*10!=a) q--; return q; }                                /* 向下取整的除以 10 */
USED void compose(struct mi*z,int qx,int f,int rev){
  char b[24]; int i,n,r,c,px=qx>>2,v4=qx&3; u32*A=pixels(z->st[0],nm(b,"MiAtlas",z->theme,0,0),AW,AH),ink; if(!A) return;
  ink=A[AW*AH-1]&0xffffff;
  int n0=clamp_n(px-136+9),n1=clamp_n(px+136),d=(v4-2)&3; if(n0<BOT) n0=BOT; if(n1>TOP) n1=TOP;
  for(i=0;i<2;i++){
    u32*D=pixels(z->st[i],strip(i),SW,SH); if(!D) continue;
    { register u32*p __asm__("r0")=D; register u32 k __asm__("r1")=SW*SH/8;
      __asm__ volatile("mov r2,#0\n mov r3,#0\n mov r4,#0\n mov r5,#0\n1: stmia r0!,{r2-r5}\n stmia r0!,{r2-r5}\n subs r1,r1,#1\n bne 1b":"+r"(p),"+r"(k)::"r2","r3","r4","r5","cc","memory"); }
    D[0]=MARK; z->sp[i]=(u32)D; z->sver++;
    for(n=n0;n<=n1;n++){
      int dy=px-10*n,m=dy<0?-dy:dy,a5=n<0?-n:n,big=a5%5==0,w=big?16:10,cx=(38*dy*dy/19044*(256-f)+128)>>8,x=cx+(big?40:46);
      u32*s=A+m/10*4*AW+(big?v4*16:64+v4*12),*q=D+(CY+dy-2-SY)*SW+(i?SW-x-w:x);
      for(r=0;r<4;r++,s+=AW,q+=SW) for(c=0;c<w;c++) q[c]=s[c];
      if(!big||m>=130||m<=7||(n<0&&!rev)) continue;
      /* 数字：离中间越远越淡，滚到红线下面时淡出；和刻度一样能停在四分之一像素上（上下两行按比例混合） */
      int o=255-m*200/136,k=a5/5; if(m<12) o=o*(m-7)/5;
      s=A+(56+k/3*16)*AW+k%3*34; x=cx+4; q=D+(CY+dy-8-SY-(v4<2))*SW+(i?SW-x-34:x);
      for(r=0;r<17;r++,s+=AW,q+=SW) for(c=0;c<34;c++){
        u32 e=(r<16?(s[c]>>24)*(4-d):0)+(r&&d?(s[c-AW]>>24)*d:0);
        if(e) q[c]=ink|((e*o+512)>>10)<<24; }
    }
    redraw(z->st[i]);
  }
}
/* 图片缓存被系统清过（内存紧张时才会）：重新解开的是空白图，马上补画 */
static void guard(struct mi*z){
  int i; if(++z->turn&7||z->px==0x7fffffff) return;
  for(i=0;i<2;i++){ u32*D=pixels(z->st[i],strip(i),SW,SH); if(D&&D[0]!=MARK){ compose(z,z->px,z->f,z->rev); return; } }
}
/* ---- 匀速滚动 ----
 * 车速是一格一格跳的整数。看最近 1 秒里的几次变化算出真实快慢，让刻度在两次变化之间匀速走过去，再轻轻滤一下；单位：像素（1 km/h = 5 像素） */
static void feed(struct mi*z,int v,u32 now){
  int i,d=v>z->sv?1:-1,n=z->hn,x;
  if(n&&(d!=z->hd||now-z->ht[n-1]>1600)) n=0;                                                           /* 掉头或停了很久：重新估计 */
  z->hd=d; if(n==12){ for(i=1;i<12;i++){ z->ht[i-1]=z->ht[i]; z->hv[i-1]=z->hv[i]; } n=11; }
  z->ht[n]=now; z->hv[n]=v; n++;
  while(n>2&&now-z->ht[0]>1000){ for(i=1;i<n;i++){ z->ht[i-1]=z->ht[i]; z->hv[i-1]=z->hv[i]; } n--; }
  if(n>1){ x=now-z->ht[0]; if(x<30) x=30; z->V=5000.0f*(float)(v-z->hv[0])/(float)x; }
  else { u32 g=now-z->tc; x=g>450?450:g<150?150:(int)g; z->V=5000.0f*(float)(v-z->sv)/(float)x; }
  if(d>0?z->V<4.545f:z->V>-4.545f) z->V=d*4.545f;
  x=v-z->sv; if(x<0) x=-x; z->sm=x>4?4:x; z->sv=v; z->tc=now; z->hn=n;
}
static void flow(struct mi*z,int t,int dt){                                                             /* t：离上次变化多少毫秒；走 dt 毫秒 */
  float s=(float)(z->sv*5),ref=s,w=0,a=(float)dt*.001f,x=a/.12f,p0=z->p,d;
  if(z->V!=0){ float av=z->V<0?-z->V:z->V,left=(float)z->sm*5.25f/av-(float)t*.001f; if(left>0){ w=z->V; ref=s-w*left; } }
  z->u+=(w+(ref-z->p)*4.0f-z->u)*(x/(1.0f+x*(.5f+x*.0833333f))); z->p+=z->u*a; d=s-z->p;
  if(w==0&&d<.13f&&d>-.13f&&z->u<3.0f&&z->u>-3.0f){ z->p=s; z->u=0; z->V=0; }
  if(!z->sv&&(p0>=0)!=(z->p>=0)){ z->p=0; z->u=0; z->V=0; }                                             /* 停车时不冲过 0 */
}
/* ---- 水波纹：光环从中心放大到整屏，前面盖一块开满圆孔的板子（方格子的样子）。
 * 第一圈最快最亮，0.5 秒后第二圈，之后每 0.72 秒一圈；放大用图片自带的缩放，明暗提前画成 12 档。收功率后不再出新圈，已有的走完才收起 */
static void ripple(struct mi*z,int dt,int all){
  char b[24]; int k,l,live=0;
  if(z->gold){ z->nxt-=dt; }
  for(k=0;k<3;k++) if(z->rs[k]>=0&&(z->rs[k]+=dt)>=(z->r1[k]?1000:1450)) z->rs[k]=-1;
  if(z->gold&&z->nxt<=0) for(k=0;k<3;k++) if(z->rs[k]<0){ z->rs[k]=z->nxt<-200?0:-z->nxt; z->r1[k]=0; z->nxt=(z->nxt<-200?0:z->nxt)+720; break; }
  for(k=0;k<3;k++){ void*w=z->ring[k]; int on=0; if(!w) continue;
    if(z->rs[k]>=0){ int f=z->r1[k]; float x=(float)z->rs[k]*(f?.001f:1.0f/1450.0f),q=1.0f-x,e=1.0f-(f?q*(.1f+.9f*q):q*(.3f+.7f*q)),sx=(24.0f+830.0f*e)/76.8f,a=f?q:q*.8464f;
      if(x<.05f) a*=x*x*400.0f;                                                                         /* a 是亮度的平方，省得开方 */
      for(l=0;l<12;l++){ float h=(11.5f-l)*(1.0f/12.0f); if(a>=h*h) break; }
      if(l<12){ on=1; ((float*)w)[33]=sx; ((float*)w)[34]=sx*.66f; img(w,nm(b,"MiRing",z->theme,'A'+l,0)); }
      live=1; }
    if((((u32*)w)[9]>>2&1)!=(u32)on) vis(w,on); if(on) redraw(w); }
  if(!live&&!z->gold){ z->rip=0; vis(z->boost,0); }
}
/* ---- 动画：每画一帧之前走一步，走多远看真实时间 ---- */
USED void anim(struct mi*z,u32 now){
  int i,dt=(int)(now-z->at),all=z->dirty,th=z->theme; char b[24];
  if(dt<1&&!all) return;
  if(dt<0||dt>400) dt=400;
  z->dirty=0;
  /* 运动模式：弧线 <-> 竖线，约 0.35 秒 */
  int f0=z->f,st=(dt*182+128)>>8,ft=z->mode=='S'?256:0; if(st<1) st=1; if(ft){ z->f+=st; if(z->f>256) z->f=256; } else { z->f-=st; if(z->f<0) z->f=0; }
  if(z->f!=f0||all) for(i=0;i<2;i++){ alpha(z->arc[i],255*(256-z->f)>>8); alpha(z->line[i],255*z->f>>8); }
  /* 急加速：运动模式且输出超过 50 千瓦（低于 45 才退出，免得来回跳） */
  int b0=z->b,bt=z->f==256&&z->kw>(b0>0?450:500)?256:0; if(bt){ z->b+=st; if(z->b>256) z->b=256; } else { z->b-=st; if(z->b<0) z->b=0; }
  if(z->b!=b0||all) alpha(z->hy?z->drh:z->drv,z->b>=128?0:255-z->b*2);
  int on=z->b>128;
  if(on&&!z->gold&&!z->rip){ z->rip=1; z->rs[0]=-1; z->rs[1]=z->rs[2]=-1; z->nxt=500+dt; z->rs[0]=0; z->r1[0]=1; vis(z->boost,1); }
  if(on!=z->gold||all){ z->gold=on; vis(z->boost,z->rip); txt(z->ptx,on?"高能输出":"输出功率");
    sty(z->ptx,"text_color",on?(th=='1'?"#FFC21A":"#B86A00"):th=='1'?"#9FA1A3":"#6E7072"); sty(z->pda,"text_color",on?(th=='1'?"#FFC21A":"#B86A00"):th=='1'?"#FFFFFF":"#080D11"); alpha(z->ptx,255); }
  if(z->rip) ripple(z,dt,all);
  /* 功率亮条的样子跟着弧线/竖线、普通/金色换 */
  int fk=z->f==0?1:z->f==256?(on?3:2):4; if(fk!=z->fk||all){ z->fk=fk; for(i=0;i<2;i++){ int q=i?'R':'L';
    if(fk<4){ sty(z->pow[0][i],"normal:fg_image",nm(b,"MiFill",fk==1?'A':'L',fk==3?'G':'P',q)); sty(z->pow[1][i],"normal:fg_image",nm(b,"MiFill",fk==1?'A':'L','N',q)); }
    alpha(z->pow[0][i],fk<4?255:0); alpha(z->pow[1][i],fk<4?255:0); } }
  /* 刻度能停在四分之一像素上，慢慢加速时也是匀着走 */
  { int t=(int)(z->at-z->tc),k=dt; if(t<0) t=0; if(t>100000) t=100000; while(k>0){ int d=k>17?17:k; flow(z,t,d); t+=d; k-=d; } }
  z->at=now;
  float g=z->p*4.0f+2.5f; int q=(int)g; if(g<0&&(float)q!=g) q--;
  if(q!=z->px||z->f!=f0||z->rev!=z->fl||all){ z->px=q; z->fl=z->rev; compose(z,q,z->f,z->rev); }
  z->act=z->f!=ft||z->b!=bt||z->rip||z->u!=0||z->p!=(float)(z->sv*5);
}
/* 水波纹要用的图先悄悄解开放好（一次一张），免得第一次急加速时卡一下 */
static void preload(struct mi*z,u32 now){
  char b[24]; u32 bm[40]; int i; if(z->pre>14||(int)(now-z->pret)<0||z->act||!z->dots) return;
  for(i=0;i<40;i++) ((volatile u32*)bm)[i]=0;
  ((int(*)(void*,const char*,void*))0x20157c60)(z->dots,z->pre>13?"MiWork":z->pre>12?"MiFlat":z->pre?nm(b,"MiRing",z->theme,'A'-1+z->pre,0):nm(b,"MiDots",z->theme,0,0),bm);
  z->pre++; z->pret=*(volatile u32*)0x2207e8d0+120;
}
#define MS (*(volatile u32*)0x2207e8d0)                                                              /* 系统毫秒 */
/* ---- 水波纹期间的整屏拼图 ----
 * MiFlat（1280x480 空白图）放拼好的画面，MiWork（512x256 空白图）当工作内存：这一帧和上一帧画了什么、字形缓存、算字形用的草稿 */
#define LN 200
#define GN 192
#define ACC 24576
struct it{ u32 p,s,c; float f; short x0,y0,x1,y1,ox,oy; u8 kind,al; short pad; };                        /* 1 图片 2 字 3 色块 4 蓝绿红顺序的图片（封面） */
struct ge{ u32 font,key; float f; short x,y,w,h; u32 off; };
#define UN 128
struct un{ u32 w; short a,n; u8 g,k; short pad; };                                                       /* 一小块（一个元素连同它的下级）：在列表里从第几样起、共几样，归哪一半，排一次大约多费事 */
struct wk{ u32 mark,dots,cur,cnt[2],ng,top,cu[2],cv; struct it it[2][LN]; struct un un[2][UN]; struct ge g[GN]; };
#define PCAP (512*256*4-ACC*4-(u32)sizeof(struct wk))
static int fl(float a){ int i=(int)a; if(a<0&&(float)i!=a) i--; return i; }
static float* state(u32*vg){ return (float*)((u8*)vg+808*vg[0x6560/4]-712); }                          /* 画布当前状态：[167] 透明度，[168..173] 变换，[174..177] 可画范围 */
static int plain(const float*s){ return s[168]==1&&s[171]==1&&s[169]==0&&s[170]==0; }
static void set_alpha(u32*vg,float a){ register u32*r0 __asm__("r0")=vg; register float r1 __asm__("r1")=a; register u32 r2 __asm__("r2")=0x2007c71c;
  __asm__ volatile("vmov s0,r1\n blx r2":"+r"(r0),"+r"(r1),"+r"(r2)::"r3","r12","lr","cc","memory","s0","s1","s2","s3","s4","s5","s6","s7","d4","d5","d6","d7"); }
/* 一条边盖住每个点多少面积；A 每行累加起来就是遮盖量 */
USED void edge(float*A,int w,int h,float x0,float y0,float x1,float y1){
  float k,x,dir=1; int y,i; if(y0==y1) return;
  if(y0>y1){ k=x0;x0=x1;x1=k; k=y0;y0=y1;y1=k; dir=-1; }
  k=(x1-x0)/(y1-y0); x=x0; y=(int)y0;
  for(A+=y*w;y<h&&(float)y<y1;y++,A+=w){
    float a=(float)y>y0?(float)y:y0,b=(float)(y+1)<y1?(float)(y+1):y1,xn=x+k*(b-a),d=(b-a)*dir,l=x<xn?x:xn,r=x<xn?xn:x,pg=0,pc=0;
    for(i=(int)l;i<=(int)r;i++){ float t=(float)(i+1),g=t>=r?t-(l+r)*.5f:(t-l)*(t-l)/(2*(r-l)),c=d*(g-pg); A[i]+=c-pc; pg=g; pc=c; }
    A[i]+=d-pc; x=xn; }
}
/* 取一个字的遮盖图；没有就按字体轮廓算出来存着。key：字形编号 | 横向四分之一像素 | 纵向四分之一像素 */
USED struct ge* glyph(struct mi*z,u32 font,u32 key,float f){
  struct wk*W=z->wk; struct ge*g=W->g; u32 i; int n,k,x0=9999,y0=9999,x1=-9999,y1=-9999,w,h; u8*v=0; u8*pool=(u8*)(W+1);
  for(i=0;i<W->ng;i++,g++) if(g->font==font&&g->key==key&&g->f==f) return g;
  float dx=(float)(key>>16&3)*.25f,dy=(float)(key>>18&3)*.25f+f*(float)*(int*)(z->vg[0x6574/4]+0x5e50);
  n=((int(*)(u32,int,u8**))0x20077f34)(font+16,key&0xffff,&v);
#define VX(o) ((float)((short*)(v+14*k))[o]*f+dx)
#define VY(o) (dy-(float)((short*)(v+14*k))[(o)+1]*f)
  for(k=0;k<n;k++) for(i=0;i<(v[14*k+12]==3?4:2);i+=2){ int a=fl(VX(i)),b=fl(VY(i)); if(a<x0) x0=a; if(a>x1) x1=a; if(b<y0) y0=b; if(b>y1) y1=b; }
  w=x1-x0+3; h=y1-y0+1; if(n<1) w=h=0; else if(w*h>ACC){ w=0; h=1; }                                      /* 空格不用画；大得放不下的（字号两百多）记成高 1，照原样画 */
  if(W->ng==GN||W->top+w*h>PCAP) W->ng=W->top=0;
  g=&W->g[W->ng++]; g->font=font; g->key=key; g->f=f; g->x=x0; g->y=y0; g->w=w; g->h=h; g->off=W->top; W->top+=w*h;
  if(w){ float*A=(float*)((u8*)W+512*256*4-ACC*4),cx=0,cy=0,sum; u8*o=pool+g->off;
    for(k=0;k<w*h;k++) A[k]=0;
    for(k=0;k<n;k++){ float ex=VX(0)-x0,ey=VY(0)-y0; int t=v[14*k+12];
      if(t==2) edge(A,w,h,cx,cy,ex,ey);
      if(t==3){ float qx=VX(2)-x0,qy=VY(2)-y0,a=cx-2*qx+ex,b=cy-2*qy+ey,px=cx,py=cy; int m=1,j; if(a<0) a=-a; if(b<0) b=-b; while(m<16&&(float)(m*m)<3*(a+b)) m++;
        for(j=1;j<=m;j++){ float u=(float)j/(float)m,c=1-u,nx=c*c*cx+2*c*u*qx+u*u*ex,ny=c*c*cy+2*c*u*qy+u*u*ey; edge(A,w,h,px,py,nx,ny); px=nx; py=ny; } }
      cx=ex; cy=ey; }
    for(k=0;k<h;k++) for(sum=0,n=0;n<w;n++){ float a; sum+=*A++; a=sum<0?-sum:sum; *o++=a>=1?255:(u8)(a*255+.5f); }
  }
  if(v) ((void(*)(void*))0x2004fd08)(v);
  return g;
}
/* 把颜色 s 按遮盖 a（0–255）叠到 d 上；颜色都是“红在低位、透明度在高位” */
static inline u32 over(u32 d,u32 s,u32 a){
  u32 da=d>>24,t,rb,g; if(a>=255) return s|0xff000000u; if(!da) return (s&0xffffff)|a<<24;
  if(da==255){ t=a+(a>>7); a=255; } else { float q=(float)(a*255+da*(255-a)); t=(u32)((float)(a*65280)/q); a=(u32)(q*(1.0f/255.0f)+.5f); }
  rb=d&0xff00ff; g=d&0xff00; rb=(rb+((((s&0xff00ff)-rb)*t)>>8))&0xff00ff; g=(g+((((s&0xff00)-g)*t)>>8))&0xff00; return a<<24|rb|g;
}
/* 重拼一块：先铺板子原图，再按先后把拦下来的东西叠上去 */
USED void region(struct mi*z,const short*r){
  struct wk*W=z->wk; struct it*t=W->it[W->cur]; int n=z->ni,x,y,X0=r[0],Y0=r[1],X1=r[2],Y1=r[3];
  for(y=Y0;y<Y1;y++) ((void(*)(void*,const void*,u32))0x2004d0c4)(z->flat+y*1280+X0,(u32*)z->dotp+y*1280+X0,(X1-X0)*4);
  for(;n--;t++){
    int x0=t->x0>X0?t->x0:X0,y0=t->y0>Y0?t->y0:Y0,x1=t->x1<X1?t->x1:X1,y1=t->y1<Y1?t->y1:Y1; if(x0>=x1||y0>=y1) continue;
    struct ge*g=t->kind==2?glyph(z,t->p,t->s,t->f):0;
    for(y=y0;y<y1;y++){ u32*d=z->flat+y*1280+x0;
      if(t->kind==1||t->kind==4){ const u32*s=(const u32*)(t->p+(y-t->oy)*(int)t->s)+(x0-t->ox); for(x=x0;x<x1;x++,d++){ u32 v=*s++,a=v>>24; if(a){ if(t->kind==4) v=(v&0xff00)|(v>>16&255)|(v&255)<<16; if(t->al!=255) a=a*t->al*257>>16; *d=over(*d,v,a); } } }
      else if(g){ if(!g->w) break; const u8*s=(u8*)(W+1)+g->off+(y-t->oy-g->y)*g->w+(x0-t->ox-g->x); for(x=x0;x<x1;x++,d++){ u32 a=*s++; if(a){ if(t->al!=255) a=a*t->al*257>>16; *d=over(*d,t->c,a); } } }
      else for(x=x0;x<x1;x++) *d++=t->c; }
  }
}
static int same(const struct it*a,const struct it*b){ const u32*p=(const u32*)a,*q=(const u32*)b; int i; for(i=0;i<(int)sizeof(*a)/4;i++) if(p[i]!=q[i]) return 0; return 1; }
/* 把一块脏区并进列表：挨着的合成一块 */
static void dirty(short r[][4],int*n,const struct it*t){
  int i,k=*n; short a=t->x0,b=t->y0,c=t->x1,d=t->y1;
  for(i=0;i<k;i++) if(k==8||(a<=r[i][2]&&c>=r[i][0]&&b<=r[i][3]&&d>=r[i][1])) break;
  if(i==k){ (*n)++; r[i][0]=a; r[i][1]=b; r[i][2]=c; r[i][3]=d; return; }
  if(a<r[i][0]) r[i][0]=a; if(b<r[i][1]) r[i][1]=b; if(c>r[i][2]) r[i][2]=c; if(d>r[i][3]) r[i][3]=d;
}
/* 和上一帧的列表比，只重拼变了的地方 */
USED void merge(struct mi*z){
  struct wk*W=z->wk; struct it*c=W->it[W->cur],*p=W->it[W->cur^1]; int n=z->ni,m=W->cnt[W->cur^1],i=0,j,k,q=0; short r[9][4]; u32 t=MS;
  r[0][0]=r[0][1]=0; r[0][2]=1280; r[0][3]=480;
  if(W->dots!=z->dotp||!z->flat[0]||m<0){ q=1; z->nfull++; }                                             /* 第一帧、换主题、图片缓存被清过：整张重拼 */
  else { for(j=0;j<n;j++){ for(k=i;k<m&&k<i+8;k++) if(same(&c[j],&p[k])) break;
      if(k<m&&k<i+8){ while(i<k) dirty(r,&q,&p[i++]); i++; } else dirty(r,&q,&c[j]); }
    while(i<m) dirty(r,&q,&p[i++]); }
  for(k=0;k<q;k++) region(z,r[k]);
  W->dots=z->dotp; W->cnt[W->cur]=n; W->cu[W->cur]=z->nu; W->cv=z->cver; W->cur^=1; z->cp=MS-t;
}
/* 把一张整屏图画出去。借原来的画图函数：临时换成不缩放、不透明、不裁剪，画完还原 */
USED void blit(struct mi*z,u32*px,u32 st,int fmt){
  float*s=state(z->vg),keep[11]; u32 sc; int k;
  for(k=0;k<11;k++) keep[k]=s[167+k];
  s[167]=s[168]=s[171]=1; s[169]=s[170]=s[172]=s[173]=s[174]=s[175]=0; s[176]=1280; s[177]=480;
  sc=((u32(*)(int))0x2009b4f4)(0x1131); ((void(*)(int,int))0x2009b308)(0x1131,0);
  ((int(*)(u32*,u32*,int,int,int,int,u32,int,int,int))0x2007d298)(z->vg,px,0,0,1280,480,st,1280,480,fmt);
  ((void(*)(int,int))0x2009b308)(0x1131,sc);
  for(k=0;k<11;k++) s[167+k]=keep[k];
}
/* 第 9 版的画法：这一帧拦完了，马上拼好画出去 */
static void bake(struct mi*z){ z->sw=0; z->tr=MS-z->t0; merge(z); blit(z,z->flat,5120,193); }
/* 每帧开头窗口自己会先清一次屏，紧接着又被背景图整个盖住：先欠着，真有别的东西要画在它上面才补 */
static void pay(struct mi*z){ if(z->owe){ z->owe=0; ((void(*)(int,int,const float*))0x2009b3a4)(0x1121,4,z->oc); ((void(*)(int,int,int,int))0x2009d678)(0,0,1280,480); ((void(*)(void))0x20097e30)(); } }
static int whole(const float*s){ return plain(s)&&s[172]==0&&s[173]==0&&s[174]<=0&&s[175]<=0&&s[174]+s[176]>=1280&&s[175]+s[177]>=480; }
/* 遇到不会拼的画法。只记不画的时候（返回 1）：这一帧不记了，画面先留着上一帧的，从下一帧起改用第 9 版的画法；
 * 第 9 版的画法（返回 0）：先把已经拼好的画出去，这一帧剩下的照原样画 */
static int live(struct mi*z,int why){ z->slow=1; z->nlive++; z->why=why; if(z->sw>1){ z->sw=4; return 1; } bake(z); set_alpha(z->vg,state(z->vg)[167]); return 0; }
/* 记一笔；全在画面外或全透明就不用记。返回 0 表示放不下了 */
static int note(struct mi*z,struct it*t){
  float*s=state(z->vg); int a=fl(s[174]),b=fl(s[175]),c=fl(s[174]+s[176]+.999f),d=fl(s[175]+s[177]+.999f); struct wk*W=z->wk;
  if(s[176]==0&&s[177]==0){ a=b=0; c=1280; d=480; }
  if(a<0) a=0; if(b<0) b=0; if(c>1280) c=1280; if(d>480) d=480;
  if(t->x0<a) t->x0=a; if(t->y0<b) t->y0=b; if(t->x1>c) t->x1=c; if(t->y1>d) t->y1=d;
  t->al=(u8)(s[167]*255+.5f); t->pad=0; if(t->x0>=t->x1||t->y0>=t->y1||!t->al) return 1;
  if(z->ni>=LN) return 0;
  W->it[W->cur][z->ni++]=*t; return 1;
}
USED int text_ok(u32*vg,float*s){ if(!Z->sw){ Z->odd=1; pay(Z); return 0; } return Z->sw>2||plain(s)?1:live(Z,1); }    /* 1：这段字会被拦下来，不用做整屏透明度 */
USED int glyph_rec(u32*sp,float*s,float inv,float y){                                                   /* 一个字：sp[14..] 是排版结果（横坐标、缩放、字体、字形编号） */
  struct mi*z=Z; struct it t; struct ge*g; float*q=(float*)(sp+14); int X,Y,k; if(!z->sw) return 0; if(z->sw>2) return 1;
  X=fl((q[0]*inv+s[172])*4+.5f); Y=fl((y+s[173])*4+.5f); t.kind=2; t.p=sp[22]; t.s=(sp[23]&0xffff)|(X&3)<<16|(Y&3)<<18; t.f=q[4]*inv; t.ox=X>>2; t.oy=Y>>2;
  g=glyph(z,t.p,t.s,t.f); if(!g->w){ return g->h?live(z,7):1; }
  t.x0=t.ox+g->x; t.y0=t.oy+g->y; t.x1=t.x0+g->w; t.y1=t.y0+g->h;
  for(t.c=0,k=3;k>=0;k--) t.c=t.c<<8|(u32)(s[15+k]*255+.5f);
  return note(z,&t)?1:live(z,2);
}
USED int fill_rec(int x,int y,int w,int h,float*c){                                                     /* 不透明色块（功率条、模式名下的横线） */
  struct mi*z=Z; struct it t; int k;
  if(!z->sw){ int o=z->owe; pay(z); if(o) ((void(*)(int,int,const float*))0x2009b3a4)(0x1121,4,c);
    if(!z->wk||!z->vg) return 0; if(x>0||y>0||x+w<1280||y+h<480||!whole(state(z->vg))){ z->odd=1; return 0; }
    for(k=0;k<4;k++) z->oc[k]=c[k]; z->owe=1; return 1; }
  if(z->sw>2) return 1;
  t.kind=3; t.p=t.s=0; t.f=0; t.ox=t.oy=0; t.x0=x; t.y0=y; t.x1=x+w; t.y1=y+h; for(t.c=255,k=2;k>=0;k--) t.c=t.c<<8|(u32)(c[k]*255+.5f);
  return note(z,&t)?1:live(z,3);
}
USED int path_draw(u32 a,u32 b){ if(Z->sw>2) return 0; if(Z->sw){ if(live(Z,4)) return 0; } else { Z->odd=1; pay(Z); } return ((int(*)(u32,u32))0x200995d8)(a,b); }
USED int img_draw(u32*vg,u32*px,int sx,int sy,int sw,int sh,u32 st,int w,int h,int fmt){
  struct mi*z=Z; float*s=state(vg);
  if(z->rip&&z->wk){
    if(z->sw>2) return 0;
    if(!z->sw){
      if(w==1280&&h==480&&whole(s)){
        if((u32)px==z->bgp){ z->bst=st; z->bfm=fmt; if(z->theme=='1'){ z->owe=1; z->oc[0]=z->oc[1]=z->oc[2]=0; z->oc[3]=1; pay(z); return 0; } z->owe=0; }   /* 夜间背景是纯黑，清屏就行；白天的图不透明，欠的清屏免了 */
        if((u32)px==z->dotp){ pay(z); z->vg=vg; if(z->show){ z->show=2; blit(z,z->flat,5120,193); return 0; }
          z->sw=1; z->ni=z->nu=z->un=z->gs[0]=z->gs[1]=0; return 0; } }                                  /* 板子：从这里开始拦；先画后排时直接换成拼好的整屏图 */
      if((u32)px!=z->bgp&&(w!=192||h!=192)) z->odd=1;                                                   /* 板子下面除了背景和光环还有别的东西：先画后排会漏掉它，改用第 9 版的画法 */
      pay(z);
    } else {
      struct it t; float X=s[172]+.5f,Y=s[173]+.5f; int x=fl(X),y=fl(Y); X-=(float)x+.5f; Y-=(float)y+.5f;
      if(plain(s)&&(fmt==193||fmt==65)&&X*X<.001f&&Y*Y<.001f){
        t.kind=fmt==65?4:1; t.p=(u32)px+sy*st+sx*4; t.s=st; t.c=fmt==65?z->cver:(u32)px==z->sp[0]||(u32)px==z->sp[1]?z->sver:px[(h>>1)*(st>>2)+(w>>1)]; t.f=0; t.ox=t.x0=x; t.oy=t.y0=y; t.x1=x+sw; t.y1=y+sh;
        if(note(z,&t)||live(z,5)) return 0; }
      else if(live(z,6)) return 0;
    }
  }
  return ((int(*)(u32*,u32*,int,int,int,int,u32,int,int,int))0x2007d298)(vg,px,sx,sy,sw,sh,st,w,h,fmt);
}
/* 画一个下级元素（原来的循环每个都会走到这里）。水波纹时把页面分成很多小块，记下每块画了哪几样；“只记不画”的那一帧只排其中一半，另一半照抄上一帧。
 * 整屏大的容器不算一块，往里再分；左右刻度每帧都排。两半按排版的费事程度分得差不多重 */
USED int child(u32*w,void*c){
  struct mi*z=Z; struct wk*W=z->wk; struct un*o,*u; struct it*t; u32*p; int i,m,a,g;
  if(z->sw&&W){
    for(p=(u32*)w[17];p&&p!=(u32*)z->win&&(int)p[2]>=1280&&(int)p[3]>=480;) p=(u32*)p[17];
    if(p&&p==(u32*)z->win){
      if(z->sw>2){ if(z->sw==3&&w==(u32*)z->boost) z->sw=2; return 0; }                                 /* 板子和它下面的已经画过了 */
      if(!((int)w[2]>=1280&&(int)w[3]>=480&&w[22]&&*(u32*)w[22])){
        m=W->cu[W->cur^1]; o=W->un[W->cur^1]; for(a=z->un,i=0;i<m;i++,a++){ if(a>=m) a=0; if(o[a].w==(u32)w) break; }
        if(i<m){ o+=a; z->un=a+1; } else o=0;
        g=o?o->g:z->gs[1]<z->gs[0]; for(i=0;i<2;i++) if(w==(u32*)z->arc[i]||w==(u32*)z->line[i]) g=0; a=z->ni;      /* 弧和线是交叉渐变的一对，要在同一帧里换 */ u=&W->un[W->cur][z->nu];
        if(o&&z->sw==2&&g==z->half&&W->cv==z->cver&&w!=(u32*)z->st[0]&&w!=(u32*)z->st[1]&&a+o->n<=LN&&z->nu<UN){
          for(t=&W->it[W->cur^1][o->a],i=0;i<o->n;i++) W->it[W->cur][z->ni++]=*t++;
          *u=*o; u->a=a; z->nu++; z->gs[g]+=u->k; z->nskip++; return 0; }
        i=((int(*)(void*,void*))0x20152074)(w,c); if(z->sw!=1&&z->sw!=2) return i;
        if(z->nu<UN){ int k=10,x=0; for(t=&W->it[W->cur][a],m=a;m<z->ni;m++,t++) if(t->kind==2){ k+=6; x=18; } else k+=2; k+=x; if(k>255) k=255;
          u->w=(u32)w; u->a=a; u->n=z->ni-a; u->g=g; u->k=k; u->pad=0; z->nu++; z->gs[g]+=k; }
        return i;
      }
    }
  }
  return ((int(*)(void*,void*))0x20152074)(w,c);
}
/* 画整个窗口（原来的函数把所有元素从头画一遍）。水波纹时换个顺序：先把光环和上一帧拼好的整屏图交给显卡，再趁显卡在画去排元素 */
USED int walk(void*r,void*wm,void*c,void*fn){
  struct mi*z=Z; struct wk*W=z->wk; int(*go)(void*,void*,void*,void*)=(int(*)(void*,void*,void*,void*))0x20184e10; u32*k=((u32**)wm)[22],top=0; int odd=z->odd; z->odd=0;
  if(k&&k[0]) top=((u32*)k[2])[k[0]-1]+k[0];                                                             /* 最上面是哪个窗口：有别的页面盖上来时，先按第 9 版的画法画一帧 */
  if(W&&!z->slow&&!odd&&top==z->top&&z->boost&&z->vg&&z->vg[0x6560/4]&&W->dots==z->dotp&&z->flat[0]&&(z->theme=='1'||(z->bgp&&z->bst))){
    z->oc[0]=z->oc[1]=z->oc[2]=0; z->oc[3]=1; z->owe=z->theme=='1'; if(!z->owe) blit(z,(u32*)z->bgp,z->bst,z->bfm);
    z->show=1; go(r,z->boost,c,fn);
    if(z->show==2){ z->tr=MS-z->t0; z->sw=3; z->ni=z->nu=z->un=z->gs[0]=z->gs[1]=0; z->nskip=0; z->half^=1; z->fast=1; z->nfast++; }
    else z->slow=1;
    z->show=0;
  }
  z->top=top; return go(r,wm,c,fn);
}
/* 每帧画之前：水波纹在动就把要用的几块内存找出来 */
static void ready(struct mi*z){
  char b[8]; struct wk*W; b[0]='B'; b[1]='g'; b[2]='_'; b[3]=z->theme; b[4]=0; z->sw=0; z->wk=0; if(!z->rip){ z->ses=0; if(z->fast){ z->fast=0; redraw(z->win); } return; }   /* 最后一帧没排到的元素：整页再正常画一次 */
  z->owe=0; z->bgp=(u32)pixels(z->dots,b,1280,480); z->dotp=(u32)pixels(z->dots,z->theme=='1'?"MiDots1":"MiDots2",1280,480); z->flat=pixels(z->dots,"MiFlat",1280,480); W=(struct wk*)pixels(z->dots,"MiWork",512,256);
  if(!z->dotp||!z->flat||!W) return;
  if(W->mark!=MARK){ W->mark=MARK; W->dots=W->ng=W->top=W->cur=W->cnt[0]=W->cnt[1]=W->cu[0]=W->cu[1]=0; }
  if(!z->ses){ z->ses=1; z->slow=0; W->dots=0; }                                                                    /* 每次水波纹开始都从头拼，不信上一次留下的 */
  z->wk=W;
}
/* ---- 画面节奏 ---- 主循环最多每 16 毫秒转一圈（屏幕每秒刷新 59.9 次） */
USED void pre_paint(void*wm){
  struct mi*z=Z; u32 now=MS,i,n; z->wait=z->gw=z->cw=z->tr=z->cp=z->rt=0; z->due=1; z->sw=0; z->wk=0;
  if(R->magic==0x3130494d&&z->win&&z->chk){
    u32*c=((u32**)wm)[22]; int ok=0; if(c){ u32*e=(u32*)c[2]; n=c[0]; for(i=0;i<n;i++) if(e[i]==(u32)z->win) ok=1; }      /* 行车页还在不在 */
    if(!ok){ z->chk=0; z->act=0; }
    else { if(z->act){ int rest=(int)(z->pt+z->iv-now);
        if(rest>0&&rest<=10&&z->iv>15){ ((void(*)(u32))0x200521b8)(rest); now=MS; rest=0; }                 /* 只差几毫秒：让出处理器歇够这几毫秒再画，免得又等一整圈 */
        if(rest>0&&rest<=250) z->due=0; }
      if(z->due){ anim(z,now); preload(z,now); guard(z); ready(z); } }
  }
  z->t0=now;
  ((int(*)(void*))0x2014cc24)(wm);
}
USED void paint_gate(void*wm){
  struct mi*z=Z; u32 f=z->frames; if(!z->due) return;
  ((int(*)(void*))0x2014cca4)(wm);
  if(z->frames==f) return;
  z->pt=z->t0; if(!z->act) return;
  int c=(int)(MS-z->t0-z->wait),k=z->rip,m,i; if(c<0) c=0; if(c>500) c=500; if(c>z->cmax) z->cmax=c>255?255:c;
  for(i=0;i<2;i++){ int x=(int)(i?z->cw:z->gw)<<4,y=z->av[k][i]; z->av[k][i]=y?y+((x-y)>>3):x; }
  if(k) for(i=0;i<2;i++){ int x=(int)(i?z->cp:z->tr)<<4,y=z->bv[i]; z->bv[i]=y?y+((x-y)>>3):x; }
  if(k&&z->rt){ int x=(int)z->rt<<4,y=z->rv; z->rv=y?y+((x-y)>>3):x; }
  m=z->cost[k]?(int)z->cost[k]:k?60<<4:25<<4; c<<=4; if(c>2*m+128) c=2*m+128;                            /* 偶尔一帧特别慢（解图片、别的程序插队）不当真 */
  m+=(c-m)>>(c<m?2:3); z->cost[k]=m; m=(m+8)>>4;                                                         /* 画一帧平均要几毫秒（不算等屏幕的时间） */
  /* 画得快就每秒 60 帧或稳稳的 30 帧；更慢时画完歇八分之一（至少 4 毫秒）给别的程序，马上画下一帧 */
  m=m<=(z->iv==15?12:10)?15:m<=(z->iv<=33?28:26)?33:m+(m>>3>4?m>>3:4); z->iv=m>250?250:m;
}
/* ---- 量时间 ---- */
USED u32 gpu_wait(void){                                                                                 /* 等显卡把这一帧画完 */
  struct mi*z=Z; int k=z->sw; if(k==1) bake(z); pay(z); u32 t=MS,r; if(k>1){ z->sw=0; z->rt=t-z->t0-z->tr; }
  r=((u32(*)(void))0x20097eb0)(); z->gw+=MS-t;
  if(k==2) merge(z); else if(k==3) z->slow=1;                                                           /* 显卡用完整屏图了，这时才能改它；没排到板子说明行车页被盖住了 */
  return r;
}
USED int read_px(u32 a,u32 b,u32 c,u32 d,u32 e,u32 f,u32 g){                                             /* 把画好的画面搬到屏幕缓冲 */
  u32 t=MS; int r=((int(*)(u32,u32,u32,u32,u32,u32,u32))0x200a05ac)(a,b,c,d,e,f,g); Z->cw+=MS-t; return r;
}
USED u32 fb_wait(u32 a,u32 b,u32 c,u32 d){                                                              /* 等一块空的画面缓冲：这段是等屏幕，不算画的时间 */
  u32 t=MS,r=((u32(*)(u32,u32,u32,u32))0x200bf904)(a,b,c,d); Z->wait+=MS-t; Z->frames++; return r;
}
USED void mi_tick(u32*cur,void*win){
  struct mi*z=Z; int i,all,hy=(cur[0]>>8&255)!=0; char b[24];
  u32 now=*(volatile u32*)0x2207e8d0; int dt=z->last?(int)(now-z->last):30; z->last=now;                              /* 系统毫秒 */
  if(dt<0||dt>3000) dt=30;                                                                              /* 刚开机或页面关了很久 */
  if(dt>(int)z->gap) z->gap=dt;                                                                         /* 两次刷新之间最长隔了多久，随回执发给车机：画一帧要多久，看它就知道 */
  z->avg+=((dt<<4)-(int)z->avg)>>4; if(dt>200) dt=200; if(dt<1) dt=1;
  if(z->win!=win||!z->chk||lookup(win,"MiTabs")!=z->chk){ bind(win); z->force|=2; }                   /* 页面重建过：重新找元素 */
  if(!z->chk) return;
  if(hy!=z->hy) z->force|=2; z->hy=hy; all=z->force&2; if(all) vis(z->fuel,hy);
  int th=(cur[26]&63)==1?'1':'2',mode=cur[14]>>24,gear=cur[15]&255,speed=cur[7]&0xffff;
  int kw=(int)(*(volatile u32*)0x203c4500>>3)-1020,pct=(int)(*(volatile u32*)0x203c4504>>3)-100;     /* 仪表自己平滑过的功率，单位 0.1 千瓦 / 百分比 */
  if(speed>400) speed=400; if(kw<-3000||kw>5000) kw=0;
  if(z->demo>0){ z->demo-=dt; if(gear=='P'&&!speed){ speed=z->dspd; kw=z->dkw; pct=kw/15; mode=z->dmode; if(speed) gear='D'; } else z->demo=0; }   /* 演示只在 P 挡静止时有效 */
  if(pct>100) pct=100; if(pct<-100) pct=-100;
  int newth=all||th!=z->theme;
  if(newth){ z->theme=th; apply_theme(win,th); z->pre=0; z->pret=now+1500; }
  if(!*(volatile u32*)0x20291be4) for(i=0;i<7;i++){ void*w=i<5?z->page[i]:z->hpg[i-5]; int on=i<5?i==z->pg&&!(hy&&i==2):hy&&z->pg==2;                   /* 以元素自己的显示位为准；混动车的电能页是另外两块 */
    if(w&&(((u32*)w)[9]>>2&1)!=(u32)on) set_visible(w,on); }
  if(newth||z->force){ img(z->chk,nm(b,"SubpageNum5_",'1'+z->pg,'_',th)); z->force=0; }
  if(newth||mode!=z->mode){ int w=40; S t="标准",c=th=='1'?"#4D93FF":"#2B7BFF";
    if(mode=='S'){ t="运动"; c=th=='1'?"#FF3B45":"#E0162A"; } else if(mode=='E'){ t="经济"; c="#21B04B"; } else if(mode=='e'){ t="经济+"; c="#12B886"; w=52; }
    z->mode=mode; txt(z->mt,t); sty(z->mt,"text_color",c); sty(z->ml,"bg_color",c); if(z->ml) set_rect(z->ml,1193-w/2,464,w,3); }
  if(hy){ int v=cur[14]>>16&255; if(v>100) v=100; if(all||v!=z->fpv){ z->fpv=v; txt(z->fpc,v>99?"100":v>9?nm(b,"",'0'+v/10,'0'+v%10,0):nm(b,"",'0'+v,0,0)); } }   /* 油量百分比：和油量条同一个数 */
  follow(z->un2[0][0],z->un2[0][1],710,1); if(hy) follow(z->un2[1][0],z->un2[1][1],680,2);
  z->speed=speed; z->kw=kw; z->gear=gear;
  if(pct!=z->pct||all){ z->pct=pct; for(i=0;i<2;i++){ val(z->pow[0][i],pct>0?pct:0); val(z->pow[1][i],pct<0?-pct:0); } }
  int ow=kw>0?kw*178/1500:0,rw=kw<0?-kw*55/750:0; if(ow>178) ow=178; if(rw>55) rw=55;
  if(ow!=z->ow||all){ z->ow=ow; if(z->out&&ow) set_rect(z->out,1137-ow,241,ow,5); vis(z->out,ow>0); }
  if(rw!=z->rw||all){ z->rw=rw; if(z->reg&&rw) set_rect(z->reg,1153,241,rw,5); vis(z->reg,rw>0); }
  /* 刻度该到哪儿：倒车取负值，自然反向滚动。真正的滚动在 anim 里按时间走 */
  int rev=gear=='R',to=rev?-(speed>50?50:speed):speed>220?220:speed; z->rev=rev;
  if(all){ z->sv=to; z->p=(float)(to*5); z->u=0; z->V=0; z->hn=0; z->tc=now; z->rip=0; z->gold=0; z->rs[0]=z->rs[1]=z->rs[2]=-1; if(z->b>128) z->b=128; z->iv=15; z->at=now; }
  else if(to!=z->sv) feed(z,to,now);
  if(newth) z->dirty=1; z->act=1;                                                                       /* 有新数据：下一圈让动画自己判断要不要动 */
  /* 车机断开 12 秒：收起音乐、导航和时间，免得留着过期内容 */
  if(R->head!=z->rxs){ z->rxs=R->head; z->idle=0; z->live=1; } else if(z->live&&(z->idle+=dt)>12000){ z->live=0; vis(z->mon,0); vis(z->moff,1); vis(z->pon,0); vis(z->poff,1); vis(z->clk,0); }
}

/* 能量流图：交给原厂的更新程序（14 种状态，决定换哪张图、哪几段在流动）。原厂程序不管看不看得见都让动画一直转，每转一下就重画一次屏幕，
 * 所以看不见时（不在这一页，或车主在 App 里把它隐藏了）告诉它“现在没有能量流动”，动画就停了；翻回来或换日夜时让它整个重画一遍 */
USED int flow_gate(u32*prev,u32*cur){
  struct mi*z=Z; u32 c[27]; int i,k=z->hy&&z->pg==2&&z->chk&&z->fbx&&(((u32*)z->fbx)[9]&4); for(i=0;i<27;i++) ((volatile u32*)c)[i]=cur[i];
  if(!k) c[15]&=~0xff00u; else k=z->theme;
  if(k!=z->flw){ z->flw=k; prev[15]|=0xff00; }
  return ((int(*)(u32*,u32*))0x20194a9c)(prev,c);
}
USED void rx_c(const u8*p,u32 len){
  if(len<3||len>CAP||p[0]!=1){ R->drop++; return; }
  u32 h=R->head; if(h-R->tail>=N){ R->drop++; return; }
  volatile struct ent*e=&R->e[h&(N-1)];
  for(u32 i=0;i<len;i++) e->d[i]=p[i];
  e->len=len; __asm__ volatile("":::"memory"); R->head=h+1;
}
/* 从 *at 取一段以 0 结尾的文字；越界返回 0 */
USED const char* str(const u8*d,u32 len,u32*at){ u32 s=*at,i=s; while(i<len&&d[i]) i++; if(i>=len||i==s) return 0; *at=i+1; return (const char*)d+s; }
USED int run(void*win,const u8*d,u32 len){
  u32 op=d[1],at=2;
  if(op==8){ R->gate=d[2]>100?100:d[2]; return 1; }
  if(op==9){ if(d[2]>4) return 0; Z->pg=d[2]; Z->kept=1; Z->force|=1; return 1; }                               /* 车机直接指定第几页 */
  if(op==10){ if(len<9) return 0; Z->demo=d[2]|d[3]<<8; Z->dspd=d[4]|d[5]<<8; Z->dkw=(i16)(d[6]|d[7]<<8); Z->dmode=d[8]; return 1; }   /* 演示：毫秒、车速、功率、模式 */
  if(op==11){ Z->wheel=d[2]&1; return 1; }                                                           /* 1：按键每变一次都当成下一页 */
  const char*name=str(d,len,&at); if(!name) return 0;
  void*w=lookup(win,name); if(!w) return 0;
  u32 left=len-at; const u8*a=d+at;
  switch(op){
    case 1:{ if(left<8) return 0; int v[4]; for(int i=0;i<4;i++) v[i]=(i16)(a[2*i]|a[2*i+1]<<8); if(v[2]<0||v[3]<0||v[2]>1280||v[3]>480) return 0; redraw(w); set_rect(w,v[0],v[1],v[2],v[3]); break; }
    case 2:{ const char*k=str(d,len,&at),*v=k?str(d,len,&at):0; if(!v) return 0; set_style(w,k,v); break; }
    case 3:{ const char*v=str(d,len,&at); if(!v) return 0; set_image(w,v); break; }
    case 4:{ const char*v=str(d,len,&at); set_text(w,v?v:(const char*)&R->pad); break; }
    case 5: if(!left) return 0; set_visible(w,a[0]&1); break;
    case 6: if(!left) return 0; set_opacity(w,a[0]); break;
    case 7: if(!left) return 0; restack(w,a[0]); break;
    default: return 0;
  }
  redraw(w); return 1;
}
USED int ui_entry(void*prev,void*cur,void*win){
  int r=((int(*)(void*,void*,void*))0x20284668)(prev,cur,win);
  if(R->tail!=R->head&&win&&R->magic==0x3130494d){
    for(u32 n=0;n<6&&R->tail!=R->head;n++){ volatile struct ent*e=&R->e[R->tail&(N-1)]; if(e->len<=CAP&&run(win,(const u8*)e->d,e->len)) R->done++; else R->bad++; R->tail++; }
  }
  if(win&&R->magic==0x3130494d) mi_tick(cur,win);
  return r;
}
/* 回执：仪表发完自己的状态后，再补一条 0x4D；从没收到过调试命令就不发 */
USED int stat_entry(int sock){
  *(volatile u32*)((u32)sock+0x1c)=10000;   /* 连接时只等 2 秒（打固件.py 改的），连上以后收发的等待时间改回原来的 10 秒 */
  int r=((int(*)(int))0x2028b020)(sock);
  if(R->head|R->drop){
    R->pad=(u32)(*(volatile u8*)(0x2207dcf8+0x68)&63)<<8;   /* 当前日夜主题：1 夜间；最低字节保持 0，set_text 借它当空字符串 */
    volatile u8*o=R->out; const volatile u8*s=(const volatile u8*)R; u32 i,sum=0;
    o[0]=0xa5;o[1]=0xff;o[2]=0x5a;o[3]=0xff;
    for(i=4;i<20;i++) o[i]=0;
    o[4]=32;o[8]=0x4d;o[12]=(u8)R->tail;o[16]=76;
    for(i=4;i<20;i++) sum+=o[i];
    o[20]=(u8)(0-sum);
    for(i=0;i<32;i++) o[21+i]=s[i];
    o[53]=14;o[54]=Z->pg;o[55]=Z->gold;o[56]=Z->mode;o[57]=(u8)Z->avg;o[58]=(u8)(Z->avg>>8);o[59]=(u8)Z->speed;o[60]=(u8)(Z->speed>>8);o[61]=(u8)Z->kw;o[62]=(u8)(Z->kw>>8);o[63]=Z->gear;o[64]=Z->raw;o[65]=Z->live;{ u32 g=Z->gap; Z->gap=0; if(g>65535) g=65535; o[66]=(u8)g; o[67]=(u8)(g>>8); o[68]=Z->hy; }   /* 第二版主题才有：功能版本（3 = 封面能正常显示，4 = 刻度不再用透明度，5 = 有导航进度条，7 = 动画按时间走、带每帧耗时，8 = 刻度拼成两张图、带分段耗时，9 = 水波纹整屏拼图，11 = 支持混动，12 = 路面图不再被挪走）、当前页、水波纹、模式、刷新间隔 x16、车速、功率、挡位、按键原值、最长刷新间隔（毫秒）、是不是混动 */
    /* 第 7 版多 8 字节：平时、水波纹时画一帧平均多少毫秒 x16，这段时间最久的一帧（毫秒），画了多少帧，现在的画面间隔（毫秒），开机后是不是还没翻过页（第 11 版起）。第 8 版再多 8 字节：平时、水波纹时等显卡和搬画面各平均多少毫秒 x16 */
    { struct mi*z=Z; u32 n=z->frames-z->seen_fr; z->seen_fr=z->frames; if(n>255) n=255; for(i=0;i<2;i++){ o[69+2*i]=(u8)z->cost[i]; o[70+2*i]=(u8)(z->cost[i]>>8); } o[73]=z->cmax; z->cmax=0; o[74]=(u8)n; o[75]=z->iv; o[76]=!z->kept|ADAS<<1;
      for(i=0;i<4;i++){ u32 v=z->av[i>>1][i&1]; o[77+2*i]=(u8)v; o[78+2*i]=(u8)(v>>8); }
      /* 第 9 版再多 8 字节：水波纹时拼图之前（排版、清屏、光环）和拼图各平均多少毫秒 x16，整张重拼过几次，照原样画过几次、最后一次的原因，拦下来几样 */
      for(i=0;i<2;i++){ o[85+2*i]=(u8)z->bv[i]; o[86+2*i]=(u8)(z->bv[i]>>8); } o[89]=z->nfull; o[90]=z->nlive; o[91]=z->why; o[92]=(u8)z->ni; }
    /* 第 10 版再多 4 字节：先画后排时排版平均多少毫秒 x16，这样画了多少帧，最近一帧照抄了几块 */
    { struct mi*z=Z; o[93]=(u8)z->rv; o[94]=(u8)(z->rv>>8); o[95]=z->nfast; o[96]=z->nskip; }
    o[97]=0x5a;o[98]=0xff;o[99]=0xa5;o[100]=0xff;
    ((int(*)(int,const void*,u32,int))0x200b5a0c)(sock,(const void*)o,101,0);
  }
  return r;
}
__asm__(".section .text\n .arm\n .globl rx_stub\n rx_stub:\n cmp r6,#0x4d\n ldrne pc,=0x2028ca0c\n push {r12,lr}\n ldr r1,[sp,#0x40]\n movw r0,#0x30a5\n add r0,r11,r0\n bl rx_c\n pop {r12,lr}\n ldr pc,=0x2028b79c\n"
 " .globl gate_stub\n gate_stub:\n movw r2,#0x5804\n movt r2,#0x2029\n ldr r2,[r2]\n cmp r1,r2\n ldrlo pc,=0x20286cfc\n ldr pc,=0x20286be0\n"
 " .globl speed_stub\n speed_stub:\n movw r0,#5002\n mul r4,r4,r0\n lsr r4,r4,#12\n cmp r4,#40\n ldr pc,=0x20286840\n"
 " .globl cover_stub\n cover_stub:\n ldr r0,[sp,#0x58]\n mov r1,r6\n mov r2,r10\n movw r3,#0x18a8\n movt r3,#0x2029\n ldr pc,=0x2028df98\n"
 " .globl conv_stub\n conv_stub:\n str r1,[r0,r2]\n ldr r0,[sp,#0xc]\n b conv_done\n"
 " .globl tex_stub\n tex_stub:\n mov r0,r5\n b tex_update\n"
 " .globl alpha_stub\n alpha_stub:\n push {r0,r1,r2,lr}\n vpush {d0}\n bl text_ok\n cmp r0,#0\n vpop {d0}\n pop {r0,r1,r2,lr}\n bxne lr\n ldr pc,=0x2007c71c\n"
 " .globl glyph_stub\n glyph_stub:\n push {r0-r3,r12,lr}\n add r0,sp,#24\n mov r1,r2\n vmov r2,s19\n vmov r3,s17\n bl glyph_rec\n cmp r0,#0\n pop {r0-r3,r12,lr}\n ldreq pc,=0x20080050\n mov r0,#0\n bx lr\n"
 " .globl fill_stub\n fill_stub:\n mov r12,sp\n push {r0-r3,r12,lr}\n push {r12,lr}\n bl fill_rec\n cmp r0,#0\n pop {r12,lr}\n pop {r0-r3,r12,lr}\n ldreq pc,=0x2009d678\n add pc,lr,#4\n"
 /* 重新排版：没有排版规则的元素（几乎全部）不用先去问上级“排版宽高”（每个元素两次按名字查属性，一帧白花好几毫秒），直接走原来“没有规则”的那条路 */
 " .globl layout_stub\n layout_stub:\n cmp r0,#0\n beq 1f\n ldr r1,[r0,#0x44]\n cmp r1,#0\n beq 1f\n ldr r1,[r0,#0x68]\n cmp r1,#0\n bne 1f\n mov r1,r0\n mov r0,#0\n mov r2,r1\n ldr pc,=0x201786ac\n1: push {r3,r4,r5,lr}\n ldr pc,=0x201780e0\n"
 " .globl unit_stub\n unit_stub:\n mov r12,#" UNIT "\n mul r12,r4,r12\n add r12,r2,r12,lsr #8\n ldr pc,=0x202868f0\n .ltorg\n");
