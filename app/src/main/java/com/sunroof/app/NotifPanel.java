package com.sunroof.app;

import android.content.Context;
import android.graphics.Color;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Date;
import java.util.List;

/**
 * Centro de notificaciones de la pantalla de bloqueo: tarjetas que se quitan deslizando,
 * "Borrar todo" al final y "No tienes notificaciones" cuando ya no queda ninguna.
 */
public class NotifPanel extends FrameLayout {
    public interface Host { void onCloseRequested(); void onUnlockRequested(); }

    private final Context c;
    private final Host host;
    private final ScrollView scroll;
    private final LinearLayout list;
    private float dy0, ey0;
    private boolean pulling;

    public NotifPanel(Context ctx, Host h) {
        super(ctx);
        c = ctx;
        host = h;
        scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        list = Ui.col(ctx);
        int p = Ui.dp(ctx, 12);
        list.setPadding(p, 0, p, Ui.dp(ctx, 120));
        scroll.addView(list);
        addView(scroll, new LayoutParams(-1, -1));
    }

    /** Deslizar hacia abajo arriba del todo cierra; hacia arriba al final pide desbloquear. */
    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: dy0 = e.getY(); pulling = false; break;
            case MotionEvent.ACTION_MOVE: {
                float d = e.getY() - dy0;
                int slop = ViewConfiguration.get(c).getScaledTouchSlop() * 3;
                if (d > slop && !scroll.canScrollVertically(-1)) { pulling = true; return true; }
                if (d < -slop && !scroll.canScrollVertically(1)) { pulling = true; return true; }
            }
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!pulling) return true;
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            float d = e.getY() - dy0;
            if (d > Ui.dp(c, 70)) host.onCloseRequested();
            else if (d < -Ui.dp(c, 70)) host.onUnlockRequested();
            pulling = false;
        }
        return true;
    }

    public void refresh() {
        list.removeAllViews();
        List<NotifService.Item> items = NotifService.items(c);

        LinearLayout head = Ui.row(c);
        head.setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 2), 0);
        TextView title = Ui.text(c, "Centro de notificaciones", 22, Color.WHITE, 700);
        title.setShadowLayer(6, 0, 1, 0x40000000);
        head.addView(title, Ui.weight1());
        if (!items.isEmpty()) {
            TextView x = Ui.text(c, "✕", 15, Color.WHITE, 700);
            x.setGravity(Gravity.CENTER);
            x.setBackground(Ui.oval(0x40FFFFFF));
            x.setContentDescription("Borrar todo");
            x.setOnClickListener(v -> clearAll());
            head.addView(x, new LinearLayout.LayoutParams(Ui.dp(c, 30), Ui.dp(c, 30)));
        }
        list.addView(head, Ui.mw(c, 0));

        if (!NotifService.enabled(c)) {
            list.addView(info("Activa el acceso a notificaciones en Sunroof › Inicio para verlas aquí."), Ui.mw(c, 18));
            return;
        }
        if (items.isEmpty()) {
            list.addView(info("No tienes notificaciones"), Ui.mw(c, 40));
            return;
        }
        for (NotifService.Item it : items) list.addView(card(it), Ui.mw(c, 8));

        TextView all = Ui.text(c, "Borrar todo", 14, Color.WHITE, 600);
        all.setGravity(Gravity.CENTER);
        all.setBackground(Ui.round(0x40FFFFFF, Ui.dp(c, 20)));
        all.setPadding(0, Ui.dp(c, 11), 0, Ui.dp(c, 11));
        all.setOnClickListener(v -> clearAll());
        LinearLayout.LayoutParams lp = Ui.mw(c, 14);
        lp.leftMargin = lp.rightMargin = Ui.dp(c, 70);
        list.addView(all, lp);
    }

    private TextView info(String s) {
        TextView t = Ui.text(c, s, 15, 0xE6FFFFFF, 500);
        t.setGravity(Gravity.CENTER);
        t.setShadowLayer(6, 0, 1, 0x40000000);
        return t;
    }

    private void clearAll() {
        // las tarjetas salen volando una tras otra
        int n = list.getChildCount(), k = 0;
        for (int i = 0; i < n; i++) {
            View v = list.getChildAt(i);
            if (v.getTag() != null) v.animate().translationX(getWidth()).alpha(0).setStartDelay(k++ * 40L).setDuration(220).start();
        }
        postDelayed(() -> { NotifService.dismissAll(); refresh(); }, 260 + k * 40L);
    }

    private View card(NotifService.Item it) {
        LinearLayout card = Ui.row(c);
        card.setTag(it.key);
        card.setBackground(Ui.round(0xD9F4F4F6, Ui.dp(c, 20)));
        int p = Ui.dp(c, 12);
        card.setPadding(p, p, p, p);
        card.setGravity(Gravity.TOP);

        ImageView icon = new ImageView(c);
        if (it.icon != null) icon.setImageDrawable(it.icon);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(c, 36), Ui.dp(c, 36));
        ilp.rightMargin = Ui.dp(c, 10);
        card.addView(icon, ilp);

        LinearLayout txt = Ui.col(c);
        LinearLayout top = Ui.row(c);
        TextView t = Ui.text(c, it.title.isEmpty() ? it.app : it.title, 14, 0xFF111111, 700);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(t, Ui.weight1());
        top.addView(Ui.text(c, when(it.time), 12, 0xFF6E6E73, 400));
        txt.addView(top);
        TextView body = Ui.text(c, it.text.isEmpty() ? it.app : it.text, 13, 0xFF333336, 400);
        body.setMaxLines(3);
        body.setEllipsize(TextUtils.TruncateAt.END);
        txt.addView(body);
        card.addView(txt, Ui.weight1());

        // deslizar a un lado para quitarla
        card.setOnTouchListener(new OnTouchListener() {
            float x0; boolean drag;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: x0 = e.getRawX(); drag = false; return true;
                    case MotionEvent.ACTION_MOVE: {
                        float d = e.getRawX() - x0;
                        if (Math.abs(d) > Ui.dp(c, 8)) { drag = true; v.getParent().requestDisallowInterceptTouchEvent(true); }
                        if (drag) { v.setTranslationX(d); v.setAlpha(1 - Math.min(1, Math.abs(d) / v.getWidth())); }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        float d = e.getRawX() - x0;
                        if (drag && Math.abs(d) > v.getWidth() * .35f) {
                            v.animate().translationX(Math.signum(d) * v.getWidth()).alpha(0).setDuration(180)
                                    .withEndAction(() -> { NotifService.dismiss(it.key); refresh(); }).start();
                        } else {
                            v.animate().translationX(0).alpha(1).setDuration(180).start();
                            if (!drag) host.onUnlockRequested(); // tocar una notificación = abrir el teléfono
                        }
                        return true;
                    }
                }
                return false;
            }
        });
        return card;
    }

    private String when(long t) {
        long d = (System.currentTimeMillis() - t) / 60000;
        if (d < 1) return "Ahora";
        if (d < 60) return "Hace " + d + " min";
        return DateFormat.getTimeFormat(c).format(new Date(t));
    }
}
