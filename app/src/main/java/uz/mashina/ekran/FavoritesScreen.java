package uz.mashina.ekran;

import androidx.annotation.NonNull;
import androidx.car.app.CarContext;
import androidx.car.app.Screen;
import androidx.car.app.constraints.ConstraintManager;
import androidx.car.app.model.Action;
import androidx.car.app.model.ItemList;
import androidx.car.app.model.ListTemplate;
import androidx.car.app.model.Row;
import androidx.car.app.model.Template;

import java.util.List;

public class FavoritesScreen extends Screen {

    private final CarDisplay display;

    public FavoritesScreen(@NonNull CarContext cc, @NonNull CarDisplay display) {
        super(cc);
        this.display = display;
    }

    @NonNull @Override public Template onGetTemplate() {
        int limit = 6;
        try {
            limit = getCarContext().getCarService(ConstraintManager.class)
                    .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST);
        } catch (Throwable ignored) { }

        ItemList.Builder list = new ItemList.Builder()
                .setNoItemsMessage("Ҳали ҳеч нарса сақланмаган. Видео очиб, ★ тугмасини босинг.");
        List<Favorites.Item> items = Favorites.list(getCarContext());
        // Энг охирги сақланганлар биринчи
        for (int i = items.size() - 1, n = 0; i >= 0 && n < limit; i--, n++) {
            Favorites.Item it = items.get(i);
            list.addItem(new Row.Builder()
                    .setTitle(it.title)
                    .setOnClickListener(() -> getScreenManager().push(new PlayerScreen(
                            getCarContext(), display, CarDisplay.Mode.WEB, it.url)))
                    .build());
        }
        return new ListTemplate.Builder()
                .setTitle("Сақланганлар")
                .setHeaderAction(Action.BACK)
                .setSingleList(list.build())
                .build();
    }

}
