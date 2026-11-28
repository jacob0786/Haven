package app.haven.health.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Simple line icons for the bottom navigation, drawn on a 24-unit grid. */
final class NavIcon extends View {
    static final int TODAY = 0, TRENDS = 1, SLEEP = 2, ACTIVITY = 3, LOG = 4;
    private final int kind;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();

    NavIcon(Context c, int kind, int color, boolean selected) {
        super(c);
        this.kind = kind;
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(selected ? 2.2f : 1.8f);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas cv) {
        float s = Math.min(getWidth(), getHeight()) / 24f;
        cv.save();
        cv.translate((getWidth() - 24 * s) / 2f, (getHeight() - 24 * s) / 2f);
        cv.scale(s, s);
        path.reset();
        switch (kind) {
            case TODAY: // ring with a progress arc
                r.set(4, 4, 20, 20);
                cv.drawArc(r, -90, 270, false, p);
                cv.drawCircle(12, 12, 2.2f, p);
                break;
            case TRENDS: // rising line over a baseline
                path.moveTo(3, 17); path.lineTo(9, 11); path.lineTo(13, 14); path.lineTo(21, 6);
                cv.drawPath(path, p);
                cv.drawLine(3, 21, 21, 21, p);
                break;
            case SLEEP: // crescent moon
                path.moveTo(15.5f, 3.5f);
                path.cubicTo(9, 4.5f, 6, 10, 7.5f, 14.5f);
                path.cubicTo(9, 19.5f, 15, 21.5f, 20, 18.5f);
                path.cubicTo(14.5f, 18, 11, 13.5f, 12, 9);
                path.cubicTo(12.5f, 6.5f, 13.7f, 4.8f, 15.5f, 3.5f);
                cv.drawPath(path, p);
                break;
            case ACTIVITY: // pulse line
                path.moveTo(2.5f, 12); path.lineTo(7, 12); path.lineTo(9.5f, 6); path.lineTo(13.5f, 18);
                path.lineTo(16, 12); path.lineTo(21.5f, 12);
                cv.drawPath(path, p);
                break;
            default: // LOG: rounded square with a plus
                r.set(4, 4, 20, 20);
                cv.drawRoundRect(r, 4, 4, p);
                cv.drawLine(12, 8.5f, 12, 15.5f, p);
                cv.drawLine(8.5f, 12, 15.5f, 12, p);
                break;
        }
        cv.restore();
    }
}
