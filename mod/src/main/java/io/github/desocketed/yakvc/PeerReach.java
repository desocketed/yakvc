package io.github.desocketed.yakvc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * API for mods: per-peer reach. Lets a mod hear one player at any distance, or let one player hear us at any distance,
 * for a while: {@code YakVcClient.feeder().reach()}.
 *
 * <p>
 * It is enforced only by the cooperating clients: a player is heard beyond the voice range only if the speaker grants
 * {@link #speak} and the listener grants {@link #hear}, and each side's client decides for itself. A modified client
 * can grant itself anything, and can ignore a grant, so never use it to protect anything. A grant extends the range
 * only: mute, deafen, friends-only, groups and spectating still apply. Beyond the range a granted voice is played
 * flat, not spatial: no distance fade, and panned towards the speaker only while the game tracks them.
 *
 * <p>
 * Call from the game thread. Grants end by themselves at their time, in the engine too, so a mod that forgets to
 * revoke leaves nobody audible.
 */
public final class PeerReach {
	/** What is granted for one player, as times in epoch milliseconds; a time in the past or 0 is no grant. */
	public record Grant(float hearVolume, long hearUntil, long speakUntil) {
		public static final Grant NONE = new Grant(0f, 0, 0);
	}

	/** The longest grant the engine takes in one go; a longer one is renewed on each push. */
	private static final long MAX_MILLIS = Integer.MAX_VALUE;

	private final Map<UUID, Grant> grants = new HashMap<>();
	private final Set<UUID> changed = new LinkedHashSet<>();

	/**
	 * Hear {@code player} at any distance, at {@code volume} times their own volume setting, until {@code untilMillis}
	 * ({@link System#currentTimeMillis}). A grant that is already over revokes it.
	 */
	public void hear(UUID player, float volume, long untilMillis) {
		if (!(Float.isFinite(volume) && volume >= 0f)) {
			throw new IllegalArgumentException("volume " + volume + " is not a finite, non-negative number");
		}
		Grant before = get(player);
		set(player, new Grant(volume, untilMillis, before.speakUntil()));
	}

	/** Let {@code player} hear us at any distance until {@code untilMillis}. */
	public void speak(UUID player, long untilMillis) {
		Grant before = get(player);
		set(player, new Grant(before.hearVolume(), before.hearUntil(), untilMillis));
	}

	/** Ends everything granted for {@code player}. */
	public void revoke(UUID player) {
		set(player, Grant.NONE);
	}

	public Grant get(UUID player) {
		return grants.getOrDefault(player, Grant.NONE);
	}

	private void set(UUID player, Grant grant) {
		if (grant.equals(get(player))) return;
		if (grant.equals(Grant.NONE)) grants.remove(player);
		else grants.put(player, grant);
		changed.add(player);
	}

	/** What changed since the last call, as the engine takes it: the durations left from {@code nowMillis}. */
	List<Push> drain(long nowMillis) {
		List<Push> pushes = new ArrayList<>();
		for (UUID player : changed) {
			Grant grant = get(player);
			pushes.add(new Push(player, grant.hearVolume(), left(grant.hearUntil(), nowMillis),
					left(grant.speakUntil(), nowMillis)));
		}
		changed.clear();
		return pushes;
	}

	record Push(UUID player, float volume, int hearMillis, int speakMillis) {
	}

	private static int left(long until, long nowMillis) {
		return (int) Math.clamp(until - nowMillis, 0, MAX_MILLIS);
	}
}
