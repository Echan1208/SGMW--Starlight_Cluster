package android.os;

import java.nio.*;

/** 只给电脑上的测试用：和安卓一样的排列（4 字节对齐、文字是 UTF-16 加结尾 0） */
public final class Parcel {
    private final ByteBuffer b = ByteBuffer.allocate(65536).order(ByteOrder.LITTLE_ENDIAN);
    private int size;
    private void grew() { size = Math.max(size, b.position()); }
    public void writeInt(int v) { b.putInt(v); grew(); }
    public void writeLong(long v) { b.putLong(v); grew(); }
    public void writeDouble(double v) { b.putDouble(v); grew(); }
    public void writeByte(byte v) { writeInt(v); }
    public void writeString(String s) { if (s == null) { writeInt(-1); return; } writeInt(s.length()); for (char c : s.toCharArray()) b.putChar(c); b.putChar((char) 0); while (b.position() % 4 != 0) b.put((byte) 0); grew(); }
    public int readInt() { return size - b.position() < 4 ? 0 : b.getInt(); }
    public long readLong() { return size - b.position() < 8 ? 0 : b.getLong(); }
    public double readDouble() { return size - b.position() < 8 ? 0 : b.getDouble(); }
    public byte readByte() { return (byte) readInt(); }
    public String readString() { int n = readInt(); if (n < 0 || n * 2 > size - b.position()) return null; char[] c = new char[n]; for (int i = 0; i < n; i++) c[i] = b.getChar(); b.getChar(); while (b.position() % 4 != 0) b.get(); return new String(c); }
    public int dataPosition() { return b.position(); }
    public void setDataPosition(int p) { b.position(p); }
    public int dataSize() { return size; }
}
