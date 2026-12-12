package com.rawnaq.anime;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** يحوّل صورة الغلاف لـ data URL صغير يظهر جوه الواجهة. */
public class ImageUtil {

    public static String dataUrl(Context ctx, String uriStr, int targetW) {
        if (uriStr == null || uriStr.isEmpty()) return "";
        try {
            Uri uri = Uri.parse(uriStr);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream in = ctx.getContentResolver().openInputStream(uri);
            if (in == null) return "";
            BitmapFactory.decodeStream(in, null, o);
            in.close();
            if (o.outWidth <= 0) return "";
            int sample = 1;
            while (o.outWidth / (sample * 2) >= targetW) sample *= 2;

            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            InputStream in2 = ctx.getContentResolver().openInputStream(uri);
            if (in2 == null) return "";
            Bitmap bm = BitmapFactory.decodeStream(in2, null, o2);
            in2.close();
            if (bm == null) return "";
            if (bm.getWidth() > targetW) {
                int h = Math.max(1, bm.getHeight() * targetW / bm.getWidth());
                Bitmap sc = Bitmap.createScaledBitmap(bm, targetW, h, true);
                if (sc != bm) bm.recycle();
                bm = sc;
            }
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            bm.compress(Bitmap.CompressFormat.JPEG, 84, bo);
            bm.recycle();
            return "data:image/jpeg;base64," + Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) {
            return "";
        } catch (OutOfMemoryError e) {
            return "";
        }
    }
}
