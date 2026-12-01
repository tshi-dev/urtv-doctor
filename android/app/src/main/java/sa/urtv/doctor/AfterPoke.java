package sa.urtv.doctor;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/**
 * UrTV home's poke (1010b): the home starts at every boot (it is the home), so once it is up it calls
 * content://sa.urtv.doctor.after with the method «after_boot». That only wakes the check after a restart (AfterCheck), which
 * decides by itself; nothing is read from the caller and nothing is returned. It holds no data: every other call is empty.
 * Not signature-protected on purpose: the doctor and UrTV are signed with different keys, and a poke can only make a due look
 * come sooner (AfterCheck checks the restart itself).
 */
public final class AfterPoke extends ContentProvider {
    static final String METHOD = "after_boot";

    @Override
    public boolean onCreate() { return true; }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Config.log("after entry poke " + (METHOD.equals(method) ? METHOD : "other"));
        if (!METHOD.equals(method) || getContext() == null) return null;
        try {
            AfterCheck.look(getContext(), "poke");
            if (Config.afterState(getContext()).armed) AfterJob.schedule(getContext(), 0);
        } catch (RuntimeException e) {
            Config.log("after error " + e.getClass().getSimpleName());
        }
        return null;
    }

    @Override
    public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }

    @Override
    public String getType(Uri u) { return null; }

    @Override
    public Uri insert(Uri u, ContentValues v) { return null; }

    @Override
    public int delete(Uri u, String s, String[] a) { return 0; }

    @Override
    public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
