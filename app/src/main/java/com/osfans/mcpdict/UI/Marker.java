package com.osfans.mcpdict.UI;

import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;

import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.Util.FontUtil;

import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;

public class Marker extends org.osmdroid.views.overlay.Marker {
    TextPaint mIPAPaint;
    String mIPA;
    private boolean countLabel;
    private boolean dotOnly;
    int mSize;
    Drawable mIconDot, mIconName;
    float mBaseline;

    public void makeIcon() {
        int fontSize = getTextLabelFontSize();
        int color = getTextLabelForegroundColor();
        int subColor = getTextLabelBackgroundColor();

        mIPAPaint = new TextPaint();
        mIPAPaint.setColor(Color.BLACK);
        mIPAPaint.setTextSize(fontSize);
        mIPAPaint.setAntiAlias(true);
        mIPAPaint.setTextAlign(Paint.Align.CENTER);
        mIPAPaint.setTypeface(FontUtil.getIPATypeface());
        mBaseline = (int) (-mIPAPaint.ascent() + 0.5f);

        mIconName = TextDrawable.builder()
                .beginConfig()
                .withBorder(3)
                .fontSize(getTextLabelFontSize())
                .useFont(FontUtil.getDictTypeface())
                .wrapContent(true)
                .endConfig()
                .roundRect(5).build(getTitle(), color, subColor);

        int radius = fontSize / 2;
        int width = radius * 2;
        int height = radius * 2;
        final Bitmap imageDot = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        final Canvas cDot = new Canvas(imageDot);
        Paint p = new Paint();
        p.setColor(color);
//        p.setAlpha(0xB0);
        if (color == subColor) {
            // draw full circle
            cDot.drawCircle(width / 2f, height / 2f, radius, p);
        } else {
            // draw left half
            cDot.drawArc(width / 2f - radius, height / 2f - radius, width / 2f + radius, height / 2f + radius, 90, 180, true, p);
            // draw right half
            p.setColor(subColor);
            cDot.drawArc(width / 2f - radius, height / 2f - radius, width / 2f + radius, height / 2f + radius, 270, 180, true, p);
        }
        mIconDot = new BitmapDrawable(mResources, imageDot);
        setIcon(mIconDot);
        setAnchor(ANCHOR_CENTER, ANCHOR_CENTER);
    }

    public void setThematicColors(java.util.List<Integer> colors) {
        if(colors==null||colors.size()<2)return;
        int radius=Math.max(6,getTextLabelFontSize()/2),side=radius*2;
        android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(side,side,android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas=new android.graphics.Canvas(bitmap);android.graphics.Paint paint=new android.graphics.Paint(3);
        float sweep=360f/colors.size();for(int i=0;i<colors.size();i++){paint.setColor(colors.get(i));canvas.drawArc(0,0,side,side,i*sweep,sweep,true,paint);}
        mIconDot=new android.graphics.drawable.BitmapDrawable(mResources,bitmap);setIcon(mIconDot);
    }

    public Marker(MapView mapView, Cursor cursor, String yb, String js) {
        super(mapView);
        String label = cursor.getString(0);
        GeoPoint point = GeoPoint.fromInvertedDoubleString(cursor.getString(1), ',');
        setPosition(point);
        int size = cursor.getInt(2);
        String colors = cursor.getString(3);
        int color = DB.parseColor(colors, 0);
        int subColor = DB.parseColor(colors, 1);

        init(label, size, color, subColor, yb, js);
    }

    /**
     * 音典小工具比较地图使用。
     * coordinate 继续使用 info.经纬度 的“经度,纬度”格式。
     */
    public Marker(MapView mapView, String label, String coordinate, int size,
                  int color, int subColor, String yb, String js) {
        super(mapView);
        setPosition(GeoPoint.fromInvertedDoubleString(coordinate, ','));
        init(label, size, color, subColor, yb, js);
    }

    private void init(String label, int size, int color, int subColor,
                      String yb, String js) {
        setTitle(label);
        if (!TextUtils.isEmpty(js)) setSnippet(js);

        mIPA = TextUtils.isEmpty(yb)
                ? ""
                : yb.replaceAll("<.*?>", "");

        mSize = size;
        setTextLabelForegroundColor(color);
        setTextLabelBackgroundColor(subColor);

        int fontSize = getTextLabelFontSize() * 4 / 3;
        setTextLabelFontSize(fontSize);

        makeIcon();
    }

    /** Word maps display only an integer below the point at every zoom level. */
    public void setCountLabel(int count) {
        mIPA=Integer.toString(Math.max(0,count));
        countLabel=true;
    }

    /** Keep the dot at all zoom levels for a single headword's distribution. */
    void setDotOnly() {
        dotOnly = true;
        setIcon(mIconDot);
    }

    private boolean isIPAVisible(double d) {
        return d >= 11 - mSize * mSize / 7d;
    }

    public int getSize() {
        return mSize;
    }

    public void draw(final Canvas c, final MapView mapView, boolean shadow) {
        super.draw(c, mapView, shadow);
        if (dotOnly) return;
        Point p = this.mPositionPixels;  // already provisioned by Marker
        double level = mapView.getZoomLevelDouble();
        boolean visible = isIPAVisible(level);
        Drawable newIcon = visible ?  mIconName : mIconDot;
        if (newIcon != getIcon()) {
            setIcon(newIcon);
        }
        if (TextUtils.isEmpty(mIPA)) return;
        if (countLabel || isIPAVisible(level + 1.5)) {
            c.drawText(mIPA, p.x, p.y + getTextLabelFontSize() + mBaseline / 2, mIPAPaint);
        }
    }
}
