// Runs the screen code of a cluster program against a layout file, on the Mac.
// usage: sim app.bin layout.txt < script      (see the "cmd" list below)
#include "armemu.hpp"
#include <memory>
#include <unistd.h>
#include <poll.h>
#include <sys/time.h>
#include <sys/socket.h>
#include <netinet/in.h>
#include <arpa/inet.h>
#include <fstream>
#include <iostream>
#include <map>
#include <set>
#include <sstream>
struct W{ std::string name,type; u32 addr; int parent; std::vector<int> kids; std::string text,image; std::map<std::string,std::string> style; int visible=1,opacity=-1; int ox,oy,ow,oh; float value=-1; int ovis; std::string otext,oimage; int moves=0; };
static std::vector<W> w; static std::map<u32,int> byAddr; static u32 heap=0x23400000; static std::vector<std::pair<double,double>> away; static bool trace=false; static std::map<u32,int> unk; static std::set<int> oddOff; static std::map<std::string,int> logc; static std::map<int,int> dirty; static void mark(int k){ dirty[k]++; }
static const u32 WS=0x200; // bytes reserved per widget
static u32 alloc(u32 n){ u32 a=heap; heap+=(n+63)&~63u; if(heap>0x23e00000) throw Fault{"sim heap full"}; return a; }
static void put32(u32 a,u32 v){memcpy(&M[a-BASE],&v,4);} static u32 get32(u32 a){u32 v;memcpy(&v,&M[a-BASE],4);return v;}
static int find(int root,const std::string&n){ for(int k:w[root].kids){ if(w[k].name==n) return k; int r=find(k,n); if(r>=0) return r; } return -1; }
static int idx(CPU&c,u32 a,const char*f){ auto i=byAddr.find(a); if(i==byAddr.end()) fail(c,"%s: not a widget %08x",0,a),0; return i->second; }
static void syncKids(int p){ u32 arr=get32(w[p].addr+0x58); if(!arr) return; put32(arr,w[p].kids.size()); u32 e=get32(arr+8); for(size_t k=0;k<w[p].kids.size();k++) put32(e+4*k,w[w[p].kids[k]].addr); }
/* 仪表代码会直接读元素 +0x24 的第 2 位判断是否可见 */ static void visBit(int k){ u32 a=w[k].addr+0x24-BASE; M[a]=(M[a]&~4)|(w[k].visible?4:0); }
static void T(const char*f,...){ if(!trace) return; va_list v; va_start(v,f); vprintf(f,v); va_end(v); }
int main(int ac,char**av){
  std::ifstream f(av[1],std::ios::binary); std::string app((std::istreambuf_iterator<char>(f)),{}); memcpy(&M[0],app.data(),app.size());
  std::ifstream l(av[2]); std::string line; std::vector<int> st; u32 area=alloc(WS*700); wLo=1;wHi=0;
  auto unesc=[](std::string s){ std::string o; for(size_t i=0;i<s.size();i++) if(s[i]=='\\'&&s[i+1]=='n'){o+='\n';i++;} else o+=s[i]; return o; };
  while(std::getline(l,line)){ std::vector<std::string> p; std::stringstream ss(line); std::string x; while(std::getline(ss,x,'\t')) p.push_back(x); p.resize(10); int d=stoi(p[0]); W q; q.type=p[1]; q.name=p[2]; q.ox=stoi(p[3]);q.oy=stoi(p[4]);q.ow=stoi(p[5]);q.oh=stoi(p[6]); q.visible=q.ovis=stoi(p[7]); q.image=q.oimage=p[8]; q.text=q.otext=unesc(p[9]);
    int id=w.size(); q.addr=area+WS*id; st.resize(d); q.parent=d?st[d-1]:-1; st.push_back(id); byAddr[q.addr]=id; put32(q.addr,q.ox);put32(q.addr+4,q.oy);put32(q.addr+8,q.ow);put32(q.addr+12,q.oh); u32 nm=alloc(q.name.size()+1); memcpy(&M[nm-BASE],q.name.c_str(),q.name.size()+1); put32(q.addr+16,nm); w.push_back(q); if(d) w[q.parent].kids.push_back(id); }
  for(size_t i=0;i<w.size();i++) if(w[i].kids.size()){ u32 a=alloc(16),e=alloc(4*w[i].kids.size()+64); put32(a+4,w[i].kids.size()+16); put32(a+8,e); put32(w[i].addr+0x58,a); syncKids(i); }
  for(size_t i=0;i<w.size();i++) if(w[i].parent>=0) put32(w[i].addr+0x54,w[w[i].parent].addr);
  for(size_t i=0;i<w.size();i++) visBit(i);
  wLo=area; wHi=area+WS*w.size(); CPU ui,net; ui.name="ui"; net.name="net"; ui.r[13]=0x23f02000; net.r[13]=0x23efe000; codeEnd=0x20283900;
  onTouch=[&](CPU&c,u32 a,u32 n){ u32 o=(a-area)%WS; if(o>=16&&o!=0x58) if(oddOff.insert(o).second) printf("  note: program reads widget offset 0x%x (%s) at pc %08x\n",o,w[(a-area)/WS].name.c_str(),c.r[15]); };
  auto WI=[&](CPU&c){ return idx(c,c.r[0],"widget"); };
  hooks[0x201504a4]=[&](CPU&c){ std::string n=cstr(c,c.r[1]); int k=find(idx(c,c.r[0],"lookup"),n); if(k<0) logc["lookup missing: "+n]++; c.r[0]=k<0?0:w[k].addr; };
  hooks[0x2014e17c]=[&](CPU&c){ int k=WI(c); i32 x=c.r[1],y=c.r[2]; if((i32)get32(w[k].addr)!=x||(i32)get32(w[k].addr+4)!=y){ w[k].moves++; mark(k); logc["move "+w[k].name]++; T("  move %s -> %d,%d\n",w[k].name.c_str(),x,y);} put32(w[k].addr,x); put32(w[k].addr+4,y); c.r[0]=0; };
  hooks[0x2014e258]=[&](CPU&c){ int k=WI(c); if(get32(w[k].addr+8)!=c.r[1]||get32(w[k].addr+12)!=c.r[2]){ mark(k); logc["resize "+w[k].name]++; } put32(w[k].addr+8,c.r[1]); put32(w[k].addr+12,c.r[2]); T("  resize %s -> %d,%d\n",w[k].name.c_str(),(i32)c.r[1],(i32)c.r[2]); c.r[0]=0; };
  auto nop0=[]{ return [](CPU&c){ c.r[0]=0; }; };
  hooks[0x2014e33c]=[&](CPU&c){ int k=WI(c); put32(w[k].addr,c.r[1]); put32(w[k].addr+4,c.r[2]); put32(w[k].addr+8,c.r[3]); put32(w[k].addr+12,rd32(c,c.r[13])); T("  moveresize %s\n",w[k].name.c_str()); c.r[0]=0; };
  hooks[0x201506e0]=[&](CPU&c){ int k=WI(c); int v=c.r[1]&1; if(w[k].visible!=v) T("  visible %s -> %d\n",w[k].name.c_str(),v); if(w[k].visible!=v){ mark(k); logc["visible "+w[k].name]++; } w[k].visible=v; visBit(k); c.r[0]=0; }; hooks[0x20150804]=hooks[0x201506e0]; hooks[0x201507bc]=hooks[0x201506e0];
  hooks[0x2014e980]=[&](CPU&c){ int k=WI(c); mark(k); std::string s=cstr(c,c.r[1]); if(s!=w[k].text) T("  text %s -> '%s'\n",w[k].name.c_str(),s.c_str()); w[k].text=s; c.r[0]=0; };
  hooks[0x2014e9e0]=[&](CPU&c){ int k=WI(c); std::string s=w[k].text; if(s.size()>=c.r[2]) s.resize(c.r[2]-1); memcpy(P(c,c.r[1],s.size()+1),s.c_str(),s.size()+1); c.r[0]=0; };
  hooks[0x20159328]=[&](CPU&c){ int k=WI(c); mark(k); std::string a=cstr(c,c.r[1]),b=cstr(c,c.r[2]); if(w[k].style[a]!=b) T("  style %s %s=%s\n",w[k].name.c_str(),a.c_str(),b.c_str()); w[k].style[a]=b; c.r[0]=0; };
  hooks[0x2014f9f0]=[&](CPU&c){ int k=WI(c); mark(k); if(w[k].opacity!=(int)(c.r[1]&255)) T("  opacity %s -> %d\n",w[k].name.c_str(),c.r[1]&255); w[k].opacity=c.r[1]&255; c.r[0]=0; };
  hooks[0x201af150]=[&](CPU&c){ int k=WI(c); mark(k); std::string s=cstr(c,c.r[1]); if(s!=w[k].image) T("  image %s -> %s\n",w[k].name.c_str(),s.c_str()); w[k].image=s; c.r[0]=0; };
  hooks[0x20152708]=[&](CPU&c){ int k=WI(c); mark(k); std::string p=cstr(c,c.r[1]); logc["set_prop "+p]++; c.r[0]=0; };
  hooks[0x201500d4]=[&](CPU&c){ int k=WI(c),p=w[k].parent; mark(k); auto&K=w[p].kids; u32 to=c.r[1]; K.erase(std::find(K.begin(),K.end(),k)); if(to>K.size()) to=K.size(); K.insert(K.begin()+to,k); syncKids(p); logc["restack"]++; c.r[0]=0; };
  hooks[0x20150014]=[&](CPU&c){ int p=WI(c),k=idx(c,c.r[1],"remove"); auto&K=w[p].kids; K.erase(std::find(K.begin(),K.end(),k)); syncKids(p); logc["remove_child "+w[k].name]++; c.r[0]=0; };
  static auto fmt=[&](CPU&c,std::string f,std::function<u32()> arg){ std::string o; for(size_t i=0;i<f.size();i++){ if(f[i]!='%'){o+=f[i];continue;} size_t j=i+1; while(j<f.size()&&!isalpha(f[j])&&f[j]!='%') j++; while(f[j]=='l'||f[j]=='h') j++; std::string sp=f.substr(i,j-i+1); char b[600]; char t=f[j]; if(t=='%') o+='%'; else if(t=='s'){ u32 a=arg(); snprintf(b,600,sp.c_str(),cstr(c,a).c_str()); o+=b; } else if(t=='f'||t=='g'){ arg(); o+="<float>"; } else { std::string q; for(char x:sp) if(x!='l') q+=x; snprintf(b,600,q.c_str(),arg()); o+=b; } i=j; } return o; };
  auto stackArgs=[&](CPU&c,int first){ auto n=std::make_shared<int>(first); CPU*pc=&c; return std::function<u32()>([n,pc]{ int k=(*n)++; return k<4?pc->r[k]:rd32(*pc,pc->r[13]+4*(k-4)); }); };
  hooks[0x20050a20]=[&,stackArgs](CPU&c){ std::string o=fmt(c,cstr(c,c.r[2]),stackArgs(c,3)); u32 n=c.r[1]; if(o.size()>=n) o.resize(n-1); memcpy(P(c,c.r[0],o.size()+1),o.c_str(),o.size()+1); c.r[0]=o.size(); };
  hooks[0x2004d248]=[&](CPU&c){ c.r[0]=(u32)strcmp(cstr(c,c.r[0]).c_str(),cstr(c,c.r[1]).c_str()); };
  hooks[0x2004d2e4]=[&](CPU&c){ if(c.r[1]) memset(P(c,c.r[0],c.r[1]),c.r[2],c.r[1]); }; hooks[0x2004d0a0]=[&](CPU&c){ if(c.r[2]) memmove(P(c,c.r[0],c.r[2]),P(c,c.r[1],c.r[2]),c.r[2]); };
  static u32 WM=0x23d00000; { u32 a=alloc(16),e=alloc(16); put32(a,1); put32(a+4,4); put32(a+8,e); put32(e,w[0].addr); put32(WM+0x58,a); } hooks[0x20157c60]=nop0(); hooks[0x2014c24c]=[&](CPU&c){ c.r[0]=WM; };
  { Hook old=hooks[0x201504a4]; hooks[0x201504a4]=[&,old](CPU&c){ if(c.r[0]==WM){ std::string n=cstr(c,c.r[1]); if(n==w[0].name){c.r[0]=w[0].addr;return;} logc["window lookup: "+n]++; c.r[0]=0; return; } old(c); }; }
  hooks[0x2014e4f4]=[&](CPU&c){ int k=WI(c); mark(k); w[k].value=c.s[0]; T("  value %s = %g\n",w[k].name.c_str(),c.s[0]); c.r[0]=0; };
  hooks[0x201af9cc]=[&](CPU&c){ int k=WI(c); mark(k); float v=c.s[0]; u32 r=c.r[1]; T("  progress %s r1=%d s0=%g\n",w[k].name.c_str(),(i32)r,v); c.r[0]=0; };
  hooks[0x201aebd0]=[&](CPU&c){ c.r[0]=0; };
  auto nop=[&](const char*n){ return [&,n](CPU&c){ logc[n]++; c.r[0]=0; }; };
  hooks[0x201569ac]=[&](CPU&c){ int k=WI(c); mark(k); logc["invalidate_force "+w[k].name]++; c.r[0]=0; }; hooks[0x201568b4]=[&](CPU&c){ int k=WI(c); mark(k); logc["invalidate "+w[k].name]++; c.r[0]=0; }; hooks[0x202133b4]=nop("label_set_line_wrap"); hooks[0x20083390]=nop("cache clean"); hooks[0x200853b8]=nop("cache inv"); hooks[0x2009044c]=nop("cache2");
  hooks[0x200a4174]=nop("bitmap_lock"); hooks[0x200a3d3c]=nop("bitmap_destroy"); hooks[0x200521b8]=nop("delay"); hooks[0x20051898]=nop("free"); hooks[0x2004fdf8]=nop("printf"); hooks[0x2005969c]=nop("ulog");
  hooks[0x200516c0]=[&](CPU&c){ c.r[0]=alloc(c.r[0]); logc["malloc"]++; };
  static int sockfd=-1; std::string sent; hooks[0x200b5a0c]=[&](CPU&c){ u32 n=c.r[2]; sent.append((char*)P(c,c.r[1],n),n); if(sockfd>=0) write(sockfd,P(c,c.r[1],n),n); c.r[0]=n; };
  hooks[0x2019020c]=nop("stock page update"); hooks[0x2008c93c]=nop("stock log init"); hooks[0x20051d98]=[&](CPU&c){ printf("task create '%s' entry %08x stack %u prio %u\n",cstr(c,c.r[1]).c_str(),c.r[0],c.r[2],rd32(c,c.r[13])); c.r[0]=1; };
  u32 F_INIT=0x202840b0,F_UI=0x202846b4,F_RX=0x2028b568,F_STAT=0x2028b020,F_HOOK=0x201910c0,F_BOOT=0x2006bbd4; u32 data=0x2207dcf8,prev=0x2207dd68,win=w[0].addr; int kw10=0,pct=0; put32(0x203c4500,8*1020); put32(0x203c4504,800);
  auto blTo=[&](u32 a){ u32 i=get32(a); return a+8+(((i32)(i<<8))>>6); }; const bool V7=blTo(0x201ae318)!=0x2014cc24; static int paints=0;   /* 主循环里那三处改过没有 */
  hooks[0x2014cc24]=[&](CPU&c){ c.r[0]=0; }; hooks[0x200bf904]=[&](CPU&c){ c.r[0]=1; }; hooks[0x2014cca4]=[&,blTo](CPU&c){ paints++; CPU k=c; k.r[13]-=0x1000; call(k,blTo(0x201adffc),{0,0,0,0}); c.r[0]=0; };
  auto loop=[&]{ if(!V7) return; call(ui,blTo(0x201ae318),{WM}); call(ui,blTo(0x201ae320),{WM}); };
  std::vector<std::pair<double,int>> swap; std::string colorOf;
  auto beat=[&]{ u32 t=get32(0x2207e8d0); if(V7){ put32(0x2207e8d0,t+15); loop(); } put32(0x2207e8d0,t+30); u32 a=get32(0x203c4500),p=get32(0x203c4504); put32(0x203c4500,a-(a>>3)+1020+kw10); put32(0x203c4504,p-(p>>3)+100+pct); }; u32 rxb=alloc(0x1000);
  static int costN=7,costR=30; auto dumpTo=[&](std::string f){ FILE*o=fopen(f.c_str(),"w"); auto js=[](const std::string&t){ std::string r="\""; for(char ch:t){ if(ch=='"'||ch=='\\') r+='\\'; if((unsigned char)ch<32){ char b[8]; snprintf(b,8,"\\u%04x",ch); r+=b; } else r+=ch; } return r+"\""; }; fputs("[",o); for(size_t k=0;k<w.size();k++){ auto&q=w[k]; fprintf(o,"%s{\"name\":%s,\"type\":%s,\"x\":%d,\"y\":%d,\"w\":%d,\"h\":%d,\"visible\":%d,\"opacity\":%d,\"text\":%s,\"image\":%s,\"kids\":[",k?",\n":"",js(q.name).c_str(),js(q.type).c_str(),(i32)get32(q.addr),(i32)get32(q.addr+4),(i32)get32(q.addr+8),(i32)get32(q.addr+12),q.visible,q.opacity,js(q.text).c_str(),js(q.image).c_str()); for(size_t i=0;i<q.kids.size();i++) fprintf(o,"%s%d",i?",":"",q.kids[i]); fputs("],\"style\":{",o); int n=0; for(auto&z:q.style) fprintf(o,"%s%s:%s",n++?",":"",js(z.first).c_str(),js(z.second).c_str()); fputs("}",o); if(q.value>=0) fprintf(o,",\"value\":%g",q.value); { float sx,sy; memcpy(&sx,&M[q.addr+0x84-BASE],4); memcpy(&sy,&M[q.addr+0x88-BASE],4); if(sx>0&&q.name.substr(0,6)=="MiRing") fprintf(o,",\"sx\":%.5f,\"sy\":%.5f",sx,sy); } fputs("}",o); } fputs("]",o); fclose(o); };
  std::string cmd; int rc=0; try{ while(std::getline(std::cin,line)){ std::stringstream s(line); s>>cmd; if(cmd.empty()||cmd[0]=='#') continue; std::string a,b; 
    if(cmd=="trace"){ int v; s>>v; trace=v; }
    else if(cmd=="addr"){ s>>a>>b; u32 v=stoul(b,0,16); (a=="init"?F_INIT:a=="ui"?F_UI:a=="rx"?F_RX:a=="stat"?F_STAT:F_UI)=v; }
    else if(cmd=="boot"){ u32 i=get32(F_BOOT); u32 t=F_BOOT+8+(((i32)(i<<8))>>6); call(net,t); }
    else if(cmd=="init") call(net,F_INIT);
    else if(cmd=="tick"){ int n=1; s>>n; for(int k=0;k<n;k++) call(ui,F_UI,{data,win}); }
    else if(cmd=="hooktick"){ int n=1; s>>n; u32 i=get32(F_HOOK),t=F_HOOK+8+(((i32)(i<<8))>>6); for(int k=0;k<n;k++){ beat(); call(ui,t,{prev,data,win}); loop(); } }
    /* car 车速 挡位字母 模式字母 功率千瓦 百分比 按键页 总页数 日夜(1夜2昼) */
    else if(cmd=="car"){ int v,r,n,th; float q; s>>v>>a>>b>>q>>pct>>r>>n>>th; kw10=(int)lroundf(q*10); put32(data+0x1c,v); put32(data+0x3c,(unsigned char)a[0]|(100+pct)<<16); put32(data+0x38,(u32)(unsigned char)b[0]<<24); put32(data+0x40,r<<1|n<<6|0x20); put32(data+0x68,th); put32(0x2207dcf8+0x68,th);
      auto T_=[&](const char*n,std::string t){ int k=find(0,n); if(k>=0) w[k].text=t; }; auto I_=[&](const char*n,std::string t){ int k=find(0,n); if(k>=0) w[k].image=t; }; std::string h=th==1?"1":"2";   /* 原厂代码会写的几样，模拟器里直接填上 */
      { int k=find(0,"DriveModeView_EV"); if(k>=0){ w[k].visible=1; visBit(k); } }
      T_("Speed_dat",std::to_string(v)); T_("Power_data",std::to_string((int)lroundf(q))); I_("MainGear","Gear_"+a+h); I_("DriveMode_EV","DriveModeBg_"+std::string(b=="S"?"Spt":b=="E"?"ECO":b=="e"?"ECO1":"Std")+"_EV"+h); I_("DrivingBg","Bg_"+h); I_("PWR_PageBg","PWR_PageBg"+h);
      for(auto t:{"LF","LR","RF","RR"}){ I_((std::string("TirePressure_")+t).c_str(),std::string("TirePressure_black")+t+h); I_((std::string("TireTemp_")+t+"unit").c_str(),"TempUnit"+h); } }
    /* 拍片用：msg 只送一条消息；adv 毫秒 目录：主循环每 16 毫秒转一圈，画一帧花 cost 毫秒，每画一帧存一份画面（文件名是时刻） */
    else if(cmd=="cost"){ s>>costN>>costR; }
    else if(cmd=="msg"){ u32 a=get32(0x203c4500),p=get32(0x203c4504); put32(0x203c4500,a-(a>>3)+1020+kw10); put32(0x203c4504,p-(p>>3)+100+pct); u32 i=get32(F_HOOK),t=F_HOOK+8+(((i32)(i<<8))>>6); call(ui,t,{prev,data,win}); }
    else if(cmd=="adv"){ int ms; std::string dir; s>>ms>>dir; u32 end=get32(0x2207e8d0)+ms; static u32 tm=0; for(;;){ u32 t=get32(0x2207e8d0); if(t>=end) break; if(tm<=t){ tm=t+16-(t%16); int p0=paints; loop(); if(paints>p0){ int k=find(0,"MiBoost"); put32(0x2207e8d0,t+(k>=0&&w[k].visible?costR:costN)); if(dir.size()){ char b[40]; snprintf(b,40,"/%07u.json",t); dumpTo(dir+b); } } continue; } put32(0x2207e8d0,std::min(end,tm)); } }
    else if(cmd=="theme"){ call(ui,0x20189278,{win}); }
    else if(cmd=="reopen"){ for(auto&q:w){ q.visible=q.ovis; q.text=q.otext; q.image=q.oimage; q.opacity=-1; q.style.clear(); put32(q.addr,q.ox);put32(q.addr+4,q.oy);put32(q.addr+8,q.ow);put32(q.addr+12,q.oh); } for(size_t i=0;i<w.size();i++) visBit(i); u32 i=get32(0x20198eb8),t=0x20198eb8+8+(((i32)(i<<8))>>6); hooks[0x2019106c]=[&](CPU&c){c.r[0]=0;}; call(ui,t,{prev,data}); hooks.erase(0x2019106c); }
    else if(cmd=="fn"){ u32 t; std::vector<u32> v; s>>a; t=stoul(a,0,16); while(s>>a) v.push_back(a=="win"?win:a=="data"?data:a[0]=='w'&&a[1]==':'?w[find(0,a.substr(2))].addr:stoul(a,0,0)); printf("fn %08x -> %08x\n",t,call(ui,t,v)); }
    else if(cmd=="send"||cmd=="sendfile"){ std::string h; if(cmd=="send") s>>h; else { s>>a; std::ifstream q(a); q>>h; } std::string bin; for(size_t k=0;k+1<h.size();k+=2) bin.push_back((char)stoi(h.substr(k,2),0,16)); for(size_t k=0;k<bin.size();k+=512){ u32 n=std::min<size_t>(512,bin.size()-k); memcpy(&M[rxb-BASE],bin.data()+k,n); call(net,F_RX,{rxb,n}); } }
    else if(cmd=="away"){ double x,y; away.clear(); while(s>>x>>y) away.push_back({x,y}); }   // away 关 开 关 开…：下一个 live 里，这几段时间行车页是关着的（熄火），再打开时元素全是出厂样子
    else if(cmd=="swap"){ double t; int th; swap.clear(); while(s>>t>>th) swap.push_back({t,th}); }   // swap 秒 主题 秒 主题…：下一个 live 里到点切换昼夜（1 夜间 2 白天）
    else if(cmd=="ptrs"){ u32 at,n; s>>a>>n; at=stoul(a,0,16); for(u32 i=0;i<n;i++){ u32 p=get32(at+4*i); std::string q="?"; for(auto&x:w) if(x.addr==p) q=x.name; printf("%u:%s ",i,q.c_str()); } puts(""); }   // ptrs 地址 个数：这张指针表里都是哪些元素
    else if(cmd=="show1"){ int v; s>>a>>v; int k=find(0,a); if(k<0) printf("没有 %s\n",a.c_str()); else { w[k].visible=v; mark(k); u32 f=get32(w[k].addr+0x24); put32(w[k].addr+0x24,v?f|4:f&~4u); } }   // show1 元素 0/1：直接把某个元素点亮
    else if(cmd=="colorof"){ s>>colorOf; }   // live 时记下这个元素的文字颜色每次变成什么
    else if(cmd=="live"){ // live 端口 秒数 [状态间隔]：当成仪表连到本机 App，33 次/秒刷新
      int port,secs,per=99; s>>port>>secs; if(!(s>>per)) per=99; double t0=time(0); static u32 rb=alloc(1024); static u32 sock=alloc(64); double c0=0; size_t sw=0; int cw=colorOf.empty()?-1:find(0,colorOf); std::string seen="?"; auto clk=[]{ timeval v; gettimeofday(&v,0); return v.tv_sec+v.tv_usec/1e6; };   /* 仪表上连接的编号就是它在内存里的地址，+0x1c 是收数据最多等多久（毫秒） */ while(time(0)-t0<secs){ sockfd=socket(AF_INET,SOCK_STREAM,0); sockaddr_in ad{}; ad.sin_family=AF_INET; ad.sin_port=htons(port); ad.sin_addr.s_addr=inet_addr("127.0.0.1"); if(connect(sockfd,(sockaddr*)&ad,sizeof ad)){ close(sockfd); sockfd=-1; usleep(300000); continue; }
        puts("live: connected"); u32 sc=get32(0x202844e0),st=0x202844e0+8+(((i32)(sc<<8))>>6),ii=get32(F_HOOK),ht=F_HOOK+8+(((i32)(ii<<8))>>6); put32(sock+0x1c,2000); call(net,st,{sock}); printf("live: 等待时间 %u 毫秒\n",get32(sock+0x1c)); int k=0; bool up=true; while(up&&time(0)-t0<secs){ pollfd p{sockfd,POLLIN,0}; int lim=0; while(poll(&p,1,0)>0&&lim++<60){ int n=read(sockfd,&M[rb-BASE],512); if(n<1){up=false;break;} call(net,F_RX,{rb,(u32)n}); } if(!up) break; if(c0==0) c0=clk(); if(sw<swap.size()&&clk()-c0>=swap[sw].first){ int th=swap[sw++].second; put32(data+0x68,th); put32(0x2207dcf8+0x68,th); call(ui,0x20189278,{win}); printf("%.2f 切换到%s\n",clk()-c0,th==1?"夜间":"白天"); }
          { double q=clk()-c0; bool shut=false; for(auto&g:away) shut|=q>=g.first&&q<g.second; static bool was=false; if(was&&!shut){ for(auto&x:w){ x.visible=x.ovis; x.text=x.otext; x.image=x.oimage; x.opacity=-1; x.style.clear(); put32(x.addr,x.ox);put32(x.addr+4,x.oy);put32(x.addr+8,x.ow);put32(x.addr+12,x.oh); } for(size_t j=0;j<w.size();j++) visBit(j); printf("%.2f 行车页重新打开\n",q); } if(!was&&shut) printf("%.2f 行车页关闭\n",q); was=shut; if(shut) beat(); else { beat(),call(ui,ht,{prev,data,win}),loop(); } } if(cw>=0){ std::string q=w[cw].style.count("text_color")?w[cw].style["text_color"]:w[cw].style.count("normal:text_color")?w[cw].style["normal:text_color"]:"布局里的颜色"; if(q!=seen){ printf("%.2f 颜色 %s\n",clk()-c0,q.c_str()); seen=q; } } if(++k%per==0) call(net,st,{sock}); { static int fr=getenv("FRAME")?atoi(getenv("FRAME")):30; usleep(fr*1000); } } close(sockfd); sockfd=-1; puts("live: closed"); if(!up) break; } fflush(stdout); }
    else if(cmd=="status"){ sent.clear(); { u32 sc=get32(0x202844e0); F_STAT=0x202844e0+8+(((i32)(sc<<8))>>6); } call(net,F_STAT,{alloc(64)}); for(unsigned char q:sent) printf("%02x",q); puts(""); }
    else if(cmd=="data"){ u32 o,v; s>>a>>b; o=stoul(a,0,0); v=stoul(b,0,0); put32(data+o,v); }
    else if(cmd=="g"){ u32 o,v; s>>a>>b; o=stoul(a,0,16); v=stoul(b,0,0); int n=4; s>>n; if(n==1) M[o-BASE]=v; else if(n==2){ M[o-BASE]=v; M[o-BASE+1]=v>>8; } else put32(o,v); }
    else if(cmd=="hwstub"){ hwStub=true; }
    else if(cmd=="hwcount"){ printf("外设访问 %ld 次\n",hwTouch); hwTouch=0; }
    else if(cmd=="watch"){ s>>a; watch[stoul(a,0,16)]=0; watching=true; }
    else if(cmd=="counts"){ for(auto&q:watch){ printf("at %08x: %ld\n",q.first,q.second); q.second=0; } }
    else if(cmd=="unhook"){ s>>a; hooks.erase(stoul(a,0,16)); }
    else if(cmd=="reset"){ for(auto&q:w){ q.ovis=q.visible; q.otext=q.text; q.oimage=q.image; q.style.clear(); } }
    else if(cmd=="peek"){ s>>a; int n=4; s>>n; u32 q=stoul(a,0,16); for(int k=0;k<n;k++) printf("%02x ",M[q-BASE+k]); puts(""); }
    else if(cmd=="diff"){ for(auto&q:w){ i32 x=get32(q.addr),y=get32(q.addr+4),W_=get32(q.addr+8),h=get32(q.addr+12); if(x!=q.ox||y!=q.oy||W_!=q.ow||h!=q.oh) printf("%-28s [%d,%d,%d,%d] -> [%d,%d,%d,%d]\n",q.name.c_str(),q.ox,q.oy,q.ow,q.oh,x,y,W_,h); if(q.visible!=q.ovis) printf("%-28s visible %d -> %d\n",q.name.c_str(),q.ovis,q.visible); if(q.text!=q.otext) printf("%-28s text '%s'\n",q.name.c_str(),q.text.c_str()); if(q.image!=q.oimage) printf("%-28s image %s\n",q.name.c_str(),q.image.c_str()); for(auto&t:q.style) printf("%-28s style %s=%s\n",q.name.c_str(),t.first.c_str(),t.second.c_str()); if(q.opacity!=255) printf("%-28s opacity %d\n",q.name.c_str(),q.opacity); } }
    else if(cmd=="dump"){ std::string f; s>>f; dumpTo(f); }
    else if(cmd=="order"){ for(int k:w[0].kids) printf("%s ",w[k].name.c_str()); puts(""); }
    else if(cmd=="dirtyclear") dirty.clear();
    else if(cmd=="dirty"){ int x0=9999,y0=9999,x1=0,y1=0; for(auto&q:dirty){ int k=q.first; bool v=true; int X=0,Y=0; for(int p=k;p>=0;p=w[p].parent){ v=v&&w[p].visible; if(p){X+=(i32)get32(w[p].addr);Y+=(i32)get32(w[p].addr+4);} } int W_=get32(w[k].addr+8),H=get32(w[k].addr+12); printf("%5d %s %-30s [%d,%d,%d,%d]\n",q.second,v?"visible":"hidden ",w[k].name.c_str(),X,Y,W_,H); if(v){ x0=std::min(x0,X);y0=std::min(y0,Y);x1=std::max(x1,X+W_);y1=std::max(y1,Y+H);} } printf("union %d,%d - %d,%d\n",x0,y0,x1,y1); }
    else if(cmd=="log"){ for(auto&q:logc) printf("  %s x%d\n",q.first.c_str(),q.second); logc.clear(); }
    else if(cmd=="steps"){ printf("instructions ui %llu net %llu\n",ui.steps,net.steps); }
    else if(cmd=="hist"){ s>>a; if(a=="on"){ hist.clear(); histOn=true; } else { histOn=false; FILE*o=fopen(a.c_str(),"w"); for(auto&q:hist) fprintf(o,"%08x %ld\n",q.first,q.second); fclose(o); } }
    else if(cmd=="cover"){ // cover 重画次数：模拟“封面到了、反复重画、换一张歌”的整条流程
      int N; s>>N; const u32 Q=0x20291bdc; static int ups=0; static u64 cost=0; static std::map<u32,u32> tex; u32 cx=alloc(0x2000); u32 W_=224,H_=224;
      hooks[0x200cf694]=[&](CPU&c){ if(c.r[3]) wr32(c,c.r[3],c.r[0]); c.r[0]=0; }; for(u32 q:{0x2006f164u,0x2006f170u,0x20083390u,0x200a41f8u,0x200a9b14u}) hooks[q]=nop("cache/unlock");
      hooks[0x2014bae0]=[&](CPU&c){ c.r[0]=3; }; hooks[0x20157f90]=[&](CPU&c){ c.r[0]=1; };
      auto data_=[&](CPU&c){ c.r[0]=get32(c.r[0]+0x50); }; hooks[0x200a4174]=data_; hooks[0x200a40f0]=data_;
      hooks[0x200a3f20]=[&](CPU&c){ u32 bw=c.r[0],bh=c.r[1],m=alloc(0x80); memset(&M[m-BASE],0,0x80); put32(m,bw); put32(m+4,bh); put32(m+8,bw*4); M[m+14-BASE]=3; put32(m+0x50,alloc(bw*bh*4)); c.r[0]=m; };
      hooks[0x2009f9c4]=[&](CPU&c){ u32 h=alloc(0x100); put32(h+0xe0,c.r[1]); put32(h+0xe4,c.r[2]); put32(h+0x14,c.r[0]); put32(h+0x58,alloc(c.r[1]*c.r[2]*4)); tex[h]=c.r[0]; c.r[0]=h; };
      hooks[0x2009b784]=[&](CPU&c){ c.r[0]=c.r[1]==0x1e01?get32(c.r[0]+0xe0):c.r[1]==0x1e02?get32(c.r[0]+0xe4):get32(c.r[0]+0x14); };
      hooks[0x2009fd20]=[&](CPU&c){ u32 im=c.r[0],d=c.r[1],st=c.r[2],f=c.r[3],w0=rd32(c,c.r[13]+8),h0=rd32(c,c.r[13]+12); CPU k=c; k.r[13]-=0x1000; ups++;
        u32 si=cx+388; auto mk=[&](u32 i,u32 fm,u32 p){ u32 fi=call(k,0x20103cac,{fm}); put32(i,1); put32(i+0x4c,i); put32(i+0x14,fm); put32(i+0x18,w0); put32(i+0x1c,h0); put32(i+0x28,st); put32(i+0x34,fi); put32(i+0x38,fi); M[i+0x3c-BASE]=1; put32(i+0x54,st); put32(i+0x58,p); };
        u32 dst=get32(im+0x58); mk(si,f,d); mk(im,get32(im+0x14),dst); u64 z0=k.steps; call(k,0x2009ede0,{cx,si,im,0,0,0,0,w0,h0},4000000000ull); cost+=k.steps-z0; u32 o=dst-BASE+4*(100*w0+100); printf("    第 %d 次上传 %ux%u 格式 %u -> %u，屏上颜色 红%d 绿%d 蓝%d，%llu 条指令\n",ups,w0,h0,f,get32(im+0x14),M[o+2],M[o+1],M[o],(unsigned long long)(k.steps-z0)); c.r[0]=0; };
      u32 wd=alloc(0x200),cv=alloc(0x100),vc=alloc(0x400); put32(wd+8,W_); put32(wd+12,H_); put32(wd+0x98,Q); put32(wd+0x9c,0x2028f450);
      u32 pw=320,ph=320,yuv=alloc(pw*ph*3/2); int id=7; auto pic=[&](int Y,int U,int V){ memset(&M[yuv-BASE],Y,pw*ph); for(u32 i=0;i<pw*ph/2;i+=2){ M[yuv-BASE+pw*ph+i]=U; M[yuv-BASE+pw*ph+i+1]=V; } u32 v[][2]={{0x1064,yuv},{0x1070,(u32)id++},{0x107c,pw},{0x1080,ph},{0x1084,pw},{0x1088,pw*ph},{0x108c,0x20001},{0x1090,ph},{0x1094,ph/2},{0x10a4,0},{0x1074,0}}; for(auto&q:v) put32(Q+q[0],q[1]); M[Q+0x10a0-BASE]=1; };
      auto paint=[&](int n){ u64 z0=ui.steps; for(int i=0;i<n;i++){ u32 bm=call(ui,0x2022dffc,{wd,cv},400000000); if(!bm){ puts("    准备失败"); return; } call(ui,0x200830e8,{vc,bm},400000000); } printf("    重画 %d 次，换算等 %llu 条指令\n",n,(unsigned long long)(ui.steps-z0)); };
      puts("  红色封面到了"); pic(81,90,240); paint(1); paint(N); puts("  换成蓝色封面"); pic(41,240,110); paint(1); paint(N); printf("  合计上传 %d 次，上传共 %llu 条指令\n",ups,(unsigned long long)cost); }
    else if(cmd=="load"){ u32 ad; s>>a>>b; ad=stoul(b,0,16); std::ifstream q(a,std::ios::binary); std::string z((std::istreambuf_iterator<char>(q)),{}); memcpy(&M[ad-BASE],z.data(),z.size()); }
    else if(cmd=="pix"){ // pix 源格式 目标格式 宽 高：直接跑显卡驱动的贴图上传，量指令数并核对颜色
      u32 sf,df,W_,H_; s>>sf>>df>>W_>>H_; hooks[0x200cf694]=[&](CPU&c){ if(c.r[3]) wr32(c,c.r[3],c.r[0]); c.r[0]=0; }; hooks[0x2006f164]=nop("cache"); hooks[0x2006f170]=nop("cache");
      u32 cx=alloc(0x2000),sd=alloc(W_*H_*4),dd=alloc(W_*H_*4),di=alloc(0x100),si=cx+388; u32 st4=W_*4; unsigned char px[4]={10,60,200,255}; for(u32 i=0;i<W_*H_;i++) memcpy(&M[sd-BASE+4*i],px,4); 
      auto mk=[&](u32 im,u32 fm,u32 d){ u32 fi=call(net,0x20103cac,{fm}); put32(im,1); put32(im+0x14,fm); put32(im+0x18,W_); put32(im+0x1c,H_); put32(im+0x28,st4); put32(im+0x34,fi); put32(im+0x38,fi); M[im+0x3c-BASE]=1; put32(im+0x4c,im); put32(im+0x54,st4); put32(im+0x58,d); printf("格式 %u 描述 %08x 每像素 %u 位\n",fm,fi,get32(fi+0x10)); };
      mk(si,sf,sd); mk(di,df,dd); u64 b0=net.steps; u32 r=call(net,0x2009ede0,{cx,si,di,0,0,0,0,W_,H_},4000000000ull); u64 n=net.steps-b0; printf("结果 %u 指令 %llu 每像素 %.1f 写入 %d,%d,%d,%d\n",r,n,(double)n/W_/H_,M[dd-BASE],M[dd-BASE+1],M[dd-BASE+2],M[dd-BASE+3]); }
    else if(cmd=="echo") printf("%s\n",line.substr(4).c_str());
    else { printf("unknown command %s\n",cmd.c_str()); rc=2; } } }
  catch(Fault&e){ printf("FAULT %s   (command: %s)\n",e.m.c_str(),line.c_str()); rc=1; } return rc; }
