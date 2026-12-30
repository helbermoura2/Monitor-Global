package top.monitorglobal.tv;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class MosaicoMobileSinkClientTest {

    @Test
    public void protocolConstantsMatchMosaicoMobile() {
        assertEquals("br.com.mosaicotv.mobile", MosaicoMobileSinkClient.TARGET_PACKAGE);
        assertEquals("br.com.mosaicotv.mobile.action.ARGOS_EVENT_SINK", MosaicoMobileSinkClient.ACTION);
        assertEquals(1, MosaicoMobileSinkClient.PROTOCOL_VERSION);
        assertEquals(1, MosaicoMobileSinkClient.MSG_HELLO);
        assertEquals(3, MosaicoMobileSinkClient.MSG_SHOW_EVENT);
        assertEquals(5, MosaicoMobileSinkClient.MSG_BYE);
    }
}