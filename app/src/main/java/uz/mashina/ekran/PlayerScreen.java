package uz.mashina.ekran;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.car.app.CarContext;
import androidx.car.app.CarToast;
import androidx.car.app.Screen;
import androidx.car.app.model.Action;
import androidx.car.app.model.ActionStrip;
import androidx.car.app.model.Template;
import androidx.car.app.navigation.model.NavigationTemplate;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

/**
 * Машина экранидаги плеер. Расм CarDisplay'да чизилади; бу ерда фақат тугмалар.
 * Харитани суриш («Pan») тугмаси билан саҳифани юқорига/пастга суриш мумкин.
 */
public class PlayerScreen extends Screen implements CarDisplay.StateListener {

    private final CarDisplay display;
    private final CarDisplay.Mode mode;

    public PlayerScreen(@NonNull CarContext cc, @NonNull CarDisplay display,
                        @NonNull CarDisplay.Mode mode, @Nullable String url) {
        super(cc);
        this.display = display;
        this.mode = mode;
        if (mode == CarDisplay.Mode.WEB) {
            display.openWeb(url);
        } else {
            display.openMirror();
        }
        getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override public void onStart(@NonNull LifecycleOwner owner) {
                display.setStateListener(PlayerScreen.this);
            }

            @Override public void onStop(@NonNull LifecycleOwner owner) {
                display.setStateListener(null);
            }
        });
    }

    @Override public void onDisplayStateChanged() {
        invalidate();
    }

    private Action icon(int res, Runnable r) {
        return new Action.Builder()
                .setIcon(Icons.of(getCarContext(), res))
                .setOnClickListener(r::run)
                .build();
    }

    @NonNull @Override public Template onGetTemplate() {
        ActionStrip.Builder strip = new ActionStrip.Builder();
        strip.addAction(icon(R.drawable.ic_menu, () -> getScreenManager().pop()));
        strip.addAction(icon(R.drawable.ic_play_pause, display::playPause));
        if (mode == CarDisplay.Mode.WEB) {
            boolean saved = Favorites.isSaved(getCarContext(), display.currentUrl());
            strip.addAction(icon(saved ? R.drawable.ic_star : R.drawable.ic_star_border, () -> {
                String url = display.currentUrl();
                if (url == null || url.startsWith("about:")) return;
                boolean now = Favorites.toggle(getCarContext(), display.currentTitle(), url);
                CarToast.makeText(getCarContext(), now ? "Сақланди" : "Рўйхатдан олинди",
                        CarToast.LENGTH_SHORT).show();
                invalidate();
            }));
            strip.addAction(icon(R.drawable.ic_search,
                    () -> getScreenManager().push(new SearchScreen(getCarContext(), display))));
        }

        ActionStrip.Builder map = new ActionStrip.Builder()
                .addAction(Action.PAN)
                .addAction(icon(R.drawable.ic_arrow_back, display::webBack));
        if (mode == CarDisplay.Mode.WEB) {
            map.addAction(icon(R.drawable.ic_refresh, display::reload));
        }

        return new NavigationTemplate.Builder()
                .setActionStrip(strip.build())
                .setMapActionStrip(map.build())
                .setPanModeListener(isInPanMode -> { })
                .build();
    }
}
