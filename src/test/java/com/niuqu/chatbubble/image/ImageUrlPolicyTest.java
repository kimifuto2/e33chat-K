package com.niuqu.chatbubble.image;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class ImageUrlPolicyTest {
    @Test
    void acceptsPublicHttpUrls() {
        assertTrue(ImageUrlPolicy.isUsableHttpUrl("https://example.com/a.png"));
        assertTrue(ImageUrlPolicy.isUsableHttpUrl("http://example.com:8080/a.png?x=1"));
    }

    @Test
    void rejectsLocalAndPrivateAddresses() {
        assertFalse(ImageUrlPolicy.isUsableHttpUrl("http://127.0.0.1/a.png"));
        assertFalse(ImageUrlPolicy.isUsableHttpUrl("http://localhost/a.png"));
        assertFalse(ImageUrlPolicy.isUsableHttpUrl("http://169.254.169.254/latest/meta-data"));
        assertFalse(ImageUrlPolicy.isUsableHttpUrl("http://10.0.0.1/a.png"));
        assertFalse(ImageUrlPolicy.isUsableHttpUrl("http://192.168.1.1/a.png"));
        assertFalse(ImageUrlPolicy.isUsableHttpUrl("http://172.16.0.1/a.png"));
        assertFalse(ImageUrlPolicy.isUsableHttpUrl("http://[::1]/a.png"));
        assertFalse(ImageUrlPolicy.isUsableHttpUrl("file:///etc/passwd"));
    }

    @Test
    void manyTinyChunksAreRejected() throws Exception {
        java.io.ByteArrayOutputStream wire = new java.io.ByteArrayOutputStream();
        for (int i = 0; i < 70_000; i++) wire.write("1\r\nX\r\n".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        wire.write("0\r\n\r\n".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        assertThrows(IOException.class, () -> ImageUrlPolicy.readChunked(
            new ByteArrayInputStream(wire.toByteArray()), 1024 * 1024));
    }

    @Test
    void tooMuchChunkMetadataIsRejected() throws Exception {
        java.io.ByteArrayOutputStream wire = new java.io.ByteArrayOutputStream();
        String ext = "x".repeat(4000);
        for (int i = 0; i < 300; i++) {
            wire.write(("1;" + ext + "\r\nX\r\n").getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        }
        wire.write("0\r\n\r\n".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        assertThrows(IOException.class, () -> ImageUrlPolicy.readChunked(
            new ByteArrayInputStream(wire.toByteArray()), 1024 * 1024));
    }

    @Test
    void boundedReadStopsOversizedBodies() throws Exception {
        byte[] exact = new byte[16];
        assertArrayEquals(exact, ImageUrlPolicy.readBounded(new ByteArrayInputStream(exact), 16));
        assertThrows(IOException.class,
            () -> ImageUrlPolicy.readBounded(new ByteArrayInputStream(new byte[17]), 16));
        assertThrows(IOException.class,
            () -> ImageUrlPolicy.readBounded(new ByteArrayInputStream(new byte[0]), 16));
    }
}
