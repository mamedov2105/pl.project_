import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;

public class Main {

    static class CorruptedDataException extends Exception {
        CorruptedDataException(String message) {
            super(message);
        }
    }

    private static final long MAX_RUN = 100_000_000L;
    private static final String DEFAULT_COMPRESSED = "compressed.txt";
    private static final String DEFAULT_RESTORED = "restored.txt";
    private static final String DEFAULT_STATS = "stats_output.txt";

    static boolean isLineBreak(char c) {
        return c == '\n' || c == '\r';
    }

    static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    static String escape(char c) {
        if (c == '\\' || isDigit(c)) return "\\" + c;
        return String.valueOf(c);
    }

    static String show(char c) {
        if (c == '\t') return "\\t";
        if (c < 32) return "code " + (int) c;
        return String.valueOf(c);
    }

    static String compress(String text) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        int n = text.length();
        while (i < n) {
            char c = text.charAt(i);
            if (isLineBreak(c)) {
                out.append(c);
                i++;
                continue;
            }
            int j = i;
            while (j < n && text.charAt(j) == c) j++;
            out.append(j - i).append(escape(c));
            i = j;
        }
        return out.toString();
    }

    static String decompress(String data) throws CorruptedDataException {
        StringBuilder out = new StringBuilder();
        int i = 0;
        int n = data.length();
        try {
            while (i < n) {
                char c = data.charAt(i);
                if (isLineBreak(c)) {
                    out.append(c);
                    i++;
                    continue;
                }
                if (!isDigit(c)) {
                    throw new CorruptedDataException("character '" + show(c) + "' at position "
                            + (i + 1) + " has no count before it.");
                }
                int start = i;
                long count = 0;
                while (i < n && isDigit(data.charAt(i))) {
                    count = count * 10 + (data.charAt(i) - '0');
                    if (count > MAX_RUN) {
                        throw new CorruptedDataException("count at position " + (start + 1) + " is too large.");
                    }
                    i++;
                }
                if (count == 0) {
                    throw new CorruptedDataException("count 0 at position " + (start + 1) + " is not allowed.");
                }
                if (i >= n || isLineBreak(data.charAt(i))) {
                    throw new CorruptedDataException("incomplete data: count " + count + " at position "
                            + (start + 1) + " has no character after it.");
                }
                char ch = data.charAt(i);
                if (ch == '\\') {
                    i++;
                    if (i >= n || isLineBreak(data.charAt(i))) {
                        throw new CorruptedDataException("incomplete escape sequence at position " + i + ".");
                    }
                    char e = data.charAt(i);
                    if (e != '\\' && !isDigit(e)) {
                        throw new CorruptedDataException("invalid escape '\\" + show(e) + "' at position "
                                + (i + 1) + ".");
                    }
                    ch = e;
                }
                i++;
                for (long k = 0; k < count; k++) out.append(ch);
            }
        } catch (OutOfMemoryError e) {
            throw new CorruptedDataException("compressed data is too large to restore.");
        }
        return out.toString();
    }

    static String buildReport(String inName, int originalSize, String outName, int compressedSize) {
        int saved = originalSize - compressedSize;
        double percent = originalSize == 0 ? 0.0 : saved * 100.0 / originalSize;
        String status = compressedSize > originalSize
                ? "WARNING - compression made the file bigger"
                : "SUCCESS";
        StringBuilder sb = new StringBuilder();
        sb.append("=== COMPRESSION REPORT ===\n");
        sb.append(String.format(Locale.US, "Input File:       %s (%d chars)%n", inName, originalSize));
        sb.append(String.format(Locale.US, "Output File:      %s (%d chars)%n", outName, compressedSize));
        sb.append(String.format(Locale.US, "Space Saved:      %d chars (%.2f%%)%n", saved, percent));
        sb.append(String.format(Locale.US, "Status:           %s%n", status));
        return sb.toString();
    }

    static String readText(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    static void writeText(Path path, String text) throws IOException {
        Files.write(path, text.getBytes(StandardCharsets.UTF_8));
    }

    static void runCompress(String[] args) throws IOException {
        Path in = Paths.get(args[1]);
        Path out = Paths.get(args.length > 2 ? args[2] : DEFAULT_COMPRESSED);
        Path stats = Paths.get(args.length > 3 ? args[3] : DEFAULT_STATS);

        String original = readText(in);
        String packed = compress(original);
        writeText(out, packed);

        String report = buildReport(in.getFileName().toString(), original.length(),
                out.getFileName().toString(), packed.length());
        writeText(stats, report);
        System.out.print(report);
    }

    static void runDecompress(String[] args) throws IOException {
        Path in = Paths.get(args[1]);
        Path out = Paths.get(args.length > 2 ? args[2] : DEFAULT_RESTORED);

        String packed = readText(in);
        try {
            String restored = decompress(packed);
            writeText(out, restored);
            System.out.println("Decompression SUCCESS: " + in.getFileName() + " -> " + out.getFileName()
                    + " (" + restored.length() + " chars)");
        } catch (CorruptedDataException e) {
            System.out.println("ERROR: corrupted compressed file - " + e.getMessage());
            System.out.println("Nothing was written.");
        }
    }

    static void runStdin() throws IOException {
        String original = new String(System.in.readAllBytes(), StandardCharsets.UTF_8);
        String packed = compress(original);
        System.out.println(packed);
        System.out.println();
        System.out.print(buildReport("stdin", original.length(), "stdout", packed.length()));
    }

    static void usage() {
        System.out.println("Usage:");
        System.out.println("  java Main compress   <raw_input.txt> [compressed.txt] [stats_output.txt]");
        System.out.println("  java Main decompress <compressed.txt> [restored.txt]");
        System.out.println("  java Main < input.txt        (compress text from standard input)");
    }

    public static void main(String[] args) {
        try {
            if (args.length == 0) {
                runStdin();
            } else if (args[0].equalsIgnoreCase("compress") && args.length >= 2) {
                runCompress(args);
            } else if (args[0].equalsIgnoreCase("decompress") && args.length >= 2) {
                runDecompress(args);
            } else {
                usage();
                System.exit(1);
            }
        } catch (IOException e) {
            System.out.println("ERROR: cannot read or write file - " + e.getMessage());
        }
    }
}