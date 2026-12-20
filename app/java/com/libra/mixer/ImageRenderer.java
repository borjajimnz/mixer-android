package com.libra.mixer;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Dibuja una foto con su colocación y estilo (forma, borde, sombra y relieve
 * 3D). Lo usan tanto la vista previa como la exportación, para que el MP4
 * quede exactamente igual que lo que se ve en pantalla.
 */
final class ImageRenderer {

    private ImageRenderer() {}

    static void draw(Canvas c, Bitmap b, RectF r, Track t, float fadeAlpha) {
        if (b == null || b.isRecycled() || r == null) return;
        if (r.width() <= 0f || r.height() <= 0f) return;
        float alpha = imgAlpha(t, fadeAlpha);
        if (alpha <= 0.004f) return;

        float minSide = Math.min(r.width(), r.height());
        Path mask = new Path();
        if (t.imgShape == Track.SHAPE_CIRCLE) {
            mask.addOval(r, Path.Direction.CW);
        } else if (t.imgShape == Track.SHAPE_ROUND) {
            float rad = minSide * 0.14f;
            mask.addRoundRect(r, rad, rad, Path.Direction.CW);
        } else {
            mask.addRect(r, Path.Direction.CW);
        }

        int a255 = Math.round(255f * alpha);

        // ---- sombra ----
        if (t.imgShadow != Track.SHADOW_NONE) {
            Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
            sp.setColor(Color.BLACK);
            int save = c.save();
            if (t.imgShadow == Track.SHADOW_SOFT) {
                float blur = Math.max(2f, minSide * 0.05f);
                sp.setMaskFilter(new BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL));
                sp.setAlpha(Math.round(a255 * 0.55f));
                c.translate(minSide * 0.015f, minSide * 0.035f);
            } else {
                sp.setAlpha(Math.round(a255 * 0.72f));
                c.translate(minSide * 0.022f, minSide * 0.038f);
            }
            c.drawPath(mask, sp);
            c.restoreToCount(save);
        }

        // ---- relieve 3D (silueta extruida) ----
        if (t.img3d) {
            int steps = 7;
            float step = minSide * 0.012f;
            Paint ep = new Paint(Paint.ANTI_ALIAS_FLAG);
            for (int i = steps; i >= 1; i--) {
                ep.setColor(Color.rgb(14 + i, 18 + i, 26 + i * 2));
                ep.setAlpha(Math.round(a255 * (0.42f + 0.07f * (steps - i))));
                int save = c.save();
                c.translate(step * i, step * i);
                c.drawPath(mask, ep);
                c.restoreToCount(save);
            }
        }

        // ---- la foto, recortada a la forma ----
        int save = c.save();
        c.clipPath(mask);
        Paint ip = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        ip.setAlpha(a255);
        c.drawBitmap(b, null, r, ip);
        c.restoreToCount(save);

        // ---- borde ----
        if (t.imgBorder > 0) {
            Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
            bp.setStyle(Paint.Style.STROKE);
            bp.setStrokeWidth(Math.max(1f, minSide * t.imgBorder / 1000f));
            bp.setColor(t.imgBorderColor);
            bp.setAlpha(a255);
            c.drawPath(mask, bp);
        }
    }

    static float imgAlpha(Track t, float fadeAlpha) {
        float a = (t.imgAlpha <= 0f ? 0f : (t.imgAlpha > 1f ? 1f : t.imgAlpha));
        a *= fadeAlpha <= 0f ? 0f : (fadeAlpha > 1f ? 1f : fadeAlpha);
        return a;
    }
}
