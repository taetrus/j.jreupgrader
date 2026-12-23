package example.text;

import java.nio.charset.StandardCharsets;
import javax.xml.bind.DatatypeConverter;

public class TextCodec {

    public static String encode(String text) {
        return DatatypeConverter.printBase64Binary(text.getBytes(StandardCharsets.UTF_8));
    }

    public static String decode(String encoded) {
        return new String(DatatypeConverter.parseBase64Binary(encoded), StandardCharsets.UTF_8);
    }
}
