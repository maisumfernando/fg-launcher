package android.os;
/** Só para compilar: no aparelho, vale a do Android. */
public abstract class HwBinder implements IHwBinder {
    public final native void transact(int code, HwParcel request, HwParcel reply, int flags);
    public abstract void onTransact(int code, HwParcel request, HwParcel reply, int flags);
    public final native void registerService(String name);
    public static final native void configureRpcThreadpool(long max, boolean callerWillJoin);
    public static final native void joinRpcThreadpool();
}
