package com.limelight.nvstream;

import static org.junit.Assert.*;

import org.junit.Test;

public class PacketSizeTest {
    @Test
    public void onlyAVpnThatCarries1280GetsTheBiggerPackets() {
        assertEquals(1184, NvConnection.remotePacketSize(true, 1280));
        assertEquals(1184, NvConnection.remotePacketSize(true, 1420));
        assertEquals(1024, NvConnection.remotePacketSize(true, 1200));
        assertEquals(1024, NvConnection.remotePacketSize(true, 0));
        assertEquals(1024, NvConnection.remotePacketSize(false, 1500));
    }

    @Test
    public void fitsInTheTunnel() {
        // IPv6 + UDP + RTP with extension, multiple of 16 as moonlight-common-c needs
        assertTrue(NvConnection.VPN_PACKET_SIZE + 40 + 8 + 16 <= 1280);
        assertEquals(0, NvConnection.VPN_PACKET_SIZE % 16);
    }
}
