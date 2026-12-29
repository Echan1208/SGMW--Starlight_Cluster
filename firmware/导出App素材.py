#!/usr/bin/env python3
"""把新布局、各页画面、图片、字体和字库范围导出给车机 App。
用法：python3 导出App素材.py 工作目录 画面目录(模拟器导出的 名字_n.json / 名字_d.json) 示例值.json App的assets目录"""
import sys,os,json,shutil,struct
HERE=os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0,HERE+'/工具'); import lay
from pkg import rom_files
W,DD,OV,OUT=sys.argv[1:5]; V=json.load(open(OV)); R=rom_files(open(W+'/theme/rom_new.bin','rb').read()); X='assets/default/raw/images/xx/'
SCENES=('home','tyre','power','music','map','sport','boost'); CLOCK='ODO_text'
L={}; order=[]; par=[]
def go(w,p):
    a=dict(w['p']); L[a['name']]=(w,{k.replace('style:normal:',''):v for k,v in a.items()}); i=len(order); order.append(a['name']); par.append(p); [go(c,i) for c in w['c']]
go(lay.load(open(W+'/theme/driving_page.bin','rb').read()),-1); IDX={n:i for i,n in enumerate(order)}
clean=lambda s:s.replace('\t',' ').replace('\n',' ')
rows=[]; imgs=set(); sample={}
def pic(n):
    if not n: return ''
    if X+n+'.png' not in R: return ''
    imgs.add(n); return n
scenes=[]
for sc in SCENES:
    for tag in 'nd':
        D=json.load(open(f'{DD}/{sc}_{tag}.json')); assert {q['name'] for q in D}==set(order); scenes.append(f'S\t{sc}\t{tag}')
        def draw(i):
            q=D[i]; n=q['name']; w,a=L[n]; P={**a,**{k.replace('normal:',''):v for k,v in q['style'].items()}}; o={**q,**({k:v for k,v in V.get(n,{}).items() if n!=CLOCK})}
            vis=o['visible'] or i==0 or (sc=='music' and n=='JpegCardL')
            if not vis: return
            j=IDX['ClockTime'] if n==CLOCK else IDX[n]; al=o['opacity'] if o['opacity']>=0 else int(P.get('opacity',255))
            im=pic(o['image'] if w['t']=='image' else P.get('bg_image','')); fg=pic(P.get('fg_image','')) if w['t']=='progress_bar' else ''
            col=P.get('text_color') if w['t']=='label' else P.get('bg_color','') if w['t']=='view' else ''
            col=(col or '')[:7] if not (col and len(col)==9 and col.endswith('00')) else ''
            drawn=w['t'] in('view','window') or (w['t']=='label' and o['text']) or im or fg or w['t']=='mutable_image'
            if drawn and al>0:
                sample.setdefault(order[j],(o['text'],im)); r=L['ClockTime'][0] if n==CLOCK else o; scenes.append('\t'.join(map(str,(j,r['x'],r['y'],r['w'],r['h'],al,round(float(o.get('value',0)),1),clean(o['text']),im,fg,col))))
            for k in q['kids']: draw(k)
        draw(0)
for i,n in enumerate(order):
    w,a=L[n]; t,im=sample.get(n,('',''))
    if not im and n.startswith(('ICON_','ADAS_Pop','Motormeter_P','radar_R')): im=pic(a.get('image') or a.get('bg_image') or '')
    if not t and n in('ADAS_PopupsText','Motormeter_PopupsText','ADAS_Popups_DrTakovRqstText'): t='提示文字'
    if not t and w['t']=='label': t=a.get('text','') or ''
    rows.append('\t'.join(map(str,(par[i],n,w['t'],w['x'],w['y'],w['w'],w['h'],int(a.get('visible','true')!='false'),a.get('opacity',255),clean(t),im,a.get('font_size',18),a.get('font_name','default'),(a.get('text_color') or a.get('bg_color') or '#444444')[:7],a.get('text_align_h','center'),int(a.get('vertical')=='true'),int(a.get('reverse')=='true'),a.get('round_radius',0)))))
for d in ('W','B'):
    for k in ('left','right','leftfront','rightfront','leftback','rightback','straight','uturn','arrive','roundabout'): assert pic(f'NavArrow_{k}{d}1'),k
for k in '12': pic('MusicNone'+k)
shutil.rmtree(OUT+'/img',ignore_errors=True); os.makedirs(OUT+'/img')
open(OUT+'/layout.tsv','w').write('\n'.join(rows)+'\n'); open(OUT+'/scenes.tsv','w').write('\n'.join(scenes)+'\n')
for m in imgs: open(f'{OUT}/img/{m}.png','wb').write(R[X+m+'.png'])
for f in ('Montserrat_Regular','Montserrat_Medium','Montserrat_Semi_Bold'): open(f'{OUT}/{f}.ttf','wb').write(R[f'assets/default/raw/fonts/{f}.ttf'])
# 仪表中文字库里有哪些字（65536 位）+ 每个常用字符的宽度（千分之一字高），App 据此剔掉显示不出来的字、算长度
b=R['assets/default/raw/fonts/default.ttf']; nt=struct.unpack('>H',b[4:6])[0]; T={b[12+16*i:16+16*i].decode():struct.unpack('>II',b[20+16*i:28+16*i]) for i in range(nt)}
c=b[T['cmap'][0]:sum(T['cmap'])]; G={}
for i in range(struct.unpack('>H',c[2:4])[0]):
    off=struct.unpack('>I',c[8+8*i:12+8*i])[0]
    if struct.unpack('>H',c[off:off+2])[0]!=4: continue
    sc=struct.unpack('>H',c[off+6:off+8])[0]//2; g=lambda k:struct.unpack('>%dH'%sc,c[k:k+2*sc]); E=g(off+14); S=g(off+16+2*sc); D=g(off+16+4*sc); RO=g(off+16+6*sc)
    for k in range(sc):
        for ch in range(S[k],E[k]+1):
            if ch==0xffff: continue
            if RO[k]: z=off+16+6*sc+2*k+RO[k]+2*(ch-S[k]); gi=struct.unpack('>H',c[z:z+2])[0]; gi=(gi+D[k])&65535 if gi else 0
            else: gi=(ch+D[k])&65535
            if gi: G[ch]=gi
upm=struct.unpack('>H',b[T['head'][0]+18:T['head'][0]+20])[0]; nh=struct.unpack('>H',b[T['hhea'][0]+34:T['hhea'][0]+36])[0]; hm=T['hmtx'][0]
adv=lambda gi:struct.unpack('>H',b[hm+4*min(gi,nh-1):hm+4*min(gi,nh-1)+2])[0]*1000//upm
bits=bytearray(8192)
for ch in G: bits[ch>>3]|=1<<(ch&7)
open(OUT+'/glyphs.bin','wb').write(bytes(bits)+b''.join(struct.pack('>H',adv(G[ch]) if ch in G else 1000) for ch in range(0x250)))
print(len(rows),'个元素',len(scenes),'行画面',len(imgs),'张图片',len(G),'个字；宽度：a',adv(G[97]),'中',adv(G[0x4e2d]),'空格',adv(G[32]))
