package com.lumacontrol.aspiradora;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** Several places cleaned one after another. */
public class QueueTest {
    private static Robot.Status s(int state, int area) { Robot.Status s = new Robot.Status(); s.state = state; s.area = area; s.minutes = area; s.battery = 80; return s; }
    private static Queue two() throws Exception {
        return Queue.make(new JSONArray().put(new JSONObject().put("what", "room:11").put("m2", 10)).put(new JSONObject().put("what", "room:10").put("m2", 10)), 1000);
    }

    @Test public void theSecondRoomStartsWhenTheFirstEnds() throws Exception {
        Queue q = two();
        assertEquals(Queue.NOTHING, q.step(s(5, 0), 4000)); // still leaving the dock
        assertEquals(Queue.NOTHING, q.step(s(3, 8), 60000));
        assertEquals(Queue.NEXT, q.step(s(4, 8), 63000)); assertEquals("room:10", q.now().getString("what"));
        assertEquals("until it's sent, ask again", Queue.NEXT, q.step(s(4, 8), 66000));
        q.sent(67000);
        assertEquals("still going back from the first", Queue.NOTHING, q.step(s(4, 8), 70000));
        assertEquals(Queue.NOTHING, q.step(s(3, 9), 90000));
        assertEquals(Queue.DONE, q.step(s(4, 9), 93000));
        assertEquals("the last one is counted by the robot", 8, q.sumArea);
    }
    @Test public void sentHomeByHandItDoesNotGoOutAgain() throws Exception {
        Queue q = two(); q.step(s(3, 2), 5000);
        assertEquals(Queue.CUT, q.step(s(4, 2), 8000));
    }
    @Test public void pausedOrStuckItWaits() throws Exception {
        Queue q = two(); q.step(s(3, 8), 5000);
        assertEquals(Queue.NOTHING, q.step(s(2, 8), 8000));
        Robot.Status stuck = s(0, 8); stuck.error = 510; assertEquals(Queue.NOTHING, q.step(stuck, 11000));
    }
    @Test public void nothingStartsLongAfter() throws Exception {
        Queue q = two(); q.step(s(3, 8), 5000);
        assertEquals("nobody looked for hours", Queue.DEAD, q.step(s(5, 8), 5000 + 3 * 3600000));
        q = two(); for (long t = 2000; t < 90000; t += 3000) assertEquals(Queue.NOTHING, q.step(s(5, 0), t));
        assertEquals("it never set off", Queue.DEAD, q.step(s(5, 0), 100000));
    }
    @Test public void chargingItHoldsAndDoesTheRoomAgain() throws Exception {
        Queue q = two(); q.step(s(3, 8), 5000); q.hold = true;
        assertEquals(Queue.NOTHING, q.step(s(5, 8), 8000)); assertEquals(Queue.NOTHING, q.step(s(5, 8), 3600000));
        assertFalse(q.active()); q.sent(3700000); assertTrue(q.active());
        assertEquals("room:11", q.now().getString("what")); assertEquals(Queue.NOTHING, q.step(s(3, 1), 3703000));
    }
    @Test public void itSurvivesTheAppClosing() throws Exception {
        Queue q = two(); q.step(s(3, 8), 5000); q.step(s(4, 8), 8000); q.sent(9000); q.base = new int[]{1, 2, 12, 0};
        Queue r = Queue.read(q.save()); assertEquals("room:10", r.now().getString("what")); assertEquals(8, r.sumArea); assertArrayEquals(q.base, r.base);
        assertNull(Queue.read("")); assertNull(Queue.read(null));
    }

    @Test public void eachRoomItsOwnWay() throws Exception {
        int[] base = {1, 1, 12, 0}; JSONObject none = new JSONObject();
        assertArrayEquals(base, Queue.how(none, none, base, false));
        JSONObject room = new JSONObject().put("suction", 3).put("water", 13).put("times", 2);
        assertArrayEquals(new int[]{1, 3, 13, 1}, Queue.how(none, room, base, false));
        assertArrayEquals("the step wins", new int[]{2, 0, 13, 0}, Queue.how(new JSONObject().put("mop", 2).put("suction", 0).put("times", 1), room, base, false));
        assertArrayEquals("little water on wood", new int[]{1, 3, 11, 1}, Queue.how(none, room.put("floor", "wood"), base, false));
        assertEquals("quiet at night", 0, Queue.how(none, room, base, true)[1]);
    }
}
