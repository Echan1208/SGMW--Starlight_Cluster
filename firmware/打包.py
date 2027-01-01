#!/usr/bin/env python3
"""用 update_mi.bin 做出车机能识别的升级包，并逐项核对。用法：python3 打包.py 工作目录 版本号 [2025|2324] [辅助驾驶]
2025：2025 款车机（安卓 13），配置里叫 ICsystem；2324：23/24 款车机（安卓 9），配置里叫 ICSystem（S 大写）。仪表收到的文件完全一样，只有车机看的配置不同"""
import sys,os,struct,zipfile,hashlib,zlib,re,json,shutil
HERE=os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0,HERE+'/工具'); import lay
from pkg import rom_entries
W=os.path.abspath(sys.argv[1]); V=sys.argv[2]; CAR=sys.argv[3] if len(sys.argv)>3 else '2025'; ADAS=sys.argv[4:]==['辅助驾驶']; assert ADAS or not sys.argv[4:],sys.argv
ECU,NAME,TAG={'2025':('ICsystem','V2.71','ic_V2.71'+'MA'[ADAS]+V.lstrip('v')),'2324':('ICSystem','V2.81','ic_V2.81')}[CAR]
FW=HERE+'/build'; SRC=FW+'/V2.71_改版_2025车机可识别/update'; DST=f'{FW}/{NAME}_小米主题_{V}_{"辅助驾驶版_"*ADAS}{CAR}车机可识别/update'
TB=[]
for i in range(256):
    c=i<<24
    for _ in range(8): c=((c<<1)^0x04c11db7 if c&0x80000000 else c<<1)&0xffffffff
    TB.append(c)
def crc(b,c=0xffffffff):
    for x in b: c=((c<<8)&0xffffffff)^TB[(c>>24)^x]
    return c
os.makedirs(DST,exist_ok=True)
src=zipfile.ZipFile(SRC+'/instrument.zip'); up=open(W+'/update_mi.bin','rb').read()
with zipfile.ZipFile(DST+'/instrument.zip','w',zipfile.ZIP_DEFLATED,compresslevel=9) as z:
    for i in src.infolist():
        n=zipfile.ZipInfo(i.filename,i.date_time); n.compress_type=8; n.create_system=0; n.external_attr=i.external_attr
        z.writestr(n,up if i.filename=='update.bin' else src.read(i.filename))
zb=open(DST+'/instrument.zip','rb').read(); open(DST+'/md5.txt','w').write(hashlib.md5(zb).hexdigest().upper()+'\n')
shutil.copyfile(SRC+'/instrument_versions.txt',DST+'/instrument_versions.txt')
cfg=open(SRC+'/update_config.txt','rb').read(); assert cfg.count(b'"ic_V2.71"')==1; assert cfg.count(b'"ICsystem"')==1; open(DST+'/update_config.txt','wb').write(cfg.replace(b'"ic_V2.71"',b'"%s"'%TAG.encode()).replace(b'"ICsystem"',b'"%s"'%ECU.encode()))
# ---------------- 核对（全部从成品重新读） ----------------
ok=True
def chk(t,c,d=''):
    global ok; ok&=bool(c); print(('通过  ' if c else '失败  ')+t,d)
z=zipfile.ZipFile(DST+'/instrument.zip'); chk('压缩包完整',z.testzip() is None); U=z.read('update.bin'); O=src.read('update.bin')
chk('压缩包校验码',open(DST+'/md5.txt').read().strip()==hashlib.md5(open(DST+'/instrument.zip','rb').read()).hexdigest().upper())
chk('文件清单与原包一致',[i.filename for i in z.infolist()]==[i.filename for i in src.infolist()])
chk('单片机程序未改动',z.read('mcuapp.bin')==src.read('mcuapp.bin'))
C,C0=json.loads(open(DST+'/update_config.txt').read()),json.loads(cfg); e=C['ecus'][0]; chk('配置只改了部件名和版本名',e['ecuName']==ECU and e['targetVersion']==TAG and {**e,'ecuName':0,'targetVersion':0}=={**C0['ecus'][0],'ecuName':0,'targetVersion':0} and C['partNumber']==C0['partNumber'],(ECU,TAG))
f=bytearray(U); f[12:16]=bytes(4); chk('升级文件校验码',crc(f)==struct.unpack('<I',U[12:16])[0]); chk('硬件标识和长度',U[:8]==O[:8] and U[0x10:0x18]==O[0x10:0x18] and struct.unpack('<I',U[8:12])[0]==len(U),U[0x10:0x18]); chk('不大于 V2.71',len(U)<=len(O),f'{len(U)} / {len(O)}')
P=[struct.unpack('<III',U[0x18+12*i:0x24+12*i]) for i in range(struct.unpack('<I',U[4:8])[0])]; Q=[struct.unpack('<III',O[0x18+12*i:0x24+12*i]) for i in range(len(P))]
chk('各部分位置不变',[p[:2] for p in P]==[p[:2] for p in Q]); part=lambda B,T,o:next(B[a:a+s] for _,a,s in T if a==o)
chk('开机动画未改动',part(U,P,0x3c0000)==part(O,Q,0x3c0000)); chk('空隙区域一致',U[0x100:0x40000]==O[0x100:0x40000] and U[0x3c0000+0x96ad0:0x4c0000]==O[0x3c0000+0x96ad0:0x4c0000])
A,B=part(U,P,0x40000),part(O,Q,0x40000); d=[i for i in range(0,len(B),4) if A[i:i+4]!=B[i:i+4]]; print('      程序里改动的位置：',' '.join('%08x'%(0x20000000+i) for i in d)); chk('程序改动和补丁清单逐个一致',['%08x'%(0x20000000+i) for i in d]==open(W+'/patches.txt').read().split(),f'{len(d)} 处'); chk('程序没有伸进数据区和下一个分区',len(A)<=0x29f000 and 0x40000+len(A)<=0x3c0000,hex(0x20000000+len(A)))
R,S=part(U,P,0x4c0000),part(O,Q,0x4c0000); g=bytearray(R); g[12:16]=bytes(4); chk('资源包校验码',crc(g)==struct.unpack('<I',R[12:16])[0]); E,F=rom_entries(R),rom_entries(S)
X9=[e[0] for e in E][len(F):]; chk('原有资源文件名和顺序不变，新图片只接在末尾',[e[0] for e in E][:len(F)]==[e[0] for e in F] and all(re.fullmatch(r'assets/default/raw/images/xx/(Mi|Music|Map)\w+\.png',n) and len(n)<64 for n in X9) and len({e[0] for e in E})==len(E) and struct.unpack('<I',R[4:8])[0]==len(E) and E[0][1]>=16+72*len(E),f'{len(F)} + {len(X9)}'); chk('资源对齐且不重叠',all(e[1]%64==0 for e in E) and all(a[1]+a[2]<=b[1] for a,b in zip(E,E[1:])) and E[-1][1]+E[-1][2]<=len(R))
new={n:R[o:o+s] for n,o,s in E}; old={n:S[o:o+s] for n,o,s in F}; ch=[n for n in new if new[n]!=old.get(n)]; chk('只改了图片和行车页布局',all(n.endswith('.png') or n.endswith('driving_page.bin') for n in ch),f'改动 {len(ch)} 个')
bad=[]; dim={}
for n,b in new.items():
    if not n.endswith('.png'): continue
    try:
        w,h,bd,ct,_,_,il=struct.unpack('>IIBBBBB',b[16:29]); p=8; I=b''; end=False
        while p<len(b):
            l,=struct.unpack('>I',b[p:p+4]); t=b[p+4:p+8]; q=b[p+8:p+8+l]; assert zlib.crc32(t+q)==struct.unpack('>I',b[p+8+l:p+12+l])[0]; I+=q if t==b'IDAT' else b''; end|=t==b'IEND'; p+=12+l
        assert end and bd==8 and il==0 and len(zlib.decompress(I))==(w*{6:4,2:3}[ct]+1)*h and w<=1280 and h<=480
        if n in ch: assert ct==6
    except Exception as e: bad.append((n,repr(e)))
    dim[n.split('/')[-1][:-4]]=(w,h)
chk('全部图片能完整解码',not bad,bad[:3] or len(dim)); T=lay.load(new['assets/default/raw/ui/driving_page.bin']); T0=lay.load(old['assets/default/raw/ui/driving_page.bin']); X=[]
def walk(w,ox,oy,L):
    a=dict(w['p']); L.append((a.get('name'),w,a,ox+w['x'],oy+w['y'])); [walk(c,ox+w['x'],oy+w['y'],L) for c in w['c']]; return L
L,L0=walk(T,0,0,[]),walk(T0,0,0,[]); N,N0=[x[0] for x in L],[x[0] for x in L0]; chk('布局元素一个不少、不重名',set(N0)<=set(N) and len(N)==len(set(N)),f'{len(N0)} -> {len(N)}，新增 {sorted(set(N)-set(N0))}')
out=[(n,x,y,w['w'],w['h']) for n,w,a,x,y in L if n!='driving_page' and w['t']!='label' and (x<0 or y<0 or x+w['w']>1280 or y+w['h']>480)]; out0=[x[0] for x in L0 if x[0]!='driving_page' and x[1]['t']!='label' and (x[3]<0 or x[4]<0 or x[3]+x[1]['w']>1280 or x[4]+x[1]['h']>480)]
RING=[('MiRing%d'%k,0,0,1280,500) for k in range(3)]   # 光环以车速中心（y=250）放大，框故意比屏幕高 20 像素，画的时候被屏幕边缘裁掉
RING+=[(n,1280,0,16,16) for n in ('BgDrivingAdorn_L','BgDrivingAdorn_R','BgDrivingAdorn_B','DrivingBg_Lane','Power_img','SubpageICON_EV','SubpageICON_PHEV','EngyFlwCarMod','EngyTransCar','EngyFlwEngine','EngyFlwBat_NotWork','EngyFlwBat_Bg','EngyFlwBat_HighLight')]   # 用不到的图，故意放在屏幕外，不用画（能量流图那几张已经并进底图）
LN=[next((x,y,w['w'],w['h']) for n,w,a,x,y in L if n==k) for k in ('DrivingBg_Lane','ADAS_LaneL','ADAS_LaneR','Speed_dat','Speed_unit')]
chk('辅助驾驶版有路面和车道线、车速放高' if ADAS else '普通版没有路面和车道线',LN==([(512,274,256,154),(512,274,110,154),(658,274,110,154),(480,78,320,184),(611,234,58,32)] if ADAS else [(1280,0,16,16),(512,412,16,16),(752,412,16,16),(480,100,320,184),(611,265,58,32)]) and all((dim['ADAS_Lane%sLine%s%s'%(k,s,c)]==((110,154) if ADAS else (16,16))) for k in ('Solid','Dotted') for s in 'LR' for c in 'BGRY'),LN); chk('程序里的车速高度和布局一致',struct.unpack('<I',A[0x2868d4:0x2868d8])[0]==0xe2822000|(78 if ADAS else 100))
chk('没有元素超出屏幕',not [o for o in out if o[0] not in out0 and tuple(o) not in RING],out)
def fs(a): return int(a.get('style:normal:font_size',a.get('normal:font_size',18)))
low=[(n,w['h'],fs(a)) for n,w,a,x,y in L if w['t'].endswith('label') and 1<w['h']<fs(a) and x<1280]; chk('屏幕里的文字框都不比字号矮（矮了仪表就不画）',not low and any(fs(a)==183 for _,_,a,_,_ in L),low)
refs={v for _,w,a,_,_ in L for k,v in a.items() if k.endswith('image')}-{''}; chk('布局用到的图片都有',refs-set(dim)<= {v for _,w,a,_,_ in L0 for k,v in a.items() if k.endswith('image')}-set(dim),sorted(refs-set(dim)))
st={m.decode() for m in re.findall(rb'[A-Za-z][A-Za-z0-9_]{3,40}(?=\0)',B)}; chk('程序用到的图片都有',{n for n in st if n+'.png' in {k.split('/')[-1] for k in old}}<=set(dim))
clip=[(n,a.get('image'),dim[a['image']],(w['w'],w['h'])) for n,w,a,x,y in L if w['t']=='image' and x<1280 and a.get('image') in dim and (dim[a['image']][0]>w['w'] or dim[a['image']][1]>w['h'])]; clip0={n for n,w,a,x,y in L0 if w['t']=='image' and 'xx/%s.png'%a.get('image') and 'assets/default/raw/images/xx/%s.png'%a.get('image') in old and (lambda b:struct.unpack('>I',b[16:20])[0]>w['w'] or struct.unpack('>I',b[20:24])[0]>w['h'])(old['assets/default/raw/images/xx/%s.png'%a.get('image')])}
chk('图片没有被框裁掉',not [c for c in clip if c[0] not in clip0],clip)
print('结果：','全部通过' if ok else '有失败项'); print(DST); sys.exit(0 if ok else 1)
