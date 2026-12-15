package uz.mashina.ekran;

import androidx.car.app.CarContext;
import androidx.car.app.model.CarIcon;
import androidx.core.graphics.drawable.IconCompat;

final class Icons {
    private Icons() { }

    static CarIcon of(CarContext cc, int res) {
        return new CarIcon.Builder(IconCompat.createWithResource(cc, res)).build();
    }
}
