package com.sgmwstarlight.starcluster;

/** 测试用：不真的去连车机，只记下要执行的命令 */
final class LocalAdb {
    enum Outcome { OK, START_REFUSED, NEEDS_AUTH, FAILED }
    static final class Result { final Outcome outcome; final String via; final int code; final String out; Result(Outcome o, String v, int c, String t) { outcome = o; via = v; code = c; out = t; } }
    static volatile int asked;
    static volatile boolean grants;
    static volatile String command = "";
    static Result run(String c, int s) { asked++; command = c; if (grants) android.app.NotificationManager.ok = true; return new Result(grants ? Outcome.OK : Outcome.FAILED, "test", 0, ""); }
    static void stopListening() {}
}
