// 跑真正的 AWTK 界面框架：真布局、真图片、真绘制流程；只在显卡接口处拦截计数
#include <unistd.h>
#include "armemu.hpp"
#include "thumb.hpp"
#include <fstream>
#include <iostream>
#include <iterator>
#include <algorithm>
#include <map>
#include <array>
#include <functional>
#include <sstream>
#include <chrono>
static u32 heap=0x25000000; static std::map<u32,std::vector<u32>> freeL; static std::unordered_map<u32,u32> sz;
static void put32(u32 a,u32 v){memcpy(&M[a-BASE],&v,4);} static u32 get32(u32 a){u32 v;memcpy(&v,&M[a-BASE],4);return v;}
static u32 A(u32 n){ if(!n) n=4; n=(n+63)&~63u; auto&f=freeL[n]; u32 a; if(f.size()){ a=f.back(); f.pop_back(); } else { a=heap; heap+=n; if(heap>0x2BF00000) throw Fault{"heap full"}; } sz[a]=n; return a; }
static void Fr(u32 a){ if(!a) return; auto i=sz.find(a); if(i==sz.end()) return; freeL[i->second].push_back(a); sz.erase(i); }
static const bool cmd_model=getenv("MODEL")!=nullptr; static CPU ui; static u32 nowMs=1000; static bool quiet=false; static std::map<std::string,long> cnt; static int depthLog=0;
static std::string fmt(CPU&c,std::string f,std::function<u32()> next){ std::string o; for(size_t i=0;i<f.size();i++){ if(f[i]!='%'){o+=f[i];continue;} std::string s="%"; i++; while(i<f.size()&&strchr("-+ #0123456789.lzh*",f[i])){ if(f[i]=='*'){ s+=std::to_string((i32)next()); } else if(f[i]!='l'&&f[i]!='z'&&f[i]!='h') s+=f[i]; i++; } char k=f[i]; char t[600]; if(k=='%'){o+='%';continue;} if(k=='s'){ u32 a=next(); snprintf(t,600,(s+"s").c_str(),(a>=BASE&&a<BASE+SIZE)?cstr(c,a).c_str():"(null)"); } else if(strchr("fgeFGE",k)){ u32 lo=next(),hi=next(); u64 q=((u64)hi<<32)|lo; double d; memcpy(&d,&q,8); snprintf(t,600,(s+k).c_str(),d); } else snprintf(t,600,(s+k).c_str(),next()); o+=t; } return o; }
static std::function<u32()> args(CPU&c,int from){ auto n=std::make_shared<int>(from); u32 sp=c.r[13]; return [&c,n,sp]()->u32{ int k=(*n)++; return k<4?c.r[k]:rd32(c,sp+4*(k-4)); }; }
int main(int ac,char**av){
  auto rf=[](const char*p){ std::ifstream f(p,std::ios::binary); return std::string((std::istreambuf_iterator<char>(f)),{}); };
  std::string app=rf(av[1]),data=rf(av[2]),up=rf(av[3]); memcpy(&M[0],app.data(),app.size()); memcpy(&M[0x3c0000],data.data(),data.size());
  std::string rom=up.substr(0x4c0000); u32 n=*(u32*)(rom.data()+4); u32 hd=0x24000000; memcpy(&M[hd-BASE],rom.data(),16+72*n); put32(0x2207e8a8,hd); put32(0x2207e8b0,0); put32(0x2207e8ac,1);
  ui.name="ui"; ui.r[13]=0x24f00000; codeEnd=0x20283900;
  auto ret=[](u32 v){ return [v](CPU&c){ c.r[0]=v; }; };
  hook(0x2008444c,[&](CPU&c){ u32 o=c.r[0],l=c.r[1],d=c.r[2]; if(o+l>rom.size()) l=rom.size()-o; memcpy(P(c,d,l),rom.data()+o,l); cnt["读资源字节"]+=l; c.r[0]=0; });
  hook(0x20083390,ret(0)); hook(0x20060c90,ret(1)); hook(0x20060618,ret(1));
  hook(0x200516c0,[&](CPU&c){ c.r[0]=A(c.r[0]); }); hook(0x20051898,[&](CPU&c){ Fr(c.r[0]); });
  auto pr=[&](CPU&c,u32 f,int from){ std::string o=fmt(c,cstr(c,f),args(c,from)); if(!quiet) printf("  日志: %s%s",o.substr(0,220).c_str(),o.size()&&o.back()=='\n'?"":"\n"); };
  hook(0x2004fdf8,[&](CPU&c){ pr(c,c.r[0],1); c.r[0]=0; }); hook(0x2005969c,[&](CPU&c){ pr(c,c.r[3],4); c.r[0]=0; });
  hook(0x20059c08,[&](CPU&c){ printf("  断言失败: %s 行 %d\n",cstr(c,c.r[0]).c_str(),c.r[2]); throw Fault{"assert"}; });
  hook(0x200526ac,[&](CPU&c){ c.r[0]=nowMs; }); hook(0x200521b8,ret(0)); hook(0x20051d98,[&](CPU&c){ printf("  建任务 %s\n",cstr(c,c.r[1]).c_str()); c.r[0]=1; });
  hook(0x2004d0c4,[&](CPU&c){ if(c.r[2]) memmove(P(c,c.r[0],c.r[2]),P(c,c.r[1],c.r[2]),c.r[2]); }); hook(0x2004d0a0,[&](CPU&c){ if(c.r[2]) memmove(P(c,c.r[0],c.r[2]),P(c,c.r[1],c.r[2]),c.r[2]); });
  hook(0x2004d2e4,[&](CPU&c){ if(c.r[1]) memset(P(c,c.r[0],c.r[1]),c.r[2],c.r[1]); });
  { u32 t=A(512); memset(&M[t-BASE],0,512); put32(0x2207e8b8,t); put32(t+0x2c,16); put32(t+0x54,16); }
static u64 stF=0; static int autoT=0; static std::function<void(std::string)> post=[](std::string b){ u32 R=0x20295800,h=get32(R+8),t=get32(R+12); if(h-t>=16){ puts("  命令环满"); return; } u32 e=R+32+(h&15)*200; put32(e,b.size()); memcpy(&M[e+4-BASE],b.data(),b.size()); put32(R+8,h+1); };
#include "vg.inc"
#include "render.inc"
  std::string line; auto run=[&](u32 f,std::vector<u32> a,u64 lim=2500000000ull){ u64 s0=ui.steps; auto t0=std::chrono::steady_clock::now(); u32 r=call(ui,f,a,lim); printf("%08x -> %08x，%.2f 百万条指令，%.1f 秒\n",f,r,(ui.steps-s0)/1e6,std::chrono::duration<double>(std::chrono::steady_clock::now()-t0).count()); return r; };
  std::function<int()> repl=[&]()->int{ while(std::getline(std::cin,line)){ std::stringstream s(line); std::string cmd,x; s>>cmd; if(cmd.empty()||cmd[0]=='#') continue; try{
#include "cmd.inc"
#include "extra.inc"
    if(cmd=="render"){ s>>x>>rendN; if(rf_) fclose(rf_); rf_=rendN?fopen(x.c_str(),"wb"):nullptr; rend=true; continue; }
    if(cmd=="rendinfo"){ for(auto&q:rcount) printf("  画了 %s %ld\n",q.first.c_str(),q.second); printf("  画不了的 %ld\n",rWarn); if(rf_) fflush(rf_); continue; }
    if(cmd=="v9"){ auto g=[&](const char*k){ return get32(OFF[k]-BASE+BASE); }; printf("  拼图：整张重拼 %d 次，照原样画 %d 次（最后原因 %d），记下 %d 样，wk=%08x 耗时 %u/%u\n",(int)M[OFF["nfull"]-BASE],(int)M[OFF["nlive"]-BASE],(int)M[OFF["why"]-BASE],(int)g("ni"),g("wk"),g("bv"),g("bv")>>16); if(OFF.count("nfast")) printf("  先画后排：%d 帧，退回第 9 版 %d，最近照抄 %d 块（共 %d 块，两半 %d / %d）；显卡用着时整屏图被改 %ld 次（查了 %ld 帧）\n",(int)M[OFF["nfast"]-BASE],(int)M[OFF["slow"]-BASE],(int)M[OFF["nskip"]-BASE],(int)g("nu"),(int)get32(OFF["gs"]),(int)get32(OFF["gs"]+4),raceN,raceN+raceOk); continue; }
    if(cmd=="txt"||cmd=="page"||cmd=="vis"||cmd=="sty"||cmd=="pic"||cmd=="op"){ std::string b(1,1),n,v,k; if(cmd=="page"){ int q2; s>>q2; b+=(char)9; b+=(char)q2; } else { s>>n; if(cmd=="sty") s>>k; std::getline(s,v); if(v.size()) v=v.substr(1); b+=(char)(cmd=="txt"?4:cmd=="vis"?5:cmd=="sty"?2:cmd=="pic"?3:6); b+=n; b+='\0'; if(cmd=="sty"){ b+=k; b+='\0'; } if(cmd=="vis"||cmd=="op") b+=(char)stoi(v); else { b+=v; b+='\0'; } } post(b); continue; }
    if(cmd=="auto"){ s>>autoT; continue; }
    if(cmd=="ins"){ printf("  每帧指令（百万）:"); for(auto&q:stV) if(q.second) printf(" %.1f",q.first); puts(""); stV.clear(); continue; }
    if(cmd=="stk"){ u32 a=0x24f00000-0x20000; while(a<0x24f00000&&!get32(a)) a+=4; printf("  @@栈最深用到 %u 字节\n",0x24f00000-a); continue; }
    if(cmd=="fn"){ s>>x; u32 f=stoul(x,0,16); std::vector<u32> v; while(s>>x) v.push_back(x[0]=='"'?[&]{ std::string t=x.substr(1,x.size()-2); u32 a=A(t.size()+1); memcpy(&M[a-BASE],t.c_str(),t.size()+1); return a; }():stoul(x,0,0)); run(f,v); }
    else if(cmd=="peek"){ s>>x; int k=4; s>>k; u32 a=stoul(x,0,16); for(int i=0;i<k;i++) printf("%08x ",get32(a+4*i)); puts(""); }
    else if(cmd=="poke"){ std::string y; s>>x>>y; put32(stoul(x,0,16),stoul(y,0,0)); }
    else if(cmd=="stub"){ s>>x; u32 v=0; s>>v; hook(stoul(x,0,16),ret(v)); }
    else if(cmd=="cnt"){ for(auto&q:cnt) printf("  %s %ld\n",q.first.c_str(),q.second); cnt.clear(); }
    else if(cmd=="quiet") quiet=true; else if(cmd=="loud") quiet=false; else if(cmd=="time"){ int k; s>>k; nowMs+=k; }
    else if(cmd=="echo") puts(line.substr(4).c_str()); else printf("? %s\n",cmd.c_str());
  }catch(Fault&e){ printf("故障 %s（命令 %s）\n",e.m.c_str(),line.c_str()); u32 sp=ui.r[13]; printf("  栈上的返回地址:"); int k=0; for(u32 a=sp;a<sp+0x600&&k<16;a+=4){ u32 v=get32(a); if(v>=0x20040000&&v<0x20297000&&!(v&3)&&(get32(v-4)&0x0f000000)==0x0b000000){ printf(" %08x",v); k++; } } puts(""); return 1; } fflush(stdout); } return 0; };
  hook(0x200b3bc4,[&](CPU&c){ loopP=c.r[0]; CPU keep=ui; ui.r[13]-=256; int k=repl(); fflush(stdout); _exit(k); ui=keep; });
  try{ call(ui,0x201310ec,{1280,480},4000000000ull); }catch(Fault&e){ printf("启动故障 %s\n",e.m.c_str()); u32 sp=ui.r[13]; int k=0; for(u32 a=sp;a<sp+0x600&&k<16;a+=4){ u32 v=get32(a); if(v>=0x20040000&&v<0x20297000&&!(v&3)&&(get32(v-4)&0x0f000000)==0x0b000000){ printf(" %08x",v); k++; } } puts(""); }
}
