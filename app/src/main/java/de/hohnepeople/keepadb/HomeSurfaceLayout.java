package de.hohnepeople.keepadb;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Paint the raised surfaces behind Home's native controls. The padded column owns the space
 * around the shortcuts, so even the outermost shadows fit without unclipping button content.
 */
public final class HomeSurfaceLayout extends LinearLayout {
    private final List<Face> faces = new ArrayList<>();
    private final Rect rect = new Rect();
    private final RectF area = new RectF();
    private int count;
    private final float dp = getResources().getDisplayMetrics().density;
    private final int top = getContext().getColor(R.color.ui_panel_top);
    private final int bottom = getContext().getColor(R.color.ui_panel_bottom);
    private final int shine = getContext().getColor(R.color.home_glint);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);

    public HomeSurfaceLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        // A separate solid paint keeps the face gradient out of the translucent shadow.
        shadow.setColor(context.getColor(R.color.ui_base));
        shadow.setShadowLayer(2.5f * dp, 0, 2 * dp, context.getColor(R.color.home_shadow));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        count = 0;
        addFace(findViewById(R.id.main_task_areas_panel), false);
        addFace(findViewById(R.id.home_webhook), false);
        ViewGroup shortcuts = findViewById(R.id.home_shortcuts);
        if (shortcuts.getChildAt(0) instanceof LinearLayout line) {
            for (int i = 0; i < line.getChildCount(); i++) {
                View tile = line.getChildAt(i);
                if (tile.getTag() instanceof HomeShortcut) addFace(tile, true);
            }
        }
        // Layout can keep its size while the number of shortcuts changes.
        if (count < faces.size()) {
            faces.subList(count, faces.size()).clear();
            invalidate();
        }
    }

    private void addFace(View view, boolean tile) {
        if (view.getVisibility() != VISIBLE || view.getWidth() == 0 || view.getHeight() == 0) return;
        view.getDrawingRect(rect);
        offsetDescendantRectToMyCoords(view, rect);
        area.set(rect);
        float radius = getResources().getDimension(tile ? R.dimen.radius_control : R.dimen.radius_panel);
        int index = count++;
        if (index < faces.size()) {
            Face face = faces.get(index);
            if (face.radius == radius && face.bounds.equals(area)) return;
            faces.set(index, new Face(new RectF(rect), radius, tile));
        } else {
            faces.add(new Face(new RectF(rect), radius, tile));
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        for (int i = 0; i < faces.size(); i++) faces.get(i).draw(canvas);
    }

    private final class Face {
        final RectF bounds;
        final RectF rim;
        final float radius;
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);

        Face(RectF bounds, float radius, boolean tile) {
            this.bounds = bounds;
            this.radius = radius;
            // Project the whole rectangle onto the light direction, including very wide panels.
            double tilt = Math.toRadians(tile ? 16 : 14);
            float dx = (float) Math.sin(tilt);
            float dy = (float) Math.cos(tilt);
            float span = bounds.width() * dx + bounds.height() * dy;
            float x = bounds.centerX() - dx * span / 2;
            float y = bounds.centerY() - dy * span / 2;
            float length = tile ? span : span * .96f;
            fill.setShader(new LinearGradient(x, y, x + dx * length, y + dy * length,
                    top, bottom, Shader.TileMode.CLAMP));

            rim = new RectF(bounds);
            rim.inset(dp / 2, dp / 2);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(dp);
            edge.setShader(new LinearGradient(0, bounds.top, 0, bounds.top + radius * 1.5f,
                    shine, 0x00ffffff, Shader.TileMode.CLAMP));
        }

        void draw(Canvas canvas) {
            canvas.drawRoundRect(bounds, radius, radius, shadow);
            canvas.drawRoundRect(bounds, radius, radius, fill);
            canvas.drawRoundRect(rim, radius - dp / 2, radius - dp / 2, edge);
        }
    }
}
