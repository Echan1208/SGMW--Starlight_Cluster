# read/write helpers for the cluster resource package
import struct
def rom_entries(b):
    n=struct.unpack('<I',b[4:8])[0]; r=[]
    for i in range(n):
        e=b[16+72*i:88+72*i]; o,s=struct.unpack('<II',e[64:72]); r.append((e[:64].split(b'\0')[0].decode(),o,s))
    return r
def rom_files(b): return {n:b[o:o+s] for n,o,s in rom_entries(b)}
