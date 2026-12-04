package com.yallahnsafro.repository;

import static org.junit.jupiter.api.Assertions.*;

import com.yallahnsafro.TestData;
import com.yallahnsafro.model.TripPlan;
import org.junit.jupiter.api.Test;

class InMemoryTripPlanRepositoryTest {
    @Test
    void saveLoadListDelete() {
        TripPlanRepository repo = new InMemoryTripPlanRepository();
        TripPlan t = TestData.trip(3, 1);
        repo.save(t);
        assertSame(t, repo.load("T1").orElseThrow());
        assertEquals(1, repo.findAll().size());
        assertTrue(repo.delete("T1"));
        assertFalse(repo.delete("T1"));
        assertTrue(repo.load("T1").isEmpty());
        assertTrue(repo.load(null).isEmpty());
    }
}
