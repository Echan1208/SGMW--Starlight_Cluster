import java.io.*; import java.net.*; import java.nio.*;
/** 在车机上运行，向仪表要一份它自己的日志（原厂诊断格式），只读。仪表打包 12 MB 日志很慢，要几十分钟。
 *  编译：javac --release 8 LogPull.java，再用 d8 打成 lp.jar，推到 /data/local/tmp。
 *  运行：CLASSPATH=/data/local/tmp/lp.jar app_process /system/bin LogPull 输出.zip   只在停车时用 */
public class LogPull {
  static byte[] frame(int t,int s,byte[] d){ ByteBuffer b=ByteBuffer.allocate(25+d.length).order(ByteOrder.LITTLE_ENDIAN); b.putInt(0xff5affa5).putInt(t).putInt(s).putInt(0).putInt(d.length); int k=0; for(int i=4;i<20;i++) k+=b.get(i)&255; b.put((byte)-k).put(d).putInt(0xffa5ff5a); return b.array(); }
  static Object[] read(DataInputStream in) throws IOException { int m=0; while(m!=0xa5ff5aff) m=(m<<8)|in.readUnsignedByte(); byte[] h=new byte[17]; in.readFully(h); ByteBuffer b=ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN); int t=b.getInt(),s=b.getInt(); b.getInt(); int n=b.getInt(); if(n<0||n>200000) throw new IOException("长度异常 "+n); byte[] d=new byte[n]; in.readFully(d); in.readInt(); return new Object[]{t,s,d}; }
  static Socket accept(ServerSocket s) throws IOException { while(true){ Socket c=s.accept(); if(c.getInetAddress().getHostAddress().endsWith("192.168.2.100")) return c; c.close(); } }
  public static void main(String[] a) throws Exception {
    long t0=System.currentTimeMillis();
    try(ServerSocket s1=new ServerSocket(10001,2); ServerSocket s2=new ServerSocket(10002,2)){
      s1.setSoTimeout(3600000); s2.setSoTimeout(20000);
      Socket c1=accept(s1); System.out.println("10001 连上 "+(System.currentTimeMillis()-t0)+"ms"); Socket c2=accept(s2); System.out.println("10002 连上");
      c1.setSoTimeout(3600000); c2.setSoTimeout(1000*(a.length>1?Integer.parseInt(a[1]):60));
      DataInputStream i1=new DataInputStream(new BufferedInputStream(c1.getInputStream())), i2=new DataInputStream(new BufferedInputStream(c2.getInputStream(),65536));
      Object[] r=null; byte[] d; Object[] first=null; int size=Integer.MAX_VALUE;
      // 上次请求可能已经在仪表里打好包：先直接要，没有再重新打包
      c1.getOutputStream().write(frame(11,6,new byte[]{1,0})); try { first=read(i2); System.out.println("上次的包已经好了"); } catch (SocketTimeoutException e) { System.out.println("没有现成的包"); }
      if(first==null){ c1.getOutputStream().write(frame(10,16,new byte[]{1})); System.out.println("已请求打包 "+(System.currentTimeMillis()-t0)+"ms");
      r=read(i1); d=(byte[])r[2]; size=ByteBuffer.wrap(d,1,4).order(ByteOrder.LITTLE_ENDIAN).getInt();
      System.out.println("回应 "+r[0]+"/"+r[1]+" 状态 "+d[0]+" 大小 "+size+" 校验 "+new String(d,5,32,"US-ASCII")+" 用时 "+(System.currentTimeMillis()-t0)+"ms");
      if(d[0]!=1) return;
      c1.getOutputStream().write(frame(11,6,new byte[]{1,0})); }
      java.security.MessageDigest md=java.security.MessageDigest.getInstance("MD5"); int got=0;
      try(FileOutputStream o=new FileOutputStream(a[0])){ while(true){ r=first!=null?first:read(i2); first=null; d=(byte[])r[2]; ByteBuffer b=ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN); int n=b.getInt(), idx=b.getShort()&0xffff; o.write(d,6,n); md.update(d,6,n); got+=n; System.out.println("块 "+idx+" "+n+" 共 "+got); if(idx==0||got>=size) break; c2.getOutputStream().write(frame(15,2,new byte[]{0})); } }
      c2.getOutputStream().write(frame(15,3,new byte[130])); StringBuilder h=new StringBuilder(); for(byte q:md.digest()) h.append(String.format("%02x",q)); System.out.println("完成，校验 "+h+" 用时 "+(System.currentTimeMillis()-t0)+"ms"); Thread.sleep(300); c1.close(); c2.close();
    }
  }
}
