package kg.altyn.baasy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Сакталган баалардын жөнөкөй сызыктуу графиги. */
public class ChartView extends View {

    private long[] ts = new long[0];
    private double[] ps = new double[0];

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;

    public ChartView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2.5f * d);
        line.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
        text.setColor(Color.parseColor("#9E9E9E"));
        text.setTextSize(11 * d);
        grid.setColor(Color.parseColor("#2A2A2A"));
        grid.setStrokeWidth(1 * d);
        dot.setStyle(Paint.Style.FILL);
    }

    public void setData(long[] t, double[] p) {
        ts = t;
        ps = p;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth();
        int h = getHeight();
        int n = ps.length;

        if (n < 2) {
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText("Маалымат топтолууда…", w / 2f, h / 2f, text);
            c.drawText("Тиркеме ачык турганда ар мүнөт сакталат", w / 2f, h / 2f + 16 * d, text);
            return;
        }

        double min = ps[0], max = ps[0];
        for (double v : ps) {
            if (v < min) min = v;
            if (v > max) max = v;
        }
        if (max - min < 0.01) {
            max += 1;
            min -= 1;
        }

        float left = 8 * d, right = w - 8 * d, top = 22 * d, bottom = h - 22 * d;
        long t0 = ts[0];
        long span = Math.max(1, ts[n - 1] - t0);

        boolean up = ps[n - 1] >= ps[0];
        int color = up ? Color.parseColor("#3DDC84") : Color.parseColor("#FF5252");
        line.setColor(color);
        dot.setColor(color);

        // тор сызыктары
        for (int i = 0; i <= 3; i++) {
            float y = top + (bottom - top) * i / 3f;
            c.drawLine(left, y, right, y, grid);
        }

        Path path = new Path();
        Path area = new Path();
        float lastX = left, lastY = bottom;
        for (int i = 0; i < n; i++) {
            float x = left + (float) ((ts[i] - t0) / (double) span) * (right - left);
            float y = bottom - (float) ((ps[i] - min) / (max - min)) * (bottom - top);
            if (i == 0) {
                path.moveTo(x, y);
                area.moveTo(x, bottom);
                area.lineTo(x, y);
            } else {
                path.lineTo(x, y);
                area.lineTo(x, y);
            }
            lastX = x;
            lastY = y;
        }
        area.lineTo(lastX, bottom);
        area.close();

        fill.setShader(new LinearGradient(0, top, 0, bottom,
                (color & 0x00FFFFFF) | 0x55000000, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawPath(area, fill);
        c.drawPath(path, line);
        c.drawCircle(lastX, lastY, 4 * d, dot);

        // жазуулар
        text.setTextAlign(Paint.Align.LEFT);
        c.drawText(String.format(Locale.US, "max $%,.2f", max), left, top - 6 * d, text);
        c.drawText(String.format(Locale.US, "min $%,.2f", min), left, bottom + 15 * d, text);

        SimpleDateFormat f = span > 36L * 3600 * 1000
                ? new SimpleDateFormat("dd.MM HH:mm", Locale.US)
                : new SimpleDateFormat("HH:mm", Locale.US);
        text.setTextAlign(Paint.Align.RIGHT);
        c.drawText(f.format(new Date(t0)) + " – " + f.format(new Date(ts[n - 1])),
                right, bottom + 15 * d, text);
    }
}
