package app.yomi.test;

import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Original fixtures generated on the CI emulator, served through Android's real SAF.
 *
 * <p>This provider lives in the test APK, whose package is a separate process from
 * the app under test. That process does not include the app's Kotlin runtime, so
 * the provider is deliberately plain Java: the first Kotlin helper here made
 * DocumentsUI reject the root with {@code NoClassDefFoundError: CollectionsKt}.
 */
public class M1DocumentsProvider extends DocumentsProvider {

    private static final class Entry {
        final String id;
        final String parent;
        final String name;
        final String mime;
        final File file;

        Entry(String id, String parent, String name, String mime, File file) {
            this.id = id;
            this.parent = parent;
            this.name = name;
            this.mime = mime;
            this.file = file;
        }
    }

    private List<Entry> entries;

    @Override
    public boolean onCreate() {
        File folder = new File(requireContext().getFilesDir(), "m1-documents");
        if (!folder.exists() && !folder.mkdirs()) {
            return false;
        }

        int[] colors = {Color.rgb(45, 140, 85), Color.rgb(45, 90, 180), Color.rgb(190, 90, 45)};
        List<File> pages = new ArrayList<>();
        for (int index = 0; index < colors.length; index++) {
            File page = new File(folder, (index + 1) + ".png");
            Bitmap bitmap = Bitmap.createBitmap(120, 240, Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(colors[index]);
            try (FileOutputStream output = new FileOutputStream(page)) {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                    return false;
                }
            } catch (IOException error) {
                return false;
            } finally {
                bitmap.recycle();
            }
            pages.add(page);
        }

        File archive = new File(folder, "chapter.cbz");
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(archive))) {
            for (int index = 0; index < pages.size(); index++) {
                zip.putNextEntry(new ZipEntry((index + 1) + ".png"));
                try (InputStream input = new java.io.FileInputStream(pages.get(index))) {
                    copy(input, zip);
                }
                zip.closeEntry();
            }
        } catch (IOException error) {
            return false;
        }

        File backup = new File(folder, "backup.json");
        String json = "{\"app\":\"Yomi\",\"format\":1,\"createdAt\":1000,\"titles\":[\n"
            + "  {\"sourceId\":\"local\",\"url\":\"m1-restored\",\"title\":\"M1 restored ١٢\",\n"
            + "   \"inLibrary\":true,\"addedAt\":100,\"lastReadAt\":500,\"chapters\":[\n"
            + "    {\"url\":\"m1-restored/2\",\"name\":\"الفصل ٢\",\"number\":2,\n"
            + "     \"read\":true,\"lastPageRead\":2,\"totalPages\":3,\"lastReadAt\":500},\n"
            + "    {\"url\":\"m1-restored/10\",\"name\":\"Chapter 10\",\"number\":10,\"read\":false}\n"
            + "   ]}\n"
            + "]}\n";
        try (FileWriter writer = new FileWriter(backup)) {
            writer.write(json);
        } catch (IOException error) {
            return false;
        }

        entries = new ArrayList<>();
        entries.add(new Entry("root", null, "Yomi test files", Document.MIME_TYPE_DIR, null));
        entries.add(new Entry("shelf", "root", "M1 shelf", Document.MIME_TYPE_DIR, null));
        entries.add(new Entry("title", "shelf", "M1 title ١٢", Document.MIME_TYPE_DIR, null));
        entries.add(new Entry("chapter", "title", "الفصل ٢", Document.MIME_TYPE_DIR, null));
        entries.add(new Entry("archive", "title", "الفصل 10.cbz", "application/zip", archive));
        entries.add(new Entry("cover", "title", "cover.png", "image/png", pages.get(0)));
        entries.add(new Entry("backup", "root", "M1 backup.json", "application/json", backup));
        for (int index = 0; index < pages.size(); index++) {
            entries.add(new Entry(
                "page-" + (index + 1),
                "chapter",
                (index + 1) + ".png",
                "image/png",
                pages.get(index)
            ));
        }
        return true;
    }

    @Override
    public Cursor queryRoots(String[] projection) {
        String[] columns = projection != null ? projection : new String[]{
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_TITLE,
            Root.COLUMN_FLAGS,
        };
        MatrixCursor cursor = new MatrixCursor(columns);
        Object[] row = new Object[columns.length];
        for (int index = 0; index < columns.length; index++) {
            switch (columns[index]) {
                case Root.COLUMN_ROOT_ID:
                    row[index] = "m1";
                    break;
                case Root.COLUMN_DOCUMENT_ID:
                    row[index] = "root";
                    break;
                case Root.COLUMN_TITLE:
                    row[index] = "Yomi test files";
                    break;
                case Root.COLUMN_FLAGS:
                    row[index] = Root.FLAG_LOCAL_ONLY | Root.FLAG_SUPPORTS_IS_CHILD;
                    break;
                case Root.COLUMN_MIME_TYPES:
                    row[index] = "*/*";
                    break;
                default:
                    row[index] = null;
                    break;
            }
        }
        cursor.addRow(row);
        return cursor;
    }

    @Override
    public Cursor queryDocument(String documentId, String[] projection) {
        List<Entry> rows = new ArrayList<>();
        rows.add(entry(documentId));
        return cursor(projection, rows);
    }

    @Override
    public Cursor queryChildDocuments(String parentDocumentId, String[] projection, String sortOrder) {
        List<Entry> rows = new ArrayList<>();
        for (Entry entry : entries) {
            if (parentDocumentId.equals(entry.parent)) {
                rows.add(entry);
            }
        }
        return cursor(projection, rows);
    }

    @Override
    public boolean isChildDocument(String parentDocumentId, String documentId) {
        String parent = entry(documentId).parent;
        while (parent != null) {
            if (parent.equals(parentDocumentId)) {
                return true;
            }
            parent = entry(parent).parent;
        }
        return false;
    }

    @Override
    public ParcelFileDescriptor openDocument(String documentId, String mode, CancellationSignal signal)
        throws FileNotFoundException {
        if (!"r".equals(mode)) {
            throw new FileNotFoundException("Read-only test fixture");
        }
        Entry entry;
        try {
            entry = entry(documentId);
        } catch (IllegalArgumentException error) {
            throw new FileNotFoundException(documentId);
        }
        if (entry.file == null) {
            throw new FileNotFoundException(documentId);
        }
        return ParcelFileDescriptor.open(entry.file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    private Entry entry(String id) {
        if (entries != null) {
            for (Entry entry : entries) {
                if (entry.id.equals(id)) {
                    return entry;
                }
            }
        }
        throw new IllegalArgumentException("Unknown document: " + id);
    }

    private Cursor cursor(String[] projection, List<Entry> rows) {
        String[] columns = projection != null ? projection : new String[]{
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_FLAGS,
            Document.COLUMN_LAST_MODIFIED,
        };
        MatrixCursor cursor = new MatrixCursor(columns);
        for (Entry entry : rows) {
            Object[] row = new Object[columns.length];
            for (int index = 0; index < columns.length; index++) {
                switch (columns[index]) {
                    case Document.COLUMN_DOCUMENT_ID:
                        row[index] = entry.id;
                        break;
                    case Document.COLUMN_DISPLAY_NAME:
                        row[index] = entry.name;
                        break;
                    case Document.COLUMN_MIME_TYPE:
                        row[index] = entry.mime;
                        break;
                    case Document.COLUMN_SIZE:
                        row[index] = entry.file != null ? entry.file.length() : 0L;
                        break;
                    case Document.COLUMN_LAST_MODIFIED:
                        row[index] = 1000L;
                        break;
                    case Document.COLUMN_FLAGS:
                        row[index] = 0;
                        break;
                    default:
                        row[index] = null;
                        break;
                }
            }
            cursor.addRow(row);
        }
        return cursor;
    }

    private android.content.Context requireContext() {
        android.content.Context context = getContext();
        if (context == null) {
            throw new IllegalStateException("DocumentsProvider has no context");
        }
        return context;
    }

    private static void copy(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[8 * 1024];
        int read;
        while ((read = input.read(buffer)) > 0) {
            output.write(buffer, 0, read);
        }
    }
}
