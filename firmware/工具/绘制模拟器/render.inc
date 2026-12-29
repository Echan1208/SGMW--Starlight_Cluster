// 真正把画面画出来的显卡替身：命令 render 文件 帧数；每次 vgFinish 存一帧 RGB
struct RP{ u32 dt; float sc,bi; std::vector<unsigned char> cmd; std::vector<float> xy; }; struct V2{ float x,y; };
static bool rend=false; static int rendN=0; static FILE*rf_=nullptr; static std::vector<unsigned char> fbR(1280*480*3,0); static std::map<u32,RP> rpath; static std::map<u64,u32> rglyph; static std::map<u32,int> vgi; static std::map<int,std::array<float,9>> mtx; static float clr[4]={0,0,0,1},pnt[4]={0,0,0,1},maskA=1; static std::vector<std::array<int,4>> scL; /* 裁剪框：程序用 vgSetiv(0x1106, 4×个数, 框) 一次给好几个，只有框里的点能改 */ static bool scT[1280*480]; static bool scOn=false; static long rWarn=0; static std::map<std::string,long> rcount;
auto clipR=[&](int&x0,int&y0,int&x1,int&y1){ x0=std::max(x0,0); y0=std::max(y0,0); x1=std::min(x1,1280); y1=std::min(y1,480); scOn=vgi[0x1131]&&!scL.empty(); if(scOn){ int a=1280,b=480,c=0,d=0; for(auto&q:scL){ a=std::min(a,q[0]); b=std::min(b,q[1]); c=std::max(c,q[0]+q[2]); d=std::max(d,q[1]+q[3]); } x0=std::max(x0,a); y0=std::max(y0,b); x1=std::min(x1,c); y1=std::min(y1,d); } };
auto blendR=[&](int x,int y,const float*rgb,float a){ if(scOn&&!scT[y*1280+x]) return; if(vgi[0x1130]) a*=maskA; unsigned char*p=&fbR[(y*1280+x)*3]; for(int k=0;k<3;k++) p[k]=(unsigned char)lrintf(std::min(255.0f,std::max(0.0f,rgb[k]*a+p[k]*(1-a)))); };
auto fillR=[&](const RP&p,const std::array<float,9>&m){ // 非零环绕，16x16 采样
  std::vector<std::vector<V2>> poly; V2 cur{0,0},st{0,0}; size_t k=0; auto T=[&](float x,float y){ x=x*p.sc+p.bi; y=y*p.sc+p.bi; return V2{m[0]*x+m[3]*y+m[6],m[1]*x+m[4]*y+m[7]}; };
  for(unsigned char c0:p.cmd){ int c=c0&~1; bool rel=c0&1; if(rel&&c) rWarn++; if(c==0){ if(poly.size()) poly.back().push_back(st); cur=st; } else if(c==2){ cur=st=T(p.xy[k],p.xy[k+1]); k+=2; poly.push_back({cur}); } else if(c==4){ cur=T(p.xy[k],p.xy[k+1]); k+=2; if(poly.empty()) poly.push_back({st}); poly.back().push_back(cur); }
    else if(c==10){ V2 q=T(p.xy[k],p.xy[k+1]),e=T(p.xy[k+2],p.xy[k+3]); k+=4; for(int i=1;i<=24;i++){ float t=i/24.0f,u=1-t; poly.back().push_back({u*u*cur.x+2*u*t*q.x+t*t*e.x,u*u*cur.y+2*u*t*q.y+t*t*e.y}); } cur=e; }
    else if(c==12){ V2 a=T(p.xy[k],p.xy[k+1]),b=T(p.xy[k+2],p.xy[k+3]),e=T(p.xy[k+4],p.xy[k+5]); k+=6; for(int i=1;i<=24;i++){ float t=i/24.0f,u=1-t; poly.back().push_back({u*u*u*cur.x+3*u*u*t*a.x+3*u*t*t*b.x+t*t*t*e.x,u*u*u*cur.y+3*u*u*t*a.y+3*u*t*t*b.y+t*t*t*e.y}); } cur=e; } else { rWarn++; return; } }
  float X0=1e9,Y0=1e9,X1=-1e9,Y1=-1e9; for(auto&q:poly) for(auto&v:q){ X0=std::min(X0,v.x); X1=std::max(X1,v.x); Y0=std::min(Y0,v.y); Y1=std::max(Y1,v.y); } int x0=(int)floorf(X0),y0=(int)floorf(Y0),x1=(int)ceilf(X1)+1,y1=(int)ceilf(Y1)+1; clipR(x0,y0,x1,y1); if(x0>=x1) return; float rgb[3]={pnt[0]*255,pnt[1]*255,pnt[2]*255}; std::vector<int> cov(x1-x0);
  for(int y=y0;y<y1;y++){ std::fill(cov.begin(),cov.end(),0); for(int s=0;s<16;s++){ float Y=y+(s+.5f)/16; std::vector<std::pair<float,int>> c; for(auto&q:poly) for(size_t i=0;i<q.size();i++){ V2 a=q[i],b=q[(i+1)%q.size()]; if((a.y<=Y)!=(b.y<=Y)) c.push_back({a.x+(b.x-a.x)*(Y-a.y)/(b.y-a.y),a.y<b.y?1:-1}); } std::sort(c.begin(),c.end()); int w=0; for(size_t i=0;i+1<c.size();i++){ w+=c[i].second; if(!w) continue; int a=std::max((int)ceilf(c[i].first*16-.5f),x0*16),b=std::min((int)ceilf(c[i+1].first*16-.5f),x1*16); for(int t=a;t<b;t++) cov[(t>>4)-x0]++; } } for(int x=x0;x<x1;x++) if(cov[x-x0]) blendR(x,y,rgb,pnt[3]*cov[x-x0]/256); } };
auto wrap=[&](u32 a,std::function<void(CPU&)> f){ Hook o=hooks[a]; hook(a,[f,o](CPU&c){ if(rend) f(c); o(c); }); };
auto rdf=[&](u32 a){ float f; u32 v=get32(a); memcpy(&f,&v,4); return f; }; auto curM=[&]()->std::array<float,9>&{ return mtx[vgi[0x1100]]; };
for(int i=0x1400;i<0x1406;i++) mtx[i]={1,0,0,0,1,0,0,0,1};
wrap(0x2009b308,[&](CPU&c){ vgi[c.r[0]]=c.r[1]; }); { Hook o=hooks[0x2009b4f4]; hook(0x2009b4f4,[o](CPU&c){ if(rend) c.r[0]=vgi[c.r[0]]; else o(c); }); }
hook(0x2009b308,[o=hooks[0x2009b308]](CPU&c){ if(!rend) vgi[c.r[0]]=c.r[1]; o(c); });
hook(0x2009b448,[&,o=hooks[0x2009b448]](CPU&c){ if(c.r[0]==0x1106){ scL.clear(); memset(scT,0,sizeof scT); for(u32 k=0;k+3<c.r[1];k+=4){ std::array<int,4> q; for(int j=0;j<4;j++) q[j]=(int)get32(c.r[2]+4*(k+j)); scL.push_back(q); for(int y=std::max(q[1],0);y<std::min(q[1]+q[3],480);y++) for(int x=std::max(q[0],0);x<std::min(q[0]+q[2],1280);x++) scT[y*1280+x]=true; } } if(o) o(c); else c.r[0]=0; });
wrap(0x2009b3a4,[&](CPU&c){ if(c.r[0]==0x1121) for(int k=0;k<4;k++) clr[k]=rdf(c.r[2]+4*k); });
wrap(0x2009b674,[&](CPU&c){ if(c.r[1]==0x1A01) for(int k=0;k<4;k++) pnt[k]=rdf(c.r[3]+4*k); });
wrap(0x2009c820,[&](CPU&c){ for(int k=0;k<9;k++) curM()[k]=rdf(c.r[0]+4*k); }); wrap(0x2009c7b8,[&](CPU&){ curM()={1,0,0,0,1,0,0,0,1}; });
wrap(0x2009c97c,[&](CPU&c){ auto&m=curM(); float x=F(c,0),y=F(c,1); for(int k=0;k<3;k++) m[6+k]+=m[k]*x+m[3+k]*y; });
wrap(0x2009ca74,[&](CPU&c){ auto&m=curM(); float x=F(c,0),y=F(c,1); for(int k=0;k<3;k++){ m[k]*=x; m[3+k]*=y; } });
wrap(0x2009d12c,[&](CPU&c){ maskA=F(c,0); }); wrap(0x2009d678,[&](CPU&c){ int x0=c.r[0],y0=c.r[1],x1=x0+(int)c.r[2],y1=y0+(int)c.r[3]; clipR(x0,y0,x1,y1); rcount["清色块"]++; for(int y=y0;y<y1;y++) for(int x=x0;x<x1;x++) if(!scOn||scT[y*1280+x]) for(int k=0;k<3;k++) fbR[(y*1280+x)*3+k]=(unsigned char)lrintf(clr[k]*255); });
static float pSc=1,pBi=0; static u32 pDt=1; { Hook o=hooks[0x20098738]; hook(0x20098738,[&,o](CPU&c){ u32 dt=c.r[1]; float s=F(c,0),b=F(c,1); o(c); rpath[c.r[0]]=RP{dt,s,b,{},{}}; }); }
{ Hook o=hooks[0x20098bd4]; hook(0x20098bd4,[&,o](CPU&c){ auto&p=rpath[c.r[0]]; static const int nn[]={0,2,2,1,1,4,6,2,4,5,5,5,5}; u32 n=c.r[1],d=c.r[3]; for(u32 i=0;i<n;i++){ unsigned char q=M[c.r[2]+i-BASE]; p.cmd.push_back(q); int k=nn[std::min(12,q>>1)]; while(k--){ if(p.dt==1){ p.xy.push_back((float)(short)(M[d-BASE]|M[d+1-BASE]<<8)); d+=2; } else { p.xy.push_back(rdf(d)); d+=4; } } } o(c); }); }
hook(0x20096670,[&,o=hooks[0x20096670]](CPU&c){ rglyph[(u64)c.r[0]<<32|c.r[1]]=c.r[2]; o(c); });
wrap(0x20096b74,[&](CPU&c){ auto g=rglyph.find((u64)c.r[0]<<32|c.r[1]); rcount["字"]++; if(g==rglyph.end()){ rWarn++; return; } fillR(rpath[g->second],curM()); });
wrap(0x200995d8,[&](CPU&c){ rcount["图形"]++; fillR(rpath[c.r[0]],curM()); });
wrap(0x200a0184,[&](CPU&c){ rcount["图"]++; int w=sp(c,2),h=sp(c,3),ox=sp(c,0),oy=sp(c,1),W=c.r[1],H=c.r[2],st=c.r[3]; u32 fm=sp(c,5),px=c.r[0]; auto&m=curM(); float a=m[0],d=m[4],e=m[6],f=m[7]; if(m[1]||m[3]) rWarn++; int x0=(int)ceilf(e-.5f),y0=(int)ceilf(f-.5f),x1=(int)ceilf(e+w*a-.5f),y1=(int)ceilf(f+h*d-.5f); clipR(x0,y0,x1,y1);
  auto get=[&](int x,int y,float*o){ x=std::min(std::max(x,0),W-1); y=std::min(std::max(y,0),H-1); u32 v=get32(px+y*st+4*x); float al=fm==66||(fm!=193&&fm!=65)?255:v>>24; if(fm==65){ o[0]=v>>16&255; o[1]=v>>8&255; o[2]=v&255; } else { o[0]=v&255; o[1]=v>>8&255; o[2]=v>>16&255; } o[3]=al/255; };
  bool one=a==1&&d==1&&e==floorf(e)&&f==floorf(f); for(int y=y0;y<y1;y++) for(int x=x0;x<x1;x++){ float q[4]; float u=(x+.5f-e)/a,v=(y+.5f-f)/d; if(one) get(ox+(int)u,oy+(int)v,q); else { u-=.5f; v-=.5f; int iu=(int)floorf(u),iv=(int)floorf(v); float fu=u-iu,fv=v-iv,s[4]={0,0,0,0}; for(int k=0;k<4;k++){ float z[4]; get(ox+iu+(k&1),oy+iv+(k>>1),z); float ww=(k&1?fu:1-fu)*(k>>1?fv:1-fv)*z[3]; for(int j=0;j<3;j++) s[j]+=z[j]*ww; s[3]+=ww; } if(s[3]<=0) continue; for(int j=0;j<3;j++) q[j]=s[j]/s[3]; q[3]=s[3]; } if(q[3]>0) blendR(x,y,q,q[3]); } });
static std::vector<std::pair<double,int>> stV; hook(0x200a05ac,[&,o=hooks[0x200a05ac]](CPU&c){ stV.push_back({(ui.steps-stF)/1e6,(int)M[OFF["rip"]-BASE]}); stF=ui.steps; o(c); });
hook(0x20097eb0,[&,o=hooks[0x20097eb0]](CPU&c){ if(rend&&rf_&&rendN>0){ unsigned char t[8]={0}; u32 k=nowMs; memcpy(t,&k,4); t[4]=M[OFF["rip"]-BASE]; t[5]=M[OFF["pg"]-BASE]; fwrite(t,1,8,rf_); fwrite(fbR.data(),1,fbR.size(),rf_); rendN--; } o(c); });

/* 显卡在用的那张整屏图，等它画完之前处理器不许改 */
static u64 flatSum=0; static u32 flatAt=0; static long raceN=0,raceOk=0; auto sumF=[&](u32 a){ u64 h=1469598103934665603ull; for(u32 i=0;i<1280*480;i+=1){ u32 v; memcpy(&v,&M[a-BASE+4*i],4); h=(h^v)*1099511628211ull; } return h; };
hook(0x200a0184,[&,o=hooks[0x200a0184]](CPU&c){ u32 f=get32(OFF["flat"]); if(f&&c.r[0]==f&&c.r[1]==1280){ flatAt=f; flatSum=sumF(f); } o(c); });
hook(0x20097eb0,[&,o=hooks[0x20097eb0]](CPU&c){ if(flatAt){ if(sumF(flatAt)!=flatSum) raceN++; else raceOk++; flatAt=0; } o(c); });

/* 每帧搬画面时把拼好的整屏图存下来（FLAT=文件），给 v9 / v10 逐点对照 */
static FILE*ff_=getenv("FLAT")?fopen(getenv("FLAT"),"wb"):nullptr; static int ffN=0; hook(0x200a05ac,[&,o=hooks[0x200a05ac]](CPU&c){ u32 f=get32(OFF["flat"]); if(ff_&&rend&&f&&M[OFF["rip"]-BASE]&&ffN<60){ ffN++; u32 k[2]={nowMs,M[OFF["pg"]-BASE]}; fwrite(k,1,8,ff_); fwrite(&M[f-BASE],1,1280*480*4,ff_); } o(c); });

/* 计时模型（MODEL=抢内存的倍数）：每百万条指令 22.5 毫秒，清屏和每个光环 3 毫秒，整屏图交出去后显卡再画 11 毫秒，搬画面 7.6 毫秒 —— 都是 v9 在车上量出来的 */
static double gpuPx=0; static double mdR=getenv("RING")?atof(getenv("RING")):3; static double mdK=getenv("MODEL")?atof(getenv("MODEL")):0; static std::vector<double> mdT; static double mdW=0; tickF=[](){ while(nsec>=1e6){ nsec-=1e6; nowMs++; } put32(0x2207e8d0,nowMs); };
if(cmd_model){ auto spend=[&](double ms){ nsec+=ms*1e6; if(nsec>=1e6) tickF(); }; auto now=[&](){ return nowMs+nsec/1e6; };
  auto rip=[&](){ return M[OFF["rip"]-BASE]!=0; };
  hook(0x200a0184,[&,spend,now,rip,o=hooks[0x200a0184]](CPU&c){ bool fl=c.r[0]==get32(OFF["flat"]); double px; { int w=sp(c,2),h=sp(c,3); auto&m=curM(); int x0=(int)ceilf(m[6]-.5f),y0=(int)ceilf(m[7]-.5f),x1=(int)ceilf(m[6]+w*m[0]-.5f),y1=(int)ceilf(m[7]+h*m[4]-.5f); clipR(x0,y0,x1,y1); px=std::max(0,x1-x0)*(double)std::max(0,y1-y0); } o(c); if(!rip()) spend(.4); else { spend(.2); gpuEnd=std::max(gpuEnd,now())+px/614400*11*(fl?1:mdR); gpuPx+=px; if(fl) slowK=mdK; } });
  hook(0x2009d678,[&,spend,rip,o=hooks[0x2009d678]](CPU&c){ o(c); if(rip()&&c.r[2]>=1280) gpuEnd=std::max(gpuEnd,now())+2.5; });
  hook(0x20097eb0,[&,spend,now,o=hooks[0x20097eb0]](CPU&c){ o(c); slowK=1; double w=gpuEnd-now(); if(w>0){ mdW+=w; spend(w); } });
  hook(0x200a05ac,[&,spend,now,rip,o=hooks[0x200a05ac]](CPU&c){ int a=costN,b=costR; costN=costR=0; o(c); costN=a; costR=b; spend(7.6); if(rip()) mdT.push_back(now()); }); }
