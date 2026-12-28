import android.os.HwBinder;
import android.os.HwBlob;
import android.os.HwParcel;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * A peça de HDMI-CEC que falta na TV simulada, com uma entrada e nenhum aparelho ligado. Responde ao Android como a de uma TV de verdade
 * (android.hardware.tv.cec@1.0); sem ela, o serviço do HDMI-CEC nem começa. Só existe para tools/partida.py.
 */
public class Cec extends HwBinder {
    static final String NOME = "android.hardware.tv.cec@1.0::IHdmiCec", BASE = "android.hidl.base@1.0::IBase";

    public static void main(String[] a) {
        HwBinder.configureRpcThreadpool(2, true);
        for (int i = 0; ; i++) {
            try { new Cec().registerService("default"); break; }
            catch (Throwable t) { System.err.println("cec: " + t); if (i > 30) return; try { Thread.sleep(1000); } catch (InterruptedException e) { return; } }
        }
        System.err.println("cec: de pé");
        HwBinder.joinRpcThreadpool();
    }

    @Override public void onTransact(int code, HwParcel in, HwParcel out, int flags) {
        switch (code) {
            case 256067662: out.writeStatus(0); out.writeStringVector(new ArrayList<>(Arrays.asList(NOME, BASE))); break; // interfaceChain
            case 256136003: out.writeStatus(0); out.writeString(NOME); break; // interfaceDescriptor
            case 257049926: { HwBlob b = new HwBlob(24); b.putInt32(0, 1); b.putInt64(8, 0); b.putInt32(16, 0); out.writeStatus(0); out.writeBuffer(b); break; } // getDebugInfo
            case 257120595: return; // notifySyspropsChanged
            case 1: out.writeStatus(0); out.writeInt32(0); break; // addLogicalAddress
            case 3: out.writeStatus(0); out.writeInt32(0); out.writeInt16((short) 0); break; // getPhysicalAddress
            case 4: out.writeStatus(0); out.writeInt32(1); break; // sendMessage: ninguém responde
            case 6: out.writeStatus(0); out.writeInt32(5); break; // getCecVersion
            case 7: out.writeStatus(0); out.writeInt32(0); break; // getVendorId
            case 8: { // getPortInfo: uma entrada
                HwBlob v = new HwBlob(16), p = new HwBlob(12);
                v.putInt32(8, 1); v.putBool(12, false); p.putInt32(0, 0); p.putInt32(4, 1); p.putBool(8, true); p.putBool(9, false); p.putInt16(10, (short) 0x1000);
                v.putBlob(0, p); out.writeStatus(0); out.writeBuffer(v); break;
            }
            case 12: out.writeStatus(0); out.writeBool(false); break; // isConnected
            default: out.writeStatus(0); // clearLogicalAddress, setCallback, setOption, setLanguage, enableAudioReturnChannel, ping
        }
        if ((flags & 1) == 0) out.send();
    }

    @Override public android.os.IHwInterface queryLocalInterface(String d) { return null; }
    @Override public boolean linkToDeath(DeathRecipient r, long c) { return true; }
    @Override public boolean unlinkToDeath(DeathRecipient r) { return true; }
}
