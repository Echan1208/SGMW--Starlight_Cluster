# 从 ext.c 算出 struct mi 里各项的位置
import subprocess,struct,sys,re,json
H=__import__('os').path.dirname(__import__('os').path.abspath(__file__)); S=__import__('tempfile').mkdtemp()+'/'; src=open(H+'/../ext.c',encoding='utf-8').read()
F='f b sub px pg gold gap frames cost p u V sv hn rs rip due iv cmax pre dirty ring boost dots theme tc pt at st av gw cw turn act win pnew cver ses owe bgp dotp flat wk ni sw nfull nlive why bv tr cp rt rv top nu un gs slow half show fast nfast nskip vg'.split()
i=src.index('typedef const char*S;'); open(S+'off.c','w').write(src[:i]+'const u32 OFF[]={'+','.join('__builtin_offsetof(struct mi,%s)'%x for x in F)+',sizeof(struct mi)};')
subprocess.run(['clang','--target=armv7a-none-eabi','-ffreestanding','-w','-c',S+'off.c','-o',S+'off.o'],check=True)
o=open(S+'off.o','rb').read(); sh,=struct.unpack('<I',o[0x20:0x24]); n,=struct.unpack('<H',o[0x30:0x32])
for k in range(n):
    h=struct.unpack('<10I',o[sh+40*k:sh+40*k+40])
    if h[1]==1 and h[5]==4*(len(F)+1): v=struct.unpack('<%dI'%(len(F)+1),o[h[4]:h[4]+h[5]])
d=dict(zip(F+['SIZE'],v)); print(d); open(H+'/off.inc','w').write('static std::map<std::string,u32> OFF={'+','.join('{"%s",%d}'%(a,0x20296600+b) for a,b in d.items())+'};')
