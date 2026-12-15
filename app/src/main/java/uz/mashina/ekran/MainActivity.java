package uz.mashina.ekran;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Телефондаги созлаш экрани: рухсатлар, экранни улаш, телефондан қидириш. */
public class MainActivity extends Activity {

    private static final int REQ_PERMS = 1;
    private static final int REQ_CAPTURE = 2;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView status;
    private EditText query;

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            updateStatus();
            handler.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int pad = dp(16);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, pad + dp(24), pad, pad);

        TextView title = text("Машина Экрани", 26, Color.BLACK);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        col.addView(title);
        col.addView(text("Android Auto орқали YouTube ва бошқа иловалар. "
                + "Машина юрганда экран қораяди, овоз давом этади. "
                + "Тўхтаганингизда видео қайтади.", 15, 0xFF555555));

        status = text("", 15, 0xFF1565C0);
        status.setPadding(0, dp(12), 0, dp(12));
        col.addView(status);

        col.addView(header("1. Рухсатлар"));
        col.addView(button("Рухсатларни бериш (жойлашув, машина тезлиги)", v -> askPermissions()));

        col.addView(header("2. Бошқа иловалар учун (ихтиёрий)"));
        col.addView(button("Экранни улашни бошлаш", v -> startCapture()));
        col.addView(button("Экранни улашни тўхтатиш", v -> stopService(new Intent(this, MirrorService.class))));
        col.addView(text("Телефон «Бутун экран» ёки «Битта илова»ни сўраса, «Бутун экран»ни танланг.", 13, 0xFF777777));
        col.addView(button("Сенсор бошқарувини ёқиш (машина экранидан босиш учун)",
                v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        col.addView(text("Очилган рўйхатдан «Машина Экрани: сенсор»ни топиб, ёқинг.", 13, 0xFF777777));

        col.addView(header("3. Телефондан YouTube қидириш"));
        query = new EditText(this);
        query.setHint("Масалан: ўзбекча қўшиқлар");
        query.setInputType(InputType.TYPE_CLASS_TEXT);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v, actionId, e) -> { searchOnCar(); return true; });
        col.addView(query);
        col.addView(button("Машина экранида очиш", v -> searchOnCar()));

        col.addView(header("Ёрдам"));
        col.addView(text("Илова машина мониторида кўринмаса: Android Auto созламаларида "
                + "«Version» ёзувини 10 марта босинг, ⋮ → «Developer settings» → "
                + "«Unknown sources»ни ёқинг. Кейин телефонни машинадан узиб, қайта уланг.", 14, 0xFF333333));

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.WHITE);
        scroll.addView(col);
        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        handler.post(refresh);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    private void updateStatus() {
        StringBuilder sb = new StringBuilder();
        DrivingMonitor dm = DrivingMonitor.get(this);
        if (CarDisplay.current() == null) {
            sb.append("Машина: уланмаган (Android Auto'да иловани очинг)");
        } else {
            sb.append(dm.isMoving() ? "Машина: ҳаракатда (видео яширин)" : "Машина: тўхтаган (видео кўринади)");
            sb.append("\n").append(dm.getReason());
        }
        sb.append("\nТелефон экрани: ").append(MirrorHub.isActive() ? "узатиляпти" : "ўчиқ");
        sb.append("\nСенсор бошқаруви: ").append(TouchService.isOn() ? "ёқилган" : "ўчиқ");
        status.setText(sb.toString());
    }

    private void askPermissions() {
        List<String> perms = new ArrayList<>();
        perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
        perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        perms.add(DrivingMonitor.PERM_CAR_SPEED);
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS);
        List<String> need = new ArrayList<>();
        for (String p : perms) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p);
        }
        if (need.isEmpty()) {
            toast("Барча рухсатлар берилган");
            return;
        }
        requestPermissions(need.toArray(new String[0]), REQ_PERMS);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        DrivingMonitor.get(this).startGps();
    }

    private void startCapture() {
        if (MirrorHub.isActive()) {
            toast("Экран аллақачон узатиляпти");
            return;
        }
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_CAPTURE) return;
        if (resultCode != RESULT_OK || data == null) {
            toast("Экранни улашга рухсат берилмади");
            return;
        }
        Intent i = new Intent(this, MirrorService.class)
                .setAction(MirrorService.ACTION_START)
                .putExtra(MirrorService.EXTRA_CODE, resultCode)
                .putExtra(MirrorService.EXTRA_DATA, data);
        startForegroundService(i);
        toast("Телефон экрани машинага узатилмоқда");
    }

    private void searchOnCar() {
        String q = query.getText().toString().trim();
        if (q.isEmpty()) return;
        CarDisplay d = CarDisplay.current();
        if (d == null) {
            toast("Аввал машина мониторида «Машина Экрани»ни очинг");
            return;
        }
        d.openWeb("https://m.youtube.com/results?search_query=" + Uri.encode(q));
        toast("Машина экранида очилди. Менюда «Давом этиш»ни босинг.");
    }

    // ------------------------------------------------------------ ёрдамчилар

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    private TextView header(String s) {
        TextView t = text(s, 18, Color.BLACK);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setPadding(0, dp(18), 0, dp(6));
        return t;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setMinHeight(dp(56));
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(l);
        return b;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
