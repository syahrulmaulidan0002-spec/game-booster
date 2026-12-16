package com.gameboost.app;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Tombol desain baru: utama (gradasi biru), lembut (biru muda), bahaya (merah muda), atau teks saja. */
public class DzBtn extends LinearLayout {

    public static final int PRIMARY = 0, SOFT = 1, DANGER = 2, GHOST = 3, GLASS = 4;

    private final TextView label;
    private final ImageView icon;
    private final int style;
    private final int ink;

    public DzBtn(Context c, int style, CharSequence text, int iconRes) {
        this(c, style, text, iconRes, false);
    }

    /** big = tombol utama besar di Beranda (54 dp, sudut 16). */
    public DzBtn(Context c, int style, CharSequence text, int iconRes, boolean big) {
        super(c);
        this.style = style;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER);
        setClickable(true);
        int h = style == GHOST ? 44 : (style == SOFT ? 46 : (big ? 54 : 50));
        setMinimumHeight(Ui.dp(c, h));
        int ink;
        switch (style) {
            case SOFT:
                setBackground(Dz.solid(c, Dz.chip(), 14));
                ink = Dz.chipInk();
                break;
            case DANGER:
                setBackground(Dz.solid(c, 0x17E5484D, 14));
                ink = Dz.BAD;
                break;
            case GHOST:
                setBackground(null);
                ink = Dz.mut();
                break;
            case GLASS:
                setBackground(Dz.solid(c, 0x24FFFFFF, 14));
                ink = 0xFFFFFFFF;
                break;
            default: {
                GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{0xFF2F8BF7, 0xFF1A6BDB});
                g.setCornerRadius(Ui.dp(c, big ? 16 : 14));
                setBackground(g);
                ink = 0xFFFFFFFF;
            }
        }
        this.ink = ink;
        icon = new ImageView(c);
        if (iconRes != 0) {
            icon.setImageResource(iconRes);
            icon.setColorFilter(ink);
            addView(icon, Ui.lp(Ui.dp(c, 20), Ui.dp(c, 20)));
        }
        label = Dz.t(c, text, big ? 16f : (style == GHOST ? 14.5f : 15f), ink, 700);
        label.setGravity(Gravity.CENTER);
        label.setPadding(iconRes != 0 ? Ui.dp(c, 9) : 0, 0, 0, 0);
        addView(label);
        setPadding(Ui.dp(c, 16), 0, Ui.dp(c, 16), 0);
        Motion.press(this);
    }

    public void setLabel(CharSequence s) {
        label.setText(s);
    }

    public void setIcon(int res) {
        if (res == 0) {
            icon.setImageDrawable(null);
            return;
        }
        icon.setImageResource(res);
        icon.setColorFilter(ink);
        if (icon.getParent() == null) {
            addView(icon, 0, Ui.lp(Ui.dp(getContext(), 20), Ui.dp(getContext(), 20)));
            label.setPadding(Ui.dp(getContext(), 9), 0, 0, 0);
        }
    }

    /** Tombol tampak redup dan tidak bisa diketuk (misalnya hitung mundur di kartu peringatan). */
    public void setActive(boolean on) {
        setEnabled(on);
        setClickable(on);
        setAlpha(on ? 1f : 0.55f);
    }

    public int styleOf() {
        return style;
    }

    @Override
    public void setOnClickListener(final OnClickListener l) {
        if (l == null) {
            super.setOnClickListener(null);
            return;
        }
        super.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                Sfx.play(v.getContext(), Sfx.CLICK);
                l.onClick(v);
            }
        });
    }
}
