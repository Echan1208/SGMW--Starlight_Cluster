import sys,struct,datetime
b=open(sys.argv[1],'rb').read(); p=24; st=[]; last=None
while p+16<=len(b):
    ts,us,cl,_=struct.unpack('<4I',b[p:p+16]); f=b[p+16:p+16+cl]; p+=16+cl; i=-1
    while True:
        i=f.find(b'\xa5\xff\x5a\xff',i+1)
        if i<0 or i+21>len(f): break
        ln,ty,sq,pl=struct.unpack('<4I',f[i+4:i+20]); d=f[i+21:i+21+pl]; t=datetime.datetime.fromtimestamp(ts).strftime('%H:%M:%S')+'.%03d'%(us//1000)
        if ty==0x81 and len(d)>=144: st.append((ts+us/1e6,struct.unpack('<I',d[4:8])[0]))
        elif ty==0x4d and len(d)>=48 and d[4:8]!=b'':
            m,gate,head,tail,done,bad,drop,pad=struct.unpack('<8I',d[:32]); e=d[32:]
            if e[0]>99 or e[1]>4 or e[2]>1: continue   # 车机发给仪表的命令也是 0x4d，不是回报
            r='收到%d 处理%d 生效%d 失败%d 丢弃%d 日夜%d | 功能%d 第%d页 水波纹%d 模式%s 刷新间隔%.1fms 车速%d 功率%.1f 挡位%s 按键原值%d 在线%d 最长间隔%dms'%(head,tail,done,bad,drop,pad>>8,e[0],e[1]+1,e[2],chr(e[3]) if e[3] else '-',(e[4]|e[5]<<8)/16,e[6]|e[7]<<8,struct.unpack('<h',e[8:10])[0]/10,chr(e[10]) if e[10] else '-',e[11],e[12],e[13]|e[14]<<8)
            if len(d)>=56 and e[0]>=7: r+=' | 画一帧 平时%.1fms 水波纹%.1fms 最久%dms，%d帧，画面间隔%dms'%((e[16]|e[17]<<8)/16,(e[18]|e[19]<<8)/16,e[20],e[21],e[22])
            if len(d)>=64 and e[0]>=8:   # 第 8 版：等显卡、搬画面各多久；剩下的是处理器排版和下绘制命令
                q=struct.unpack('<4H',e[24:32]); T=[(e[16]|e[17]<<8)/16,(e[18]|e[19]<<8)/16]
                for k,n in enumerate(('平时','水波纹')):
                    if T[k]: r+=' | %s分段：等显卡%.1f 搬画面%.1f 其余%.1f'%(n,q[2*k]/16,q[2*k+1]/16,T[k]-(q[2*k]+q[2*k+1])/16)
            if len(d)>=72 and e[0]>=9:   # 第 9 版：水波纹的“其余”再拆成排版加光环、拼图两段
                q=struct.unpack('<2H',e[32:36]); r+=' | 水波纹拼图：之前%.1f 拼图%.1f，整张重拼%d次，照原样画%d次（原因%d），拦下%d样'%(q[0]/16,q[1]/16,e[36],e[37],e[38],e[39])
            if len(d)>=76 and e[0]>=10:  # 第 10 版：先把光环和上一帧拼好的图交给显卡，再趁显卡在画去排文字图标，每帧只排一半
                r+=' | 先画后排：排文字图标%.1f，这样画了%d帧（一字节，满 255 从头数），最近一帧照抄%d块'%((e[40]|e[41]<<8)/16,e[42],e[43])
            if e[0]>=11: r+=' | '+('混动' if e[15] else '纯电')+('·开机后还没翻过页' if len(e)>23 and e[23]&1 else '')+('·辅助驾驶版' if len(e)>23 and e[23]&2 else '')   # 第 11 版：车告诉仪表的车型；2026-12-29 下午起多报两位
            print(t,r)
if len(st)>1: print('状态间隔',[round(y[0]-x[0],2) for x,y in zip(st,st[1:])],'每秒刷新 %.1f'%((st[-1][1]-st[0][1])/(st[-1][0]-st[0][0])))
