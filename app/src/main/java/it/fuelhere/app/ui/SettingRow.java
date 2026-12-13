package it.fuelhere.app.ui;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.TypedArray;
import android.net.Uri;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import it.fuelhere.app.R;

/**
 * One row of a settings list: a title, an optional current value and an optional "›".
 * In XML it takes {@code app:rowTitle}, {@code app:showArrow} and {@code app:url}.
 */
public final class SettingRow extends LinearLayout {
    private final TextView title;
    private final TextView value;
    private final TextView arrow;

    public SettingRow(Context context) {
        this(context, null);
    }

    public SettingRow(Context context, AttributeSet attrs) {
        super(context, attrs, 0, R.style.SettingRow);
        LayoutInflater.from(context).inflate(R.layout.setting_row, this, true);
        title = findViewById(R.id.row_title);
        value = findViewById(R.id.row_value);
        arrow = findViewById(R.id.row_arrow);
        TypedArray values = context.obtainStyledAttributes(attrs, R.styleable.SettingRow);
        try {
            title.setText(values.getString(R.styleable.SettingRow_rowTitle));
            showArrow(values.getBoolean(R.styleable.SettingRow_showArrow, false));
            String url = values.getString(R.styleable.SettingRow_url);
            if (url != null) setUrl(url);
        } finally {
            values.recycle();
        }
    }

    public TextView title() {
        return title;
    }

    public SettingRow setTitle(CharSequence text) {
        title.setText(text);
        return this;
    }

    public SettingRow setTitle(int text) {
        title.setText(text);
        return this;
    }

    /** Shows the current value at the end of the row, or hides it when {@code text} is null. */
    public SettingRow setValue(CharSequence text) {
        value.setText(text);
        value.setVisibility(text == null ? GONE : VISIBLE);
        return this;
    }

    public SettingRow setValue(int text) {
        return setValue(getContext().getString(text));
    }

    public SettingRow showArrow(boolean shown) {
        arrow.setVisibility(shown ? VISIBLE : GONE);
        return this;
    }

    /** Opens {@code url} in the browser when the row is tapped. */
    public SettingRow setUrl(String url) {
        setOnClickListener(view -> {
            try {
                getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (ActivityNotFoundException error) {
                Toast.makeText(getContext(), R.string.no_browser, Toast.LENGTH_SHORT).show();
            }
        });
        return this;
    }

    public SettingRow onClick(Runnable action) {
        setOnClickListener((View view) -> action.run());
        return this;
    }
}
