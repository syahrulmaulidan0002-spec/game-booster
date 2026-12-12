package com.gameboost.app;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Pilihan bersegmen (7 hari / 30 hari, Terang / Gelap, dll.) bergaya desain baru. */
public class DzSeg extends LinearLayout {

    public interface OnPick {
        void pick(int index);
    }

    private final TextView[] tabs;
    private final OnPick cb;
    private int sel;

    public DzSeg(Context c, String[] names, int selected, float heightDp, OnPick cb) {
        super(c);
        this.cb = cb;
        this.sel = selected;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setBackground(Dz.solid(c, Dz.track(), 12));
        int pad = Ui.dp(c, 3);
        setPadding(pad, pad, pad, pad);
        tabs = new TextView[names.length];
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView t = Dz.t(c, names[i], 12.5f, Dz.mut(), 700);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (idx == sel) return;
                    select(idx);
                    if (DzSeg.this.cb != null) DzSeg.this.cb.pick(idx);
                }
            });
            LayoutParams lp = new LayoutParams(0, Ui.dp(c, heightDp), 1f);
            if (i > 0) lp.setMarginStart(Ui.dp(c, 2));
            addView(t, lp);
            tabs[i] = t;
        }
        paint();
    }

    public int selected() {
        return sel;
    }

    /** Ganti pilihan tanpa memanggil pendengar. */
    public void select(int i) {
        sel = i;
        paint();
    }

    private void paint() {
        Context c = getContext();
        for (int i = 0; i < tabs.length; i++) {
            boolean on = i == sel;
            tabs[i].setTextColor(on ? Dz.PRI : Dz.mut());
            tabs[i].setBackground(on ? Dz.solid(c, Dz.cardSolid(), 9) : null);
            tabs[i].setElevation(on ? Ui.dp(c, 1) : 0f);
        }
    }
}
