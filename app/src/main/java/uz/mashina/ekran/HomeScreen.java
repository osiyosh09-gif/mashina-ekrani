package uz.mashina.ekran;

import android.Manifest;
import android.content.pm.PackageManager;

import androidx.annotation.NonNull;
import androidx.car.app.CarContext;
import androidx.car.app.Screen;
import androidx.car.app.model.Action;
import androidx.car.app.model.ItemList;
import androidx.car.app.model.ListTemplate;
import androidx.car.app.model.Row;
import androidx.car.app.model.Template;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

public class HomeScreen extends Screen {

    private final CarDisplay display;

    public HomeScreen(@NonNull CarContext cc, @NonNull CarDisplay display) {
        super(cc);
        this.display = display;
        askPermissions();
    }

    private void askPermissions() {
        List<String> need = new ArrayList<>();
        for (String p : new String[] { DrivingMonitor.PERM_CAR_SPEED, Manifest.permission.ACCESS_FINE_LOCATION }) {
            if (ContextCompat.checkSelfPermission(getCarContext(), p) != PackageManager.PERMISSION_GRANTED) {
                need.add(p);
            }
        }
        if (need.isEmpty()) return;
        try {
            getCarContext().requestPermissions(need, (granted, rejected) ->
                    DrivingMonitor.get(getCarContext()).start(getCarContext()));
        } catch (Throwable ignored) { }
    }

    @NonNull @Override public Template onGetTemplate() {
        ItemList.Builder list = new ItemList.Builder();

        if (display.getMode() != CarDisplay.Mode.NONE) {
            list.addItem(new Row.Builder()
                    .setTitle("▶ Давом этиш")
                    .addText(display.getMode() == CarDisplay.Mode.WEB ? "YouTube" : "Телефон экрани")
                    .setOnClickListener(() -> getScreenManager().push(
                            new PlayerScreen(getCarContext(), display, display.getMode(), null)))
                    .build());
        }

        list.addItem(new Row.Builder()
                .setTitle("YouTube")
                .addText("Бош саҳифа")
                .setImage(Icons.of(getCarContext(), R.drawable.ic_youtube))
                .setOnClickListener(() -> getScreenManager().push(new PlayerScreen(getCarContext(),
                        display, CarDisplay.Mode.WEB, "https://m.youtube.com/")))
                .build());

        list.addItem(new Row.Builder()
                .setTitle("Қидириш")
                .addText("YouTube'да видео қидириш")
                .setImage(Icons.of(getCarContext(), R.drawable.ic_search))
                .setOnClickListener(() -> getScreenManager().push(new SearchScreen(getCarContext(), display)))
                .build());

        list.addItem(new Row.Builder()
                .setTitle("Сақланганлар")
                .addText("★ билан сақланган видеолар")
                .setImage(Icons.of(getCarContext(), R.drawable.ic_star))
                .setOnClickListener(() -> getScreenManager().push(new FavoritesScreen(getCarContext(), display)))
                .build());

        list.addItem(new Row.Builder()
                .setTitle("Телефон экрани")
                .addText("Бошқа иловалар (Telegram, навигатор ва б.)")
                .setImage(Icons.of(getCarContext(), R.drawable.ic_phone))
                .setOnClickListener(() -> getScreenManager().push(new PlayerScreen(getCarContext(),
                        display, CarDisplay.Mode.MIRROR, null)))
                .build());

        return new ListTemplate.Builder()
                .setTitle("Машина Экрани")
                .setHeaderAction(Action.APP_ICON)
                .setSingleList(list.build())
                .build();
    }
}
