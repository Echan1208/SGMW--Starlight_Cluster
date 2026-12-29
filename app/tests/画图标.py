# 画图标：同一份数据写成安卓矢量图和预览用的 SVG
import math,sys
C=(48,50.5)
def p(r,a): t=math.radians(a); return C[0]+r*math.cos(t), C[1]+r*math.sin(t)     # 角度：0 向右，顺时针
def arc(r,a,b): x,y=p(r,a); u,v=p(r,b); return f'M{x:.2f},{y:.2f}A{r},{r} 0,{1 if b-a>180 else 0} 1,{u:.2f} {v:.2f}'
S,E=140,400                       # 左下起，顺时针 260 度
at=S+(E-S)*.66                    # 指针位置
items=[]                          # (类型, 数据, 颜色或渐变, 线宽, 圆头)
tile='M24,3h48a21,21 0,0 1,21 21v48a21,21 0,0 1,-21 21h-48a21,21 0,0 1,-21 -21v-48a21,21 0,0 1,21 -21z'
items.append(('fill',tile,('linear',48,3,48,93,[(0,'#FF2B3440'),(.55,'#FF141A21'),(1,'#FF0A0D11')])))
items.append(('stroke','M24,3.9h48a20.1,20.1 0,0 1,20.1 20.1v48a20.1,20.1 0,0 1,-20.1 20.1h-48a20.1,20.1 0,0 1,-20.1 -20.1v-48a20.1,20.1 0,0 1,20.1 -20.1z',('linear',48,3,48,93,[(0,'#66FFFFFF'),(.4,'#14FFFFFF'),(1,'#0AFFFFFF')]),1.0,0))
items.append(('fill',f'M{C[0]-33},{C[1]}a33,33 0,1 1,66 0a33,33 0,1 1,-66 0z',('radial',C[0],C[1],33,[(0,'#40FF6900'),(.55,'#14FF6900'),(1,'#00FF6900')])))
items.append(('stroke',arc(34,S,E),'#FF333D48',6.4,1))
items.append(('stroke',arc(34,S,at),('linear',17,72,76,24,[(0,'#FF2F7BFF'),(.42,'#FF35D0E8'),(.72,'#FFFFB020'),(1,'#FFFF6900')]),6.4,1))
for k in range(11):
    a=S+(E-S)*k/10; big=k%5==0 or k%5==5
    x,y=p(25.6,a); u,v=p(20.4 if k%2==0 else 23,a)
    items.append(('stroke',f'M{x:.2f},{y:.2f}L{u:.2f},{v:.2f}','#FFE8EEF3' if a<=at else '#FF66727E',2.2 if k%2==0 else 1.5,1))
# 指针：细长三角，尾部短一截
t=math.radians(at); n=(-math.sin(t),math.cos(t)); tip=p(27.5,at); q=p(-7,at)
w=2.9
pts=[(C[0]+n[0]*w,C[1]+n[1]*w),tip,(C[0]-n[0]*w,C[1]-n[1]*w),q]
items.append(('fill','M'+'L'.join(f'{x:.2f},{y:.2f}' for x,y in pts)+'z','#FFFFFFFF'))
items.append(('fill',f'M{C[0]-6.6},{C[1]}a6.6,6.6 0,1 1,13.2 0a6.6,6.6 0,1 1,-13.2 0z','#FFFF6900'))
items.append(('fill',f'M{C[0]-2.7},{C[1]}a2.7,2.7 0,1 1,5.4 0a2.7,2.7 0,1 1,-5.4 0z','#FF11161B'))
# 底部的数字车速条
items.append(('stroke','M39,77.5H57','#FFFF6900',3.4,1))
def xml():
    o=['<!-- 应用图标：仪表表盘。由脚本画出，各段颜色和角度见下 -->','<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt" android:width="96dp" android:height="96dp" android:viewportWidth="96" android:viewportHeight="96">']
    for i in items:
        kind,d,c=i[:3]; a='fillColor' if kind=='fill' else 'strokeColor'; more='' if kind=='fill' else f' android:strokeWidth="{i[3]}"'+(' android:strokeLineCap="round"' if i[4] else '')
        if isinstance(c,str): o.append(f'    <path android:{a}="{c}"{more} android:pathData="{d}"/>'); continue
        g=f'android:type="linear" android:startX="{c[1]}" android:startY="{c[2]}" android:endX="{c[3]}" android:endY="{c[4]}"' if c[0]=='linear' else f'android:type="radial" android:centerX="{c[1]}" android:centerY="{c[2]}" android:gradientRadius="{c[3]}"'
        o.append(f'    <path{more} android:pathData="{d}">\n        <aapt:attr name="android:{a}"><gradient {g}>'+''.join(f'<item android:offset="{f}" android:color="{k}"/>' for f,k in c[-1])+'</gradient></aapt:attr>\n    </path>')
    return '\n'.join(o+['</vector>',''])
def svg(size):
    d=[];b=[]
    def col(c): return '#'+c[3:],int(c[1:3],16)/255
    for n,i in enumerate(items):
        kind,q,c=i[:3]
        if isinstance(c,str): h,al=col(c); pa=f'"{h}" {"fill" if kind=="fill" else "stroke"}-opacity="{al:.3f}"'
        else:
            st=''.join(f'<stop offset="{f}" stop-color="{col(k)[0]}" stop-opacity="{col(k)[1]:.3f}"/>' for f,k in c[-1])
            d.append(f'<linearGradient id="g{n}" gradientUnits="userSpaceOnUse" x1="{c[1]}" y1="{c[2]}" x2="{c[3]}" y2="{c[4]}">{st}</linearGradient>' if c[0]=='linear' else f'<radialGradient id="g{n}" gradientUnits="userSpaceOnUse" cx="{c[1]}" cy="{c[2]}" r="{c[3]}">{st}</radialGradient>'); pa=f'"url(#g{n})"'
        b.append(f'<path d="{q}" fill={pa}/>' if kind=='fill' else f'<path d="{q}" fill="none" stroke={pa} stroke-width="{i[3]}" stroke-linecap="{"round" if i[4] else "butt"}"/>')
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="0 0 96 96"><defs>{"".join(d)}</defs>{"".join(b)}</svg>'
open(sys.argv[1],'w',encoding='utf-8').write(xml())
open(sys.argv[2],'w',encoding='utf-8').write('<!DOCTYPE html><body style="margin:0;background:#4a5a6a;display:flex;gap:40px;align-items:center;padding:30px">'+svg(420)+svg(120)+svg(72)+'<div style="background:#fff;padding:30px">'+svg(120)+'</div></body>')
