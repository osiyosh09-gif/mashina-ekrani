package uz.mashina.ekran;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.car.app.CarContext;
import androidx.car.app.Screen;
import androidx.car.app.model.Action;
import androidx.car.app.model.ItemList;
import androidx.car.app.model.SearchTemplate;
import androidx.car.app.model.Template;

/** YouTube'да қидириш. Клавиатурани Android Auto ўзи кўрсатади (юрганда ёпиқ бўлиши мумкин). */
public class SearchScreen extends Screen {

    private final CarDisplay display;

    public SearchScreen(@NonNull CarContext cc, @NonNull CarDisplay display) {
        super(cc);
        this.display = display;
    }

    @NonNull @Override public Template onGetTemplate() {
        SearchTemplate.SearchCallback cb = new SearchTemplate.SearchCallback() {
            @Override public void onSearchTextChanged(@NonNull String searchText) { }

            @Override public void onSearchSubmitted(@NonNull String searchText) {
                String q = searchText.trim();
                if (q.isEmpty()) return;
                String url = "https://m.youtube.com/results?search_query=" + Uri.encode(q);
                getScreenManager().pop();
                getScreenManager().push(new PlayerScreen(getCarContext(), display, CarDisplay.Mode.WEB, url));
            }
        };
        return new SearchTemplate.Builder(cb)
                .setHeaderAction(Action.BACK)
                .setSearchHint("YouTube'да қидириш")
                .setShowKeyboardByDefault(true)
                .setItemList(new ItemList.Builder()
                        .setNoItemsMessage("Сўз ёзиб, қидириш тугмасини босинг. Телефондан ҳам қидириш мумкин.")
                        .build())
                .build();
    }
}
