#!/usr/bin/env python3
"""导出 App 素材的第一步：在电脑上跑真正的仪表程序，把各页画面存成 json（纯电 7 种、混动 5 种，各有夜间和白天）。
用法：python3 导出画面.py 工作目录 画面目录      （工作目录里要有 app_mi.bin 和 theme/new.lay）"""
import sys,os,subprocess,struct
from concurrent.futures import ThreadPoolExecutor
HERE=os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0,HERE)
from 命令 import *
W,OUT=(os.path.abspath(x) for x in sys.argv[1:3]); os.makedirs(OUT,exist_ok=True); SIM=OUT+'/sim'
subprocess.run(['c++','-O2','-std=c++17','-w','-o',SIM,HERE+'/../sim.cpp'],check=True)
clk=lambda c:send([rect('ODO_text',1144,8,80,31),style('ODO_text','normal:font_size','27'),style('ODO_text','normal:font_name','Montserrat_Semi_Bold'),style('ODO_text','normal:text_align_h','right'),style('ODO_text','text_color',c),cmd(6,'ODO_text',b'\xff'),text('ODO_text','10:28'),show('ODO_text',1)])
# 混动车的数据从仪表收到的车辆信息里来：车型、里程、电量、续航、油量、能量流状态；再把仪表各项的刷新函数叫一遍
CUR,PREV=0x2207dcf8,0x2207dd68
FN='2018d29c 2018eb70 2018ee28 2018f2a0 201915f0 2019349c 20193590 20193874 20193730 2019399c 20193b60 20193d04 201940e0 20194250 201943b4 2018f99c 2018ff04 2018f840 2019528c 2018f45c 2018fbb8 2018fd08 2019841c 201917e0 20191668'.split()
def gate():
    """能量流的刷新入口：看 0x20167864 那条跳转指向哪里"""
    w,=struct.unpack_from('<I',open(W+'/app_mi.bin','rb').read(),0x167864); o=w&0xffffff; return '%x'%(0x20167864+8+4*(o-(1<<24) if o>>23 else o))
poke=lambda p:''.join('data 0x%x 0x%x\ng 0x%x 0x%x\n'%(o,v,CUR+o,v) for o,v in p.items())
FRESH=''.join('fn %s 0x%x 0x%x\n'%(x,PREV,CUR) for x in FN)+'g 0x%x 0xff00\nfn 20190084 0x%x 0x%x win\nfn 20191928 0x20296f00 0x2207ddd8\n'%(PREV,PREV,CUR)
def script(tag,night,hy):
    c='#FFFFFF' if night==1 else '#080D11'; q='W' if night==1 else 'B'; n=6 if hy else 3; T=tag+'h'*hy; o=['boot\n']
    data={0:0x100,0x14:21560,0x18:684,0x38:0x4e3e0000|536,0x0c:2<<17|1<<20,0x24:112<<16|1052,0x20:345<<16|1220,0x28:78<<16,0x2c:643<<16|208,0x3c:ord('D')|5<<8|117<<16} if hy else {}
    first=poke({0:0x100}) if hy else ''; o+=[first,'init\n',first,'car 0 P N 0 0 0 %d %d\ntheme\nhooktick 60\ncar 62 D N 26 17 0 %d %d\n'%(n,night,n,night)]
    if hy: o+=[poke(data),'g 0x2207de04 2864\n',FRESH]
    o+=['hooktick 110\n']
    def shot(s): o.append(clk(c)+'hooktick 3\ndump %s/%s_%s.json\n'%(OUT,s,T))
    shot('home')
    for i,s in ((1,'tyre'),(2,'power')):
        o.append(send([page(i)])+'hooktick 6\n')
        if hy: o.append(FRESH+'fn %s 0x%x 0x%x\nhooktick 6\n'%(gate(),PREV,CUR))
        shot(s)
    o.append(send([page(3)])+'hooktick 4\n'+send(music('','歌曲名称','歌手'))); shot('music')
    o.append(send([page(4)])+'hooktick 4\n'+send(nav('60','当前道路',f'NavArrow_right{q}1','300','米','进入下一条道路','剩余 12.6 公里 · 25 分钟','预计 10:53 到达')+[rect('MapBar',958,241,107,5),rect('MapMark',1053,232,24,22),show('MapBar',1),show('MapMark',1)])); shot('map')
    if not hy:
        o.append(send([page(0)])+'car 88 D S 34 23 0 3 %d\nhooktick 110\n'%night); shot('sport')
        o.append('car 96 D S 96 64 0 3 %d\nhooktick 52\n'%night); shot('boost')
    return ''.join(o)
def go(j):
    r=subprocess.run([SIM,W+'/app_mi.bin',W+'/theme/new.lay'],input=script(*j),capture_output=True,text=True,timeout=90); bad=[l for l in (r.stdout+r.stderr).split('\n') if 'FAULT' in l]; assert not bad and r.returncode==0,(j,r.returncode,bad[:2])
with ThreadPoolExecutor(4) as e: list(e.map(go,[(t,n,h) for t,n in (('n',1),('d',2)) for h in (False,True)]))
print('好了：',len([f for f in os.listdir(OUT) if f.endswith('.json')]),'个画面')
