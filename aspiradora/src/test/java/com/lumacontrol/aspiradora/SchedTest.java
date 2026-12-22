package com.lumacontrol.aspiradora;

import static org.junit.Assert.*;
import java.util.Calendar;
import org.junit.Test;

public class SchedTest {
    static long at(int y, int mo, int d, int h, int mi) { Calendar k = Calendar.getInstance(); k.clear(); k.set(y, mo - 1, d, h, mi); return k.getTimeInMillis(); }

    @Test public void sameDayLaterToday() {
        long now = at(2026, 12, 22, 8, 0); // Tuesday
        assertEquals(at(2026, 12, 22, 10, 0), Sched.next(1 << 1, 10, 0, now));
    }
    @Test public void nextWeekWhenPassed() {
        long now = at(2026, 12, 22, 11, 0); // Tuesday, after 10:00
        assertEquals(at(2026, 12, 29, 10, 0), Sched.next(1 << 1, 10, 0, now));
    }
    @Test public void weekendFromTuesday() {
        assertEquals(at(2026, 12, 26, 9, 30), Sched.next(0x60, 9, 30, at(2026, 12, 22, 8, 0)));
    }
    @Test public void noDays() { assertEquals(-1, Sched.next(0, 9, 0, 0)); }
}
