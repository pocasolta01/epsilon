package com.limelight.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import org.junit.After;
import org.junit.Test;

/**
 * Build 7: cuts reach the PC while replies are stuck behind queued video (S26 mobile data, 2026-12-19: RTT 1570 ms,
 * every new connection timed out, the PC never lowered the bitrate).
 */
public class PocasoltaBitrateLinkTest {
    /** A fake PC: dials and replies take as long as the test says. */
    private final AtomicLong dialDelayMs = new AtomicLong(0);
    private final AtomicLong replyDelayMs = new AtomicLong(0);
    private final AtomicInteger dialCount = new AtomicInteger();
    private volatile boolean dialFails;
    private final AtomicLong clockMs = new AtomicLong(0);   // the link's clock: connection ages
    private final List<String> written = Collections.synchronizedList(new ArrayList<>());
    private final List<long[]> sentAt = Collections.synchronizedList(new ArrayList<>());   // {kbps, wall ms}
    private final List<long[]> replies = Collections.synchronizedList(new ArrayList<>());  // {seq, kbps, taken, written}
    private final List<FakeConn> conns = Collections.synchronizedList(new ArrayList<>());
    private final List<Boolean> sentWarm = Collections.synchronizedList(new ArrayList<>());
    private PocasoltaBitrateLink link;

    private class FakeConn implements PocasoltaBitrateLink.Conn {
        final int id;
        volatile boolean closed;
        volatile int sentKbps;

        FakeConn(int id) {
            this.id = id;
        }

        @Override
        public void send(int kbps) throws IOException {
            if (closed) {
                throw new IOException("closed");
            }
            sentKbps = kbps;
            written.add("c" + id + ":" + kbps);
            sentAt.add(new long[] {kbps, System.currentTimeMillis()});
        }

        @Override
        public int awaitReply() throws Exception {
            Thread.sleep(replyDelayMs.get());
            return sentKbps;
        }

        @Override
        public boolean tls13() {
            return true;
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    private PocasoltaBitrateLink.Dialer dialer = () -> {
        Thread.sleep(dialDelayMs.get());
        if (dialFails) {
            throw new IOException("failed to connect after 1500ms");
        }
        FakeConn c = new FakeConn(dialCount.incrementAndGet());
        conns.add(c);
        return c;
    };

    private final PocasoltaBitrateLink.Listener listener = new PocasoltaBitrateLink.Listener() {
        @Override
        public void onReply(long seq, int kbps, String why, int taken, Exception error, long ms, boolean w) {
            replies.add(new long[] {seq, kbps, taken, w ? 1 : 0});
        }

        @Override
        public void onSent(long seq, int kbps, int hostKbps, String why, boolean warm, long waitedMs) {
            sentWarm.add(warm);
        }
    };

    private PocasoltaBitrateLink newLink() {
        return newLink(PocasoltaBitrateLink.SAME);
    }

    private PocasoltaBitrateLink newLink(PocasoltaBitrateLink.Units units) {
        link = new PocasoltaBitrateLink(dialer, listener, units, clockMs::get, PocasoltaBitrateLink.WARM_REFRESH_MS,
                PocasoltaBitrateLink.WARM_MAX_AGE_MS);
        return link;
    }

    @After
    public void tearDown() {
        if (link != null) {
            link.close();
        }
    }

    private static void waitFor(String what, long timeoutMs, BooleanSupplier ok) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        while (!ok.getAsBoolean()) {
            if (System.currentTimeMillis() > end) {
                throw new AssertionError("timed out waiting for " + what);
            }
            Thread.sleep(5);
        }
    }

    @Test
    public void cutGoesOutAtOnceWhileRepliesAreStuck() throws Exception {
        newLink().setWarm(true);
        waitFor("a warm connection", 2000, () -> dialCount.get() >= 1);
        Thread.sleep(50);
        // The link chokes: replies take 3 s and any new connection 5 s (its handshake waits behind the video)
        replyDelayMs.set(3000);
        dialDelayMs.set(5000);

        long t0 = System.currentTimeMillis();
        link.request(14000, "down: rtt spike");
        waitFor("the cut written", 1000, () -> written.size() >= 1);
        assertTrue("written at once, not after a handshake", System.currentTimeMillis() - t0 < 300);
        assertEquals("c1:14000", written.get(0));
        assertTrue("no answer yet", replies.isEmpty());
        assertEquals(1, link.warmUsed);
    }

    @Test
    public void secondCutDoesNotWaitForTheFirstReply() throws Exception {
        newLink().setWarm(true);
        waitFor("a warm connection", 2000, () -> dialCount.get() >= 1);
        replyDelayMs.set(3000);
        link.request(14000, "down: stalled");
        waitFor("first cut", 1000, () -> written.size() >= 1);
        // The warmer opens the next connection right away (the link isn't choked for new ones in this test)
        waitFor("a second warm connection", 2000, () -> dialCount.get() >= 2);
        long t0 = System.currentTimeMillis();
        link.request(9800, "down: stalled");
        waitFor("second cut", 1000, () -> written.size() >= 2);
        assertTrue(System.currentTimeMillis() - t0 < 300);
        assertTrue("the first reply is still stuck", replies.isEmpty());
        assertEquals("c2:9800", written.get(1));
        waitFor("both replies", 5000, () -> replies.size() >= 2);
    }

    @Test
    public void newestWinsAndAnOlderValueIsNeverWrittenAfterIt() throws Exception {
        newLink();   // manual: no warm connection, every request dials
        dialDelayMs.set(400);
        link.request(14000, "down");
        Thread.sleep(50);
        link.request(9800, "down");
        Thread.sleep(50);
        link.request(6860, "down");
        waitFor("the write", 2000, () -> written.size() >= 1);
        Thread.sleep(600);
        assertEquals("only the newest goes out", Collections.singletonList("c1:6860"), new ArrayList<>(written));
        waitFor("its reply", 2000, () -> replies.size() >= 1);
        assertEquals(3, replies.get(0)[0]);   // seq of the newest request
        assertFalse(link.busy());
    }

    @Test
    public void writesFollowRequestOrder() throws Exception {
        newLink().setWarm(true);
        replyDelayMs.set(200);
        int[] values = {20000, 14000, 9800, 6860, 4802};
        for (int v : values) {
            waitFor("a warm connection", 2000, () -> !link.busy());
            int n = written.size();   // before the request: the write can be done at once
            link.request(v, "down");
            waitFor("write of " + v, 2000, () -> written.size() > n);
        }
        for (int i = 0; i < values.length; i++) {
            assertTrue(written.get(i).endsWith(":" + values[i]));
        }
    }

    @Test
    public void oldWarmConnectionIsDroppedNotUsed() throws Exception {
        newLink().setWarm(true);
        waitFor("a warm connection", 2000, () -> dialCount.get() >= 1);
        FakeConn first = conns.get(0);
        clockMs.addAndGet(PocasoltaBitrateLink.WARM_MAX_AGE_MS + 100);   // Apollo has closed it by now
        link.request(5000, "down");
        waitFor("the write", 2000, () -> written.size() >= 1);
        assertTrue(first.closed);
        assertFalse(written.get(0).startsWith("c1:"));
    }

    @Test
    public void warmConnectionsAreRefreshedNotPiledUp() throws Exception {
        newLink().setWarm(true);
        waitFor("a warm connection", 2000, () -> dialCount.get() >= 1);
        Thread.sleep(300);
        assertEquals("fresh enough: no new dial", 1, dialCount.get());
        clockMs.addAndGet(PocasoltaBitrateLink.WARM_REFRESH_MS);
        waitFor("a refresh", 2000, () -> dialCount.get() >= 2);
        clockMs.addAndGet(PocasoltaBitrateLink.WARM_MAX_AGE_MS - PocasoltaBitrateLink.WARM_REFRESH_MS);
        waitFor("the old one dropped", 2000, () -> conns.get(0).closed);
        link.setWarm(false);
        waitFor("all closed when Auto stops", 2000, () -> conns.stream().allMatch(c -> c.closed));
    }

    @Test
    public void failedDialIsReportedOnceAsNotSent() throws Exception {
        newLink();
        dialFails = true;
        link.request(5000, "down");
        waitFor("the report", 2000, () -> replies.size() >= 1);
        Thread.sleep(200);
        assertEquals(1, replies.size());
        assertEquals("not written", 0, replies.get(0)[3]);
        assertTrue(written.isEmpty());
        assertFalse(link.busy());
    }

    @Test
    public void replyCarriesWhatThePcTook() throws Exception {
        newLink();
        link.request(30000, "up");
        waitFor("reply", 2000, () -> replies.size() >= 1);
        long[] r = replies.get(0);
        assertNotNull(r);
        assertEquals(30000, r[2]);
        assertEquals(1, r[3]);
    }

    /** Build 8 (S26, 2026-12-19: the second cut of a choke waited 7.6 s for a new connection and never arrived). */
    @Test
    public void twoCutsInARowUnderStuckRepliesBothGoOutAtOnce() throws Exception {
        newLink().setWarm(true);
        waitFor("a warm connection", 2000, () -> dialCount.get() >= 1);
        clockMs.addAndGet(PocasoltaBitrateLink.WARM_REFRESH_MS);   // the next staggered dial
        waitFor("two ready", 2000, () -> link.ready() >= 2);
        // The link chokes: replies take 3 s and any new connection 5 s
        replyDelayMs.set(3000);
        dialDelayMs.set(5000);

        long t0 = System.currentTimeMillis();
        link.request(14000, "down: rtt spike");
        waitFor("first cut written", 1000, () -> written.size() >= 1);
        link.request(2000, "down: rtt spike");
        waitFor("second cut written", 1000, () -> written.size() >= 2);
        assertTrue("both out at once, not after a handshake", System.currentTimeMillis() - t0 < 400);
        assertTrue(written.get(0).endsWith(":14000"));
        assertTrue(written.get(1).endsWith(":2000"));
        assertFalse("on two different connections", written.get(0).split(":")[0].equals(written.get(1).split(":")[0]));
        assertEquals(Boolean.TRUE, sentWarm.get(0));
        assertEquals(Boolean.TRUE, sentWarm.get(1));
        assertTrue("no answer yet", replies.isEmpty());
    }

    @Test
    public void slowDialsDontStopTheNextOne() throws Exception {
        dialDelayMs.set(3000);   // a choked link: each handshake waits behind the video
        newLink().setWarm(true);
        waitFor("the first dial", 1000, () -> link.started() >= 1);
        clockMs.addAndGet(PocasoltaBitrateLink.WARM_REFRESH_MS);
        waitFor("a second dial while the first is still stuck", 1000, () -> link.started() >= 2);
        clockMs.addAndGet(PocasoltaBitrateLink.WARM_REFRESH_MS);
        waitFor("a third", 1000, () -> link.started() >= 3);
        clockMs.addAndGet(PocasoltaBitrateLink.WARM_REFRESH_MS);
        Thread.sleep(300);
        assertEquals("never more than MAX_DIALING in flight", PocasoltaBitrateLink.MAX_DIALING, link.started());
        assertEquals("none finished yet", 0, dialCount.get());
    }

    @Test
    public void requestWithNoReadyConnectionTakesTheFirstThatArrives() throws Exception {
        dialDelayMs.set(3000);
        newLink().setWarm(true);
        waitFor("the first dial", 1000, () -> link.started() >= 1);
        Thread.sleep(300);
        clockMs.addAndGet(PocasoltaBitrateLink.WARM_REFRESH_MS);
        waitFor("the second dial", 1000, () -> link.started() >= 2);
        dialDelayMs.set(0);   // (later dials are quick, but the request must not wait for its own)
        link.request(5000, "down: stalled");
        clockMs.addAndGet(10);   // the connections arrive after the request
        waitFor("the write", 5000, () -> written.size() >= 1);
        assertEquals("the first dial to finish", "c1:5000", written.get(0));
        assertEquals(Boolean.FALSE, sentWarm.get(0));
    }

    @Test
    public void unitsGoOutAsTheEncoderBitrateAndComeBackAsTheClients() throws Exception {
        newLink(PocasoltaHostRate.forChannels(2));
        link.request(20000, "start value");
        waitFor("reply", 2000, () -> replies.size() >= 1);
        assertEquals("c1:14988", written.get(0));   // what Apollo's encoder ran at for a 20000 start on the S26
        assertEquals(20000, replies.get(0)[2]);
    }

    /** The stream can end while a request is being written: that must not throw on the sender thread (it closed the app). */
    @Test
    public void closingDuringAWriteIsQuiet() throws Exception {
        CountDownLatch writing = new CountDownLatch(1), go = new CountDownLatch(1);
        AtomicReference<Throwable> crash = new AtomicReference<>();
        Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((th, e) -> crash.set(e));
        try {
            FakeConn slow = new FakeConn(99) {
                @Override
                public void send(int kbps) {
                    writing.countDown();
                    boolean done = false;
                    while (!done) {   // like a socket write: an interrupt doesn't end it
                        try {
                            go.await();
                            done = true;
                        } catch (InterruptedException ignored) {
                        }
                    }
                }
            };
            dialer = () -> slow;
            newLink().request(5000, "down");
            assertTrue(writing.await(2, TimeUnit.SECONDS));
            link.close();
            go.countDown();
            waitFor("the connection closed", 2000, () -> slow.closed);
            Thread.sleep(100);
            assertNull(crash.get());
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before);
        }
    }
}
