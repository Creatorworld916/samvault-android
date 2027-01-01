package in.samvault.personal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

@android.annotation.SuppressLint("ViewConstructor") // Created programmatically.
final class VaultArtwork extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean dashboard;
    private final VaultTheme theme;
    private final Path lockFrame = new Path();
    private final Shader face;

    VaultArtwork(Context context, boolean dashboard, VaultTheme theme) {
        super(context);
        this.dashboard = dashboard;
        this.theme = theme;
        face = new LinearGradient(-35, -40, 43, 47,
                theme.accent, theme.accentEnd, Shader.TileMode.CLAMP);
        lockFrame.moveTo(0, -47);
        lockFrame.lineTo(35, -28);
        lockFrame.lineTo(35, 25);
        lockFrame.lineTo(0, 45);
        lockFrame.lineTo(-35, 25);
        lockFrame.lineTo(-35, -28);
        lockFrame.close();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        float unit = Math.min(density, getWidth() / 350f);
        canvas.save();
        canvas.translate(getWidth() * (dashboard ? 0.88f : 0.5f), getHeight() * 0.52f);
        canvas.scale(unit, unit);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1);
        paint.setColor(0x32ffffff);
        canvas.drawCircle(0, 0, 56, paint);
        canvas.drawCircle(0, 0, 73, paint);
        canvas.drawCircle(0, 0, 92, paint);
        canvas.drawLine(-103, 0, -64, 0, paint);
        canvas.drawLine(64, 0, 104, 0, paint);
        canvas.drawLine(0, -59, 0, -76, paint);
        canvas.drawLine(0, 59, 0, 76, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffffc985);
        canvas.drawCircle(-60, 43, 3, paint);
        paint.setColor(theme.accent);
        canvas.drawCircle(66, -30, 3, paint);
        paint.setShader(face);
        canvas.drawPath(lockFrame, paint);
        paint.setShader(null);

        paint.setColor(0xff163333);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3.5f);
        canvas.drawArc(-9, -20, 9, 0, 180, 180, false, paint);
        canvas.drawLine(-9, -10, -9, -3, paint);
        canvas.drawLine(9, -10, 9, -3, paint);
        canvas.drawRoundRect(-15, -4, 15, 18, 5, 5, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(0, 5, 2.5f, paint);
        canvas.drawRoundRect(-1, 6, 1, 12, 1, 1, paint);
        canvas.restore();
    }
}
