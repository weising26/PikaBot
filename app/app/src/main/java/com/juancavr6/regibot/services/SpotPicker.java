package com.juancavr6.regibot.services;

import android.accessibilityservice.AccessibilityService;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.juancavr6.regibot.R;
import com.juancavr6.regibot.controller.ExtrasSettings;
import com.juancavr6.regibot.executor.Gestures;
import com.juancavr6.regibot.utils.ScreenColors;

/**
 * Lets the user mark a screen spot (trainer avatar, GO Plus icon, gym berry button, ...) by
 * dragging a crosshair over the game. The position is saved as a fraction of the screen, plus
 * the colour under it, which the routines use to check the right thing is there.
 */
public class SpotPicker {

    private final Context context;
    private final ExtrasSettings.Anchor anchor;
    private final ExtrasSettings settings;
    private final WindowManager wm;
    private View crosshair;
    private View bar;

    private SpotPicker(Context context, ExtrasSettings.Anchor anchor) {
        this.context = context;
        this.anchor = anchor;
        this.settings = new ExtrasSettings(context);
        this.wm = context.getSystemService(WindowManager.class);
    }

    /** Shows the list of spots; picking one shows the crosshair. Call on the main thread. */
    public static void chooseAndPick(Context context) {
        final ExtrasSettings settings = new ExtrasSettings(context);
        final ExtrasSettings.Anchor[] anchors = ExtrasSettings.Anchor.values();
        String[] names = new String[anchors.length];
        for (int i = 0; i < anchors.length; i++) {
            names[i] = (settings.spot(anchors[i]).marked ? "✓ " : "• ") + context.getString(anchors[i].label);
        }
        Context themed = new ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault_Dialog_Alert);
        AlertDialog dialog = new AlertDialog.Builder(themed)
                .setTitle(R.string.picker_title)
                .setItems(names, (d, which) -> new SpotPicker(context, anchors[which]).show())
                .setNegativeButton(R.string.picker_cancel, null)
                .create();
        if (dialog.getWindow() != null) dialog.getWindow().setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        dialog.show();
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, context.getResources().getDisplayMetrics()));
    }

    private WindowManager.LayoutParams overlayParams(int w, int h) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        return p;
    }

    private void show() {
        Rect screen = Gestures.screenBounds(context);
        ExtrasSettings.Spot current = settings.spot(anchor);

        // Control bar near the top.
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundColor(Color.parseColor("#E6673AB7"));
        row.setPadding(dp(10), dp(6), dp(10), dp(6));
        TextView label = new TextView(context);
        label.setTextColor(Color.WHITE);
        label.setText(context.getString(R.string.picker_hint, context.getString(anchor.label)));
        row.addView(label);
        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        Button save = new Button(context);
        save.setText(R.string.picker_save);
        Button reset = new Button(context);
        reset.setText(R.string.picker_reset);
        Button cancel = new Button(context);
        cancel.setText(R.string.picker_cancel);
        buttons.addView(save);
        buttons.addView(reset);
        buttons.addView(cancel);
        row.addView(buttons);
        bar = row;
        WindowManager.LayoutParams barParams = overlayParams(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT);
        barParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        barParams.y = Math.round(screen.height() * 0.12f);
        wm.addView(bar, barParams);

        // Draggable crosshair, added last so it sits above the bar.
        final int size = dp(64);
        crosshair = new CrosshairView(context);
        final WindowManager.LayoutParams crossParams = overlayParams(size, size);
        crossParams.x = Math.round(current.x * screen.width()) - size / 2;
        crossParams.y = Math.round(current.y * screen.height()) - size / 2;
        wm.addView(crosshair, crossParams);
        crosshair.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = crossParams.x;
                        startY = crossParams.y;
                        touchX = e.getRawX();
                        touchY = e.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        crossParams.x = startX + Math.round(e.getRawX() - touchX);
                        crossParams.y = startY + Math.round(e.getRawY() - touchY);
                        wm.updateViewLayout(crosshair, crossParams);
                        return true;
                }
                return false;
            }
        });

        save.setOnClickListener(v -> {
            int[] loc = new int[2];
            crosshair.getLocationOnScreen(loc);
            float fx = (loc[0] + crosshair.getWidth() / 2f) / screen.width();
            float fy = (loc[1] + crosshair.getHeight() / 2f) / screen.height();
            close();
            // Let the overlay disappear, then record the colour under the spot.
            new Handler(Looper.getMainLooper()).postDelayed(() -> saveWithColour(fx, fy), 500);
        });
        reset.setOnClickListener(v -> {
            settings.clearSpot(anchor);
            close();
            Toast.makeText(context, R.string.picker_reset_done, Toast.LENGTH_SHORT).show();
        });
        cancel.setOnClickListener(v -> close());
    }

    private void saveWithColour(final float fx, final float fy) {
        ActionService service = ActionService.instance;
        if (service == null) {
            settings.saveSpot(anchor, fx, fy, null);
            Toast.makeText(context, R.string.picker_saved, Toast.LENGTH_SHORT).show();
            return;
        }
        service.takeScreenshot(Display.DEFAULT_DISPLAY, context.getMainExecutor(),
                new AccessibilityService.TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(@NonNull AccessibilityService.ScreenshotResult result) {
                        Integer colour = null;
                        try {
                            Bitmap hw = Bitmap.wrapHardwareBuffer(result.getHardwareBuffer(), result.getColorSpace());
                            if (hw != null) {
                                Bitmap bmp = hw.copy(Bitmap.Config.ARGB_8888, false);
                                colour = ScreenColors.averageColor(bmp, fx, fy, 0.015f);
                            }
                        } catch (RuntimeException ignored) {
                            // keep the position without a colour
                        } finally {
                            result.getHardwareBuffer().close();
                        }
                        settings.saveSpot(anchor, fx, fy, colour);
                        Toast.makeText(context, R.string.picker_saved, Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onFailure(int errorCode) {
                        settings.saveSpot(anchor, fx, fy, null);
                        Toast.makeText(context, R.string.picker_saved, Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void close() {
        if (crosshair != null) wm.removeView(crosshair);
        if (bar != null) wm.removeView(bar);
        crosshair = null;
        bar = null;
    }

    /** A ring with a cross, drawn in two colours so it shows on any background. */
    private static class CrosshairView extends View {
        private final Paint dark = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);

        CrosshairView(Context c) {
            super(c);
            dark.setStyle(Paint.Style.STROKE);
            dark.setColor(Color.BLACK);
            dark.setStrokeWidth(6f);
            light.setStyle(Paint.Style.STROKE);
            light.setColor(Color.parseColor("#FFEB3B"));
            light.setStrokeWidth(3f);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - 4f;
            for (Paint p : new Paint[]{dark, light}) {
                canvas.drawCircle(cx, cy, r, p);
                canvas.drawLine(cx, 0, cx, cy - 6, p);
                canvas.drawLine(cx, cy + 6, cx, getHeight(), p);
                canvas.drawLine(0, cy, cx - 6, cy, p);
                canvas.drawLine(cx + 6, cy, getWidth(), cy, p);
            }
        }
    }
}
