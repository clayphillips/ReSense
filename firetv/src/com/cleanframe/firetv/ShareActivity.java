package com.cleanframe.firetv;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Screen Share: how to put a Windows laptop or an iPhone on this TV.
 * iPhones use the TV's built-in AirPlay receiver; Windows uses Miracast (Windows + K),
 * which Fire TV only accepts while its Display Mirroring screen is open.
 */
public final class ShareActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Screens.fullscreen(this);
        String tv = "“" + Ui.tvName(this) + "”";

        FrameLayout root = new FrameLayout(this);
        root.setBackground(Screens.backdrop(this));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(Screens.px(this, 142), Screens.px(this, 96), Screens.px(this, 142), Screens.px(this, 80));
        root.addView(column, new FrameLayout.LayoutParams(-1, -1));

        column.addView(Screens.text(this, "Share your screen", 60, 500, Ui.INK));
        TextView sub = Screens.text(this, "This TV shows up as " + tv + ".", 32, 400, Ui.INK_SOFT);
        sub.setPadding(0, Screens.px(this, 20), 0, 0);
        column.addView(sub);

        LinearLayout cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams cardsLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        cardsLp.topMargin = Screens.px(this, 56);
        column.addView(cards, cardsLp);

        cards.addView(card("iPhone",
                "1.  Open Control Center.\n"
                + "2.  Tap Screen Mirroring.\n"
                + "3.  Choose " + tv + ".\n"
                + "4.  If the TV shows a code, type it on the phone.\n\n"
                + "To stop, tap Stop Mirroring in Control Center."), weight(0));
        cards.addView(card("Windows laptop",
                "1.  Select Start mirroring below, then\n      choose Display Mirroring.\n"
                + "2.  On the laptop, press Windows + K.\n"
                + "3.  Choose " + tv + ".\n\n"
                + "To stop, press Windows + K and select\nDisconnect, or press Back on the remote."), weight(Screens.px(this, 36)));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.START);
        LinearLayout.LayoutParams buttonsLp = new LinearLayout.LayoutParams(-1, -2);
        buttonsLp.topMargin = Screens.px(this, 44);
        column.addView(buttons, buttonsLp);

        TextView start = Screens.button(this, "Start mirroring");
        start.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Mirroring.start(ShareActivity.this); }
        });
        buttons.addView(start);

        TextView done = Screens.button(this, "Done");
        done.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        LinearLayout.LayoutParams doneLp = new LinearLayout.LayoutParams(-2, -2);
        doneLp.leftMargin = Screens.px(this, 20);
        buttons.addView(done, doneLp);

        setContentView(root);
        start.requestFocus();
    }

    private LinearLayout.LayoutParams weight(int leftMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        lp.leftMargin = leftMargin;
        return lp;
    }

    private View card(String title, String body) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int p = Screens.px(this, 48);
        card.setPadding(p, p, p, p);
        card.setBackground(Screens.panel(this, 0x1AFFFFFF, 0x2EFFFFFF, 36));
        card.addView(Screens.text(this, title, 40, 500, Ui.INK));
        TextView steps = Screens.text(this, body, 30, 400, Ui.INK_SOFT);
        steps.setLineSpacing(Screens.px(this, 10), 1.12f);
        steps.setPadding(0, Screens.px(this, 28), 0, 0);
        card.addView(steps);
        return card;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
    }
}
