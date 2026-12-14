package com.juancavr6.regibot.executor;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.Log;
import android.view.Display;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.juancavr6.regibot.controller.SettingsController;
import com.juancavr6.regibot.executor.extras.ExtrasManager;
import com.juancavr6.regibot.ml.ModelHandler;
import com.juancavr6.regibot.services.ActionService;
import com.juancavr6.regibot.services.FloatingMenuService;
import com.juancavr6.regibot.utils.CrashLogger;
import com.juancavr6.regibot.utils.CustomUtils;

import java.io.IOException;

public class ActionLooper implements Runnable {

    private final String TAG = "ActionLooper";
    //AccessibilityService reference
    private final  ActionService service;

    //Running flags
    private volatile boolean isRunning;
    private volatile boolean isPaused;

    //Extra routines: gifts, gym berries, GO Plus reconnect
    private ExtrasManager extras;
    private ExcellentThrow excellentThrow;
    private volatile int battleRequest;

    //Models instances
    private ModelHandler.Detector
            model_map,
            model_encounter,
            model_clickable;
    private ModelHandler.Classifier model_classifier;
    private ModelHandler.Predictor model_predictor;

    //Settings Controller instance
    private final SettingsController controller ;

    //Last screenshot made
    public Bitmap lastScreenShot;


    //Thread locker
    private final Object lock = new Object();



    private volatile long catchUntil = 0;
    private long lastGoPlusProbe = 0;

    public ActionLooper(ActionService service){
        this.service = service;
        this.controller = SettingsController.getInstance(service);

    }
    @Override
    public void run() {
        try {
            if(model_map==null) loadModels();
            if(extras==null) extras = new ExtrasManager(service, this);
            controller.reloadAllValues();

            if (FloatingMenuService.instance != null) {
                service.mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (FloatingMenuService.instance != null) {
                            FloatingMenuService.instance.onModelsLoaded();
                        }
                    }
                });
            }

            isRunning = true;
            isPaused = true;
            while (isRunning){
                if(!isPaused){
                    try {
                        if (battleRequest != 0 && extras != null) {
                            int mode = battleRequest;
                            battleRequest = 0;
                            extras.runBattle(mode); // returns on the catch screen
                            catchUntil = System.currentTimeMillis() + 120000; // finish a catch
                            continue;
                        }
                        // Manual only: no screenshots or models while nothing was started by hand
                        // (keeps the phone cool). After a manual task, the loop runs on for a
                        // while to finish a catch, until it is back on the map.
                        if (extras != null && extras.manualOnly() && System.currentTimeMillis() > catchUntil) {
                            // GO Plus is still checked when due: one look every 5 s until the map shows.
                            long now = System.currentTimeMillis();
                            if (!extras.goPlusDue() || now - lastGoPlusProbe < 5000) {
                                Thread.sleep(500);
                                continue;
                            }
                            lastGoPlusProbe = now;
                        }
                        Thread.sleep(controller.getCycleInterval());

                        captureScreen();
                        synchronized(lock){lock.wait(controller.getWaitTimeout());} // Wait for screenshot

                        if(lastScreenShot != null){

                            model_classifier.classify(lastScreenShot);
                            Log.d(TAG,"run(): Class  " + model_classifier.getClassName(0) + " " + model_classifier.getScore(0) );

                            // Reward catching: the "A Pokémon has appeared!" card and the screens
                            // between catches (read by text; the catch screen itself is left alone).
                            boolean onEncounter = controller.isValidClassification(model_classifier)
                                    && "encounterScreen".equals(model_classifier.getClassName(0));
                            if (!onEncounter && extras != null && extras.rewardsOnScreen(lastScreenShot)) continue;

                            if(controller.isValidClassification(model_classifier)){
                                switch (model_classifier.getClassName(0)){
                                    case "mapScreen":
                                        if (extras != null && extras.manualOnly()) {
                                            catchUntil = 0;
                                            if (extras.goPlusDue()) extras.goPlusOnly(lastScreenShot);
                                            break;
                                        }
                                        if (extras != null && extras.onMapScreen(lastScreenShot)) break;
                                        taskMapScreen();
                                        break;
                                    case "pokestopScreen":
                                        taskPokestopScreen();
                                        break;
                                    case "encounterScreen":
                                        if (extras != null) extras.beforeThrow();
                                        taskEncounterScreen();
                                        break;
                                    case "rewardScreen":
                                        taskRewardScreen();
                                        break;
                                    case "eggScreen":
                                        taskEggScreen();
                                        break;
                                    case "menusScreen":
                                        taskMenusScreen();
                                        break;
                                    default:
                                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                                        break;
                                }

                            }
                        }
                    } catch (InterruptedException e) {
                        throw new RuntimeException(e);
                    }
                }
            }
        } catch (Throwable t) {
            CrashLogger.logCrash(t);
            Log.e(TAG, "ActionLooper CRASHED", t);
        }
    }


    public void loadModels(){

        CrashLogger.log("Called loadModels");
        model_map = ModelHandler.buildDetector
           (service, "model_detector_map_v2.tflite",controller.getMaxResults());
        CrashLogger.log("Loaded model_map");
        model_encounter = ModelHandler.buildDetector
           (service, "model_detector_encounter.tflite",controller.getMaxResults());
        CrashLogger.log("Loaded model_encounter");
        model_clickable = ModelHandler.buildDetector
           (service, "model_detector_clickable_v2.tflite",controller.getMaxResults());
        CrashLogger.log("Loaded model_clickable");
        model_classifier = ModelHandler.buildClassifier
           (service, "model_classifier_screen_v5.tflite",controller.getMaxResults());
        CrashLogger.log("Loaded model_classifier");
        model_predictor = ModelHandler.buildPredictor
                (service,"predictor.tflite");
        CrashLogger.log("Loaded model_predictor");
    }
    public void pause(){ this.isPaused=true; }
    public void resume(){ this.isPaused=false; }
    public void stop(){ this.isRunning=false; }

    /** True while the bot is running and not paused. */
    public boolean isActive(){ return isRunning && !isPaused; }

    /** Screen class of a screenshot ("mapScreen", "areneScreen", ...) or null if unsure. */
    public String classifyScreen(Bitmap bitmap){
        if(model_classifier == null || bitmap == null) return null;
        model_classifier.classify(bitmap);
        if(!controller.isValidClassification(model_classifier)) return null;
        return model_classifier.getClassName(0);
    }

    public ModelHandler.Detector mapDetector(){ return model_map; }

    /** Asks the loop to fight the raid (1) or Max Battle (2) on screen. */
    public void requestBattle(int mode){ battleRequest = mode; }

    public void stopBattle(){
        battleRequest = 0;
        if (extras != null) extras.stopBattle();
    }

    private void taskMapScreen() throws InterruptedException{
        model_map.detect(lastScreenShot);
        Log.d(TAG , "run(): Scanning the map : " + model_map.getDetectionList().toString());
        int objectMatchIndex = controller.lookForMatchAtMap(model_map);
        if(objectMatchIndex > -1){
            Log.d(TAG,"run(): Proceeding with: " + model_map.getClassName(objectMatchIndex));
            performActionTap(model_map.getBoundingBox(objectMatchIndex));
            synchronized(lock){lock.wait(controller.getWaitTimeout());}
            if (extras != null && "rocket_pokestop".equals(model_map.getClassName(objectMatchIndex))) {
                // A Team GO Rocket stop ("Spin Rocket stop" in Priority order): fight the grunt.
                Log.d(TAG, "run(): Rocket stop tapped; starting the Rocket battle");
                extras.runBattle(com.juancavr6.regibot.executor.extras.BattleRoutine.ROCKET);
            }
        }
    }
    private void taskPokestopScreen() throws InterruptedException{
        performActionSpinDisc();
        synchronized(lock){lock.wait(controller.getWaitTimeout());}
    }
    private void taskEncounterScreen() throws InterruptedException{
        final float[] pokeballCoords = resolvePokeballCoords();

        if(pokeballCoords[1] != 0.0f){
            // Hold the Pokeball and look for the bounding box
            service.mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    performActionHold(pokeballCoords);
                }
            });
            service.mainHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    captureScreen();
                }},50);
            synchronized(lock){lock.wait(controller.getWaitTimeout());}

            model_encounter.detect(lastScreenShot);
            Log.d(TAG,"run(): Finding BoundingBox " + model_encounter.getDetectionList());

            int boundingBoxIndex = controller.lookForMatchAtEncounter(model_encounter,"boundingBox");
            int dynamicBoxIndex = controller.lookForMatchAtEncounter(model_encounter,"dynamicBox");

            // If both bounding box and dynamic box are found, proceed with the throw
            if(boundingBoxIndex > -1 && dynamicBoxIndex > -1){

                manageThrow(boundingBoxIndex,pokeballCoords);
                if (extras != null) extras.afterThrow();

            }
        }
    }
    private void taskRewardScreen() throws InterruptedException{
        model_clickable.detect(lastScreenShot);
        int clickableIndex = controller.lookForMatchAtClickable(model_clickable,"clickable");
        Log.d(TAG,clickableIndex + " Finding Clickable:" + model_clickable.getDetectionList());
        if (clickableIndex > -1){
            Log.d(TAG,"run(): Clickable Found! ");
            performActionTap(model_clickable.getBoundingBox(clickableIndex));
            synchronized(lock){lock.wait(controller.getWaitTimeout());}
        }
    }
    private void taskEggScreen() {
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        RectF centerBoxDisplay = new RectF(0,0,service.displayWidth,service.displayHeight);
        performActionTap(centerBoxDisplay);
    }
    private void taskMenusScreen() throws InterruptedException {
        model_clickable.detect(lastScreenShot);
        int passengerIndex = controller.lookForMatchAtClickable(model_clickable,"passenger");
        Log.d(TAG,passengerIndex + " Discarding Passenger Screen:" + model_clickable.getDetectionList());
        if (passengerIndex > -1){
            Log.d(TAG,"run(): */* You're going too fast! ");
            int clickableIndex = controller.lookForMatchAtClickable(model_clickable,"clickable");
            Log.d(TAG,clickableIndex + " Finding Clickable:" + model_clickable.getDetectionList());
            if (clickableIndex > -1){
                Log.d(TAG,"run(): Clickable Found! ");
                performActionTap(model_clickable.getBoundingBox(clickableIndex));
                synchronized(lock){lock.wait(controller.getWaitTimeout());}
            }
        }else service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
    }

    private void captureScreen (){
        service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor, new AccessibilityService.TakeScreenshotCallback() {
            @Override
            public void onSuccess(@NonNull AccessibilityService.ScreenshotResult screenshotResult) {

                try {
                    Log.w(TAG, "Screen Capture Completed");
                    Bitmap screenShot = Bitmap.wrapHardwareBuffer
                            (screenshotResult.getHardwareBuffer(), screenshotResult.getColorSpace());
                    screenShot = screenShot.copy(Bitmap.Config.ARGB_8888, true);

                    lastScreenShot = screenShot;
                    screenshotResult.getHardwareBuffer().close();
                    synchronized (lock) {
                        lock.notify();
                    }
                } catch (IllegalArgumentException e) {
                    Log.e(TAG, "Capture conversion Failed");                }

            }

            @Override
            public void onFailure(int i) {
                Log.e(TAG, "Capture Failed");
                synchronized (lock) {
                    lock.notify();
                }
            }
        });

    }
    private void performActionTap(RectF boundingBox) {

        int x = Math.round(boundingBox.centerX());
        int y = Math.round(boundingBox.centerY());

        if(!CustomUtils.isValidSectionForTap(x,y, service.displayWidth, service.displayHeight))
            return;

        Path swipePath = new Path();
        swipePath.moveTo(x, y);
        swipePath.lineTo(x, y);

        Log.v(TAG,"Tapping -->" + x + " , " + y);

        GestureDescription.Builder gestureBuilder = new GestureDescription.Builder();
        gestureBuilder.addStroke(new GestureDescription.StrokeDescription(swipePath, 0, 10));
        service.dispatchGesture(gestureBuilder.build(), new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);
                synchronized(lock){lock.notify();}

            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);
                synchronized(lock){lock.notify();}

            }
        }, null);

    }
    private void performActionSpinDisc() {

        int x = Math.round((float)service.displayWidth/2);
        int y = Math.round((float)service.displayHeight/2);

        Path swipePath = new Path();
        swipePath.moveTo(x, y);
        swipePath.lineTo(x+200, y);

        GestureDescription.Builder gestureBuilder = new GestureDescription.Builder();
        gestureBuilder.addStroke(new GestureDescription.StrokeDescription(swipePath, 0, 300));

        service.dispatchGesture(gestureBuilder.build(), new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);
                try {
                    Thread.sleep(1000);
                }catch (InterruptedException e){Thread.currentThread().interrupt();}

                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);

                synchronized(lock){lock.notify();}


            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);
                synchronized(lock){lock.notify();}

            }
        }, null);
    }
    private void performActionHold(float[] coords) {

        int x = Math.round(coords[0]);
        int y = Math.round(coords[1]);
        Path swipePath = new Path();
        swipePath.moveTo(x, y);
        swipePath.lineTo(x, y);
        GestureDescription.Builder gestureBuilder = new GestureDescription.Builder();
        gestureBuilder.addStroke(new GestureDescription.StrokeDescription(swipePath, 0, 4000));

        service.dispatchGesture(gestureBuilder.build(), new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);
                //synchronized(lock){lock.notify();}

            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);
                Log.e(TAG,"Gesture Hold Cancelled " + gestureDescription.toString());
                //synchronized(lock){lock.notify();}

            }
        }, null);


    }
    private void performActionThrow(float[] pokeballCoords,RectF boundingBox ,float deltaY, long duration){
        Path swipePath = new Path();
        swipePath.moveTo(pokeballCoords[0], pokeballCoords[1]);
        float finalX = boundingBox.centerX();
        float finalY = pokeballCoords[1]+deltaY;
        swipePath.lineTo(finalX, finalY);

        GestureDescription.Builder gestureBuilder = new GestureDescription.Builder();
        gestureBuilder.addStroke(new GestureDescription.StrokeDescription(swipePath, 50, Math.round(duration*controller.getThrowBoostDurationFactor())));

        service.dispatchGesture(gestureBuilder.build(), new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);

                synchronized(lock){lock.notify();}

            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);

                synchronized(lock){lock.notify();}

            }
        }, null);
    }
    private void performActionFastThrow(float[] pokeballCoords,RectF boundingBox ,float deltaY, long duration){

        Path swipePath = new Path();
        swipePath.moveTo(pokeballCoords[0], pokeballCoords[1]);
        float finalX = boundingBox.centerX();
        float finalY = pokeballCoords[1]+deltaY;
        swipePath.lineTo(finalX, finalY);

        Path berryPath = new Path();
        berryPath.moveTo(service.displayWidth/8f, service.displayHeight-(service.displayHeight/16f));
        berryPath.lineTo(service.displayWidth/8f, service.displayHeight/2f);

        GestureDescription.Builder gestureBuilder = new GestureDescription.Builder();
        gestureBuilder.addStroke(new GestureDescription.StrokeDescription(berryPath, 20, 400));
        gestureBuilder.addStroke(new GestureDescription.StrokeDescription(swipePath, 40, Math.round(duration*controller.getThrowBoostDurationFactor())));


        service.dispatchGesture(gestureBuilder.build(), new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);

                // Los timings son puro freestyle
                service.mainHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    }},700);
                service.mainHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    }},1000);


            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);
                Log.e(TAG,"Gesture FastThrow Cancelled " + gestureDescription.toString());

                synchronized(lock){lock.notify();}

            }
        }, null);
    }

    private float[] resolvePokeballCoords() {
        final float[] coords = new float[2];

        if (controller.shouldFixedPokeball()) {
            Log.d(TAG, "run(): Using fixed Pokeball coords");
            return getFixedCoords();
        }
        if (!controller.shouldSaveCoords() || !controller.isPokeballCoordsSet()) {
            model_encounter.detect(lastScreenShot);
            Log.d(TAG, "run(): Finding Pokeball: " + model_encounter.getDetectionList());

            int pokeballIndex = controller.lookForMatchAtEncounter(model_encounter, "pokeball");

            if (pokeballIndex > -1) {
                float centerX = model_encounter.getBoundingBox(pokeballIndex).centerX();
                float centerY = model_encounter.getBoundingBox(pokeballIndex).centerY();

                if (CustomUtils.isValidSectionForPokeball(centerX, centerY, service.displayWidth, service.displayHeight)) {
                    coords[0] = centerX;
                    coords[1] = centerY;

                    if (controller.shouldSaveCoords()) {
                        controller.setPokeballCoords(coords);
                    }
                    Log.d(TAG, "run(): Using detected Pokeball coords");
                    return coords;
                }
            }

            // fallback to fixed coords if detection failed
            Log.d(TAG, "run(): Using (fallback) fixed Pokeball coords");
            return getFixedCoords();
        }
        Log.d(TAG, "run(): Using saved Pokeball coords");
        return controller.getPokeballCoords();
    }
    private float[] getFixedCoords() {
        return new float[] {
                service.displayWidth / 2f,
                service.displayHeight - (service.displayHeight / 16f)
        };
    }
    private void manageThrow(int boundingBoxIndex,float[] pokeballCoords) throws InterruptedException {
        RectF boundingBox = model_encounter.getBoundingBox(boundingBoxIndex);
        float[] input = {boundingBox.centerX(),boundingBox.centerY(),
                boundingBox.width(),boundingBox.height()};
        float[] normalizedInput = model_predictor.getNormalizedInput(
                service.displayWidth,service.displayHeight,input);

        model_predictor.predict(normalizedInput);

        // Reward catching uses the aimed throw: fast catch taps the screen first and misses more.
        boolean rewardsActive = extras != null && extras.rewardsActive();
        boolean excellent = new com.juancavr6.regibot.controller.ExtrasSettings(service).excellentThrows();
        if(controller.shouldFastCatch() && !rewardsActive && !excellent){
            performActionTap(new RectF(0,0,service.displayWidth,service.displayHeight));
            synchronized(lock){lock.wait(controller.getWaitTimeout());}

            service.mainHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    performActionFastThrow(pokeballCoords, boundingBox,
                            model_predictor.getDenormalizedDeltaY(service.displayHeight),
                            (long)model_predictor.getDenormalizedDuration());
                }},500);
            Thread.sleep(1700);
        }
        else{
            RectF aim = boundingBox;
            if (excellent) {
                // Wait for the circle to be small (Excellent), then flick at its centre.
                long dur = Math.round(model_predictor.getDenormalizedDuration() * controller.getThrowBoostDurationFactor());
                if (excellentThrow == null) excellentThrow = new ExcellentThrow(service);
                ExcellentThrow.Plan plan = excellentThrow.plan(boundingBox, 50 + dur / 2 + 15);
                if (plan != null) {
                    aim = new RectF(boundingBox);
                    aim.offset(plan.cx - boundingBox.centerX(), 0);
                    long wait = plan.startAt - android.os.SystemClock.uptimeMillis();
                    if (wait > 0) Thread.sleep(wait);
                }
            }
            performActionThrow(pokeballCoords, aim,
                    model_predictor.getDenormalizedDeltaY(service.displayHeight),
                    (long)model_predictor.getDenormalizedDuration());
            synchronized(lock){lock.wait(controller.getWaitTimeout());}
        }
    }
}
