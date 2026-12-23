import example.text.TextCodec;

/**
 * Calls the edited TextCodec from outside its package. The expected text comes from the original class on Java 8.
 * The last line of main is the proof of success, because code in TextCodec can end the program with exit code 0.
 */
public class Check {

    public static void main(String[] args) {
        String text = "Gr\u00fc\u00dfe aus Java 8: this text is longer than 57 bytes, "
                + "so an encoder that breaks lines gives a different result.";
        String encoded = "R3LDvMOfZSBhdXMgSmF2YSA4OiB0aGlzIHRleHQgaXMgbG9uZ2VyIHRoYW4gNTcgYnl0ZXMs"
                + "IHNvIGFuIGVuY29kZXIgdGhhdCBicmVha3MgbGluZXMgZ2l2ZXMgYSBkaWZmZXJlbnQgcmVzdWx0Lg==";
        if (!TextCodec.encode(text).equals(encoded) || !TextCodec.decode(encoded).equals(text)) {
            throw new AssertionError("The result differs from Java 8");
        }
        System.out.println("Same result as on Java 8");
    }
}
