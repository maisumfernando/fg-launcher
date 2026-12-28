package android.os;
/** Só para compilar: no aparelho, vale a do Android. */
public interface IHwBinder {
    void transact(int code, HwParcel request, HwParcel reply, int flags);
    IHwInterface queryLocalInterface(String descriptor);
    interface DeathRecipient { void serviceDied(long cookie); }
    boolean linkToDeath(DeathRecipient recipient, long cookie);
    boolean unlinkToDeath(DeathRecipient recipient);
}
