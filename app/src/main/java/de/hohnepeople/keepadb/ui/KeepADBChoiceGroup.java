package de.hohnepeople.keepadb.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import java.util.function.IntConsumer;

import de.hohnepeople.keepadb.R;

/**
 * #1464: one choice out of a few, as full-width radio rows. The selected row is tinted and its
 * radio is filled. Android's own radio group supplies the roles and the single selection.
 */
public final class KeepADBChoiceGroup extends RadioGroup {
    public KeepADBChoiceGroup(Context context) {
        this(context, null);
    }

    public KeepADBChoiceGroup(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    /**
     * @param id a fixed id, so the focus finds the row again after the screen is recreated
     */
    public void addChoice(int id, CharSequence label) {
        RadioButton row = new RadioButton(getContext());
        int padding = KeepADBUiKit.dp(getContext(), 8);
        row.setId(id);
        row.setText(label);
        row.setTextColor(getContext().getColor(R.color.ui_ink));
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        row.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        row.setMinHeight(KeepADBUiKit.dp(getContext(), 48));
        row.setPaddingRelative(padding, padding, padding, padding);
        row.setBackgroundResource(R.drawable.ui_choice);
        row.setSaveEnabled(false); // the owner selects the stored value
        addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** Selects {@code id}; {@code onChosen} hears about later choices of the user only. */
    public void bind(int id, IntConsumer onChosen) {
        setOnCheckedChangeListener(null);
        check(id);
        setOnCheckedChangeListener((group, checkedId) -> onChosen.accept(checkedId));
    }
}
