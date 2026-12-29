#!/usr/bin/env python3
"""第一步：从小菱助手作者发布的两个固件包里取出编译需要的东西。
用法：python3 准备.py wuling-xingguang-2023-ic_V2.71.zip wuling-xingguang-2023-rollback-ic_V2.72.zip 工作目录
输出：工作目录/{update_mod.bin, rom_mod.bin, pngcut}，以及 build/ 里两个只改了部件名的原始包（后面打包要用）"""
import sys,os,io,json,struct,subprocess,zipfile,hashlib
HERE=os.path.dirname(os.path.abspath(__file__)); FW=HERE+'/build'
theme,back,W=(os.path.abspath(x) for x in sys.argv[1:4]); os.makedirs(W,exist_ok=True)
for src,ver,dst in ((theme,'ic_V2.71','V2.71_改版_2025车机可识别'),(back,'ic_V2.72','V2.72_回滚_2025车机可识别')):
    z=zipfile.ZipFile(src); f={n.split('/')[-1]:z.read(n) for n in z.namelist() if not n.endswith('/')}; c=f['update_config.txt']
    assert json.loads(c)['ecus'][0]['targetVersion']==ver,'应该是 %s 的包：%s'%(ver,src)
    assert hashlib.md5(f['instrument.zip']).hexdigest().upper()==f['md5.txt'].decode().strip().upper(),'文件损坏，请重新下载：'+src
    assert c.count(b'"ICSystem"')==1; f['update_config.txt']=c.replace(b'"ICSystem"',b'"ICsystem"')   # 2025 款车机只认小写的 s
    d=f'{FW}/{dst}/update'; os.makedirs(d,exist_ok=True)
    for n,b in f.items(): open(f'{d}/{n}','wb').write(b)
    if ver=='ic_V2.71': up=zipfile.ZipFile(io.BytesIO(f['instrument.zip'])).read('update.bin')
n,=struct.unpack('<I',up[4:8]); size=next(s for _,o,s in (struct.unpack('<III',up[0x18+12*i:0x24+12*i]) for i in range(n)) if o==0x4c0000)
open(W+'/update_mod.bin','wb').write(up); open(W+'/rom_mod.bin','wb').write(up[0x4c0000:0x4c0000+size])
subprocess.run(['c++','-O2','-std=c++17','-o',W+'/pngcut',HERE+'/工具/pngcut.cpp','-lz'],check=True); print('好了：',W)
