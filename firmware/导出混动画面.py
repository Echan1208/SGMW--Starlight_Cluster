#!/usr/bin/env python3
"""给车机 App 的预览加上混动版：在已有的 assets（纯电画面）上补混动的元素位置和五页画面。可以重复运行。
用法：python3 导出混动画面.py 工作目录 App的assets目录"""
import sys,os
HERE=os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0,HERE+'/工具'); import lay
from pkg import rom_files
W,OUT=sys.argv[1:3]; R=rom_files(open(W+'/theme/rom_new.bin','rb').read()); X='assets/default/raw/images/xx/'
L={}
def go(w):
    a=dict(w['p']); L[a['name']]=(w,{k.replace('style:normal:','').replace('normal:',''):v for k,v in a.items()}); [go(c) for c in w['c']]
go(lay.load(open(W+'/theme/driving_page.bin','rb').read()))
rows=[l.split('\t') for l in open(OUT+'/layout.tsv').read().split('\n') if l]; IDX={r[1]:i for i,r in enumerate(rows)}
CELL={'Page3_AvgEngConsp_Bat':('PowerPct','近50km电耗','kW·h/100km','14.3'),'Page3_AvgEngConsp_Fuel':('Voltage','近50km油耗','L/100km','4.6'),'Page5_TotalRange_':('Current','总续航','km','648'),'Page5_HEVOdo_':('MotorSpeed','HEV里程','km','2864')}
FUEL=('FuelOil_ICON','FuelOil_bar','FuelOilRange_dat','FuelOilRange_unit')
names=['subpage3PHEV','subpage5PHEV','DriveModeView_PHEV','DriveMode_PHEV','ICON_EVorHEV',*FUEL]+[c+k for c in CELL for k in ('Text','Unit','Dat')]
for n in names:                                         # 位置和样式换成新布局里的
    w,a=L[n]; r=rows[IDX[n]]; r[3:7]=[str(w[k]) for k in 'xywh']; r[8]=str(a.get('opacity',255))
    if w['t']=='label': r[9]=(a.get('text','') or ''); r[11]=str(a.get('font_size',18)); r[12]=a.get('font_name','default'); r[13]=(a.get('text_color') or '#444444')[:7]; r[14]=a.get('text_align_h','center')
SC=[]; cur=None
for l in open(OUT+'/scenes.tsv').read().split('\n'):
    if not l: continue
    c=l.split('\t')
    if c[0]=='S': cur=(c[1:],[]); SC.append(cur)
    else: cur[1].append(c)
SC=[s for s in SC if len(s[0])==2]                      # 上次补的混动画面先去掉
imgs=set()
def row(n,al,val,text,im,fill,col): r=rows[IDX[n]]; imgs.update(x for x in (im,fill) if x); return [str(IDX[n]),*r[3:7],str(al),str(val),text,im,fill,col]
new=[]
for (sc,tag),rs in SC:
    if sc not in ('home','tyre','power','music','map'): continue
    th='1' if tag=='n' else '2'; by={rows[int(c[0])][1]:c for c in rs}; out=[]
    dim,lit=by['BatRange_unit'],by['BatRange_dat']
    for c in rs:
        n=rows[int(c[0])][1]; c=list(c)
        if n=='DriveModeView_EV': c=row('DriveModeView_PHEV',*c[5:7],c[7],c[8],c[9],c[10])
        elif n=='DriveMode_EV': c=row('DriveMode_PHEV',*c[5:7],c[7],c[8],c[9],c[10])
        elif n=='BatRange_dat': c[7]='112'
        for k,(ev,t,u,d) in CELL.items():
            if n.startswith(ev+'_'):
                part={'text':('Text',t),'unit':('Unit',u),'data':('Dat',d)}[n[len(ev)+1:]]; c=row(k+part[0],c[5],0,part[1],'','',c[10])
        out.append(c)
        if n=='BatRange_unit':
            b=L['FuelOil_bar'][1]; pick=lambda v:v[:-1]+th if v and X+v[:-1]+th+'.png' in R else v
            out+=[row('FuelOil_ICON',255,0,'','FuelOil_ICON'+th,'',''),row('FuelOil_bar',255,62,'',pick(b.get('bg_image','')),b.get('fg_image',''),''),row('FuelOilRange_dat',lit[5],0,'536','','',lit[10]),row('FuelOilRange_unit',dim[5],0,'km','','',dim[10]),
                  row('ICON_EVorHEV',255,0,'HEV','','',L['ICON_EVorHEV'][1]['text_color'])]
    new.append(((sc,tag,'h'),out))
for m in sorted(imgs):
    if m and not os.path.exists(f'{OUT}/img/{m}.png'): open(f'{OUT}/img/{m}.png','wb').write(R[X+m+'.png']); print('新图',m)
open(OUT+'/layout.tsv','w').write('\n'.join('\t'.join(r) for r in rows)+'\n')
open(OUT+'/scenes.tsv','w').write('\n'.join('\n'.join(['S\t'+'\t'.join(k)]+['\t'.join(c) for c in v]) for k,v in SC+new)+'\n')
print(len(SC),'组纯电画面，补',len(new),'组混动画面；油量条',L['FuelOil_bar'][1].get('bg_image'),L['FuelOil_bar'][1].get('fg_image'),'；标识',L['ICON_EVorHEV'][1])
