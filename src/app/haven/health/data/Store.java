package app.haven.health.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import app.haven.health.security.RecordCipher;

/**
 * Encrypted record store. Each row = (kind, key, ts, AES-GCM blob). The plaintext JSON only
 * exists in memory while the app is unlocked; {@link #close()} drops it.
 *
 * Kinds: day (key yyyy-MM-dd), sleep, workout, log, phone (phone-sensor daily totals).
 */
public final class Store {
    public static final String DAY = "day";
    public static final String SLEEP = "sleep";
    public static final String WORKOUT = "workout";
    public static final String LOG = "log";
    public static final String PHONE = "phone";

    private static final String DB = "haven.db";
    private final Helper helper;
    private RecordCipher cipher;
    private final Map<String, TreeMap<String, JSONObject>> cache = new HashMap<>();
    private int corruptRows = 0;

    public Store(Context ctx) {
        helper = new Helper(ctx.getApplicationContext());
    }

    /** Decrypts everything into memory. Called right after unlock. */
    public synchronized void open(RecordCipher c) throws GeneralSecurityException {
        this.cipher = c;
        cache.clear();
        corruptRows = 0;
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor cur = db.query("rec", new String[]{"kind", "k", "v"}, null, null, null, null, null);
        try {
            while (cur.moveToNext()) {
                String kind = cur.getString(0), k = cur.getString(1);
                try {
                    byte[] plain = c.open(kind, k, cur.getBlob(2));
                    bucket(kind).put(k, new JSONObject(new String(plain, StandardCharsets.UTF_8)));
                } catch (GeneralSecurityException | JSONException e) {
                    corruptRows++; // unreadable row: skip, never crash
                }
            }
        } finally {
            cur.close();
        }
    }

    public synchronized boolean isOpen() { return cipher != null && cipher.isOpen(); }

    public synchronized int corruptRows() { return corruptRows; }

    /** Locks: destroys the in-memory key and forgets all decrypted data. */
    public synchronized void close() {
        if (cipher != null) cipher.destroy();
        cipher = null;
        cache.clear();
    }

    public synchronized void put(String kind, String key, long ts, JSONObject value) throws GeneralSecurityException {
        if (!isOpen()) throw new GeneralSecurityException("locked");
        byte[] sealed = cipher.seal(kind, key, value.toString().getBytes(StandardCharsets.UTF_8));
        ContentValues cv = new ContentValues();
        cv.put("kind", kind);
        cv.put("k", key);
        cv.put("ts", ts);
        cv.put("v", sealed);
        helper.getWritableDatabase().insertWithOnConflict("rec", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
        bucket(kind).put(key, value);
    }

    /** Batch upsert in one transaction. */
    public synchronized void putAll(String kind, Map<String, JSONObject> values, Map<String, Long> ts) throws GeneralSecurityException {
        if (!isOpen()) throw new GeneralSecurityException("locked");
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            for (Map.Entry<String, JSONObject> e : values.entrySet()) {
                byte[] sealed = cipher.seal(kind, e.getKey(), e.getValue().toString().getBytes(StandardCharsets.UTF_8));
                ContentValues cv = new ContentValues();
                cv.put("kind", kind);
                cv.put("k", e.getKey());
                Long t = ts == null ? null : ts.get(e.getKey());
                cv.put("ts", t == null ? 0L : t);
                cv.put("v", sealed);
                db.insertWithOnConflict("rec", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        bucket(kind).putAll(values);
    }

    public synchronized void delete(String kind, String key) {
        helper.getWritableDatabase().delete("rec", "kind=? AND k=?", new String[]{kind, key});
        bucket(kind).remove(key);
    }

    public synchronized JSONObject get(String kind, String key) {
        return bucket(kind).get(key);
    }

    /** All records of a kind, sorted by key ascending (a copy, safe to iterate). */
    public synchronized TreeMap<String, JSONObject> all(String kind) {
        return new TreeMap<>(bucket(kind));
    }

    public synchronized List<JSONObject> list(String kind) {
        return new ArrayList<>(bucket(kind).values());
    }

    public synchronized int count() {
        int n = 0;
        for (TreeMap<String, JSONObject> m : cache.values()) n += m.size();
        return n;
    }

    /** Plain JSON dump of every record (for the encrypted backup). */
    public synchronized JSONObject exportAll() throws JSONException {
        JSONObject root = new JSONObject();
        root.put("format", "haven-backup");
        root.put("version", 1);
        root.put("exported", System.currentTimeMillis());
        JSONObject kinds = new JSONObject();
        for (Map.Entry<String, TreeMap<String, JSONObject>> k : cache.entrySet()) {
            JSONArray arr = new JSONArray();
            for (Map.Entry<String, JSONObject> e : k.getValue().entrySet()) {
                JSONObject row = new JSONObject();
                row.put("k", e.getKey());
                row.put("v", e.getValue());
                arr.put(row);
            }
            kinds.put(k.getKey(), arr);
        }
        root.put("kinds", kinds);
        return root;
    }

    /** Merges a backup into the store. Returns number of records imported. */
    public synchronized int importAll(JSONObject root) throws JSONException, GeneralSecurityException {
        if (!"haven-backup".equals(root.optString("format"))) throw new JSONException("Not a Haven backup");
        JSONObject kinds = root.getJSONObject("kinds");
        int n = 0;
        JSONArray names = kinds.names();
        if (names == null) return 0;
        for (int i = 0; i < names.length(); i++) {
            String kind = names.getString(i);
            if (!kind.matches("[a-z]{2,16}")) continue;
            JSONArray arr = kinds.getJSONArray(kind);
            Map<String, JSONObject> vals = new HashMap<>();
            Map<String, Long> ts = new HashMap<>();
            for (int j = 0; j < arr.length(); j++) {
                JSONObject row = arr.getJSONObject(j);
                JSONObject v = row.getJSONObject("v");
                vals.put(row.getString("k"), v);
                ts.put(row.getString("k"), v.optLong("start", v.optLong("ts", 0)));
            }
            putAll(kind, vals, ts);
            n += vals.size();
        }
        return n;
    }

    /** Deletes the database file entirely. */
    public synchronized void wipe(Context ctx) {
        close();
        helper.close();
        ctx.deleteDatabase(DB);
    }

    private TreeMap<String, JSONObject> bucket(String kind) {
        TreeMap<String, JSONObject> m = cache.get(kind);
        if (m == null) { m = new TreeMap<>(); cache.put(kind, m); }
        return m;
    }

    private static final class Helper extends SQLiteOpenHelper {
        Helper(Context c) { super(c, DB, null, 1); }

        @Override public void onConfigure(SQLiteDatabase db) {
            // Overwrite deleted content with zeros. This PRAGMA returns a row, so it must go
            // through rawQuery (execSQL rejects statements that return data).
            Cursor c = db.rawQuery("PRAGMA secure_delete = ON", null);
            try { c.moveToFirst(); } finally { c.close(); }
        }

        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE rec (kind TEXT NOT NULL, k TEXT NOT NULL, ts INTEGER NOT NULL DEFAULT 0, " +
                    "v BLOB NOT NULL, PRIMARY KEY (kind, k))");
            db.execSQL("CREATE INDEX rec_ts ON rec(kind, ts)");
        }

        @Override public void onUpgrade(SQLiteDatabase db, int o, int n) { /* v1 only */ }
    }
}
