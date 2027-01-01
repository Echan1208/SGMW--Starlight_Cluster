package com.sgmwstarlight.starcluster;

import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** 测试用：从 assets 目录读入新旧两套布局，和 App 里 Hub 的读法一样 */
final class Shelf {
    static Layout load(String assets) {
        return Layout.load(n -> { try { return new String(Files.readAllBytes(Paths.get(assets, n)), StandardCharsets.UTF_8); } catch (java.io.IOException e) { throw new UncheckedIOException(e); } });
    }
}
