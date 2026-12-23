package com.lumacontrol.aspiradora;

import static org.junit.Assert.*;
import org.junit.Test;

/** Left standing away from the dock: when to send it home, and when to say it couldn't. */
public class IdleTest {
    private static final long MIN = 60000, T = 1_000_000_000L;
    private static Robot.Status at(int state) { Robot.Status s = new Robot.Status(); s.state = state; s.battery = 60; s.charge = 1; return s; }

    @Test public void goesHomeOnlyAfterTheWait() {
        Idle i = new Idle();
        assertEquals(Idle.NOTHING, i.step(at(0), T, 10));
        assertEquals(Idle.NOTHING, i.step(at(0), T + 9 * MIN, 10));
        assertEquals(Idle.GO_HOME, i.step(at(0), T + 10 * MIN, 10));
    }
    @Test public void aForgottenPauseCountsToo() {
        Idle i = new Idle(); i.step(at(2), T, 10);
        assertEquals(Idle.GO_HOME, i.step(at(2), T + 15 * MIN, 10));
    }
    @Test public void cleaningStartsTheWaitAgain() {
        Idle i = new Idle(); i.step(at(2), T, 10); i.step(at(3), T + 5 * MIN, 10); i.step(at(2), T + 8 * MIN, 10);
        assertEquals(Idle.NOTHING, i.step(at(2), T + 12 * MIN, 10));
    }
    @Test public void neverFromTheDock() {
        Idle i = new Idle(); i.step(at(5), T, 10);
        assertEquals(Idle.NOTHING, i.step(at(5), T + 30 * MIN, 10));
    }
    @Test public void readyAndChargingIsTheDock() {
        Idle i = new Idle(); Robot.Status s = at(1); s.charge = 0; i.step(s, T, 10);
        assertEquals(Idle.NOTHING, i.step(s, T + 15 * MIN, 10));
    }
    @Test public void readyAndFullMayBeTheDock() {
        Idle i = new Idle(); Robot.Status s = at(1); s.battery = 100; i.step(s, T, 10);
        assertEquals(Idle.NOTHING, i.step(s, T + 15 * MIN, 10));
    }
    @Test public void aStuckRobotIsNotSent() {
        Idle i = new Idle(); Robot.Status s = at(0); s.error = 501; i.step(s, T, 10);
        assertEquals(Idle.NOTHING, i.step(s, T + 15 * MIN, 10));
    }
    @Test public void offMeansOff() {
        Idle i = new Idle(); i.step(at(0), T, 0);
        assertEquals(Idle.NOTHING, i.step(at(0), T + 30 * MIN, 0));
    }
    @Test public void timeWithoutNewsDoesNotCount() { // the phone was away: this may be a pause of a minute ago
        Idle i = new Idle(); i.step(at(2), T, 10);
        assertEquals(Idle.NOTHING, i.step(at(2), T + 5 * 60 * MIN, 10));
    }
    @Test public void ifItCouldNotReturnItSaysSoOnce() {
        Idle i = new Idle(); i.step(at(0), T, 10);
        assertEquals(Idle.GO_HOME, i.step(at(0), T + 10 * MIN, 10));
        i.step(at(4), T + 11 * MIN, 10);
        i.step(at(0), T + 13 * MIN, 10);
        assertEquals(Idle.NOT_BACK, i.step(at(0), T + 23 * MIN, 10));
        assertEquals(Idle.NOTHING, i.step(at(0), T + 40 * MIN, 10));
    }
    @Test public void anOrderThatDidNotGetThroughIsRepeated() {
        Idle i = new Idle(); i.step(at(0), T, 10); i.step(at(0), T + 10 * MIN, 10);
        i.notSent(10);
        assertEquals(Idle.GO_HOME, i.step(at(0), T + 11 * MIN, 10));
    }
    @Test public void waitsOnlyWhileThereIsSomethingToDo() {
        Idle i = new Idle(); assertFalse(i.waiting());
        i.step(at(0), T, 10); assertTrue(i.waiting());
        i.step(at(5), T + MIN, 10); assertFalse(i.waiting());
    }
    @Test public void survivesBeingSavedAndRead() {
        Idle i = new Idle(); i.step(at(0), T, 10);
        assertEquals(Idle.GO_HOME, Idle.read(i.save()).step(at(0), T + 10 * MIN, 10));
        assertEquals(Idle.NOTHING, Idle.read("").step(at(0), T, 10));
    }
}
