package sa.urtv.doctor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.nio.charset.StandardCharsets;

import sa.urtv.doctor.core.Qr;

/** draws one QR code, black on white with its quiet zone */
final class QrView extends View {
    private final Qr qr;
    private final Paint p = new Paint();

    QrView(Context c, String text) {
        super(c);
        qr = Qr.encode(text.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    protected void onDraw(Canvas cv) {
        cv.drawColor(0xFFFFFFFF);
        if (qr == null) return;
        int n = qr.size + 8;
        float cell = Math.min(getWidth(), getHeight()) / (float) n;
        p.setColor(0xFF000000);
        for (int y = 0; y < qr.size; y++) {
            for (int x = 0; x < qr.size; x++) {
                if (qr.get(x, y)) cv.drawRect((x + 4) * cell, (y + 4) * cell, (x + 5) * cell, (y + 5) * cell, p);
            }
        }
    }
}
