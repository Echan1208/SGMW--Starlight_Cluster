// Minimal ARMv7-A (A32) interpreter, enough for the cluster program's screen code.
#pragma once
#include <map>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cmath>
#include <functional>
#include <string>
#include <unordered_map>
#include <vector>
#include <algorithm>
#include <cstdarg>
typedef uint32_t u32; typedef int32_t i32; typedef uint64_t u64; typedef int64_t i64;
static const u32 BASE=0x20000000, SIZE=0x0C000000, RET=0xFFFFFFF0;
static std::vector<uint8_t> M(SIZE);
struct CPU{ u32 r[16]={0}; bool n=0,z=0,c=0,v=0; union{float s[64]; u32 w[64]; double d[32];}; bool fn=0,fz=0,fc=0,fv=0; u64 steps=0; const char*name=""; bool yielded=false; bool T=false; u32 it=0; CPU(){memset(w,0,sizeof w);} };
struct Fault{std::string m;};
[[noreturn]] static void fail(CPU&c,const char*f,u32 a=0,u32 b=0){ char t[200]; int k=snprintf(t,200,"[%s] pc=%08x lr=%08x ",c.name,c.r[15],c.r[14]); snprintf(t+k,200-k,f,a,b); throw Fault{t}; }
static u32 wLo=1,wHi=0; static std::function<void(CPU&,u32,u32)> onTouch; // watched area (widget objects)
static uint8_t fakeHw[8]; static bool hwStub=false; static long hwTouch=0; // 模拟器没有外设；打开 hwstub 后 0x60000000 段读到 0、写入忽略
static inline uint8_t* P(CPU&c,u32 a,u32 n){ if(hwStub&&a>=0x60000000u&&a<0x70000000u){ hwTouch++; memset(fakeHw,0,8); return fakeHw; } if(a<BASE||a+n>BASE+SIZE||a+n<a) fail(c,"bad address %08x len %u",a,n); if(a>=wLo&&a<wHi&&onTouch) onTouch(c,a,n); return &M[a-BASE]; }
static inline u32 rd32(CPU&c,u32 a){u32 v;memcpy(&v,P(c,a,4),4);return v;}
static inline u32 rd16(CPU&c,u32 a){uint16_t v;memcpy(&v,P(c,a,2),2);return v;}
static inline u32 rd8(CPU&c,u32 a){return *P(c,a,1);}
static std::function<void(CPU&,u32,u32)> onWrite;
static u32 codeEnd=0; // writes below this address (program code) are errors
static inline void wchk(CPU&c,u32 a,u32 n){ if(a<codeEnd) fail(c,"write into program code %08x",a); if(onWrite) onWrite(c,a,n); }
static inline void wr32(CPU&c,u32 a,u32 v){memcpy(P(c,a,4),&v,4);wchk(c,a,4);}
static inline void wr16(CPU&c,u32 a,u32 v){memcpy(P(c,a,2),&v,2);wchk(c,a,2);}
static inline void wr8(CPU&c,u32 a,u32 v){*P(c,a,1)=v;wchk(c,a,1);}
static std::string cstr(CPU&c,u32 a){ std::string s; if(!a) return s; while(uint8_t x=rd8(c,a++)) {s.push_back(x); if(s.size()>4000) fail(c,"string too long");} return s; }
typedef std::function<void(CPU&)> Hook;
static std::unordered_map<u32,Hook> hooks;
static inline u32 ror(u32 v,u32 k){k&=31;return k?(v>>k)|(v<<(32-k)):v;}
static bool cond(CPU&c,u32 k){ bool r; switch(k>>1){case 0:r=c.z;break;case 1:r=c.c;break;case 2:r=c.n;break;case 3:r=c.v;break;case 4:r=c.c&&!c.z;break;case 5:r=c.n==c.v;break;case 6:r=!c.z&&c.n==c.v;break;default:return true;} return (k&1)?!r:r; }
static u32 shiftOp(CPU&c,u32 i,bool&co){ // register operand with shift
  u32 rm=c.r[i&15]; if((i&15)==15) rm+=8; u32 t=(i>>5)&3; u32 k;
  if(i&0x10){ k=c.r[(i>>8)&15]&255; if((i&15)==15) rm+=4; if(!k){co=c.c;return rm;}
    switch(t){case 0: co=k<=32?(rm>>(32-k))&1:0; if(k==32)co=rm&1; return k>=32?0:rm<<k; case 1: co=k<=32?(rm>>(k-1))&1:0; return k>=32?0:rm>>k; case 2: if(k>=32){co=rm>>31;return (i32)rm>>31;} co=(rm>>(k-1))&1; return (i32)rm>>k; default: {u32 q=k&31; u32 v=ror(rm,q); co=v>>31; return v;}} }
  k=(i>>7)&31;
  switch(t){case 0: if(!k){co=c.c;return rm;} co=(rm>>(32-k))&1; return rm<<k; case 1: if(!k){co=rm>>31;return 0;} co=(rm>>(k-1))&1; return rm>>k; case 2: if(!k){co=rm>>31;return (i32)rm>>31;} co=(rm>>(k-1))&1; return (i32)rm>>k; default: if(!k){co=rm&1; return (c.c?0x80000000u:0)|(rm>>1);} {u32 v=ror(rm,k); co=v>>31; return v;}} }
static u32 addc(CPU&c,u32 a,u32 b,u32 ci,bool s){ u64 r=(u64)a+b+ci; u32 v=(u32)r; if(s){c.n=v>>31;c.z=!v;c.c=r>>32;c.v=(~(a^b)&(a^v))>>31;} return v; }
static void branchTo(CPU&c,u32 a){ c.r[15]=a; }
static u64 vfpImm(u32 i,bool dbl){ u32 b=((i>>12)&0xf0)|(i&15); if(dbl){ u64 s=(b>>7)&1, e=((b>>6)&1)?0xff:0x100; u64 v=(s<<63)|((u64)(e==0x100?0x400:0x3fc)<<52>>0); // expanded below
    u64 ex=((b>>6)&1)?0x3fc:0x400; ex|=(b>>4)&3; v=(s<<63)|(ex<<52)|((u64)(b&15)<<48); return v; }
  u32 s=(b>>7)&1, ex=(((b>>6)&1)?0x7c:0x80)|((b>>4)&3); return (s<<31)|(ex<<23)|((b&15)<<19); }
static bool vfp(CPU&c,u32 i){ // returns true when handled
  u32 op=(i>>8)&15; if(op!=10&&op!=11) return false; bool D=op==11;
  auto Sd=[&](){return D?(((i>>22)&1)<<4|((i>>12)&15)):(((i>>12)&15)<<1|((i>>22)&1));};
  auto Sn=[&](){return D?(((i>>7)&1)<<4|((i>>16)&15)):(((i>>16)&15)<<1|((i>>7)&1));};
  auto Sm=[&](){return D?(((i>>5)&1)<<4|(i&15)):((i&15)<<1|((i>>5)&1));};
  if((i&0x0f000000)==0x0d000000||(i&0x0f000000)==0x0c000000){
    if((i&0x0fe00000)==0x0c400000){ // 2-reg transfer
      u32 rt=(i>>12)&15,rt2=(i>>16)&15; u32 m=D?Sm()*2:Sm(); if(i&0x100000){c.r[rt]=c.w[m];c.r[rt2]=c.w[m+1];} else {c.w[m]=c.r[rt];c.w[m+1]=c.r[rt2];} return true; }
    u32 rn=(i>>16)&15, b=c.r[rn]+(rn==15?8:0), off=(i&255)*4; bool p=i>>24&1,u=i>>23&1,w=i>>21&1,l=i>>20&1; u32 d=D?Sd()*2:Sd();
    if(p&&!w){ u32 a=u?b+off:b-off; for(int k=0;k<(D?2:1);k++){ if(l) c.w[d+k]=rd32(c,a+4*k); else wr32(c,a+4*k,c.w[d+k]); } return true; }
    u32 cnt=i&255; u32 a=u?b:b-off; for(u32 k=0;k<cnt;k++){ if(l) c.w[d+k]=rd32(c,a+4*k); else wr32(c,a+4*k,c.w[d+k]); } if(w) c.r[rn]=u?b+off:b-off; return true; }
  if((i&0x0f000010)==0x0e000010){ // core<->vfp
    if((i&0x0fe00f7f)==0x0e000a10){ u32 rt=(i>>12)&15; if(i&0x100000) c.r[rt]=c.w[Sn()]; else c.w[Sn()]=c.r[rt]; return true; }
    if((i&0x0fff0fff)==0x0ef10a10){ u32 rt=(i>>12)&15; if(rt==15){c.n=c.fn;c.z=c.fz;c.c=c.fc;c.v=c.fv;} else c.r[rt]=(u32)c.fn<<31|(u32)c.fz<<30|(u32)c.fc<<29|(u32)c.fv<<28; return true; }
    if((i&0x0fff0fff)==0x0ee10a10) return true;
    if((i&0x0fd00f7f)==0x0e000b10||(i&0x0fd00f7f)==0x0e100b10){ u32 rt=(i>>12)&15, d=(((i>>7)&1)<<4|((i>>16)&15))*2+((i>>21)&1); if(i&0x100000) c.r[rt]=c.w[d]; else c.w[d]=c.r[rt]; return true; }
    return false; }
  if((i&0x0f000010)!=0x0e000000) return false;
  u32 o1=(i>>20)&0xb, o3=(i>>6)&3; double a,b,r; auto G=[&](u32 k)->double{return D?c.d[k]:(double)c.s[k];}; auto W=[&](double x){ if(D) c.d[Sd()]=x; else c.s[Sd()]=(float)x; };
  if(o1!=0xb){ a=G(Sn()); b=G(Sm()); double dd=G(Sd());
    switch(o1){case 0: r=(D?a*b:(double)((float)a*(float)b)); W((o3&1)?dd-r:dd+r); return true; case 1: r=(D?a*b:(double)((float)a*(float)b)); W((o3&1)?-dd-r:-dd+r); return true; case 2: r=(D?a*b:(double)((float)a*(float)b)); W((o3&1)?-r:r); return true; case 3: W((o3&1)?a-b:a+b); return true; case 8: if(o3&1) return false; W(a/b); return true; case 9: case 10: {double q=(o3&1)?-a:a; W(o1==10?fma(q,b,dd):fma(q,b,-dd)); return true;} default: return false;} }
  u32 o2=(i>>16)&15;
  if(!(o3&1)){ u64 v=vfpImm(i,D); if(D) memcpy(&c.d[Sd()],&v,8); else c.w[Sd()]=(u32)v; return true; }
  switch(o2){
    case 0: { if(o3==1){ if(D) c.d[Sd()]=c.d[Sm()]; else c.w[Sd()]=c.w[Sm()]; } else W(fabs(G(Sm()))); return true; }
    case 1: W(o3==1?-G(Sm()):sqrt(G(Sm()))); return true;
    case 4: case 5: { a=G(Sd()); b=o2==5?0.0:G(Sm()); bool un=std::isnan(a)||std::isnan(b); c.fn=!un&&a<b; c.fz=!un&&a==b; c.fc=un||a>=b; c.fv=un; return true; }
    case 7: { if(D){ u32 sd=((i>>12)&15)<<1|((i>>22)&1); c.s[sd]=(float)c.d[Sm()]; } else { u32 dd=((i>>22)&1)<<4|((i>>12)&15); c.d[dd]=c.s[Sm()]; } return true; }
    case 8: { u32 m=(i&15)<<1|((i>>5)&1); double x=(o3&2)?(double)(i32)c.w[m]:(double)c.w[m]; W(x); return true; }
    case 10: case 11: case 14: case 15: { if(D) return false; u32 sd=Sd(); bool w32=i>>7&1; int fb=(w32?32:16)-(int)((i&15)<<1|((i>>5)&1)); double q=ldexp(1.0,fb); if(o2<12){ u32 v=c.w[sd]; double x=o2==10?(w32?(double)(i32)v:(double)(int16_t)v):(w32?(double)v:(double)(uint16_t)v); c.s[sd]=(float)(x/q); } else { double x=trunc((double)c.s[sd]*q); c.w[sd]=o2==14?(u32)(i32)x:(u32)x; } return true; }
    case 12: case 13: { double x=G(Sm()); u32 sd=((i>>12)&15)<<1|((i>>22)&1); if(!(o3&2)) x=nearbyint(x); if(o2==13){ c.w[sd]=std::isnan(x)?0:x>=2147483647.0?0x7fffffff:x<=-2147483648.0?0x80000000u:(u32)(i32)x; } else c.w[sd]=(std::isnan(x)||x<=0)?0:x>=4294967295.0?0xffffffffu:(u32)x; return true; }
  } return false; }
static bool media(CPU&c,u32 i){
  u32 rd=(i>>12)&15,rn=(i>>16)&15,rm=i&15;
  if((i&0x0fe00070)==0x07e00050){ u32 l=(i>>7)&31,w=((i>>16)&31)+1; c.r[rd]=(c.r[rm]>>l)&(w==32?~0u:((1u<<w)-1)); return true; } // ubfx
  if((i&0x0fe00070)==0x07a00050){ u32 l=(i>>7)&31,w=((i>>16)&31)+1; c.r[rd]=(u32)((i32)(c.r[rm]<<(32-l-w))>>(32-w)); return true; } // sbfx
  if((i&0x0fe00070)==0x07c00010){ u32 l=(i>>7)&31,m=(i>>16)&31; u32 mask=(m-l==31?~0u:((1u<<(m-l+1))-1))<<l; u32 src=rm==15?0:c.r[rm]<<l; c.r[rd]=(c.r[rd]&~mask)|(src&mask); return true; } // bfi/bfc
  if((i&0x0f8003f0)==0x06800070){ u32 v=ror(c.r[rm],((i>>10)&3)*8); u32 k=(i>>20)&7; u32 a=rn==15?0:c.r[rn]; switch(k){case 2:v=(u32)(i32)(int8_t)v;break;case 3:v=(u32)(i32)(int16_t)v;break;case 6:v&=255;break;case 7:v&=0xffff;break;default:return false;} c.r[rd]=a+v; return true; }
  if((i&0x0fff0ff0)==0x06bf0f30){u32 v=c.r[rm]; c.r[rd]=__builtin_bswap32(v); return true;}
  if((i&0x0fff0ff0)==0x06bf0fb0){u32 v=c.r[rm]; c.r[rd]=((v&0x00ff00ff)<<8)|((v>>8)&0x00ff00ff); return true;}
  if((i&0x0fff0ff0)==0x06ff0fb0){u32 v=c.r[rm]; c.r[rd]=(u32)(i32)(int16_t)(((v&255)<<8)|((v>>8)&255)); return true;}
  if((i&0x0fe00030)==0x06a00010||(i&0x0fe00030)==0x06e00010){ bool un=i&0x400000; i32 v=(i32)c.r[rm]; u32 k=(i>>7)&31; v=(i&0x40)?(v>>(k?k:31)):(i32)((u32)v<<k); u32 s=(i>>16)&31; i64 lo=un?0:-(1ll<<s),hi=un?(1ll<<s)-1:(1ll<<s)-1; c.r[rd]=(u32)(v<lo?lo:v>hi?hi:v); return true; }
  if((i&0x0ff000f0)==0x07100010){ u32 d=rn,m=(i>>8)&15; i32 a=(i32)c.r[rm],b=(i32)c.r[m]; c.r[d]=b?(a==INT32_MIN&&b==-1?(u32)a:(u32)(a/b)):0; return true; }
  if((i&0x0ff000f0)==0x07300010){ u32 d=rn,m=(i>>8)&15; c.r[d]=c.r[m]?c.r[rm]/c.r[m]:0; return true; }
  if((i&0x0ff000d0)==0x07500010){ u32 d=rn,m=(i>>8)&15,ra=rd; i64 p=(i64)(i32)c.r[rm]*(i32)c.r[m]; if(ra!=15) p+=((i64)(i32)c.r[ra])<<32; if(i&0x20) p+=0x80000000ll; c.r[d]=(u32)(p>>32); return true; }
  if((i&0x0ff00ff0)==0x06800010||(i&0x0ff00030)==0x06800010){ u32 k=(i>>7)&31; if(i&0x40){ u32 v=(u32)((i32)c.r[rm]>>(k?k:31)); c.r[rd]=(c.r[rn]&0xffff0000)|(v&0xffff);} else { u32 v=c.r[rm]<<k; c.r[rd]=(c.r[rn]&0xffff)|(v&0xffff0000);} return true; } // pkh
  return false; }
static bool neon(CPU&c,u32 i){ // only plain vld1/vst1/vmov.i32 #0 used by memcpy/memset style code
  if((i&0xff800000)==0xf4000000){ u32 rn=(i>>16)&15,d=((i>>22)&1)<<4|((i>>12)&15),t=(i>>8)&15,rm=i&15; bool l=i>>21&1; int n; switch(t){case 7:n=1;break;case 10:n=2;break;case 6:n=3;break;case 2:n=4;break;default:return false;}
    u32 a=c.r[rn]; for(int k=0;k<2*n;k++){ if(l) c.w[d*2+k]=rd32(c,a+4*k); else wr32(c,a+4*k,c.w[d*2+k]); } if(rm==13) c.r[rn]+=8*n; else if(rm!=15) c.r[rn]+=c.r[rm]; return true; }
  if((i&0xfeb80090)==0xf2800010&&((i>>8)&15)<2){ u32 d=((i>>22)&1)<<4|((i>>12)&15); u32 v=((i>>17)&0x80)|((i>>12)&0x70)|(i&15); for(int k=0;k<((i>>6&1)?4:2);k++) c.w[d*2+k]=v; return true; }
  return false; }
static std::unordered_map<u32,long> watch; static bool watching=false;
static std::vector<uint8_t> hookBit(0x400000); static std::vector<u32>*prof=nullptr; static u32 trapPc=1,trapR0=0,callPc=1; static std::map<std::string,long> callers; static std::string chain(CPU&c);
/* 每个元素的绘制各花多少指令（含下级） */
struct TN{ u32 w,lr,sp; u64 s; int d; }; static bool treeOn=false; static std::vector<TN> tst; struct TR{ int d; u64 n; long k; int ord; }; static std::map<std::pair<u32,int>,TR> tre; static int tord=0; static u32 markPc[8]; static int markN=0; static std::vector<std::pair<int,u64>> markLog;
static inline void treeStep(CPU&c,u32 pc);
static void hook(u32 a,Hook h){ hooks[a]=h; hookBit[(a-BASE)>>1&0x3fffff]=1; }
static void tstep(CPU&c);
static inline void treeStep(CPU&c,u32 pc){ while(!tst.empty()&&pc==tst.back().lr&&c.r[13]==tst.back().sp){ TN q=tst.back(); tst.pop_back(); auto k=std::make_pair(q.w,q.d); auto&r=tre[k]; r.d=q.d; r.n+=c.steps-q.s; r.k++; } if(pc==0x20152074){ TN q{c.r[0],c.r[14]&~1u,c.r[13],c.steps,(int)tst.size()}; tst.push_back(q); auto k=std::make_pair(q.w,q.d); if(!tre.count(k)) tre[k]=TR{q.d,0,0,tord++}; } for(int i=0;i<markN;i++) if(pc==markPc[i]) markLog.push_back({i,c.steps}); }
static bool model=false; static double nsec=0,slowK=1,gpuEnd=0; static u32 addMs=0; static void (*tickF)()=nullptr;
static void step(CPU&c){
  u32 pc=c.r[15]; if(model){ nsec+=pc>=0x20297000||(pc>=0x2004d0a0&&pc<0x2004d3a0)?1.6:21.8*slowK; if(nsec>=1e6) tickF(); } if(pc&1){ c.T=true; pc&=~1u; c.r[15]=pc; } if(watching){ auto z=watch.find(pc); if(z!=watch.end()) z->second++; } if(pc==trapPc) trapR0=c.r[0]; if(pc==callPc) callers[chain(c)]++; if(prof) (*prof)[(pc-BASE)>>2]++; if(treeOn) treeStep(c,pc); if(hookBit[(pc-BASE)>>1&0x3fffff]){ auto h=hooks.find(pc); if(h==hooks.end()) fail(c,"hook bit without hook"); u32 lr=c.r[14]; h->second(c); if(!c.yielded){ c.T=lr&1; c.r[15]=lr&~1u; } return; }
  if(c.T){ tstep(c); return; }
  if(pc&3) fail(c,"unaligned/thumb pc"); u32 i=rd32(c,pc); u32 next=pc+4; c.steps++;
  u32 cc=i>>28;
  if(cc==15){ if((i&0xfff000f0)==0xf5700050||(i&0xfff000f0)==0xf5700040||(i&0xfff000f0)==0xf5700060||(i&0xfd70f000)==0xf550f000||(i&0xfff1fe20)==0xf1000000||(i&0xfff00000)==0xf1000000){c.r[15]=next;return;}
    if((i&0xfe000000)==0xfa000000){ u32 t=pc+8+(((i32)(i<<8)>>6)|((i>>23)&2)); if(hooks.count(t)){ c.r[14]=next; c.r[15]=t; return; } } if((i&0xfe000000)==0xfa000000) { c.r[14]=next; c.T=true; c.r[15]=pc+8+(((i32)(i<<8)>>6)|((i>>23)&2)); return; };
    if(neon(c,i)){c.r[15]=next;return;} fail(c,"unknown insn %08x",i); }
  if(!cond(c,cc)){c.r[15]=next;return;}
  auto R=[&](u32 k)->u32{return k==15?pc+8:c.r[k];};
  u32 op=(i>>25)&7, rn=(i>>16)&15, rd=(i>>12)&15;
  if(op==5){ if(i&0x01000000) c.r[14]=next; c.r[15]=pc+8+((i32)(i<<8)>>6); return; }
  if((i&0x0ffffff0)==0x012fff10||(i&0x0ffffff0)==0x012fff30){ u32 t=R(i&15); if(i&0x20) c.r[14]=next; c.r[15]=t; return; }
  if((i&0x0fb00000)==0x03000000){ u32 v=((i>>4)&0xf000)|(i&0xfff); if(i&0x400000) c.r[rd]=(c.r[rd]&0xffff)|(v<<16); else c.r[rd]=v; c.r[15]=next; return; }
  if((i&0x0fff00ff)==0x032000f0||(i&0x0fffffff)==0x0320f000||(i&0x0fffff00)==0x0320f000){c.r[15]=next;return;}
  if((i&0x0fff0ff0)==0x016f0f10){ u32 v=R(i&15); c.r[rd]=v?__builtin_clz(v):32; c.r[15]=next; return; }
  if((i&0x0f0000f0)==0x00000090){ // multiply / swp
    u32 k=(i>>21)&7, d=rn,n=rd,s=(i>>8)&15,m=i&15; bool S=i>>20&1; u32 a=c.r[m],b=c.r[s];
    switch(k){case 0:c.r[d]=a*b;break;case 1:c.r[d]=a*b+c.r[n];break;case 3:c.r[d]=c.r[n]-a*b;break;
      case 4:{u64 p=(u64)a*b;c.r[n]=(u32)p;c.r[d]=p>>32;break;} case 5:{u64 p=(u64)a*b+(((u64)c.r[d]<<32)|c.r[n]);c.r[n]=(u32)p;c.r[d]=p>>32;break;}
      case 6:{i64 p=(i64)(i32)a*(i32)b;c.r[n]=(u32)p;c.r[d]=(u32)(p>>32);break;} case 7:{i64 p=(i64)(i32)a*(i32)b+(i64)(((u64)c.r[d]<<32)|c.r[n]);c.r[n]=(u32)p;c.r[d]=(u32)(p>>32);break;}
      case 2: if(!(i&0x100000)&&(i&0x0ff000f0)==0x00400090){u64 p=(u64)a*b+c.r[n]+c.r[d];c.r[n]=(u32)p;c.r[d]=p>>32;break;}
      default: fail(c,"mul %08x",i);} if(S&&k<2){c.n=c.r[d]>>31;c.z=!c.r[d];} c.r[15]=next; return; }
  if((i&0x0f900090)==0x01000080){ u32 k=(i>>21)&3,s=(i>>8)&15,m=i&15,d=rn; auto H=[&](u32 v,bool t){return (i32)(int16_t)(t?v>>16:v);}; i32 a,b;
    if(k==1){ b=H(c.r[s],i>>6&1); i64 p=((i64)(i32)c.r[m]*b)>>16; c.r[d]=(u32)p+((i&0x20)?0:c.r[rd]); }
    else { a=H(c.r[m],i>>5&1); b=H(c.r[s],i>>6&1); u32 p=(u32)(a*b); if(k==0) c.r[d]=p+c.r[rd]; else if(k==3) c.r[d]=p; else { i64 q=(i64)(((u64)c.r[d]<<32)|c.r[rd])+(i32)p; c.r[rd]=(u32)q; c.r[d]=(u32)(q>>32);} } c.r[15]=next; return; }
  if((i&0x0f8000f0)==0x01800090){ // ldrex/strex
    u32 sz=(i>>21)&3; bool l=i>>20&1; u32 a=c.r[rn]; if(l) c.r[rd]=sz==0?rd32(c,a):sz==2?rd8(c,a):sz==3?rd16(c,a):(c.r[rd+1]=rd32(c,a+4),rd32(c,a)); else { u32 v=c.r[i&15]; if(sz==0) wr32(c,a,v); else if(sz==2) wr8(c,a,v); else if(sz==3) wr16(c,a,v); else {wr32(c,a,v);wr32(c,a+4,c.r[(i&15)+1]);} c.r[rd]=0; } c.r[15]=next; return; }
  if((i&0x0e000090)==0x00000090){ // halfword / dual
    bool p=i>>24&1,u=i>>23&1,im=i>>22&1,w=i>>21&1,l=i>>20&1; u32 k=(i>>5)&3; u32 off=im?((i>>4)&0xf0)|(i&15):c.r[i&15]; u32 b=R(rn),a=p?(u?b+off:b-off):b; u32 val=0;
    if(l){ val=k==1?rd16(c,a):k==2?(u32)(i32)(int8_t)rd8(c,a):(u32)(i32)(int16_t)rd16(c,a); }
    else if(k==1) wr16(c,a,c.r[rd]); else if(k==2){ u32 x=rd32(c,a),y=rd32(c,a+4); c.r[rd]=x; c.r[rd+1]=y; } else { wr32(c,a,c.r[rd]); wr32(c,a+4,c.r[rd+1]); }
    if(!p||w) c.r[rn]=u?b+off:b-off; if(l) c.r[rd]=val; c.r[15]=next; return; }
  if((i&0x0fbf0fff)==0x010f0000){ c.r[rd]=(u32)c.n<<31|(u32)c.z<<30|(u32)c.c<<29|(u32)c.v<<28|0x1f; c.r[15]=next; return; }
  if((i&0x0fb0fff0)==0x0120f000||(i&0x0fb0f000)==0x0320f000){ c.r[15]=next; return; }
  if(op<=1){ bool co=c.c; u32 b; if(op==1){ u32 k=((i>>8)&15)*2; b=ror(i&255,k); if(k) co=b>>31; } else b=shiftOp(c,i,co); u32 a=rn==15?pc+8:c.r[rn]; bool S=i>>20&1; u32 k=(i>>21)&15,v=0; bool wr=true,lg=false; if(k>=8&&k<=11&&!S) fail(c,"misc insn %08x",i);
    switch(k){case 0:v=a&b;lg=1;break;case 1:v=a^b;lg=1;break;case 2:v=addc(c,a,~b,1,S);break;case 3:v=addc(c,b,~a,1,S);break;case 4:v=addc(c,a,b,0,S);break;case 5:v=addc(c,a,b,c.c,S);break;case 6:v=addc(c,a,~b,c.c,S);break;case 7:v=addc(c,b,~a,c.c,S);break;case 8:v=a&b;lg=1;wr=0;break;case 9:v=a^b;lg=1;wr=0;break;case 10:addc(c,a,~b,1,1);wr=0;break;case 11:addc(c,a,b,0,1);wr=0;break;case 12:v=a|b;lg=1;break;case 13:v=b;lg=1;break;case 14:v=a&~b;lg=1;break;default:v=~b;lg=1;}
    if(lg&&S){c.n=v>>31;c.z=!v;c.c=co;} if(wr&&rd==15){ c.r[15]=v; return; } if(wr) c.r[rd]=v; c.r[15]=next; return; }
  if(op==3&&(i&0x10)){ if(media(c,i)){c.r[15]=next;return;} fail(c,"media insn %08x",i); }
  if(op==2||op==3){ bool p=i>>24&1,u=i>>23&1,B=i>>22&1,w=i>>21&1,l=i>>20&1; bool x; u32 off=op==2?(i&0xfff):shiftOp(c,i,x); u32 b=R(rn),a=p?(u?b+off:b-off):b; u32 v=0; if(l) v=B?rd8(c,a):rd32(c,a); else { u32 s=R(rd); if(B) wr8(c,a,s); else wr32(c,a,s);} if(!p||w) c.r[rn]=u?b+off:b-off; if(l){ if(rd==15){c.r[15]=v;return;} c.r[rd]=v; } c.r[15]=next; return; }
  if(op==4){ bool p=i>>24&1,u=i>>23&1,w=i>>21&1,l=i>>20&1; u32 cnt=__builtin_popcount(i&0xffff); u32 b=c.r[rn],a=u?(p?b+4:b):(p?b-4*cnt:b-4*cnt+4); u32 nb=u?b+4*cnt:b-4*cnt; u32 npc=next; if(l&&w) c.r[rn]=nb; for(int k=0;k<16;k++) if(i>>k&1){ if(l){u32 v=rd32(c,a); if(k==15) npc=v; else c.r[k]=v;} else wr32(c,a,k==15?pc+8:c.r[k]); a+=4; } if(!l&&w) c.r[rn]=nb; c.r[15]=npc; return; }
  if(op>=6&&vfp(c,i)){c.r[15]=next;return;}
  if((i&0x0f000000)==0x0e000000||(i&0x0fe00000)==0x0c400000){ c.r[15]=next; return; } // coprocessor / cache maintenance: ignore
  fail(c,"unknown insn %08x",i); }
static u32 call(CPU&c,u32 f,std::vector<u32> a={},u64 lim=80000000){ u32 sp=c.r[13]; for(size_t k=0;k<4&&k<a.size();k++) c.r[k]=a[k]; if(a.size()>4){ c.r[13]-=4*(a.size()-4)+((a.size()&1)?4:0); for(size_t k=4;k<a.size();k++) wr32(c,c.r[13]+4*(k-4),a[k]); }
  c.r[14]=RET; c.r[15]=f; u64 s0=c.steps; while((c.r[15]&~1u)!=RET){ step(c); if(c.yielded) return 0; if(c.steps-s0>lim) fail(c,"too many steps"); } if(a.size()>4) c.r[13]=sp; if(c.r[13]!=sp) fail(c,"stack not restored %08x %08x",c.r[13],sp); return c.r[0]; }

static std::string chain(CPU&c){ char t[160]; int n=snprintf(t,160,"%08x",c.r[14]); int k=0; for(u32 a=c.r[13];a<c.r[13]+0x200&&k<4;a+=4){ u32 v; memcpy(&v,&M[a-BASE],4); if(v>=0x20040000&&v<0x20297000&&!(v&3)){ u32 w; memcpy(&w,&M[v-4-BASE],4); if((w&0x0f000000)==0x0b000000||(w&0x0ffffff0)==0x012fff30){ n+=snprintf(t+n,160-n," < %08x",v); k++; } } } return t; }
