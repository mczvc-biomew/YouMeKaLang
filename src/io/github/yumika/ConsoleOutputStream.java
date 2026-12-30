package io.github.yumika;

import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Thread-safe UTF-8 OutputStream that forwards decoded text to a Console or
 * JTextArea on the Swing event-dispatch thread.
 *
 * The decoder keeps incomplete multibyte UTF-8 sequences between write calls,
 * so non-ASCII output is not corrupted when PrintStream splits byte writes.
 */
public class ConsoleOutputStream extends OutputStream {
  private static final int INITIAL_BUFFER_SIZE = 4096;

  private final Consumer<String> sink;
  private final CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
      .onMalformedInput(CodingErrorAction.REPLACE)
      .onUnmappableCharacter(CodingErrorAction.REPLACE);
  private ByteBuffer pending = ByteBuffer.allocate(INITIAL_BUFFER_SIZE);
  private boolean closed;

  /** Creates an output stream that writes to the supplied Console window. */
  public ConsoleOutputStream(Console console) {
    Objects.requireNonNull(console, "console");
    this.sink = console::appendOutput;
  }

  /** Creates an output stream that writes to a text area. */
  public ConsoleOutputStream(JTextArea textArea) {
    Objects.requireNonNull(textArea, "textArea");
    this.sink = text -> {
      Runnable append = () -> {
        textArea.append(text);
        textArea.setCaretPosition(textArea.getDocument().getLength());
      };
      if (SwingUtilities.isEventDispatchThread()) append.run();
      else SwingUtilities.invokeLater(append);
    };
  }

  @Override
  public synchronized void write(int value) throws IOException {
    ensureOpen();
    if (!pending.hasRemaining()) decodeAvailable(false);
    if (!pending.hasRemaining()) growPendingBuffer();
    pending.put((byte) value);
    decodeAvailable(false);
  }

  @Override
  public synchronized void write(byte[] bytes, int offset, int length) throws IOException {
    Objects.requireNonNull(bytes, "bytes");
    if (offset < 0 || length < 0 || length > bytes.length - offset) {
      throw new IndexOutOfBoundsException();
    }
    ensureOpen();

    int end = offset + length;
    while (offset < end) {
      if (!pending.hasRemaining()) decodeAvailable(false);
      if (!pending.hasRemaining()) growPendingBuffer();
      int count = Math.min(pending.remaining(), end - offset);
      pending.put(bytes, offset, count);
      offset += count;
      decodeAvailable(false);
    }
  }

  @Override
  public synchronized void flush() throws IOException {
    ensureOpen();
    decodeAvailable(false);
  }

  @Override
  public synchronized void close() throws IOException {
    if (closed) return;
    decodeAvailable(true);
    CharBuffer output = CharBuffer.allocate(1024);
    while (true) {
      output.clear();
      CoderResult result = decoder.flush(output);
      emit(output);
      if (!result.isOverflow()) break;
    }
    closed = true;
  }

  private void decodeAvailable(boolean endOfInput) throws IOException {
    pending.flip();
    CharBuffer output = CharBuffer.allocate(Math.max(256, pending.remaining() * 2 + 8));
    try {
      while (true) {
        output.clear();
        CoderResult result = decoder.decode(pending, output, endOfInput);
        emit(output);
        if (result.isError()) result.throwException();
        if (!result.isOverflow()) break;
      }
    } finally {
      pending.compact();
    }
  }

  private void emit(CharBuffer output) {
    output.flip();
    if (output.hasRemaining()) sink.accept(output.toString());
  }

  private void growPendingBuffer() {
    ByteBuffer larger = ByteBuffer.allocate(Math.max(pending.capacity() * 2, INITIAL_BUFFER_SIZE));
    pending.flip();
    larger.put(pending);
    pending = larger;
  }

  private void ensureOpen() throws IOException {
    if (closed) throw new IOException("ConsoleOutputStream is closed");
  }
}
