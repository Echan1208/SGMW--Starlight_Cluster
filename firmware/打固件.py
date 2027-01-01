#!/usr/bin/env python3
"""把主题资源和少量程序改动打进 V2.71，生成 update.bin。
用法：python3 打固件.py 工作目录 [辅助驾驶]   （先跑 生成主题.py，两边要写得一样）
工作目录要有 update_mod.bin（V2.71 原包）；输出 工作目录/app_mi.bin、update_mi.bin"""
import sys,os,struct,subprocess
HERE=os.path.dirname(os.path.abspath(__file__)); W=os.path.abspath(sys.argv[1]); ADAS=sys.argv[2:]==['辅助驾驶']; assert ADAS or not sys.argv[2:],sys.argv; SY=78 if ADAS else 100; BASE=0x20000000
up=bytearray(open(W+'/update_mod.bin','rb').read())
APP_OFF,ANI_OFF,ROM_OFF=0x40000,0x3c0000,0x4c0000
n=struct.unpack('<I',up[4:8])[0]; parts=[struct.unpack('<III',up[0x18+12*i:0x24+12*i]) for i in range(n)]
ia=[i for i,p in enumerate(parts) if p[1]==APP_OFF][0]; ir=[i for i,p in enumerate(parts) if p[1]==ROM_OFF][0]
app=bytearray(up[APP_OFF:APP_OFF+parts[ia][2]]); END0=len(app)
w=lambda a:struct.unpack_from('<I',app,a-BASE)[0]
def put(a,old,new,why):
    assert w(a)==old,'%08x 是 %08x，不是预期的 %08x'%(a,w(a),old); struct.pack_into('<I',app,a-BASE,new); LOG.append('%08x  %08x -> %08x  %s'%(a,old,new,why)); PATCH.add(a)
LOG=[]; PATCH=set()
movw=lambda rd,v:0xe3000000|(v>>12<<16)|rd<<12|v&0xfff
def br(cond,link,a,t): return cond<<28|(0xb if link else 0xa)<<24|((t-a-8)>>2)&0xffffff
# ---- 附加代码 ----
CODE,DATA,STATE,LIMIT=0x20297000,0x20295800,0x20296600,0x2029f000     # 0x20295100 到 0x203c0000 之间程序不用；V2.76 的程序也占到 0x20296600
obj=W+'/ext.o'; subprocess.run(['clang','--target=armv7a-none-eabi','-marm','-march=armv7-a','-mfloat-abi=softfp','-mfpu=vfpv3-d16','-mno-unaligned-access','-mno-implicit-float','-Os','-ffreestanding','-fno-pic','-fno-stack-protector','-fno-unwind-tables','-fno-asynchronous-unwind-tables','-fno-builtin','-fno-jump-tables','-fno-merge-all-constants','-w','-DADAS=%d'%ADAS,'-c',HERE+'/工具/ext.c','-o',obj],check=True)
o=open(obj,'rb').read(); shoff,=struct.unpack('<I',o[0x20:0x24]); shn,shs=struct.unpack('<HH',o[0x30:0x34])
SH=[struct.unpack('<10I',o[shoff+40*i:shoff+40*i+40]) for i in range(shn)]; nm=lambda t,i:o[SH[t][4]+i:o.index(b'\0',SH[t][4]+i)].decode()
NAME=[nm(shs,x[0]) for x in SH]
# 代码在前，常量文字和表紧跟在后面；不允许有可写数据段
keep=[k for k,x in enumerate(SH) if x[5] and (NAME[k]=='.text' or NAME[k].startswith(('.rodata','.data.rel.ro')))]; keep.sort(key=lambda k:NAME[k]!='.text')
assert not [NAME[k] for k,x in enumerate(SH) if x[5] and x[2]&2 and x[2]&1 and k not in keep],'附加代码不能带可写数据段'
text=bytearray(); BASE_OF={}
for k in keep:
    al=max(SH[k][8],4); text+=bytes(-len(text)%al); BASE_OF[k]=len(text); text+=o[SH[k][4]:SH[k][4]+SH[k][5]]
sy=SH[NAME.index('.symtab')]; S=[struct.unpack('<IIIBBH',o[sy[4]+16*i:sy[4]+16*i+16]) for i in range(sy[5]//16)]
SYM={nm(sy[6],x[0]):BASE_OF[x[5]]+x[1] for x in S if x[5] in BASE_OF and x[0]}
for k,x in enumerate(SH):
    if x[1]!=9 or x[7] not in BASE_OF: continue
    for i in range(x[5]//8):
        off,inf=struct.unpack('<II',o[x[4]+8*i:x[4]+8*i+8]); y=S[inf>>8]; ty=inf&255; at=BASE_OF[x[7]]+off
        assert y[5] in BASE_OF,'附加代码引用了外部函数 '+nm(sy[6],y[0]); to=BASE_OF[y[5]]+y[1]; ins,=struct.unpack_from('<I',text,at)
        if ty in (28,29): add=ins&0xffffff; add=(add-(1<<24) if add>>23 else add)*4; ins=ins&0xff000000|((to+add-at)>>2)&0xffffff
        elif ty==2: ins=(ins+CODE+to)&0xffffffff
        elif ty in (43,44):
            v=(CODE+to+((ins>>4&0xf000)|(ins&0xfff)))&0xffffffff if ty==43 else None
            if ty==44: v=(CODE+to+((ins>>4&0xf000)|(ins&0xfff)))>>16
            v&=0xffff; ins=ins&0xfff0f000|(v>>12)<<16|v&0xfff
        else: raise AssertionError('不认识的引用类型 %d'%ty)
        struct.pack_into('<I',text,at,ins)
assert END0<=0x95100+0x200000 and CODE+len(text)<=LIMIT
app+=bytes(DATA-BASE-END0)+struct.pack('<8I',0x3130494d,10,0,0,0,0,0,0)+bytes(200*16+128); assert BASE+len(app)<=STATE; app+=bytes(CODE-BASE-len(app))+text
E=lambda n:CODE+SYM[n]
put(0x201910c0,br(14,1,0x201910c0,0x20284668),br(14,1,0x201910c0,E('ui_entry')),'界面刷新：多查一次调试命令')
lo16=lambda v:v&0xffff
put(0x2019bf40,br(14,1,0x2019bf40,0x20189278),br(14,1,0x2019bf40,E('page_init')),'行车页新建：重新认元素')
put(0x2028731c,0x1a000000,0xea000000,'作者每次刷新都按 3 页规则改页面显示：停用，改由 mi_tick 管理')
put(0x20198eb8,br(14,1,0x20198eb8,0x2019106c),br(14,1,0x20198eb8,E('reopen')),'行车页重新打开：重新认元素')
put(0x2028466c,0xe300320c,movw(3,lo16(E('page_update'))),'切页：换成 5 页的流程'); put(0x20284674,0xe3423019,movw(3,E('page_update')>>16)|0x400000,'切页')
for a in (0x20167864,0x20198fa8): put(a,br(14,1,a,0x20194a9c),br(14,1,a,E('flow_gate')),'混动能量流图：看得见时才更新，看不见时动画停掉')
put(0x2028b858,br(8,0,0x2028b858,0x2028ca0c),br(8,0,0x2028b858,E('rx_stub')),'网络消息：认识 0x4D 调试命令')
put(0x20286bd8,0xe3510032,br(14,0,0x20286bd8,E('gate_stub')),'图片最小间隔 50 -> 可调，默认 10')
for a in (0x202844e0,0x20284534,0x202845f8): put(a,br(14,1,a,0x2028b020),br(14,1,a,E('stat_entry')),'状态消息：补一条调试回执')
put(0x2022e398,0xe92d4010,br(14,0,0x2022e398,E('pic_timer')),'图片框定时重画：看不见就不画，封面每秒兜底一次')
put(0x202872cc,br(14,1,0x202872cc,0x2028db90),br(14,1,0x202872cc,E('cover_stub')),'歌词开关关着时照样显示封面（原来是藏掉）')
put(0x20289f4c,0x1a000000,0xea000000,'歌词开关打开时作者还有一处按 3 页规则改页面显示：同样停用')
put(0x202867cc,0xe59a015c,0xe3a00000,'图片设置不再顺带把车速摆回默认位置（专门的车速设置仍然有效）')
put(0x2028f8ac,0xe7801002,br(14,1,0x2028f8ac,E('conv_stub')),'封面换算完：记下内容是新的')
put(0x2022e10c,0xe1d500bc,0xe1a00004,'图片框重画：不再每次都标“内容已变”'); put(0x2022e110,0xe3900008,br(14,1,0x2022e110,E('pic_mark')),'图片框重画：内容真的变了才标'); put(0x2022e114,0xe1c500bc,0xe1a00000,'图片框重画')
put(0x2008314c,br(14,1,0x2008314c,0x2007cbcc),br(14,1,0x2008314c,E('tex_stub')),'更新贴图：用图片自己的颜色格式')
# 内存分配器每次申请/释放都在一张 10240 格的调试登记表里从头找到尾，占了画面绘制近九成的指令；表只用来打印占用量，返回值没人看
put(0x2004e96c,0xe92d4030,0xe12fff1e,'内存调试登记：跳过（申请）'); put(0x2004e9c4,0xe3a01000,0xe12fff1e,'内存调试登记：跳过（释放）')
# 界面主循环：每转一圈先按真实时间推动画，再决定这一圈画不画；等屏幕缓冲的时间单独记，好算出真正画一帧要多久
put(0x201ae318,br(14,1,0x201ae318,0x2014cc24),br(14,1,0x201ae318,E('pre_paint')),'主循环：画之前先走一步动画'); put(0x201ae320,br(14,1,0x201ae320,0x2014cca4),br(14,1,0x201ae320,E('paint_gate')),'主循环：按画面节奏决定画不画')
put(0x201adffc,br(14,1,0x201adffc,0x200bf904),br(14,1,0x201adffc,E('fb_wait')),'等空的画面缓冲：记下等了多久')
put(0x201ae044,br(14,1,0x201ae044,0x200a05ac),br(14,1,0x201ae044,E('read_px')),'搬画面：记下花了多久')
for a in (0x20081044,0x20081338,0x2008150c): put(a,br(14,1,a,0x20097eb0),br(14,1,a,E('gpu_wait')),'等显卡画完：记下等了多久')
# 水波纹期间的整屏拼图：图片、文字、色块、图形四个画图入口各拦一下；不在水波纹里时原样放行
put(0x200826a8,br(14,1,0x200826a8,0x2007d298),br(14,1,0x200826a8,E('img_draw')),'画图片：水波纹时拦下来拼'); put(0x2008032c,br(14,1,0x2008032c,0x2007c71c),br(14,1,0x2008032c,E('alpha_stub')),'画文字：拦下来时不做整屏透明度')
put(0x200804a8,br(14,1,0x200804a8,0x20080050),br(14,1,0x200804a8,E('glyph_stub')),'画一个字：水波纹时拦下来拼'); put(0x2007f454,br(14,1,0x2007f454,0x2009d678),br(14,1,0x2007f454,E('fill_stub')),'画色块：水波纹时拦下来拼')
for a in (0x2007fcf8,0x2007fedc): put(a,br(14,1,a,0x200995d8),br(14,1,a,E('path_draw')),'画图形：拼不了，先把拼好的画出去')
put(0x20186810,br(14,1,0x20186810,0x20184e10),br(14,1,0x20186810,E('walk')),'画窗口：水波纹时先把画面交给显卡，再排元素'); put(0x2017d268,br(14,1,0x2017d268,0x20152074),br(14,1,0x2017d268,E('child')),'画下级元素：水波纹时一帧只排一半')
put(0x2014eae0,0xe92d4038,br(14,0,0x2014eae0,0x200a973c),'找图片管理器：全程序只有一个，不再每次按名字绕一圈去问窗口'); put(0x201780dc,0xe92d4038,br(14,0,0x201780dc,E('layout_stub')),'重新排版：没有排版规则的元素不查上级宽高')
# ---- 默认值和写死的坐标 ----
put(0x20284128,0xe5c1303c,0xe1a00000,'开机默认不显示歌词（会挡住中间的车速）')
put(0x20285aa4,movw(0,538),movw(0,872),'挡位 X'); put(0x20285ab0,movw(1,538),movw(1,872),'挡位 X')
put(0x20285ad8,0xe280203b,0xe2802000|222,'挡位 Y'); put(0x20285ae0,0xe3a0203b,0xe3a02000|222,'挡位 Y')
put(0x2028683c,0xe3540028,br(14,0,0x2028683c,E('speed_stub')),'车速字号换算 150 -> 183'); put(0x20286850,0xe3a000d9,movw(0,262),'车速宽'); put(0x2028685c,movw(1,0xfc66),movw(1,0x10000-480),'车速 X 下限'); put(0x20286860,movw(5,922),movw(5,480),'车速 X')
put(0x202868b8,0xe3a0309d,0xe3a03000|151,'车速高（必须不小于字号，否则仪表不画）'); put(0x202868c0,0xe37b00bb,0xe37b0000|SY,'车速 Y 下限'); put(0x202868d0,0xd3e020ba,0xd3e02000|SY-1,'车速 Y 下限'); put(0x202868d4,0xe28220bb,0xe2822000|SY,'车速 Y'); put(0x202868ec,0xe082cb23,br(14,0,0x202868ec,E('unit_stub')),'单位位置跟着字号走'); put(0x202868e0,movw(7,0x6d3c),movw(7,0x5654),'单位字号比例')
put(0x2028e680,movw(1,378),movw(1,8),'时间 Y：挪到右上角'); put(0x2028e6d8,0xe2866f6e,0xe2866b01,'时间 X：挪到右上角')
put(0x202873ac,0xe280207c,0xe280203e,'单行歌词 Y：挪到车速上方'); put(0x2028751c,0xe281107c,0xe281103e,'单行歌词 Y')
# ---- 第 12 版 ----
NOP=0xe1a00000
put(0x202862f0,br(0,0,0x202862f0,0x202863e8),br(14,0,0x202862f0,0x202863e8),'作者的代码开机就把路面图挪到 (24,86)（按他自己的画面排的）：停用，路面留在布局里的位置')
put(0x2028c478,0xe5cb00b2,NOP,'别的 App 发来的“图层顺序”：不采用（会把路面和车模从原来的分组里拆出来）'); put(0x2028c5c8,0xe5cb00cf,NOP,'别的 App 发来的文字颜色：不采用（白天会把车速改成白底白字）'); put(0x2028be04,0xe5cb0053,NOP,'别的 App 发来的“仪表盘表盘”：不采用（会把车速数字藏起来）')
put(0x202842c4,movw(0,10000),movw(0,2000),'连车机：每次最多等 2 秒（原来 10 秒，车里没有的备用地址会白等一分钟）；连上以后由 stat_entry 改回 10 秒'); put(0x202844c0,movw(0,3000),movw(0,1000),'连不上时歇 1 秒再试（原来 3 秒）')
# 原厂在电量变化时把“%”改回和数字一样的亮色：换成和旁边 km、油量的 % 一样的灰色（低电量变红不动）
sa=lambda s:CODE+text.index(s+b'\0')
for a,s,off in ((0x2018f738,b'#9FA1A3',0xa50),(0x2018f758,b'#6E7072',0xa30)):
    y='电量的 % 用灰色'; put(a,w(a),movw(2,lo16(sa(s))),y); assert w(a+4)==0xe59f1000|off and w(a+12)>>24==0xeb; r0=w(a+8)
    put(a+4,w(a+4),movw(2,sa(s)>>16)|0x400000,y); put(a+8,r0,0xe59f1000|off-4,y); put(a+12,br(14,1,a+12,0x20159328),r0,y); put(a+16,w(a+16),br(14,1,a+16,0x20159328),y); put(a+20,br(0,0,a+20,0x2018f778),br(14,0,a+20,0x2018f778),y)
def text_(a,old,new,why):
    i=a-BASE; assert app[i:i+len(old)+1]==old+b'\0',why; app[i:i+len(old)]=new; PATCH.update((a+k)&~3 for k in range(len(old)) if old[k]!=new[k]); LOG.append('%08x  %s -> %s  %s'%(a,old.decode(),new.decode(),why))
text_(0x2027f6cc,b'#DAE2E6',b'#FFFFFF','夜间文字颜色'); text_(0x20291751,b'ic_V2.71/F510C',b'ic_V2.71/F510M','版本标记（M = 小米主题）')
open(W+'/app_mi.bin','wb').write(app); open(W+'/patches.txt','w').write(' '.join('%08x'%a for a in sorted(PATCH)))
# ---- 装回 update.bin ----
rom=open(W+'/theme/rom_new.bin','rb').read()
assert APP_OFF+len(app)<=ANI_OFF; assert ROM_OFF+parts[ir][2]==len(up),'资源包不在最后'
out=up[:ROM_OFF]+rom; out[APP_OFF:APP_OFF+len(app)]=app
struct.pack_into('<I',out,0x18+12*ia+8,len(app)); struct.pack_into('<I',out,0x18+12*ir+8,len(rom)); struct.pack_into('<I',out,8,len(out))
sys.argv=['x',W]; TB=[]
for i in range(256):
    c=i<<24
    for _ in range(8): c=((c<<1)^0x04c11db7 if c&0x80000000 else c<<1)&0xffffffff
    TB.append(c)
def crc(b,c=0xffffffff):
    for x in b: c=((c<<8)&0xffffffff)^TB[(c>>24)^x]
    return c
if __name__=='__main__':
    z=bytearray(up); old,=struct.unpack('<I',z[12:16]); z[12:16]=bytes(4); assert crc(z)==old,'原包校验算法不对'
    assert struct.unpack('<I',up[8:12])[0]==len(up)
    out[12:16]=bytes(4); struct.pack_into('<I',out,12,crc(out)); open(W+'/update_mi.bin','wb').write(out)
    print('\n'.join(LOG)); print('附加代码 %d 字节；程序 %d -> %d 字节，结束于 %08x；update.bin %d -> %d 字节'%(len(text),END0,len(app),BASE+len(app),len(up),len(out)))
