package android.os;
/** Só para compilar: no aparelho, vale a do Android. */
public class HwBlob {
    public HwBlob(int size) {}
    public final native void putBool(long offset, boolean v);
    public final native void putInt16(long offset, short v);
    public final native void putInt32(long offset, int v);
    public final native void putInt64(long offset, long v);
    public final native void putBlob(long offset, HwBlob b);
}
