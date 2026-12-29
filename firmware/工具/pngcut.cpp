// 把一张带透明的大图按清单切成单张 RGBA PNG：pngcut 大图.png 清单.txt 输出目录
#include <zlib.h>
#include <cstdio>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <vector>
#include <string>
#include <fstream>
#include <iostream>
#include <thread>
#include <atomic>
typedef unsigned char u8; typedef std::vector<u8> V; using std::string;
static unsigned be(const u8*p){return p[0]<<24|p[1]<<16|p[2]<<8|p[3];}
static void put(V&o,unsigned v){for(int s=24;s>=0;s-=8)o.push_back(v>>s);}
static int pa(int a,int b,int c){int p=a+b-c,x=abs(p-a),y=abs(p-b),z=abs(p-c);return x<=y&&x<=z?a:y<=z?b:c;}
bool load(const char*f,int&w,int&h,V&px){ std::ifstream i(f,std::ios::binary); V d((std::istreambuf_iterator<char>(i)),{}); if(d.size()<33||memcmp(&d[1],"PNG",3)) return false; w=be(&d[16]);h=be(&d[20]); int ct=d[25],bpp=ct==6?4:ct==2?3:0; if(d[24]!=8||!bpp||d[28]) return false;
  V z; for(size_t p=8;p+8<d.size();){unsigned n=be(&d[p]); if(!memcmp(&d[p+4],"IDAT",4)) z.insert(z.end(),d.begin()+p+8,d.begin()+p+8+n); p+=12+n;}
  V r((size_t)(w*bpp+1)*h); uLongf n=r.size(); if(uncompress(r.data(),&n,z.data(),z.size())!=Z_OK) return false; px.assign((size_t)w*h*4,255); V prev(w*bpp,0),cur(w*bpp);
  for(int y=0;y<h;y++){ u8*s=&r[(size_t)y*(w*bpp+1)]; int t=*s++; for(int x=0;x<w*bpp;x++){int a=x>=bpp?cur[x-bpp]:0,b=prev[x],c=x>=bpp?prev[x-bpp]:0; cur[x]=s[x]+(t==0?0:t==1?a:t==2?b:t==3?(a+b)/2:pa(a,b,c));} for(int x=0;x<w;x++) memcpy(&px[((size_t)y*w+x)*4],&cur[x*bpp],bpp); prev=cur; } return true; }
/* 每种滤法各压一遍，留最小的：整张用同一种（0–4），或逐行挑 */
void save(const string&f,int w,int h,const V&px){ V z; for(int m=0;m<6;m++){ V raw; raw.reserve((size_t)(w*4+1)*h); for(int y=0;y<h;y++){ const u8*c=&px[(size_t)y*w*4],*p=y?c-w*4:nullptr; V best; long bs=-1; for(int t=m<5?m:0;t<(m<5?m+1:5);t++){ V l(1,t); long s=0; for(int x=0;x<w*4;x++){int a=x>3?c[x-4]:0,b=p?p[x]:0,cc=p&&x>3?p[x-4]:0; u8 v=c[x]-(t==0?0:t==1?a:t==2?b:t==3?(a+b)/2:pa(a,b,cc)); l.push_back(v); s+=abs((signed char)v);} if(bs<0||s<bs){bs=s;best=l;} } raw.insert(raw.end(),best.begin(),best.end()); }
    uLongf n=compressBound(raw.size()); V q(n); compress2(q.data(),&n,raw.data(),raw.size(),9); q.resize(n); if(z.empty()||q.size()<z.size()) z.swap(q); }
  V o={137,80,78,71,13,10,26,10}; auto ch=[&](const char*t,const V&d){put(o,d.size()); size_t s=o.size(); o.insert(o.end(),t,t+4); o.insert(o.end(),d.begin(),d.end()); put(o,crc32(0,&o[s],o.size()-s));}; V ih; put(ih,w);put(ih,h); ih.insert(ih.end(),{8,6,0,0,0}); ch("IHDR",ih); ch("IDAT",z); ch("IEND",{}); std::ofstream(f,std::ios::binary).write((char*)o.data(),o.size()); }
// 半椭圆光晕（圆心在底边中点）+ 斜纹，垫在已有内容下面；颜色固定、只变透明度，压缩率高
void glow(V&o,int w,int h,int r,int g,int b,float A,float hk){ static const float st[7]={1,1,.4f,0,0,0,0}; int c[3]={r,g,b};
  for(int y=0;y<h;y++) for(int x=0;x<w;x++){ float dx=(x+.5f-w/2.f)/(w/2.f),dy=(y+.5f-h)/h,q=sqrtf(dx*dx+dy*dy); float a=0; if(q<1){ a=A*powf(1-q,1.35f)*(1+.35f*q); float m=q<.55f?1-.2f*q/.55f:.8f*(1-q)/.45f; a*=1-hk*m*st[(x+y)%7]; }
    u8*p=&o[((size_t)y*w+x)*4]; float ao=p[3]/255.f,t=ao+a*(1-ao); for(int k=0;k<3;k++) p[k]=t>0?(u8)lroundf((p[k]*ao+c[k]*a*(1-ao))/t):0; p[3]=(u8)lroundf(t*255); } }
/* 水波纹的光环直接算出来（浏览器画渐变会加噪点，压不小）：前沿陡、后面拖尾；白天底色亮，金色更浓 */
void ring(V&o,int w,int h,int day,int lv){ static const float P[4]={0,.22f,.5f,1},C[2][4][3]={{{255,240,152},{255,204,48},{255,156,6},{196,98,0}},{{255,206,40},{255,172,8},{246,132,0},{214,98,0}}}; float A=(12-lv)/12.f;
  for(int y=0;y<h;y++) for(int x=0;x<w;x++){ float r=hypotf(x+.5f-w/2.f,y+.5f-h/2.f)/(w/2.f),k=r<.8f?(.8f-r)/.52f:(r-.8f)/.17f,v=k>=1?0:r<.8f?powf(1-k,1.5f):powf(1-k*k,1.6f),q=roundf(fminf(1,k*.9f+(1-A)*.6f)*24)/24; int i=q<=P[1]?0:q<=P[2]?1:2; float t=(q-P[i])/(P[i+1]-P[i]); u8*p=&o[((size_t)y*w+x)*4]; p[3]=std::min(255,(int)lroundf(v*A*64)*4); for(int c=0;c<3;c++) p[c]=(u8)lroundf(C[day][i][c]+(C[day][i+1][c]-C[day][i][c])*t); } }
/* 开圆孔的板子：颜色并到偶数、孔边的透明度并成 16 档，看不出差别，文件小一半 */
void board(V&o){ for(size_t i=0;i<o.size();i+=4){ int a=(o[i+3]+8)/17*17; if(a>=250) a=255; o[i+3]=a; for(int c=0;c<3;c++) o[i+c]=o[i+c]<8?o[i+c]:std::min(255,(o[i+c]+1)&~1); } }
int main(int c,char**v){ int W,H; V px; if(!load(v[1],W,H,px)){puts("读不了大图");return 1;} struct J{string n;int x,y,w,h;int r,g,b;float a,k;}; std::vector<J> js; std::ifstream l(v[2]); J j; while(l>>j.n>>j.x>>j.y>>j.w>>j.h>>j.r>>j.g>>j.b>>j.a>>j.k) js.push_back(j); std::atomic<int> k{0}; std::atomic<int> bad{0}; std::vector<std::thread> ts;
  for(int i=0;i<6;i++) ts.emplace_back([&]{ for(int q;(q=k++)<(int)js.size();){ auto&j=js[q]; if(j.x+j.w>W||j.y+j.h>H){bad++;continue;} V o((size_t)j.w*j.h*4); for(int y=0;y<j.h;y++) memcpy(&o[(size_t)y*j.w*4],&px[((size_t)(j.y+y)*W+j.x)*4],j.w*4); if(j.a>0) glow(o,j.w,j.h,j.r,j.g,j.b,j.a,j.k); if(j.n.substr(0,6)=="MiRing") ring(o,j.w,j.h,j.n[6]=='2',j.n[7]-'A'); if(j.n.substr(0,6)=="MiDots") board(o); for(size_t i=0;i<o.size();i+=4) if(!o[i+3]) o[i]=o[i+1]=o[i+2]=0; save(string(v[3])+"/"+j.n+".png",j.w,j.h,o);} }); for(auto&t:ts)t.join(); printf("切出 %zu 张，越界 %d\n",js.size(),(int)bad); return bad; }
