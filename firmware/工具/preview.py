# 把模拟器导出的画面渲染成 PNG：preview.py 工作目录 画面.json 输出.png [覆盖.json]；画面.json 里放多帧时从上到下排成一张长图
import sys,os,json,html,subprocess,shutil,struct
HERE=os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0,HERE)
import lay
from pkg import rom_files
W=os.path.abspath(sys.argv[1]); D=json.load(open(sys.argv[2])); OUT=os.path.abspath(sys.argv[3]); OV=json.loads(open(sys.argv[4]).read()) if len(sys.argv)>4 else {}
lf,rf=(OV.pop('_layout','theme/driving_page.bin'),OV.pop('_rom','theme/rom_new.bin'))
T=lay.load(open(f'{W}/{lf}','rb').read()); L={}
def go(w):
    P=dict(w['p']); L[P.get('name')]=(w['t'],P); [go(c) for c in w['c']]
go(T); R=rom_files(open(f'{W}/{rf}','rb').read()); PX='assets/default/raw/images/xx/'
tmp=OUT+'.d'; shutil.rmtree(tmp,ignore_errors=True); os.makedirs(tmp); used=set(); miss=set()
for f in ('default','Montserrat_Medium','Montserrat_Regular','Montserrat_Semi_Bold'): open(f'{tmp}/{f}.ttf','wb').write(R[f'assets/default/raw/fonts/{f}.ttf'])
def im(n):
    k=PX+n+'.png'
    if k not in R: miss.add(n); return None
    if n not in used: open(f'{tmp}/{n}.png','wb').write(R[k]); used.add(n)
    return n+'.png',struct.unpack('>II',R[k][16:24])
def col(s):
    s=s.lstrip('#'); return '#'+s
o=[]
COVER=OV.pop('_cover',''); FR=D if isinstance(D[0],list) else [D]
def draw(i,ox,oy):
    q=D[i]; n=q['name']; q.update(OV.get(n,{})); t,P=L.get(n,(q['type'],{})); P={k.replace('style:normal:',''):v for k,v in P.items()}; P.update({k.replace('normal:',''):v for k,v in q['style'].items()})
    if not q['visible'] and i: return
    x,y,w,h=ox+q['x'],oy+q['y'],q['w'],q['h']; op=(q['opacity'] if q['opacity']>=0 else int(P.get('opacity',255)))/255
    if t=='image':
        r=im(q['image']) if q['image'] else None
        if r and q.get('sx'): zw,zh=r[1][0]*q['sx'],r[1][1]*q['sy']; o.append(f'<div style="left:{x+(w-zw)/2:.2f}px;top:{y+(h-zh)/2:.2f}px;width:{zw:.2f}px;height:{zh:.2f}px;opacity:{op};background:url({r[0]}) 0 0/100% 100% no-repeat"></div>')   # 放大的水波纹
        elif r: o.append(f'<div style="left:{x}px;top:{y}px;width:{min(w,r[1][0])}px;height:{min(h,r[1][1])}px;opacity:{op};background:url({r[0]}) no-repeat"></div>')
    elif t=='mutable_image':
        if COVER and n=='JpegCardL': o.append(f'<div style="left:{x}px;top:{y}px;width:{w}px;height:{h}px;background:{COVER}"></div>')
    elif t=='progress_bar':
        v=float(q.get('value',P.get('value',0)))/100; V=P.get('vertical')=='true'; rev=P.get('reverse')=='true'
        if P.get('bg_image') and im(P['bg_image']): o.append(f'<div style="left:{x}px;top:{y}px;width:{w}px;height:{h}px;background:url({P["bg_image"]}.png) no-repeat"></div>')
        r=im(P.get('fg_image',''))
        if r and v>0 and op>0:
            if V: fh=h*v; fy=y if rev else y+h-fh; pos='0 0' if P.get('fg_image_draw_type')=='default' else '0 100%'; o.append(f'<div style="left:{x}px;top:{fy}px;width:{w}px;height:{fh}px;background:url({r[0]}) {pos} no-repeat"></div>')
            else: o.append(f'<div style="left:{x}px;top:{y}px;width:{w*v}px;height:{h}px;background:url({r[0]}) no-repeat"></div>')
    elif t=='label' and q['text'] and h>=int(P.get('font_size',18)):   # 和仪表一样：框比字号矮就不画
        s=int(P.get('font_size',18)); em=s/1.219; al=P.get('text_align_h','center'); by=y+(h-s)/2+.968*em; X={'left':x+0,'center':x+w/2,'right':x+w}[al]
        o.append(f'<svg style="left:0;top:0;opacity:{op}" width=1280 height=480><text x="{X}" y="{by:.2f}" font-family="F{P.get("font_name","default")}" font-size="{em:.3f}" fill="{col(P.get("text_color","#444444"))}" text-anchor="{dict(left="start",center="middle",right="end")[al]}" data-n="{n}" data-w="{w}">{html.escape(q["text"])}</text></svg>')
    elif t in('view','window') and P.get('bg_color') and len(P['bg_color'])<9:
        o.append(f'<div style="left:{x}px;top:{y}px;width:{w or 1280}px;height:{h or 480}px;background:{col(P["bg_color"])};opacity:{op};border-radius:{P.get("round_radius",0)}px"></div>')
    for k in q['kids']: draw(k,x,y)
for k,D in enumerate(FR): o.append(f'<div style="left:0;top:{480*k}px;width:1280px;height:480px;overflow:hidden">'); draw(0,0,0); o.append('</div>')
css=''.join(f'@font-face{{font-family:F{f};src:url({f}.ttf)}}' for f in ('default','Montserrat_Medium','Montserrat_Regular','Montserrat_Semi_Bold'))
js='<script>document.fonts.ready.then(()=>{let r=[];document.querySelectorAll("text").forEach(t=>{let b=t.getBBox().width;if(b>+t.dataset.w+1)r.push(t.dataset.n+" "+t.textContent+" "+b.toFixed(0)+">"+t.dataset.w)});document.title=r.join("|")})</script>'
open(tmp+'/p.html','w').write(f'<!doctype html><meta charset=utf8><style>{css}body{{margin:0;background:#000}}div,svg{{position:absolute}}</style>{"".join(o)}{js}')
C=['/Applications/Google Chrome.app/Contents/MacOS/Google Chrome','--headless=new','--disable-gpu','--no-first-run','--user-data-dir='+tmp+'/c','--allow-file-access-from-files',f'--window-size=1280,{480*len(FR)}','--force-device-scale-factor=1','--hide-scrollbars','--virtual-time-budget=2500']
subprocess.run(C+['--screenshot='+OUT,'file://'+tmp+'/p.html'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,timeout=60)
if len(FR)>1: shutil.rmtree(tmp); sys.exit()
dom=subprocess.run(C+['--dump-dom','file://'+tmp+'/p.html'],capture_output=True,text=True,timeout=60).stdout; over=dom.split('<title>')[1].split('</title>')[0] if '<title>' in dom else ''
shutil.rmtree(tmp); print(OUT.split('/')[-1],'缺图:',sorted(miss) or '无','| 文字超出框:',html.unescape(over) or '无')
