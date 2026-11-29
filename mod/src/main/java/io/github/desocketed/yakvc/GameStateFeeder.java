package io.github.desocketed.yakvc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.github.desocketed.yakvc.config.PlayerVolumes;
import io.github.desocketed.yakvc.config.Settings;
import io.github.desocketed.yakvc.config.SettingsWatch;
import io.github.desocketed.yakvc.config.SoundTuning;
import io.github.desocketed.yakvc.config.SpatialAudio;
import io.github.desocketed.yakvc.heads.SpeakingHeads;
import io.github.desocketed.yakvc.input.VoiceKeys;
import io.github.desocketed.yakvc.natives.EngineEvent;
import io.github.desocketed.yakvc.natives.NativeBridge;
import io.github.desocketed.yakvc.natives.VoiceGroup;
import io.github.desocketed.yakvc.natives.VoiceStats;
import io.github.desocketed.yakvc.natives.YakVcException;
import io.github.desocketed.yakvc.ui.EngineErrorToasts;
import io.github.desocketed.yakvc.ui.GroupChat;
import io.github.desocketed.yakvc.ui.SoundTuningScreen;
import io.github.desocketed.yakvc.ui.VoiceMenuScreen;
import io.github.desocketed.yakvc.ui.VoiceToasts;
import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Feeds the engine from the game on every client tick and drains its events. Owns the engine handle: everything here
 * runs on the client thread, except the device listing ({@link #listDevices}), which has a worker thread of its own.
 */
public final class GameStateFeeder {
	/** Fits the largest record: an error message of 65,535 bytes plus its header. */
	private static final int EVENT_BUFFER_BYTES = 65_540;
	/** How often the Social Interactions block list is checked again. */
	private static final int BLOCKED_REFRESH_TICKS = 20;
	/** How often the debug overlay's snapshot is refreshed: four times a second. */
	private static final int STATS_REFRESH_TICKS = 5;
	/** The engine's level for a silent frame. */
	public static final float SILENCE_DB = -100;
	/** The longest group label the engine takes. */
	public static final int MAX_LABEL_CHARS = 32;
	/**
	 * Where another mod that renders voices itself puts its voice sink, in Fabric Loader's object share: a
	 * {@link MemorySegment} at a {@code YakVcVoiceSink} (see {@code yakvc_set_voice_sink} in {@code yakvc.h}).
	 *
	 * <p>The struct and any upcall stubs must live in {@link java.lang.foreign.Arena#global()}: a confined or automatic
	 * arena can free them while the audio thread still calls them. A callback must never throw, because an exception
	 * escaping an upcall crashes the JVM, and shouldn't allocate or block, since it runs on the audio path; renderers
	 * usually write the callbacks natively and put only the struct's address here.
	 */
	public static final String VOICE_SINK_KEY = "yakvc:voice_sink";
	/**
	 * Where yakvc publishes, in Fabric Loader's object share, the newest {@code YakVcVoiceSink} version it takes, as an
	 * {@link Integer}, once its engine has started: a renderer reads it to offer the newest sink both understand, rather
	 * than offering one and finding out from silence that it was refused. Missing when voice is off, or from a yakvc
	 * before it, which takes version 1 if it takes a sink at all.
	 */
	public static final String VOICE_SINK_VERSION_KEY = "yakvc:voice_sink_version";
	/** The newest {@code YakVcVoiceSink} version the engine takes: {@code YAKVC_VOICE_SINK_VERSION} in {@code yakvc.h}. */
	public static final int VOICE_SINK_VERSION = 2;

	private final NativeBridge bridge;
	private final MemorySegment engine;
	private final VoiceKeys keys;
	private final SessionJoiner joiner;
	private final PlayerVolumes volumes;
	private final PeerReach reach = new PeerReach();
	private final byte[] eventBuffer = new byte[EVENT_BUFFER_BYTES];
	private Settings settings;
	/** The render distance the engine's voice range was last capped to, 0 before the first tick. */
	private int rangeRenderChunks;

	/** Volatile because Fabric may fire DISCONNECT off the client thread. */
	private volatile @Nullable VoiceSession session;
	/** The engine was destroyed, or crashed and can only be destroyed. */
	private boolean closed;
	/** Keeps a device listing on its worker thread and {@link #close} from overlapping: destroy must be the last call. */
	private final Object destroyLock = new Object();
	/**
	 * {@code joinServer} calls not yet answered. They are answered from {@link #tick} rather than the worker, so no
	 * native call can race {@link #close}.
	 */
	private final List<PendingJoin> pendingJoins = new ArrayList<>();

	private record PendingJoin(int id, CompletableFuture<Boolean> ok) {}

	private record Identity(UUID uuid, String name) {}

	// What the engine was last told, so unchanged values aren't sent again.
	private @Nullable Identity identity;
	private Set<UUID> tabList = Set.of();
	private List<UUID> tracked = List.of();
	private boolean worldEmpty = true;
	/** The listener's surroundings, smoothed from tick to tick. */
	private Room room = Room.OPEN_AIR;
	private final FarEchoes farEchoes = new FarEchoes();
	private List<FarEchoes.Echo> echoes = List.of();
	/** Only with dev_mode: a file of commands to send, for tools steering a dev session. */
	private final DevCommands devCommands = new DevCommands(FabricLoader.getInstance().getGameDir());
	/** The mod's half of the {@code acoustics} tuning, read again whenever the settings change. */
	private SoundTuning tuning;
	/** How much of the acoustics to work out each tick, read again whenever the settings change. */
	private SpatialAudio spatialAudio;
	/** Each occluded player's way around, if any: see {@link #heard}. */
	private final Map<UUID, Optional<SoundPath>> detours = new HashMap<>();
	private static final int DETOUR_TICKS = 10;
	/** The engine starts with no input flags set. */
	private int inputFlags = 0;
	private float gameVolume = -1;
	private @Nullable String gameDevice;
	/** The address of the voice sink the engine was last given; 0 for the speakers. */
	private long voiceSink;
	private final Map<UUID, PlayerVolumes.Setting> peerAudio = new HashMap<>();
	/** The friends list the engine was given last; the menu's Friend toggle changes {@link #volumes}. */
	private List<UUID> friends;

	/** Players in the tab list that are blocked in Social Interactions, when {@code mute_blocked_players} is on. */
	private Set<UUID> blocked = Set.of();
	private int ticksUntilBlockedRefresh;

	// Shown by the HUD and the voice menu.
	private EngineEvent.@Nullable RendezvousState rendezvous;
	/** The rendezvous event's value: ticket expiry (Unix seconds) when registered, retry delay (ms) when retrying. */
	private long rendezvousValue;
	/** Registered with a verified ticket. */
	private boolean verified;
	private final Map<UUID, EngineEvent.PeerState> peers = new HashMap<>();
	private final Set<UUID> verifiedPeers = new HashSet<>();
	private final Set<UUID> talking = new LinkedHashSet<>();
	private final SpeakingHeads heads = new SpeakingHeads();
	/** settings.json, looked at once a second for edits by hand. */
	private final SettingsWatch settingsWatch = new SettingsWatch(YakVcClient.configDir());
	private int ticksUntilSettingsCheck;
	/** A screen a command asked for, opened on the next tick, once the chat that ran it has closed. */
	private @Nullable Supplier<Screen> screenSoon;
	private Set<UUID> groupMates = Set.of();
	/** Peers on another Yak VC version we already told the player about this server session. */
	private final Set<UUID> versionWarned = new HashSet<>();
	private int errorEvents;
	private final EngineErrorToasts errorToasts = new EngineErrorToasts();
	private boolean micHeard;
	/** The last microphone level and when it came, for the meter in the settings. */
	private float micLevelDb = SILENCE_DB;
	private long micLevelNanos;
	/** Whether the debug overlay shows, and its latest snapshot (null until the first refresh). */
	private boolean debugOverlay;
	/** {@code relay_only} as the engine started, which is what it uses until a restart: it builds its endpoint once. */
	private final boolean startedRelayOnly;
	private @Nullable VoiceStats stats;
	private int ticksUntilStats;
	/** Whether the last tick had a server session, to leave our group once it ends. */
	private boolean hadSession;
	/** Invites and group changes, told in chat and toasts. */
	private final GroupChat groupChat = new GroupChat(this);

	public GameStateFeeder(NativeBridge bridge, MemorySegment engine, Settings settings, VoiceKeys keys,
			SessionJoiner joiner, PlayerVolumes volumes) {
		this.bridge = bridge;
		this.engine = engine;
		this.settings = settings;
		this.startedRelayOnly = settings.relayOnly();
		this.tuning = SoundTuning.of(settings.acoustics());
		this.spatialAudio = settings.spatialAudio();
		heads.style(settings.speakingHeadsStyle(), settings.speakingHeadsDistort());
		this.keys = keys;
		this.joiner = joiner;
		this.volumes = volumes;
		// The engine was created with this list.
		this.friends = volumes.friends();
	}

	public void join(ClientPacketListener connection, Minecraft minecraft) {
		session = new VoiceSession(connection, minecraft, settings);
	}

	public void leave() {
		session = null;
	}

	/**
	 * Every step runs on its own, so one that fails (a value the engine rejects, a bug) can't stop the rest: events
	 * are always drained and joins always answered, or the event queue grows and the rendezvous never signs in.
	 */
	public void tick(Minecraft minecraft) {
		step(() -> feedGame(minecraft));
		step(this::feedVoiceSink);
		step(this::drainEvents);
		step(this::answerJoins);
		step(this::refreshStats);
		step(this::refreshGroupMates);
		step(this::rereadSettings);
	}

	/** Applies settings.json once it changes on disk, so it can be tuned by hand while playing. */
	private void rereadSettings() {
		if (--ticksUntilSettingsCheck > 0) return;
		ticksUntilSettingsCheck = 20;
		Settings changed;
		try {
			changed = settingsWatch.changed();
		} catch (IOException e) {
			YakVcClient.LOGGER.warn("Ignoring the changed settings: {}", e.getMessage());
			return;
		}
		if (changed == null || changed.equals(settings)) return;
		String error = applySettings(changed);
		if (error == null) YakVcClient.LOGGER.info("Applied the changed {}", Settings.FILE_NAME);
		else YakVcClient.LOGGER.warn("The engine rejected the changed {}: {}", Settings.FILE_NAME, error);
	}

	/** Polled each tick, so every view that shows players can mark our group mates without asking the engine. */
	private void refreshGroupMates() {
		Identity self = identity;
		groupMates = self == null ? Set.of() : VoiceGroup.mates(groups(), self.uuid());
	}

	/** A dev world is big: with dev.fly_speed set, creative flight goes that fast. Set every tick, as the server resets it. */
	private void flyFaster(Minecraft minecraft) {
		Double speed = settings.dev().flySpeed();
		if (speed != null && minecraft.player != null && minecraft.player.getAbilities().flying) {
			minecraft.player.getAbilities().setFlyingSpeed(speed.floatValue());
		}
	}

	/** Polls the engine's snapshot a few times a second, and only while the overlay shows it. */
	private void refreshStats() {
		if (!debugOverlay || --ticksUntilStats > 0) return;
		ticksUntilStats = STATS_REFRESH_TICKS;
		stats = VoiceStats.parse(bridge.stats(engine));
	}

	private void feedGame(Minecraft minecraft) {
		keys.tick();
		flyFaster(minecraft);
		if (settings.devMode()) devCommands.tick(minecraft);
		if (keys.debugOverlayPressed()) setDebugOverlay(!debugOverlay);
		Supplier<Screen> soon = screenSoon;
		screenSoon = null;
		if (soon != null) minecraft.gui.setScreen(soon.get());
		if (keys.menuPressed() && minecraft.gui.screen() == null) {
			minecraft.gui.setScreen(new VoiceMenuScreen(null, this));
		}
		if (keys.soundTuningPressed() && minecraft.gui.screen() == null) {
			minecraft.gui.setScreen(new SoundTuningScreen(null, minecraft.options, this));
		}
		VoiceSession session = this.session;
		step(() -> feedIdentity(minecraft, session));
		if (session != null) session.tick();
		else talking.clear();
		if (session == null) heads.clear();
		else heads.prune();
		// Groups last one server session.
		if (session == null && hadSession) {
			step(this::leaveGroup);
			groupChat.clear();
			versionWarned.clear();
		}
		hadSession = session != null;
		LocalPlayer player = minecraft.player;
		boolean active = inWorld(session, minecraft);
		if (keys.groupPressed() && active) step(() -> groupChat.groupKeyPressed(minecraft));
		step(() -> groupChat.tick(minecraft));

		Set<UUID> players = active ? new HashSet<>(session.connection.getOnlinePlayerIds()) : Set.of();
		refreshBlocked(minecraft, players);
		step(() -> feedTabList(players));
		step(() -> {
			if (active) feedWorld(minecraft, player, session.connection);
			else clearWorld();
		});
		feedPeerAudio(players);
		step(this::feedReach);
		step(this::feedFriends);
		step(() -> feedInput(active ? inputFlags(player) : 0));
		step(() -> feedVolume(minecraft.options.getFinalSoundSourceVolume(SoundSource.VOICE)));
		step(() -> feedDevice(minecraft.options.soundDevice().get()));
		step(() -> feedRenderDistance(minecraft.options.renderDistance().get()));
	}

	/** Whether there is a voice session and a world to feed it from. */
	private static boolean inWorld(@Nullable VoiceSession session, Minecraft minecraft) {
		if (session == null || !session.active()) return false;
		return minecraft.player != null && minecraft.level != null;
	}

	private void feedRenderDistance(int renderChunks) {
		if (renderChunks == rangeRenderChunks) return;
		bridge.updateConfig(engine, settings.engineToml(renderChunks, friends));
		rangeRenderChunks = renderChunks;
	}

	/** The friends list is part of the engine's config, so a Friend toggle in the menu is one more config update. */
	private void feedFriends() {
		List<UUID> wanted = volumes.friends();
		if (wanted.equals(friends)) return;
		bridge.updateConfig(engine, settings.engineToml(rangeRenderChunks, wanted));
		friends = wanted;
	}

	/**
	 * Runs one step of the tick. A poisoned engine is shut down as before; any other failure is logged and the tick
	 * goes on. The feed methods record a value before sending it, so a value the engine rejected isn't sent again
	 * every tick, only once it changes.
	 */
	private void step(Runnable step) {
		if (closed) return;
		try {
			step.run();
		} catch (YakVcException e) {
			fail(e);
		} catch (RuntimeException e) {
			YakVcClient.LOGGER.error("Voice tick step failed", e);
		}
	}

	/** Shuts the engine down. Must be the last call; waits for a device listing in flight. */
	public void close() {
		if (closed) return;
		synchronized (destroyLock) {
			closed = true;
			bridge.destroy(engine);
		}
	}

	/**
	 * Applies changed settings to the running engine, which checks them. Returns the engine's complaint, or null if it
	 * took them; only then may they be saved.
	 */
	public @Nullable String applySettings(Settings changed) {
		if (closed) return "the voice engine is stopped";
		try {
			bridge.updateConfig(engine, changed.engineToml(rangeRenderChunks, friends));
		} catch (YakVcException e) {
			fail(e);
			return e.getMessage();
		}
		settings = changed;
		tuning = SoundTuning.of(changed.acoustics());
		spatialAudio = changed.spatialAudio();
		heads.style(changed.speakingHeadsStyle(), changed.speakingHeadsDistort());
		ticksUntilBlockedRefresh = 0;
		return null;
	}

	/** The audio devices as id to name in the system's order. The id goes in the settings, the name is for the player. */
	public record Devices(Map<String, String> inputs, Map<String, String> outputs) {
		public static final Devices NONE = new Devices(Map.of(), Map.of());

		static Devices parse(String json) {
			JsonObject listed = JsonParser.parseString(json).getAsJsonObject();
			return new Devices(names(listed.getAsJsonArray("inputs")), names(listed.getAsJsonArray("outputs")));
		}

		private static Map<String, String> names(JsonArray devices) {
			Map<String, String> names = new LinkedHashMap<>();
			for (JsonElement device : devices) {
				JsonObject fields = device.getAsJsonObject();
				names.put(fields.get("id").getAsString(), fields.get("name").getAsString());
			}
			return names;
		}
	}

	/**
	 * Lists the audio devices on a worker thread, because some sound systems take seconds to enumerate them, and the
	 * settings screen would freeze the game for that long. The future completes on the client thread, with no
	 * devices if the system can't list them or the engine is stopped.
	 */
	public CompletableFuture<Devices> listDevices() {
		if (closed) return CompletableFuture.completedFuture(Devices.NONE);
		CompletableFuture<Devices> listed = new CompletableFuture<>();
		// A platform thread: a native call pins a virtual thread's carrier for the whole enumeration.
		Thread.ofPlatform().daemon().name("yakvc-list-devices").start(() -> {
			try {
				listed.complete(listDevicesNow());
			} catch (RuntimeException e) {
				listed.completeExceptionally(e);
			}
		});
		return listed.handleAsync(this::devicesListed, Minecraft.getInstance());
	}

	/**
	 * The one native call off the client thread. The bridge reads the call's error on the calling thread, and the
	 * engine's device listing touches none of its state, so only {@link #close} must not overlap it.
	 */
	private Devices listDevicesNow() {
		synchronized (destroyLock) {
			if (closed) return Devices.NONE;
			return Devices.parse(bridge.listDevices(engine));
		}
	}

	/** Back on the client thread, where a crashed engine may be shut down. */
	private Devices devicesListed(@Nullable Devices devices, @Nullable Throwable error) {
		if (error instanceof YakVcException e) {
			if (e.poisoned()) fail(e);
			else YakVcClient.LOGGER.warn("Could not list audio devices: {}", e.getMessage());
			return Devices.NONE;
		}
		if (error != null) {
			YakVcClient.LOGGER.error("Could not list audio devices", error);
			return Devices.NONE;
		}
		return devices;
	}

	/** Our group first, if we are in one, then the public groups our peers announce. Empty if the engine is stopped. */
	public List<VoiceGroup> groups() {
		if (closed) return List.of();
		try {
			return VoiceGroup.parse(bridge.listGroups(engine));
		} catch (YakVcException e) {
			fail(e);
			return List.of();
		}
	}

	/** Our own group, or null if we are in none. */
	public @Nullable VoiceGroup myGroup() {
		List<VoiceGroup> groups = groups();
		return groups.isEmpty() || !groups.getFirst().mine() ? null : groups.getFirst();
	}

	/** What {@link #invite} sent. */
	public enum InviteSent { NOTHING, INVITE, REQUEST }

	/**
	 * Invites a player to our group, or to a new one if we are in none; asks them to invite us instead when they are
	 * in a group we aren't in. Nothing if the engine is stopped.
	 */
	public InviteSent invite(UUID target) {
		boolean[] requested = {false};
		if (!groupCall(() -> requested[0] = bridge.invite(engine, target))) return InviteSent.NOTHING;
		return requested[0] ? InviteSent.REQUEST : InviteSent.INVITE;
	}

	/** Joins the group of {@code from}'s invite. False if there was none in the last two minutes. */
	public boolean acceptInvite(UUID from) {
		return groupCall(() -> bridge.acceptInvite(engine, from));
	}

	/** Joins a public group from {@link #groups}. False if nobody announces it any more. */
	public boolean joinGroup(String id) {
		return groupCall(() -> bridge.joinGroup(engine, id));
	}

	/** Starts a group with only us in it yet, leaving any other. False if the engine is stopped. */
	public boolean createGroup(boolean isPublic) {
		return groupCall(() -> bridge.createGroup(engine, isPublic));
	}

	public void leaveGroup() {
		groupCall(() -> bridge.leaveGroup(engine));
	}

	/** False if we are in no group. */
	public boolean setGroupPublic(boolean isPublic) {
		return groupCall(() -> bridge.setGroupPublic(engine, isPublic));
	}

	/** Sets our group's label: empty for none, at most {@link #MAX_LABEL_CHARS}. False if refused. */
	public boolean setGroupLabel(String label) {
		return groupCall(() -> bridge.setGroupLabel(engine, label));
	}

	/**
	 * Runs a group action and returns whether it worked. A refusal (no such invite or group any more) is a normal
	 * outcome the caller tells the player about, so it is only logged.
	 */
	private boolean groupCall(Runnable call) {
		if (closed) return false;
		try {
			call.run();
			return true;
		} catch (YakVcException e) {
			if (e.poisoned()) fail(e);
			else YakVcClient.LOGGER.info("Group action refused: {}", e.getMessage());
			return false;
		}
	}

	private void refreshBlocked(Minecraft minecraft, Set<UUID> players) {
		if (--ticksUntilBlockedRefresh > 0) return;
		ticksUntilBlockedRefresh = BLOCKED_REFRESH_TICKS;
		Set<UUID> now = new HashSet<>();
		if (settings.muteBlockedPlayers()) {
			for (UUID uuid : players) {
				if (minecraft.getPlayerSocialManager().isBlocked(uuid)) now.add(uuid);
			}
		}
		if (!now.equals(blocked)) YakVcClient.LOGGER.info("Blocked players muted: {}", now.size());
		blocked = now;
	}

	/**
	 * Sets who we are, which starts rendezvous authentication, from the title screen on. On an offline-mode server the
	 * connection's profile differs from the launcher's account and the tab list uses it; back outside a server the
	 * account is restored, so the next online join doesn't have to re-authenticate first.
	 */
	private void feedIdentity(Minecraft minecraft, @Nullable VoiceSession session) {
		Identity wanted;
		if (session != null) {
			GameProfile profile = session.connection.getLocalGameProfile();
			wanted = new Identity(profile.id(), profile.name());
		} else {
			wanted = new Identity(minecraft.getUser().getProfileId(), minecraft.getUser().getName());
		}
		if (wanted.equals(identity)) return;
		identity = wanted;
		bridge.setIdentity(engine, wanted.uuid(), wanted.name());
	}

	private void feedTabList(Set<UUID> players) {
		if (players.equals(tabList)) return;
		tabList = players;
		bridge.setTabList(engine, players);
	}

	private void clearWorld() {
		if (worldEmpty) return;
		tracked = List.of();
		worldEmpty = true;
		room = Room.OPEN_AIR;
		farEchoes.clear();
		detours.clear();
		bridge.pushWorld(engine, new double[NativeBridge.LISTENER_LENGTH], new byte[0], new double[0]);
	}

	/**
	 * How {@code other}'s voice reaches the listener. Straight through is checked every tick; the search for a way
	 * around costs more, so each player's runs every {@link #DETOUR_TICKS} ticks, staggered, and is reused between.
	 */
	private SoundPath heard(BlockGetter level, Vec3 eye, AbstractClientPlayer other) {
		Vec3 pos = other.getEyePosition();
		float direct = Occlusion.between(level, eye, pos);
		if (direct < SoundPath.CLEAR) {
			detours.remove(other.getUUID());
			return new SoundPath(pos, direct);
		}
		if (!detours.containsKey(other.getUUID()) || (other.tickCount + other.getId()) % DETOUR_TICKS == 0) {
			detours.put(other.getUUID(), Optional.ofNullable(SoundPath.around(level, eye, pos, tuning)));
		}
		return detours.get(other.getUUID()).filter(around -> around.occlusion() < direct)
				.orElse(new SoundPath(pos, direct));
	}

	/**
	 * Pushes the listener's pose and every tracked player except spectators and blocked players. Vanilla sends
	 * spectator players to other clients and only hides them client-side, so the tab-list game mode is what keeps
	 * spectators out, both ways. Leaving blocked players out is what stops us sending to them; their mute stops them
	 * sending to us.
	 */
	private void feedWorld(Minecraft minecraft, LocalPlayer player, ClientPacketListener connection) {
		Camera camera = minecraft.gameRenderer.mainCamera();
		Vec3 eye = camera.isInitialized() ? camera.position() : player.getEyePosition();
		float yaw = camera.isInitialized() ? camera.yRot() : player.getYRot();
		float pitch = camera.isInitialized() ? camera.xRot() : player.getXRot();
		// Below Full the rooms and far echoes aren't cast at all: open air and no echoes leave the engine's mix dry.
		echoes = List.of();
		if (spatialAudio == SpatialAudio.FULL) {
			SoundTuning roomTuning = minecraft.level.dimension() == Level.NETHER ? tuning.forNether() : tuning;
			room = room.towards(Room.around(minecraft.level, eye, roomTuning));
			echoes = farEchoes.update(minecraft.level, eye, tuning);
		} else {
			room = Room.OPEN_AIR;
			farEchoes.clear();
		}
		double[] listener = new double[NativeBridge.LISTENER_LENGTH];
		System.arraycopy(new double[] {eye.x, eye.y, eye.z, yaw, pitch, room.reverb(), room.criticalDistance(),
				room.decay(), room.echo(), room.echoDelay()}, 0, listener, 0, 10);
		// Unused slots stay zero: silent. The engine glides each echo from tick to tick.
		for (int i = 0; i < echoes.size(); i++) {
			FarEchoes.Echo echo = echoes.get(i);
			System.arraycopy(new double[] {echo.direction().x, echo.direction().y, echo.direction().z, echo.delay(),
					echo.gain(), echo.cutoff()}, 0, listener, 10 + 6 * i, 6);
		}

		List<UUID> uuids = new ArrayList<>();
		List<double[]> players = new ArrayList<>();
		for (AbstractClientPlayer other : minecraft.level.players()) {
			PlayerInfo info = connection.getPlayerInfo(other.getUUID());
			if (other == player || info != null && info.getGameMode() == GameType.SPECTATOR) continue;
			if (blocked.contains(other.getUUID())) continue;
			Vec3 pos = other.getEyePosition();
			uuids.add(other.getUUID());
			// Off hears everyone straight from where they stand, as if no walls were in the way.
			SoundPath heard = spatialAudio == SpatialAudio.OFF ? new SoundPath(pos, 0)
					: heard(minecraft.level, eye, other);
			players.add(new double[] {pos.x, pos.y, pos.z, heard.occlusion(), heard.heardFrom().x,
					heard.heardFrom().y, heard.heardFrom().z});
		}
		double[] flat = new double[7 * players.size()];
		for (int i = 0; i < players.size(); i++) {
			System.arraycopy(players.get(i), 0, flat, 7 * i, 7);
		}
		detours.keySet().retainAll(uuids);
		tracked = uuids;
		worldEmpty = false;
		bridge.pushWorld(engine, listener, NativeBridge.uuidBytes(uuids), flat);
	}

	/** Each player's saved volume and mute, with blocked players muted. One player's failure doesn't skip the rest. */
	private void feedPeerAudio(Set<UUID> players) {
		for (UUID uuid : players) {
			PlayerVolumes.Setting saved = volumes.get(uuid);
			PlayerVolumes.Setting wanted = saved.withMuted(saved.muted() || blocked(uuid));
			if (wanted.equals(peerAudio.getOrDefault(uuid, PlayerVolumes.DEFAULT))) continue;
			peerAudio.put(uuid, wanted);
			step(() -> bridge.setPeerVolume(engine, uuid, wanted.volume(), wanted.muted()));
		}
	}

	/** What mods granted beyond the voice range since the last tick. */
	private void feedReach() {
		for (PeerReach.Push push : reach.drain(System.currentTimeMillis())) {
			bridge.setPeerReach(engine, push.player(), push.volume(), push.hearMillis(), push.speakMillis());
		}
	}

	private int inputFlags(LocalPlayer player) {
		int flags = 0;
		if (keys.pushToTalkDown()) flags |= NativeBridge.INPUT_PUSH_TO_TALK;
		if (keys.muted()) flags |= NativeBridge.INPUT_MUTED;
		if (keys.deafened()) flags |= NativeBridge.INPUT_DEAFENED;
		if (player.isSpectator()) flags |= NativeBridge.INPUT_SPECTATOR;
		return flags;
	}

	private void feedInput(int flags) {
		if (flags == inputFlags) return;
		inputFlags = flags;
		bridge.setInput(engine, flags);
	}

	private void feedVolume(float volume) {
		volume = Math.clamp(volume, 0f, 1f);
		if (volume == gameVolume) return;
		gameVolume = volume;
		bridge.setGameVolume(engine, volume);
	}

	/**
	 * Hands voice to another mod's voice sink when one is in the object share under {@value #VOICE_SINK_KEY}, and back
	 * to the speakers when it goes. A value that isn't a {@link MemorySegment} counts as none.
	 */
	private void feedVoiceSink() {
		long address = FabricLoader.getInstance().getObjectShare().get(VOICE_SINK_KEY) instanceof MemorySegment sink
				? sink.address()
				: 0;
		if (address == voiceSink) return;
		voiceSink = address;
		try {
			bridge.setVoiceSink(engine, MemorySegment.ofAddress(address));
		} catch (YakVcException e) {
			if (e.poisoned()) throw e;
			// Not retried until the mod offers another sink.
			YakVcClient.LOGGER.warn("Another mod's voice sink was refused, so voice stays on the speakers: {}",
					e.getMessage());
			return;
		}
		YakVcClient.LOGGER.info(address == 0 ? "Voice plays through the speakers"
				: "Voice goes to another mod's voice sink");
	}

	private void feedDevice(String device) {
		if (device.equals(gameDevice)) return;
		gameDevice = device;
		bridge.setGameDevice(engine, device);
	}

	private void drainEvents() {
		int written;
		while (!closed && (written = bridge.pollEvents(engine, eventBuffer)) > 0) {
			for (EngineEvent event : EngineEvent.decode(eventBuffer, written)) {
				step(() -> handle(event));
			}
		}
	}

	/** Acts on one engine event. Public for the client gametest, which feeds it errors; must run on the client thread. */
	public void handle(EngineEvent event) {
		switch (event) {
			case EngineEvent.JoinRequest(int id, String serverId) ->
					pendingJoins.add(new PendingJoin(id, joiner.joinAsync(serverId)));
			case EngineEvent.Rendezvous(EngineEvent.RendezvousState state, long value, boolean isVerified) -> {
				rendezvous = state;
				rendezvousValue = value;
				verified = state == EngineEvent.RendezvousState.REGISTERED && isVerified;
				YakVcClient.LOGGER.info("Rendezvous {} ({}){}", state, value, verified ? " verified" : "");
			}
			case EngineEvent.Peer(UUID uuid, EngineEvent.PeerState state, boolean isVerified) -> {
				if (state == EngineEvent.PeerState.GONE) {
					talking.remove(uuid);
					heads.forget(uuid);
					peers.remove(uuid);
					verifiedPeers.remove(uuid);
				} else {
					peers.put(uuid, state);
					Component mismatch = VoiceToasts.versionMismatch(state, name(uuid));
					if (mismatch != null && versionWarned.add(uuid)) VoiceToasts.show(mismatch);
					if (isVerified) verifiedPeers.add(uuid);
					else verifiedPeers.remove(uuid);
				}
				YakVcClient.LOGGER.info("Peer {} {} {}{}", uuid, name(uuid), state, isVerified ? " verified" : "");
			}
			case EngineEvent.Talking(UUID uuid, boolean isTalking) -> {
				if (isTalking) talking.add(uuid);
				else talking.remove(uuid);
				// DEBUG, because every talk spurt changes it and a long conversation would flood latest.log.
				YakVcClient.LOGGER.debug("Talking {} {} {}", uuid, name(uuid), isTalking);
			}
			case EngineEvent.Speech(UUID uuid, float levelDb, float pitchHz) -> {
				if (settings.speakingHeads()) heads.speech(uuid, levelDb, pitchHz, System.nanoTime());
			}
			case EngineEvent.MicLevel(float db) -> {
				// Levels only arrive while the microphone (or the dev test tone) delivers audio, so the first one
				// shows in the log that capture is working.
				micLevelDb = db;
				micLevelNanos = System.nanoTime();
				if (!micHeard) {
					micHeard = true;
					YakVcClient.LOGGER.info("Microphone is delivering audio ({} dBFS)", db);
				}
			}
			case EngineEvent.Error(String message) -> {
				errorEvents++;
				YakVcClient.LOGGER.warn("Engine: {}", message);
				errorToasts.show(message);
			}
			case EngineEvent.Invite invite -> {
				YakVcClient.LOGGER.info("Group invite from {} {}", invite.from(), name(invite.from()));
				groupChat.invited(invite.from());
			}
			case EngineEvent.InviteRequest request -> {
				YakVcClient.LOGGER.info("Invite request from {} {}", request.from(), name(request.from()));
				groupChat.inviteRequested(request.from());
			}
			case EngineEvent.GroupNotice notice -> {
				YakVcClient.LOGGER.info("Group {}: {} {}, by {}", notice.kind(), notice.uuid(), name(notice.uuid()),
						notice.by());
				groupChat.notice(notice);
			}
		}
	}

	private void answerJoins() {
		Iterator<PendingJoin> joins = pendingJoins.iterator();
		while (joins.hasNext()) {
			PendingJoin join = joins.next();
			if (!join.ok().isDone()) continue;
			joins.remove();
			step(() -> bridge.completeJoin(engine, join.id(), join.ok().join()));
		}
	}

	private void fail(YakVcException e) {
		YakVcClient.LOGGER.error("Native call failed", e);
		if (e.poisoned()) {
			YakVcClient.LOGGER.error("Voice disabled until restart: the native engine crashed");
			VoiceToasts.show(Component.translatable("yakvc.toast.crashed"));
			close();
		}
	}

	/** The player's name if they are in the tab list, else "?". */
	public String name(UUID uuid) {
		VoiceSession session = this.session;
		PlayerInfo info = session == null ? null : session.connection.getPlayerInfo(uuid);
		return info == null ? "?" : info.getProfile().name();
	}

	public @Nullable VoiceSession session() {
		return session;
	}

	public boolean closed() {
		return closed;
	}

	public boolean startedRelayOnly() {
		return startedRelayOnly;
	}

	public Settings settings() {
		return settings;
	}

	public VoiceKeys keys() {
		return keys;
	}

	public GroupChat groupChat() {
		return groupChat;
	}

	/** Saved per-player volume, mute and friend mark. Changes reach the engine on the next tick. */
	public PlayerVolumes volumes() {
		return volumes;
	}

	/** API for mods: per-peer reach, hearing or reaching a player beyond the voice range. */
	public PeerReach reach() {
		return reach;
	}

	/** Muted because the player is blocked in Social Interactions. */
	public boolean blocked(UUID uuid) {
		return blocked.contains(uuid);
	}

	public EngineEvent.@Nullable RendezvousState rendezvous() {
		return rendezvous;
	}

	/** Ticket expiry in Unix seconds when registered, the retry delay in ms when retrying, else 0. */
	public long rendezvousValue() {
		return rendezvousValue;
	}

	/** Whether we are registered with a verified ticket, i.e. our Mojang account is proven. */
	public boolean verified() {
		return verified;
	}

	/** The connection state of a peer the engine knows, or null. */
	public EngineEvent.@Nullable PeerState peerState(UUID uuid) {
		return peers.get(uuid);
	}

	/** Whether a peer proved its Mojang account. */
	public boolean peerVerified(UUID uuid) {
		return verifiedPeers.contains(uuid);
	}

	/** The other members of our voice group, as of the last tick; empty in no group. */
	public Set<UUID> groupMates() {
		return groupMates;
	}

	/** Opens {@code screen} on the next tick, for a command: the chat that ran it closes after it. */
	public void openSoon(Supplier<Screen> screen) {
		screenSoon = screen;
	}

	/** How talking players' heads move with their voices. */
	public SpeakingHeads heads() {
		return heads;
	}

	/** Who is talking right now, the local player included. */
	public Set<UUID> talking() {
		return talking;
	}

	/** Players in the last world snapshot. For tests. */
	public List<UUID> tracked() {
		return tracked;
	}

	/** The last {@code NativeBridge.INPUT_*} flags sent. For tests. */
	public int inputFlags() {
		return inputFlags;
	}

	/** The listener's surroundings as last sent. For tests. */
	public Room room() {
		return room;
	}

	/** The far echoes as last sent, for the debug overlay. */
	public List<FarEchoes.Echo> echoes() {
		return echoes;
	}

	public boolean debugOverlay() {
		return debugOverlay;
	}

	/** Shows or hides the debug overlay. Not saved: it is for a test or a bug report, not for every game. */
	public void setDebugOverlay(boolean on) {
		debugOverlay = on;
		ticksUntilStats = 0;
		if (!on) stats = null;
	}

	/** The debug overlay's latest engine snapshot, or null while it is off or not fetched yet. */
	public @Nullable VoiceStats stats() {
		return stats;
	}

	/** Engine {@code Error} events so far. */
	public int errorEvents() {
		return errorEvents;
	}

	/**
	 * The microphone's level in dBFS. The engine reports it about ten times a second whether or not we transmit, so a
	 * level that stopped coming means no working microphone, and reads as silence.
	 */
	public float micLevelDb() {
		boolean stale = System.nanoTime() - micLevelNanos > 500_000_000L;
		return stale ? SILENCE_DB : micLevelDb;
	}

	/**
	 * Whether the microphone delivered audio in the last second. Levels come about ten times a second while it does,
	 * muted or not, so none for a second means it is missing, busy or failed.
	 */
	public boolean micWorking() {
		return micHeard && System.nanoTime() - micLevelNanos < 1_000_000_000L;
	}
}
