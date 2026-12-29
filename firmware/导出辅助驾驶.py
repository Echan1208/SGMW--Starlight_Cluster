#!/usr/bin/env python3
"""给车机 App 加上辅助驾驶版的差别：哪几个元素的位置不一样、路面图片。App 从仪表回执里知道连的是哪一版。可以重复运行。
用法：python3 导出辅助驾驶.py 辅助驾驶版工作目录 App的assets目录"""
import sys,os
HERE=os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0,HERE+'/工具'); import lay
from pkg import rom_files
W,OUT=sys.argv[1:3]; R=rom_files(open(W+'/theme/rom_new.bin','rb').read()); L={}
def go(w): L[dict(w['p'])['name']]=w; [go(c) for c in w['c']]
go(lay.load(open(W+'/theme/driving_page.bin','rb').read())); O=[]
for n in ('Speed_dat','Speed_unit','DrivingBg_Lane','MapArrow'):
    w=L[n]; im=['','']
    if n=='DrivingBg_Lane':
        for i in '12': im[int(i)-1]='Road'+i; open(f'{OUT}/img/Road{i}.png','wb').write(R[f'assets/default/raw/images/xx/{n}{i}.png'])
    O.append('\t'.join(map(str,(n,w['x'],w['y'],w['w'],w['h'],*im))))
open(OUT+'/adas.tsv','w').write('\n'.join(O)+'\n'); print('\n'.join(O))
