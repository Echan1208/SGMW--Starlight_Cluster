# AWTK style file: header, then per style offset(4) state[32] name[32] type[32]; data = count + (vtype u8, name size u8, value size u16, name, value)
import struct,sys
def load(d):
    m,v,n=struct.unpack('<III',d[:12]); r=[]
    for i in range(n):
        o=struct.unpack('<I',d[12+100*i:16+100*i])[0]; raw=d[16+100*i:112+100*i]; st,nm,ty=[raw[32*k:32*k+32].split(b'\0')[0].decode() for k in range(3)]
        c=struct.unpack('<I',d[o:o+4])[0]; p=o+4; it=[]
        for _ in range(c):
            t,ns,vs=struct.unpack('<BBH',d[p:p+4]); it.append([t,d[p+4:p+4+ns].rstrip(b'\0').decode(),d[p+4+ns:p+4+ns+vs]]); p+=4+ns+vs
        r.append(dict(type=ty,name=nm,state=st,items=it,_o=o,_e=p))
    return r
def save(r,ver=0):
    n=len(r); h=struct.pack('<III',0xfafbfcfd,ver,n); body=b''; base=12+100*n; dirs=b''
    for s in r:
        dirs+=struct.pack('<I',base+len(body))+s['state'].encode().ljust(32,b'\0')+s['name'].encode().ljust(32,b'\0')+s['type'].encode().ljust(32,b'\0')
        body+=struct.pack('<I',len(s['items']))+b''.join(struct.pack('<BBH',t,len(k)+1,len(v))+k.encode()+b'\0'+v for t,k,v in s['items'])
    return h+dirs+body
def show(t,k,v):
    if t==7 and len(v)==4: return k+'='+('#'+v.hex() if 'color' in k else str(struct.unpack('<I',v)[0]))
    return f"{k}={v.rstrip(bytes(1)).decode('utf8','replace')}(t{t})"
if __name__=='__main__':
    sys.path.insert(0,'tools'); import lay
    d=open(sys.argv[1],'rb').read(); r=load(d); print('round trip identical:',save(r)==d, 'vtypes',sorted({(t,len(v) if t==7 else 's') for s in r for t,k,v in s['items']}))
    T=lay.load(open('fw/driving_mod.bin','rb').read()); use={}
    def go(w):
        P=dict(w['p']); s=P.get('style'); 
        if w['t'] in('label','progress_bar','view') : use.setdefault((w['t'],s or 'default'),[]).append(P.get('name','?'))
        for c in w['c']: go(c)
    go(T)
    for (t,s),names in use.items():
        q=[x for x in r if x['type']==t and x['name']==s and x['state'] in('normal','normal_of_checked')]
        print(t,s,'|',names[:7],len(names),'|',' '.join(show(*i) for x in q[:1] for i in x['items']))
