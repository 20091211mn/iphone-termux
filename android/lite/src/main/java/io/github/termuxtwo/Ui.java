package io.github.termuxtwo;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/** Small helpers shared by the screens. */
final class Ui {
    interface Answer { void accept(String value); }

    static boolean arabic(Context c) {
        return "ar".equals(c.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("language", "ar"));
    }

    /** A context whose system texts (Copy, Paste, buttons) follow the chosen language. */
    static Context localized(Context base) {
        Locale locale = new Locale(arabic(base) ? "ar" : "en");
        Locale.setDefault(locale);
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        configuration.setLocale(locale);
        return base.createConfigurationContext(configuration);
    }

    static String t(Context c, String en, String ar) {
        return arabic(c) ? ar : en;
    }

    static int dp(Context c, int value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    static void toast(Context c, String message) {
        Toast.makeText(c, message, Toast.LENGTH_LONG).show();
    }

    static LinearLayout column(Context c) {
        LinearLayout column = new LinearLayout(c);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(Color.BLACK);
        return column;
    }

    static TextView button(Context c, String label, View.OnClickListener action) {
        TextView button = new TextView(c);
        button.setText(label);
        button.setTextColor(Color.WHITE);
        button.setTextSize(14);
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(dp(c, 44));
        button.setPadding(dp(c, 10), dp(c, 10), dp(c, 10), dp(c, 10));
        button.setFocusable(true);
        button.setOnClickListener(action);
        return button;
    }

    static void ask(Context c, String title, String initial, Answer answer) {
        EditText input = new EditText(c);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        input.setText(initial);
        new AlertDialog.Builder(c).setTitle(title).setView(input)
            .setNegativeButton(t(c, "Cancel", "إلغاء"), null)
            .setPositiveButton("OK", (d, w) -> {
                String value = input.getText().toString().trim();
                if (!value.isEmpty()) answer.accept(value);
            }).show();
    }

    /** Quotes a value for the shell. */
    static String quote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }
}
