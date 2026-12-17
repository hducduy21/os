package com.orivo.OS.service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Test helper that builds small PNG signature images.
 *
 * @author Claude Code
 */
final class SignatureImageTestPng {

    private SignatureImageTestPng() {
    }

    /** A 10x10 white PNG with one black line. */
    static byte[] drawn() {
        BufferedImage image = blank(10, 10, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < 10; x++) {
            image.setRGB(x, 5, 0xFF000000);
        }
        return encode(image);
    }

    static BufferedImage blank(int w, int h, int type) {
        BufferedImage image = new BufferedImage(w, h, type);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                image.setRGB(x, y, 0xFFFFFFFF);
            }
        }
        return image;
    }

    static byte[] encode(BufferedImage image) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
