package com.homebot.core;

/**
 * Один кадр экрана: массив пикселей ARGB (как у Bitmap.getPixels / BufferedImage.getRGB).
 * Все "опорные" координаты в коде заданы для экрана 2400x1080 и масштабируются под реальный размер.
 */
public final class Frame {
    public static final double REF_W = 2400.0;
    public static final double REF_H = 1080.0;

    public final int[] px;
    public final int w;
    public final int h;

    public Frame(int[] px, int w, int h) {
        if (px.length < w * h) throw new IllegalArgumentException("pixel array too small");
        this.px = px;
        this.w = w;
        this.h = h;
    }

    /** Опорная X (для 2400x1080) -> реальный пиксель. */
    public int x(double refX) {
        return (int) Math.round(refX * w / REF_W);
    }

    /** Опорная Y (для 2400x1080) -> реальный пиксель. */
    public int y(double refY) {
        return (int) Math.round(refY * h / REF_H);
    }
}
