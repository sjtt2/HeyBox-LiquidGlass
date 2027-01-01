package com.hbmod.liquidglass;

import android.content.Context;
import android.view.View;

final class GlassDroplet extends com.example.liquidglass.LiquidGlassView {

    GlassDroplet(Context context) {
        super(context, null, 0);
    }

    @Override
    public void getLocationOnScreen(int[] outLocation) {
        if (outLocation != null && outLocation.length >= 2
                && (getScaleX() != 1f || getScaleY() != 1f)
                && getParent() instanceof View) {
            View parent = (View) getParent();
            parent.getLocationOnScreen(outLocation);
            outLocation[0] += Math.round(getLeft() + getTranslationX()
                    - parent.getScrollX());
            outLocation[1] += Math.round(getTop() + getTranslationY()
                    - parent.getScrollY());
            return;
        }
        super.getLocationOnScreen(outLocation);
    }
}
