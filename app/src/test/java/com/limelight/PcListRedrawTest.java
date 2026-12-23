package com.limelight;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager;

import org.junit.Test;

/** The PC list is redrawn only when a card changes: a redraw at every poll made Android drop taps. */
public class PcListRedrawTest {
    @Test
    public void onlyWhatTheCardShowsCounts() {
        ComputerDetails d = new ComputerDetails();
        d.name = "Gaming PC";
        d.state = ComputerDetails.State.UNKNOWN;
        PcView.ComputerObject card = new PcView.ComputerObject(d);
        assertFalse(card.lookChanged());

        // The poller changes this same object in place
        d.state = ComputerDetails.State.ONLINE;
        d.pairState = PairingManager.PairState.PAIRED;
        assertTrue(card.lookChanged());
        assertFalse("once per change", card.lookChanged());

        d.runningGameId = 7;   // not on the card
        assertFalse(card.lookChanged());

        d.name = "Living room";
        assertTrue(card.lookChanged());
        d.pairState = PairingManager.PairState.NOT_PAIRED;
        assertTrue(card.lookChanged());
    }
}
