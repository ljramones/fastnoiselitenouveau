package com.cognitivedynamics.noisegen.io;

/**
 * [EXT] Thrown when JSON cannot be read as noise settings or a noise graph.
 *
 * <p>The message always says where the problem is: a JSON path such as
 * {@code $.node.source.octaves} for content errors (unknown types, missing or unknown fields,
 * wrong value types, invalid parameter values), and the character offset into the input for
 * syntax errors and, when known, for content errors too.
 */
public final class JsonFormatException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    private final String path;
    private final int offset;

    JsonFormatException(String path, int offset, String detail, Throwable cause) {
        super(describe(path, offset, detail), cause);
        this.path = path;
        this.offset = offset;
    }

    JsonFormatException(String path, int offset, String detail) {
        this(path, offset, detail, null);
    }

    private static String describe(String path, int offset, String detail) {
        StringBuilder sb = new StringBuilder();
        if (path != null) {
            sb.append("at ").append(path);
            if (offset >= 0) sb.append(" (offset ").append(offset).append(')');
        } else if (offset >= 0) {
            sb.append("at offset ").append(offset);
        }
        if (!sb.isEmpty()) sb.append(": ");
        return sb.append(detail).toString();
    }

    /**
     * Get the JSON path of the offending value, such as {@code $.node.source.octaves}.
     *
     * @return the path, or {@code null} for a syntax error
     */
    public String getPath() {
        return path;
    }

    /**
     * Get the character offset of the problem in the input.
     *
     * @return the zero-based offset, or -1 if unknown
     */
    public int getOffset() {
        return offset;
    }
}
