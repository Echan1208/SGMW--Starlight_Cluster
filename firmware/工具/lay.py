# layout file -> flat text for the simulator
import struct,sys
def load(d):
    p=4
    def cs():
        nonlocal p
        e=d.index(b'\0',p); s=d[p:e].decode('utf8'); p=e+1; return s
    def wd():
        nonlocal p
        t=d[p:p+32].split(b'\0')[0].decode(); x,y,w,h=struct.unpack('<4i',d[p+32:p+48]); p+=48; pr=[]
        while True:
            k=cs()
            if not k: break
            pr.append((k,cs()))
        ch=[]
        while p<len(d) and d[p]!=0: ch.append(wd())
        p+=1
        return dict(t=t,x=x,y=y,w=w,h=h,p=pr,c=ch)
    r=wd(); assert p==len(d); return r
def flat(r):
    o=[]
    def go(w,d):
        P=dict(w['p']); o.append('\t'.join(map(str,(d,w['t'],P.get('name',''),w['x'],w['y'],w['w'],w['h'],0 if P.get('visible')=='false' else 1,P.get('image',''),P.get('text',P.get('tr_text','')).replace('\n','\\n')))))
        for c in w['c']: go(c,d+1)
    go(r,0); return '\n'.join(o)+'\n'
if __name__=='__main__': open(sys.argv[2],'w').write(flat(load(open(sys.argv[1],'rb').read())))
