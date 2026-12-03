package me.champdev.weblock;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Arrays;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

public class UnpngTest {

    private static byte[] fixture(String name) throws Exception {
        try (InputStream in = UnpngTest.class.getResourceAsStream("/fixtures/" + name)) {
            if (in == null) throw new AssertionError("Missing fixture: " + name);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) != -1; ) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    @Test
    public void unwrapsPixelAndNotePngFixturesIntoExactTs() throws Exception {
        byte[] png = fixture("wrapped.png");
        byte[] notesPng = fixture("wrapped-notes.png");
        byte[] ts = fixture("wrapped.ts");

        assertArrayEquals(ts, Unpng.unwrap(png));
        assertArrayEquals(ts, Unpng.unwrap(notesPng));
        assertNull(Unpng.unwrap(ts));

        byte[] cut = Arrays.copyOf(png, png.length - 40);
        try {
            assertNull(Unpng.unwrap(cut));
        } catch (java.io.IOException expected) {
        }
    }
}
