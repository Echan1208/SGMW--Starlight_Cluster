#!/usr/bin/env python3
"""小米风格仪表主题：画图片 + 改布局。
用法：python3 生成主题.py 工作目录 [辅助驾驶]
辅助驾驶：给带辅助驾驶的车用的版本，车模下面有路面和车道线，车速放高一些，给前车和车距让出位置。
工作目录里要有 rom_mod.bin（V2.71 的资源包）；输出 工作目录/theme/{img/*.png, driving_page.bin, rom_new.bin, layout.json}
坐标全部是 1280x480 实际像素。"""
import sys,os,re,math,struct,json,subprocess,shutil,html,zlib
HERE=os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0,os.path.join(HERE,'工具'))
import lay
from pkg import rom_entries
ADAS=sys.argv[2:]==['辅助驾驶']; assert ADAS or not sys.argv[2:],sys.argv
W0=os.path.abspath(sys.argv[1]); OUT=W0+'/theme'; IMG=OUT+'/img'
ROM=open(W0+'/rom_mod.bin','rb').read(); ENT=rom_entries(ROM); FILES={n:ROM[o:o+s] for n,o,s in ENT}
PRE='assets/default/raw/images/xx/'
size=lambda n: struct.unpack('>II',FILES[PRE+n+'.png'][16:24])
have=lambda n: PRE+n+'.png' in FILES
K=1.219                                  # 仪表字体引擎：字号 = 实际像素 x 1.219
px=lambda css: int(round(css*K))

CRCT=[]
for _i in range(256):
    _c=_i<<24
    for _ in range(8): _c=((_c<<1)^0x04c11db7 if _c&0x80000000 else _c<<1)&0xffffffff
    CRCT.append(_c)
def crc32(b,c=0xffffffff):
    """仪表用的 CRC-32：不反转、初值全 1、不取反"""
    for x in b: c=((c<<8)&0xffffffff)^CRCT[(c>>24)^x]
    return c
# ---------- 颜色 ----------
NIGHT=dict(i='1',bg='#000',fg='#ffffff',dim='#8d939c',line='rgba(255,255,255,.16)',arc='rgba(255,255,255,.34)',tick='rgba(255,255,255,.42)',hatch='rgba(0,0,0,.34)',track='#33373d',ga=.95,ok='#2fe07a')
DAY=dict(i='2',bg='day',fg='#0b0d10',dim='#5e666f',line='rgba(10,14,20,.14)',arc='rgba(10,14,20,.26)',tick='rgba(10,14,20,.36)',hatch='rgba(255,255,255,.42)',track='#cfd4da',ga=.72,ok='#0f9d4d')
MODES=dict(ECO1=('经济+','#12b886','#12b886'),ECO=('经济','#21b04b','#21b04b'),Std=('标准','#2b7bff','#2b7bff'),Spt=('运动','#e0162a','#ff3b45'))

# ---------- 中间两侧的功率弧线（刻度是会动的小元素，由附加代码摆位置） ----------
XM,DX,HH,CY0=424,38,138,250                  # 弧线中点 x、两端内收、半高、中心 y；ext.c 里写死了同样的数
def ax(y): return XM+DX*((y-CY0)/HH)**2
def curve(side,a,b,straight=False):
    f=(lambda x:x) if side=='L' else (lambda x:1280-x)
    if straight: return f'M{f(XM)} {a} V{b}'
    return 'M'+' L'.join('%.2f %.2f'%(f(ax(a+(b-a)*i/60)),a+(b-a)*i/60) for i in range(61))
def tx(x,y,s,css,color,font='MS',anchor='start',ex=''): return f'<text x="{x}" y="{y}" font-family="{font}" font-size="{css}" fill="{color}" text-anchor="{anchor}" {ex}>{html.escape(s)}</text>'

# ---------- 图片清单：名字 -> (宽,高,svg 或 html, 坐标原点) ----------
LY,LH=274,154      # 辅助驾驶版：路面和车道线的上沿、高
SP={}; GLOW={}   # GLOW：驾驶模式光晕参数，由 pngcut 生成
NEW=[]
def svg(n,x,y,w,h,body):
    if not have(n) and n not in NEW: NEW.append(n)
    SP[n]=(w,h,f'<svg width="{w}" height="{h}" viewBox="{x} {y} {w} {h}" style="display:block">{body}</svg>')
def scaled(n,k,fx=0,fy=0):
    w,h=size(n); W=math.ceil(fx+w*k-.05); H=math.ceil(fy+h*k-.05)
    SP[n]=(W,H,f'<img src="orig/{n}.png" style="position:absolute;left:{fx:.3f}px;top:{fy:.3f}px;width:{w*k:.3f}px;height:{h*k:.3f}px">')
def blank(n): assert have(n),n; SP[n]=(16,16,'')
TYRES=(('LF','左前轮'),('LR','左后轮'),('RF','右前轮'),('RR','右后轮')); BGS={}; TABW=264; DIVL,DIVR=150,1129; SIDE='rgba(125,133,143,.5)'; DOT=1145; CVX,CVY,CVS=72,138,224; RY0,RH,RW,WW=62,366,430,250
for c in (NIGHT,DAY):
    i=c['i']
    bg='<rect width="1280" height="480" fill="#000"/>' if i=='1' else '<defs><radialGradient id="dayg" cx="640" cy="168" r="768" gradientUnits="userSpaceOnUse" gradientTransform="translate(0 32) scale(1 .81)"><stop offset="0" stop-color="#fff"/><stop offset=".48" stop-color="#f1f3f5"/><stop offset="1" stop-color="#dfe3e8"/></radialGradient></defs><rect width="1280" height="480" fill="#dfe3e8"/><rect width="1280" height="480" fill="url(#dayg)"/>'
    div=''.join(f'<rect x="{x}" y="446" width="1" height="18" fill="{c["line"]}"/>' for x in (DIVL,DIVR)); BGS[i]=bg
    svg('Bg_'+i,0,0,1280,480,bg+f'<rect x="24" y="428" width="1232" height="1" fill="{c["line"]}"/>'+div)
    # 驾驶模式：光晕（模式名是底栏最右边的文字）
    for m,(word,gc,wc) in MODES.items():
        for ev in ('EV','HPEV'): svg(f'DriveModeBg_{m}_{ev}{i}',200,238,880,190,''); GLOW[f'DriveModeBg_{m}_{ev}{i}']='%d %d %d %.3f %.3f'%(*bytes.fromhex(gc[1:]),c['ga'],.34 if i=='1' else .42)
    for g in ('P','R','N','D','Not'):
        svg(f'Gear_{g}{i}',0,0,48,48,f'<circle cx="24" cy="24" r="22.4" fill="none" stroke="{c["fg"]}" stroke-width="2.6"/>'+tx(24,33.5,'–' if g=='Not' else g,27,c['fg'],'MS','middle'))
    # 底栏页签：汽车、轮胎、闪电、音乐、地图
    def icon(k,x,col):
        g=lambda t,w=2: f'<g transform="translate({x} 17)" fill="none" stroke="{col}" stroke-width="{w}" stroke-linecap="round" stroke-linejoin="round">{t}</g>'
        if k==0: return g('<path d="M-6.7 4.6 H-10 Q-11.6 4.6 -11.6 3 V.6 Q-11.6 -1.2 -9.8 -1.6 L-6.4 -2.3 L-3.4 -5.9 Q-2.6 -6.8 -1.4 -6.8 H2.5 Q3.7 -6.8 4.6 -6 L8.2 -2.4 L10 -1.9 Q11.6 -1.4 11.6 .3 V3 Q11.6 4.6 10 4.6 H9.3 M-1.5 4.6 H4.1"/><circle cx="-4.1" cy="4.8" r="2.5"/><circle cx="6.7" cy="4.8" r="2.5"/><path d="M-5.6 -2.2 H7.6" stroke-width="1.5"/>',1.8)
        if k==1: return g('<circle r="9.4" stroke-width="3.6"/><circle r="4.6" stroke-width="1.5"/><circle r="1" fill="'+col+'" stroke="none"/><path d="M0 -4.4 V-1.6 M4.2 -1.4 L1.5 -.5 M2.6 3.6 L.9 1.3 M-2.6 3.6 L-.9 1.3 M-4.2 -1.4 L-1.5 -.5" stroke-width="1.3"/>')
        if k==2: return f'<path d="M{x+2} 6 L{x-6} 19 H{x} L{x-2} 28 L{x+6} 15 H{x} Z" fill="{col}"/>'
        if k==3: return g(f'<path d="M-3.6 6.4 V-7 L7.4 -9.4 V4.2"/><path d="M-3.6 -3 L7.4 -5.4" stroke-width="1.6"/><ellipse cx="-6.3" cy="6.6" rx="3" ry="2.5" fill="{col}" stroke-width="1"/><ellipse cx="4.7" cy="4.4" rx="3" ry="2.5" fill="{col}" stroke-width="1"/>')
        return g('<path d="M-10 -6.4 L-3.4 -9 L3.4 -6.4 L10 -9 V6.4 L3.4 9 L-3.4 6.4 L-10 9 Z"/><path d="M-3.4 -9 V6.4 M3.4 -6.4 V9" stroke-width="1.5"/>',1.9)
    for n in range(2,7):
        for cur in range(1,n+1):
            b=''; W=TABW
            for k in range(n):
                on=k==cur-1
                if n==5:
                    x=W/2+(k-2)*54
                    b+=(f'<rect x="{x-18}" y="0" width="36" height="34" rx="9" fill="{c["fg"]}"/>' if on else '')+icon(k,x,('#fff' if i=='2' else '#0b0d10') if on else c['dim'])
                else:
                    x=W/2+(k-(n-1)/2)*20; b+=f'<rect x="{x-(8 if on else 3.5)}" y="13.5" width="{16 if on else 7}" height="7" rx="3.5" fill="{c["fg"] if on else c["dim"]}"/>'
            if n==3: blank(f'SubpageNum{n}_{cur}_{i}'); continue   # 只有停用的旧图标用它
            svg(f'SubpageNum{n}_{cur}_{i}',0,0,W,34,b)
    bat=lambda col:f'<rect x="1" y="1" width="25" height="14" rx="3.5" fill="none" stroke="{col}" stroke-width="2"/><rect x="4" y="4" width="18" height="8" rx="1.5" fill="{col}"/><rect x="27.5" y="5" width="2.5" height="6" rx="1" fill="{col}"/>'
    svg('BatterySoc_ICON'+i,0,0,32,16,bat(c['ok']))
    svg('BatterySoc_bg'+i,0,-2,164,8,f'<rect width="164" height="4" rx="2" fill="{c["track"]}"/>')
    svg('FuelOil_bg'+i,0,-2,164,8,f'<rect width="164" height="4" rx="2" fill="{c["track"]}"/>')
    # 油量图标：和电量图标一样的画法、一样大的框；油少时原程序换成 y（黄色）
    pump=lambda col:f'<g fill="none" stroke="{col}" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M3 15 V3.2 Q3 1 5.2 1 H10.4 Q12.6 1 12.6 3.2 V15 M1 15 H14.6"/><path d="M12.8 8.2 H14.2 Q15.7 8.2 15.7 9.7 V11.4 Q15.7 12.9 17.1 12.9 Q18.5 12.9 18.5 11.4 V5.6 L15.7 2.7" stroke-width="1.7"/></g><rect x="5.6" y="3.7" width="4.4" height="3.6" rx=".8" fill="{col}"/>'
    svg('FuelOil_ICON'+i,0,0,20,16,pump('#3d8bff' if i=='1' else '#2371e6')); svg('FuelOil_ICONy'+i,0,0,20,16,pump('#ff9f1a'))
    # 两侧分隔横条（左右各一条，一张图）
    svg('PWR_PageBg'+i,72,-6,1136,16,f'<rect x="72" y="0" width="250" height="3" rx="1.5" fill="{SIDE}"/><rect x="958" y="0" width="{DOT-8-958}" height="3" rx="1.5" fill="{SIDE}"/><rect x="{DOT+8}" y="0" width="{1208-DOT-8}" height="3" rx="1.5" fill="{SIDE}"/><circle cx="{DOT}" cy="1.5" r="5" fill="#fff" stroke="{"none" if i=="1" else "rgba(10,14,20,.45)"}" stroke-width="1.2"/>')
    svg('TempUnit'+i,0,0,23,20,f'<circle cx="3.6" cy="4.6" r="2.4" fill="none" stroke="{c["dim"]}" stroke-width="1.7"/>'+tx(7.4,18,'C',19,c['dim'],'MM'))
    for t,s in TYRES: svg(f'TirePressure_black{t}{i}',0,0,70,30,tx(0,24,s,23,c['dim'],'CN'))
    # 中间两侧：弧线 / 竖线、刻度、音乐页和地图页用到的图
    for q in 'LR':
        x0=XM-4 if q=='L' else 1280-XM-DX-4
        svg(f'MiArc{q}{i}',x0,CY0-HH-3,DX+8,2*HH+6,f'<path d="{curve(q,CY0-HH,CY0+HH)}" stroke="{c["arc"]}" stroke-width="3" fill="none" stroke-linecap="round"/>')
    svg('MiLine'+i,0,0,8,2*HH+6,f'<path d="M4 3 V{2*HH+3}" stroke="{c["arc"]}" stroke-width="3" stroke-linecap="round"/>')
    # 刻度和数字的素材：附加代码（ext.c 的 compose）每帧从这里取，拼成左右两张小图。14 行淡出，每行 4 种高低的粗刻度 + 4 种细刻度；下面是 0–220 的数字；右下角是数字颜色
    ink='#8D939C' if i=='1' else '#5E666F'; a=''
    for l in range(14):
        o='opacity="%.3f"'%((255-(10*l+5)*200/136)/255)
        for v in range(4): a+=f'<g transform="translate(0 {4*l})"><rect x="{16*v}" y="{.8+v/4-.5}" width="16" height="2.4" fill="{c["tick"]}" {o}/><rect x="{64+12*v}" y="{1.2+v/4-.5}" width="10" height="1.6" fill="{c["tick"]}" {o}/></g>'
    a+=''.join(tx(17+34*(k%3),56+16*(k//3)+13,str(10*k),15,ink,'MM','middle') for k in range(23))
    svg('MiAtlas'+i,0,0,112,184,a+f'<rect x="108" y="180" width="4" height="4" fill="{ink}"/>')
    note=f'<g transform="translate(114 114)" fill="{c["dim"]}" opacity=".8"><path d="M-17 -37 L36 -48 V21 H29 V-30.5 L-10 -22.4 V31 H-17 Z"/><ellipse cx="-24.6" cy="31" rx="15.5" ry="11.8" transform="rotate(-18 -24.6 31)"/><ellipse cx="21.4" cy="21" rx="15.5" ry="11.8" transform="rotate(-18 21.4 21)"/></g>'
    svg('MusicNone'+i,0,0,CVS,CVS,f'<rect x="1" y="1" width="{CVS-2}" height="{CVS-2}" rx="22" fill="{"#15181c" if i=="1" else "#d3d8de"}" stroke="{c["line"]}" stroke-width="2"/>'+note)
    svg('MusicFrame'+i,CVX,CVY,CVS,CVS,f'<defs><mask id="cf{i}"><rect x="{CVX}" y="{CVY}" width="{CVS}" height="{CVS}" fill="#fff"/><rect x="{CVX+1}" y="{CVY+1}" width="{CVS-2}" height="{CVS-2}" rx="21" fill="#000"/></mask></defs><g mask="url(#cf{i})">{BGS[i]}</g><rect x="{CVX+1}" y="{CVY+1}" width="{CVS-2}" height="{CVS-2}" rx="21" fill="none" stroke="{c["line"]}" stroke-width="2"/>')
    # 急加速水波纹：背景色的板子上开一排排圆孔，后面的金色光带移动时从圆孔里透出来
    def hr(cx,cy):
        d=math.hypot(cx-640,(cy-250)/.72); r=3.2+6.2*min(1,max(0,(d-110)/300))**.8
        return r*(.62 if cy>428 else .75 if cy<50 else 1)
    dots=''.join(f'<circle cx="{10+20*a}" cy="{10+20*e}" r="{hr(10+20*a,10+20*e):.2f}" fill="url(#h{i})"/>' for a in range(64) for e in range(24))
    svg(f'MiDots{i}',0,0,1280,480,f'<defs><radialGradient id="h{i}"><stop offset="0" stop-color="#000"/><stop offset=".42" stop-color="#000"/><stop offset="1" stop-color="#000" stop-opacity="0"/></radialGradient><mask id="hm{i}" maskUnits="userSpaceOnUse" x="0" y="0" width="1280" height="480"><rect width="1280" height="480" fill="#fff"/>{dots}<path d="M24 428h1232v1h-1232zM{DIVL} 446h1v18h-1zM{DIVR} 446h1v18h-1z" fill="#fff"/></mask></defs><g mask="url(#hm{i})">{BGS[i]}</g><rect x="24" y="428" width="1232" height="1" fill="{c["line"]}"/><rect x="{DIVL}" y="446" width="1" height="18" fill="{c["line"]}"/><rect x="{DIVR}" y="446" width="1" height="18" fill="{c["line"]}"/>')      # 底栏的分隔线补在板子上，那几个点不开孔，不然透过圆孔看成虚线
    for n in ('BgDrivingAdorn_L','BgDrivingAdorn_R','BgDrivingAdorn_B','DrivingBg_Lane','PWR_Bg','TirePressure_Car'):
        if not(ADAS and n=='DrivingBg_Lane'): blank(n+i)
    if ADAS:   # 路面和两条边线：近处清楚，往远处淡掉。车速单位在它上面（下沿 266）
        rc,lc=('rgba(255,255,255,.13)','rgba(255,255,255,.55)') if i=='1' else ('rgba(255,255,255,.62)','rgba(10,14,20,.38)')
        svg('DrivingBg_Lane'+i,512,LY,256,LH,f'<defs>'+''.join(f'<linearGradient id="{k}{i}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{q}" stop-opacity="0"/><stop offset="1" stop-color="{q}"/></linearGradient>' for k,q in (('r',rc),('ln',lc)))+f'</defs><path d="M620 274 H660 L762 428 H518 Z" fill="url(#r{i})"/><path d="M619 274 h2 L521 428 h-6 Z" fill="url(#ln{i})"/><path d="M659 274 h2 L765 428 h-6 Z" fill="url(#ln{i})"/>')
for t,s in TYRES: svg('TirePressure_red'+t,0,0,70,30,tx(0,24,s,23,'#ff3b45','CN','start','stroke="#ff3b45" stroke-width=".7"'))
for n in ('TireLineW','TireLineB'): blank(n)
svg('BatterySoc_ICONy',0,0,32,16,bat('#ff9f1a'))
for n,col in (('G','#2fd673'),('Y','#ffb020'),('R','#ff3b45')): svg('BatterySoc_'+n,0,-2,164,8,f'<rect width="164" height="4" rx="2" fill="{col}"/>')
for n,col in (('B','#3d8bff'),('Y','#ffb020'),('R','#ff3b45')): svg('FuelOil_'+n,0,-2,164,8,f'<rect width="164" height="4" rx="2" fill="{col}"/>')
for n in ('PWR_barPb','PWR_barPy','PWR_barN'): blank(n)
# ---------- 混动能量流图：上面发动机、下面电池、两边车轮，中间十字是能量走的路 ----------
FX0,FY0,HUBX,HUBY,BATY=72,142,197,241.5,302      # 整块左上角、十字中心、电池上沿；中心和别的页面的横线（y=241）对齐
EG0,EG1,WL,WR,BT=182,HUBY,97,297,300             # 发动机下沿、轮子内侧、电池上沿（留一点空）
BLUE,GREEN='#2f8dff','#1fc46a'; IDLE='rgba(125,133,143,.38)'
FW0,FH0=250,196
def seg(x0,y0,x1,y1,col,o=1): return f'<path d="M{x0} {y0} L{x1} {y1}" stroke="{col}" stroke-opacity="{o}" stroke-width="5" stroke-linecap="round" fill="none"/>'
def tip(x,y,d,col):      # 箭头尖：d 是朝向
    a={'L':0,'R':180,'D':-90,'U':90}[d]; return f'<path d="M0 0 L11 -9 L8 0 L11 9 Z" transform="translate({x} {y}) rotate({a})" fill="{col}"/>'
# 每种状态：名字、上段（发动机—中心）、下段（中心—电池）、横段（中心—车轮）。B 蓝色驱动 / G 绿色充电 / 空 不走
FLOWST=[('待机','','',''),('燃油驱动','B','','B'),('行车充电','B','G','B'),('动能回收','','G','G'),('动能回收','','G','G'),('混合驱动','B','U','B'),('怠速充电','G','G',''),('燃油直驱','B','','B'),('混合驱动','B','U','B'),('行车充电','B','G','B'),('动能回收','','G','G'),('动能回收','','G','G'),('纯电驱动','','U','B'),('怠速','','','')]
# 发动机（工作时变蓝，不工作是灰的）和电池外框直接画进每种状态的底图，“发动机”“电池”两个字画进车轮那张图（它分日夜）：少三个单独的元素，每帧少画三次
def engine(col,f): return f'<g fill="{f}" stroke="{col}" stroke-width="2.6" stroke-linejoin="round" stroke-linecap="round"><path d="M12 11.5 H18 L21.5 8 H34 L38.5 13.5 H42 V18 H46 V13.5 H50.5 V30.5 H46 V26 H42 V29 L37 34 H20 L15.5 29.5 H12 Z"/><path d="M21 3 H34.5 M27.7 3 V8 M12 20.5 H5 M5 14.5 V26.5" fill="none"/></g>'
ENGON={1,2,4,5,6,7,8,9,10,13}      # 原厂程序在这些状态里把发动机画成工作的样子
for k,(word,u,d,h) in enumerate(FLOWST):
    C=lambda q:{'B':BLUE,'U':BLUE,'G':GREEN,'':IDLE}[q]; O=lambda q:.42 if q else 1
    b=seg(HUBX,EG0+2,HUBX,HUBY-3,C(u),O(u))+seg(HUBX,HUBY+3,HUBX,BT-4-(6 if d=='G' else 0),C(d),O(d))+seg(WL+3+(7 if h=='B' else 0),HUBY,HUBX-3,HUBY,C(h),O(h))+seg(HUBX+3,HUBY,WR-3-(7 if h=='B' else 0),HUBY,C(h),O(h))
    if h=='B': b+=tip(WL,HUBY,'L',BLUE)+tip(WR,HUBY,'R',BLUE)
    if d=='G': b+=tip(HUBX,BT,'D',GREEN)
    hub=GREEN if 'G' in (h,) or (u=='G') else BLUE if h else '#7d858f'
    b+=f'<circle cx="{HUBX}" cy="{HUBY}" r="6" fill="{hub}"/>'
    b+=tx(FX0,170,word,20,GREEN if hub==GREEN else BLUE if h else '#8d939c','CN')
    b+=f'<g transform="translate({HUBX-27} {FY0+4})">'+(engine(BLUE,'rgba(47,141,255,.28)') if k in ENGON else engine('#8d939c','none'))+'</g>'
    b+=f'<g transform="translate({HUBX-33} {BATY})"><rect x="1.3" y="1.3" width="59.4" height="27.4" rx="6" fill="none" stroke="#8d939c" stroke-width="2.6"/><rect x="62" y="9.5" width="3.4" height="11" rx="1.6" fill="#8d939c"/></g>'
    svg('EngyFlwBg%d'%k,FX0,FY0,FW0,FH0,b)
def comet(k,L,n,col):
    """一段长 L 的流光，从 0 流向 L：每 30 像素一颗，头亮尾淡，出发和到头时淡入淡出。n 是 12 帧里的第几帧，k 用来区分颜色渐变的名字"""
    P=30; o=''
    for q in range(-1,int(L/P)+2):
        z=q*P+P*n/12; x0,x1=max(0,z-22),min(L,z)
        if x1-x0<1.5: continue
        g=f'{k}{q+1}'; o+=f'<linearGradient id="{g}" gradientUnits="userSpaceOnUse" x1="{z-22:.2f}" x2="{z:.2f}" y1="0" y2="0"><stop offset="0" stop-color="{col}" stop-opacity="0"/><stop offset=".72" stop-color="{col}"/><stop offset="1" stop-color="#fff"/></linearGradient><rect x="{x0:.2f}" y="-2.5" width="{x1-x0:.2f}" height="5" rx="2.5" fill="url(#{g})"/>'
    return o
# 名字 -> (x,y,宽,高,[每段：起点、方向、长度、颜色])
H0,HW=WL+8,WR-WL-16; UT,UL=EG0+2,53; DT,DL=244,44
FLOWS={'_NotArrowsH':(H0,235,HW,13,[(H0,HUBY,0,HUBX-H0-6,GREEN),(H0+HW,HUBY,180,H0+HW-HUBX-6,GREEN)]),
 '_ArrowsH':(H0,235,HW,13,[(HUBX-6,HUBY,180,HUBX-6-H0,BLUE),(HUBX+6,HUBY,0,H0+HW-HUBX-6,BLUE)]),
 '_UpV':(HUBX-6,UT,12,UL,[(HUBX,UT,90,UL,BLUE)]),
 '_DownNotArrowsV':(HUBX-6,DT,12,DL+8,[(HUBX,DT+DL+8,-90,DL+4,BLUE)]),
 '_DownArrowsV':(HUBX-6,DT,12,DL,[(HUBX,DT+4,90,DL-4,GREEN)]),
 '6_V':(HUBX-6,UT,12,DT+DL-UT,[(HUBX,UT,90,DT+DL-UT,GREEN)])}
for n,(x,y,w,h,G) in FLOWS.items():
    for f in range(12): svg(f'EngyFlwAni{n}{f+1}',x,y,w,h,''.join(f'<g transform="translate({a} {b}) rotate({r})">{comet(f"cm{n}_{f}_{j}_",L,f,col)}</g>' for j,(a,b,r,L,col) in enumerate(G)))
for n,col in (('Blue',BLUE),('Green',GREEN)): svg('EngyFlwCoupler_'+n,-14,-14.5,28,29,f'<circle r="10.5" fill="#fff"/><circle r="10.5" fill="none" stroke="{col}" stroke-width="4"/><circle r="4" fill="{col}"/>')
# 电池里绿色的长短是电量
svg('EngyFlwBat_fg',0,0,53,20,f'<rect x=".5" width="52.5" height="20" rx="3" fill="{GREEN}"/>')
for n in ('EngyFlwBat_HighLight','EngyFlwBat_NotWork','EngyTransCar','EngyFlwBat_Bg','EngyFlwEngine_Work','EngyFlwEngine_NotWork','EngyFlwCarMod1','EngyFlwCarMod2'): blank(n)
for c in (NIGHT,DAY):
    i=c['i']; words=tx(HUBX+37,171,'发动机',17,c['dim'],'CN')+tx(HUBX+44,323,'电池',17,c['dim'],'CN')
    for n,col,o in (('Work',c['fg'],.95),('NotWork',c['dim'],.6)):
        t=lambda x:f'<rect x="{x}" y="0" width="20" height="51" rx="5.5" fill="{col}" fill-opacity="{o}"/>'+''.join(f'<path d="M{x+3} {y} l7 3.4 l7 -3.4" stroke="{"#000" if i=="1" else "#fff"}" stroke-width="1.8" fill="none" stroke-opacity=".75"/>' for y in (6.5,15.5,24.5,33.5,42.5))
        svg(f'EngyFlwWheel_{n}{i}',FX0,152,250,180,f'<g transform="translate({FX0} 216)">'+t(0)+t(230)+'</g>'+words)
# 功率亮条：A 弧线 / L 竖线（运动），P 输出蓝 / G 急加速金 / N 回收绿，左右各一张
FX=dict(L=XM-4,R=1280-XM-DX-4); FW=DX+8
for kind,p,col in (('A','P','#2f8dff'),('A','N','#1fc46a'),('L','P','#2f8dff'),('L','G','#ffc21a'),('L','N','#1fc46a')):
    for q in 'LR': a,z=(CY0-2,CY0-HH) if p!='N' else (CY0+2,CY0+HH); svg(f'MiFill{kind}{p}{q}',FX[q],min(a,z) if p!='N' else CY0,FW,HH,f'<path d="{curve(q,a,z,kind=="L")}" stroke="{col}" stroke-width="6" fill="none"/>')
# 混动第三页右边不变的字（标题、单位）和中间的横线：日夜各一张整图。原来是 13 个文字元素，每帧都要重新排一遍，这一页会因此掉帧
C1,C2,C3=958,1046,1132
HEVT=((C1,176,'综合能耗','L/100km',13),(C2,176,'电耗','kWh/100km',12),(C3,176,'油耗','L/100km',12),(C1,276,'输出功率','%',13),(C2,276,'总续航','km',12),(C3,276,'HEV里程','km',12))
for i,col in (('1','#9FA1A3'),('2','#6E7072')):
    svg('MiHevT'+i,956,130,256,204,tx(C1,146,'近50km平均',14,col,'CN')+''.join(tx(x,y,a,18,col,'CN')+tx(x,y+50,u,s,col,'MM') for x,y,a,u,s in HEVT)+f'<rect x="958" y="242" width="250" height="3" rx="1.5" fill="{SIDE}"/>')
svg('MiSide',0,-2,250,8,f'<rect width="250" height="3" rx="1.5" fill="{SIDE}"/>')
for q in 'LR': svg('MiStrip'+q,0,0,96,288,'')   # 空白，内容由附加代码写进内存
CLEAR={'MiFlat':(1280,480),'MiWork':(512,256)}; NEW+=list(CLEAR)   # 空白：水波纹期间的整屏拼图和工作内存。不进大图，免得别的图挪位置
svg('MiMark',0,0,60,4,'<rect width="60" height="4" fill="#ff2d37"/>')
svg('MapSign',0,0,76,76,'<circle cx="38" cy="38" r="37" fill="#fff"/><circle cx="38" cy="38" r="32.4" fill="none" stroke="#e3141e" stroke-width="8"/>')
# 导航进度条上的箭头：尖头朝右，中心压在横线上
svg('MapMark',0,0,24,22,'<path d="M3.2 2.4 L21.4 11 L3.2 19.6 L7.6 11 Z" fill="#2f8dff" stroke="#fff" stroke-width="1.8" stroke-linejoin="round"/>')
# 光环：12 档明暗、日夜两套颜色，仪表把它从中心放大到整屏。这里只占位置，图由 工具/pngcut.cpp 的 ring() 直接算出来
for i in '12':
    for l in range(12): svg('MiRing'+i+chr(65+l),0,0,192,192,'')

# ---------- 布局 ----------
T=lay.load(FILES['assets/default/raw/ui/driving_page.bin']); N={}; PAR={}
def walk(w,p):
    n=dict(w['p'])['name']; assert n not in N,n; N[n]=w; PAR[n]=p
    for q in w['c']: walk(q,w)
walk(T,None); NAMES=set(N)
def prop(w,k,v):
    for j,(a,b) in enumerate(w['p']):
        if a==k: w['p'][j]=(k,v); return
    w['p'].append((k,v))
get=lambda n,k,d=None: dict(N[n]['p']).get(k,d)
def rect(n,x,y,w=None,h=None,**p):
    q=N[n]; q['x'],q['y']=int(round(x)),int(round(y)); q['w']=q['w'] if w is None else int(w); q['h']=q['h'] if h is None else int(h)
    for k,v in p.items(): prop(q,{'font':'style:normal:font_name','size':'style:normal:font_size','align':'style:normal:text_align_h'}.get(k,k),str(v))
def label(n,x,base,css,w,align='left',font='Montserrat_Semi_Bold',**p):
    """x 是左边/中心/右边（看 align），base 是文字基线"""
    s=px(css); h=s+4; x0={'left':x,'center':x-w/2,'right':x-w}[align]
    rect(n,x0,base-.968*s/1.219-(h-s)/2,w,h,size=s,align=align,font=font,**p)
def image(n,x,y,**p):
    im=get(n,'image'); im=im if im in SP or have(im) else im+'1'; w,h=SP[im][:2] if im in SP else size(im); rect(n,x,y,w,h,**p)
def top(n,after=None):
    """挪成页面的直接元素；after 指定放在谁后面"""
    w=N[n]; PAR[n]['c'].remove(w); PAR[n]=T; T['c'].insert(T['c'].index(N[after])+1,w) if after else T['c'].append(w)
def full(n): rect(n,0,0,1280,480)
def new(parent,t,n,x,y,w,h,after=None,**p):
    """新增元素；属性名里的 __ 会换成冒号（style__normal__bg_color）"""
    assert n not in N,n; q=dict(t=t,x=x,y=y,w=w,h=h,p=[('name',n)]+[(k.replace('__',':'),str(v)) for k,v in p.items()],c=[]); P=T if parent is None else N[parent]
    P['c'].insert(P['c'].index(N[after])+1,q) if after else P['c'].append(q); N[n]=q; PAR[n]=P; return q
def pic(parent,n,im,x,y,after=None,**p): new(parent,'image',n,int(x),int(y),*SP[im][:2],after,draw_type='default',image=im,**p)
def text(parent,n,t,x,base,css,w,align='left',font='default',color='#FFFFFF',**p):
    new(parent,'label',n,0,0,1,1,None,visible='true',**{'style__normal__text_color':color,'text':t}); label(n,x,base,css,w,align,font,**p)
def box(parent,n,x,y,w,h,color,r=0): new(parent,'view',n,x,y,w,h,None,**{'style__normal__bg_color':color,'style__normal__border_color':'#00000000','style__normal__fg_color':'#00000000','style__normal__round_radius':r,'visible':'true'})

# 车模、雷达、车道
CX,CY,KD=640-203.5*.78,172,.78
G3=lambda p,n:[f'{p}{q}{n}' for q in 'GYR']
VAR={**{f'radar_D{n}':G3('radar_D',n) for n in range(1,13)},**{f'radar_R{n}':G3('radar_R',n) for n in range(1,13)},'radar_Rcar':['radar_Rcar_1','radar_Rcar_2'],
 'NomCar':['NomCar','NomCar0'],'ADAS_CtrlVeh':['ADAS_CtrlVehR1','ADAS_CtrlVehR2'],'ADAS_TimeGap':[f'ADAS_TimeGap{q}' for q in '1234'],**{f'NomCarDoor{d}':[f'NomCarDoor{d}C',f'NomCarDoor{d}O'] for d in ('Tail','LeftF','LeftR','RightF','RightR')}}
def group(n,k,ox,oy):
    w=N[n]; x,y=ox+w['x']*k,oy+w['y']*k; fx,fy=x%1,y%1; ims=VAR.get(n) or [get(n,'image')]; ow,oh=w['w'],w['h']
    for m in ims: assert m not in SP,m; scaled(m,k,fx,fy)
    W,H=SP[get(n,'image')][:2]
    rect(n,math.floor(x),math.floor(y),W if ow>=size(get(n,'image'))[0] else math.ceil(ow*k),H if oh>=size(get(n,'image'))[1] else math.ceil(oh*k))
full('radar_D'); full('radar_DUnity')
for w in list(N['radar_DUnity']['c'])+list(N['radar_D']['c']):
    n=dict(w['p'])['name']
    if w['t']=='image' and not re.match(r'ADAS_(Lane[LR]|DrvDir)$|DrivingBg_Lane$',n): group(n,KD,CX,CY)
label('radar_DFtest',640,332,15,70,'center'); label('radar_DRtest',700,418,15,70,'left')
rect('ADAS_DrvDir',72,330); label('ADAS_DrvDir_dis',112,352,26,200); label('ADAS_DrvDir_name',112,382,18,300,font='default')
# 前车目标：放在车速单位下面，越远越小
full('ADAS_TgtType'); full('ADAS_TimeGapSet'); TB=304 if ADAS else 294     # 前车下沿；大车最高 39，上沿不能碰到车速单位
for n,k in (('Car',.62),('Truck',.42),('Bus',.42),('Rider',.75),('Walker',.8),('Cone',.7),('Unk',.72)):
    w='ADAS_TgtType'+n; ims=['ADAS_TgtTypeCone'] if n=='Cone' else [f'{w}{q}' for q in 'BGORY']
    for m in ims: scaled(m,k)
    W,H=SP[ims[0]][:2]; rect(w,640-W/2,TB-H,W,max(SP[m][1] for m in ims))
scaled('ADAS_TimeGapCar',.62); image('ADAS_TimeGapCar',640-SP['ADAS_TimeGapCar'][0]/2,TB-SP['ADAS_TimeGapCar'][1])
group('ADAS_TimeGap',KD,CX,CY)
# 车道线：普通版给没有辅助驾驶的车用，路面和标线都不画，图片换成空白
# 辅助驾驶版：识别到的车道线压在路面边线上，颜色和虚实由仪表按车辆数据换
for side in 'LR':
    q=lambda x:x if side=='L' else 1280-x
    for q1,col in (('B','#2f8dff'),('G','#aab2bb'),('R','#ff2d37'),('Y','#ffb020')):
        for kind in ('Solid','Dotted'):
            if not ADAS: blank(f'ADAS_Lane{kind}Line{side}{q1}'); continue
            e=lambda y,o:(620-(y-274)/154*102)+o*(1+(y-274)/154*3)
            b=f'<defs><linearGradient id="z{side}{q1}{kind}" x1="0" y1="274" x2="0" y2="330" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="{col}" stop-opacity="0"/><stop offset="1" stop-color="{col}"/></linearGradient></defs>'
            for a,z in [(274,428)] if kind=='Solid' else [(278,286),(294,305),(314,329),(340,361),(374,400),(414,428)]: b+='<path d="M%.1f %.1f L%.1f %.1f L%.1f %.1f L%.1f %.1f Z" fill="url(#z%s%s%s)"/>'%(q(e(a,-1)),a,q(e(a,1)),a,q(e(z,1)),z,q(e(z,-1)),z,side,q1,kind)
            svg(f'ADAS_Lane{kind}Line{side}{q1}',512 if side=='L' else 658,LY,110,LH,b)
    if ADAS: rect('ADAS_Lane'+side,512 if side=='L' else 658,LY,110,LH)
    else: rect('ADAS_Lane'+side,512 if side=='L' else 752,412,16,16)
# 倒车俯视雷达：整组放在车速单位（下沿 297）和底栏（428）之间，不和单位重叠
RK=.48
full('radar_R')
for w in N['radar_R']['c']:
    n=dict(w['p'])['name']
    if w['t']=='image': group(n,RK,640-204.5*RK,300-54*RK)
label('radar_RFtest',560,328,17,80,'right'); label('radar_RRtest',560,410,17,80,'right')

# 车速、挡位
rect('Speed_dat',480,78 if ADAS else 100,320,184,size=183,font='Montserrat_Semi_Bold'); prop(N['Speed_dat'],'style:normal:text_align_h','center')
rect('Speed_unit',611,234 if ADAS else 265,58,32,size=27,font='Montserrat_Medium')
prop(N['MainGear'],'image','Gear_Not2'); image('MainGear',872,222)
# 半透明的单位字改成不透明（颜色另外调好），整屏重画时就不会触发整屏的半透明处理
OPQ=[n for n,w in N.items() if (n.endswith('_unit') or re.fullmatch(r'Page[35]_\w+_(Text|Unit|\w+Text|\w+Unit)',n) or n in ('Power_text','Trip_text','PowerPct_text','Voltage_text','Current_text','MotorSpeed_text','TirePressure_LFunit','TirePressure_LRunit','TirePressure_RFunit','TirePressure_RRunit')) and dict(w['p']).get('opacity') not in (None,'255')]
for n in OPQ: prop(N[n],'opacity','255')
print('改成不透明：',OPQ)
# 叠放顺序：背景 → 驾驶模式光晕 → 急加速水波纹 → 刻度和弧线 → 功率亮条 → 其余
for n in ('DriveModeView_PHEV','DriveModeView_EV'): top(n,'Bg_MaskAlarm'); full(n)
rect('DriveMode_EV',200,238,880,190); rect('DriveMode_PHEV',200,238,880,190)
new(None,'view','MiBoost',0,0,1280,480,'DriveModeView_PHEV',visible='false')
for k in '012': new('MiBoost','image','MiRing'+k,0,0,1280,500,draw_type='center',image='MiRing1A',visible='false')
pic('MiBoost','MiDots','MiDots1',0,0)
new(None,'view','MiScale',0,0,1280,480,'MiBoost',visible='true')
for q in 'LR': pic('MiScale','MiStrip'+q,'MiStrip'+q,XM if q=='L' else 1280-XM-96,106)
for q in 'LR': pic('MiScale','MiArc'+q,f'MiArc{q}1',FX[q],CY0-HH-3)
for q in 'LR': pic('MiScale','MiLine'+q,'MiLine1',XM-4 if q=='L' else 1280-XM-4,CY0-HH-3,opacity=0)
for q in 'LR':
    pic('MiScale','MiMark'+q,'MiMark',XM-2 if q=='L' else 1280-XM-58,CY0-2)
# 功率亮条自己画（原来的两条停用），这样能在弧线和竖线之间切换
for p,src in (('P','Power_barP'),('N','Power_barN')):
    for q in 'LR':
        w=json.loads(json.dumps(N[src])); n=f'MiPow{p}{q}'; w['p']=[('name',n) if k=='name' else (k,f'MiFillA{p}{q}') if k=='style:normal:fg_image' else (k,v) for k,v in w['p']]; T['c'].insert(T['c'].index(N['MiScale'])+1,w); N[n]=w; PAR[n]=T
        rect(n,FX[q],CY0-HH if p=='P' else CY0,FW,HH)
for n in ('Power_barP','Power_barN'): rect(n,0,476,1,1)
# 底栏（分隔线 428 以下，429–480）：每一组的上边和下边留一样宽。电量、油量、驾驶模式都是“一行字 + 下面一条线”，字的基线 457、线 463–467；总里程只有一行字，单独居中
# 电量在左（总里程右边）：图标、百分比、续航；油量在右（驾驶模式左边）是它的镜像：续航、百分比、图标，油量条也从图标那头（右边）往左长
# 百分比紧跟图标、单位紧跟数字：左对齐的数字后面那个单位（电量的 %、油量续航的 km）由附加代码按数字实际宽度摆，这里先按常见位数摆
BB,BM=457,462
def energy(x,icon,pct,pu,rng,ru,bar,mir):
    im=get(icon,'image'); im=im if im in SP else im+'1'; w,h=SP[im][:2]; rect(bar,x,BB+4,164,8)
    if not mir:
        image(icon,x,BB-h+.4); label(pct,x+w+4,BB,22,44); label(pu,x+w+4+27,BB,16,18,font='Montserrat_Medium')
        label(rng,x+141,BB,17,46,'right'); label(ru,x+143,BB,13,28,font='Montserrat_Medium')
    else:
        image(icon,x+164-w,BB-h+.4); label(pu,x+164-w-7,BB,16,20,'right',font='Montserrat_Medium'); label(pct,x+164-w-7-17,BB,22,44,'right')
        label(rng,x,BB,17,46); label(ru,x+36,BB,13,28,font='Montserrat_Medium'); prop(N[bar],'reverse','true')
GX=174
# 油量原来和混动的模式光晕在同一组，会被水波纹的板子盖住：单独成组放到上面，是不是混动由附加代码控制显示
new(None,'view','MiFuel',0,0,1280,480,visible='false')
text('MiFuel','MiFuelPct','',0,457,22,42,'right','Montserrat_Semi_Bold'); text('MiFuel','MiFuelPctU','%',0,457,16,20,'right','Montserrat_Medium')
for n in ('FuelOil_ICON','FuelOil_bar','FuelOilRange_dat','FuelOilRange_unit'): w=N[n]; PAR[n]['c'].remove(w); N['MiFuel']['c'].append(w); PAR[n]=N['MiFuel']
energy(1280-GX-164,'FuelOil_ICON','MiFuelPct','MiFuelPctU','FuelOilRange_dat','FuelOilRange_unit','FuelOil_bar',1)
top('ICON_EVorHEV','MiScale'); label('ICON_EVorHEV',640,74,18,80,'center',font='default')
# 第一页：左小计里程，右功率
full('subpage1'); prop(N['PWR_PageBg'],'image','PWR_PageBg2'); image('PWR_PageBg',72,236); image('Power_img',0,0)
box('subpage1','PowBarOut',DOT-9,241,1,5,'#2F8DFF',2); box('subpage1','PowBarReg',DOT+8,241,1,5,'#1FC46A',2)   # 长度由附加代码按功率设置
label('Trip_text',72,226,26,112,font='default'); label('Trip_unit',186,226,18,60,font='Montserrat_Medium'); label('Trip_data',71,302,50,250)
label('Power_text',1208,226,26,112,'right',font='default'); label('Power_unit',1094,226,18,60,'right',font='Montserrat_Medium'); label('Power_data',1208,302,50,250,'right')
# 总里程：底栏左侧，一直显示
for n in ('ODO_text','ODO_unit','ODO_data'): top(n)
label('ODO_data',96,BM,21,92,'right'); label('ODO_unit',101,BM,14,30,font='Montserrat_Medium'); rect('ODO_text',0,476,1,1,visible='false')
# 第二页：轮胎。左横线上方左前、下方左后；右横线上方右前、下方右后
full('subpage2')
for n in ('TirePressure_Car','TireLineW','TireLineB'): image(n,0,0)
for t,_ in TYRES:
    L,F=t[1]!='F',t[0]=='L'; y0=280 if L else 184; B=72 if F else 985; b=y0+(46 if L else 48)
    image('TirePressure_'+t,72 if F else 1139,y0-24)
    label(f'TirePressure_{t}data',B if F else B+92,b,44,92,'left' if F else 'right'); label(f'TirePressure_{t}unit',B+(86 if F else 96),b,17,40,font='Montserrat_Medium',text='kPa',visible='true')
    label(f'TireTemp_{t}data',B+197,b,28,50,'right'); image(f'TireTemp_{t}unit',B+200,b-18)
def sides(page,a='',b=''):
    if a!='-': pic(page,f'MiSide{page[-1] if page.startswith("sub") else page}L','MiSide',72,240)
    if b!='-': pic(page,f'MiSide{page[-1] if page.startswith("sub") else page}R','MiSide',958,240)
sides('subpage2')
# 第三页：左 功率百分比 / 电压，右 电流 / 转速
full('subpage3EV')
def cell(p,x,y0,right):
    a='right' if right else 'left'; s=-1 if right else 1
    label(p+'_text',x,y0,22,96,a,font='default'); label(p+'_unit',x+s*98,y0,16,50,a,font='Montserrat_Medium'); label(p+'_data',x,y0+(48 if y0<250 else 46),38,200,a)
cell('PowerPct',72,184,0); cell('Voltage',72,280,0); cell('Current',1208,184,1); cell('MotorSpeed',1208,280,1)
pic('subpage3EV','MiSide3L','MiSide',72,240); pic('subpage3EV','MiSide3R','MiSide',958,240)
# 混动车的第三页（纯电车看不到，纯电的第三页是上面的 subpage3EV）：左边能量流图，右边六个数字。
# 右边横线上面是近 50 公里平均能耗（综合、电耗、油耗），下面是输出功率、总续航、HEV 里程
full('subpage3PHEV'); full('subpage5PHEV')
def hcell(p,x,y,w,big=0):
    label(p+'Dat',x-(1 if big else 0),y+(33 if big else 30),36 if big else 25,w+(4 if big else 8))
    for q in ('Text','Unit'): rect(p+q,1280,0,16,16,visible='false')      # 标题和单位画在 MiHevT 这张图里
hcell('Page3_AvgEngConsp_',C1,176,84,1); hcell('Page3_AvgEngConsp_Bat',C2,176,82); hcell('Page3_AvgEngConsp_Fuel',C3,176,80)
hcell('Page5_PowerPct_',C1,276,84,1); hcell('Page5_TotalRange_',C2,276,78); hcell('Page5_HEVOdo_',C3,276,80)
rect('Page3_AvgEngConsp_ICON',1280,0,16,16,visible='false'); pic('subpage5PHEV','MiHevT','MiHevT1',956,130)
# 能量流图：什么时候画哪一张、哪几段在流动，都是原厂程序按车辆数据决定的（14 种状态），这里只换画法和位置。
# 原来在第 6 页里，搬到第 3 页；动画由附加代码 flow 控制，只有看得见时才动
def flowpic(n,im,x,y,**p):
    w=N[n]; w['p']=[q for q in w['p'] if q[0]!='self_layout']; rect(n,x,y,*SP[im][:2],**p)
new('subpage3PHEV','view','MiFlow',0,0,1280,480,visible='true')      # 整个能量流图放在一个框里，仪表调试 App 挪动、隐藏时只动这一个框
for w in list(N['subpage6PHEV']['c']): PAR[dict(w['p'])['name']]=N['MiFlow']; N['MiFlow']['c'].append(w)
N['subpage6PHEV']['c'].clear()
flowpic('EngyFlwCarMod','EngyFlwCarMod1',1280,0); flowpic('EngyFlwWheel','EngyFlwWheel_Work1',FX0,152); flowpic('EngyFlwEngine','EngyFlwEngine_Work',1280,0)
flowpic('EngyFlwBat_Bg','EngyFlwBat_Bg',1280,0); flowpic('EngyFlwBat_HighLight','EngyFlwBat_HighLight',1280,0); flowpic('EngyFlwBat_NotWork','EngyFlwBat_NotWork',1280,0); flowpic('EngyTransCar','EngyTransCar',1280,0)
for n in ('EngyFlwCarMod','EngyFlwEngine','EngyFlwBat_Bg','EngyFlwBat_HighLight','EngyFlwBat_NotWork','EngyTransCar'): prop(N[n],'visible','false')      # 已经画进别的图里，不用再逐个处理
rect('EngyFlwBatSoc_bar',HUBX-28,BATY+5,53,20); flowpic('EngyFlwBg','EngyFlwBg0',FX0,FY0)
for n in FLOWS: flowpic('EngyFlwAni'+n,f'EngyFlwAni{n}1',*FLOWS[n][:2],interval=66)
flowpic('EngyFlwCoupler','EngyFlwCoupler_Blue',HUBX-14,227)
# 第四页：音乐。封面是车机发来的小图（JpegCardL），上面盖一层圆角边框
DIM='#8D939C'
new(None,'view','MusicPage',0,0,1280,480,'subpage3EV',visible='false'); sides('MusicPage','-')
pic('MusicPage','MusicNone','MusicNone1',CVX,CVY)
new('MusicPage','view','MusicOn',0,0,1280,480,visible='false'); new('MusicPage','view','MusicOff',0,0,1280,480,visible='true')
w=N['JpegCardL']; PAR['JpegCardL']['c'].remove(w); N['MusicOn']['c'].append(w); PAR['JpegCardL']=N['MusicOn']; rect('JpegCardL',CVX,CVY,CVS,CVS); pic('MusicOn','MusicFrame','MusicFrame1',CVX,CVY)
text('MusicOn','MusicT1','',1208,186,28,286,'right'); text('MusicOn','MusicT2','',1208,226,28,286,'right'); text('MusicOn','MusicArtist','',1208,282,21,286,'right',color=DIM)
text('MusicOff','MusicIdle','暂未播放',1208,226,26,250,'right',color=DIM)
# 第五页：地图。左边道路限速，右边导航信息
new(None,'view','MapPage',0,0,1280,480,'MusicPage',visible='false'); sides('MapPage')
new('MapPage','view','MapOn',0,0,1280,480,visible='false'); new('MapPage','view','MapOff',0,0,1280,480,visible='true')
pic('MapOn','MapSign','MapSign',159,144); text('MapOn','MapLimit','--',197,193,30,64,'center','Montserrat_Semi_Bold','#111111')
text('MapOn','MapRoad','',197,282,24,290,'center'); text('MapOn','MapLimitT','当前道路限速',197,314,18,200,'center',color=DIM)
if ADAS:   # 巡航车速、道路限速两个圆圈（96 到 156）就在箭头上方，箭头缩小四分之一放到它们下面
    for n in [k[len(PRE):-4] for k in FILES if re.fullmatch(re.escape(PRE)+r'NavArrow_\w+\.png',k)]: assert size(n)==(96,96),n; scaled(n,.75)
    new('MapOn','image','MapArrow',944,158,72,72,draw_type='default',image='NavArrow_straightW1')
else: new('MapOn','image','MapArrow',944,130,96,96,draw_type='default',image='NavArrow_straightW1')
text('MapOn','MapDist','',1160,226,46,120,'right','Montserrat_Semi_Bold'); text('MapOn','MapDistU','',1167,226,20,46,'left',color=DIM)
text('MapOn','MapNext','',1208,282,24,290,'right'); text('MapOn','MapRemain','',1208,314,18,290,'right',color=DIM); text('MapOn','MapEta','',1208,342,18,290,'right',color=DIM)
# 右边横线是导航进度：走过的部分盖一条蓝线，箭头停在当前位置。位置由车机 App 按“已走 / 全程”设置，不知道进度时不显示
box('MapOn','MapBar',958,241,12,5,'#2F8DFF',2); prop(N['MapBar'],'visible','false'); pic('MapOn','MapMark','MapMark',958,232,visible='false')
text('MapOff','MapIdleL','暂未开启导航',72,226,26,250,'left',color=DIM); text('MapOff','MapIdleR','暂未开启导航',1208,226,26,250,'right',color=DIM)
# 电量续航
energy(GX,'BatterySoc_ICON','BatSoc_dat','BatSoc_unit','BatRange_dat','BatRange_unit','BatSoc_bar',0)
# 时间（由车机 App 发送）
label('ClockTime',1224,36,22,112,'center'); label('ClockDate',1200,52,12,160,'center',font='default')
# 页签
rect('SubpageICON_PHEV',0,464,16,16); rect('SubpageICON_EV',0,464,16,16)   # 原来的 3 页图标停用，换成自己的 5 页图标
pic(None,'MiTabs','SubpageNum5_1_1',640-TABW//2,437)
# 驾驶模式名：底栏最右边，在竖分隔线（DIVR）和底栏右端（1256）的正中；ext.c 里横线的中心也写着 1193
text(None,'ModeText','标准',1193,BB,20,70,'center',color='#4D93FF'); box(None,'ModeLine',1173,464,40,3,'#2B7BFF',1)
# 警示灯
L1=['LowBeam','SideMarker','HighBeam','FrontFog','RearFog','SeatBelt','SeatBelt2','DoorOpen']
R1=['AVHWork','AVHFault','EPBWork','EPBFault','BrakeSystem','EPSFault','TirePressure','AirBag','ESCWork','ESCOff','EDR']
L2=['PowerRecycle','BatteryHeat','ChargingLine','ChargingStatus','Battery12VFault','BatteryIsLow','BatteryThermalRunaway']
R2=['Antitheft','VehicleFault','VehicleInsulatedFalut','DrivingPowerLimit','MotorOverHeat','LAMOff','ABS','EBSFault','EVP']
L3=['HoodOpen','TrailDoorOpen','WaterOverheat','TransMlf','GPF','EngineFault','EngOilPrs']
LAMP={**{n:(206+44*i,8) for i,n in enumerate(L1)},**{n:(692+44*i,8) for i,n in enumerate(R1)},**{n:(116+44*i,52) for i,n in enumerate(L2)},**{n:(852+44*i,52) for i,n in enumerate(R2)},**{n:(116+44*i,96) for i,n in enumerate(L3)},'TrunLeft':(436,52),'TrunRight':(804,52),'READY':(596,19)}
for n,(x,y) in LAMP.items(): rect('ICON_'+n,x,y)
assert {n for n in N if n.startswith('ICON_')}-{'ICON_EVorHEV'}=={'ICON_'+n for n in LAMP}
# 驾驶辅助标志
for n,x,y in (('ADAS_TrafficLight',866,111),('ADAS_RoadLimitSpeed',950,96),('ADAS_ACCSet',1014,96),('ADAS_ADASWkIndLt',1078,96),('ADAS_MemoryDriving',1142,96),('ADAS_LaneDeparture',1208,97),('ADAS_Collision',72,140),('ADAS_LaneDepartureForewarn',116,140),('ADAS_SpdLimit',958,372)): rect(n,x,y)
rect('ADAS_RoadLimitSpeedData',957,109); rect('ADAS_ACCSetSpeed',1021,109); rect('ADAS_SpdLimitText',994,374,50,30); rect('ADAS_SpdLimitData',1044,374,110,30)
if ADAS: rect('ADAS_Collision',72,96)     # 关掉防碰撞后它会一直亮：放到第三排警示灯的最左边，不盖住“左前轮”和音乐封面
# 弹窗：避开车速
for n in ('ADAS_Popups','ADAS_PopupsText','ADAS_Popups_DrTakovRqst'): rect(n,484,50)
rect('ADAS_Popups_DrTakovRqstICON',548,54); rect('ADAS_Popups_DrTakovRqstText',548,50)
for n in ('Motormeter_Popups','Motormeter_PopupsText','VehModInfo_Popups','Log_Popups'): rect(n,484,378)
for n in ('WarnBg','WarnText'): rect(n,440,302)

# 完全透明的空白图：程序会给它们换图但从不挪位置，放到屏幕外就不会再画（每画一张都要提交一次显卡）
for n in ('BgDrivingAdorn_L','BgDrivingAdorn_R','BgDrivingAdorn_B','DrivingBg_Lane','Power_img','SubpageICON_EV','SubpageICON_PHEV'): rect(n,1280,0,16,16)
if ADAS: rect('DrivingBg_Lane',512,LY,256,LH)

# ---------- 写布局 ----------
def pack(w):
    o=w['t'].encode().ljust(32,b'\0')+struct.pack('<4i',w['x'],w['y'],w['w'],w['h'])
    for k,v in w['p']: o+=k.encode()+b'\0'+v.encode()+b'\0'
    return o+b'\0'+b''.join(pack(c) for c in w['c'])+b'\0'
raw=FILES['assets/default/raw/ui/driving_page.bin']; assert raw[:4]+pack(lay.load(raw))==raw,'布局写回不一致'
LAYOUT=raw[:4]+pack(T); assert set(NAMES)<=set(re.findall(r'\tname\t(\S+)','')) or True

def main():
    shutil.rmtree(OUT,ignore_errors=True); os.makedirs(IMG); os.makedirs(OUT+'/orig')
    for n in SP:
        if 'orig/' in SP[n][2]: open(f'{OUT}/orig/{n}.png','wb').write(FILES[PRE+n+'.png'])
    for f in ('default','Montserrat_Medium','Montserrat_Regular','Montserrat_Semi_Bold'): open(f'{OUT}/{f}.ttf','wb').write(FILES[f'assets/default/raw/fonts/{f}.ttf'])
    # 排成一张大图
    pos=[]; x=y=rh=0; SW=2600
    for n in sorted(SP,key=lambda n:(n.startswith('NavArrow_'),-SP[n][1],n)):   # 箭头排最后：别的图位置不变，边缘才会和普通版一模一样
        w,h=SP[n][:2]
        if x+w>SW: x=0; y+=rh+2; rh=0
        pos.append((n,x,y,w,h)); x+=w+2; rh=max(rh,h)
    SH=y+rh
    css=''.join(f'@font-face{{font-family:{a};src:url({b}.ttf)}}' for a,b in (('CN','default'),('MM','Montserrat_Medium'),('MR','Montserrat_Regular'),('MS','Montserrat_Semi_Bold')))
    open(OUT+'/sheet.html','w').write(f'<!doctype html><meta charset=utf8><style>{css}html,body{{margin:0;background:transparent}}.s{{position:absolute;overflow:hidden}}</style>'+''.join(f'<div class=s style="left:{x}px;top:{y}px;width:{w}px;height:{h}px">{SP[n][2]}</div>' for n,x,y,w,h in pos))
    open(OUT+'/sheet.txt','w').write(''.join('%s %d %d %d %d %s\n'%(*p,GLOW.get(p[0],'0 0 0 0 0')) for p in pos))
    prof=OUT+'/chrome'; subprocess.run(['/Applications/Google Chrome.app/Contents/MacOS/Google Chrome','--headless=new','--disable-gpu','--no-first-run','--user-data-dir='+prof,'--allow-file-access-from-files',f'--window-size={SW},{SH}','--force-device-scale-factor=1','--hide-scrollbars','--default-background-color=00000000','--virtual-time-budget=4000',f'--screenshot={OUT}/sheet.png','file://'+OUT+'/sheet.html'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,timeout=90); shutil.rmtree(prof,ignore_errors=True)
    print(subprocess.run([W0+'/pngcut',OUT+'/sheet.png',OUT+'/sheet.txt',IMG],capture_output=True,text=True).stdout.strip(),'大图',SW,SH)
    open(OUT+'/driving_page.bin','wb').write(LAYOUT); lay.load(LAYOUT); open(OUT+'/new.lay','w').write(lay.flat(lay.load(LAYOUT)))
    new=dict(FILES); new['assets/default/raw/ui/driving_page.bin']=LAYOUT
    for n in SP: new[PRE+n+'.png']=open(f'{IMG}/{n}.png','rb').read()
    ck=lambda t,d:struct.pack('>I',len(d))+t+d+struct.pack('>I',zlib.crc32(t+d))
    for n,(w,h) in CLEAR.items(): new[PRE+n+'.png']=b'\x89PNG\r\n\x1a\n'+ck(b'IHDR',struct.pack('>IIBBBBB',w,h,8,6,0,0,0))+ck(b'IDAT',zlib.compress(bytes((4*w+1)*h),9))+ck(b'IEND',b''); open(f'{IMG}/{n}.png','wb').write(new[PRE+n+'.png'])
    dec=lambda F:sum(struct.unpack('>I',v[16:20])[0]*struct.unpack('>I',v[20:24])[0]*4 for k,v in F.items() if v[:4]==b'\x89PNG')
    # 资源包：文件顺序、对齐和原来一样
    names=[e[0] for e in ENT]+[PRE+n+'.png' for n in NEW]; body=b''; ents=b''; first=max(ENT[0][1],(16+72*len(names)+63)//64*64)
    for n in names:
        d=new[n]; ents+=n.encode().ljust(64,b'\0')+struct.pack('<II',first+len(body),len(d)); assert len(n)<64; body+=d+(b'' if n==names[-1] else bytes(-len(d)%64))
    pad=ROM[16+72*len(ENT):ENT[0][1]]; assert not any(pad),'清单后面不是空白'
    out=ents+bytes(first-16-len(ents))+body; out=ROM[:4]+struct.pack('<III',len(names),len(out)+16,0)+out; out=out[:12]+struct.pack('<I',crc32(out))+out[16:]
    tail=len(ROM)-(ENT[-1][1]+ENT[-1][2]); print('原包尾部',tail,'头',ROM[:16].hex(),'首文件',first,'总长',len(ROM),'->',len(out))
    open(OUT+'/rom_new.bin','wb').write(out)
    print('全部解码后占内存 %.1f MB（V2.71 是 %.1f MB）'%(dec(new)/2**20,dec(FILES)/2**20)); print('新增图片 %d 张：%s'%(len(NEW),' '.join(NEW)))
if __name__=='__main__': main()
