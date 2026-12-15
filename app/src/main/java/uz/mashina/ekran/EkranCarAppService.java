package uz.mashina.ekran;

import androidx.annotation.NonNull;
import androidx.car.app.CarAppService;
import androidx.car.app.Session;
import androidx.car.app.validation.HostValidator;

/** Android Auto шу хизмат орқали иловани топади ва ишга туширади. */
public class EkranCarAppService extends CarAppService {

    @NonNull @Override public HostValidator createHostValidator() {
        // Шахсий (Play Store'дан ташқари) илова: Android Auto «Unknown sources» билан ишлайди.
        return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR;
    }

    @NonNull @Override public Session onCreateSession() {
        return new EkranSession();
    }
}
