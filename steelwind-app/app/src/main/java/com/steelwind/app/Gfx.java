package com.steelwind.app;

/** The few drawing operations Steelwind needs (screen pixels, y down). The phone draws them with its Canvas. */
public interface Gfx {
    int width();
    int height();

    /** Sets the colour (ARGB) for what's drawn next. */
    void color(int argb);

    void fillRect(float l, float t, float r, float b);

    void fillCircle(float x, float y, float r);

    void strokeCircle(float x, float y, float r, float width);

    /** A thick line with round ends. */
    void line(float x0, float y0, float x1, float y1, float width);

    /** A filled shape through [n] points (x, y pairs). */
    void poly(float[] xy, int n);

    /** A line through [n] points with round joins. */
    void polyline(float[] xy, int n, float width);

    void roundRect(float l, float t, float r, float b, float radius);

    /** A rectangle shading from [top] to [bottom]. */
    void vGradient(float l, float t, float r, float b, int top, int bottom);

    /** A soft round glow: [argb] at the middle fading out by [r]. */
    void glow(float x, float y, float r, int argb);

    /** Text; [align] -1 left, 0 centre, 1 right. */
    void text(String s, float x, float y, float size, int align, boolean serif, float spacing);

    float textWidth(String s, float size, boolean serif, float spacing);

    /** Keeps a filled shape through [n] points, to draw again and again cheaply; returns its number. */
    int keepShape(float[] xy, int n);

    /** Draws a kept shape (in the current colour), moved by ([dx], [dy]). */
    void drawShape(int id, float dx, float dy);

    /** Forgets every kept shape. */
    void forgetShapes();
}
