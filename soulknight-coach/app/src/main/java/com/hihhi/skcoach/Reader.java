package com.hihhi.skcoach;

import android.graphics.Bitmap;
import android.graphics.Rect;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/** 화면 속 글자를 폰 안에서 읽는다. 인터넷과 키가 필요 없다. */
final class Reader {
    private final TextRecognizer ocr = TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());

    /** skip: 우리가 띄운 창의 위치. 그 안의 글자는 버린다. 결과는 메인 스레드로 온다. */
    void read(Bitmap b, List<Rect> skip, BiConsumer<List<Guide.Line>, Exception> done) {
        ocr.process(InputImage.fromBitmap(b, 0))
            .addOnSuccessListener(t -> done.accept(lines(t, b, skip), null))
            .addOnFailureListener(e -> done.accept(null, e));
    }

    private static List<Guide.Line> lines(Text t, Bitmap b, List<Rect> skip) {
        List<Guide.Line> out = new ArrayList<>();
        for (Text.TextBlock block : t.getTextBlocks()) for (Text.Line l : block.getLines()) {
            Rect r = l.getBoundingBox();
            if (r == null || skip.stream().anyMatch(s -> s.contains(r.centerX(), r.centerY()))) continue;
            out.add(new Guide.Line(l.getText(), (float) r.left / b.getWidth(), (float) r.top / b.getHeight()));
        }
        return out;
    }

    void close() { ocr.close(); }
}
