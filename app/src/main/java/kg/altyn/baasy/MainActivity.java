package kg.altyn.baasy;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final String GOLD_URL = "https://api.gold-api.com/price/XAU";
    private static final String FX_URL = "https://open.er-api.com/v6/latest/USD";
    private static final double GRAMS_PER_OZ = 31.1034768;
    private static final long REFRESH_MS = 60_000;
    private static final int MAX_POINTS = 3000;

    private static final int BG = Color.parseColor("#121212");
    private static final int CARD = Color.parseColor("#1E1E1E");
    private static final int GOLD = Color.parseColor("#FFC83D");
    private static final int GREEN = Color.parseColor("#3DDC84");
    private static final int RED = Color.parseColor("#FF5252");
    private static final int GREY = Color.parseColor("#9E9E9E");

    private TextView priceOz, arrow, changeLast, changeDay, gramUsd, gramKgs, gram585, kgsRateText, status;
    private ChartView chart;
    private final Button[] rangeBtns = new Button[3];
    private int range = 0; // 0 = 1 күн, 1 = 7 күн, 2 = баары

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;

    private final ArrayList<Long> times = new ArrayList<>();
    private final ArrayList<Double> prices = new ArrayList<>();
    private double kgsRate = 0;
    private long kgsFetchedAt = 0;
    private boolean loading = false;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            refresh();
            ui.postDelayed(this, REFRESH_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        prefs = getSharedPreferences("altyn", MODE_PRIVATE);
        loadHistory();
        kgsRate = Double.longBitsToDouble(prefs.getLong("kgs", Double.doubleToLongBits(0)));
        kgsFetchedAt = prefs.getLong("kgsAt", 0);
        setContentView(buildUi());
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.removeCallbacks(ticker);
        ui.post(ticker);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(ticker);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }

    // ---------------- UI ----------------

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView tv(float sizeSp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(16));
        l.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        l.setLayoutParams(lp);
        return l;
    }

    private LinearLayout row(String label, TextView value) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, dp(6), 0, dp(6));
        TextView l = tv(15, GREY, false);
        l.setText(label);
        r.addView(l, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        value.setGravity(Gravity.END);
        r.addView(value);
        return r;
    }

    private View buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(24));
        sv.addView(root);

        TextView title = tv(22, GOLD, true);
        title.setText("Алтын баасы");
        root.addView(title);
        TextView sub = tv(13, GREY, false);
        sub.setText("XAU · 1 трой унция (31.1 г) · USD");
        root.addView(sub);

        // Негизги баа
        LinearLayout main = card();
        LinearLayout priceRow = new LinearLayout(this);
        priceRow.setGravity(Gravity.CENTER_VERTICAL);
        priceOz = tv(38, Color.WHITE, true);
        priceOz.setText("—");
        arrow = tv(30, GREY, true);
        arrow.setPadding(dp(10), 0, 0, 0);
        priceRow.addView(priceOz);
        priceRow.addView(arrow);
        main.addView(priceRow);

        changeLast = tv(15, GREY, false);
        changeDay = tv(15, GREY, false);
        main.addView(row("Акыркы өзгөрүү", changeLast));
        main.addView(row("Бүгүн", changeDay));
        root.addView(main);

        // График
        LinearLayout chartCard = card();
        TextView ct = tv(15, Color.WHITE, true);
        ct.setText("График");
        chartCard.addView(ct);

        LinearLayout ranges = new LinearLayout(this);
        ranges.setPadding(0, dp(8), 0, dp(4));
        String[] names = {"1 күн", "7 күн", "Баары"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Button b = new Button(this);
            b.setText(names[i]);
            b.setAllCaps(false);
            b.setTextSize(13);
            b.setOnClickListener(v -> {
                range = idx;
                render();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1);
            lp.rightMargin = i < 2 ? dp(8) : 0;
            ranges.addView(b, lp);
            rangeBtns[i] = b;
        }
        chartCard.addView(ranges);

        chart = new ChartView(this);
        chartCard.addView(chart, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(220)));
        root.addView(chartCard);

        // Грамм боюнча
        LinearLayout gramCard = card();
        TextView gt = tv(15, Color.WHITE, true);
        gt.setText("1 грамм");
        gramCard.addView(gt);
        gramUsd = tv(15, Color.WHITE, false);
        gramKgs = tv(15, GOLD, true);
        gram585 = tv(15, Color.WHITE, false);
        kgsRateText = tv(15, GREY, false);
        gramCard.addView(row("999 сынама, USD", gramUsd));
        gramCard.addView(row("999 сынама, сом", gramKgs));
        gramCard.addView(row("585 сынама, сом", gram585));
        gramCard.addView(row("1 USD", kgsRateText));
        TextView note = tv(12, GREY, false);
        note.setText("Дүйнөлүк биржа баасы. Банктагы жана дүкөндөгү баа айырмаланышы мүмкүн.");
        note.setPadding(0, dp(6), 0, 0);
        gramCard.addView(note);
        root.addView(gramCard);

        // Жаңылоо
        Button refresh = new Button(this);
        refresh.setText("Жаңылоо");
        refresh.setAllCaps(false);
        refresh.setTextSize(16);
        refresh.setTextColor(Color.BLACK);
        GradientDrawable rb = new GradientDrawable();
        rb.setColor(GOLD);
        rb.setCornerRadius(dp(14));
        refresh.setBackground(rb);
        refresh.setOnClickListener(v -> refresh());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        rlp.topMargin = dp(16);
        root.addView(refresh, rlp);

        status = tv(12, GREY, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(10), 0, 0);
        root.addView(status);

        return sv;
    }

    // ---------------- Тармак ----------------

    private void refresh() {
        if (loading) return;
        loading = true;
        status.setText("Жүктөлүүдө…");
        final boolean needFx = kgsRate <= 0 || System.currentTimeMillis() - kgsFetchedAt > 3 * 3600_000L;
        io.execute(() -> {
            try {
                JSONObject g = new JSONObject(httpGet(GOLD_URL));
                final double price = g.getDouble("price");
                double fx = 0;
                if (needFx) {
                    try {
                        JSONObject f = new JSONObject(httpGet(FX_URL));
                        fx = f.getJSONObject("rates").getDouble("KGS");
                    } catch (Exception ignored) {
                        // Курс алынбаса, эскисин колдонобуз
                    }
                }
                final double newFx = fx;
                ui.post(() -> onData(price, newFx));
            } catch (Exception e) {
                ui.post(() -> {
                    loading = false;
                    status.setText("Байланыш жок. Интернетти текшериңиз — 1 мүнөттөн кийин кайра аракет кылынат.");
                });
            }
        });
    }

    private static String httpGet(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "AltynBaasy/1.0 (Android)");
        c.setRequestProperty("Accept", "application/json");
        try {
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }

    private void onData(double price, double fx) {
        loading = false;
        long now = System.currentTimeMillis();
        if (fx > 0) {
            kgsRate = fx;
            kgsFetchedAt = now;
            prefs.edit()
                    .putLong("kgs", Double.doubleToLongBits(fx))
                    .putLong("kgsAt", now)
                    .apply();
        }
        int n = prices.size();
        boolean changed = n == 0 || Math.abs(prices.get(n - 1) - price) > 1e-6;
        boolean stale = n == 0 || now - times.get(n - 1) > 5 * 60_000L;
        if (changed || stale) {
            times.add(now);
            prices.add(price);
            while (prices.size() > MAX_POINTS) {
                times.remove(0);
                prices.remove(0);
            }
            saveHistory();
        }
        status.setText("Жаңыланды: " + new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(now))
                + " · ар 1 мүнөт сайын автоматтык");
        render();
    }

    // ---------------- Көрсөтүү ----------------

    private void render() {
        int n = prices.size();
        for (int i = 0; i < 3; i++) {
            Button b = rangeBtns[i];
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(10));
            bg.setColor(i == range ? GOLD : Color.parseColor("#2A2A2A"));
            b.setBackground(bg);
            b.setTextColor(i == range ? Color.BLACK : Color.WHITE);
        }
        if (n == 0) {
            chart.setData(new long[0], new double[0]);
            return;
        }

        double p = prices.get(n - 1);
        priceOz.setText(String.format(Locale.US, "$%,.2f", p));

        // Акыркы башка баага салыштыруу
        double prev = p;
        for (int i = n - 2; i >= 0; i--) {
            if (Math.abs(prices.get(i) - p) > 1e-6) {
                prev = prices.get(i);
                break;
            }
        }
        setChange(changeLast, p - prev, prev);
        if (p > prev) {
            arrow.setText("▲");
            arrow.setTextColor(GREEN);
        } else if (p < prev) {
            arrow.setText("▼");
            arrow.setTextColor(RED);
        } else {
            arrow.setText("●");
            arrow.setTextColor(GREY);
        }

        // Бүгүнкү күндүн башталышына салыштыруу
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long dayStart = cal.getTimeInMillis();
        double open = p;
        for (int i = 0; i < n; i++) {
            if (times.get(i) >= dayStart) {
                open = i > 0 ? prices.get(i - 1) : prices.get(i);
                break;
            }
        }
        setChange(changeDay, p - open, open);

        double g = p / GRAMS_PER_OZ;
        gramUsd.setText(String.format(Locale.US, "$%,.2f", g));
        if (kgsRate > 0) {
            gramKgs.setText(String.format(Locale.US, "%,.0f сом", g * kgsRate));
            gram585.setText(String.format(Locale.US, "%,.0f сом", g * 0.585 * kgsRate));
            kgsRateText.setText(String.format(Locale.US, "%.2f сом", kgsRate));
        } else {
            gramKgs.setText("—");
            gram585.setText("—");
            kgsRateText.setText("—");
        }

        // График
        long from = range == 0 ? System.currentTimeMillis() - 24 * 3600_000L
                : range == 1 ? System.currentTimeMillis() - 7 * 24 * 3600_000L
                : Long.MIN_VALUE;
        int start = 0;
        while (start < n && times.get(start) < from) start++;
        int m = n - start;
        long[] t = new long[m];
        double[] v = new double[m];
        for (int i = 0; i < m; i++) {
            t[i] = times.get(start + i);
            v[i] = prices.get(start + i);
        }
        chart.setData(t, v);
    }

    private void setChange(TextView view, double diff, double base) {
        double pct = base > 0 ? diff / base * 100 : 0;
        if (Math.abs(diff) < 0.005) {
            view.setText("0.00 (0.00%)");
            view.setTextColor(GREY);
        } else {
            view.setText(String.format(Locale.US, "%s%,.2f$ (%s%.2f%%)",
                    diff > 0 ? "+" : "−", Math.abs(diff), diff > 0 ? "+" : "−", Math.abs(pct)));
            view.setTextColor(diff > 0 ? GREEN : RED);
        }
    }

    // ---------------- Тарых ----------------

    private void loadHistory() {
        String s = prefs.getString("hist", "");
        if (s.isEmpty()) return;
        for (String part : s.split(";")) {
            int k = part.indexOf(':');
            if (k <= 0) continue;
            try {
                times.add(Long.parseLong(part.substring(0, k)));
                prices.add(Double.parseDouble(part.substring(k + 1)));
            } catch (NumberFormatException ignored) {
            }
        }
    }

    private void saveHistory() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < prices.size(); i++) {
            if (i > 0) sb.append(';');
            sb.append(times.get(i)).append(':').append(String.format(Locale.US, "%.2f", prices.get(i)));
        }
        prefs.edit().putString("hist", sb.toString()).apply();
    }
}
