package com.juancavr6.regibot.services;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Binder;
import android.os.IBinder;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.cardview.widget.CardView;
import androidx.core.content.ContextCompat;

import com.juancavr6.regibot.R;
import com.juancavr6.regibot.ui.fragment.HomeFragment;

public class FloatingMenuService extends Service implements View.OnClickListener{

    public static FloatingMenuService instance = null;

    private final IBinder mBinder = new LocalBinder();
    Callbacks fragment;

    private boolean isRunning = false;

    private WindowManager mWindowManager;
    private View myFloatingView;

    private ProgressBar loader;
    private ImageView mainIcon;
    private CardView mainButton;
    private CardView destroyButton;

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                fragment.updateClient(false);
            }
        }
    };

    /**
     * Hides the floating bar while a task works in the game: it sits over the top of the
     * screen, where the Research TODAY tab and the profile FRIENDS tab are, so taps there would
     * hit the bar and screenshots would show it instead of the tabs.
     */
    /** Paused by Volume Up: show the bar again with its play button. */
    public static void pausedFromOutside() {
        FloatingMenuService s = instance;
        if (s == null || s.myFloatingView == null) return;
        View v = s.myFloatingView;
        v.post(() -> {
            s.isRunning = false;
            s.updateMainButton();
            v.setVisibility(View.VISIBLE);
        });
    }

    public static void setHiddenForTask(boolean hidden) {
        FloatingMenuService s = instance;
        if (s == null || s.myFloatingView == null) return;
        View v = s.myFloatingView;
        v.post(() -> {
            v.setVisibility(hidden ? View.INVISIBLE : View.VISIBLE);
            // An invisible bar's window still catches touches, so PikaBot's own taps near the top
            // (e.g. closing the buddy photo) landed on it. Let touches pass through while hidden.
            if (v.getLayoutParams() instanceof WindowManager.LayoutParams && s.mWindowManager != null) {
                WindowManager.LayoutParams lp = (WindowManager.LayoutParams) v.getLayoutParams();
                if (hidden) lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                else lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                try {
                    s.mWindowManager.updateViewLayout(v, lp);
                } catch (IllegalArgumentException ignored) {
                    // the bar was removed meanwhile
                }
            }
        });
    }

    public FloatingMenuService() {


    }



    @Override
    public IBinder onBind(Intent intent) {return mBinder;}
    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_EXPORTED);
    }
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {

        if( loader != null && intent != null && intent.getBooleanExtra("loadedNotification", false)) {
            loader.setVisibility(View.GONE);
            mainButton.setVisibility(View.VISIBLE);
            destroyButton.setVisibility(View.VISIBLE);

            fragment.updateClient(true);
            Toast.makeText(this, getString(R.string.displayText_ready), Toast.LENGTH_SHORT).show();

        }
        else{
            //getting the widget layout from xml using layout inflater
            myFloatingView = LayoutInflater.from(this).inflate(R.layout.floating_menu, null);
            // Bar size from Parameters › Floating bar (percent of the original size).
            float barScale = new com.juancavr6.regibot.controller.ExtrasSettings(this).barSize() / 100f;
            if (Math.abs(barScale - 1f) > 0.01f) scaleBar(myFloatingView, barScale);


            int layout_parms = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;


            //setting the layout parameters
            final WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    layout_parms,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP;

            //getting windows services and adding the floating view to it
            mWindowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
            mWindowManager.addView(myFloatingView, params);

            //adding an touchlistener to make drag movement of the floating widget
            myFloatingView.findViewById(R.id.thisIsAnID).setOnTouchListener(new View.OnTouchListener() {
                private int initialX;
                private int initialY;
                private float initialTouchX;
                private float initialTouchY;
                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    switch (event.getAction()) {
                        case MotionEvent.ACTION_DOWN:
                            initialX = params.x;
                            initialY = params.y;
                            initialTouchX = event.getRawX();
                            initialTouchY = event.getRawY();
                            return true;

                        case MotionEvent.ACTION_UP:

                            return true;

                        case MotionEvent.ACTION_MOVE:
                            //this code is helping the widget to move around the screen with fingers
                            params.x = initialX + (int) (event.getRawX() - initialTouchX);
                            params.y = initialY + (int) (event.getRawY() - initialTouchY);
                            mWindowManager.updateViewLayout(myFloatingView, params);
                            return true;
                    }
                    return false;
                }
            });

            //getting the widgets reference from xml layout
            loader = myFloatingView.findViewById(R.id.loader);
            mainIcon = myFloatingView.findViewById(R.id.mainIcon);
            mainButton =  myFloatingView.findViewById(R.id.main);
            mainButton.setOnClickListener(this);
            destroyButton = myFloatingView.findViewById(R.id.destroy);
            destroyButton.setOnClickListener(this);
            myFloatingView.findViewById(R.id.pick).setOnClickListener(this);
            myFloatingView.findViewById(R.id.battle).setOnClickListener(this);
            myFloatingView.findViewById(R.id.route).setOnClickListener(this);
        }

           return START_NOT_STICKY;
    }

    public class LocalBinder extends Binder {
        public FloatingMenuService getServiceInstance(){
            return FloatingMenuService.this;
        }
    }

    public void registerClient(HomeFragment fragment){
        this.fragment = fragment;
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.main) {
            String action = isRunning ? "pause" : "resume";
            isRunning = !isRunning;
            updateMainButton();
            if (ActionService.instance != null) {
                ActionService.instance.handleAction(action);
            }
        } else if (id == R.id.pick) {
            // Pause the bot while the user marks a spot on the game screen.
            if (isRunning) {
                isRunning = false;
                updateMainButton();
                if (ActionService.instance != null) ActionService.instance.handleAction("pause");
            }
            SpotPicker.chooseAndPick(this);
        } else if (id == R.id.battle) {
            showBattleChoice();
        } else if (id == R.id.route) {
            startRoute();
        } else if (id == R.id.destroy) {
            isRunning = false;
            fragment.updateClient(false);
        }
    }


    @Override
    public void onDestroy() {
        if (dimView != null && mWindowManager != null) {
            try { mWindowManager.removeView(dimView); } catch (RuntimeException ignored) { }
            dimView = null;
        }
        instance = null;
        if (ActionService.instance != null) {
            ActionService.instance.handleAction("destroy");
        }

        super.onDestroy();
        mWindowManager.removeView(myFloatingView);
        unregisterReceiver(screenReceiver);
    }

    /** Shrinks or grows the bar: every size, margin, padding, icon and corner times {@code f}. */
    private static void scaleBar(View v, float f) {
        android.view.ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp != null) {
            if (lp.width > 0) lp.width = Math.round(lp.width * f);
            if (lp.height > 0) lp.height = Math.round(lp.height * f);
            if (v instanceof ImageView && ((ImageView) v).getDrawable() != null) {
                android.graphics.drawable.Drawable d = ((ImageView) v).getDrawable();
                if (lp.width < 0 && d.getIntrinsicWidth() > 0) lp.width = Math.round(d.getIntrinsicWidth() * f);
                if (lp.height < 0 && d.getIntrinsicHeight() > 0) lp.height = Math.round(d.getIntrinsicHeight() * f);
                ((ImageView) v).setScaleType(ImageView.ScaleType.FIT_CENTER);
            }
            if (v instanceof ProgressBar && lp.width > 0) lp.height = lp.width;
            if (lp instanceof android.view.ViewGroup.MarginLayoutParams) {
                android.view.ViewGroup.MarginLayoutParams m = (android.view.ViewGroup.MarginLayoutParams) lp;
                // Read everything first: the start/end getters fall back to left/right.
                int start = m.getMarginStart(), end = m.getMarginEnd();
                m.setMargins(Math.round(m.leftMargin * f), Math.round(m.topMargin * f),
                        Math.round(m.rightMargin * f), Math.round(m.bottomMargin * f));
                m.setMarginStart(Math.round(start * f));
                m.setMarginEnd(Math.round(end * f));
            }
            v.setLayoutParams(lp);
        }
        v.setPadding(Math.round(v.getPaddingLeft() * f), Math.round(v.getPaddingTop() * f),
                Math.round(v.getPaddingRight() * f), Math.round(v.getPaddingBottom() * f));
        if (v instanceof CardView) ((CardView) v).setRadius(((CardView) v).getRadius() * f);
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) scaleBar(g.getChildAt(i), f);
        }
    }

    /** The green flag: starts the user's route (Parameters › Routes). Starts the bot if it is paused. */
    private void startRoute() {
        final ActionService service = ActionService.instance;
        if (service == null || service.actionLoop == null) {
            Toast.makeText(this, R.string.battle_start_first, Toast.LENGTH_SHORT).show();
            return;
        }
        service.actionLoop.requestBattle(com.juancavr6.regibot.executor.extras.BattleRoutine.ROUTE);
        if (!isRunning) {
            isRunning = true;
            updateMainButton();
            service.handleAction("resume");
        }
    }

    /** Raid / Max Battle / stop. Starts the bot if it is paused. */
    private void showBattleChoice() {
        final ActionService service = ActionService.instance;
        if (service == null || service.actionLoop == null) {
            Toast.makeText(this, R.string.battle_start_first, Toast.LENGTH_SHORT).show();
            return;
        }
        String[] choices = {getString(R.string.battle_raid), getString(R.string.battle_max),
                getString(R.string.battle_rocket), getString(R.string.battle_rewards), getString(R.string.battle_gifts), getString(R.string.battle_research), getString(R.string.battle_buddy), getString(R.string.battle_trade), getString(R.string.battle_gym_here), getString(R.string.battle_bag), getString(R.string.battle_stop)};
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(
                new android.view.ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault_Dialog_Alert))
                .setTitle(R.string.battle_title)
                .setItems(choices, (d, which) -> {
                    if (which == 10) {
                        service.actionLoop.stopBattle();
                        return;
                    }
                    service.actionLoop.requestBattle(which == 0
                            ? com.juancavr6.regibot.executor.extras.BattleRoutine.RAID
                            : which == 1 ? com.juancavr6.regibot.executor.extras.BattleRoutine.MAX_BATTLE
                            : which == 2 ? com.juancavr6.regibot.executor.extras.BattleRoutine.ROCKET
                            : which == 3 ? com.juancavr6.regibot.executor.extras.BattleRoutine.REWARDS
                            : which == 4 ? com.juancavr6.regibot.executor.extras.BattleRoutine.GIFTS
                            : which == 5 ? com.juancavr6.regibot.executor.extras.BattleRoutine.RESEARCH
                            : which == 6 ? com.juancavr6.regibot.executor.extras.BattleRoutine.BUDDY
                            : which == 7 ? com.juancavr6.regibot.executor.extras.BattleRoutine.TRADE
                            : which == 8 ? com.juancavr6.regibot.executor.extras.BattleRoutine.GYM_HERE
                            : com.juancavr6.regibot.executor.extras.BattleRoutine.BAG);
                    if (!isRunning) {
                        isRunning = true;
                        updateMainButton();
                        service.handleAction("resume");
                    }
                })
                .setNegativeButton(R.string.picker_cancel, null)
                .create();
        if (dialog.getWindow() != null) dialog.getWindow().setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        dialog.show();
    }

    public void onModelsLoaded() {
        if (loader != null) {
            loader.setVisibility(View.GONE);
            mainButton.setVisibility(View.VISIBLE);
            destroyButton.setVisibility(View.VISIBLE);

            if (fragment != null) {
                fragment.updateClient(true);
            }
            Toast.makeText(this, getString(R.string.displayText_ready), Toast.LENGTH_SHORT).show();
        }
    }

    /** A 1-pixel window whose brightness override turns the backlight down while running. */
    private View dimView;

    private void updateDim() {
        if (mWindowManager == null) return;
        boolean want = isRunning && new com.juancavr6.regibot.controller.ExtrasSettings(this).dimScreen();
        try {
            if (want && dimView == null) {
                dimView = new View(this);
                WindowManager.LayoutParams p = new WindowManager.LayoutParams(1, 1,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                        android.graphics.PixelFormat.TRANSLUCENT);
                p.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
                p.screenBrightness = 0.02f;
                mWindowManager.addView(dimView, p);
            } else if (!want && dimView != null) {
                mWindowManager.removeView(dimView);
                dimView = null;
            }
        } catch (RuntimeException e) {
            dimView = null;
        }
    }

    private void updateMainButton() {
        updateDim();
        if(!isRunning){
            mainButton.setCardBackgroundColor(Color.parseColor("#979797"));
            mainIcon.setImageResource(android.R.drawable.ic_media_play);
        }else{
            mainButton.setCardBackgroundColor(Color.parseColor("#C4C4C4"));
            mainIcon.setImageResource(android.R.drawable.ic_media_pause);
        }
    }

    public interface Callbacks{
        void updateClient(boolean data);
    }


}