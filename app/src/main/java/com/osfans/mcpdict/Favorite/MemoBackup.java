package com.osfans.mcpdict.Favorite;

import android.app.Application;
import android.content.ContentResolver;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.net.Uri;
import android.system.Os;
import android.util.Log;

import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;

import io.requery.android.database.sqlite.SQLiteDatabase;

/** File providers supply streams. SQLite only sees an app-private temporary copy. */
public final class MemoBackup extends AndroidViewModel {
    static final int EXCEL = -2, EXPORT = -1, RECENT = 1, REPLACE = 2;
    final MutableLiveData<String> status = new MutableLiveData<>();

    public MemoBackup(Application app) { super(app); }

    boolean busy() { return "".equals(status.getValue()); }

    void transfer(Uri uri, int mode) { transfer(uri,mode,null); }

    void transfer(Uri uri, int mode, String memoId) {
        if (uri == null || busy()) return;
        status.setValue("");
        MemoUpdates.worker.execute(() -> {
            try {
                Application app = getApplication();
                UserDB.initialize(app);
                if (mode == EXCEL) {
                    try (OutputStream output = app.getContentResolver().openOutputStream(uri,"wt")) {
                        if (output == null) throw new IOException("Cannot open document");
                        MemoWorkbook.write(output,memoId);
                    }
                    status.postValue("備忘錄已導出為 Excel。");
                    return;
                }
                transferFile(app,uri,mode);
                status.postValue(mode == EXPORT ? "備忘錄已導出到所選位置。" : "已導入備忘錄，原備份文件已保留。");
            } catch (Exception error) {
                Log.e("MemoBackup","Document transfer failed",error);
                status.postValue(mode == EXPORT || mode == EXCEL ? "導出失敗，請檢查儲存空間和寫入權限。"
                        : "導入失敗，請確認所選文件是有效的音典備份。原有備忘錄已保留。");
            }
        });
    }

    static void transferFile(Application app, Uri uri, int mode) throws Exception {
        File temp = File.createTempFile("notebook-",".db",app.getCacheDir());
        ContentResolver resolver = app.getContentResolver();
        try {
            if (mode == EXPORT) {
                write(temp);
                try (InputStream from = new FileInputStream(temp);
                     OutputStream to = resolver.openOutputStream(uri,"wt")) {
                    copy(from,to);
                }
            } else {
                try (InputStream from = resolver.openInputStream(uri);
                     OutputStream to = new FileOutputStream(temp)) {
                    copy(from,to);
                }
                restore(temp,mode);
            }
        } finally {
            if (!temp.delete()) Log.w("MemoBackup","Temporary copy not removed");
        }
    }

    private static void copy(InputStream from, OutputStream to) throws IOException {
        if (from == null || to == null) throw new IOException("File provider unavailable");
        byte[] buffer = new byte[65536];
        int count;
        while ((count = from.read(buffer)) != -1) to.write(buffer,0,count);
    }

    private static void attached(File file, Runnable operation) {
        SQLiteDatabase db = UserDB.database();
        db.execSQL("ATTACH DATABASE " + DatabaseUtils.sqlEscapeString(file.getAbsolutePath()) + " AS archive");
        try {
            db.beginTransaction();
            try {
                operation.run();
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
        } finally { db.execSQL("DETACH DATABASE archive"); }
    }

    static void write(File file) throws Exception {
        // Only export the live tables. A migrated, untouched v1 table may contain obsolete entries.
        File temp = File.createTempFile("memo-", ".db", file.getParentFile());
        try {
            attached(temp,() -> {
                SQLiteDatabase db = UserDB.database();
                db.execSQL("CREATE TABLE archive.memo AS SELECT * FROM main.memo");
                db.execSQL("CREATE TABLE archive.memo_item AS SELECT * FROM main.memo_item");
                db.execSQL("CREATE INDEX archive.by_memo ON memo_item(memo,sort_order,id)");
            });
            Os.rename(temp.getAbsolutePath(),file.getAbsolutePath());
        } finally {
            if (temp.exists() && !temp.delete()) Log.w("MemoBackup","Temporary file not removed");
        }
    }

    private static boolean exists(String sql) {
        try (Cursor c = UserDB.database().rawQuery(sql,null)) { return c.moveToFirst(); }
    }

    static void restore(File file, int mode) {
        if (!file.isFile()) throw new IllegalArgumentException("Missing backup");
        attached(file,() -> {
            SQLiteDatabase db = UserDB.database();
            boolean modern = exists("SELECT 1 FROM archive.sqlite_master WHERE type='table' AND name='memo'");
            boolean hasSource = false, hasTable = false;
            String itemOrder = "id";
            if (exists("SELECT 1 FROM archive.sqlite_master WHERE type IN ('view','trigger')"
                    + " OR upper(sql) LIKE 'CREATE VIRTUAL TABLE%' LIMIT 1"))
                throw new IllegalArgumentException("Unsupported backup schema");
            try (Cursor result = db.rawQuery("PRAGMA archive.quick_check(1)",null)) {
                if (!result.moveToFirst() || !"ok".equals(result.getString(0)))
                    throw new IllegalArgumentException("Damaged backup");
            }
            if (modern) {
                try (Cursor columns = db.rawQuery("SELECT * FROM archive.memo_item LIMIT 0",null)) {
                    if (columns.getColumnIndex("sort_order") >= 0) itemOrder = "sort_order,id";
                    hasSource = columns.getColumnIndex("source") >= 0;
                    hasTable = columns.getColumnIndex("table_version") >= 0;
                    if (hasTable && (columns.getColumnIndex("table_file") < 0
                            || columns.getColumnIndex("original_source") < 0))
                        throw new IllegalArgumentException("Incomplete table metadata");
                }
                if (!exists("SELECT 1 FROM archive.memo WHERE id!='inbox' LIMIT 1")
                        && !exists("SELECT 1 FROM archive.memo_item LIMIT 1"))
                    throw new IllegalArgumentException("Empty backup");
                if (!exists("SELECT 1 FROM archive.memo WHERE id='inbox'")
                        || exists("SELECT 1 FROM archive.memo_item i LEFT JOIN archive.memo m ON i.memo=m.id WHERE m.id IS NULL"))
                    throw new IllegalArgumentException("Incomplete backup");
            } else if (!exists("SELECT 1 FROM archive.favorite LIMIT 1")) {
                throw new IllegalArgumentException("Empty legacy backup");
            }
            String metadata = (hasSource ? "source" : "NULL") + (hasTable
                    ? ",table_version,table_file,original_source" : ",NULL,NULL,NULL");
            if (mode == REPLACE) UserDB.clear();
            String query = modern
                    ? "SELECT id,title,body,tags,color,pinned,created,edited FROM archive.memo ORDER BY edited"
                    : "SELECT 'legacy:'||hz,hz,coalesce(comment,''),'',0,0,timestamp,timestamp FROM archive.favorite ORDER BY timestamp";
            try (Cursor c = db.rawQuery(query,null)) {
                while (c.moveToNext()) {
                    String src = c.getString(0), dest = src;
                    UserDB.Memo local = UserDB.get(src);
                    // Independent edits to a note must survive a merge, even for the same legacy character.
                    if (local != null && !local.inbox() && (!local.title().equals(c.getString(1))
                            || !local.body().equals(c.getString(2)) || !local.tags().equals(c.getString(3))
                            || local.color()!=c.getInt(4) || local.pinned()!=(c.getInt(5)!=0))) {
                        dest = UUID.randomUUID().toString();
                        local = null;
                    }
                    if (local == null) {
                        db.execSQL("INSERT INTO memo(id,title,body,tags,color,pinned,created,edited) VALUES(?,?,?,?,?,?,?,?)",
                                new Object[]{dest,c.getString(1),c.getString(2),c.getString(3),c.getInt(4),
                                        c.getInt(5),c.getDouble(6),c.getDouble(7)});
                    }
                    if (mode == RECENT) db.execSQL("UPDATE memo SET edited=julianday('now') WHERE id=?",new Object[]{dest});
                    if (modern) {
                        db.execSQL("""
                            INSERT INTO memo_item(memo,kind,head,label,language,raw,shown,definition,note,remark,created,source,
                                                  table_version,table_file,original_source,sort_order)
                            SELECT ?,kind,head,label,language,raw,shown,definition,note,remark,created,%s,
                                   ? + row_number() OVER (ORDER BY %order%)
                            FROM archive.memo_item WHERE memo=? ORDER BY %order%
                            ON CONFLICT(memo,kind,head,label,raw,definition,note) DO UPDATE SET remark=CASE
                              WHEN remark='' THEN excluded.remark
                              WHEN excluded.remark='' OR instr(char(10)||remark||char(10),char(10)||excluded.remark||char(10))>0 THEN remark
                              ELSE remark||char(10)||excluded.remark END,
                              source=coalesce(source,excluded.source)
                            """.replace("%s",metadata).replace("%order%",itemOrder),
                                new Object[]{dest,UserDB.lastOrder(dest),src});
                    } else {
                        db.execSQL("INSERT OR IGNORE INTO memo_item(memo,kind,head,created,sort_order) VALUES(?,'hz',?,?,?)",
                                new Object[]{dest,c.getString(1),c.getDouble(6),UserDB.lastOrder(dest)+1});
                    }
                }
            }
        });
    }
}
