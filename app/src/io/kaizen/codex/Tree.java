package io.kaizen.codex;

import static java.nio.charset.StandardCharsets.UTF_8;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.json.JSONArray;

final class Tree {
  static {
    System.loadLibrary("review");
  }

  private static native boolean valid(byte[] path);

  private static native byte[] diff(byte[] before, byte[] after);

  private static final int LIMIT = 128 * 1024;
  private final ContentResolver resolver;
  final Uri root;
  final String title;

  Tree(ContentResolver r, Uri tree) throws IOException {
    resolver = r;
    root = tree;
    try (Cursor c =
        r.query(
            doc(DocumentsContract.getTreeDocumentId(tree)),
            new String[] {Document.COLUMN_DISPLAY_NAME},
            null,
            null,
            null)) {
      if (c == null || !c.moveToFirst())
        throw new IOException("Folder unavailable. Select it again.");
      title = c.getString(0);
    }
  }

  private Uri doc(String id) {
    return DocumentsContract.buildDocumentUriUsingTree(root, id);
  }

  private Cursor children(String id) throws IOException {
    Cursor c =
        resolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(root, id),
            new String[] {
              Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE
            },
            null,
            null,
            null);
    if (c == null) throw new IOException("Folder unavailable");
    return c;
  }

  private static boolean allowed(String s) {
    return valid(s.getBytes(UTF_8));
  }

  private String find(String path, boolean directory, boolean optional) throws IOException {
    String id = DocumentsContract.getTreeDocumentId(root);
    if (directory && (path.isEmpty() || path.equals("."))) return id;
    if (!allowed(path)) throw new IOException("Protected or invalid path");
    String[] names = path.split("/", -1);
    for (int i = 0; i < names.length; i++) {
      boolean last = i == names.length - 1;
      String found = null;
      try (Cursor c = children(id)) {
        while (c.moveToNext()) {
          if (!names[i].equals(c.getString(1))) continue;
          if (found != null) throw new IOException("Ambiguous file name");
          if ((!last || directory) != Document.MIME_TYPE_DIR.equals(c.getString(2)))
            throw new IOException("Wrong file type");
          found = c.getString(0);
        }
      }
      if (found == null) {
        if (last && optional) return null;
        throw new FileNotFoundException(path);
      }
      id = found;
    }
    return id;
  }

  String list(String path, int offset) throws IOException {
    if (offset < 0) throw new IOException("Invalid offset");
    JSONArray result = new JSONArray();
    int count = 0;
    try (Cursor c = children(find(path, true, false))) {
      while (c.moveToNext()) {
        String name = c.getString(1);
        if (name == null || name.contains("/") || !allowed(name)) continue;
        if (count++ < offset) continue;
        if (result.length() == 150)
          return Engine.obj("entries", result, "nextOffset", count - 1).toString();
        result.put(name + (Document.MIME_TYPE_DIR.equals(c.getString(2)) ? "/" : ""));
      }
    }
    return Engine.obj("entries", result).toString();
  }

  // Limit provider round trips, allocated text and output per tool call.
  String search(String path, String needle) throws Exception {
    if (needle.isEmpty() || needle.length() > 256)
      throw new IOException("Search for 1 to 256 characters");
    java.util.ArrayDeque<String[]> dirs = new java.util.ArrayDeque<>();
    dirs.add(
        new String[] {
          find(path, true, false), path.equals(".") || path.isEmpty() ? "" : path + "/"
        });
    JSONArray hits = new JSONArray();
    int visited = 0, read = 0;
    while (!dirs.isEmpty()) {
      String[] dir = dirs.removeFirst();
      try (Cursor c = children(dir[0])) {
        while (c.moveToNext()) {
          if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
          if (++visited > 500 || read >= 80 || hits.length() >= 40)
            return Engine.obj("matches", hits, "truncated", true).toString();
          String name = c.getString(1);
          if (name == null || name.contains("/") || !allowed(dir[1] + name)) continue;
          String rel = dir[1] + name;
          if (Document.MIME_TYPE_DIR.equals(c.getString(2))) {
            if (!name.equals("node_modules") && !name.equals("build") && !name.equals("target"))
              dirs.add(new String[] {c.getString(0), rel + "/"});
            continue;
          }
          read++;
          String content;
          try {
            content = new String(bytes(doc(c.getString(0))), UTF_8);
          } catch (IOException unsupported) {
            continue;
          }
          int line = 0;
          for (String part : content.split("\\n")) {
            line++;
            int offset = part.indexOf(needle);
            if (offset >= 0)
              hits.put(
                  Engine.obj(
                      "path",
                      rel,
                      "line",
                      line,
                      "excerpt",
                      part.substring(
                          Math.max(offset - 96, 0),
                          Math.min(part.length(), offset + needle.length() + 96))));
            if (hits.length() >= 40) break;
          }
        }
      }
    }
    return Engine.obj("matches", hits, "truncated", hits.length() >= 40).toString();
  }

  private byte[] bytes(Uri uri) throws IOException {
    try (InputStream in = resolver.openInputStream(uri);
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      if (in == null) throw new IOException("Cannot open document");
      byte[] chunk = new byte[8192];
      int n;
      while ((n = in.read(chunk)) != -1) {
        if (n + out.size() > LIMIT) throw new IOException("Text file exceeds 128 KiB");
        out.write(chunk, 0, n);
      }
      byte[] data = out.toByteArray();
      for (byte b : data) if (b == 0) throw new IOException("Binary file");
      UTF_8.newDecoder().decode(ByteBuffer.wrap(data));
      return data;
    }
  }

  String read(String path) throws IOException {
    return new String(bytes(doc(find(path, false, false))), UTF_8);
  }

  void createFolder(String name) throws IOException {
    if (name.contains("/") || !allowed(name)) throw new IOException("Choose a valid folder name");
    if (find(name, true, true) != null) throw new IOException("Folder already exists");
    Uri created =
        DocumentsContract.createDocument(
            resolver, doc(DocumentsContract.getTreeDocumentId(root)), Document.MIME_TYPE_DIR, name);
    if (created == null) throw new IOException("Folder could not be created");
  }

  private void write(Uri uri, byte[] data) throws IOException {
    try (OutputStream stream = resolver.openOutputStream(uri, "wt")) {
      if (stream == null) throw new IOException("Cannot open for writing");
      stream.write(data);
    }
    if (!Arrays.equals(bytes(uri), data)) throw new IOException("Provider could not verify write");
  }

  // Only keep recent reviews in RAM while this folder is open.
  private final java.util.ArrayDeque<Edit> recent = new java.util.ArrayDeque<>();
  private long historyBytes;

  synchronized java.util.List<Edit> changes() {
    return new java.util.ArrayList<>(recent);
  }

  private synchronized void remember(Edit edit) {
    recent.addFirst(edit);
    historyBytes += edit.size();
    while (recent.size() > 20 || (historyBytes > 4 * 1024 * 1024 && recent.size() > 1))
      historyBytes -= recent.removeLast().size();
  }

  final class Edit {
    long savedAt;

    int size() {
      return before.length + after.length + 2 * preview.length();
    }

    Edit reversal() throws IOException {
      if (id == null) throw new IOException("New files cannot be reverted here");
      Edit revert = new Edit(path, new String(before, UTF_8));
      if (!id.equals(revert.id) || !Arrays.equals(after, revert.before))
        throw new IOException(
            "This file has changed since the save. Open it to review the new version.");
      return revert;
    }

    final String path, id, preview;
    private final byte[] before, after;

    Edit(String path, String text) throws IOException {
      this.path = path;
      if (text.indexOf('\0') >= 0 || !UTF_8.newEncoder().canEncode(text))
        throw new IOException("Invalid text");
      after = text.getBytes(UTF_8);
      if (after.length > LIMIT) throw new IOException("Text exceeds 128 KiB");
      id = find(path, false, true);
      before = id == null ? new byte[0] : bytes(doc(id));
      preview = new String(diff(before, after), UTF_8);
    }

    void checkOriginal(String original) throws IOException {
      if (original == null && id != null) throw new IOException("That file already exists");
      if (original != null && (id == null || !Arrays.equals(before, original.getBytes(UTF_8))))
        throw new IOException("File changed while editing. Copy your changes and reopen it.");
    }

    void apply() throws IOException {
      String current = find(path, false, true);
      if (!java.util.Objects.equals(id, current)
          || id != null && !Arrays.equals(before, bytes(doc(id))))
        throw new IOException("File changed since review. Read it again.");
      Uri uri;
      if (id == null) {
        int slash = path.lastIndexOf('/');
        String parent = slash < 0 ? "" : path.substring(0, slash);
        String file = path.substring(slash + 1);
        int dot = file.lastIndexOf('.');
        String mime =
            dot < 1
                ? null
                : android.webkit.MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(
                        file.substring(dot + 1).toLowerCase(java.util.Locale.ROOT));
        uri =
            DocumentsContract.createDocument(
                resolver,
                doc(find(parent, true, false)),
                mime == null ? "application/octet-stream" : mime,
                file);
        if (uri == null) throw new IOException("Creation failed");
      } else uri = doc(id);
      try {
        if (!DocumentsContract.getDocumentId(uri).equals(find(path, false, false)))
          throw new IOException("Provider changed the name");
        write(uri, after);
        savedAt = System.currentTimeMillis();
        remember(this);
      } catch (Exception failure) {
        try {
          if (id != null) write(uri, before);
          else if (!DocumentsContract.deleteDocument(resolver, uri)) throw new IOException();
        } catch (Exception restore) {
          throw new IOException("Write and rollback failed. Check " + path + " before continuing.");
        }
        throw new IOException("Write failed, rolled back. " + Engine.message(failure));
      }
    }
  }
}
