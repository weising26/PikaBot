package com.juancavr6.regibot.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.InputType;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.preference.Preference;

import com.juancavr6.regibot.R;
import com.juancavr6.regibot.controller.ExtrasSettings;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bag cleanup as a list: one row per item, a tick box ("discard extras") and the number to
 * keep. Saved in the same "Item=keep, ..." text the bag routine reads; only ticked items are
 * written, and items that are not written are never discarded.
 */
public class BagRulesPreference extends Preference {

    /** Items shown, in bag order; the number is the keep count suggested when first ticked. */
    private static final Object[][] ITEMS = {
            {"Poké Ball", 100}, {"Great Ball", 100}, {"Ultra Ball", 200},
            {"Potion", 0}, {"Super Potion", 0}, {"Hyper Potion", 0}, {"Max Potion", 100},
            {"Revive", 100}, {"Max Revive", 100},
            {"Razz Berry", 50}, {"Nanab Berry", 50}, {"Pinap Berry", 50},
            {"Golden Razz Berry", 100}, {"Silver Pinap Berry", 100},
    };

    public BagRulesPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setPersistent(true);
    }

    @Override
    public CharSequence getSummary() {
        Map<String, Integer> rules = parse(getPersistedString(ExtrasSettings.DEFAULT_BAG_RULES));
        if (rules.isEmpty()) return getContext().getString(R.string.extras_bag_none);
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Integer> e : rules.entrySet()) {
            if (b.length() > 0) b.append(", ");
            b.append(e.getKey()).append(" (keep ").append(e.getValue()).append(")");
        }
        return getContext().getString(R.string.extras_bag_summary, b);
    }

    @Override
    protected void onClick() {
        Context c = getContext();
        Map<String, Integer> rules = parse(getPersistedString(ExtrasSettings.DEFAULT_BAG_RULES));

        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        list.setPadding(pad, dp(8), pad, dp(8));

        TextView head = new TextView(c);
        head.setText(R.string.extras_bag_dialog_help);
        head.setPadding(0, 0, 0, dp(8));
        list.addView(head);

        List<String> names = new ArrayList<>();
        for (Object[] it : ITEMS) names.add((String) it[0]);
        // Items typed earlier that are not in the list above stay editable too.
        for (String k : rules.keySet()) if (!names.contains(k)) names.add(k);

        final List<CheckBox> boxes = new ArrayList<>();
        final List<EditText> keeps = new ArrayList<>();
        for (String name : names) {
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            CheckBox box = new CheckBox(c);
            box.setText(name);
            box.setChecked(rules.containsKey(name));
            row.addView(box, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView label = new TextView(c);
            label.setText(R.string.extras_bag_keep);
            label.setPadding(dp(8), 0, dp(4), 0);
            row.addView(label);

            EditText keep = new EditText(c);
            keep.setInputType(InputType.TYPE_CLASS_NUMBER);
            keep.setTypeface(Typeface.MONOSPACE);
            keep.setGravity(Gravity.END);
            Integer v = rules.get(name);
            keep.setText(String.valueOf(v != null ? v : suggested(name)));
            keep.setSelectAllOnFocus(true);
            row.addView(keep, new LinearLayout.LayoutParams(dp(72), LinearLayout.LayoutParams.WRAP_CONTENT));

            list.addView(row);
            boxes.add(box);
            keeps.add(keep);
        }

        ScrollView scroll = new ScrollView(c);
        scroll.addView(list);

        new AlertDialog.Builder(c)
                .setTitle(R.string.extras_bag_rules)
                .setView(scroll)
                .setPositiveButton(R.string.extras_bag_save, (d, w) -> {
                    StringBuilder b = new StringBuilder();
                    for (int i = 0; i < boxes.size(); i++) {
                        if (!boxes.get(i).isChecked()) continue;
                        int n;
                        try {
                            n = Math.max(0, Integer.parseInt(keeps.get(i).getText().toString().trim()));
                        } catch (NumberFormatException e) {
                            n = suggested(names.get(i));
                        }
                        if (b.length() > 0) b.append(", ");
                        b.append(names.get(i)).append('=').append(n);
                    }
                    String value = b.toString();
                    if (callChangeListener(value)) {
                        persistString(value);
                        notifyChanged();
                    }
                })
                .setNegativeButton(R.string.picker_cancel, null)
                .show();
    }

    private static int suggested(String name) {
        for (Object[] it : ITEMS) if (it[0].equals(name)) return (Integer) it[1];
        return 100;
    }

    /** "Item=keep, ..." to an ordered map; same rules as {@link ExtrasSettings#bagRules()}. */
    static Map<String, Integer> parse(String text) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (text == null) return out;
        for (String part : text.split("[,;\\n]")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            try {
                out.put(part.substring(0, eq).trim(), Integer.parseInt(part.substring(eq + 1).trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getContext().getResources().getDisplayMetrics()));
    }
}
