package com.osfans.mcpdict.Favorite;

import android.content.Context;
import android.database.Cursor;

import com.osfans.mcpdict.Util.ReadingSource;

import java.util.HashMap;
import java.util.Map;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import io.requery.android.database.sqlite.SQLiteDatabase;
import io.requery.android.database.sqlite.SQLiteOpenHelper;

/** The personal database is independent of the replaceable character and word dictionaries. */
public class UserDB extends SQLiteOpenHelper {
    private static final String DATABASE_NAME = "user";
    private static final int DATABASE_VERSION = 4;
    private static Context app;
    private static volatile SQLiteDatabase db;
    static final String INBOX = "inbox";

    public static synchronized void initialize(Context context) {
        if (db != null) return;
        app = context.getApplicationContext();
        db = new UserDB(app).getWritableDatabase();
    }

    public static String getDatabasePath() { return app.getDatabasePath(DATABASE_NAME).getAbsolutePath(); }
    public static String getBackupPath() { return app.getExternalFilesDir(null) + "/" + DATABASE_NAME + ".db"; }
    static SQLiteDatabase database() { return db; }

    public UserDB(Context context) { super(context, DATABASE_NAME, null, DATABASE_VERSION); }

    @Override public void onCreate(SQLiteDatabase database) {
        database.execSQL("""
            CREATE TABLE memo (
                id TEXT PRIMARY KEY NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL DEFAULT '',
                tags TEXT NOT NULL DEFAULT '', color INTEGER NOT NULL DEFAULT 0,
                pinned INTEGER NOT NULL DEFAULT 0, created REAL NOT NULL DEFAULT (julianday('now')),
                edited REAL NOT NULL DEFAULT (julianday('now')))
            """);
        database.execSQL("""
            CREATE TABLE memo_item (
                id INTEGER PRIMARY KEY AUTOINCREMENT, memo TEXT NOT NULL, kind TEXT NOT NULL,
                head TEXT NOT NULL, label TEXT NOT NULL DEFAULT '', language TEXT NOT NULL DEFAULT '',
                raw TEXT NOT NULL DEFAULT '', shown TEXT NOT NULL DEFAULT '',
                definition TEXT NOT NULL DEFAULT '', note TEXT NOT NULL DEFAULT '',
                remark TEXT NOT NULL DEFAULT '', source TEXT, created REAL NOT NULL DEFAULT (julianday('now')),
                table_version TEXT, table_file TEXT, original_source TEXT,
                UNIQUE (memo,kind,head,label,raw,definition,note))
            """);
        database.execSQL("CREATE INDEX memo_head ON memo_item(head,kind)");
        database.execSQL("CREATE INDEX memo_order ON memo_item(memo,id)");
        database.execSQL("INSERT INTO memo(id,title) VALUES('inbox','待整理')");
    }

    @Override public void onUpgrade(SQLiteDatabase database, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            // SQLiteOpenHelper runs this once in its upgrade transaction. Keep favorite intact.
            onCreate(database);
            database.execSQL("""
                INSERT INTO memo(id,title,body,created,edited)
                SELECT 'legacy:'||hz,hz,coalesce(comment,''),timestamp,timestamp FROM favorite
                """);
            database.execSQL("""
                INSERT INTO memo_item(memo,kind,head,created)
                SELECT 'legacy:'||hz,'hz',hz,timestamp FROM favorite
                """);
            return;
        }
        if (oldVersion < 3) {
            // NULL means a v2 snapshot without a source. Resolve it after both dictionaries are ready.
            database.execSQL("ALTER TABLE memo_item ADD COLUMN source TEXT");
        }
        if (oldVersion < 4) {
            database.execSQL("ALTER TABLE memo_item ADD COLUMN table_version TEXT");
            database.execSQL("ALTER TABLE memo_item ADD COLUMN table_file TEXT");
            database.execSQL("ALTER TABLE memo_item ADD COLUMN original_source TEXT");
        }
    }

    record Memo(String id, String title, String body, String tags, int color, boolean pinned,
                String date, int count, String sample) {
        boolean inbox() { return INBOX.equals(id); }
    }

    /** Raw codes identify a reading even if the user later changes the tone display style. */
    record Reading(String kind, String head, String label, String language, String raw,
                   String shown, String definition, String note) {
        static Reading character(String hz) { return new Reading("hz",hz,"","","","","",""); }
        String line() {
            String lang = language.isEmpty() ? label : language;
            return (lang.isEmpty() ? "" : "[" + lang + "]  ") + head + (shown.isEmpty() ? "" : "  " + shown);
        }
    }
    record Item(long id, Reading reading, String remark, String source) {
        Item(long id, Reading reading, String remark) {
            this(id,reading,remark,ReadingSource.lookup(reading.kind.equals("word"),reading.label));
        }
    }

    public static boolean hasCharacter(String head) {
        if (db == null) return false;
        try (Cursor c = db.rawQuery("SELECT 1 FROM memo_item WHERE head=? AND kind!='word' LIMIT 1",
                new String[]{head})) { return c.moveToFirst(); }
    }

    static List<Memo> list(String query, String linkedHead) {
        String where = "";
        List<String> args = new ArrayList<>();
        if (linkedHead != null) {
            where += " AND EXISTS (SELECT 1 FROM memo_item WHERE memo=m.id AND head=? AND kind!='word')";
            args.add(linkedHead);
        }
        String key = query.trim();
        if (!key.isEmpty()) {
            where += " " + """
                AND (instr(lower(m.title||' '||m.tags||' '||m.body),lower(?))>0 OR EXISTS
                    (SELECT 1 FROM memo_item WHERE memo=m.id AND
                     instr(lower(head||' '||label||' '||language||' '||raw||' '||shown||' '||
                         definition||' '||note||' '||remark||' '||coalesce(source,'')),lower(?))>0))
                """;
            args.add(key);
            args.add(key);
        }
        return notes(where, args.toArray(new String[0]));
    }

    static Memo get(String id) {
        List<Memo> notes = notes(" AND m.id=?",new String[]{id});
        return notes.isEmpty() ? null : notes.get(0);
    }

    private static List<Memo> notes(String where, String[] args) {
        List<Memo> rows = new ArrayList<>();
        try (Cursor c = db.rawQuery("""
            SELECT m.id,m.title,m.body,m.tags,m.color,m.pinned,strftime('%Y-%m-%d',m.edited,'localtime'),
                   (SELECT count(*) FROM memo_item WHERE memo=m.id),
                   coalesce((SELECT trim(label||'  '||head||'  '||shown) FROM memo_item
                     WHERE memo=m.id ORDER BY id DESC LIMIT 1),'')
            FROM memo m WHERE 1
            """ + where + " ORDER BY (m.id='inbox') DESC,m.pinned DESC,m.edited DESC,m.rowid DESC",args)) {
            while (c.moveToNext()) rows.add(new Memo(c.getString(0),c.getString(1),c.getString(2),
                    c.getString(3),c.getInt(4),c.getInt(5)!=0,c.getString(6),c.getInt(7),c.getString(8)));
        }
        return rows;
    }

    static List<Item> items(String id) {
        List<Item> items = new ArrayList<>();
        Map<String,String> sources = new HashMap<>();
        List<Item> resolved = new ArrayList<>();
        try (Cursor c = db.rawQuery("SELECT id,kind,head,label,language,raw,shown,definition,note,remark,source "
                + "FROM memo_item WHERE memo=? ORDER BY id",new String[]{id})) {
            while (c.moveToNext()) {
                Reading reading = new Reading(c.getString(1),c.getString(2),c.getString(3),c.getString(4),
                        c.getString(5),c.getString(6),c.getString(7),c.getString(8));
                String source = c.getString(10);
                if (source == null && !reading.label.isEmpty()) {
                    source = sources.computeIfAbsent(reading.kind + ":" + reading.label,
                            key -> ReadingSource.lookup(reading.kind.equals("word"),reading.label));
                }
                Item item = new Item(c.getLong(0),reading,c.getString(9),source == null ? "" : source);
                items.add(item);
                if (c.isNull(10) && !item.source.isEmpty()) resolved.add(item);
            }
        }
        if (!resolved.isEmpty()) {
            db.beginTransaction();
            try {
                for (Item item : resolved) db.execSQL("UPDATE memo_item SET source=? WHERE id=? AND source IS NULL",
                        new Object[]{item.source,item.id});
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
        }
        return items;
    }

    static void updateSource(String id, List<Item> group, String source) {
        db.beginTransaction();
        try {
            for (Item item : group) db.execSQL("UPDATE memo_item SET source=? WHERE id=? AND memo=?",
                    new Object[]{source,item.id,id});
            touch(id);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    static String save(Memo existing, String title, String body, String tags, int color, boolean pinned,
                       Item incoming, String remark) {
        String id = existing == null ? UUID.randomUUID().toString() : existing.id;
        db.beginTransaction();
        try {
            if (existing == null) {
                db.execSQL("INSERT INTO memo(id,title,body,tags,color,pinned) VALUES(?,?,?,?,?,?)",
                        new Object[]{id,title,body,tags,color,pinned?1:0});
            } else {
                db.execSQL("UPDATE memo SET title=?,body=?,tags=?,color=?,pinned=?,edited=julianday('now') WHERE id=?",
                        new Object[]{title,body,tags,color,pinned?1:0,id});
            }
            if (incoming != null && !store(id,incoming,remark)) return null;
            db.setTransactionSuccessful();
            return id;
        } finally { db.endTransaction(); }
    }

    static boolean add(String destination, Item incoming, String remark) {
        db.beginTransaction();
        try {
            if (!store(destination,incoming,remark)) return false;
            db.setTransactionSuccessful();
            return true;
        } finally { db.endTransaction(); }
    }

    // id=0 is a new snapshot. Moving an existing row is atomic, including duplicate detection.
    private static boolean store(String dest, Item item, String remark) {
        Reading r = item.reading;
        if (get(dest) == null) return false;
        try (Cursor c = db.rawQuery("SELECT 1 FROM memo_item WHERE memo=? AND kind=? AND head=?"
                + " AND label=? AND raw=? AND definition=? AND note=?",
                new String[]{dest,r.kind,r.head,r.label,r.raw,r.definition,r.note})) {
            if (c.moveToFirst()) return false;
        }
        if (item.id == 0) {
            MemoUpdates.Table table = MemoUpdates.snapshot(r);
            db.execSQL("INSERT INTO memo_item(memo,kind,head,label,language,raw,shown,definition,note,remark,source,"
                    + "table_version,table_file,original_source) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    new Object[]{dest,r.kind,r.head,r.label,r.language,r.raw,r.shown,r.definition,r.note,remark,
                            item.source,table.version(),table.file(),item.source});
        } else {
            try (Cursor c = db.rawQuery("SELECT memo FROM memo_item WHERE id=?",
                    new String[]{Long.toString(item.id)})) {
                if (!c.moveToFirst()) return false;
                touch(c.getString(0));
            }
            db.execSQL("UPDATE memo_item SET memo=?,remark=? WHERE id=?",new Object[]{dest,remark,item.id});
        }
        touch(dest);
        return true;
    }

    /** Preserve the row ID, personal remark, manual citations and original creation time. */
    static boolean accept(MemoUpdates.Change change, Reading next) {
        String memo = change.memo();
        Reading old = change.saved();
        db.beginTransaction();
        try {
            try (Cursor c = db.rawQuery("SELECT 1 FROM memo_item WHERE id=? AND memo=? AND kind=? AND head=?"
                    + " AND label=? AND language=? AND raw=? AND definition=? AND note=?",
                    new String[]{Long.toString(change.id()),memo,old.kind,old.head,old.label,old.language,old.raw,old.definition,old.note})) {
                if (!c.moveToFirst()) return false;
            }
            try (Cursor c = db.rawQuery("SELECT 1 FROM memo_item WHERE id<>? AND memo=? AND kind=? AND head=?"
                    + " AND label=? AND raw=? AND definition=? AND note=?",
                    new String[]{Long.toString(change.id()),memo,next.kind,next.head,next.label,next.raw,next.definition,next.note})) {
                if (c.moveToFirst()) return false;
            }
            db.execSQL("UPDATE memo_item SET label=?,language=?,raw=?,shown=?,definition=?,note=?,"
                    + "table_version=?,table_file=?,source=CASE WHEN source IS NULL OR source=original_source"
                    + " THEN ? ELSE source END,original_source=? WHERE id=? AND memo=?",
                    new Object[]{next.label,next.language,next.raw,next.shown,next.definition,next.note,
                            change.table().version(),change.table().file(),change.source(),change.source(),change.id(),memo});
            touch(memo);
            db.setTransactionSuccessful();
            return true;
        } finally { db.endTransaction(); }
    }

    static void updateItem(String id, long item, String remark) {
        db.beginTransaction();
        try {
            if (remark == null) db.execSQL("DELETE FROM memo_item WHERE id=? AND memo=?",new Object[]{item,id});
            else db.execSQL("UPDATE memo_item SET remark=? WHERE id=? AND memo=?",new Object[]{remark,item,id});
            touch(id);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    private static void touch(String id) {
        db.execSQL("UPDATE memo SET edited=julianday('now') WHERE id=?",new Object[]{id});
    }

    static void remove(String id) {
        if (INBOX.equals(id)) return;
        db.beginTransaction();
        try {
            db.execSQL("DELETE FROM memo_item WHERE memo=?",new Object[]{id});
            db.execSQL("DELETE FROM memo WHERE id=?",new Object[]{id});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    static void clear() {
        db.beginTransaction();
        try {
            db.execSQL("DELETE FROM memo_item");
            db.execSQL("DELETE FROM memo WHERE id!='inbox'");
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
}
