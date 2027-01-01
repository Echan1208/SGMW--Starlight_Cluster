import struct
seq=[0]
def frame(t,p):
    seq[0]+=1; h=struct.pack('<IIII',32,t,seq[0],len(p)); return b'\xa5\xff\x5a\xff'+h+bytes([-sum(h)&255])+p+b'\x5a\xff\xa5\xff'
def cmd(op,name,*a):
    s=b''.join(x if isinstance(x,bytes) else x.encode()+b'\0' for x in a); return frame(0x4d,bytes([1,op])+name.encode()+b'\0'+s)
rect=lambda n,x,y,w,h:cmd(1,n,struct.pack('<4h',x,y,w,h))
style=lambda n,k,v:cmd(2,n,k,v)
image=lambda n,v:cmd(3,n,v)
text=lambda n,v:cmd(4,n,v)
show=lambda n,v:cmd(5,n,bytes([v]))
raw=lambda *b:frame(0x4d,bytes([1,*b]))
page=lambda n:raw(9,n)
demo=lambda ms,v,kw10,m:frame(0x4d,struct.pack('<BBHHhB',1,10,ms,v,kw10,ord(m)))
def music(t1,t2,ar): return [text('MusicT1',t1),text('MusicT2',t2),text('MusicArtist',ar),show('MusicOn',1),show('MusicOff',0)]
def nav(lim,road,arrow,dist,unit,nxt,rem,eta): return [text('MapLimit',lim),text('MapRoad',road),image('MapArrow',arrow),text('MapDist',dist),text('MapDistU',unit),text('MapNext',nxt),text('MapRemain',rem),text('MapEta',eta),show('MapOn',1),show('MapOff',0)]
def send(l): return ''.join('send '+x.hex()+'\n'+('hooktick 3\n' if i%8==7 else '') for i,x in enumerate(l))+'hooktick 4\n'
