package it.fuelhere.app.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import it.fuelhere.app.R;

/**
 * A panel that rises from the bottom of the screen, in the app's colors: a handle, a title, content that
 * scrolls when long, and a row of buttons that stays in view.
 */
public final class Sheet {
    private final Activity activity;
    private final Dialog dialog;
    private final LinearLayout body;
    private final LinearLayout buttons;

    public Sheet(Activity activity, CharSequence title) {
        this.activity = activity;
        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        int side = dp(20);
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(R.drawable.fuel_sheet);
        panel.setPadding(side, dp(10), side, dp(16));

        View handle = new View(activity);
        handle.setBackgroundResource(R.drawable.fuel_sheet_handle);
        LinearLayout.LayoutParams handleSize = new LinearLayout.LayoutParams(dp(36), dp(5));
        handleSize.gravity = Gravity.CENTER_HORIZONTAL;
        handleSize.bottomMargin = dp(12);
        panel.addView(handle, handleSize);

        if (title != null) {
            TextView heading = new TextView(activity, null, 0, R.style.FuelText_SheetTitle);
            heading.setText(title);
            panel.addView(heading);
        }

        body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(activity) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                // At most about two thirds of the screen, so the map stays in sight above.
                int most = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.68);
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST));
            }
        };
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(body);
        panel.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        buttons = new LinearLayout(activity);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setBaselineAligned(false);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        buttons.setPadding(0, dp(14), 0, 0);
        panel.addView(buttons);

        dialog.setContentView(panel);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM);
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        window.setWindowAnimations(android.R.style.Animation_InputMethod);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(0.35f);
    }

    public LinearLayout body() {
        return body;
    }

    public void section(int title) {
        TextView heading = new TextView(activity, null, 0, R.style.FuelText_SheetSection);
        heading.setText(title);
        body.addView(heading);
    }

    /** A row of chips that wraps, added to the body. */
    public FlowLayout chips() {
        FlowLayout row = new FlowLayout(activity, dp(8));
        body.addView(row);
        return row;
    }

    /** A chip in {@code row}; it starts {@code selected}. */
    public TextView chip(FlowLayout row, CharSequence label, boolean selected, View.OnClickListener click) {
        TextView chip = new TextView(activity, null, 0, R.style.FuelText_ChoiceChip);
        chip.setText(label);
        chip.setSelected(selected);
        chip.setOnClickListener(click);
        row.addView(chip);
        return chip;
    }

    /** A button in the bottom row; filled for the main action. {@code weight} 0 keeps it as narrow as it can. */
    public TextView button(CharSequence label, boolean filled, float weight, Runnable action) {
        TextView button = new TextView(activity, null, 0,
                filled ? R.style.FuelText_FilledButton : R.style.FuelText_OutlinedButton);
        button.setText(label);
        button.setSingleLine(true);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(
                weight > 0 ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        if (buttons.getChildCount() > 0) size.setMarginStart(dp(10));
        buttons.addView(button, size);
        return button;
    }

    public void show() {
        if (buttons.getChildCount() == 0) buttons.setVisibility(View.GONE);
        dialog.show();
    }

    public void onDismiss(Runnable action) {
        dialog.setOnDismissListener(ignored -> action.run());
    }

    public void dismiss() {
        dialog.dismiss();
    }

    public int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
