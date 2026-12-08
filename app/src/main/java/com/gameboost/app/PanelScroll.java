package com.gameboost.app;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.ScrollView;

/** Isi kartu yang bisa digulir ke bawah di layar pendek (lanskap). Geseran mendatar tetap dipakai untuk menyimpan panel. */
public class PanelScroll extends ScrollView {

    View.OnTouchListener side;
    private float dx, dy;
    private boolean horiz;
    private final int slop;

    public PanelScroll(Context c) {
        this(c, null);
    }

    public PanelScroll(Context c, AttributeSet a) {
        super(c, a);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (side == null) return super.dispatchTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dx = e.getRawX();
                dy = e.getRawY();
                horiz = false;
                side.onTouch(this, e);
                break;
            case MotionEvent.ACTION_MOVE: {
                float mx = Math.abs(e.getRawX() - dx), my = Math.abs(e.getRawY() - dy);
                if (!horiz && mx > slop && mx > my * 1.5f) {
                    horiz = true;
                    MotionEvent c = MotionEvent.obtain(e);
                    c.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(c);
                    c.recycle();
                }
                if (horiz) {
                    side.onTouch(this, e);
                    return true;
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                side.onTouch(this, e);
                if (horiz) {
                    horiz = false;
                    return true;
                }
                break;
            default:
                break;
        }
        return super.dispatchTouchEvent(e);
    }
}
