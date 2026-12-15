package uz.mashina.ekran;

import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.car.app.AppManager;
import androidx.car.app.Screen;
import androidx.car.app.Session;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

public class EkranSession extends Session implements DefaultLifecycleObserver {

    private CarDisplay display;

    @NonNull @Override public Screen onCreateScreen(@NonNull Intent intent) {
        display = new CarDisplay(getCarContext());
        getCarContext().getCarService(AppManager.class).setSurfaceCallback(display);
        DrivingMonitor.get(getCarContext()).start(getCarContext());
        getLifecycle().addObserver(this);
        return new HomeScreen(getCarContext(), display);
    }

    @Override public void onDestroy(@NonNull LifecycleOwner owner) {
        DrivingMonitor.get(getCarContext()).stop();
        if (display != null) display.release();
        display = null;
    }
}
