package android.os;
/** Só para compilar: no aparelho, vale a do Android. */
public class HwParcel {
    public final native void writeStatus(int status);
    public final native void writeBool(boolean v);
    public final native void writeInt16(short v);
    public final native void writeInt32(int v);
    public final native void writeString(String v);
    public final native void writeStringVector(java.util.ArrayList<String> v);
    public final native void writeBuffer(HwBlob b);
    public final native void send();
}
