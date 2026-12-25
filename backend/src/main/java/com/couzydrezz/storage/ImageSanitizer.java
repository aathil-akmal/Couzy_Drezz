package com.couzydrezz.storage;

import com.couzydrezz.common.exception.ApiException;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Detects the real image type from magic bytes and strips metadata before the
 * bytes reach storage (Sections 7.11, 10.6, 12.6). Client filenames and
 * Content-Type headers are never trusted.
 */
@Component
public class ImageSanitizer {

    public static final long MAX_BYTES = 5L * 1024L * 1024L;
    private static final byte[] PNG_SIGNATURE = {
        (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    public record SanitizedImage(byte[] bytes, String extension, String contentType) {}

    public SanitizedImage sanitize(byte[] raw) {
        if (raw == null || raw.length == 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_FAILED",
                    "Validation failed",
                    "The uploaded file is empty.");
        }
        if (raw.length > MAX_BYTES) {
            throw tooLarge();
        }
        if (isJpeg(raw)) {
            return new SanitizedImage(stripJpeg(raw), "jpg", MediaTypes.JPEG);
        }
        if (isPng(raw)) {
            return new SanitizedImage(stripPng(raw), "png", MediaTypes.PNG);
        }
        if (isWebp(raw)) {
            return new SanitizedImage(stripWebp(raw), "webp", MediaTypes.WEBP);
        }
        throw unsupported();
    }

    public static ApiException tooLarge() {
        return new ApiException(
                HttpStatus.PAYLOAD_TOO_LARGE,
                "FILE_TOO_LARGE",
                "File too large",
                "Images must be 5 MB or smaller.");
    }

    public static ApiException unsupported() {
        return new ApiException(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "UNSUPPORTED_MEDIA_TYPE",
                "Unsupported media type",
                "Only JPEG, PNG and WebP images are accepted.");
    }

    private static boolean isPng(byte[] raw) {
        return raw.length >= PNG_SIGNATURE.length
                && Arrays.equals(Arrays.copyOf(raw, PNG_SIGNATURE.length), PNG_SIGNATURE);
    }

    private static boolean isJpeg(byte[] raw) {
        return raw.length >= 4
                && (raw[0] & 0xFF) == 0xFF
                && (raw[1] & 0xFF) == 0xD8
                && (raw[2] & 0xFF) == 0xFF;
    }

    private static boolean isWebp(byte[] raw) {
        return raw.length >= 12
                && ascii(raw, 0, 4).equals("RIFF")
                && ascii(raw, 8, 4).equals("WEBP");
    }

    // --- PNG: keep only critical chunks plus tRNS ---

    private static byte[] stripPng(byte[] raw) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(raw.length);
        out.write(raw, 0, PNG_SIGNATURE.length);
        int pos = PNG_SIGNATURE.length;
        boolean sawIhdr = false;
        boolean sawIend = false;
        while (pos + 12 <= raw.length) {
            long length = readUInt32BigEndian(raw, pos);
            if (length > raw.length - pos - 12) {
                throw unsupported();
            }
            int chunkLength = (int) length;
            String type = ascii(raw, pos + 4, 4);
            int chunkEnd = pos + 12 + chunkLength;
            boolean critical = Character.isUpperCase(type.charAt(0));
            boolean keep = critical || "tRNS".equals(type);
            if ("IHDR".equals(type)) {
                sawIhdr = true;
                if (chunkLength != 13) {
                    throw unsupported();
                }
            }
            if ("IEND".equals(type)) {
                sawIend = true;
                if (chunkLength != 0) {
                    throw unsupported();
                }
            }
            if (keep) {
                out.write(raw, pos, 12 + chunkLength);
            }
            pos = chunkEnd;
            if (sawIend) {
                break;
            }
        }
        if (!sawIhdr || !sawIend) {
            throw unsupported();
        }
        return out.toByteArray();
    }

    // --- JPEG: drop APPn (EXIF/ICC/XMP/comments) before the scan data ---

    private static byte[] stripJpeg(byte[] raw) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(raw.length);
        out.write(0xFF);
        out.write(0xD8);
        int pos = 2;
        boolean sawFrame = false;
        boolean sawScan = false;
        while (pos + 2 <= raw.length) {
            if ((raw[pos] & 0xFF) != 0xFF) {
                throw unsupported();
            }
            while (pos < raw.length && (raw[pos] & 0xFF) == 0xFF) {
                pos++;
            }
            if (pos >= raw.length) {
                throw unsupported();
            }
            int marker = raw[pos] & 0xFF;
            pos++;
            if (marker == 0xD9) {
                out.write(0xFF);
                out.write(0xD9);
                break;
            }
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                out.write(0xFF);
                out.write(marker);
                continue;
            }
            if (pos + 2 > raw.length) {
                throw unsupported();
            }
            int segmentLength = ((raw[pos] & 0xFF) << 8) | (raw[pos + 1] & 0xFF);
            if (segmentLength < 2 || pos + segmentLength > raw.length) {
                throw unsupported();
            }
            if (marker == 0xDA) {
                out.write(0xFF);
                out.write(marker);
                out.write(raw, pos, raw.length - pos);
                sawScan = true;
                break;
            }
            if (marker >= 0xC0 && marker <= 0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
                sawFrame = true;
            }
            boolean metadata = (marker >= 0xE0 && marker <= 0xEF) || marker == 0xFE;
            if (!metadata) {
                out.write(0xFF);
                out.write(marker);
                out.write(raw, pos, segmentLength);
            }
            pos += segmentLength;
        }
        if (!sawFrame || !sawScan) {
            throw unsupported();
        }
        return out.toByteArray();
    }

    // --- WebP: keep image/alpha/animation chunks, drop EXIF and XMP ---

    private static byte[] stripWebp(byte[] raw) {
        long riffSize = readUInt32LittleEndian(raw, 4);
        if (riffSize < 12 || riffSize + 8 > raw.length) {
            throw unsupported();
        }
        ByteArrayOutputStream chunks = new ByteArrayOutputStream(raw.length);
        int pos = 12;
        boolean sawImage = false;
        int limit = (int) Math.min(raw.length, riffSize + 8);
        while (pos + 8 <= limit) {
            String fourcc = ascii(raw, pos, 4);
            long sizeLong = readUInt32LittleEndian(raw, pos + 4);
            if (sizeLong > limit - pos - 8) {
                throw unsupported();
            }
            int size = (int) sizeLong;
            int dataStart = pos + 8;
            int next = dataStart + size + (size % 2);
            if (next > raw.length) {
                throw unsupported();
            }
            boolean keep = switch (fourcc) {
                case "VP8 ", "VP8L", "ALPH", "ANIM", "ANMF", "ICCP" -> true;
                case "VP8X" -> true;
                default -> false;
            };
            if (fourcc.equals("VP8 ") || fourcc.equals("VP8L") || fourcc.equals("ANMF")) {
                sawImage = true;
            }
            if (keep) {
                chunks.write(fourcc.getBytes(StandardCharsets.US_ASCII), 0, 4);
                writeUInt32LittleEndian(chunks, size);
                if (fourcc.equals("VP8X") && size >= 1) {
                    byte[] data = Arrays.copyOfRange(raw, dataStart, dataStart + size);
                    data[0] = (byte) (data[0] & ~(0x08 | 0x04));
                    chunks.write(data, 0, data.length);
                } else {
                    chunks.write(raw, dataStart, size);
                }
                if (size % 2 == 1) {
                    chunks.write(0);
                }
            }
            pos = next;
        }
        if (!sawImage) {
            throw unsupported();
        }
        byte[] body = chunks.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream(body.length + 12);
        out.write('R');
        out.write('I');
        out.write('F');
        out.write('F');
        writeUInt32LittleEndian(out, body.length + 4);
        out.write('W');
        out.write('E');
        out.write('B');
        out.write('P');
        out.write(body, 0, body.length);
        return out.toByteArray();
    }

    private static long readUInt32BigEndian(byte[] raw, int offset) {
        if (offset + 4 > raw.length) {
            throw unsupported();
        }
        return ((long) (raw[offset] & 0xFF) << 24)
                | ((long) (raw[offset + 1] & 0xFF) << 16)
                | ((long) (raw[offset + 2] & 0xFF) << 8)
                | (raw[offset + 3] & 0xFFL);
    }

    private static long readUInt32LittleEndian(byte[] raw, int offset) {
        if (offset + 4 > raw.length) {
            throw unsupported();
        }
        return (raw[offset] & 0xFFL)
                | ((long) (raw[offset + 1] & 0xFF) << 8)
                | ((long) (raw[offset + 2] & 0xFF) << 16)
                | ((long) (raw[offset + 3] & 0xFF) << 24);
    }

    private static void writeUInt32LittleEndian(ByteArrayOutputStream out, int value) {
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
        out.write((value >> 16) & 0xFF);
        out.write((value >> 24) & 0xFF);
    }

    private static String ascii(byte[] raw, int offset, int length) {
        return new String(raw, offset, length, StandardCharsets.US_ASCII);
    }
}
