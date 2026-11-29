package io.github.desocketed.yakvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PeerReachTest {
	private static final UUID ALICE = UUID.fromString("00000000-0000-4000-8000-000000000001");

	@Test
	void grantsAreHandedToTheEngineAsTimeLeftOnce() {
		PeerReach reach = new PeerReach();
		reach.hear(ALICE, 0.5f, 10_000);
		reach.speak(ALICE, 4_000);
		assertEquals(List.of(new PeerReach.Push(ALICE, 0.5f, 7_000, 1_000)), reach.drain(3_000));
		assertTrue(reach.drain(3_000).isEmpty());
	}

	@Test
	void anEndedGrantHasNothingLeft() {
		PeerReach reach = new PeerReach();
		reach.speak(ALICE, 1_000);
		assertEquals(0, reach.drain(5_000).getLast().speakMillis());
	}

	@Test
	void revokingForgetsEverythingAndTellsTheEngine() {
		PeerReach reach = new PeerReach();
		reach.hear(ALICE, 1f, 9_000);
		reach.drain(0);
		reach.revoke(ALICE);
		assertEquals(PeerReach.Grant.NONE, reach.get(ALICE));
		assertEquals(List.of(new PeerReach.Push(ALICE, 0f, 0, 0)), reach.drain(0));
		reach.revoke(ALICE);
		assertTrue(reach.drain(0).isEmpty());
	}

	@Test
	void aBadVolumeIsRefused() {
		PeerReach reach = new PeerReach();
		assertThrows(IllegalArgumentException.class, () -> reach.hear(ALICE, Float.NaN, 1));
		assertThrows(IllegalArgumentException.class, () -> reach.hear(ALICE, -1f, 1));
	}
}
