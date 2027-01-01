#!/usr/bin/env python3
"""做给车友下载的一组固件包。用法：python3 打发布包.py
版本号：从 3.40 起，同一次发布的所有包都用同一个版本号，刷回原厂包也一样，两种车机各 3 个，共 6 个压缩包。
升级页面上只看得到版本号，分不出是哪一种包，要靠文件名和 MD5 区分。
以前三组是 3.10～3.12、3.20～3.22、3.30～3.32，每组有两个原厂包（基础回滚、刷回原厂），里面的仪表程序一模一样，只差版本号；
车机不比较版本号大小（2025 款看过程序，车友反复刷也都能认），所以只留“刷回原厂包”：覆盖第三方固件前先刷它，不想用主题了也刷它。
仪表程序全部取自已经核对过的包，只换 update_config.txt 里的部件名、版本号和预计时间，instrument.zip 一个字节不动。
预计时间：车机读的是 TimeNeeded，小菱助手的包写成 timeNeeded，所以一直显示 0 分钟。2025 款车机的程序只把它显示出来、写进日志，不当超时用。
每次发布整组换一个新号（下一组全部 3.50），方便车友分辨新旧。"""
import os,json,zipfile,hashlib,struct,sys,subprocess,tempfile
HERE=os.path.dirname(os.path.abspath(__file__)); FW=HERE+'/build'; OUT=FW+'/发布包'
THEME=BACK='ic_V3.40'; MIN='6'   # 预计升级时间，分钟
SRC={'原厂':'V2.72_回滚_2025车机可识别','普通':'V2.71_小米主题_v14_2025车机可识别','辅助':'V2.71_小米主题_v14_辅助驾驶版_2025车机可识别'}
MD5={'原厂':'BEE28AFB5DA1692D53C1013C1AFA06BE','普通':'62E76FD5F8D17DB9DAE69B2F1917FC33','辅助':'0DD47B7A82551464E1384E833864D79F'}
KIND=[('主题固件-普通版','普通',THEME),('主题固件-辅助驾驶版','辅助',THEME),('刷回原厂包','原厂',BACK)]
# 文件名用简体中文：车机-版本号-用途.zip。车机只认里面的 update 文件夹，不看压缩包叫什么
CN={'HU2025':'2025款车机','HU2324':'23-24款车机'}
def zipname(car,ver,tag): return f'{CN[car]}-{ver[3:]}-{tag}.zip'
# GitHub Releases 会改掉带中文的文件名：上传时用短名字，中文名写进显示名（gh release upload 标签 '短名字#中文名'）
def github(car,ver,tag): return f"{CN[car][:-3]}-{ver[3:]}{'-ADAS' if '辅助' in tag else '-STOCK' if '原厂' in tag else ''}.zip"
CAR=[('HU2025','ICsystem'),('HU2324','ICSystem')]
# 预计时间的字段名：2025 款车机读 TimeNeeded（看过程序）；老车机的程序没看到过，原厂包写 TimeNeeded、小菱助手的包写 timeNeeded，所以两种都写
TIME={'HU2025':('TimeNeeded',),'HU2324':('timeNeeded','TimeNeeded')}
NAMES=('instrument.zip','instrument_versions.txt','md5.txt','update_config.txt')
ok=True
def chk(t,c,d=''):
    global ok; ok&=bool(c); print(('通过  ' if c else '失败  ')+t,d)
rd=lambda p:open(p,'rb').read()
os.makedirs(OUT,exist_ok=True); sums=[]
for car,ecu in CAR:
    for tag,k,ver in KIND:
        s=f'{FW}/{SRC[k]}/update/'; f={n:rd(s+n) for n in NAMES}; c=json.loads(f['update_config.txt'])['ecus'][0]
        old=('"%s"'%c['targetVersion']).encode(); assert c['ecuName']=='ICsystem' and f['update_config.txt'].count(old)==1 and f['update_config.txt'].count(b'"ICsystem"')==1
        f['update_config.txt']=f['update_config.txt'].replace(old,b'"%s"'%ver.encode()).replace(b'"ICsystem"',b'"%s"'%ecu.encode())
        t=b'"timeNeeded": "15"'; assert f['update_config.txt'].count(t)==1; f['update_config.txt']=f['update_config.txt'].replace(t,(',\n\t "'.join('%s": "%s"'%(x,MIN) for x in TIME[car])).join(('"','')).encode())
        name=zipname(car,ver,tag)
        with zipfile.ZipFile(f'{OUT}/{name}','w',zipfile.ZIP_DEFLATED,compresslevel=9) as z:
            d=zipfile.ZipInfo('update/',(2026,12,30,12,0,0)); d.create_system=3; d.external_attr=0o40755<<16|0x10; z.writestr(d,b'')
            for n in NAMES: i=zipfile.ZipInfo('update/'+n,(2026,12,30,12,0,0)); i.compress_type=8 if n.endswith('.txt') else 0; i.create_system=3; i.external_attr=0o100644<<16; z.writestr(i,f[n])   # 权限要写对，否则 Mac 解压后打不开文件夹
# ---- 从成品重新读，逐个核对 ----
TB=[]
for i in range(256):
    x=i<<24
    for _ in range(8): x=((x<<1)^0x04c11db7 if x&0x80000000 else x<<1)&0xffffffff
    TB.append(x)
def crc(b,x=0xffffffff):
    for q in b: x=((x<<8)&0xffffffff)^TB[(x>>24)^q]
    return x
seen={}
for car,ecu in CAR:
    for tag,k,ver in KIND:
        name=zipname(car,ver,tag); p=f'{OUT}/{name}'; z=zipfile.ZipFile(p); print(name,os.path.getsize(p))
        chk('压缩包完整，最外层只有 update 文件夹',z.testzip() is None and z.namelist()==['update/']+['update/'+n for n in NAMES])
        with tempfile.TemporaryDirectory() as t:   # 真的解压一遍，看文件夹打不打得开、文件对不对
            for i,cmd in enumerate((['unzip','-q',p,'-d'],['ditto','-x','-k',p])):
                o=f'{t}/{i}'; r=subprocess.run(cmd+[o]).returncode
                chk('用 %s 解压后内容一致'%cmd[0],r==0 and sorted(os.listdir(o+'/update'))==sorted(NAMES) and all(rd(f'{o}/update/{n}')==z.read('update/'+n) for n in NAMES))
        b=z.read('update/instrument.zip'); m=hashlib.md5(b).hexdigest().upper(); chk('仪表程序就是核对过的那一份',m==MD5[k] and b==rd(f'{FW}/{SRC[k]}/update/instrument.zip'),m)
        chk('md5.txt 和 instrument.zip 对得上',z.read('update/md5.txt').decode().strip().upper()==m)
        q=json.loads(z.read('update/update_config.txt')); e=q['ecus'][0]; o=json.loads(rd(f'{FW}/{SRC[k]}/update/update_config.txt')); r=o['ecus'][0]
        X=('ecuName','targetVersion','timeNeeded','TimeNeeded'); chk('配置只有部件名、版本号和预计时间不同',len(q['ecus'])==1 and e['ecuName']==ecu and e['targetVersion']==ver and {a:b for a,b in e.items() if a.lower()=='timeneeded'}=={x:MIN for x in TIME[car]} and {a:b for a,b in e.items() if a not in X}=={a:b for a,b in r.items() if a not in X} and q['partNumber']==o['partNumber'],(ecu,ver,TIME[car],MIN+' 分钟'))
        if m not in seen:   # 升级文件自带的校验码，同一份只算一次
            U=zipfile.ZipFile(__import__('io').BytesIO(b)).read('update.bin'); g=bytearray(U); g[12:16]=bytes(4); seen[m]=(crc(g),struct.unpack('<I',U[12:16])[0],U[0x10:0x18],len(U))
        a=seen[m]; chk('升级文件自带校验码正确，型号 HV10510C',a[0]==a[1] and a[2].startswith(b'HV10510C'),(hex(a[0]),a[2]))
        if k=='原厂': chk('是五菱 F510C V2.25 原厂程序（公开校验值）',a[0]==0x952450C7 and a[3]==20958144)
        sums.append(hashlib.sha256(rd(p)).hexdigest()+'  '+name)
v=[tuple(map(int,x[4:].split('.'))) for x in ('ic_V2.78',THEME)]; chk('所有包同一个版本号，高于小菱助手目前最高的 2.78 和我们上一组的 3.32',len({x for _,_,x in KIND})==1 and v[1]>max(v[0],(3,32)),{x for _,_,x in KIND})
sn=[github(c,v_,t_) for c,_ in CAR for t_,_,v_ in KIND]; chk('GitHub 上的 6 个短名字不重复，只有英文数字',len(set(sn))==6 and all(x.isascii() for x in sn),sn)
open(OUT+'/SHA256SUMS.txt','w',encoding='utf-8').write('\n'.join(sums)+'\n'); print('结果：','全部通过' if ok else '有失败项'); sys.exit(0 if ok else 1)
