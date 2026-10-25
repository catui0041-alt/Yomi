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
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Original fixtures generated on the CI emulator, served through Android's real SAF.
 *
 * <p>This lives in the test APK and runs in the test APK's own process when
 * DocumentsUI binds it. That process does not inherit the target app's classpath,
 * so the provider is deliberately plain Java and must not use Kotlin or androidx
 * helpers. Keeping it framework-only is what makes the real picker test possible.
 */
public class M1DocumentsProvider extends DocumentsProvider {

    private static final class Entry {
        final String id;
        final String parent;
        final String name;
        final String mime;
        final File file;

        Entry(String id, String parent, String name) {
            this(id, parent, name, Document.MIME_TYPE_DIR, null);
        }

        Entry(String id, String parent, String name, String mime, File file) {
            this.id = id;
            this.parent = parent;
            this.name = name;
            this.mime = mime;
            this.file = file;
        }
    }

    private List<Entry> entries = new ArrayList<>();

    @Override
    public boolean onCreate() {
        File folder = new File(getContext().getFilesDir(), "m1-documents");
        folder.mkdirs();

        int[] colors = {
            Color.rgb(45, 140, 85),
            Color.rgb(45, 90, 180),
            Color.rgb(190, 90, 45),
        };
        List<File> pages = new ArrayList<>();
        for (int index = 0; index < colors.length; index++) {
            File page = new File(folder, (index + 1) + ".png");
            Bitmap bitmap = Bitmap.createBitmap(120, 240, Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(colors[index]);
            try (FileOutputStream out = new FileOutputStream(page)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            } catch (IOException e) {
                throw new IllegalStateException("Cannot write test page", e);
            } finally {
                bitmap.recycle();
            }
            pages.add(page);
        }

        File archive = new File(folder, "chapter.cbz");
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(archive))) {
            for (int index = 0; index < pages.size(); index++) {
                zip.putNextEntry(new ZipEntry((index + 1) + ".png"));
                try (FileInputStream in = new FileInputStream(pages.get(index))) {
                    byte[] buffer = new byte[8 * 1024];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        zip.write(buffer, 0, read);
                    }
                }
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot write test archive", e);
        }

        File backup = new File(folder, "backup.json");
        try (FileOutputStream out = new FileOutputStream(backup)) {
            out.write((
                "{\"app\":\"Yomi\",\"format\":1,\"createdAt\":1000,\"titles\":[\n"
                    + "  {\"sourceId\":\"local\",\"url\":\"m1-restored\",\"title\":\"M1 restored ١٢\",\n"
                    + "   \"inLibrary\":true,\"addedAt\":100,\"lastReadAt\":500,\"chapters\":[\n"
                    + "    {\"url\":\"m1-restored/2\",\"name\":\"الفصل ٢\",\"number\":2,\n"
                    + "     \"read\":true,\"lastPageRead\":2,\"totalPages\":3,\"lastReadAt\":500},\n"
                    + "    {\"url\":\"m1-restored/10\",\"name\":\"Chapter 10\",\"number\":10,\"read\":false}\n"
                    + "  ]}\n"
                    + "]}\n"
            ).getBytes("UTF-8"));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot write test backup", e);
        }

        List<Entry> generated = new ArrayList<>(Arrays.asList(
            new Entry("root", null, "Yomi test files"),
            new Entry("shelf", "root", "M1 shelf"),
            new Entry("title", "shelf", "M1 title ١٢"),
            new Entry("chapter", "title", "الفصل ٢"),
            new Entry("archive", "title", "الفصل 10.cbz", "application/zip", archive),
            new Entry("cover", "title", "cover.png", "image/png", pages.get(0)),
            new Entry("backup", "root", "M1 backup.json", "application/json", backup)
        ));
        for (int index = 0; index < pages.size(); index++) {
            generated.add(new Entry(
                "page-" + (index + 1), "chapter", (index + 1) + ".png", "image/png", pages.get(index)
            ));
        }
        entries = generated;
        return true;
    }

    @Override
    public Cursor queryRoots(String[] projection) {
        String[] columns = projection != null
            ? projection
            : new String[] {Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_FLAGS};
        MatrixCursor cursor = new MatrixCursor(columns);
        MatrixCursor.RowBuilder row = cursor.newRow();
        for (String column : columns) {
            switch (column) {
                case Root.COLUMN_ROOT_ID:
                    row.add("m1");
                    break;
                case Root.COLUMN_DOCUMENT_ID:
                    row.add("root");
                    break;
                case Root.COLUMN_TITLE:
                    row.add("Yomi test files");
                    break;
                case Root.COLUMN_FLAGS:
                    row.add(Root.FLAG_LOCAL_ONLY | Root.FLAG_SUPPORTS_IS_CHILD);
                    break;
                case Root.COLUMN_MIME_TYPES:
                    row.add("*/*");
                    break;
                default:
                    row.add(null);
                    break;
            }
        }
        return cursor;
    }

    @Override
    public Cursor queryDocument(String documentId, String[] projection) throws FileNotFoundException {
        return cursor(projection, Arrays.asList(entry(documentId)));
    }

    @Override
    public Cursor queryChildDocuments(
        String parentDocumentId, String[] projection, String sortOrder
    ) {
        List<Entry> children = new ArrayList<>();
        for (Entry entry : entries) {
            if (parentDocumentId.equals(entry.parent)) {
                children.add(entry);
            }
        }
        return cursor(projection, children);
    }

    @Override
    public boolean isChildDocument(String parentDocumentId, String documentId)
        throws FileNotFoundException {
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
    public ParcelFileDescriptor openDocument(
        String documentId, String mode, CancellationSignal signal
    ) throws FileNotFoundException {
        if (!"r".equals(mode)) {
            throw new FileNotFoundException("Read-only test fixture");
        }
        File file = entry(documentId).file;
        if (file == null) {
            throw new FileNotFoundException(documentId);
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    private Entry entry(String id) throws FileNotFoundException {
        for (Entry entry : entries) {
            if (entry.id.equals(id)) {
                return entry;
            }
        }
        throw new FileNotFoundException(id);
    }

    private Cursor cursor(String[] projection, List<Entry> rows) {
        String[] columns = projection != null
            ? projection
            : new String[] {
                Document.COLUMN_DOCUMENT_ID,
                Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE,
                Document.COLUMN_SIZE,
                Document.COLUMN_FLAGS,
                Document.COLUMN_LAST_MODIFIED,
            };
        MatrixCursor cursor = new MatrixCursor(columns);
        for (Entry entry : rows) {
            MatrixCursor.RowBuilder row = cursor.newRow();
            for (String column : columns) {
                switch (column) {
                    case Document.COLUMN_DOCUMENT_ID:
                        row.add(entry.id);
                        break;
                    case Document.COLUMN_DISPLAY_NAME:
                        row.add(entry.name);
                        break;
                    case Document.COLUMN_MIME_TYPE:
                        row.add(entry.mime);
                        break;
                    case Document.COLUMN_SIZE:
                        row.add(entry.file != null ? entry.file.length() : 0L);
                        break;
                    case Document.COLUMN_LAST_MODIFIED:
                        row.add(1000L);
                        break;
                    case Document.COLUMN_FLAGS:
                        row.add(0);
                        break;
                    default:
                        row.add(null);
                        break;
                }
            }
        }
        return cursor;
    }
}
