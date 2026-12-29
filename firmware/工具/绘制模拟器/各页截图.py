# 用真正的仪表程序把每一页画出来：纯电 / 混动、夜间 / 白天、五个页面，共 20 张 PNG
# 先编译：c++ -O2 -std=c++17 -o paint paint.cpp      用法：python3 各页截图.py 工作目录 输出目录
import sys,os,struct,subprocess,zlib
from concurrent.futures import ThreadPoolExecutor
H=os.path.dirname(os.path.abspath(__file__)); W,O=(os.path.abspath(x) for x in sys.argv[1:3]); N=1280*480*3+8; os.makedirs(O,exist_ok=True)
FN='2018d29c 2018eb70 2018ee28 2018f2a0 201915f0 2019349c 20193590 20193874 20193730 2019399c 20193b60 20193d04 201940e0 20194250 201943b4 2018f99c 2018ff04 2018f840 2019528c 2018f45c 2018fbb8 2018fd08 2019841c'.split()   # 原厂的各个刷新函数
def png(f,rgb):
    ch=lambda t,d: struct.pack('>I',len(d))+t+d+struct.pack('>I',zlib.crc32(t+d))
    open(f,'wb').write(b'\x89PNG\r\n\x1a\n'+ch(b'IHDR',struct.pack('>IIBBBBB',1280,480,8,2,0,0,0))+ch(b'IDAT',zlib.compress(b''.join(b'\0'+rgb[y*3840:y*3840+3840] for y in range(480))))+ch(b'IEND',b''))
def go(j):
    hy,th,pg=j; name='%s_%s_%d'%('混动' if hy else '纯电','夜' if th==1 else '日',pg+1); f=O+'/'+name; n=6 if hy else 3
    data='car 62 D N 0 0 0 %d %d\n'%(n,th)+''.join('poke %s\n'%x for x in ('2207dd38 0x%x'%(n<<6),'2207dcf8 0x%x'%(0x100*hy),'2207dd30 0x4e3e0218','2207dd04 0x%x'%(2<<17|1<<20),'2207dd1c 0x%08x'%(112<<16|1000),'2207dd20 0x%08x'%(78<<16),'2207dd24 0x%08x'%(643<<16|46),'2207de04 0x%x'%2864))
    clock='rect ODO_text 1168 13 112 31\nstep 1\nsty ODO_text normal:font_size 27\nsty ODO_text normal:font_name Montserrat_Semi_Bold\nsty ODO_text normal:text_align_h center\nsty ODO_text text_color %s\nstep 1\ntxt ODO_text 10:28\nvis ODO_text 1\nstep 1\n'%('#FFFFFF' if th==1 else '#0B0D10')   # 时间平时由 App 发送
    s='render x 0\nquiet\nstep 30\n'+data+'render '+f+'.raw 900\nfn 2019c21c "driving_page"\nstep 60\npoke 20295800 0x3130494d\ncost 40 40\npoke 2207dd68 0xff00\npage %d\n'%pg+data+'fn 20165da0 0x2207dcf8\n'+''.join('fn %s 0x2207dd68 0x2207dcf8\n'%x for x in FN)+'fn 20191928 0x20296f00 0x2207ddd8\n'+clock+'rt 1200 62 62 N 20 %d\nfn 20165da0 0x2207dcf8\n'%th+clock+'step 6\nrendinfo\n'
    r=subprocess.run([H+'/paint',W+'/app_mi.bin',H+'/data.bin',W+'/update_mi.bin'],input=s,capture_output=True,text=True,timeout=100); b=open(f+'.raw','rb').read(); os.remove(f+'.raw'); png(f+'.png',b[-N+8:]); return name,'有错误' if '故障' in r.stdout or '断言' in r.stdout else '好'
with ThreadPoolExecutor(4) as e:
    for r in e.map(go,[(h,t,p) for h in (0,1) for t in (1,2) for p in range(5)]): print(*r)
