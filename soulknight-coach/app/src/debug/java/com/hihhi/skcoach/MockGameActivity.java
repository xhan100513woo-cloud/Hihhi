package com.hihhi.skcoach;

import android.app.Activity;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.widget.ImageView;

public class MockGameActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ImageView v = new ImageView(this);
        v.setScaleType(ImageView.ScaleType.FIT_XY);
        v.setImageBitmap(BitmapFactory.decodeFile(getFilesDir() + "/mock.png"));
        setContentView(v);
    }
}
